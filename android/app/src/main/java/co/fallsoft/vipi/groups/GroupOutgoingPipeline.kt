package co.fallsoft.vipi.groups

import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.MessageActionDraft
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.Utf8ByteBounds
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cohesive outgoing enqueue and delivery pipeline for [GroupsSession]. Keeps draft clearing atomic
 * with local `QUEUED` persistence, serializes against [GroupsSession.draftDebouncer], and hops to
 * [Dispatchers.Main.immediate] before mutating Compose-observed session state.
 */
internal object GroupOutgoingPipeline {
    private const val UNCONFIRMED_GROUP_NOTICE =
        "The people in this group haven’t been confirmed securely. Ask an existing admin to approve the change before sending."

    private fun localized(session: GroupsSession, resId: Int, fallback: String): String =
        session.appContext?.getString(resId) ?: fallback

    private suspend fun postNotice(session: GroupsSession, resId: Int, fallback: String) {
        val message = localized(session, resId, fallback)
        withContext(Dispatchers.Main.immediate) {
            if (!session.closed) session.notice = message
        }
    }

    suspend fun persistOutgoingGroupMessage(
        session: GroupsSession,
        group: GroupSnapshot,
        text: String,
        features: ChatFeatures,
        silent: Boolean,
        attachments: List<AttachmentManifest>,
    ): GroupMessage? {
        val hasAttachments = attachments.isNotEmpty() && group.isV2
        if ((!hasAttachments && text.isBlank()) || Utf8ByteBounds.exceeds(text, 32768)) {
            postNotice(
                session,
                R.string.group_error_message_too_long,
                "Write a message up to 32 KB before sending.",
            )
            return null
        }
        require(features.reaction == null)
        if (!session.isActive(group.id)) {
            postNotice(
                session,
                R.string.group_error_unconfirmed_members,
                UNCONFIRMED_GROUP_NOTICE,
            )
            return null
        }
        val approved =
            withContext(session.ioDispatcher) {
                val conflict =
                    session.store.vault.transaction {
                        session.store.vault.get(
                            "group-membership-conflict",
                            group.id.toString(),
                        ) != null
                    }
                if (conflict) return@withContext null
                val current = session.membership.current(group.id) ?: return@withContext null
                val isCompactV2 = group.isV2 && (group.isCompactSummary || group.members.isEmpty())
                val allowed =
                    if (isCompactV2) current.contains(session.account) else current.matches(group)
                if (allowed) current else null
            }
        if (session.closed) return null
        if (approved == null) {
            postNotice(
                session,
                R.string.group_error_unconfirmed_members,
                UNCONFIRMED_GROUP_NOTICE,
            )
            return null
        }
        val effectiveSilent = silent || features.isNonTimelineEvent
        val message =
            GroupMessage(
                UUID.randomUUID(),
                group.id,
                group.epoch,
                approved.revision,
                session.account,
                text,
                ServerClock.shared.effectiveServerNowMs(),
                GroupDelivery.QUEUED,
                features = features,
                silent = effectiveSilent,
                attachments =
                    if (group.isV2) {
                        attachments.take(GroupsV2Policy.MAX_ATTACHMENTS_PER_MESSAGE)
                    } else emptyList(),
            )
        val saveInTransaction = { clearDraft: Boolean ->
            session.store.vault.transaction {
                session.store.saveMessageInTransaction(message)
                if (!features.isNonTimelineEvent && clearDraft) {
                    MessageActionDraft.removeIfMatchingInTransaction(
                        session.store.vault,
                        ConversationRef.Group(group.id),
                        features,
                    )
                    if (session.store.draftInTransaction(group.id) == text) {
                        session.store.saveDraftInTransaction(group.id, "")
                    }
                }
            }
        }
        if (!features.isNonTimelineEvent && session.isDraftDebouncerInitialized()) {
            var committed = false
            session.draftDebouncer.runSerializedWriteAndClearIfUnchanged(
                key = group.id,
                expectedText = text,
            ) { clearDraft ->
                saveInTransaction(clearDraft)
                committed = true
            }
            if (!committed) return null
        } else {
            withContext(session.ioDispatcher) { saveInTransaction(true) }
        }
        return if (session.closed) null else message
    }

    suspend fun enqueueOutgoing(
        session: GroupsSession,
        group: GroupSnapshot,
        text: String,
        features: ChatFeatures,
        silent: Boolean,
        attachments: List<AttachmentManifest>,
        mentionUserIds: List<UUID>,
        onCommitted: (GroupMessage) -> Unit,
    ): GroupMessage? {
        val message =
            persistOutgoingGroupMessage(session, group, text, features, silent, attachments)
                ?: return null
        withContext(Dispatchers.Main.immediate) {
            if (session.closed) return@withContext
            if (!features.isNonTimelineEvent) {
                onCommitted(message)
                session.committed(message)
            }
            session.revision++
        }
        if (session.closed) return null
        session.outboxDispatcher.enqueue(message.id) {
            deliverQueuedMessage(session, message, mentionUserIds, silent = false)
        }
        return message
    }

