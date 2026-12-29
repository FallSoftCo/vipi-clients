package co.fallsoft.vipi.chat

import co.fallsoft.vipi.app.LaunchFeedback
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.GuestSessionStore
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsCrypto
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.HoldEducation
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.notifications.CustomSoundChannelManager
import co.fallsoft.vipi.notifications.DeferredAlertScheduler
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.transport.CellRoutingStore
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.GroupInboxProtocol
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal const val LOCAL_GROUP_PROTOCOL_VERSION_KEY = "group-protocol-version"

internal fun isPushRegistrationExplicitlyFalse(response: JSONObject): Boolean =
    response.has("push_registered") &&
        !response.isNull("push_registered") &&
        response.opt("push_registered") == false

internal fun collectProtectedAttachmentBlobs(
    store: co.fallsoft.vipi.crypto.VaultStore
): Set<String> = store.transaction {
    val protected = HashSet<String>()
    fun record(manifests: List<co.fallsoft.vipi.media.AttachmentManifest>) {
        for (manifest in manifests) {
            for (blobId in manifest.blobIds) {
                protected += "$blobId.ciphertext"
            }
        }
    }
    for (id in store.ids("draft")) {
        store.get("draft", id)?.let { raw ->
            runCatching { DraftChat.parse(raw) }.getOrNull()?.let { record(it.attachments) }
        }
    }
    for (id in store.ids("pending")) {
        store.get("outgoing", id)?.let { raw ->
            runCatching { StoredChat.parse(raw) }.getOrNull()?.let { record(it.attachments) }
        }
    }
    for (id in store.ids(VoiceDrafts.RECORD)) {
        store.get(VoiceDrafts.RECORD, id)?.let { raw ->
            runCatching {
                co.fallsoft.vipi.media.AttachmentManifest.parse(
                    JSONObject(raw.toString(Charsets.UTF_8))
                )
            }
                .getOrNull()
                ?.let { record(listOf(it)) }
        }
    }
    for (key in store.ids(GroupsStore.GROUP_QUEUED_KIND)) {
        store.get("group-message", key)?.let { raw ->
            runCatching {
                co.fallsoft.vipi.groups.GroupMessage.parse(GroupsStore.json(raw))
            }
                .getOrNull()
                ?.let { record(it.attachments) }
        }
    }
    for (key in store.ids("group-outbox")) {
        store.get("group-message", key)?.let { raw ->
            runCatching {
                co.fallsoft.vipi.groups.GroupMessage.parse(GroupsStore.json(raw))
            }
                .getOrNull()
                ?.let { record(it.attachments) }
        }
    }
    protected
}

internal fun readCachedGroupProtocolVersion(store: co.fallsoft.vipi.crypto.VaultStore): Int? =
    store.transaction {
        store
            .get("local", LOCAL_GROUP_PROTOCOL_VERSION_KEY)
            ?.toString(Charsets.UTF_8)
            ?.toIntOrNull()
    }

internal fun writeCachedGroupProtocolVersion(
    store: co.fallsoft.vipi.crypto.VaultStore,
    version: Int,
) {
    store.transaction {
        store.put(
            "local",
            LOCAL_GROUP_PROTOCOL_VERSION_KEY,
            version.toString().toByteArray(Charsets.UTF_8),
        )
    }
}

private data class PreparedAccountVault(
    val profile: ChatProfile,
    val store: MessageVault,
    val voiceDrafts: VoiceDrafts,
    val feedback: LaunchFeedback,
    val holdEducation: HoldEducation,
    val core: MessagingCore,
    val history: ConversationHistory,
    val groups: GroupsSession,
    val hasCachedGroupProtocolVersion: Boolean,
    val notificationPreviews: Boolean,
    val translationOverrides: Map<String, String>,
    val ready: Boolean,
    val contacts: Map<UUID, ChatProfile>,
    val contactFetchedAt: Map<UUID, Long>,
    val blockedPeers: Set<UUID>,
    val peersNeedingRecovery: Set<UUID>,
    val snapshot: ChatSession.ReloadedSessionSnapshot,
    val tzChangedWithQuietEnabled: Boolean = false,
)

