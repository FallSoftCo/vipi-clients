import Foundation

/// Immutable per-row configuration driving Floor `0` split horizontal swipe physics.
public struct ChatRowSwipeConfig: Equatable, Hashable, Sendable {
    public let threadId: String
    public let threadKind: ChatThreadKind
    public let isRtl: Bool
    public let isTrusted: Bool
    public let isGuest: Bool
    public let isPinned: Bool
    public let isMuted: Bool
    public let isArchived: Bool
    public let isUnread: Bool
    public let isIosPlatform: Bool
    public let hasPtChannelEntitlement: Bool
    public let captionsEnabled: Bool
    public let captionLanguageTag: String?
    public let allowSystemEdgeGuard: Bool
    public let reduceMotion: Bool
    public let supportsCallMe: Bool

    public init(
        threadId: String,
        threadKind: ChatThreadKind = .direct,
        isRtl: Bool = false,
        isTrusted: Bool = true,
        isGuest: Bool = false,
        isPinned: Bool = false,
        isMuted: Bool = false,
        isArchived: Bool = false,
        isUnread: Bool = false,
        isIosPlatform: Bool = false,
        hasPtChannelEntitlement: Bool = false,
        captionsEnabled: Bool = true,
        captionLanguageTag: String? = nil,
        allowSystemEdgeGuard: Bool = false,
        reduceMotion: Bool = false,
        supportsCallMe: Bool? = nil
    ) {
        self.threadId = threadId
        self.threadKind = threadKind
        self.isRtl = isRtl
        self.isTrusted = isTrusted
        self.isGuest = isGuest
        self.isPinned = isPinned
        self.isMuted = isMuted
        self.isArchived = isArchived
        self.isUnread = isUnread
        self.isIosPlatform = isIosPlatform
        self.hasPtChannelEntitlement = hasPtChannelEntitlement
        self.captionsEnabled = captionsEnabled
        self.captionLanguageTag = captionLanguageTag
        self.allowSystemEdgeGuard = allowSystemEdgeGuard
        self.reduceMotion = reduceMotion
        self.supportsCallMe = supportsCallMe ?? (threadKind == .direct && isTrusted && !isGuest)
    }

    /// Strictly enforces that `"Call me"` leading swipe only exists on trusted non-guest 1:1 rows.
    public var effectiveSupportsCallMe: Bool {
        supportsCallMe && threadKind == .direct && isTrusted && !isGuest
    }

    public var walkieDetentDp: Int {
        effectiveSupportsCallMe
            ? WalkieFlowPolicy.callMeWalkieDetentDp
            : WalkieFlowPolicy.walkieDetentDp
    }

    public var walkieCancelHysteresisDp: Int {
        effectiveSupportsCallMe
            ? WalkieFlowPolicy.callMeWalkieCancelHysteresisDp
            : WalkieFlowPolicy.walkieCancelHysteresisDp
    }

    public var videoCircleDetentDp: Int {
        effectiveSupportsCallMe
            ? WalkieFlowPolicy.callMeVideoCircleDetentDp
            : WalkieFlowPolicy.videoCircleDetentDp
    }

    public var videoCircleCancelHysteresisDp: Int {
        effectiveSupportsCallMe
            ? WalkieFlowPolicy.callMeVideoCircleCancelHysteresisDp
            : WalkieFlowPolicy.videoCircleCancelHysteresisDp
    }

    public var expressMaxRubberbandDp: Int {
        effectiveSupportsCallMe
            ? WalkieFlowPolicy.callMeExpressMaxRubberbandDp
            : WalkieFlowPolicy.expressMaxRubberbandDp
    }

    public func resolvedWalkieRail() -> WalkieTransportRail {
        if isIosPlatform && hasPtChannelEntitlement {
            return .ptChannelManager
        }
        return .voiceClipAppGroupMvp
    }
}

