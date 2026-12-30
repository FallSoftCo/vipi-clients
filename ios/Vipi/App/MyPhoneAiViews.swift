import CryptoKit
import SwiftUI
import UIKit
import VipiCore

/// Circular character portrait for `"My Phone"` rendering the bespoke iOS `snow_leopard`
/// companion via `MirrorAvatarCanvas` (matching friend avatars in the inbox and Horizon header).
struct MyPhoneAiAvatar: View {
    var size: CGFloat = 46
    var surface: MirrorRenderSurface = .chatList
    var activeClips: [MirrorActiveClipInstance] = MirrorVectorGraphics.defaultIdleClips

    var body: some View {
        MirrorAvatarCanvas(
            identity: MyPhoneAiPlatformCharacter.ios.toMirrorIdentityDescriptor(),
            surface: surface,
            activeClips: activeClips,
            monogramText: "MP"
        )
        .frame(width: size, height: size)
        .clipShape(Circle())
        .overlay(Circle().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
        .accessibilityHidden(true)
    }
}

/// Natural inbox row for the local on-device `"My Phone"` chat contact.
struct MyPhoneAiInboxRow: View {
    let store: MyPhoneAiStore
    let onOpen: () -> Void
    @Environment(\.dynamicTypeSize) private var textSize

    private var previewText: String {
        if let latest = store.latestMessage?.text, !latest.isEmpty {
            return latest
        }
        return store.availability.inboxSubtitle
    }

