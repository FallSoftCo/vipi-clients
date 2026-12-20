import Foundation

/// Identifiable pending group change row so identical localized descriptions
/// never collide in SwiftUI `ForEach`.
struct GroupPendingDescriptionItem: Identifiable, Equatable, Sendable {
    let id: String
    let text: String
}

/// Pure in-memory snapshot of all `GroupInfoView` vault-derived state, loaded
/// once off `@MainActor` via `VaultWorkRunner`.
struct GroupInfoSnapshot: Sendable {
    var groupID: UUID? = nil
    var approvedIDs: Set<UUID>? = nil
    var isUnbootstrapped = false
    var reportableMessages: [GroupMessage] = []
    var hasMembershipConflict = false
    var hasRejectedApproval = false
    var pendingChanges = 0
    var pendingDescriptions: [GroupPendingDescriptionItem] = []
    var hasRecoverableChange = false
    var heldControls: [GroupIncoming] = []
    var pendingApprovals: [GroupPendingControl] = []
    var canBootstrapControlIDs: Set<UUID> = []
}

extension GroupsSession {
    nonisolated static func loadPendingDescriptionItems(
        group: UUID,
        people: [ChatProfile],
        store: GroupsStore
    ) -> [GroupPendingDescriptionItem] {
        let vault = store.vault
        let prefix = group.uuidString.lowercased()
        let decoder = JSONDecoder()
        do {
            let plans: [(key: String, plan: GroupMutationPlan)] = try vault.readTransaction {
                try vault.ids("group-mutation").compactMap { key in
                    guard let data = try vault.get("group-mutation", key),
                        let plan = try? decoder.decode(GroupMutationPlan.self, from: data),
                        plan.group.id == group
                    else { return nil }
                    return (key, plan)
                }
            }
            let joins: [(key: String, plan: GroupJoinApprovalPlan)] = try vault.readTransaction {
                try vault.ids("group-join-plan")
                    .filter { $0.hasPrefix(prefix + "/") }
                    .compactMap { key in
                        guard let data = try vault.get("group-join-plan", key),
                            let plan = try? decoder.decode(GroupJoinApprovalPlan.self, from: data)
                        else { return nil }
                        return (key, plan)
                    }
            }
            let cachedNames: [UUID: String] =
                (try? vault.readTransaction {
                    var names: [UUID: String] = [:]
                    let memberPrefix = prefix + "/"
                    for id in try vault.ids("group-member") where id.hasPrefix(memberPrefix) {
                        if let data = try vault.get("group-member", id),
                            let member = try? decoder.decode(GroupMember.self, from: data)
                        {
                            names[member.id] = member.display_name
                        }
                    }
                    return names
                }) ?? [:]

            func name(_ id: UUID) -> String {
                people.first { $0.id == id }?.display_name ?? cachedNames[id] ?? String(localized: "this person")
            }

            let mutationItems = plans.map { entry -> GroupPendingDescriptionItem in
                let plan = entry.plan
                let text: String
                if plan.suffix == "/leave" {
                    text = String(localized: "Leave \(plan.group.title)")
                } else if let title = plan.fields["title"] {
                    text = String(localized: "Rename \(plan.group.title) to \(title)")
                } else if plan.method == "PATCH" {
                    text = String(localized: "Rename \(plan.group.title)")
                } else if plan.suffix.hasPrefix("/members/"),
                    let person = UUID(uuidString: String(plan.suffix.dropFirst("/members/".count)))
                {
                    if plan.method == "DELETE" {
                        text = String(localized: "Remove \(name(person)) from the group")
                    } else {
                        text =
                            plan.fields["role"] == "owner"
                            ? String(localized: "Make \(name(person)) the group owner")
                            : String(localized: "Change \(name(person))’s admin role")
                    }
                } else if let person = plan.fields["user_id"].flatMap(UUID.init(uuidString:)) {
                    text = String(localized: "Invite \(name(person)) to the group")
                } else {
                    text = String(localized: "Cancel a group invitation")
                }
                return GroupPendingDescriptionItem(
                    id: "mutation:\(entry.key):\(plan.request.uuidString.lowercased())",
                    text: text)
            }
            let joinItems = joins.map { entry -> GroupPendingDescriptionItem in
                GroupPendingDescriptionItem(
                    id: "join:\(entry.key):\(entry.plan.id.uuidString.lowercased())",
                    text: String(localized: "Approve \(name(entry.plan.change.target_id)) joining the group"))
            }
            return mutationItems + joinItems
        } catch {
            return []
        }
    }

