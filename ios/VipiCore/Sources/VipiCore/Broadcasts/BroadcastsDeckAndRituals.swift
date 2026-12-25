import Foundation

/// Decrypted Floor `+1` broadcast record authenticated via Signal `SenderKeyStore`.
public struct DecryptedBroadcastRecord: Equatable, Hashable, Sendable {
    public let authenticatedSenderId: String
    public let senderDisplayName: String
    public let senderAvatarRef: String?
    public let senderMirrorPoseId: String?
    public let envelope: BroadcastInnerEnvelope
    public let receivedAtMs: Int64
    public let isSeen: Bool

    public init(
        authenticatedSenderId: String,
        senderDisplayName: String,
        senderAvatarRef: String? = nil,
        senderMirrorPoseId: String? = nil,
        envelope: BroadcastInnerEnvelope,
        receivedAtMs: Int64,
        isSeen: Bool = false
    ) {
        self.authenticatedSenderId = authenticatedSenderId
        self.senderDisplayName = senderDisplayName
        self.senderAvatarRef = senderAvatarRef
        self.senderMirrorPoseId = senderMirrorPoseId
        self.envelope = envelope
        self.receivedAtMs = receivedAtMs
        self.isSeen = isSeen
    }
}

/// Cross-timezone greeting evaluation produced from `PeerTimezoneStore` (`>= 2h` delta, `<= 6h` age).
public struct CrossTimezoneRitualBridge: Equatable, Hashable, Sendable {
    public let isBridgedAbroad: Bool
    public let isTimezoneShared: Bool
    public let peerZoneId: String?
    public let offsetDeltaSeconds: Int
    public let peerHour24: Int?
    public let peerMinute: Int?
    public let recommendedReciprocationKind: GreetingRitualKind

    public init(
        isBridgedAbroad: Bool,
        isTimezoneShared: Bool,
        peerZoneId: String?,
        offsetDeltaSeconds: Int,
        peerHour24: Int?,
        peerMinute: Int?,
        recommendedReciprocationKind: GreetingRitualKind
    ) {
        self.isBridgedAbroad = isBridgedAbroad
        self.isTimezoneShared = isTimezoneShared
        self.peerZoneId = peerZoneId
        self.offsetDeltaSeconds = offsetDeltaSeconds
        self.peerHour24 = peerHour24
        self.peerMinute = peerMinute
        self.recommendedReciprocationKind = recommendedReciprocationKind
    }
}

/// Single friend greeting folded inside a calm `RitualClusterDeckCard`.
public struct RitualClusterEntry: Equatable, Hashable, Sendable {
    public let broadcastId: String
    public let senderId: String
    public let senderDisplayName: String
    public let senderAvatarRef: String?
    public let ritualKind: GreetingRitualKind
    public let sceneId: String
    public let mirrorPoseId: String?
    public let note: String?
    public let sentAtMs: Int64
    public let expiresAtMs: Int64
    public let isSeen: Bool
    public let crossTimezoneBridge: CrossTimezoneRitualBridge

    public init(
        broadcastId: String,
        senderId: String,
        senderDisplayName: String,
        senderAvatarRef: String?,
        ritualKind: GreetingRitualKind,
        sceneId: String,
        mirrorPoseId: String?,
        note: String?,
        sentAtMs: Int64,
        expiresAtMs: Int64,
        isSeen: Bool,
        crossTimezoneBridge: CrossTimezoneRitualBridge
    ) {
        self.broadcastId = broadcastId
        self.senderId = senderId
        self.senderDisplayName = senderDisplayName
        self.senderAvatarRef = senderAvatarRef
        self.ritualKind = ritualKind
        self.sceneId = sceneId
        self.mirrorPoseId = mirrorPoseId
        self.note = note
        self.sentAtMs = sentAtMs
        self.expiresAtMs = expiresAtMs
        self.isSeen = isSeen
        self.crossTimezoneBridge = crossTimezoneBridge
    }
}

/// Grouped Morning or Goodnight cluster card inside the `+1` horizontal deck.
public struct RitualClusterDeckCard: Equatable, Hashable, Sendable {
    public let window: GreetingRitualKind
    public let entries: [RitualClusterEntry]
    public let cardId: String
    public let anchorSentAtMs: Int64
    public let totalCount: Int
    public let abroadCount: Int
    public let unseenCount: Int

    public init(window: GreetingRitualKind, entries: [RitualClusterEntry]) {
        self.window = window
        self.entries = entries
        self.cardId = "00_ritual_cluster_\(window.rawValue)"
        self.anchorSentAtMs = entries.map(\.sentAtMs).min() ?? 0
        self.totalCount = entries.count
        self.abroadCount = entries.filter { $0.crossTimezoneBridge.isBridgedAbroad }.count
        self.unseenCount = entries.filter { !$0.isSeen }.count
    }
}

