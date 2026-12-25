import Foundation
import VipiCore

/// Indicates which encrypted local metadata source matched a conversation search query.
enum ConversationSearchMatchSource: String, Equatable, Hashable, Sendable {
    case messageText
    case translation
    case photoLabel
    case photoOCR
    case linkTitle
    case linkService
    case voiceTranscript
}

/// One locally matched message returned by `ConversationSearch`.
struct ConversationSearchResult: Identifiable, Equatable, Hashable, Sendable {
    let id: UUID
    let timestampMs: Int64
    let outgoing: Bool
    let senderID: UUID?
    let previewText: String
    let matchSource: ConversationSearchMatchSource
    let matchDetail: String?
}

/// Ownership: Strictly offline local encrypted in-chat search across message text, cached
/// bilingual immersion translations, cached `PhotoVisionCache` object labels and OCR text,
/// `LinkSnapshot` (`ChatFeatures.Preview`) titles/hosts, `SmartLinkClassifier` service names
/// (`spotify`, `youtube`, `maps`, etc.), and cached offline voice transcripts.
/// Threading: Stateless helpers reading `MessageVault` in bounded transactions with cooperative
/// cancellation/yielding between pages.
/// Security: Performs zero network I/O; never writes plaintext search indexes outside `MessageVault`;
/// excludes blocked senders and withheld group messages.
enum ConversationSearch {
    static let defaultMaxResults = 60
    static let maxDirectPages = 10
    static let directPageSize = 50

    /// Extracts all offline link snapshot + `SmartLinkClassifier` searchable tokens for one message.
    static func linkSearchFields(
        text: String,
        linkPreview: ChatFeatures.Preview?
    ) -> (titlesAndHosts: [String], serviceNames: [String]) {
        var titlesAndHosts: [String] = []
        var serviceNames: [String] = []
        var seenURLs = Set<String>()

        func appendClassification(_ classified: SmartLinkClassification) {
            if !classified.title.isEmpty { titlesAndHosts.append(classified.title) }
            if !classified.host.isEmpty { titlesAndHosts.append(classified.host) }
            if !classified.serviceLabel.isEmpty { serviceNames.append(classified.serviceLabel) }
            if let subtype = classified.subtype, !subtype.isEmpty { serviceNames.append(subtype) }
            serviceNames.append(classified.bucket.rawValue)
            switch classified.bucket {
            case .places: serviceNames.append("maps")
            case .music: serviceNames.append("music")
            case .video: serviceNames.append("video")
            case .social: serviceNames.append("social")
            case .articles: serviceNames.append("link")
            case .photos, .voice, .files: break
            }
        }

        if let preview = linkPreview {
            if !preview.title.isEmpty { titlesAndHosts.append(preview.title) }
            if let host = URL(string: preview.url)?.host, !host.isEmpty {
                titlesAndHosts.append(host)
            }
            if let classified = SmartLinkClassifier.classify(url: preview.url, snapshotTitle: preview.title) {
                let dedupe = SmartLinkClassifier.canonicalDedupeKey(classified.url)
                seenURLs.insert(dedupe)
                appendClassification(classified)
            }
        }

        for rawURL in SmartLinkClassifier.extractPublicURLs(from: text) {
            let dedupe = SmartLinkClassifier.canonicalDedupeKey(rawURL)
            guard seenURLs.insert(dedupe).inserted,
                let classified = SmartLinkClassifier.classify(url: rawURL)
            else { continue }
            appendClassification(classified)
        }

        return (titlesAndHosts, serviceNames)
    }

    /// Extracts cached on-device photo object labels and OCR text inside an active vault transaction.
    static func photoSearchFieldsInTransaction(
        _ vault: MessageVault,
        attachments: [AttachmentManifest]
    ) -> (objectLabels: [String], ocrTexts: [String]) {
        var objects: [String] = []
        var ocr: [String] = []
        for attachment in attachments where attachment.kind == .photo {
            guard let metadata = PhotoVisionCache.loadInTransaction(attachmentID: attachment.id, vault: vault) else {
                continue
            }
            for tag in metadata.tags {
                let trimmed = tag.label.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !trimmed.isEmpty else { continue }
                switch tag.kind {
                case .object: objects.append(trimmed)
                case .text: ocr.append(trimmed)
                }
            }
        }
        return (objects, ocr)
    }