    var body: some View {
        Button(action: onOpen) {
            HStack(spacing: 14) {
                MyPhoneAiAvatar(size: 46, surface: .chatList)
                VStack(alignment: .leading, spacing: 5) {
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text(MyPhoneAiPromptPolicy.defaultDisplayName)
                            .font(.body.weight(.medium))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(textSize.isAccessibilitySize ? 2 : 1)
                            .layoutPriority(1)
                        Spacer(minLength: 0)
                        if !textSize.isAccessibilitySize, let latest = store.latestMessage {
                            MyPhoneTimestamp(milliseconds: latest.timestampMs)
                                .fixedSize()
                        }
                    }
                    if textSize.isAccessibilitySize, let latest = store.latestMessage {
                        MyPhoneTimestamp(milliseconds: latest.timestampMs)
                    }
                    Text(previewText)
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(textSize.isAccessibilitySize ? 3 : 2)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("inbox-my-phone-row")
        .accessibilityHint("Opens your private on-device chat.")
    }
}

private struct MyPhoneTimestamp: View {
    let milliseconds: Int64
    private var date: Date { Date(timeIntervalSince1970: Double(milliseconds) / 1000) }
    private var dateText: String {
        if Calendar.current.isDateInToday(date) {
            return date.formatted(date: .omitted, time: .shortened)
        }
        return date.formatted(.dateTime.month(.abbreviated).day())
    }
    var body: some View {
        Text(dateText)
            .font(.caption)
            .foregroundStyle(VipiDesign.secondary)
            .lineLimit(1)
    }
}

/// Full immersive chat screen for `"My Phone"` — 100% on-device with zero network traffic,
/// sharing the exact `ParticipantChatHorizonHeaderView`, `ConversationWallpaperBackdropView`,
/// `MessageBubbleRow` / `ConversationImmersionText`, box-free `GrammarZoomInlineView`,
/// and themed pill composer used by real friend conversations.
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
    @State private var immersion: ConversationImmersion?
    @State private var speech = SpeechPlayback()
    @State private var lensController = LiveComposerLensController()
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
        !store.availability.canSendMessage || store.statusNotice != nil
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
                topChrome
                    .zIndex(2)
                timelineSection
                    .clipped()
                    .zIndex(0)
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
            if let immersion {
                ConversationTranslationTask(immersion: immersion)
            }
        }
        .background {
            ChatReadingGestureSurface(reading: state.chatReading)
        }
        .safeAreaInset(edge: .bottom) {
            composerBar
        }
        .navigationTitle(MyPhoneAiPromptPolicy.defaultDisplayName)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .navigationBar)
        .alert("Clear chat with My Phone?", isPresented: $showClearConfirm) {
            Button("Cancel", role: .cancel) {}
            Button("Clear chat", role: .destructive) {
                speech.stop()
                inlineGrammarMessageID = nil
                grammarSheetTarget = nil
                store.clearHistory()
            }
        } message: {
            Text("This removes your saved messages on this phone.")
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
                state.chatReading.cancelInteractions()
                store.cancelGeneration()
            }
        }
        .onDisappear {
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
        let minuteOfDay = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
        let isoDay = ((comps.weekday ?? 2) + 5) % 7 + 1
        let selfRoutine = MeRoutinePlacementResolver.resolve(
            config: rhythm,
            dayOfWeekIso1To7: isoDay,
            localMinuteOfDay: minuteOfDay,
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
            Button {
                showLanguageSheet = true
            } label: {
                Text(effectiveTarget.prefix(2).uppercased())
                    .font(.system(size: 11, weight: .bold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 28, height: 32)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Practice language")
            .accessibilityIdentifier("my-phone-language-button")

            Button(action: toggleImmersionMode) {
                Image(
                    systemName: (immersionActive && localMode == .fullMessages)
                        ? "water.waves" : "circle.dotted"
                )
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(VipiDesign.ink)
                .frame(width: 28, height: 32)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(
                (immersionActive && localMode == .fullMessages) ? "Full messages" : "New words"
            )
            .accessibilityIdentifier("my-phone-immersion-mode")

            Menu {
                Button {
                    showLanguageSheet = true
                } label: {
                    Label("Language & immersion", systemImage: "globe")
                }
                Button(role: .destructive) {
                    showClearConfirm = true
                } label: {
                    Label("Clear chat", systemImage: "trash")
                }
                .disabled(store.messages.isEmpty && !store.isGenerating)
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 28, height: 32)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("More options")
            .accessibilityIdentifier("my-phone-more-button")
        }
        if hasInlineStripBelowHorizon {
            VStack(spacing: 4) {
                if !store.availability.canSendMessage {
                    MyPhoneAiAvailabilityBanner(availability: store.availability) {
                        store.refreshAvailability()
                    }
                }
                if let notice = store.statusNotice {
                    MyPhoneAiStatusNoticeBanner(notice: notice) {
                        store.dismissStatusNotice()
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
                        MyPhoneAiEmptyState()
                            .padding(.top, 18)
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
                        streamingRow
                            .id("my-phone-streaming")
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
                if store.isGenerating {
                    proxy.scrollTo("my-phone-streaming", anchor: .bottom)
                }
            }
        }
    }

    @ViewBuilder
    private func messageRow(_ message: MyPhoneAiMessage) -> some View {
        let outgoing = message.role == .user
        let grammarTarget = GrammarLanguageDetector.resolveTarget(
            rawText: message.text,
            cachedPracticeText: nil,
            cachedPracticeLanguage: nil,
            cachedInputLanguage: nil,
            targetLanguage: effectiveTarget,
            knownLanguage: state.knownLanguage
        )
        let isInlineGrammar = inlineGrammarMessageID == message.id && grammarTarget != nil
        let isFullGrammar = grammarSheetTarget?.text == message.text && grammarTarget != nil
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
            Button {
                UIPasteboard.general.string = message.text
            } label: {
                Label("Copy", systemImage: "doc.on.doc")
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
                if let target = grammarTarget {
                    openGrammarSheet(message: message, target: target)
                }
            },
            onCollapseInline: {
                if inlineGrammarMessageID == message.id {
                    inlineGrammarMessageID = nil
                }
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
            messageID: Self.stableUUID(for: message.id),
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
                    .accessibilityLabel("Thinking on this phone")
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
        let canSend =
            store.availability.canSendMessage
            && !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        return HStack(alignment: .bottom, spacing: 6) {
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
                enabled: store.availability.canSendMessage,
                accessibilityIdentifier: "my-phone-composer-input",
                minimumHeight: 44,
                cornerRadius: 22
            )
            if store.isGenerating {
                Button {
                    store.cancelGeneration()
                } label: {
                    Image(systemName: "stop.fill")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiDesign.onHighlight)
                        .frame(width: 46, height: 46)
                        .background(VipiDesign.highlight, in: Circle())
                }
                .accessibilityLabel("Stop reply")
                .accessibilityIdentifier("my-phone-stop-button")
            } else {
                Button(action: sendCurrentDraft) {
                    Image(systemName: "arrow.up")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiDesign.onHighlight)
                        .frame(width: 46, height: 46)
                        .background(
                            canSend ? VipiDesign.highlight : VipiDesign.secondary.opacity(0.32),
                            in: Circle()
                        )
                }
                .disabled(!canSend)
                .accessibilityLabel("Send")
                .accessibilityIdentifier("my-phone-send-button")
            }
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

    private func openGrammarSheet(
        message: MyPhoneAiMessage,
        target: (text: String, language: GrammarLanguage)
    ) {
        grammarSheetTarget = GrammarSheetTarget(
            id: Self.stableUUID(for: message.id),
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

    private static func stableUUID(for id: String) -> UUID {
        if let parsed = UUID(uuidString: id) { return parsed }
        let digest = Array(SHA256.hash(data: Data(id.utf8)))
        return UUID(
            uuid: (
                digest[0], digest[1], digest[2], digest[3],
                digest[4], digest[5], digest[6], digest[7],
                digest[8], digest[9], digest[10], digest[11],
                digest[12], digest[13], digest[14], digest[15]
            )
        )
    }
}
