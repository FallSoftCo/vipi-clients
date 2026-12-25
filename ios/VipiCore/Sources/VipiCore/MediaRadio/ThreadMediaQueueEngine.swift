import Foundation

/// Optional E2EE track metadata attached by the sender on-device (`Layer 0`).
///
/// Receiver resolves lazily **on tap** (never on message receipt). Spotify-derived API metadata and
/// artwork are strictly transient and stripped from `.vipihistory` backups.
public struct E2eeTrackMetadata: Codable, Equatable, Hashable, Sendable {
    public static let maxTrackDurationMs: Int64 = 43_200_000

    public let isrc: String?
    public let title: String?
    public let artist: String?
    public let durationMs: Int64?

    public init(
        isrc: String? = nil,
        title: String? = nil,
        artist: String? = nil,
        durationMs: Int64? = nil
    ) {
        self.isrc = isrc
        self.title = title
        self.artist = artist
        self.durationMs = durationMs
    }

    public func sanitized() -> E2eeTrackMetadata {
        let cleanIsrc = CrossProviderTrackMatcher.normalizeIsrc(isrc)
        let cleanTitle = title.map { MediaTextSanitizer.sanitizeLabel($0) }.flatMap { $0.isEmpty ? nil : $0 }
        let cleanArtist = artist.map { MediaTextSanitizer.sanitizeLabel($0) }.flatMap { $0.isEmpty ? nil : $0 }
        let cleanDuration: Int64?
        if let durationMs, (1...Self.maxTrackDurationMs).contains(durationMs) {
            cleanDuration = durationMs
        } else {
            cleanDuration = nil
        }
        return E2eeTrackMetadata(
            isrc: cleanIsrc,
            title: cleanTitle,
            artist: cleanArtist,
            durationMs: cleanDuration
        )
    }

    public var isEmpty: Bool {
        isrc == nil && title == nil && artist == nil && durationMs == nil
    }
}

/// Ephemeral in-memory Spotify API metadata/artwork entry (`Layer 0` & `Layer 3` Non-Streaming SDA).
public struct TransientSpotifyMetadata: Codable, Equatable, Hashable, Sendable {
    public static let spotifyTransientTtlMs: Int64 = 3_600_000
    private static let maxClockSkewMs: Int64 = 60_000

    public let spotifyTrackId: String
    public let title: String?
    public let artist: String?
    public let artworkUrl: String?
    public let fetchedAtMs: Int64

    public init(
        spotifyTrackId: String,
        title: String?,
        artist: String?,
        artworkUrl: String?,
        fetchedAtMs: Int64
    ) {
        self.spotifyTrackId = spotifyTrackId
        self.title = title
        self.artist = artist
        self.artworkUrl = artworkUrl
        self.fetchedAtMs = fetchedAtMs
    }

    public func isExpired(nowMs: Int64) -> Bool {
        nowMs < fetchedAtMs - Self.maxClockSkewMs || nowMs >= fetchedAtMs + Self.spotifyTransientTtlMs
    }
}

/// Deterministic per-thread queue entry (`itemId == "\(messageId):\(trackIndex)"`).
public struct MediaQueueItem: Codable, Equatable, Hashable, Sendable {
    public let itemId: String
    public let messageId: String
    public let trackIndex: Int
    public let createdAtMs: Int64
    public let senderUserId: String
    public let link: ExtractedMediaLink
    public let e2eeMetadata: E2eeTrackMetadata?
    public let transientSpotifyMetadata: TransientSpotifyMetadata?

    public init(
        itemId: String,
        messageId: String,
        trackIndex: Int,
        createdAtMs: Int64,
        senderUserId: String,
        link: ExtractedMediaLink,
        e2eeMetadata: E2eeTrackMetadata? = nil,
        transientSpotifyMetadata: TransientSpotifyMetadata? = nil
    ) {
        self.itemId = itemId
        self.messageId = messageId
        self.trackIndex = trackIndex
        self.createdAtMs = createdAtMs
        self.senderUserId = senderUserId
        self.link = link
        self.e2eeMetadata = e2eeMetadata
        self.transientSpotifyMetadata = transientSpotifyMetadata
    }

    /// Scrubs all transient Spotify API metadata and artwork before `.vipihistory` persistence.
    public func scrubbedForHistoryBackup() -> MediaQueueItem {
        let preservedE2ee: E2eeTrackMetadata?
        if link.provider == .spotify {
            preservedE2ee = nil
        } else if let sanitized = e2eeMetadata?.sanitized(), !sanitized.isEmpty {
            preservedE2ee = sanitized
        } else {
            preservedE2ee = nil
        }
        return MediaQueueItem(
            itemId: itemId,
            messageId: messageId,
            trackIndex: trackIndex,
            createdAtMs: createdAtMs,
            senderUserId: senderUserId,
            link: link,
            e2eeMetadata: preservedE2ee,
            transientSpotifyMetadata: nil
        )
    }

