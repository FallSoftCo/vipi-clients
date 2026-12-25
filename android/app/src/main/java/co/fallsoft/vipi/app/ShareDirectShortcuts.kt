package co.fallsoft.vipi.app

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.Person
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.acceptedThreads
import co.fallsoft.vipi.chat.isMessageRequestLive
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.media.ShareInboxStorage
import co.fallsoft.vipi.media.ShareTargetEntry
import java.util.UUID

/**
 * Publishes Direct Share dynamic shortcuts strictly for trusted contacts, Groups v2, and "Me".
 * Wiped atomically via [clearAllShortcuts] on sign-out, guest-only mode, and account deletion.
 */
internal object ShareDirectShortcuts {
    private const val SHORTCUT_CATEGORY_SHARE = "co.fallsoft.vipi.category.SHARE_TARGET"
    private const val SHORTCUT_ID_PREFIX = "share-target-"
    private const val MAX_DYNAMIC_SHORTCUTS = 8
    const val EXTRA_DIRECT_SHARE_TARGET_ID = "co.fallsoft.vipi.extra.DIRECT_SHARE_TARGET_ID"

    fun shortcutIdFor(targetId: String): String = "$SHORTCUT_ID_PREFIX$targetId"

    fun targetIdFromShortcutId(shortcutId: String?): String? {
        val raw = shortcutId?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return if (raw.startsWith(SHORTCUT_ID_PREFIX)) {
            raw.removePrefix(SHORTCUT_ID_PREFIX).takeIf { it.isNotBlank() }
        } else {
            raw
        }
    }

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
        val targets = ArrayList<ShareTargetEntry>()
        val seen = HashSet<String>()
        val meEntry =
            ShareTargetEntry(
                id = ShareReceiveActivity.TARGET_ME_ID,
                displayName = meLabel.ifBlank { "Me" },
                handle = null,
                isGroup = false,
                isMe = true,
            )
        targets += meEntry
        seen += meEntry.id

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
            targets +=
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
            targets +=
                ShareTargetEntry(
                    id = idStr,
                    displayName = title,
                    handle = null,
                    isGroup = true,
                    isMe = false,
                )
        }
        return targets
    }

    /**
     * Synchronizes both `ShareInboxStorage` (`share-targets.json`) and Android Direct Share
     * shortcuts on a background thread. Clears both atomically when signed out, guest-only, or
     * undergoing account deletion.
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
        val activeGroups =
            session.groups?.let { gs -> gs.groups.filter { gs.isActive(it.id) } }.orEmpty()
        val targets =
            buildTrustedTargets(
                meLabel = meLabel,
                ownId = session.profile?.id,
                contacts = session.contacts,
                acceptedThreadPeerIds = session.acceptedThreads.map { it.peer },
                acceptedPeers = session.acceptedPeers,
                blockedPeers = session.blockedPeers,
                pendingRequestPeers = session.pendingRequestPeers,
                activeGroups = activeGroups,
                peersNeedingRecovery = session.peersNeedingRecovery,
                isMessageRequestLive = session::isMessageRequestLive,
                fallbackName = session::name,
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
            val person =
                Person.Builder()
                    .setName(target.displayName)
                    .setKey(target.id)
                    .setImportant(target.isMe)
                    .build()
            val intent =
                Intent()
                    .setClassName(context, "co.fallsoft.vipi.MainActivity")
                    .setAction(Intent.ACTION_VIEW)
                    .putExtra(EXTRA_DIRECT_SHARE_TARGET_ID, target.id)
            ShortcutInfoCompat.Builder(context, shortcutIdFor(target.id))
                .setShortLabel(target.displayName.take(24))
                .setLongLabel(target.displayName)
                .setRank(index)
                .setCategories(setOf(SHORTCUT_CATEGORY_SHARE))
                .setPerson(person)
                .setLongLived(true)
                .setIntent(intent)
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }

    fun clearAllShortcuts(context: Context) {
        ShortcutManagerCompat.removeAllDynamicShortcuts(context)
    }
}
