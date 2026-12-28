package co.fallsoft.vipi.broadcasts

import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.RetryAfterHeader
import co.fallsoft.vipi.transport.VipiHttpClients
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Supplies bearer access tokens to [BroadcastsApiClient] without coupling to `auth` internals. */
fun interface BroadcastsAuthTokenProvider {
    suspend fun accessToken(rejectedToken: String?): String
}

/** Structured wire or protocol error raised by [BroadcastsApiClient]. */
class BroadcastsApiException(
    val status: Int,
    val code: String,
    val retryAfterMs: Long? = null,
) : IOException("Broadcasts API error ($status): $code") {
    val isUnauthorized: Boolean
        get() = status == 401

    val isForbidden: Boolean
        get() = status == 403

    val isConflict: Boolean
        get() = status == 409

    val isGone: Boolean
        get() = status == 410

    val isPayloadTooLarge: Boolean
        get() = status == 413

    val isRateLimited: Boolean
        get() = status == 429
}

/**
 * Live personal-circle Sender-Key broadcast wire client aligned byte-for-byte with `vipi-backend`
 * (`723bb874`: `POST /v1/broadcasts`, `GET /v1/broadcasts`, `POST /v1/broadcasts/ack`).
 *
 * Security & architecture invariants:
 * - Shares pooled [VipiHttpClients.apiClient] exclusively (zero `OkHttpClient.Builder()`).
 * - Outbound JSON is generated strictly by [BroadcastsWireCodec] (`silent = true`, `ttl <= 86,400`,
 *   zero `sender_id` or `sender_device_id` on the wire).
 * - Inbound JSON is validated strictly by [BroadcastsWireCodec], failing closed on any leaked
 *   sender metadata, unexpected fields, invalid `distribution_hash`, or non-silent payload.
 * - Enforces per-scope `429` / `503` `Retry-After` cooldowns, 1-shot `401` token refresh, and
 *   explicit `410` expiry signaling.
 */
