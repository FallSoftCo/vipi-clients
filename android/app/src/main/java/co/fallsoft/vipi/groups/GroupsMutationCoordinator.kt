package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Journal-backed group roster and metadata mutation coordinator. Every roster mutation (create,
 * invite, rename, role/removal, leave, join approval) commits its plan and control fanout
 * atomically in [MessageVault] before network dispatch so retries reuse identical ciphertext.
 */
internal suspend fun GroupsSession.createGroupMutation(
    title: String,
    invites: Set<UUID>? = null,
): GroupSnapshot? = perform {
    val name = GroupSelection.name(title)
    val id = operation("create", mapOf("title" to name))
    val titleKey =
        store.vault.transaction {
            GroupTitleCrypto.loadRecordInTransaction(id, store.vault)?.key
                ?: GroupTitleCrypto.newKey().also {
                    GroupTitleCrypto.saveKeyInTransaction(it, 1, id, store.vault)
                }
        }
    val encryptedTitle = GroupTitleCrypto.encrypt(name, titleKey)
    api.create(id, encryptedTitle).let { snapshot ->
        membership.createdLocally(snapshot, id)
        put(snapshot)
        store.vault.transaction {
            if (invites != null)
                store.saveCreationDraftInTransaction(GroupCreationDraft(name, invites, snapshot.id))
            store.vault.remove("group-operation", "create")
        }
        group(id) ?: snapshot
    }
}

internal suspend fun GroupsSession.executeGroupChange(
    group: GroupSnapshot,
    method: String,
    suffix: String = "",
    fields: Map<String, String> = emptyMap(),
    titleKey: ByteArray? = null,
): Boolean =
    perform {
        val scope = "${group.id}$suffix$method"
        val plan =
            store.vault.transaction {
                store.vault.get("group-mutation", scope)?.let { bytes ->
                    return@transaction GroupMutationPlan.parse(GroupsStore.json(bytes)).also {
                        require(
                            it.method == method &&
                                it.suffix == suffix &&
                                ((method == "PATCH" &&
                                    "encrypted_title" in fields &&
                                    "encrypted_title" in it.fields) ||
                                    (suffix == "/invitations" &&
                                        fields["user_id"] == it.fields["user_id"] &&
                                        "encrypted_title" in fields &&
                                        "encrypted_title" in it.fields) ||
                                    it.fields == fields)
                        ) {
                            "An earlier change hasn’t been confirmed. Retry that exact change before making another."
                        }
                    }
                }
                require(
                    store.vault.ids("group-mutation").none {
                        it.contains(group.id.toString()) && it != scope
                    } &&
                        store.vault.ids("group-join-plan").none {
                            it.startsWith("${group.id}/")
                        }
                ) {
                    "Resume the saved group change before making another."
                }
                val previous = membership.currentInTransaction(group.id)
                if (suffix.startsWith("/members/"))
                    require(previous?.matches(group) == true) {
                        "Authenticated group approval is needed before changing the people."
                    }
                GroupMutationPlan(
                        group,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        method,
                        suffix,
                        fields,
                        previous,
                        api.originalDeviceID,
                        titleKey,
                    )
                    .also {
                        store.vault.put("group-mutation", scope, GroupsStore.bytes(it.json()))
                    }
            }
        checkOriginalDevice(plan.originalDevice)
        if (plan.group.isV2) {
            val response =
                api.change(plan.group, plan.method, plan.suffix, plan.request, plan.fields, null)
            completeMutation(plan, scope, null, response.snapshot, null)
            plan.transition(account)?.let { change ->
                if (change.action == GroupControlAction.REMOVE) {
                    v2.senderKeys.markRotationRequired(
                        plan.group.id,
                        SenderKeyRotationReason.MEMBER_REMOVED.wire,
                    )
                }
                val compact = buildCompactControlFromTransition(plan.group, change)
                if (compact != null) {
                    store.vault.transaction {
                        runCatching {
                            membership.applyCompactControlInTransaction(
                                compact,
                                plan.group.id,
                                plan.group.epoch,
                                account,
                                response.snapshot.maxMembers,
                            )
                        }
                    }
                    runCatching {
                        v2.sendCompactControl(
                            group = response.snapshot,
                            control = compact,
                            blockedPeers = blockedPeersProvider(),
                        )
                    }
                }
            }
            return@perform true
        }
        var fanout: GroupFanout? = null
        plan.transition(account)?.let { change ->
            plan.group.members
                .filter { it.id != account && it.device != null }
                .forEach {
                    if (needsIdentityReview(it.id)) throw PeerIdentityChanged(it.id)
                    preparePeer(it.id)
                }
            val value =
                controls.prepare(plan.control, plan.group, change, System.currentTimeMillis())
            fanout = value
        }
        rememberMutation(plan, scope, fanout)
        val response =
            api.change(plan.group, plan.method, plan.suffix, plan.request, plan.fields, fanout)
        completeMutation(plan, scope, fanout, response.snapshot, response.control)
        true
    } ?: false

