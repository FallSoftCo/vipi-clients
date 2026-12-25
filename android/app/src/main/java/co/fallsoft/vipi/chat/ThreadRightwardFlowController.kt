package co.fallsoft.vipi.chat

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.mediaradio.AppleMusicQueuePlan
import co.fallsoft.vipi.mediaradio.AppleMusicQueuePlanner
import co.fallsoft.vipi.mediaradio.ClientOsPlatform
import co.fallsoft.vipi.mediaradio.LiveRadioPresenceBeacon
import co.fallsoft.vipi.mediaradio.LiveRadioPresenceEngine
import co.fallsoft.vipi.mediaradio.LiveRadioPresenceState
import co.fallsoft.vipi.mediaradio.MediaLinkProvider
import co.fallsoft.vipi.mediaradio.MediaPeerTrust
import co.fallsoft.vipi.mediaradio.MediaQueueKind
import co.fallsoft.vipi.mediaradio.MusicProviderPreference
import co.fallsoft.vipi.mediaradio.PlayFromHereResult
import co.fallsoft.vipi.mediaradio.PlaybackCursor
import co.fallsoft.vipi.mediaradio.SpotifyHandoffPlan
import co.fallsoft.vipi.mediaradio.SpotifyNonStreamingPlanner
import co.fallsoft.vipi.mediaradio.SpotifySessionState
import co.fallsoft.vipi.mediaradio.ThreadMediaQueueEngine
import co.fallsoft.vipi.mediaradio.ThreadMediaQueues
import co.fallsoft.vipi.mediaradio.ThreadMessageMediaInput
import co.fallsoft.vipi.mediaradio.TuneInTarget
import co.fallsoft.vipi.mediaradio.YouTubeWatchVideosPlan
import co.fallsoft.vipi.mediaradio.YouTubeWatchVideosPlanner
import co.fallsoft.vipi.walkieflow.HeaderPeekPill
import co.fallsoft.vipi.walkieflow.PlusSheetLayout
import co.fallsoft.vipi.walkieflow.PlusSheetTileDescriptor
import co.fallsoft.vipi.walkieflow.ThreadComposerDraft
import co.fallsoft.vipi.walkieflow.ThreadFlowPane
import co.fallsoft.vipi.walkieflow.ThreadFlowTransition
import co.fallsoft.vipi.walkieflow.ThreadGestureInput
import co.fallsoft.vipi.walkieflow.ThreadGestureOrigin
import co.fallsoft.vipi.walkieflow.ThreadGestureOutcomeKind
import co.fallsoft.vipi.walkieflow.ThreadGestureResolution
import co.fallsoft.vipi.walkieflow.ThreadRightwardFlowEngine
import co.fallsoft.vipi.walkieflow.WalkieFlowPolicy
import co.fallsoft.vipi.walkieflow.WalkieFlowSessionState

/** Lightweight message model for default `Chat` pane rendering & bubble swipe-to-reply physics. */
data class ThreadFlowChatBubbleItem(
    val messageId: String,
    val senderName: String,
    val text: String,
    val isOutgoing: Boolean,
    val timestampLabel: String,
)

/** Interactive coordination or party card identifier in Pane `+1` (`Plans & Play`). */
enum class ThreadPlanPlayActionKind {
    WAYFIND,
    SHARE_ETA,
    ARRIVAL_CHECK_IN,
    CHECKLISTS,
    TAB_SPLIT,
    EVENTS_AVAILABILITY,
    DECISION_PINS,
    LUCKY_ENVELOPE,
    PARTY_GAMES,
    GIFT_AVATAR_PACK,
}

/** Summary card model for Pane `+1` (`Plans & Play`). */
data class ThreadPlanCardItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val kind: ThreadPlanPlayActionKind,
    val activeBadgeText: String? = null,
)

/** Time Capsule or location-sealed Field Note entry in Pane `+2` (`Media, Radio & Capsules`). */
data class ThreadCapsuleOrFieldNoteItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val isFieldNote: Boolean = false,
    val isUnlocked: Boolean = false,
)

/** Keepsake photo/video or encrypted `MediaKind.file` entry in Pane `+2`. */
data class ThreadKeepsakeFileItem(
    val id: String,
    val title: String,
    val metaLabel: String,
)

