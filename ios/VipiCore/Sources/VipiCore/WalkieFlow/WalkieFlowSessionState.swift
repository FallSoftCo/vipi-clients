import Foundation

/// Isolated per-thread composer draft so text/reply state never bleeds across threads.
public struct ThreadComposerDraft: Equatable, Hashable, Sendable {
    public let threadId: String
    public let text: String
    public let replyToMessageId: String?
    public let spoilerArmed: Bool
    public let updatedAtMs: Int64

    public init(
        threadId: String,
        text: String = "",
        replyToMessageId: String? = nil,
        spoilerArmed: Bool = false,
        updatedAtMs: Int64 = 0
    ) {
        self.threadId = threadId
        self.text = text
        self.replyToMessageId = replyToMessageId
        self.spoilerArmed = spoilerArmed
        self.updatedAtMs = updatedAtMs
    }

    public var isNonEmpty: Bool {
        !text.isEmpty || replyToMessageId != nil || spoilerArmed
    }
}

/// Single-owner active Express recording bound immutably to `boundThreadId`.
public struct ActiveExpressCapture: Equatable, Hashable, Sendable {
    public let captureId: String
    public let boundThreadId: String
    public let threadKind: ChatThreadKind
    public let mode: ExpressCaptureMode
    public let transportRail: WalkieTransportRail?
    public let startedAtMs: Int64
    public let captionsEnabled: Bool
    public let captionLanguageTag: String?
    public var liveTranscriptPreview: String

    public init(
        captureId: String,
        boundThreadId: String,
        threadKind: ChatThreadKind,
        mode: ExpressCaptureMode,
        transportRail: WalkieTransportRail?,
        startedAtMs: Int64,
        captionsEnabled: Bool,
        captionLanguageTag: String?,
        liveTranscriptPreview: String = ""
    ) {
        self.captureId = captureId
        self.boundThreadId = boundThreadId
        self.threadKind = threadKind
        self.mode = mode
        self.transportRail = transportRail
        self.startedAtMs = startedAtMs
        self.captionsEnabled = captionsEnabled
        self.captionLanguageTag = captionLanguageTag
        self.liveTranscriptPreview = liveTranscriptPreview
    }
}

public enum PreemptCapturePolicy: String, CaseIterable, Equatable, Hashable, Sendable {
    case finalizeIfValidElseCancel = "finalize_if_valid_else_cancel"
    case cancelPrevious = "cancel_previous"
}

public enum ThreadSwitchCapturePolicy: String, CaseIterable, Equatable, Hashable, Sendable {
    case cancelActive = "cancel_active"
    case finalizeToOriginalThread = "finalize_to_original_thread"
}

public enum CaptureCommitStatus: String, CaseIterable, Equatable, Hashable, Sendable {
    case committed = "committed"
    case noActiveCapture = "no_active_capture"
    case discardedTooShort = "discarded_too_short"
    case cancelled = "cancelled"
    case rejectedUntrusted = "rejected_untrusted"
    case rejectedRecipientMismatch = "rejected_recipient_mismatch"
}

public struct CaptureCommitResult: Equatable, Hashable, Sendable {
    public let status: CaptureCommitStatus
    public let committedCapture: CommittedExpressCapture?
    public let boundThreadId: String?
    public let attemptedThreadId: String?

    public init(
        status: CaptureCommitStatus,
        committedCapture: CommittedExpressCapture? = nil,
        boundThreadId: String? = nil,
        attemptedThreadId: String? = nil
    ) {
        self.status = status
        self.committedCapture = committedCapture
        self.boundThreadId = boundThreadId
        self.attemptedThreadId = attemptedThreadId
    }
}

public struct CaptureStartOutcome: Equatable, Hashable, Sendable {
    public let startedCapture: ActiveExpressCapture?
    public let preemptedPreviousResult: CaptureCommitResult?
    public let rejectedReason: CaptureCommitStatus?

    public init(
        startedCapture: ActiveExpressCapture?,
        preemptedPreviousResult: CaptureCommitResult? = nil,
        rejectedReason: CaptureCommitStatus? = nil
    ) {
        self.startedCapture = startedCapture
        self.preemptedPreviousResult = preemptedPreviousResult
        self.rejectedReason = rejectedReason
    }
}

