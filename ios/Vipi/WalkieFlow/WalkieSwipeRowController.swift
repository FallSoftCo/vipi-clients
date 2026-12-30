import CoreGraphics
import Foundation
import Observation
import VipiCore

/// Semantic haptic cue emitted by `WalkieSwipeRowController` across detent crossings and releases.
public enum WalkieRowHapticCue: String, Equatable, Sendable {
    case callMeArm
    case walkieStart
    case videoCircleLock
    case cancelZoneWarn
    case triageArm
    case captureCommit
}

/// Deterministic countdown & circular ring progress snapshot for Walkie PTT (`<= 30s`) and Video Circle (`<= 15s`).
public struct ExpressCaptureCountdown: Equatable, Sendable {
    public let mode: ExpressCaptureMode
    public let elapsedMs: Int64
    public let maxDurationMs: Int64
    public let remainingMs: Int64
    public let remainingSecondsCeil: Int
    public let progressFraction: CGFloat
    public let formattedElapsed: String
    public let formattedMax: String
    public let shouldAutoCommit: Bool
}

/// Immutable per-row UI configuration driving `WalkieSwipeChatRowView`.
public struct WalkieSwipeRowUiState: Equatable, Sendable {
    public let threadId: String
    public let displayName: String
    public let threadKind: ChatThreadKind
    public let isTrusted: Bool
    public let isGuest: Bool
    public let isPinned: Bool
    public let isMuted: Bool
    public let isArchived: Bool
    public let isUnread: Bool
    public let hasPtChannelEntitlement: Bool
    public let captionsEnabled: Bool
    public let captionLanguageTag: String?
    public let liveAudioLevel: CGFloat
    public let selectionMode: Bool
    public let allowSystemEdgeGuard: Bool
    public let supportsCallMe: Bool

    public init(
        threadId: String,
        displayName: String,
        threadKind: ChatThreadKind = .direct,
        isTrusted: Bool = true,
        isGuest: Bool = false,
        isPinned: Bool = false,
        isMuted: Bool = false,
        isArchived: Bool = false,
        isUnread: Bool = false,
        hasPtChannelEntitlement: Bool = false,
        captionsEnabled: Bool = true,
        captionLanguageTag: String? = nil,
        liveAudioLevel: CGFloat = 0.62,
        selectionMode: Bool = false,
        allowSystemEdgeGuard: Bool = true,
        supportsCallMe: Bool? = nil
    ) {
        self.threadId = threadId
        self.displayName = displayName
        self.threadKind = threadKind
        self.isTrusted = isTrusted
        self.isGuest = isGuest
        self.isPinned = isPinned
        self.isMuted = isMuted
        self.isArchived = isArchived
        self.isUnread = isUnread
        self.hasPtChannelEntitlement = hasPtChannelEntitlement
        self.captionsEnabled = captionsEnabled
        self.captionLanguageTag = captionLanguageTag
        self.liveAudioLevel = liveAudioLevel
        self.selectionMode = selectionMode
        self.allowSystemEdgeGuard = allowSystemEdgeGuard
        self.supportsCallMe = supportsCallMe ?? (threadKind == .direct && isTrusted && !isGuest)
    }

    public func toSwipeConfig(isRtl: Bool, reduceMotion: Bool) -> ChatRowSwipeConfig {
        ChatRowSwipeConfig(
            threadId: threadId,
            threadKind: threadKind,
            isRtl: isRtl,
            isTrusted: isTrusted,
            isGuest: isGuest,
            isPinned: isPinned,
            isMuted: isMuted,
            isArchived: isArchived,
            isUnread: isUnread,
            isIosPlatform: true,
            hasPtChannelEntitlement: hasPtChannelEntitlement,
            captionsEnabled: captionsEnabled,
            captionLanguageTag: captionLanguageTag,
            allowSystemEdgeGuard: allowSystemEdgeGuard,
            reduceMotion: reduceMotion,
            supportsCallMe: supportsCallMe
        )
    }
}

