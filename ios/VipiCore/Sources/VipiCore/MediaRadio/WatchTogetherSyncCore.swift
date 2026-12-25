import Foundation

/// Deterministic NTP-offset E2EE Anchor State for YouTube Watch Together (`Layer 6`).
public struct WatchTogetherAnchorState: Codable, Equatable, Hashable, Sendable {
    public static let currentVersion = 1
    public static let minPlaybackRate = 0.25
    public static let maxPlaybackRate = 2.0

    public let version: Int
    public let sessionId: String
    public let videoId: String
    public let queueItemId: String?
    public let playing: Bool
    public let anchorPositionMs: Int64
    public let anchorServerEpochMs: Int64
    public let revision: Int64
    public let playbackRate: Double
    public let actorUserId: String

    public init(
        version: Int = WatchTogetherAnchorState.currentVersion,
        sessionId: String,
        videoId: String,
        queueItemId: String? = nil,
        playing: Bool,
        anchorPositionMs: Int64,
        anchorServerEpochMs: Int64,
        revision: Int64,
        playbackRate: Double = 1.0,
        actorUserId: String
    ) {
        self.version = version
        self.sessionId = sessionId
        self.videoId = videoId
        self.queueItemId = queueItemId
        self.playing = playing
        self.anchorPositionMs = anchorPositionMs
        self.anchorServerEpochMs = anchorServerEpochMs
        self.revision = revision
        self.playbackRate = playbackRate
        self.actorUserId = actorUserId
    }

    public func validated() -> WatchTogetherAnchorState? {
        let cleanSession = sessionId.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanActor = actorUserId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanSession.isEmpty,
            !cleanActor.isEmpty,
            MediaLinkExtractor.isValidYouTubeVideoId(videoId),
            anchorServerEpochMs > 0,
            revision >= 1,
            playbackRate.isFinite
        else {
            return nil
        }
        let clampedRate = min(max(playbackRate, Self.minPlaybackRate), Self.maxPlaybackRate)
        let roundedRate = (clampedRate * 100.0).rounded() / 100.0
        let cleanQueueId = queueItemId?.trimmingCharacters(in: .whitespacesAndNewlines)
        return WatchTogetherAnchorState(
            version: Self.currentVersion,
            sessionId: cleanSession,
            videoId: videoId,
            queueItemId: (cleanQueueId?.isEmpty == false) ? cleanQueueId : nil,
            playing: playing,
            anchorPositionMs: max(0, anchorPositionMs),
            anchorServerEpochMs: anchorServerEpochMs,
            revision: revision,
            playbackRate: roundedRate,
            actorUserId: cleanActor
        )
    }
}

/// Player command produced by `WatchTogetherSyncEngine.evaluateDrift`.
public enum WatchTogetherPlayerAction: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case noOp = "no_op"
    case loadVideo = "load_video"
    case seekAndSync = "seek_and_sync"
    case syncPlayState = "sync_play_state"
}

/// Drift evaluation result enforcing the `> 1,750 ms` deadband threshold (`Layer 6`).
public struct WatchTogetherDriftDecision: Equatable, Hashable, Sendable {
    public let action: WatchTogetherPlayerAction
    public let expectedPositionMs: Int64
    public let driftMs: Int64
    public let seekToMs: Int64?
    public let shouldPlay: Bool

    public init(
        action: WatchTogetherPlayerAction,
        expectedPositionMs: Int64,
        driftMs: Int64,
        seekToMs: Int64?,
        shouldPlay: Bool
    ) {
        self.action = action
        self.expectedPositionMs = expectedPositionMs
        self.driftMs = driftMs
        self.seekToMs = seekToMs
        self.shouldPlay = shouldPlay
    }
}

/// Error recovery action for YouTube IFrame errors `101`, `150`, and `153` (`Layer 6`).
public enum WatchTogetherErrorAction: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case advanceQueue = "advance_queue"
    case queueExhaustedOpenNative = "queue_exhausted_open_native"
    case blockedMissingHttpsOrigin = "blocked_missing_https_origin"
    case circuitBreakerOpenNative = "circuit_breaker_open_native"
}