/// Chronological horizontal card deck item on Floor `+1 Broadcasts`.
public enum BroadcastDeckCard: Equatable, Hashable, Sendable {
    case momentCard(DecryptedBroadcastRecord, CircleMomentPayload)
    case voicePostcardCard(DecryptedBroadcastRecord, VoicePostcardPayload)
    case statusNoteCard(DecryptedBroadcastRecord, StatusNotePayload)
    case ritualClusterCard(RitualClusterDeckCard)
    case sundayDigestCard(DecryptedBroadcastRecord, SundayDigestPayload)

    public var cardId: String {
        switch self {
        case .momentCard(let r, _),
            .voicePostcardCard(let r, _),
            .statusNoteCard(let r, _),
            .sundayDigestCard(let r, _):
            return r.envelope.broadcastId
        case .ritualClusterCard(let c):
            return c.cardId
        }
    }

    public var anchorSentAtMs: Int64 {
        switch self {
        case .momentCard(let r, _),
            .voicePostcardCard(let r, _),
            .statusNoteCard(let r, _),
            .sundayDigestCard(let r, _):
            return r.envelope.sentAtMs
        case .ritualClusterCard(let c):
            return c.anchorSentAtMs
        }
    }
}

/// Freshness band for Floor `+0.5 Horizon` thought-bubble cluster preview.
public enum BroadcastFreshnessBand: String, Equatable, Hashable, Sendable {
    case empty = "empty"
    case fresh = "fresh"
    case warm = "warm"
    case quiet = "quiet"
}

/// Sender orb summary (`max 3`) inside Floor `+0.5 Horizon` thought-bubble cluster.
public struct HorizonSenderOrb: Equatable, Hashable, Sendable {
    public let senderId: String
    public let displayName: String
    public let avatarRef: String?
    public let mirrorPoseId: String?
    public let latestBroadcastType: String
    public let latestSentAtMs: Int64
    public let hasUnseen: Bool

    public init(
        senderId: String,
        displayName: String,
        avatarRef: String?,
        mirrorPoseId: String?,
        latestBroadcastType: String,
        latestSentAtMs: Int64,
        hasUnseen: Bool
    ) {
        self.senderId = senderId
        self.displayName = displayName
        self.avatarRef = avatarRef
        self.mirrorPoseId = mirrorPoseId
        self.latestBroadcastType = latestBroadcastType
        self.latestSentAtMs = latestSentAtMs
        self.hasUnseen = hasUnseen
    }
}

/// Visual-first preview summary for Floor `+0.5 Horizon` thought-bubble cluster.
public struct HorizonBroadcastPreview: Equatable, Hashable, Sendable {
    public let count: Int
    public let rawItemCount: Int
    public let unseenCount: Int
    public let freshnessBand: BroadcastFreshnessBand
    public let topSenderOrbs: [HorizonSenderOrb]

    public init(
        count: Int,
        rawItemCount: Int,
        unseenCount: Int,
        freshnessBand: BroadcastFreshnessBand,
        topSenderOrbs: [HorizonSenderOrb]
    ) {
        self.count = count
        self.rawItemCount = rawItemCount
        self.unseenCount = unseenCount
        self.freshnessBand = freshnessBand
        self.topSenderOrbs = topSenderOrbs
    }
}

/// Complete Floor `+1` chronological horizontal deck + `+0.5` Horizon cluster summary.
public struct BroadcastDeckResult: Equatable, Hashable, Sendable {
    public let activeRitualWindow: ActiveRitualWindow
    public let cards: [BroadcastDeckCard]
    public let horizonPreview: HorizonBroadcastPreview

    public init(
        activeRitualWindow: ActiveRitualWindow,
        cards: [BroadcastDeckCard],
        horizonPreview: HorizonBroadcastPreview
    ) {
        self.activeRitualWindow = activeRitualWindow
        self.cards = cards
        self.horizonPreview = horizonPreview
    }
}

/// Opt-in, non-coercive cumulative ritual keepsake counter (`ritual-keepsake`).
public struct RitualKeepsakeLedger: Equatable, Hashable, Sendable {
    public let optedIn: Bool
    public let countsByPeer: [String: [GreetingRitualKind: Int]]
    public let seenBroadcastIdsByPeer: [String: Set<String>]

    public init(
        optedIn: Bool = false,
        countsByPeer: [String: [GreetingRitualKind: Int]] = [:],
        seenBroadcastIdsByPeer: [String: Set<String>] = [:]
    ) {
        self.optedIn = optedIn
        self.countsByPeer = countsByPeer
        self.seenBroadcastIdsByPeer = seenBroadcastIdsByPeer
    }

