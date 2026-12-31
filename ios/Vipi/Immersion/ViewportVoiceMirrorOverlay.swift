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

    func viewportMirrorBottomAvoidance() -> some View {
        modifier(ViewportMirrorBottomAvoidanceModifier())
    }
}

private struct ViewportMirrorBottomAvoidanceModifier: ViewModifier {
    @State private var token = UUID()

    private func report(minY: CGFloat, windowHeight: CGFloat, safeBottom: CGFloat) {
        let usableBottom = max(0, windowHeight - safeBottom)
        let clearance = max(0, usableBottom - minY)
        ViewportVoiceMirrorController.shared.registerBottomClearance(id: token, height: clearance)
    }

    func body(content: Content) -> some View {
        content
            .onGeometryChange(for: CGFloat.self) { proxy in
                proxy.frame(in: .global).minY
            } action: { minY in
                let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
                let window = scene?.windows.first(where: \.isKeyWindow) ?? scene?.windows.first
                let windowH = window?.bounds.height ?? UIScreen.main.bounds.height
                let safeBottom = window?.safeAreaInsets.bottom ?? 0
                report(minY: minY, windowHeight: windowH, safeBottom: safeBottom)
            }
            .onDisappear {
                ViewportVoiceMirrorController.shared.unregisterBottomClearance(id: token)
            }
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

/// Zero-modal root overlay for the Global Triple-Tap Voice Practice flow.
/// Conversation composers (`FriendConversationComposer`, `GroupConversationComposer`) morph their
/// own bottom dock directly into `VoicePracticeBottomBar`; on non-composer screens (Photo Vision,
/// Reader, `2×` Grammar, `Plans`/`Media`), this host docks the exact same edge-to-edge living bar
/// cleanly flush against the bottom safe area (zero floating card, zero shadow).
struct ViewportVoiceMirrorHost: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var hostID = UUID()
    private let controller = ViewportVoiceMirrorController.shared

    var body: some View {
        let showFallbackBar = controller.isBottomBarVisible && !controller.hasComposerDock
        let expanded = controller.expandedMirrorHighlight
        ZStack(alignment: .bottom) {
            GlobalTripleTapWindowObserver()
                .frame(width: 0, height: 0)
                .allowsHitTesting(false)

            if showFallbackBar {
                VoicePracticeBottomBar(controller: controller, reduceMotion: reduceMotion)
                    .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
            }

            if let expanded {
                let entryFeedback: PronunciationV3Core.CoachFeedback? =
                    (expanded.learnerProsody == nil && expanded.feedback.wordStatuses.isEmpty)
                    ? nil
                    : expanded.feedback
                ProsodyMirrorPracticeSheet(
                    phraseText: expanded.match.matchedText,
                    targetLanguage: expanded.match.language,
                    loadReferenceAudio: controller.referenceLoader(for: expanded.candidateID) ?? {
                        throw NSError(domain: "ViewportVoiceMirror", code: 2)
                    },
                    onPracticed: { controller.practicedHandler(for: expanded.candidateID)?($0) },
                    initialCoachFeedback: entryFeedback,
                    initialLearnerProsody: expanded.learnerProsody,
                    previewIsRecording: controller.expandedMirrorPreviewRecording,
                    previewLiveLevel: controller.expandedMirrorPreviewLevel,
                    onClose: { controller.closeExpandedMirror() }
                )
                .transition(.opacity)
                .zIndex(10)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        .onAppear { controller.registerHost(hostID) }
        .onDisappear { controller.unregisterHost(hostID) }
        .animation(
            reduceMotion ? .easeInOut(duration: 0.18) : .spring(response: 0.28, dampingFraction: 0.86),
            value: showFallbackBar
        )
        .animation(
            reduceMotion ? VipiMotion.reducedFade : .easeOut(duration: 0.25),
            value: expanded != nil
        )
    }
}
