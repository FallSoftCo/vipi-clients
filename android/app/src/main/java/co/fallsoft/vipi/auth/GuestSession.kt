package co.fallsoft.vipi.auth

import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.VipiHttpClients
import java.io.IOException
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Canonical protocol constants mirroring `qa/protocol/guest-vectors-v1.json` (backend
 * `contracts/guest-v1.json`).
 */
internal object GuestProtocol {
    const val VERSION = 1
    const val ADVANCE_TRIGGER = "message_cap"
    const val OUTBOUND_MESSAGE_CAP = 4
    const val TTL_HOURS = 168
    const val JWT_TTL_SECONDS = 3600
    const val MAX_CIPHERTEXT_BYTES = 16384
    const val DEFAULT_PEER_USERNAME = "rjuniyer"
    const val AUTHORITY = "vipi-guest"
    const val ISSUER = "vipi-guest"
    const val SUBJECT_PREFIX = "guest:"
    const val USERNAME_PREFIX = "g_"

    val ORIGINS: Set<String> = setOf("invite", "organic")
    val ONBOARDING_STATES: Set<String> = setOf("GUEST", "IDENTITY_REQUIRED", "ACTIVE")
    val ATTESTATION_MODES: Set<String> = setOf("off", "monitor", "enforce")

    const val PATH_CREATE_SESSION = "/v1/guest/sessions"
    const val PATH_REFRESH_SESSION = "/v1/guest/sessions/refresh"
    const val PATH_CLAIM_ACCOUNT = "/v1/guest/claim"
    const val PATH_COMPLETE_IDENTITY = "/v1/me/complete-identity"
    const val PATH_USERNAME_AVAILABILITY = "/v1/me/username-availability"
    const val PATH_UPDATE_PROFILE = "/v1/me"

    val ME_FIELDS_ALWAYS: Set<String> = setOf("is_guest", "onboarding_state")
    val ME_FIELDS_WHEN_GUEST: Set<String> =
        setOf(
            "guest_origin",
            "guest_allowed_peer_id",
            "guest_outbound_count",
            "guest_outbound_cap",
            "guest_expires_at",
        )
    val CLAIM_RESPONSE_FIELDS: Set<String> =
        setOf(
            "id",
            "username",
            "display_name",
            "is_guest",
            "onboarding_state",
            "prompt_add_developer",
            "claimed_in_place",
        )
    val ERROR_CODES: Set<String> =
        setOf(
            "account_already_exists",
            "account_deleted",
            "account_deletion_pending",
            "account_restricted",
            "attestation_failed",
            "attestation_not_configured",
            "awaiting_inviter",
            "device_registration_conflict",
            "device_revoked",
            "fallsoft_sign_in_required",
            "full_account_required",
            "guest_account_required",
            "guest_calls_disabled",
            "guest_cap_reached",
            "guest_expired",
            "guest_peer_not_allowed",
            "guest_text_only",
            "guest_unavailable",
            "invalid_request",
            "invite_unavailable",
            "person_not_found",
            "recent_sign_in_required",
            "service_not_available",
            "sign_in_required",
            "too_many_requests",
            "username_unavailable",
        )
}

internal enum class GuestOrigin(val wire: String) {
    INVITE("invite"),
    ORGANIC("organic");

    companion object {
        fun fromWire(value: String): GuestOrigin =
            entries.singleOrNull { it.wire == value }
                ?: throw IllegalArgumentException("Unknown guest origin: $value")
    }
}

internal sealed interface GuestStartRequestKind {
    data object Organic : GuestStartRequestKind

    data class InviteToken(val token: String) : GuestStartRequestKind

    data class InviteUsername(val username: String) : GuestStartRequestKind

    data object GroupInviteRequiresSignIn : GuestStartRequestKind
}

internal fun resolveGuestStartRequest(
    pendingInvitation: PendingInvitation?,
    invitationUsername: String?,
): GuestStartRequestKind =
    when {
        pendingInvitation?.isGroup == true -> GuestStartRequestKind.GroupInviteRequiresSignIn
        pendingInvitation != null && pendingInvitation.token.isNotBlank() ->
            GuestStartRequestKind.InviteToken(pendingInvitation.token)
        !invitationUsername.isNullOrBlank() ->
            GuestStartRequestKind.InviteUsername(invitationUsername.trim().lowercase(Locale.ROOT))
        else -> GuestStartRequestKind.Organic
    }