/** Immutable thread snapshot driving [ThreadRightwardFlowPager]. */
data class ThreadRightwardFlowUiState(
    val threadId: String,
    val selfUserId: String,
    val threadTitle: String,
    val threadSubtitle: String = "",
    val avatarMonogram: String = "V",
    val avatarSlot: Int = 0,
    val isTrustedThread: Boolean = true,
    val musicProvider: MusicProviderPreference = MusicProviderPreference.SPOTIFY,
    val spotifySessionState: SpotifySessionState = SpotifySessionState.ACTIVE,
    val existingVipiRadioPlaylistId: String? = null,
    val userStorefront: String? = "us",
    val messagesForMediaQueue: List<ThreadMessageMediaInput> = emptyList(),
    val radioBeacons: List<LiveRadioPresenceBeacon> = emptyList(),
    val peerTrustByUserId: Map<String, MediaPeerTrust> = emptyMap(),
    val chatBubbles: List<ThreadFlowChatBubbleItem> = emptyList(),
    val planItems: List<ThreadPlanCardItem> = emptyList(),
    val capsulesAndFieldNotes: List<ThreadCapsuleOrFieldNoteItem> = emptyList(),
    val keepsakesAndFiles: List<ThreadKeepsakeFileItem> = emptyList(),
    val newlyUnlockedSparkleTileIds: Set<String> = emptySet(),
    val nowMs: Long = 1_760_000_000_000L,
)

/** Callbacks emitted by [ThreadRightwardFlowPager]. */
data class ThreadRightwardFlowActions(
    val onSystemBackPopToChatList: () -> Unit = {},
    val onOpenThreadProfileSheet: () -> Unit = {},
    val onPaneChanged: (ThreadFlowPane) -> Unit = {},
    val onReplyToMessage: (String) -> Unit = {},
    val onSendDraft: (ThreadComposerDraft) -> Unit = {},
    val onPlusTileSelected: (PlusSheetTileDescriptor) -> Unit = {},
    val onPlanActionSelected: (ThreadPlanPlayActionKind) -> Unit = {},
    val onTuneInLiveRadio: (TuneInTarget) -> Unit = {},
    val onPlayMusicFromHere:
        (PlayFromHereResult, SpotifyHandoffPlan?, AppleMusicQueuePlan?) -> Unit =
        { _, _, _ ->
        },
    val onPlayYouTubeFromHere: (PlayFromHereResult, YouTubeWatchVideosPlan?) -> Unit = { _, _ -> },
    val onSequenceYouTubeQueue: (YouTubeWatchVideosPlan) -> Unit = {},
    val onReconnectSpotify: () -> Unit = {},
    val onOpenCapsuleOrFieldNote: (ThreadCapsuleOrFieldNoteItem) -> Unit = {},
    val onOpenKeepsakeOrFile: (ThreadKeepsakeFileItem) -> Unit = {},
)

/**
 * Deterministic controller coordinating [ThreadRightwardFlowEngine], [WalkieFlowSessionState],
 * [ThreadMediaQueueEngine], [LiveRadioPresenceEngine], and Phase 6 provider handoff planners.
 */
