package co.fallsoft.vipi.auth

import android.content.Context
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.transport.VipiHttpClients
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject

internal data class GuestAttestationPayload(
    val token: String,
    val provider: String = GuestAttestation.PROVIDER_PLAY_INTEGRITY,
    val challengeId: String,
)

internal data class GuestAttestationChallenge(
    val challengeId: String,
    val nonce: String,
    val expiresAt: String,
)

/**
 * Google Play Integrity client for pre-auth guest chat (`qa/protocol/attestation-v1.json`).
 *
 * Fetches a short-lived server challenge via pooled [VipiHttpClients] and exchanges the server
 * nonce for a Play Integrity verdict token. Any unavailability, error, or timeout returns `null` so
 * backend `"off"` and `"monitor"` modes never block guest onboarding; in `"enforce"` mode the
 * backend rejects unattested session creation with `403 attestation_failed`.
 *
 * Never log the raw `nonce` or `token`.
 */
internal object GuestAttestation {
    const val PATH_CHALLENGE = "/v1/guest/challenge"
    const val PLATFORM_ANDROID = "android"
    const val PROVIDER_PLAY_INTEGRITY = "play_integrity"

    const val FIELD_DEVICE_ID = "device_id"
    const val FIELD_PLATFORM = "platform"
    const val FIELD_CHALLENGE_ID = "challenge_id"
    const val FIELD_NONCE = "nonce"
    const val FIELD_EXPIRES_AT = "expires_at"

    const val FIELD_ATTESTATION_TOKEN = "attestation_token"
    const val FIELD_ATTESTATION_PROVIDER = "attestation_provider"
    const val FIELD_ATTESTATION_CHALLENGE_ID = "attestation_challenge_id"

    const val PACKAGE_NAME = "co.fallsoft.vipi"
    const val CLOUD_PROJECT_NUMBER = 712167704443L

    const val CHALLENGE_TIMEOUT_MS = 5_000L
    const val TOKEN_TIMEOUT_MS = 5_000L

    private const val MAX_RESPONSE_BYTES = 131_072L
    private val JSON_MEDIA_TYPE = "application/json".toMediaType()
    private val NONCE_PATTERN = Regex("^[A-Za-z0-9_=-]{16,500}$")

    private val defaultChallengeClient: OkHttpClient by lazy {
        derivedChallengeClient(VipiHttpClients.apiClient, CHALLENGE_TIMEOUT_MS)
    }

    internal fun validateBaseUrl(baseUrl: HttpUrl) {
        require(
            baseUrl.encodedPath == "/" &&
                baseUrl.query == null &&
                baseUrl.fragment == null &&
                baseUrl.username.isEmpty() &&
                baseUrl.password.isEmpty()
        )
        require(
            baseUrl.isHttps ||
                (BuildConfig.DEBUG && baseUrl.scheme == "http" && baseUrl.host == "127.0.0.1")
        )
    }

    suspend fun fetch(
        context: Context,
        deviceId: UUID,
        baseUrl: HttpUrl,
        http: OkHttpClient = VipiHttpClients.apiClient,
        challengeTimeoutMs: Long = CHALLENGE_TIMEOUT_MS,
        tokenTimeoutMs: Long = TOKEN_TIMEOUT_MS,
    ): GuestAttestationPayload? {
        val appContext = context.applicationContext ?: context
        return fetchWithTokenProvider(
            deviceId = deviceId,
            baseUrl = baseUrl,
            http = http,
            challengeTimeoutMs = challengeTimeoutMs,
            tokenTimeoutMs = tokenTimeoutMs,
            tokenProvider = { nonce -> requestPlayIntegrityToken(appContext, nonce) },
        )
    }