    public func recordRitual(
        peerId: String,
        broadcastId: String,
        kind: GreetingRitualKind
    ) -> RitualKeepsakeLedger {
        let p = peerId.trimmingCharacters(in: .whitespacesAndNewlines)
        let b = broadcastId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard optedIn && !p.isEmpty && !b.isEmpty else { return self }
        var seen = seenBroadcastIdsByPeer[peerId] ?? []
        if seen.contains(broadcastId) { return self }
        seen.insert(broadcastId)
        var peerCounts = countsByPeer[peerId] ?? [:]
        peerCounts[kind] = (peerCounts[kind] ?? 0) + 1
        var nextCounts = countsByPeer
        nextCounts[peerId] = peerCounts
        var nextSeen = seenBroadcastIdsByPeer
        nextSeen[peerId] = seen
        return RitualKeepsakeLedger(
            optedIn: optedIn,
            countsByPeer: nextCounts,
            seenBroadcastIdsByPeer: nextSeen
        )
    }

    public func cumulativeCount(peerId: String, kind: GreetingRitualKind? = nil) -> Int {
        guard optedIn, let peerMap = countsByPeer[peerId] else { return 0 }
        if let kind { return peerMap[kind] ?? 0 }
        return peerMap.values.reduce(0, +)
    }

    public func unlockedMilestones(peerId: String) -> [Int] {
        let total = cumulativeCount(peerId: peerId)
        return BroadcastsPolicy.ritualMilestones.filter { total >= $0 }
    }

    public func wipePeer(_ peerId: String) -> RitualKeepsakeLedger {
        var nextCounts = countsByPeer
        nextCounts.removeValue(forKey: peerId)
        var nextSeen = seenBroadcastIdsByPeer
        nextSeen.removeValue(forKey: peerId)
        return RitualKeepsakeLedger(
            optedIn: optedIn,
            countsByPeer: nextCounts,
            seenBroadcastIdsByPeer: nextSeen
        )
    }

    public func wipeAll() -> RitualKeepsakeLedger {
        RitualKeepsakeLedger(optedIn: false)
    }
}

/// Pure engine building Floor `+1` chronological horizontal broadcast card decks, Morning/Goodnight
/// time-window dissolution & `PeerTimezoneStore` cross-TZ bridges, `<= 8,192 B` private 1:1 DM
/// reply stubs, and zero-vault-key widget snapshots.
public enum BroadcastsDeckEngine: Sendable {
    public static func activeRitualWindowForMinuteOfDay(_ minuteOfDay: Int) -> ActiveRitualWindow {
        let mod = ((minuteOfDay % 1_440) + 1_440) % 1_440
        if mod >= BroadcastsPolicy.morningStartMin && mod < BroadcastsPolicy.morningEndMin {
            return .morning
        }
        if mod >= BroadcastsPolicy.goodnightStartMin || mod < BroadcastsPolicy.goodnightEndMin {
            return .goodnight
        }
        return .dissolved
    }

    public static func activeRitualWindow(
        nowMs: Int64,
        localZoneId: String
    ) -> ActiveRitualWindow {
        let tz =
            PeerTimezoneHint.normalizeTimezoneID(localZoneId).flatMap(TimeZone.init(identifier:))
            ?? TimeZone(secondsFromGMT: 0)!
        let date = Date(timeIntervalSince1970: Double(nowMs) / 1_000.0)
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = tz
        let comps = cal.dateComponents([.hour, .minute], from: date)
        let mins = (comps.hour ?? 0) * 60 + (comps.minute ?? 0)
        return activeRitualWindowForMinuteOfDay(mins)
    }

    public static func evaluateCrossTimezoneBridge(
        ritualKind: GreetingRitualKind,
        sentAtMs: Int64,
        nowMs: Int64,
        localZoneId: String,
        peerHint: PeerTimezoneHint?
    ) -> CrossTimezoneRitualBridge {
        guard let cleanPeerTz = PeerTimezoneHint.normalizeTimezoneID(peerHint?.tz),
            let peerTz = TimeZone(identifier: cleanPeerTz)
        else {
            return CrossTimezoneRitualBridge(
                isBridgedAbroad: false,
                isTimezoneShared: false,
                peerZoneId: nil,
                offsetDeltaSeconds: 0,
                peerHour24: nil,
                peerMinute: nil,
                recommendedReciprocationKind: ritualKind
            )
        }
        let localTz =
            PeerTimezoneHint.normalizeTimezoneID(localZoneId).flatMap(TimeZone.init(identifier:))
            ?? TimeZone(secondsFromGMT: 0)!
        let nowDate = Date(timeIntervalSince1970: Double(nowMs) / 1_000.0)
        let peerOffset = peerTz.secondsFromGMT(for: nowDate)
        let localOffset = localTz.secondsFromGMT(for: nowDate)
        let delta = abs(peerOffset - localOffset)
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = peerTz
        let comps = cal.dateComponents([.hour, .minute], from: nowDate)
        let hour = comps.hour ?? 0
        let minute = comps.minute ?? 0
        let ageMs = nowMs - sentAtMs
        let isFreshCrossTz =
            delta >= BroadcastsPolicy.crossTzMinDeltaSeconds
            && ageMs >= 0
            && ageMs <= BroadcastsPolicy.crossTzMaxAgeMs
        let recommended: GreetingRitualKind
        if delta >= BroadcastsPolicy.crossTzMinDeltaSeconds {
            recommended = (5...17).contains(hour) ? .morning : .goodnight
        } else {
            recommended = ritualKind
        }
        return CrossTimezoneRitualBridge(
            isBridgedAbroad: isFreshCrossTz,
            isTimezoneShared: true,
            peerZoneId: cleanPeerTz,
            offsetDeltaSeconds: delta,
            peerHour24: hour,
            peerMinute: minute,
            recommendedReciprocationKind: recommended
        )
    }

