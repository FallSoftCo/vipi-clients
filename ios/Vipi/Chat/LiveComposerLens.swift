import CryptoKit
import Foundation
import Observation
import SwiftUI
import VipiCore

/// Ownership: Single-surface live composer translation lens coordinator that debounces
/// idle pauses (`600ms`) at the end of a collapsed draft, runs strictly on-device via
/// `ConversationImmersion`, and holds read-only preview + audio state without writing
/// `IntroducedWords` or triggering model downloads.
@MainActor @Observable final class LiveComposerLensController {
    private(set) var phase: LiveComposerLensPolicy.Phase = .editing
    private(set) var preview: LiveComposerPreview?
    private(set) var preparedForSend: LiveComposerPreview?
    private(set) var revealedDraftText: String?
    private(set) var pairReady = false
    private(set) var text: String = ""
    private(set) var selectedConversationalPhrase: ResolvedConversationalPhrase?
    private(set) var pinnedTeleprompter: VoiceTeleprompterSnapshot?

    @ObservationIgnored private var selectionRange: NSRange?
    @ObservationIgnored private var hasMarkedText = false
    @ObservationIgnored private var enabled = true
    @ObservationIgnored private var draftSeedID = UUID()
    @ObservationIgnored private var debounceTask: Task<Void, Never>?
    @ObservationIgnored private var translationTask: Task<Void, Never>?
    @ObservationIgnored private var readinessTask: Task<Void, Never>?
    @ObservationIgnored private var requestToken = UUID()
    @ObservationIgnored private var lastPair: TranslationPair?
    @ObservationIgnored private var lastMode: ImmersionMode?
    @ObservationIgnored private weak var immersion: ConversationImmersion?
    @ObservationIgnored private weak var speech: SpeechPlayback?
    @ObservationIgnored private var speechScopeID = "default"

    static func contentScopedSpeechID(prefix: String, spans: [(text: String, language: String)]) -> String {
        let normalized = spans.map { span -> String in
            let code = PronunciationTextNormalizer.canonicalizeLanguage(span.language)
            let key = PronunciationTextNormalizer.normalize(span.text, language: code)
            return "\(code):\(key)"
        }.joined(separator: "|")
        guard !normalized.isEmpty else { return prefix }
        let digest = SHA256.hash(data: Data(normalized.utf8))
        let hex = digest.prefix(8).map { String(format: "%02x", $0) }.joined()
        return "\(prefix):\(hex)"
    }

    var composerSpeechID: String {
        let prefix = "composer-lens:\(speechScopeID)"
        guard let preview else { return prefix }
        return Self.contentScopedSpeechID(
            prefix: prefix,
            spans: preview.spokenSpans.map { ($0.text, $0.language) }
        )
    }

    var isEligible: Bool {
        guard enabled else { return false }
        let selection = currentSelectionState(in: text)
        return LiveComposerLensPolicy.canEnterLens(
            text: text,
            selectionCollapsed: selection.collapsed,
            cursorAtEnd: selection.atEnd,
            revealedDraftText: revealedDraftText,
            pairReady: pairReady,
            hasMarkedText: hasMarkedText
        )
    }

    var lensVisible: Bool {
        phase == .immersed && preview != nil && isEligible
    }

    var canSpeak: Bool {
        guard let speech, speech.state != .preparing && speech.state != .unavailable else {
            return false
        }
        if lensVisible, let preview, preview.hasSpeakableAudio {
            return true
        }
        return !lensVisible && selectedConversationalPhrase != nil
    }

    var isSpeaking: Bool {
        guard let speech, let active = speech.activeMessage else { return false }
        let prefix = "composer-lens:\(speechScopeID)"
        let matchesScope = active == composerSpeechID || active.hasPrefix("\(prefix):sel:")
        return matchesScope && (speech.state == .rendering || speech.state == .playing)
    }