private fun prepareAccountVaultData(
    session: ChatSession,
    value: ChatProfile,
): PreparedAccountVault {
    val store = MessageVault(session.appContext, value.id)
    var voiceDrafts: VoiceDrafts? = null
    var groupSession: GroupsSession? = null
    try {
        val createdVoiceDrafts =
            VoiceDrafts(store, AttachmentRepository(session.appContext, value.id)).also {
                voiceDrafts = it
            }
        val feedback = LaunchFeedback(store)
        val holdEducation = HoldEducation(store)
        val newCore = MessagingCore(store)
        val history = ConversationHistory(store)
        val createdGroupSession =
            session.createGroupSession(value.id, store, newCore).also { groupSession = it }
        createdGroupSession.ioDispatcher = session.ioDispatcher
        var cachedProtocolPresent = false
        readCachedGroupProtocolVersion(store)?.let { cachedProtocol ->
            createdGroupSession.serverProtocolVersion = cachedProtocol
            createdGroupSession.remoteAvailable = cachedProtocol >= 1
            cachedProtocolPresent = true
        }
        val previews = store.transaction { store.get("local", "notification-previews") != null }
        val overrides = session.sessionTranslations.readAndSyncOverrides(store)
        val isReady = store.transaction {
            store.get("local", "registered-device")?.toString(Charsets.UTF_8) ==
                newCore.device.id.toString()
        }
        val loadedContacts = store.transaction {
            store.ids("contact").associate { key ->
                val contact =
                    ChatProfile.parse(
                        JSONObject(
                            requireNotNull(store.get("contact", key)).toString(Charsets.UTF_8)
                        )
                    )
                contact.id to contact
            }
        }
        val loadedContactFetchedAt = store.transaction { loadContactFetchedAtInTransaction(store) }
        val loadedBlocked = store.transaction { store.ids("blocked").map(UUID::fromString).toSet() }
        val loadedRecovery = store.transaction {
            store.ids("peer-recovery-needed").map(UUID::fromString).toSet()
        }
        store.transaction { LocalRoutineStore.setSelfGuestInTransaction(store, session.isGuest) }
        val tzTravel =
            LocalRoutineStore.applyTimezoneTravel(
                vault = store,
                nowMs = session.effectiveServerNowMs,
            )
        session.sessionRecords.write(session.profileCacheKey, value.json())
        val snapshot = session.readSessionSnapshot(history, store, loadedBlocked)
        return PreparedAccountVault(
            profile = value,
            store = store,
            voiceDrafts = createdVoiceDrafts,
            feedback = feedback,
            holdEducation = holdEducation,
            core = newCore,
            history = history,
            groups = createdGroupSession,
            hasCachedGroupProtocolVersion = cachedProtocolPresent,
            notificationPreviews = previews,
            translationOverrides = overrides,
            ready = isReady,
            contacts = loadedContacts,
            contactFetchedAt = loadedContactFetchedAt,
            blockedPeers = loadedBlocked,
            peersNeedingRecovery = loadedRecovery,
            snapshot = snapshot,
            tzChangedWithQuietEnabled =
                tzTravel.tzChanged && tzTravel.updatedSchedule.serverQuietWindowEnabled,
        )
    } catch (error: Throwable) {
        runCatching { groupSession?.close() }
        runCatching { voiceDrafts?.close() }
        runCatching { store.close() }
        throw error
    }
}

private fun attachPreparedAccountVault(
    session: ChatSession,
    prepared: PreparedAccountVault,
    onOwnershipTransferred: () -> Unit = {},
) {
    if (session.isSessionClosed) {
        throw CancellationException("Chat session closed")
    }
    if (session.sessionVault != null) {
        prepared.groups.close()
        prepared.voiceDrafts.close()
        prepared.store.close()
        onOwnershipTransferred()
    } else {
        val store = prepared.store
        session.sessionVault = store
        session.groups = prepared.groups
        onOwnershipTransferred()
        AttachmentRepository.registerProtectedBlobsProvider(prepared.profile.id) {
            collectProtectedAttachmentBlobs(store)
        }
        session.voiceDrafts = prepared.voiceDrafts
        session.feedback = prepared.feedback
        session.holdEducation = prepared.holdEducation
        session.immersionQuota.attachSession(
            vaultStore = store,
            accountId = prepared.profile.id,
            api = session.sessionApi,
            isGuest = session.isGuest,
        )
        session.sessionCore = prepared.core
        session.sessionHistory = prepared.history
        session.hasCachedGroupProtocolVersion = prepared.hasCachedGroupProtocolVersion
        session.notificationPreviews = prepared.notificationPreviews
        session.onVaultOpened?.invoke(session)
        session.sessionTranslations.applyOverrides(prepared.translationOverrides)
        session.sessionActivity = session.createActivityEvents(store, prepared.core)
        session.ready = prepared.ready
        session.contacts = prepared.contacts
        session.contactFetchedAtMs.clear()
        session.contactFetchedAtMs.putAll(prepared.contactFetchedAt)
        session.blockedPeers = prepared.blockedPeers
        session.peersNeedingRecovery = prepared.peersNeedingRecovery
        if (prepared.tzChangedWithQuietEnabled) {
            session.pendingQuietWindowResync = true
        }
    }
    session.profile = prepared.profile
    session.needsProfile = false
    session.applySessionSnapshot(prepared.snapshot)
    session.sessionTranslations.refresh()
}

internal suspend fun <T> handoffPreparedResource(
    prepared: T,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    attach: (T, onOwnershipTransferred: () -> Unit) -> Unit,
    close: (T) -> Unit,
) {
    var ownershipTransferred = false
    try {
        withContext(mainDispatcher) {
            attach(prepared) { ownershipTransferred = true }
        }
    } finally {
        if (!ownershipTransferred) {
            close(prepared)
        }
    }
}

internal suspend fun openAccountVaultOffMain(session: ChatSession, value: ChatProfile) {
    session.ensureSessionOpen()
    check(session.profile == null || session.profile!!.id == value.id) { "Account changed" }
    session.cachedVaultLoadFailed = false
    if (session.sessionVault == null) {
        val prepared = session.vaultWork.run { prepareAccountVaultData(session, value) }
        handoffPreparedResource(
            prepared = prepared,
            attach = { valueToAttach, onTransferred ->
                attachPreparedAccountVault(session, valueToAttach, onTransferred)
            },
            close = { unused ->
                unused.groups.close()
                unused.voiceDrafts.close()
                unused.store.close()
            },
        )
    } else {
        val history = session.sessionHistory
        val store = session.sessionVault
        val blocked = session.blockedPeers
        val snapshot =
            session.vaultWork.run {
                session.sessionRecords.write(session.profileCacheKey, value.json())
                session.readSessionSnapshot(history, store, blocked)
            }
        withContext(Dispatchers.Main.immediate) {
            session.ensureSessionOpen()
            session.profile = value
            session.needsProfile = false
            session.applySessionSnapshot(snapshot)
            session.sessionTranslations.refresh()
        }
    }
}

