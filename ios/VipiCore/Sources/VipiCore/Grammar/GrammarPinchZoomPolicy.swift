import Foundation

/// Pure, deterministic state machine for the `0× ↔ 1× ↔ 2×` Grammar Lab 2-finger pinch gesture.
///
/// Thresholds provide deliberate deadzones and same-gesture hysteresis so resting chat scroll,
/// light touch jitter, and continuous deep pinches never flicker between zoom tiers.
public enum GrammarPinchZoomPolicy {
    public static let minimumScaleDelta: Double = 0.04

    // Expansion thresholds
    public static let restingToInlineMagnification: Double = 1.15
    public static let restingToFullMagnification: Double = 1.55
    public static let inlineToFullMagnification: Double = 1.25

    // Collapse thresholds
    public static let inlineToRestingMagnification: Double = 0.85
    public static let fullToInlineMagnification: Double = 0.82

    // Tactile preview scale bounds & damping gains
    public static let restingMaxPreviewScale: Double = 1.06
    public static let inlineMaxPreviewScale: Double = 1.05
    public static let inlineMinPreviewScale: Double = 0.95
    public static let fullMinPreviewScale: Double = 0.92
    public static let restingPreviewGain: Double = 0.11
    public static let inlinePreviewGain: Double = 0.14
    public static let fullPreviewGain: Double = 0.18

    /// Computes a clamped, damped live scale preview for the active pinch gesture.
    /// Always returns `1.0` when `reduceMotion` is enabled or when input is invalid.
    public static func previewScale(
        for magnification: Double,
        current: GrammarZoomLevel,
        reduceMotion: Bool
    ) -> Double {
        guard !reduceMotion, magnification.isFinite, magnification > 0 else { return 1.0 }
        let delta = magnification - 1.0
        switch current {
        case .resting:
            return max(1.0, min(restingMaxPreviewScale, 1.0 + delta * restingPreviewGain))
        case .inlineGloss:
            return max(inlineMinPreviewScale, min(inlineMaxPreviewScale, 1.0 + delta * inlinePreviewGain))
        case .fullSheet:
            return max(fullMinPreviewScale, min(1.0, 1.0 + delta * fullPreviewGain))
        }
    }

    /// Evaluates whether a pinch update crosses a zoom tier boundary relative to `startLevel`
    /// and the gesture's `currentLevel`. Returns `nil` when staying inside the current deadzone.
    public static func evaluateTransition(
        from startLevel: GrammarZoomLevel,
        currentLevel: GrammarZoomLevel,
        magnification: Double,
        isAvailable: Bool
    ) -> GrammarZoomLevel? {
        guard magnification.isFinite, magnification > 0 else { return nil }
        switch startLevel {
        case .resting:
            guard isAvailable else { return nil }
            if currentLevel != .fullSheet && magnification >= restingToFullMagnification {
                return .fullSheet
            }
            if currentLevel == .resting && magnification >= restingToInlineMagnification {
                return .inlineGloss
            }
            if currentLevel == .inlineGloss && magnification <= inlineToRestingMagnification {
                return .resting
            }
            return nil
        case .inlineGloss:
            if currentLevel == .inlineGloss && isAvailable && magnification >= inlineToFullMagnification {
                return .fullSheet
            }
            if currentLevel == .inlineGloss && magnification <= inlineToRestingMagnification {
                return .resting
            }
            return nil
        case .fullSheet:
            if currentLevel == .fullSheet && magnification <= fullToInlineMagnification {
                return .inlineGloss
            }
            return nil
        }
    }

    /// Resolves the resulting zoom tier for a single stateless magnification sample.
    public static func resolveTarget(
        current: GrammarZoomLevel,
        magnification: Double,
        isAvailable: Bool
    ) -> GrammarZoomLevel {
        evaluateTransition(
            from: current,
            currentLevel: current,
            magnification: magnification,
            isAvailable: isAvailable
        ) ?? current
    }
}
