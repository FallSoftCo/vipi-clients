import SwiftUI
import UIKit
import VipiCore

/// Actual full-message renderer. All available faces share one measured native
/// TextKit box, so hold/release/script changes do not move rows or scroll anchors.
struct ImmersionBubble: View {
    let result: ImmersionPresentation
    var speech: SpeechPlayback?
    var sourceLanguage = "en"
    var targetLanguage = "es"
    var messageID = "onboarding-example"
    var interactionPaused = false
    var fullReading: String? = nil
    var readingUnavailable = false
    var readingCanRetry = false
    var readingRetryPending = false
    var onReadingRetry: (() -> Void)? = nil
    var embedded = false
    var metadata: AnyView? = nil
    var accessibilityMessageContext: String? = nil
    var onVoiceHelp: (() -> Void)? = nil
    var originalMessage: String? = nil
    var inputLanguage: String? = nil
    var meaningText: String? = nil
    var onToggleLanguage: (() -> Void)? = nil
    var onReport: (() -> Void)? = nil
    var reading: ChatReadingState? = nil
    var identity: ImmersionRequestIdentity? = nil
    var incremental = false
    var familiarWordIDs: Set<Int> = []
    var readingsGraduated = false
    var transitionFace: ImmersionTextFace?
    @State private var localReading = ChatReadingState()
    @State private var playbackAlignment: [FullSentenceReadings.Alignment] = []
    @State private var textViewAnchor = ImmersionTextViewAnchor()
    @State private var activePhraseHighlight: (anchorWordID: Int, wordIDs: Set<Int>, spokenText: String)?
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.vipiOutgoingMessage) private var outgoingMessage
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
    @Environment(\.layoutDirection) private var layoutDirection
    private var controls: ChatReadingState { reading ?? localReading }
    private var binding: ImmersionRequestIdentity {
        identity
            ?? .init(
                messageID: messageID, text: originalMessage ?? result.original, source: sourceLanguage,
                target: targetLanguage, inputLanguage: inputLanguage,
                generation: UUID(uuidString: "00000000-0000-0000-0000-000000000000")!)
    }
    private var practice: String { result.translation ?? result.original }
    private var meaning: String { meaningText ?? result.original }
    private var faces: [String] {
        (meaning == result.original ? [result.original, practice] : [result.original, meaning, practice])
            + (fullReading.map { [$0] } ?? [])
    }
    private var showNativeFullMessage: Bool {
        readingsGraduated ? !controls.nativeScript : controls.nativeScript
    }
    private func showsNativeScript(forWordID id: Int) -> Bool {
        familiarWordIDs.contains(id) ? !controls.nativeScript : controls.nativeScript
    }
    private var displayed: String {
        if controls.showingMeaning { return meaning }
        return showNativeFullMessage ? practice : (fullReading ?? practice)
    }
    private func play(start: Bool) -> Bool {
        guard scenePhase == .active, let speech else { return false }
        let span = playbackSpans
        guard !span.isEmpty else { return true }
        if speech.state == .unavailable {
            onVoiceHelp?()
            return true
        }
        guard speech.state != .preparing else { return false }
        _ = ImmersionQuotaCoordinator.active?.recordExemptInteraction(.audioPlaybackTap)
        activePhraseHighlight = nil
        if start {
            speech.start(message: messageID, spans: span, pauseBetweenSpans: incremental, face: transitionFace)
        } else {
            speech.cycleTap(message: messageID, spans: span, pauseBetweenSpans: incremental, face: transitionFace)
        }
        return true
    }
    private var playbackSpans: [(text: String, language: String)] {
        if !incremental { return [(practice, targetLanguage)] }
        // Preserve natural adjacent target phrases; pause only across source
        // words omitted from practice speech.
        var spans: [(text: String, language: String)] = [], end: Int?
        let source = result.original as NSString
        for word in result.spans {
            let gap = end.map { NSRange(location: $0, length: max(0, word.range.location - $0)) }
            if let gap, NSMaxRange(gap) <= source.length,
                source.substring(with: gap).allSatisfy({ $0.isWhitespace || $0.isPunctuation }), !spans.isEmpty
            {
                spans[spans.count - 1].text += source.substring(with: gap) + word.translated
            } else {
                spans.append((word.translated, targetLanguage))
            }
            end = NSMaxRange(word.range)
        }
        if spans.isEmpty,
            SpeechChunks.wordRanges(result.original, language: targetLanguage).count == 1
        {
            return [(result.original, targetLanguage)]
        }
        return spans
    }
    private var playing: SpeechPlayback.ActiveWord? {
        guard !controls.showingMeaning, speech?.activeMessage == messageID,
            speech?.matchesDisplayedFace(transitionFace) == true
        else { return nil }
        return speech?.activeWord
    }
    private func wordAudio(for id: Int) -> DisplayedPracticeAudio? {
        guard incremental, !controls.showingMeaning else { return nil }
        return Self.resolvePracticeWordAudio(
            result: result,
            wordID: id,
            targetLanguage: targetLanguage,
            face: transitionFace
        )
    }

    static func resolvePracticeWordAudio(
        result: ImmersionPresentation,
        wordID: Int,
        targetLanguage: String,
        face: ImmersionTextFace? = nil
    ) -> DisplayedPracticeAudio? {
        guard let word = result.spans.first(where: { $0.id == wordID }) else { return nil }
        let groups = contiguousPracticeGroups(for: result)
        if let group = groups.first(where: { $0.words.contains(where: { $0.id == wordID }) }),
            group.words.count >= 2,
            StudioPhrasesStore.isEligiblePhrase(group.joinedText, language: targetLanguage),
            let anchorID = group.words.first?.id
        {
            return DisplayedPracticeAudio(
                face: face,
                spans: [(group.joinedText, targetLanguage)],
                incremental: true,
                wordID: anchorID,
                phraseWordIDs: Set(group.words.map(\.id)),
                phraseSpokenText: group.joinedText
            )
        }
        return DisplayedPracticeAudio(
            face: face, spans: [(word.translated, targetLanguage)], incremental: true, wordID: wordID)
    }

    private static func contiguousPracticeGroups(
        for result: ImmersionPresentation
    ) -> [(words: [ImmersionSpan], joinedText: String)] {
        var groups: [(words: [ImmersionSpan], joinedText: String)] = []
        var prevEnd: Int?
        let source = result.original as NSString
        for span in result.spans {
            let gap = prevEnd.map { NSRange(location: $0, length: max(0, span.range.location - $0)) }
            if let gap, NSMaxRange(gap) <= source.length, !groups.isEmpty {
                let gapText = source.substring(with: gap)
                if StudioPhraseResolver.isPurePhraseConnectorGap(gapText) {
                    groups[groups.count - 1].words.append(span)
                    groups[groups.count - 1].joinedText += gapText + span.translated
                    prevEnd = NSMaxRange(span.range)
                    continue
                }
            }
            groups.append((words: [span], joinedText: span.translated))
            prevEnd = NSMaxRange(span.range)
        }
        return groups
    }

    private func playWordAudio(_ audio: DisplayedPracticeAudio) -> Bool {
        guard scenePhase == .active, let speech else { return false }
        if speech.state == .unavailable {
            onVoiceHelp?()
            return true
        }
        guard speech.state != .preparing else { return false }
        _ = ImmersionQuotaCoordinator.active?.recordExemptInteraction(.pronunciationTap)
        if let anchorID = audio.wordID, let phraseIDs = audio.phraseWordIDs, let spokenText = audio.phraseSpokenText {
            activePhraseHighlight = (anchorWordID: anchorID, wordIDs: phraseIDs, spokenText: spokenText)
        } else {
            activePhraseHighlight = nil
        }
        speech.cycleTap(
            message: messageID, spans: audio.spans, pauseBetweenSpans: false, face: transitionFace, wordID: audio.wordID
        )
        return true
    }
    private var hasAlternateScript: Bool { fullReading.map { !$0.isEmpty && $0 != practice } ?? false }
    private func register() {
        let spans = playbackSpans
        let multiWordShallow = incremental && result.spans.count >= 2
        let wordLookup: ((CGPoint) -> DisplayedPracticeAudio?)? =
            multiWordShallow
            ? { windowPoint in
                guard let id = textViewAnchor.textView?.wordID(atWindowPoint: windowPoint) else { return nil }
                return wordAudio(for: id)
            }
            : nil
        let wordActivator: ((DisplayedPracticeAudio) -> Bool)? =
            multiWordShallow ? { audio in playWordAudio(audio) } : nil
        controls.register(
            .init(
                identity: binding, frame: textViewAnchor.frame, activate: play, hasAlternateScript: hasAlternateScript,
                onToggleLanguage: hasAlternateScript ? nil : onToggleLanguage,
                audio: .init(face: transitionFace, spans: spans, incremental: incremental),
                visibleTranslation: textViewAnchor.visibleInScroll
                    && (incremental
                        ? result.spans.contains { $0.original != $0.translated }
                        : (practice != result.original || meaning != result.original)),
                wordAtPoint: wordLookup,
                activateWord: wordActivator
            ))
        if textViewAnchor.visibleInScroll, scenePhase == .active,
            result.translation != nil || incremental, !spans.isEmpty
        {
            speech?.prewarm(message: messageID, spans: spans, pauseBetweenSpans: incremental)
        }
    }
    private var native: StableImmersionText {
        let revealed = controls.showingMeaning ? Set(result.spans.map(\.id)) : Set<Int>()
        var view = StableImmersionText(
            result: incremental ? result : .sourceOnly(original: displayed, target: targetLanguage),
            revealed: revealed, script: incremental ? controls.nativeScript : true,
            onWord: { id in
                guard let audio = wordAudio(for: id) else { return }
                controls.activateWord(binding, audio: audio) {
                    _ = playWordAudio(audio)
                }
            },
            textViewAnchor: textViewAnchor)
        view.transitionFace = transitionFace
        view.fitsContentWidth = embedded
        view.reservedSentences = incremental ? [] : faces
        view.sentenceIdentity = String(describing: binding) + "|" + faces.joined(separator: "\u{0}")
        view.incremental = incremental
        view.baseLanguage =
            (incremental || controls.showingMeaning)
            ? (inputLanguage ?? sourceLanguage)
            : (showNativeFullMessage ? targetLanguage : nil)
        view.practiceLanguage = targetLanguage
        view.familiarWordIDs = familiarWordIDs
        if let word = playing {
            if incremental {
                // Map the PCM marker through the exact practice speech spans
                // and the immutable replacement. Highlight the whole native word.
                let selected = speech?.activePracticeWordID
                let phraseGroup = activePhraseHighlight.flatMap { state in
                    selected == state.anchorWordID ? state : nil
                }
                let words = result.spans.filter { span in
                    if let phraseGroup { return phraseGroup.wordIDs.contains(span.id) }
                    return selected == nil || selected == span.id
                }
                let spoken: NSString
                if let phraseGroup {
                    spoken = phraseGroup.spokenText as NSString
                } else {
                    spoken =
                        (selected == nil ? playbackSpans.map(\.text) : words.map(\.translated)).joined() as NSString
                }
                var cursor = 0
                for span in words {
                    let found = spoken.range(
                        of: span.translated, options: .literal,
                        range: NSRange(location: cursor, length: spoken.length - cursor))
                    guard found.location != NSNotFound else { break }
                    cursor = NSMaxRange(found)
                    guard NSIntersectionRange(found, word.range).length > 0 else { continue }
                    let native = NSIntersectionRange(found, word.range)
                    let local = NSRange(location: native.location - found.location, length: native.length)
                    let face = showsNativeScript(forWordID: span.id) ? span.translated : span.displayedTarget
                    view.playingWordRange = FullSentenceReadings.displayedRange(
                        local, text: span.translated, reading: face,
                        alignment: FullSentenceReadings.alignment(
                            text: span.translated, reading: face, language: targetLanguage))
                    if view.playingWordRange != nil { view.playingWordID = span.id }
                    break
                }
            } else {
                view.playingRange = FullSentenceReadings.displayedRange(
                    word.range, text: practice, reading: displayed, alignment: playbackAlignment)
            }
        }
        view.onPlayMessage = { controls.activate(binding) }
        view.onMeaning = { controls.toggleMeaning() }
        view.showingMeaning = controls.showingMeaning
        if hasAlternateScript {
            view.onScript = { controls.toggleScript() }
        } else if let onToggleLanguage {
            view.onToggleLanguage = onToggleLanguage
        }
        view.showingNativeScript = incremental ? controls.nativeScript : showNativeFullMessage
        view.accessibilityMessageContext = accessibilityMessageContext
        view.originalForCopy = originalMessage ?? result.original
        view.onReport = onReport
        return view
    }
    @ViewBuilder private var bodyContent: some View {
        VStack(alignment: .leading, spacing: 4) {
            native
            if readingUnavailable {
                let retryable = readingCanRetry && onReadingRetry != nil
                let notice =
                    String(localized: "Reading guide unavailable.")
                    + (retryable ? " " + String(localized: "Try again") : "")
                InertTextReservation(text: notice, minimumHeight: retryable ? 44 : 0)
                    .overlay(alignment: .topLeading) {
                        if !controls.showingMeaning && !controls.nativeScript {
                            Group {
                                if retryable, let onReadingRetry {
                                    Button(action: onReadingRetry) {
                                        (Text("Reading guide unavailable.") + Text(" ") + Text("Try again"))
                                            .frame(minHeight: 44, alignment: .leading).contentShape(Rectangle())
                                    }.buttonStyle(.plain).disabled(readingRetryPending)
                                } else {
                                    Text("Reading guide unavailable.")
                                }
                            }
                            .font(.subheadline).foregroundStyle(VipiDesign.messageSecondary(outgoingMessage))
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .accessibilityIdentifier("message-reading-unavailable")
                        }
                    }
            }
        }
    }

    @ViewBuilder private var columnContainer: some View {
        if let metadata {
            BubbleFooterColumnLayout(outgoing: outgoingMessage, spacing: 4) {
                bodyContent
                metadata
            }
        } else {
            bodyContent
        }
    }

    private var isBubblePressed: Bool {
        !embedded && controls.pressedMessageID == messageID
    }

    private var pressOverlayOpacity: Double {
        guard isBubblePressed else { return 0 }
        return outgoingMessage ? 0.08 : 0.06
    }

    private var mirrorAccentColor: Color? {
        guard let active = ViewportVoiceMirrorController.shared.activeHighlight,
            active.candidateID == messageID
        else { return nil }
        switch active.feedback.tone {
        case .polishOne: return Color(red: 0.85, green: 0.54, blue: 0.17)
        case .clear: return Color(red: 0.30, green: 0.60, blue: 0.42)
        case .retryQuiet: return nil
        }
    }

    private var styledBubble: some View {
        columnContainer
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, embedded ? 12 : 15)
            .padding(.top, embedded ? 9 : 12)
            .padding(.bottom, metadata == nil ? 2 : 10)
            .background(embedded ? Color.clear : VipiDesign.surface, in: RoundedRectangle(cornerRadius: 18))
            .overlay {
                if !embedded {
                    RoundedRectangle(cornerRadius: 18)
                        .fill(VipiDesign.focus.opacity(pressOverlayOpacity))
                        .allowsHitTesting(false)
                }
            }
            .overlay {
                if let mirrorAccentColor {
                    RoundedRectangle(cornerRadius: 18)
                        .fill(mirrorAccentColor.opacity(0.11))
                        .overlay(
                            RoundedRectangle(cornerRadius: 18)
                                .strokeBorder(mirrorAccentColor.opacity(0.75), lineWidth: 1.5)
                        )
                        .allowsHitTesting(false)
                }
            }
            .animation(reduceMotion || voiceOver ? nil : VipiMotion.inkCrossfade, value: transitionFace)
    }

    var body: some View {
        styledBubble
            .viewportSpeechCandidate(
                id: messageID,
                text: practice,
                language: targetLanguage,
                readingHint: fullReading,
                onReplay: { _ = play(start: true) }
            )
            .onGeometryChange(for: CGRect.self) {
                $0.frame(in: .global)
            } action: {
                textViewAnchor.frame = $0
                register()
            }
            .scaleEffect(isBubblePressed && !reduceMotion ? 0.985 : 1.0)
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isBubblePressed)
            .onScrollVisibilityChange(threshold: 0.1) { visible in
                textViewAnchor.visibleInScroll = visible
                register()
            }
            .onAppear { register() }
            .task(id: practice + "\u{0}" + displayed + "\u{0}" + targetLanguage) {
                let text = practice, face = displayed, language = targetLanguage
                let value = await Task.detached {
                    FullSentenceReadings.alignment(text: text, reading: face, language: language)
                }.value
                guard !Task.isCancelled else { return }
                playbackAlignment = value
            }
            .onChange(of: controls.showingMeaning) { _, meaning in if meaning { speech?.stop() } }
            .onChange(of: binding) { old, _ in
                controls.remove(old)
                register()
            }
            .onChange(of: transitionFace) { register() }
            .onChange(of: result) { register() }
            .onChange(of: fullReading) { register() }
            .onChange(of: speech?.state) { register() }
            .onChange(of: interactionPaused) { _, paused in if !paused { register() } }
            .onDisappear { controls.remove(binding) }
            .onChange(of: scenePhase) { _, phase in
                if phase != .active {
                    controls.cancelInteractions()
                    if speech?.activeMessage == messageID && speech?.autoplayOwned != true { speech?.stop() }
                }
            }
            .background { if reading == nil { ChatReadingGestureSurface(reading: localReading) } }
    }
}