    func bind(
        immersion: ConversationImmersion?,
        speech: SpeechPlayback?,
        speechScopeID: String,
        enabled: Bool = true
    ) {
        let immersionChanged = self.immersion !== immersion
        let pairChanged = immersion?.pair != lastPair
        let modeChanged = immersion?.mode != lastMode
        self.immersion = immersion
        self.speech = speech
        self.speechScopeID = speechScopeID
        self.enabled = enabled
        lastPair = immersion?.pair
        lastMode = immersion?.mode

        if immersionChanged || pairChanged || modeChanged {
            preview = nil
            preparedForSend = nil
            cancelScheduledWork(resetPhase: true)
            scheduleReadinessCheck()
        }
        evaluateEligibility()
    }

    func refreshPairReadiness() async {
        guard let immersion, !immersion.closed, immersion.pair.valid else {
            if pairReady {
                pairReady = false
                evaluateEligibility()
            }
            return
        }
        let pair = immersion.pair
        let forwardStatus = await immersion.modelStatus(pair)
        let ready: Bool
        if forwardStatus == .installed {
            ready = true
        } else {
            let reverse = TranslationPair(source: pair.target, target: pair.source)
            if reverse.valid {
                ready = await immersion.modelStatus(reverse) == .installed
            } else {
                ready = false
            }
        }
        guard !Task.isCancelled, self.immersion === immersion, immersion.pair == pair else { return }
        if pairReady != ready {
            pairReady = ready
            evaluateEligibility()
        } else if ready && phase == .editing && preview == nil {
            evaluateEligibility()
        }
    }

    func handleTextChange(_ newText: String) {
        if newText != text {
            text = newText
            if revealedDraftText != newText {
                revealedDraftText = nil
            }
            preview = nil
            preparedForSend = nil
            selectedConversationalPhrase = nil
            stopComposerSpeechIfActive()
            cancelScheduledWork(resetPhase: true)
        }
        refreshSelectedPhrase(in: text)
        evaluateEligibility()
    }

    func handleSelectionChange(_ range: NSRange, in currentText: String) {
        selectionRange = range
        if currentText != text {
            selectedConversationalPhrase = nil
            // UIKit calls textViewDidChangeSelection slightly before textViewDidChange.
            cancelScheduledWork(resetPhase: true)
            stopComposerSpeechIfActive()
            return
        }
        refreshSelectedPhrase(in: currentText)
        evaluateEligibility()
    }

    private func refreshSelectedPhrase(in value: String) {
        guard enabled, let range = selectionRange, range.length > 0 else {
            selectedConversationalPhrase = nil
            return
        }
        let targetLang = immersion?.pair.target ?? "en"
        selectedConversationalPhrase = StudioPhraseResolver.resolveSelectedPhrase(
            in: value,
            selectionStartUTF16: range.location,
            selectionEndUTF16: range.location + range.length,
            language: targetLang,
            wordCounter: { slice, lang in
                PronunciationTokenizer.tokenize(slice, language: lang).reduce(0) {
                    $0 + ($1.canonicalKey.isEmpty ? 0 : 1)
                }
            }
        )
    }

    func handleMarkedTextChange(_ marked: Bool) {
        guard hasMarkedText != marked else { return }
        hasMarkedText = marked
        evaluateEligibility()
    }

    func revealOriginal(for currentText: String) {
        revealedDraftText = currentText
        stopComposerSpeechIfActive()
        cancelScheduledWork(resetPhase: true)
    }

    func toggleSpeech() {
        guard canSpeak, let speech else { return }
        if !lensVisible, let selected = selectedConversationalPhrase {
            let targetLang = immersion?.pair.target ?? selected.language
            let spans = [(selected.surfaceText, targetLang)]
            let selID = Self.contentScopedSpeechID(
                prefix: "composer-lens:\(speechScopeID):sel",
                spans: spans
            )
            speech.cycleTap(message: selID, spans: spans, pauseBetweenSpans: false)
            return
        }
        guard let preview else { return }
        let spans = preview.spokenSpans.map { ($0.text, $0.language) }
        speech.cycleTap(
            message: composerSpeechID,
            spans: spans,
            pauseBetweenSpans: preview.pauseBetweenSpans
        )
    }

