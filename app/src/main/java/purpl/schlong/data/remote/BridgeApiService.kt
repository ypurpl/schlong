package purpl.schlong.data.remote

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import java.net.URI
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class HealthDto(
    val status: String? = null,
    val version: String? = null,
    val locks_count: Int? = null,
)

@JsonClass(generateAdapter = true)
data class RemoteLockDto(
    val id: String,
    val name: String,
    val is_locked: Boolean = true,
    val is_jammed: Boolean = false,
    val battery_level: Int = 100,
    val model: String? = null,
    val firmware_version: String? = null,
    val auto_lock_time: Int? = null,
    val lock_and_leave: Boolean? = null,
    val beeper_enabled: Boolean? = null,
)

@JsonClass(generateAdapter = true)
data class RemoteAccessCodeDto(
    val id: String,
    val name: String,
    val code: String,
    val enabled: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class RemoteLogDto(
    val id: String,
    val timestamp: Long,
    val message: String,
    val accessor_name: String? = null,
)

@JsonClass(generateAdapter = true)
data class ActionResponseDto(
    val status: String? = null,
    val lock: RemoteLockDto? = null,
    val confirmed: Boolean? = null,
)

@JsonClass(generateAdapter = true)
data class RemoteBridgeEventDto(
    val id: Long,
    val event_type: String,
    val lock_id: String,
    val lock_name: String,
    val message: String,
    val actor: String? = null,
    val is_locked: Boolean = false,
    val is_jammed: Boolean = false,
    val battery_level: Int = 100,
    val timestamp: Long = System.currentTimeMillis(),
)

@JsonClass(generateAdapter = true)
data class RemoteEventsResponseDto(
    val latest_event_id: Long = 0L,
    val events: List<RemoteBridgeEventDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class CreateCodeRequestDto(
    val name: String,
    val code: String,
    val enabled: Boolean = true,
)

@JsonClass(generateAdapter = true)
data class UpdateSettingsRequestDto(
    val auto_lock_time: Int? = null,
    val lock_and_leave: Boolean? = null,
    val beeper_enabled: Boolean? = null,
)

/**
 * Retrofit contract matching the lightweight FastAPI wrapper around `pyschlage`
 * described in the user's research thread.
 */
interface BridgeApiService {
    @GET("health")
    suspend fun health(): Response<HealthDto>

    @GET("locks")
    suspend fun listLocks(@retrofit2.http.Query("refresh") refresh: Boolean = false): Response<List<RemoteLockDto>>

    @GET("locks/{lockId}/codes")
    suspend fun listAccessCodes(@Path("lockId") lockId: String): Response<List<RemoteAccessCodeDto>>

    @GET("locks/{lockId}/logs")
    suspend fun listLogs(
        @Path("lockId") lockId: String,
        @retrofit2.http.Query("limit") limit: Int = 25,
    ): Response<List<RemoteLogDto>>

    @GET("events")
    suspend fun listEvents(
        @retrofit2.http.Query("since_id") sinceId: Long = 0L,
        @retrofit2.http.Query("limit") limit: Int = 50,
    ): Response<RemoteEventsResponseDto>

    @POST("lock/{lockId}")
    suspend fun lock(@Path("lockId") lockId: String): Response<ActionResponseDto>

    @POST("unlock/{lockId}")
    suspend fun unlock(@Path("lockId") lockId: String): Response<ActionResponseDto>

    @POST("locks/{lockId}/codes")
    suspend fun addAccessCode(
        @Path("lockId") lockId: String,
        @Body body: CreateCodeRequestDto,
    ): Response<ActionResponseDto>

    @DELETE("locks/{lockId}/codes/{codeId}")
    suspend fun deleteAccessCode(
        @Path("lockId") lockId: String,
        @Path("codeId") codeId: String,
    ): Response<ActionResponseDto>

    @PATCH("locks/{lockId}/settings")
    suspend fun updateSettings(
        @Path("lockId") lockId: String,
        @Body body: UpdateSettingsRequestDto,
    ): Response<ActionResponseDto>
}

object BridgeClientFactory {
    fun validateAndNormalizeBaseUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your bridge server URL (e.g. https://locks.example.com)"))
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("Invalid URL format"))
        val scheme = uri.scheme?.lowercase()
        val host = uri.host
        if (scheme != "https") {
            return Result.failure(IllegalArgumentException("Use https:// so lock credentials and commands stay encrypted in transit."))
        }
        if (host.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("URL must include a valid hostname."))
        }
        val normalized = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        return Result.success(normalized)
    }

    fun create(baseUrl: String, bearerToken: String): Result<BridgeApiService> {
        val validUrl = validateAndNormalizeBaseUrl(baseUrl).getOrElse { return Result.failure(it) }
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val reqBuilder = chain.request().newBuilder()
                    .header("Accept", "application/json")
                if (bearerToken.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer ${bearerToken.trim()}")
                }
                chain.proceed(reqBuilder.build())
            }
            .build()

        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        val retrofit = Retrofit.Builder()
            .baseUrl(validUrl)
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()

        return Result.success(retrofit.create(BridgeApiService::class.java))
    }
}