    suspend fun send(
        session: GroupsSession,
        group: GroupSnapshot,
        text: String,
        features: ChatFeatures,
        silent: Boolean,
        attachments: List<AttachmentManifest>,
        mentionUserIds: List<UUID>,
        onCommitted: (GroupMessage) -> Unit,
    ): Boolean {
        val message =
            persistOutgoingGroupMessage(session, group, text, features, silent, attachments)
                ?: return false
        withContext(Dispatchers.Main.immediate) {
            if (session.closed) return@withContext
            if (!features.isNonTimelineEvent) {
                onCommitted(message)
                session.committed(message)
            }
            session.revision++
        }
        if (session.closed) return false
        retry(session, message, mentionUserIds, silent = false)
        return true
    }

    suspend fun retry(
        session: GroupsSession,
        message: GroupMessage,
        mentionUserIds: List<UUID>,
        silent: Boolean,
    ) {
        if (session.closed) return
        session.outboxDispatcher.runExclusive(message.id) {
            deliverQueuedMessage(session, message, mentionUserIds, silent)
        }
    }

    /**
     * Re-reads persisted delivery state before any crypto or network work so a stale `.queued`
     * snapshot for an already-accepted, deleted, or terminal message is a strict no-op.
     */
    internal suspend fun deliverQueuedMessageIfPending(
        store: GroupsStore,
        ioDispatcher: CoroutineDispatcher,
        isClosed: () -> Boolean,
        message: GroupMessage,
        deliver: suspend (GroupMessage) -> Boolean,
    ): Boolean {
        if (isClosed()) return false
        val persisted = withContext(ioDispatcher) { store.message(message.group, message.id) }
        if (isClosed()) return false
        if (
            persisted == null ||
                (persisted.delivery != GroupDelivery.QUEUED &&
                    persisted.delivery != GroupDelivery.FAILED)
        ) {
            return true
        }
        return deliver(persisted)
    }