    func consumePreparedPreview(for outgoingText: String) -> LiveComposerPreview? {
        stopComposerSpeechIfActive()
        cancelScheduledWork(resetPhase: true)
        guard let candidate = preview ?? preparedForSend,
            candidate.originalText == outgoingText,
            let immersion,
            !immersion.closed,
            candidate.pair == immersion.pair,
            candidate.mode == immersion.mode
        else { return nil }
        return candidate
    }

    func pinCurrentPreviewForVoiceTeleprompter() -> VoiceTeleprompterSnapshot? {
        guard let candidate = preview ?? preparedForSend else { return nil }
        let targetText = candidate.translation.practiceText
        let direction = LiveComposerLensPolicy.resolveLensDirection(
            draftLanguage: candidate.isReverseMeaningCheck
                ? candidate.pair.target
                : candidate.pair.source,
            knownLanguage: candidate.pair.source,
            targetLanguage: candidate.pair.target
        )
        guard
            direction == .forwardToTarget,
            !targetText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            LiveComposerLensPolicy.shouldPinVoiceTeleprompter(
                lensVisible: true,
                holdingVoiceCapture: true,
                direction: direction
            )
        else { return nil }
        let snapshot = VoiceTeleprompterSnapshot(
            targetText: targetText,
            readingGuide: candidate.translation.practiceReading,
            targetLanguage: candidate.translation.practiceLanguage,
            isReverseMeaningCheck: candidate.isReverseMeaningCheck
        )
        pinnedTeleprompter = snapshot
        return snapshot
    }

    func dismissVoiceTeleprompter() {
        pinnedTeleprompter = nil
    }

    func didSend() {
        stopComposerSpeechIfActive()
        cancelScheduledWork(resetPhase: true)
        text = ""
        selectionRange = NSRange(location: 0, length: 0)
        hasMarkedText = false
        revealedDraftText = nil
        preview = nil
        preparedForSend = nil
        pinnedTeleprompter = nil
        draftSeedID = UUID()
    }

    func pause() {
        stopComposerSpeechIfActive()
        cancelScheduledWork(resetPhase: true)
    }

    func teardown() {
        readinessTask?.cancel()
        readinessTask = nil
        stopComposerSpeechIfActive()
        cancelScheduledWork(resetPhase: true)
        preview = nil
        preparedForSend = nil
        pinnedTeleprompter = nil
    }

    private func scheduleReadinessCheck() {
        readinessTask?.cancel()
        readinessTask = Task { @MainActor [weak self] in
            await self?.refreshPairReadiness()
        }
    }

    private func currentSelectionState(in value: String) -> (collapsed: Bool, atEnd: Bool) {
        guard let selectionRange else { return (true, true) }
        return LiveComposerLensPolicy.selectionState(
            rangeLocation: selectionRange.location,
            rangeLength: selectionRange.length,
            in: value
        )
    }

    private func stopComposerSpeechIfActive() {
        let prefix = "composer-lens:\(speechScopeID)"
        if let active = speech?.activeMessage, active == prefix || active.hasPrefix("\(prefix):") {
            speech?.stop()
        }
    }

    private func cancelScheduledWork(resetPhase: Bool) {
        requestToken = UUID()
        debounceTask?.cancel()
        debounceTask = nil
        translationTask?.cancel()
        translationTask = nil
        if resetPhase, phase != .editing {
            phase = .editing
        }
    }

