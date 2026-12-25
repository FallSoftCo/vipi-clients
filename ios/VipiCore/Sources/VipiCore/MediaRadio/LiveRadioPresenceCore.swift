import Foundation

/// Peer trust state gating ambient Live Radio presence (`Layer 5`).
public struct MediaPeerTrust: Codable, Equatable, Hashable, Sendable {
    public let isTrusted: Bool
    public let isBlocked: Bool

    public init(isTrusted: Bool, isBlocked: Bool = false) {
        self.isTrusted = isTrusted
        self.isBlocked = isBlocked
    }

    public var isAllowedInLiveRadio: Bool {
        isTrusted && !isBlocked
    }
}

/// Ephemeral E2EE Live Radio presence beacon (`Layer 5`).
public struct LiveRadioPresenceBeacon: Codable, Equatable, Hashable, Sendable {
    public static let currentVersion = 1
    public static let minTtlMs: Int64 = 15_000
    public static let defaultTtlMs: Int64 = 90_000
    public static let maxTtlMs: Int64 = 180_000
    public static let maxFutureSkewMs: Int64 = 30_000

    public let version: Int
    public let threadId: String
    public let userId: String
    public let displayName: String
    public let isListening: Bool
    public let inThreadRadio: Bool
    public let queueItemId: String?
    public let provider: MediaLinkProvider?
    public let providerTrackId: String?
    public let isrc: String?
    public let trackTitle: String?
    public let artistName: String?
    public let emittedAtMs: Int64
    public let ttlMs: Int64

    public init(
        version: Int = LiveRadioPresenceBeacon.currentVersion,
        threadId: String,
        userId: String,
        displayName: String,
        isListening: Bool,
        inThreadRadio: Bool,
        queueItemId: String? = nil,
        provider: MediaLinkProvider? = nil,
        providerTrackId: String? = nil,
        isrc: String? = nil,
        trackTitle: String? = nil,
        artistName: String? = nil,
        emittedAtMs: Int64,
        ttlMs: Int64 = LiveRadioPresenceBeacon.defaultTtlMs
    ) {
        self.version = version
        self.threadId = threadId
        self.userId = userId
        self.displayName = displayName
        self.isListening = isListening
        self.inThreadRadio = inThreadRadio
        self.queueItemId = queueItemId
        self.provider = provider
        self.providerTrackId = providerTrackId
        self.isrc = isrc
        self.trackTitle = trackTitle
        self.artistName = artistName
        self.emittedAtMs = emittedAtMs
        self.ttlMs = ttlMs
    }

    public func clamped() -> LiveRadioPresenceBeacon? {
        let cleanThread = threadId.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanUser = userId.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanName = MediaTextSanitizer.sanitizeLabel(displayName, maxGraphemes: 80)
        guard !cleanThread.isEmpty, !cleanUser.isEmpty, !cleanName.isEmpty, emittedAtMs > 0 else {
            return nil
        }
        if provider == .youtube {
            return nil
        }
        let cleanQueueId = queueItemId?.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanTrackId = providerTrackId?.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanTitle = trackTitle.map { MediaTextSanitizer.sanitizeLabel($0) }
        let cleanArtist = artistName.map { MediaTextSanitizer.sanitizeLabel($0) }
        let clampedTtl = min(max(ttlMs, Self.minTtlMs), Self.maxTtlMs)
        return LiveRadioPresenceBeacon(
            version: Self.currentVersion,
            threadId: cleanThread,
            userId: cleanUser,
            displayName: cleanName,
            isListening: isListening,
            inThreadRadio: inThreadRadio,
            queueItemId: (cleanQueueId?.isEmpty == false) ? cleanQueueId : nil,
            provider: provider,
            providerTrackId: (cleanTrackId?.isEmpty == false) ? cleanTrackId : nil,
            isrc: CrossProviderTrackMatcher.normalizeIsrc(isrc),
            trackTitle: (cleanTitle?.isEmpty == false) ? cleanTitle : nil,
            artistName: (cleanArtist?.isEmpty == false) ? cleanArtist : nil,
            emittedAtMs: emittedAtMs,
            ttlMs: clampedTtl
        )
    }

    public var canonicalJSONString: String {
        let clampedTtl = min(max(ttlMs, Self.minTtlMs), Self.maxTtlMs)
        return CollabJsonValue.object([
            "version": .int(Int64(version)),
            "thread_id": .string(threadId),
            "user_id": .string(userId),
            "display_name": .string(displayName),
            "is_listening": .bool(isListening),
            "in_thread_radio": .bool(inThreadRadio),
            "queue_item_id": queueItemId.map(CollabJsonValue.string) ?? .null,
            "provider": provider.map { .string($0.rawValue) } ?? .null,
            "provider_track_id": providerTrackId.map(CollabJsonValue.string) ?? .null,
            "isrc": isrc.map(CollabJsonValue.string) ?? .null,
            "track_title": trackTitle.map(CollabJsonValue.string) ?? .null,
            "artist_name": artistName.map(CollabJsonValue.string) ?? .null,
            "emitted_at_ms": .int(emittedAtMs),
            "ttl_ms": .int(clampedTtl)
        ]).canonicalJSONString
    }

