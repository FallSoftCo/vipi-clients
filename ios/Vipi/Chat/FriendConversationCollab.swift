import SwiftUI
import VipiCore

/// Hosts 1:1 `"Call Me"`, Tab Split, and Wave 6B-2 collaborative Plan sheets
/// without pushing `FriendConversationView.swift` over the 700 LOC budget.
struct DirectCollabHostModifier: ViewModifier {
    let chat: ChatSession
    let peer: UUID
    let isTrusted: Bool
    @Bindable var collab: CollabPlansSheetRouter
    let collabContext: CollabConversationContext?
    var practiceLanguage: String = "en"
    var nativeLanguage: String = "en"
    let onToast: (String, Bool) -> Void
    let onRefresh: () -> Void

    private var effectiveTrusted: Bool {
        isTrusted && !chat.blockedPeers.contains(peer) && !chat.changedIdentities.contains(peer)
            && chat.isTrustedLive(peer)
    }

    func body(content: Content) -> some View {
        content
            .sheet(isPresented: $collab.showCallMeSheet) {
                if effectiveTrusted, let vault = chat.vault {
                    CallMeComposerSheet(
                        peerName: chat.name(peer),
                        urgentAllowed: CallMeStore.canSendUrgent(in: vault, peer: peer, now: chat.now)
                    ) { urgency, preset, topic in
                        let payload = CallMePayload.makeRequest(
                            urgency: urgency,
                            preset: preset,
                            topic: topic,
                            nowMs: chat.now
                        )
                        do {
                            _ = try chat.sendCallMe(peer: peer, payload: payload)
                            onRefresh()
                            Task { await chat.synchronize() }
                            onToast(
                                urgency == .casual
                                    ? String(localized: "Sent silent call back request")
                                    : String(localized: "Sent call back request"),
                                false
                            )
                        } catch {
                            onToast(ChatSession.explanation(error), false)
                        }
                    }
                }
            }
            .sheet(
                isPresented: $collab.showTabSplitSheet,
                onDismiss: { collab.receiptSplitSeed = nil }
            ) {
                if effectiveTrusted, let selfProfile = chat.profile {
                    TabSplitSheet(
                        chat: chat,
                        directPeer: peer,
                        participants: [
                            TabSplitParticipant(
                                id: selfProfile.id, displayName: selfProfile.display_name, isSelf: true),
                            TabSplitParticipant(id: peer, displayName: chat.name(peer), isSelf: false)
                        ],
                        initialReceipt: collab.receiptSplitSeed,
                        practiceLanguage: practiceLanguage,
                        nativeLanguage: nativeLanguage
                    ) { toast in
                        onRefresh()
                        onToast(toast, false)
                    }
                }
            }
            .modifier(CollabPlansSheetsModifier(router: collab, context: effectiveTrusted ? collabContext : nil))
    }
}

