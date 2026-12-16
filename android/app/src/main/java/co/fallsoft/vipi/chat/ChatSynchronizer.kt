package co.fallsoft.vipi.chat

import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.RetiredPeerMessage
import co.fallsoft.vipi.groups.GroupIncoming
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
internal suspend fun ChatSession.runSynchronize() {
    val activeCore = sessionCore ?: return
    if (!ready || needsReauthentication) return
    scheduleChatFeaturesRefresh()
    while (historyBusy) {
        historyDone?.await()
        ensureSessionOpen()
    }
    if (syncing) {
        syncAgain = true
        syncDone?.await()
        return
    }
    syncing = true
    lastSyncComplete = false
    var completed = true
    syncDone = CompletableDeferred()
    try {
        ensureKeysProvisionedIfNeeded()
        do {
            syncAgain = false
            completed = true
            currentCoroutineContext().ensureActive()
            val unknownSenders = linkedSetOf<UUID>()
            // Flush any previously committed direct receipts before re-fetching the server queue
            // so already-ratcheted envelopes are dequeued first.
            if (!acknowledgeDirectReceipts(activeCore)) completed = false
            if (!drainInboxPages(activeCore, unknownSenders)) completed = false
            if (keyInventoryCheckForced) ensureKeysProvisionedIfNeeded()
            resolveUnknownSenders(activeCore, unknownSenders)
            if (!acknowledgeDirectReceipts(activeCore)) completed = false
            sendSealedDeliveryReceipts(activeCore)
            if (!encryptPendingDrafts(activeCore)) completed = false
            if (!deliverPendingEnvelopes(activeCore)) completed = false
            synchronizeGroupsAndReceipts(activeCore)
        } while (syncAgain)
        lastSyncComplete = completed
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        notice = ChatSession.explanation(appContext, error)
    } finally {
        syncing = false
        try {
            reloadSessionAsync()
        } catch (_: Exception) {
            lastSyncComplete = false
            notice = appContext.getString(R.string.chat_conversations_open_failed)
        }
        syncDone?.complete(Unit)
        syncDone = null
    }
}