    private func evaluateEligibility() {
        guard isEligible, let immersion, !immersion.closed, immersion.pair.valid else {
            stopComposerSpeechIfActive()
            cancelScheduledWork(resetPhase: true)
            return
        }

        if let existing = preview,
            existing.originalText == text,
            existing.pair == immersion.pair,
            existing.mode == immersion.mode,
            phase == .immersed
        {
            return
        }

        guard debounceTask == nil && translationTask == nil else { return }

        let targetText = text
        let activePair = immersion.pair
        let activeMode = immersion.mode
        let token = UUID()
        requestToken = token
        phase = .debouncing

        debounceTask = Task { @MainActor [weak self] in
            do {
                try await Task.sleep(for: .milliseconds(LiveComposerLensPolicy.idleDelayMilliseconds))
            } catch {
                return
            }
            guard let self,
                !Task.isCancelled,
                self.requestToken == token,
                self.text == targetText,
                self.isEligible,
                let currentImmersion = self.immersion,
                !currentImmersion.closed,
                currentImmersion.pair == activePair,
                currentImmersion.mode == activeMode
            else { return }

            self.debounceTask = nil
            await self.runTranslation(
                for: targetText,
                immersion: currentImmersion,
                pair: activePair,
                mode: activeMode,
                token: token
            )
        }
    }

    private func runTranslation(
        for targetText: String,
        immersion: ConversationImmersion,
        pair: TranslationPair,
        mode: ImmersionMode,
        token: UUID
    ) async {
        if let cached = preview ?? preparedForSend,
            cached.originalText == targetText,
            cached.pair == pair,
            cached.mode == mode
        {
            preparedForSend = cached
            if LiveComposerLensPolicy.shouldDisplayPreview(
                originalText: targetText, translatedText: cached.displayText)
            {
                preview = cached
                phase = .immersed
            } else {
                preview = nil
                phase = .editing
            }
            return
        }

        phase = .translating
        let seedID = draftSeedID.uuidString
        let task = Task<LiveComposerPreview?, Never> { @MainActor [weak immersion] in
            guard let immersion else { return nil }
            return await immersion.translateDraftReadOnly(targetText, seedMessageID: seedID)
        }
        translationTask = Task {
            await withTaskCancellationHandler {
                _ = await task.value
            } onCancel: {
                task.cancel()
            }
        }
        let resolved = await task.value
        if requestToken == token {
            translationTask = nil
        }

        guard !Task.isCancelled,
            requestToken == token,
            text == targetText,
            isEligible,
            let currentImmersion = self.immersion,
            !currentImmersion.closed,
            currentImmersion.pair == pair,
            currentImmersion.mode == mode
        else { return }

        guard let resolved else {
            preview = nil
            phase = .editing
            return
        }

        preparedForSend = resolved
        if LiveComposerLensPolicy.shouldDisplayPreview(
            originalText: targetText, translatedText: resolved.displayText)
        {
            preview = resolved
            phase = .immersed
        } else {
            preview = nil
            phase = .editing
        }
    }
}

/// Single-surface rounded capsule input pairing the authentic `MessageEditor`
/// with a read-only immersed live translation view and isolated trailing speaker button.
struct LiveComposerLensInput: View {
    @Binding var text: String
    let placeholder: String
    @Binding var focus: Bool
    let maximumBytes: Int
    let rejected: () -> Void
    let controller: LiveComposerLensController
    let immersion: ConversationImmersion?
    let speech: SpeechPlayback?
    let speechScopeID: String
    var enabled: Bool = true
    var onStartVoiceTeleprompter: (() -> Void)? = nil
    var accessibilityIdentifier: String = "message-input"
    var minimumHeight: CGFloat = 46
    var cornerRadius: CGFloat = 23

    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase

    private var maxLines: Int {
        ComposerLayoutPolicy.maxEditorLines(
            verticalSizeClass: verticalSizeClass,
            isAccessibilitySize: typeSize.isAccessibilitySize,
            containerHeight: ComposerLayoutPolicy.currentWindowHeight()
        )
    }