/// Deterministic snapshot of a single Floor `0` chat-row swipe gesture.
public struct ChatRowGestureState: Equatable, Hashable, Sendable {
    public let directionLock: SwipeDirectionLock
    public let phase: ChatRowSwipePhase
    public let activeExpressMode: ExpressCaptureMode?
    public let peakExpressMode: ExpressCaptureMode?
    public let logicalOffsetDp: Int
    public let visualTranslationXSignedDp: Int
    public let isInCancelZone: Bool
    public var emitsDetentHaptic: Bool
    public let availableTriageActions: [TriageActionKind]
    public let transportRail: WalkieTransportRail?
    public let maxCaptureDurationMs: Int64?
    public let videoAspectRatio: String?

    public init(
        directionLock: SwipeDirectionLock = .unlocked,
        phase: ChatRowSwipePhase = .idle,
        activeExpressMode: ExpressCaptureMode? = nil,
        peakExpressMode: ExpressCaptureMode? = nil,
        logicalOffsetDp: Int = 0,
        visualTranslationXSignedDp: Int = 0,
        isInCancelZone: Bool = false,
        emitsDetentHaptic: Bool = false,
        availableTriageActions: [TriageActionKind] = [],
        transportRail: WalkieTransportRail? = nil,
        maxCaptureDurationMs: Int64? = nil,
        videoAspectRatio: String? = nil
    ) {
        self.directionLock = directionLock
        self.phase = phase
        self.activeExpressMode = activeExpressMode
        self.peakExpressMode = peakExpressMode
        self.logicalOffsetDp = logicalOffsetDp
        self.visualTranslationXSignedDp = visualTranslationXSignedDp
        self.isInCancelZone = isInCancelZone
        self.emitsDetentHaptic = emitsDetentHaptic
        self.availableTriageActions = availableTriageActions
        self.transportRail = transportRail
        self.maxCaptureDurationMs = maxCaptureDurationMs
        self.videoAspectRatio = videoAspectRatio
    }
}

public enum ChatRowReleaseKind: String, CaseIterable, Equatable, Hashable, Sendable {
    case dismissedNoop = "dismissed_noop"
    case settledCallMeOpen = "settled_call_me_open"
    case cancelledInCancelZone = "cancelled_in_cancel_zone"
    case discardedTooShort = "discarded_too_short"
    case committedWalkiePtt = "committed_walkie_ptt"
    case committedVideoCircle = "committed_video_circle"
    case settledTriageOpen = "settled_triage_open"
}

public struct ChatRowReleaseOutcome: Equatable, Hashable, Sendable {
    public let kind: ChatRowReleaseKind
    public let settledLogicalOffsetDp: Int
    public let settledVisualOffsetXSignedDp: Int
    public let committedCapture: CommittedExpressCapture?
    public let revealedTriageActions: [TriageActionKind]

    public init(
        kind: ChatRowReleaseKind,
        settledLogicalOffsetDp: Int,
        settledVisualOffsetXSignedDp: Int,
        committedCapture: CommittedExpressCapture? = nil,
        revealedTriageActions: [TriageActionKind] = []
    ) {
        self.kind = kind
        self.settledLogicalOffsetDp = settledLogicalOffsetDp
        self.settledVisualOffsetXSignedDp = settledVisualOffsetXSignedDp
        self.committedCapture = committedCapture
        self.revealedTriageActions = revealedTriageActions
    }
}

/// Pure split horizontal chat-row swipe engine:
/// - Trailing swipe (`left` in LTR, `right` in RTL) -> Triage (`pin`, `unread`, `mute`, `archive`).
/// - Leading swipe (`right` in LTR, `left` in RTL) -> Express (`Walkie PTT` -> `Video Circle`).
/// - Direction lock at `>= touchSlopDp` prevents mid-gesture Express <-> Triage flips.
public enum ChatRowSwipeEngine: Sendable {
    public static func initialState() -> ChatRowGestureState {
        ChatRowGestureState()
    }

    /// Positive = leading (Express), negative = trailing (Triage), mirrored cleanly in RTL.
    public static func logicalLeadingDeltaDp(rawDxDp: Int, isRtl: Bool) -> Int {
        isRtl ? -rawDxDp : rawDxDp
    }