/// User interaction callbacks emitted by `WalkieSwipeChatRowView`.
@MainActor
public struct WalkieSwipeRowActions {
    public let onOpenThread: () -> Void
    public let onCallMeTap: () -> Void
    public let onExpressStarted: (ExpressCaptureMode) -> Void
    public let onExpressCommitted: (CommittedExpressCapture) -> Void
    public let onExpressCancelled: () -> Void
    public let onQuickWalkieAction: () -> Void
    public let onQuickVideoCircleAction: () -> Void
    public let onTriageAction: (TriageActionKind) -> Void

    public init(
        onOpenThread: @escaping () -> Void = {},
        onCallMeTap: @escaping () -> Void = {},
        onExpressStarted: @escaping (ExpressCaptureMode) -> Void = { _ in },
        onExpressCommitted: @escaping (CommittedExpressCapture) -> Void = { _ in },
        onExpressCancelled: @escaping () -> Void = {},
        onQuickWalkieAction: @escaping () -> Void = {},
        onQuickVideoCircleAction: @escaping () -> Void = {},
        onTriageAction: @escaping (TriageActionKind) -> Void = { _ in }
    ) {
        self.onOpenThread = onOpenThread
        self.onCallMeTap = onCallMeTap
        self.onExpressStarted = onExpressStarted
        self.onExpressCommitted = onExpressCommitted
        self.onExpressCancelled = onExpressCancelled
        self.onQuickWalkieAction = onQuickWalkieAction
        self.onQuickVideoCircleAction = onQuickVideoCircleAction
        self.onTriageAction = onTriageAction
    }
}

/// Deterministic morphing-circle & avatar audio-pulse geometry for Floor `0` inline Walkie PTT
/// (`48..132pt`) and zero-reflow floating Circular Video Circle (`>= 132pt`, `172pt` diameter).
public struct WalkieMorphingCircleVisualState: Equatable, Sendable {
    public let showWalkieAvatarPulse: Bool
    public let avatarPulseScale: CGFloat
    public let avatarPulseAlpha: CGFloat
    public let showMorphingVideoCircle: Bool
    public let morphFraction: CGFloat
    public let circleDiameterPt: CGFloat
    public let anchorCenterXPt: CGFloat
    public let verticalLayoutHeightDeltaPt: Int
    public let recipientFirstName: String
    public let recipientInitials: String
}

/// Pure timer & 12-bar waveform math shared by SwiftUI rendering and hardware tests.
public enum WalkieSwipeRowMath: Sendable {
    public static let waveformBarCount = 12
    public static let avatarRestingDiameterPt: CGFloat = 52
    public static let avatarRestingCenterXPt: CGFloat = 42
    public static let videoCircleDiameterPt: CGFloat = 172
    public static let videoCircleExpandedCenterXPt: CGFloat = 112
    public static let morphPreEscalationStartDp = 92

    /// Returns a dead-center preview frame strictly relative to the full container bounds,
    /// invariant to swiped-row drag translation, horizontal list padding, and asymmetric safe-area insets.
    public static func computeCenteredPreviewFrame(
        containerSize: CGSize,
        diameterPt: CGFloat
    ) -> CGRect {
        let clampedDiameter = max(0, diameterPt.isFinite ? diameterPt : 0)
        let safeW = max(0, containerSize.width.isFinite ? containerSize.width : 0)
        let safeH = max(0, containerSize.height.isFinite ? containerSize.height : 0)
        let originX = (safeW - clampedDiameter) * 0.5
        let originY = (safeH - clampedDiameter) * 0.5
        return CGRect(x: originX, y: originY, width: clampedDiameter, height: clampedDiameter)
    }

