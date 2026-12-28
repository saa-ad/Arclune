package com.arclune.data.discovery.openverse

import okhttp3.OkHttpClient
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.POST
import retrofit2.http.Query

interface OpenverseApiService {

    @GET("audio/")
    suspend fun searchAudio(
        @Query("q") query: String,
        @Query("page_size") pageSize: Int,
        @Query("page") page: Int = 1,
        @Query("category") category: String = "music"
    ): OpenverseAudioSearchResponse

    @GET("audio/{id}")
    suspend fun getAudio(@Path("id") id: String): OpenverseAudioResult
}

interface OpenverseAuthService {

    @FormUrlEncoded
    @POST("auth_tokens/token/")
    suspend fun clientToken(
        @Field("grant_type") grantType: String = "client_credentials",
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String
    ): OpenverseTokenResponse
}

class OpenverseOkHttpClientProvider internal constructor(
    internal val baseClient: OkHttpClient,
    internal val authService: OpenverseAuthService,
    internal val clientId: String,
    internal val clientSecret: String
) {
    // Phase 1.1: the interceptor runs on pooled OkHttp threads and concurrent
    // searches fan out across them. The cache fields were plain vars, so two
    // threads could race past the expiry check and fire duplicate token
    // fetches (each blocking its thread for a full token RTT via runBlocking,
    // which the blocking interceptor API requires). Volatile + synchronized
    // double-check keeps exactly one fetch per expiry window.
    @Volatile
    private var cachedToken: String? = null
    @Volatile
    private var tokenExpiryEpochMs: Long = 0L
    private val tokenLock = Any()
    private val signedClient: OkHttpClient by lazy {
        baseClient.newBuilder()
            .addInterceptor { chain ->
                val token = requireToken()
                val request = chain.request().newBuilder()
                    .header("Authorization", "Bearer $token")
                    .build()
                chain.proceed(request)
            }
            .build()
    }

    internal fun client(): OkHttpClient = if (isAuthenticatedConfigured()) signedClient else baseClient

    internal fun isAuthenticatedConfigured(): Boolean =
        clientId.isNotBlank() && clientSecret.isNotBlank()

    private fun requireToken(): String {
        cachedToken?.let {
            if (System.currentTimeMillis() < tokenExpiryEpochMs) return it
        }
        synchronized(tokenLock) {
            cachedToken?.let {
                if (System.currentTimeMillis() < tokenExpiryEpochMs) return it
            }
            val response = kotlinx.coroutines.runBlocking {
                authService.clientToken(clientId = clientId, clientSecret = clientSecret)
            }
            val token = response.accessToken ?: throw IllegalStateException("Openverse token request failed")
            val ttl = response.expiresIn?.takeIf { it > 0 }?.let { it * 1000L } ?: DEFAULT_TTL_MS
            cachedToken = token
            tokenExpiryEpochMs = System.currentTimeMillis() + ttl
            return token
        }
    }

    private companion object {
        const val DEFAULT_TTL_MS = 3_600_000L
    }
}