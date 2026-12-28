package co.fallsoft.vipi.transport

import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.CellRoutingPolicy
import co.fallsoft.vipi.crypto.VaultStore
import java.io.IOException
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal data class DeviceCredential(val id: UUID, val secret: String) {
    companion object {
        fun load(vault: VaultStore): DeviceCredential = vault.transaction {
            vault.get("local", "service-device")?.let {
                val item = JSONObject(it.toString(Charsets.UTF_8))
                return@transaction DeviceCredential(
                    UUID.fromString(item.getString("id")),
                    item.getString("secret"),
                )
            }
            val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val value =
                DeviceCredential(
                    UUID.randomUUID(),
                    Base64.getUrlEncoder().withoutPadding().encodeToString(random),
                )
            vault.put(
                "local",
                "service-device",
                JSONObject()
                    .put("id", value.id)
                    .put("secret", value.secret)
                    .toString()
                    .toByteArray(),
            )
            value
        }
    }
}

internal class ServiceFailure(
    val status: Int,
    val code: String,
    val nextChangeAt: String? = null,
    val retryAfterMs: Long? = null,
    val homePublicUrl: String? = null,
) : IOException(code)

/**
 * HTTPS only in production, no redirects, response cache or plaintext logs. The caller's immutable
 * account binding prevents cross-account retry.
 */
internal object GroupInboxProtocol {
    const val VERSION_V1 = 1
    const val VERSION_V2 = 2
    private val message = Regex("/v1/messages/[0-9a-fA-F-]{36}")
    private val receipt = Regex("/v1/messages/[0-9a-fA-F-]{36}/receipt")

    fun supports(method: String, path: String) =
        method == "GET" && (path == "/v1/messages/pending" || message.matches(path)) ||
            method == "POST" && receipt.matches(path)

    fun advertisesV2(path: String): Boolean =
        path == "/v1/me" ||
            path.startsWith("/v1/me/") ||
            path == "/v1/groups" ||
            path.startsWith("/v1/groups/") ||
            path == "/v1/devices" ||
            path.startsWith("/v1/devices/") ||
            path == "/v1/keys" ||
            path.startsWith("/v1/keys/")
}

internal interface ChatTransport {
    suspend fun groupInboxRequest(
        method: String,
        path: String,
        body: JSONObject?,
        device: DeviceCredential,
        query: Map<String, String>,
        protocolVersion: Int = GroupInboxProtocol.VERSION_V2,
    ): JSONObject = request(method, path, body, device, query)

    suspend fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        device: DeviceCredential? = null,
        query: Map<String, String> = emptyMap(),
    ): JSONObject
}