    public static func computeMorphingVisualState(
        phase: ChatRowSwipePhase,
        logicalOffsetDp: Int,
        activeMode: ExpressCaptureMode?,
        audioLevel: CGFloat,
        elapsedMs: Int64,
        reduceMotion: Bool,
        displayName: String,
        supportsCallMe: Bool = false
    ) -> WalkieMorphingCircleVisualState {
        let clampedAudio = min(1.0, max(0.0, audioLevel))
        let walkieDetent =
            supportsCallMe ? WalkieFlowPolicy.callMeWalkieDetentDp : WalkieFlowPolicy.walkieDetentDp
        let showPulse = phase == .expressWalkiePtt && logicalOffsetDp >= walkieDetent
        let pulseWave: CGFloat =
            reduceMotion
            ? 0.5
            : CGFloat(sin(Double(max(0, elapsedMs)) / 130.0) * 0.5 + 0.5)
        let pulseScale: CGFloat =
            !showPulse
            ? 1.0
            : (reduceMotion ? (1.0 + 0.16 * clampedAudio) : (1.0 + clampedAudio * (0.12 + 0.20 * pulseWave)))
        let pulseAlpha: CGFloat =
            showPulse ? min(0.68, max(0.18, 0.20 + 0.44 * clampedAudio)) : 0.0

        let videoDetent =
            supportsCallMe
            ? WalkieFlowPolicy.callMeVideoCircleDetentDp
            : WalkieFlowPolicy.videoCircleDetentDp
        let videoCancel =
            supportsCallMe
            ? WalkieFlowPolicy.callMeVideoCircleCancelHysteresisDp
            : WalkieFlowPolicy.videoCircleCancelHysteresisDp
        let preEscalationStart = supportsCallMe ? 148 : morphPreEscalationStartDp
        let morph: CGFloat
        switch phase {
        case .expressVideoCircle:
            if logicalOffsetDp >= videoDetent {
                morph = 1.0
            } else {
                let span = CGFloat(max(1, videoDetent - videoCancel))
                let t = min(1.0, max(0.0, CGFloat(logicalOffsetDp - videoCancel) / span))
                morph = 0.62 + 0.38 * t
            }
        case .expressWalkiePtt:
            if logicalOffsetDp <= preEscalationStart {
                morph = 0.0
            } else {
                let span = CGFloat(max(1, videoDetent - preEscalationStart))
                let t = min(1.0, max(0.0, CGFloat(logicalOffsetDp - preEscalationStart) / span))
                morph = 0.38 * t
            }
        case .expressCancelZone:
            if activeMode == .videoCircle {
                let t = min(1.0, max(0.0, CGFloat(max(0, logicalOffsetDp)) / CGFloat(videoCancel)))
                morph = 0.34 * t
            } else {
                morph = 0.0
            }
        default:
            morph = 0.0
        }

        let showCircle = phase == .expressVideoCircle || morph >= 0.08
        let diameter = avatarRestingDiameterPt + (videoCircleDiameterPt - avatarRestingDiameterPt) * morph
        let centerX = avatarRestingCenterXPt + (videoCircleExpandedCenterXPt - avatarRestingCenterXPt) * morph

        let trimmed = displayName.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanName = trimmed.isEmpty ? "Friend" : trimmed
        let parts = cleanName.split(whereSeparator: \.isWhitespace).map(String.init)
        let firstName = parts.first ?? cleanName
        let initials = parts.prefix(2).compactMap { $0.first.map { String($0).uppercased() } }.joined()

        return WalkieMorphingCircleVisualState(
            showWalkieAvatarPulse: showPulse,
            avatarPulseScale: pulseScale,
            avatarPulseAlpha: pulseAlpha,
            showMorphingVideoCircle: showCircle,
            morphFraction: morph,
            circleDiameterPt: diameter,
            anchorCenterXPt: centerX,
            verticalLayoutHeightDeltaPt: 0,
            recipientFirstName: firstName,
            recipientInitials: initials.isEmpty ? "?" : initials
        )
    }

    public static func computeCountdown(
        mode: ExpressCaptureMode,
        startedAtMs: Int64,
        nowMs: Int64
    ) -> ExpressCaptureCountdown {
        let maxMs = mode.maxDurationMs
        let elapsed = min(maxMs, max(0, nowMs - startedAtMs))
        let remaining = max(0, maxMs - elapsed)
        let remainingSec = Int((remaining + 999) / 1_000)
        let progress = min(1.0, max(0.0, CGFloat(elapsed) / CGFloat(maxMs)))
        return ExpressCaptureCountdown(
            mode: mode,
            elapsedMs: elapsed,
            maxDurationMs: maxMs,
            remainingMs: remaining,
            remainingSecondsCeil: remainingSec,
            progressFraction: progress,
            formattedElapsed: formatDurationClock(elapsed),
            formattedMax: formatDurationClock(maxMs),
            shouldAutoCommit: (nowMs - startedAtMs) >= maxMs
        )
    }

    public static func formatDurationClock(_ durationMs: Int64) -> String {
        let totalSeconds = Int(max(0, durationMs) / 1_000)
        let minutes = totalSeconds / 60
        let seconds = totalSeconds % 60
        return String(format: "%d:%02d", minutes, seconds)
    }