/// Outcome of handling an IFrame player error during Watch Together (`Layer 6`).
public struct WatchTogetherErrorResolution: Equatable, Hashable, Sendable {
    public let action: WatchTogetherErrorAction
    public let nextAnchor: WatchTogetherAnchorState
    public let fallbackNativeUrl: String
    public let nextConsecutiveErrorCount: Int

    public init(
        action: WatchTogetherErrorAction,
        nextAnchor: WatchTogetherAnchorState,
        fallbackNativeUrl: String,
        nextConsecutiveErrorCount: Int
    ) {
        self.action = action
        self.nextAnchor = nextAnchor
        self.fallbackNativeUrl = fallbackNativeUrl
        self.nextConsecutiveErrorCount = nextConsecutiveErrorCount
    }
}

/// Timestamped Watch Together comment (`{ video_id, at_ms, text }`, `Layer 6`).
public struct WatchTogetherComment: Codable, Equatable, Hashable, Sendable {
    public let commentId: String
    public let videoId: String
    public let authorUserId: String
    public let atMs: Int64
    public let text: String
    public let createdAtMs: Int64

    public init(
        commentId: String,
        videoId: String,
        authorUserId: String,
        atMs: Int64,
        text: String,
        createdAtMs: Int64
    ) {
        self.commentId = commentId
        self.videoId = videoId
        self.authorUserId = authorUserId
        self.atMs = atMs
        self.text = text
        self.createdAtMs = createdAtMs
    }

    public func sanitized() -> WatchTogetherComment? {
        let cleanId = commentId.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanAuthor = authorUserId.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanText = MediaTextSanitizer.sanitizeLabel(text, maxGraphemes: 500)
        guard !cleanId.isEmpty,
            !cleanAuthor.isEmpty,
            MediaLinkExtractor.isValidYouTubeVideoId(videoId),
            !cleanText.isEmpty
        else {
            return nil
        }
        return WatchTogetherComment(
            commentId: cleanId,
            videoId: videoId,
            authorUserId: cleanAuthor,
            atMs: max(0, atMs),
            text: cleanText,
            createdAtMs: createdAtMs
        )
    }
}

/// Pure Layer 6 YouTube Watch Together NTP-offset Anchor State engine, LWW revision resolver,
/// IFrame error `101`/`150`/`153` + WebView policy handler, and timestamped comment sorter.
public enum WatchTogetherSyncEngine: Sendable {
    public static let driftSeekThresholdMs: Int64 = 1_750
    public static let minViewportWidthPx = 200
    public static let minViewportHeightPx = 200
    public static let maxConsecutiveErrorSkips = 3

    public static func syncedNowMs(localClockMs: Int64, ntpOffsetMs: Int64) -> Int64 {
        localClockMs + ntpOffsetMs
    }

    public static func expectedPositionMs(
        anchor: WatchTogetherAnchorState,
        syncedNowMs: Int64,
        videoDurationMs: Int64? = nil
    ) -> Int64 {
        let basePos = max(0, anchor.anchorPositionMs)
        let projected: Int64
        if !anchor.playing {
            projected = basePos
        } else {
            let elapsedMs = max(0, syncedNowMs - anchor.anchorServerEpochMs)
            let rateBps = Int64((anchor.playbackRate * 10_000.0).rounded())
            projected = basePos + ((elapsedMs * rateBps) / 10_000)
        }
        if let videoDurationMs, videoDurationMs >= 0 {
            return min(projected, videoDurationMs)
        }
        return projected
    }

    public static func evaluateDrift(
        anchor: WatchTogetherAnchorState,
        syncedNowMs: Int64,
        localVideoId: String?,
        localPositionMs: Int64,
        localIsPlaying: Bool,
        videoDurationMs: Int64? = nil
    ) -> WatchTogetherDriftDecision {
        let expected = expectedPositionMs(
            anchor: anchor,
            syncedNowMs: syncedNowMs,
            videoDurationMs: videoDurationMs
        )
        let drift = localPositionMs - expected
        if localVideoId != anchor.videoId {
            return WatchTogetherDriftDecision(
                action: .loadVideo,
                expectedPositionMs: expected,
                driftMs: drift,
                seekToMs: expected,
                shouldPlay: anchor.playing
            )
        }
        if abs(drift) > driftSeekThresholdMs {
            return WatchTogetherDriftDecision(
                action: .seekAndSync,
                expectedPositionMs: expected,
                driftMs: drift,
                seekToMs: expected,
                shouldPlay: anchor.playing
            )
        }
        if localIsPlaying != anchor.playing {
            return WatchTogetherDriftDecision(
                action: .syncPlayState,
                expectedPositionMs: expected,
                driftMs: drift,
                seekToMs: nil,
                shouldPlay: anchor.playing
            )
        }
        return WatchTogetherDriftDecision(
            action: .noOp,
            expectedPositionMs: expected,
            driftMs: drift,
            seekToMs: nil,
            shouldPlay: anchor.playing
        )
    }

