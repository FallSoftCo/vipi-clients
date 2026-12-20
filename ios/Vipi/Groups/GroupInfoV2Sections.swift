import SwiftUI
import VipiCore

/// Notification push-level picker (`All` / `Mentions & Replies` / `Muted`) backed by
/// `PUT /v1/groups/{id}/push-level` and local preferences.
struct GroupPushLevelSection: View {
    let groups: GroupsSession
    let group: GroupSnapshot

    private var selectedLevel: GroupPushLevel {
        if groups.preferences(group.id).muted && group.push_level == nil {
            return .muted
        }
        return group.resolvedPushLevel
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
                    VStack(alignment: .leading, spacing: 6) {
                        Text(person?.display_name ?? String(localized: "Join request")).font(.headline)
                        Text(
                            person.map { "@\($0.username)" }
                                ?? String(localized: "Requested to join via invite link")
                        )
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
