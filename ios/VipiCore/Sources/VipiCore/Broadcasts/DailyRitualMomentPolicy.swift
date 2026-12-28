import Foundation

/// Contextual Floor `0` Daily Ritual moment kinds surfaced quietly below the Horizon strip.
public enum DailyRitualMomentKind: String, CaseIterable, Equatable, Hashable, Sendable {
    case morningSunrise = "morning_sunrise"
    case onMyWay = "on_my_way"
    case goodnightLantern = "goodnight_lantern"
}

/// Pure evaluated contextual Daily Ritual moment for Floor `0` (Chat Floor), surfaced seamlessly
/// below/on the low sight-line Horizon strip and directly above the list of chats.
public struct DailyRitualContextualMoment: Equatable, Hashable, Sendable {
    public let momentKey: String
    public let kind: DailyRitualMomentKind
    public let ritualKind: GreetingRitualKind?
    public let sceneId: String
    public let peerSenderNames: [String]
    public let abroadClockLabel: String?
    public let leadReplyToBroadcastId: String?
    public let defaultStatusNote: String?

    public init(
        momentKey: String,
        kind: DailyRitualMomentKind,
        ritualKind: GreetingRitualKind?,
        sceneId: String,
        peerSenderNames: [String],
        abroadClockLabel: String?,
        leadReplyToBroadcastId: String?,
        defaultStatusNote: String?
    ) {
        self.momentKey = momentKey
        self.kind = kind
        self.ritualKind = ritualKind
        self.sceneId = sceneId
        self.peerSenderNames = peerSenderNames
        self.abroadClockLabel = abroadClockLabel
        self.leadReplyToBroadcastId = leadReplyToBroadcastId
        self.defaultStatusNote = defaultStatusNote
    }
}

/// Pure deterministic policy governing contextual Floor `0` Daily Ritual surfacing and strict
/// Floor `+1` Broadcasts separation + contact-to-broadcast focus mapping.
public enum DailyRitualMomentPolicy: Sendable {
    public static let compactScrollHidePt: Int = 72

    /// Returns the active local civil ritual window (`.morning`, `.goodnight`, or `.dissolved`).
    public static func activeRitualWindow(
        nowMs: Int64,
        localZoneId: String
    ) -> ActiveRitualWindow {
        BroadcastsDeckEngine.activeRitualWindow(nowMs: nowMs, localZoneId: localZoneId)
    }

    public static func evaluate(
        nowMs: Int64,
        localZoneId: String,
        deck: BroadcastDeckResult,
        hasActiveTransitSignal: Bool = false,
        aloneTimeActive: Bool = false,
        riverScrollOffsetPt: Int = 0,
        dismissedMomentKeys: Set<String> = [],
        completedMomentKeys: Set<String> = []
    ) -> DailyRitualContextualMoment? {
        guard !aloneTimeActive, riverScrollOffsetPt < compactScrollHidePt else { return nil }
        guard
            let window = resolveWindow(
                nowMs: nowMs,
                localZoneId: localZoneId,
                hasActiveTransitSignal: hasActiveTransitSignal
            )
        else { return nil }

        if dismissedMomentKeys.contains(window.momentKey) || completedMomentKeys.contains(window.momentKey) {
            return nil
        }

        let summary = extractClusterSummary(from: deck)
        switch window.kind {
        case .morningSunrise:
            return DailyRitualContextualMoment(
                momentKey: window.momentKey,
                kind: .morningSunrise,
                ritualKind: .morning,
                sceneId: summary.leadSceneId ?? GreetingRitualKind.morning.defaultSceneId,
                peerSenderNames: summary.peerNames,
                abroadClockLabel: summary.abroadClock,
                leadReplyToBroadcastId: summary.leadBroadcastId,
                defaultStatusNote: nil
            )
        case .goodnightLantern:
            return DailyRitualContextualMoment(
                momentKey: window.momentKey,
                kind: .goodnightLantern,
                ritualKind: .goodnight,
                sceneId: summary.leadSceneId ?? "paper_lanterns",
                peerSenderNames: summary.peerNames,
                abroadClockLabel: summary.abroadClock,
                leadReplyToBroadcastId: summary.leadBroadcastId,
                defaultStatusNote: nil
            )
        case .onMyWay:
            return DailyRitualContextualMoment(
                momentKey: window.momentKey,
                kind: .onMyWay,
                ritualKind: nil,
                sceneId: "gentle_rain",
                peerSenderNames: [],
                abroadClockLabel: nil,
                leadReplyToBroadcastId: nil,
                defaultStatusNote: "On my way"
            )
        }
    }

    private struct ResolvedWindow {
        let kind: DailyRitualMomentKind
        let momentKey: String
    }

    private struct ClusterSummary {
        let leadSceneId: String?
        let leadBroadcastId: String?
        let peerNames: [String]
        let abroadClock: String?
    }