    func loadGroupInfoSnapshot(
        groupID: UUID,
        people: [ChatProfile],
        blockedPeers: Set<UUID>
    ) async -> GroupInfoSnapshot? {
        guard !closed else { return nil }
        let store = self.store
        let membership = self.membership
        let controlsBox = VaultWorkBox(self.controls)
        let recoveryBox = VaultWorkBox(self.recovery)
        let accountID = self.account
        let latch = self.closedState
        let runner = self.vaultWork
        let generation = runner.currentGeneration
        let loaded = try? await runner.run(expectedGeneration: generation) { () -> GroupInfoSnapshot in
            guard !runner.isClosed, runner.currentGeneration == generation, !latch.withLock({ $0 }) else {
                throw CancellationError()
            }
            let groupKey = groupID.uuidString.lowercased()
            let approvedRoster = try? membership.current(groupID)
            let approvedSet: Set<UUID>? = approvedRoster.map { Set($0.members.map(\.user_id)) }
            let unbootstrapped = approvedRoster == nil

            let flags =
                (try? store.vault.readTransaction {
                    let conflict = try store.vault.get("group-membership-conflict", groupKey) != nil
                    let rejected = try store.vault.get("group-last-rejection", groupKey) != nil
                    let mutationCount = try store.vault.ids("group-mutation").filter { $0.contains(groupKey) }.count
                    let joinCount = try store.vault.ids("group-join-plan").filter {
                        $0.hasPrefix(groupKey + "/")
                    }.count
                    let backfilled = try GroupsStore.isHistoryBackfillDoneInTransaction(store.vault, group: groupID)
                    return (conflict, rejected, mutationCount + joinCount, backfilled)
                }) ?? (false, false, 0, false)

            let recent: [GroupMessage]
            if flags.3 {
                recent = (try? store.historyPage(group: groupID, before: nil, limit: 100)) ?? []
            } else {
                recent = Array(((try? store.messages(groupID)) ?? []).suffix(100).reversed())
            }
            let reportable = recent.filter {
                $0.sender != accountID && $0.delivery == .received && $0.features?.reaction == nil
                    && !blockedPeers.contains($0.sender)
                    && !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            }

            let descriptions =
                flags.2 > 0
                ? Self.loadPendingDescriptionItems(group: groupID, people: people, store: store)
                : []
            let recoverable = ((try? recoveryBox.value.entries(group: groupID)) ?? []).count == 1
            let held = ((try? controlsBox.value.heldEnvelopes()) ?? []).filter { $0.group_id == groupID }
            let pending = ((try? controlsBox.value.pending()) ?? []).filter { $0.group == groupID }
            let bootstrapIDs = Set(
                pending.compactMap { control -> UUID? in
                    guard unbootstrapped,
                        control.transition.action == .add || control.transition.action == .resync,
                        control.transition.target_id == accountID,
                        control.transition.members.contains(where: { $0.user_id == accountID })
                    else { return nil }
                    return control.id
                })

            guard !runner.isClosed, runner.currentGeneration == generation, !latch.withLock({ $0 }) else {
                throw CancellationError()
            }
            return GroupInfoSnapshot(
                groupID: groupID,
                approvedIDs: approvedSet,
                isUnbootstrapped: unbootstrapped,
                reportableMessages: reportable,
                hasMembershipConflict: flags.0,
                hasRejectedApproval: flags.1,
                pendingChanges: flags.2,
                pendingDescriptions: descriptions,
                hasRecoverableChange: recoverable,
                heldControls: held,
                pendingApprovals: pending,
                canBootstrapControlIDs: bootstrapIDs)
        }
        guard !closed, runner.currentGeneration == generation, !Task.isCancelled else { return nil }
        return loaded
    }
}