extension FriendConversationView {
    var directCollabContext: CollabConversationContext? {
        guard canOpenMediaDrawer, !blocked, let selfID = chat.profile?.id else { return nil }
        return CollabConversationContext(
            chat: chat,
            groups: chat.groups,
            group: nil,
            ref: .direct(peer),
            accountID: selfID,
            immersion: ui.immersion,
            nameForID: authorName,
            onRefresh: refresh,
            onToast: { showQoLToast($0) },
            onJumpToMessage: { msgID in
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    ui.footerMode = .chat
                }
                jumpToMessage(id: msgID, timestampMs: nil, source: .mediaDrawer, recordAnchor: true)
            }
        )
    }

    @ViewBuilder var directDecisionPinStrip: some View {
        if directCollabContext != nil {
            DecisionPinStrip(
                decisions: ui.activeDecisionsSnapshot,
                dismissedIDs: ui.collab.dismissedDecisionIDs,
                onOpen: { ui.collab.openDecision($0.decisionID) },
                onDismiss: { ui.collab.dismissDecisionBanner($0) }
            )
            .vipiBannerTransition()
        }
    }

    @ViewBuilder var directHeaderCallButton: some View {
        if (canOpenMediaDrawer || chat.isGuestAccount), !blocked, !chat.changedIdentities.contains(peer),
            ui.headerViewport == 0 || ui.headerViewport >= 360
        {
            Image(systemName: "phone.fill")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(VipiDesign.ink)
                .frame(width: 28, height: 32)
                .contentShape(Rectangle())
                .onTapGesture {
                    if chat.isGuestAccount {
                        ui.openGuestClaimSheet()
                    } else {
                        startDirectVoiceCall()
                    }
                }
                .onLongPressGesture(minimumDuration: 0.45) {
                    if chat.isGuestAccount {
                        ui.openGuestClaimSheet()
                    } else {
                        ui.collab.showCallMeSheet = true
                    }
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(String(localized: "Voice call \(chat.name(peer))"))
                .accessibilityHint(String(localized: "Double-tap to call, or use actions to ask for a call back"))
                .accessibilityAddTraits(.isButton)
                .accessibilityAction {
                    if chat.isGuestAccount {
                        ui.openGuestClaimSheet()
                    } else {
                        startDirectVoiceCall()
                    }
                }
                .accessibilityAction(named: String(localized: "Ask for a call back")) {
                    if chat.isGuestAccount {
                        ui.openGuestClaimSheet()
                    } else {
                        ui.collab.showCallMeSheet = true
                    }
                }
                .accessibilityIdentifier("conversation-voice-call")
        }
    }

    func startDirectVoiceCall() {
        if chat.isGuestAccount {
            ui.openGuestClaimSheet()
            return
        }
        guard chat.ready, !chat.closed, chat.profile != nil else {
            showQoLToast(String(localized: "Connect once to start a voice call."))
            return
        }
        let voiceCalls = chat.ensureVoiceCalls()
        ui.speech.stop()
        ui.autoplay.stop(speech: ui.speech)
        let priorErrorRevision = voiceCalls.lastErrorRevision
        Task { @MainActor in
            do {
                try await voiceCalls.startOutgoingCall(peer: peer)
            } catch {
                let isMicDenied = (error as? ServiceFailure)?.code == "microphone_permission_denied"
                if voiceCalls.lastErrorRevision == priorErrorRevision {
                    showQoLToast(ChatSession.explanation(error), openSettings: isMicDenied)
                }
            }
        }
    }

    @ViewBuilder var directCallMeStickyBanner: some View {
        if !blocked, !isMessageRequest, let activePing = ui.activeCallMeSnapshot {
            CallMeStickyBanner(
                record: activePing,
                peerName: chat.name(peer),
                onCallBack: { startDirectVoiceCall() },
                onSnooze30m: { snoozeActiveCallMe(activePing) },
                onCantToday: { ackActiveCallMe(activePing) },
                onCancel: { cancelActiveCallMe(activePing) }
            )
            .vipiBannerTransition()
        } else if !blocked, !isMessageRequest, chat.voiceCalls?.missedCallFollowUpPeer == peer {
            HStack(spacing: 10) {
                Image(systemName: "phone.arrow.up.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                Text("No answer — leave a “Call Me” card?")
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(VipiDesign.ink)
                Spacer(minLength: 4)
                Button("Leave card") {
                    chat.voiceCalls?.dismissMissedCallFollowUp()
                    ui.collab.showCallMeSheet = true
                }
                .font(.caption.weight(.semibold))
                .buttonStyle(.borderedProminent)
                .tint(VipiDesign.highlight)
                .foregroundStyle(VipiDesign.onHighlight)
                .accessibilityIdentifier("missed-call-leave-callme")
                Button {
                    chat.voiceCalls?.dismissMissedCallFollowUp()
                } label: {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Dismiss")
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .frame(maxWidth: VipiDesign.conversationWidth)
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(VipiDesign.highlight.opacity(0.28), lineWidth: 1)
            )
            .padding(.horizontal, 14)
            .padding(.vertical, 6)
            .vipiBannerTransition()
        }
    }

    func resolveActiveCallMe(_ record: CallMeActiveRecord) {
        let resolved = record.payload.makeFollowUp(action: .resolved)
        do {
            _ = try chat.sendCallMe(peer: peer, payload: resolved)
            refresh()
            Task { await chat.synchronize() }
            showQoLToast(String(localized: "Callback marked resolved"))
        } catch {
            showQoLToast(ChatSession.explanation(error))
        }
    }

    func snoozeActiveCallMe(_ record: CallMeActiveRecord) {
        guard let vault = chat.vault else { return }
        _ = try? CallMeStore.snooze(
            in: vault,
            peer: peer,
            pingID: record.payload.id,
            minutes: CallMePayload.defaultSnoozeMinutes,
            now: chat.now
        )
        chat.revision += 1
        let account = vault.account
        let targetPeer = peer
        let pingID = record.payload.id
        Task { @MainActor in
            do {
                let outcome = try await CallMeSnoozeScheduler.scheduleSnooze(
                    account: account,
                    peer: targetPeer,
                    pingID: pingID,
                    minutes: CallMePayload.defaultSnoozeMinutes
                )
                switch outcome {
                case .scheduled:
                    showQoLToast(String(localized: "Snoozed callback for 30 minutes"))
                case .permissionDenied:
                    showQoLToast(
                        String(localized: "Snoozed locally · Enable notifications for callback reminders."),
                        openSettings: true
                    )
                }
            } catch {
                showQoLToast(String(localized: "Snoozed callback for 30 minutes"))
            }
        }
    }

    func ackActiveCallMe(_ record: CallMeActiveRecord) {
        let ack = record.payload.makeFollowUp(action: .ack)
        do {
            _ = try chat.sendCallMe(peer: peer, payload: ack)
            refresh()
            Task { await chat.synchronize() }
            showQoLToast(String(localized: "Let \(chat.name(peer)) know you can’t call today"))
        } catch {
            showQoLToast(ChatSession.explanation(error))
        }
    }

    func cancelActiveCallMe(_ record: CallMeActiveRecord) {
        let cancel = record.payload.makeFollowUp(action: .cancel)
        do {
            _ = try chat.sendCallMe(peer: peer, payload: cancel)
            refresh()
            Task { await chat.synchronize() }
            showQoLToast(String(localized: "Call back request cancelled"))
        } catch {
            showQoLToast(ChatSession.explanation(error))
        }
    }

    func sendDirectTabSplitMarkSent(splitID: String, railKind: String?, groupID: String?) {
        guard let selfID = chat.profile?.id, let vault = chat.vault else { return }
        let groupUUID = groupID.flatMap(UUID.init)
        let lastHlc = VipiCollabStore.loadTabSplit(
            vault, primaryRef: .direct(peer), groupID: groupUUID, splitID: splitID
        )?.hlc
        let patch = TabSplitCollabCodec.makeDebtorMarkSentPatch(
            splitID: splitID,
            groupID: groupID,
            debtorID: selfID,
            railKind: railKind,
            lastHlc: lastHlc,
            nowMs: chat.now
        )
        do {
            _ = try chat.send("Marked payment sent", peer: peer, silent: true, collabObj: patch)
            if let groupUUID, let groupsSession = chat.groups, let group = groupsSession.snapshot(groupUUID),
                groupsSession.isActive(groupUUID)
            {
                Task {
                    _ = await groupsSession.send(group, text: "Marked payment sent", collabObj: patch, silent: true)
                }
            }
            refresh()
            Task { await chat.synchronize() }
            showQoLToast(String(localized: "Marked as sent"))
        } catch {
            showQoLToast(ChatSession.explanation(error))
        }
    }

    func sendDirectTabSplitConfirmPaid(splitID: String, debtorID: String, groupID: String?) {
        guard let selfID = chat.profile?.id, let vault = chat.vault else { return }
        let groupUUID = groupID.flatMap(UUID.init)
        let lastHlc = VipiCollabStore.loadTabSplit(
            vault, primaryRef: .direct(peer), groupID: groupUUID, splitID: splitID
        )?.hlc
        let patch = TabSplitCollabCodec.makeCreditorConfirmPaidPatch(
            splitID: splitID,
            groupID: groupID,
            creditorID: selfID,
            debtorID: debtorID,
            lastHlc: lastHlc,
            nowMs: chat.now
        )
        do {
            _ = try chat.send("Confirmed payment received", peer: peer, silent: true, collabObj: patch)
            if let groupUUID, let groupsSession = chat.groups, let group = groupsSession.snapshot(groupUUID),
                groupsSession.isActive(groupUUID)
            {
                Task {
                    _ = await groupsSession.send(
                        group, text: "Confirmed payment received", collabObj: patch, silent: true)
                }
            }
            refresh()
            Task { await chat.synchronize() }
            showQoLToast(String(localized: "Payment confirmed"))
        } catch {
            showQoLToast(ChatSession.explanation(error))
        }
    }

    @ViewBuilder func directCollabAttachmentCards(_ item: ChatItem) -> some View {
        if !isMessageRequest, chat.isTrustedLive(peer), !blocked {
            if let paymentReq = item.paymentRequest, let selfID = chat.profile?.id,
                PeerPaymentProfileStore.isAuthorizedPaymentRequest(
                    paymentReq, outgoing: item.outgoing, peer: peer, accountID: selfID)
            {
                PaymentRequestDMCard(
                    request: paymentReq,
                    outgoing: item.outgoing,
                    peer: peer,
                    peerName: chat.name(peer),
                    accountID: selfID,
                    vault: chat.vault,
                    identityChangeLocked: chat.isPaymentLockedForIdentityChange(peer: peer),
                    revision: chat.revision,
                    onVerifyIdentity: { ui.showSecurityNumber = true },
                    onMarkSent: { railKind in
                        sendDirectTabSplitMarkSent(
                            splitID: paymentReq.splitID,
                            railKind: railKind,
                            groupID: paymentReq.groupID
                        )
                    },
                    onConfirmPaid: {
                        sendDirectTabSplitConfirmPaid(
                            splitID: paymentReq.splitID,
                            debtorID: peer.uuidString.lowercased(),
                            groupID: paymentReq.groupID
                        )
                    }
                )
            } else if let collabObj = item.collabObj, collabObj.kind == .tabSplit, let selfID = chat.profile?.id {
                TabSplitSummaryCard(
                    vault: chat.vault,
                    ref: .direct(peer),
                    initialPayload: collabObj,
                    accountID: selfID,
                    outgoing: item.outgoing,
                    revision: chat.revision,
                    nameForID: authorName,
                    onCreditorConfirmPaid: { splitID, debtorID, groupID in
                        sendDirectTabSplitConfirmPaid(splitID: splitID, debtorID: debtorID, groupID: groupID)
                    },
                    onDebtorMarkSent: { splitID, railKind, groupID in
                        sendDirectTabSplitMarkSent(splitID: splitID, railKind: railKind, groupID: groupID)
                    }
                )
            } else if let collabObj = item.collabObj, let selfID = chat.profile?.id {
                CollabPlanTimelineCard(
                    vault: chat.vault,
                    ref: .direct(peer),
                    initialPayload: collabObj,
                    accountID: selfID,
                    revision: chat.revision,
                    nowMs: chat.now,
                    onOpenTrip: { ui.collab.openTrip($0) },
                    onOpenChecklist: { ui.collab.openChecklist($0) },
                    onOpenAvailability: { ui.collab.openAvailability($0) },
                    onOpenDecision: { ui.collab.openDecision($0) }
                )
            } else if let callMe = item.callMe, callMe.action == .request {
                let active = ui.activeCallMeSnapshot?.payload.id == callMe.id
                CallMeTimelinePill(payload: callMe, outgoing: item.outgoing, isActive: active)
            }
        }
    }
}
