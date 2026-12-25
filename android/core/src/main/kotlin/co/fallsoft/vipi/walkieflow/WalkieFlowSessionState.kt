package co.fallsoft.vipi.walkieflow

/** Isolated per-thread composer draft so text/reply state never bleeds across threads. */
data class ThreadComposerDraft(
    val threadId: String,
    val text: String = "",
    val replyToMessageId: String? = null,
    val spoilerArmed: Boolean = false,
    val updatedAtMs: Long = 0L,
) {
    val isNonEmpty: Boolean
        get() = text.isNotEmpty() || replyToMessageId != null || spoilerArmed
}

/** Single-owner active Express recording bound immutably to [boundThreadId]. */
data class ActiveExpressCapture(
    val captureId: String,
    val boundThreadId: String,
    val threadKind: ChatThreadKind,
    val mode: ExpressCaptureMode,
    val transportRail: WalkieTransportRail?,
    val startedAtMs: Long,
    val captionsEnabled: Boolean,
    val captionLanguageTag: String?,
    val liveTranscriptPreview: String = "",
)

enum class PreemptCapturePolicy(val wire: String) {
    FINALIZE_IF_VALID_ELSE_CANCEL("finalize_if_valid_else_cancel"),
    CANCEL_PREVIOUS("cancel_previous");

    companion object {
        fun fromWire(raw: String?): PreemptCapturePolicy? = entries.firstOrNull { it.wire == raw }
    }
}

enum class ThreadSwitchCapturePolicy(val wire: String) {
    CANCEL_ACTIVE("cancel_active"),
    FINALIZE_TO_ORIGINAL_THREAD("finalize_to_original_thread");

    companion object {
        fun fromWire(raw: String?): ThreadSwitchCapturePolicy? = entries.firstOrNull {
            it.wire == raw
        }
    }
}

enum class CaptureCommitStatus(val wire: String) {
    COMMITTED("committed"),
    NO_ACTIVE_CAPTURE("no_active_capture"),
    DISCARDED_TOO_SHORT("discarded_too_short"),
    CANCELLED("cancelled"),
    REJECTED_UNTRUSTED("rejected_untrusted"),
    REJECTED_RECIPIENT_MISMATCH("rejected_recipient_mismatch"),
}

data class CaptureCommitResult(
    val status: CaptureCommitStatus,
    val committedCapture: CommittedExpressCapture? = null,
    val boundThreadId: String? = null,
    val attemptedThreadId: String? = null,
)

data class CaptureStartOutcome(
    val startedCapture: ActiveExpressCapture?,
    val preemptedPreviousResult: CaptureCommitResult? = null,
    val rejectedReason: CaptureCommitStatus? = null,
)

/**
 * Per-thread draft, pane, Horizon audio ripple, and single-owner Express capture coordinator.
 *
 * Guarantees that rapid-fire Walkie/Video Circle across pinned chats or mid-hold thread switches
 * NEVER misroute audio/video clips to the wrong recipient, and `wipeForAccountDeletion()` leaves
 * zero residual ripples, drafts, panes, or active recordings.
 */
class WalkieFlowSessionState {
    var activeThreadId: String? = null
        private set

    var activeCapture: ActiveExpressCapture? = null
        private set

    private var nextCaptureSeq: Long = 1L
    private val threadDrafts = LinkedHashMap<String, ThreadComposerDraft>()
    private val threadPanes = LinkedHashMap<String, ThreadFlowPane>()
    private val horizonRipples = LinkedHashMap<String, WalkieHorizonRipple>()
    private val committedLedger = ArrayList<CommittedExpressCapture>()

    val isCompletelyClean: Boolean
        get() =
            activeThreadId == null &&
                activeCapture == null &&
                threadDrafts.isEmpty() &&
                threadPanes.isEmpty() &&
                horizonRipples.isEmpty() &&
                committedLedger.isEmpty()

    fun committedCaptures(): List<CommittedExpressCapture> = committedLedger.toList()

    fun draftForThread(threadId: String): ThreadComposerDraft =
        threadDrafts[threadId.trim()] ?: ThreadComposerDraft(threadId = threadId.trim())

    fun savedDraftThreadIds(): Set<String> = LinkedHashSet(threadDrafts.keys)

    fun paneForThread(threadId: String): ThreadFlowPane =
        threadPanes[threadId.trim()] ?: ThreadFlowPane.CHAT

    fun setPaneForThread(threadId: String, pane: ThreadFlowPane) {
        val clean = threadId.trim()
        if (clean.isEmpty()) return
        if (pane == ThreadFlowPane.CHAT) {
            threadPanes.remove(clean)
        } else {
            threadPanes[clean] = pane
        }
    }

