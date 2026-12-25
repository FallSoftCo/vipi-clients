package co.fallsoft.vipi.mediaradio

import co.fallsoft.vipi.chat.CollabWireObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Deterministic NTP-offset E2EE Anchor State for YouTube Watch Together (`Layer 6`). */
data class WatchTogetherAnchorState(
    val version: Int = VERSION,
    val sessionId: String,
    val videoId: String,
    val queueItemId: String? = null,
    val playing: Boolean,
    val anchorPositionMs: Long,
    val anchorServerEpochMs: Long,
    val revision: Long,
    val playbackRate: Double = 1.0,
    val actorUserId: String,
) {
    fun validated(): WatchTogetherAnchorState? {
        val cleanSession = sessionId.trim().takeIf { it.isNotEmpty() } ?: return null
        val cleanActor = actorUserId.trim().takeIf { it.isNotEmpty() } ?: return null
        if (!MediaLinkExtractor.isValidYouTubeVideoId(videoId)) return null
        if (anchorServerEpochMs <= 0L || revision < 1L || !playbackRate.isFinite()) return null
        val clampedRate = playbackRate.coerceIn(MIN_PLAYBACK_RATE, MAX_PLAYBACK_RATE)
        return WatchTogetherAnchorState(
            version = VERSION,
            sessionId = cleanSession,
            videoId = videoId,
            queueItemId = queueItemId?.trim()?.takeIf { it.isNotEmpty() },
            playing = playing,
            anchorPositionMs = max(0L, anchorPositionMs),
            anchorServerEpochMs = anchorServerEpochMs,
            revision = revision,
            playbackRate = (clampedRate * 100.0).roundToLong() / 100.0,
            actorUserId = cleanActor,
        )
    }

    companion object {
        const val VERSION = 1
        const val MIN_PLAYBACK_RATE = 0.25
        const val MAX_PLAYBACK_RATE = 2.0
    }
}

/** Player command produced by [WatchTogetherSyncEngine.evaluateDrift]. */
enum class WatchTogetherPlayerAction(val wireName: String) {
    NO_OP("no_op"),
    LOAD_VIDEO("load_video"),
    SEEK_AND_SYNC("seek_and_sync"),
    SYNC_PLAY_STATE("sync_play_state"),
}

/** Drift evaluation result enforcing the `> 1,750 ms` deadband threshold (`Layer 6`). */
data class WatchTogetherDriftDecision(
    val action: WatchTogetherPlayerAction,
    val expectedPositionMs: Long,
    val driftMs: Long,
    val seekToMs: Long?,
    val shouldPlay: Boolean,
)

/** Error recovery action for YouTube IFrame errors `101`, `150`, and `153` (`Layer 6`). */
enum class WatchTogetherErrorAction(val wireName: String) {
    ADVANCE_QUEUE("advance_queue"),
    QUEUE_EXHAUSTED_OPEN_NATIVE("queue_exhausted_open_native"),
    BLOCKED_MISSING_HTTPS_ORIGIN("blocked_missing_https_origin"),
    CIRCUIT_BREAKER_OPEN_NATIVE("circuit_breaker_open_native"),
}

/** Outcome of handling an IFrame player error during Watch Together (`Layer 6`). */
data class WatchTogetherErrorResolution(
    val action: WatchTogetherErrorAction,
    val nextAnchor: WatchTogetherAnchorState,
    val fallbackNativeUrl: String,
    val nextConsecutiveErrorCount: Int,
)

/** Timestamped Watch Together comment (`{ video_id, at_ms, text }`, `Layer 6`). */
data class WatchTogetherComment(
    val commentId: String,
    val videoId: String,
    val authorUserId: String,
    val atMs: Long,
    val text: String,
    val createdAtMs: Long,
) {
    fun sanitized(): WatchTogetherComment? {
        val cleanId = commentId.trim().takeIf { it.isNotEmpty() } ?: return null
        val cleanAuthor = authorUserId.trim().takeIf { it.isNotEmpty() } ?: return null
        if (!MediaLinkExtractor.isValidYouTubeVideoId(videoId)) return null
        val cleanText =
            CollabWireObject.sanitizeTitle(text).takeIf { it.isNotEmpty() } ?: return null
        return WatchTogetherComment(
            commentId = cleanId,
            videoId = videoId,
            authorUserId = cleanAuthor,
            atMs = max(0L, atMs),
            text = cleanText,
            createdAtMs = createdAtMs,
        )
    }
}

/**
 * Pure Layer 6 YouTube Watch Together NTP-offset Anchor State engine, LWW revision resolver, IFrame
 * error `101`/`150`/`153` + WebView policy handler, and timestamped comment sorter.
 */
object WatchTogetherSyncEngine {
    const val DRIFT_SEEK_THRESHOLD_MS = 1_750L
    const val MIN_VIEWPORT_WIDTH_PX = 200
    const val MIN_VIEWPORT_HEIGHT_PX = 200
    const val MAX_CONSECUTIVE_ERROR_SKIPS = 3

    fun syncedNowMs(localClockMs: Long, ntpOffsetMs: Long): Long = localClockMs + ntpOffsetMs

