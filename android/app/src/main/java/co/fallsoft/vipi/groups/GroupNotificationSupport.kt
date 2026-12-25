package co.fallsoft.vipi.groups

import android.util.Log
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.etiquette.GroupEtiquettePreferenceMode
import java.util.UUID

internal enum class GroupAlertSkipReason(val wire: String) {
    MUTED("muted"),
    PUSH_LEVEL_MUTED("push_level_muted"),
    ETIQUETTE_SILENT("etiquette_silent"),
    DELIVERY_NOT_RECEIVED("delivery_not_received"),
    SELF_OR_BLOCKED("self_or_blocked"),
    SILENT_OR_WITHHELD_OR_NON_TIMELINE("silent_or_withheld_or_non_timeline"),
    ALREADY_READ("already_read"),
    MENTIONS_ONLY_UNMATCHED("mentions_only_unmatched"),
    ALREADY_POSTED("already_posted"),
    NO_RECENT_MESSAGES("no_recent_messages"),
}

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

    fun alertSkipReason(
        group: GroupSnapshot,
        prefs: GroupPreferences,
        message: GroupMessage,
        account: UUID,
        selfUsername: String?,
        blockedPeers: Set<UUID>,
    ): GroupAlertSkipReason? =
        when {
            prefs.muted -> GroupAlertSkipReason.MUTED
            group.pushLevel == GroupPushLevel.MUTED -> GroupAlertSkipReason.PUSH_LEVEL_MUTED
            group.etiquetteMode == GroupEtiquettePreferenceMode.SILENT ->
                GroupAlertSkipReason.ETIQUETTE_SILENT
            message.delivery != GroupDelivery.RECEIVED -> GroupAlertSkipReason.DELIVERY_NOT_RECEIVED
            message.sender == account || message.sender in blockedPeers ->
                GroupAlertSkipReason.SELF_OR_BLOCKED
            message.silent ||
                message.withheldReason != null ||
                message.features.isNonTimelineEvent ->
                GroupAlertSkipReason.SILENT_OR_WITHHELD_OR_NON_TIMELINE
            prefs.isRead(message) -> GroupAlertSkipReason.ALREADY_READ
            group.pushLevel == GroupPushLevel.MENTIONS &&
                !isSelfMentioned(message, account, selfUsername) ->
                GroupAlertSkipReason.MENTIONS_ONLY_UNMATCHED
            else -> null
        }

    fun isMessageAlertable(
        group: GroupSnapshot,
        prefs: GroupPreferences,
        message: GroupMessage,
        account: UUID,
        selfUsername: String?,
        blockedPeers: Set<UUID>,
    ): Boolean = alertSkipReason(group, prefs, message, account, selfUsername, blockedPeers) == null

    fun latestAlertableUnread(
        store: GroupsStore,
        group: GroupSnapshot,
        account: UUID,
        selfUsername: String?,
        blockedPeers: Set<UUID>,
    ): GroupAlertCandidate? {
        if (group.pushLevel == GroupPushLevel.MUTED) {
            logSkip(group.id, GroupAlertSkipReason.PUSH_LEVEL_MUTED)
            return null
        }
        if (group.etiquetteMode == GroupEtiquettePreferenceMode.SILENT) {
            logSkip(group.id, GroupAlertSkipReason.ETIQUETTE_SILENT)
            return null
        }
        return store.vault.transaction {
            val prefs = store.preferencesInTransaction(group.id)
            if (prefs.muted) {
                logSkip(group.id, GroupAlertSkipReason.MUTED)
                return@transaction null
            }
            val recent =
                GroupsStore.pageGroupHistoryInTransaction(
                    store.vault,
                    group.id,
                    before = null,
                    limit = RECENT_UNREAD_SCAN_LIMIT,
                )
            if (recent.isEmpty()) {
                logSkip(group.id, GroupAlertSkipReason.NO_RECENT_MESSAGES)
                return@transaction null
            }
            var newestSkipReason: GroupAlertSkipReason? = null
            val heldIds =
                EtiquetteHoldStore.heldMessageIdsInTransaction(
                    store.vault,
                    group.id,
                    isGroup = true,
                )
            val alertable =
                recent
                    .asSequence()
                    .map { it.second }
                    .firstOrNull { msg ->
                        if (msg.id in heldIds) {
                            if (newestSkipReason == null) {
                                newestSkipReason =
                                    GroupAlertSkipReason.SILENT_OR_WITHHELD_OR_NON_TIMELINE
                            }
                            return@firstOrNull false
                        }
                        val reason =
                            alertSkipReason(
                                group,
                                prefs,
                                msg,
                                account,
                                selfUsername,
                                blockedPeers,
                            )
                        if (reason != null && newestSkipReason == null) {
                            newestSkipReason = reason
                        }
                        reason == null
                    }
                    ?: run {
                        logSkip(
                            group.id,
                            newestSkipReason ?: GroupAlertSkipReason.NO_RECENT_MESSAGES,
                            scanned = recent.size,
                        )
                        return@transaction null
                    }
            val postedId =
                store.vault
                    .get(POSTED_GROUP_NOTIFICATION_KIND, group.id.toString())
                    ?.toString(Charsets.UTF_8)
            val pending = postedId != alertable.renderID
            if (!pending) {
                logSkip(group.id, GroupAlertSkipReason.ALREADY_POSTED, scanned = recent.size)
            }
            GroupAlertCandidate(
                group = group,
                message = alertable,
                pending = pending,
            )
        }
    }

    private fun logSkip(groupId: UUID, reason: GroupAlertSkipReason, scanned: Int = 0) {
        runCatching {
            Log.i(
                "GroupNotif",
                "group_alert_skip gid=${groupId.toString().take(8)} reason=${reason.wire} scanned=$scanned",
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