    public static func directionSign(isRtl: Bool) -> Int {
        isRtl ? -1 : 1
    }

    public static func triageActionsForRow(isGuest: Bool) -> [TriageActionKind] {
        isGuest ? [.unread, .mute] : [.pin, .unread, .mute, .archive]
    }

    /// Stable VoiceOver / TalkBack custom action catalog for a Chat List row.
    public static func accessibilityActions(
        config: ChatRowSwipeConfig
    ) -> [ChatRowAccessibilityAction] {
        var actions: [ChatRowAccessibilityAction] = []
        actions.reserveCapacity(7)
        if config.effectiveSupportsCallMe {
            actions.append(
                ChatRowAccessibilityAction(
                    id: "call_me",
                    label: "Call me",
                    category: "call_me"
                )
            )
        }
        if config.isTrusted && !config.isGuest {
            actions.append(
                ChatRowAccessibilityAction(
                    id: "walkie_talkie",
                    label: "Walkie-talkie",
                    category: "express"
                )
            )
            actions.append(
                ChatRowAccessibilityAction(
                    id: "video_circle",
                    label: "Video circle",
                    category: "express"
                )
            )
        }
        if !config.isGuest {
            actions.append(
                ChatRowAccessibilityAction(
                    id: "pin",
                    label: config.isPinned ? "Unpin" : "Pin",
                    category: "triage"
                )
            )
        }
        actions.append(
            ChatRowAccessibilityAction(
                id: "mute",
                label: config.isMuted ? "Unmute" : "Mute",
                category: "triage"
            )
        )
        if !config.isGuest {
            actions.append(
                ChatRowAccessibilityAction(
                    id: "archive",
                    label: config.isArchived ? "Unarchive" : "Archive",
                    category: "triage"
                )
            )
        }
        actions.append(
            ChatRowAccessibilityAction(
                id: "mark_unread",
                label: config.isUnread ? "Mark read" : "Mark unread",
                category: "triage"
            )
        )
        return actions
    }

    public static func onDragStep(
        state: ChatRowGestureState,
        config: ChatRowSwipeConfig,
        rawDxDp: Int,
        rawDyDp: Int,
        startXInRowDp: Int = 100,
        rowWidthDp: Int = 375
    ) -> ChatRowGestureState {
        if state.directionLock == .systemEdgeRejected || state.directionLock == .verticalRejected {
            var unchanged = state
            unchanged.emitsDetentHaptic = false
            return unchanged
        }

        let resolvedLock =
            state.directionLock != .unlocked
            ? state.directionLock
            : resolveInitialLock(
                config: config,
                rawDxDp: rawDxDp,
                rawDyDp: rawDyDp,
                startXInRowDp: startXInRowDp,
                rowWidthDp: rowWidthDp
            )

        switch resolvedLock {
        case .unlocked:
            return ChatRowGestureState(directionLock: .unlocked, phase: .idle)
        case .systemEdgeRejected, .verticalRejected:
            return ChatRowGestureState(directionLock: resolvedLock, phase: .rejectedAxisOrEdge)
        case .express:
            return stepLockedExpress(state: state, config: config, rawDxDp: rawDxDp)
        case .triage:
            return stepLockedTriage(state: state, config: config, rawDxDp: rawDxDp)
        }
    }