internal val DEVICE_SECRET_PATTERN = Regex("^[A-Za-z0-9_-]{43}$")

internal data class GuestSessionRecord(
    val userId: UUID,
    val subject: String,
    val username: String,
    val displayName: String,
    val deviceId: UUID,
    val deviceSecret: String,
    val origin: GuestOrigin,
    val allowedPeerId: UUID,
    val allowedPeerUsername: String,
    val allowedPeerDisplayName: String,
    val outboundCount: Int,
    val outboundCap: Int,
    val expiresAtIso: String,
    val accessToken: String,
    val accessExpiresAtIso: String,
) {
    val capReached: Boolean
        get() = outboundCount >= outboundCap

    val deviceCredential: DeviceCredential
        get() = DeviceCredential(deviceId, deviceSecret)

    fun json(): JSONObject =
        JSONObject()
            .put("formatVersion", 1)
            .put("authority", GuestProtocol.AUTHORITY)
            .put("userId", userId.toString())
            .put("subject", subject)
            .put("username", username)
            .put("displayName", displayName)
            .put("deviceId", deviceId.toString())
            .put("deviceSecret", deviceSecret)
            .put("origin", origin.wire)
            .put("allowedPeerId", allowedPeerId.toString())
            .put("allowedPeerUsername", allowedPeerUsername)
            .put("allowedPeerDisplayName", allowedPeerDisplayName)
            .put("outboundCount", outboundCount)
            .put("outboundCap", outboundCap)
            .put("expiresAtIso", expiresAtIso)
            .put("accessToken", accessToken)
            .put("accessExpiresAtIso", accessExpiresAtIso)

    fun peerProfileJson(): JSONObject =
        JSONObject()
            .put("id", allowedPeerId.toString())
            .put("username", allowedPeerUsername)
            .put("display_name", allowedPeerDisplayName)

    fun ownProfileJson(): JSONObject =
        JSONObject()
            .put("id", userId.toString())
            .put("username", username)
            .put("display_name", displayName)
            .put("is_guest", true)
            .put("guest_origin", origin.wire)
            .put("guest_allowed_peer_id", allowedPeerId.toString())
            .put("guest_outbound_count", outboundCount)
            .put("guest_outbound_cap", outboundCap)
            .put("guest_expires_at", expiresAtIso)

    companion object {
        fun parse(value: JSONObject): GuestSessionRecord {
            require(value.getInt("formatVersion") == 1)
            require(value.getString("authority") == GuestProtocol.AUTHORITY)
            val uid = UUID.fromString(value.getString("userId"))
            val subject = value.getString("subject")
            require(subject == "${GuestProtocol.SUBJECT_PREFIX}$uid")
            val secret = value.getString("deviceSecret")
            require(DEVICE_SECRET_PATTERN.matches(secret))
            val cap = value.getInt("outboundCap")
            require(cap > 0)
            val count = value.getInt("outboundCount")
            require(count >= 0)
            return GuestSessionRecord(
                userId = uid,
                subject = subject,
                username = value.getString("username"),
                displayName = value.getString("displayName"),
                deviceId = UUID.fromString(value.getString("deviceId")),
                deviceSecret = secret,
                origin = GuestOrigin.fromWire(value.getString("origin")),
                allowedPeerId = UUID.fromString(value.getString("allowedPeerId")),
                allowedPeerUsername = value.getString("allowedPeerUsername"),
                allowedPeerDisplayName = value.getString("allowedPeerDisplayName"),
                outboundCount = count,
                outboundCap = cap,
                expiresAtIso = value.getString("expiresAtIso"),
                accessToken = value.getString("accessToken"),
                accessExpiresAtIso = value.getString("accessExpiresAtIso"),
            )
        }

        fun fromCreateResponse(
            response: JSONObject,
            device: DeviceCredential,
        ): GuestSessionRecord {
            val uid = UUID.fromString(response.getString("id"))
            val deviceId = UUID.fromString(response.getString("device_id"))
            require(deviceId == device.id)
            require(response.getBoolean("is_guest"))
            val peer = response.getJSONObject("peer")
            val allowedPeerId = UUID.fromString(response.getString("guest_allowed_peer_id"))
            require(UUID.fromString(peer.getString("id")) == allowedPeerId)
            val cap = response.getInt("guest_outbound_cap")
            require(cap > 0)
            val count = response.getInt("guest_outbound_count").coerceAtLeast(0)
            return GuestSessionRecord(
                userId = uid,
                subject = "${GuestProtocol.SUBJECT_PREFIX}$uid",
                username = response.getString("username"),
                displayName = response.optString("display_name", "Guest").ifBlank { "Guest" },
                deviceId = device.id,
                deviceSecret = device.secret,
                origin = GuestOrigin.fromWire(response.getString("guest_origin")),
                allowedPeerId = allowedPeerId,
                allowedPeerUsername = peer.getString("username"),
                allowedPeerDisplayName = peer.optString("display_name", peer.getString("username")),
                outboundCount = count,
                outboundCap = cap,
                expiresAtIso = response.getString("guest_expires_at"),
                accessToken = response.getString("access_token"),
                accessExpiresAtIso = response.getString("expires_at"),
            )
        }
    }
}