internal suspend fun GroupsSession.inviteToGroup(group: GroupSnapshot, user: UUID): Boolean {
    val fields = linkedMapOf("user_id" to user.toString())
    val keyRecord = GroupTitleCrypto.loadRecord(group.id, store.vault)
    if (keyRecord != null) {
        try {
            preparePeer(user)
            val pkg = GroupInviteTitlePackage(group.id, group.epoch, group.title, keyRecord.key)
            val sealed =
                requireNotNull(
                    crypto.messagingCore.encryptOpaqueSealed(
                        pkg.encode(),
                        user,
                        System.currentTimeMillis(),
                    )
                ) {
                    "Sender certificate unavailable for encrypted group invitation."
                }
            fields["encrypted_title"] = Base64.getEncoder().encodeToString(sealed)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            notice = GroupsSession.explanation(error)
            return false
        }
    }
    return change(group, "POST", "/invitations", fields)
}

internal suspend fun GroupsSession.renameGroup(group: GroupSnapshot, title: String): Boolean {
    return try {
        val clean = GroupSelection.name(title)
        val newKey = GroupTitleCrypto.newKey()
        val encrypted = GroupTitleCrypto.encrypt(clean, newKey)
        change(
            group,
            "PATCH",
            fields = mapOf("encrypted_title" to Base64.getEncoder().encodeToString(encrypted)),
            titleKey = newKey,
        )
    } catch (error: Exception) {
        notice = GroupsSession.explanation(error)
        false
    }
}

internal suspend fun GroupsSession.answerGroupInvitation(
    invitation: GroupInvitation,
    accept: Boolean,
) {
    perform {
        val scope = "answer/${invitation.id}"
        val id =
            operation(
                scope,
                mapOf("accept" to accept.toString(), "epoch" to invitation.epoch.toString()),
            )
        api.answer(invitation, accept, id)?.let(::put)
        invitations = invitations.filter { it.id != invitation.id }
        completed(scope)
        true
    }
}

internal suspend fun GroupsSession.leaveGroupMutation(group: GroupSnapshot): Boolean {
    val scope = "leave/${group.id}"
    val unbootstrapped =
        store.vault.transaction {
            membership.currentInTransaction(group.id) == null &&
                store.vault.get("group-mutation", scope) == null
        }
    if (unbootstrapped) return recoverLeave(group)
    return perform {
        val plan =
            store.vault.transaction {
                store.vault.get("group-mutation", scope)?.let {
                    return@transaction GroupMutationPlan.parse(GroupsStore.json(it))
                }
                require(
                    store.vault.ids("group-mutation").none {
                        it.contains(group.id.toString()) && it != scope
                    } &&
                        store.vault.ids("group-join-plan").none {
                            it.startsWith("${group.id}/")
                        }
                ) {
                    "Resume the saved group change before making another."
                }
                val previous = requireNotNull(membership.currentInTransaction(group.id))
                require(previous.matches(group))
                require(
                    previous.members.firstOrNull { it.id == account }?.role != GroupRole.OWNER ||
                        previous.members.size == 1
                ) {
                    "Transfer ownership to another person before leaving."
                }
                GroupMutationPlan(
                        group,
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "POST",
                        "/leave",
                        emptyMap(),
                        previous,
                        api.originalDeviceID,
                    )
                    .also {
                        store.vault.put("group-mutation", scope, GroupsStore.bytes(it.json()))
                    }
            }
        checkOriginalDevice(plan.originalDevice)
        val change = requireNotNull(plan.transition(account))
        if (plan.group.isV2) {
            buildCompactControlFromTransition(plan.group, change)?.let { compact ->
                runCatching {
                    v2.sendCompactControl(
                        group = plan.group,
                        control = compact,
                        blockedPeers = blockedPeersProvider(),
                    )
                }
            }
            api.leaveV2(plan.group, plan.request)
            completeMutation(plan, scope, null, null, null)
            return@perform true
        }
        plan.group.members
            .filter { it.id != account && it.device != null }
            .forEach {
                if (needsIdentityReview(it.id)) throw PeerIdentityChanged(it.id)
                preparePeer(it.id)
            }
        val fanout = controls.prepare(plan.control, plan.group, change, System.currentTimeMillis())
        rememberMutation(plan, scope, fanout)
        val accepted = api.leave(plan.group, plan.request, fanout)
        completeMutation(plan, scope, fanout, null, accepted)
        true
    } ?: false
}