    /** Fixed-point basis-points playback projection avoiding cross-CPU float rounding drift. */
    fun expectedPositionMs(
        anchor: WatchTogetherAnchorState,
        syncedNowMs: Long,
        videoDurationMs: Long? = null,
    ): Long {
        val basePos = max(0L, anchor.anchorPositionMs)
        val projected =
            if (!anchor.playing) {
                basePos
            } else {
                val elapsedMs = max(0L, syncedNowMs - anchor.anchorServerEpochMs)
                val rateBps = (anchor.playbackRate * 10_000.0).roundToLong()
                basePos + ((elapsedMs * rateBps) / 10_000L)
            }
        return if (videoDurationMs != null && videoDurationMs >= 0L) {
            min(projected, videoDurationMs)
        } else {
            projected
        }
    }

    /**
     * Seeks ONLY when `abs(localPositionMs - expectedMs) > 1,750 ms` (`[1500, 2000] ms` deadband).
     */
    fun evaluateDrift(
        anchor: WatchTogetherAnchorState,
        syncedNowMs: Long,
        localVideoId: String?,
        localPositionMs: Long,
        localIsPlaying: Boolean,
        videoDurationMs: Long? = null,
    ): WatchTogetherDriftDecision {
        val expected = expectedPositionMs(anchor, syncedNowMs, videoDurationMs)
        val drift = localPositionMs - expected
        if (localVideoId != anchor.videoId) {
            return WatchTogetherDriftDecision(
                WatchTogetherPlayerAction.LOAD_VIDEO,
                expected,
                drift,
                expected,
                anchor.playing,
            )
        }
        if (abs(drift) > DRIFT_SEEK_THRESHOLD_MS) {
            return WatchTogetherDriftDecision(
                WatchTogetherPlayerAction.SEEK_AND_SYNC,
                expected,
                drift,
                expected,
                anchor.playing,
            )
        }
        if (localIsPlaying != anchor.playing) {
            return WatchTogetherDriftDecision(
                WatchTogetherPlayerAction.SYNC_PLAY_STATE,
                expected,
                drift,
                null,
                anchor.playing,
            )
        }
        return WatchTogetherDriftDecision(
            WatchTogetherPlayerAction.NO_OP,
            expected,
            drift,
            null,
            anchor.playing,
        )
    }

    /** Deterministic LWW conflict resolution across host and peer anchor updates. */
    fun resolveAnchorConflict(
        current: WatchTogetherAnchorState,
        incoming: WatchTogetherAnchorState,
        hostUserId: String,
    ): WatchTogetherAnchorState {
        val validCurrent = current.validated() ?: return incoming
        val validIncoming = incoming.validated() ?: return validCurrent
        if (validIncoming.sessionId != validCurrent.sessionId) return validCurrent

        if (validIncoming.revision != validCurrent.revision) {
            return if (validIncoming.revision > validCurrent.revision) validIncoming
            else validCurrent
        }
        if (validIncoming.anchorServerEpochMs != validCurrent.anchorServerEpochMs) {
            return if (validIncoming.anchorServerEpochMs > validCurrent.anchorServerEpochMs) {
                validIncoming
            } else {
                validCurrent
            }
        }
        val currentIsHost = validCurrent.actorUserId == hostUserId
        val incomingIsHost = validIncoming.actorUserId == hostUserId
        if (currentIsHost != incomingIsHost) {
            return if (incomingIsHost) validIncoming else validCurrent
        }
        val actorCmp =
            ThreadMediaQueueEngine.compareUnicodeScalars(
                validIncoming.actorUserId,
                validCurrent.actorUserId,
            )
        if (actorCmp != 0) return if (actorCmp > 0) validIncoming else validCurrent
        if (validIncoming.playing != validCurrent.playing) {
            return if (!validIncoming.playing) validIncoming else validCurrent
        }
        if (validIncoming.anchorPositionMs != validCurrent.anchorPositionMs) {
            return if (validIncoming.anchorPositionMs > validCurrent.anchorPositionMs) {
                validIncoming
            } else {
                validCurrent
            }
        }
        return if (
            ThreadMediaQueueEngine.compareUnicodeScalars(
                validIncoming.videoId,
                validCurrent.videoId,
            ) >= 0
        ) {
            validIncoming
        } else {
            validCurrent
        }
    }