    private var showLens: Bool { controller.lensVisible }
    private var showSpeaker: Bool { controller.canSpeak }
    private var showSayIt: Bool {
        guard showLens, let preview = controller.preview, onStartVoiceTeleprompter != nil else { return false }
        let direction = LiveComposerLensPolicy.resolveLensDirection(
            draftLanguage: preview.isReverseMeaningCheck ? preview.pair.target : preview.pair.source,
            knownLanguage: preview.pair.source,
            targetLanguage: preview.pair.target
        )
        return direction == .forwardToTarget
            && !preview.translation.practiceText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && LiveComposerLensPolicy.shouldPinVoiceTeleprompter(
                lensVisible: true,
                holdingVoiceCapture: true,
                direction: direction
            )
    }
    private var trailingAccessoryPadding: CGFloat {
        (showSpeaker ? 34 : 0) + (showSayIt ? 36 : 0)
    }

    private var editorHint: String? {
        guard showLens, let preview = controller.preview else { return nil }
        let direction = LiveComposerLensPolicy.resolveLensDirection(
            draftLanguage: preview.isReverseMeaningCheck ? preview.pair.target : preview.pair.source,
            knownLanguage: preview.pair.source,
            targetLanguage: preview.pair.target
        )
        return direction == .backTranslationMirror
            ? String(localized: "Meaning check: \(preview.displayText)")
            : String(localized: "Live translation: \(preview.displayText)")
    }

