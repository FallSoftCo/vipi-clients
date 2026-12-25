import Observation
import SwiftUI
import UIKit
import VipiCore

/// Message bubble model for default `Chat` origin pane & damped swipe-to-reply detent physics.
public struct ThreadFlowChatBubbleItem: Identifiable, Equatable, Sendable {
    public let messageId: String
    public let senderName: String
    public let text: String
    public let isOutgoing: Bool
    public let timestampLabel: String

    public var id: String { messageId }

    public init(
        messageId: String,
        senderName: String,
        text: String,
        isOutgoing: Bool,
        timestampLabel: String
    ) {
        self.messageId = messageId
        self.senderName = senderName
        self.text = text
        self.isOutgoing = isOutgoing
        self.timestampLabel = timestampLabel
    }
}

/// Interactive coordination or party card identifier in Pane `+1` (`Plans & Play`).
public enum ThreadPlanPlayActionKind: String, CaseIterable, Equatable, Sendable {
    case wayfind
    case shareEta
    case arrivalCheckIn
    case checklists
    case tabSplit
    case eventsAvailability
    case decisionPins
    case luckyEnvelope
    case partyGames
    case giftAvatarPack
}

/// Summary card model for Pane `+1` (`Plans & Play`).
public struct ThreadPlanCardItem: Identifiable, Equatable, Sendable {
    public let id: String
    public let title: String
    public let subtitle: String
    public let kind: ThreadPlanPlayActionKind
    public let activeBadgeText: String?

    public init(
        id: String,
        title: String,
        subtitle: String,
        kind: ThreadPlanPlayActionKind,
        activeBadgeText: String? = nil
    ) {
        self.id = id
        self.title = title
        self.subtitle = subtitle
        self.kind = kind
        self.activeBadgeText = activeBadgeText
    }
}

/// Time Capsule or location-sealed Field Note item in Pane `+2` (`Media, Radio & Capsules`).
public struct ThreadCapsuleOrFieldNoteItem: Identifiable, Equatable, Sendable {
    public let id: String
    public let title: String
    public let subtitle: String
    public let isFieldNote: Bool
    public let isUnlocked: Bool

    public init(
        id: String,
        title: String,
        subtitle: String,
        isFieldNote: Bool = false,
        isUnlocked: Bool = false
    ) {
        self.id = id
        self.title = title
        self.subtitle = subtitle
        self.isFieldNote = isFieldNote
        self.isUnlocked = isUnlocked
    }
}

/// Keepsake Album or encrypted `MediaKind.file` entry in Pane `+2`.
public struct ThreadKeepsakeFileItem: Identifiable, Equatable, Sendable {
    public let id: String
    public let title: String
    public let metaLabel: String

    public init(id: String, title: String, metaLabel: String) {
        self.id = id
        self.title = title
        self.metaLabel = metaLabel
    }
}

/// Immutable thread snapshot driving `ThreadRightwardFlowView`.
public struct ThreadRightwardFlowUiState: Equatable, Sendable {
    public let threadId: String
    public let selfUserId: String
    public let threadTitle: String
    public let threadSubtitle: String
    public let avatarMonogram: String
    public let avatarSlot: Int
    public let isTrustedThread: Bool
    public let musicProvider: MusicProviderPreference
    public let spotifySessionState: SpotifySessionState
    public let existingVipiRadioPlaylistId: String?
    public let userStorefront: String?
    public let activePlayingThreadId: String?
    public let currentSystemEntryItemId: String?
    public let messagesForMediaQueue: [ThreadMessageMediaInput]
    public let radioBeacons: [LiveRadioPresenceBeacon]
    public let peerTrustByUserId: [String: MediaPeerTrust]
    public let chatBubbles: [ThreadFlowChatBubbleItem]
    public let planItems: [ThreadPlanCardItem]
    public let capsulesAndFieldNotes: [ThreadCapsuleOrFieldNoteItem]
    public let keepsakesAndFiles: [ThreadKeepsakeFileItem]
    public let newlyUnlockedSparkleTileIds: Set<String>
    public let nowMs: Int64