internal class ServiceClient(
    internal val authentication: Authentication,
    val userID: String,
    endpoint: String = CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL,
    private val http: OkHttpClient = VipiHttpClients.apiClient,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val retryPause: suspend (Long) -> Unit = { delay(it) },
) : ChatTransport {
    internal val bootstrapEndpointUrl: String = endpoint
    private val base = endpoint.toHttpUrl()
    internal val useDynamicHomeCell: Boolean =
        endpoint == CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL
    val media =
        CiphertextTransport(
            endpoint,
            baseUrlProvider = if (useDynamicHomeCell) ({ activeBaseUrl() }) else null,
        ) { rejected ->
            authentication.accessToken(userID, rejected)
        }
    private val retryNotBeforeByScope = ConcurrentHashMap<String, AtomicLong>()

    internal fun activeBaseUrl(): okhttp3.HttpUrl =
        if (useDynamicHomeCell) CellRoutingStore.effectiveApiHttpUrl(bootstrapEndpointUrl) else base

    // Read-only GET requests and idempotent media reservation/completion calls can safely
    // reconnect once on a fresh socket if a pooled keep-alive socket went stale (e.g. Doze wake).
    private val mediaCompletePath =
        Regex("/v1/media/uploads/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}/complete")

    init {
        require(
            base.encodedPath == "/" &&
                base.query == null &&
                base.fragment == null &&
                base.username.isEmpty() &&
                base.password.isEmpty()
        )
        require(
            base.isHttps || (BuildConfig.DEBUG && base.scheme == "http" && base.host == "127.0.0.1")
        )
    }

    override suspend fun request(
        method: String,
        path: String,
        body: JSONObject?,
        device: DeviceCredential?,
        query: Map<String, String>,
    ) =
        exchange(
            method,
            path,
            body,
            device,
            query,
            groupProtocolVersion =
                if (GroupInboxProtocol.advertisesV2(path)) GroupInboxProtocol.VERSION_V2 else null,
        )

    suspend fun draftInvitation(): JSONObject =
        exchange(
            "POST",
            "/v1/invitations/draft",
            null,
            null,
            emptyMap(),
            groupProtocolVersion = null,
            authenticated = false,
        )

    suspend fun startMagicAuth(email: String): JSONObject =
        exchange(
            "POST",
            "/v1/auth/magic/start",
            JSONObject().put("email", email.trim().lowercase()),
            null,
            emptyMap(),
            groupProtocolVersion = null,
            authenticated = false,
        )

    suspend fun verifyMagicAuth(email: String, code: String): JSONObject =
        exchange(
            "POST",
            "/v1/auth/magic/verify",
            JSONObject().put("email", email.trim().lowercase()).put("code", code.trim()),
            null,
            emptyMap(),
            groupProtocolVersion = null,
            authenticated = false,
        )

    suspend fun fetchTurnCredentials(device: DeviceCredential): TurnCredentialsResult =
        TurnCredentialsClient.fetch(this, device)

    override suspend fun groupInboxRequest(
        method: String,
        path: String,
        body: JSONObject?,
        device: DeviceCredential,
        query: Map<String, String>,
        protocolVersion: Int,
    ): JSONObject {
        require(GroupInboxProtocol.supports(method, path))
        return exchange(
            method,
            path,
            body,
            device,
            query,
            groupProtocolVersion =
                protocolVersion.coerceIn(
                    GroupInboxProtocol.VERSION_V1,
                    GroupInboxProtocol.VERSION_V2,
                ),
        )
    }

    private fun canReconnectOnSocketFailure(
        method: String,
        path: String,
        body: JSONObject?,
        device: DeviceCredential?,
    ): Boolean =
        (method == "GET" && body == null && (device != null || path == "/v1/me")) ||
            (method == "POST" &&
                device != null &&
                (path == "/v1/media/uploads" || mediaCompletePath.matches(path)))

    private fun isRetryableSocketFailure(failure: IOException): Boolean =
        generateSequence<Throwable>(failure) { it.cause }
            .any {
                it is java.io.EOFException ||
                    it is java.net.SocketException ||
                    it is java.net.SocketTimeoutException ||
                    it is okhttp3.internal.http2.ConnectionShutdownException ||
                    it is okhttp3.internal.http2.StreamResetException
            }

    private suspend fun resolveAccessToken(
        rejected: String? = null,
        budget: BackgroundPushBudget? = null,
    ): String =
        if (budget != null) {
            withTimeout(budget.authTimeoutMs) { authentication.accessToken(userID, rejected) }
        } else {
            authentication.accessToken(userID, rejected)
        }

    private fun clientForExchange(
        budget: BackgroundPushBudget?,
        fresh: Boolean,
    ): OkHttpClient {
        if (budget == null) {
            return if (fresh) VipiHttpClients.freshConnectionApiClient() else http
        }
        val timeoutMs = budget.apiTimeoutMs.coerceAtLeast(500L)
        if (fresh) {
            return if (http === VipiHttpClients.apiClient) {
                VipiHttpClients.freshConnectionBackgroundPushApiClient(timeoutMs)
            } else {
                http
                    .newBuilder()
                    .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .connectionPool(okhttp3.ConnectionPool(0, 1, TimeUnit.SECONDS))
                    .build()
            }
        }
        if (http === VipiHttpClients.apiClient) {
            return if (timeoutMs == BackgroundPushBudget.MAX_API_TIMEOUT_MS) {
                VipiHttpClients.backgroundPushApiClient
            } else {
                VipiHttpClients.backgroundPushApiClient
                    .newBuilder()
                    .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .build()
            }
        }
        return http.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
    }

    private suspend fun executeCancellable(
        client: OkHttpClient,
        request: Request,
    ): Triple<Int, JSONObject, Long?> {
        val call = client.newCall(request)
        val handle =
            currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }
        try {
            val startMono = ServerClock.defaultMonotonicNowMs()
            return call.execute().use { response ->
                val endWall = clockMs()
                val endMono = ServerClock.defaultMonotonicNowMs()
                val source = requireNotNull(response.body).source()
                source.request(12_000_001)
                if (source.buffer.size > 12_000_000) throw IOException("Response too large")
                val raw = if (response.code == 204) "" else source.readUtf8()
                val json = parseResponseJson(response.code, response.isSuccessful, raw)
                if (response.isSuccessful) {
                    recordServerClock(
                        request = request,
                        response = response,
                        json = json,
                        endWall = endWall,
                        startMono = startMono,
                        endMono = endMono,
                        expectedBaseUrl = request.url,
                    )
                }
                val retryAfter =
                    RetryAfterHeader.parseDelayMs(
                        response.header("Retry-After"),
                        nowMs = clockMs(),
                    )
                Triple(response.code, json, retryAfter)
            }
        } finally {
            handle?.dispose()
        }
    }

    internal fun recordServerClock(
        request: Request,
        response: okhttp3.Response,
        json: JSONObject,
        endWall: Long,
        startMono: Long,
        endMono: Long,
        clock: ServerClock = ServerClock.shared,
        expectedBaseUrl: okhttp3.HttpUrl = request.url,
    ) {
        val isSenderCertEndpoint = request.url.encodedPath == "/v1/sender-certificate"
        val hasServerNowField =
            isSenderCertEndpoint && json.has("server_now_ms") && !json.isNull("server_now_ms")
        val explicitServerNow =
            if (hasServerNowField) ServerClock.parsePositiveOptionalLong(json, "server_now_ms")
            else null
        val rttMs = ServerClock.subtractChecked(endMono, startMono) ?: -1L
        clock.recordHttpResponse(
            response = response,
            expectedBaseUrl = expectedBaseUrl,
            rttMs = rttMs,
            explicitServerNowMs = explicitServerNow,
            fromExplicitEndpoint = isSenderCertEndpoint && explicitServerNow != null,
            hasMalformedExplicitServerNow = hasServerNowField && explicitServerNow == null,
            localWallMs = endWall,
            monoMs = endMono,
        )
    }

    private suspend fun exchange(
        method: String,
        path: String,
        body: JSONObject?,
        device: DeviceCredential?,
        query: Map<String, String>,
        groupProtocolVersion: Int?,
        authenticated: Boolean = true,
    ): JSONObject {
        require(
            path.startsWith("/v1/") &&
                !path.contains("..") &&
                !path.contains('?') &&
                !path.contains('#')
        )
        val budget = currentCoroutineContext()[BackgroundPushBudget]
        var canReconnect = canReconnectOnSocketFailure(method, path, body, device)
        var token = if (authenticated) resolveAccessToken(budget = budget) else null
        val scope = cooldownScope(path)
        val scopeRetryNotBefore = retryNotBeforeByScope[scope]?.get() ?: 0L
        val maxCooldownWait =
            budget?.apiTimeoutMs?.coerceAtMost(MAX_COOLDOWN_WAIT_MS) ?: MAX_COOLDOWN_WAIT_MS
        val waitMs = (scopeRetryNotBefore - clockMs()).coerceIn(0L, maxCooldownWait)
        if (waitMs > 0L) {
            currentCoroutineContext().ensureActive()
            retryPause(waitMs)
        }
        for (attempt in 0..1) {
            val requestBaseUrl = activeBaseUrl()
            val result =
                withContext(Dispatchers.IO) {
                    val content =
                        body?.toString()?.toRequestBody("application/json".toMediaType())
                            ?: if (method in setOf("POST", "PUT")) ByteArray(0).toRequestBody(null)
                            else null
                    val url =
                        requestBaseUrl
                            .newBuilder()
                            .encodedPath(path)
                            .apply {
                                query.forEach { (key, value) -> addQueryParameter(key, value) }
                            }
                            .build()
                    val builder =
                        Request.Builder()
                            .url(url)
                            .method(method, content)
                            .header("Accept", "application/json")
                    token?.let { builder.header("Authorization", "Bearer $it") }
                    if (method == "GET" && path == "/v1/messages/pending" && device != null)
                        builder.header("X-Vipi-Chat-Features", "1")
                    groupProtocolVersion?.let {
                        builder.header("X-Vipi-Group-Protocol", it.toString())
                    }
                    device?.let {
                        builder
                            .header("X-Vipi-Device-ID", it.id.toString().lowercase(Locale.ROOT))
                            .header("X-Vipi-Device-Secret", it.secret)
                    }
                    val request = builder.build()
                    try {
                        executeCancellable(clientForExchange(budget, fresh = false), request)
                    } catch (failure: IOException) {
                        if (!canReconnect || !isRetryableSocketFailure(failure)) throw failure
                        currentCoroutineContext().ensureActive()
                        canReconnect = false
                        executeCancellable(clientForExchange(budget, fresh = true), request)
                    }
                }
            if (result.first in 200..299) return result.second
            val retryAfterMs = result.third
            val error =
                (if (!result.second.has("error") || result.second.isNull("error")) null
                else result.second.opt("error") as? String) ?: "service_unavailable"
            recordCooldownIfNeeded(scope, result.first, error, retryAfterMs)
            // An older FastAPI deployment has no invitation route. A structured 404 from the
            // invitation handler (for example profile_required) retains its account semantics.
            if (
                method == "POST" &&
                    path in setOf("/v1/invitations", "/v1/invitations/draft") &&
                    result.first == 404 &&
                    !result.second.has("error") &&
                    result.second.opt("detail") == "Not Found"
            )
                throw ServiceFailure(404, "invitation_endpoint_missing")
            if (
                method == "POST" &&
                    path in setOf("/v1/auth/magic/start", "/v1/auth/magic/verify") &&
                    result.first == 404 &&
                    !result.second.has("error") &&
                    result.second.opt("detail") == "Not Found"
            )
                throw ServiceFailure(404, "magic_auth_unavailable")
            val nextChangeAt =
                (if (!result.second.has("next_change_at") || result.second.isNull("next_change_at"))
                        null
                    else result.second.opt("next_change_at") as? String)
                    ?.ifBlank { null }
            val homePublicUrl =
                CellRoutingStore.parseHomePublicUrlFromCellObject(
                    result.second,
                    bootstrapEndpointUrl,
                )
            if (
                authenticated &&
                    attempt == 0 &&
                    result.first == 401 &&
                    error !in NON_REFRESHABLE_401_ERRORS
            )
                token = resolveAccessToken(rejected = token, budget = budget)
            else
                throw ServiceFailure(result.first, error, nextChangeAt, retryAfterMs, homePublicUrl)
        }
        throw Authentication.SignInRequired()
    }

    private fun parseResponseJson(code: Int, isSuccessful: Boolean, raw: String): JSONObject =
        when {
            code == 204 -> JSONObject()
            isSuccessful -> JSONObject(raw)
            else ->
                try {
                    if (raw.isBlank()) JSONObject() else JSONObject(raw)
                } catch (_: Exception) {
                    JSONObject()
                }
        }

    private fun recordCooldownIfNeeded(
        scope: String,
        statusCode: Int,
        error: String,
        retryAfterMs: Long?,
    ) {
        if (
            statusCode in setOf(429, 503) &&
                retryAfterMs != null &&
                retryAfterMs > 0L &&
                error !in QUOTA_CAP_429_ERRORS
        ) {
            val jitter = Random.nextLong(0L, 500L)
            val target = clockMs() + (retryAfterMs + jitter).coerceAtMost(MAX_COOLDOWN_WAIT_MS)
            retryNotBeforeByScope
                .computeIfAbsent(scope) { AtomicLong(0L) }
                .accumulateAndGet(target, ::maxOf)
        }
    }

    internal companion object {
        private const val MAX_COOLDOWN_WAIT_MS = 30_000L
        private val NON_REFRESHABLE_401_ERRORS =
            setOf("device_revoked", "recent_sign_in_required", "guest_expired")
        private val QUOTA_CAP_429_ERRORS =
            setOf(
                "report_limit_reached",
                "group_limit_reached",
                "invite_limit_reached",
                "username_change_cooldown",
            )

        internal fun cooldownScope(path: String): String =
            when {
                path == CellRoutingPolicy.PATH_CELL ||
                    path.startsWith("${CellRoutingPolicy.PATH_CELL}/") -> "cell"
                path.startsWith("/v1/reports") -> "reports"
                path.startsWith("/v1/groups") -> "groups"
                path.startsWith("/v1/invitations") -> "invitations"
                path.startsWith("/v1/blocks/batch") -> "blocks-batch"
                path.startsWith("/v1/blocks") -> "blocks"
                path.startsWith("/v1/broadcasts/ack") -> "broadcasts-ack"
                path.startsWith("/v1/broadcasts") -> "broadcasts"
                path.startsWith("/v1/media") -> "media"
                path.startsWith("/v1/keys") || path.startsWith("/v1/people") -> "keys"
                path.startsWith("/v1/messages") || path.startsWith("/v1/conversations") ->
                    "messages"
                path.startsWith("/v1/devices") -> "devices"
                else -> "default"
            }
    }
}