private suspend fun ChatSession.drainInboxPages(
    activeCore: MessagingCore,
    unknownSenders: LinkedHashSet<UUID>,
): Boolean {
    var completed = true
    var cursor: String? = null
    val seenCursors = mutableSetOf<String>()
    // Queue capacity is 10,000; restart at its beginning next sync
    // so transient decryption failures can recover.
    for (page in 0 until 100) {
        currentCoroutineContext().ensureActive()
        val result =
            sessionRequest(
                "GET",
                "/v1/messages/pending",
                device = activeCore.device,
                query = cursor?.let { mapOf("after" to it) } ?: emptyMap(),
            )
        val inbox = result.getJSONArray("messages")
        val pageCallSignals = ArrayList<Pair<UUID, CallSignalPayload>>()
        for (index in 0 until inbox.length()) {
            try {
                val raw = inbox.getJSONObject(index)
                if (GroupIncoming.hasContext(raw)) {
                    handleGroupPacket(raw, unknownSenders)
                    continue
                }
                handleDirectPacket(activeCore, raw, unknownSenders, pageCallSignals)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (error is RetiredPeerMessage)
                    continue // Never acknowledge unread ciphertext from an
                // explicitly retired device.
                if (error is PeerIdentityChanged) markPeerRecoveryNeeded(error.peer)
                completed = false
                notice =
                    if (error is PeerIdentityChanged) ChatSession.explanation(appContext, error)
                    else appContext.getString(R.string.message_secure_open_failed)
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
        withContext(Dispatchers.IO) { controller.receiveSkdm(incoming) }
        if (sender !in contacts && unknownSenders.size < 20) unknownSenders.add(sender)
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
    if (sender !in contacts && unknownSenders.size < 20) unknownSenders.add(sender)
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
            val dup = store.transaction {
                store.get("incoming", msgId.toString()) != null ||
                    store.get("sealed-receipt-handled", msgId.toString()) != null ||
                    store.get("sealed-blocked-handled", msgId.toString()) != null
            }
            val sessionCountBefore =
                if (!dup && (cipherType == 3 || cipherType == 4)) {
                    store.transaction { store.ids("session").size }
                } else 0
            val receivedOutcome =
                activeCore.receiveIncoming(raw, accountId, System.currentTimeMillis()) { sender ->
                    sender in blockedSnapshot
                }
            val newSession =
                !dup &&
                    (cipherType == 3 ||
                        (cipherType == 4 &&
                            store.transaction { store.ids("session").size } > sessionCountBefore))
            Triple(dup, newSession, receivedOutcome)
        }
    if (establishedNewSession) keyInventoryCheckForced = true
    if (outcome.isReceipt || outcome.droppedBlocked) return
    val received = requireNotNull(outcome.chat)
    received.features.callSignal?.let { signal ->
        if (!duplicate) {
            pageCallSignals += outcome.sender to signal
        }
        return
    }
    if (received.features.isNonTimelineEvent) return
    if (!duplicate) sessionActivity?.remoteTyping(outcome.sender, false)
    if (!duplicate && outcome.sender !in acceptedPeers && outcome.sender !in blockedPeers) {
        val isRequest =
            withContext(Dispatchers.IO) { MessageRequests.isMessageRequest(store, outcome.sender) }
        if (isRequest) {
            pendingRequestPeers = pendingRequestPeers + outcome.sender
        }
    }
    if (!duplicate)
        enqueueDurableTranslation(
            ConversationRef.Direct(outcome.sender),
            received.envelope.id.toString(),
        )
    if (!duplicate) notifyNewMessage(outcome.sender, received.envelope.id.toString(), received.text)
    if (outcome.sender !in contacts && unknownSenders.size < 20) unknownSenders.add(outcome.sender)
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

private fun ChatSession.dispatchBatchedCallSignals(signals: List<Pair<UUID, CallSignalPayload>>) {
    val controller = VoiceCallController.ensureInitialized(appContext)
    val activeKey =
        controller.activeCall
            ?.takeIf { it.sessionState.isActiveSession }
            ?.let { it.peer to it.callId }
    val filtered = filterCancelledCallSignals(signals, activeKey)
    val nowMs = System.currentTimeMillis()
    for ((peer, signal) in filtered) {
        val accepted = controller.onIncomingSignal(this, peer, signal, nowMs)
        if (accepted && signal.type == CallSignalType.OFFER && signal.isAcceptableAt(nowMs)) {
            PushDelivery.notifyIncomingCall(appContext, userID, signal.callId)
        }
    }
}

private suspend fun ChatSession.resolveUnknownSenders(
    activeCore: MessagingCore,
    unknownSenders: Set<UUID>,
) {
    // Names are presentation metadata, never evidence of Signal identity trust.
    val store = requireNotNull(sessionVault)
    for (peer in unknownSenders) {
        try {
            val value =
                ChatProfile.parse(
                    sessionRequest("GET", "/v1/people/by-id/$peer", device = activeCore.device)
                )
            require(value.id == peer)
            withContext(Dispatchers.IO) {
                store.transaction {
                    store.put(
                        "contact",
                        peer.toString(),
                        value.json().toString().toByteArray(Charsets.UTF_8),
                    )
                }
            }
            contacts = contacts + (peer to value)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            /* Keep the securely received message even when its profile is unavailable. */
        }
    }
}

private suspend fun ChatSession.acknowledgeDirectReceipts(activeCore: MessagingCore): Boolean {
    val pendingIds = withContext(Dispatchers.IO) { activeCore.journal.pendingReceipts() }
    for (id in pendingIds) {
        try {
            val state =
                sessionRequest("POST", "/v1/messages/$id/receipt", device = activeCore.device)
                    .getString("state")
            if (state in setOf("delivered", "expired", "unavailable", "identity_changed")) {
                withContext(Dispatchers.IO) { activeCore.journal.receiptAccepted(id) }
            }
        } catch (error: ServiceFailure) {
            if (error.status == 404 && error.code == "message_not_found") {
                withContext(Dispatchers.IO) { activeCore.journal.receiptAccepted(id) }
            } else if (error.status == 429) return false else throw error
        }
    }
    return true
}

private suspend fun ChatSession.sendSealedDeliveryReceipts(activeCore: MessagingCore) {
    val pendingSealedReceipts =
        withContext(Dispatchers.IO) { activeCore.journal.pendingSealedDeliveryReceipts() }
    if (pendingSealedReceipts.isEmpty()) return
    try {
        ensureSenderCertificateFor(activeCore)
        for ((peer, ids) in pendingSealedReceipts) {
            if (peer in blockedPeers || peer in peersNeedingRecovery) {
                withContext(Dispatchers.IO) { activeCore.journal.removeSealedDeliveryReceipts(ids) }
                continue
            }
            if (!isTrustedLive(peer)) continue
            try {
                val routed =
                    withContext(Dispatchers.IO) {
                        activeCore.queueSealedReceipt(
                            ids,
                            "delivery",
                            peer,
                            System.currentTimeMillis(),
                        )
                    }
                if (routed != null) {
                    sessionRequest("POST", "/v1/messages", routed.sendJSON(), activeCore.device)
                    withContext(Dispatchers.IO) {
                        activeCore.journal.removeSealedDeliveryReceipts(ids)
                    }
                }
            } catch (error: ServiceFailure) {
                if (error.status == 429) break
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {}
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {}
}

private suspend fun ChatSession.encryptPendingDrafts(activeCore: MessagingCore): Boolean {
    var completed = true
    val store = requireNotNull(sessionVault)
    val pendingDraftList =
        withContext(Dispatchers.IO) {
            activeCore.journal.pendingDrafts(System.currentTimeMillis()).sortedBy { it.createdAt }
        }
    for (draft in pendingDraftList) {
        try {
            if (draft.recipient in blockedPeers || draft.recipient in peersNeedingRecovery) continue
            uploadDraftAttachments(activeCore, draft.attachments)
            if (draft.recipient in blockedPeers || draft.recipient in peersNeedingRecovery) continue
            establishPeerSession(draft.recipient)
            ensureSenderCertificateFor(activeCore)
            if (draft.recipient in blockedPeers) continue
            withContext(Dispatchers.IO) {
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
                        return@withContext
                    }
                }
                val stillQueued = store.transaction {
                    store.get("draft", draft.id.toString())?.let(DraftChat::parse)?.state ==
                        "queued"
                }
                if (!stillQueued) return@withContext
                activeCore.queue(
                    draft.id,
                    draft.recipient,
                    draft.text,
                    draft.createdAt,
                    System.currentTimeMillis(),
                    draft.attachments,
                    draft.features,
                    silent = draft.silent,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (error is PeerIdentityChanged) markPeerRecoveryNeeded(error.peer)
            completed = false
            notice = ChatSession.explanation(appContext, error)
        }
    }
    return completed
}

private suspend fun ChatSession.deliverPendingEnvelopes(activeCore: MessagingCore): Boolean {
    var completed = true
    val store = requireNotNull(sessionVault)
    val pendingEnvelopes =
        withContext(Dispatchers.IO) { activeCore.journal.pending(System.currentTimeMillis()) }
    for (envelope in pendingEnvelopes) {
        if (envelope.recipient in blockedPeers) continue
        try {
            val saved =
                withContext(Dispatchers.IO) { activeCore.journal.outgoing(envelope.id) } ?: continue
            if (saved.state == "queued") uploadDraftAttachments(activeCore, saved.attachments)
            if (envelope.recipient in blockedPeers || envelope.recipient in peersNeedingRecovery)
                continue
            val routed =
                withContext(Dispatchers.IO) {
                    if (activeCore.journal.outgoing(envelope.id) == null) return@withContext null
                    if (saved.features.reaction != null) {
                        val bound = store.transaction {
                            store.get("action-recipient-device", envelope.id.toString())
                        }
                        val pinned = store.transaction {
                            store.get("peer-device", envelope.recipient.toString())
                        }
                        if (bound == null || pinned == null || !bound.contentEquals(pinned)) {
                            activeCore.journal.applyStatus(envelope.id, "failed")
                            return@withContext null
                        }
                    }
                    activeCore.queue(
                        envelope.id,
                        envelope.recipient,
                        saved.text,
                        envelope.createdAt,
                        System.currentTimeMillis(),
                        saved.attachments,
                        saved.features,
                        silent = saved.silent,
                    )
                } ?: continue
            val state =
                sessionRequest("POST", "/v1/messages", routed.sendJSON(), activeCore.device)
                    .getString("state")
            if (state == "identity_changed") markPeerRecoveryNeeded(envelope.recipient)
            withContext(Dispatchers.IO) {
                activeCore.journal.applyStatus(
                    envelope.id,
                    if (state in setOf("unavailable", "identity_changed")) "failed" else state,
                )
            }
            if (
                !saved.features.isNonTimelineEvent &&
                    saved.state !in setOf("accepted", "delivered", "read") &&
                    state in setOf("accepted", "delivered")
            ) {
                sessionActivity?.outgoingAccepted(envelope.id, envelope.recipient)
            }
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
            } else {
                completed = false
            }
            notice = ChatSession.explanation(appContext, error)
            if (error.status == 429) break
        } catch (error: Exception) {
            if (error is PeerIdentityChanged) markPeerRecoveryNeeded(error.peer)
            completed = false
            notice = ChatSession.explanation(appContext, error)
        }
    }
    return completed
}

private suspend fun ChatSession.synchronizeGroupsAndReceipts(activeCore: MessagingCore) {
    groups
        ?.takeIf { it.remoteAvailable }
        ?.let { controller ->
            controller.synchronize()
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
                } catch (failure: ServiceFailure) {
                    if (failure.status == 404 && failure.code == "message_not_found") {
                        withContext(Dispatchers.IO) { controller.receiptAccepted(id) }
                    } else if (failure.status == 429) break else throw failure
                }
            }
        }
}
