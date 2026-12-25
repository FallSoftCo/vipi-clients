import AVFoundation
import SwiftUI
import VipiCore

extension FriendConversationView {
    var messageTooLong: Bool { ui.text.utf8.count > 32768 }
    var editableDraft: Binding<String> {
        Binding(
            get: { ui.text },
            set: { value in
                guard ui.loaded else { return }
                guard value.utf8.count <= ConversationHistory.maximumDraftBytes else {
                    ui.rejectedDraftEdit = true
                    return
                }
                guard value != ui.text else { return }
                ui.rejectedDraftEdit = false
                ui.text = value
                chat.composerActivity(
                    peer,
                    active: ui.composing && scenePhase == .active
                        && !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            })
    }
    var hasDraftText: Bool {
        !ui.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
    var showsSendButton: Bool {
        hasDraftText && !ui.voice.active && !ui.voice.reviewing
    }
    var canSend: Bool {
        ui.loaded && hasDraftText && ui.text.utf8.count <= 32768
    }
    func send(silent: Bool = false, etiquette: EtiquettePayload? = nil) {
        let draft = ui.text
        let debouncer = ensureDraftDebouncer()
        debouncer.cancelAndClear()
        let effectiveEtiquette = etiquette ?? (silent ? EtiquettePayload(mode: .silent) : nil)
        let effectiveSilent = silent || effectiveEtiquette?.mode == .silent
        do {
            cancelPageRestoration()
            let prepared = ui.composerLens.consumePreparedPreview(for: draft)
            try chat.send(
                draft, peer: peer, features: ui.actionDraft.composed(draft),
                silent: effectiveSilent, etiquette: effectiveEtiquette
            ) { messageID in
                if let prepared {
                    ui.immersion.seedOutgoingTranslation(prepared, messageID: messageID.uuidString)
                }
            }
            ui.composerLens.didSend()
            withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                ui.text = ""
                ui.actionDraft.reset()
                ui.sendQuietlyArmed = false
                ui.jumpBack.dismiss()
            }
            if ui.text.isEmpty {
                debouncer.persistCleared()
            }
            ui.error = nil
            chat.composerActivity(peer, active: false)
            ui.viewportRestore?.cancel()
            ui.viewportRestore = nil
            ui.textSizeRestore?.cancel()
            ui.textSizeRestore = nil
            ui.textSizeAnchorID = nil
            ui.followingLatest = true
            ui.unseenIncoming.removeAll()
            ui.jumpRevision += 1
            refresh()
            offerReplyNotificationsAfterSend()
            Task { await chat.synchronize() }
        } catch {
            if !draft.isEmpty { debouncer.schedule(draft) }
            ui.error = ChatSession.explanation(error)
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
            if !ui.loaded {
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
            ui.composing = false
            ui.speech.stop()
            ui.voice.begin(lock: true)
        }.font(.footnote.weight(.semibold)).frame(minHeight: 44).accessibilityIdentifier("voice-hands-free")
    }
    private var isCompactScreenHeight: Bool {
        ComposerLayoutPolicy.isCompactHeight(ComposerLayoutPolicy.currentWindowHeight())
    }
    private var shouldShowComposerNotificationPrompt: Bool {
        Self.shouldShowComposerNotificationPrompt(
            blocked: blocked,
            isMessageRequest: isMessageRequest,
            isGuestAccount: chat.isGuestAccount,
            hasPrompt: ui.notificationPrompt != nil,
            canShowAlerts: PushNotifications.shared.canShowAlerts,
            suppressForCompactKeyboard: ui.composing && (typeSize.isAccessibilitySize || isCompactScreenHeight)
        )
    }
    private var hasComposerNotices: Bool {
        (!blocked && chat.changedIdentities.contains(peer))
            || (!blocked && !(ui.error ?? "").isEmpty)
            || shouldShowComposerNotificationPrompt
            || ui.rejectedDraftEdit || messageTooLong
            || ui.autoplay.voiceNotice != nil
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
                                ui.showSecurityNumber = true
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
                    } else if !blocked, let error = ui.error, !error.isEmpty {
                        composerErrorBanner(error)
                    }
                    // A large optional card must not consume the transcript while
                    // an accessibility-size or compact 375x667 keyboard is open.
                    if shouldShowComposerNotificationPrompt, let prompt = ui.notificationPrompt {
                        ReplyNotificationInvitation(
                            previews: chat.previewsOutsideApp,
                            denied: PushNotifications.shared.authorization == .denied,
                            busy: PushNotifications.shared.busy, prompt: prompt,
                            notify: enableReplyNotifications, dismiss: dismissReplyNotifications)
                    }
                    if ui.rejectedDraftEdit || messageTooLong {
                        Text(
                            LocalizedStringKey(
                                ui.rejectedDraftEdit
                                    ? "That text is too long. Your previous draft is still here."
                                    : "This message is too long. Send a shorter message.")
                        )
                        .font(.subheadline).foregroundStyle(VipiDesign.destructiveText)
                        .fixedSize(horizontal: false, vertical: true)
                        .padding(.horizontal, 14).accessibilityIdentifier("message-length-notice")
                    }
                    if let notice = ui.autoplay.voiceNotice {
                        HStack(alignment: .top) {
                            Text(notice).font(.subheadline).foregroundStyle(VipiDesign.secondary).fixedSize(
                                horizontal: false, vertical: true)
                            Button("Retry voices") { retryVoices() }.frame(minHeight: 44)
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

    private var guestCapCardActive: Bool {
        shouldShowGuestCapCard(
            isGuest: chat.isGuestAccount,
            serverCount: chat.guestOutboundCount,
            localNonFailedOutgoingCount: ui.messages.filter {
                $0.outgoing && !["failed", "expired", "cancelled"].contains($0.state)
            }.count,
            cap: chat.guestOutboundCap,
            serverCapReached: chat.guestCapReached
        )
    }

    var composer: some View {
        VStack(spacing: 9) {
            if shouldShowGuestMeterBanner(isGuest: chat.isGuestAccount, guestCapCardActive: guestCapCardActive) {
                GuestOutboundMeterBanner(
                    outboundCount: effectiveGuestOutboundCount(
                        serverCount: chat.guestOutboundCount,
                        localNonFailedOutgoingCount: ui.messages.filter {
                            $0.outgoing && !["failed", "expired", "cancelled"].contains($0.state)
                        }.count,
                        cap: chat.guestOutboundCap
                    ),
                    outboundCap: chat.guestOutboundCap,
                    onSaveAccount: { ui.openGuestClaimSheet() }
                )
            }
            if !blocked && !isMessageRequest && !ui.voice.active, ui.actionDraft.hasContext(for: ui.text) {
                MessageComposerContext(
                    draft: ui.actionDraft, text: ui.text, name: authorName, vault: chat.feedbackVault,
                    conversation: ConversationRef.direct(peer).storageKey,
                    vaultWork: chat.vaultWork
                )
                .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            }
            composerNoticeStack
            if blocked {
                HStack {
                    Text("You blocked this person.").font(.subheadline)
                    Button("Unblock") { ui.confirmBlock = true }.disabled(ui.blockBusy)
                }.padding(16).accessibilityIdentifier("conversation-blocked")
            } else if isMessageRequest {
                MessageRequestDecisionBar(
                    name: chat.name(peer),
                    busy: ui.blockBusy,
                    onAccept: acceptMessageRequest,
                    onDelete: { ui.confirmDeleteRequest = true },
                    onBlock: { ui.confirmBlockRequest = true })
            } else if guestCapCardActive {
                GuestCapComposerCard(outboundCap: chat.guestOutboundCap) {
                    ui.openGuestClaimSheet()
                }
            } else {
                if ui.voice.showHandsFree {
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 10) { recordingHint }
                        VStack(alignment: .leading, spacing: 2) { recordingHint }
                    }.padding(.horizontal, 14)
                }
                if let notice = ui.voice.notice {
                    voiceNoticeRow(notice)
                }
                if let cameraNotice = ui.cameraNotice {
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
                if !ui.voice.active {
                    etiquetteComposerWhisperRow
                }
                directFooterModeBar
                HStack(alignment: .bottom, spacing: 6) {
                    if ui.voice.active {
                        InlineVoiceStatus(voice: ui.voice)
                            .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.96)))
                    } else {
                        if chat.isGuestAccount {
                            Button {
                                ui.composing = false
                                ui.openGuestClaimSheet()
                            } label: {
                                Image(systemName: "camera").font(.title2).frame(minWidth: 46, minHeight: 46)
                            }
                            .accessibilityLabel("Camera and photo library")
                            .accessibilityIdentifier("chat-attach")
                        } else {
                            AttachmentComposeButton(
                                chat: chat, peer: peer, immersion: ui.immersion, speech: ui.speech,
                                onOpen: {
                                    ui.cameraNotice = nil
                                    ui.composing = false
                                    ui.composerLens.pause()
                                    ui.speech.stop()
                                },
                                onCommitted: {
                                    ui.cameraNotice = nil
                                    ui.followingLatest = true
                                    refresh()
                                    offerReplyNotificationsAfterSend()
                                    Task { await chat.synchronize() }
                                },
                                onPlanTrip: { ui.collab.showNewTripSheet = true },
                                onSharedList: { ui.collab.showNewChecklistSheet = true },
                                onFindTime: { ui.collab.showNewAvailabilitySheet = true },
                                onSplitTab: {
                                    ui.collab.receiptSplitSeed = nil
                                    ui.collab.showTabSplitSheet = true
                                },
                                onCameraDenied: { message, showSettings in
                                    ui.cameraNotice = (message, showSettings)
                                })
                        }
                        LiveComposerLensInput(
                            text: editableDraft,
                            placeholder: state.immersionMode == .fullMessages
                                ? AmbientChromeLocale.composerPlaceholder(
                                    for: languageSelection.target,
                                    fallback: String(localized: "Message")
                                )
                                : String(localized: "Message"),
                            focus: Bindable(ui).composing,
                            maximumBytes: ConversationHistory.maximumDraftBytes,
                            rejected: { ui.rejectedDraftEdit = true },
                            controller: ui.composerLens,
                            immersion: ui.immersion,
                            speech: ui.speech,
                            speechScopeID: peer.uuidString.lowercased(),
                            enabled: ui.loaded,
                            accessibilityIdentifier: "message-input"
                        )
                    }
                    if chat.isGuestAccount && !showsSendButton {
                        Button {
                            ui.composing = false
                            ui.openGuestClaimSheet()
                        } label: {
                            Image(systemName: "mic.fill")
                                .font(.body.weight(.semibold))
                                .foregroundStyle(VipiDesign.onHighlight)
                                .frame(width: 46, height: 46)
                                .background(VipiDesign.highlight, in: Circle())
                        }
                        .accessibilityLabel("Record voice message")
                        .accessibilityIdentifier("guest-voice-note-upgrade")
                    } else {
                        ComposerTrailingAction(
                            showsSend: showsSendButton,
                            canSend: canSend,
                            voice: ui.voice,
                            micEnabled: ui.loaded && chat.canViewPhoto(peer: peer),
                            prepareMic: {
                                ui.composing = false
                                ui.composerLens.pause()
                                ui.speech.stop()
                            },
                            onSend: { send(silent: false) },
                            onSendQuietly: { send(silent: true) },
                            onOpenEtiquetteSheet: chat.isGuestAccount
                                ? nil
                                : {
                                    ui.composing = false
                                    ui.showEtiquetteSheet = true
                                },
                            quietArmed: ui.sendQuietlyArmed,
                            etiquetteSheetPresented: ui.showEtiquetteSheet
                        )
                    }
                }
                .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: ui.voice.active)
                .padding(.horizontal, 14).padding(.bottom, 10)
            }
        }
        .padding(.top, 9)
        .frame(maxWidth: VipiDesign.conversationWidth)
        .frame(maxWidth: .infinity)
        .background(VipiDesign.canvas)
        .modifier(
            MessageComposerDraftObserver(
                draft: ui.actionDraft, text: ui.text, vault: chat.feedbackVault,
                conversation: ConversationRef.direct(peer).storageKey,
                vaultWork: chat.vaultWork)
        )
        .onAppear {
            ui.voice.bind(chat, peer: peer) {
                ui.followingLatest = true
                refresh()
                offerReplyNotificationsAfterSend()
                Task { await chat.synchronize() }
            }
        }
        .onChange(of: chat.canViewPhoto(peer: peer)) { _, allowed in
            if !allowed { ui.voice.interruption() }
        }
        .onChange(of: ui.voice.recorder.phase) { _, _ in ui.voice.recorderChanged() }
        .onDisappear {
            ui.composerLens.teardown()
            ui.voice.interruption(leaving: true)
        }
        .onReceive(NotificationCenter.default.publisher(for: AVAudioSession.interruptionNotification)) { note in
            if (note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt)
                == AVAudioSession.InterruptionType.began.rawValue
            {
                ui.voice.interruption()
            }
        }
        .onChange(of: scenePhase) { _, value in handleComposerScenePhase(value) }
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: { value in
            composerFrame = value
            reportVisibleMessages()
            QualificationHooks.recordComposerGeometry(value)
        }
    }

    private func handleComposerScenePhase(_ value: ScenePhase) {
        if value == .background { ui.voice.interruption() }
        if value == .active {
            ui.voice.clearDeniedNoticeIfAuthorized()
            if ui.cameraNotice != nil, AVCaptureDevice.authorizationStatus(for: .video) == .authorized {
                ui.cameraNotice = nil
            }
        }
    }

    private func voiceNoticeRow(_ notice: String) -> some View {
        HStack {
            Text(notice)
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)
            if ui.voice.denied {
                Link("Open Settings", destination: URL(string: UIApplication.openSettingsURLString)!)
            }
        }
        .padding(.horizontal, 14)
    }
}