/** Distinct account tier so signed-out preview (`userID == null`) is never overloaded. */
internal sealed interface AccountTier {
    data object SignedOutPreview : AccountTier

    data class Guest(val session: GuestSessionRecord) : AccountTier

    data class Full(val userId: String) : AccountTier
}

internal fun resolveAccountTier(
    userId: String?,
    guestRecord: GuestSessionRecord?,
): AccountTier =
    when {
        userId == null -> AccountTier.SignedOutPreview
        guestRecord != null && guestRecord.subject == userId -> AccountTier.Guest(guestRecord)
        else -> AccountTier.Full(userId)
    }

internal fun effectiveGuestOutboundCount(
    serverCount: Int,
    localNonFailedOutgoingCount: Int,
    cap: Int,
): Int {
    val safeCap = cap.coerceAtLeast(1)
    return maxOf(serverCount.coerceAtLeast(0), localNonFailedOutgoingCount.coerceAtLeast(0))
        .coerceAtMost(safeCap)
}

internal fun shouldShowGuestCapCard(
    isGuest: Boolean,
    serverCount: Int,
    localNonFailedOutgoingCount: Int,
    cap: Int,
    serverCapReached: Boolean,
): Boolean =
    isGuest &&
        (serverCapReached ||
            effectiveGuestOutboundCount(serverCount, localNonFailedOutgoingCount, cap) >=
                cap.coerceAtLeast(1))

internal data class GuestClaimResult(
    val id: UUID,
    val username: String,
    val displayName: String,
    val isGuest: Boolean,
    val promptAddDeveloper: Boolean,
    val claimedInPlace: Boolean,
)

internal fun parseGuestClaimResponse(
    json: JSONObject,
    expectedAccountId: UUID,
): GuestClaimResult {
    val id = UUID.fromString(json.getString("id"))
    require(id == expectedAccountId) { "Claimed account UUID mismatch" }
    val isGuest = json.getBoolean("is_guest")
    require(!isGuest) { "Claimed account is still a guest" }
    val claimedInPlace = json.getBoolean("claimed_in_place")
    require(claimedInPlace) { "Expected in-place claim confirmation" }
    val promptAddDeveloper = json.getBoolean("prompt_add_developer")
    return GuestClaimResult(
        id = id,
        username = json.getString("username"),
        displayName = json.getString("display_name"),
        isGuest = false,
        promptAddDeveloper = promptAddDeveloper,
        claimedInPlace = true,
    )
}

internal data class GuestClaimCollision(
    val workOsAccessToken: String,
    val workOsResult: JSONObject,
    val workOsUserId: String,
    val authority: IdentityAuthority,
    val displayName: String? = null,
    val username: String? = null,
    val homePublicUrl: String? = null,
)

internal sealed interface GuestStartOutcome {
    data class Started(val record: GuestSessionRecord, val peerProfileJson: JSONObject) :
        GuestStartOutcome

    data object AwaitingInviter : GuestStartOutcome

    data class InviteUnavailable(val code: String) : GuestStartOutcome

    data object GroupRequiresFullSignIn : GuestStartOutcome

    data class Failed(val code: String, val status: Int) : GuestStartOutcome
}

internal sealed interface GuestRefreshOutcome {
    data class Refreshed(
        val accessToken: String,
        val expiresAtIso: String,
        val guestExpiresAtIso: String,
    ) : GuestRefreshOutcome