    public static func resolveAnchorConflict(
        current: WatchTogetherAnchorState,
        incoming: WatchTogetherAnchorState,
        hostUserId: String
    ) -> WatchTogetherAnchorState {
        guard let validCurrent = current.validated() else { return incoming }
        guard let validIncoming = incoming.validated(), validIncoming.sessionId == validCurrent.sessionId else {
            return validCurrent
        }
        if validIncoming.revision != validCurrent.revision {
            return validIncoming.revision > validCurrent.revision ? validIncoming : validCurrent
        }
        if validIncoming.anchorServerEpochMs != validCurrent.anchorServerEpochMs {
            return validIncoming.anchorServerEpochMs > validCurrent.anchorServerEpochMs
                ? validIncoming
                : validCurrent
        }
        let currentIsHost = validCurrent.actorUserId == hostUserId
        let incomingIsHost = validIncoming.actorUserId == hostUserId
        if currentIsHost != incomingIsHost {
            return incomingIsHost ? validIncoming : validCurrent
        }
        let actorCmp = ThreadMediaQueueEngine.compareUnicodeScalars(
            validIncoming.actorUserId,
            validCurrent.actorUserId
        )
        if actorCmp != 0 {
            return actorCmp > 0 ? validIncoming : validCurrent
        }
        if validIncoming.playing != validCurrent.playing {
            return !validIncoming.playing ? validIncoming : validCurrent
        }
        if validIncoming.anchorPositionMs != validCurrent.anchorPositionMs {
            return validIncoming.anchorPositionMs > validCurrent.anchorPositionMs ? validIncoming : validCurrent
        }
        let vidCmp = ThreadMediaQueueEngine.compareUnicodeScalars(validIncoming.videoId, validCurrent.videoId)
        return vidCmp >= 0 ? validIncoming : validCurrent
    }

    public static func handleIframeError(
        errorCode: Int,
        currentAnchor: WatchTogetherAnchorState,
        youtubeQueue: [MediaQueueItem],
        syncedNowMs: Int64,
        actorUserId: String,
        hasValidHttpsOriginBaseUrl: Bool = true,
        consecutiveErrorCount: Int = 0
    ) -> WatchTogetherErrorResolution {
        let fallbackUrl = "https://www.youtube.com/watch?v=\(currentAnchor.videoId)"
        let nextCount = consecutiveErrorCount + 1
        let pausedCurrent = WatchTogetherAnchorState(
            version: currentAnchor.version,
            sessionId: currentAnchor.sessionId,
            videoId: currentAnchor.videoId,
            queueItemId: currentAnchor.queueItemId,
            playing: false,
            anchorPositionMs: expectedPositionMs(anchor: currentAnchor, syncedNowMs: syncedNowMs),
            anchorServerEpochMs: max(syncedNowMs, currentAnchor.anchorServerEpochMs),
            revision: currentAnchor.revision + 1,
            playbackRate: currentAnchor.playbackRate,
            actorUserId: actorUserId
        )

        if errorCode == 153 && !hasValidHttpsOriginBaseUrl {
            return WatchTogetherErrorResolution(
                action: .blockedMissingHttpsOrigin,
                nextAnchor: pausedCurrent,
                fallbackNativeUrl: fallbackUrl,
                nextConsecutiveErrorCount: nextCount
            )
        }
        if nextCount > maxConsecutiveErrorSkips {
            return WatchTogetherErrorResolution(
                action: .circuitBreakerOpenNative,
                nextAnchor: pausedCurrent,
                fallbackNativeUrl: fallbackUrl,
                nextConsecutiveErrorCount: nextCount
            )
        }
        let handledCodes: Set<Int> = [101, 150, 153]
        guard handledCodes.contains(errorCode) else {
            return WatchTogetherErrorResolution(
                action: .queueExhaustedOpenNative,
                nextAnchor: pausedCurrent,
                fallbackNativeUrl: fallbackUrl,
                nextConsecutiveErrorCount: nextCount
            )
        }

        let currentIdx: Int?
        if let qId = currentAnchor.queueItemId {
            currentIdx = youtubeQueue.firstIndex { $0.itemId == qId }
        } else {
            currentIdx = youtubeQueue.firstIndex { $0.link.providerTrackId == currentAnchor.videoId }
        }
        guard let currentIdx, currentIdx + 1 < youtubeQueue.count else {
            return WatchTogetherErrorResolution(
                action: .queueExhaustedOpenNative,
                nextAnchor: pausedCurrent,
                fallbackNativeUrl: fallbackUrl,
                nextConsecutiveErrorCount: nextCount
            )
        }
        let nextItem = youtubeQueue[currentIdx + 1]
        let advancedAnchor = WatchTogetherAnchorState(
            version: currentAnchor.version,
            sessionId: currentAnchor.sessionId,
            videoId: nextItem.link.providerTrackId,
            queueItemId: nextItem.itemId,
            playing: currentAnchor.playing,
            anchorPositionMs: 0,
            anchorServerEpochMs: max(syncedNowMs, currentAnchor.anchorServerEpochMs),
            revision: currentAnchor.revision + 1,
            playbackRate: currentAnchor.playbackRate,
            actorUserId: actorUserId
        )
        return WatchTogetherErrorResolution(
            action: .advanceQueue,
            nextAnchor: advancedAnchor,
            fallbackNativeUrl: fallbackUrl,
            nextConsecutiveErrorCount: nextCount
        )
    }

