package co.fallsoft.vipi.chat

import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.LaunchFeedback
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeviceRecovery
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.immersion.HoldEducation
import co.fallsoft.vipi.immersion.ImmersionQuotaStore
import co.fallsoft.vipi.notifications.CustomSoundChannelManager
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.notifications.DeferredAlertScheduler
import co.fallsoft.vipi.quota.QuotaErasureTrigger
import co.fallsoft.vipi.speech.PrivateSpeechCache
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

internal fun ChatSession.scheduleChatFeaturesRefresh() {
    if (isGuest) return
    val device = eventDevice() ?: return
    val now = android.os.SystemClock.elapsedRealtime()
    if (chatFeatureDevice == device.id && now < nextChatFeatureRefresh) return
    chatFeatureDevice = device.id
    nextChatFeatureRefresh = now + 5 * 60_000L
    sessionMediaScope.launch {
        try {
            val result =
                sessionRequest(
                    "PUT",
                    "/v1/devices/chat-features",
                    JSONObject().put("version", 1),
                    device,
                )
            if (result.optInt("version") == 1 && eventDevice() == device)
                nextChatFeatureRefresh =
                    android.os.SystemClock.elapsedRealtime() + 3L * 24 * 60 * 60_000
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            /* Retry on a later ordinary sync; text remains available on legacy servers. */
        }
    }
}

internal fun ChatSession.scheduleMediaRegistration() {
    if (isGuest) return
    val device = eventDevice() ?: return
    if (sessionMediaTransport == null || registeringMedia || registeredMediaDevice == device.id)
        return
    registeringMedia = true
    sessionMediaScope.launch {
        try {
            val result =
                sessionRequest(
                    "PUT",
                    "/v1/media/capability",
                    JSONObject().put("version", 1),
                    device,
                )
            if (result.optInt("version") == 1 && eventDevice() == device)
                registeredMediaDevice = device.id
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            /* Older services support text. Retry on the next session start. */
        } finally {
            registeringMedia = false
        }
    }
}

private const val KEY_INVENTORY_CHECK_INTERVAL_MS = 15L * 60_000L
private const val KEY_INVENTORY_ERROR_RETRY_MS = 60_000L

internal data class DeviceRegistrationOutcome(
    val response: JSONObject,
    val fellBackToV1: Boolean,
)

/**
 * Posts `POST /v1/devices` advertising `group_protocol_version = 2`, stripping the field and
 * retrying ONCE on HTTP `422` so v1.1.0 clients never brick against pre-v2 `extra="forbid"` relays
 * during rolling deployments.
 */
internal suspend fun postDeviceWithV1Fallback(
    body: JSONObject,
    send: suspend (JSONObject) -> JSONObject,
): DeviceRegistrationOutcome {
    val v2Body = JSONObject(body.toString()).put("group_protocol_version", 2)
    return try {
        DeviceRegistrationOutcome(send(v2Body), fellBackToV1 = false)
    } catch (failure: ServiceFailure) {
        if (failure.status == 422 && v2Body.has("group_protocol_version")) {
            val legacyBody = JSONObject(body.toString()).apply { remove("group_protocol_version") }
            DeviceRegistrationOutcome(send(legacyBody), fellBackToV1 = true)
        } else {
            throw failure
        }
    }
}

/**
 * Posts `PUT /v1/keys`, stripping `"last_resort_kem"` and retrying ONCE on HTTP `422` when talking
 * to a pre-v2 `extra="forbid"` relay during rolling deployments.
 */
internal suspend fun publishKeysWithV1Fallback(
    publication: JSONObject,
    send: suspend (JSONObject) -> JSONObject,
): JSONObject =
    try {
        send(publication)
    } catch (failure: ServiceFailure) {
        if (failure.status == 422 && publication.has("last_resort_kem")) {
            val legacyBody = JSONObject(publication.toString()).apply { remove("last_resort_kem") }
            send(legacyBody)
        } else {
            throw failure
        }
    }

internal fun shouldPublishLastResortKem(
    inventory: JSONObject,
    lastResortNeedsRotation: Boolean,
): Pair<Boolean, Boolean> {
    val serverAdvertisesField =
        inventory.has("has_last_resort_kem") && !inventory.isNull("has_last_resort_kem")
    if (!serverAdvertisesField) {
        // Pre-v2 relay omits `has_last_resort_kem`; do not loop trying to upload a v2-only field.
        return false to false
    }
    val serverHasLastResort = inventory.optBoolean("has_last_resort_kem", false)
    val needsPublish = !serverHasLastResort || lastResortNeedsRotation
    return needsPublish to !serverHasLastResort
}