    public static func computeWaveformBars(
        elapsedMs: Int64,
        audioLevel: CGFloat,
        reduceMotion: Bool
    ) -> [CGFloat] {
        let clampedLevel = Double(min(1.0, max(0.0, audioLevel)))
        let phaseRad = reduceMotion ? 0.85 : Double(max(0, elapsedMs)) / 160.0
        return (0..<waveformBarCount).map { idx in
            let wave = sin(phaseRad + Double(idx) * (.pi / 3.4)) * 0.5 + 0.5
            let envelope = sin((Double(idx + 1) / Double(waveformBarCount + 1)) * .pi)
            let raw = 0.18 + (0.82 * clampedLevel * (0.35 + 0.65 * wave) * (0.55 + 0.45 * envelope))
            return CGFloat(min(1.0, max(0.18, raw)))
        }
    }
}

/// Shared reference box allowing multiple `WalkieSwipeRowController` instances to share one
/// `WalkieFlowSessionState` value model cleanly on `@MainActor`.
@MainActor
@Observable
public final class WalkieFlowSessionCoordinator {
    public var state: WalkieFlowSessionState

    public init(state: WalkieFlowSessionState = WalkieFlowSessionState()) {
        self.state = state
    }
}

/// Deterministic per-row Floor `0` swipe & capture controller wrapping `ChatRowSwipeEngine` and
/// `WalkieFlowSessionState`.
@MainActor
@Observable
public final class WalkieSwipeRowController {
    public let coordinator: WalkieFlowSessionCoordinator
    public private(set) var gestureState: ChatRowGestureState = ChatRowSwipeEngine.initialState()
    public private(set) var isDragging = false
    public private(set) var settledLogicalOffsetDp = 0
    private var dragStartSettledLogicalOffsetDp = 0
    public private(set) var startXInRowDp = 100
    public private(set) var rowWidthDp = 375
    public private(set) var captureNowMs: Int64 = 0
    public private(set) var lastHapticCue: WalkieRowHapticCue?
    public private(set) var lastReleaseOutcome: ChatRowReleaseOutcome?

    public init(coordinator: WalkieFlowSessionCoordinator = WalkieFlowSessionCoordinator()) {
        self.coordinator = coordinator
    }

    public func activeCaptureFor(_ threadId: String) -> ActiveExpressCapture? {
        let clean = threadId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let active = coordinator.state.activeCapture, active.boundThreadId == clean else {
            return nil
        }
        return active
    }

    public func activeCountdownFor(_ threadId: String) -> ExpressCaptureCountdown? {
        guard let active = activeCaptureFor(threadId) else { return nil }
        return WalkieSwipeRowMath.computeCountdown(
            mode: active.mode,
            startedAtMs: active.startedAtMs,
            nowMs: captureNowMs
        )
    }

    public func currentLogicalOffsetDp() -> Int {
        isDragging ? gestureState.logicalOffsetDp : settledLogicalOffsetDp
    }

    public func currentVisualTranslationDp(isRtl: Bool) -> Int {
        let sign = ChatRowSwipeEngine.directionSign(isRtl: isRtl)
        return isDragging ? gestureState.visualTranslationXSignedDp : settledLogicalOffsetDp * sign
    }

    public func closeSettledTray() {
        isDragging = false
        settledLogicalOffsetDp = 0
        gestureState = ChatRowSwipeEngine.initialState()
    }

    @discardableResult
    public func onDragBegan(
        config: ChatRowSwipeConfig,
        startXInRowDp: Int,
        rowWidthDp: Int,
        nowMs: Int64,
        selectionMode: Bool = false
    ) -> Bool {
        if selectionMode {
            closeSettledTray()
            return false
        }
        self.startXInRowDp = startXInRowDp
        self.rowWidthDp = max(1, rowWidthDp)
        self.captureNowMs = nowMs
        self.lastHapticCue = nil
        self.dragStartSettledLogicalOffsetDp = settledLogicalOffsetDp
        self.isDragging = true
        self.gestureState = ChatRowSwipeEngine.initialState()
        return true
    }