    public static func buildBroadcastDeck(
        records: [DecryptedBroadcastRecord],
        nowMs: Int64,
        localZoneId: String,
        blockedPeerIds: Set<String> = [],
        untrustedPeerIds: Set<String> = [],
        peerTimezoneHints: [String: PeerTimezoneHint] = [:],
        selfUserId: String? = nil
    ) -> BroadcastDeckResult {
        let window = activeRitualWindow(nowMs: nowMs, localZoneId: localZoneId)
        var seenIds: Set<String> = []
        var nonRitualCards: [BroadcastDeckCard] = []
        var visibleRecords: [DecryptedBroadcastRecord] = []
        var ritualBySender: [String: (DecryptedBroadcastRecord, RitualClusterEntry)] = [:]

        for rec in records {
            if nowMs >= rec.envelope.expiresAtMs { continue }
            if blockedPeerIds.contains(rec.authenticatedSenderId) { continue }
            if untrustedPeerIds.contains(rec.authenticatedSenderId) { continue }
            if BroadcastsInnerCodec.validateEnvelope(rec.envelope).errorOrNil != nil { continue }
            if !seenIds.insert(rec.envelope.broadcastId).inserted { continue }

            switch rec.envelope.content {
            case .circleMoment(let c):
                nonRitualCards.append(.momentCard(rec, c))
                visibleRecords.append(rec)
            case .voicePostcard(let c):
                nonRitualCards.append(.voicePostcardCard(rec, c))
                visibleRecords.append(rec)
            case .statusNote(let c):
                nonRitualCards.append(.statusNoteCard(rec, c))
                visibleRecords.append(rec)
            case .sundayDigest(let c):
                nonRitualCards.append(.sundayDigestCard(rec, c))
                visibleRecords.append(rec)
            case .greetingRitual(let c):
                collectRitualEntry(
                    rec: rec,
                    ritual: c,
                    window: window,
                    nowMs: nowMs,
                    localZoneId: localZoneId,
                    peerHint: peerTimezoneHints[rec.authenticatedSenderId],
                    into: &ritualBySender
                )
            }
        }

        var allCards = nonRitualCards
        if let activeKind = window.matchingKind, !ritualBySender.isEmpty {
            let sortedEntries = ritualBySender.values.map(\.1).sorted { a, b in
                a.sentAtMs != b.sentAtMs ? a.sentAtMs < b.sentAtMs : a.broadcastId < b.broadcastId
            }
            allCards.append(
                .ritualClusterCard(RitualClusterDeckCard(window: activeKind, entries: sortedEntries))
            )
            for pair in ritualBySender.values {
                visibleRecords.append(pair.0)
            }
        }
        allCards.sort { a, b in
            a.anchorSentAtMs != b.anchorSentAtMs
                ? a.anchorSentAtMs < b.anchorSentAtMs
                : a.cardId < b.cardId
        }
        let preview = buildHorizonPreview(
            cards: allCards,
            visibleRecords: visibleRecords,
            nowMs: nowMs,
            selfUserId: selfUserId
        )
        return BroadcastDeckResult(
            activeRitualWindow: window,
            cards: allCards,
            horizonPreview: preview
        )
    }