    public func activeTransientSpotifyMetadata(nowMs: Int64) -> TransientSpotifyMetadata? {
        guard let transientSpotifyMetadata, !transientSpotifyMetadata.isExpired(nowMs: nowMs) else {
            return nil
        }
        return transientSpotifyMetadata
    }

    public static func formatItemId(messageId: String, trackIndex: Int) -> String {
        "\(messageId):\(trackIndex)"
    }
}

/// Local per-thread playback cursor (`{ item_id, position_ms, updated_at }`).
public struct PlaybackCursor: Codable, Equatable, Hashable, Sendable {
    public let itemId: String
    public let positionMs: Int64
    public let updatedAtMs: Int64

    public init(itemId: String, positionMs: Int64, updatedAtMs: Int64) {
        self.itemId = itemId
        self.positionMs = positionMs
        self.updatedAtMs = updatedAtMs
    }

    public func normalized() -> PlaybackCursor {
        PlaybackCursor(itemId: itemId, positionMs: max(0, positionMs), updatedAtMs: updatedAtMs)
    }
}

/// Message input fed into `ThreadMediaQueueEngine` to derive deterministic per-thread queues.
public struct ThreadMessageMediaInput: Equatable, Hashable, Sendable {
    public let messageId: String
    public let createdAtMs: Int64
    public let senderUserId: String
    public let bodyText: String
    public let metadataByTrackIndex: [Int: E2eeTrackMetadata]
    public let transientSpotifyByTrackId: [String: TransientSpotifyMetadata]
    public let isDeleted: Bool

    public init(
        messageId: String,
        createdAtMs: Int64,
        senderUserId: String,
        bodyText: String,
        metadataByTrackIndex: [Int: E2eeTrackMetadata] = [:],
        transientSpotifyByTrackId: [String: TransientSpotifyMetadata] = [:],
        isDeleted: Bool = false
    ) {
        self.messageId = messageId
        self.createdAtMs = createdAtMs
        self.senderUserId = senderUserId
        self.bodyText = bodyText
        self.metadataByTrackIndex = metadataByTrackIndex
        self.transientSpotifyByTrackId = transientSpotifyByTrackId
        self.isDeleted = isDeleted
    }
}

/// Segregated per-thread `music_queue` and `youtube_queue` plus independent local cursors.
public struct ThreadMediaQueues: Equatable, Hashable, Sendable {
    public let threadId: String
    public let musicQueue: [MediaQueueItem]
    public let youtubeQueue: [MediaQueueItem]
    public let musicCursor: PlaybackCursor?
    public let youtubeCursor: PlaybackCursor?

    public init(
        threadId: String,
        musicQueue: [MediaQueueItem],
        youtubeQueue: [MediaQueueItem],
        musicCursor: PlaybackCursor? = nil,
        youtubeCursor: PlaybackCursor? = nil
    ) {
        self.threadId = threadId
        self.musicQueue = musicQueue
        self.youtubeQueue = youtubeQueue
        self.musicCursor = musicCursor
        self.youtubeCursor = youtubeCursor
    }
}

/// Result of `"Play from here"` cursor activation on a specific `MediaQueueKind`.
public struct PlayFromHereResult: Equatable, Hashable, Sendable {
    public let queues: ThreadMediaQueues
    public let cursor: PlaybackCursor
    public let activeSlice: [MediaQueueItem]

    public init(queues: ThreadMediaQueues, cursor: PlaybackCursor, activeSlice: [MediaQueueItem]) {
        self.queues = queues
        self.cursor = cursor
        self.activeSlice = activeSlice
    }
}

/// Vault backup & `AccountDeletion` policy for Phase 6 Media Sequencing, Live Radio & Watch Together.
public enum MediaVaultPersistencePolicy: Sendable {
    public static let historyBackupStrippedVaultKinds: Set<String> = [
        "media-music-queue",
        "media-youtube-queue",
        "media-playback-cursor",
        "spotify-transient-meta",
        "spotify-pkce-token",
        "live-radio-presence",
        "watch-together-anchor"
    ]

    public static func shouldStripVaultKindFromBackup(_ vaultKind: String) -> Bool {
        historyBackupStrippedVaultKinds.contains(vaultKind)
    }
}

/// Account-scoped Phase 6 state container supporting atomic wipe on `AccountDeletion`.
public struct AccountMediaRadioState: Equatable, Hashable, Sendable {
    public let musicProvider: MusicProviderPreference
    public let threadsById: [String: ThreadMediaQueues]
    public let hasSpotifyRefreshToken: Bool
    public let vipiRadioPlaylistId: String?
    public let transientSpotifyCache: [String: TransientSpotifyMetadata]
    public let crossProviderCache: [String: String]
    public let activePresenceThreads: Set<String>
    public let activeWatchTogetherSessions: Set<String>