    fun updateDraft(
        threadId: String,
        text: String,
        replyToMessageId: String? = null,
        spoilerArmed: Boolean = false,
        nowMs: Long = 0L,
    ) {
        val clean = threadId.trim()
        if (clean.isEmpty()) return
        val draft =
            ThreadComposerDraft(
                threadId = clean,
                text = text,
                replyToMessageId = replyToMessageId?.trim()?.takeIf { it.isNotEmpty() },
                spoilerArmed = spoilerArmed,
                updatedAtMs = nowMs,
            )
        if (draft.isNonEmpty) {
            threadDrafts[clean] = draft
        } else {
            threadDrafts.remove(clean)
        }
    }

    /** Switches active thread while isolating or cleanly finalizing any in-flight recording. */
    fun switchThread(
        newThreadId: String?,
        nowMs: Long,
        capturePolicy: ThreadSwitchCapturePolicy = ThreadSwitchCapturePolicy.CANCEL_ACTIVE,
    ): CaptureCommitResult? {
        val cleanTarget = newThreadId?.trim()?.takeIf { it.isNotEmpty() }
        val inFlight = activeCapture
        var captureOutcome: CaptureCommitResult? = null
        if (inFlight != null && inFlight.boundThreadId != cleanTarget) {
            captureOutcome =
                when (capturePolicy) {
                    ThreadSwitchCapturePolicy.CANCEL_ACTIVE -> cancelActiveCapture()
                    ThreadSwitchCapturePolicy.FINALIZE_TO_ORIGINAL_THREAD ->
                        commitActiveCapture(
                            expectedThreadId = inFlight.boundThreadId,
                            nowMs = nowMs,
                        )
                }
        }
        activeThreadId = cleanTarget
        return captureOutcome
    }

    /**
     * Begins a Walkie PTT or Video Circle capture bound immutably to `config.threadId`, preempting
     * any previous chat's capture under [preemptPolicy] so rapid-fire Walkie across 3 pinned chats
     * never cross-routes audio/video to the next contact.
     */
    fun startCapture(
        config: ChatRowSwipeConfig,
        mode: ExpressCaptureMode,
        nowMs: Long,
        preemptPolicy: PreemptCapturePolicy = PreemptCapturePolicy.FINALIZE_IF_VALID_ELSE_CANCEL,
    ): CaptureStartOutcome {
        val targetThread = config.threadId.trim()
        if (targetThread.isEmpty() || !config.isTrusted || config.isGuest) {
            return CaptureStartOutcome(
                startedCapture = null,
                rejectedReason = CaptureCommitStatus.REJECTED_UNTRUSTED,
            )
        }

        var preempted: CaptureCommitResult? = null
        val existing = activeCapture
        if (existing != null) {
            preempted =
                when (preemptPolicy) {
                    PreemptCapturePolicy.FINALIZE_IF_VALID_ELSE_CANCEL ->
                        commitActiveCapture(
                            expectedThreadId = existing.boundThreadId,
                            nowMs = nowMs,
                        )
                    PreemptCapturePolicy.CANCEL_PREVIOUS -> cancelActiveCapture()
                }
        }

        val captureId = "cap-${nextCaptureSeq++}"
        val rail = if (mode == ExpressCaptureMode.WALKIE_PTT) config.resolvedWalkieRail() else null
        val created =
            ActiveExpressCapture(
                captureId = captureId,
                boundThreadId = targetThread,
                threadKind = config.threadKind,
                mode = mode,
                transportRail = rail,
                startedAtMs = nowMs,
                captionsEnabled = config.captionsEnabled,
                captionLanguageTag =
                    if (config.captionsEnabled) config.captionLanguageTag else null,
            )
        activeCapture = created
        WalkieHorizonRippleEmitter.emit(
                peerId = targetThread,
                mode = mode,
                startedAtMs = nowMs,
                requestedTtlMs = mode.maxDurationMs,
            )
            ?.let { horizonRipples[targetThread] = it }
        return CaptureStartOutcome(
            startedCapture = created,
            preemptedPreviousResult = preempted,
        )
    }

    fun updateLiveTranscript(expectedThreadId: String, rawTranscript: String): Boolean {
        val current = activeCapture ?: return false
        if (current.boundThreadId != expectedThreadId.trim()) return false
        if (!current.captionsEnabled) return false
        activeCapture =
            current.copy(
                liveTranscriptPreview = WalkieFlowPolicy.sanitizeCaptionPreview(rawTranscript)
            )
        return true
    }

    fun escalateActiveToVideoCircle(expectedThreadId: String, nowMs: Long): Boolean {
        val current = activeCapture ?: return false
        if (current.boundThreadId != expectedThreadId.trim()) return false
        if (current.mode == ExpressCaptureMode.VIDEO_CIRCLE) return true
        activeCapture =
            current.copy(
                mode = ExpressCaptureMode.VIDEO_CIRCLE,
                transportRail = null,
            )
        WalkieHorizonRippleEmitter.emit(
                peerId = current.boundThreadId,
                mode = ExpressCaptureMode.VIDEO_CIRCLE,
                startedAtMs = nowMs,
                requestedTtlMs = ExpressCaptureMode.VIDEO_CIRCLE.maxDurationMs,
            )
            ?.let { horizonRipples[current.boundThreadId] = it }
        return true
    }