    private static func collectRitualEntry(
        rec: DecryptedBroadcastRecord,
        ritual: GreetingRitualPayload,
        window: ActiveRitualWindow,
        nowMs: Int64,
        localZoneId: String,
        peerHint: PeerTimezoneHint?,
        into ritualBySender: inout [String: (DecryptedBroadcastRecord, RitualClusterEntry)]
    ) {
        guard let activeKind = window.matchingKind else { return }
        let bridge = evaluateCrossTimezoneBridge(
            ritualKind: ritual.ritualKind,
            sentAtMs: rec.envelope.sentAtMs,
            nowMs: nowMs,
            localZoneId: localZoneId,
            peerHint: peerHint
        )
        guard ritual.ritualKind == activeKind || bridge.isBridgedAbroad else { return }
        let cleanName = BroadcastGraphemes.truncate(
            BroadcastGraphemes.sanitizeSingleLine(rec.senderDisplayName),
            maxGraphemes: 32
        )
        let entry = RitualClusterEntry(
            broadcastId: rec.envelope.broadcastId,
            senderId: rec.authenticatedSenderId,
            senderDisplayName: cleanName,
            senderAvatarRef: rec.senderAvatarRef,
            ritualKind: ritual.ritualKind,
            sceneId: ritual.sceneId,
            mirrorPoseId: ritual.mirrorPoseId ?? rec.senderMirrorPoseId,
            note: ritual.note,
            sentAtMs: rec.envelope.sentAtMs,
            expiresAtMs: rec.envelope.expiresAtMs,
            isSeen: rec.isSeen,
            crossTimezoneBridge: bridge
        )
        if let existing = ritualBySender[rec.authenticatedSenderId] {
            let newer =
                rec.envelope.sentAtMs > existing.1.sentAtMs
                || (rec.envelope.sentAtMs == existing.1.sentAtMs
                    && rec.envelope.broadcastId < existing.1.broadcastId)
            if newer {
                ritualBySender[rec.authenticatedSenderId] = (rec, entry)
            }
        } else {
            ritualBySender[rec.authenticatedSenderId] = (rec, entry)
        }
    }

    private static func buildHorizonPreview(
        cards: [BroadcastDeckCard],
        visibleRecords: [DecryptedBroadcastRecord],
        nowMs: Int64,
        selfUserId: String?
    ) -> HorizonBroadcastPreview {
        guard !cards.isEmpty, let latestSentAt = visibleRecords.map(\.envelope.sentAtMs).max()
        else {
            return HorizonBroadcastPreview(
                count: 0,
                rawItemCount: 0,
                unseenCount: 0,
                freshnessBand: .empty,
                topSenderOrbs: []
            )
        }
        let newestAge = max(Int64(0), nowMs - latestSentAt)
        let freshness: BroadcastFreshnessBand
        if newestAge < BroadcastsPolicy.horizonFreshMaxAgeMs {
            freshness = .fresh
        } else if newestAge < BroadcastsPolicy.horizonWarmMaxAgeMs {
            freshness = .warm
        } else {
            freshness = .quiet
        }
        let sortedNewest = visibleRecords.sorted { a, b in
            if a.envelope.sentAtMs != b.envelope.sentAtMs {
                return a.envelope.sentAtMs > b.envelope.sentAtMs
            }
            if a.authenticatedSenderId != b.authenticatedSenderId {
                return a.authenticatedSenderId < b.authenticatedSenderId
            }
            return a.envelope.broadcastId < b.envelope.broadcastId
        }
        var orderedSenders: [String] = []
        var orbsBySender: [String: HorizonSenderOrb] = [:]
        for rec in sortedNewest {
            if let selfUserId, rec.authenticatedSenderId == selfUserId { continue }
            if case .sundayDigest = rec.envelope.content { continue }
            var pose = rec.senderMirrorPoseId
            if case .greetingRitual(let g) = rec.envelope.content, let gp = g.mirrorPoseId {
                pose = gp
            }
            if let prev = orbsBySender[rec.authenticatedSenderId] {
                if !rec.isSeen && !prev.hasUnseen {
                    orbsBySender[rec.authenticatedSenderId] = HorizonSenderOrb(
                        senderId: prev.senderId,
                        displayName: prev.displayName,
                        avatarRef: prev.avatarRef,
                        mirrorPoseId: prev.mirrorPoseId,
                        latestBroadcastType: prev.latestBroadcastType,
                        latestSentAtMs: prev.latestSentAtMs,
                        hasUnseen: true
                    )
                }
            } else {
                orderedSenders.append(rec.authenticatedSenderId)
                orbsBySender[rec.authenticatedSenderId] = HorizonSenderOrb(
                    senderId: rec.authenticatedSenderId,
                    displayName: BroadcastGraphemes.truncate(
                        BroadcastGraphemes.sanitizeSingleLine(rec.senderDisplayName),
                        maxGraphemes: 32
                    ),
                    avatarRef: rec.senderAvatarRef,
                    mirrorPoseId: pose,
                    latestBroadcastType: rec.envelope.content.wireType,
                    latestSentAtMs: rec.envelope.sentAtMs,
                    hasUnseen: !rec.isSeen
                )
            }
        }
        let topOrbs = orderedSenders.prefix(BroadcastsPolicy.horizonTopOrbLimit)
            .compactMap { orbsBySender[$0] }
        return HorizonBroadcastPreview(
            count: cards.count,
            rawItemCount: visibleRecords.count,
            unseenCount: visibleRecords.filter { !$0.isSeen }.count,
            freshnessBand: freshness,
            topSenderOrbs: topOrbs
        )
    }

