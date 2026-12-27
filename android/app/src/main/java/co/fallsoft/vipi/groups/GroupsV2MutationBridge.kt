package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/*
 * GroupsV2MutationBridge — Groups v2 compact-control construction, durable control outbox, and
 * mutation broadcast helpers bridging GroupsMutationCoordinator roster transitions onto
 * GroupsV2Coordinator.
 */
internal data class PendingV2ControlRecord(
    val key: String,
    val groupId: UUID,
    val messageId: UUID,
    val control: CompactGroupControl,
    val bootstrapTargets: Set<UUID>,
    val createdAtMs: Long,
)

internal fun enqueuePendingV2ControlInTransaction(
    vault: VaultStore,
    groupId: UUID,
    control: CompactGroupControl,
    bootstrapTargets: Set<UUID> = emptySet(),
    nowMs: Long = System.currentTimeMillis(),
): String {
    val gid = groupId.toString().lowercase(Locale.ROOT)
    val rev = control.toRevision.coerceAtLeast(0).toString().padStart(10, '0')
    val key = "$gid/$rev/${control.action.wire}"
    val existingId =
        vault.get(GroupsV2SenderKeys.KIND_V2_CONTROL_OUTBOX, key)?.let { raw ->
            runCatching {
                GroupsStore.json(raw).optNonNullString("message_id")?.takeIf { it.isNotEmpty() }
            }
                .getOrNull()
        }
    val messageId = existingId ?: UUID.randomUUID().toString().lowercase(Locale.ROOT)
    val payload =
        JSONObject()
            .put("group_id", gid)
            .put("message_id", messageId)
            .put("control_json", control.toCanonicalJson())
            .put(
                "bootstrap_targets",
                JSONArray(bootstrapTargets.map { it.toString().lowercase(Locale.ROOT) }),
            )
            .put("created_at_ms", nowMs)
    vault.put(GroupsV2SenderKeys.KIND_V2_CONTROL_OUTBOX, key, GroupsStore.bytes(payload))
    return key
}

internal fun listPendingV2Controls(vault: VaultStore, groupId: UUID): List<PendingV2ControlRecord> =
    vault.transaction {
        val prefix = "${groupId.toString().lowercase(Locale.ROOT)}/"
        vault
            .ids(GroupsV2SenderKeys.KIND_V2_CONTROL_OUTBOX)
            .filter { it.startsWith(prefix) }
            .sorted()
            .mapNotNull { key ->
                vault.get(GroupsV2SenderKeys.KIND_V2_CONTROL_OUTBOX, key)?.let { raw ->
                    runCatching {
                        val obj = GroupsStore.json(raw)
                        val parsedJson =
                            CollabJsonValue.parse(obj.getString("control_json"))
                                as? CollabJsonValue.Obj ?: return@runCatching null
                        val control = CompactGroupControl.fromJsonObject(parsedJson)
                        val targetsArr = obj.optJSONArray("bootstrap_targets") ?: JSONArray()
                        val targets = LinkedHashSet<UUID>(targetsArr.length())
                        for (i in 0 until targetsArr.length()) {
                            runCatching { UUID.fromString(targetsArr.getString(i)) }
                                .getOrNull()
                                ?.let(targets::add)
                        }
                        val messageId =
                            obj.optNonNullString("message_id")
                                ?.takeIf { it.isNotEmpty() }
                                ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                                ?: UUID.nameUUIDFromBytes(
                                    "v2-control:$key".toByteArray(Charsets.UTF_8)
                                )
                        PendingV2ControlRecord(
                            key = key,
                            groupId = UUID.fromString(obj.getString("group_id")),
                            messageId = messageId,
                            control = control,
                            bootstrapTargets = targets,
                            createdAtMs = obj.optLong("created_at_ms", 0L),
                        )
                    }
                        .getOrNull()
                }
            }
    }