internal fun ChatSession.openAccountVault(value: ChatProfile) {
    ensureSessionOpen()
    check(profile == null || profile!!.id == value.id) { "Account changed" }
    cachedVaultLoadFailed = false
    if (sessionVault == null) {
        val prepared = prepareAccountVaultData(this, value)
        var ownershipTransferred = false
        try {
            attachPreparedAccountVault(this, prepared) { ownershipTransferred = true }
        } finally {
            if (!ownershipTransferred) {
                prepared.groups.close()
                prepared.voiceDrafts.close()
                prepared.store.close()
            }
        }
    } else {
        profile = value
        needsProfile = false
        sessionRecords.write(profileCacheKey, value.json())
        reloadSession()
        sessionTranslations.refresh()
    }
}

private suspend fun sendSealedReadReceipts(
    session: ChatSession,
    store: MessageVault,
    activeCore: MessagingCore,
    peer: UUID,
    seenIds: List<UUID>,
): List<UUID> {
    val ackedIds = mutableListOf<UUID>()
    try {
        session.ensureSenderCertificateFor(activeCore)
        val seenSet = seenIds.toSet()
        SealedReceiptOutbox.drainPeerDeliveryReceipts(
            vault = store,
            peer = peer,
            ids = seenIds,
            isPeerBlockedOrNeedsRecovery = {
                peer in session.blockedPeers || peer in session.peersNeedingRecovery
            },
            sendAttempt = { batchIds, onHandled ->
                SealedReceiptOutbox.sendBatch(
                    vault = store,
                    core = activeCore,
                    kind = "read",
                    peer = peer,
                    ids = batchIds,
                    nowMs = session.effectiveServerNowMs,
                    certNowMs = session.certValidationNowMs,
                    post = { body ->
                        session.sessionRequest("POST", "/v1/messages", body, activeCore.device)
                    },
                    onAcknowledge = { ackIds ->
                        ackedIds.addAll(ackIds.filter { it in seenSet })
                        onHandled(ackIds)
                    },
                    onMarkPeerRecoveryNeeded = session::markPeerRecoveryNeeded,
                    onRecordStorageFault = session::recordStorageFault,
                )
            },
            removePendingIds = { staleIds -> ackedIds.addAll(staleIds.filter { it in seenSet }) },
        )
    } catch (error: CancellationException) {
        throw error
    } catch (auth: Authentication.SignInRequired) {
        throw auth
    } catch (failure: ServiceFailure) {
        if (isSessionFatalSendFailure(failure)) throw failure
        // Never fall back to plaintext /receipts and never acknowledge
        // read-pending until sealed delivery succeeds or fails terminally.
    } catch (error: Exception) {
        if (session.recordStorageFault(error)) throw error
    }
    return ackedIds
}

private fun ChatSession.createActivityEvents(store: MessageVault, initialCore: MessagingCore) =
    ChatActivityEvents(
        store,
        initialCore.journal,
        { peer ->
            ready &&
                !isSessionClosed &&
                !needsReauthentication &&
                peer !in blockedPeers &&
                peer !in peersNeedingRecovery &&
                isTrustedLive(peer)
        },
        { peer, action, payload ->
            if (action == "receipts") {
                val seenArray = payload.optJSONArray("seen")
                val checkArray = payload.optJSONArray("check") ?: JSONArray()
                val seenIds =
                    if (seenArray != null && seenArray.length() > 0) {
                        (0 until seenArray.length()).map {
                            UUID.fromString(seenArray.getString(it))
                        }
                    } else emptyList()
                val activeCore = sessionCore
                val sealedCapable =
                    activeCore != null &&
                        activeCore.hasSession(peer) &&
                        contacts[peer]?.isGuest != true
                if (seenIds.isNotEmpty() && sealedCapable) {
                    val ackedIds = sendSealedReadReceipts(this, store, activeCore, peer, seenIds)
                    val acknowledged = JSONArray(ackedIds.map(UUID::toString))
                    val read =
                        if (checkArray.length() > 0) {
                            val checkOnly =
                                JSONObject().put("seen", JSONArray()).put("check", checkArray)
                            sessionRequest(
                                    "POST",
                                    "/v1/conversations/$peer/$action",
                                    checkOnly,
                                    activeCore.device,
                                )
                                .optJSONArray("read") ?: JSONArray()
                        } else {
                            JSONArray()
                        }
                    JSONObject().put("acknowledged", acknowledged).put("read", read)
                } else {
                    sessionRequest(
                        "POST",
                        "/v1/conversations/$peer/$action",
                        payload,
                        requireNotNull(sessionCore).device,
                    )
                }
            } else {
                sessionRequest(
                    "POST",
                    "/v1/conversations/$peer/$action",
                    payload,
                    requireNotNull(sessionCore).device,
                )
            }
        },
        ::reloadSession,
    )

private fun parseOptionalInstant(raw: String): java.time.Instant? =
    raw.takeIf { it.isNotBlank() }?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }

internal suspend fun ChatSession.applyServerProfile(response: JSONObject) {
    val account = ChatProfile.parse(response)
    onboardingState = account.onboardingState
    needsIdentitySetup = account.onboardingState.requiresIdentitySetup
    openVaultMutex.withLock { openAccountVaultOffMain(this, account) }
    nextUsernameChangeAt = parseOptionalInstant(response.optString("next_username_change_at", ""))
    if (response.has("is_guest")) {
        if (response.optBoolean("is_guest", false)) {
            val updatedGuest = GuestSessionStore.applyMeFields(sessionRecords, userID, response)
            if (updatedGuest != null) {
                applyGuestRecordState(updatedGuest)
            } else {
                isGuest = true
                if (
                    response.has("guest_outbound_count") && !response.isNull("guest_outbound_count")
                ) {
                    val serverCount = response.getInt("guest_outbound_count").coerceAtLeast(0)
                    guestOutboundCount = maxOf(guestOutboundCount, serverCount)
                }
                if (response.has("guest_outbound_cap") && !response.isNull("guest_outbound_cap")) {
                    guestOutboundCap = response.getInt("guest_outbound_cap").coerceAtLeast(1)
                }
                guestCapReached = guestOutboundCount >= guestOutboundCap
            }
        } else {
            applyGuestRecordState(null)
            GuestSessionStore.remove(sessionRecords)
        }
    }
    groupProtocolChecked = true
    // A cached contact/profile or a lenient JSON string conversion cannot negotiate the wire
    // protocol.
    val protocol = response.opt("group_protocol_version")
    val protocolInt = if (isGuest) 0 else ((protocol as? Number)?.toInt() ?: 0)
    val groupSession = requireNotNull(groups)
    groupSession.serverProtocolVersion = protocolInt
    groupSession.remoteAvailable = protocolInt >= 1
    sessionVault?.let { store ->
        val guestFlag = isGuest
        vaultWork.run {
            store.transaction { LocalRoutineStore.setSelfGuestInTransaction(store, guestFlag) }
            writeCachedGroupProtocolVersion(store, protocolInt)
        }
        hasCachedGroupProtocolVersion = true
    }
    if (isPushRegistrationExplicitlyFalse(response)) {
        PushDelivery.clearPushRegistered(appContext)
        val callback = onPushRegistrationRetired
        if (callback != null) {
            callback()
        } else if (ready) {
            PushDelivery.recoverRetiredRegistration(appContext)
        }
    }
}

internal fun ChatSession.createGroupSession(
    account: UUID,
    store: MessageVault,
    currentCore: MessagingCore,
): GroupsSession {
    val local = GroupsStore(store)
    val transport =
        object : ChatTransport {
            override suspend fun request(
                method: String,
                path: String,
                body: JSONObject?,
                device: DeviceCredential?,
                query: Map<String, String>,
            ): JSONObject {
                check(groups?.remoteAvailable == true)
                return sessionRequest(method, path, body, device, query)
            }
        }
    return GroupsSession(
            account,
            GroupsAPI(transport, currentCore.device),
            local,
            GroupsCrypto(store, currentCore, local),
            preparePeer = { peer ->
                ensureSessionOpen()
                check(ready && peer !in blockedPeers && peer !in peersNeedingRecovery)
                establishPeerSession(peer)
                ensureSenderCertificateFor(currentCore)
            },
            needsIdentityReview = { it in peersNeedingRecovery },
            committed = { message ->
                enqueueDurableTranslation(ConversationRef.Group(message.group), message.renderID)
                notifyIncomingGroupMessage(message)
                sessionVault?.let { activeVault ->
                    if (!isGuest) {
                        sessionMediaScope.launch {
                            CustomSoundSyncCoordinator.hydrateGroupSoundIfNeeded(
                                chat = this@createGroupSession,
                                vault = activeVault,
                                groupId = message.group,
                            )
                        }
                    }
                }
            },
            onGroupLeft = { groupId ->
                PushDelivery.clearGroup(appContext, userID, groupId)
                MessageReminderWorker.cancelConversation(appContext, ConversationRef.Group(groupId))
                DeferredAlertScheduler.cancelForConversation(
                    appContext,
                    groupId,
                    isGroup = true,
                    accountUserId = userID,
                )
                CustomSoundChannelManager.onGroupRemoved(appContext, sessionVault, groupId)
            },
            blockedPeersProvider = { blockedPeers },
            uploadAttachment =
                sessionMediaTransport?.let { mediaTransport ->
                    { manifest ->
                        AttachmentRepository(appContext, account)
                            .ensureUploaded(
                                manifest,
                                sessionApi,
                                mediaTransport,
                                currentCore.device,
                            )
                    }
                },
            onGroupRead = { groupId -> PushDelivery.clearGroup(appContext, userID, groupId) },
            appContext = appContext,
        )
        .apply {
            accountUserId = userID
            onPeerRecoveryNeeded = { peerId ->
                peersNeedingRecovery = peersNeedingRecovery + peerId
            }
        }
}

internal suspend fun ChatSession.checkRemoteInboxProtocol(): Boolean {
    if (groupProtocolChecked || !ready || isSessionClosed) return true
    return try {
        applyServerProfile(sessionRequest("GET", "/v1/me", device = sessionCore?.device))
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: IOException) {
        if (needsReauthentication || needsDeviceRecovery) throw error
        // An unavailable capability read still permits a direct-only inbox fetch, but returns
        // false while unverified so background push schedules a durable WorkManager retry.
        false
    }
}

internal suspend fun <T> ChatSession.runHistoryOperation(
    block: (HistoryBackupStore, () -> Unit) -> T
): T =
    withContext(Dispatchers.Main.immediate) {
        ensureSessionOpen()
        check(!historyBusy && !busy) {
            "Please wait for message delivery to finish and try again"
        }
        val store = requireNotNull(sessionVault)
        historyBusy = true
        historyDone = CompletableDeferred()
        val job = currentCoroutineContext()[Job]
        try {
            // Returning from the system file picker also resumes foreground inbox sync.
            // Reserve this operation, then await that sync before opening the history.
            syncDone?.await()
            ensureSessionOpen()
            withContext(ioDispatcher) {
                block(HistoryBackupStore(store)) {
                    job?.ensureActive()
                    check(!isSessionClosed)
                }
            }
        } finally {
            historyBusy = false
            historyDone?.complete(Unit)
            historyDone = null
            if (!isSessionClosed) reloadSession()
        }
    }

