package purpl.schlong.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Real-time lock event client for the self-hosted `schlong-bridge` container.
 *
 * Uses HTTPS-only validation via [BridgeClientFactory.validateAndNormalizeBaseUrl].
 * Connects to `GET /events/stream` over HTTP/1.1 with `Accept-Encoding: identity`
 * and an unpooled connection to avoid HTTP/2 resets, gzip framing EOFs, and stale
 * keep-alive sockets. If a proxy/network drops SSE repeatedly, automatically falls
 * back to lightweight `GET /events` polling every 15s and retries SSE periodically.
 */
class BridgeEventStreamClient {
    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val eventAdapter = moshi.adapter(RemoteBridgeEventDto::class.java)
    private val eventsResponseAdapter = moshi.adapter(RemoteEventsResponseDto::class.java)

    private val streamClient = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS)) // Always open fresh SSE sockets
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS) // Server sends keepalive every 15s
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false) // Let our explicit loop control retries & backoff
        .build()

    private val pollClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS) // Must exceed /events/wait max server timeout (25s)
        .writeTimeout(10, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun streamEvents(
        baseUrl: String,
        bearerToken: String,
        initialSinceId: () -> Long,
        onStatus: (connected: Boolean, message: String) -> Unit = { _, _ -> },
        onEvent: suspend (RemoteBridgeEventDto) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val normalizedUrl = BridgeClientFactory.validateAndNormalizeBaseUrl(baseUrl).getOrElse { err ->
            val reason = err.message ?: "Invalid bridge URL"
            BridgeDebugLog.error("SSE", "URL rejected: $reason")
            onStatus(false, "Invalid bridge URL")
            return@withContext
        }
        val cleanToken = bearerToken.trim()
        if (cleanToken.isEmpty()) {
            BridgeDebugLog.warn("SSE", "Skipped stream: bearer token missing")
            onStatus(false, "Bearer token missing")
            return@withContext
        }

        val displayHost = runCatching { URI(normalizedUrl).host }.getOrNull() ?: "bridge"
        var backoffMs = INITIAL_BACKOFF_MS
        var consecutiveQuickDrops = 0
        val ctx = currentCoroutineContext()

        while (ctx.isActive) {
            val outcome = runSseAttempt(
                normalizedUrl = normalizedUrl,
                displayHost = displayHost,
                bearerToken = cleanToken,
                initialSinceId = initialSinceId,
                onStatus = onStatus,
                onEvent = onEvent,
            )

            when (outcome) {
                is SseOutcome.StableDisconnect -> {
                    consecutiveQuickDrops = 0
                    backoffMs = INITIAL_BACKOFF_MS
                    delay(backoffMs)
                }
                is SseOutcome.FatalConfigError -> {
                    delay(MAX_BACKOFF_MS)
                }
                is SseOutcome.QuickDrop -> {
                    consecutiveQuickDrops++
                    if (consecutiveQuickDrops >= QUICK_DROPS_BEFORE_POLL_FALLBACK) {
                        BridgeDebugLog.warn(
                            "POLL",
                            "SSE dropped $consecutiveQuickDrops times in a row — switching to /events polling every ${POLL_INTERVAL_MS / 1000}s"
                        )
                        runPollFallback(
                            normalizedUrl = normalizedUrl,
                            displayHost = displayHost,
                            bearerToken = cleanToken,
                            initialSinceId = initialSinceId,
                            onStatus = onStatus,
                            onEvent = onEvent,
                        )
                        consecutiveQuickDrops = 0
                        backoffMs = INITIAL_BACKOFF_MS
                    } else {
                        delay(backoffMs)
                        backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
                    }
                }
            }
        }
    }

    private sealed class SseOutcome {
        data object StableDisconnect : SseOutcome()
        data object QuickDrop : SseOutcome()
        data object FatalConfigError : SseOutcome()
    }

    private suspend fun runSseAttempt(
        normalizedUrl: String,
        displayHost: String,
        bearerToken: String,
        initialSinceId: () -> Long,
        onStatus: (connected: Boolean, message: String) -> Unit,
        onEvent: suspend (RemoteBridgeEventDto) -> Unit,
    ): SseOutcome {
        val ctx = currentCoroutineContext()
        val sinceId = initialSinceId()
        val request = Request.Builder()
            .url("${normalizedUrl}events/stream?since_id=$sinceId")
            .header("Accept", "text/event-stream")
            .header("Accept-Encoding", "identity") // Prevent gzip framing EOFs & proxy compression buffering
            .header("Cache-Control", "no-cache")
            .header("Authorization", "Bearer $bearerToken")
            .apply {
                if (sinceId > 0L) header("Last-Event-ID", sinceId.toString())
            }
            .build()

        BridgeDebugLog.info("SSE", "Connecting to $displayHost/events/stream?since_id=$sinceId")
        val call = streamClient.newCall(request)
        val cancelHandle = ctx[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                call.cancel()
            }
        }
        var connectedAtMs = 0L
        var linesRead = 0
        var phase = "headers"

        return try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val code = response.code
                    val httpMsg = response.message.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
                    return when (code) {
                        404 -> {
                            BridgeDebugLog.error("SSE", "HTTP $code$httpMsg — bridge missing /events/stream")
                            onStatus(false, "Update bridge image for live push stream")
                            SseOutcome.FatalConfigError
                        }
                        401, 403, 503 -> {
                            BridgeDebugLog.error("SSE", "HTTP $code$httpMsg — auth/server error")
                            onStatus(false, "Bridge auth error (HTTP $code)")
                            SseOutcome.FatalConfigError
                        }
                        else -> {
                            BridgeDebugLog.warn("SSE", "HTTP $code$httpMsg — retrying")
                            onStatus(false, "Stream HTTP $code — retrying…")
                            SseOutcome.QuickDrop
                        }
                    }
                }

                val body = response.body ?: run {
                    BridgeDebugLog.warn("SSE", "HTTP ${response.code} returned empty body")
                    onStatus(false, "Reconnecting to bridge…")
                    return SseOutcome.QuickDrop
                }

                val hdrSummary = listOfNotNull(
                    response.header("Content-Type")?.let { "ct=$it" },
                    response.header("Content-Encoding")?.let { "ce=$it" },
                    response.header("Transfer-Encoding")?.let { "te=$it" },
                    response.header("Server")?.let { "srv=$it" },
                    response.header("Via")?.let { "via=$it" },
                ).joinToString(", ")

                connectedAtMs = System.currentTimeMillis()
                phase = "body"
                BridgeDebugLog.info(
                    "SSE",
                    "Connected (HTTP ${response.code}, ${response.protocol}${if (hdrSummary.isNotEmpty()) "; $hdrSummary" else ""})"
                )
                onStatus(true, "Connected for instant lock alerts")

                var loggedKeepalive = false
                val source = body.source()
                val dataBuffer = StringBuilder()
                while (ctx.isActive) {
                    val line = source.readUtf8Line() ?: break
                    linesRead++
                    when {
                        line.startsWith(":") -> {
                            if (!loggedKeepalive) {
                                loggedKeepalive = true
                                val note = line.removePrefix(":").trim().ifEmpty { "keepalive" }
                                BridgeDebugLog.info("SSE", "Received comment: $note")
                            }
                        }
                        line.startsWith("retry:") -> {
                            // Server retry hint (we control backoff locally)
                        }
                        line.startsWith("data:") -> {
                            val chunk = line.removePrefix("data:").trimStart()
                            if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                            dataBuffer.append(chunk)
                        }
                        line.isEmpty() -> {
                            if (dataBuffer.isNotEmpty()) {
                                val payload = dataBuffer.toString()
                                dataBuffer.setLength(0)
                                val parsed = runCatching { eventAdapter.fromJson(payload) }.getOrNull()
                                if (parsed != null) {
                                    BridgeDebugLog.info(
                                        "SSE",
                                        "Event #${parsed.id}: ${parsed.event_type} (${parsed.lock_name})"
                                    )
                                    onEvent(parsed)
                                } else {
                                    BridgeDebugLog.warn("SSE", "Ignored unparseable event payload")
                                }
                            }
                        }
                    }
                }

                if (!ctx.isActive) return SseOutcome.StableDisconnect
                val uptimeMs = System.currentTimeMillis() - connectedAtMs
                BridgeDebugLog.warn(
                    "SSE",
                    "Stream closed cleanly (EOF after ${uptimeMs / 1000}s, $linesRead lines)"
                )
                onStatus(false, "Reconnecting to bridge…")
                if (uptimeMs >= STABLE_CONNECTION_MS) SseOutcome.StableDisconnect else SseOutcome.QuickDrop
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (e: Exception) {
            if (!ctx.isActive) {
                call.cancel()
                return SseOutcome.StableDisconnect
            }
            val uptimeText = if (connectedAtMs > 0L) {
                " after ${(System.currentTimeMillis() - connectedAtMs) / 1000}s ($linesRead lines)"
            } else {
                ""
            }
            val detail = formatException(e)
            BridgeDebugLog.error("SSE", "$phase failed$uptimeText: $detail")
            onStatus(false, "Reconnecting to bridge…")
            if (connectedAtMs > 0L && System.currentTimeMillis() - connectedAtMs >= STABLE_CONNECTION_MS) {
                SseOutcome.StableDisconnect
            } else {
                SseOutcome.QuickDrop
            }
        } finally {
            cancelHandle?.dispose()
            call.cancel()
        }
    }

    private suspend fun runPollFallback(
        normalizedUrl: String,
        displayHost: String,
        bearerToken: String,
        initialSinceId: () -> Long,
        onStatus: (connected: Boolean, message: String) -> Unit,
        onEvent: suspend (RemoteBridgeEventDto) -> Unit,
    ) {
        val ctx = currentCoroutineContext()
        val startedAtMs = System.currentTimeMillis()
        var announcedMode = ""
        var supportsLongPoll = true

        while (ctx.isActive && System.currentTimeMillis() - startedAtMs < POLL_RETRY_SSE_AFTER_MS) {
            val sinceId = initialSinceId()
            val url = if (supportsLongPoll) {
                "${normalizedUrl}events/wait?since_id=$sinceId&limit=50&timeout=20"
            } else {
                "${normalizedUrl}events?since_id=$sinceId&limit=50"
            }
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("Accept-Encoding", "identity")
                .header("Authorization", "Bearer $bearerToken")
                .build()

            try {
                pollClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val code = response.code
                        if (supportsLongPoll && code == 404) {
                            supportsLongPoll = false
                            BridgeDebugLog.info("POLL", "/events/wait unavailable (HTTP 404); using /events every ${POLL_INTERVAL_MS / 1000}s")
                            return@use
                        }
                        BridgeDebugLog.warn("POLL", "HTTP $code from $displayHost")
                        if (code == 401 || code == 403 || code == 404 || code == 503) {
                            announcedMode = ""
                            onStatus(false, "Bridge error (HTTP $code)")
                            delay(MAX_BACKOFF_MS)
                            return@use
                        }
                        announcedMode = ""
                        onStatus(false, "Reconnecting to bridge…")
                        delay(POLL_INTERVAL_MS)
                    } else {
                        val payload = response.body?.string()
                        if (!payload.isNullOrBlank()) {
                            val parsed = runCatching { eventsResponseAdapter.fromJson(payload) }.getOrNull()
                            if (parsed != null) {
                                val modeKey = if (supportsLongPoll) "long" else "poll"
                                if (announcedMode != modeKey) {
                                    announcedMode = modeKey
                                    if (supportsLongPoll) {
                                        BridgeDebugLog.info("POLL", "Connected via instant /events/wait (latest #${parsed.latest_event_id})")
                                        onStatus(true, "Connected for instant lock alerts")
                                    } else {
                                        BridgeDebugLog.info("POLL", "Connected via /events fallback (latest #${parsed.latest_event_id})")
                                        onStatus(true, "Connected (polling every ${POLL_INTERVAL_MS / 1000}s)")
                                    }
                                }
                                for (event in parsed.events) {
                                    BridgeDebugLog.info(
                                        "POLL",
                                        "Event #${event.id}: ${event.event_type} (${event.lock_name})"
                                    )
                                    onEvent(event)
                                }
                            } else {
                                BridgeDebugLog.warn("POLL", "Could not parse events response")
                            }
                        }
                        if (!supportsLongPoll && ctx.isActive) {
                            delay(POLL_INTERVAL_MS)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                announcedMode = ""
                BridgeDebugLog.error("POLL", formatException(e))
                onStatus(false, "Reconnecting to bridge…")
                if (ctx.isActive) delay(POLL_INTERVAL_MS)
            }
        }

        if (ctx.isActive) {
            BridgeDebugLog.info("SSE", "Retrying live SSE stream after polling window")
        }
    }

    private fun formatException(e: Exception): String = buildString {
        append(e.javaClass.simpleName)
        val msg = e.message?.takeIf { it.isNotBlank() }
        if (msg != null) append(": ").append(msg)
        val frames = e.stackTrace
            .take(3)
            .joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
        if (frames.isNotEmpty()) append(" @ ").append(frames)
        val cause = e.cause
        if (cause != null && cause !== e) {
            append(" (caused by ").append(cause.javaClass.simpleName)
            cause.message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
            append(")")
        }
    }

    private companion object {
        const val INITIAL_BACKOFF_MS = 2_000L
        const val MAX_BACKOFF_MS = 30_000L
        const val STABLE_CONNECTION_MS = 15_000L
        const val QUICK_DROPS_BEFORE_POLL_FALLBACK = 3
        const val POLL_INTERVAL_MS = 15_000L
        const val POLL_RETRY_SSE_AFTER_MS = 5 * 60_000L
    }
}