internal suspend fun flushPendingV2Controls(
    store: GroupsStore,
    v2: GroupsV2Coordinator,
    group: GroupSnapshot,
    blockedPeers: Set<UUID>,
    nowMs: Long = System.currentTimeMillis(),
): Int {
    if (!group.isV2) return 0
    val pending = listPendingV2Controls(store.vault, group.id)
    if (pending.isEmpty()) return 0
    var activeGroup = group
    var sent = 0
    for (record in pending) {
        if (activeGroup.epoch < record.control.epoch) {
            suspendRunCatching { v2.syncRosterDelta(activeGroup) }
                .getOrNull()
                ?.let {
                    activeGroup = it
                }
        }
        val sendControl =
            if (activeGroup.epoch != record.control.epoch) {
                record.control.copy(epoch = activeGroup.epoch)
            } else {
                record.control
            }
        try {
            v2.sendCompactControl(
                group = activeGroup,
                control = sendControl,
                blockedPeers = blockedPeers,
                newJoinersForBootstrap = record.bootstrapTargets,
                nowMs = nowMs,
                messageId = record.messageId,
            )
            store.vault.transaction {
                store.vault.remove(GroupsV2SenderKeys.KIND_V2_CONTROL_OUTBOX, record.key)
            }
            sent++
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: ServiceFailure) {
            if (failure.code == "group_request_conflict" || failure.status == 409) {
                store.vault.transaction {
                    store.vault.remove(GroupsV2SenderKeys.KIND_V2_CONTROL_OUTBOX, record.key)
                    v2.senderKeys.clearPendingBroadcastInTransaction(
                        activeGroup.id,
                        record.messageId,
                    )
                }
                suspendRunCatching { v2.syncRosterDelta(activeGroup) }
                    .getOrNull()
                    ?.let { activeGroup = it }
                continue
            }
            if (failure.code == "group_epoch_changed") {
                val refreshed =
                    suspendRunCatching { v2.syncRosterDelta(activeGroup) }.getOrNull() ?: break
                activeGroup = refreshed
                val retryControl =
                    if (activeGroup.epoch != record.control.epoch) {
                        record.control.copy(epoch = activeGroup.epoch)
                    } else {
                        record.control
                    }
                try {
                    v2.sendCompactControl(
                        group = activeGroup,
                        control = retryControl,
                        blockedPeers = blockedPeers,
                        newJoinersForBootstrap = record.bootstrapTargets,
                        nowMs = nowMs,
                        messageId = record.messageId,
                    )
                    store.vault.transaction {
                        store.vault.remove(GroupsV2SenderKeys.KIND_V2_CONTROL_OUTBOX, record.key)
                    }
                    sent++
                } catch (cancelRetry: CancellationException) {
                    throw cancelRetry
                } catch (retryFailure: ServiceFailure) {
                    if (
                        retryFailure.code == "group_request_conflict" || retryFailure.status == 409
                    ) {
                        store.vault.transaction {
                            store.vault.remove(
                                GroupsV2SenderKeys.KIND_V2_CONTROL_OUTBOX,
                                record.key,
                            )
                            v2.senderKeys.clearPendingBroadcastInTransaction(
                                activeGroup.id,
                                record.messageId,
                            )
                        }
                        continue
                    }
                    break
                } catch (_: Exception) {
                    // Preserve in durable outbox for next sync; stop to preserve hash-chain order.
                    break
                }
            } else {
                break
            }
        } catch (_: Exception) {
            // Preserve in durable outbox for next sync; stop to preserve hash-chain order.
            break
        }
    }
    return sent
}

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
        val current = membership.currentInTransaction(previousGroup.id)
        if (current != null && current.revision == compact.fromRevision) {
            membership.applyCompactControlInTransaction(
                compact,
                previousGroup.id,
                previousGroup.epoch,
                account,
                updatedGroup.maxMembers,
            )
            if (compact.action == CompactGroupControlAction.REMOVE) {
                for (rawUid in compact.delta.removed) {
                    val uid =
                        try {
                            UUID.fromString(rawUid)
                        } catch (_: IllegalArgumentException) {
                            null
                        }
                    if (uid != null) {
                        v2.senderKeys.clearPeerSenderKeyStateInTransaction(previousGroup.id, uid)
                    }
                }
            }
            enqueuePendingV2ControlInTransaction(
                vault = store.vault,
                groupId = previousGroup.id,
                control = compact,
                nowMs = nowMs,
            )
        }
    }
    flushPendingV2Controls(
        store = store,
        v2 = v2,
        group = updatedGroup,
        blockedPeers = blockedPeers,
        nowMs = nowMs,
    )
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
        // Bind control.epoch to the server epoch at which the leave control is broadcast.
        val boundControl = compact.copy(epoch = plan.group.epoch)
        suspendRunCatching {
            v2.sendCompactControl(
                group = plan.group,
                control = boundControl,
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
        v2.senderKeys.clearPeerSenderKeyStateInTransaction(plan.group.id, plan.change.target)
        v2.senderKeys.markBootstrapNeededPeersInTransaction(
            plan.group.id,
            setOf(plan.change.target),
        )
        enqueuePendingV2ControlInTransaction(
            vault = store.vault,
            groupId = plan.group.id,
            control = compact,
            bootstrapTargets = setOf(plan.change.target),
            nowMs = nowMs,
        )
        store.vault.remove("group-join-plan", scope)
        recovery.completedInTransaction(plan.group.id, plan.id)
    }
    flushPendingV2Controls(
        store = store,
        v2 = v2,
        group = plan.group,
        blockedPeers = blockedPeers,
        nowMs = nowMs,
    )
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
