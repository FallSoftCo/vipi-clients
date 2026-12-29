import SwiftUI
import VipiCore

/// Calm rounded-square on-device phone avatar for `"My Phone"` (zero AI sparkle chrome).
struct MyPhoneAiAvatar: View {
    var size: CGFloat = 46

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.28, style: .continuous)
                .fill(VipiDesign.highlight.opacity(0.14))
            RoundedRectangle(cornerRadius: size * 0.28, style: .continuous)
                .strokeBorder(VipiDesign.highlight.opacity(0.28), lineWidth: 1)
            Image(systemName: "iphone")
                .font(.system(size: size * 0.44, weight: .medium))
                .foregroundStyle(VipiDesign.highlight)
        }
        .frame(width: size, height: size)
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
                MyPhoneAiAvatar(size: 46)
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

/// Full native chat screen for `"My Phone"` — 100% on-device, zero network traffic, reusing
/// Vipi's real bubbles, immersion pipeline, tap-to-hear speech, long-press peek, and `0×→2×` grammar.
struct MyPhoneAiConversationView: View {
    let store: MyPhoneAiStore
    @Environment(AppState.self) private var state
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.colorSchemeContrast) private var contrast
    @Environment(\.dynamicTypeSize) private var textSize

    @State private var draft = ""
    @State private var localImmersionEnabled = true
    @State private var localMode: ImmersionMode = .fullMessages
    @State private var showClearConfirm = false
    @State private var showLanguageSheet = false
    @State private var immersion: ConversationImmersion?
    @State private var speech = SpeechPlayback()
    @State private var reading = ChatReadingState()
    @State private var inlineGrammarMessageID: String?
    @State private var grammarSheetTarget: GrammarSheetTarget?
    @FocusState private var composerFocused: Bool

    private var effectiveTarget: String {
        store.effectiveTargetLanguage(defaultTargetLanguage: state.targetLanguage)
    }

    private var immersionActive: Bool {
        localImmersionEnabled && effectiveTarget != state.knownLanguage
    }

    private var activePair: TranslationPair {
        TranslationPair(source: state.knownLanguage, target: effectiveTarget)
    }

    var body: some View {
        ZStack {
            ConversationWaterScene(
                mode: localMode,
                motionEnabled: state.animateConversationBackground
            )
            .ignoresSafeArea()
            VStack(spacing: 0) {
                if !store.availability.canSendMessage {
                    availabilityBanner
                }
                if let notice = store.statusNotice {
                    statusNoticeBanner(notice)
                }
                timelineSection
                composerBar
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) {
                HStack(spacing: 8) {
                    MyPhoneAiAvatar(size: 30)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(MyPhoneAiPromptPolicy.defaultDisplayName)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(1)
                        Text("Stays on this phone")
                            .font(.caption2)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                    }
                }
            }
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button {
                    showLanguageSheet = true
                } label: {
                    Image(systemName: immersionActive ? "globe" : "textformat")
                }
                .accessibilityLabel("Language and immersion")
                .accessibilityIdentifier("my-phone-language-button")
                Menu {
                    Button(role: .destructive) {
                        showClearConfirm = true
                    } label: {
                        Label("Clear chat", systemImage: "trash")
                    }
                    .disabled(store.messages.isEmpty && !store.isGenerating)
                } label: {
                    Image(systemName: "ellipsis.circle")
                }
                .accessibilityLabel("More options")
                .accessibilityIdentifier("my-phone-more-button")
            }
        }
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
        .sheet(item: $grammarSheetTarget) { target in
            GrammarSheetView(
                text: target.text,
                language: target.language,
                messageID: target.id.uuidString,
                speech: target.speech,
                allowCellularDownloads: target.allowCellularDownloads,
                onDismiss: { grammarSheetTarget = nil }
            )
        }
        .background {
            ChatReadingGestureSurface(reading: reading)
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
                reading.cancelInteractions()
                store.cancelGeneration()
            }
        }
        .onDisappear {
            speech.close()
            reading.cancelInteractions()
            immersion?.close()
            immersion = nil
        }
    }

    private var availabilityBanner: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(store.availability.setupMessage)
                .font(.subheadline)
                .foregroundStyle(VipiDesign.ink)
                .fixedSize(horizontal: false, vertical: true)
            if store.availability == .modelNotReady {
                Button("Check again") {
                    store.refreshAvailability()
                }
                .font(.subheadline.weight(.semibold))
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(VipiDesign.surface.opacity(0.92))
        .overlay(alignment: .bottom) {
            Divider().opacity(0.5)
        }
        .accessibilityIdentifier("my-phone-availability-banner")
    }

    private func statusNoticeBanner(_ notice: String) -> some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 10) {
                Text(notice)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Button("Dismiss") { store.dismissStatusNotice() }
                    .font(.footnote.weight(.semibold))
            }
            VStack(alignment: .leading, spacing: 4) {
                Text(notice)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                Button("Dismiss") { store.dismissStatusNotice() }
                    .font(.footnote.weight(.semibold))
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .background(VipiDesign.surface.opacity(0.9))
        .accessibilityIdentifier("my-phone-status-banner")
    }

    private var timelineSection: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(spacing: 10) {
                    if store.messages.isEmpty && !store.isGenerating {
                        emptyPrompt
                    }
                    ForEach(store.messages) { message in
                        messageRow(message)
                            .id(message.id)
                    }
                    if store.isGenerating {
                        streamingRow
                            .id("my-phone-streaming")
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 14)
            }
            .onChange(of: store.messages.count) { _, _ in
                if let last = store.messages.last {
                    withAnimation { proxy.scrollTo(last.id, anchor: .bottom) }
                }
            }
            .onChange(of: store.streamingText) { _, _ in
                if store.isGenerating {
                    proxy.scrollTo("my-phone-streaming", anchor: .bottom)
                }
            }
        }
    }

    private var emptyPrompt: some View {
        VStack(spacing: 10) {
            MyPhoneAiAvatar(size: 56)
            Text("Chat privately on this phone")
                .font(.headline)
                .foregroundStyle(VipiDesign.ink)
            Text("Messages stay right here and never leave your device.")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: 320)
        .padding(.vertical, 48)
        .padding(.horizontal, 20)
        .accessibilityIdentifier("my-phone-empty-state")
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
            VStack(alignment: .leading, spacing: 6) {
                bubbleBody(message: message)
                if isInlineGrammar, let target = grammarTarget {
                    InlineGrammarNoticeRow(
                        text: target.text,
                        language: target.language.rawValue,
                        onOpenFull: { openGrammarSheet(message: message, target: target) },
                        onClose: { inlineGrammarMessageID = nil }
                    )
                }
            }
        }
        .contentShape(Rectangle())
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
            onCollapseFull: {
                grammarSheetTarget = nil
            }
        )
    }

    @ViewBuilder
    private func bubbleBody(message: MyPhoneAiMessage) -> some View {
        if immersionActive, let owner = immersion {
            let identity = owner.identity(messageID: message.id, text: message.text)
            let translation = owner.translation(for: identity)
            if let translation {
                ImmersionBubble(
                    result: translation.presentation,
                    speech: speech,
                    sourceLanguage: activePair.source,
                    targetLanguage: activePair.target,
                    messageID: message.id,
                    embedded: true,
                    originalMessage: message.text,
                    reading: reading,
                    identity: identity,
                    incremental: localMode == .incremental
                )
            } else {
                Text(message.text)
                    .font(.body)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .task(id: "\(message.id):\(localMode.rawValue):\(effectiveTarget)") {
                        _ = await owner.translatedMessage(for: identity)
                    }
            }
        } else {
            Text(message.text)
                .font(.body)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .textSelection(.enabled)
        }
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
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
            }
        }
        .accessibilityIdentifier("my-phone-streaming-bubble")
    }

    private var composerBar: some View {
        HStack(alignment: .bottom, spacing: 8) {
            TextField("Message My Phone", text: $draft, axis: .vertical)
                .lineLimit(1...5)
                .textFieldStyle(.plain)
                .focused($composerFocused)
                .disabled(!store.availability.canSendMessage)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(
                    RoundedRectangle(cornerRadius: 20, style: .continuous)
                        .fill(VipiDesign.surface)
                        .overlay(
                            RoundedRectangle(cornerRadius: 20, style: .continuous)
                                .strokeBorder(
                                    VipiDesign.separator.opacity(contrast == .increased ? 0.9 : 0.45),
                                    lineWidth: 1
                                )
                        )
                )
                .accessibilityIdentifier("my-phone-composer-input")
            if store.isGenerating {
                Button {
                    store.cancelGeneration()
                } label: {
                    Image(systemName: "stop.circle.fill")
                        .font(.system(size: 32))
                        .foregroundStyle(VipiDesign.highlight)
                }
                .accessibilityLabel("Stop reply")
                .accessibilityIdentifier("my-phone-stop-button")
            } else {
                let canSend =
                    store.availability.canSendMessage
                    && !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                Button {
                    sendCurrentDraft()
                } label: {
                    Image(systemName: "arrow.up.circle.fill")
                        .font(.system(size: 32))
                        .foregroundStyle(canSend ? VipiDesign.highlight : VipiDesign.secondary.opacity(0.45))
                }
                .disabled(!canSend)
                .accessibilityLabel("Send")
                .accessibilityIdentifier("my-phone-send-button")
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(.ultraThinMaterial)
    }

    private func sendCurrentDraft() {
        let text = draft
        let sent = store.sendMessage(
            rawText: text,
            knownLanguage: state.knownLanguage,
            defaultTargetLanguage: state.targetLanguage,
            immersionEnabled: immersionActive
        )
        if sent {
            draft = ""
        }
    }

    private func openGrammarSheet(
        message: MyPhoneAiMessage,
        target: (text: String, language: GrammarLanguage)
    ) {
        let id = UUID(uuidString: message.id) ?? UUID()
        grammarSheetTarget = GrammarSheetTarget(
            id: id,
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
}

private struct InlineGrammarNoticeRow: View {
    let text: String
    let language: String
    let onOpenFull: () -> Void
    let onClose: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            Button(action: onOpenFull) {
                Label("Grammar (\(language.uppercased()))", systemImage: "text.magnifyingglass")
                    .font(.caption.weight(.semibold))
            }
            .buttonStyle(.borderless)
            Spacer(minLength: 4)
            Button(action: onClose) {
                Image(systemName: "xmark")
                    .font(.caption.weight(.semibold))
            }
            .buttonStyle(.borderless)
            .accessibilityLabel("Close grammar")
        }
        .padding(.horizontal, 12)
        .padding(.bottom, 8)
    }
}

private struct MyPhoneAiLanguageSheet: View {
    let knownLanguage: String
    let defaultTargetLanguage: String
    let overrideLanguage: String?
    @Binding var immersionEnabled: Bool
    @Binding var mode: ImmersionMode
    let onSelectOverride: (String?) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section("Immersion") {
                    Toggle("Immersion mode", isOn: $immersionEnabled)
                    if immersionEnabled {
                        Picker("Style", selection: $mode) {
                            Text("New words").tag(ImmersionMode.incremental)
                            Text("Full messages").tag(ImmersionMode.fullMessages)
                        }
                        .pickerStyle(.segmented)
                    }
                }
                Section("Practice language") {
                    Button {
                        onSelectOverride(nil)
                    } label: {
                        HStack {
                            Text("App default (\(VipiLanguage.named(defaultTargetLanguage).localizedName))")
                                .foregroundStyle(VipiDesign.ink)
                            Spacer()
                            if overrideLanguage == nil {
                                Image(systemName: "checkmark").foregroundStyle(VipiDesign.highlight)
                            }
                        }
                    }
                    ForEach(VipiLanguage.initial.filter { $0.id != knownLanguage }) { language in
                        Button {
                            onSelectOverride(language.id)
                        } label: {
                            HStack {
                                Text("\(language.localizedName) · \(language.localName)")
                                    .foregroundStyle(VipiDesign.ink)
                                Spacer()
                                if overrideLanguage == language.id {
                                    Image(systemName: "checkmark").foregroundStyle(VipiDesign.highlight)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("My Phone language")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}
