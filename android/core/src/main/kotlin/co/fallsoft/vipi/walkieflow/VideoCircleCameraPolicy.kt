package co.fallsoft.vipi.walkieflow

/**
 * Camera authorization status normalized across Android `PackageManager` and iOS `AVFoundation`.
 */
enum class VideoCircleCameraPermissionState {
    AUTHORIZED,
    NOT_DETERMINED,
    DENIED,
    RESTRICTED,
}

/** Selected physical camera lens for the `172dp` morphing Video Circle viewfinder. */
enum class VideoCircleCameraLens {
    FRONT,
    BACK,
    NONE,
}

/**
 * Pure deterministic decision produced by [VideoCircleCameraPolicy] for the Floor `0` `172dp`
 * morphing Video Circle camera preview surface.
 */
data class VideoCircleCameraDecision(
    val shouldRunSession: Boolean,
    val selectedLens: VideoCircleCameraLens,
    val showLivePreviewLayer: Boolean,
    val showFallbackGlyph: Boolean,
)

/**
 * Pure cross-platform camera lifecycle & permission fallback policy for the Floor `0` `172dp`
 * morphing Video Circle (`<= 15s`).
 *
 * Invariants:
 * 1. Camera hardware session runs **only** during [ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE] — never
 *    at rest (`IDLE`), never during short-pull Walkie PTT (`EXPRESS_WALKIE_PTT`), and stops
 *    immediately on left-slide cancel (`EXPRESS_CANCEL_ZONE`), finger release, app backgrounding,
 *    or active voice calls.
 * 2. Never triggers a mid-swipe system permission dialog: when permission is not yet
 *    [VideoCircleCameraPermissionState.AUTHORIZED], or in headless/simulator/no-camera
 *    environments, falls back cleanly to the warm illustrated video glyph (`showFallbackGlyph =
 *    true`).
 * 3. Prefers the front-facing selfie lens (`FRONT`), falling back gracefully to `BACK` on devices
 *    with only a rear camera.
 */
object VideoCircleCameraPolicy {
    fun selectLens(
        hasFrontCamera: Boolean,
        hasBackCamera: Boolean,
    ): VideoCircleCameraLens =
        when {
            hasFrontCamera -> VideoCircleCameraLens.FRONT
            hasBackCamera -> VideoCircleCameraLens.BACK
            else -> VideoCircleCameraLens.NONE
        }

    fun evaluate(
        swipePhase: ChatRowSwipePhase,
        permission: VideoCircleCameraPermissionState,
        isAppForeground: Boolean,
        isVoiceCallActive: Boolean = false,
        isInspectionOrHeadless: Boolean = false,
        hasFrontCamera: Boolean = true,
        hasBackCamera: Boolean = true,
        hasActiveSurfaceOrSession: Boolean = false,
    ): VideoCircleCameraDecision {
        val lens =
            if (isInspectionOrHeadless) VideoCircleCameraLens.NONE
            else selectLens(hasFrontCamera = hasFrontCamera, hasBackCamera = hasBackCamera)

        val shouldRun =
            swipePhase == ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE &&
                permission == VideoCircleCameraPermissionState.AUTHORIZED &&
                isAppForeground &&
                !isVoiceCallActive &&
                !isInspectionOrHeadless &&
                lens != VideoCircleCameraLens.NONE

        val showLive = shouldRun && hasActiveSurfaceOrSession
        return VideoCircleCameraDecision(
            shouldRunSession = shouldRun,
            selectedLens = if (shouldRun) lens else VideoCircleCameraLens.NONE,
            showLivePreviewLayer = showLive,
            showFallbackGlyph = !showLive,
        )
    }
}
