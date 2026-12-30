import SwiftUI
import VipiCore

/// Cross-surface 2-finger pinch-to-zoom modifier for inline and full-screen offline grammar breakdowns
/// semantic zoom via `MagnifyGesture` as a `.simultaneousGesture`, keeping 1-finger scroll,
/// swipe-to-reply, tap-to-speak, reaction-chip tap, and general hold-to-reveal untouched.
struct GrammarPinchZoomModifier: ViewModifier {
    private struct PinchGestureState: Equatable {
        var magnification: CGFloat = 1.0
        var isActive = false
    }

    let level: GrammarZoomLevel
    let isAvailable: Bool
    let onExpandInline: () -> Void
    let onExpandFull: () -> Void
    let onCollapseInline: () -> Void
    var onCollapseFull: (() -> Void)? = nil
    var onPinchActiveChanged: ((Bool) -> Void)? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @GestureState private var pinchState = PinchGestureState()
    @State private var gestureStartLevel: GrammarZoomLevel?
    @State private var effectiveLevel: GrammarZoomLevel?
    @State private var preparedHaptics = false

    private var canZoom: Bool {
        isAvailable || level != .resting
    }

    private var previewScale: CGFloat {
        guard canZoom else { return 1.0 }
        let activeLevel = effectiveLevel ?? level
        return CGFloat(
            GrammarPinchZoomPolicy.previewScale(
                for: Double(pinchState.magnification),
                current: activeLevel,
                reduceMotion: reduceMotion
            )
        )
    }

    private var pinchGesture: some Gesture {
        MagnifyGesture(minimumScaleDelta: GrammarPinchZoomPolicy.minimumScaleDelta)
            .updating($pinchState) { value, state, _ in
                state = PinchGestureState(magnification: value.magnification, isActive: true)
            }
            .onChanged { value in
                handlePinchChanged(value.magnification)
            }
            .onEnded { value in
                handlePinchEnded(value.magnification)
            }
    }

    func body(content: Content) -> some View {
        let scaled =
            content
            .scaleEffect(previewScale)
            .animation(
                reduceMotion
                    ? nil
                    : (pinchState.isActive
                        ? .interactiveSpring(response: 0.16, dampingFraction: 0.90)
                        : VipiMotion.snappy),
                value: previewScale
            )
            .simultaneousGesture(pinchGesture, isEnabled: canZoom)
            .onChange(of: pinchState.isActive) { _, isActive in
                onPinchActiveChanged?(isActive)
                if !isActive {
                    resetGestureSession()
                }
            }
            .accessibilityActions {
                if canZoom {
                    switch level {
                    case .resting:
                        Button(String(localized: "Grammar breakdown")) {
                            triggerTransition(from: level, to: .inlineGloss)
                        }
                    case .inlineGloss:
                        Button(String(localized: "Open full grammar breakdown")) {
                            triggerTransition(from: level, to: .fullSheet)
                        }
                        Button(String(localized: "Close grammar breakdown")) {
                            triggerTransition(from: level, to: .resting)
                        }
                    case .fullSheet:
                        Button(String(localized: "Close grammar breakdown")) {
                            triggerTransition(from: level, to: .inlineGloss)
                        }
                    }
                }
            }

        scaled
    }

    private func handlePinchChanged(_ magnification: CGFloat) {
        if !preparedHaptics {
            VipiHaptics.prepareGrammarZoom()
            preparedHaptics = true
        }
        let start = gestureStartLevel ?? level
        let current = effectiveLevel ?? level
        if gestureStartLevel == nil {
            gestureStartLevel = start
            effectiveLevel = current
        }
        if let next = GrammarPinchZoomPolicy.evaluateTransition(
            from: start,
            currentLevel: current,
            magnification: Double(magnification),
            isAvailable: isAvailable
        ) {
            effectiveLevel = next
            triggerTransition(from: current, to: next)
        }
    }

    private func handlePinchEnded(_ magnification: CGFloat) {
        let start = gestureStartLevel ?? level
        let current = effectiveLevel ?? level
        if let next = GrammarPinchZoomPolicy.evaluateTransition(
            from: start,
            currentLevel: current,
            magnification: Double(magnification),
            isAvailable: isAvailable
        ) {
            triggerTransition(from: current, to: next)
        }
        resetGestureSession()
    }

    private func resetGestureSession() {
        gestureStartLevel = nil
        effectiveLevel = nil
        preparedHaptics = false
    }

    private func triggerTransition(from previous: GrammarZoomLevel, to next: GrammarZoomLevel) {
        let animation = next == .fullSheet ? VipiMotion.smooth : VipiMotion.snappy
        switch (previous, next) {
        case (_, .fullSheet):
            VipiHaptics.grammarZoomFull()
            withVipiAnimation(animation, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                onExpandFull()
            }
        case (.fullSheet, .inlineGloss):
            VipiHaptics.grammarZoomStep()
            withVipiAnimation(animation, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                (onCollapseFull ?? onCollapseInline)()
            }
        case (_, .inlineGloss):
            VipiHaptics.grammarZoomStep()
            withVipiAnimation(animation, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                onExpandInline()
            }
        case (_, .resting):
            VipiHaptics.grammarZoomStep()
            withVipiAnimation(animation, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                onCollapseInline()
            }
        }
    }
}

extension View {
    func grammarPinchZoom(
        level: GrammarZoomLevel,
        isAvailable: Bool,
        onExpandInline: @escaping () -> Void,
        onExpandFull: @escaping () -> Void,
        onCollapseInline: @escaping () -> Void,
        onCollapseFull: (() -> Void)? = nil,
        onPinchActiveChanged: ((Bool) -> Void)? = nil
    ) -> some View {
        modifier(
            GrammarPinchZoomModifier(
                level: level,
                isAvailable: isAvailable,
                onExpandInline: onExpandInline,
                onExpandFull: onExpandFull,
                onCollapseInline: onCollapseInline,
                onCollapseFull: onCollapseFull,
                onPinchActiveChanged: onPinchActiveChanged
            )
        )
    }
}
