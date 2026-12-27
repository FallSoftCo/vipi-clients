package co.fallsoft.vipi.groups

import co.fallsoft.vipi.crypto.VaultStore
import java.util.Base64
import java.util.Locale
import java.util.UUID

/**
 * Authorizes direct-invitation joins into Groups v2 [CompactGroupControlAction.ADD] transitions
 * without weakening fail-closed roster verification against a compromised relay.
 *
 * Security invariant: an owner/admin only advances `group-approved` for newly added
 * [GroupRole.MEMBER] users who were explicitly invited by this account (persisted in
 * `group-invited-peers` or observed in the cached snapshot's `invitations` with `invitedBy ==
 * account`), or when the owner/admin explicitly invokes `resyncGroupMember` for a single target
 * user. Removals, role changes, or uninvited extra users always fail closed and return `null`.
 */
internal object GroupsV2InviteAuth {
    const val KIND_INVITED_PEERS = "group-invited-peers"

    private fun inviteKey(groupId: UUID, userId: UUID): String =
        "${groupId.toString().lowercase(Locale.ROOT)}/${userId.toString().lowercase(Locale.ROOT)}"

    fun recordAuthorizedInviteInTransaction(
        vault: VaultStore,
        groupId: UUID,
        userId: UUID,
    ) {
        vault.put(KIND_INVITED_PEERS, inviteKey(groupId, userId), byteArrayOf(1))
    }

    fun recordAuthorizedInvitesFromSnapshotInTransaction(
        vault: VaultStore,
        snapshot: GroupSnapshot,
        account: UUID,
    ) {
        if (snapshot.isCompactSummary) return
        for (invitation in snapshot.invitations) {
            if (invitation.invitedBy == account) {
                recordAuthorizedInviteInTransaction(vault, snapshot.id, invitation.user)
            }
        }
    }

    fun authorizedInvitedPeersInTransaction(vault: VaultStore, groupId: UUID): Set<UUID> {
        val prefix = "${groupId.toString().lowercase(Locale.ROOT)}/"
        val result = LinkedHashSet<UUID>()
        for (key in vault.ids(KIND_INVITED_PEERS)) {
            if (!key.startsWith(prefix)) continue
            val rawId = key.removePrefix(prefix)
            runCatching { UUID.fromString(rawId) }.getOrNull()?.let(result::add)
        }
        return result
    }

    fun clearAuthorizedInviteInTransaction(
        vault: VaultStore,
        groupId: UUID,
        userId: UUID,
    ) {
        vault.remove(KIND_INVITED_PEERS, inviteKey(groupId, userId))
    }

    /**
     * Reconciles authorized direct-invite joiners into local `group-approved` and enqueues a
     * durable `PendingV2ControlRecord` to broadcast to existing members. Returns the minted
     * [CompactGroupControl] or `null` when already synchronized, not owner/admin, or unauthorized.
     */
    fun reconcileAuthorizedInviteJoinersInTransaction(
        vault: VaultStore,
        membership: GroupsMembership,
        senderKeys: GroupsV2SenderKeys,
        group: GroupSnapshot,
        account: UUID,
        cachedSnapshot: GroupSnapshot? = null,
        explicitTarget: UUID? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): CompactGroupControl? {
        if (!group.isV2 || group.isCompactSummary || group.members.isEmpty()) return null
        val approved = membership.currentInTransaction(group.id) ?: return null
        val selfMember = approved.members.firstOrNull { it.id == account } ?: return null
        if (selfMember.role != GroupRole.OWNER && selfMember.role != GroupRole.ADMIN) return null
        if (approved.matches(group)) return null

        val approvedRoles = approved.members.associate { it.id to it.role }
        val serverRoles = group.members.associate { it.id to it.role }
        // Fail closed on any removal or role mutation relative to local approved state.
        for ((uid, role) in approvedRoles) {
            if (serverRoles[uid] != role) return null
        }
        val addedIds = serverRoles.keys - approvedRoles.keys
        if (addedIds.isEmpty()) return null

        val authorized = LinkedHashSet(authorizedInvitedPeersInTransaction(vault, group.id))
        if (cachedSnapshot != null && !cachedSnapshot.isCompactSummary) {
            for (inv in cachedSnapshot.invitations) {
                if (inv.invitedBy == account) authorized.add(inv.user)
            }
        }
        if (explicitTarget != null) {
            authorized.add(explicitTarget)
        }
        for (uid in addedIds) {
            if (serverRoles[uid] != GroupRole.MEMBER || uid !in authorized) {
                return null
            }
        }

        val gid = group.id.toString().lowercase(Locale.ROOT)
        val addedMembers =
            addedIds
                .sortedBy { it.toString() }
                .map { GroupsV2Member(it.toString().lowercase(Locale.ROOT), GroupsV2Role.MEMBER) }
        val storedEpoch = membership.storedEpochInTransaction(group.id) ?: group.epoch
        val prevV2 = approved.toV2Roster(storedEpoch, group.maxMembers)
        val nextMembers = (prevV2.members + addedMembers).sortedBy { it.canonicalUserId }
        val nextRev = approved.revision + 1
        val titleKeyB64 =
            GroupTitleCrypto.loadRecordInTransaction(group.id, vault)?.key?.let {
                Base64.getEncoder().encodeToString(it)
            }
        val control =
            CompactGroupControl(
                groupId = gid,
                action = CompactGroupControlAction.ADD,
                epoch = group.epoch,
                fromRevision = approved.revision,
                toRevision = nextRev,
                prevRosterHash = GroupsV2RosterHash.compute(prevV2),
                nextRosterHash = GroupsV2RosterHash.compute(gid, nextRev, nextMembers),
                delta = CompactGroupControlDelta(added = addedMembers),
                actorId = account.toString().lowercase(Locale.ROOT),
                titleKeyB64 = titleKeyB64,
                rotateSenderKey = false,
            )

        membership.applyCompactControlInTransaction(
            control = control,
            group = group.id,
            currentEpoch = group.epoch,
            authenticatedSender = account,
            maxMembers = group.maxMembers,
        )
        senderKeys.markBootstrapNeededPeersInTransaction(group.id, addedIds)
        for (uid in addedIds) {
            clearAuthorizedInviteInTransaction(vault, group.id, uid)
        }
        enqueuePendingV2ControlInTransaction(
            vault = vault,
            groupId = group.id,
            control = control,
            bootstrapTargets = addedIds,
            nowMs = nowMs,
        )
        return control
    }
}