    public static func buildPrivateDmReplyStub(
        record: DecryptedBroadcastRecord,
        selfUserId: String,
        replyText: String,
        nowMs: Int64,
        thumbnailPreviewData: Data? = nil
    ) -> BroadcastCodecResult<BroadcastDmReplyStub> {
        let sender = record.authenticatedSenderId.trimmingCharacters(in: .whitespacesAndNewlines)
        let me = selfUserId.trimmingCharacters(in: .whitespacesAndNewlines)
        if sender.isEmpty || me.isEmpty { return .err("invalid_peer_id") }
        if record.authenticatedSenderId == selfUserId { return .err("self_reply_not_allowed") }
        if nowMs >= record.envelope.expiresAtMs { return .err("broadcast_expired") }
        if BroadcastsInnerCodec.validateEnvelope(record.envelope).errorOrNil != nil {
            return .err("invalid_broadcast_envelope")
        }
        let cleanReply = BroadcastGraphemes.sanitizeSingleLine(replyText)
        if cleanReply.isEmpty { return .err("empty_reply_text") }

        let snippet: String
        let blobId: String?
        switch record.envelope.content {
        case .circleMoment(let c):
            snippet = BroadcastGraphemes.truncate(
                c.caption ?? "Circle photo", maxGraphemes: 120
            )
            blobId = c.mediaBlobId
        case .voicePostcard(let c):
            snippet = BroadcastGraphemes.truncate(
                c.transcriptHint ?? "Voice postcard (\(c.durationMs / 1_000)s)",
                maxGraphemes: 120
            )
            blobId = c.mediaBlobId
        case .statusNote(let c):
            snippet = BroadcastGraphemes.truncate(c.text, maxGraphemes: 120)
            blobId = nil
        case .greetingRitual(let c):
            snippet = BroadcastGraphemes.truncate(
                c.note ?? "Greeting (\(c.ritualKind.rawValue))", maxGraphemes: 120
            )
            blobId = nil
        case .sundayDigest:
            return .err("digest_not_replyable")
        }
        let stub = BroadcastDmReplyStub(
            version: BroadcastsPolicy.schemaVersion,
            broadcastId: record.envelope.broadcastId,
            recipientPeerId: record.authenticatedSenderId,
            broadcastType: record.envelope.content.wireType,
            previewSnippet: snippet,
            mediaBlobId: blobId,
            thumbnailBase64: thumbnailPreviewData.map(BroadcastsPolicy.encodeBase64),
            broadcastSentAtMs: record.envelope.sentAtMs,
            broadcastExpiresAtMs: record.envelope.expiresAtMs,
            replyText: cleanReply,
            createdAtMs: nowMs
        )
        if stub.utf8ByteLength > BroadcastsPolicy.maxDmReplyStubBytes {
            return .err("dm_reply_stub_too_large")
        }
        return .ok(stub)
    }

    public static func decodePrivateDmReplyStub(
        _ rawJson: String
    ) -> BroadcastCodecResult<BroadcastDmReplyStub> {
        if rawJson.utf8.count > BroadcastsPolicy.maxDmReplyStubBytes {
            return .err("dm_reply_stub_too_large")
        }
        guard case .objVal(let entries) = BroadcastJson.parse(rawJson) else {
            return .err("malformed_json")
        }
        if entries["version"]?.strictInt() != BroadcastsPolicy.schemaVersion {
            return .err("unsupported_stub_version")
        }
        if entries["target_thread_kind"]?.strictString() != "direct_1to1"
            || entries["allows_public_comments"]?.strictBool() != false
        {
            return .err("public_broadcast_comments_forbidden")
        }
        guard let bid = BroadcastsPolicy.canonicalUuid(entries["broadcast_id"]?.strictString())
        else {
            return .err("invalid_broadcast_id")
        }
        guard let peerId = entries["recipient_peer_id"]?.strictString(),
            !peerId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        else {
            return .err("invalid_peer_id")
        }
        let allowedTypes: Set<String> = [
            "circle_moment", "voice_postcard", "status_note", "greeting_ritual"
        ]
        guard let bType = entries["broadcast_type"]?.strictString(),
            allowedTypes.contains(bType)
        else {
            return .err("invalid_broadcast_type")
        }
        return finishDecodeDmReplyStub(
            entries: entries, bid: bid, peerId: peerId, bType: bType
        )
    }