    fun cancelActiveCapture(): CaptureCommitResult {
        val current =
            activeCapture
                ?: return CaptureCommitResult(status = CaptureCommitStatus.NO_ACTIVE_CAPTURE)
        activeCapture = null
        horizonRipples.remove(current.boundThreadId)
        return CaptureCommitResult(
            status = CaptureCommitStatus.CANCELLED,
            boundThreadId = current.boundThreadId,
        )
    }

    /**
     * Finalizes the active capture ONLY if [expectedThreadId] matches `boundThreadId` (fail-closed
     * cancellation on mismatch!). Clamps Walkie to `400..30_000ms` and Video Circle to
     * `1_000..15_000ms`.
     */
    fun commitActiveCapture(expectedThreadId: String?, nowMs: Long): CaptureCommitResult {
        val current =
            activeCapture
                ?: return CaptureCommitResult(status = CaptureCommitStatus.NO_ACTIVE_CAPTURE)
        activeCapture = null
        horizonRipples.remove(current.boundThreadId)

        val cleanExpected = expectedThreadId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanExpected != null && cleanExpected != current.boundThreadId) {
            return CaptureCommitResult(
                status = CaptureCommitStatus.REJECTED_RECIPIENT_MISMATCH,
                boundThreadId = current.boundThreadId,
                attemptedThreadId = cleanExpected,
            )
        }

        val rawElapsed = (nowMs - current.startedAtMs).coerceAtLeast(0L)
        if (rawElapsed < current.mode.minDurationMs) {
            return CaptureCommitResult(
                status = CaptureCommitStatus.DISCARDED_TOO_SHORT,
                boundThreadId = current.boundThreadId,
            )
        }

        val clampedDuration =
            when (current.mode) {
                ExpressCaptureMode.WALKIE_PTT -> WalkieFlowPolicy.clampWalkieDurationMs(rawElapsed)
                ExpressCaptureMode.VIDEO_CIRCLE ->
                    WalkieFlowPolicy.clampVideoCircleDurationMs(rawElapsed)
            }
        val cropSpec =
            if (current.mode == ExpressCaptureMode.VIDEO_CIRCLE) VideoCircleCropSpec() else null
        val committed =
            CommittedExpressCapture(
                captureId = current.captureId,
                recipientThreadId = current.boundThreadId,
                threadKind = current.threadKind,
                mode = current.mode,
                durationMs = clampedDuration,
                maxAllowedDurationMs = current.mode.maxDurationMs,
                transportRail = current.transportRail,
                appGroupSoundCompatible =
                    current.mode == ExpressCaptureMode.WALKIE_PTT &&
                        clampedDuration <= WalkieFlowPolicy.WALKIE_MAX_DURATION_MS,
                captions =
                    WalkieCaptionsMetadata(
                        enabled = current.captionsEnabled,
                        languageTag = current.captionLanguageTag,
                        transcriptPreview =
                            if (current.captionsEnabled) current.liveTranscriptPreview else "",
                    ),
                videoCropSpec = cropSpec,
            )
        committedLedger += committed
        return CaptureCommitResult(
            status = CaptureCommitStatus.COMMITTED,
            committedCapture = committed,
            boundThreadId = current.boundThreadId,
        )
    }

    fun recordPeerHorizonRipple(
        peerId: String,
        mode: ExpressCaptureMode,
        startedAtMs: Long,
        requestedTtlMs: Long? = null,
    ): WalkieHorizonRipple? {
        val ripple =
            WalkieHorizonRippleEmitter.emit(
                peerId = peerId,
                mode = mode,
                startedAtMs = startedAtMs,
                requestedTtlMs = requestedTtlMs,
            ) ?: return null
        horizonRipples[ripple.peerId] = ripple
        return ripple
    }

    /** Prunes expired ripples and returns active Horizon audio ripples in deterministic order. */
    fun activeHorizonRipples(nowMs: Long): List<WalkieHorizonRipple> {
        val expiredKeys =
            horizonRipples.entries.filter { !it.value.isActiveAt(nowMs) }.map { it.key }
        for (key in expiredKeys) {
            horizonRipples.remove(key)
        }
        return horizonRipples.values.toList()
    }

    /** Wipes all volatile state for a single deleted/blocked peer or left group. */
    fun eraseThread(threadId: String) {
        val clean = threadId.trim()
        if (clean.isEmpty()) return
        if (activeThreadId == clean) activeThreadId = null
        if (activeCapture?.boundThreadId == clean) activeCapture = null
        threadDrafts.remove(clean)
        threadPanes.remove(clean)
        horizonRipples.remove(clean)
        committedLedger.removeAll { it.recipientThreadId == clean }
    }

    /**
     * Atomic local erasure on account deletion — leaves zero residual drafts, ripples, or clips.
     */
    fun wipeForAccountDeletion() {
        activeThreadId = null
        activeCapture = null
        nextCaptureSeq = 1L
        threadDrafts.clear()
        threadPanes.clear()
        horizonRipples.clear()
        committedLedger.clear()
    }
}