    public static func decodeWire(_ json: String) -> LiveRadioPresenceBeacon? {
        guard let decoded = try? JSONDecoder().decode(CollabJsonValue.self, from: Data(json.utf8)),
            let obj = decoded.objectValue,
            obj["version"]?.intValue == Int64(currentVersion),
            let threadId = obj["thread_id"]?.stringValue,
            let userId = obj["user_id"]?.stringValue,
            let displayName = obj["display_name"]?.stringValue,
            let isListening = obj["is_listening"]?.boolValue,
            let inThreadRadio = obj["in_thread_radio"]?.boolValue,
            let emittedAtMs = obj["emitted_at_ms"]?.intValue
        else {
            return nil
        }
        let ttlMs = obj["ttl_ms"]?.intValue ?? defaultTtlMs
        let provider: MediaLinkProvider?
        if let rawProvider = obj["provider"]?.stringValue {
            guard let parsedProvider = MediaLinkProvider.fromWire(rawProvider) else {
                return nil
            }
            provider = parsedProvider
        } else {
            provider = nil
        }
        return LiveRadioPresenceBeacon(
            version: currentVersion,
            threadId: threadId,
            userId: userId,
            displayName: displayName,
            isListening: isListening,
            inThreadRadio: inThreadRadio,
            queueItemId: obj["queue_item_id"]?.stringValue,
            provider: provider,
            providerTrackId: obj["provider_track_id"]?.stringValue,
            isrc: obj["isrc"]?.stringValue,
            trackTitle: obj["track_title"]?.stringValue,
            artistName: obj["artist_name"]?.stringValue,
            emittedAtMs: emittedAtMs,
            ttlMs: ttlMs
        ).clamped()
    }
}

/// Active, trust-verified peer currently listening in a thread's Live Radio Playlist (`Layer 5`).
public struct ActiveRadioListener: Equatable, Hashable, Sendable {
    public let userId: String
    public let displayName: String
    public let resolvedQueueItemId: String?
    public let trackTitle: String?
    public let artistName: String?
    public let emittedAtMs: Int64
    public let expiresAtMs: Int64

    public init(
        userId: String,
        displayName: String,
        resolvedQueueItemId: String?,
        trackTitle: String?,
        artistName: String?,
        emittedAtMs: Int64,
        expiresAtMs: Int64
    ) {
        self.userId = userId
        self.displayName = displayName
        self.resolvedQueueItemId = resolvedQueueItemId
        self.trackTitle = trackTitle
        self.artistName = artistName
        self.emittedAtMs = emittedAtMs
        self.expiresAtMs = expiresAtMs
    }
}

/// Reduced UI state for the ambient Live Radio pill and song-bubble avatars (`Layer 5`).
public struct LiveRadioPresenceState: Equatable, Hashable, Sendable {
    public let activeListeners: [ActiveRadioListener]
    public let activeCount: Int
    public let leadListenerName: String?
    public let leadTrackTitle: String?
    public let calmPillText: String?
    public let avatarsByItemId: [String: [ActiveRadioListener]]

    public init(
        activeListeners: [ActiveRadioListener],
        activeCount: Int,
        leadListenerName: String?,
        leadTrackTitle: String?,
        calmPillText: String?,
        avatarsByItemId: [String: [ActiveRadioListener]]
    ) {
        self.activeListeners = activeListeners
        self.activeCount = activeCount
        self.leadListenerName = leadListenerName
        self.leadTrackTitle = leadTrackTitle
        self.calmPillText = calmPillText
        self.avatarsByItemId = avatarsByItemId
    }
}

/// 1-tap `"Tune in here"` target starting cleanly at `positionMs == 0` (zero clock sync!).
public struct TuneInTarget: Equatable, Hashable, Sendable {
    public let listenerUserId: String
    public let targetItemId: String
    public let cursor: PlaybackCursor

    public init(listenerUserId: String, targetItemId: String, cursor: PlaybackCursor) {
        self.listenerUserId = listenerUserId
        self.targetItemId = targetItemId
        self.cursor = cursor
    }
}

