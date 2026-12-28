package co.fallsoft.vipi.app

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.pm.ShortcutManagerCompat
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.acceptedThreads
import co.fallsoft.vipi.chat.isMessageRequestLive
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.media.ShareInboxStorage
import co.fallsoft.vipi.media.ShareTargetEntry
import co.fallsoft.vipi.notifications.NotificationAvatarIcons
import java.util.UUID

/**
 * Publishes recency-sorted Direct Share dynamic shortcuts with real circular avatars strictly for
 * trusted contacts, Groups v2, and "Me". Wiped atomically via [clearAllShortcuts] on sign-out,
 * guest-only mode, and account deletion.
 */
internal object ShareDirectShortcuts {
    private const val MAX_DYNAMIC_SHORTCUTS = 8
    const val EXTRA_DIRECT_SHARE_TARGET_ID = NotificationAvatarIcons.EXTRA_DIRECT_SHARE_TARGET_ID

    fun shortcutIdFor(targetId: String): String = NotificationAvatarIcons.shortcutIdFor(targetId)

    fun targetIdFromShortcutId(shortcutId: String?): String? =
        NotificationAvatarIcons.targetIdFromShortcutId(shortcutId)

    fun resolvePreselectedTargetId(intent: Intent?, stagedShortcutId: String? = null): String? {
        val shortcutExtra =
            if (intent != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID)
            } else {
                null
            }
        val directExtra = intent?.getStringExtra(EXTRA_DIRECT_SHARE_TARGET_ID)
        return targetIdFromShortcutId(shortcutExtra)
            ?: directExtra?.trim()?.takeIf { it.isNotEmpty() }
            ?: targetIdFromShortcutId(stagedShortcutId)
    }

    private data class RankedTargetCandidate(
        val entry: ShareTargetEntry,
        val lastActivityMs: Long,
        val threadOrderIndex: Int,
    )

    /**
     * Pure recency comparator placing `"Me"` pinned at index 0 followed by trusted 1:1 contacts AND
     * active Groups v2 interleaved by `lastActivityMs` descending (falling back to recent thread
     * order, DMs before groups, then display name).
     */
    fun sortTargetsByRecency(
        targets: List<ShareTargetEntry>,
        lastActivityByTargetMs: Map<String, Long> = emptyMap(),
        threadOrderByPeer: Map<String, Int> = emptyMap(),
    ): List<ShareTargetEntry> {
        val meEntries = targets.filter { it.isMe }
        val conversations = targets.filter { !it.isMe }
        val ranked =
            conversations
                .map { entry ->
                    RankedTargetCandidate(
                        entry = entry,
                        lastActivityMs = (lastActivityByTargetMs[entry.id] ?: 0L).coerceAtLeast(0L),
                        threadOrderIndex = threadOrderByPeer[entry.id] ?: Int.MAX_VALUE,
                    )
                }
                .sortedWith(
                    compareByDescending<RankedTargetCandidate> { it.lastActivityMs }
                        .thenBy { it.threadOrderIndex }
                        .thenBy { it.entry.isGroup }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.entry.displayName }
                        .thenBy { it.entry.id }
                )
                .map { it.entry }
        return meEntries + ranked
    }

    /**
     * Pure roster projection exporting `"Me"` pinned at rank 0, trusted non-blocked/non-pending 1:1
     * friends (ordered by recent threads then display name), and active Groups v2 memberships.
     */
    fun buildTrustedTargets(
        meLabel: String,
        ownId: UUID?,
        contacts: Map<UUID, ChatProfile>,
        acceptedThreadPeerIds: List<UUID>,
        acceptedPeers: Set<UUID>,
        blockedPeers: Set<UUID>,
        pendingRequestPeers: Set<UUID>,
        activeGroups: List<GroupSnapshot>,
        peersNeedingRecovery: Set<UUID> = emptySet(),
        isMessageRequestLive: (UUID) -> Boolean = { it in pendingRequestPeers },
        fallbackName: (UUID) -> String = { it.toString() },
    ): List<ShareTargetEntry> {
        val meEntry =
            ShareTargetEntry(
                id = ShareReceiveActivity.TARGET_ME_ID,
                displayName = meLabel.ifBlank { "Me" },
                handle = null,
                isGroup = false,
                isMe = true,
            )
        val seen = hashSetOf(meEntry.id)
        val threadOrderByPeer = HashMap<String, Int>()
        acceptedThreadPeerIds.forEachIndexed { idx, peer ->
            threadOrderByPeer.putIfAbsent(peer.toString(), idx)
        }
        val entries = mutableListOf(meEntry)

        val orderedPeerIds =
            (acceptedThreadPeerIds +
                    contacts.values
                        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
                        .map { it.id })
                .distinct()
        for (peerId in orderedPeerIds) {
            if (
                peerId == ownId ||
                    peerId !in acceptedPeers ||
                    peerId in blockedPeers ||
                    peerId in pendingRequestPeers ||
                    peerId in peersNeedingRecovery ||
                    isMessageRequestLive(peerId)
            ) {
                continue
            }
            val idStr = peerId.toString()
            if (!seen.add(idStr)) continue
            val profile = contacts[peerId]
            val name =
                profile?.displayName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: profile?.username?.trim()?.takeIf { it.isNotEmpty() }
                    ?: fallbackName(peerId).trim().takeIf { it.isNotEmpty() }
                    ?: continue
            val handle = profile?.username?.trim()?.takeIf { it.isNotEmpty() }?.let { "@$it" }
            entries +=
                ShareTargetEntry(
                    id = idStr,
                    displayName = name,
                    handle = handle,
                    isGroup = false,
                    isMe = false,
                )
        }

        val sortedGroups =
            activeGroups
                .filter { group -> group.isV2 && (ownId == null || group.role(ownId) != null) }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
        for (group in sortedGroups) {
            val idStr = group.id.toString()
            if (!seen.add(idStr)) continue
            val title = group.title.trim().takeIf { it.isNotEmpty() } ?: continue
            entries +=
                ShareTargetEntry(
                    id = idStr,
                    displayName = title,
                    handle = null,
                    isGroup = true,
                    isMe = false,
                )
        }
        return sortTargetsByRecency(entries, threadOrderByPeer = threadOrderByPeer)
    }

    /**
     * Synchronizes `ShareInboxStorage` (`share-targets.json`), offline avatar thumbnails, and
     * Android Direct Share shortcuts on a background thread. Clears all three atomically when
     * signed out, guest-only, or undergoing account deletion.
     */
    fun syncTrustedTargets(
        context: Context,
        session: ChatSession?,
        isSignedIn: Boolean,
        isGuest: Boolean,
        deletionActive: Boolean,
    ): List<ShareTargetEntry> {
        if (!isSignedIn || isGuest || deletionActive || session == null || session.isGuest) {
            ShareInboxStorage.clearTrustedTargets(context.noBackupFilesDir)
            clearAllShortcuts(context)
            return emptyList()
        }
        if (!session.ready || session.isSessionClosed) return emptyList()
        val meLabel = context.getString(R.string.share_target_me)
        val groupsSession = session.groups
        val activeGroups =
            groupsSession?.let { gs -> gs.groups.filter { gs.isActive(it.id) } }.orEmpty()
        val acceptedThreads = session.acceptedThreads
        val lastActivityByTargetMs = HashMap<String, Long>()
        for (thread in acceptedThreads) {
            val ts = thread.latest?.displayTimeMs ?: 0L
            if (ts > 0L) lastActivityByTargetMs[thread.peer.toString()] = ts
        }
        if (groupsSession != null) {
            for (group in activeGroups) {
                val latestCreatedAt =
                    groupsSession
                        .pageMessages(group.id, before = null, limit = 1)
                        .firstOrNull()
                        ?.second
                        ?.createdAt ?: 0L
                if (latestCreatedAt > 0L) {
                    lastActivityByTargetMs[group.id.toString()] = latestCreatedAt
                }
            }
        }
        val threadOrderByPeer = HashMap<String, Int>()
        acceptedThreads.forEachIndexed { idx, thread ->
            threadOrderByPeer.putIfAbsent(thread.peer.toString(), idx)
        }
        val ownId = session.profile?.id
        val unsortedTargets =
            buildTrustedTargets(
                meLabel = meLabel,
                ownId = ownId,
                contacts = session.contacts,
                acceptedThreadPeerIds = acceptedThreads.map { it.peer },
                acceptedPeers = session.acceptedPeers,
                blockedPeers = session.blockedPeers,
                pendingRequestPeers = session.pendingRequestPeers,
                activeGroups = activeGroups,
                peersNeedingRecovery = session.peersNeedingRecovery,
                isMessageRequestLive = session::isMessageRequestLive,
                fallbackName = session::name,
            )
        val targets =
            sortTargetsByRecency(
                targets = unsortedTargets,
                lastActivityByTargetMs = lastActivityByTargetMs,
                threadOrderByPeer = threadOrderByPeer,
            )
        val avatarBytesByKey = HashMap<String, ByteArray?>()
        if (ownId != null) {
            avatarBytesByKey[ShareReceiveActivity.TARGET_ME_ID] = session.avatar(ownId)?.jpeg
        }
        for (target in targets) {
            if (target.isMe || target.isGroup) continue
            val peerId = runCatching { UUID.fromString(target.id) }.getOrNull() ?: continue
            avatarBytesByKey[target.id] = session.avatar(peerId)?.jpeg
        }
        NotificationAvatarIcons.syncAvatarCache(
            context = context,
            avatarsByKey = avatarBytesByKey,
            retainKeys = targets.mapTo(HashSet()) { it.id },
        )
        ShareInboxStorage.exportTrustedTargets(context.noBackupFilesDir, targets)
        updateTrustedShortcuts(context, targets)
        return targets
    }

    fun updateTrustedShortcuts(context: Context, targets: List<ShareTargetEntry>) {
        val maxAllowed =
            minOf(
                MAX_DYNAMIC_SHORTCUTS,
                ShortcutManagerCompat.getMaxShortcutCountPerActivity(context).coerceAtLeast(0),
            )
        if (maxAllowed == 0) return
        val prioritized =
            targets
                .distinctBy { it.id }
                .sortedWith(compareByDescending<ShareTargetEntry> { it.isMe })
                .take(maxAllowed)
        val shortcuts = prioritized.mapIndexed { index, target ->
            val avatarIcon =
                NotificationAvatarIcons.loadPersonIcon(
                    context = context,
                    key = target.id,
                    displayName = target.displayName,
                )
            NotificationAvatarIcons.buildConversationShortcut(
                context = context,
                targetId = target.id,
                displayName = target.displayName,
                isGroup = target.isGroup,
                isMe = target.isMe,
                rank = index,
                icon = avatarIcon,
            )
        }
        val desiredIds = shortcuts.mapTo(HashSet()) { it.id }
        val staleIds = runCatching {
            ShortcutManagerCompat.getShortcuts(
                    context,
                    ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or
                        ShortcutManagerCompat.FLAG_MATCH_CACHED,
                )
                .map { it.id }
                .filter { it !in desiredIds }
        }
            .getOrDefault(emptyList())
        if (staleIds.isNotEmpty()) {
            runCatching { ShortcutManagerCompat.removeDynamicShortcuts(context, staleIds) }
            runCatching { ShortcutManagerCompat.removeLongLivedShortcuts(context, staleIds) }
        }
        // Push from lowest rank to highest rank so the most recent conversations receive the
        // freshest push signal for Android's Direct Share ranking engine.
        for (shortcut in shortcuts.asReversed()) {
            runCatching { ShortcutManagerCompat.pushDynamicShortcut(context, shortcut) }
        }
    }

    fun clearAllShortcuts(context: Context) {
        val existingIds = runCatching {
            ShortcutManagerCompat.getShortcuts(
                    context,
                    ShortcutManagerCompat.FLAG_MATCH_DYNAMIC or
                        ShortcutManagerCompat.FLAG_MATCH_CACHED,
                )
                .map { it.id }
        }
            .getOrDefault(emptyList())
        runCatching { ShortcutManagerCompat.removeAllDynamicShortcuts(context) }
        if (existingIds.isNotEmpty()) {
            runCatching { ShortcutManagerCompat.removeLongLivedShortcuts(context, existingIds) }
        }
        NotificationAvatarIcons.clearCache(context)
    }
}
