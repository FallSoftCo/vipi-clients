package co.fallsoft.vipi.auth

import android.content.Context
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.transport.CellRoutingStore
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.GroupInboxProtocol
import co.fallsoft.vipi.transport.ServiceFailure
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Durable Fallsoft identity-link migration state machine. Records every migration step in
 * Keystore-backed [PrivateRecords] before mutating the active session so interrupted upgrades
 * resume cleanly without replaying OAuth or crossing account boundaries.
 */
internal data class IdentityLinkIntent(
    val accountID: String,
    val requestID: String,
    val oldUserID: String,
    val deviceID: String,
    val deviceSecret: String,
    val expectedSharedUser: String? = null,
) {
    fun json() =
        JSONObject()
            .put("accountID", accountID)
            .put("requestID", requestID)
            .put("oldUserID", oldUserID)
            .put("deviceID", deviceID)
            .put("deviceSecret", deviceSecret)
            .put("expectedSharedUser", expectedSharedUser)

    companion object {
        fun parse(value: JSONObject): IdentityLinkIntent {
            fun uuid(key: String) =
                value.getString(key).also { require(UUID.fromString(it).toString() == it) }
            return IdentityLinkIntent(
                uuid("accountID"),
                uuid("requestID"),
                value.getString("oldUserID").also {
                    require(it.startsWith("user_") && it.length <= 128)
                },
                uuid("deviceID"),
                value.getString("deviceSecret").also {
                    require(it.matches(Regex("[A-Za-z0-9_-]{43}")))
                },
                value
                    .optString("expectedSharedUser", "")
                    .takeIf { it.isNotEmpty() }
                    ?.also { require(it.startsWith("user_") && it.length <= 128) },
            )
        }
    }
}

internal data class IdentityLinkJournal(
    val intent: IdentityLinkIntent,
    val candidate: JSONObject,
    val verifiedProfile: JSONObject? = null,
) {
    fun json() =
        JSONObject()
            .put("linkFormatVersion", 1)
            .put("intent", intent.json())
            .put("candidate", candidate)
            .put("verifiedProfile", verifiedProfile)

    companion object {
        fun parse(value: JSONObject): IdentityLinkJournal {
            require(value.get("linkFormatVersion") == 1)
            val intent = IdentityLinkIntent.parse(value.getJSONObject("intent"))
            val candidate = value.getJSONObject("candidate")
            require(IdentityAuthority.read(candidate) == IdentityAuthority.FALLSOFT_VIPI_PRODUCTION)
            require(
                candidate.getString("userID").startsWith("user_") &&
                    candidate.getString("userID").length <= 128
            )
            require(
                candidate.getString("accessToken").length in 1..32_768 &&
                    candidate.getString("refreshToken").length in 1..16_384
            )
            require(
                intent.expectedSharedUser == null ||
                    intent.expectedSharedUser == candidate.getString("userID")
            )
            val profile = value.optJSONObject("verifiedProfile")
            if (profile != null) require(profile.getString("id") == intent.accountID)
            return IdentityLinkJournal(intent, candidate, profile)
        }
    }
}

internal fun Authentication.startFallsoftLinkFlow(
    context: Context,
    accountID: UUID,
    device: DeviceCredential,
) {
    if (busy) return
    error = null
    try {
        val current = requireNotNull(records.read("session"))
        require(
            IdentityAuthority.read(current) == IdentityAuthority.VIPI_PRODUCTION &&
                current.getString("userID") == userID
        )
        val previous = records.read("pending-identity-link")?.let(IdentityLinkJournal::parse)
        val intent =
            previous?.intent?.copy(expectedSharedUser = previous.candidate.getString("userID"))
                ?: IdentityLinkIntent(
                    accountID.toString(),
                    UUID.randomUUID().toString(),
                    current.getString("userID"),
                    device.id.toString(),
                    device.secret,
                )
        require(
            intent.accountID == accountID.toString() &&
                intent.deviceID == device.id.toString() &&
                intent.deviceSecret == device.secret &&
                intent.oldUserID == userID
        )
        // Refresh cannot satisfy the backend's recent legacy auth_time.
        // The explicit action obtains both fresh proofs in order.
        launchSignIn(
            context,
            IdentityAuthority.VIPI_PRODUCTION,
            intent.oldUserID,
            SignInProvider.EMAIL,
            sourceLink = intent,
        )
    } catch (_: Exception) {
        records.remove("pending-sign-in")
        error =
            appContextOrNull?.getString(R.string.auth_open_browser_failed)
                ?: "Could not open sign-in"
    }
}