@Stable
class ThreadRightwardFlowController(
    val threadId: String,
    val sessionState: WalkieFlowSessionState = WalkieFlowSessionState(),
) {
    var activePane by mutableStateOf(sessionState.paneForThread(threadId))
        private set

    var isPlusSheetOpen by mutableStateOf(false)
        private set

    var composerDraft by mutableStateOf(sessionState.draftForThread(threadId))
        private set

    var musicCursor by mutableStateOf<PlaybackCursor?>(null)
        private set

    var youtubeCursor by mutableStateOf<PlaybackCursor?>(null)
        private set

    var activeReplyBubbleId by mutableStateOf<String?>(null)
        private set

    var activeBubbleReplyOffsetDp by mutableIntStateOf(0)
        private set

    var isBubbleReplyArmed by mutableStateOf(false)
        private set

    var lastGestureResolution by mutableStateOf<ThreadGestureResolution?>(null)
        private set

    var lastTransitionDurationMs by mutableIntStateOf(WalkieFlowPolicy.MOTION_SPRING_MS)
        private set

    fun headerPills(): List<HeaderPeekPill> = ThreadRightwardFlowEngine.headerPeekPills(activePane)

    fun shouldAllowSystemBackPop(isRtl: Boolean, touchStartXFraction: Double): Boolean =
        ThreadRightwardFlowEngine.shouldAllowSystemBackPop(
            activePane = activePane,
            isRtl = isRtl,
            touchStartXFraction = touchStartXFraction,
        )

    fun selectHeaderPill(targetPane: ThreadFlowPane, reduceMotion: Boolean): ThreadFlowTransition {
        val transition =
            ThreadRightwardFlowEngine.jumpToPill(
                currentPane = activePane,
                targetPane = targetPane,
                reduceMotion = reduceMotion,
            )
        isPlusSheetOpen = false
        applyPaneChange(transition.targetPane, transition.transitionDurationMs)
        return transition
    }

    fun stepBackOnePaneOrCloseSheet(reduceMotion: Boolean): Boolean {
        if (isPlusSheetOpen) {
            isPlusSheetOpen = false
            return true
        }
        val prev = activePane.previousPaneOrNull() ?: return false
        val duration =
            if (reduceMotion) WalkieFlowPolicy.MOTION_REDUCED_FADE_MS
            else WalkieFlowPolicy.MOTION_SPRING_MS
        applyPaneChange(prev, duration)
        return true
    }

    fun evaluateAndCommitHorizontalSwipe(
        isRtl: Boolean,
        touchStartXFraction: Double,
        rawDxDp: Int,
        rawDyDp: Int,
        velocityXDpPerSec: Int,
        reduceMotion: Boolean,
        gestureOrigin: ThreadGestureOrigin = ThreadGestureOrigin.PANE_CANVAS,
    ): ThreadGestureResolution {
        val resolution =
            ThreadRightwardFlowEngine.evaluateHorizontalGesture(
                ThreadGestureInput(
                    activePane = activePane,
                    isRtl = isRtl,
                    gestureOrigin = gestureOrigin,
                    touchStartXFraction = touchStartXFraction,
                    rawDxDp = rawDxDp,
                    rawDyDp = rawDyDp,
                    velocityXDpPerSec = velocityXDpPerSec,
                    reduceMotion = reduceMotion,
                )
            )
        lastGestureResolution = resolution
        if (
            resolution.outcome == ThreadGestureOutcomeKind.STEP_PANE_FORWARD ||
                resolution.outcome == ThreadGestureOutcomeKind.STEP_PANE_BACKWARD
        ) {
            isPlusSheetOpen = false
            applyPaneChange(resolution.targetPane, resolution.transitionDurationMs)
        }
        return resolution
    }

    fun onBubbleDragStep(
        messageId: String,
        rawDxDp: Int,
        rawDyDp: Int,
        isRtl: Boolean,
        reduceMotion: Boolean,
    ): ThreadGestureResolution {
        activeReplyBubbleId = messageId
        val resolution =
            ThreadRightwardFlowEngine.evaluateHorizontalGesture(
                ThreadGestureInput(
                    activePane = activePane,
                    isRtl = isRtl,
                    gestureOrigin = ThreadGestureOrigin.MESSAGE_BUBBLE,
                    touchStartXFraction = 0.35,
                    rawDxDp = rawDxDp,
                    rawDyDp = rawDyDp,
                    currentlyReplyArmed = isBubbleReplyArmed,
                    reduceMotion = reduceMotion,
                )
            )
        lastGestureResolution = resolution
        when (resolution.outcome) {
            ThreadGestureOutcomeKind.BUBBLE_REPLY_TRACKING,
            ThreadGestureOutcomeKind.BUBBLE_REPLY_ARMED -> {
                activeBubbleReplyOffsetDp = resolution.bubbleReplyOffsetDp
                isBubbleReplyArmed = resolution.triggersBubbleReply
            }
            ThreadGestureOutcomeKind.STEP_PANE_FORWARD -> {
                clearBubbleDrag()
                applyPaneChange(resolution.targetPane, resolution.transitionDurationMs)
            }
            else -> {
                activeBubbleReplyOffsetDp = 0
                isBubbleReplyArmed = false
            }
        }
        return resolution
    }

    fun onBubbleDragRelease(nowMs: Long = 0L): String? {
        val armedId = activeReplyBubbleId?.takeIf { isBubbleReplyArmed }
        clearBubbleDrag()
        if (armedId != null) {
            updateDraft(
                text = composerDraft.text,
                replyToMessageId = armedId,
                spoilerArmed = composerDraft.spoilerArmed,
                nowMs = nowMs,
            )
        }
        return armedId
    }

    private fun clearBubbleDrag() {
        activeReplyBubbleId = null
        activeBubbleReplyOffsetDp = 0
        isBubbleReplyArmed = false
    }

    fun togglePlusSheet(isTrustedThread: Boolean): Boolean {
        if (!isTrustedThread) {
            isPlusSheetOpen = false
            return false
        }
        isPlusSheetOpen = !isPlusSheetOpen
        return isPlusSheetOpen
    }

    fun plusSheetCatalog(
        isTrustedThread: Boolean,
        newlyUnlockedSparkleTileIds: Set<String> = emptySet(),
    ): PlusSheetLayout =
        ThreadRightwardFlowEngine.buildPlusSheetCatalog(
            isTrustedThread = isTrustedThread,
            newlyUnlockedSparkleTileIds = newlyUnlockedSparkleTileIds,
        )

    fun selectPlusTile(tile: PlusSheetTileDescriptor, reduceMotion: Boolean) {
        isPlusSheetOpen = false
        val duration =
            if (reduceMotion) WalkieFlowPolicy.MOTION_REDUCED_FADE_MS
            else WalkieFlowPolicy.MOTION_SPRING_MS
        applyPaneChange(tile.targetPane, duration)
    }

    fun updateDraft(
        text: String,
        replyToMessageId: String? = composerDraft.replyToMessageId,
        spoilerArmed: Boolean = composerDraft.spoilerArmed,
        nowMs: Long = 0L,
    ) {
        sessionState.updateDraft(
            threadId = threadId,
            text = text,
            replyToMessageId = replyToMessageId,
            spoilerArmed = spoilerArmed,
            nowMs = nowMs,
        )
        composerDraft = sessionState.draftForThread(threadId)
    }

    fun consumeDraftForSend(nowMs: Long = 0L): ThreadComposerDraft? {
        val current = composerDraft
        if (!current.isNonEmpty) return null
        updateDraft(text = "", replyToMessageId = null, spoilerArmed = false, nowMs = nowMs)
        return current
    }

    fun deriveMediaQueues(state: ThreadRightwardFlowUiState): ThreadMediaQueues =
        ThreadMediaQueueEngine.buildQueues(
            threadId = threadId,
            messages = state.messagesForMediaQueue,
            existingMusicCursor = musicCursor,
            existingYoutubeCursor = youtubeCursor,
        )

    fun deriveLiveRadioPresence(
        state: ThreadRightwardFlowUiState,
        queues: ThreadMediaQueues,
    ): LiveRadioPresenceState =
        LiveRadioPresenceEngine.reducePresence(
            threadId = threadId,
            selfUserId = state.selfUserId,
            nowMs = state.nowMs,
            beacons = state.radioBeacons,
            trustByUserId = state.peerTrustByUserId,
            threadMusicQueue = queues.musicQueue,
        )

    fun tuneInLiveRadio(
        state: ThreadRightwardFlowUiState,
        queues: ThreadMediaQueues,
        presence: LiveRadioPresenceState,
        preferredUserId: String? = null,
    ): TuneInTarget? {
        val target =
            LiveRadioPresenceEngine.resolveTuneInTarget(
                presence = presence,
                threadMusicQueue = queues.musicQueue,
                nowMs = state.nowMs,
                preferredUserId = preferredUserId,
            ) ?: return null
        musicCursor = target.cursor
        return target
    }

    fun playMusicFromHere(
        state: ThreadRightwardFlowUiState,
        queues: ThreadMediaQueues,
        targetItemId: String,
    ): Triple<PlayFromHereResult, SpotifyHandoffPlan?, AppleMusicQueuePlan?>? {
        val result =
            ThreadMediaQueueEngine.playFromHere(
                queues = queues,
                queueKind = MediaQueueKind.MUSIC,
                targetItemId = targetItemId,
                startPositionMs = 0L,
                nowMs = state.nowMs,
            ) ?: return null
        musicCursor = result.cursor
        val spotifyIds =
            result.activeSlice
                .filter { it.link.provider == MediaLinkProvider.SPOTIFY }
                .map { it.link.providerTrackId }
        val spotifyPlan =
            if (state.musicProvider == MusicProviderPreference.SPOTIFY) {
                SpotifyNonStreamingPlanner.planHandoff(
                    sessionState = state.spotifySessionState,
                    spotifyTrackIdsFromCursor = spotifyIds,
                    existingVipiRadioPlaylistId = state.existingVipiRadioPlaylistId,
                )
            } else {
                null
            }
        val applePlan =
            if (state.musicProvider == MusicProviderPreference.APPLE_MUSIC) {
                AppleMusicQueuePlanner.planQueueHandoff(
                    platform = ClientOsPlatform.ANDROID,
                    userStorefront = state.userStorefront,
                    itemsFromCursor = result.activeSlice,
                    threadId = threadId,
                    allThreadMusicItemIds = queues.musicQueue.map { it.itemId }.toSet(),
                )
            } else {
                null
            }
        return Triple(result, spotifyPlan, applePlan)
    }

    fun playYouTubeFromHere(
        state: ThreadRightwardFlowUiState,
        queues: ThreadMediaQueues,
        targetItemId: String,
    ): Pair<PlayFromHereResult, YouTubeWatchVideosPlan?>? {
        val result =
            ThreadMediaQueueEngine.playFromHere(
                queues = queues,
                queueKind = MediaQueueKind.YOUTUBE,
                targetItemId = targetItemId,
                startPositionMs = 0L,
                nowMs = state.nowMs,
            ) ?: return null
        youtubeCursor = result.cursor
        val plan =
            YouTubeWatchVideosPlanner.planFromQueue(queues.youtubeQueue, result.cursor.itemId)
        return result to plan
    }

    private fun applyPaneChange(target: ThreadFlowPane, durationMs: Int) {
        activePane = target
        lastTransitionDurationMs = durationMs
        sessionState.setPaneForThread(threadId, target)
    }
}
