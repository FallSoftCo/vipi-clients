import SwiftUI
import UIKit
import VipiCore

/// Registers any visible target-language view into `ViewportVoiceMirrorController` so global
/// triple-tap matches spoken audio directly against whatever is currently on screen.
private struct ViewportSpeechCandidateModifier: ViewModifier {
    let id: String
    let text: String
    let language: String
    let readingHint: String?
    let ipaHint: String?
    let sourceKind: ViewportSpeechMatcherCore.SourceKind
    let hasReferenceAudio: Bool
    let onReplay: (@MainActor () -> Void)?
    let loadReferenceAudio: (@MainActor () async throws -> URL)?
    let onPracticed: (@MainActor (String) -> Void)?

    @State private var frame: CGRect = .zero
    @State private var visible = true

    private func sync() {
        guard visible, !frame.isEmpty, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            ViewportVoiceMirrorController.shared.unregisterCandidate(id: id)
            return
        }
        let screenHeight = max(1.0, Double(UIScreen.main.bounds.height))
        let centerY = max(0.0, min(1.0, Double(frame.midY) / screenHeight))
        ViewportVoiceMirrorController.shared.registerCandidate(
            RegisteredViewportItem(
                candidate: .init(
                    id: id, text: text, language: language, centerYNormalized: centerY,
                    readingHint: readingHint, ipaHint: ipaHint,
                    hasReferenceAudio: hasReferenceAudio, sourceKind: sourceKind
                ),
                onReplay: onReplay,
                loadReferenceAudio: loadReferenceAudio,
                onPracticed: onPracticed
            )
        )
    }

    func body(content: Content) -> some View {
        content
            .onGeometryChange(for: CGRect.self) {
                $0.frame(in: .global)
            } action: { rect in
                frame = rect
                sync()
            }
            .onScrollVisibilityChange(threshold: 0.1) { isVisible in
                visible = isVisible
                sync()
            }
            .onAppear { sync() }
            .onDisappear { ViewportVoiceMirrorController.shared.unregisterCandidate(id: id) }
    }
}

extension View {
    func viewportSpeechCandidate(
        id: String,
        text: String,
        language: String,
        readingHint: String? = nil,
        ipaHint: String? = nil,
        sourceKind: ViewportSpeechMatcherCore.SourceKind = .chatBubble,
        hasReferenceAudio: Bool = false,
        onReplay: (@MainActor () -> Void)? = nil,
        loadReferenceAudio: (@MainActor () async throws -> URL)? = nil,
        onPracticed: (@MainActor (String) -> Void)? = nil
    ) -> some View {
        modifier(
            ViewportSpeechCandidateModifier(
                id: id, text: text, language: language, readingHint: readingHint, ipaHint: ipaHint,
                sourceKind: sourceKind, hasReferenceAudio: hasReferenceAudio,
                onReplay: onReplay, loadReferenceAudio: loadReferenceAudio, onPracticed: onPracticed
            )
        )
    }
}

/// Window-level non-blocking global triple-tap observer (works across chats, Photo Vision, Reader,
/// `2×` Grammar, `LiveComposerLens`, and Floor `-1 "Me"` while ignoring controls and editable inputs).
struct GlobalTripleTapWindowObserver: UIViewRepresentable {
    func makeUIView(context: Context) -> ObserverView { ObserverView() }
    func updateUIView(_ uiView: ObserverView, context: Context) {}
    static func dismantleUIView(_ uiView: ObserverView, coordinator: ()) { uiView.detach() }

    @MainActor final class ObserverView: UIView, UIGestureRecognizerDelegate {
        private weak var installedWindow: UIWindow?
        private lazy var triple: UITapGestureRecognizer = {
            let g = UITapGestureRecognizer(target: self, action: #selector(handleTripleTap(_:)))
            g.numberOfTapsRequired = 3
            g.cancelsTouchesInView = false
            g.delaysTouchesBegan = false
            g.delaysTouchesEnded = false
            g.delegate = self
            return g
        }()

        init() {
            super.init(frame: .zero)
            isUserInteractionEnabled = false
        }
        required init?(coder: NSCoder) { fatalError("Not a storyboard view") }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            detach()
            guard let window else { return }
            window.addGestureRecognizer(triple)
            installedWindow = window
        }

