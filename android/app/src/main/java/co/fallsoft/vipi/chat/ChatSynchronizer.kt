package co.fallsoft.vipi.chat

import android.content.Context
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.RetiredPeerMessage
import co.fallsoft.vipi.crypto.RoutedMessage
import co.fallsoft.vipi.crypto.VaultBusyException
import co.fallsoft.vipi.crypto.VaultSqliteDurability
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupIncoming
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.VipiMessagingService
import co.fallsoft.vipi.transport.BackgroundPushBudget
import co.fallsoft.vipi.transport.MissingCiphertextException
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.FileNotFoundException
import java.nio.file.NoSuchFileException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/*
 * ChatSynchronizer — single-flight inbox drain, receipt, and outgoing delivery loop.
 *
 * Ownership: Serializes incoming inbox decryption, unknown-sender contact resolution, direct
 * and sealed delivery receipts, draft encryption, outgoing envelope delivery, and group sync.
 * Threading/persistence: Coordinates Compose state snapshots on Main while offloading Signal
 * crypto and MessageVault transactions onto Dispatchers.IO; awaits active backup operations
 * and coalesces concurrent callers via syncAgain/syncDone.
 * Security/failure invariants: Group packets never fall through to the direct journal, retired
 * device ciphertexts are never acknowledged, blocked sealed-sender packets dequeue cleanly
 * without committing plaintext or poisoning peer identity state, and durable journal writes
 * always precede receipts.
 */