    public init(
        threadId: String,
        selfUserId: String,
        threadTitle: String,
        threadSubtitle: String = "",
        avatarMonogram: String = "V",
        avatarSlot: Int = 0,
        isTrustedThread: Bool = true,
        musicProvider: MusicProviderPreference = .spotify,
        spotifySessionState: SpotifySessionState = .active,
        existingVipiRadioPlaylistId: String? = nil,
        userStorefront: String? = "us",
        activePlayingThreadId: String? = nil,
        currentSystemEntryItemId: String? = nil,
        messagesForMediaQueue: [ThreadMessageMediaInput] = [],
        radioBeacons: [LiveRadioPresenceBeacon] = [],
        peerTrustByUserId: [String: MediaPeerTrust] = [:],
        chatBubbles: [ThreadFlowChatBubbleItem] = [],
        planItems: [ThreadPlanCardItem] = [],
        capsulesAndFieldNotes: [ThreadCapsuleOrFieldNoteItem] = [],
        keepsakesAndFiles: [ThreadKeepsakeFileItem] = [],
        newlyUnlockedSparkleTileIds: Set<String> = [],
        nowMs: Int64 = 1_760_000_000_000
    ) {
        self.threadId = threadId
        self.selfUserId = selfUserId
        self.threadTitle = threadTitle
        self.threadSubtitle = threadSubtitle
        self.avatarMonogram = avatarMonogram
        self.avatarSlot = avatarSlot
        self.isTrustedThread = isTrustedThread
        self.musicProvider = musicProvider
        self.spotifySessionState = spotifySessionState
        self.existingVipiRadioPlaylistId = existingVipiRadioPlaylistId
        self.userStorefront = userStorefront
        self.activePlayingThreadId = activePlayingThreadId
        self.currentSystemEntryItemId = currentSystemEntryItemId
        self.messagesForMediaQueue = messagesForMediaQueue
        self.radioBeacons = radioBeacons
        self.peerTrustByUserId = peerTrustByUserId
        self.chatBubbles = chatBubbles
        self.planItems = planItems
        self.capsulesAndFieldNotes = capsulesAndFieldNotes
        self.keepsakesAndFiles = keepsakesAndFiles
        self.newlyUnlockedSparkleTileIds = newlyUnlockedSparkleTileIds
        self.nowMs = nowMs
    }
}

/// Bundled outcome of activating `"Play from here"` on the thread's Music Queue.
public struct ThreadMusicPlayOutcome: Equatable, Sendable {
    public let playResult: PlayFromHereResult
    public let spotifyPlan: SpotifyHandoffPlan?
    public let appleMusicPlan: AppleMusicQueuePlan?
}

/// User interaction callbacks emitted by `ThreadRightwardFlowView`.
@MainActor
public struct ThreadRightwardFlowActions {
    public let onSystemBackPopToChatList: () -> Void
    public let onOpenThreadProfileSheet: () -> Void
    public let onPaneChanged: (ThreadFlowPane) -> Void
    public let onReplyToMessage: (String) -> Void
    public let onSendDraft: (ThreadComposerDraft) -> Void
    public let onPlusTileSelected: (PlusSheetTileDescriptor) -> Void
    public let onPlanActionSelected: (ThreadPlanPlayActionKind) -> Void
    public let onTuneInLiveRadio: (TuneInTarget) -> Void
    public let onPlayMusicFromHere: (ThreadMusicPlayOutcome) -> Void
    public let onPlayYouTubeFromHere: (PlayFromHereResult, YouTubeWatchVideosPlan?) -> Void
    public let onSequenceYouTubeQueue: (YouTubeWatchVideosPlan) -> Void
    public let onReconnectSpotify: () -> Void
    public let onOpenCapsuleOrFieldNote: (ThreadCapsuleOrFieldNoteItem) -> Void
    public let onOpenKeepsakeOrFile: (ThreadKeepsakeFileItem) -> Void

