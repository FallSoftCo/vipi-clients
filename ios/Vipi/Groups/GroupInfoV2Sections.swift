import SwiftUI
import VipiCore

/// Notification push-level picker (`All` / `Mentions & Replies` / `Muted`) backed by
/// `PUT /v1/groups/{id}/push-level` and local preferences, plus Groups v2 single shared sound.
struct GroupPushLevelSection: View {
    let groups: GroupsSession
    let group: GroupSnapshot
    var chat: ChatSession? = nil
    @State private var showGroupSoundPicker = false

    private var selectedLevel: GroupPushLevel {
        if groups.preferences(group.id).muted && group.push_level == nil {
            return .muted
        }
        return group.resolvedPushLevel
    }

    private var selectedEtiquette: GroupEtiquettePreference {
        group.resolvedEtiquettePreference
    }

    var body: some View {
        Section("Notifications") {
            Picker(
                "Notifications",
                selection: Binding(
                    get: { selectedLevel },
                    set: { newLevel in
                        guard newLevel != selectedLevel else { return }
                        if group.isV2 {
                            Task { _ = await groups.setPushLevel(group.id, level: newLevel) }
                        } else {
                            groups.setMuted(group.id, newLevel == .muted)
                        }
                    }
                )
            ) {
                Text("All").tag(GroupPushLevel.all)
                if group.isV2 {
                    Text("Mentions & Replies").tag(GroupPushLevel.mentions)
                }
                Text("Muted").tag(GroupPushLevel.muted)
            }
            .accessibilityIdentifier("group-info-push-level")
            if group.isV2 && selectedLevel != .muted {
                Picker(
                    "Alert pacing",
                    selection: Binding(
                        get: { selectedEtiquette.mode },
                        set: { newMode in
                            guard newMode != selectedEtiquette.mode else { return }
                            let nextHold: Int? =
                                newMode == .holdBurst
                                ? (selectedEtiquette.effectiveBurstHoldSeconds ?? EtiquettePayload.defaultBurstHoldSec)
                                : nil
                            let pref = GroupEtiquettePreference(mode: newMode, burstHoldSeconds: nextHold).normalized()
                            Task { _ = await groups.setGroupEtiquette(group.id, preference: pref) }
                        }
                    )
                ) {
                    Text("Default").tag(GroupEtiquettePreferenceMode.default)
                    Text("Next open").tag(GroupEtiquettePreferenceMode.nextOpen)
                    Text("Bundle quick replies").tag(GroupEtiquettePreferenceMode.holdBurst)
                    Text("Silent").tag(GroupEtiquettePreferenceMode.silent)
                }
                .accessibilityIdentifier("group-info-etiquette-mode")
                if selectedEtiquette.mode == .holdBurst {
                    Picker(
                        "Wait before alerting",
                        selection: Binding(
                            get: {
                                selectedEtiquette.effectiveBurstHoldSeconds ?? EtiquettePayload.defaultBurstHoldSec
                            },
                            set: { newSeconds in
                                let pref = GroupEtiquettePreference(mode: .holdBurst, burstHoldSeconds: newSeconds)
                                Task { _ = await groups.setGroupEtiquette(group.id, preference: pref) }
                            }
                        )
                    ) {
                        ForEach(GroupEtiquettePreference.presetBurstHoldSeconds, id: \.self) { seconds in
                            Text("\(seconds)s").tag(seconds)
                        }
                    }
                    .accessibilityIdentifier("group-info-etiquette-burst-window")
                }
            }
            if group.isV2, let chat, !chat.isGuestAccount {
                Button {
                    showGroupSoundPicker = true
                } label: {
                    LabeledContent {
                        Text(
                            CustomSoundLabels.summary(
                                for: chat.ownCustomSound(slot: .group, groupID: group.id)?.wire
                            )
                        )
                        .foregroundStyle(VipiDesign.secondary)
                    } label: {
                        Label("Group notification sound", systemImage: "waveform")
                            .foregroundStyle(VipiDesign.ink)
                    }
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("group-info-custom-sound")
                .fullScreenCover(isPresented: $showGroupSoundPicker) {
                    CustomSoundPickerSheet(
                        chat: chat,
                        mode: .groupSlot(groupID: group.id, groupTitle: group.title)
                    )
                }
            }
            Text(footerText)
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
        }
    }

    private var footerText: String {
        if !group.isV2 {
            return String(
                localized: "Choose whether to get alerts for every message or mute this group."
            )
        }
        if group.effectiveMemberCount > GroupsV2Policy.largeGroupUxThreshold {
            return String(
                localized:
                    "Large groups default to Mentions & Replies to keep notifications calm. Unread counts still update."
            )
        }
        return String(
            localized:
                "Choose whether to get alerts for every message, only mentions and replies, or mute this group."
        )
    }
}

/// Pending join requests queue for admins/owners in Groups v2 with batch "Approve all" and
/// per-request Approve/Decline controls.
struct GroupPendingJoinRequestsSection: View {
    let groups: GroupsSession
    let group: GroupSnapshot
    let people: [ChatProfile]

    private var requests: [GroupJoinRequest] { group.join_requests ?? [] }

    /// Wraps `@username` handles in Unicode LTR isolates so RTL layouts render `@maya` instead of `maya@`.
    static func displayHandleText(_ value: String) -> String {
        value.hasPrefix("@") ? "\u{2066}\(value)\u{2069}" : value
    }

    var body: some View {
        if !requests.isEmpty && groups.isActive(group.id) && group.canManage(groups.account) {
            Section("Join requests · \(requests.count)") {
                if requests.count > 1 {
                    Button("Approve all (\(requests.count))", systemImage: "checkmark.circle.fill") {
                        let ids = requests.map(\.id)
                        Task { _ = await groups.approvePendingJoinRequests(group, requestIDs: ids) }
                    }
                    .font(.headline)
                    .disabled(groups.busy)
                    .accessibilityIdentifier("group-info-approve-all-join-requests")
                }
                ForEach(requests) { request in
                    let person = people.first { $0.id == request.user_id }
                    let labels = request.resolvedLabels(contact: person)
                    VStack(alignment: .leading, spacing: 6) {
                        Text(Self.displayHandleText(labels.primary)).font(.headline)
                        Text(Self.displayHandleText(labels.secondary))
                            .font(.subheadline).foregroundStyle(VipiDesign.secondary)
                        HStack(spacing: 12) {
                            Button("Approve") {
                                Task { _ = await groups.approvePendingJoinRequests(group, requestIDs: [request.id]) }
                            }
                            .buttonStyle(.borderedProminent)
                            .disabled(groups.busy)
                            Button("Decline", role: .destructive) {
                                Task { _ = await groups.declinePendingJoinRequest(group, requestID: request.id) }
                            }
                            .buttonStyle(.bordered)
                            .disabled(groups.busy)
                        }
                    }
                    .padding(.vertical, 4)
                }
            }
        }
    }
}