    public init(
        musicProvider: MusicProviderPreference = .none,
        threadsById: [String: ThreadMediaQueues] = [:],
        hasSpotifyRefreshToken: Bool = false,
        vipiRadioPlaylistId: String? = nil,
        transientSpotifyCache: [String: TransientSpotifyMetadata] = [:],
        crossProviderCache: [String: String] = [:],
        activePresenceThreads: Set<String> = [],
        activeWatchTogetherSessions: Set<String> = []
    ) {
        self.musicProvider = musicProvider
        self.threadsById = threadsById
        self.hasSpotifyRefreshToken = hasSpotifyRefreshToken
        self.vipiRadioPlaylistId = vipiRadioPlaylistId
        self.transientSpotifyCache = transientSpotifyCache
        self.crossProviderCache = crossProviderCache
        self.activePresenceThreads = activePresenceThreads
        self.activeWatchTogetherSessions = activeWatchTogetherSessions
    }

    public var isCompletelyErased: Bool {
        musicProvider == .none
            && threadsById.isEmpty
            && !hasSpotifyRefreshToken
            && vipiRadioPlaylistId == nil
            && transientSpotifyCache.isEmpty
            && crossProviderCache.isEmpty
            && activePresenceThreads.isEmpty
            && activeWatchTogetherSessions.isEmpty
    }

    public func eraseForAccountDeletion() -> AccountMediaRadioState {
        AccountMediaRadioState()
    }
}

enum MediaTextSanitizer {
    static let maxLabelGraphemes = 200

    static func sanitizeLabel(_ raw: String, maxGraphemes: Int = maxLabelGraphemes) -> String {
        var cleanedScalars = String.UnicodeScalarView()
        for scalar in raw.unicodeScalars {
            let v = scalar.value
            let disallowed =
                v <= 0x1F
                || (0x7F...0x9F).contains(v)
                || (0x202A...0x202E).contains(v)
                || (0x2066...0x2069).contains(v)
            if !disallowed {
                cleanedScalars.append(scalar)
            }
        }
        let trimmed = String(cleanedScalars).trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.count <= maxGraphemes {
            return trimmed
        }
        return String(trimmed.prefix(maxGraphemes))
    }
}

/// Pure deterministic builder and cursor reducer for per-thread `music_queue` and `youtube_queue`.
public enum ThreadMediaQueueEngine: Sendable {
    public static func buildQueues(
        threadId: String,
        messages: [ThreadMessageMediaInput],
        existingMusicCursor: PlaybackCursor? = nil,
        existingYoutubeCursor: PlaybackCursor? = nil
    ) -> ThreadMediaQueues {
        let prevMusicIds = messagesAllPossibleOrder(messages, kind: .music)
        let prevYoutubeIds = messagesAllPossibleOrder(messages, kind: .youtube)

        var deduped: [String: ThreadMessageMediaInput] = [:]
        for msg in messages {
            let cleanId = msg.messageId.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !cleanId.isEmpty else { continue }
            let existing = deduped[cleanId]
            if existing == nil || msg.isDeleted {
                deduped[cleanId] = ThreadMessageMediaInput(
                    messageId: cleanId,
                    createdAtMs: msg.createdAtMs,
                    senderUserId: msg.senderUserId,
                    bodyText: msg.bodyText,
                    metadataByTrackIndex: msg.metadataByTrackIndex,
                    transientSpotifyByTrackId: msg.transientSpotifyByTrackId,
                    isDeleted: msg.isDeleted
                )
            }
        }

        let sortedMessages = deduped.values
            .filter { !$0.isDeleted }
            .sorted { lhs, rhs in
                if lhs.createdAtMs != rhs.createdAtMs {
                    return lhs.createdAtMs < rhs.createdAtMs
                }
                return compareUnicodeScalars(lhs.messageId, rhs.messageId) < 0
            }

        var musicItems: [MediaQueueItem] = []
        var youtubeItems: [MediaQueueItem] = []

        for msg in sortedMessages {
            let links = MediaLinkExtractor.extractAllFromMessage(msg.bodyText)
            for (trackIdx, link) in links.enumerated() {
                let itemId = MediaQueueItem.formatItemId(messageId: msg.messageId, trackIndex: trackIdx)
                let rawMeta = msg.metadataByTrackIndex[trackIdx]?.sanitized()
                let sanitizedMeta = (rawMeta?.isEmpty == false) ? rawMeta : nil
                let transientSpotify =
                    link.provider == .spotify ? msg.transientSpotifyByTrackId[link.providerTrackId] : nil
                let item = MediaQueueItem(
                    itemId: itemId,
                    messageId: msg.messageId,
                    trackIndex: trackIdx,
                    createdAtMs: msg.createdAtMs,
                    senderUserId: msg.senderUserId,
                    link: link,
                    e2eeMetadata: sanitizedMeta,
                    transientSpotifyMetadata: transientSpotify
                )
                switch link.queueKind {
                case .music:
                    musicItems.append(item)
                case .youtube:
                    youtubeItems.append(item)
                }
            }
        }

        return ThreadMediaQueues(
            threadId: threadId,
            musicQueue: musicItems,
            youtubeQueue: youtubeItems,
            musicCursor: reconcileCursor(existingMusicCursor, liveQueue: musicItems, historicalOrderIds: prevMusicIds),
            youtubeCursor: reconcileCursor(
                existingYoutubeCursor,
                liveQueue: youtubeItems,
                historicalOrderIds: prevYoutubeIds
            )
        )
    }

