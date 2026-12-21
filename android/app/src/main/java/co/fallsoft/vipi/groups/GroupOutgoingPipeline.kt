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

    private suspend fun deliverQueuedMessage(
        session: GroupsSession,
        message: GroupMessage,
        mentionUserIds: List<UUID>,
        silent: Boolean,
    ): Boolean {
        if (session.closed) return false
        if (!silent) withContext(Dispatchers.Main.immediate) { session.notice = null }
        try {
            val activeGroup = session.group(message.group)
            require(session.isActive(message.group) && activeGroup?.role(session.account) != null) {
                localized(
                    session,
                    R.string.group_error_not_member,
                    "You’re no longer in this group. Your saved messages remain on this device.",
                )
            }
            val now = ServerClock.shared.effectiveServerNowMs()
            if (now >= Math.addExact(message.createdAt, MessageJournal.TTL)) {
                withContext(session.ioDispatcher) {
                    session.store.saveMessage(message.copy(delivery = GroupDelivery.EXPIRED))
                }
                withContext(Dispatchers.Main.immediate) {
                    if (!session.closed) session.revision++
                }
                return false
            }
            if (activeGroup.isV2) {
                return deliverV2QueuedMessage(session, activeGroup, message, mentionUserIds, now)
            }
            return deliverV1QueuedMessage(session, message, now)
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
            return false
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
            if (failure.code == "group_request_conflict" || failure.status == 409) {
                suspendRunCatching {
                    session.v2.syncGroupBroadcasts(activeGroup, session.blockedPeersProvider())
                }
                val accepted =
                    withContext(session.ioDispatcher) {
                        session.store.message(message.group, message.id)?.delivery ==
                            GroupDelivery.ACCEPTED
                    }
                if (accepted) {
                    withContext(Dispatchers.Main.immediate) {
                        if (!session.closed) session.revision++
                    }
                    return true
                }
            }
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
