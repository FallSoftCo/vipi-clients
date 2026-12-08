package co.fallsoft.vipi.groups

import co.fallsoft.vipi.auth.FriendInvitationLink
import java.util.UUID

/**
 * Coordinates revocable zero-knowledge group invite links on [GroupsSession]:
 * admin creation/rotation/revocation plus recipient preview decryption and idempotent join.
 */
internal fun GroupsSession.localInviteLinkUrl(group: GroupSnapshot): String? {
    val observed = revision
    val activeSummary = group.inviteLink ?: return null
    val stored = GroupInviteLinkCrypto.loadStoredLink(store.vault, group.id) ?: return null
    if (stored.id != activeSummary.id) return null
    return runCatching { FriendInvitationLink.groupUrl(stored.token) }.getOrNull()
}

internal suspend fun GroupsSession.createOrResetInviteLink(group: GroupSnapshot): String? =
    perform {
        val linkToken = GroupInviteLinkCrypto.generateToken()
        val claim = GroupInviteLinkCrypto.claimToken(linkToken)
        val claimHash = GroupInviteLinkCrypto.claimTokenHashHex(claim)
        val titleKey = GroupTitleCrypto.loadRecord(group.id, store.vault)?.key
        val encryptedPreview =
            runCatching {
                GroupInviteLinkCrypto.encryptPreview(
                    groupId = group.id,
                    epoch = group.epoch,
                    title = group.title,
                    titleKey = titleKey,
                    linkToken = linkToken,
                )
            }
                .getOrNull()
        val summary = api.createInviteLink(group.id, claimHash, encryptedPreview)
        GroupInviteLinkCrypto.saveStoredLink(
            store.vault,
            StoredGroupInviteLink(
                id = summary.id,
                groupId = group.id,
                token = linkToken,
                expiresAt = summary.expiresAt,
            ),
        )
        put(group.copy(inviteLink = summary))
        FriendInvitationLink.groupUrl(linkToken)
    }

internal suspend fun GroupsSession.revokeInviteLink(group: GroupSnapshot): Boolean =
    perform {
        api.revokeInviteLinks(group.id)
        GroupInviteLinkCrypto.removeStoredLink(store.vault, group.id)
        put(group.copy(inviteLink = null))
        true
    } ?: false

internal suspend fun GroupsSession.previewGroupInviteLink(
    linkToken: String
): GroupInviteLinkPreview {
    val claim = GroupInviteLinkCrypto.claimToken(linkToken)
    val raw = api.previewInviteLink(claim)
    val pkg =
        raw.encryptedPreview?.let { GroupInviteLinkCrypto.decryptPreview(it, linkToken) }
            ?.takeIf { it.groupId == raw.groupId }
    val latestFromGroup =
        if (raw.groupEncryptedTitle != null && pkg?.titleKey != null) {
            GroupTitleCrypto.decrypt(raw.groupEncryptedTitle, pkg.titleKey)
        } else null
    val resolvedTitle =
        latestFromGroup
            ?: pkg?.title
            ?: raw.title.takeIf { it.isNotBlank() }
            ?: "Encrypted group"
    return raw.copy(
        title = resolvedTitle,
        titleKey = pkg?.titleKey,
        previewEpoch = pkg?.epoch ?: 1,
    )
}

internal suspend fun GroupsSession.joinGroupInviteLink(
    linkToken: String,
    preview: GroupInviteLinkPreview?,
): GroupSnapshot? = perform {
    val claim = GroupInviteLinkCrypto.claimToken(linkToken)
    val claimHash = GroupInviteLinkCrypto.claimTokenHashHex(claim)
    val scope = "join-link/$claimHash"
    val requestId = operation(scope, mapOf("claim_hash" to claimHash))
    val snapshot = api.joinInviteLink(claim, requestId)
    preview?.titleKey?.let { key ->
        GroupTitleCrypto.saveKey(
            key,
            maxOf(preview.previewEpoch, snapshot.epoch),
            snapshot.id,
            store.vault,
        )
    }
    put(snapshot)
    completed(scope)
    group(snapshot.id) ?: snapshot
}