    /// Activates `"Play from here"` for `targetItemId` inside `queueKind`, refusing cross-queue IDs.
    public static func playFromHere(
        queues: ThreadMediaQueues,
        queueKind: MediaQueueKind,
        targetItemId: String,
        startPositionMs: Int64 = 0,
        nowMs: Int64
    ) -> PlayFromHereResult? {
        let targetList = queueKind == .music ? queues.musicQueue : queues.youtubeQueue
        guard let idx = targetList.firstIndex(where: { $0.itemId == targetItemId }) else {
            return nil
        }
        let cursor = PlaybackCursor(
            itemId: targetItemId,
            positionMs: max(0, startPositionMs),
            updatedAtMs: nowMs
        )
        let updated = ThreadMediaQueues(
            threadId: queues.threadId,
            musicQueue: queues.musicQueue,
            youtubeQueue: queues.youtubeQueue,
            musicCursor: queueKind == .music ? cursor : queues.musicCursor,
            youtubeCursor: queueKind == .youtube ? cursor : queues.youtubeCursor
        )
        return PlayFromHereResult(
            queues: updated,
            cursor: cursor,
            activeSlice: Array(targetList[idx...])
        )
    }

    private static func messagesAllPossibleOrder(
        _ messages: [ThreadMessageMediaInput],
        kind: MediaQueueKind
    ) -> [String] {
        var seen: [String: ThreadMessageMediaInput] = [:]
        for msg in messages {
            let cleanId = msg.messageId.trimmingCharacters(in: .whitespacesAndNewlines)
            if !cleanId.isEmpty && seen[cleanId] == nil {
                seen[cleanId] = ThreadMessageMediaInput(
                    messageId: cleanId,
                    createdAtMs: msg.createdAtMs,
                    senderUserId: msg.senderUserId,
                    bodyText: msg.bodyText,
                    metadataByTrackIndex: msg.metadataByTrackIndex,
                    transientSpotifyByTrackId: msg.transientSpotifyByTrackId,
                    isDeleted: msg.isDeleted
                )
            }
        }
        let sorted = seen.values.sorted { lhs, rhs in
            if lhs.createdAtMs != rhs.createdAtMs {
                return lhs.createdAtMs < rhs.createdAtMs
            }
            return compareUnicodeScalars(lhs.messageId, rhs.messageId) < 0
        }
        var ids: [String] = []
        for msg in sorted {
            let links = MediaLinkExtractor.extractAllFromMessage(msg.bodyText)
            for (trackIdx, link) in links.enumerated() where link.queueKind == kind {
                ids.append(MediaQueueItem.formatItemId(messageId: msg.messageId, trackIndex: trackIdx))
            }
        }
        return ids
    }

    private static func reconcileCursor(
        _ existing: PlaybackCursor?,
        liveQueue: [MediaQueueItem],
        historicalOrderIds: [String]
    ) -> PlaybackCursor? {
        guard let existing, !liveQueue.isEmpty else { return nil }
        if liveQueue.contains(where: { $0.itemId == existing.itemId }) {
            return existing.normalized()
        }
        let liveSet = Set(liveQueue.map(\.itemId))
        if let oldIdx = historicalOrderIds.firstIndex(of: existing.itemId), oldIdx + 1 < historicalOrderIds.count {
            for idx in (oldIdx + 1)..<historicalOrderIds.count {
                let candidateId = historicalOrderIds[idx]
                if liveSet.contains(candidateId) {
                    return PlaybackCursor(itemId: candidateId, positionMs: 0, updatedAtMs: existing.updatedAtMs)
                }
            }
        }
        return PlaybackCursor(itemId: liveQueue[0].itemId, positionMs: 0, updatedAtMs: existing.updatedAtMs)
    }

    static func compareUnicodeScalars(_ a: String, _ b: String) -> Int {
        if a == b { return 0 }
        return a.unicodeScalars.lexicographicallyPrecedes(b.unicodeScalars) ? -1 : 1
    }
}