    private static func finishDecodeDmReplyStub(
        entries: [String: BroadcastJson],
        bid: String,
        peerId: String,
        bType: String
    ) -> BroadcastCodecResult<BroadcastDmReplyStub> {
        guard let snippet = entries["preview_snippet"]?.strictString() else {
            return .err("invalid_preview_snippet")
        }
        var mediaId: String?
        if let m = entries["media_blob_id"], m != .null {
            guard let parsed = BroadcastsPolicy.canonicalUuid(m.strictString()) else {
                return .err("invalid_media_blob_id")
            }
            mediaId = parsed
        }
        var thumbB64: String?
        if let t = entries["thumbnail_base64"], t != .null {
            guard let s = t.strictString(), BroadcastsPolicy.decodeStrictBase64(s) != nil else {
                return .err("invalid_thumbnail")
            }
            thumbB64 = s
        }
        guard let sentAt = entries["broadcast_sent_at_ms"]?.strictInt64(), sentAt > 0 else {
            return .err("invalid_sent_at")
        }
        guard let expAt = entries["broadcast_expires_at_ms"]?.strictInt64(), expAt > sentAt else {
            return .err("invalid_inner_expiry")
        }
        guard let rawReply = entries["reply_text"]?.strictString() else {
            return .err("empty_reply_text")
        }
        let cleanReply = BroadcastGraphemes.sanitizeSingleLine(rawReply)
        if cleanReply.isEmpty { return .err("empty_reply_text") }
        guard let createdAt = entries["created_at_ms"]?.strictInt64(), createdAt > 0 else {
            return .err("invalid_created_at")
        }
        return .ok(
            BroadcastDmReplyStub(
                version: BroadcastsPolicy.schemaVersion,
                broadcastId: bid,
                recipientPeerId: peerId,
                broadcastType: bType,
                previewSnippet: BroadcastGraphemes.truncate(snippet, maxGraphemes: 120),
                mediaBlobId: mediaId,
                thumbnailBase64: thumbB64,
                broadcastSentAtMs: sentAt,
                broadcastExpiresAtMs: expAt,
                replyText: cleanReply,
                createdAtMs: createdAt
            )
        )
    }

    public static func buildWidgetBroadcastSnapshot(
        records: [DecryptedBroadcastRecord],
        nowMs: Int64,
        blockedPeerIds: Set<String> = [],
        untrustedPeerIds: Set<String> = [],
        maxItems: Int = BroadcastsPolicy.defaultWidgetItems
    ) -> WidgetBroadcastSnapshot {
        let clampedMax = min(BroadcastsPolicy.maxWidgetItems, max(1, maxItems))
        var seenIds: Set<String> = []
        var candidates: [WidgetBroadcastItem] = []
        for rec in records {
            if nowMs >= rec.envelope.expiresAtMs { continue }
            if blockedPeerIds.contains(rec.authenticatedSenderId) { continue }
            if untrustedPeerIds.contains(rec.authenticatedSenderId) { continue }
            if BroadcastsInnerCodec.validateEnvelope(rec.envelope).errorOrNil != nil { continue }
            if !seenIds.insert(rec.envelope.broadcastId).inserted { continue }
            if let item = toWidgetItem(rec) {
                candidates.append(item)
            }
        }
        let selected = Array(
            candidates.sorted { a, b in
                a.sentAtMs != b.sentAtMs ? a.sentAtMs > b.sentAtMs : a.broadcastId < b.broadcastId
            }.prefix(clampedMax)
        )
        return WidgetBroadcastSnapshot(
            version: BroadcastsPolicy.schemaVersion,
            generatedAtMs: nowMs,
            nextExpiryAtMs: selected.map(\.expiresAtMs).min(),
            items: selected
        )
    }

    private static func toWidgetItem(_ rec: DecryptedBroadcastRecord) -> WidgetBroadcastItem? {
        let cleaned = BroadcastGraphemes.truncate(
            BroadcastGraphemes.sanitizeSingleLine(rec.senderDisplayName),
            maxGraphemes: 32
        )
        let safeName = cleaned.isEmpty ? "Friend" : cleaned
        switch rec.envelope.content {
        case .circleMoment(let c):
            return WidgetBroadcastItem(
                broadcastId: rec.envelope.broadcastId,
                senderDisplayName: safeName,
                broadcastType: "circle_moment",
                captionPreview: c.caption.map {
                    BroadcastGraphemes.truncate(
                        $0, maxGraphemes: BroadcastsPolicy.maxStatusNoteGraphemes
                    )
                },
                sanitizedThumbnailFile: BroadcastsInnerCodec.sanitizeThumbnailFilename(
                    c.thumbnailRef
                ),
                sentAtMs: rec.envelope.sentAtMs,
                expiresAtMs: rec.envelope.expiresAtMs
            )
        case .statusNote(let c):
            return WidgetBroadcastItem(
                broadcastId: rec.envelope.broadcastId,
                senderDisplayName: safeName,
                broadcastType: "status_note",
                captionPreview: BroadcastGraphemes.truncate(
                    c.text, maxGraphemes: BroadcastsPolicy.maxStatusNoteGraphemes
                ),
                sanitizedThumbnailFile: nil,
                sentAtMs: rec.envelope.sentAtMs,
                expiresAtMs: rec.envelope.expiresAtMs
            )
        case .voicePostcard, .greetingRitual, .sundayDigest:
            return nil
        }
    }