/// Per-thread draft, pane, Horizon audio ripple, and single-owner Express capture coordinator.
///
/// Guarantees that rapid-fire Walkie/Video Circle across pinned chats or mid-hold thread switches
/// NEVER misroute audio/video clips to the wrong recipient, and `wipeForAccountDeletion()` leaves
/// zero residual ripples, drafts, panes, or active recordings.
public struct WalkieFlowSessionState: Equatable, Sendable {
    public private(set) var activeThreadId: String?
    public private(set) var activeCapture: ActiveExpressCapture?
    private var nextCaptureSeq: Int64 = 1
    private var threadDrafts: [String: ThreadComposerDraft] = [:]
    private var threadDraftOrder: [String] = []
    private var threadPanes: [String: ThreadFlowPane] = [:]
    private var horizonRipples: [String: WalkieHorizonRipple] = [:]
    private var horizonRippleOrder: [String] = []
    private var committedLedger: [CommittedExpressCapture] = []

    public init() {}

    public var isCompletelyClean: Bool {
        activeThreadId == nil
            && activeCapture == nil
            && threadDrafts.isEmpty
            && threadPanes.isEmpty
            && horizonRipples.isEmpty
            && committedLedger.isEmpty
    }

    public func committedCaptures() -> [CommittedExpressCapture] {
        committedLedger
    }

    public func draftForThread(_ threadId: String) -> ThreadComposerDraft {
        let clean = threadId.trimmingCharacters(in: .whitespacesAndNewlines)
        return threadDrafts[clean] ?? ThreadComposerDraft(threadId: clean)
    }

    public func savedDraftThreadIds() -> Set<String> {
        Set(threadDrafts.keys)
    }

    public func paneForThread(_ threadId: String) -> ThreadFlowPane {
        let clean = threadId.trimmingCharacters(in: .whitespacesAndNewlines)
        return threadPanes[clean] ?? .chat
    }

    public mutating func setPaneForThread(_ threadId: String, pane: ThreadFlowPane) {
        let clean = threadId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        if pane == .chat {
            threadPanes.removeValue(forKey: clean)
        } else {
            threadPanes[clean] = pane
        }
    }

    public mutating func updateDraft(
        threadId: String,
        text: String,
        replyToMessageId: String? = nil,
        spoilerArmed: Bool = false,
        nowMs: Int64 = 0
    ) {
        let clean = threadId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        let cleanReply =
            replyToMessageId?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let nonBlankReply = (cleanReply?.isEmpty == false) ? cleanReply : nil
        let draft = ThreadComposerDraft(
            threadId: clean,
            text: text,
            replyToMessageId: nonBlankReply,
            spoilerArmed: spoilerArmed,
            updatedAtMs: nowMs
        )
        if draft.isNonEmpty {
            if threadDrafts[clean] == nil {
                threadDraftOrder.append(clean)
            }
            threadDrafts[clean] = draft
        } else {
            threadDrafts.removeValue(forKey: clean)
            threadDraftOrder.removeAll { $0 == clean }
        }
    }

    /// Switches active thread while isolating or cleanly finalizing any in-flight recording.
    @discardableResult
    public mutating func switchThread(
        newThreadId: String?,
        nowMs: Int64,
        capturePolicy: ThreadSwitchCapturePolicy = .cancelActive
    ) -> CaptureCommitResult? {
        let trimmed = newThreadId?.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanTarget = (trimmed?.isEmpty == false) ? trimmed : nil
        var outcome: CaptureCommitResult?
        if let inFlight = activeCapture, inFlight.boundThreadId != cleanTarget {
            switch capturePolicy {
            case .cancelActive:
                outcome = cancelActiveCapture()
            case .finalizeToOriginalThread:
                outcome = commitActiveCapture(
                    expectedThreadId: inFlight.boundThreadId,
                    nowMs: nowMs
                )
            }
        }
        activeThreadId = cleanTarget
        return outcome
    }