    private suspend fun deliverQueuedMessage(
        session: GroupsSession,
        message: GroupMessage,
        mentionUserIds: List<UUID>,
        silent: Boolean,
    ): Boolean {
        if (session.closed) return false
        return try {
            deliverQueuedMessageIfPending(
                store = session.store,
                ioDispatcher = session.ioDispatcher,
                isClosed = { session.closed },
                message = message,
            ) { persisted ->
                if (!silent) withContext(Dispatchers.Main.immediate) { session.notice = null }
                val activeGroup = session.group(persisted.group)
                require(
                    session.isActive(persisted.group) && activeGroup?.role(session.account) != null
                ) {
                    localized(
                        session,
                        R.string.group_error_not_member,
                        "You’re no longer in this group. Your saved messages remain on this device.",
                    )
                }
                val now = ServerClock.shared.effectiveServerNowMs()
                if (now >= Math.addExact(persisted.createdAt, MessageJournal.TTL)) {
                    withContext(session.ioDispatcher) {
                        session.store.saveMessage(persisted.copy(delivery = GroupDelivery.EXPIRED))
                    }
                    withContext(Dispatchers.Main.immediate) {
                        if (!session.closed) session.revision++
                    }
                    return@deliverQueuedMessageIfPending false
                }
                if (activeGroup.isV2) {
                    deliverV2QueuedMessage(session, activeGroup, persisted, mentionUserIds, now)
                } else {
                    deliverV1QueuedMessage(session, persisted, now)
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (!silent && !session.closed) {
                withContext(Dispatchers.Main.immediate) {
                    if (!session.closed) {
                        session.notice = GroupsSession.explanation(error, session.appContext)
                    }
                }
            }
            false
        }
    }

    internal data class V2FailurePersistOutcome(val alreadyAccepted: Boolean, val changed: Boolean)

    internal fun recordV2SendFailureInTransaction(
        store: GroupsStore,
        message: GroupMessage,
        failure: ServiceFailure,
        isConflict: Boolean = failure.code == "group_request_conflict" || failure.status == 409,
    ): V2FailurePersistOutcome =
        store.vault.transaction {
            val latest = store.messageInTransaction(message.group, message.id) ?: message
            if (
                latest.delivery == GroupDelivery.ACCEPTED ||
                    latest.delivery == GroupDelivery.RECEIVED
            ) {
                return@transaction V2FailurePersistOutcome(
                    alreadyAccepted = isConflict,
                    changed = isConflict,
                )
            }
            val next = mapSendFailure(failure, latest.delivery)
            if (next != latest.delivery) {
                store.saveMessageInTransaction(latest.copy(delivery = next))
                V2FailurePersistOutcome(alreadyAccepted = false, changed = true)
            } else {
                V2FailurePersistOutcome(alreadyAccepted = false, changed = false)
            }
        }

    private suspend fun deliverV2QueuedMessage(
        session: GroupsSession,
        activeGroup: GroupSnapshot,
        message: GroupMessage,
        mentionUserIds: List<UUID>,
        now: Long,
    ): Boolean {
        try {
            session.v2.sendBroadcastMessage(
                group = activeGroup,
                message = message,
                blockedPeers = session.blockedPeersProvider(),
                mentionUserIds = mentionUserIds,
                uploadAttachment = session.uploadAttachment,
                nowMs = now,
            )
        } catch (failure: ServiceFailure) {
            if (failure.code == "group_epoch_changed" || failure.code == "stale_group_epoch") {
                val updated = suspendRunCatching {
                    session.v2.syncRosterDelta(activeGroup)
                }
                    .getOrNull()
                if (updated != null) {
                    withContext(Dispatchers.Main.immediate) {
                        if (!session.closed) session.put(updated)
                    }
                }
            }
            val isConflict = failure.code == "group_request_conflict" || failure.status == 409
            if (isConflict) {
                suspendRunCatching {
                    session.v2.syncGroupBroadcasts(activeGroup, session.blockedPeersProvider())
                }
            }
            val outcome =
                withContext(session.ioDispatcher) {
                    recordV2SendFailureInTransaction(
                        store = session.store,
                        message = message,
                        failure = failure,
                        isConflict = isConflict,
                    )
                }
            if (outcome.changed) {
                withContext(Dispatchers.Main.immediate) {
                    if (!session.closed) session.revision++
                }
            }
            if (outcome.alreadyAccepted) return true
            throw failure
        }
        withContext(Dispatchers.Main.immediate) { if (!session.closed) session.revision++ }
        return true
    }

    private suspend fun deliverV1QueuedMessage(
        session: GroupsSession,
        message: GroupMessage,
        now: Long,
    ): Boolean {
        val saved =
            withContext(session.ioDispatcher) {
                session.crypto.pending(message.group, message.id)
            }
        val fanout =
            if (saved != null) saved
            else {
                val current = session.api.detail(message.group)
                withContext(Dispatchers.Main.immediate) {
                    if (!session.closed) session.put(current)
                }
                if (current.epoch != message.epoch) {
                    withContext(session.ioDispatcher) {
                        session.store.saveMessage(
                            message.copy(delivery = GroupDelivery.MEMBERSHIP_CHANGED)
                        )
                    }
                    withContext(Dispatchers.Main.immediate) {
                        if (!session.closed) session.revision++
                    }
                    error(
                        localized(
                            session,
                            R.string.group_error_changed_review_info,
                            "The group changed. Review Group info, then send this message again.",
                        )
                    )
                }
                for (member in current.members.filter { it.id != session.account }) {
                    if (session.needsIdentityReview(member.id)) {
                        withContext(session.ioDispatcher) {
                            session.store.saveMessage(
                                message.copy(delivery = GroupDelivery.IDENTITY_CHANGED)
                            )
                        }
                        withContext(Dispatchers.Main.immediate) {
                            if (!session.closed) session.revision++
                        }
                        throw PeerIdentityChanged(member.id)
                    }
                    session.preparePeer(member.id)
                }
                withContext(session.ioDispatcher) {
                    session.crypto.prepare(message, current, now)
                }
            }
        try {
            val response = session.api.send(fanout)
            withContext(session.ioDispatcher) { session.crypto.accepted(response, fanout) }
        } catch (failure: ServiceFailure) {
            val state = mapSendFailure(failure, message.delivery)
            if (state != message.delivery) {
                withContext(session.ioDispatcher) {
                    session.store.saveMessage(message.copy(delivery = state))
                }
                withContext(Dispatchers.Main.immediate) {
                    if (!session.closed) session.revision++
                }
            }
            throw failure
        }
        withContext(Dispatchers.Main.immediate) { if (!session.closed) session.revision++ }
        return true
    }

    private fun mapSendFailure(failure: ServiceFailure, fallback: GroupDelivery): GroupDelivery =
        when {
            failure.code in
                setOf(
                    "group_epoch_changed",
                    "stale_group_epoch",
                    "group_recipients_changed",
                    "group_unavailable",
                    "group_member_unavailable",
                ) -> GroupDelivery.MEMBERSHIP_CHANGED
            failure.code in setOf("recipient_identity_changed", "peer_identity_review_required") ->
                GroupDelivery.IDENTITY_CHANGED
            failure.code in
                setOf(
                    "chat_features_unavailable",
                    "media_unavailable",
                    "media_not_ready",
                    "group_request_conflict",
                ) || failure.status == 409 -> GroupDelivery.FAILED
            else -> fallback
        }
}