internal suspend fun ChatSession.provisionDeviceAndKeys() {
    val activeCore = sessionCore ?: return
    val store = sessionVault ?: return
    if (!ready) {
        val outcome =
            postDeviceWithV1Fallback(
                JSONObject()
                    .put("device_id", activeCore.device.id)
                    .put("secret", activeCore.device.secret)
            ) { payload ->
                sessionRequest("POST", "/v1/devices", payload)
            }
        val result = outcome.response
        if (outcome.fellBackToV1) {
            groups?.let { it.serverProtocolVersion = minOf(it.serverProtocolVersion, 1) }
        }
        check(
            result.getBoolean("active") &&
                UUID.fromString(result.getString("id")) == activeCore.device.id
        )
        vaultWork.run {
            store.transaction {
                store.put(
                    "local",
                    "registered-device",
                    activeCore.device.id.toString().toByteArray(Charsets.UTF_8),
                )
            }
        }
        ensureSessionOpen()
        ready = true
        onDeviceReady?.invoke()
    }
    scheduleMediaRegistration()
    scheduleChatFeaturesRefresh()
    val nowWall = System.currentTimeMillis()
    val nowMono = SignalKeys.defaultMonoClockMs()
    val inventory = sessionRequest("GET", "/v1/keys", device = activeCore.device)
    val remaining = inventory.getInt("remaining")
    val (hasPending, spkNeedsRotation, lastResortNeedsRotation) =
        vaultWork.run {
            val pending = store.transaction { store.get("key-directory", "pending") != null }
            val spk = activeCore.keys.signedPreKeyNeedsRotation(nowWall)
            val lr = activeCore.keys.lastResortKemNeedsRotation(nowWall)
            Triple(pending, spk, lr)
        }
    val (lrNeedsPublish, forceLastResortPublish) =
        shouldPublishLastResortKem(inventory, lastResortNeedsRotation)
    if (
        hasPending ||
            remaining < SignalKeys.PREKEY_REPLENISH_THRESHOLD ||
            spkNeedsRotation ||
            lrNeedsPublish
    ) {
        val count =
            if (remaining >= SignalKeys.MAX_PREKEY_POOL) 0
            else if (remaining >= SignalKeys.DEFAULT_PREKEY_BATCH) 0
            else
                minOf(
                    SignalKeys.DEFAULT_PREKEY_BATCH,
                    SignalKeys.MAX_PREKEY_POOL - remaining,
                )
        val publication = vaultWork.run {
            activeCore.keys.publication(
                nowWall,
                count = count,
                forceLastResortPublish = forceLastResortPublish,
            )
        }
        ensureSessionOpen()
        val result =
            publishKeysWithV1Fallback(publication) { payload ->
                sessionRequest("PUT", "/v1/keys", payload, activeCore.device)
            }
        val publishedRevision = result.getInt("revision")
        vaultWork.run { activeCore.keys.published(publishedRevision) }
    }
    if (sessionCore === activeCore && ready) {
        keysProvisionedDevice = activeCore.device.id
        nextKeyInventoryCheckMonoMs = nowMono + KEY_INVENTORY_CHECK_INTERVAL_MS
        keyInventoryCheckForced = false
    }
}

internal suspend fun ChatSession.ensureKeysProvisionedIfNeeded() {
    if (!ready || isSessionClosed) return
    val active = sessionCore ?: return
    val nowWall = System.currentTimeMillis()
    val nowMono = SignalKeys.defaultMonoClockMs()
    val firstCheck = keysProvisionedDevice != active.device.id
    val due =
        firstCheck ||
            keyInventoryCheckForced ||
            nowMono >= nextKeyInventoryCheckMonoMs ||
            vaultWork.run { active.keys.signedPreKeyNeedsRotation(nowWall) }
    if (!due) return
    try {
        provisionDeviceAndKeys()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Authentication.SignInRequired) {
        throw error
    } catch (error: ServiceFailure) {
        if (
            error.code in
                setOf(
                    "device_revoked",
                    "device_replacement_confirmation_required",
                    "device_registration_conflict",
                    "sign_in_required",
                    "recent_sign_in_required",
                )
        )
            throw error
        nextKeyInventoryCheckMonoMs = nowMono + KEY_INVENTORY_ERROR_RETRY_MS
    } catch (_: Exception) {
        nextKeyInventoryCheckMonoMs = nowMono + KEY_INVENTORY_ERROR_RETRY_MS
    }
}

