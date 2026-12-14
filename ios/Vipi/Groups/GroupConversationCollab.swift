import SwiftUI
import VipiCore

/// Compact `+` attachment menu button in `GroupConversationView` offering `"Split a tab"`.
struct GroupComposerAttachMenu: View {
    let disabled: Bool
    let onSplitTab: () -> Void

    var body: some View {
        Menu {
            Button("Split a tab", systemImage: "divide.circle") {
                onSplitTab()
            }
            .accessibilityIdentifier("group-menu-split-tab")
        } label: {
            Image(systemName: "plus.circle")
                .font(.title2)
                .foregroundStyle(VipiDesign.highlight)
                .frame(minWidth: 44, minHeight: 48)
        }
        .disabled(disabled)
        .accessibilityLabel("More actions")
        .accessibilityIdentifier("group-attach-menu")
    }
}

/// Hosts the Group Tab Split sheet while keeping `GroupConversationView.swift` under 700 LOC.
struct GroupCollabHostModifier: ViewModifier {
    let groups: GroupsSession
    let group: GroupSnapshot?
    let chat: ChatSession
    @Binding var showTabSplitSheet: Bool
    let onToast: (String) -> Void

    func body(content: Content) -> some View {
        content.sheet(isPresented: $showTabSplitSheet) {
            if let group {
                let members = group.members.map { member in
                    TabSplitParticipant(
                        id: member.user_id,
                        displayName: member.display_name,
                        isSelf: member.user_id == groups.account
                    )
                }
                TabSplitSheet(
                    chat: chat,
                    group: group,
                    participants: members
                ) { toast in
                    onToast(toast)
                }
            }
        }
    }
}

extension GroupConversationView {
    func sendGroupTabSplitConfirmPaid(splitID: String, debtorID: String) {
        guard let group else { return }
        let lastHlc = VipiCollabStore.load(groups.store.vault, ref: .group(groupID), objectID: splitID)?.hlc
        let patch = TabSplitCollabCodec.makeCreditorConfirmPaidPatch(
            splitID: splitID,
            groupID: groupID.uuidString.lowercased(),
            creditorID: groups.account,
            debtorID: debtorID,
            lastHlc: lastHlc,
            nowMs: chat.now
        )
        Task {
            _ = await groups.send(group, text: "Confirmed payment received", collabObj: patch)
            if let debtorUUID = UUID(uuidString: debtorID),
                !chat.blockedPeers.contains(debtorUUID),
                !chat.changedIdentities.contains(debtorUUID)
            {
                _ = try? chat.send("Confirmed payment received", peer: debtorUUID, silent: true, collabObj: patch)
                await chat.synchronize()
            }
            showGroupQoLToast(String(localized: "Payment confirmed"))
        }
    }

    func sendGroupTabSplitMarkSent(splitID: String, railKind: String?) {
        guard let group else { return }
        let existing = VipiCollabStore.load(groups.store.vault, ref: .group(groupID), objectID: splitID)
        let patch = TabSplitCollabCodec.makeDebtorMarkSentPatch(
            splitID: splitID,
            groupID: groupID.uuidString.lowercased(),
            debtorID: groups.account,
            railKind: railKind,
            lastHlc: existing?.hlc,
            nowMs: chat.now
        )
        Task {
            _ = await groups.send(group, text: "Marked payment sent", collabObj: patch)
            if let creditorRaw = existing?.fields["creditor_id"]?.v.stringValue,
                let creditorUUID = UUID(uuidString: creditorRaw),
                creditorUUID != groups.account,
                !chat.blockedPeers.contains(creditorUUID),
                !chat.changedIdentities.contains(creditorUUID)
            {
                _ = try? chat.send("Marked payment sent", peer: creditorUUID, silent: true, collabObj: patch)
                await chat.synchronize()
            }
            showGroupQoLToast(String(localized: "Marked as sent"))
        }
    }

    @ViewBuilder func groupCollabAttachmentCard(_ message: GroupMessage) -> some View {
        if let collab = message.collabObj, collab.kind == .tabSplit {
            TabSplitSummaryCard(
                vault: groups.store.vault,
                ref: .group(groupID),
                initialPayload: collab,
                accountID: groups.account,
                outgoing: message.sender == groups.account,
                revision: groups.revision,
                nameForID: authorName,
                onCreditorConfirmPaid: { splitID, debtorID, _ in
                    sendGroupTabSplitConfirmPaid(splitID: splitID, debtorID: debtorID)
                },
                onDebtorMarkSent: { splitID, railKind, _ in
                    sendGroupTabSplitMarkSent(splitID: splitID, railKind: railKind)
                }
            )
            .padding(.horizontal, 6)
        }
    }
}