    data object Expired : GuestRefreshOutcome

    data object AccountDeleted : GuestRefreshOutcome

    data class Failed(val code: String, val status: Int) : GuestRefreshOutcome
}

internal sealed interface GuestClaimOutcome {
    data class Claimed(val result: GuestClaimResult, val profileJson: JSONObject) :
        GuestClaimOutcome

    data class AlreadyExists(val collision: GuestClaimCollision) : GuestClaimOutcome

    data object Expired : GuestClaimOutcome

    data class Failed(val code: String, val status: Int) : GuestClaimOutcome
}

internal object GuestSessionStore {
    const val RECORD_NAME = "guest-session"

    fun isGuestUserId(userId: String?): Boolean =
        userId != null && userId.startsWith(GuestProtocol.SUBJECT_PREFIX)

    fun isGuestSessionRecord(record: JSONObject): Boolean =
        record.optString("authority") == GuestProtocol.AUTHORITY &&
            isGuestUserId(record.optString("userID"))

    fun buildSessionJson(
        record: GuestSessionRecord,
        nowMs: Long = System.currentTimeMillis(),
    ): JSONObject =
        JSONObject()
            .put("formatVersion", 2)
            .put("authority", GuestProtocol.AUTHORITY)
            .put("clientID", GuestProtocol.AUTHORITY)
            .put("userID", record.subject)
            .put("accessToken", record.accessToken)
            .put("refreshToken", "")
            .put("refreshedAtMs", nowMs)

    fun generateDeviceCredential(): DeviceCredential {
        val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return DeviceCredential(
            UUID.randomUUID(),
            Base64.getUrlEncoder().withoutPadding().encodeToString(random),
        )
    }

    fun load(records: PrivateRecords): GuestSessionRecord? = runCatching {
        records.read(RECORD_NAME)?.let(GuestSessionRecord::parse)
    }
        .getOrNull()

    fun save(records: PrivateRecords, record: GuestSessionRecord) {
        records.write(RECORD_NAME, record.json())
    }

    fun remove(records: PrivateRecords) {
        runCatching { records.remove(RECORD_NAME) }
    }

    fun isPersistedGuestSession(records: PrivateRecords): Boolean {
        val session = runCatching { records.read("session") }.getOrNull() ?: return false
        if (isGuestSessionRecord(session)) return true
        val guest = load(records) ?: return false
        return session.optString("userID") == guest.subject
    }

    fun loadDeviceCredential(records: PrivateRecords, expectedUserId: String): DeviceCredential? {
        val guest = load(records) ?: return null
        return if (guest.subject == expectedUserId) guest.deviceCredential else null
    }

    fun updateOutboundCount(
        records: PrivateRecords,
        expectedSubject: String,
        count: Int,
        cap: Int,
    ): GuestSessionRecord? {
        val current = load(records) ?: return null
        if (current.subject != expectedSubject) return null
        val next =
            current.copy(
                outboundCount = count.coerceAtLeast(0),
                outboundCap = if (cap > 0) cap else current.outboundCap,
            )
        save(records, next)
        return next
    }

    fun applyMeFields(
        records: PrivateRecords,
        expectedSubject: String,
        meJson: JSONObject,
    ): GuestSessionRecord? {
        if (!meJson.has("is_guest") || !meJson.optBoolean("is_guest", false)) return null
        val current = load(records) ?: return null
        if (current.subject != expectedSubject) return null
        val origin =
            meJson
                .optString("guest_origin", "")
                .takeIf { it in GuestProtocol.ORIGINS }
                ?.let {
                    GuestOrigin.fromWire(it)
                } ?: current.origin
        val allowedPeer =
            meJson
                .optString("guest_allowed_peer_id", "")
                .takeIf { it.isNotBlank() }
                ?.let { runCatching { UUID.fromString(it) }.getOrNull() } ?: current.allowedPeerId
        val next =
            current.copy(
                origin = origin,
                allowedPeerId = allowedPeer,
                outboundCount =
                    if (
                        meJson.has("guest_outbound_count") && !meJson.isNull("guest_outbound_count")
                    )
                        maxOf(
                            current.outboundCount,
                            meJson.getInt("guest_outbound_count").coerceAtLeast(0),
                        )
                    else current.outboundCount,
                outboundCap =
                    if (meJson.has("guest_outbound_cap") && !meJson.isNull("guest_outbound_cap"))
                        meJson.getInt("guest_outbound_cap").coerceAtLeast(1)
                    else current.outboundCap,
                expiresAtIso =
                    meJson.optString("guest_expires_at", "").ifBlank { current.expiresAtIso },
            )
        save(records, next)
        return next
    }
}

