import PhotosUI
import SwiftUI
import UIKit
import VipiCore

/// Full immersive chat screen for `"My Phone"` — 100% on-device with zero network traffic,
/// full Photo, Voice Note, Video, and Video Circle parity with friend chats.
struct MyPhoneAiConversationView: View {
    static let companionPeerID = "my-phone-ios"

    let store: MyPhoneAiStore
    @Environment(AppState.self) private var state
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var draft = ""
    @State private var composerFocused = false
    @State private var localImmersionEnabled = true
    @State private var localMode: ImmersionMode = .fullMessages
    @State private var showClearConfirm = false
    @State private var showLanguageSheet = false
    @State private var showVoiceHelp = false
    @State private var showTranslationHelp = false
    @State private var translationHelpPair: TranslationPair?
    @State private var showPhotosPicker = false
    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var showCameraSheet = false
    @State private var showVideoCircleSheet = false
    @State private var immersion: ConversationImmersion?
    @State private var speech = SpeechPlayback()
    @State private var lensController = LiveComposerLensController()
    @State private var voiceController = MyPhoneAiLocalVoiceController()
    @State private var inlineGrammarMessageID: String?
    @State private var grammarSheetTarget: GrammarSheetTarget?
    @State private var horizonCollapseSignal = 0
    @State private var topSafeAreaInset: CGFloat?
    @State private var isScrolling = false

    private var effectiveTarget: String {
        store.effectiveTargetLanguage(defaultTargetLanguage: state.targetLanguage)
    }

    private var immersionActive: Bool {
        localImmersionEnabled && effectiveTarget != state.knownLanguage
    }

    private var activePair: TranslationPair {
        TranslationPair(source: state.knownLanguage, target: effectiveTarget)
    }

    private var hasInlineStripBelowHorizon: Bool {
        !store.availability.canSendMessage || store.statusNotice != nil || voiceController.notice != nil
    }

    private var composerPlaceholder: String {
        if immersionActive && localMode == .fullMessages {
            return AmbientChromeLocale.composerPlaceholder(
                for: effectiveTarget,
                fallback: String(localized: "Message")
            )
        }
        return String(localized: "Message")
    }