    public static func decodeWidgetBroadcastSnapshot(
        _ rawJson: String,
        nowMs: Int64
    ) -> BroadcastCodecResult<WidgetBroadcastSnapshot> {
        guard case .objVal(let entries) = BroadcastJson.parse(rawJson) else {
            return .err("malformed_json")
        }
        if let err = BroadcastsInnerCodec.checkWidgetJsonSafety(entries, isRoot: true) {
            return .err(err)
        }
        if entries["version"]?.strictInt() != BroadcastsPolicy.schemaVersion {
            return .err("unsupported_widget_version")
        }
        if entries["contains_vault_key_material"]?.strictBool() != false {
            return .err("widget_secret_material_forbidden")
        }
        guard let genAt = entries["generated_at_ms"]?.strictInt64() else {
            return .err("invalid_generated_at")
        }
        guard case .arrVal(let arr) = entries["items"] else {
            return .err("invalid_widget_items")
        }
        if arr.count > BroadcastsPolicy.maxWidgetItems {
            return .err("too_many_widget_items")
        }
        var parsed: [WidgetBroadcastItem] = []
        for rawItem in arr {
            switch decodeSingleWidgetItem(rawItem) {
            case .err(let code): return .err(code)
            case .ok(let item):
                if nowMs < item.expiresAtMs {
                    parsed.append(item)
                }
            }
        }
        return .ok(
            WidgetBroadcastSnapshot(
                version: BroadcastsPolicy.schemaVersion,
                generatedAtMs: genAt,
                nextExpiryAtMs: parsed.map(\.expiresAtMs).min(),
                items: parsed
            )
        )
    }

    private static func decodeSingleWidgetItem(
        _ rawItem: BroadcastJson
    ) -> BroadcastCodecResult<WidgetBroadcastItem> {
        guard case .objVal(let entries) = rawItem else {
            return .err("invalid_widget_item")
        }
        if let err = BroadcastsInnerCodec.checkWidgetJsonSafety(entries, isRoot: false) {
            return .err(err)
        }
        guard let bid = BroadcastsPolicy.canonicalUuid(entries["broadcast_id"]?.strictString())
        else {
            return .err("invalid_broadcast_id")
        }
        guard let rawName = entries["sender_display_name"]?.strictString() else {
            return .err("invalid_sender_display_name")
        }
        let cleanName = BroadcastGraphemes.sanitizeSingleLine(rawName)
        if cleanName.isEmpty { return .err("invalid_sender_display_name") }
        guard let bType = entries["broadcast_type"]?.strictString(),
            bType == "circle_moment" || bType == "status_note"
        else {
            return .err("invalid_broadcast_type")
        }
        var cap: String?
        if let cv = entries["caption_preview"], cv != .null {
            guard let s = cv.strictString() else { return .err("invalid_caption") }
            cap = BroadcastGraphemes.truncate(
                BroadcastGraphemes.sanitizeSingleLine(s),
                maxGraphemes: BroadcastsPolicy.maxStatusNoteGraphemes
            )
        }
        var thumb: String?
        if let tv = entries["sanitized_thumbnail_file"], tv != .null {
            guard let s = tv.strictString(),
                let safe = BroadcastsInnerCodec.sanitizeThumbnailFilename(s)
            else {
                return .err("invalid_thumbnail_ref")
            }
            thumb = safe
        }
        guard let sentAt = entries["sent_at_ms"]?.strictInt64(), sentAt > 0 else {
            return .err("invalid_sent_at")
        }
        guard let expAt = entries["expires_at_ms"]?.strictInt64(), expAt > sentAt else {
            return .err("invalid_inner_expiry")
        }
        return .ok(
            WidgetBroadcastItem(
                broadcastId: bid,
                senderDisplayName: BroadcastGraphemes.truncate(cleanName, maxGraphemes: 32),
                broadcastType: bType,
                captionPreview: cap,
                sanitizedThumbnailFile: thumb,
                sentAtMs: sentAt,
                expiresAtMs: expAt
            )
        )
    }
}
