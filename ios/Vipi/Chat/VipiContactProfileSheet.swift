import SwiftUI
import VipiCore

extension FriendConversationView {
    func contactProfileSheetContent() -> some View {
        let peerName = chat.name(peer)
        let (profileData, actions) = makeContactProfilePayload(peerName: peerName)
        return NavigationStack {
            VipiProfileShellView(mode: .contact(profile: profileData, actions: actions)) {
                ContactAvatar(peer: peer, name: peerName, size: 68, jpeg: chat.cachedAvatar(peer))
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { ui.showContactProfile = false }
                }
            }
            .task(id: peer) {
                await chat.refreshPeerProfile(peer, force: true)
            }
        }
        .presentationDetents([.large])
    }

    private func makeContactProfilePayload(
        peerName: String
    ) -> (VipiLivingProfileData, VipiProfileContactActions) {
        let contactRecord = chat.contacts[peer]
        let canInteract = !blocked && !isMessageRequest
        let peerContext = canInteract ? chat.peerLearningContext(direct: peer) : nil
        let localTimeSnapshot = canInteract ? chat.peerLocalTime(direct: peer) : nil
        let localMinute: Int
        if let snapshot = localTimeSnapshot {
            localMinute = snapshot.peerHour24 * 60 + snapshot.peerMinute
        } else {
            let comps = Calendar.current.dateComponents([.hour, .minute], from: Date())
            localMinute = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
        }
        let profileData = VipiLivingProfileData(
            id: peer,
            displayName: peerName,
            username: contactRecord?.username,
            isGuest: contactRecord?.isGuestPeer == true,
            localMinuteOfDay: localMinute,
            localTimeLabel: localTimeSnapshot?.formattedClock,
            languagesSummary: peerContext?.practice.map { VipiLanguage.named($0).localizedName }
        )
        let actions = makeContactProfileActions(
            canInteract: canInteract,
            peerContext: peerContext
        )
        return (profileData, actions)
    }

    private func makeContactProfileActions(
        canInteract: Bool,
        peerContext: PeerLearningContext?
    ) -> VipiProfileContactActions {
        let globalSharing = chat.isGlobalLearningSharingEnabled()
        let chatSharing = chat.isChatLearningSharingEnabled(for: conversationRef)
        let canDrawer = canInteract && canOpenMediaDrawer
        return VipiProfileContactActions(
            isBlocked: blocked,
            isMessageRequest: isMessageRequest,
            youKnown: state.knownLanguage,
            youPractice: languageSelection.target,
            peerContext: peerContext,
            globalSharingEnabled: globalSharing,
            chatSharingEnabled: chatSharing,
            onCall: canInteract
                ? {
                    ui.showContactProfile = false
                    startDirectVoiceCall()
                } : nil,
            onAskCallBack: canInteract
                ? {
                    ui.showContactProfile = false
                    ui.collab.showCallMeSheet = true
                } : nil,
            onSearch: canInteract
                ? {
                    ui.showContactProfile = false
                    ui.showSearch = true
                } : nil,
            onCustomSound: canInteract
                ? {
                    ui.showContactProfile = false
                    ui.showCustomSoundSheet = true
                } : nil,
            onOpenMediaDrawer: canDrawer
                ? {
                    ui.showContactProfile = false
                    ui.showMediaDrawer = true
                } : nil,
            onOpenLanguageBridge: canDrawer
                ? {
                    ui.showContactProfile = false
                    ui.showLanguageBridge = true
                } : nil,
            onMatchLanguage: { matchCode in
                languageSelection.select(matchCode)
                ui.showContactProfile = false
            },
            onToggleChatSharing: { enabled in
                chat.setChatLearningSharing(enabled, for: conversationRef)
            },
            onVerifyEncryption: {
                ui.showContactProfile = false
                ui.showSecurityNumber = true
            },
            onReport: {
                ui.showContactProfile = false
                ui.choosingReport = true
            },
            onToggleBlock: {
                ui.showContactProfile = false
                if isMessageRequest {
                    ui.confirmBlockRequest = true
                } else {
                    ui.confirmBlock = true
                }
            },
            onDeleteChat: {
                ui.showContactProfile = false
                if isMessageRequest {
                    ui.confirmDeleteRequest = true
                } else {
                    ui.confirmDeleteChat = true
                }
            }
        )
    }
}
