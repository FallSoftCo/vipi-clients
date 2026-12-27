package co.fallsoft.vipi.walkieflow

/**
 * Canonical constants, RTL locale normalizer, value models, accessibility custom action
 * descriptors, and ephemeral Horizon audio ripple emitter for Floor `0` Inline Leading-Swipe Walkie
 * PTT -> Video Circle (`<= 15s`) and In-Thread Rightward Flow (`Chat -> Plans & Play -> Media,
 * Radio & Capsules`).
 */
object WalkieFlowPolicy {
    const val SCHEMA_VERSION = 1

    val RTL_LANGUAGE_CODES: Set<String> = setOf("ar", "he", "fa", "ur", "ug")

    const val TOUCH_SLOP_DP = 10
    const val LEADING_EDGE_POP_DP = 20
    const val HORIZONTAL_DOMINANCE_RATIO_BP = 14_000
    const val BUBBLE_HORIZONTAL_DOMINANCE_RATIO_BP = 18_000

    const val WALKIE_DETENT_DP = 48
    const val WALKIE_CANCEL_HYSTERESIS_DP = 32
    const val VIDEO_CIRCLE_DETENT_DP = 132
    const val VIDEO_CIRCLE_CANCEL_HYSTERESIS_DP = 88
    const val EXPRESS_MAX_RUBBERBAND_DP = 180

    const val CALL_ME_TRAY_WIDTH_DP = 92
    const val CALL_ME_REVEAL_THRESHOLD_DP = 52
    const val CALL_ME_WALKIE_DETENT_DP = 116
    const val CALL_ME_WALKIE_CANCEL_HYSTERESIS_DP = 88
    const val CALL_ME_VIDEO_CIRCLE_DETENT_DP = 184
    const val CALL_ME_VIDEO_CIRCLE_CANCEL_HYSTERESIS_DP = 140
    const val CALL_ME_EXPRESS_MAX_RUBBERBAND_DP = 228

    const val TRIAGE_REVEAL_THRESHOLD_DP = 64
    const val TRIAGE_TRAY_WIDTH_DP = 148
    const val TRIAGE_GUEST_REVEAL_THRESHOLD_DP = 34
    const val TRIAGE_GUEST_TRAY_WIDTH_DP = 76
    const val TRIAGE_OVERSHOOT_ALLOWANCE_DP = 20

    const val WALKIE_MIN_DURATION_MS = 400L
    const val WALKIE_MAX_DURATION_MS = 30_000L
    const val VIDEO_CIRCLE_MIN_DURATION_MS = 1_000L
    const val VIDEO_CIRCLE_MAX_DURATION_MS = 15_000L
    const val VIDEO_CIRCLE_ASPECT_RATIO = "1:1"
    const val VIDEO_CIRCLE_CROP_MASK = "circle"
    const val VIDEO_CIRCLE_FRAME_PX = 360
    const val MAX_CAPTION_CHARS = 280

    const val HORIZON_RIPPLE_MIN_TTL_MS = 1_000L
    const val HORIZON_RIPPLE_MAX_TTL_MS = 30_000L

    const val SYSTEM_BACK_EDGE_MAX_FRACTION = 0.08
    const val SYSTEM_BACK_EDGE_RTL_MIN_FRACTION = 0.92
    const val PANE_SWIPE_COMMIT_DP = 72
    const val PANE_FLING_MIN_DRAG_DP = 24
    const val PANE_FLING_VELOCITY_DP_PER_SEC = 550

    const val BUBBLE_REPLY_RESISTANCE_START_DP = 44
    const val BUBBLE_REPLY_RESISTANCE_PERCENT = 35
    const val BUBBLE_REPLY_ARM_DP = 56
    const val BUBBLE_REPLY_DISARM_DP = 52
    const val BUBBLE_REPLY_MAX_DP = 76
    const val BUBBLE_PANE_ESCAPE_COMMIT_DP = 120

    const val PLUS_SHEET_ROW_COUNT = 3
    const val PLUS_SHEET_MAX_TILES_PER_ROW = 4
    const val PLUS_SHEET_MAX_TOTAL_TILES = 12
    const val PLUS_SHEET_MAX_SPARKLE_DOTS = 2

    const val MOTION_SPRING_MS = 280
    const val MOTION_REDUCED_FADE_MS = 120

    /** Canonical primary language code normalizer supporting legacy `iw` -> `he`. */
    fun canonicalLanguageCode(localeTag: String?): String {
        val raw = localeTag?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val primary = raw.replace('_', '-').lowercase().substringBefore('-')
        return if (primary == "iw") "he" else primary
    }

    /** Returns `true` for RTL script locales (`ar`, `he`, `fa`, `ur`, `ug`). */
    fun isRtlLocale(localeTag: String?): Boolean =
        canonicalLanguageCode(localeTag) in RTL_LANGUAGE_CODES

    /** Clamps Walkie-Talkie PTT duration strictly into `400..30_000` ms (`< 30s` iOS App Group). */
    fun clampWalkieDurationMs(rawDurationMs: Long): Long =
        rawDurationMs.coerceIn(WALKIE_MIN_DURATION_MS, WALKIE_MAX_DURATION_MS)

    /** Clamps Instant Video Circle duration strictly into `1_000..15_000` ms (`<= 15s`). */
    fun clampVideoCircleDurationMs(rawDurationMs: Long): Long =
        rawDurationMs.coerceIn(VIDEO_CIRCLE_MIN_DURATION_MS, VIDEO_CIRCLE_MAX_DURATION_MS)

    /** Collapses internal whitespace/newlines and bounds sender-attached captions cleanly. */
    fun sanitizeCaptionPreview(rawCaption: String?): String {
        val raw = rawCaption?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val collapsed = raw.split(Regex("\\s+")).joinToString(" ")
        return if (collapsed.length <= MAX_CAPTION_CHARS) collapsed
        else collapsed.substring(0, MAX_CAPTION_CHARS)
    }
}

