import SwiftUI
import VipiCore

struct GroupCreateView: View {
    let groups: GroupsSession?
    let drafts: GroupsStore
    let people: [ChatProfile]
    var onSaved: () -> Void = {}
    let onCreated: (UUID) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @FocusState private var editingName: Bool
    @State private var selected = Set<UUID>()
    @State private var created: UUID?
    @State private var selectionNotice: String?
    @State private var submitting = false
    @State private var loaded = false
    private var maxMembers: Int { groups?.defaultMaxMembers ?? GroupsUpgrade.maximumPeopleV2 }
    private var candidates: Set<UUID> { Set(people.map(\.id)).subtracting([drafts.vault.account]) }
    static func canSubmitCreation(
        loaded: Bool,
        submitting: Bool,
        groupsBusy: Bool,
        title: String
    ) -> Bool {
        loaded && !submitting && !groupsBusy && (try? GroupSelection.name(title)) != nil
    }
    private var canCreate: Bool {
        Self.canSubmitCreation(
            loaded: loaded,
            submitting: submitting,
            groupsBusy: groups?.busy == true,
            title: title
        )
    }
    private var actionTitle: LocalizedStringKey {
        if groups == nil { return "Save draft" }
        if selected.isEmpty { return "Create group" }
        if created != nil { return "Retry remaining invitations" }
        return "Create group and invite \(selected.count)"
    }
    var body: some View {
        let activeNotice = selectionNotice ?? groups?.notice
        List {
            Section {
                TextField("For example, Weekend friends", text: $title)
                    .font(.body).disabled(created != nil).accessibilityIdentifier("group-name")
                    .focused($editingName)
            } header: {
                Text("Group name").modifier(ScreenSpot(asset: "SpotNewGroup", editing: editingName))
            }
            Section {
                if groups == nil { Text("Reconnect to start a group chat.") }
                Text("Maximum \(maxMembers) people").font(.body)
                Text("\(selected.count + 1) of \(maxMembers) people selected, including you").font(.headline)
                    .monospacedDigit()
                    .contentTransition(.numericText(value: Double(selected.count + 1)))
                    .vipiAnimation(VipiMotion.bouncyMicro, reduced: VipiMotion.reducedFade, value: selected.count)
                    .accessibilityIdentifier("group-selection-count")
            } footer: {
                if groups != nil {
                    VipiBrandText(
                        "Message text is end-to-end encrypted. Vipi can see the group name, people and invitations.",
                        font: .footnote,
                        baseFontSize: 13,
                        foregroundColor: VipiDesign.secondary
                    )
                }
            }
            GroupPeoplePicker(
                people: people, account: drafts.vault.account, maxMembers: maxMembers,
                selected: $selected, notice: $selectionNotice)
            if let notice = activeNotice {
                Section {
                    Text(notice).font(.body).foregroundStyle(VipiDesign.destructiveText)
                        .vipiValidationErrorTransition()
                }
            }
        }
        .vipiValidationErrorAnimation(hasError: activeNotice != nil, value: activeNotice)
        .vipiValidationErrorFeedback(trigger: activeNotice) { $0 != nil }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            Button {
                Task { await submit() }
            } label: {
                Text(actionTitle).font(.headline).fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, minHeight: 30)
            }
            .buttonStyle(VipiProminentButtonStyle(cornerRadius: 14, verticalPadding: 11))
            .disabled(!canCreate).accessibilityIdentifier("group-create")
            .padding(.horizontal, 20).padding(.vertical, 8)
            .background(.bar)
        }
        .navigationTitle("New group")
        .task(id: drafts.vault.account) {
            do {
                if let draft = try drafts.creationDraft() {
                    title = draft.title
                    selected = draft.selected.intersection(candidates)
                    created = draft.groupID
                } else if let pending = groups?.pendingCreateTitle() {
                    title = pending
                }
                loaded = true
            } catch { selectionNotice = GroupsSession.explanation(error) }
        }
        .onChange(of: candidates) { _, allowed in selected.formIntersection(allowed) }
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                Button("Cancel") { dismiss() }.disabled(submitting || groups?.busy == true)
            }
        }
    }
    private func submit() async {
        guard canCreate else { return }
        submitting = true
        defer { submitting = false }
        do {
            let name = try GroupSelection.name(title)
            let invitees = selected.intersection(candidates)
            guard let groups else {
                try drafts.saveCreationDraft(.init(title: name, selected: invitees, groupID: created))
                dismiss()
                onSaved()
                return
            }
            var group = created.flatMap { groups.snapshot($0) }
            if group == nil { group = await groups.create(title: name, invitees: invitees, expected: created) }
            guard var current = group else {
                created = try drafts.creationDraft()?.groupID
                return
            }
            created = current.id
            var remaining = invitees
            for id in invitees.sorted(by: { $0.uuidString < $1.uuidString }) {
                if !current.members.contains(where: { $0.id == id })
                    && !current.invitations.contains(where: { $0.user_id == id })
                {
                    guard await groups.invite(current, person: id) else {
                        selected = remaining
                        return
                    }
                    current = groups.snapshot(current.id) ?? current
                }
                remaining.remove(id)
            }
            try drafts.clearCreationDraft(for: current.id)
            dismiss()
            onCreated(current.id)
        } catch { selectionNotice = GroupsSession.explanation(error) }
    }
}