    private static func resolveWindow(
        nowMs: Int64,
        localZoneId: String,
        hasActiveTransitSignal: Bool
    ) -> ResolvedWindow? {
        let tz =
            PeerTimezoneHint.normalizeTimezoneID(localZoneId).flatMap(TimeZone.init(identifier:))
            ?? TimeZone(secondsFromGMT: 0)!
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = tz
        let date = Date(timeIntervalSince1970: Double(nowMs) / 1_000.0)
        let comps = cal.dateComponents([.hour, .minute], from: date)
        let minuteOfDay = (comps.hour ?? 0) * 60 + (comps.minute ?? 0)

        let kind: DailyRitualMomentKind
        let bucketDate: Date
        if minuteOfDay >= BroadcastsPolicy.morningStartMin && minuteOfDay < BroadcastsPolicy.morningEndMin {
            kind = .morningSunrise
            bucketDate = date
        } else if minuteOfDay >= BroadcastsPolicy.goodnightStartMin {
            kind = .goodnightLantern
            bucketDate = date
        } else if minuteOfDay < BroadcastsPolicy.goodnightEndMin {
            kind = .goodnightLantern
            bucketDate = cal.date(byAdding: .day, value: -1, to: date) ?? date
        } else if hasActiveTransitSignal {
            kind = .onMyWay
            bucketDate = date
        } else {
            return nil
        }

        let bComps = cal.dateComponents([.year, .month, .day], from: bucketDate)
        let isoDay = String(
            format: "%04d-%02d-%02d",
            bComps.year ?? 2026,
            bComps.month ?? 1,
            bComps.day ?? 1
        )
        return ResolvedWindow(kind: kind, momentKey: "\(isoDay):\(kind.rawValue)")
    }

    private static func extractClusterSummary(from deck: BroadcastDeckResult) -> ClusterSummary {
        var entries: [RitualClusterEntry] = []
        for card in deck.cards {
            if case .ritualClusterCard(let cluster) = card {
                entries = cluster.entries
                break
            }
        }
        var seenNames: Set<String> = []
        var peerNames: [String] = []
        for entry in entries {
            let first = String(
                entry.senderDisplayName.split(separator: " ").first
                    ?? Substring(entry.senderDisplayName)
            )
            if !first.isEmpty && seenNames.insert(first).inserted {
                peerNames.append(first)
                if peerNames.count == 3 { break }
            }
        }
        return ClusterSummary(
            leadSceneId: entries.first?.sceneId,
            leadBroadcastId: entries.first?.broadcastId,
            peerNames: peerNames,
            abroadClock: entries.compactMap { formatAbroadClock($0.crossTimezoneBridge) }.first
        )
    }

    /// Strips Daily Rituals completely so Floor `+1` renders pure personal Broadcasts only.
    public static func floor1BroadcastCards(from deck: BroadcastDeckResult) -> [BroadcastDeckCard] {
        deck.cards.filter { card in
            if case .ritualClusterCard = card { return false }
            return true
        }
    }

    /// Resolves the contact `senderId` for a Floor `+1` broadcast card (`nil` for Digest).
    public static func senderId(for card: BroadcastDeckCard, selfUserId: String? = nil) -> String? {
        let raw: String?
        switch card {
        case .momentCard(let r, _), .voicePostcardCard(let r, _), .statusNoteCard(let r, _):
            raw = r.authenticatedSenderId
        case .ritualClusterCard, .sundayDigestCard:
            raw = nil
        }
        guard let raw, !raw.isEmpty, raw != selfUserId else { return nil }
        return raw
    }

    /// Resolves the first matching card index for a tapped Horizon friend or toolbar contact.
    public static func cardIndex(forSender senderId: String, in cards: [BroadcastDeckCard]) -> Int? {
        guard !senderId.isEmpty else { return nil }
        return cards.firstIndex { card in
            switch card {
            case .momentCard(let r, _), .voicePostcardCard(let r, _), .statusNoteCard(let r, _):
                return r.authenticatedSenderId == senderId
            case .ritualClusterCard, .sundayDigestCard:
                return false
            }
        }
    }

    /// Concise warm whisper preview for Floor `+0.5` in-space floating broadcast postcards.
    public static func previewSnippet(for card: BroadcastDeckCard) -> String? {
        switch card {
        case .statusNoteCard(_, let note):
            let prefix = (note.moodEmoji?.isEmpty == false) ? "\(note.moodEmoji!) " : ""
            return BroadcastGraphemes.truncate(
                (prefix + note.text).trimmingCharacters(in: .whitespaces), maxGraphemes: 34)
        case .momentCard(_, let moment):
            guard let cap = moment.caption, !cap.trimmingCharacters(in: .whitespaces).isEmpty else { return nil }
            return BroadcastGraphemes.truncate(cap.trimmingCharacters(in: .whitespaces), maxGraphemes: 34)
        case .voicePostcardCard(_, let postcard):
            if let hint = postcard.transcriptHint, !hint.trimmingCharacters(in: .whitespaces).isEmpty {
                return BroadcastGraphemes.truncate(hint.trimmingCharacters(in: .whitespaces), maxGraphemes: 30)
            }
            let secs = max(1, (postcard.durationMs + 500) / 1_000)
            return String(format: "0:%02lld", secs)
        case .ritualClusterCard, .sundayDigestCard:
            return nil
        }
    }

    private static func formatAbroadClock(_ bridge: CrossTimezoneRitualBridge) -> String? {
        guard bridge.isBridgedAbroad, bridge.isTimezoneShared, let zoneId = bridge.peerZoneId else {
            return nil
        }
        guard let city = zoneId.split(separator: "/").last.map(String.init)?.replacingOccurrences(of: "_", with: " "),
            !city.isEmpty
        else { return nil }
        guard let h = bridge.peerHour24 else { return city }
        return String(format: "%@ %02d:%02d", city, h, bridge.peerMinute ?? 0)
    }
}
