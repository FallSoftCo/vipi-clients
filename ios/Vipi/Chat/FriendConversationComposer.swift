import AVFoundation
import SwiftUI
import VipiCore

extension FriendConversationView {
    var messageTooLong: Bool { text.utf8.count > 32768 }
    var editableDraft: Binding<String> {
        Binding(
            get: { text },
            set: { value in
                guard loaded else { return }
                guard value.utf8.count <= ConversationHistory.maximumDraftBytes else {
                    rejectedDraftEdit = true
                    return
                }
                guard value != text else { return }
                rejectedDraftEdit = false
                text = value
                chat.composerActivity(
                    peer,
                    active: composing && scenePhase == .active
                        && !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            })
    }
    var hasDraftText: Bool {
        !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
    var showsSendButton: Bool {
        hasDraftText && !voice.active && !voice.reviewing
    }
    var canSend: Bool {
        loaded && hasDraftText && text.utf8.count <= 32768
    }
    func send(silent: Bool = false) {
        let draft = text
        let debouncer = ensureDraftDebouncer()
        debouncer.cancelAndClear()
        do {
            cancelPageRestoration()
            let prepared = composerLens.consumePreparedPreview(for: draft)
            try chat.send(draft, peer: peer, features: actionDraft.composed(draft), silent: silent) { messageID in
                if let prepared {
                    immersion.seedOutgoingTranslation(prepared, messageID: messageID.uuidString)
                }
            }
            composerLens.didSend()
            withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                text = ""
                actionDraft.reset()
                sendQuietlyArmed = false
                jumpBack.dismiss()
            }
            if text.isEmpty {
                debouncer.persistCleared()
            }
            error = nil
            chat.composerActivity(peer, active: false)
            viewportRestore?.cancel()
            viewportRestore = nil
            textSizeRestore?.cancel()
            textSizeRestore = nil
            textSizeAnchorID = nil
            followingLatest = true
            unseenIncoming.removeAll()
            jumpRevision += 1
            refresh()
            offerReplyNotificationsAfterSend()
            Task { await chat.synchronize() }
        } catch {
            if !draft.isEmpty { debouncer.schedule(draft) }
            self.error = ChatSession.explanation(error)
        }
    }
    @ViewBuilder private func composerErrorBanner(_ error: String) -> some View {
        HStack(alignment: .center, spacing: 10) {
            Text(error)
                .font(.subheadline)
                .foregroundStyle(VipiDesign.destructiveText)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityIdentifier("composer-send-error")
            if !loaded {
                Button("Try again") {
                    Task { await retryDirectRefreshAfterError() }
                }
                .font(.subheadline.weight(.semibold))
                .frame(minHeight: 44)
                .accessibilityIdentifier("composer-retry-load")
            }
        }
        .padding(.horizontal, 14)
    }

    @ViewBuilder var recordingHint: some View {
        Text("Hold to record. Release to send.").font(.footnote).foregroundStyle(VipiDesign.secondary)
        Button("Record hands-free") {
            composing = false
            speech.stop()
            voice.begin(lock: true)
        }.font(.footnote.weight(.semibold)).frame(minHeight: 44).accessibilityIdentifier("voice-hands-free")
    }
    private var isCompactScreenHeight: Bool {
        ComposerLayoutPolicy.isCompactHeight(ComposerLayoutPolicy.currentWindowHeight())
    }
    private var shouldShowComposerNotificationPrompt: Bool {
        !blocked && !isMessageRequest && notificationPrompt != nil && !PushNotifications.shared.canShowAlerts
            && !(composing && (typeSize.isAccessibilitySize || isCompactScreenHeight))
    }
    private var hasComposerNotices: Bool {
        (!blocked && chat.changedIdentities.contains(peer))
            || (!blocked && !(error ?? "").isEmpty)
            || shouldShowComposerNotificationPrompt
            || rejectedDraftEdit || messageTooLong
            || autoplay.voiceNotice != nil
    }
    @ViewBuilder private var composerNoticeStack: some View {
        if hasComposerNotices {
            ScrollView(.vertical, showsIndicators: true) {
                VStack(spacing: 9) {
                    if !blocked && chat.changedIdentities.contains(peer) {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Review this friend’s changed encryption keys before sending another message.")
                                .font(.subheadline)
                                .foregroundStyle(VipiDesign.ink)
                                .fixedSize(horizontal: false, vertical: true)
                            Button {
                                showSecurityNumber = true
                            } label: {
                                Label("Review changed keys", systemImage: "lock.trianglebadge.exclamationmark")
                                    .frame(minHeight: 44)
                            }
                            .buttonStyle(.borderedProminent)
                            .foregroundStyle(VipiDesign.onHighlight)
                            .accessibilityIdentifier("composer-peer-identity-review")
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(12)
                        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
                        )
                        .padding(.horizontal, 14)
                    } else if !blocked, let error, !error.isEmpty {
                        composerErrorBanner(error)
                    }
                    // A large optional card must not consume the transcript while
                    // an accessibility-size or compact 375x667 keyboard is open.
                    if shouldShowComposerNotificationPrompt, let prompt = notificationPrompt {
                        ReplyNotificationInvitation(
                            previews: chat.previewsOutsideApp,
                            denied: PushNotifications.shared.authorization == .denied,
                            busy: PushNotifications.shared.busy, prompt: prompt,
                            notify: enableReplyNotifications, dismiss: dismissReplyNotifications)
                    }
                    if rejectedDraftEdit || messageTooLong {
                        Text(
                            LocalizedStringKey(
                                rejectedDraftEdit
                                    ? "That text is too long. Your previous draft is still here."
                                    : "This message is too long. Send a shorter message.")
                        )
                        .font(.subheadline).foregroundStyle(VipiDesign.destructiveText)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, 14).accessibilityIdentifier("message-length-notice")
                    }
                    if let notice = autoplay.voiceNotice {
                        HStack(alignment: .top) {
                            Text(notice).font(.subheadline).foregroundStyle(VipiDesign.secondary).fixedSize(
                                horizontal: false, vertical: true)
                            Button("Retry voices") { prepareVoices() }.frame(minHeight: 44)
                        }.padding(.horizontal, 14).accessibilityIdentifier("chat-voice-recovery")
                    }
                }
            }
            .scrollBounceBehavior(.basedOnSize)
            .frame(
                maxHeight: ComposerLayoutPolicy.maxNoticeStackHeight(
                    containerHeight: ComposerLayoutPolicy.currentWindowHeight())
            )
            .fixedSize(horizontal: false, vertical: true)
        }
    }

    var composer: some View {
        VStack(spacing: 9) {
            if !blocked && !isMessageRequest && !voice.active, actionDraft.hasContext(for: text) {
                MessageComposerContext(
                    draft: actionDraft, text: text, name: authorName, vault: chat.feedbackVault,
                    conversation: ConversationRef.direct(peer).storageKey,
                    vaultWork: chat.vaultWork
                )
                .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            }
            composerNoticeStack
            if blocked {
                HStack {
                    Text("You blocked this person.").font(.subheadline)
                    Button("Unblock") { confirmBlock = true }.disabled(blockBusy)
                }.padding(16).accessibilityIdentifier("conversation-blocked")
            } else if isMessageRequest {
                MessageRequestDecisionBar(
                    name: chat.name(peer),
                    busy: blockBusy,
                    onAccept: acceptMessageRequest,
                    onDelete: { confirmDeleteRequest = true },
                    onBlock: { confirmBlockRequest = true })
            } else {
                if voice.showHandsFree {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 10) { recordingHint }
                        VStack(alignment: .leading, spacing: 2) { recordingHint }
                    }.padding(.horizontal, 14)
                }
                if let notice = voice.notice {
                    voiceNoticeRow(notice)
                }
                if let cameraNotice {
                    HStack {
                        Text(cameraNotice.message).font(.footnote).foregroundStyle(VipiDesign.secondary)
                            .fixedSize(horizontal: false, vertical: true)
                        if cameraNotice.showSettings {
                            Link("Open Settings", destination: URL(string: UIApplication.openSettingsURLString)!)
                                .font(.footnote.weight(.semibold))
                        }
                    }
                    .padding(.horizontal, 14)
                    .accessibilityIdentifier("camera-permission-notice")
                }
                if !voice.active, let peerTZ = peerTimeZoneIDForWhisper {
                    QuietHoursComposerWhisper(
                        peerName: chat.name(peer),
                        peerTimeZoneID: peerTZ,
                        canSendNow: canSend,
                        quietArmed: sendQuietlyArmed,
                        onAction: handleQuietHoursWhisperTap
                    )
                }
                directFooterModeBar
                HStack(alignment: .bottom, spacing: 6) {
                    if voice.active {
                        InlineVoiceStatus(voice: voice)
                            .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.96)))
                    } else {
                        AttachmentComposeButton(
                            chat: chat, peer: peer, immersion: immersion, speech: speech,
                            onOpen: {
                                cameraNotice = nil
                                composing = false
                                composerLens.pause()
                                speech.stop()
                            },
                            onCommitted: {
                                cameraNotice = nil
                                followingLatest = true
                                refresh()
                                offerReplyNotificationsAfterSend()
                                Task { await chat.synchronize() }
                            },
                            onPlanTrip: { collab.showNewTripSheet = true },
                            onSharedList: { collab.showNewChecklistSheet = true },
                            onFindTime: { collab.showNewAvailabilitySheet = true },
                            onSplitTab: {
                                collab.receiptSplitSeed = nil
                                collab.showTabSplitSheet = true
                            },
                            onCameraDenied: { message, showSettings in
                                cameraNotice = (message, showSettings)
                            })
                        LiveComposerLensInput(
                            text: editableDraft,
                            placeholder: state.immersionMode == .fullMessages
                                ? AmbientChromeLocale.composerPlaceholder(
                                    for: languageSelection.target,
                                    fallback: String(localized: "Message")
                                )
                                : String(localized: "Message"),
                            focus: $composing,
                            maximumBytes: ConversationHistory.maximumDraftBytes,
                            rejected: { rejectedDraftEdit = true },
                            controller: composerLens,
                            immersion: immersion,
                            speech: speech,
                            speechScopeID: peer.uuidString.lowercased(),
                            enabled: loaded,
                            accessibilityIdentifier: "message-input"
                        )
                    }
                    ComposerTrailingAction(
                        showsSend: showsSendButton,
                        canSend: canSend,
                        voice: voice,
                        micEnabled: loaded && chat.canViewPhoto(peer: peer),
                        prepareMic: {
                            composing = false
                            composerLens.pause()
                            speech.stop()
                        },
                        onSend: { send(silent: false) },
                        onSendQuietly: { send(silent: true) },
                        quietArmed: sendQuietlyArmed
                    )
                }
                .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: voice.active)
                .padding(.horizontal, 14).padding(.bottom, 10)
            }
        }
        .padding(.top, 9)
        .frame(maxWidth: VipiDesign.conversationWidth)
        .frame(maxWidth: .infinity)
        .background(VipiDesign.canvas)
        .modifier(
            MessageComposerDraftObserver(
                draft: actionDraft, text: text, vault: chat.feedbackVault,
                conversation: ConversationRef.direct(peer).storageKey,
                vaultWork: chat.vaultWork)
        )
        .onAppear {
            voice.bind(chat, peer: peer) {
                followingLatest = true
                refresh()
                offerReplyNotificationsAfterSend()
                Task { await chat.synchronize() }
            }
        }
        .onChange(of: chat.canViewPhoto(peer: peer)) { _, allowed in
            if !allowed { voice.interruption() }
        }
        .onChange(of: voice.recorder.phase) { _, _ in voice.recorderChanged() }
        .onDisappear {
            composerLens.teardown()
            voice.interruption(leaving: true)
        }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { note in
            if (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt)
                == AVAudioSession.InterruptionType.began.rawValue
            {
                voice.interruption()
            }
        }
        .onChange(of: scenePhase) { _, value in handleComposerScenePhase(value) }
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: { value in
            composerFrame = value
            reportVisibleMessages()
            LiveImmersionQualification.recordComposerGeometry(value)
        }
    }

    private func handleComposerScenePhase(_ value: ScenePhase) {
        if value == .background { voice.interruption() }
        if value == .active {
            voice.clearDeniedNoticeIfAuthorized()
            if cameraNotice != nil, AVCaptureDevice.authorizationStatus(for: .video) == .authorized {
                cameraNotice = nil
            }
        }
    }

    private func voiceNoticeRow(_ notice: String) -> some View {
        HStack {
            Text(notice)
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
            if voice.denied {
                Link("Open Settings", destination: URL(string: UIApplication.openSettingsURLString)!)
            }
        }
        .padding(.horizontal, 14)
    }
}