    /// Evaluates a single message inside an active `MessageVault` transaction against `query`.
    static func matchMessageInTransaction(
        _ vault: MessageVault,
        query: String,
        messageID: String,
        text: String,
        attachments: [AttachmentManifest],
        linkPreview: ChatFeatures.Preview?,
        residentTranslations: [String] = []
    ) -> (source: ConversationSearchMatchSource, detail: String?)? {
        if BilingualSearchMatcher.matches(query: query, original: text, translated: nil) {
            return (.messageText, nil)
        }

        let translations =
            residentTranslations
            + ConversationImmersion.cachedTranslationTextsInTransaction(vault, messageID: messageID)
        if let hit = translations.first(where: {
            BilingualSearchMatcher.matches(query: query, original: $0, translated: nil)
        }) {
            return (.translation, SavedMessageText.excerpt(from: hit, maxChars: 80))
        }

        let linkFields = linkSearchFields(text: text, linkPreview: linkPreview)
        if let hit = linkFields.titlesAndHosts.first(where: {
            BilingualSearchMatcher.matches(query: query, original: $0, translated: nil)
        }) {
            return (.linkTitle, SavedMessageText.excerpt(from: hit, maxChars: 80))
        }
        if let hit = linkFields.serviceNames.first(where: {
            BilingualSearchMatcher.matches(query: query, original: $0, translated: nil)
        }) {
            return (.linkService, hit)
        }

        let photoFields = photoSearchFieldsInTransaction(vault, attachments: attachments)
        if let hit = photoFields.ocrTexts.first(where: {
            BilingualSearchMatcher.matches(query: query, original: $0, translated: nil)
        }) {
            return (.photoOCR, SavedMessageText.excerpt(from: hit, maxChars: 80))
        }
        if let hit = photoFields.objectLabels.first(where: {
            BilingualSearchMatcher.matches(query: query, original: $0, translated: nil)
        }) {
            return (.photoLabel, hit)
        }

        for attachment in attachments where attachment.kind == .voice {
            if let transcript = VoiceTranscriptCache.loadInTransaction(attachmentID: attachment.id, vault: vault),
                BilingualSearchMatcher.matches(query: query, original: transcript.fullText, translated: nil)
            {
                return (.voiceTranscript, SavedMessageText.excerpt(from: transcript.fullText, maxChars: 80))
            }
        }

        // Cross-field fallback so multi-word queries like "spotify jazz" or "ramen photo" match cleanly.
        var allFields: [String?] = [text]
        allFields += translations
        allFields += linkFields.titlesAndHosts
        allFields += linkFields.serviceNames
        allFields += photoFields.objectLabels
        allFields += photoFields.ocrTexts
        if BilingualSearchMatcher.matchesAcrossFields(query: query, fields: allFields) {
            if !photoFields.ocrTexts.isEmpty { return (.photoOCR, photoFields.ocrTexts.first) }
            if !photoFields.objectLabels.isEmpty { return (.photoLabel, photoFields.objectLabels.first) }
            if !linkFields.serviceNames.isEmpty { return (.linkService, linkFields.serviceNames.first) }
            return (.messageText, nil)
        }

        return nil
    }