internal suspend fun ChatSession.startSession() {
    if (busy || isSessionClosed) return
    busy = true
    notice = null
    recoveryNeedsSignIn = false
    var attemptedPreMeCellRefresh = false
    try {
        // Brand-new-device traveling sign-in: resolve home cell affinity BEFORE GET /v1/me,
        // PUT /v1/me, or device provisioning so the very first account call lands on home cell.
        val serviceClient = sessionApi as? ServiceClient
        if (
            serviceClient != null &&
                serviceClient.useDynamicHomeCell &&
                CellRoutingStore.getActivePinnedUrl() == null
        ) {
            attemptedPreMeCellRefresh = true
            refreshHomeCellAffinityWithGate(
                gate = cellRefreshGate,
                client = serviceClient,
                records = sessionRecords,
                device = sessionCore?.device,
                nowMonoMs = System.nanoTime() / 1_000_000L,
                shouldCommit = { !isSessionClosed },
            )
            currentCoroutineContext().ensureActive()
            if (isSessionClosed) return
        }
        val currentProfile = sessionRequest("GET", "/v1/me", device = sessionCore?.device)
        needsReauthentication = false
        reauthRequiresInteractiveSignIn = false
        applyServerProfile(currentProfile)
        provisionDeviceAndKeys()
    } catch (error: CancellationException) {
        throw error
    } catch (error: ServiceFailure) {
        if (error.code == "profile_required") needsProfile = true
        else if (isActionableSessionError(error))
            notice = ChatSession.explanation(appContext, error)
    } catch (error: Exception) {
        if (isActionableSessionError(error)) notice = ChatSession.explanation(appContext, error)
    } finally {
        busy = false
    }
    if (ready) {
        if (!attemptedPreMeCellRefresh || CellRoutingStore.getActivePinnedUrl() == null) {
            refreshHomeCellAffinityBestEffort(this)
        }
        reconcileTimezoneTravelAsync()
        synchronize()
    }
}

internal const val CELL_AFFINITY_RETRY_COOLDOWN_MS = ChatSession.PUSH_VERIFY_THROTTLE_MS

internal class CellAffinityRefreshGate(
    private val cooldownMs: Long = CELL_AFFINITY_RETRY_COOLDOWN_MS
) {
    private var inFlight = false
    private var lastAttemptMonoMs = Long.MIN_VALUE

    @Synchronized
    fun tryAcquire(nowMonoMs: Long, ignoreCooldown: Boolean = false): Boolean {
        if (inFlight) return false
        if (
            !ignoreCooldown &&
                lastAttemptMonoMs != Long.MIN_VALUE &&
                (nowMonoMs < lastAttemptMonoMs || nowMonoMs - lastAttemptMonoMs < cooldownMs)
        ) {
            return false
        }
        inFlight = true
        lastAttemptMonoMs = nowMonoMs
        return true
    }

    @Synchronized
    fun release() {
        inFlight = false
    }
}

internal suspend fun refreshHomeCellAffinityWithGate(
    gate: CellAffinityRefreshGate,
    client: ServiceClient,
    records: co.fallsoft.vipi.crypto.PrivateRecords,
    device: DeviceCredential?,
    nowMonoMs: Long,
    shouldCommit: () -> Boolean,
): Boolean {
    if (!client.useDynamicHomeCell || !shouldCommit()) return false
    if (!gate.tryAcquire(nowMonoMs)) return false
    try {
        if (shouldCommit()) {
            CellRoutingStore.refreshFromService(
                serviceClient = client,
                records = records,
                device = device,
                shouldCommit = shouldCommit,
            )
        }
        return true
    } finally {
        gate.release()
    }
}

internal fun launchHomeCellAffinityRefresh(
    scope: CoroutineScope,
    gate: CellAffinityRefreshGate,
    client: ServiceClient,
    records: co.fallsoft.vipi.crypto.PrivateRecords,
    device: DeviceCredential?,
    nowMonoMs: Long,
    isClosed: () -> Boolean,
    ignoreCooldown: Boolean = false,
): Job? {
    if (isClosed() || !client.useDynamicHomeCell) return null
    if (!gate.tryAcquire(nowMonoMs, ignoreCooldown = ignoreCooldown)) return null
    val job =
        try {
            scope.launch {
                if (!isClosed()) {
                    CellRoutingStore.refreshFromService(
                        serviceClient = client,
                        records = records,
                        device = device,
                        shouldCommit = { !isClosed() },
                    )
                }
            }
        } catch (error: Throwable) {
            gate.release()
            throw error
        }
    // Single ownership release via invokeOnCompletion avoids the double-release window where an
    // earlier slow job's finally block releases before invokeOnCompletion clears a newer job's
    // in-flight flag.
    job.invokeOnCompletion { gate.release() }
    return job
}