    /** Handles YouTube IFrame Player errors `101`, `150`, and `153` cleanly. */
    fun handleIframeError(
        errorCode: Int,
        currentAnchor: WatchTogetherAnchorState,
        youtubeQueue: List<MediaQueueItem>,
        syncedNowMs: Long,
        actorUserId: String,
        hasValidHttpsOriginBaseUrl: Boolean = true,
        consecutiveErrorCount: Int = 0,
    ): WatchTogetherErrorResolution {
        val fallbackUrl = "https://www.youtube.com/watch?v=${currentAnchor.videoId}"
        val nextCount = consecutiveErrorCount + 1
        val pausedCurrent =
            currentAnchor.copy(
                playing = false,
                anchorPositionMs = expectedPositionMs(currentAnchor, syncedNowMs),
                anchorServerEpochMs = max(syncedNowMs, currentAnchor.anchorServerEpochMs),
                revision = currentAnchor.revision + 1L,
                actorUserId = actorUserId,
            )

        if (errorCode == 153 && !hasValidHttpsOriginBaseUrl) {
            return WatchTogetherErrorResolution(
                WatchTogetherErrorAction.BLOCKED_MISSING_HTTPS_ORIGIN,
                pausedCurrent,
                fallbackUrl,
                nextCount,
            )
        }
        if (nextCount > MAX_CONSECUTIVE_ERROR_SKIPS) {
            return WatchTogetherErrorResolution(
                WatchTogetherErrorAction.CIRCUIT_BREAKER_OPEN_NATIVE,
                pausedCurrent,
                fallbackUrl,
                nextCount,
            )
        }
        if (errorCode !in setOf(101, 150, 153)) {
            return WatchTogetherErrorResolution(
                WatchTogetherErrorAction.QUEUE_EXHAUSTED_OPEN_NATIVE,
                pausedCurrent,
                fallbackUrl,
                nextCount,
            )
        }

        val currentIdx =
            if (currentAnchor.queueItemId != null) {
                youtubeQueue.indexOfFirst { it.itemId == currentAnchor.queueItemId }
            } else {
                youtubeQueue.indexOfFirst { it.link.providerTrackId == currentAnchor.videoId }
            }
        val nextItem =
            if (currentIdx >= 0 && currentIdx + 1 < youtubeQueue.size) {
                youtubeQueue[currentIdx + 1]
            } else {
                return WatchTogetherErrorResolution(
                    WatchTogetherErrorAction.QUEUE_EXHAUSTED_OPEN_NATIVE,
                    pausedCurrent,
                    fallbackUrl,
                    nextCount,
                )
            }

        val advancedAnchor =
            currentAnchor.copy(
                videoId = nextItem.link.providerTrackId,
                queueItemId = nextItem.itemId,
                playing = currentAnchor.playing,
                anchorPositionMs = 0L,
                anchorServerEpochMs = max(syncedNowMs, currentAnchor.anchorServerEpochMs),
                revision = currentAnchor.revision + 1L,
                actorUserId = actorUserId,
            )
        return WatchTogetherErrorResolution(
            WatchTogetherErrorAction.ADVANCE_QUEUE,
            advancedAnchor,
            fallbackUrl,
            nextCount,
        )
    }

    /** Validates Watch Together WebView origin, `>= 200x200 px` box rule, and `playsinline=1`. */
    fun isCompliantWebViewSetup(
        baseUrl: String,
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        hasOverlayOccludingPlayer: Boolean,
        playsInlineEnabled: Boolean,
    ): Boolean {
        if (
            viewportWidthPx < MIN_VIEWPORT_WIDTH_PX ||
                viewportHeightPx < MIN_VIEWPORT_HEIGHT_PX ||
                hasOverlayOccludingPlayer ||
                !playsInlineEnabled
        ) {
            return false
        }
        val trimmed = baseUrl.trim()
        if (!trimmed.regionMatches(0, "https://", 0, 8, ignoreCase = true)) return false
        val host =
            trimmed
                .substring(8)
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .substringBefore(':')
                .lowercase()
        return host.contains('.') &&
            host != "localhost" &&
            !host.endsWith(".local") &&
            host.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '.' }
    }

    /** Android `Activity.onPause()` / background lifecycle policy: always pause IFrame audio. */
    fun shouldPauseWebViewOnHostBackground(isHostResumed: Boolean): Boolean = !isHostResumed

    /** Filters, deduplicates, and deterministically sorts timestamped comments for [videoId]. */
    fun sortCommentsForVideo(
        comments: List<WatchTogetherComment>,
        videoId: String,
    ): List<WatchTogetherComment> {
        if (!MediaLinkExtractor.isValidYouTubeVideoId(videoId)) return emptyList()
        val deduped = LinkedHashMap<String, WatchTogetherComment>()
        for (raw in comments) {
            val clean = raw.sanitized() ?: continue
            if (clean.videoId == videoId && clean.commentId !in deduped) {
                deduped[clean.commentId] = clean
            }
        }
        return deduped.values.sortedWith(
            compareBy<WatchTogetherComment> { it.atMs }
                .thenBy { it.createdAtMs }
                .thenBy(ThreadMediaQueueEngine.UNICODE_SCALAR_ORDER) { it.commentId }
        )
    }

    /** Clamps seek-to-comment into `[0, videoDurationMs]`, rejecting mismatched `videoId`s. */
    fun clampSeekToComment(
        comment: WatchTogetherComment,
        activeVideoId: String,
        videoDurationMs: Long?,
    ): Long? {
        if (comment.videoId != activeVideoId) return null
        val lowerBounded = max(0L, comment.atMs)
        return if (videoDurationMs != null && videoDurationMs >= 0L) {
            min(lowerBounded, videoDurationMs)
        } else {
            lowerBounded
        }
    }
}