internal suspend fun ChatSession.runDeviceReplacement() {
    if (isSessionClosed || busy || !needsDeviceRecovery) return
    busy = true
    ready = false
    keysProvisionedDevice = null
    nextKeyInventoryCheckMonoMs = 0L
    keyInventoryCheckForced = false
    notice = null
    recoveryNeedsSignIn = false
    try {
        syncDone?.await()
        while (historyBusy) {
            historyDone?.await()
            ensureSessionOpen()
        }
        val old = requireNotNull(sessionCore)
        val store = requireNotNull(sessionVault)
        val next = vaultWork.run {
            PrivateSpeechCache.erase(appContext)
            DeviceRecovery.candidate(store, old.device)
        }
        val outcome =
            postDeviceWithV1Fallback(
                JSONObject()
                    .put("device_id", next.id)
                    .put("secret", next.secret)
                    .put("replace_active", true)
            ) { payload ->
                sessionRequest("POST", "/v1/devices", payload)
            }
        val result = outcome.response
        check(result.getBoolean("active") && UUID.fromString(result.getString("id")) == next.id)
        val (newFeedback, newHoldEducation, newCore, newGroups) =
            vaultWork.run {
                DeferredAlertScheduler.cancelAll(appContext)
                CustomSoundChannelManager.wipeAllDynamicChannels(appContext)
                CustomSoundStore.wipeAllLocalFiles(appContext)
                ImmersionQuotaStore.wipeAll(store, QuotaErasureTrigger.DEVICE_REPLACEMENT)
                DeviceRecovery.commit(store, old.device, next)
                val core = MessagingCore(store)
                val groupSession =
                    createGroupSession(store.account, store, core).also {
                        it.ioDispatcher = ioDispatcher
                    }
                Quadruple(LaunchFeedback(store), HoldEducation(store), core, groupSession)
            }
        try {
            ensureSessionOpen()
        } catch (error: Throwable) {
            newGroups.close()
            throw error
        }
        groups?.close()
        groups = null
        groupProtocolChecked = false
        feedback = newFeedback
        holdEducation = newHoldEducation
        immersionQuota.wipeForErasure(QuotaErasureTrigger.DEVICE_REPLACEMENT)
        profile?.id?.let { accountId ->
            immersionQuota.attachSession(
                vaultStore = store,
                accountId = accountId,
                api = sessionApi,
                isGuest = isGuest,
            )
        }
        sessionCore = newCore
        groups = newGroups
        ready = true
        needsDeviceRecovery = false
        onDeviceReady?.invoke()
        checkInboxProtocol()
        provisionDeviceAndKeys()
        reloadSessionAsync()
        notice = appContext.getString(R.string.device_recovery_connected_notice)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (
            error is Authentication.SignInRequired ||
                error is ServiceFailure &&
                    error.code in setOf("recent_sign_in_required", "sign_in_required")
        )
            recoveryNeedsSignIn = true
        if (
            error is ServiceFailure &&
                error.code in setOf("device_revoked", "device_registration_conflict")
        ) {
            // The pending candidate was displaced after an uncertain earlier success.
            // A further takeover needs another explicit user confirmation with a new candidate.
            val store = sessionVault
            if (store != null) {
                vaultWork.run { store.transaction { store.remove("local", "replacement-device") } }
            }
        }
        notice = ChatSession.explanation(appContext, error)
    } finally {
        busy = false
    }
    if (ready) synchronize()
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

internal suspend fun ChatSession.ensureSenderCertificateFor(activeCore: MessagingCore) {
    val certNow = certValidationNowMs
    if (vaultWork.run { activeCore.keys.cachedSenderCertificate(certNow) != null }) return
    ensureKeysProvisionedIfNeeded()
    val response =
        try {
            sessionRequest("GET", "/v1/sender-certificate", device = activeCore.device)
        } catch (error: ServiceFailure) {
            if (error.code == "prekeys_required") {
                keysProvisionedDevice = null
                provisionDeviceAndKeys()
                sessionRequest("GET", "/v1/sender-certificate", device = activeCore.device)
            } else {
                throw error
            }
        }
    val certBytes = Base64.getDecoder().decode(response.getString("certificate"))
    val expiresMs = response.getLong("expires_ms")
    val serverNowMs = ServerClock.parsePositiveOptionalLong(response, "server_now_ms")
    vaultWork.run {
        activeCore.keys.saveSenderCertificate(certBytes, expiresMs, serverNowMs = serverNowMs)
    }
}

internal suspend fun ChatSession.establishPeerSession(peer: UUID) {
    val activeCore = sessionCore ?: return
    val store = sessionVault ?: return
    val (alreadyHasSession, requestID) =
        vaultWork.run {
            if (activeCore.hasSession(peer)) return@run true to null
            val id = store.transaction {
                store.get("pending-claim", peer.toString())?.let {
                    UUID.fromString(it.toString(Charsets.UTF_8))
                }
                    ?: UUID.randomUUID().also {
                        store.put(
                            "pending-claim",
                            peer.toString(),
                            it.toString().toByteArray(Charsets.UTF_8),
                        )
                    }
            }
            false to id
        }
    if (alreadyHasSession || requestID == null) return
    try {
        val response =
            sessionRequest(
                "POST",
                "/v1/people/$peer/keys",
                JSONObject().put("request_id", requestID),
                activeCore.device,
            )
        vaultWork.run {
            activeCore.keys.establish(peer, requestID, response)
            store.transaction { store.remove("pending-claim", peer.toString()) }
        }
    } catch (error: ServiceFailure) {
        if (error.status == 410) {
            vaultWork.run { store.transaction { store.remove("pending-claim", peer.toString()) } }
        }
        throw error
    }
}

internal suspend fun ChatSession.fetchPeerRecoveryPreview(peer: UUID): SignalKeys.RecoveryPreview {
    val activeCore = sessionCore ?: throw ServiceFailure(0, "device_not_ready")
    val store = requireNotNull(sessionVault)
    check(ready && peer !in blockedPeers)
    while (historyBusy) {
        historyDone?.await()
        ensureSessionOpen()
    }
    val id = vaultWork.run {
        store.transaction {
            store.get("pending-recovery", peer.toString())?.let {
                UUID.fromString(it.toString(Charsets.UTF_8))
            }
                ?: UUID.randomUUID().also {
                    store.put("pending-recovery", peer.toString(), it.toString().toByteArray())
                }
        }
    }
    try {
        val response =
            sessionRequest(
                "POST",
                "/v1/people/$peer/keys",
                JSONObject().put("request_id", id),
                activeCore.device,
            )
        return vaultWork.run { activeCore.keys.previewRecovery(peer, id, response) }
    } catch (error: ServiceFailure) {
        if (error.status == 410 || error.code == "recipient_identity_changed") {
            vaultWork.run {
                store.transaction { store.remove("pending-recovery", peer.toString()) }
            }
        }
        throw error
    }
}

internal suspend fun ChatSession.commitPeerRecovery(compared: SignalKeys.RecoveryPreview) {
    val activeCore = sessionCore ?: throw ServiceFailure(0, "device_not_ready")
    check(ready && compared.peer !in blockedPeers)
    // Same claim replay checks that this is still the active directory device.
    val response =
        sessionRequest(
            "POST",
            "/v1/people/${compared.peer}/keys",
            JSONObject().put("request_id", compared.requestID),
            activeCore.device,
        )
    while (historyBusy) {
        historyDone?.await()
        ensureSessionOpen()
    }
    val store = requireNotNull(sessionVault)
    vaultWork.run {
        require(
            store.transaction {
                store.get("pending-recovery", compared.peer.toString())?.toString(Charsets.UTF_8)
            } == compared.requestID.toString()
        )
        activeCore.keys.confirmRecovery(compared, response)
    }
    ensureSessionOpen()
    peersNeedingRecovery = peersNeedingRecovery - compared.peer
    clearPeerNotice(compared.peer)
    notice = appContext.getString(R.string.security_encryption_updated_notice)
    groups?.let { groupSession ->
        groupSession.groups
            .filter { snap -> snap.isV2 && snap.members.any { it.id == compared.peer } }
            .forEach { snap ->
                suspendRunCatching {
                    groupSession.v2.distributeMissingSkdms(
                        group = snap,
                        blockedPeers = blockedPeers,
                        onlyTargets = setOf(compared.peer),
                    )
                }
            }
    }
    reloadSessionAsync()
    synchronize()
}