internal suspend fun Authentication.resumePendingFallsoftLink() {
    if (busy) return
    busy = true
    error = null
    try {
        finishFallsoftLink(
            IdentityLinkJournal.parse(requireNotNull(records.read("pending-identity-link"))),
            generation,
        )
    } catch (failure: CancellationException) {
        throw failure
    } catch (_: Exception) {
        error = appContextOrNull?.getString(R.string.auth_verify_failed) ?: "Verification failed"
    } finally {
        busy = false
    }
}

internal suspend fun Authentication.finishFallsoftLink(
    journal: IdentityLinkJournal,
    started: UUID,
) {
    val current = requireNotNull(records.read("session"))
    val nextUser = journal.candidate.getString("userID")
    // Recovery after an uncertain local activation never replays OAuth.
    if (
        journal.verifiedProfile != null &&
            IdentityAuthority.read(current) == IdentityAuthority.FALLSOFT_VIPI_PRODUCTION &&
            current.getString("userID") == nextUser
    ) {
        require(records.read(profileKey(nextUser))?.getString("id") == journal.intent.accountID)
        if (started != generation) throw Authentication.SignInRequired()
        if (userID != nextUser) activateLinkedSubject(nextUser)
        removeObsoleteLegacyProfile(journal)
        records.remove("pending-identity-link")
        return
    }
    require(
        IdentityAuthority.read(current) == IdentityAuthority.VIPI_PRODUCTION &&
            current.getString("userID") == journal.intent.oldUserID &&
            userID == journal.intent.oldUserID
    )
    val device =
        DeviceCredential(UUID.fromString(journal.intent.deviceID), journal.intent.deviceSecret)
    val body =
        JSONObject()
            .put("request_id", journal.intent.requestID)
            .put("expected_account_id", journal.intent.accountID)
            .put("fallsoft_access_token", journal.candidate.getString("accessToken"))
    val receipt = postFallsoftLinkReceipt(this, journal, body, device)
    require(
        receipt.getString("request_id") == journal.intent.requestID &&
            receipt.getString("account_id") == journal.intent.accountID &&
            receipt.getString("authority_id") ==
                IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.recordID &&
            receipt.getString("authentication_subject") == nextUser &&
            receipt.getInt("binding_revision") == 1
    )
    var activeJournal = journal
    var candidateToken = activeJournal.candidate.getString("accessToken")
    if (isJwtExpiredOrExpiringSoon(candidateToken)) {
        val refreshed = refreshCandidateRecord(activeJournal.candidate)
        activeJournal = activeJournal.copy(candidate = refreshed)
        records.write("pending-identity-link", activeJournal.json())
        candidateToken = refreshed.getString("accessToken")
    }
    val profile =
        try {
            linkRequest("GET", "/v1/me", null, candidateToken, device)
        } catch (failure: ServiceFailure) {
            if (
                failure.status != 401 ||
                    failure.code in setOf("device_revoked", "recent_sign_in_required")
            )
                throw failure
            val refreshed = refreshCandidateRecord(activeJournal.candidate)
            activeJournal = activeJournal.copy(candidate = refreshed)
            records.write("pending-identity-link", activeJournal.json())
            candidateToken = refreshed.getString("accessToken")
            linkRequest("GET", "/v1/me", null, candidateToken, device)
        }
    require(profile.getString("id") == activeJournal.intent.accountID)
    if (started != generation || userID != activeJournal.intent.oldUserID)
        throw Authentication.SignInRequired()
    // Journal the successful UUID readback before any session activation.
    records.write("pending-identity-link", activeJournal.copy(verifiedProfile = profile).json())
    records.write(profileKey(nextUser), profile)
    commitLinkedSession(
        started,
        activeJournal.intent.oldUserID,
        nextUser,
        activeJournal.candidate,
    )
    removeObsoleteLegacyProfile(activeJournal)
    records.remove("pending-identity-link")
}