internal class BroadcastsApiClient(
    private val tokenProvider: BroadcastsAuthTokenProvider,
    endpoint: String = DEFAULT_ENDPOINT,
    private val http: OkHttpClient = VipiHttpClients.apiClient,
    private val clockMs: () -> Long = System::currentTimeMillis,
    allowCleartextLoopbackForTests: Boolean = false,
) {
    private val bootstrapEndpointUrl: String = endpoint.trimEnd('/')
    private val useDynamicHomeCell: Boolean =
        bootstrapEndpointUrl ==
            co.fallsoft.vipi.transport.CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL
    private val baseUrl: HttpUrl = bootstrapEndpointUrl.toHttpUrl()

    private fun activeBaseUrl(): HttpUrl =
        if (useDynamicHomeCell) {
            co.fallsoft.vipi.transport.CellRoutingStore.effectiveApiHttpUrl(bootstrapEndpointUrl)
        } else {
            baseUrl
        }

    private val retryNotBeforeByScope = ConcurrentHashMap<String, AtomicLong>()

    init {
        require(
            baseUrl.encodedPath == "/" &&
                baseUrl.query == null &&
                baseUrl.fragment == null &&
                baseUrl.username.isEmpty() &&
                baseUrl.password.isEmpty()
        ) {
            "Broadcasts endpoint must be a bare origin URL"
        }
        val loopbackAllowed =
            (BuildConfig.DEBUG || allowCleartextLoopbackForTests) &&
                baseUrl.scheme == "http" &&
                baseUrl.host == "127.0.0.1"
        require(baseUrl.isHttps || loopbackAllowed) {
            "Broadcasts endpoint requires HTTPS in production"
        }
    }

    /** Validates and submits `POST /v1/broadcasts`, returning the validated server receipt. */
    suspend fun buildAndSendBroadcast(
        broadcastId: String,
        ciphertext: ByteArray,
        recipients: List<BroadcastRecipientWireTarget>,
        actorId: String,
        actorDevice: DeviceCredential,
        distributionId: String? = null,
        circleSlot: Int? = null,
        kind: String? = null,
        mediaBlobId: String? = null,
        ttlSeconds: Int = BroadcastsPolicy.DEFAULT_TTL_SECONDS,
    ): BroadcastSendReceipt {
        val validated =
            when (
                val res =
                    BroadcastsWireCodec.validateAndBuildSendRequest(
                        broadcastId = broadcastId,
                        ciphertext = ciphertext,
                        recipients = recipients,
                        actorId = actorId,
                        actorDeviceId = actorDevice.id.toString(),
                        distributionId = distributionId,
                        circleSlot = circleSlot,
                        kind = kind,
                        mediaBlobId = mediaBlobId,
                        ttlSeconds = ttlSeconds,
                        silent = true,
                    )
            ) {
                is BroadcastCodecResult.Err -> throw BroadcastsApiException(400, res.errorCode)
                is BroadcastCodecResult.Ok -> res.value
            }
        return sendBroadcast(validated, actorDevice)
    }

    /** Submits an already-validated [BroadcastSendRequest] to `POST /v1/broadcasts`. */
    suspend fun sendBroadcast(
        request: BroadcastSendRequest,
        device: DeviceCredential,
    ): BroadcastSendReceipt {
        if (!request.silent) {
            throw BroadcastsApiException(400, "broadcast_must_be_silent")
        }
        val jsonBody = BroadcastsWireCodec.encodeSendRequestJson(request)
        val rawResponse =
            exchangeRawJson(
                method = "POST",
                path = PATH_BROADCASTS,
                scope = SCOPE_SEND,
                device = device,
                query = emptyMap(),
                jsonBody = jsonBody,
            )
        return when (val decoded = BroadcastsWireCodec.decodeSendReceiptJson(rawResponse)) {
            is BroadcastCodecResult.Err -> throw BroadcastsApiException(502, decoded.errorCode)
            is BroadcastCodecResult.Ok -> decoded.value
        }
    }

    /** Fetches one keyset-paginated batch from `GET /v1/broadcasts`. */
    suspend fun fetchBroadcasts(
        device: DeviceCredential,
        limit: Int = BroadcastsPolicy.DEFAULT_FETCH_LIMIT,
        after: String? = null,
    ): BroadcastFetchResponse {
        val (cleanLimit, cleanAfter) =
            when (val q = BroadcastsWireCodec.validateFetchQuery(limit = limit, after = after)) {
                is BroadcastCodecResult.Err -> throw BroadcastsApiException(400, q.errorCode)
                is BroadcastCodecResult.Ok -> q.value
            }
        val query = LinkedHashMap<String, String>(2)
        query["limit"] = cleanLimit.toString()
        if (cleanAfter != null) {
            query["after"] = cleanAfter
        }
        val rawResponse =
            exchangeRawJson(
                method = "GET",
                path = PATH_BROADCASTS,
                scope = SCOPE_READ,
                device = device,
                query = query,
                jsonBody = null,
            )
        return when (val decoded = BroadcastsWireCodec.decodeFetchResponseJson(rawResponse)) {
            is BroadcastCodecResult.Err -> throw BroadcastsApiException(502, decoded.errorCode)
            is BroadcastCodecResult.Ok -> decoded.value
        }
    }

    /** Drains up to [maxPages] pages of unexpired broadcasts from `GET /v1/broadcasts`. */
    suspend fun fetchAllPendingBroadcasts(
        device: DeviceCredential,
        pageLimit: Int = BroadcastsPolicy.DEFAULT_FETCH_LIMIT,
        maxPages: Int = 5,
    ): List<BroadcastWireItem> {
        val safeMaxPages = maxPages.coerceIn(1, 20)
        val collected = ArrayList<BroadcastWireItem>()
        val seenIds = HashSet<String>()
        var cursor: String? = null
        for (pageIdx in 0 until safeMaxPages) {
            currentCoroutineContext().ensureActive()
            val page = fetchBroadcasts(device = device, limit = pageLimit, after = cursor)
            for (item in page.broadcasts) {
                if (seenIds.add(item.broadcastId)) {
                    collected.add(item)
                }
            }
            val next = page.nextCursor
            if (!page.hasMore || next == null || next == cursor) break
            cursor = next
        }
        return collected
    }

    /** Acknowledges consumed broadcast deliveries via `POST /v1/broadcasts/ack`. */
    suspend fun ackBroadcasts(
        broadcastIds: List<String>,
        device: DeviceCredential,
    ): BroadcastAckResponse {
        val ackReq =
            when (
                val res =
                    BroadcastsWireCodec.validateAndBuildAckRequest(broadcastIds = broadcastIds)
            ) {
                is BroadcastCodecResult.Err -> throw BroadcastsApiException(400, res.errorCode)
                is BroadcastCodecResult.Ok -> res.value
            }
        val jsonBody = BroadcastsWireCodec.encodeAckRequestJson(ackReq)
        val rawResponse =
            exchangeRawJson(
                method = "POST",
                path = PATH_BROADCASTS_ACK,
                scope = SCOPE_ACK,
                device = device,
                query = emptyMap(),
                jsonBody = jsonBody,
            )
        return when (val decoded = BroadcastsWireCodec.decodeAckResponseJson(rawResponse)) {
            is BroadcastCodecResult.Err -> throw BroadcastsApiException(502, decoded.errorCode)
            is BroadcastCodecResult.Ok -> decoded.value
        }
    }

    /** Single-delivery convenience wrapper around `POST /v1/broadcasts/ack`. */
    suspend fun ackBroadcast(
        broadcastId: String,
        device: DeviceCredential,
    ): BroadcastAckResponse = ackBroadcasts(listOf(broadcastId), device)

    private suspend fun exchangeRawJson(
        method: String,
        path: String,
        scope: String,
        device: DeviceCredential,
        query: Map<String, String>,
        jsonBody: String?,
    ): String {
        enforceRateLimitCooldown(scope)
        var token = fetchToken(rejectedToken = null)
        var canRetryGetOnFreshSocket = method == "GET" && jsonBody == null
        for (attempt in 0..1) {
            currentCoroutineContext().ensureActive()
            val request = buildHttpRequest(method, path, query, jsonBody, token, device)
            val (status, bodyText, retryAfterMs) =
                withContext(Dispatchers.IO) {
                    try {
                        executeBoundedCall(http, request)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (io: IOException) {
                        if (!canRetryGetOnFreshSocket || !isRetryableSocketDisconnect(io)) throw io
                        canRetryGetOnFreshSocket = false
                        executeBoundedCall(VipiHttpClients.freshConnectionApiClient(), request)
                    }
                }
            if (status in 200..299) {
                return bodyText
            }
            val errorCode = extractServerErrorCode(bodyText, status)
            if (status == 429 || status == 503) {
                recordRateLimitCooldown(scope, retryAfterMs)
            }
            if (attempt == 0 && status == 401 && errorCode !in NON_REFRESHABLE_401_CODES) {
                token = fetchToken(rejectedToken = token)
                continue
            }
            throw BroadcastsApiException(
                status = status,
                code = errorCode,
                retryAfterMs = retryAfterMs,
            )
        }
        throw BroadcastsApiException(status = 401, code = "sign_in_required")
    }

    private suspend fun fetchToken(rejectedToken: String?): String {
        try {
            val resolved = tokenProvider.accessToken(rejectedToken).trim()
            if (resolved.isEmpty()) {
                throw BroadcastsApiException(401, "sign_in_required")
            }
            return resolved
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (api: BroadcastsApiException) {
            throw api
        } catch (_: Exception) {
            throw BroadcastsApiException(401, "sign_in_required")
        }
    }

    private fun enforceRateLimitCooldown(scope: String) {
        val now = clockMs()
        val deadline = retryNotBeforeByScope[scope]?.get() ?: 0L
        if (now < deadline) {
            throw BroadcastsApiException(
                status = 429,
                code = "rate_limited",
                retryAfterMs = (deadline - now).coerceAtLeast(1L),
            )
        }
    }

    private fun recordRateLimitCooldown(scope: String, retryAfterMs: Long?) {
        val delayMs = (retryAfterMs ?: DEFAULT_429_COOLDOWN_MS).coerceIn(250L, MAX_COOLDOWN_MS)
        val deadline = clockMs() + delayMs
        retryNotBeforeByScope
            .computeIfAbsent(scope) { AtomicLong(0L) }
            .accumulateAndGet(deadline, ::maxOf)
    }

    private fun buildHttpRequest(
        method: String,
        path: String,
        query: Map<String, String>,
        jsonBody: String?,
        token: String,
        device: DeviceCredential,
    ): Request {
        val urlBuilder = activeBaseUrl().newBuilder().encodedPath(path)
        for ((k, v) in query) {
            urlBuilder.addQueryParameter(k, v)
        }
        val body =
            when {
                jsonBody != null -> jsonBody.toRequestBody(JSON_MEDIA_TYPE)
                method == "POST" -> ByteArray(0).toRequestBody(null)
                else -> null
            }
        return Request.Builder()
            .url(urlBuilder.build())
            .method(method, body)
            .header("Authorization", "Bearer $token")
            .header("X-Vipi-Device-ID", device.id.toString().lowercase(Locale.ROOT))
            .header("X-Vipi-Device-Secret", device.secret)
            .header("Accept", "application/json")
            .header("Cache-Control", "no-store")
            .build()
    }

    private suspend fun executeBoundedCall(
        client: OkHttpClient,
        request: Request,
    ): Triple<Int, String, Long?> {
        val call = client.newCall(request)
        val handle =
            currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }
        try {
            return call.execute().use { response ->
                val cacheControl = response.header("Cache-Control").orEmpty().lowercase(Locale.ROOT)
                if (response.isSuccessful && cacheControl.contains("public")) {
                    throw BroadcastsApiException(502, "unsafe_public_cache_header")
                }
                val source =
                    response.body?.source()
                        ?: throw BroadcastsApiException(502, "empty_response_body")
                source.request(MAX_WIRE_RESPONSE_BYTES + 1L)
                if (source.buffer.size > MAX_WIRE_RESPONSE_BYTES) {
                    throw BroadcastsApiException(502, "response_too_large")
                }
                val raw = source.readUtf8()
                val retryAfter =
                    RetryAfterHeader.parseDelayMs(
                        response.header("Retry-After"),
                        nowMs = clockMs(),
                    )
                Triple(response.code, raw, retryAfter)
            }
        } finally {
            handle?.dispose()
        }
    }

    private fun extractServerErrorCode(rawBody: String, status: Int): String {
        val parsed = BroadcastJson.parse(rawBody) as? BroadcastJson.ObjVal
        val code =
            parsed?.entries?.get("error")?.strictString()
                ?: parsed?.entries?.get("detail")?.strictString()
        if (!code.isNullOrBlank()) return code
        return when (status) {
            401 -> "sign_in_required"
            403 -> "full_account_required"
            409 -> "broadcast_id_conflict"
            410 -> "broadcast_gone"
            413 -> "broadcast_payload_too_large"
            429 -> "too_many_requests"
            else -> "service_unavailable"
        }
    }

    private fun isRetryableSocketDisconnect(failure: IOException): Boolean =
        generateSequence<Throwable>(failure) { it.cause }
            .any {
                it is java.io.EOFException ||
                    it is java.net.SocketException ||
                    it is java.net.SocketTimeoutException
            }

    companion object {
        val DEFAULT_ENDPOINT: String =
            co.fallsoft.vipi.transport.CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL
        const val PATH_BROADCASTS = "/v1/broadcasts"
        const val PATH_BROADCASTS_ACK = "/v1/broadcasts/ack"
        private const val SCOPE_SEND = "broadcasts-send"
        private const val SCOPE_READ = "broadcasts-read"
        private const val SCOPE_ACK = "broadcasts-ack"
        private const val MAX_WIRE_RESPONSE_BYTES = 10_485_760L
        private const val DEFAULT_429_COOLDOWN_MS = 1_000L
        private const val MAX_COOLDOWN_MS = 30_000L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val NON_REFRESHABLE_401_CODES =
            setOf("device_revoked", "recent_sign_in_required", "guest_expired")
    }
}