    /// Begins a Walkie PTT or Video Circle capture bound immutably to `config.threadId`, preempting
    /// any previous chat's capture under `preemptPolicy` so rapid-fire Walkie across 3 pinned chats
    /// never cross-routes audio/video to the next contact.
    public mutating func startCapture(
        config: ChatRowSwipeConfig,
        mode: ExpressCaptureMode,
        nowMs: Int64,
        preemptPolicy: PreemptCapturePolicy = .finalizeIfValidElseCancel
    ) -> CaptureStartOutcome {
        let targetThread = config.threadId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !targetThread.isEmpty && config.isTrusted && !config.isGuest else {
            return CaptureStartOutcome(startedCapture: nil, rejectedReason: .rejectedUntrusted)
        }

        var preempted: CaptureCommitResult?
        if let existing = activeCapture {
            switch preemptPolicy {
            case .finalizeIfValidElseCancel:
                preempted = commitActiveCapture(
                    expectedThreadId: existing.boundThreadId,
                    nowMs: nowMs
                )
            case .cancelPrevious:
                preempted = cancelActiveCapture()
            }
        }

        let captureId = "cap-\(nextCaptureSeq)"
        nextCaptureSeq += 1
        let rail = mode == .walkiePtt ? config.resolvedWalkieRail() : nil
        let created = ActiveExpressCapture(
            captureId: captureId,
            boundThreadId: targetThread,
            threadKind: config.threadKind,
            mode: mode,
            transportRail: rail,
            startedAtMs: nowMs,
            captionsEnabled: config.captionsEnabled,
            captionLanguageTag: config.captionsEnabled ? config.captionLanguageTag : nil
        )
        activeCapture = created
        if let ripple = WalkieHorizonRippleEmitter.emit(
            peerId: targetThread,
            mode: mode,
            startedAtMs: nowMs,
            requestedTtlMs: mode.maxDurationMs
        ) {
            upsertRipple(ripple)
        }
        return CaptureStartOutcome(
            startedCapture: created,
            preemptedPreviousResult: preempted
        )
    }

    public mutating func updateLiveTranscript(
        expectedThreadId: String,
        rawTranscript: String
    ) -> Bool {
        let clean = expectedThreadId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard var current = activeCapture,
            current.boundThreadId == clean,
            current.captionsEnabled
        else {
            return false
        }
        current.liveTranscriptPreview = WalkieFlowPolicy.sanitizeCaptionPreview(rawTranscript)
        activeCapture = current
        return true
    }

    public mutating func escalateActiveToVideoCircle(
        expectedThreadId: String,
        nowMs: Int64
    ) -> Bool {
        let clean = expectedThreadId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let current = activeCapture, current.boundThreadId == clean else { return false }
        if current.mode == .videoCircle { return true }
        activeCapture = ActiveExpressCapture(
            captureId: current.captureId,
            boundThreadId: current.boundThreadId,
            threadKind: current.threadKind,
            mode: .videoCircle,
            transportRail: nil,
            startedAtMs: current.startedAtMs,
            captionsEnabled: current.captionsEnabled,
            captionLanguageTag: current.captionLanguageTag,
            liveTranscriptPreview: current.liveTranscriptPreview
        )
        if let ripple = WalkieHorizonRippleEmitter.emit(
            peerId: current.boundThreadId,
            mode: .videoCircle,
            startedAtMs: nowMs,
            requestedTtlMs: ExpressCaptureMode.videoCircle.maxDurationMs
        ) {
            upsertRipple(ripple)
        }
        return true
    }

    @discardableResult
    public mutating func cancelActiveCapture() -> CaptureCommitResult {
        guard let current = activeCapture else {
            return CaptureCommitResult(status: .noActiveCapture)
        }
        activeCapture = nil
        removeRipple(peerId: current.boundThreadId)
        return CaptureCommitResult(status: .cancelled, boundThreadId: current.boundThreadId)
    }