    @discardableResult
    public func onDragDelta(
        config: ChatRowSwipeConfig,
        rawDxDp: Int,
        rawDyDp: Int,
        nowMs: Int64
    ) -> WalkieRowHapticCue? {
        guard isDragging else { return nil }
        captureNowMs = nowMs
        let previousPhase = gestureState.phase
        let sign = ChatRowSwipeEngine.directionSign(isRtl: config.isRtl)
        let effectiveRawDx =
            dragStartSettledLogicalOffsetDp != 0
            ? (rawDxDp + dragStartSettledLogicalOffsetDp * sign)
            : rawDxDp
        let next = ChatRowSwipeEngine.onDragStep(
            state: gestureState,
            config: config,
            rawDxDp: effectiveRawDx,
            rawDyDp: rawDyDp,
            startXInRowDp: startXInRowDp,
            rowWidthDp: rowWidthDp
        )
        gestureState = next
        return syncSessionAndHaptics(previousPhase: previousPhase, next: next, config: config, nowMs: nowMs)
    }

    private func syncSessionAndHaptics(
        previousPhase: ChatRowSwipePhase,
        next: ChatRowGestureState,
        config: ChatRowSwipeConfig,
        nowMs: Int64
    ) -> WalkieRowHapticCue? {
        var cue: WalkieRowHapticCue?
        switch next.phase {
        case .callMeArmed:
            if previousPhase != .callMeArmed && !config.reduceMotion {
                cue = .callMeArm
            }
        case .expressWalkiePtt:
            if activeCaptureFor(config.threadId) == nil {
                _ = coordinator.state.startCapture(config: config, mode: .walkiePtt, nowMs: nowMs)
                captureNowMs = nowMs
            }
            if previousPhase != .expressWalkiePtt && !config.reduceMotion {
                cue = .walkieStart
            }
        case .expressVideoCircle:
            if let active = activeCaptureFor(config.threadId) {
                if active.mode != .videoCircle {
                    _ = coordinator.state.escalateActiveToVideoCircle(
                        expectedThreadId: config.threadId,
                        nowMs: nowMs
                    )
                    captureNowMs = nowMs
                }
            } else {
                _ = coordinator.state.startCapture(config: config, mode: .videoCircle, nowMs: nowMs)
                captureNowMs = nowMs
            }
            if previousPhase != .expressVideoCircle && !config.reduceMotion {
                cue = .videoCircleLock
            }
        case .expressCancelZone:
            if previousPhase != .expressCancelZone && !config.reduceMotion {
                cue = .cancelZoneWarn
            }
        case .triageArmed:
            if previousPhase != .triageArmed && !config.reduceMotion {
                cue = .triageArm
            }
        default:
            break
        }
        lastHapticCue = cue
        return cue
    }

    /// Enforces hard `<= 15s` Video Circle / `<= 30s` Walkie PTT ceiling via immediate auto-commit.
    public func onTimerTick(config: ChatRowSwipeConfig, nowMs: Int64) -> ChatRowReleaseOutcome? {
        captureNowMs = nowMs
        guard let active = activeCaptureFor(config.threadId) else { return nil }
        let countdown = WalkieSwipeRowMath.computeCountdown(
            mode: active.mode,
            startedAtMs: active.startedAtMs,
            nowMs: nowMs
        )
        guard countdown.shouldAutoCommit && !gestureState.isInCancelZone else { return nil }
        return finalizeExpressCommit(config: config, nowMs: nowMs)
    }