    private static func resolveInitialLock(
        config: ChatRowSwipeConfig,
        rawDxDp: Int,
        rawDyDp: Int,
        startXInRowDp: Int,
        rowWidthDp: Int
    ) -> SwipeDirectionLock {
        if config.allowSystemEdgeGuard && rowWidthDp > 0 {
            let inBackEdge =
                config.isRtl
                ? (rowWidthDp - startXInRowDp) < WalkieFlowPolicy.leadingEdgePopDp
                : startXInRowDp < WalkieFlowPolicy.leadingEdgePopDp
            if inBackEdge {
                return .systemEdgeRejected
            }
        }
        let absDx = abs(rawDxDp)
        let absDy = abs(rawDyDp)
        if absDx < WalkieFlowPolicy.touchSlopDp && absDy < WalkieFlowPolicy.touchSlopDp {
            return .unlocked
        }
        let horizontalDominates =
            Int64(absDx) * 10_000 >= Int64(absDy) * Int64(WalkieFlowPolicy.horizontalDominanceRatioBp)
        if !horizontalDominates && absDy >= WalkieFlowPolicy.touchSlopDp {
            return .verticalRejected
        }
        if absDx < WalkieFlowPolicy.touchSlopDp {
            return .unlocked
        }
        let logicalDx = logicalLeadingDeltaDp(rawDxDp: rawDxDp, isRtl: config.isRtl)
        return logicalDx > 0 ? .express : .triage
    }

    private static func stepLockedExpress(
        state: ChatRowGestureState,
        config: ChatRowSwipeConfig,
        rawDxDp: Int
    ) -> ChatRowGestureState {
        if !config.isTrusted || config.isGuest {
            return ChatRowGestureState(directionLock: .express, phase: .rejectedUntrusted)
        }
        let sign = directionSign(isRtl: config.isRtl)
        let rawPull = logicalLeadingDeltaDp(rawDxDp: rawDxDp, isRtl: config.isRtl)
        let pullDp = min(config.expressMaxRubberbandDp, max(0, rawPull))
        let evaluation = evaluateExpressDetents(
            pullDp: pullDp,
            prevPeak: state.peakExpressMode,
            config: config
        )
        let crossedDetent =
            !config.reduceMotion
            && evaluation.phase != state.phase
            && (evaluation.phase == .callMeArmed
                || evaluation.phase == .expressWalkiePtt
                || evaluation.phase == .expressVideoCircle
                || evaluation.phase == .expressCancelZone)
        let rail = evaluation.active == .walkiePtt ? config.resolvedWalkieRail() : nil
        let aspect =
            evaluation.active == .videoCircle ? WalkieFlowPolicy.videoCircleAspectRatio : nil

        return ChatRowGestureState(
            directionLock: .express,
            phase: evaluation.phase,
            activeExpressMode: evaluation.active,
            peakExpressMode: evaluation.peak,
            logicalOffsetDp: pullDp,
            visualTranslationXSignedDp: pullDp * sign,
            isInCancelZone: evaluation.cancelZone,
            emitsDetentHaptic: crossedDetent,
            availableTriageActions: [],
            transportRail: rail,
            maxCaptureDurationMs: evaluation.active?.maxDurationMs,
            videoAspectRatio: aspect
        )
    }

    private struct ExpressDetentEvaluation {
        let peak: ExpressCaptureMode?
        let active: ExpressCaptureMode?
        let phase: ChatRowSwipePhase
        let cancelZone: Bool
    }

    private static func evaluateExpressDetents(
        pullDp: Int,
        prevPeak: ExpressCaptureMode?,
        config: ChatRowSwipeConfig
    ) -> ExpressDetentEvaluation {
        if pullDp >= config.videoCircleDetentDp {
            return ExpressDetentEvaluation(
                peak: .videoCircle,
                active: .videoCircle,
                phase: .expressVideoCircle,
                cancelZone: false
            )
        }
        if prevPeak == .videoCircle {
            if pullDp >= config.videoCircleCancelHysteresisDp {
                return ExpressDetentEvaluation(
                    peak: .videoCircle,
                    active: .videoCircle,
                    phase: .expressVideoCircle,
                    cancelZone: false
                )
            }
            return ExpressDetentEvaluation(
                peak: .videoCircle,
                active: nil,
                phase: .expressCancelZone,
                cancelZone: true
            )
        }
        if pullDp >= config.walkieDetentDp {
            return ExpressDetentEvaluation(
                peak: .walkiePtt,
                active: .walkiePtt,
                phase: .expressWalkiePtt,
                cancelZone: false
            )
        }
        if prevPeak == .walkiePtt {
            if pullDp >= config.walkieCancelHysteresisDp {
                return ExpressDetentEvaluation(
                    peak: .walkiePtt,
                    active: .walkiePtt,
                    phase: .expressWalkiePtt,
                    cancelZone: false
                )
            }
            return ExpressDetentEvaluation(
                peak: .walkiePtt,
                active: nil,
                phase: .expressCancelZone,
                cancelZone: true
            )
        }
        if config.effectiveSupportsCallMe {
            let phase: ChatRowSwipePhase =
                pullDp >= WalkieFlowPolicy.callMeRevealThresholdDp ? .callMeArmed : .callMePeek
            return ExpressDetentEvaluation(peak: nil, active: nil, phase: phase, cancelZone: false)
        }
        return ExpressDetentEvaluation(peak: nil, active: nil, phase: .expressPeek, cancelZone: false)
    }