    var body: some View {
        ZStack {
            Color.clear
                .onGeometryChange(for: CGFloat.self) {
                    $0.safeAreaInsets.top
                } action: { inset in
                    if topSafeAreaInset == nil || abs((topSafeAreaInset ?? 0) - inset) > 0.5 {
                        topSafeAreaInset = inset
                    }
                }
                .accessibilityHidden(true)
            VStack(spacing: 0) {
                topChrome.zIndex(2)
                timelineSection.clipped().zIndex(0)
            }
            .ignoresSafeArea(edges: .top)
        }
        .background {
            ConversationWallpaperBackdropView(
                mode: localMode,
                motionEnabled: state.animateConversationBackground
            )
        }
        .background {
            if let immersion { ConversationTranslationTask(immersion: immersion) }
        }
        .background { ChatReadingGestureSurface(reading: state.chatReading) }
        .safeAreaInset(edge: .bottom) { composerBar }
        .navigationTitle(MyPhoneAiPromptPolicy.defaultDisplayName)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .navigationBar)
        .photosPicker(
            isPresented: $showPhotosPicker,
            selection: $selectedPhotoItem,
            matching: .any(of: [.images, .videos])
        )
        .onChange(of: selectedPhotoItem) { _, item in
            guard let item else { return }
            selectedPhotoItem = nil
            Task { await handlePickedLibraryItem(item) }
        }
        .sheet(isPresented: $showCameraSheet) {
            NativeMediaPicker(camera: true, photosOnly: false) { result in
                showCameraSheet = false
                handleCameraCapture(result)
            }
        }
        .sheet(isPresented: $showVideoCircleSheet) {
            MyPhoneAiVideoCircleRecorderSheet { url in
                sendVideo(url: url, isVideoCircle: true, deleteSourceOnFinish: true)
            }
        }
        .alert("Clear chat with My Phone?", isPresented: $showClearConfirm) {
            Button("Cancel", role: .cancel) {}
            Button("Clear chat", role: .destructive) {
                speech.stop()
                voiceController.cancel()
                inlineGrammarMessageID = nil
                grammarSheetTarget = nil
                store.clearChat()
            }
        } message: {
            Text("This removes your saved messages and local media on this phone.")
        }
        .sheet(isPresented: $showLanguageSheet) {
            MyPhoneAiLanguageSheet(
                knownLanguage: state.knownLanguage,
                defaultTargetLanguage: state.targetLanguage,
                overrideLanguage: store.practiceLanguageOverride,
                immersionEnabled: $localImmersionEnabled,
                mode: $localMode,
                onSelectOverride: { store.setPracticeLanguageOverride($0) }
            )
            .presentationDetents([.medium, .large])
        }
        .fullScreenCover(item: $grammarSheetTarget) { target in
            GrammarSheetView(
                text: target.text,
                language: target.language,
                messageID: target.id.uuidString,
                speech: target.speech,
                allowCellularDownloads: target.allowCellularDownloads,
                onDismiss: { grammarSheetTarget = nil }
            )
        }
        .sheet(isPresented: $showTranslationHelp) {
            NavigationStack {
                LanguageDownloadView(requestedPair: translationHelpPair).toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Done") { showTranslationHelp = false }
                    }
                }
            }
        }
        .sheet(isPresented: $showVoiceHelp) {
            MyPhoneAiVoiceHelpSheet(speech: speech, targetLanguage: activePair.target)
        }
        .task(id: "\(state.knownLanguage)->\(effectiveTarget):\(localMode.rawValue):\(immersionActive)") {
            store.refreshAvailability()
            await configureImmersion()
        }
        .onAppear {
            localMode = state.immersionMode
            localImmersionEnabled = effectiveTarget != state.knownLanguage
            store.refreshAvailability()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active {
                speech.stop()
                voiceController.cancel()
                state.chatReading.cancelInteractions()
                store.cancelGeneration()
            }
        }
        .onDisappear {
            voiceController.cancel()
            lensController.teardown()
            speech.close()
            state.chatReading.cancelInteractions()
            immersion?.close()
            immersion = nil
        }
    }

    @ViewBuilder
    private var topChrome: some View {
        let meStore = MeSpaceStore.activeInstanceOrNull()
        let rhythm = meStore?.horizonRhythm ?? MeHorizonRhythmConfig()
        let nowDate = Date()
        let comps = Calendar.current.dateComponents([.hour, .minute, .weekday], from: nowDate)
        let selfRoutine = MeRoutinePlacementResolver.resolve(
            config: rhythm,
            dayOfWeekIso1To7: ((comps.weekday ?? 2) + 5) % 7 + 1,
            localMinuteOfDay: (comps.hour ?? 9) * 60 + (comps.minute ?? 0),
            nowMs: Int64(nowDate.timeIntervalSince1970 * 1_000),
            activeOverride: meStore?.activeDailyOverride
        )
        let companion = ParticipantHorizonMember(
            userId: Self.companionPeerID,
            displayName: MyPhoneAiPromptPolicy.defaultDisplayName,
            explicitPlaceId: selfRoutine.neighborhoodId,
            mirrorIdentity: MyPhoneAiPlatformCharacter.ios.toMirrorIdentityDescriptor()
        )
        ParticipantChatHorizonHeaderView(
            selfUserId: "self",
            selfDisplayName: String(localized: "You"),
            selfPlaceId: selfRoutine.neighborhoodId,
            selfActiveBuildingId: selfRoutine.buildingId,
            selfMirrorIdentity: MirrorLocalVault.shared.currentOrRandomIdentity(),
            participants: [companion],
            collapseSignal: horizonCollapseSignal,
            topSafeAreaInset: topSafeAreaInset
        ) {
            HorizonFloatingBackButton { dismiss() }
        } identityControl: {
            HorizonFloatingIdentityPill {
                showLanguageSheet = true
            } content: {
                MyPhoneAiAvatar(size: 28, surface: .horizon)
                Text(MyPhoneAiPromptPolicy.defaultDisplayName)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
        } trailingControls: {
            MyPhoneAiHorizonTrailingControls(
                effectiveTarget: effectiveTarget,
                immersionActive: immersionActive,
                localMode: localMode,
                canClear: !store.messages.isEmpty || store.isGenerating,
                onOpenLanguage: { showLanguageSheet = true },
                onToggleImmersion: toggleImmersionMode,
                onRequestClear: { showClearConfirm = true }
            )
        }
        if hasInlineStripBelowHorizon {
            VStack(spacing: 4) {
                if !store.availability.canSendMessage {
                    MyPhoneAiAvailabilityBanner(availability: store.availability) {
                        store.refreshAvailability()
                    }
                }
                if let notice = store.statusNotice ?? voiceController.notice {
                    MyPhoneAiStatusNoticeBanner(notice: notice) {
                        store.dismissStatusNotice()
                        voiceController.clearNotice()
                    }
                }
            }
            .padding(.horizontal, 18)
            .padding(.top, 4)
        }
    }

    private var timelineSection: some View {
        let dayStarts = TimelineDayGrouping.dividerIDs(
            for: store.messages,
            id: \.id,
            date: { Self.date(for: $0.timestampMs) }
        )
        return ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(spacing: 10) {
                    if store.messages.isEmpty && !store.isGenerating {
                        MyPhoneAiEmptyState().padding(.top, 18)
                    }
                    ForEach(store.messages) { message in
                        VStack(spacing: 10) {
                            if dayStarts.contains(message.id) {
                                TimelineDayDivider(
                                    date: Self.date(for: message.timestampMs),
                                    targetLanguage: effectiveTarget,
                                    showingMeaning: state.chatReading.showingMeaning
                                )
                            }
                            messageRow(message)
                        }
                        .id(message.id)
                    }
                    if store.isGenerating {
                        streamingRow.id("my-phone-streaming")
                    }
                    Color.clear.frame(height: 8)
                }
                .padding(.top, 10)
                .frame(maxWidth: VipiDesign.conversationWidth)
                .frame(maxWidth: .infinity)
            }
            .contentMargins(.horizontal, 18, for: .scrollContent)
            .contentMargins(
                .top,
                hasInlineStripBelowHorizon ? 0 : ParticipantChatHorizonPolicy.messageFadeOverlapPt,
                for: .scrollContent
            )
            .padding(
                .top,
                hasInlineStripBelowHorizon ? 0 : -ParticipantChatHorizonPolicy.messageFadeOverlapPt
            )
            .mask(HorizonMessageFadeMask())
            .clipped()
            .scrollDismissesKeyboard(.interactively)
            .onScrollPhaseChange { _, phase in
                isScrolling = phase.isScrolling
                if phase == .tracking || phase == .interacting {
                    horizonCollapseSignal &+= 1
                }
            }
            .onChange(of: store.messages.count) { _, _ in
                if let last = store.messages.last {
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                        proxy.scrollTo(last.id, anchor: .bottom)
                    }
                }
            }
            .onChange(of: store.streamingText) { _, _ in
                if store.isGenerating { proxy.scrollTo("my-phone-streaming", anchor: .bottom) }
            }
        }
    }

    @ViewBuilder
    private func messageRow(_ message: MyPhoneAiMessage) -> some View {
        let outgoing = message.role == .user
        let analyzableText = message.text.isEmpty ? (message.attachment?.extractedContext ?? "") : message.text
        let grammarTarget = GrammarLanguageDetector.resolveTarget(
            rawText: analyzableText,
            cachedPracticeText: nil,
            cachedPracticeLanguage: nil,
            cachedInputLanguage: nil,
            targetLanguage: effectiveTarget,
            knownLanguage: state.knownLanguage
        )
        let isInlineGrammar = inlineGrammarMessageID == message.id && grammarTarget != nil
        let isFullGrammar = grammarSheetTarget?.text == analyzableText && grammarTarget != nil
        let zoomLevel: GrammarZoomLevel =
            isFullGrammar ? .fullSheet : (isInlineGrammar ? .inlineGloss : .resting)
        MessageBubbleRow(outgoing: outgoing) {
            BubbleFooterColumnLayout(outgoing: outgoing, spacing: 2) {
                bubbleBody(
                    message: message,
                    outgoing: outgoing,
                    grammarTarget: grammarTarget,
                    isInlineGrammar: isInlineGrammar
                )
                .layoutValue(key: BubbleStretchesWidthKey.self, value: isInlineGrammar)
                messageMetadata(message, outgoing: outgoing)
            }
        }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.smooth, value: isInlineGrammar)
        .contentShape(Rectangle())
        .contextMenu {
            if !analyzableText.isEmpty {
                Button {
                    UIPasteboard.general.string = analyzableText
                } label: {
                    Label("Copy", systemImage: "doc.on.doc")
                }
            }
            if grammarTarget != nil {
                Button {
                    inlineGrammarMessageID = message.id
                } label: {
                    Label("Grammar", systemImage: "text.magnifyingglass")
                }
            }
        }
        .grammarPinchZoom(
            level: zoomLevel,
            isAvailable: grammarTarget != nil,
            onExpandInline: { inlineGrammarMessageID = message.id },
            onExpandFull: {
                if let target = grammarTarget { openGrammarSheet(message: message, target: target) }
            },
            onCollapseInline: {
                if inlineGrammarMessageID == message.id { inlineGrammarMessageID = nil }
            },
            onCollapseFull: { grammarSheetTarget = nil }
        )
    }

    @ViewBuilder
    private func bubbleBody(
        message: MyPhoneAiMessage,
        outgoing: Bool,
        grammarTarget: (text: String, language: GrammarLanguage)?,
        isInlineGrammar: Bool
    ) -> some View {
        if isInlineGrammar, let target = grammarTarget {
            GrammarZoomInlineView(
                text: target.text,
                language: target.language.rawValue,
                messageID: message.id,
                speech: speech,
                allowCellularDownloads: state.allowCellularDownloads,
                inBubble: true,
                onExpandFull: { openGrammarSheet(message: message, target: target) },
                onCollapse: {
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion) {
                        inlineGrammarMessageID = nil
                    }
                }
            )
            .frame(maxWidth: .infinity, alignment: .leading)
            .environment(\.vipiOutgoingMessage, outgoing)
        } else if let attachment = message.attachment {
            MyPhoneAiMediaBubbleContent(
                message: message,
                attachment: attachment,
                store: store,
                immersion: immersion,
                immersionActive: immersionActive,
                speech: speech,
                paused: isScrolling || (composerFocused && !draft.isEmpty),
                onVoiceHelp: { showVoiceHelp = true },
                onTranslationSetup: { pair in
                    translationHelpPair = pair
                    showTranslationHelp = true
                }
            )
        } else if immersionActive, let owner = immersion {
            let formattedTime = Self.date(for: message.timestampMs)
                .formatted(date: .abbreviated, time: .shortened)
            ConversationImmersionText(
                text: message.text,
                id: message.id,
                immersion: owner,
                speech: speech,
                paused: isScrolling || (composerFocused && !draft.isEmpty),
                metadata: nil,
                onVoiceHelp: { showVoiceHelp = true },
                onTranslationSetup: { pair in
                    translationHelpPair = pair
                    showTranslationHelp = true
                },
                onReport: nil,
                playback: nil,
                accessibilityMessageContext: formattedTime
            )
        } else {
            Text(message.text)
                .font(.body)
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, 12)
                .padding(.top, 9)
                .padding(.bottom, 2)
                .textSelection(.enabled)
        }
    }

    private func messageMetadata(_ message: MyPhoneAiMessage, outgoing: Bool) -> some View {
        let displayedTime = Self.date(for: message.timestampMs)
            .formatted(date: .omitted, time: .shortened)
        return VipiMessageMetadataRow(
            messageID: MyPhoneAiManifestFactory.stableUUID(for: message.id),
            state: "",
            outgoing: outgoing,
            displayedTime: displayedTime,
            isSaved: false,
            showMutedBell: false,
            etiquetteNote: nil
        )
        .font(.caption)
        .fixedSize(horizontal: false, vertical: true)
        .foregroundStyle(VipiDesign.messageSecondary(outgoing))
        .padding(.leading, 12)
        .padding(.trailing, 10)
        .padding(.bottom, 6)
        .accessibilityElement(children: .contain)
        .accessibilityRespondsToUserInteraction(false)
        .accessibilityIdentifier("message-meta-" + message.id)
    }

    private var streamingRow: some View {
        MessageBubbleRow(outgoing: false) {
            if store.streamingText.isEmpty {
                ProgressView()
                    .controlSize(.small)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .accessibilityLabel(store.isAnalyzingMedia ? "Reading on this phone" : "Thinking on this phone")
            } else {
                Text(store.streamingText)
                    .font(.body)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
            }
        }
        .accessibilityIdentifier("my-phone-streaming-bubble")
    }

    private var composerBar: some View {
        let trimmed = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        let available = store.availability.canSendMessage
        let canSend = available && !trimmed.isEmpty
        return HStack(alignment: .bottom, spacing: 6) {
            if voiceController.active {
                MyPhoneAiVoiceStatusBar(voice: voiceController) {
                    voiceController.cancel()
                }
            } else {
                MyPhoneAiComposerAttachMenu(
                    enabled: available && !store.isGenerating,
                    onPickLibrary: { showPhotosPicker = true },
                    onOpenCamera: { showCameraSheet = true },
                    onRecordVideoCircle: { showVideoCircleSheet = true }
                )
                LiveComposerLensInput(
                    text: $draft,
                    placeholder: composerPlaceholder,
                    focus: $composerFocused,
                    maximumBytes: ConversationHistory.maximumDraftBytes,
                    rejected: {},
                    controller: lensController,
                    immersion: immersion,
                    speech: speech,
                    speechScopeID: Self.companionPeerID,
                    enabled: available,
                    accessibilityIdentifier: "my-phone-composer-input",
                    minimumHeight: 44,
                    cornerRadius: 22
                )
            }
            MyPhoneAiComposerTrailingButton(
                isGenerating: store.isGenerating,
                isRecordingVoice: voiceController.active,
                showsSend: !trimmed.isEmpty,
                canSend: canSend,
                enabled: available,
                onStop: { store.cancelGeneration() },
                onSend: sendCurrentDraft,
                onStartVoice: { Task { await voiceController.start() } },
                onStopAndSendVoice: {
                    Task {
                        await voiceController.finishAndSend(
                            to: store,
                            knownLanguage: state.knownLanguage,
                            defaultTargetLanguage: state.targetLanguage,
                            immersionEnabled: immersionActive
                        )
                    }
                },
                onRecordVideoCircle: { showVideoCircleSheet = true }
            )
        }
        .padding(.horizontal, 14)
        .padding(.top, 9)
        .padding(.bottom, 10)
        .frame(maxWidth: VipiDesign.conversationWidth)
        .frame(maxWidth: .infinity)
        .background(VipiDesign.canvas)
    }

    private func toggleImmersionMode() {
        speech.stop()
        state.chatReading.cancelInteractions()
        guard effectiveTarget != state.knownLanguage else {
            showLanguageSheet = true
            return
        }
        if !localImmersionEnabled {
            localImmersionEnabled = true
        } else {
            localMode = localMode.next
        }
    }

    private func sendCurrentDraft() {
        let sent = store.sendMessage(
            rawText: draft,
            knownLanguage: state.knownLanguage,
            defaultTargetLanguage: state.targetLanguage,
            immersionEnabled: immersionActive
        )
        if sent {
            lensController.didSend()
            draft = ""
        }
    }

    private func handlePickedLibraryItem(_ item: PhotosPickerItem) async {
        let caption = draft
        if item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }),
            let movie = try? await item.loadTransferable(type: MyPhoneAiPickedVideo.self)
        {
            sendVideo(url: movie.url, isVideoCircle: false, deleteSourceOnFinish: true)
            return
        }
        if let data = try? await item.loadTransferable(type: Data.self), !data.isEmpty {
            let mime = item.supportedContentTypes.first?.preferredMIMEType ?? "image/jpeg"
            let sent = store.sendPhotoMessage(
                data: data,
                mimeType: mime,
                caption: caption,
                knownLanguage: state.knownLanguage,
                defaultTargetLanguage: state.targetLanguage,
                immersionEnabled: immersionActive
            )
            if sent && !caption.isEmpty {
                lensController.didSend()
                draft = ""
            }
        }
    }

    private func handleCameraCapture(_ result: Result<ChosenMedia?, Error>) {
        guard case .success(let media?) = result else { return }
        if media.kind == .video {
            sendVideo(url: media.url, isVideoCircle: false, deleteSourceOnFinish: true)
            return
        }
        let caption = draft
        if let data = try? Data(contentsOf: media.url) {
            try? FileManager.default.removeItem(at: media.url)
            let sent = store.sendPhotoMessage(
                data: data,
                mimeType: "image/jpeg",
                caption: caption,
                knownLanguage: state.knownLanguage,
                defaultTargetLanguage: state.targetLanguage,
                immersionEnabled: immersionActive
            )
            if sent && !caption.isEmpty {
                lensController.didSend()
                draft = ""
            }
        } else {
            media.discard()
        }
    }

    private func sendVideo(url: URL, isVideoCircle: Bool, deleteSourceOnFinish: Bool) {
        let caption = draft
        let sent = store.sendVideoMessage(
            videoURL: url,
            isVideoCircle: isVideoCircle,
            caption: caption,
            knownLanguage: state.knownLanguage,
            defaultTargetLanguage: state.targetLanguage,
            immersionEnabled: immersionActive,
            deleteSourceOnFinish: deleteSourceOnFinish
        )
        if sent && !caption.isEmpty {
            lensController.didSend()
            draft = ""
        }
    }

    private func openGrammarSheet(
        message: MyPhoneAiMessage,
        target: (text: String, language: GrammarLanguage)
    ) {
        grammarSheetTarget = GrammarSheetTarget(
            id: MyPhoneAiManifestFactory.stableUUID(for: message.id),
            text: target.text,
            language: target.language.rawValue,
            speech: speech,
            allowCellularDownloads: state.allowCellularDownloads
        )
    }

    private func configureImmersion() async {
        guard immersionActive else {
            immersion?.close()
            immersion = nil
            return
        }
        let owner = immersion ?? state.translationServices.makeOwner()
        owner.cacheVault = nil
        await owner.configure(pair: activePair, mode: localMode)
        immersion = owner
        let warmLanguage = activePair.target
        speech.prepare(
            source: warmLanguage,
            target: warmLanguage,
            warmups: [warmLanguage: VipiLanguage.named(warmLanguage).localName]
        )
    }

    private static func date(for timestampMs: Int64) -> Date {
        Date(timeIntervalSince1970: Double(timestampMs) / 1_000)
    }
}