private suspend fun postFallsoftLinkReceipt(
    auth: Authentication,
    journal: IdentityLinkJournal,
    body: JSONObject,
    device: DeviceCredential,
): JSONObject {
    var oldToken = auth.accessToken(journal.intent.oldUserID)
    var didRelocateCell = false
    var didRefreshOldToken = false
    while (true) {
        try {
            return auth.linkRequest("POST", "/v1/identity-links/fallsoft", body, oldToken, device)
        } catch (failure: ServiceFailure) {
            if (
                !didRelocateCell &&
                    failure.status == 409 &&
                    failure.code == "account_exists_on_other_cell" &&
                    failure.homePublicUrl != null
            ) {
                didRelocateCell = true
                CellRoutingStore.save(auth.records, failure.homePublicUrl)
                continue
            }
            if (
                !didRefreshOldToken &&
                    failure.status == 401 &&
                    failure.code !in setOf("device_revoked", "recent_sign_in_required")
            ) {
                didRefreshOldToken = true
                oldToken = auth.accessToken(journal.intent.oldUserID, oldToken)
                continue
            }
            throw failure
        }
    }
}

private fun Authentication.removeObsoleteLegacyProfile(journal: IdentityLinkJournal) {
    // Stable UUID vault/storage is unchanged; only the obsolete subject
    // cache can be discarded after durable shared activation.
    if (journal.intent.oldUserID != journal.candidate.getString("userID"))
        records.remove(profileKey(journal.intent.oldUserID))
}

private fun profileKey(subject: String) =
    "profile-" +
        MessageDigest.getInstance("SHA-256")
            .digest(subject.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

private suspend fun Authentication.linkRequest(
    method: String,
    path: String,
    fields: JSONObject?,
    token: String,
    device: DeviceCredential,
): JSONObject =
    withContext(Dispatchers.IO) {
        qualificationLinkRequest?.let {
            check(BuildConfig.DEBUG)
            return@withContext it(method, path, fields, token, device)
        }
        require(path in setOf("/v1/identity-links/fallsoft", "/v1/me"))
        val body = fields?.toString()?.toRequestBody("application/json".toMediaType())
        val requestBuilder =
            Request.Builder()
                .url("${co.fallsoft.vipi.transport.CellRoutingStore.effectiveApiBaseUrl()}$path")
                .method(method, body)
                .header("Authorization", "Bearer $token")
                .header("X-Vipi-Device-ID", device.id.toString())
                .header("X-Vipi-Device-Secret", device.secret)
        if (path == "/v1/me") {
            requestBuilder.header(
                "X-Vipi-Group-Protocol",
                GroupInboxProtocol.VERSION_V2.toString(),
            )
        }
        publicHTTP.newCall(requestBuilder.build()).execute().use { response ->
            val source = requireNotNull(response.body).source()
            source.request(65_537)
            require(source.buffer.size <= 65_536)
            val raw = source.readUtf8()
            if (!response.isSuccessful) {
                val parsedError = suspendRunCatching {
                    if (raw.isBlank()) null else JSONObject(raw)
                }
                    .getOrNull()
                val errorCode =
                    (parsedError?.takeIf { it.has("error") && !it.isNull("error") }?.opt("error")
                            as? String)
                        ?.ifBlank { null } ?: "service_unavailable"
                val homePublicUrl = parsedError?.let {
                    CellRoutingStore.parseHomePublicUrlFromCellObject(it)
                }
                throw ServiceFailure(response.code, errorCode, homePublicUrl = homePublicUrl)
            }
            JSONObject(raw)
        }
    }
