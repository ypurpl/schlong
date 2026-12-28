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
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Keep open indefinitely for SSE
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
        val normalizedUrl = BridgeClientFactory.validateAndNormalizeBaseUrl(baseUrl).getOrElse {
            onStatus(false, "Invalid bridge URL")
            return@withContext
        }
        val cleanToken = bearerToken.trim()
        if (cleanToken.isEmpty()) {
            onStatus(false, "Bearer token missing")
            return@withContext
        }

        var backoffMs = 2_000L
        val ctx = currentCoroutineContext()

        while (ctx.isActive) {
            val sinceId = initialSinceId()
            val request = Request.Builder()
                .url("${normalizedUrl}events/stream?since_id=$sinceId")
                .header("Accept", "text/event-stream")
                .header("Cache-Control", "no-cache")
                .header("Authorization", "Bearer $cleanToken")
                .apply {
                    if (sinceId > 0L) header("Last-Event-ID", sinceId.toString())
                }
                .build()

            val call = client.newCall(request)
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val code = response.code
                        if (code == 404) {
                            onStatus(false, "Update bridge image for live push stream")
                            backoffMs = 30_000L
                        } else if (code == 401 || code == 403 || code == 503) {
                            onStatus(false, "Bridge auth error (HTTP $code)")
                            backoffMs = 30_000L
                        } else {
                            onStatus(false, "Stream HTTP $code — retrying…")
                        }
                        delay(backoffMs)
                        backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                        return@use
                    }

                    val body = response.body ?: return@use
                    backoffMs = 2_000L
                    onStatus(true, "Connected for instant lock alerts")

                    BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                        val dataBuffer = StringBuilder()
                        while (ctx.isActive) {
                            val line = reader.readLine() ?: break
                            when {
                                line.startsWith(":") -> {
                                    // Keepalive comment from server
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
                                            onEvent(parsed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                call.cancel()
                throw ce
            } catch (_: Exception) {
                onStatus(false, "Reconnecting to bridge…")
            }

            if (ctx.isActive) {
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }
}