    var body: some View {
        ZStack(alignment: .topLeading) {
            MessageEditor(
                text: $text,
                placeholder: placeholder,
                focus: $focus,
                maximumBytes: maximumBytes,
                rejected: rejected,
                onSelectionChange: { range in
                    controller.handleSelectionChange(range, in: text)
                },
                onMarkedTextChange: { marked in
                    controller.handleMarkedTextChange(marked)
                },
                hideVisualText: showLens,
                accessibilityHintText: editorHint,
                accessibilityIdentifier: accessibilityIdentifier,
                contentInsets: UIEdgeInsets(
                    top: 12, left: 14, bottom: 12, right: 14 + trailingAccessoryPadding),
                minimumHeight: minimumHeight
            )
            .disabled(!enabled)
            .id(typeSize)

            if showLens, let preview = controller.preview {
                previewTextView(preview)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 12)
                    .padding(.trailing, trailingAccessoryPadding)
                    .frame(maxWidth: .infinity, alignment: .topLeading)
                    .accessibilityHidden(true)
                    .transition(.opacity)
            }
        }
        .frame(minHeight: minimumHeight)
        .background {
            ZStack {
                RoundedRectangle(cornerRadius: cornerRadius).fill(VipiDesign.surface)
                RoundedRectangle(cornerRadius: cornerRadius)
                    .fill(VipiDesign.practiceFill.opacity(showLens ? 0.12 : 0))
            }
        }
        .overlay {
            if showLens {
                Color.clear
                    .contentShape(RoundedRectangle(cornerRadius: cornerRadius))
                    .onTapGesture {
                        controller.revealOriginal(for: text)
                        focus = true
                    }
                    .onLongPressGesture(minimumDuration: 0.35) {
                        controller.revealOriginal(for: text)
                        focus = true
                    }
                    .accessibilityHidden(true)
            }
        }
        .overlay(
            RoundedRectangle(cornerRadius: cornerRadius).strokeBorder(
                focus ? VipiDesign.focus : VipiDesign.outline,
                lineWidth: focus ? 1.5 : 1)
        )
        .overlay(alignment: .bottomTrailing) {
            if showSpeaker || showSayIt {
                HStack(spacing: 0) {
                    if showSayIt, let onStartVoiceTeleprompter {
                        Button(action: onStartVoiceTeleprompter) {
                            Image(systemName: "mic.fill")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.practiceInk)
                                .frame(width: 32, height: 32)
                                .background(VipiDesign.practiceFill.opacity(0.28), in: Circle())
                                .frame(width: 40, height: 44)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityLabel(String(localized: "Read translation aloud as a voice note"))
                        .accessibilityIdentifier("composer-lens-say-it")
                    }
                    if showSpeaker {
                        speakerButton
                    }
                }
                .padding(.trailing, 2)
                .padding(.bottom, 1)
                .transition(.opacity)
            }
        }
        .animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade,
            value: showLens
        )
        .onAppear {
            controller.bind(
                immersion: immersion,
                speech: speech,
                speechScopeID: speechScopeID,
                enabled: enabled
            )
            controller.handleTextChange(text)
        }
        .onChange(of: text) { _, value in
            controller.handleTextChange(value)
        }
        .onChange(of: enabled) { _, isEnabled in
            controller.bind(
                immersion: immersion,
                speech: speech,
                speechScopeID: speechScopeID,
                enabled: isEnabled
            )
        }
        .onChange(of: immersion?.pair) { _, _ in
            controller.bind(
                immersion: immersion,
                speech: speech,
                speechScopeID: speechScopeID,
                enabled: enabled
            )
        }
        .onChange(of: immersion?.mode) { _, _ in
            controller.bind(
                immersion: immersion,
                speech: speech,
                speechScopeID: speechScopeID,
                enabled: enabled
            )
        }
        .onChange(of: immersion?.availability) { _, _ in
            Task { @MainActor in
                await controller.refreshPairReadiness()
            }
        }
        .onChange(of: immersion?.revision) { _, _ in
            Task { @MainActor in
                await controller.refreshPairReadiness()
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active {
                controller.pause()
            } else {
                Task { @MainActor in
                    await controller.refreshPairReadiness()
                }
            }
        }
    }

    @ViewBuilder
    private func previewTextView(_ preview: LiveComposerPreview) -> some View {
        if preview.mode == .incremental,
            !preview.isReverseMeaningCheck,
            let words = preview.translation.words,
            !words.isEmpty
        {
            let baseDirection = ImmersionBidi.baseWritingDirection(
                for: preview.translation.inputLanguage, text: preview.displayText, preferDominantLanguage: true)
            Text(
                Self.shallowAttributedText(
                    original: preview.translation.original,
                    words: words,
                    dominantLanguage: preview.translation.inputLanguage,
                    practiceLanguage: preview.translation.practiceLanguage,
                    showReadingGuide: preview.translation.readingState?.status == .available
                        || words.contains { !($0.reading ?? "").isEmpty },
                    typeSize: typeSize
                )
            )
            .lineSpacing(
                ArabicTypography.lineSpacing(
                    base: 1, for: preview.displayText, language: preview.translation.practiceLanguage)
            )
            .environment(\.layoutDirection, baseDirection == .rightToLeft ? .rightToLeft : .leftToRight)
            .lineLimit(maxLines)
            .fixedSize(horizontal: false, vertical: true)
        } else {
            let dominant =
                preview.isReverseMeaningCheck ? preview.pair.source : preview.translation.practiceLanguage
            let baseDirection = ImmersionBidi.baseWritingDirection(for: dominant, text: preview.displayText)
            Text(verbatim: preview.displayText)
                .font(
                    ArabicTypography.dynamicFont(
                        textStyle: .body, typeSize: typeSize, for: preview.displayText, language: dominant)
                )
                .lineSpacing(ArabicTypography.lineSpacing(base: 1, for: preview.displayText, language: dominant))
                .foregroundStyle(VipiDesign.practiceInk)
                .environment(\.layoutDirection, baseDirection == .rightToLeft ? .rightToLeft : .leftToRight)
                .lineLimit(maxLines)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private var speakerButton: some View {
        let speaking = controller.isSpeaking
        return Button {
            controller.toggleSpeech()
        } label: {
            Image(systemName: speaking ? "speaker.wave.2.fill" : "speaker.wave.2")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.practiceInk)
                .symbolEffect(.variableColor.iterative, isActive: speaking && !reduceMotion)
                .frame(width: 34, height: 34)
                .background(VipiDesign.practiceFill.opacity(speaking ? 0.45 : 0.28), in: Circle())
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(
            speaking
                ? String(localized: "Next pronunciation mode")
                : String(localized: "Listen to translation preview")
        )
        .accessibilityIdentifier("composer-lens-speak")
    }
}
