import Foundation

/// Camera authorization status normalized across iOS `AVFoundation` and Android `PackageManager`.
public enum VideoCircleCameraPermissionState: String, Sendable, Equatable {
    case authorized
    case notDetermined
    case denied
    case restricted
}

/// Selected physical camera lens for the `172pt` morphing Video Circle viewfinder.
public enum VideoCircleCameraLens: String, Sendable, Equatable {
    case front
    case back
    case none
}

/// Pure deterministic decision produced by `VideoCircleCameraPolicy` for the Floor `0` `172pt`
/// morphing Video Circle camera preview surface.
public struct VideoCircleCameraDecision: Sendable, Equatable {
    public let shouldRunSession: Bool
    public let selectedLens: VideoCircleCameraLens
    public let showLivePreviewLayer: Bool
    public let showFallbackGlyph: Bool

    public init(
        shouldRunSession: Bool,
        selectedLens: VideoCircleCameraLens,
        showLivePreviewLayer: Bool,
        showFallbackGlyph: Bool
    ) {
        self.shouldRunSession = shouldRunSession
        self.selectedLens = selectedLens
        self.showLivePreviewLayer = showLivePreviewLayer
        self.showFallbackGlyph = showFallbackGlyph
    }
}

/// Pure cross-platform camera lifecycle & permission fallback policy for the Floor `0` `172pt`
/// morphing Video Circle (`<= 15s`).
///
/// Invariants:
/// 1. Camera hardware session runs **only** during `.expressVideoCircle` — never at rest, never
///    during short-pull Walkie PTT (`.expressWalkiePtt`), and stops immediately on left-slide
///    cancel (`.expressCancelZone`), finger release, app backgrounding, or active voice calls.
/// 2. Never blocks a press-and-hold swipe with a system permission prompt: when permission is not
///    `.authorized` or in headless/simulator/no-camera environments, renders the warm illustrated
///    video glyph fallback (`showFallbackGlyph == true`).
/// 3. Prefers the front-facing selfie lens (`.front`), falling back gracefully to `.back`.
public enum VideoCircleCameraPolicy: Sendable {
    public static func selectLens(
        hasFrontCamera: Bool,
        hasBackCamera: Bool
    ) -> VideoCircleCameraLens {
        if hasFrontCamera { return .front }
        if hasBackCamera { return .back }
        return .none
    }

    public static func evaluate(
        swipePhase: ChatRowSwipePhase,
        permission: VideoCircleCameraPermissionState,
        isAppForeground: Bool,
        isVoiceCallActive: Bool = false,
        isInspectionOrHeadless: Bool = false,
        hasFrontCamera: Bool = true,
        hasBackCamera: Bool = true,
        hasActiveSurfaceOrSession: Bool = false
    ) -> VideoCircleCameraDecision {
        let lens: VideoCircleCameraLens =
            isInspectionOrHeadless
            ? .none
            : selectLens(hasFrontCamera: hasFrontCamera, hasBackCamera: hasBackCamera)

        let shouldRun =
            swipePhase == .expressVideoCircle
            && permission == .authorized
            && isAppForeground
            && !isVoiceCallActive
            && !isInspectionOrHeadless
            && lens != .none

        let showLive = shouldRun && hasActiveSurfaceOrSession
        return VideoCircleCameraDecision(
            shouldRunSession: shouldRun,
            selectedLens: shouldRun ? lens : .none,
            showLivePreviewLayer: showLive,
            showFallbackGlyph: !showLive
        )
    }
}