internal fun GroupsSession.pendingCreateOperationTitle(): String? =
    store.vault.transaction {
        store.vault.get("group-operation", "create")?.let {
            GroupsStore.json(it).optString("title").takeIf(String::isNotEmpty)
        }
    }

internal fun GroupsSession.describePendingGroupChanges(
    group: UUID,
    people: List<ChatProfile>,
): List<String> {
    val plans =
        store.vault.transaction {
            store.vault
                .ids("group-mutation")
                .map {
                    GroupMutationPlan.parse(
                        GroupsStore.json(requireNotNull(store.vault.get("group-mutation", it)))
                    )
                }
                .filter { it.group.id == group }
        }
    val joins =
        store.vault.transaction {
            store.vault
                .ids("group-join-plan")
                .filter { it.startsWith("$group/") }
                .map {
                    GroupJoinApprovalPlan.parse(
                        GroupsStore.json(requireNotNull(store.vault.get("group-join-plan", it)))
                    )
                }
        }
    fun name(id: UUID) =
        people.firstOrNull { it.id == id }?.displayName
            ?: savedSenderName(group, id)
            ?: "this person"
    return plans.map { plan ->
        when {
            plan.suffix == "/leave" -> "Leave ${plan.group.title}"
            "title" in plan.fields -> "Rename ${plan.group.title} to ${plan.fields["title"]}"
            plan.method == "PATCH" -> "Rename ${plan.group.title}"
            plan.suffix.startsWith("/members/") -> {
                val person = UUID.fromString(plan.suffix.removePrefix("/members/"))
                if (plan.method == "DELETE") "Remove ${name(person)} from the group"
                else if (plan.fields["role"] == "owner") "Make ${name(person)} the group owner"
                else "Change ${name(person)}’s admin role"
            }
            "user_id" in plan.fields ->
                "Invite ${name(UUID.fromString(plan.fields.getValue("user_id")))} to the group"
            else -> "Cancel a group invitation"
        }
    } + joins.map { "Approve ${name(it.change.target)} joining the group" }
}

internal fun GroupsSession.countPendingGroupChanges(group: UUID): Int {
    val observed = revision
    return store.vault.transaction {
        store.vault.ids("group-mutation").count { it.contains(group.toString()) } +
            store.vault.ids("group-join-plan").count { it.startsWith("$group/") }
    }
}

internal suspend fun GroupsSession.resumePendingGroupChanges(group: UUID) {
    val mutations =
        store.vault.transaction {
            store.vault
                .ids("group-mutation")
                .map {
                    GroupMutationPlan.parse(
                        GroupsStore.json(requireNotNull(store.vault.get("group-mutation", it)))
                    )
                }
                .filter { it.group.id == group }
        }
    for (plan in mutations) {
        if (plan.suffix == "/leave") leave(plan.group)
        else change(plan.group, plan.method, plan.suffix, plan.fields, titleKey = plan.titleKey)
        if (notice != null) return
    }
    val joins =
        store.vault.transaction {
            store.vault
                .ids("group-join-plan")
                .filter { it.startsWith("$group/") }
                .map {
                    GroupJoinApprovalPlan.parse(
                        GroupsStore.json(requireNotNull(store.vault.get("group-join-plan", it)))
                    )
                }
        }
    for (plan in joins) {
        approveJoin(plan.group, plan.change.target)
        if (notice != null) return
    }
}

internal fun GroupsSession.confirmBootstrapControl(control: GroupPendingControl) {
    try {
        controls.confirmBootstrap(control)
        crypto
            .releaseAuthorized(control.group)
            .filter { !it.features.isNonTimelineEvent }
            .forEach(committed)
        revision++
    } catch (e: Exception) {
        notice = GroupsSession.explanation(e)
    }
}