    private static func stepLockedTriage(
        state: ChatRowGestureState,
        config: ChatRowSwipeConfig,
        rawDxDp: Int
    ) -> ChatRowGestureState {
        let sign = directionSign(isRtl: config.isRtl)
        let trayWidth =
            config.isGuest
            ? WalkieFlowPolicy.triageGuestTrayWidthDp
            : WalkieFlowPolicy.triageTrayWidthDp
        let threshold =
            config.isGuest
            ? WalkieFlowPolicy.triageGuestRevealThresholdDp
            : WalkieFlowPolicy.triageRevealThresholdDp
        let maxPull = trayWidth + WalkieFlowPolicy.triageOvershootAllowanceDp
        let rawTrailing = -logicalLeadingDeltaDp(rawDxDp: rawDxDp, isRtl: config.isRtl)
        let triagePullDp = min(maxPull, max(0, rawTrailing))
        let nextPhase: ChatRowSwipePhase = triagePullDp >= threshold ? .triageArmed : .triagePeek
        let logicalOffset = -triagePullDp
        let haptic = !config.reduceMotion && nextPhase != state.phase && nextPhase == .triageArmed

        return ChatRowGestureState(
            directionLock: .triage,
            phase: nextPhase,
            logicalOffsetDp: logicalOffset,
            visualTranslationXSignedDp: logicalOffset * sign,
            emitsDetentHaptic: haptic,
            availableTriageActions: triageActionsForRow(isGuest: config.isGuest)
        )
    }

    public static func onGestureRelease(
        state: ChatRowGestureState,
        config: ChatRowSwipeConfig,
        elapsedCaptureMs: Int64,
        captureId: String = "row-capture-1",
        rawTranscriptPreview: String? = nil
    ) -> ChatRowReleaseOutcome {
        let sign = directionSign(isRtl: config.isRtl)
        switch state.phase {
        case .callMeArmed:
            let settledLogical = WalkieFlowPolicy.callMeTrayWidthDp
            return ChatRowReleaseOutcome(
                kind: .settledCallMeOpen,
                settledLogicalOffsetDp: settledLogical,
                settledVisualOffsetXSignedDp: settledLogical * sign
            )
        case .expressCancelZone:
            return ChatRowReleaseOutcome(
                kind: .cancelledInCancelZone,
                settledLogicalOffsetDp: 0,
                settledVisualOffsetXSignedDp: 0
            )
        case .expressWalkiePtt:
            return finalizeWalkieRelease(
                config: config,
                elapsedCaptureMs: elapsedCaptureMs,
                captureId: captureId,
                rawTranscriptPreview: rawTranscriptPreview
            )
        case .expressVideoCircle:
            return finalizeVideoCircleRelease(
                config: config,
                elapsedCaptureMs: elapsedCaptureMs,
                captureId: captureId,
                rawTranscriptPreview: rawTranscriptPreview
            )
        case .triageArmed:
            let trayWidth =
                config.isGuest
                ? WalkieFlowPolicy.triageGuestTrayWidthDp
                : WalkieFlowPolicy.triageTrayWidthDp
            let settledLogical = -trayWidth
            return ChatRowReleaseOutcome(
                kind: .settledTriageOpen,
                settledLogicalOffsetDp: settledLogical,
                settledVisualOffsetXSignedDp: settledLogical * sign,
                revealedTriageActions: triageActionsForRow(isGuest: config.isGuest)
            )
        default:
            return ChatRowReleaseOutcome(
                kind: .dismissedNoop,
                settledLogicalOffsetDp: 0,
                settledVisualOffsetXSignedDp: 0
            )
        }
    }

