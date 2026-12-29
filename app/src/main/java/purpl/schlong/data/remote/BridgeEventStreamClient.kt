package purpl.schlong.data.remote

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Lightweight Server-Sent Events (SSE) client for real-time lock state change alerts
 * from the self-hosted `schlong-bridge` container (`GET /events/stream`).
 *
 * Uses HTTPS-only validation via [BridgeClientFactory.validateAndNormalizeBaseUrl]
 * and reconnects with exponential backoff when the network drops.
 */
class BridgeEventStreamClient {
    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val eventAdapter = moshi.adapter(RemoteBridgeEventDto::class.java)

    private val client = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_1_1)) // Avoid HTTP/2 RST_STREAM resets on long-lived SSE connections
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS) // Server sends keepalive every 15s; 45s catches dead NAT sockets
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

        val displayHost = runCatching { java.net.URI(normalizedUrl).host }.getOrNull() ?: "bridge"
        var backoffMs = 2_000L
        val ctx = currentCoroutineContext()

        while (ctx.isActive) {
            val sinceId = initialSinceId()
            val streamUrl = "${normalizedUrl}events/stream?since_id=$sinceId"
            val request = Request.Builder()
                .url(streamUrl)
                .header("Accept", "text/event-stream")
                .header("Cache-Control", "no-cache")
                .header("Authorization", "Bearer $cleanToken")
                .apply {
                    if (sinceId > 0L) header("Last-Event-ID", sinceId.toString())
                }
                .build()

            BridgeDebugLog.info("SSE", "Connecting to $displayHost/events/stream?since_id=$sinceId")
            val call = client.newCall(request)
            var connectedAtMs = 0L
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val code = response.code
                        val httpMsg = response.message.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
                        if (code == 404) {
                            BridgeDebugLog.error("SSE", "HTTP $code$httpMsg — bridge missing /events/stream")
                            onStatus(false, "Update bridge image for live push stream")
                            backoffMs = 30_000L
                        } else if (code == 401 || code == 403 || code == 503) {
                            BridgeDebugLog.error("SSE", "HTTP $code$httpMsg — auth/server error")
                            onStatus(false, "Bridge auth error (HTTP $code)")
                            backoffMs = 30_000L
                        } else {
                            BridgeDebugLog.warn("SSE", "HTTP $code$httpMsg — retrying in ${backoffMs / 1000}s")
                            onStatus(false, "Stream HTTP $code — retrying…")
                        }
                        return@use
                    }

                    val body = response.body ?: run {
                        BridgeDebugLog.warn("SSE", "HTTP ${response.code} returned empty body")
                        return@use
                    }
                    connectedAtMs = System.currentTimeMillis()
                    BridgeDebugLog.info("SSE", "Connected (HTTP ${response.code}, ${response.protocol})")
                    onStatus(true, "Connected for instant lock alerts")

                    var loggedKeepalive = false
                    var reachedEof = false
                    BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                        val dataBuffer = StringBuilder()
                        while (ctx.isActive) {
                            val line = reader.readLine()
                            if (line == null) {
                                reachedEof = true
                                break
                            }
                            when {
                                line.startsWith(":") -> {
                                    if (!loggedKeepalive) {
                                        loggedKeepalive = true
                                        val note = line.removePrefix(":").trim().ifEmpty { "keepalive" }
                                        BridgeDebugLog.info("SSE", "Received comment: $note")
                                    }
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
                    }

                    if (reachedEof && ctx.isActive) {
                        val uptimeMs = System.currentTimeMillis() - connectedAtMs
                        if (uptimeMs >= STABLE_CONNECTION_MS) backoffMs = 2_000L
                        BridgeDebugLog.warn("SSE", "Stream closed cleanly (EOF after ${uptimeMs / 1000}s) — retrying in ${backoffMs / 1000}s")
                        onStatus(false, "Reconnecting to bridge…")
                    }
                }
            } catch (ce: CancellationException) {
                call.cancel()
                throw ce
            } catch (e: Exception) {
                if (connectedAtMs > 0L && System.currentTimeMillis() - connectedAtMs >= STABLE_CONNECTION_MS) {
                    backoffMs = 2_000L
                }
                val detail = buildString {
                    append(e.javaClass.simpleName)
                    val msg = e.message?.takeIf { it.isNotBlank() }
                    if (msg != null) append(": ").append(msg)
                    val cause = e.cause
                    if (cause != null && cause !== e) {
                        append(" (caused by ").append(cause.javaClass.simpleName)
                        cause.message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
                        append(")")
                    }
                }
                BridgeDebugLog.error("SSE", "$detail — retry in ${backoffMs / 1000}s")
                onStatus(false, "Reconnecting to bridge…")
            }

            if (ctx.isActive) {
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    private companion object {
        const val STABLE_CONNECTION_MS = 15_000L
    }
}