    internal suspend fun fetchWithTokenProvider(
        deviceId: UUID,
        baseUrl: HttpUrl,
        http: OkHttpClient = VipiHttpClients.apiClient,
        challengeTimeoutMs: Long = CHALLENGE_TIMEOUT_MS,
        tokenTimeoutMs: Long = TOKEN_TIMEOUT_MS,
        tokenProvider: suspend (nonce: String) -> String?,
    ): GuestAttestationPayload? {
        val challenge = fetchChallenge(deviceId, baseUrl, http, challengeTimeoutMs) ?: return null
        val token =
            try {
                withTimeoutOrNull(tokenTimeoutMs.coerceAtLeast(1L)) {
                    tokenProvider(challenge.nonce)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return null
            }
        val validToken = token?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return GuestAttestationPayload(
            token = validToken,
            provider = PROVIDER_PLAY_INTEGRITY,
            challengeId = challenge.challengeId,
        )
    }

    internal suspend fun fetchChallenge(
        deviceId: UUID,
        baseUrl: HttpUrl,
        http: OkHttpClient = VipiHttpClients.apiClient,
        timeoutMs: Long = CHALLENGE_TIMEOUT_MS,
    ): GuestAttestationChallenge? {
        validateBaseUrl(baseUrl)
        val safeTimeoutMs = timeoutMs.coerceAtLeast(1L)
        val client =
            if (http === VipiHttpClients.apiClient && safeTimeoutMs == CHALLENGE_TIMEOUT_MS) {
                defaultChallengeClient
            } else {
                derivedChallengeClient(http, safeTimeoutMs)
            }
        val body =
            JSONObject()
                .put(FIELD_DEVICE_ID, deviceId.toString().lowercase(Locale.ROOT))
                .put(FIELD_PLATFORM, PLATFORM_ANDROID)
        val request =
            Request.Builder()
                .url(baseUrl.newBuilder().encodedPath(PATH_CHALLENGE).build())
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("Accept", "application/json")
                .build()
        return try {
            withTimeoutOrNull(safeTimeoutMs) {
                val (code, rawBody) = executeCancellable(client.newCall(request))
                if (code != 200 || rawBody.isBlank()) return@withTimeoutOrNull null
                val json = parseJsonObject(rawBody) ?: return@withTimeoutOrNull null
                parseChallengeResponse(json)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            null
        }
    }

    internal fun parseChallengeResponse(json: JSONObject): GuestAttestationChallenge? {
        val rawChallengeId =
            json.optString(FIELD_CHALLENGE_ID, "").trim().takeIf { it.isNotEmpty() } ?: return null
        val parsedChallengeId =
            try {
                UUID.fromString(rawChallengeId).toString().lowercase(Locale.ROOT)
            } catch (_: IllegalArgumentException) {
                return null
            }
        val nonce = json.optString(FIELD_NONCE, "").trim()
        if (!NONCE_PATTERN.matches(nonce)) return null
        val expiresAt =
            json.optString(FIELD_EXPIRES_AT, "").trim().takeIf { it.isNotEmpty() } ?: return null
        return GuestAttestationChallenge(
            challengeId = parsedChallengeId,
            nonce = nonce,
            expiresAt = expiresAt,
        )
    }

    private suspend fun requestPlayIntegrityToken(context: Context, nonce: String): String? {
        val manager = IntegrityManagerFactory.create(context)
        val request =
            IntegrityTokenRequest.builder()
                .setCloudProjectNumber(CLOUD_PROJECT_NUMBER)
                .setNonce(nonce)
                .build()
        val response = manager.requestIntegrityToken(request).await()
        return response.token()?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun derivedChallengeClient(base: OkHttpClient, timeoutMs: Long): OkHttpClient =
        base
            .newBuilder()
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .build()

    private suspend fun executeCancellable(call: Call): Pair<Int, String> =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(e)
                        }
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { res ->
                            val result = readBoundedResponse(res)
                            if (continuation.isActive) {
                                result.fold(
                                    onSuccess = { continuation.resume(it) },
                                    onFailure = { continuation.resumeWithException(it) },
                                )
                            }
                        }
                    }
                }
            )
        }

    private fun readBoundedResponse(response: Response): Result<Pair<Int, String>> =
        try {
            val source = response.body?.source()
            val raw =
                if (source != null) {
                    source.request(MAX_RESPONSE_BYTES + 1L)
                    if (source.buffer.size > MAX_RESPONSE_BYTES) {
                        throw IOException("Response too large")
                    }
                    source.readUtf8()
                } else {
                    ""
                }
            Result.success(response.code to raw)
        } catch (error: IOException) {
            Result.failure(error)
        }

    private fun parseJsonObject(raw: String): JSONObject? =
        try {
            JSONObject(raw)
        } catch (_: JSONException) {
            null
        }
}
