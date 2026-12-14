package co.fallsoft.vipi.chat

import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.RetiredPeerMessage
import co.fallsoft.vipi.groups.GroupIncoming
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/*
 * ChatSynchronizer — single-flight inbox drain, receipt, and outgoing delivery loop.
 *
 * Ownership: Serializes incoming inbox decryption, unknown-sender contact resolution, direct
 * and sealed delivery receipts, draft encryption, outgoing envelope delivery, and group sync.
 * Threading/persistence: Runs on ChatSession's main-thread coordinator; awaits active backup
 * operations and coalesces concurrent callers via syncAgain/syncDone.
 * Security/failure invariants: Group packets never fall through to the direct journal, retired
 * device ciphertexts are never acknowledged, and durable journal writes always precede receipts.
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
            currentCoroutineContext().ensureActive()
            val unknownSenders = linkedSetOf<UUID>()
            if (!drainInboxPages(activeCore, unknownSenders)) completed = false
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
            reloadSession()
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
        repeat(inbox.length()) { index ->
            try {
                val raw = inbox.getJSONObject(index)
                if (GroupIncoming.hasContext(raw)) {
                    handleGroupPacket(raw, unknownSenders)
                    return@repeat
                }
                handleDirectPacket(activeCore, raw, unknownSenders)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (error is RetiredPeerMessage)
                    return@repeat // Never acknowledge unread ciphertext from an
                // explicitly retired device.
                if (error is PeerIdentityChanged) markPeerRecoveryNeeded(error.peer)
                completed = false
                notice =
                    if (error is PeerIdentityChanged) ChatSession.explanation(appContext, error)
                    else appContext.getString(R.string.message_secure_open_failed)
            }
        }
        if (!result.has("next_cursor") || result.isNull("next_cursor")) break
        val next = result.getString("next_cursor")
        if (!seenCursors.add(next)) throw ServiceFailure(0, "invalid_inbox_cursor")
        cursor = next
    }
    return completed
}

private fun ChatSession.handleGroupPacket(
    raw: JSONObject,
    unknownSenders: LinkedHashSet<UUID>,
) {
    // A group packet never falls through to the direct journal.
    groups
        ?.takeIf { it.remoteAvailable }
        ?.let { controller ->
            val incoming = GroupIncoming.parse(raw, requireNotNull(profile).id)
            require(incoming.kind in setOf("message", "control"))
            val sender = incoming.routed.envelope.sender
            val store = requireNotNull(sessionVault)
            val changedRoute = store.transaction {
                val savedDevice =
                    store.get("peer-device", sender.toString())?.toString(Charsets.UTF_8)
                store.get("identity", "$sender/1") != null &&
                    savedDevice != null &&
                    savedDevice != incoming.routed.senderDevice.toString()
            }
            if (changedRoute) markPeerRecoveryNeeded(sender)
            if (incoming.kind == "control") controller.receiveControl(incoming)
            else controller.receive(incoming)
            if (sender !in contacts && unknownSenders.size < 20) unknownSenders.add(sender)
        }
}

private fun ChatSession.handleDirectPacket(
    activeCore: MessagingCore,
    raw: JSONObject,
    unknownSenders: LinkedHashSet<UUID>,
) {
    if (raw.has("sender_id") && !raw.isNull("sender_id")) {
        val rawSender = UUID.fromString(raw.getString("sender_id"))
        if (rawSender in blockedPeers) return
    }
    val msgId = UUID.fromString(raw.getString("id"))
    val store = requireNotNull(sessionVault)
    val duplicate = store.transaction {
        store.get("incoming", msgId.toString()) != null ||
            store.get("sealed-receipt-handled", msgId.toString()) != null
    }
    val outcome =
        activeCore.receiveIncoming(raw, requireNotNull(profile).id, System.currentTimeMillis()) {
            sender ->
            if (sender in blockedPeers) throw PeerIdentityChanged(sender)
        }
    if (outcome.isReceipt) return
    val received = requireNotNull(outcome.chat)
    received.features.callSignal?.let { signal ->
        if (!duplicate) {
            val nowMs = System.currentTimeMillis()
            val accepted =
                VoiceCallController.ensureInitialized(appContext)
                    .onIncomingSignal(this, outcome.sender, signal, nowMs)
            if (accepted && signal.type == CallSignalType.OFFER && signal.isAcceptableAt(nowMs)) {
                PushDelivery.notifyIncomingCall(appContext, userID, signal.callId)
            }
        }
        return
    }
    if (received.features.isNonTimelineEvent) return
    if (!duplicate) sessionActivity?.remoteTyping(outcome.sender, false)
    if (!duplicate && outcome.sender !in acceptedPeers && outcome.sender !in blockedPeers) {
        if (MessageRequests.isMessageRequest(store, outcome.sender)) {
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
            store.transaction {
                store.put(
                    "contact",
                    peer.toString(),
                    value.json().toString().toByteArray(Charsets.UTF_8),
                )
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
    for (id in activeCore.journal.pendingReceipts()) {
        try {
            val state =
                sessionRequest("POST", "/v1/messages/$id/receipt", device = activeCore.device)
                    .getString("state")
            if (state in setOf("delivered", "expired", "unavailable", "identity_changed"))
                activeCore.journal.receiptAccepted(id)
        } catch (error: ServiceFailure) {
            if (error.status == 404 && error.code == "message_not_found")
                activeCore.journal.receiptAccepted(id)
            else if (error.status == 429) return false else throw error
        }
    }
    return true
}

private suspend fun ChatSession.sendSealedDeliveryReceipts(activeCore: MessagingCore) {
    val pendingSealedReceipts = activeCore.journal.pendingSealedDeliveryReceipts()
    if (pendingSealedReceipts.isEmpty()) return
    try {
        ensureSenderCertificateFor(activeCore)
        for ((peer, ids) in pendingSealedReceipts) {
            if (peer in blockedPeers || peer in peersNeedingRecovery) {
                activeCore.journal.removeSealedDeliveryReceipts(ids)
                continue
            }
            if (!isTrustedLive(peer)) continue
            try {
                val routed =
                    activeCore.queueSealedReceipt(
                        ids,
                        "delivery",
                        peer,
                        System.currentTimeMillis(),
                    )
                if (routed != null) {
                    sessionRequest("POST", "/v1/messages", routed.sendJSON(), activeCore.device)
                    activeCore.journal.removeSealedDeliveryReceipts(ids)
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
        activeCore.journal.pendingDrafts(System.currentTimeMillis()).sortedBy { it.createdAt }
    for (draft in pendingDraftList) {
        try {
            if (draft.recipient in blockedPeers || draft.recipient in peersNeedingRecovery) continue
            uploadDraftAttachments(activeCore, draft.attachments)
            if (draft.recipient in blockedPeers || draft.recipient in peersNeedingRecovery) continue
            establishPeerSession(draft.recipient)
            ensureSenderCertificateFor(activeCore)
            if (draft.recipient in blockedPeers) continue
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
                    continue
                }
            }
            val stillQueued = store.transaction {
                store.get("draft", draft.id.toString())?.let(DraftChat::parse)?.state == "queued"
            }
            if (!stillQueued) continue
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
    for (envelope in activeCore.journal.pending(System.currentTimeMillis())) {
        if (envelope.recipient in blockedPeers) continue
        try {
            val saved = activeCore.journal.outgoing(envelope.id) ?: continue
            if (saved.state == "queued") uploadDraftAttachments(activeCore, saved.attachments)
            if (envelope.recipient in blockedPeers || envelope.recipient in peersNeedingRecovery)
                continue
            if (activeCore.journal.outgoing(envelope.id) == null) continue
            if (saved.features.reaction != null) {
                val bound = store.transaction {
                    store.get("action-recipient-device", envelope.id.toString())
                }
                val pinned = store.transaction {
                    store.get("peer-device", envelope.recipient.toString())
                }
                if (bound == null || pinned == null || !bound.contentEquals(pinned)) {
                    activeCore.journal.applyStatus(envelope.id, "failed")
                    continue
                }
            }
            val routed =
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
            val state =
                sessionRequest("POST", "/v1/messages", routed.sendJSON(), activeCore.device)
                    .getString("state")
            if (state == "identity_changed") markPeerRecoveryNeeded(envelope.recipient)
            activeCore.journal.applyStatus(
                envelope.id,
                if (state in setOf("unavailable", "identity_changed")) "failed" else state,
            )
            if (
                !saved.features.isNonTimelineEvent &&
                    saved.state !in setOf("accepted", "delivered", "read") &&
                    state in setOf("accepted", "delivered")
            ) {
                sessionActivity?.outgoingAccepted(envelope.id, envelope.recipient)
            }
        } catch (error: ServiceFailure) {
            if (error.code == "recipient_identity_changed")
                markPeerRecoveryNeeded(envelope.recipient)
            val state = terminalSendState(error)
            if (state != null) activeCore.journal.applyStatus(envelope.id, state)
            else if (error.code !in setOf("recipient_queue_full", "chat_features_backlog_full"))
                throw error
            else completed = false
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
            for (id in controller.pendingReceipts()) {
                try {
                    val state =
                        sessionRequest(
                                "POST",
                                "/v1/messages/$id/receipt",
                                device = activeCore.device,
                            )
                            .getString("state")
                    if (state in setOf("delivered", "expired", "unavailable", "identity_changed"))
                        controller.receiptAccepted(id)
                } catch (failure: ServiceFailure) {
                    if (failure.status == 404 && failure.code == "message_not_found")
                        controller.receiptAccepted(id)
                    else if (failure.status == 429) break else throw failure
                }
            }
        }
}