/// Pure Layer 5 Live Radio presence reducer & `"Tune in here"` target resolver.
public enum LiveRadioPresenceEngine: Sendable {
    public static func reducePresence(
        threadId: String,
        selfUserId: String,
        nowMs: Int64,
        beacons: [LiveRadioPresenceBeacon],
        trustByUserId: [String: MediaPeerTrust],
        threadMusicQueue: [MediaQueueItem]
    ) -> LiveRadioPresenceState {
        var latestByUser: [String: LiveRadioPresenceBeacon] = [:]
        for raw in beacons {
            guard let beacon = raw.clamped() else { continue }
            if beacon.threadId != threadId || beacon.userId == selfUserId { continue }
            if beacon.emittedAtMs > nowMs + LiveRadioPresenceBeacon.maxFutureSkewMs { continue }
            guard let trust = trustByUserId[beacon.userId], trust.isAllowedInLiveRadio else { continue }
            if let prev = latestByUser[beacon.userId] {
                if beacon.emittedAtMs >= prev.emittedAtMs {
                    latestByUser[beacon.userId] = beacon
                }
            } else {
                latestByUser[beacon.userId] = beacon
            }
        }

        let queueById = Dictionary(uniqueKeysWithValues: threadMusicQueue.map { ($0.itemId, $0) })
        var active: [ActiveRadioListener] = []
        for beacon in latestByUser.values {
            let expiresAt = beacon.emittedAtMs + beacon.ttlMs
            if !beacon.isListening || !beacon.inThreadRadio || nowMs >= expiresAt { continue }
            let matchedItem = resolveMatchingQueueItem(
                beacon: beacon,
                threadMusicQueue: threadMusicQueue,
                queueById: queueById
            )
            active.append(
                ActiveRadioListener(
                    userId: beacon.userId,
                    displayName: beacon.displayName,
                    resolvedQueueItemId: matchedItem?.itemId,
                    trackTitle: beacon.trackTitle ?? matchedItem?.e2eeMetadata?.title,
                    artistName: beacon.artistName ?? matchedItem?.e2eeMetadata?.artist,
                    emittedAtMs: beacon.emittedAtMs,
                    expiresAtMs: expiresAt
                )
            )
        }

        active.sort { lhs, rhs in
            if lhs.emittedAtMs != rhs.emittedAtMs {
                return lhs.emittedAtMs > rhs.emittedAtMs
            }
            return ThreadMediaQueueEngine.compareUnicodeScalars(lhs.userId, rhs.userId) < 0
        }

        var avatars: [String: [ActiveRadioListener]] = [:]
        for listener in active {
            guard let itemId = listener.resolvedQueueItemId else { continue }
            avatars[itemId, default: []].append(listener)
        }

        let lead = active.first
        let count = active.count
        let pillText: String?
        if let lead, count > 0 {
            if let title = lead.trackTitle {
                pillText = "\(count) listening · \(lead.displayName) is on \(title)"
            } else {
                pillText = "\(count) listening · \(lead.displayName)"
            }
        } else {
            pillText = nil
        }

        return LiveRadioPresenceState(
            activeListeners: active,
            activeCount: count,
            leadListenerName: lead?.displayName,
            leadTrackTitle: lead?.trackTitle,
            calmPillText: pillText,
            avatarsByItemId: avatars
        )
    }

    public static func resolveTuneInTarget(
        presence: LiveRadioPresenceState,
        threadMusicQueue: [MediaQueueItem],
        nowMs: Int64,
        preferredUserId: String? = nil
    ) -> TuneInTarget? {
        let validItemIds = Set(threadMusicQueue.map(\.itemId))
        let candidate: ActiveRadioListener?
        if let preferredUserId {
            candidate = presence.activeListeners.first { listener in
                guard let itemId = listener.resolvedQueueItemId else { return false }
                return listener.userId == preferredUserId && validItemIds.contains(itemId)
            }
        } else {
            candidate = presence.activeListeners.first { listener in
                guard let itemId = listener.resolvedQueueItemId else { return false }
                return validItemIds.contains(itemId)
            }
        }
        guard let candidate, let itemId = candidate.resolvedQueueItemId else {
            return nil
        }
        return TuneInTarget(
            listenerUserId: candidate.userId,
            targetItemId: itemId,
            cursor: PlaybackCursor(itemId: itemId, positionMs: 0, updatedAtMs: nowMs)
        )
    }

    private static func resolveMatchingQueueItem(
        beacon: LiveRadioPresenceBeacon,
        threadMusicQueue: [MediaQueueItem],
        queueById: [String: MediaQueueItem]
    ) -> MediaQueueItem? {
        if let explicitId = beacon.queueItemId, let direct = queueById[explicitId] {
            return direct
        }
        if let normIsrc = beacon.isrc,
            let matched = threadMusicQueue.last(where: {
                CrossProviderTrackMatcher.normalizeIsrc($0.e2eeMetadata?.isrc) == normIsrc
            })
        {
            return matched
        }
        if let provider = beacon.provider, let trackId = beacon.providerTrackId {
            return threadMusicQueue.last {
                $0.link.provider == provider && $0.link.providerTrackId == trackId
            }
        }
        return nil
    }
}