internal suspend fun ChatSession.runSynchronize(backgroundPush: Boolean = false) {
    val activeCore = sessionCore ?: return
    if (!ready || needsReauthentication || !storageFaultLatch.canRunSync()) return
    if (!backgroundPush) scheduleChatFeaturesRefresh()
    while (historyBusy) {
        historyDone?.await()
        ensureSessionOpen()
    }
    val acquired =
        awaitSyncSlotForFullSync(
            isSyncing = { syncing },
            isCallCancelActive = { callCancelFastPathActive },
            requestSyncAgain = { syncAgain = true },
            awaitDone = { syncDone?.await() },
            onAfterCallCancelWait = {
                ensureSessionOpen()
                ready && !needsReauthentication && storageFaultLatch.canRunSync()
            },
        )
    if (!acquired) return
    syncing = true
    lastSyncComplete = false
    var completed = true
    val myDone = CompletableDeferred<Unit>()
    syncDone = myDone
    try {
        if (!backgroundPush) ensureKeysProvisionedIfNeeded()
        do {
            syncAgain = false
            completed = runBudgetedSynchronizeCycle(this, activeCore, backgroundPush)
        } while (syncAgain && storageFaultLatch.canScheduleAutoRetry())
        lastSyncComplete = completed
        if (
            completed &&
                !needsDeviceRecovery &&
                !needsReauthentication &&
                storageFaultLatch.canScheduleAutoRetry()
        ) {
            notice = null
            pendingRetryAttempts = 0
            pendingRetryJob?.cancel()
            pendingRetryJob = null
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (!recordStorageFault(error) && isActionableGlobalNoticeError(error)) {
            notice = ChatSession.explanation(appContext, error)
        }
    } finally {
        finishSynchronizePass(this, activeCore, myDone, backgroundPush)
    }
}

private suspend fun finishSynchronizePass(
    session: ChatSession,
    activeCore: MessagingCore,
    myDone: CompletableDeferred<Unit>,
    backgroundPush: Boolean,
) {
    try {
        withContext(NonCancellable) {
            if (!session.isSessionClosed && session.storageFaultLatch.canRunSync()) {
                session.reconcileDueDeferredReleases(postNotifications = false)
                session.syncDeferredAlertsFromVault()
                reloadSessionWithBusyRetry(session)
            }
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        session.lastSyncComplete = false
        val isStorageFault = session.recordStorageFault(error)
        if (
            !session.isSessionClosed &&
                !isStorageFault &&
                session.storageFaultLatch.canScheduleAutoRetry() &&
                !isTransientSqliteBusy(error)
        ) {
            session.notice = session.appContext.getString(R.string.chat_conversations_open_failed)
        }
    } finally {
        session.syncing = false
        if (session.syncDone === myDone) session.syncDone = null
        myDone.complete(Unit)
    }
    if (
        !backgroundPush &&
            !session.lastSyncComplete &&
            !session.isSessionClosed &&
            session.ready &&
            !session.needsReauthentication &&
            !session.needsDeviceRecovery &&
            session.storageFaultLatch.canScheduleAutoRetry()
    ) {
        schedulePendingOutboxRetryIfNeeded(session, activeCore)
    }
}

private val PENDING_OUTBOX_RETRY_DELAYS_MS = longArrayOf(3_000L, 8_000L, 15_000L, 30_000L, 60_000L)

private suspend fun runBudgetedSynchronizeCycle(
    session: ChatSession,
    activeCore: MessagingCore,
    backgroundPush: Boolean,
): Boolean {
    val needsBudget = backgroundPush && currentCoroutineContext()[BackgroundPushBudget] == null
    return if (needsBudget) {
        withContext(BackgroundPushBudget.forFastPath(VipiMessagingService.FAST_PATH_TIMEOUT_MS)) {
            runSynchronizeCycle(session, activeCore, backgroundPush = true)
        }
    } else {
        runSynchronizeCycle(session, activeCore, backgroundPush)
    }
}

private suspend fun runSynchronizeCycle(
    session: ChatSession,
    activeCore: MessagingCore,
    backgroundPush: Boolean,
): Boolean {
    var completed = true
    currentCoroutineContext().ensureActive()
    if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
    val unknownSenders = linkedSetOf<UUID>()
    // Flush any previously committed direct receipts before re-fetching the server queue
    // so already-ratcheted envelopes are dequeued first.
    if (!session.acknowledgeDirectReceipts(activeCore)) completed = false
    if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
    var drained = session.drainInboxPages(activeCore, unknownSenders)
    if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
    if (
        !drained && backgroundPush && !session.needsReauthentication && !session.needsDeviceRecovery
    ) {
        delay(400L)
        drained = session.drainInboxPages(activeCore, unknownSenders)
        if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
    }
    if (!drained) completed = false
    // Signal-grade receipt fast path: flush coalesced sealed delivery receipts immediately after
    // draining the inbox so ✓ -> ✓✓ lands on the wire BEFORE slower profile/group/ack work.
    if (!session.sendSealedDeliveryReceipts(activeCore)) completed = false
    if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
    if (backgroundPush) {
        session.resolveUnknownSenders(activeCore, unknownSenders, includeBackfill = false)
        if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
    }
    if (!session.acknowledgeDirectReceipts(activeCore)) completed = false
    if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
    return runRemainingSynchronizeSteps(
        session,
        activeCore,
        backgroundPush,
        completed,
        unknownSenders,
    )
}

private suspend fun runRemainingSynchronizeSteps(
    session: ChatSession,
    activeCore: MessagingCore,
    backgroundPush: Boolean,
    initialCompleted: Boolean,
    unknownSenders: Set<UUID>,
): Boolean {
    var completed = initialCompleted
    if (backgroundPush) {
        // On cold Doze FCM wakes, sync incoming groups right after direct inbox drain so
        // notifications can post immediately even if later outbox/key work times out.
        if (!session.synchronizeGroupsAndReceipts(activeCore, force = true)) completed = false
        if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
        if (!session.encryptPendingDrafts(activeCore)) completed = false
        if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
        if (!session.deliverPendingEnvelopes(activeCore)) completed = false
        if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
        if (session.keyInventoryCheckForced) session.ensureKeysProvisionedIfNeeded()
        return completed
    }
    if (session.keyInventoryCheckForced) session.ensureKeysProvisionedIfNeeded()
    if (!session.encryptPendingDrafts(activeCore)) completed = false
    if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
    if (!session.deliverPendingEnvelopes(activeCore)) completed = false
    if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
    if (!session.synchronizeGroupsAndReceipts(activeCore, force = false)) completed = false
    if (!session.storageFaultLatch.canScheduleAutoRetry()) return false
    // Run foreground unknown-sender backfill after group sync so newly synced GV2 members and
    // persisted thread peers from this cycle resolve on the very first open.
    session.resolveUnknownSenders(activeCore, unknownSenders, includeBackfill = true)
    if (!session.isGuest && !session.needsDeviceRecovery && !session.needsReauthentication) {
        co.fallsoft.vipi.broadcasts.BroadcastsLocalStore.activeInstanceOrNull()?.let { store ->
            CircleBroadcastPublisher.syncIncoming(
                chat = session,
                store = store,
                force = false,
            )
        }
    }
    return completed
}

private fun shouldSkipSealedReceipt(session: ChatSession, peer: UUID): Boolean =
    peer in session.blockedPeers ||
        peer in session.peersNeedingRecovery ||
        session.contacts[peer]?.isGuest == true

private suspend fun schedulePendingOutboxRetryIfNeeded(
    session: ChatSession,
    activeCore: MessagingCore,
) {
    if (session.pendingRetryJob?.isActive == true) return
    if (!session.storageFaultLatch.canScheduleAutoRetry()) return
    val attempt = session.pendingRetryAttempts
    val nowMs = session.effectiveServerNowMs
    val pendingSealed =
        withContext(Dispatchers.IO) { activeCore.journal.pendingSealedDeliveryReceipts() }
    val hasPendingSealedReceipts =
        pendingSealed.keys.any { peer ->
            !shouldSkipSealedReceipt(session, peer) && session.isTrustedLive(peer)
        }
    val hasPendingWork =
        hasPendingSealedReceipts ||
            withContext(Dispatchers.IO) {
                activeCore.journal.pendingDrafts(nowMs).isNotEmpty() ||
                    activeCore.journal.pending(nowMs).isNotEmpty() ||
                    session.groups?.hasQueuedMessages() == true
            }
    if (
        !hasPendingWork ||
            session.isSessionClosed ||
            !session.storageFaultLatch.canScheduleAutoRetry()
    ) {
        return
    }
    PushDelivery.requestOutboxDrain(session.appContext)
    val delayMs =
        PENDING_OUTBOX_RETRY_DELAYS_MS[
            attempt.coerceAtMost(PENDING_OUTBOX_RETRY_DELAYS_MS.lastIndex)]
    session.pendingRetryAttempts = attempt + 1
    session.pendingRetryJob =
        session.sessionMediaScope.launch {
            delay(delayMs)
            if (
                !session.isSessionClosed &&
                    session.ready &&
                    !session.needsReauthentication &&
                    !session.needsDeviceRecovery &&
                    session.storageFaultLatch.canScheduleAutoRetry()
            ) {
                session.synchronize()
            }
        }
}

internal data class CallCancelDrainResult(
    val drained: Boolean,
    val unknownSenders: Set<UUID>,
)

internal suspend fun awaitSyncSlotForFullSync(
    isSyncing: () -> Boolean,
    isCallCancelActive: () -> Boolean,
    requestSyncAgain: () -> Unit,
    awaitDone: suspend () -> Unit,
    onAfterCallCancelWait: () -> Boolean,
): Boolean {
    while (isSyncing()) {
        if (!isCallCancelActive()) {
            requestSyncAgain()
            awaitDone()
            return false
        }
        awaitDone()
        if (!onAfterCallCancelWait()) return false
    }
    return true
}

internal suspend fun runCallCancelFastPath(session: ChatSession): CallCancelDrainResult {
    val activeCore = session.sessionCore ?: return CallCancelDrainResult(false, emptySet())
    if (!session.ready || session.needsReauthentication || !session.storageFaultLatch.canRunSync())
        return CallCancelDrainResult(false, emptySet())
    while (session.historyBusy) {
        session.historyDone?.await()
        session.ensureSessionOpen()
    }
    if (session.syncing) {
        session.syncDone?.await()
        session.ensureSessionOpen()
    }
    if (
        session.syncing ||
            !session.ready ||
            session.needsReauthentication ||
            !session.storageFaultLatch.canRunSync()
    ) {
        return CallCancelDrainResult(false, emptySet())
    }
    session.syncing = true
    session.callCancelFastPathActive = true
    val myDone = CompletableDeferred<Unit>()
    session.syncDone = myDone
    val unknownSenders = linkedSetOf<UUID>()
    return try {
        val budgetContext =
            if (currentCoroutineContext()[BackgroundPushBudget] == null) {
                BackgroundPushBudget.forFastPath(VipiMessagingService.FAST_PATH_TIMEOUT_MS)
            } else {
                kotlin.coroutines.EmptyCoroutineContext
            }
        val drained =
            withContext(budgetContext) {
                session.drainInboxPages(activeCore, unknownSenders, skipGroupPackets = true)
            }
        CallCancelDrainResult(
            drained = drained && session.storageFaultLatch.canScheduleAutoRetry(),
            unknownSenders = unknownSenders.toSet(),
        )
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        session.recordStorageFault(error)
        CallCancelDrainResult(false, unknownSenders.toSet())
    } finally {
        session.callCancelFastPathActive = false
        session.syncing = false
        if (session.syncDone === myDone) session.syncDone = null
        myDone.complete(Unit)
    }
}

internal suspend fun resolveCallCancelUnknownSenders(
    session: ChatSession,
    unknownSenders: Set<UUID>,
) {
    if (unknownSenders.isEmpty()) return
    val activeCore = session.sessionCore ?: return
    if (
        !session.ready ||
            session.isSessionClosed ||
            !session.storageFaultLatch.canScheduleAutoRetry()
    ) {
        return
    }
    val budgetContext =
        if (currentCoroutineContext()[BackgroundPushBudget] == null) {
            BackgroundPushBudget.forFastPath(VipiMessagingService.FAST_PATH_TIMEOUT_MS)
        } else {
            kotlin.coroutines.EmptyCoroutineContext
        }
    withContext(budgetContext) {
        session.resolveUnknownSenders(activeCore, unknownSenders, includeBackfill = false)
    }
}

private suspend fun ChatSession.drainInboxPages(
    activeCore: MessagingCore,
    unknownSenders: LinkedHashSet<UUID>,
    skipGroupPackets: Boolean = false,
): Boolean {
    var completed = true
    var cursor: String? = null
    val seenCursors = mutableSetOf<String>()
    // Queue capacity is 10,000; restart at its beginning next sync
    // so transient decryption failures can recover.
    for (page in 0 until 100) {
        currentCoroutineContext().ensureActive()
        val result =
            try {
                sessionRequest(
                    "GET",
                    "/v1/messages/pending",
                    device = activeCore.device,
                    query = cursor?.let { mapOf("after" to it) } ?: emptyMap(),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Authentication.SignInRequired) {
                throw error
            } catch (error: ServiceFailure) {
                if (isSessionFatalSendFailure(error)) throw error
                completed = false
                break
            } catch (_: Exception) {
                completed = false
                break
            }
        val inbox = result.getJSONArray("messages")
        if (result.has("invitations_revision") && !result.isNull("invitations_revision")) {
            val invRev = result.optLong("invitations_revision", -1L)
            if (invRev >= 0L) observeInvitationsRevision(invRev)
        }
        val pageCallSignals = ArrayList<Pair<UUID, CallSignalPayload>>()
        for (index in 0 until inbox.length()) {
            val raw = inbox.getJSONObject(index)
            try {
                if (GroupIncoming.hasContext(raw)) {
                    if (!skipGroupPackets) handleGroupPacket(raw, unknownSenders)
                    continue
                }
                handleDirectPacket(activeCore, raw, unknownSenders, pageCallSignals)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (recordStorageFault(error)) return false
                if (error is RetiredPeerMessage)
                    continue // Never acknowledge unread ciphertext from an
                // explicitly retired device.
                if (acknowledgeDuplicateProtocolMessage(this, raw, error)) continue
                completed = false
                recordInboxDecryptFailure(this, raw, error)
            }
        }
        if (pageCallSignals.isNotEmpty()) {
            dispatchBatchedCallSignals(pageCallSignals)
        }
        if (!result.has("next_cursor") || result.isNull("next_cursor")) break
        val next = result.getString("next_cursor")
        if (!seenCursors.add(next)) throw ServiceFailure(0, "invalid_inbox_cursor")
        cursor = next
    }
    return completed
}

private suspend fun ChatSession.handleGroupPacket(
    raw: JSONObject,
    unknownSenders: LinkedHashSet<UUID>,
) {
    // A group packet never falls through to the direct journal.
    val controller = groups?.takeIf { it.remoteAvailable } ?: return
    val accountId = requireNotNull(profile).id
    val store = requireNotNull(sessionVault)
    val incoming = GroupIncoming.parse(raw, accountId)
    require(incoming.kind in setOf("message", "control", "skdm"))
    val sender = incoming.routed.envelope.sender
    if (incoming.kind == "skdm") {
        controller.receiveSkdm(incoming)
        queueUnknownSenderIfEligible(this, unknownSenders, sender)
        return
    }
    val changedRoute =
        withContext(Dispatchers.IO) {
            store.transaction {
                val savedDevice =
                    store.get("peer-device", sender.toString())?.toString(Charsets.UTF_8)
                store.get("identity", "$sender/1") != null &&
                    savedDevice != null &&
                    savedDevice != incoming.routed.senderDevice.toString()
            }
        }
    if (changedRoute) markPeerRecoveryNeeded(sender)
    if (incoming.kind == "control") {
        withContext(Dispatchers.IO) { controller.receiveControl(incoming) }
    } else {
        withContext(Dispatchers.IO) { controller.receive(incoming) }
    }
    queueUnknownSenderIfEligible(this, unknownSenders, sender)
}

private suspend fun ChatSession.handleDirectPacket(
    activeCore: MessagingCore,
    raw: JSONObject,
    unknownSenders: LinkedHashSet<UUID>,
    pageCallSignals: MutableList<Pair<UUID, CallSignalPayload>>,
) {
    val blockedSnapshot = blockedPeers
    if (raw.has("sender_id") && !raw.isNull("sender_id")) {
        val rawSender = UUID.fromString(raw.getString("sender_id"))
        if (rawSender in blockedSnapshot) return
    }
    val msgId = UUID.fromString(raw.getString("id"))
    val accountId = requireNotNull(profile).id
    val store = requireNotNull(sessionVault)
    val cipherType = raw.optInt("cipher_type", 0)
    val (duplicate, establishedNewSession, outcome) =
        withContext(Dispatchers.IO) {
            receiveDirectPacketInVault(
                store = store,
                activeCore = activeCore,
                raw = raw,
                accountId = accountId,
                msgId = msgId,
                cipherType = cipherType,
                nowMs = effectiveServerNowMs,
                certNowMs = certValidationNowMs,
                blockedSnapshot = blockedSnapshot,
            )
        }
    if (establishedNewSession) keyInventoryCheckForced = true
    if (outcome.isReceipt || outcome.droppedBlocked) return
    val received = requireNotNull(outcome.chat)
    received.features.callSignal?.let { signal ->
        if (!duplicate) pageCallSignals += outcome.sender to signal
        return
    }
    cancelTerminalCallMeReminderIfNeeded(appContext, outcome.sender, received.features)
    if (received.features.isNonTimelineEvent) return
    if (!duplicate) sessionActivity?.remoteTyping(outcome.sender, false)
    if (!duplicate && outcome.sender !in acceptedPeers && outcome.sender !in blockedPeers) {
        val isRequest =
            withContext(Dispatchers.IO) { MessageRequests.isMessageRequest(store, outcome.sender) }
        if (isRequest) {
            pendingRequestPeers = pendingRequestPeers + outcome.sender
        }
    }
    if (!duplicate) {
        val msgIdStr = received.envelope.id.toString()
        val isHeld =
            withContext(Dispatchers.IO) {
                store.transaction {
                    EtiquetteHoldStore.isMessageHeldInTransaction(
                        store,
                        outcome.sender,
                        isGroup = false,
                        messageId = received.envelope.id,
                    )
                }
            }
        enqueueDurableTranslation(ConversationRef.Direct(outcome.sender), msgIdStr)
        notifyNewMessage(
            outcome.sender,
            msgIdStr,
            received.text,
            !isHeld,
            received.attachments,
            received.silent,
        )
        if (
            !isGuest &&
                outcome.sender in acceptedPeers &&
                outcome.sender !in blockedPeers &&
                outcome.sender !in peersNeedingRecovery
        ) {
            val senderPeer = outcome.sender
            sessionMediaScope.launch {
                CustomSoundSyncCoordinator.hydrateDirectPeerSoundsIfNeeded(
                    chat = this@handleDirectPacket,
                    vault = store,
                    peer = senderPeer,
                )
            }
        }
    }
    queueUnknownSenderIfEligible(this, unknownSenders, outcome.sender)
}

internal fun detectNewSessionForReceive(
    dup: Boolean,
    cipherType: Int,
    establishedNewSession: Boolean,
): Boolean = !dup && (cipherType == 3 || (cipherType == 4 && establishedNewSession))

private fun receiveDirectPacketInVault(
    store: VaultStore,
    activeCore: MessagingCore,
    raw: JSONObject,
    accountId: UUID,
    msgId: UUID,
    cipherType: Int,
    nowMs: Long,
    certNowMs: Long,
    blockedSnapshot: Set<UUID>,
): Triple<Boolean, Boolean, MessagingCore.ReceivedOutcome> {
    val dup = store.transaction {
        store.get("incoming", msgId.toString()) != null ||
            store.get("sealed-receipt-handled", msgId.toString()) != null ||
            store.get("sealed-blocked-handled", msgId.toString()) != null
    }
    val receivedOutcome =
        activeCore.receiveIncoming(raw, accountId, nowMs, certNowMs) { it in blockedSnapshot }
    val newSession =
        detectNewSessionForReceive(dup, cipherType, receivedOutcome.establishedNewSession)
    return Triple(dup, newSession, receivedOutcome)
}

internal fun filterCancelledCallSignals(
    signals: List<Pair<UUID, CallSignalPayload>>,
    activeCallKey: Pair<UUID, String>?,
): List<Pair<UUID, CallSignalPayload>> {
    val cancelledKeys =
        signals
            .asSequence()
            .filter { (_, signal) ->
                signal.type == CallSignalType.HANGUP || signal.type == CallSignalType.BUSY
            }
            .mapTo(HashSet()) { (peer, signal) -> peer to signal.callId }
    if (cancelledKeys.isEmpty()) return signals
    return signals.filter { (peer, signal) ->
        val key = peer to signal.callId
        key !in cancelledKeys || key == activeCallKey
    }
}

internal fun shouldClearNotificationForIncomingSignal(
    accepted: Boolean,
    signal: CallSignalPayload,
    peerAllowed: Boolean,
    nowMs: Long,
): Boolean {
    if (signal.type != CallSignalType.HANGUP && signal.type != CallSignalType.BUSY) return false
    if (accepted) return true
    return peerAllowed &&
        CallSignalBuffer.isSignalFresh(signal.sentAtMs, nowMs, CallSignalBuffer.TOMBSTONE_TTL_MS)
}

private fun ChatSession.dispatchBatchedCallSignals(signals: List<Pair<UUID, CallSignalPayload>>) {
    val controller = VoiceCallController.ensureInitialized(appContext)
    val activeKey =
        controller.activeCall
            ?.takeIf { it.sessionState.isActiveSession }
            ?.let { it.peer to it.callId }
    val filtered = filterCancelledCallSignals(signals, activeKey)
    val nowMs = effectiveServerNowMs
    val bridge by lazy(LazyThreadSafetyMode.NONE) { createCallSignalingBridge() }
    for ((peer, signal) in filtered) {
        val accepted = controller.onIncomingSignal(this, peer, signal, nowMs)
        val silencedBySanctuary =
            VoiceCallSanctuaryGate.isIncomingCallSilenced(appContext, peer, nowMs)
        if (
            accepted &&
                !silencedBySanctuary &&
                signal.type == CallSignalType.OFFER &&
                signal.isAcceptableAt(nowMs)
        ) {
            PushDelivery.notifyIncomingCall(
                context = appContext,
                account = userID,
                callId = signal.callId,
                callerName = name(peer),
                notificationPreviews = notificationPreviews,
                callerPeer = peer,
            )
        } else if (signal.type == CallSignalType.HANGUP || signal.type == CallSignalType.BUSY) {
            val peerAllowed =
                accepted || evaluatePeerVoiceCallGate(bridge, peer) == CallTrustGateResult.ALLOWED
            if (shouldClearNotificationForIncomingSignal(accepted, signal, peerAllowed, nowMs)) {
                PushDelivery.clearIncomingCall(appContext, signal.callId, peer = peer)
            }
        }
    }
}

internal const val UNKNOWN_SENDER_BATCH_LIMIT = 20
internal const val UNKNOWN_SENDER_MAX_BACKFILL_CHUNKS = 25
internal const val UNKNOWN_SENDER_RETRY_COOLDOWN_MS = 300_000L
internal const val UNKNOWN_SENDER_NOT_FOUND_COOLDOWN_MS = 3_600_000L

internal data class UnknownSenderBatchOutcome(
    val attempted: Int,
    val resolved: Int,
    val haltedByTransientError: Boolean,
)

internal data class UnknownSenderBackfillRequest(
    val directInboxSenders: Set<UUID>,
    val threadPeers: Iterable<UUID>,
    val knownGroupPeers: Iterable<UUID>,
    val ownAccountId: UUID?,
    val blockedPeers: Set<UUID>,
    val includeBackfill: Boolean,
    val limit: Int = UNKNOWN_SENDER_BATCH_LIMIT,
    val maxChunks: Int = if (includeBackfill) UNKNOWN_SENDER_MAX_BACKFILL_CHUNKS else 1,
)

private fun monotonicNowMs(): Long = System.nanoTime() / 1_000_000L

private fun queueUnknownSenderIfEligible(
    session: ChatSession,
    unknownSenders: LinkedHashSet<UUID>,
    sender: UUID,
    nowMs: Long = monotonicNowMs(),
    wallClockNowMs: Long = System.currentTimeMillis(),
) {
    if (unknownSenders.size >= UNKNOWN_SENDER_BATCH_LIMIT) return
    if (sender == session.profile?.id || sender in session.blockedPeers) return
    val existing = session.contacts[sender]
    if (
        existing != null &&
            !(existing.isGuest &&
                isPeerContactStaleForRefresh(
                    existing,
                    session.contactFetchedAtMs[sender],
                    wallClockNowMs,
                ))
    ) {
        return
    }
    val retryAt = session.nameLookupAfterMs[sender]
    if (retryAt != null && nowMs < retryAt) return
    unknownSenders.add(sender)
}

internal fun selectUnknownSenderCandidates(
    directInboxSenders: Set<UUID>,
    threadPeers: Iterable<UUID>,
    knownGroupPeers: Iterable<UUID>,
    ownAccountId: UUID?,
    contacts: Map<UUID, ChatProfile>,
    blockedPeers: Set<UUID>,
    lookupAfterMs: Map<UUID, Long>,
    nowMs: Long,
    includeBackfill: Boolean,
    limit: Int = UNKNOWN_SENDER_BATCH_LIMIT,
): List<UUID> {
    val ordered = LinkedHashSet<UUID>()
    fun tryAdd(peer: UUID) {
        if (ordered.size >= limit) return
        if (peer == ownAccountId || peer in contacts || peer in blockedPeers) return
        val retryAt = lookupAfterMs[peer]
        if (retryAt != null && nowMs < retryAt) return
        ordered.add(peer)
    }
    for (peer in directInboxSenders) tryAdd(peer)
    if (includeBackfill && ordered.size < limit) {
        for (peer in threadPeers) tryAdd(peer)
        for (peer in knownGroupPeers) tryAdd(peer)
    }
    return ordered.toList()
}

internal fun selectStaleContactCandidates(
    threadPeers: Iterable<UUID>,
    knownGroupPeers: Iterable<UUID>,
    ownAccountId: UUID?,
    contacts: Map<UUID, ChatProfile>,
    blockedPeers: Set<UUID>,
    lookupAfterMs: Map<UUID, Long>,
    nowMs: Long,
    contactFetchedAtMs: Map<UUID, Long>,
    staleWallClockNowMs: Long,
    limit: Int,
): List<UUID> {
    if (limit <= 0 || staleWallClockNowMs <= 0L) return emptyList()
    val ordered = LinkedHashSet<UUID>()
    fun tryAdd(peer: UUID) {
        if (ordered.size >= limit) return
        if (peer == ownAccountId || peer !in contacts || peer in blockedPeers) return
        val retryAt = lookupAfterMs[peer]
        if (retryAt != null && nowMs < retryAt) return
        if (
            isPeerContactStaleForRefresh(
                contacts[peer],
                contactFetchedAtMs[peer],
                staleWallClockNowMs,
            )
        ) {
            ordered.add(peer)
        }
    }
    for (peer in threadPeers) tryAdd(peer)
    for (peer in knownGroupPeers) tryAdd(peer)
    for (peer in contacts.keys) tryAdd(peer)
    return ordered.toList()
}

internal suspend fun resolveUnknownSenderBatch(
    candidates: List<UUID>,
    ownAccountId: UUID?,
    lookupAfterMs: MutableMap<UUID, Long>,
    nowMs: Long,
    fetchProfile: suspend (UUID) -> ChatProfile,
    saveContact: suspend (UUID, ChatProfile) -> Unit,
    onStorageFault: (Exception) -> Boolean = { false },
): UnknownSenderBatchOutcome {
    var attempted = 0
    var resolved = 0
    var halted = false
    for (peer in candidates) {
        attempted++
        lookupAfterMs[peer] = nowMs + UNKNOWN_SENDER_RETRY_COOLDOWN_MS
        try {
            val value = fetchProfile(peer)
            require(value.id == peer && value.id != ownAccountId)
            saveContact(peer, value)
            lookupAfterMs.remove(peer)
            resolved++
        } catch (error: CancellationException) {
            lookupAfterMs.remove(peer)
            throw error
        } catch (error: ServiceFailure) {
            if (error.status == 404) {
                lookupAfterMs[peer] = nowMs + UNKNOWN_SENDER_NOT_FOUND_COOLDOWN_MS
                continue
            }
            if (error.status == 429 || error.status >= 500 || error.status == 0) {
                halted = true
                break
            }
        } catch (error: java.io.IOException) {
            onStorageFault(error)
            halted = true
            break
        } catch (error: Exception) {
            if (onStorageFault(error)) {
                halted = true
                break
            }
            /* Keep the securely received message even when its profile is unavailable. */
        }
    }
    return UnknownSenderBatchOutcome(attempted, resolved, halted)
}

internal suspend fun drainUnknownSenderBatches(
    request: UnknownSenderBackfillRequest,
    contactsProvider: () -> Map<UUID, ChatProfile>,
    lookupAfterMs: MutableMap<UUID, Long>,
    nowMsProvider: () -> Long,
    shouldAbort: () -> Boolean,
    fetchProfile: suspend (UUID) -> ChatProfile,
    saveContact: suspend (UUID, ChatProfile) -> Unit,
    onStorageFault: (Exception) -> Boolean = { false },
    contactFetchedAtProvider: () -> Map<UUID, Long> = { emptyMap() },
    wallClockNowMsProvider: () -> Long = { 0L },
) {
    for (chunk in 0 until request.maxChunks) {
        if (shouldAbort()) return
        val nowMs = nowMsProvider()
        val contactsSnapshot = contactsProvider()
        val unknownCandidates =
            selectUnknownSenderCandidates(
                directInboxSenders = request.directInboxSenders,
                threadPeers = request.threadPeers,
                knownGroupPeers = request.knownGroupPeers,
                ownAccountId = request.ownAccountId,
                contacts = contactsSnapshot,
                blockedPeers = request.blockedPeers,
                lookupAfterMs = lookupAfterMs,
                nowMs = nowMs,
                includeBackfill = request.includeBackfill,
                limit = request.limit,
            )
        val guestDirectRefreshCandidates =
            if (unknownCandidates.size < request.limit && request.directInboxSenders.isNotEmpty()) {
                val fetchedAt = contactFetchedAtProvider()
                val wallNowMs = wallClockNowMsProvider()
                selectStaleContactCandidates(
                    threadPeers = request.directInboxSenders,
                    knownGroupPeers = emptyList(),
                    ownAccountId = request.ownAccountId,
                    contacts = contactsSnapshot.filterValues { it.isGuest },
                    blockedPeers = request.blockedPeers,
                    lookupAfterMs = lookupAfterMs,
                    nowMs = nowMs,
                    contactFetchedAtMs = fetchedAt,
                    staleWallClockNowMs = wallNowMs,
                    limit = request.limit - unknownCandidates.size,
                )
            } else {
                emptyList()
            }
        val combinedDirect = unknownCandidates + guestDirectRefreshCandidates
        val staleCandidates =
            if (request.includeBackfill && combinedDirect.size < request.limit) {
                selectStaleContactCandidates(
                        threadPeers = request.threadPeers,
                        knownGroupPeers = request.knownGroupPeers,
                        ownAccountId = request.ownAccountId,
                        contacts = contactsSnapshot,
                        blockedPeers = request.blockedPeers,
                        lookupAfterMs = lookupAfterMs,
                        nowMs = nowMs,
                        contactFetchedAtMs = contactFetchedAtProvider(),
                        staleWallClockNowMs = wallClockNowMsProvider(),
                        limit = request.limit - combinedDirect.size,
                    )
                    .filterNot { it in guestDirectRefreshCandidates }
            } else {
                emptyList()
            }
        val candidates = combinedDirect + staleCandidates
        if (candidates.isEmpty()) return
        val outcome =
            resolveUnknownSenderBatch(
                candidates = candidates,
                ownAccountId = request.ownAccountId,
                lookupAfterMs = lookupAfterMs,
                nowMs = nowMs,
                fetchProfile = fetchProfile,
                saveContact = saveContact,
                onStorageFault = onStorageFault,
            )
        if (outcome.haltedByTransientError || outcome.attempted == 0) return
        if (request.includeBackfill && chunk + 1 < request.maxChunks) {
            kotlinx.coroutines.yield()
        }
    }
}

private suspend fun ChatSession.resolveUnknownSenders(
    activeCore: MessagingCore,
    unknownSenders: Set<UUID>,
    includeBackfill: Boolean = true,
) {
    // Names are presentation metadata, never evidence of Signal identity trust.
    val store = requireNotNull(sessionVault)
    val ownId = profile?.id
    val threadPeers: List<UUID> =
        if (includeBackfill) {
            val persisted =
                withContext(Dispatchers.IO) {
                    store.transaction { store.ids("thread").mapNotNull(::parseOptionalUuid) }
                }
            if (threads.isEmpty()) persisted else (threads.map { it.peer } + persisted).distinct()
        } else {
            emptyList()
        }
    val groupPeers: List<UUID> =
        if (includeBackfill) {
            groups?.groups.orEmpty().flatMap { group -> group.members.map { it.id } }
        } else {
            emptyList()
        }
    drainUnknownSenderBatches(
        request =
            UnknownSenderBackfillRequest(
                directInboxSenders = unknownSenders,
                threadPeers = threadPeers,
                knownGroupPeers = groupPeers,
                ownAccountId = ownId,
                blockedPeers = blockedPeers,
                includeBackfill = includeBackfill,
            ),
        contactsProvider = { contacts },
        lookupAfterMs = nameLookupAfterMs,
        nowMsProvider = ::monotonicNowMs,
        shouldAbort = { isSessionClosed || !storageFaultLatch.canScheduleAutoRetry() },
        fetchProfile = { peer ->
            ChatProfile.parse(
                sessionRequest("GET", "/v1/people/by-id/$peer", device = activeCore.device)
            )
        },
        saveContact = { peer, value ->
            val stampedAt = System.currentTimeMillis()
            withContext(Dispatchers.IO) {
                store.transaction {
                    store.put(
                        "contact",
                        peer.toString(),
                        value.json().toString().toByteArray(Charsets.UTF_8),
                    )
                    persistContactFetchedAtInTransaction(store, peer, stampedAt)
                }
            }
            if (!isSessionClosed) {
                contactFetchedAtMs[peer] = stampedAt
                contacts = contacts + (peer to value)
            }
        },
        onStorageFault = ::recordStorageFault,
        contactFetchedAtProvider = { contactFetchedAtMs },
        wallClockNowMsProvider = System::currentTimeMillis,
    )
}

private suspend fun ChatSession.acknowledgeDirectReceipts(activeCore: MessagingCore): Boolean {
    val pendingIds = withContext(Dispatchers.IO) { activeCore.journal.pendingReceipts() }
    return SealedReceiptOutbox.acknowledgeBatchIds(
        pendingIds = pendingIds,
        postBatch = { body ->
            sessionRequest("POST", "/v1/messages/receipts", body = body, device = activeCore.device)
        },
        postSingle = { id ->
            sessionRequest("POST", "/v1/messages/$id/receipt", device = activeCore.device)
        },
        onAccepted = { id ->
            withContext(Dispatchers.IO) { activeCore.journal.receiptAccepted(id) }
        },
        onRecordStorageFault = ::recordStorageFault,
    )
}

private suspend fun ChatSession.sendSealedDeliveryReceipts(activeCore: MessagingCore): Boolean {
    val store = sessionVault ?: return true
    val pendingSealedReceipts =
        withContext(Dispatchers.IO) { activeCore.journal.pendingSealedDeliveryReceipts() }
    if (pendingSealedReceipts.isEmpty()) return true
    val hasTrustedLivePending =
        pendingSealedReceipts.keys.any { peer ->
            !shouldSkipSealedReceipt(this, peer) && isTrustedLive(peer)
        }
    return try {
        var allCompleted = true
        if (hasTrustedLivePending) ensureSenderCertificateFor(activeCore)
        for ((peer, ids) in pendingSealedReceipts) {
            if (shouldSkipSealedReceipt(this, peer)) {
                withContext(Dispatchers.IO) {
                    store.transaction { SealedReceiptOutbox.purgePeerInTransaction(store, peer) }
                    activeCore.journal.removeSealedDeliveryReceipts(ids)
                }
                continue
            }
            if (!isTrustedLive(peer)) continue
            val outcome =
                SealedReceiptOutbox.drainPeerDeliveryReceiptsWithOutcome(
                    vault = store,
                    peer = peer,
                    ids = ids,
                    isPeerBlockedOrNeedsRecovery = {
                        peer in blockedPeers || peer in peersNeedingRecovery
                    },
                    sendAttempt = { batchIds, onHandled ->
                        SealedReceiptOutbox.sendBatch(
                            vault = store,
                            core = activeCore,
                            kind = "delivery",
                            peer = peer,
                            ids = batchIds,
                            nowMs = effectiveServerNowMs,
                            certNowMs = certValidationNowMs,
                            post = { body ->
                                sessionRequest("POST", "/v1/messages", body, activeCore.device)
                            },
                            onAcknowledge = { ackIds ->
                                withContext(Dispatchers.IO) {
                                    activeCore.journal.removeSealedDeliveryReceipts(ackIds)
                                }
                                onHandled(ackIds)
                            },
                            onMarkPeerRecoveryNeeded = ::markPeerRecoveryNeeded,
                            onRecordStorageFault = ::recordStorageFault,
                        )
                    },
                    removePendingIds = { staleIds ->
                        withContext(Dispatchers.IO) {
                            activeCore.journal.removeSealedDeliveryReceipts(staleIds)
                        }
                    },
                )
            if (!outcome.completed) allCompleted = false
            if (outcome.rateLimited) return false
        }
        allCompleted
    } catch (error: CancellationException) {
        throw error
    } catch (auth: Authentication.SignInRequired) {
        throw auth
    } catch (failure: ServiceFailure) {
        if (isSessionFatalSendFailure(failure)) throw failure
        false
    } catch (error: Exception) {
        if (recordStorageFault(error)) throw error
        // Sender certificate or transport unavailable; propagate so InboxWorker & outbox retry.
        false
    }
}

private suspend fun ChatSession.encryptPendingDrafts(activeCore: MessagingCore): Boolean {
    var completed = true
    val store = requireNotNull(sessionVault)
    val pendingDraftList =
        withContext(Dispatchers.IO) {
            activeCore.journal.pendingDrafts(effectiveServerNowMs).sortedBy { it.createdAt }
        }
    for (draft in pendingDraftList) {
        try {
            if (draft.recipient in blockedPeers || draft.recipient in peersNeedingRecovery) continue
            uploadDraftAttachments(activeCore, draft.attachments)
            if (draft.recipient in blockedPeers || draft.recipient in peersNeedingRecovery) continue
            establishPeerSession(draft.recipient)
            val recipientIsGuest = contacts[draft.recipient]?.isGuest == true
            if (!recipientIsGuest) ensureSenderCertificateFor(activeCore)
            if (draft.recipient in blockedPeers) continue
            val selfGuest = isGuest
            withContext(Dispatchers.IO) {
                queuePreparedDraftInVault(
                    store,
                    activeCore,
                    draft,
                    selfGuest,
                    bypassSealedSender = recipientIsGuest,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Authentication.SignInRequired) {
            throw error
        } catch (error: Exception) {
            if (recordStorageFault(error)) {
                completed = false
                break
            }
            if (!handleDraftEncryptError(this, store, draft, error)) completed = false
        }
    }
    return completed
}

private fun recordGuestOutboundIfPresent(session: ChatSession, response: JSONObject) {
    if (
        session.isGuest &&
            response.has("guest_outbound_count") &&
            !response.isNull("guest_outbound_count")
    ) {
        session.recordGuestOutboundCount(
            count = response.getInt("guest_outbound_count"),
            cap = response.optInt("guest_outbound_cap", session.guestOutboundCap),
        )
    }
}

private fun shouldHaltEnvelopeDelivery(error: ServiceFailure): Boolean =
    error.status == 429 || error.code == "guest_cap_reached"

private suspend fun ChatSession.deliverPendingEnvelopes(activeCore: MessagingCore): Boolean {
    var completed = true
    val store = requireNotNull(sessionVault)
    val flushedPeers = LinkedHashSet<UUID>()
    val pendingEnvelopes =
        withContext(Dispatchers.IO) { activeCore.journal.pending(effectiveServerNowMs) }
    for (envelope in pendingEnvelopes) {
        if (envelope.recipient in blockedPeers) continue
        try {
            val saved =
                withContext(Dispatchers.IO) { activeCore.journal.outgoing(envelope.id) } ?: continue
            if (saved.state == "queued") uploadDraftAttachments(activeCore, saved.attachments)
            if (envelope.recipient in blockedPeers || envelope.recipient in peersNeedingRecovery)
                continue
            val recipientIsGuest = contacts[envelope.recipient]?.isGuest == true
            val routed =
                withContext(Dispatchers.IO) {
                    prepareRoutedEnvelopeInVault(
                        store,
                        activeCore,
                        envelope,
                        saved,
                        bypassSealedSender = recipientIsGuest,
                    )
                } ?: continue
            val response =
                sessionRequest("POST", "/v1/messages", routed.sendJSON(), activeCore.device)
            recordGuestOutboundIfPresent(this, response)
            val state = response.getString("state")
            val acceptedAtMs = ServerClock.parsePositiveOptionalLong(response, "accepted_at_ms")
            if (state == "identity_changed") markPeerRecoveryNeeded(envelope.recipient)
            withContext(Dispatchers.IO) {
                activeCore.journal.applyStatus(
                    envelope.id,
                    if (state in setOf("unavailable", "identity_changed")) "failed" else state,
                    serverAcceptedAtMs = acceptedAtMs,
                )
            }
            if (shouldClearOfflineReplyForState(state)) {
                flushedPeers += envelope.recipient
            }
            notifyAcceptedIfTimeline(this, saved, state, envelope)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Authentication.SignInRequired) {
            throw error
        } catch (error: ServiceFailure) {
            if (isSessionFatalSendFailure(error)) throw error
            if (error.code == "recipient_identity_changed")
                markPeerRecoveryNeeded(envelope.recipient)
            val state = terminalSendState(error)
            if (state != null) {
                withContext(Dispatchers.IO) { activeCore.journal.applyStatus(envelope.id, state) }
                failEnvelopeCallIfNeeded(activeCore, envelope, error)
                setPeerNotice(envelope.recipient, ChatSession.explanation(appContext, error))
                flushedPeers += envelope.recipient
            } else {
                completed = false
            }
            if (shouldHaltEnvelopeDelivery(error)) break
        } catch (error: MissingCiphertextException) {
            withContext(Dispatchers.IO) { activeCore.journal.applyStatus(envelope.id, "failed") }
            setPeerNotice(envelope.recipient, ChatSession.explanation(appContext, error))
            flushedPeers += envelope.recipient
        } catch (error: Exception) {
            if (recordStorageFault(error)) {
                completed = false
                break
            }
            if (error is PeerIdentityChanged) {
                markPeerRecoveryNeeded(error.peer)
                setPeerNotice(error.peer, ChatSession.explanation(appContext, error))
            }
            completed = false
        }
    }
    if (flushedPeers.isNotEmpty()) {
        clearFlushedOfflineQuickReplies(this, activeCore, flushedPeers)
    }
    return completed
}

private fun notifyAcceptedIfTimeline(
    session: ChatSession,
    saved: StoredChat,
    state: String,
    envelope: ChatEnvelope,
) {
    if (
        !saved.features.isNonTimelineEvent &&
            saved.state !in setOf("accepted", "delivered", "read") &&
            state in setOf("accepted", "delivered")
    ) {
        session.sessionActivity?.outgoingAccepted(envelope.id, envelope.recipient)
    }
}

private fun shouldClearOfflineReplyForState(state: String): Boolean =
    state in setOf("accepted", "delivered", "read", "unavailable", "identity_changed")

private suspend fun clearFlushedOfflineQuickReplies(
    session: ChatSession,
    activeCore: MessagingCore,
    flushedPeers: Set<UUID>,
) {
    val nowMs = session.effectiveServerNowMs
    val stillPendingPeers =
        withContext(Dispatchers.IO) {
            buildSet {
                activeCore.journal.pendingDrafts(nowMs).forEach { add(it.recipient) }
                activeCore.journal.pending(nowMs).forEach { add(it.recipient) }
            }
        }
    for (peer in flushedPeers) {
        if (peer !in stillPendingPeers) {
            PushDelivery.clearOfflineQuickReplyForPeer(session.appContext, session.userID, peer)
        }
    }
}

private suspend fun ChatSession.synchronizeGroupsAndReceipts(
    activeCore: MessagingCore,
    force: Boolean = false,
): Boolean {
    val controller = groups?.takeIf { it.remoteAvailable } ?: return true
    var completed = controller.synchronize(force = force)
    if (!storageFaultLatch.canScheduleAutoRetry()) return false
    val pending = withContext(Dispatchers.IO) { controller.pendingReceipts() }
    for (id in pending) {
        try {
            val state =
                sessionRequest(
                        "POST",
                        "/v1/messages/$id/receipt",
                        device = activeCore.device,
                    )
                    .getString("state")
            if (state in setOf("delivered", "expired", "unavailable", "identity_changed")) {
                withContext(Dispatchers.IO) { controller.receiptAccepted(id) }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (auth: Authentication.SignInRequired) {
            throw auth
        } catch (failure: ServiceFailure) {
            if (isSessionFatalSendFailure(failure)) throw failure
            if (failure.status in SealedReceiptOutbox.PERMANENT_HTTP_STATUSES) {
                withContext(Dispatchers.IO) { controller.receiptAccepted(id) }
                continue
            }
            completed = false
            break
        } catch (error: Exception) {
            recordStorageFault(error)
            completed = false
            break
        }
    }
    return completed
}

private fun queuePreparedDraftInVault(
    store: VaultStore,
    activeCore: MessagingCore,
    draft: DraftChat,
    isGuestAccount: Boolean = false,
    bypassSealedSender: Boolean = false,
) {
    if (draft.features.reaction != null) {
        val matches = store.transaction {
            val expected = store.get("action-recipient-device", draft.id.toString())
            val pinned = store.get("peer-device", draft.recipient.toString())
            expected != null && pinned != null && expected.contentEquals(pinned)
        }
        if (!matches) {
            store.transaction {
                if (store.get("draft", draft.id.toString()) != null) {
                    store.put(
                        "draft",
                        draft.id.toString(),
                        draft.copy(state = "cancelled").encode(),
                    )
                }
            }
            return
        }
    }
    val stillQueued = store.transaction {
        store.get("draft", draft.id.toString())?.let(DraftChat::parse)?.state == "queued"
    }
    if (!stillQueued) return
    activeCore.queueWithOptions(
        id = draft.id,
        peer = draft.recipient,
        text = draft.text,
        createdAt = draft.createdAt,
        now = ServerClock.shared.effectiveServerNowMs(),
        attachments = draft.attachments,
        features = draft.features,
        options =
            co.fallsoft.vipi.crypto.DirectQueueOptions(
                silent = draft.silent,
                certNow = ServerClock.shared.sealedCertCheckNowMs(),
                isGuestAccount = isGuestAccount,
                bypassSealedSender = bypassSealedSender,
            ),
    )
}

private suspend fun handleDraftEncryptError(
    session: ChatSession,
    store: VaultStore,
    draft: DraftChat,
    error: Exception,
): Boolean {
    if (error is ServiceFailure && isSessionFatalSendFailure(error)) throw error
    if (error is PeerIdentityChanged) session.markPeerRecoveryNeeded(error.peer)
    val terminalDraftState = classifyTerminalDraftFailure(error)
    val handledTerminally = terminalDraftState != null
    if (terminalDraftState != null) {
        persistTerminalDraftFailure(store, draft, terminalDraftState, error)
        session.setPeerNotice(draft.recipient, ChatSession.explanation(session.appContext, error))
    } else if (error is PeerIdentityChanged) {
        session.setPeerNotice(error.peer, ChatSession.explanation(session.appContext, error))
    }
    return handledTerminally
}

private fun prepareRoutedEnvelopeInVault(
    store: VaultStore,
    activeCore: MessagingCore,
    envelope: ChatEnvelope,
    saved: StoredChat,
    bypassSealedSender: Boolean = false,
): RoutedMessage? {
    if (saved.features.reaction != null) {
        val bound = store.transaction {
            store.get("action-recipient-device", envelope.id.toString())
        }
        val pinned = store.transaction {
            store.get("peer-device", envelope.recipient.toString())
        }
        if (bound == null || pinned == null || !bound.contentEquals(pinned)) {
            activeCore.journal.applyStatus(envelope.id, "failed")
            return null
        }
    }
    return activeCore.queueWithOptions(
        id = envelope.id,
        peer = envelope.recipient,
        text = saved.text,
        createdAt = envelope.createdAt,
        now = ServerClock.shared.effectiveServerNowMs(),
        attachments = saved.attachments,
        features = saved.features,
        options =
            co.fallsoft.vipi.crypto.DirectQueueOptions(
                silent = saved.silent,
                certNow = ServerClock.shared.sealedCertCheckNowMs(),
                bypassSealedSender = bypassSealedSender,
            ),
    )
}

private fun cancelTerminalCallMeReminderIfNeeded(
    context: Context,
    sender: UUID,
    features: ChatFeatures,
) {
    if (features.callMe?.action?.isTerminal == true) {
        CallMeReminderWorker.cancelPeer(context, sender)
    }
}

internal fun classifyTerminalDraftFailure(error: Exception): String? =
    when {
        error is MissingCiphertextException -> "failed"
        error is ServiceFailure && terminalSendState(error) != null -> terminalSendState(error)
        error is ServiceFailure &&
            error.code in
                setOf(
                    "recipient_unavailable",
                    "person_not_found",
                    "recipient_media_unsupported",
                    "media_not_enabled",
                    "media_unavailable",
                    "media_upload_cancelled",
                    "media_already_sent",
                    "chat_features_unsupported",
                    "recipient_chat_features_unsupported",
                    "invalid_media_references",
                    "clock_ahead",
                    "invalid_chat_features",
                    "invalid_urgency",
                ) -> "failed"
        error is FileNotFoundException || error is NoSuchFileException -> "failed"
        else -> null
    }

internal fun isDuplicateProtocolMessageError(error: Throwable): Boolean {
    var cursor: Throwable? = error
    var depth = 0
    while (cursor != null && depth < 8) {
        if (
            cursor is org.signal.libsignal.protocol.DuplicateMessageException ||
                cursor.javaClass.simpleName == "ProtocolDuplicateMessageException"
        ) {
            return true
        }
        cursor = cursor.cause
        depth++
    }
    return false
}

private fun parseOptionalUuid(raw: String): UUID? =
    raw.takeIf { it.isNotBlank() }?.let { runCatching { UUID.fromString(it) }.getOrNull() }

private suspend fun acknowledgeDuplicateProtocolMessage(
    session: ChatSession,
    raw: JSONObject,
    error: Throwable,
): Boolean {
    if (!isDuplicateProtocolMessageError(error)) return false
    val msgId = parseOptionalUuid(raw.optString("id", "")) ?: return false
    val store = session.sessionVault ?: return false
    withContext(Dispatchers.IO) {
        store.transaction { store.put("receipt", msgId.toString(), byteArrayOf(1)) }
    }
    return true
}

private fun recordInboxDecryptFailure(session: ChatSession, raw: JSONObject, error: Exception) {
    if (error is PeerIdentityChanged) {
        session.markPeerRecoveryNeeded(error.peer)
        session.setPeerNotice(error.peer, ChatSession.explanation(session.appContext, error))
        return
    }
    val senderId =
        raw.optString("sender_id", "")
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    if (senderId != null) {
        session.setPeerNotice(
            senderId,
            session.appContext.getString(R.string.message_secure_open_failed),
        )
    }
}

internal fun isActionableGlobalNoticeError(error: Exception): Boolean =
    error is Authentication.SignInRequired ||
        (error is ServiceFailure &&
            (isSessionFatalSendFailure(error) ||
                error.code in setOf("account_restricted", "account_suspended", "account_deleted")))

internal fun isTransientSqliteBusy(error: Throwable): Boolean =
    error is VaultBusyException || VaultSqliteDurability.isBusyOrLockedFailure(error)

internal suspend fun runWithBoundedSqliteBusyRetry(
    maxAttempts: Int = 3,
    baseDelayMs: Long = 30L,
    delayFn: suspend (Long) -> Unit = { delay(it) },
    block: suspend () -> Unit,
) {
    var attempt = 0
    while (true) {
        try {
            block()
            return
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            if (!isTransientSqliteBusy(error) || attempt >= maxAttempts) throw error
            attempt++
            delayFn(baseDelayMs * attempt)
        }
    }
}

private suspend fun reloadSessionWithBusyRetry(session: ChatSession) =
    runWithBoundedSqliteBusyRetry {
        session.reloadSessionAsync()
    }

private suspend fun persistTerminalDraftFailure(
    store: VaultStore,
    draft: DraftChat,
    terminalDraftState: String,
    error: Exception,
) {
    withContext(Dispatchers.IO) {
        store.transaction {
            if (store.get("draft", draft.id.toString()) != null) {
                store.put(
                    "draft",
                    draft.id.toString(),
                    draft.copy(state = terminalDraftState).encode(),
                )
            }
        }
    }
    if (
        error is ServiceFailure &&
            error.code == "call_conversation_required" &&
            draft.features.callSignal != null
    ) {
        VoiceCallController.failOutgoingCallIfInitialized(
            draft.recipient,
            draft.features.callSignal.callId,
            CallEndReason.FAILED,
        )
    }
}

private suspend fun failEnvelopeCallIfNeeded(
    activeCore: MessagingCore,
    envelope: ChatEnvelope,
    error: ServiceFailure,
) {
    if (error.code != "call_conversation_required") return
    val failedCall =
        withContext(Dispatchers.IO) {
            activeCore.journal.outgoing(envelope.id)?.features?.callSignal
        } ?: return
    VoiceCallController.failOutgoingCallIfInitialized(
        envelope.recipient,
        failedCall.callId,
        CallEndReason.FAILED,
    )
}