    public init(
        onSystemBackPopToChatList: @escaping () -> Void = {},
        onOpenThreadProfileSheet: @escaping () -> Void = {},
        onPaneChanged: @escaping (ThreadFlowPane) -> Void = { _ in },
        onReplyToMessage: @escaping (String) -> Void = { _ in },
        onSendDraft: @escaping (ThreadComposerDraft) -> Void = { _ in },
        onPlusTileSelected: @escaping (PlusSheetTileDescriptor) -> Void = { _ in },
        onPlanActionSelected: @escaping (ThreadPlanPlayActionKind) -> Void = { _ in },
        onTuneInLiveRadio: @escaping (TuneInTarget) -> Void = { _ in },
        onPlayMusicFromHere: @escaping (ThreadMusicPlayOutcome) -> Void = { _ in },
        onPlayYouTubeFromHere: @escaping (PlayFromHereResult, YouTubeWatchVideosPlan?) -> Void = { _, _ in },
        onSequenceYouTubeQueue: @escaping (YouTubeWatchVideosPlan) -> Void = { _ in },
        onReconnectSpotify: @escaping () -> Void = {},
        onOpenCapsuleOrFieldNote: @escaping (ThreadCapsuleOrFieldNoteItem) -> Void = { _ in },
        onOpenKeepsakeOrFile: @escaping (ThreadKeepsakeFileItem) -> Void = { _ in }
    ) {
        self.onSystemBackPopToChatList = onSystemBackPopToChatList
        self.onOpenThreadProfileSheet = onOpenThreadProfileSheet
        self.onPaneChanged = onPaneChanged
        self.onReplyToMessage = onReplyToMessage
        self.onSendDraft = onSendDraft
        self.onPlusTileSelected = onPlusTileSelected
        self.onPlanActionSelected = onPlanActionSelected
        self.onTuneInLiveRadio = onTuneInLiveRadio
        self.onPlayMusicFromHere = onPlayMusicFromHere
        self.onPlayYouTubeFromHere = onPlayYouTubeFromHere
        self.onSequenceYouTubeQueue = onSequenceYouTubeQueue
        self.onReconnectSpotify = onReconnectSpotify
        self.onOpenCapsuleOrFieldNote = onOpenCapsuleOrFieldNote
        self.onOpenKeepsakeOrFile = onOpenKeepsakeOrFile
    }
}

/// Deterministic `@MainActor` controller driving `Chat -> Plans & Play -> Media, Radio & Capsules`.
@MainActor
@Observable
public final class ThreadRightwardFlowController {
    public let threadId: String
    public let coordinator: WalkieFlowSessionCoordinator

    public private(set) var activePane: ThreadFlowPane
    public private(set) var isPlusSheetOpen = false
    public private(set) var composerDraft: ThreadComposerDraft
    public private(set) var musicCursor: PlaybackCursor?
    public private(set) var youtubeCursor: PlaybackCursor?
    public private(set) var activeReplyBubbleId: String?
    public private(set) var activeBubbleReplyOffsetDp = 0
    public private(set) var isBubbleReplyArmed = false
    public private(set) var lastGestureResolution: ThreadGestureResolution?
    public private(set) var lastTransitionDurationMs = WalkieFlowPolicy.motionSpringMs

    public init(
        threadId: String,
        coordinator: WalkieFlowSessionCoordinator = WalkieFlowSessionCoordinator()
    ) {
        self.threadId = threadId
        self.coordinator = coordinator
        self.activePane = coordinator.state.paneForThread(threadId)
        self.composerDraft = coordinator.state.draftForThread(threadId)
    }

    public func headerPills() -> [HeaderPeekPill] {
        ThreadRightwardFlowEngine.headerPeekPills(activePane: activePane)
    }

    public func shouldAllowSystemBackPop(isRtl: Bool, touchStartXFraction: Double) -> Bool {
        ThreadRightwardFlowEngine.shouldAllowSystemBackPop(
            activePane: activePane,
            isRtl: isRtl,
            touchStartXFraction: touchStartXFraction
        )
    }

    @discardableResult
    public func selectHeaderPill(
        targetPane: ThreadFlowPane,
        reduceMotion: Bool
    ) -> ThreadFlowTransition {
        let transition = ThreadRightwardFlowEngine.jumpToPill(
            currentPane: activePane,
            targetPane: targetPane,
            reduceMotion: reduceMotion
        )
        isPlusSheetOpen = false
        applyPaneChange(target: transition.targetPane, durationMs: transition.transitionDurationMs)
        return transition
    }

    public func stepBackOnePaneOrCloseSheet(reduceMotion: Bool) -> Bool {
        if isPlusSheetOpen {
            isPlusSheetOpen = false
            return true
        }
        guard let prev = activePane.previousPaneOrNil() else { return false }
        let duration =
            reduceMotion ? WalkieFlowPolicy.motionReducedFadeMs : WalkieFlowPolicy.motionSpringMs
        applyPaneChange(target: prev, durationMs: duration)
        return true
    }