    /// Finalizes the active capture ONLY if `expectedThreadId` matches `boundThreadId` (fail-closed
    /// cancellation on mismatch!). Clamps Walkie to `400..30_000ms` and Video Circle to
    /// `1_000..15_000ms`.
    public mutating func commitActiveCapture(
        expectedThreadId: String?,
        nowMs: Int64
    ) -> CaptureCommitResult {
        guard let current = activeCapture else {
            return CaptureCommitResult(status: .noActiveCapture)
        }
        activeCapture = nil
        removeRipple(peerId: current.boundThreadId)

        let trimmed = expectedThreadId?.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanExpected = (trimmed?.isEmpty == false) ? trimmed : nil
        if let cleanExpected, cleanExpected != current.boundThreadId {
            return CaptureCommitResult(
                status: .rejectedRecipientMismatch,
                boundThreadId: current.boundThreadId,
                attemptedThreadId: cleanExpected
            )
        }

        let rawElapsed = max(0, nowMs - current.startedAtMs)
        if rawElapsed < current.mode.minDurationMs {
            return CaptureCommitResult(
                status: .discardedTooShort,
                boundThreadId: current.boundThreadId
            )
        }

        let clampedDuration: Int64
        switch current.mode {
        case .walkiePtt:
            clampedDuration = WalkieFlowPolicy.clampWalkieDurationMs(rawElapsed)
        case .videoCircle:
            clampedDuration = WalkieFlowPolicy.clampVideoCircleDurationMs(rawElapsed)
        }
        let cropSpec = current.mode == .videoCircle ? VideoCircleCropSpec() : nil
        let committed = CommittedExpressCapture(
            captureId: current.captureId,
            recipientThreadId: current.boundThreadId,
            threadKind: current.threadKind,
            mode: current.mode,
            durationMs: clampedDuration,
            maxAllowedDurationMs: current.mode.maxDurationMs,
            transportRail: current.transportRail,
            appGroupSoundCompatible:
                current.mode == .walkiePtt
                && clampedDuration <= WalkieFlowPolicy.walkieMaxDurationMs,
            captions: WalkieCaptionsMetadata(
                enabled: current.captionsEnabled,
                languageTag: current.captionLanguageTag,
                transcriptPreview: current.captionsEnabled ? current.liveTranscriptPreview : ""
            ),
            videoCropSpec: cropSpec
        )
        committedLedger.append(committed)
        return CaptureCommitResult(
            status: .committed,
            committedCapture: committed,
            boundThreadId: current.boundThreadId
        )
    }

    @discardableResult
    public mutating func recordPeerHorizonRipple(
        peerId: String,
        mode: ExpressCaptureMode,
        startedAtMs: Int64,
        requestedTtlMs: Int64? = nil
    ) -> WalkieHorizonRipple? {
        guard
            let ripple = WalkieHorizonRippleEmitter.emit(
                peerId: peerId,
                mode: mode,
                startedAtMs: startedAtMs,
                requestedTtlMs: requestedTtlMs
            )
        else {
            return nil
        }
        upsertRipple(ripple)
        return ripple
    }

    /// Prunes expired ripples and returns active Horizon audio ripples in deterministic order.
    public mutating func activeHorizonRipples(nowMs: Int64) -> [WalkieHorizonRipple] {
        var active: [WalkieHorizonRipple] = []
        var remainingOrder: [String] = []
        for peerId in horizonRippleOrder {
            if let ripple = horizonRipples[peerId], ripple.isActiveAt(nowMs: nowMs) {
                remainingOrder.append(peerId)
                active.append(ripple)
            } else {
                horizonRipples.removeValue(forKey: peerId)
            }
        }
        horizonRippleOrder = remainingOrder
        return active
    }

    /// Wipes all volatile state for a single deleted/blocked peer or left group.
    public mutating func eraseThread(_ threadId: String) {
        let clean = threadId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return }
        if activeThreadId == clean { activeThreadId = nil }
        if activeCapture?.boundThreadId == clean { activeCapture = nil }
        threadDrafts.removeValue(forKey: clean)
        threadDraftOrder.removeAll { $0 == clean }
        threadPanes.removeValue(forKey: clean)
        removeRipple(peerId: clean)
        committedLedger.removeAll { $0.recipientThreadId == clean }
    }

    /// Atomic local erasure on account deletion — leaves zero residual drafts, ripples, or clips.
    public mutating func wipeForAccountDeletion() {
        activeThreadId = nil
        activeCapture = nil
        nextCaptureSeq = 1
        threadDrafts.removeAll()
        threadDraftOrder.removeAll()
        threadPanes.removeAll()
        horizonRipples.removeAll()
        horizonRippleOrder.removeAll()
        committedLedger.removeAll()
    }

    private mutating func upsertRipple(_ ripple: WalkieHorizonRipple) {
        if horizonRipples[ripple.peerId] == nil {
            horizonRippleOrder.append(ripple.peerId)
        }
        horizonRipples[ripple.peerId] = ripple
    }

    private mutating func removeRipple(peerId: String) {
        horizonRipples.removeValue(forKey: peerId)
        horizonRippleOrder.removeAll { $0 == peerId }
    }
}