struct GroupPeoplePicker: View {
    let people: [ChatProfile]
    let account: UUID
    var occupied = Set<UUID>()
    var maxMembers = GroupsUpgrade.maximumPeopleV2
    @Binding var selected: Set<UUID>
    @Binding var notice: String?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var search = ""
    @State private var selectionTrigger = 0
    private var matches: [ChatProfile] {
        people.filter {
            $0.id != account && !occupied.contains($0.id)
                && (search.isEmpty || $0.display_name.localizedCaseInsensitiveContains(search)
                    || $0.username.localizedCaseInsensitiveContains(search))
        }
        .sorted { $0.display_name.localizedCaseInsensitiveCompare($1.display_name) == .orderedAscending }
    }
    var body: some View {
        Section("People") {
            TextField("Search names or usernames", text: $search).textInputAutocapitalization(.never)
                .autocorrectionDisabled().font(.body)
            if matches.isEmpty {
                Text(
                    people.isEmpty
                        ? "No friends yet — you can create a group now and share an invite link."
                        : "No matching people. Try another name or username."
                ).font(.body)
            }
            ForEach(matches) { person in
                let isSelected = selected.contains(person.id)
                Button {
                    do {
                        selected = try GroupSelection.toggled(
                            person.id, in: selected, account: account, occupied: occupied, maxMembers: maxMembers)
                        notice = nil
                        selectionTrigger += 1
                    } catch { notice = GroupsSession.explanation(error) }
                } label: {
                    HStack(alignment: .center, spacing: 12) {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(person.display_name).font(.headline)
                            Text("@" + person.username).font(.body).foregroundStyle(VipiDesign.secondary)
                        }
                        Spacer()
                        Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                            .font(.title2)
                            .foregroundStyle(isSelected ? VipiDesign.highlight : VipiDesign.secondary)
                            .contentTransition(.symbolEffect(.replace))
                            .scaleEffect(isSelected || reduceMotion ? 1.0 : 0.90)
                            .animation(
                                reduceMotion ? VipiMotion.reducedFade : VipiMotion.bouncyMicro, value: isSelected)
                    }.padding(.vertical, 6).frame(minHeight: 48)
                }.accessibilityLabel("\(person.display_name), @\(person.username)").accessibilityValue(
                    isSelected ? "Selected" : "Not selected"
                )
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
        .sensoryFeedback(VipiHaptics.selection, trigger: selectionTrigger)
    }
}
