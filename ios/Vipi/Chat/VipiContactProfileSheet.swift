import SwiftUI
import VipiCore

extension FriendConversationView {
    @ViewBuilder
    func contactProfileSheetContent() -> some View {
        let contactRecord = chat.contacts[peer]
        let peerName = chat.name(peer)
        let peerContext =
            (!blocked && !isMessageRequest) ? chat.peerLearningContext(direct: peer) : nil
        let localTimeSnapshot =
            (!blocked && !isMessageRequest) ? chat.peerLocalTime(direct: peer) : nil
        let localMinute: Int = {
            if let snapshot = localTimeSnapshot {
                return snapshot.peerHour24 * 60 + snapshot.peerMinute
            }
            let comps = Calendar.current.dateComponents([.hour, .minute], from: Date())
            return (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
        }()
        let globalSharing = chat.isGlobalLearningSharingEnabled()
        let chatSharing = chat.isChatLearningSharingEnabled(for: conversationRef)
        let profileData = VipiLivingProfileData(
            id: peer,
            displayName: peerName,
            username: contactRecord?.username,
            isGuest: contactRecord?.isGuestPeer == true,
            localMinuteOfDay: localMinute,
            localTimeLabel: localTimeSnapshot?.formattedClock,
            languagesSummary: peerContext?.practice.map { VipiLanguage.named($0).localizedName }
        )

        NavigationStack {
            VipiProfileShellView(
                mode: .contact(
                    profile: profileData,
                    actions: VipiProfileContactActions(
                        isBlocked: blocked,
                        isMessageRequest: isMessageRequest,
                        youKnown: state.knownLanguage,
                        youPractice: languageSelection.target,
                        peerContext: peerContext,
                        globalSharingEnabled: globalSharing,
                        chatSharingEnabled: chatSharing,
                        onCall: (!blocked && !isMessageRequest)
                            ? {
                                ui.showContactProfile = false
                                startDirectVoiceCall()
                            }
                            : nil,
                        onAskCallBack: (!blocked && !isMessageRequest)
                            ? {
                                ui.showContactProfile = false
                                ui.collab.showCallMeSheet = true
                            }
                            : nil,
                        onSearch: (!blocked && !isMessageRequest)
                            ? {
                                ui.showContactProfile = false
                                ui.showSearch = true
                            }
                            : nil,
                        onCustomSound: (!blocked && !isMessageRequest)
                            ? {
                                ui.showContactProfile = false
                                ui.showCustomSoundSheet = true
                            }
                            : nil,
                        onOpenMediaDrawer: (!blocked && !isMessageRequest && canOpenMediaDrawer)
                            ? {
                                ui.showContactProfile = false
                                ui.showMediaDrawer = true
                            }
                            : nil,
                        onOpenLanguageBridge: (!blocked && !isMessageRequest && canOpenMediaDrawer)
                            ? {
                                ui.showContactProfile = false
                                ui.showLanguageBridge = true
                            }
                            : nil,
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
                )
            ) {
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
}