internal suspend fun GroupsSession.approveGroupJoin(group: GroupSnapshot, person: UUID) {
    perform {
        val scope = "${group.id}/$person"
        val plan =
            store.vault.transaction {
                store.vault.get("group-join-plan", scope)?.let {
                    return@transaction GroupJoinApprovalPlan.parse(GroupsStore.json(it))
                }
                require(
                    store.vault.ids("group-mutation").none {
                        it.contains(group.id.toString())
                    } &&
                        store.vault.ids("group-join-plan").none {
                            it.startsWith("${group.id}/") && it != scope
                        }
                ) {
                    "Resume the saved group change before making another."
                }
                val previous = requireNotNull(membership.currentInTransaction(group.id))
                require(
                    !previous.contains(person) &&
                        group.members.firstOrNull { it.id == person }?.role == GroupRole.MEMBER &&
                        group.members
                            .map { GroupApprovedPerson(it.id, it.role) }
                            .toSet()
                            .containsAll(previous.members)
                )
                val titleKey = GroupTitleCrypto.loadRecordInTransaction(group.id, store.vault)?.key
                val change =
                    GroupRosterTransition(
                        account,
                        GroupControlAction.ADD,
                        person,
                        previous.revision,
                        previous.revision + 1,
                        group.epoch,
                        previous.members,
                        previous.members + GroupApprovedPerson(person, GroupRole.MEMBER),
                        titleKey = titleKey,
                    )
                change.validated(group.id, previous, account)
                GroupJoinApprovalPlan(UUID.randomUUID(), group, change, api.originalDeviceID).also {
                    store.vault.put("group-join-plan", scope, GroupsStore.bytes(it.json()))
                }
            }
        checkOriginalDevice(plan.originalDevice)
        if (plan.group.isV2) {
            val compact = buildCompactControlFromTransition(plan.group, plan.change)
            if (compact != null) {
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
                        blockedPeers = blockedPeersProvider(),
                        newJoinersForBootstrap = setOf(plan.change.target),
                    )
                }
                revision++
                return@perform true
            }
        }
        plan.group.members
            .filter { it.id != account && it.device != null }
            .forEach {
                if (needsIdentityReview(it.id)) throw PeerIdentityChanged(it.id)
                preparePeer(it.id)
            }
        val fanout = controls.prepare(plan.id, plan.group, plan.change, System.currentTimeMillis())
        plan.originalDevice?.let {
            recovery.remember(
                PreparedGroupOperation.capture(
                    plan.group.id,
                    plan.id,
                    "control",
                    plan.group.epoch,
                    it,
                    originalControl = fanout,
                ),
                "group-join-plan",
                scope,
                fanout,
            )
        }
        completeJoin(plan, scope, fanout, api.sendControl(fanout))
        true
    }
}

internal suspend fun GroupsSession.resyncGroupMember(groupId: UUID, targetUserId: UUID): Boolean =
    perform {
        require(targetUserId != account) { "Choose another group member to resync." }
        val roster = api.detail(groupId)
        put(roster)
        val previous =
            requireNotNull(membership.current(groupId)) {
                "Authenticated group membership is missing."
            }
        require(previous.matches(roster) && previous.contains(targetUserId)) {
            "Authenticated group membership does not match this group."
        }
        val targetMember =
            requireNotNull(roster.members.firstOrNull { it.id == targetUserId }) {
                "This person is not in the group."
            }
        require(targetMember.device != null) {
            "This person needs to reconnect their device before resyncing."
        }
        if (roster.isV2) {
            v2.handleSkdmRequested(roster, targetUserId, blockedPeersProvider())
            revision++
            return@perform true
        }
        val titleKey = GroupTitleCrypto.loadRecord(groupId, store.vault)?.key
        val change =
            GroupRosterTransition(
                actor = account,
                action = GroupControlAction.RESYNC,
                target = targetUserId,
                fromRevision = previous.revision,
                toRevision = previous.revision,
                serverEpoch = roster.epoch,
                previousMembers = previous.members,
                members = previous.members,
                titleKey = titleKey,
            )
        change.validated(groupId, previous, account)
        roster.members
            .filter { it.id != account && it.device != null }
            .forEach { member ->
                if (needsIdentityReview(member.id)) throw PeerIdentityChanged(member.id)
                preparePeer(member.id)
            }
        val fanout = controls.prepare(UUID.randomUUID(), roster, change, System.currentTimeMillis())
        try {
            val accepted = api.sendControl(fanout)
            store.vault.transaction {
                controls.acceptedInTransaction(accepted, fanout)
                controls.reconciledInTransaction(fanout)
            }
        } catch (error: Exception) {
            runCatching { controls.reconciled(fanout) }
            throw error
        }
        revision++
        true
    } ?: false

internal fun GroupsSession.checkOriginalDevice(original: UUID?) {
    require(original == null || original == api.originalDeviceID) {
        "Your device changed. Check the saved change before continuing; its original encryption is still retained."
    }
}