internal class GuestSessionApi(
    endpoint: String = co.fallsoft.vipi.transport.CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
    private val http: OkHttpClient = VipiHttpClients.apiClient,
) {
    private val bootstrapEndpointUrl: String = endpoint
    private val useDynamicHomeCell: Boolean =
        endpoint == co.fallsoft.vipi.transport.CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL
    internal val baseUrl =
        endpoint.toHttpUrl().also {
            require(
                it.encodedPath == "/" &&
                    it.query == null &&
                    it.fragment == null &&
                    it.username.isEmpty() &&
                    it.password.isEmpty()
            )
            require(
                it.isHttps || (BuildConfig.DEBUG && it.scheme == "http" && it.host == "127.0.0.1")
            )
        }

    internal fun activeBaseUrl(): okhttp3.HttpUrl =
        if (useDynamicHomeCell) {
            co.fallsoft.vipi.transport.CellRoutingStore.effectiveApiHttpUrl(bootstrapEndpointUrl)
        } else {
            baseUrl
        }

    internal val httpClient: OkHttpClient
        get() = http

    suspend fun createSession(
        requestKind: GuestStartRequestKind,
        device: DeviceCredential,
        attestationToken: String? = null,
        attestationProvider: String? = null,
        attestationChallengeId: String? = null,
    ): GuestStartOutcome {
        val body =
            buildCreateSessionBody(
                requestKind = requestKind,
                device = device,
                attestationToken = attestationToken,
                attestationProvider = attestationProvider,
                attestationChallengeId = attestationChallengeId,
            ) ?: return GuestStartOutcome.GroupRequiresFullSignIn
        val (code, json) =
            try {
                postJson(GuestProtocol.PATH_CREATE_SESSION, body, accessToken = null, device = null)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: IOException) {
                return GuestStartOutcome.Failed("service_unavailable", 0)
            }
        val error = parseErrorCode(json)
        return when {
            code == 201 -> {
                val record = GuestSessionRecord.fromCreateResponse(json, device)
                GuestStartOutcome.Started(record, json.getJSONObject("peer"))
            }
            code == 202 && json.optString("status") == "awaiting_inviter" ->
                GuestStartOutcome.AwaitingInviter
            code == 404 && error in setOf("invite_unavailable", "person_not_found") ->
                GuestStartOutcome.InviteUnavailable(error)
            else -> GuestStartOutcome.Failed(error, code)
        }
    }

    suspend fun refreshSession(record: GuestSessionRecord): GuestRefreshOutcome {
        val body = JSONObject().put("user_id", record.userId.toString().lowercase(Locale.ROOT))
        val (code, json) =
            try {
                postJson(
                    GuestProtocol.PATH_REFRESH_SESSION,
                    body,
                    accessToken = null,
                    device = record.deviceCredential,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: IOException) {
                return GuestRefreshOutcome.Failed("service_unavailable", 0)
            }
        val error = parseErrorCode(json)
        return when {
            code == 200 ->
                GuestRefreshOutcome.Refreshed(
                    accessToken = json.getString("access_token"),
                    expiresAtIso = json.getString("expires_at"),
                    guestExpiresAtIso = json.getString("guest_expires_at"),
                )
            code == 401 && error == "guest_expired" -> GuestRefreshOutcome.Expired
            code == 403 && error == "account_deleted" -> GuestRefreshOutcome.AccountDeleted
            else -> GuestRefreshOutcome.Failed(error, code)
        }
    }

    suspend fun claimAccount(
        record: GuestSessionRecord,
        workOsAccessToken: String,
        workOsResult: JSONObject,
        workOsUserId: String,
        authority: IdentityAuthority,
        displayName: String? = null,
        username: String? = null,
    ): GuestClaimOutcome {
        val body = JSONObject().put("workos_access_token", workOsAccessToken)
        displayName?.trim()?.takeIf { it.isNotEmpty() }?.let { body.put("display_name", it) }
        username?.trim()?.takeIf { it.isNotEmpty() }?.let { body.put("username", it) }
        val (code, json) =
            try {
                postJson(
                    GuestProtocol.PATH_CLAIM_ACCOUNT,
                    body,
                    accessToken = record.accessToken,
                    device = record.deviceCredential,
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: IOException) {
                return GuestClaimOutcome.Failed("service_unavailable", 0)
            }
        val error = parseErrorCode(json)
        return when {
            code == 200 ->
                GuestClaimOutcome.Claimed(
                    result = parseGuestClaimResponse(json, record.userId),
                    profileJson = json,
                )
            code == 409 &&
                error in setOf("account_already_exists", "account_exists_on_other_cell") ->
                GuestClaimOutcome.AlreadyExists(
                    GuestClaimCollision(
                        workOsAccessToken = workOsAccessToken,
                        workOsResult = workOsResult,
                        workOsUserId = workOsUserId,
                        authority = authority,
                        displayName = displayName,
                        username = username,
                        homePublicUrl =
                            co.fallsoft.vipi.transport.CellRoutingStore
                                .parseHomePublicUrlFromCellObject(json, bootstrapEndpointUrl),
                    )
                )
            code == 401 && error == "guest_expired" -> GuestClaimOutcome.Expired
            else -> GuestClaimOutcome.Failed(error, code)
        }
    }

    private suspend fun postJson(
        path: String,
        body: JSONObject,
        accessToken: String?,
        device: DeviceCredential?,
    ): Pair<Int, JSONObject> =
        withContext(Dispatchers.IO) {
            val requestBody = body.toString().toRequestBody("application/json".toMediaType())
            val builder =
                Request.Builder()
                    .url(activeBaseUrl().newBuilder().encodedPath(path).build())
                    .post(requestBody)
                    .header("Accept", "application/json")
            accessToken?.let { builder.header("Authorization", "Bearer $it") }
            device?.let {
                builder
                    .header("X-Vipi-Device-ID", it.id.toString().lowercase(Locale.ROOT))
                    .header("X-Vipi-Device-Secret", it.secret)
            }
            http.newCall(builder.build()).execute().use { response ->
                val source = response.body?.source()
                val raw =
                    if (source != null) {
                        source.request(131_073)
                        if (source.buffer.size > 131_072) throw IOException("Response too large")
                        source.readUtf8()
                    } else ""
                val json =
                    if (raw.isBlank()) JSONObject()
                    else suspendRunCatching { JSONObject(raw) }.getOrDefault(JSONObject())
                response.code to json
            }
        }

    companion object {
        internal fun buildCreateSessionBody(
            requestKind: GuestStartRequestKind,
            device: DeviceCredential,
            attestationToken: String? = null,
            attestationProvider: String? = null,
            attestationChallengeId: String? = null,
        ): JSONObject? {
            if (requestKind is GuestStartRequestKind.GroupInviteRequiresSignIn) return null
            val body =
                JSONObject()
                    .put("device_id", device.id.toString().lowercase(Locale.ROOT))
                    .put("device_secret", device.secret)
            when (requestKind) {
                is GuestStartRequestKind.InviteToken -> body.put("invite_token", requestKind.token)
                is GuestStartRequestKind.InviteUsername ->
                    body.put("invite_username", requestKind.username)
                GuestStartRequestKind.Organic -> Unit
                GuestStartRequestKind.GroupInviteRequiresSignIn -> return null
            }
            val token = attestationToken?.trim()?.takeIf { it.isNotEmpty() }
            if (token != null) {
                body.put(GuestAttestation.FIELD_ATTESTATION_TOKEN, token)
                attestationProvider
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let {
                        body.put(GuestAttestation.FIELD_ATTESTATION_PROVIDER, it)
                    }
                attestationChallengeId
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let {
                        body.put(GuestAttestation.FIELD_ATTESTATION_CHALLENGE_ID, it)
                    }
            }
            return body
        }

        internal fun parseErrorCode(json: JSONObject): String =
            (if (!json.has("error") || json.isNull("error")) null else json.opt("error") as? String)
                ?.ifBlank { null } ?: "service_unavailable"

        internal fun toServiceFailure(code: String, status: Int): ServiceFailure =
            ServiceFailure(status, code)
    }
}