    public func evaluateAndCommitHorizontalSwipe(
        isRtl: Bool,
        touchStartXFraction: Double,
        rawDxDp: Int,
        rawDyDp: Int,
        velocityXDpPerSec: Int,
        reduceMotion: Bool,
        gestureOrigin: ThreadGestureOrigin = .paneCanvas
    ) -> ThreadGestureResolution {
        let resolution = ThreadRightwardFlowEngine.evaluateHorizontalGesture(
            input: ThreadGestureInput(
                activePane: activePane,
                isRtl: isRtl,
                gestureOrigin: gestureOrigin,
                touchStartXFraction: touchStartXFraction,
                rawDxDp: rawDxDp,
                rawDyDp: rawDyDp,
                velocityXDpPerSec: velocityXDpPerSec,
                reduceMotion: reduceMotion
            )
        )
        lastGestureResolution = resolution
        if resolution.outcome == .stepPaneForward || resolution.outcome == .stepPaneBackward {
            isPlusSheetOpen = false
            applyPaneChange(target: resolution.targetPane, durationMs: resolution.transitionDurationMs)
        }
        return resolution
    }

    @discardableResult
    public func onBubbleDragStep(
        messageId: String,
        rawDxDp: Int,
        rawDyDp: Int,
        isRtl: Bool,
        reduceMotion: Bool
    ) -> ThreadGestureResolution {
        activeReplyBubbleId = messageId
        let resolution = ThreadRightwardFlowEngine.evaluateHorizontalGesture(
            input: ThreadGestureInput(
                activePane: activePane,
                isRtl: isRtl,
                gestureOrigin: .messageBubble,
                touchStartXFraction: 0.35,
                rawDxDp: rawDxDp,
                rawDyDp: rawDyDp,
                currentlyReplyArmed: isBubbleReplyArmed,
                reduceMotion: reduceMotion
            )
        )
        lastGestureResolution = resolution
        switch resolution.outcome {
        case .bubbleReplyTracking, .bubbleReplyArmed:
            activeBubbleReplyOffsetDp = resolution.bubbleReplyOffsetDp
            isBubbleReplyArmed = resolution.triggersBubbleReply
        case .stepPaneForward:
            clearBubbleDrag()
            applyPaneChange(target: resolution.targetPane, durationMs: resolution.transitionDurationMs)
        default:
            activeBubbleReplyOffsetDp = 0
            isBubbleReplyArmed = false
        }
        return resolution
    }

    public func onBubbleDragRelease(nowMs: Int64 = 0) -> String? {
        let armedId = isBubbleReplyArmed ? activeReplyBubbleId : nil
        clearBubbleDrag()
        if let armedId {
            updateDraft(
                text: composerDraft.text,
                replyToMessageId: armedId,
                spoilerArmed: composerDraft.spoilerArmed,
                nowMs: nowMs
            )
        }
        return armedId
    }

    private func clearBubbleDrag() {
        activeReplyBubbleId = nil
        activeBubbleReplyOffsetDp = 0
        isBubbleReplyArmed = false
    }

    @discardableResult
    public func togglePlusSheet(isTrustedThread: Bool) -> Bool {
        guard isTrustedThread else {
            isPlusSheetOpen = false
            return false
        }
        isPlusSheetOpen.toggle()
        return isPlusSheetOpen
    }

    public func plusSheetCatalog(
        isTrustedThread: Bool,
        newlyUnlockedSparkleTileIds: Set<String> = []
    ) -> PlusSheetLayout {
        ThreadRightwardFlowEngine.buildPlusSheetCatalog(
            isTrustedThread: isTrustedThread,
            newlyUnlockedSparkleTileIds: newlyUnlockedSparkleTileIds
        )
    }

    public func selectPlusTile(_ tile: PlusSheetTileDescriptor, reduceMotion: Bool) {
        isPlusSheetOpen = false
        let duration =
            reduceMotion ? WalkieFlowPolicy.motionReducedFadeMs : WalkieFlowPolicy.motionSpringMs
        applyPaneChange(target: tile.targetPane, durationMs: duration)
    }

    public func updateDraft(
        text: String,
        replyToMessageId: String? = nil,
        spoilerArmed: Bool? = nil,
        nowMs: Int64 = 0
    ) {
        coordinator.state.updateDraft(
            threadId: threadId,
            text: text,
            replyToMessageId: replyToMessageId,
            spoilerArmed: spoilerArmed ?? composerDraft.spoilerArmed,
            nowMs: nowMs
        )
        composerDraft = coordinator.state.draftForThread(threadId)
    }

