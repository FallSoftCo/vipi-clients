import SwiftUI
import UIKit

struct GroupInfoView: View {
    let groups: GroupsSession
    let groupID: UUID
    let people: [ChatProfile]
    let chat: ChatSession
    let reviewIdentity: (UUID) -> Void
    var immersion: ConversationImmersion? = nil
    var speech: SpeechPlayback? = nil
    var knownLanguage: String = "en"
    var targetLanguage: String = "es"
    var immersionMode: ImmersionMode = .incremental
    var collabContext: CollabConversationContext? = nil
    var onJumpToMessage: ((UUID) -> Void)? = nil
    var onOpenSearch: (() -> Void)? = nil
    var onMemberBlocked: () -> Void = {}
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    @State private var name = ""
    @State private var adding = false
    @State private var shareInviteDraft: InviteDraft?
    @State private var showGesturesGuide = false
    @State private var confirmation: GroupConfirmation?
    @State private var bootstrap: GroupPendingControl?
    @State private var reporting: HumanReportSelection?
    @State private var choosingReport = false
    @State private var chosenReportMessage: GroupMessage?
    @State private var blockingMember: GroupMemberBlockTarget?
    @State private var blockBusy = false
    @State private var memberSearch = ""
    @State private var cachedApprovedIDs: Set<UUID>? = nil
    @State private var cachedIsUnbootstrapped = false
    @State private var cachedReportableMessages: [GroupMessage] = []
    private var group: GroupSnapshot? { groups.snapshot(groupID) }
    private var isUnbootstrapped: Bool {
        groups.isActive(groupID) && (cachedIsUnbootstrapped || groups.isUnbootstrapped(groupID))
    }
    private func filteredMembers(_ group: GroupSnapshot) -> [GroupMember] {
        let trimmed = memberSearch.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return group.members }
        return group.members.filter {
            $0.display_name.localizedCaseInsensitiveContains(trimmed)
                || $0.username.localizedCaseInsensitiveContains(trimmed)
        }
    }
    private func memberDisplayName(_ id: UUID) -> String {
        group?.members.first { $0.id == id }?.display_name
            ?? people.first { $0.id == id }?.display_name
            ?? groups.savedSenderName(groupID, person: id)
            ?? String(localized: "Group member")
    }
    var body: some View {
        groupInfoList
            .sheet(
                isPresented: $choosingReport,
                onDismiss: {
                    if let selected = chosenReportMessage {
                        chosenReportMessage = nil
                        reporting = HumanReportSelection(
                            peer: selected.sender, peerName: memberDisplayName(selected.sender),
                            groupMessage: selected)
                    }
                }
            ) {
                ReportMessagePicker(
                    choices: cachedReportableMessages.map { .init(id: $0.id.uuidString, original: $0.text) }
                ) { id in
                    chosenReportMessage = cachedReportableMessages.first { $0.id.uuidString == id }
                }
            }
            .sheet(item: $reporting) { selection in
                if let targetPeer = selection.peer {
                    HumanReportView(
                        chat: chat, peer: targetPeer, peerName: selection.peerName,
                        evidence: selection.evidence, isGroupContext: true)
                }
            }
            .modifier(
                GroupMemberBlockModifier(
                    chat: chat, groups: groups, isV2: group?.isV2 == true, target: $blockingMember, busy: $blockBusy
                ) {
                    onMemberBlocked()
                    dismiss()
                })
    }
    private var groupInfoList: some View {
        List {
            if let group {
                if let immersion, let speech {
                    Section {
                        if let onOpenSearch {
                            Button {
                                onOpenSearch()
                            } label: {
                                Label("Search in group", systemImage: "magnifyingglass")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(VipiDesign.ink)
                                    .frame(maxWidth: .infinity, minHeight: 40, alignment: .leading)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .accessibilityIdentifier("group-info-search")
                        }
                        GroupMediaDrawerSummaryLink(
                            groups: groups,
                            groupID: group.id,
                            chat: chat,
                            memberDisplayName: memberDisplayName,
                            immersion: immersion,
                            speech: speech,
                            knownLanguage: knownLanguage,
                            targetLanguage: targetLanguage,
                            immersionMode: immersionMode,
                            collabContext: collabContext
                        ) { messageID in
                            onJumpToMessage?(messageID)
                            dismiss()
                        }
                    }
                }
                if !groups.isActive(groupID) {
                    Text(
                        "You’re no longer in this group. These people and roles describe the last saved roster. Your messages remain available here."
                    ).font(.body)
                }
                if groups.hasMembershipConflict(groupID) {
                    Text(
                        "Conflicting encrypted group approvals were received. New messages are held. Ask an admin to resolve the group history or create a new group with confirmed identities."
                    ).font(.body)
                }
                if isUnbootstrapped {
                    Section("Encryption confirmation needed") {
                        Text(
                            "Group encryption hasn’t been confirmed on this device yet. Ask an admin to resync your membership, or leave and rejoin the group."
                        ).font(.body)
                        Button("Refresh group") { Task { await groups.refreshGroupDetail(groupID) } }
                            .disabled(groups.busy)
                    }
                }
                if groups.hasRejectedApproval(groupID) {
                    Section("An invalid group approval was blocked") {
                        Text(
                            "That approval couldn’t change who’s in this group. Your existing messages are still saved. Review the people and their encryption details before continuing."
                        ).font(.body)
                        Button("Dismiss this notice") { groups.dismissRejectedApproval(groupID) }
                    }
                }
                if groups.pendingChanges(groupID) > 0 {
                    Section("Saved group change") {
                        ForEach(groups.pendingDescriptions(groupID, people: people), id: \.self) {
                            Text($0).font(.headline)
                        }
                        Text(
                            "This change is waiting to be confirmed. Continue it before making another change or sending messages."
                        ).font(.body)
                        Button("Resume saved group change") { Task { await groups.resumePending(groupID) } }.disabled(
                            groups.busy)
                        if groups.hasRecoverableChange(groupID) {
                            Button("Check or cancel saved change") {
                                Task { _ = await groups.checkSavedGroupChange(groupID) }
                            }.disabled(groups.busy)
                        }
                        if let review = groups.recoveryReview, review.current.id == groupID {
                            Text(
                                "The server confirmed this saved change was never applied. Review the current people below, then close it to start a new change."
                            ).font(.body)
                            ForEach(review.current.members) { person in
                                Text("\(person.display_name) · \(person.role.localizedLabel)").font(.subheadline)
                            }
                            Button("Close cancelled change", role: .destructive) {
                                Task { _ = await groups.confirmCancelledGroupChange() }
                            }.disabled(groups.busy)
                        }
                    }
                }
                Section("Group name") {
                    if groups.isActive(groupID) && group.canManage(groups.account) {
                        TextField("Group name", text: $name).font(.body)
                        Button("Save name") { Task { _ = await groups.rename(group, title: name) } }.disabled(
                            groups.busy || name == group.title || (try? GroupSelection.name(name)) == nil)
                    } else {
                        Text(group.title).font(.title2.bold())
                    }
                }
                if groups.isActive(groupID) {
                    GroupPushLevelSection(groups: groups, group: group)
                }
                Section {
                    Text(
                        "Your language practice settings apply to you alone. Other people can practice different languages in the same conversation."
                    ).font(.body)
                    if chat.feedbackVault != nil {
                        let globalSharing = chat.isGlobalLearningSharingEnabled()
                        Toggle(
                            "Share my language in this chat",
                            isOn: Binding(
                                get: { globalSharing && chat.isChatLearningSharingEnabled(for: .group(groupID)) },
                                set: { chat.setChatLearningSharing($0, for: .group(groupID)) }
                            )
                        )
                        .disabled(!globalSharing)
                        .accessibilityIdentifier("group-info-share-learning-language")
                    }
                    Button("Message gestures", systemImage: "hand.tap") { showGesturesGuide = true }
                        .accessibilityIdentifier("conversation-gestures-guide")
                    if !cachedReportableMessages.isEmpty {
                        Button("Report a message", systemImage: "flag") { choosingReport = true }
                            .accessibilityIdentifier("group-report-message-picker")
                    }
                }
                ForEach(groups.heldControls(groupID), id: \.id) { item in
                    Section("Group approval waiting for encryption review") {
                        Text(
                            "Confirm the inviter’s existing encryption details, then try opening the saved group approval."
                        ).font(.body)
                        Button("Review inviter’s encryption details") { reviewIdentity(item.sender_id) }
                        Button("Try opening group approval") { groups.retryHeld(groupID) }
                    }
                }
                ForEach(groups.pendingApprovals(groupID)) { control in
                    Section("Confirm group membership") {
                        Text(
                            "This approval came through an existing encrypted conversation. Review the inviter’s encryption details and everyone listed below before you confirm."
                        ).font(.body)
                        Button("Review inviter’s encryption details") { reviewIdentity(control.sender) }
                        ForEach(control.transition.members, id: \.user_id) { person in
                            let member = group.members.first { $0.id == person.user_id }
                            VStack(alignment: .leading, spacing: 6) {
                                Text(member?.display_name ?? String(localized: "Group member")).font(.headline)
                                Text(
                                    (member.map { "@" + $0.username } ?? person.user_id.uuidString.lowercased()) + " · "
                                        + person.role.localizedLabel
                                ).font(.body)
                            }
                        }
                        if groups.canBootstrap(control) {
                            Button("Confirm these people") { bootstrap = control }.disabled(groups.busy)
                        } else {
                            Text(
                                "An earlier group approval is missing. If its original sender is still in this group, ask them to resend it. If they’ve left or changed devices, start a new group after confirming everyone’s encryption details. These messages stay saved here."
                            ).font(.body)
                        }
                    }
                }
                let languageSummary = chat.groupLanguageSummary(group: group)
                if languageSummary.hasSharedLanguages {
                    Section {
                        GroupLanguagesPillStrip(summary: languageSummary)
                    }
                }
                GroupPendingJoinRequestsSection(groups: groups, group: group, people: people)
                let visibleMembers = filteredMembers(group)
                let isFilteringMembers = !memberSearch.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                let peopleHeader =
                    isFilteringMembers
                    ? String(localized: "People · \(visibleMembers.count) of \(group.effectiveMemberCount)")
                    : String(localized: "People · \(group.effectiveMemberCount) of \(group.effectiveMaxMembers)")
                Section(peopleHeader) {
                    if group.members.count > 20 {
                        HStack(spacing: 8) {
                            Image(systemName: "magnifyingglass")
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(VipiDesign.secondary)
                                .accessibilityHidden(true)
                            TextField("Search members", text: $memberSearch)
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                                .font(.body)
                                .accessibilityIdentifier("group-info-member-search")
                            if !memberSearch.isEmpty {
                                Button {
                                    memberSearch = ""
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .font(.body)
                                        .foregroundStyle(VipiDesign.secondary)
                                        .frame(width: 44, height: 44)
                                        .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("Clear search")
                                .accessibilityIdentifier("group-info-member-search-clear")
                            }
                        }
                    }
                    ForEach(visibleMembers) { member in
                        groupMemberRow(member, in: group, languageSummary: languageSummary)
                    }
                    if groups.isActive(groupID) && group.canManage(groups.account) {
                        Button("Invite people") { adding = true }
                            .disabled(group.effectiveMemberCount >= group.effectiveMaxMembers)
                    }
                }
                if groups.isActive(groupID) && group.canManage(groups.account) {
                    GroupInviteLinkSection(groups: groups, group: group) { draft in
                        shareInviteDraft = draft
                    }
                }
                if !group.invitations.isEmpty {
                    Section("Pending invitations") {
                        ForEach(group.invitations) { invitation in
                            VStack(alignment: .leading, spacing: 6) {
                                Text(
                                    people.first { $0.id == invitation.user_id }?.display_name
                                        ?? String(localized: "Invited person")
                                )
                                .font(.headline)
                                Text("Waiting for them to accept").font(.body)
                                if groups.isActive(groupID) && group.canManage(groups.account) {
                                    Button("Cancel invitation", role: .destructive) {
                                        confirmation = .cancelInvitation(invitation.id)
                                    }
                                    .frame(minHeight: 44, alignment: .leading)
                                    .buttonStyle(.borderless)
                                }
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }
                groupFooterSection(for: group)
                if let notice = groups.notice {
                    Section {
                        Text(notice).font(.body)
                        Button("Refresh group") { Task { await groups.refresh() } }
                    }
                }
            } else {
                Text("You’re no longer a member of this group.").font(.body)
            }
        }.navigationTitle("Group info").toolbar {
            ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
        }
        .onAppear {
            UIApplication.shared.sendAction(
                #selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
        }
        .task {
            name = group?.title ?? ""
            await groups.refreshGroupDetail(groupID)
            name = group?.title ?? name
        }
        .refreshable {
            await groups.refreshGroupDetail(groupID)
            name = group?.title ?? name
        }
        .onChange(of: scenePhase) { _, phase in
            guard phase == .active else { return }
            Task {
                await groups.refreshGroupDetail(groupID)
                name = group?.title ?? name
            }
        }
        .task(id: groups.revision) {
            let store = groups.store
            let membership = groups.membership
            let targetGroupID = groupID
            let accountID = groups.account
            let blocked = chat.blockedPeers
            let loaded = await Task.detached(priority: .utility) {
                let approvedRoster = try? membership.current(targetGroupID)
                let approvedSet: Set<UUID>? = approvedRoster.map { Set($0.members.map(\.user_id)) }
                let unbootstrapped = approvedRoster == nil
                let isBackfilled =
                    (try? store.vault.readTransaction {
                        try GroupsStore.isHistoryBackfillDoneInTransaction(store.vault, group: targetGroupID)
                    }) == true
                let recent: [GroupMessage]
                if isBackfilled {
                    recent = (try? store.historyPage(group: targetGroupID, before: nil, limit: 100)) ?? []
                } else {
                    recent = Array(((try? store.messages(targetGroupID)) ?? []).suffix(100).reversed())
                }
                let reportable = recent.filter {
                    $0.sender != accountID && $0.delivery == .received && $0.features?.reaction == nil
                        && !blocked.contains($0.sender)
                        && !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                }
                return (approvedSet, unbootstrapped, reportable)
            }.value
            guard !Task.isCancelled else { return }
            cachedApprovedIDs = loaded.0
            cachedIsUnbootstrapped = loaded.1
            cachedReportableMessages = loaded.2
        }
        .sheet(isPresented: $adding) {
            if let group { NavigationStack { GroupInviteView(groups: groups, groupID: group.id, people: people) } }
        }
        .sheet(isPresented: $showGesturesGuide) {
            ChatGesturesGuideSheet { showGesturesGuide = false }
        }
        .sheet(item: $shareInviteDraft) { SystemInviteComposer(draft: $0) }
        .alert(
            confirmation?.title ?? "",
            isPresented: Binding(get: { confirmation != nil }, set: { if !$0 { confirmation = nil } }),
            presenting: confirmation
        ) { action in
            Button(action.action, role: action.isDestructive ? .destructive : nil) {
                confirmation = nil
                Task {
                    guard let group else { return }
                    if action.suffix == "/leave" {
                        if await groups.leave(group) { dismiss() }
                    } else if action.suffix.hasPrefix("/approve/"),
                        let person = UUID(uuidString: String(action.suffix.dropFirst("/approve/".count)))
                    {
                        await groups.approveJoin(group, person: person)
                    } else {
                        _ = await groups.change(
                            group, method: action.method, suffix: action.suffix, fields: action.fields)
                    }
                }
            }
            Button("Cancel", role: .cancel) { confirmation = nil }
        } message: { action in
            Text(action.detail)
        }
        .confirmationDialog(
            "Trust this inviter and confirm this exact group?",
            isPresented: Binding(get: { bootstrap != nil }, set: { if !$0 { bootstrap = nil } }),
            titleVisibility: .visible
        ) {
            Button("Confirm group membership") {
                if let bootstrap { groups.confirmBootstrap(bootstrap) }
                bootstrap = nil
            }
            Button("Cancel", role: .cancel) { bootstrap = nil }
        } message: {
            Text(
                "Only confirm after reviewing the inviter’s existing encryption details and the complete list of people above."
            )
        }
    }

    @ViewBuilder
    private func groupMemberRow(
        _ member: GroupMember, in group: GroupSnapshot, languageSummary: GroupLanguageSummary
    ) -> some View {
        let isSelf = member.id == groups.account
        let needsApproval: Bool = {
            guard !isUnbootstrapped, let approvedIDs = cachedApprovedIDs else { return false }
            return !approvedIDs.contains(member.id) && groups.isActive(groupID)
                && group.canManage(groups.account) && !isSelf
        }()
        let memberContext =
            isSelf
            ? (languageSummary.hasSharedLanguages ? languageSummary.selfContext : nil)
            : languageSummary.peerContexts[member.id]
        let languageTag = PeerLearningCopy.memberPracticingTag(memberContext)
        HStack(spacing: 12) {
            ContactAvatar(
                peer: member.id,
                name: member.display_name,
                size: 36,
                jpeg: chat.cachedAvatar(member.id)
            )
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(isSelf ? String(localized: "\(member.display_name) (you)") : member.display_name)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(1)
                    if member.role != .member {
                        Text(member.role.localizedLabel)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(VipiDesign.highlight)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(VipiDesign.highlight.opacity(0.12), in: Capsule())
                    }
                }
                Text("@\(member.username)")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
                if let languageTag {
                    Text(verbatim: languageTag)
                        .font(.caption2)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(1)
                        .accessibilityIdentifier("group-member-language-" + member.id.uuidString.lowercased())
                }
                if needsApproval {
                    Text("Needs admin approval")
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(VipiDesign.highlight)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            if !isSelf {
                groupMemberActionsMenu(member, in: group, needsApproval: needsApproval)
            }
        }
        .padding(.vertical, 2)
    }

    @ViewBuilder
    private func groupMemberActionsMenu(
        _ member: GroupMember, in group: GroupSnapshot, needsApproval: Bool
    ) -> some View {
        Menu {
            Button {
                reviewIdentity(member.id)
            } label: {
                Label("Encryption details", systemImage: "lock.shield")
            }
            if groups.isActive(groupID) && !isUnbootstrapped {
                Button {
                    Task { _ = await groups.sendResyncToMember(group: group.id, target: member.id) }
                } label: {
                    Label("Resync encryption", systemImage: "arrow.triangle.2.circlepath")
                }
                .disabled(groups.busy)
                .accessibilityIdentifier("group-member-resync-" + member.id.uuidString.lowercased())
            }
            if needsApproval {
                Button {
                    confirmation = .approve(member)
                } label: {
                    Label("Approve this person", systemImage: "checkmark.shield")
                }
            }
            if groups.isActive(groupID) && group.role(for: groups.account) == .owner {
                Button {
                    confirmation = .toggleAdmin(member)
                } label: {
                    Label(
                        member.role == .admin
                            ? String(localized: "Remove admin role")
                            : String(localized: "Make admin"),
                        systemImage: member.role == .admin
                            ? "person.badge.minus" : "person.badge.shield.checkmark"
                    )
                }
                Button {
                    confirmation = .transferOwnership(member)
                } label: {
                    Label("Transfer ownership", systemImage: "crown")
                }
            }
            Divider()
            Button {
                reporting = HumanReportSelection(
                    peer: member.id, peerName: member.display_name, groupMessage: nil)
            } label: {
                Label("Report", systemImage: "flag")
            }
            .accessibilityIdentifier("group-member-report-" + member.id.uuidString.lowercased())
            if !chat.blockedPeers.contains(member.id) {
                Button(role: .destructive) {
                    blockingMember = GroupMemberBlockTarget(id: member.id, name: member.display_name)
                } label: {
                    Label("Block", systemImage: "nosign")
                }
                .disabled(blockBusy)
                .accessibilityIdentifier("group-member-block-" + member.id.uuidString.lowercased())
            }
            if groups.isActive(groupID) && group.canRemove(groups.account, member.id) {
                Button(role: .destructive) {
                    confirmation = .remove(member)
                } label: {
                    Label("Remove from group", systemImage: "person.fill.xmark")
                }
            }
        } label: {
            Image(systemName: "ellipsis")
                .font(.body.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("Actions for \(member.display_name)")
        .accessibilityIdentifier("group-member-actions-" + member.id.uuidString.lowercased())
    }

    @ViewBuilder
    private func groupFooterSection(for group: GroupSnapshot) -> some View {
        let isOwnerWithOthers =
            group.role(for: groups.account) == .owner && group.effectiveMemberCount > 1 && !isUnbootstrapped
        Section {
            Text(
                "Message text is end-to-end encrypted between current devices. Vipi can see the group name, people, roles and invitations. New members don’t receive earlier messages."
            ).font(.body)
            Text(
                group.isV2
                    ? "Removing someone or leaving can’t erase copies already delivered. Blocking someone hides their messages in this group without forcing you to leave."
                    : "Removing someone or leaving can’t erase copies already delivered. Blocking a person also leaves groups you share."
            ).font(.body)
            Button("Leave group", role: .destructive) {
                confirmation = .leave(group, isOwner: group.role(for: groups.account) == .owner)
            }
            .disabled(!groups.isActive(groupID) || isOwnerWithOthers || groups.busy)
            if isOwnerWithOthers {
                Text("Transfer ownership to another person before leaving.")
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
            }
        }
    }
}
private struct GroupConfirmation: Identifiable {
    let id = UUID()
    let title: String
    let detail: String
    let action: String
    let suffix: String
    let method: String
    let fields: [String: String]
    let isDestructive: Bool

    static func approve(_ member: GroupMember) -> Self {
        Self(
            title: String(localized: "Approve \(member.display_name) for this group?"),
            detail: String(
                localized:
                    "Confirm their encryption details first. Your approval will let everyone send them future group messages."
            ),
            action: String(localized: "Approve membership"),
            suffix: "/approve/\(member.id.uuidString.lowercased())",
            method: "POST",
            fields: [:],
            isDestructive: false)
    }

    static func toggleAdmin(_ member: GroupMember) -> Self {
        Self(
            title: member.role == .admin
                ? String(localized: "Remove admin role?")
                : String(localized: "Make \(member.display_name) an admin?"),
            detail: String(localized: "Admins can invite people, rename the group and remove members."),
            action: String(localized: "Confirm role change"),
            suffix: "/members/\(member.id.uuidString.lowercased())",
            method: "PATCH",
            fields: ["role": member.role == .admin ? "member" : "admin"],
            isDestructive: false)
    }

    static func transferOwnership(_ member: GroupMember) -> Self {
        Self(
            title: String(localized: "Make \(member.display_name) the owner?"),
            detail: String(localized: "They’ll manage admin roles and ownership. You’ll become an admin."),
            action: String(localized: "Transfer ownership"),
            suffix: "/members/\(member.id.uuidString.lowercased())",
            method: "PATCH",
            fields: ["role": "owner"],
            isDestructive: false)
    }

    static func remove(_ member: GroupMember) -> Self {
        Self(
            title: String(localized: "Remove \(member.display_name)?"),
            detail: String(
                localized: "They won’t receive future messages. Messages already delivered stay on their device."
            ),
            action: String(localized: "Remove person"),
            suffix: "/members/\(member.id.uuidString.lowercased())",
            method: "DELETE",
            fields: [:],
            isDestructive: true)
    }

    static func cancelInvitation(_ invitationID: UUID) -> Self {
        Self(
            title: String(localized: "Cancel this invitation?"),
            detail: String(localized: "This person won’t be able to join using this invitation."),
            action: String(localized: "Cancel invitation"),
            suffix: "/invitations/\(invitationID.uuidString.lowercased())",
            method: "DELETE",
            fields: [:],
            isDestructive: true)
    }

    static func leave(_ group: GroupSnapshot, isOwner: Bool) -> Self {
        Self(
            title: String(localized: "Leave \(group.title)?"),
            detail: isOwner
                ? String(
                    localized:
                        "Transfer ownership to another person first. After that, you can leave while keeping your saved messages on this device."
                )
                : String(localized: "You’ll stop receiving new messages. Your saved messages remain on this device."),
            action: String(localized: "Leave group"),
            suffix: "/leave",
            method: "POST",
            fields: [:],
            isDestructive: true)
    }
}
enum GroupInviteFormatting {
    static func inviteButtonTitle(count: Int) -> String {
        if count == 1 {
            return String(localized: "Invite 1 person")
        }
        return String(localized: "Invite \(count) people")
    }
}

private struct GroupInviteView: View {
    let groups: GroupsSession
    let groupID: UUID
    let people: [ChatProfile]
    @Environment(\.dismiss) private var dismiss
    @State private var selected = Set<UUID>()
    @State private var notice: String?
    @State private var shareInviteDraft: InviteDraft?
    var body: some View {
        let activeNotice = notice ?? groups.notice
        List {
            Text("People choose whether to join. They’ll only receive messages sent after they accept.").font(.body)
            if let group = groups.snapshot(groupID) {
                if groups.isActive(groupID) && group.canManage(groups.account) {
                    GroupInviteLinkSection(groups: groups, group: group) { draft in
                        shareInviteDraft = draft
                    }
                }
                GroupPeoplePicker(
                    people: people, account: groups.account,
                    occupied: Set(
                        group.members.filter { $0.id != groups.account }.map(\.id) + group.invitations.map(\.user_id)),
                    maxMembers: group.effectiveMaxMembers,
                    selected: $selected, notice: $notice)
                if let message = activeNotice {
                    Text(message).font(.body).foregroundStyle(VipiDesign.destructive)
                        .vipiValidationErrorTransition()
                }
                Button {
                    Task {
                        for id in selected.sorted(by: { $0.uuidString < $1.uuidString }) {
                            guard let current = groups.snapshot(groupID), await groups.invite(current, person: id)
                            else { return }
                            selected.remove(id)
                        }
                        dismiss()
                    }
                } label: {
                    Text(GroupInviteFormatting.inviteButtonTitle(count: selected.count))
                        .font(.headline)
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle(scale: 0.97))
                .disabled(groups.busy || selected.isEmpty)
            }
        }
        .sheet(item: $shareInviteDraft) { SystemInviteComposer(draft: $0) }
        .vipiValidationErrorAnimation(hasError: activeNotice != nil, value: activeNotice)
        .vipiValidationErrorFeedback(trigger: activeNotice) { $0 != nil }
        .navigationTitle("Invite people").toolbar {
            ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
        }
    }
}