    public static func isCompliantWebViewSetup(
        baseUrl: String,
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        hasOverlayOccludingPlayer: Bool,
        playsInlineEnabled: Bool
    ) -> Bool {
        if viewportWidthPx < minViewportWidthPx
            || viewportHeightPx < minViewportHeightPx
            || hasOverlayOccludingPlayer
            || !playsInlineEnabled
        {
            return false
        }
        let trimmed = baseUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.lowercased().hasPrefix("https://") else { return false }
        let afterScheme = String(trimmed.dropFirst(8))
        let authority = String(
            afterScheme.split(whereSeparator: { $0 == "/" || $0 == "?" || $0 == "#" }).first ?? ""
        )
        let host = String(authority.split(separator: ":", maxSplits: 1).first ?? "").lowercased()
        return host.contains(".")
            && host != "localhost"
            && !host.hasSuffix(".local")
            && host.utf8.allSatisfy { b in
                (b >= 97 && b <= 122) || (b >= 48 && b <= 57) || b == 45 || b == 46
            }
    }

    public static func shouldPauseWebViewOnHostBackground(isHostResumed: Bool) -> Bool {
        !isHostResumed
    }

    public static func sortCommentsForVideo(
        comments: [WatchTogetherComment],
        videoId: String
    ) -> [WatchTogetherComment] {
        guard MediaLinkExtractor.isValidYouTubeVideoId(videoId) else { return [] }
        var deduped: [String: WatchTogetherComment] = [:]
        for raw in comments {
            guard let clean = raw.sanitized(), clean.videoId == videoId else { continue }
            if deduped[clean.commentId] == nil {
                deduped[clean.commentId] = clean
            }
        }
        return deduped.values.sorted { lhs, rhs in
            if lhs.atMs != rhs.atMs { return lhs.atMs < rhs.atMs }
            if lhs.createdAtMs != rhs.createdAtMs { return lhs.createdAtMs < rhs.createdAtMs }
            return ThreadMediaQueueEngine.compareUnicodeScalars(lhs.commentId, rhs.commentId) < 0
        }
    }

    public static func clampSeekToComment(
        comment: WatchTogetherComment,
        activeVideoId: String,
        videoDurationMs: Int64?
    ) -> Int64? {
        guard comment.videoId == activeVideoId else { return nil }
        let lowerBounded = max(0, comment.atMs)
        if let videoDurationMs, videoDurationMs >= 0 {
            return min(lowerBounded, videoDurationMs)
        }
        return lowerBounded
    }
}