    public func onDragEnded(config: ChatRowSwipeConfig, nowMs: Int64) -> ChatRowReleaseOutcome {
        guard isDragging else {
            let sign = ChatRowSwipeEngine.directionSign(isRtl: config.isRtl)
            return ChatRowReleaseOutcome(
                kind: .dismissedNoop,
                settledLogicalOffsetDp: settledLogicalOffsetDp,
                settledVisualOffsetXSignedDp: settledLogicalOffsetDp * sign
            )
        }
        captureNowMs = nowMs
        switch gestureState.phase {
        case .callMeArmed:
            let outcome = ChatRowSwipeEngine.onGestureRelease(
                state: gestureState,
                config: config,
                elapsedCaptureMs: 0
            )
            isDragging = false
            dragStartSettledLogicalOffsetDp = 0
            settledLogicalOffsetDp = outcome.settledLogicalOffsetDp
            gestureState = ChatRowGestureState(
                directionLock: gestureState.directionLock,
                phase: .callMeArmed,
                logicalOffsetDp: outcome.settledLogicalOffsetDp,
                visualTranslationXSignedDp: outcome.settledVisualOffsetXSignedDp
            )
            lastReleaseOutcome = outcome
            return outcome
        case .expressCancelZone:
            _ = coordinator.state.cancelActiveCapture()
            resetGestureToIdle()
            let outcome = ChatRowReleaseOutcome(
                kind: .cancelledInCancelZone,
                settledLogicalOffsetDp: 0,
                settledVisualOffsetXSignedDp: 0
            )
            lastReleaseOutcome = outcome
            return outcome
        case .expressWalkiePtt, .expressVideoCircle:
            return finalizeExpressCommit(config: config, nowMs: nowMs)
        case .triageArmed:
            let outcome = ChatRowSwipeEngine.onGestureRelease(
                state: gestureState,
                config: config,
                elapsedCaptureMs: 0
            )
            isDragging = false
            settledLogicalOffsetDp = outcome.settledLogicalOffsetDp
            gestureState = ChatRowGestureState(
                directionLock: gestureState.directionLock,
                phase: .triageSettledOpen,
                logicalOffsetDp: outcome.settledLogicalOffsetDp,
                visualTranslationXSignedDp: outcome.settledVisualOffsetXSignedDp,
                availableTriageActions: outcome.revealedTriageActions
            )
            lastReleaseOutcome = outcome
            return outcome
        default:
            if activeCaptureFor(config.threadId) != nil {
                _ = coordinator.state.cancelActiveCapture()
            }
            if gestureState.directionLock == .unlocked && dragStartSettledLogicalOffsetDp != 0 {
                isDragging = false
                dragStartSettledLogicalOffsetDp = 0
                return ChatRowReleaseOutcome(
                    kind: .dismissedNoop,
                    settledLogicalOffsetDp: settledLogicalOffsetDp,
                    settledVisualOffsetXSignedDp:
                        settledLogicalOffsetDp * ChatRowSwipeEngine.directionSign(isRtl: config.isRtl)
                )
            }
            resetGestureToIdle()
            let outcome = ChatRowReleaseOutcome(
                kind: .dismissedNoop,
                settledLogicalOffsetDp: 0,
                settledVisualOffsetXSignedDp: 0
            )
            lastReleaseOutcome = outcome
            return outcome
        }
    }

    public func onDragCancelled(threadId: String) {
        if activeCaptureFor(threadId) != nil {
            _ = coordinator.state.cancelActiveCapture()
        }
        resetGestureToIdle()
    }

    private func finalizeExpressCommit(
        config: ChatRowSwipeConfig,
        nowMs: Int64
    ) -> ChatRowReleaseOutcome {
        let commit = coordinator.state.commitActiveCapture(
            expectedThreadId: config.threadId,
            nowMs: nowMs
        )
        resetGestureToIdle()
        let outcome: ChatRowReleaseOutcome
        switch commit.status {
        case .committed:
            let payload = commit.committedCapture!
            let kind: ChatRowReleaseKind =
                payload.mode == .videoCircle ? .committedVideoCircle : .committedWalkiePtt
            if !config.reduceMotion {
                lastHapticCue = .captureCommit
            }
            outcome = ChatRowReleaseOutcome(
                kind: kind,
                settledLogicalOffsetDp: 0,
                settledVisualOffsetXSignedDp: 0,
                committedCapture: payload
            )
        case .discardedTooShort:
            outcome = ChatRowReleaseOutcome(
                kind: .discardedTooShort,
                settledLogicalOffsetDp: 0,
                settledVisualOffsetXSignedDp: 0
            )
        default:
            outcome = ChatRowReleaseOutcome(
                kind: .dismissedNoop,
                settledLogicalOffsetDp: 0,
                settledVisualOffsetXSignedDp: 0
            )
        }
        lastReleaseOutcome = outcome
        return outcome
    }

    private func resetGestureToIdle() {
        isDragging = false
        dragStartSettledLogicalOffsetDp = 0
        settledLogicalOffsetDp = 0
        gestureState = ChatRowSwipeEngine.initialState()
    }
}