    private static func finalizeWalkieRelease(
        config: ChatRowSwipeConfig,
        elapsedCaptureMs: Int64,
        captureId: String,
        rawTranscriptPreview: String?
    ) -> ChatRowReleaseOutcome {
        if elapsedCaptureMs < WalkieFlowPolicy.walkieMinDurationMs {
            return ChatRowReleaseOutcome(
                kind: .discardedTooShort,
                settledLogicalOffsetDp: 0,
                settledVisualOffsetXSignedDp: 0
            )
        }
        let clampedDuration = WalkieFlowPolicy.clampWalkieDurationMs(elapsedCaptureMs)
        let captions = buildCaptions(config: config, rawTranscriptPreview: rawTranscriptPreview)
        let committed = CommittedExpressCapture(
            captureId: captureId,
            recipientThreadId: config.threadId,
            threadKind: config.threadKind,
            mode: .walkiePtt,
            durationMs: clampedDuration,
            maxAllowedDurationMs: WalkieFlowPolicy.walkieMaxDurationMs,
            transportRail: config.resolvedWalkieRail(),
            appGroupSoundCompatible: clampedDuration <= WalkieFlowPolicy.walkieMaxDurationMs,
            captions: captions,
            videoCropSpec: nil
        )
        return ChatRowReleaseOutcome(
            kind: .committedWalkiePtt,
            settledLogicalOffsetDp: 0,
            settledVisualOffsetXSignedDp: 0,
            committedCapture: committed
        )
    }

    private static func finalizeVideoCircleRelease(
        config: ChatRowSwipeConfig,
        elapsedCaptureMs: Int64,
        captureId: String,
        rawTranscriptPreview: String?
    ) -> ChatRowReleaseOutcome {
        if elapsedCaptureMs < WalkieFlowPolicy.videoCircleMinDurationMs {
            return ChatRowReleaseOutcome(
                kind: .discardedTooShort,
                settledLogicalOffsetDp: 0,
                settledVisualOffsetXSignedDp: 0
            )
        }
        let clampedDuration = WalkieFlowPolicy.clampVideoCircleDurationMs(elapsedCaptureMs)
        let captions = buildCaptions(config: config, rawTranscriptPreview: rawTranscriptPreview)
        let committed = CommittedExpressCapture(
            captureId: captureId,
            recipientThreadId: config.threadId,
            threadKind: config.threadKind,
            mode: .videoCircle,
            durationMs: clampedDuration,
            maxAllowedDurationMs: WalkieFlowPolicy.videoCircleMaxDurationMs,
            transportRail: nil,
            appGroupSoundCompatible: false,
            captions: captions,
            videoCropSpec: VideoCircleCropSpec()
        )
        return ChatRowReleaseOutcome(
            kind: .committedVideoCircle,
            settledLogicalOffsetDp: 0,
            settledVisualOffsetXSignedDp: 0,
            committedCapture: committed
        )
    }

    private static func buildCaptions(
        config: ChatRowSwipeConfig,
        rawTranscriptPreview: String?
    ) -> WalkieCaptionsMetadata {
        let preview =
            config.captionsEnabled
            ? WalkieFlowPolicy.sanitizeCaptionPreview(rawTranscriptPreview)
            : ""
        return WalkieCaptionsMetadata(
            enabled: config.captionsEnabled,
            languageTag: config.captionsEnabled ? config.captionLanguageTag : nil,
            transcriptPreview: preview
        )
    }
}