internal fun refreshHomeCellAffinityBestEffort(
    session: ChatSession,
    nowMonoMs: Long = System.nanoTime() / 1_000_000L,
    ignoreCooldown: Boolean = false,
) {
    val client = session.sessionApi as? ServiceClient ?: return
    launchHomeCellAffinityRefresh(
        scope = session.sessionMediaScope,
        gate = session.cellRefreshGate,
        client = client,
        records = session.sessionRecords,
        device = session.sessionCore?.device,
        nowMonoMs = nowMonoMs,
        isClosed = { session.isSessionClosed },
        ignoreCooldown = ignoreCooldown,
    )
}

internal fun isActionableSessionError(error: Exception): Boolean =
    error is Authentication.SignInRequired ||
        (error is ServiceFailure &&
            error.code in
                setOf(
                    "sign_in_required",
                    "recent_sign_in_required",
                    "device_revoked",
                    "device_replacement_confirmation_required",
                    "device_registration_conflict",
                    "account_restricted",
                    "account_suspended",
                    "account_deleted",
                    "guest_expired",
                    "guest_cap_reached",
                ))

internal suspend fun relocateHomeCellForProfileConflict(
    sessionApi: ChatTransport,
    records: co.fallsoft.vipi.crypto.PrivateRecords,
    device: DeviceCredential?,
    hint: String?,
    shouldCommit: () -> Boolean = { true },
): String? {
    val serviceClient = sessionApi as? ServiceClient
    if (serviceClient != null && !serviceClient.useDynamicHomeCell) return null
    val bootstrap =
        serviceClient?.bootstrapEndpointUrl
            ?: co.fallsoft.vipi.transport.CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL
    hint
        ?.let { CellRoutingStore.save(records, it, bootstrapBaseUrl = bootstrap) }
        ?.let {
            return it
        }
    if (serviceClient == null) return null
    return when (
        val outcome =
            CellRoutingStore.refreshFromService(
                serviceClient = serviceClient,
                records = records,
                device = device,
                shouldCommit = shouldCommit,
            )
    ) {
        is co.fallsoft.vipi.transport.CellAffinityOutcome.Pinned -> outcome.url
        is co.fallsoft.vipi.transport.CellAffinityOutcome.Unchanged -> outcome.url
        else -> null
    }
}

internal fun persistCreatedProfileHomeCellIfUnchanged(
    serviceClient: ServiceClient,
    records: co.fallsoft.vipi.crypto.PrivateRecords,
    profileJson: JSONObject,
    startRevision: Int,
    startUser: String?,
    shouldCommit: () -> Boolean,
): String? {
    if (!serviceClient.useDynamicHomeCell) return null
    val url =
        CellRoutingStore.parseHomePublicUrlFromCellObject(
            profileJson,
            serviceClient.bootstrapEndpointUrl,
        ) ?: return null
    var saved: String? = null
    serviceClient.authentication.runIfSessionUnchanged(startRevision, startUser) {
        if (shouldCommit()) {
            saved =
                CellRoutingStore.save(
                    records,
                    url,
                    bootstrapBaseUrl = serviceClient.bootstrapEndpointUrl,
                )
        }
    }
    return saved
}

