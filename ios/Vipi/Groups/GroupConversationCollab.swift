import SwiftUI
import VipiCore

/// Compact `+` attachment menu button in `GroupConversationView` offering Trip, Checklist,
/// Availability Finder, and Tab Split creation.
struct GroupComposerAttachMenu: View {
    let disabled: Bool
    let onPlanTrip: () -> Void
    let onSharedList: () -> Void
    let onFindTime: () -> Void
    let onSplitTab: () -> Void

    var body: some View {
        Menu {
            Button("Plan a trip", systemImage: "map") {
                onPlanTrip()
            }
            .accessibilityIdentifier("group-menu-plan-trip")

            Button("Shared list", systemImage: "checklist") {
                onSharedList()
            }
            .accessibilityIdentifier("group-menu-shared-list")

            Button("Find a time", systemImage: "calendar.badge.clock") {
                onFindTime()
            }
            .accessibilityIdentifier("group-menu-find-time")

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

/// Hosts Group Tab Split and Wave 6B-2 collaborative Plan sheets while keeping `GroupConversationView.swift` under 700 LOC.
struct GroupCollabHostModifier: ViewModifier {
    let groups: GroupsSession
    let group: GroupSnapshot?
    let chat: ChatSession
    @Bindable var collab: CollabPlansSheetRouter
    let collabContext: CollabConversationContext?
    var practiceLanguage: String = "en"
    var nativeLanguage: String = "en"
    let onToast: (String) -> Void

    func body(content: Content) -> some View {
        content
            .sheet(isPresented: $collab.showTabSplitSheet) {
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
                        participants: members,
                        practiceLanguage: practiceLanguage,
                        nativeLanguage: nativeLanguage
                    ) { toast in
                        onToast(toast)
                    }
                }
            }
            .modifier(CollabPlansSheetsModifier(router: collab, context: collabContext))
    }
}

extension GroupConversationView {
    var groupCollabContext: CollabConversationContext? {
        guard isActiveMember else { return nil }
        return CollabConversationContext(
            chat: chat,
            groups: groups,
            group: group,
            ref: .group(groupID),
            accountID: groups.account,
            immersion: ui.immersion,
            nameForID: authorName,
            onRefresh: { refreshGroupMessages() },
            onToast: { showGroupQoLToast($0) },
            onJumpToMessage: { msgID in
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    ui.footerMode = .chat
                }
                jumpToGroupMessage(msgID, source: .mediaDrawer, recordAnchor: true)
            }
        )
    }

    @ViewBuilder var groupDecisionPinStrip: some View {
        if groupCollabContext != nil {
            DecisionPinStrip(
                decisions: ui.groupActiveDecisionsSnapshot,
                dismissedIDs: ui.collab.dismissedDecisionIDs,
                onOpen: { ui.collab.openDecision($0.decisionID) },
                onDismiss: { ui.collab.dismissDecisionBanner($0) }
            )
            .vipiBannerTransition()
        }
    }

    private var hasVisibleGroupDecisionPin: Bool {
        groupCollabContext != nil
            && ui.groupActiveDecisionsSnapshot.contains { !ui.collab.dismissedDecisionIDs.contains($0.decisionID) }
    }

    @ViewBuilder var groupTopBannerStack: some View {
        let decisionPinActive = hasVisibleGroupDecisionPin
        let unbootstrapped = isGroupUnbootstrapped
        VStack(spacing: 4) {
            if unbootstrapped {
                VStack(alignment: .leading, spacing: 8) {
                    if groups.v2.isBootstrapPending(groupID: groupID) {
                        HStack(spacing: 8) {
                            ProgressView().controlSize(.small)
                            Text("Syncing encryption…")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(VipiDesign.ink)
                        }
                    }
                    Text(
                        "Group encryption confirmation is still pending on this device. Ask a group admin to tap Resync encryption for you, or open Group info to leave."
                    )
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.ink)
                    Button("Open Group info") { ui.showInfo = true }
                        .font(.subheadline.weight(.semibold))
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(VipiDesign.surface)
                .vipiBannerTransition()
            } else if let notice = groups.notice {
                VStack(alignment: .leading, spacing: 10) {
                    Text(notice).font(.body)
                    Button("Refresh group") { Task { await groups.refresh() } }
                }
                .padding()
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(VipiDesign.surface)
                .vipiBannerTransition()
            } else {
                LanguageSwitchDownloadHost(coordinator: ui.downloadCoordinator)
                    .padding(.horizontal, 18)
                if let toast = ui.qolToast {
                    ConversationQoLToastBanner(
                        message: toast.message,
                        showOpenSettings: toast.showOpenSettings,
                        onDismiss: { ui.qolToast = nil }
                    )
                    .vipiBannerTransition()
                } else if decisionPinActive {
                    groupDecisionPinStrip
                    ChatRevealCue(reading: state.chatReading, vault: groups.store.vault, composing: ui.composing)
                } else {
                    ConversationNeuralVoiceBanner(target: languageSelection.target, speech: ui.speech)
                        .padding(.horizontal, 18)
                    ChatRevealCue(reading: state.chatReading, vault: groups.store.vault, composing: ui.composing)
                    ChatGesturesFloatingBanner(
                        reading: state.chatReading, composing: ui.composing, dismissed: ui.gesturesGuideDismissed,
                        onOpenGuide: { ui.showGesturesGuide = true },
                        onDismiss: {
                            ui.gesturesGuideDismissed = true
                            ChatGesturesGuideStore.dismiss(groups.store.vault)
                        })
                }
            }
        }
        .vipiBannerAnimation(isPresented: groups.notice != nil, value: groups.notice)
        .frame(maxWidth: .infinity)
    }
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
            _ = await groups.send(group, text: "Confirmed payment received", collabObj: patch, silent: true)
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
            _ = await groups.send(group, text: "Marked payment sent", collabObj: patch, silent: true)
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
        if let collabObj = message.collabObj, collabObj.kind == .tabSplit {
            TabSplitSummaryCard(
                vault: groups.store.vault,
                ref: .group(groupID),
                initialPayload: collabObj,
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
        } else if let collabObj = message.collabObj {
            CollabPlanTimelineCard(
                vault: groups.store.vault,
                ref: .group(groupID),
                initialPayload: collabObj,
                accountID: groups.account,
                revision: groups.revision,
                nowMs: chat.now,
                onOpenTrip: { ui.collab.openTrip($0) },
                onOpenChecklist: { ui.collab.openChecklist($0) },
                onOpenAvailability: { ui.collab.openAvailability($0) },
                onOpenDecision: { ui.collab.openDecision($0) }
            )
            .padding(.horizontal, 6)
        }
    }
}