enum class ChatThreadKind(val wire: String) {
    DIRECT("direct"),
    GROUP("group");

    companion object {
        fun fromWire(raw: String?): ChatThreadKind? = entries.firstOrNull { it.wire == raw }
    }
}

enum class SwipeDirectionLock(val wire: String) {
    UNLOCKED("unlocked"),
    EXPRESS("express"),
    TRIAGE("triage"),
    VERTICAL_REJECTED("vertical_rejected"),
    SYSTEM_EDGE_REJECTED("system_edge_rejected"),
}

enum class ExpressCaptureMode(val wire: String, val maxDurationMs: Long, val minDurationMs: Long) {
    WALKIE_PTT(
        wire = "walkie_ptt",
        maxDurationMs = WalkieFlowPolicy.WALKIE_MAX_DURATION_MS,
        minDurationMs = WalkieFlowPolicy.WALKIE_MIN_DURATION_MS,
    ),
    VIDEO_CIRCLE(
        wire = "video_circle",
        maxDurationMs = WalkieFlowPolicy.VIDEO_CIRCLE_MAX_DURATION_MS,
        minDurationMs = WalkieFlowPolicy.VIDEO_CIRCLE_MIN_DURATION_MS,
    );

    companion object {
        fun fromWire(raw: String?): ExpressCaptureMode? = entries.firstOrNull { it.wire == raw }
    }
}

enum class WalkieTransportRail(val wire: String) {
    VOICE_CLIP_APP_GROUP_MVP("voice_clip_app_group_mvp"),
    PT_CHANNEL_MANAGER("pt_channel_manager"),
}

enum class TriageActionKind(val wire: String) {
    PIN("pin"),
    UNREAD("unread"),
    MUTE("mute"),
    ARCHIVE("archive"),
}

enum class ChatRowSwipePhase(val wire: String) {
    IDLE("idle"),
    CALL_ME_PEEK("call_me_peek"),
    CALL_ME_ARMED("call_me_armed"),
    EXPRESS_PEEK("express_peek"),
    EXPRESS_WALKIE_PTT("express_walkie_ptt"),
    EXPRESS_VIDEO_CIRCLE("express_video_circle"),
    EXPRESS_CANCEL_ZONE("express_cancel_zone"),
    TRIAGE_PEEK("triage_peek"),
    TRIAGE_ARMED("triage_armed"),
    TRIAGE_SETTLED_OPEN("triage_settled_open"),
    REJECTED_UNTRUSTED("rejected_untrusted"),
    REJECTED_AXIS_OR_EDGE("rejected_axis_or_edge"),
}

/** Stable VoiceOver / TalkBack custom action descriptor for a Floor `0` Chat List row. */
data class ChatRowAccessibilityAction(
    val id: String,
    val label: String,
    val category: String,
)

/** Square `1:1` circular crop geometry locked for all `<= 15s` Instant Video Circles. */
data class VideoCircleCropSpec(
    val aspectRatio: String = WalkieFlowPolicy.VIDEO_CIRCLE_ASPECT_RATIO,
    val cropMask: String = WalkieFlowPolicy.VIDEO_CIRCLE_CROP_MASK,
    val frameDimensionPx: Int = WalkieFlowPolicy.VIDEO_CIRCLE_FRAME_PX,
)

/** Captions metadata attached to Walkie-Talkie PTT or Instant Video Circle captures. */
data class WalkieCaptionsMetadata(
    val enabled: Boolean,
    val languageTag: String?,
    val transcriptPreview: String,
)

/** Finalized Express capture payload strictly bound to a single validated recipient thread. */
data class CommittedExpressCapture(
    val captureId: String,
    val recipientThreadId: String,
    val threadKind: ChatThreadKind,
    val mode: ExpressCaptureMode,
    val durationMs: Long,
    val maxAllowedDurationMs: Long,
    val transportRail: WalkieTransportRail?,
    val appGroupSoundCompatible: Boolean,
    val captions: WalkieCaptionsMetadata,
    val videoCropSpec: VideoCircleCropSpec?,
)

/**
 * Ephemeral, non-persisted visual pulse descriptor emitted into Floor `+0.5 Horizon` while a peer
 * or local user is active in Walkie PTT or Video Circle. Zero transcript or audio content leaks.
 */
data class WalkieHorizonRipple(
    val peerId: String,
    val mode: ExpressCaptureMode,
    val startedAtMs: Long,
    val expiresAtMs: Long,
    val isPersisted: Boolean = false,
    val leaksContentPreview: Boolean = false,
) {
    fun isActiveAt(nowMs: Long): Boolean = nowMs in startedAtMs until expiresAtMs
}

object WalkieHorizonRippleEmitter {
    fun emit(
        peerId: String,
        mode: ExpressCaptureMode,
        startedAtMs: Long,
        requestedTtlMs: Long? = null,
    ): WalkieHorizonRipple? {
        val cleanPeer = peerId.trim()
        if (cleanPeer.isEmpty() || startedAtMs < 0L) return null
        val defaultTtl = mode.maxDurationMs
        val clampedTtl =
            (requestedTtlMs ?: defaultTtl).coerceIn(
                WalkieFlowPolicy.HORIZON_RIPPLE_MIN_TTL_MS,
                WalkieFlowPolicy.HORIZON_RIPPLE_MAX_TTL_MS,
            )
        return WalkieHorizonRipple(
            peerId = cleanPeer,
            mode = mode,
            startedAtMs = startedAtMs,
            expiresAtMs = startedAtMs + clampedTtl,
            isPersisted = false,
            leaksContentPreview = false,
        )
    }
}