internal suspend fun ChatSession.createProfileAccount(username: String, name: String) {
    if (busy || isSessionClosed) return
    busy = true
    notice = null
    lastProfileErrorCode = null
    var profileSaved = false
    var didRelocateCell = false
    try {
        while (true) {
            try {
                val serviceClient = sessionApi as? ServiceClient
                val startRevision = serviceClient?.authentication?.signInRevision
                val startUser = serviceClient?.authentication?.userID
                val createdProfile =
                    sessionRequest(
                        "PUT",
                        "/v1/me",
                        JSONObject()
                            .put("username", username.trim().lowercase())
                            .put("display_name", name),
                    )
                applyServerProfile(createdProfile)
                ensureSessionOpen()
                currentCoroutineContext().ensureActive()
                if (
                    serviceClient != null &&
                        serviceClient.useDynamicHomeCell &&
                        startRevision != null
                ) {
                    vaultWork.run {
                        persistCreatedProfileHomeCellIfUnchanged(
                            serviceClient = serviceClient,
                            records = sessionRecords,
                            profileJson = createdProfile,
                            startRevision = startRevision,
                            startUser = startUser,
                            shouldCommit = { !isSessionClosed },
                        )
                    }
                }
                profileSaved = true
                provisionDeviceAndKeys()
                break
            } catch (failure: ServiceFailure) {
                if (
                    profileSaved ||
                        didRelocateCell ||
                        failure.status != 409 ||
                        failure.code != "account_exists_on_other_cell"
                ) {
                    throw failure
                }
                didRelocateCell = true
                relocateHomeCellForProfileConflict(
                    sessionApi = sessionApi,
                    records = sessionRecords,
                    device = sessionCore?.device,
                    hint = failure.homePublicUrl,
                    shouldCommit = { !isSessionClosed },
                ) ?: throw failure
                applyServerProfile(sessionRequest("GET", "/v1/me", device = sessionCore?.device))
                profileSaved = true
                provisionDeviceAndKeys()
                break
            }
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        val normalizedFailure =
            if (!profileSaved && error is ServiceFailure) {
                when {
                    error.code == "username_taken" ||
                        (error.status == 409 && error.code == "service_unavailable") ->
                        ServiceFailure(error.status, "username_unavailable")
                    error.status == 422 && error.code == "service_unavailable" ->
                        ServiceFailure(error.status, "invalid_username")
                    else -> error
                }
            } else error
        lastProfileErrorCode = (normalizedFailure as? ServiceFailure)?.code
        notice = ChatSession.explanation(appContext, normalizedFailure)
    } finally {
        busy = false
    }
    if (ready) {
        refreshHomeCellAffinityBestEffort(
            this,
            ignoreCooldown = CellRoutingStore.getActivePinnedUrl() == null,
        )
        reconcileTimezoneTravelAsync()
        synchronize()
    }
}

internal suspend fun completeProfileIdentity(
    session: ChatSession,
    username: String,
    displayName: String,
): Boolean {
    if (session.busy || session.isSessionClosed) return false
    val trimmedName = displayName.trim()
    val normalizedUsername = username.trim().lowercase()
    session.busy = true
    session.notice = null
    session.lastProfileErrorCode = null
    var saved = false
    return try {
        val response =
            session.sessionRequest(
                "POST",
                co.fallsoft.vipi.auth.GuestProtocol.PATH_COMPLETE_IDENTITY,
                JSONObject().put("username", normalizedUsername).put("display_name", trimmedName),
            )
        saved = true
        session.applyServerProfile(response)
        if (!session.ready) session.provisionDeviceAndKeys()
        true
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (
            !saved &&
                error is ServiceFailure &&
                error.status == 409 &&
                error.code == "identity_already_completed"
        ) {
            return try {
                val refreshed =
                    session.sessionRequest("GET", "/v1/me", device = session.sessionCore?.device)
                saved = true
                session.applyServerProfile(refreshed)
                if (!session.ready) session.provisionDeviceAndKeys()
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (refreshError: Exception) {
                session.lastProfileErrorCode = (refreshError as? ServiceFailure)?.code
                session.notice = ChatSession.explanation(session.appContext, refreshError)
                false
            }
        }
        val normalizedFailure =
            if (!saved && error is ServiceFailure) {
                when {
                    error.code == "username_taken" ||
                        (error.status == 409 && error.code == "service_unavailable") ->
                        ServiceFailure(error.status, "username_unavailable")
                    error.status == 422 && error.code == "service_unavailable" ->
                        ServiceFailure(error.status, "invalid_username")
                    else -> error
                }
            } else error
        session.lastProfileErrorCode = (normalizedFailure as? ServiceFailure)?.code
        session.notice = ChatSession.explanation(session.appContext, normalizedFailure)
        false
    } finally {
        session.busy = false
        if (saved && session.ready) {
            session.reconcileTimezoneTravelAsync()
            session.synchronize()
        }
    }
}

internal suspend fun fetchUsernameAvailability(
    session: ChatSession,
    username: String,
): co.fallsoft.vipi.auth.UsernameAvailabilityResult? {
    if (session.isSessionClosed) return null
    val normalized = username.trim().lowercase().removePrefix("@")
    if (normalized.isEmpty()) return null
    return try {
        val response =
            session.sessionRequest(
                "GET",
                co.fallsoft.vipi.auth.GuestProtocol.PATH_USERNAME_AVAILABILITY,
                query = mapOf("username" to normalized),
            )
        val available = response.optBoolean("available", false)
        val reason =
            co.fallsoft.vipi.auth.UsernameAvailabilityReason.fromWire(
                response.optString("reason", if (available) "ok" else "invalid")
            )
        co.fallsoft.vipi.auth.UsernameAvailabilityResult(available, reason)
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}

internal suspend fun changeProfileDisplayName(
    session: ChatSession,
    displayName: String,
): Boolean {
    if (session.busy || session.isSessionClosed) return false
    val validation = co.fallsoft.vipi.auth.IdentityOnboardingPolicy.validateDisplayName(displayName)
    if (validation !is co.fallsoft.vipi.auth.DisplayNameValidation.Valid) {
        session.lastProfileErrorCode = "invalid_display_name"
        session.notice =
            ChatSession.explanation(session.appContext, ServiceFailure(422, "invalid_display_name"))
        return false
    }
    session.busy = true
    session.notice = null
    session.lastProfileErrorCode = null
    return try {
        val response =
            session.sessionRequest(
                "PATCH",
                co.fallsoft.vipi.auth.GuestProtocol.PATH_UPDATE_PROFILE,
                JSONObject().put("display_name", validation.normalized),
            )
        val updated = ChatProfile.parse(response)
        session.profile = updated
        session.onboardingState = updated.onboardingState
        session.needsIdentitySetup = updated.onboardingState.requiresIdentitySetup
        session.vaultWork.run {
            session.sessionRecords.write(session.profileCacheKey, updated.json())
        }
        true
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        session.lastProfileErrorCode = (error as? ServiceFailure)?.code
        session.notice = ChatSession.explanation(session.appContext, error)
        false
    } finally {
        session.busy = false
    }
}

internal suspend fun ChatSession.changeProfileUsername(username: String): Boolean {
    if (busy || isSessionClosed) return false
    busy = true
    notice = null
    lastProfileErrorCode = null
    return try {
        applyServerProfile(
            sessionRequest(
                "PATCH",
                "/v1/me/username",
                JSONObject().put("username", username.trim().lowercase()),
            )
        )
        true
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        val failure = error as? ServiceFailure
        if (failure?.code == "username_change_cooldown") {
            failure.nextChangeAt?.let {
                nextUsernameChangeAt =
                    suspendRunCatching { java.time.Instant.parse(it) }.getOrNull()
            }
        }
        lastProfileErrorCode = failure?.code
        notice = ChatSession.explanation(appContext, error)
        false
    } finally {
        busy = false
    }
}

internal fun ChatSession.lookupMessageOriginal(id: String): String? {
    if (isSessionClosed) return null
    val store = sessionVault ?: return null
    if (id.startsWith("group:")) {
        val parts = id.split(':')
        if (parts.size != 3) return null
        return runCatching {
            groups?.messageOriginal(UUID.fromString(parts[1]), UUID.fromString(parts[2]))
        }
            .getOrNull()
    }
    return store.transaction {
        store.get("incoming", id)?.let {
            StoredChat.parse(it)
                .takeIf { value ->
                    !value.features.isNonTimelineEvent &&
                        !isMediaOnlyPlaceholder(value.text, value.attachments)
                }
                ?.text
        }
            ?: store.get("outgoing", id)?.let {
                StoredChat.parse(it)
                    .takeIf { value ->
                        !value.features.isNonTimelineEvent &&
                            !isMediaOnlyPlaceholder(value.text, value.attachments)
                    }
                    ?.text
            }
            ?: store.get("draft", id)?.let {
                DraftChat.parse(it)
                    .takeIf { value ->
                        !value.features.isNonTimelineEvent &&
                            !isMediaOnlyPlaceholder(value.text, value.attachments)
                    }
                    ?.text
            }
    }
}

internal fun ChatSession.savedMessagesSequence(
    refs: List<ConversationRef>
): Sequence<ConversationTranslation.SavedMessage> = sequence {
    val index = sessionHistory ?: return@sequence
    val direct = refs.filterIsInstance<ConversationRef.Direct>().map { it.peer }
    // Newest page of each selected thread first; only 16 decrypted records
    // are retained per page, and only one old model call runs at a time.
    val cursors = direct.associateWith { null as String? }.toMutableMap()
    while (cursors.isNotEmpty()) {
        for (peer in direct) {
            if (peer !in cursors) continue
            val page = index.messages(peer, cursors[peer], limit = 16)
            if (page.size < 16) cursors.remove(peer)
            else cursors[peer] = page.minOfOrNull { it.cursor }
            for (message in page) {
                if (!message.hasMediaOnlyPlaceholder) {
                    yield(ConversationTranslation.SavedMessage(message.id.toString(), message.text))
                }
            }
        }
    }
    val groupSessions = groups
    if (groupSessions != null) {
        val groupIds = refs.filterIsInstance<ConversationRef.Group>().map { it.groupID }
        val groupCursors = groupIds.associateWith { null as String? }.toMutableMap()
        while (groupCursors.isNotEmpty()) {
            for (groupId in groupIds) {
                if (groupId !in groupCursors) continue
                val page = groupSessions.pageMessages(groupId, groupCursors[groupId], limit = 16)
                if (page.size < 16) groupCursors.remove(groupId)
                else groupCursors[groupId] = page.minOfOrNull { it.first }
                for ((_, message) in page) {
                    if (!message.features.isNonTimelineEvent && !message.hasMediaOnlyPlaceholder) {
                        yield(ConversationTranslation.SavedMessage(message.renderID, message.text))
                    }
                }
            }
        }
    }
}

internal suspend fun ChatSession.performSessionRequest(
    method: String,
    path: String,
    body: JSONObject? = null,
    device: DeviceCredential? = null,
    query: Map<String, String> = emptyMap(),
): JSONObject {
    ensureSessionOpen()
    currentCoroutineContext().ensureActive()
    return try {
        val result =
            if (
                groups?.remoteAvailable == true &&
                    device != null &&
                    GroupInboxProtocol.supports(method, path)
            ) {
                val negotiated = (groups?.serverProtocolVersion ?: 1).coerceIn(1, 2)
                sessionApi.groupInboxRequest(method, path, body, device, query, negotiated)
            } else sessionApi.request(method, path, body, device, query)
        if (method == "POST" && path == "/v1/messages") notice = null
        ensureSessionOpen()
        currentCoroutineContext().ensureActive()
        result
    } catch (error: Exception) {
        if (
            error is Authentication.GuestExpired ||
                (error is ServiceFailure && error.code == "guest_expired")
        ) {
            markGuestExpiredFromServer()
            ensureSessionOpen()
            throw error
        }
        if (error is ServiceFailure && error.code == "guest_cap_reached") {
            markGuestCapReachedFromServer()
            ensureSessionOpen()
            throw error
        }
        if (
            error is ServiceFailure &&
                error.code in
                    setOf(
                        "device_revoked",
                        "device_replacement_confirmation_required",
                        "device_registration_conflict",
                    )
        ) {
            PushDelivery.clearPosted(appContext)
            needsDeviceRecovery = true
            needsReauthentication = false
            reauthRequiresInteractiveSignIn = false
            ready = false
        }
        if (
            error is Authentication.SignInRequired ||
                error is ServiceFailure &&
                    error.code in setOf("sign_in_required", "recent_sign_in_required")
        ) {
            PushDelivery.clearPosted(appContext)
            groupProtocolChecked = false
            groups?.remoteAvailable = false
            reauthRequiresInteractiveSignIn =
                error is ServiceFailure && error.code == "recent_sign_in_required"
            if (needsDeviceRecovery) recoveryNeedsSignIn = true else needsReauthentication = true
        }
        ensureSessionOpen()
        throw error
    }
}

internal suspend fun ChatSession.tryRecoverAuthentication(
    authentication: Authentication? = (sessionApi as? ServiceClient)?.authentication
): Boolean {
    if (
        isSessionClosed ||
            !needsReauthentication ||
            needsDeviceRecovery ||
            reauthRequiresInteractiveSignIn ||
            busy ||
            syncing
    )
        return false
    val auth = authentication ?: return false
    val sessionValid =
        try {
            auth.refreshSessionIfNeeded(userID)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return false
        }
    if (!sessionValid) return false
    startSession()
    return !needsReauthentication
}