        func detach() {
            installedWindow?.removeGestureRecognizer(triple)
            installedWindow = nil
        }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard !UIAccessibility.isVoiceOverRunning else { return false }
            var cursor = touch.view
            while let candidate = cursor {
                if candidate is UIControl
                    || candidate is UINavigationBar
                    || candidate is UIToolbar
                    || (candidate as? UITextView)?.isEditable == true
                    || candidate is UITextField
                {
                    return false
                }
                cursor = candidate.superview
            }
            return true
        }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer
        ) -> Bool {
            true
        }

        @objc private func handleTripleTap(_ gesture: UITapGestureRecognizer) {
            guard gesture.state == .ended, let window else { return }
            let pt = gesture.location(in: window)
            let h = max(1.0, Double(window.bounds.height))
            VipiHaptics.scriptSwitchDoubleTap()
            ViewportVoiceMirrorController.shared.toggleFromTripleTap(anchorYNormalized: Double(pt.y) / h)
        }
    }
}

/// Zero-modal root overlay for the Global Triple-Tap Viewport Voice Mirror.
struct ViewportVoiceMirrorHost: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    private let controller = ViewportVoiceMirrorController.shared

    var body: some View {
        let isVisible =
            controller.phase != .idle
            || controller.activeHighlight != nil
            || controller.statusNotice != nil
        ZStack(alignment: .bottom) {
            GlobalTripleTapWindowObserver()
                .frame(width: 0, height: 0)
                .allowsHitTesting(false)

            if controller.phase != .idle {
                ViewportBreathingRimView(rms: controller.liveRms, reduceMotion: reduceMotion)
                    .allowsHitTesting(false)
                    .transition(.opacity)
            }

            if isVisible {
                ViewportFloatingWhisperPill(
                    phase: controller.phase,
                    rms: controller.liveRms,
                    highlight: controller.activeHighlight,
                    notice: controller.statusNotice,
                    reduceMotion: reduceMotion,
                    onReplay: { controller.replayActiveHighlight() },
                    onExpandMirror: {
                        if let highlight = controller.activeHighlight {
                            controller.openExpandedMirror(highlight)
                        }
                    },
                    onClose: { controller.dismissAll() }
                )
                .padding(.horizontal, 16)
                .padding(.bottom, 14)
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        .onDisappear { controller.stopListening(clearHighlight: false) }
        .animation(reduceMotion ? .easeInOut(duration: 0.18) : VipiMotion.snappy, value: isVisible)
        .sheet(
            isPresented: Binding(
                get: { controller.expandedMirrorHighlight != nil },
                set: { if !$0 { controller.closeExpandedMirror() } }
            )
        ) {
            if let expanded = controller.expandedMirrorHighlight {
                ProsodyMirrorPracticeSheet(
                    phraseText: expanded.match.matchedText,
                    targetLanguage: expanded.match.language,
                    loadReferenceAudio: controller.referenceLoader(for: expanded.candidateID) ?? {
                        throw NSError(domain: "ViewportVoiceMirror", code: 2)
                    },
                    onPracticed: { controller.practicedHandler(for: expanded.candidateID)?($0) },
                    initialCoachFeedback: expanded.feedback,
                    initialLearnerProsody: expanded.learnerProsody
                )
            }
        }
    }
}

private struct ViewportBreathingRimView: View {
    let rms: Float
    let reduceMotion: Bool
    @State private var expandedBreath = false

    var body: some View {
        let baseAlpha = expandedBreath ? 0.42 : 0.22
        let alpha = min(0.62, max(0.18, baseAlpha + Double(rms) * 0.26))
        LinearGradient(
            colors: [.clear, VipiDesign.accent.opacity(alpha * 0.55), VipiDesign.accent.opacity(alpha)],
            startPoint: .top,
            endPoint: .bottom
        )
        .frame(height: 92)
        .ignoresSafeArea(edges: .bottom)
        .onAppear {
            guard !reduceMotion else { return }
            withAnimation(.easeInOut(duration: 1.8).repeatForever(autoreverses: true)) {
                expandedBreath = true
            }
        }
    }
}

private struct ViewportFloatingWhisperPill: View {
    let phase: ViewportMirrorPhase
    let rms: Float
    let highlight: ViewportActiveHighlight?
    let notice: String?
    let reduceMotion: Bool
    let onReplay: () -> Void
    let onExpandMirror: () -> Void
    let onClose: () -> Void

    private var accentDot: Color {
        switch highlight?.feedback.tone {
        case .polishOne: Color(red: 0.85, green: 0.54, blue: 0.17)
        case .retryQuiet: VipiDesign.secondary
        default: Color(red: 0.30, green: 0.60, blue: 0.42)
        }
    }

    var body: some View {
        Group {
            if let highlight {
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 8) {
                        Circle().fill(accentDot).frame(width: 9, height: 9)
                        Text(primaryLine)
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(2)
                            .minimumScaleFactor(0.92)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        closeButton
                    }
                    HStack(alignment: .center, spacing: 8) {
                        Text(verbatim: Self.wordSafePhrase(highlight.match.matchedText))
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(2)
                            .lineSpacing(2)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        if highlight.hasReplay {
                            Button(action: onReplay) {
                                Image(systemName: "speaker.wave.2")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(VipiDesign.ink)
                                    .frame(width: 34, height: 34)
                                    .background(VipiDesign.canvas, in: Circle())
                            }
                            .buttonStyle(VipiPressStyle())
                            .accessibilityLabel(String(localized: "Listen"))
                        }
                        Button(action: onExpandMirror) {
                            HStack(spacing: 4) {
                                Image(systemName: "waveform")
                                    .font(.caption2.weight(.semibold))
                                Text(String(localized: "Mirror"))
                                    .font(.caption.weight(.semibold))
                            }
                            .foregroundStyle(VipiDesign.accent)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(VipiDesign.accent.opacity(0.13), in: Capsule())
                        }
                        .buttonStyle(VipiPressStyle())
                    }
                    .padding(.leading, 17)
                }
                .padding(.vertical, 12)
            } else {
                HStack(spacing: 10) {
                    LiveInkWaveView(rms: rms, reduceMotion: reduceMotion)
                    Text(primaryLine)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(2)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    closeButton
                }
                .padding(.vertical, 10)
            }
        }
        .padding(.horizontal, 14)
        .frame(maxWidth: 420)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 26, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 26, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .shadow(color: .black.opacity(0.12), radius: 14, y: 5)
        .accessibilityIdentifier("viewport-voice-mirror-pill")
    }

    private var closeButton: some View {
        Button(action: onClose) {
            Image(systemName: "xmark")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
                .frame(width: 30, height: 30)
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(String(localized: "Close"))
    }

    static func wordSafePhrase(_ raw: String, maxChars: Int = 56) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.count > maxChars else { return trimmed }
        let limitIdx = trimmed.index(trimmed.startIndex, offsetBy: maxChars)
        let prefix = trimmed[..<limitIdx]
        if let lastSpace = prefix.lastIndex(where: \.isWhitespace) {
            return String(prefix[..<lastSpace]).trimmingCharacters(in: .whitespacesAndNewlines) + "…"
        }
        return String(prefix) + "…"
    }

    private var primaryLine: String {
        if let notice { return notice }
        if let highlight { return Self.coachTipLine(highlight.feedback) }
        return phase == .analyzing
            ? String(localized: "Listening…")
            : String(localized: "Say anything on screen")
    }

    static func coachTipLine(_ feedback: PronunciationV3Core.CoachFeedback) -> String {
        let word = feedback.focusWordText ?? ""
        switch feedback.tipKind {
        case .clearNativeEar: return String(localized: "Clear to a native ear")
        case .naturalRhythm: return String(localized: "Natural rhythm")
        case .glottalCreakAdd:
            return String(format: String(localized: "Add a brief glottal break on %@"), word)
        case .glottalCreakSoften, .toneContour:
            return String(format: String(localized: "Match the melody on %@"), word)
        case .lengthHold:
            return String(format: String(localized: "Hold the sound in %@ a beat longer"), word)
        case .soundContrast:
            return String(format: String(localized: "One sound to polish in %@"), word)
        case .speakCloser:
            return String(localized: "Speak a little closer to try again")
        }
    }
}

private struct LiveInkWaveView: View {
    let rms: Float
    let reduceMotion: Bool

    var body: some View {
        TimelineView(.animation(paused: reduceMotion)) { timeline in
            let t = reduceMotion ? 0.0 : timeline.date.timeIntervalSinceReferenceDate * 5.2
            HStack(spacing: 3) {
                ForEach(0..<5, id: \.self) { idx in
                    let wave = 0.28 + 0.24 * sin(t + Double(idx) * 0.9)
                    let frac = min(1.0, max(0.22, wave + Double(rms) * (0.65 - Double(abs(idx - 2)) * 0.1)))
                    Capsule()
                        .fill(VipiDesign.accent)
                        .frame(width: 3, height: CGFloat(18.0 * frac))
                }
            }
            .frame(width: 28, height: 18)
        }
    }
}