internal fun GroupsSession.rememberMutation(
    plan: GroupMutationPlan,
    scope: String,
    fanout: GroupFanout?,
) {
    val device = plan.originalDevice ?: return // Legacy: exact retry only.
    val (action, fields) =
        when {
            plan.suffix == "/leave" -> "leave" to emptyMap()
            plan.suffix.isEmpty() && plan.method == "PATCH" ->
                "rename" to
                    if ("encrypted_title" in plan.fields)
                        mapOf("encrypted_title" to plan.fields.getValue("encrypted_title"))
                    else mapOf("title" to plan.fields.getValue("title"))
            plan.suffix == "/invitations" && plan.method == "POST" ->
                "invite" to
                    buildMap {
                        put("target_id", plan.fields.getValue("user_id"))
                        plan.fields["encrypted_title"]?.let { put("encrypted_title", it) }
                    }
            plan.suffix.startsWith("/members/") && plan.method == "DELETE" ->
                "remove" to
                    mapOf(
                        "target_id" to
                            UUID.fromString(plan.suffix.removePrefix("/members/")).toString()
                    )
            plan.suffix.startsWith("/members/") && plan.method == "PATCH" ->
                "role" to
                    mapOf(
                        "target_id" to
                            UUID.fromString(plan.suffix.removePrefix("/members/")).toString(),
                        "role" to plan.fields.getValue("role"),
                    )
            plan.suffix.startsWith("/invitations/") && plan.method == "DELETE" ->
                "cancel-invite" to
                    mapOf(
                        "invite_id" to
                            UUID.fromString(plan.suffix.removePrefix("/invitations/")).toString()
                    )
            else ->
                error(
                    "This saved change cannot be cancelled safely. Retry its exact original operation."
                )
        }
    recovery.remember(
        PreparedGroupOperation.capture(
            plan.group.id,
            plan.request,
            action,
            plan.group.epoch,
            device,
            fields,
            fanout,
        ),
        "group-mutation",
        scope,
        fanout,
    )
}

/**
 * Removing a prepared control and its parent plan is one commit. A crash cannot leave the old plan
 * around to encrypt a new fanout under its old ID.
 */
internal fun GroupsSession.completeMutation(
    plan: GroupMutationPlan,
    scope: String,
    fanout: GroupFanout?,
    snapshot: GroupSnapshot?,
    accepted: JSONObject?,
) {
    val active =
        groups.map { it.id }.toSet().let { if (plan.suffix == "/leave") it - plan.group.id else it }
    store.vault.transaction {
        fanout?.let { controls.acceptedInTransaction(requireNotNull(accepted), it) }
        plan.titleKey?.let { key ->
            GroupTitleCrypto.saveKeyInTransaction(
                key,
                snapshot?.epoch ?: (plan.group.epoch + 1),
                plan.group.id,
                store.vault,
            )
        }
        snapshot?.let { raw ->
            val resolved =
                GroupTitleCrypto.resolveInTransaction(raw, store.vault).let {
                    if (it.title.isEmpty()) {
                        it.copy(
                            title =
                                group(raw.id)?.title?.takeIf { t -> t.isNotEmpty() }
                                    ?: "Encrypted group"
                        )
                    } else it
                }
            val saved = store.snapshotsInTransaction().firstOrNull { it.id == resolved.id }
            if (saved == null || resolved.epoch >= saved.epoch) store.saveInTransaction(resolved)
        }
        store.saveActiveIDsInTransaction(
            active
        ) // Never reactivate a departed group from an old saved result.
        if (plan.suffix == "/leave") {
            GroupsStore.purgeGroupDerivedIndexesInTransaction(store.vault, plan.group.id)
        }
        fanout?.let(controls::reconciledInTransaction)
        store.vault.remove("group-mutation", scope)
        recovery.completedInTransaction(plan.group.id, plan.request)
    }
    if (plan.suffix == "/leave") {
        onGroupLeft(plan.group.id)
    }
    reloadSavedGroups()
}

internal fun GroupsSession.completeJoin(
    plan: GroupJoinApprovalPlan,
    scope: String,
    fanout: GroupFanout,
    accepted: JSONObject,
) {
    store.vault.transaction {
        controls.acceptedInTransaction(accepted, fanout)
        controls.reconciledInTransaction(fanout)
        store.vault.remove("group-join-plan", scope)
        recovery.completedInTransaction(plan.group.id, plan.id)
    }
    revision++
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
    val prevHash = GroupsV2RosterHash.compute(gid, group.epoch, change.fromRevision, prevMembers)
    val nextHash =
        GroupsV2RosterHash.compute(gid, change.serverEpoch, change.toRevision, nextMembers)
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