    public func consumeDraftForSend(nowMs: Int64 = 0) -> ThreadComposerDraft? {
        let current = composerDraft
        guard current.isNonEmpty else { return nil }
        updateDraft(text: "", replyToMessageId: nil, spoilerArmed: false, nowMs: nowMs)
        return current
    }

    public func deriveMediaQueues(_ state: ThreadRightwardFlowUiState) -> ThreadMediaQueues {
        ThreadMediaQueueEngine.buildQueues(
            threadId: threadId,
            messages: state.messagesForMediaQueue,
            existingMusicCursor: musicCursor,
            existingYoutubeCursor: youtubeCursor
        )
    }

    public func deriveLiveRadioPresence(
        _ state: ThreadRightwardFlowUiState,
        queues: ThreadMediaQueues
    ) -> LiveRadioPresenceState {
        LiveRadioPresenceEngine.reducePresence(
            threadId: threadId,
            selfUserId: state.selfUserId,
            nowMs: state.nowMs,
            beacons: state.radioBeacons,
            trustByUserId: state.peerTrustByUserId,
            threadMusicQueue: queues.musicQueue
        )
    }

    public func tuneInLiveRadio(
        _ state: ThreadRightwardFlowUiState,
        queues: ThreadMediaQueues,
        presence: LiveRadioPresenceState,
        preferredUserId: String? = nil
    ) -> TuneInTarget? {
        guard
            let target = LiveRadioPresenceEngine.resolveTuneInTarget(
                presence: presence,
                threadMusicQueue: queues.musicQueue,
                nowMs: state.nowMs,
                preferredUserId: preferredUserId
            )
        else {
            return nil
        }
        musicCursor = target.cursor
        return target
    }

    public func playMusicFromHere(
        _ state: ThreadRightwardFlowUiState,
        queues: ThreadMediaQueues,
        targetItemId: String
    ) -> ThreadMusicPlayOutcome? {
        guard
            let result = ThreadMediaQueueEngine.playFromHere(
                queues: queues,
                queueKind: .music,
                targetItemId: targetItemId,
                startPositionMs: 0,
                nowMs: state.nowMs
            )
        else {
            return nil
        }
        musicCursor = result.cursor
        let spotifyIds = result.activeSlice
            .filter { $0.link.provider == .spotify }
            .map(\.link.providerTrackId)
        let spotifyPlan: SpotifyHandoffPlan? =
            state.musicProvider == .spotify
            ? SpotifyNonStreamingPlanner.planHandoff(
                sessionState: state.spotifySessionState,
                spotifyTrackIdsFromCursor: spotifyIds,
                existingVipiRadioPlaylistId: state.existingVipiRadioPlaylistId
            )
            : nil
        let applePlan: AppleMusicQueuePlan? =
            state.musicProvider == .appleMusic
            ? AppleMusicQueuePlanner.planQueueHandoff(
                platform: .ios,
                userStorefront: state.userStorefront,
                itemsFromCursor: result.activeSlice,
                threadId: threadId,
                activePlayingThreadId: state.activePlayingThreadId,
                currentSystemEntryItemId: state.currentSystemEntryItemId,
                allThreadMusicItemIds: Set(queues.musicQueue.map(\.itemId))
            )
            : nil
        return ThreadMusicPlayOutcome(
            playResult: result,
            spotifyPlan: spotifyPlan,
            appleMusicPlan: applePlan
        )
    }

    public func playYouTubeFromHere(
        _ state: ThreadRightwardFlowUiState,
        queues: ThreadMediaQueues,
        targetItemId: String
    ) -> (PlayFromHereResult, YouTubeWatchVideosPlan?)? {
        guard
            let result = ThreadMediaQueueEngine.playFromHere(
                queues: queues,
                queueKind: .youtube,
                targetItemId: targetItemId,
                startPositionMs: 0,
                nowMs: state.nowMs
            )
        else {
            return nil
        }
        youtubeCursor = result.cursor
        let plan = YouTubeWatchVideosPlanner.planFromQueue(
            youtubeQueue: queues.youtubeQueue,
            cursorItemId: result.cursor.itemId
        )
        return (result, plan)
    }

    private func applyPaneChange(target: ThreadFlowPane, durationMs: Int) {
        activePane = target
        lastTransitionDurationMs = durationMs
        coordinator.state.setPaneForThread(threadId, pane: target)
    }
}