    /// Searches a 1:1 conversation strictly locally over `MessageVault` history and caches.
    static func searchDirect(
        query: String,
        peer: UUID,
        vault: MessageVault,
        residentTranslations: [String: [String]] = [:],
        maxResults: Int = defaultMaxResults
    ) async -> [ConversationSearchResult] {
        guard !BilingualSearchMatcher.tokens(in: query).isEmpty,
            let history = try? ConversationHistory(vault: vault)
        else { return [] }
        var results: [ConversationSearchResult] = []
        var before: String? = nil

        for _ in 0..<maxDirectPages {
            guard !Task.isCancelled, results.count < maxResults else { break }
            guard let page = try? history.messages(peer: peer, before: before, limit: directPageSize),
                !page.isEmpty
            else { break }

            let pageMatches: [ConversationSearchResult] =
                (try? vault.readTransaction {
                    var matched: [ConversationSearchResult] = []
                    for item in page {
                        let idKey = item.id.uuidString
                        let resident = residentTranslations[idKey.lowercased()] ?? []
                        if let hit = matchMessageInTransaction(
                            vault,
                            query: query,
                            messageID: idKey,
                            text: item.text,
                            attachments: item.attachments,
                            linkPreview: item.features?.link_preview,
                            residentTranslations: resident
                        ) {
                            matched.append(
                                ConversationSearchResult(
                                    id: item.id,
                                    timestampMs: item.createdAt,
                                    outgoing: item.outgoing,
                                    senderID: item.outgoing ? vault.account : peer,
                                    previewText: SavedMessageText.excerpt(
                                        from: item.text,
                                        attachmentKind: item.attachments.first?.kind.rawValue
                                    ),
                                    matchSource: hit.source,
                                    matchDetail: hit.detail
                                )
                            )
                        }
                    }
                    return matched
                }) ?? []

            for entry in pageMatches {
                results.append(entry)
                if results.count >= maxResults { break }
            }

            guard page.count == directPageSize else { break }
            before = page.map(\.cursor).min()
            await Task.yield()
        }

        return results.sorted { lhs, rhs in
            if lhs.timestampMs != rhs.timestampMs { return lhs.timestampMs > rhs.timestampMs }
            return lhs.id.uuidString > rhs.id.uuidString
        }
    }

    /// Searches a group conversation strictly locally over `GroupsStore` messages and caches.
    static func searchGroup(
        query: String,
        groupID: UUID,
        vault: MessageVault,
        blockedSenders: Set<UUID> = [],
        residentTranslations: [String: [String]] = [:],
        maxResults: Int = defaultMaxResults
    ) async -> [ConversationSearchResult] {
        let store = GroupsStore(vault: vault)
        guard !BilingualSearchMatcher.tokens(in: query).isEmpty,
            let allMessages = try? store.messages(groupID),
            !allMessages.isEmpty
        else { return [] }

        let candidates = Array(
            allMessages
                .filter {
                    $0.features?.reaction == nil && $0.delivery != .withheld && !blockedSenders.contains($0.sender)
                }
                .reversed()
        )
        var results: [ConversationSearchResult] = []
        let chunkSize = 50
        var offset = 0

        while offset < candidates.count && results.count < maxResults {
            guard !Task.isCancelled else { break }
            let end = min(offset + chunkSize, candidates.count)
            let slice = candidates[offset..<end]
            let chunkMatches: [ConversationSearchResult] =
                (try? vault.readTransaction {
                    var matched: [ConversationSearchResult] = []
                    for message in slice {
                        let resident = residentTranslations[message.renderID.lowercased()] ?? []
                        if let hit = matchMessageInTransaction(
                            vault,
                            query: query,
                            messageID: message.renderID,
                            text: message.text,
                            attachments: [],
                            linkPreview: message.features?.link_preview,
                            residentTranslations: resident
                        ) {
                            matched.append(
                                ConversationSearchResult(
                                    id: message.id,
                                    timestampMs: message.createdAt,
                                    outgoing: message.sender == vault.account,
                                    senderID: message.sender,
                                    previewText: SavedMessageText.excerpt(from: message.text),
                                    matchSource: hit.source,
                                    matchDetail: hit.detail
                                )
                            )
                        }
                    }
                    return matched
                }) ?? []

            for entry in chunkMatches {
                results.append(entry)
                if results.count >= maxResults { break }
            }
            offset = end
            await Task.yield()
        }

        return results
    }
}
