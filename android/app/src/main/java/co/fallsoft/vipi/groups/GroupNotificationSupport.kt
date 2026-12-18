package co.fallsoft.vipi.groups

import co.fallsoft.vipi.crypto.VaultStore
import java.util.UUID

internal data class GroupAlertCandidate(
    val group: GroupSnapshot,
    val message: GroupMessage,
    val pending: Boolean,
)

/**
 * Pure and vault-transactional helpers for Groups v2 shade notifications, mention matching,
 * dismissal tracking, and pruning stale pending invitations once a member has been admitted.
 */
internal object GroupNotificationSupport {
    const val POSTED_GROUP_NOTIFICATION_KIND = "posted-group-notification"
    private const val RECENT_UNREAD_SCAN_LIMIT = 30

    fun isSelfMentioned(message: GroupMessage, account: UUID, selfUsername: String?): Boolean {
        if (message.features.reply?.sender == account) return true
        val handle = selfUsername?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val pattern =
            Regex(
                "(^|[^\\p{L}\\p{N}_])@${Regex.escape(handle)}(?![\\p{L}\\p{N}_])",
                RegexOption.IGNORE_CASE,
            )
        return pattern.containsMatchIn(message.text)
    }

    fun isMessageAlertable(
        group: GroupSnapshot,
        prefs: GroupPreferences,
        message: GroupMessage,
        account: UUID,
        selfUsername: String?,
        blockedPeers: Set<UUID>,
    ): Boolean {
        if (prefs.muted || group.pushLevel == GroupPushLevel.MUTED) return false
        if (message.delivery != GroupDelivery.RECEIVED) return false
        if (message.sender == account || message.sender in blockedPeers) return false
        if (message.silent || message.withheldReason != null || message.features.isNonTimelineEvent)
            return false
        if (prefs.isRead(message)) return false
        if (
            group.pushLevel == GroupPushLevel.MENTIONS &&
                !isSelfMentioned(message, account, selfUsername)
        ) {
            return false
        }
        return true
    }

    fun latestAlertableUnread(
        store: GroupsStore,
        group: GroupSnapshot,
        account: UUID,
        selfUsername: String?,
        blockedPeers: Set<UUID>,
    ): GroupAlertCandidate? {
        if (group.pushLevel == GroupPushLevel.MUTED) return null
        return store.vault.transaction {
            val prefs = store.preferencesInTransaction(group.id)
            if (prefs.muted) return@transaction null
            val recent =
                GroupsStore.pageGroupHistoryInTransaction(
                    store.vault,
                    group.id,
                    before = null,
                    limit = RECENT_UNREAD_SCAN_LIMIT,
                )
            val alertable =
                recent
                    .asSequence()
                    .map { it.second }
                    .firstOrNull { msg ->
                        isMessageAlertable(group, prefs, msg, account, selfUsername, blockedPeers)
                    } ?: return@transaction null
            val postedId =
                store.vault
                    .get(POSTED_GROUP_NOTIFICATION_KIND, group.id.toString())
                    ?.toString(Charsets.UTF_8)
            GroupAlertCandidate(
                group = group,
                message = alertable,
                pending = postedId != alertable.renderID,
            )
        }
    }

    fun markPosted(store: GroupsStore, deliveries: Map<UUID, String>) {
        if (deliveries.isEmpty()) return
        store.vault.transaction {
            for ((groupId, messageId) in deliveries) {
                store.vault.put(
                    POSTED_GROUP_NOTIFICATION_KIND,
                    groupId.toString(),
                    messageId.toByteArray(Charsets.UTF_8),
                )
            }
        }
    }

    fun clearPostedInTransaction(vault: VaultStore, groupId: UUID) {
        vault.remove(POSTED_GROUP_NOTIFICATION_KIND, groupId.toString())
    }

    fun pruneAdmittedPendingLists(snapshot: GroupSnapshot): GroupSnapshot {
        if (snapshot.invitations.isEmpty() && snapshot.joinRequests.isEmpty()) return snapshot
        if (snapshot.isCompactSummary && snapshot.members.isEmpty()) return snapshot
        val memberIds = snapshot.members.mapTo(HashSet()) { it.id }
        val cleanInvitations =
            snapshot.invitations.filter { it.state == "pending" && it.user !in memberIds }
        val cleanRequests =
            snapshot.joinRequests.filter {
                it.state == "join_requested" && it.userId !in memberIds
            }
        return if (
            cleanInvitations.size == snapshot.invitations.size &&
                cleanRequests.size == snapshot.joinRequests.size
        ) {
            snapshot
        } else {
            snapshot.copy(invitations = cleanInvitations, joinRequests = cleanRequests)
        }
    }
}
