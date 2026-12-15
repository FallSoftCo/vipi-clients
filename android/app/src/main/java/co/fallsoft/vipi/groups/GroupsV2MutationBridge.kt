package co.fallsoft.vipi.groups

import java.util.Base64
import java.util.UUID

/*
 * GroupsV2MutationBridge — Groups v2 compact-control construction and mutation broadcast helpers
 * bridging GroupsMutationCoordinator roster transitions onto GroupsV2Coordinator.
 */
internal suspend fun applyAndBroadcastV2ChangeControl(
    account: UUID,
    store: GroupsStore,
    membership: GroupsMembership,
    v2: GroupsV2Coordinator,
    previousGroup: GroupSnapshot,
    updatedGroup: GroupSnapshot,
    change: GroupRosterTransition,
    blockedPeers: Set<UUID>,
    nowMs: Long = System.currentTimeMillis(),
): CompactGroupControl? {
    if (change.action == GroupControlAction.REMOVE) {
        v2.senderKeys.markRotationRequired(
            previousGroup.id,
            SenderKeyRotationReason.MEMBER_REMOVED.wire,
        )
    }
    val compact = buildCompactControlFromTransition(previousGroup, change) ?: return null
    store.vault.transaction {
        runCatching {
            membership.applyCompactControlInTransaction(
                compact,
                previousGroup.id,
                previousGroup.epoch,
                account,
                updatedGroup.maxMembers,
            )
        }
    }
    runCatching {
        v2.sendCompactControl(
            group = updatedGroup,
            control = compact,
            blockedPeers = blockedPeers,
            nowMs = nowMs,
        )
    }
    return compact
}

internal suspend fun broadcastV2LeaveAndCallApi(
    api: GroupsAPI,
    v2: GroupsV2Coordinator,
    plan: GroupMutationPlan,
    change: GroupRosterTransition,
    blockedPeers: Set<UUID>,
    nowMs: Long = System.currentTimeMillis(),
) {
    buildCompactControlFromTransition(plan.group, change)?.let { compact ->
        runCatching {
            v2.sendCompactControl(
                group = plan.group,
                control = compact,
                blockedPeers = blockedPeers,
                nowMs = nowMs,
            )
        }
    }
    api.leaveV2(plan.group, plan.request)
}

internal suspend fun applyAndBroadcastV2JoinApproval(
    account: UUID,
    store: GroupsStore,
    membership: GroupsMembership,
    recovery: GroupsRecoveryJournal,
    v2: GroupsV2Coordinator,
    plan: GroupJoinApprovalPlan,
    scope: String,
    blockedPeers: Set<UUID>,
    nowMs: Long = System.currentTimeMillis(),
): Boolean {
    val compact = buildCompactControlFromTransition(plan.group, plan.change) ?: return false
    store.vault.transaction {
        membership.applyCompactControlInTransaction(
            control = compact,
            group = plan.group.id,
            currentEpoch = plan.group.epoch,
            authenticatedSender = account,
            maxMembers = plan.group.maxMembers,
        )
        store.vault.remove("group-join-plan", scope)
        recovery.completedInTransaction(plan.group.id, plan.id)
    }
    runCatching {
        v2.sendCompactControl(
            group = plan.group,
            control = compact,
            blockedPeers = blockedPeers,
            newJoinersForBootstrap = setOf(plan.change.target),
            nowMs = nowMs,
        )
    }
    return true
}

internal fun buildCompactControlFromTransition(
    group: GroupSnapshot,
    change: GroupRosterTransition,
): CompactGroupControl? {
    fun toV2Members(list: List<GroupApprovedPerson>): List<GroupsV2Member> = list.map {
        GroupsV2Member(
            userId = it.id.toString().lowercase(),
            role =
                when (it.role) {
                    GroupRole.OWNER -> GroupsV2Role.OWNER
                    GroupRole.ADMIN -> GroupsV2Role.ADMIN
                    GroupRole.MEMBER -> GroupsV2Role.MEMBER
                },
        )
    }
    val gid = group.id.toString().lowercase()
    val prevMembers = toV2Members(change.previousMembers)
    val nextMembers = toV2Members(change.members)
    val prevHash = GroupsV2RosterHash.compute(gid, change.fromRevision, prevMembers)
    val nextHash = GroupsV2RosterHash.compute(gid, change.toRevision, nextMembers)
    val titleKeyB64 = change.titleKey?.let { Base64.getEncoder().encodeToString(it) }
    val targetStr = change.target.toString().lowercase()
    val actorStr = change.actor.toString().lowercase()
    val (action, delta, rotate) =
        when (change.action) {
            GroupControlAction.ADD ->
                Triple(
                    CompactGroupControlAction.ADD,
                    CompactGroupControlDelta(
                        added = listOf(GroupsV2Member(targetStr, GroupsV2Role.MEMBER))
                    ),
                    false,
                )
            GroupControlAction.REMOVE,
            GroupControlAction.LEAVE ->
                Triple(
                    CompactGroupControlAction.REMOVE,
                    CompactGroupControlDelta(removed = listOf(targetStr)),
                    true,
                )
            GroupControlAction.ROLE -> {
                val role =
                    when (change.newRole) {
                        GroupRole.OWNER -> GroupsV2Role.OWNER
                        GroupRole.ADMIN -> GroupsV2Role.ADMIN
                        GroupRole.MEMBER,
                        null -> GroupsV2Role.MEMBER
                    }
                Triple(
                    CompactGroupControlAction.ROLE_CHANGED,
                    CompactGroupControlDelta(
                        roleChanges = listOf(GroupsV2RoleChange(targetStr, role))
                    ),
                    false,
                )
            }
            GroupControlAction.TRANSFER ->
                Triple(
                    CompactGroupControlAction.ROLE_CHANGED,
                    CompactGroupControlDelta(
                        roleChanges =
                            listOf(
                                GroupsV2RoleChange(actorStr, GroupsV2Role.ADMIN),
                                GroupsV2RoleChange(targetStr, GroupsV2Role.OWNER),
                            )
                    ),
                    false,
                )
            GroupControlAction.RENAME ->
                Triple(
                    CompactGroupControlAction.TITLE_ROTATED,
                    CompactGroupControlDelta(titleRotated = true),
                    false,
                )
            GroupControlAction.RESYNC ->
                Triple(
                    CompactGroupControlAction.RESYNC,
                    CompactGroupControlDelta(resync = true),
                    false,
                )
        }
    return CompactGroupControl(
        groupId = gid,
        action = action,
        epoch = change.serverEpoch,
        fromRevision = change.fromRevision,
        toRevision = change.toRevision,
        prevRosterHash = prevHash,
        nextRosterHash = nextHash,
        delta = delta,
        actorId = actorStr,
        titleKeyB64 = titleKeyB64,
        rotateSenderKey = rotate,
    )
}
