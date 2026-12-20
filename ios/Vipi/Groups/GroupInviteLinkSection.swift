import SwiftUI
import UIKit

struct GroupInviteLinkSection: View {
    let groups: GroupsSession
    let group: GroupSnapshot
    var onShareInvite: ((InviteDraft) -> Void)? = nil
    @State private var copied = false
    @State private var draft: InviteDraft?
    @State private var confirmReset = false
    @State private var confirmRevoke = false
    @State private var instantJoin = false

    private var summary: GroupInviteLinkSummary? { group.invite_link }
    private var localURL: URL? { groups.localInviteLinkURL(for: group) }
    private var activeInstantJoin: Bool {
        if let summary { return summary.instant_join == true }
        return group.isV2 && instantJoin
    }
    private var pendingInstantJoinChange: Bool {
        guard group.isV2, let summary else { return false }
        return instantJoin != (summary.instant_join == true)
    }

    private func presentShare(url: URL) {
        let next = InviteDraft.make(channel: .share, body: shareMessage(for: url))
        if let onShareInvite {
            onShareInvite(next)
        } else {
            draft = next
        }
    }

    private func shareMessage(for url: URL) -> String {
        String(
            localized:
                "Join “\(group.title)” on Vipi—chat in your own language while Vipi translates on your phone: \(url.absoluteString)"
        )
    }

    var body: some View {
        Section {
            if group.isV2 {
                Toggle("Allow instant join", isOn: $instantJoin)
                    .disabled(groups.busy)
                    .accessibilityIdentifier("group-invite-link-instant-join")
                if pendingInstantJoinChange {
                    Button("Reset link to apply setting", systemImage: "arrow.clockwise") {
                        confirmReset = true
                    }
                    .disabled(groups.busy)
                    .accessibilityIdentifier("group-invite-link-apply-reset")
                }
            }
            if let summary {
                if let localURL {
                    Text(localURL.absoluteString)
                        .font(.footnote.monospaced())
                        .lineLimit(1)
                        .truncationMode(.middle)
                        .foregroundStyle(.secondary)
                    Button("Share link", systemImage: "square.and.arrow.up") {
                        presentShare(url: localURL)
                    }
                    .disabled(groups.busy)
                    Button(copied ? "Link copied" : "Copy link", systemImage: copied ? "checkmark" : "doc.on.doc") {
                        UIPasteboard.general.string = localURL.absoluteString
                        copied = true
                    }
                    .disabled(groups.busy)
                    Button("Reset link", systemImage: "arrow.clockwise") { confirmReset = true }
                        .disabled(groups.busy)
                } else {
                    Text(
                        "An invite link is active (\(summary.use_count) joined). Reset it to generate a new link you can share."
                    )
                    .font(.body)
                    Button("Reset and share new link", systemImage: "square.and.arrow.up") { confirmReset = true }
                        .disabled(groups.busy)
                }
                Button("Revoke link", systemImage: "xmark.circle", role: .destructive) { confirmRevoke = true }
                    .disabled(groups.busy)
            } else {
                Button("Create and share invite link", systemImage: "link.badge.plus") {
                    Task {
                        if let url = await groups.createOrResetInviteLink(
                            group, instantJoin: group.isV2 && instantJoin)
                        {
                            copied = false
                            presentShare(url: url)
                        }
                    }
                }
                .disabled(groups.busy || group.effectiveMemberCount >= group.effectiveMaxMembers)
            }
        } header: {
            Text("Group invite link")
        } footer: {
            Text(
                activeInstantJoin
                    ? "Anyone with this link can join right away (up to \(group.effectiveMaxMembers) people)."
                    : "Anyone with this link can request to join (up to \(group.effectiveMaxMembers) people). An admin approves new members before they join."
            )
        }
        .task(id: "\(summary?.id.uuidString ?? "none")-\(summary?.instant_join == true)") {
            instantJoin = summary?.instant_join ?? false
        }
        .sheet(item: $draft) { SystemInviteComposer(draft: $0) }
        .alert("Reset this group invite link?", isPresented: $confirmReset) {
            Button("Reset link") {
                copied = false
                Task {
                    if let url = await groups.createOrResetInviteLink(group, instantJoin: group.isV2 && instantJoin) {
                        presentShare(url: url)
                    }
                }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("The previous link will stop working right away, and a fresh 30-day link will be created.")
        }
        .alert("Revoke this group invite link?", isPresented: $confirmRevoke) {
            Button("Revoke link", role: .destructive) {
                copied = false
                Task { _ = await groups.revokeInviteLink(group) }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Anyone using this link will no longer be able to join the group.")
        }
    }
}
