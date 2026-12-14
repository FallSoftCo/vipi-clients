import Foundation

/// Minimal projection of an unread message used by `UnreadDigestBuilder`.
public struct UnreadDigestMessage: Equatable, Sendable {
    public let id: UUID
    public let timestampMs: Int64
    public let text: String
    public let isFromSelf: Bool
    public let replyToSenderIsSelf: Bool
    public let linkPreviewURL: String?
    public let linkPreviewTitle: String?
    public let photoCount: Int
    public let voiceCount: Int

    public init(
        id: UUID,
        timestampMs: Int64,
        text: String,
        isFromSelf: Bool,
        replyToSenderIsSelf: Bool = false,
        linkPreviewURL: String? = nil,
        linkPreviewTitle: String? = nil,
        photoCount: Int = 0,
        voiceCount: Int = 0
    ) {
        self.id = id
        self.timestampMs = timestampMs
        self.text = text
        self.isFromSelf = isFromSelf
        self.replyToSenderIsSelf = replyToSenderIsSelf
        self.linkPreviewURL = linkPreviewURL
        self.linkPreviewTitle = linkPreviewTitle
        self.photoCount = max(0, photoCount)
        self.voiceCount = max(0, voiceCount)
    }
}

/// Deterministic highlight categories surfaced inside the "Catch me up" card.
public enum UnreadDigestCategory: String, CaseIterable, Codable, Hashable, Sendable {
    case repliesToYou
    case linksAndPlaces
    case photos
    case voiceNotes
}

/// One 1-tap jumpable summary row inside an `UnreadDigest`.
public struct UnreadDigestRow: Equatable, Hashable, Identifiable, Sendable {
    public var id: UnreadDigestCategory { category }

    public let category: UnreadDigestCategory
    public let count: Int
    public let firstTargetMessageID: UUID
    public let firstTargetTimestampMs: Int64
    public let detailHint: String?

    public init(
        category: UnreadDigestCategory,
        count: Int,
        firstTargetMessageID: UUID,
        firstTargetTimestampMs: Int64,
        detailHint: String? = nil
    ) {
        self.category = category
        self.count = count
        self.firstTargetMessageID = firstTargetMessageID
        self.firstTargetTimestampMs = firstTargetTimestampMs
        self.detailHint = detailHint
    }
}

/// Deterministic zero-LLM digest built from an unread slice of `>= 15` messages.
public struct UnreadDigest: Equatable, Sendable {
    public let totalUnreadCount: Int
    public let firstUnreadMessageID: UUID
    public let firstUnreadTimestampMs: Int64
    public let rows: [UnreadDigestRow]

    public var hasHighlights: Bool { !rows.isEmpty }

    public init(
        totalUnreadCount: Int,
        firstUnreadMessageID: UUID,
        firstUnreadTimestampMs: Int64,
        rows: [UnreadDigestRow]
    ) {
        self.totalUnreadCount = totalUnreadCount
        self.firstUnreadMessageID = firstUnreadMessageID
        self.firstUnreadTimestampMs = firstUnreadTimestampMs
        self.rows = rows
    }
}

/// Pure, strictly offline, zero-LLM builder for the "Catch me up" unread digest card.
public enum UnreadDigestBuilder: Sendable {
    public static let minimumUnreadThreshold = 15

    public static func build(
        from messages: [UnreadDigestMessage],
        threshold: Int = minimumUnreadThreshold
    ) -> UnreadDigest? {
        let safeThreshold = max(1, threshold)
        let incoming =
            messages
            .filter { !$0.isFromSelf }
            .sorted { lhs, rhs in
                if lhs.timestampMs != rhs.timestampMs {
                    return lhs.timestampMs < rhs.timestampMs
                }
                return lhs.id.uuidString < rhs.id.uuidString
            }

        guard incoming.count >= safeThreshold, let firstUnread = incoming.first else {
            return nil
        }

        var replyCount = 0
        var firstReply: (id: UUID, ts: Int64)?

        var linkCount = 0
        var firstLink: (id: UUID, ts: Int64, service: String?)?

        var photoCount = 0
        var firstPhoto: (id: UUID, ts: Int64)?

        var voiceCount = 0
        var firstVoice: (id: UUID, ts: Int64)?

        for message in incoming {
            if message.replyToSenderIsSelf {
                replyCount += 1
                if firstReply == nil {
                    firstReply = (message.id, message.timestampMs)
                }
            }

            let classifiedLinks = extractClassifiedLinks(from: message)
            if !classifiedLinks.isEmpty {
                linkCount += classifiedLinks.count
                if firstLink == nil {
                    firstLink = (message.id, message.timestampMs, classifiedLinks.first?.serviceLabel)
                }
            }

            if message.photoCount > 0 {
                photoCount += message.photoCount
                if firstPhoto == nil {
                    firstPhoto = (message.id, message.timestampMs)
                }
            }

            if message.voiceCount > 0 {
                voiceCount += message.voiceCount
                if firstVoice == nil {
                    firstVoice = (message.id, message.timestampMs)
                }
            }
        }

        var rows: [UnreadDigestRow] = []
        if replyCount > 0, let firstReply {
            rows.append(
                UnreadDigestRow(
                    category: .repliesToYou,
                    count: replyCount,
                    firstTargetMessageID: firstReply.id,
                    firstTargetTimestampMs: firstReply.ts
                )
            )
        }
        if linkCount > 0, let firstLink {
            rows.append(
                UnreadDigestRow(
                    category: .linksAndPlaces,
                    count: linkCount,
                    firstTargetMessageID: firstLink.id,
                    firstTargetTimestampMs: firstLink.ts,
                    detailHint: firstLink.service
                )
            )
        }
        if photoCount > 0, let firstPhoto {
            rows.append(
                UnreadDigestRow(
                    category: .photos,
                    count: photoCount,
                    firstTargetMessageID: firstPhoto.id,
                    firstTargetTimestampMs: firstPhoto.ts
                )
            )
        }
        if voiceCount > 0, let firstVoice {
            rows.append(
                UnreadDigestRow(
                    category: .voiceNotes,
                    count: voiceCount,
                    firstTargetMessageID: firstVoice.id,
                    firstTargetTimestampMs: firstVoice.ts
                )
            )
        }

        return UnreadDigest(
            totalUnreadCount: incoming.count,
            firstUnreadMessageID: firstUnread.id,
            firstUnreadTimestampMs: firstUnread.timestampMs,
            rows: rows
        )
    }

    private static func extractClassifiedLinks(from message: UnreadDigestMessage) -> [SmartLinkClassification] {
        var results: [SmartLinkClassification] = []
        var seen = Set<String>()

        if let previewURL = message.linkPreviewURL,
            let classified = SmartLinkClassifier.classify(
                url: previewURL,
                snapshotTitle: message.linkPreviewTitle
            )
        {
            let key = SmartLinkClassifier.canonicalDedupeKey(classified.url)
            if seen.insert(key).inserted {
                results.append(classified)
            }
        }

        for rawURL in SmartLinkClassifier.extractPublicURLs(from: message.text) {
            let key = SmartLinkClassifier.canonicalDedupeKey(rawURL)
            guard !seen.contains(key), let classified = SmartLinkClassifier.classify(url: rawURL) else {
                continue
            }
            seen.insert(key)
            results.append(classified)
        }

        return results
    }
}
