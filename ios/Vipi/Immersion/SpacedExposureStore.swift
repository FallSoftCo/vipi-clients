import CryptoKit
import Foundation
import VipiCore

/// Ownership: Encrypted per-account local vocabulary exposure ledger inside `MessageVault`
/// (`kind = "encountered-vocab"`) unifying Photo Vision target lemmas and Shallow-mode chat
/// encounters to drive spaced re-exposure and familiarity-gated reading/highlight graduation.
/// Threading: Synchronous helpers executing inside `MessageVault`'s locked transactions;
/// safe in both the main app and the notification extension (`Foundation` + `CryptoKit` only).
/// Security: Keys are blinded via `MessageVault.opaqueID`; payloads are AES-GCM encrypted
/// and wiped cleanly on conversation deletion and account erasure.
enum SpacedExposureStore {
    static let recordKind = "encountered-vocab"
    private static let keyScope = "encountered-vocab-v1"
    private static let maxProvenanceCount = 64

    struct Entry: Codable, Equatable, Sendable {
        let language: String
        let lemma: String
        var sourceLanguage: String?
        var sourceLemma: String?
        var count: Int
        var firstSeenAt: TimeInterval
        var lastSeenAt: TimeInterval
        var provenance: [String]
        var producedCount: Int
        var lastProducedAt: TimeInterval?
        var producedProvenance: [String]

        init(
            language: String,
            lemma: String,
            sourceLanguage: String?,
            sourceLemma: String?,
            count: Int,
            firstSeenAt: TimeInterval,
            lastSeenAt: TimeInterval,
            provenance: [String],
            producedCount: Int = 0,
            lastProducedAt: TimeInterval? = nil,
            producedProvenance: [String] = []
        ) {
            self.language = language
            self.lemma = lemma
            self.sourceLanguage = sourceLanguage
            self.sourceLemma = sourceLemma
            self.count = count
            self.firstSeenAt = firstSeenAt
            self.lastSeenAt = lastSeenAt
            self.provenance = provenance
            self.producedCount = producedCount
            self.lastProducedAt = lastProducedAt
            self.producedProvenance = producedProvenance
        }

        private enum CodingKeys: String, CodingKey {
            case language, lemma, sourceLanguage, sourceLemma, count, firstSeenAt, lastSeenAt,
                provenance, producedCount, lastProducedAt, producedProvenance
        }

        init(from decoder: any Decoder) throws {
            let container = try decoder.container(keyedBy: CodingKeys.self)
            language = try container.decode(String.self, forKey: .language)
            lemma = try container.decode(String.self, forKey: .lemma)
            sourceLanguage = try container.decodeIfPresent(String.self, forKey: .sourceLanguage)
            sourceLemma = try container.decodeIfPresent(String.self, forKey: .sourceLemma)
            count = try container.decode(Int.self, forKey: .count)
            firstSeenAt = try container.decode(TimeInterval.self, forKey: .firstSeenAt)
            lastSeenAt = try container.decode(TimeInterval.self, forKey: .lastSeenAt)
            provenance = try container.decodeIfPresent([String].self, forKey: .provenance) ?? []
            producedCount = try container.decodeIfPresent(Int.self, forKey: .producedCount) ?? 0
            lastProducedAt = try container.decodeIfPresent(TimeInterval.self, forKey: .lastProducedAt)
            producedProvenance =
                try container.decodeIfPresent([String].self, forKey: .producedProvenance) ?? []
        }

        var productionStage: SpacedExposureScorer.ProductionStage {
            SpacedExposureScorer.productionStage(receptiveCount: count, producedCount: producedCount)
        }

        var asRecord: SpacedExposureScorer.EncounterRecord {
            SpacedExposureScorer.EncounterRecord(
                language: language,
                lemma: lemma,
                sourceLanguage: sourceLanguage,
                sourceLemma: sourceLemma,
                count: count,
                firstSeenAt: firstSeenAt,
                lastSeenAt: lastSeenAt,
                producedCount: producedCount,
                lastProducedAt: lastProducedAt
            )
        }
    }

    static func canonicalLanguage(_ identifier: String) -> String {
        AmbientChromeLocale.canonicalCode(identifier)
    }

    static func normalizedLemma(_ text: String, language: String) -> String {
        text.trimmingCharacters(in: .whitespacesAndNewlines)
            .precomposedStringWithCanonicalMapping
            .lowercased(with: Locale(identifier: language))
    }

    static func recordKey(vault: MessageVault, language: String, lemma: String) -> String {
        vault.opaqueID(scope: keyScope, value: canonicalLanguage(language) + "\u{0}" + lemma)
    }

    static func recordPhotoEncounter(
        vault: MessageVault,
        targetLanguage: String,
        targetText: String,
        knownLanguage: String?,
        knownText: String?,
        attachmentID: String,
        now: TimeInterval = Date().timeIntervalSince1970
    ) {
        let cleanAttachment = attachmentID.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanAttachment.isEmpty else { return }
        let lang = canonicalLanguage(targetLanguage)
        let lemma = normalizedLemma(targetText, language: lang)
        guard !lang.isEmpty, !lemma.isEmpty, lemma.utf8.count <= 256 else { return }

        let srcLang = knownLanguage.map(canonicalLanguage).flatMap { $0.isEmpty || $0 == lang ? nil : $0 }
        let srcLemma: String? = srcLang.flatMap { sourceCode in
            guard let rawKnown = knownText else { return nil }
            let normalized = normalizedLemma(rawKnown, language: sourceCode)
            return !normalized.isEmpty && normalized.utf8.count <= 256 ? normalized : nil
        }

        try? vault.transaction {
            try upsertInTransaction(
                vault,
                language: lang,
                lemma: lemma,
                sourceLanguage: srcLang,
                sourceLemma: srcLemma,
                provenanceID: "a:" + cleanAttachment,
                now: now
            )
        }
    }

    static func recordChatEncountersInTransaction(
        _ vault: MessageVault,
        sourceLanguage: String,
        targetLanguage: String,
        words: [WordReplacement],
        messageID: String,
        now: TimeInterval = Date().timeIntervalSince1970
    ) throws {
        let cleanMessage = messageID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !cleanMessage.isEmpty, !words.isEmpty else { return }
        let targetLang = canonicalLanguage(targetLanguage)
        let sourceLang = canonicalLanguage(sourceLanguage)
        guard !targetLang.isEmpty else { return }

        var seenTargets = Set<String>()
        for word in words {
            let lemma = normalizedLemma(word.target, language: targetLang)
            guard !lemma.isEmpty, lemma.utf8.count <= 256, seenTargets.insert(lemma).inserted else { continue }
            let srcLemma =
                sourceLang.isEmpty || sourceLang == targetLang
                ? nil
                : {
                    let value = normalizedLemma(word.source, language: sourceLang)
                    return !value.isEmpty && value.utf8.count <= 256 ? value : nil
                }()
            try upsertInTransaction(
                vault,
                language: targetLang,
                lemma: lemma,
                sourceLanguage: srcLemma != nil ? sourceLang : nil,
                sourceLemma: srcLemma,
                provenanceID: "m:" + cleanMessage,
                now: now
            )
        }
    }

    /// Records active learner production (sent target-language message, voice teleprompter,
    /// shadowing practice, or `"Me"` reflection) so passively encountered lemmas graduate cleanly.
    static func recordProducedWords(
        vault: MessageVault,
        targetLanguage: String,
        text: String,
        provenanceID: String,
        now: TimeInterval = Date().timeIntervalSince1970
    ) {
        try? vault.transaction {
            try recordProducedWordsInTransaction(
                vault,
                targetLanguage: targetLanguage,
                text: text,
                provenanceID: provenanceID,
                now: now
            )
        }
    }

    static func recordProducedWordsInTransaction(
        _ vault: MessageVault,
        targetLanguage: String,
        text: String,
        provenanceID: String,
        now: TimeInterval = Date().timeIntervalSince1970
    ) throws {
        let cleanProvenance = provenanceID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let targetLang = canonicalLanguage(targetLanguage)
        guard !cleanProvenance.isEmpty, !targetLang.isEmpty else { return }

        let lemmas = extractTargetLemmas(from: text, language: targetLang)
        guard !lemmas.isEmpty else { return }

        let token = "p:" + cleanProvenance
        for lemma in lemmas {
            try upsertProducedInTransaction(
                vault,
                language: targetLang,
                lemma: lemma,
                producedProvenanceID: token,
                now: now
            )
        }
    }

    static func wordsReadyToProduce(
        entries: [Entry],
        targetLanguage: String,
        limit: Int = 8
    ) -> [Entry] {
        guard limit > 0 else { return [] }
        let targetCode = canonicalLanguage(targetLanguage)
        guard !targetCode.isEmpty else { return [] }
        let eligible = entries.filter { entry in
            entry.language == targetCode
                && SpacedExposureScorer.needsProductionNudge(
                    receptiveCount: entry.count,
                    producedCount: entry.producedCount
                )
        }
        let sorted = eligible.sorted { lhs, rhs in
            if lhs.count != rhs.count { return lhs.count > rhs.count }
            if lhs.lastSeenAt != rhs.lastSeenAt { return lhs.lastSeenAt > rhs.lastSeenAt }
            return lhs.lemma < rhs.lemma
        }
        return Array(sorted.prefix(limit))
    }

    private static func extractTargetLemmas(from text: String, language: String) -> [String] {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return [] }
        var seen = Set<String>()
        var lemmas: [String] = []
        trimmed.enumerateSubstrings(
            in: trimmed.startIndex..<trimmed.endIndex,
            options: [.byWords, .localized]
        ) { substring, _, _, _ in
            guard let raw = substring else { return }
            guard raw.unicodeScalars.contains(where: CharacterSet.letters.contains) else { return }
            let lemma = normalizedLemma(raw, language: language)
            guard !lemma.isEmpty, lemma.utf8.count <= 256, seen.insert(lemma).inserted else { return }
            lemmas.append(lemma)
        }
        return lemmas
    }

    private static func upsertProducedInTransaction(
        _ vault: MessageVault,
        language: String,
        lemma: String,
        producedProvenanceID: String,
        now: TimeInterval
    ) throws {
        let key = recordKey(vault: vault, language: language, lemma: lemma)
        var entry: Entry
        if let bytes = try vault.get(recordKind, key),
            let decoded = try? JSONDecoder().decode(Entry.self, from: bytes),
            decoded.language == language,
            decoded.lemma == lemma
        {
            entry = decoded
            if entry.producedProvenance.contains(producedProvenanceID) {
                return
            }
            entry.producedCount += 1
            entry.lastProducedAt = max(entry.lastProducedAt ?? 0, now)
            entry.lastSeenAt = max(entry.lastSeenAt, now)
            entry.producedProvenance.append(producedProvenanceID)
            if entry.producedProvenance.count > maxProvenanceCount {
                entry.producedProvenance.removeFirst(entry.producedProvenance.count - maxProvenanceCount)
            }
        } else {
            entry = Entry(
                language: language,
                lemma: lemma,
                sourceLanguage: nil,
                sourceLemma: nil,
                count: 1,
                firstSeenAt: now,
                lastSeenAt: now,
                provenance: [],
                producedCount: 1,
                lastProducedAt: now,
                producedProvenance: [producedProvenanceID]
            )
        }
        try vault.put(recordKind, key, JSONEncoder().encode(entry))
    }

    private static func upsertInTransaction(
        _ vault: MessageVault,
        language: String,
        lemma: String,
        sourceLanguage: String?,
        sourceLemma: String?,
        provenanceID: String,
        now: TimeInterval
    ) throws {
        let key = recordKey(vault: vault, language: language, lemma: lemma)
        var entry: Entry
        if let bytes = try vault.get(recordKind, key),
            let decoded = try? JSONDecoder().decode(Entry.self, from: bytes),
            decoded.language == language,
            decoded.lemma == lemma
        {
            entry = decoded
            if entry.provenance.contains(provenanceID) {
                return
            }
            entry.count += 1
            entry.lastSeenAt = max(entry.lastSeenAt, now)
            if entry.sourceLanguage == nil, let sourceLanguage, let sourceLemma {
                entry.sourceLanguage = sourceLanguage
                entry.sourceLemma = sourceLemma
            }
            entry.provenance.append(provenanceID)
            if entry.provenance.count > maxProvenanceCount {
                entry.provenance.removeFirst(entry.provenance.count - maxProvenanceCount)
            }
        } else {
            entry = Entry(
                language: language,
                lemma: lemma,
                sourceLanguage: sourceLanguage,
                sourceLemma: sourceLemma,
                count: 1,
                firstSeenAt: now,
                lastSeenAt: now,
                provenance: [provenanceID]
            )
        }
        try vault.put(recordKind, key, JSONEncoder().encode(entry))
    }

    static func loadAll(_ vault: MessageVault, shouldAbort: (() -> Bool)? = nil) -> [Entry] {
        (try? vault.readTransaction(shouldAbort: shouldAbort) { try loadAllInTransaction(vault) }) ?? []
    }

    static func loadAllInTransaction(_ vault: MessageVault) throws -> [Entry] {
        let decoder = JSONDecoder()
        return try vault.ids(recordKind).compactMap { id in
            guard let bytes = try vault.get(recordKind, id) else { return nil }
            return try? decoder.decode(Entry.self, from: bytes)
        }
    }

    static func spacedBoosts(
        entries: [Entry],
        sourceLanguage: String,
        targetLanguage: String,
        now: TimeInterval = Date().timeIntervalSince1970
    ) -> [String: Double] {
        let sourceCode = canonicalLanguage(sourceLanguage)
        let targetCode = canonicalLanguage(targetLanguage)
        guard !sourceCode.isEmpty, !targetCode.isEmpty else { return [:] }
        var result: [String: Double] = [:]
        for entry in entries where entry.language == targetCode {
            guard entry.sourceLanguage == sourceCode, let sourceLemma = entry.sourceLemma, !sourceLemma.isEmpty else {
                continue
            }
            let boost = SpacedExposureScorer.spacedBoost(
                lastSeenAt: entry.lastSeenAt,
                now: now,
                count: entry.count
            )
            if boost > 0 {
                result[sourceLemma] = max(result[sourceLemma] ?? 0, boost)
            }
        }
        return result
    }

    static func familiarityCounts(entries: [Entry], targetLanguage: String) -> [String: Int] {
        let targetCode = canonicalLanguage(targetLanguage)
        var counts: [String: Int] = [:]
        for entry in entries where entry.language == targetCode {
            counts[entry.lemma] = max(counts[entry.lemma] ?? 0, entry.count)
        }
        return counts
    }

    static func wipeInTransaction(
        _ vault: MessageVault,
        attachmentIDs: Set<String>,
        messageIDs: Set<String>,
        shouldAbort: (() -> Bool)? = nil
    ) throws {
        if shouldAbort?() == true { throw CancellationError() }
        guard !attachmentIDs.isEmpty || !messageIDs.isEmpty else { return }
        let removedTokens = Set(
            attachmentIDs.map { "a:" + $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                + messageIDs.map { "m:" + $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
        )
        let removedProducedTokens = Set(
            attachmentIDs.map { "p:a:" + $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
                + messageIDs.map { "p:m:" + $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
        )
        let decoder = JSONDecoder()
        let encoder = JSONEncoder()
        for id in try vault.ids(recordKind) {
            if shouldAbort?() == true { throw CancellationError() }
            guard let bytes = try vault.get(recordKind, id),
                var entry = try? decoder.decode(Entry.self, from: bytes)
            else { continue }
            let before = entry.provenance.count
            entry.provenance.removeAll { removedTokens.contains($0) }
            let removedCount = before - entry.provenance.count

            let beforeProduced = entry.producedProvenance.count
            entry.producedProvenance.removeAll { removedProducedTokens.contains($0) }
            let removedProducedCount = beforeProduced - entry.producedProvenance.count

            guard removedCount > 0 || removedProducedCount > 0 else { continue }
            entry.count = max(0, entry.count - removedCount)
            entry.producedCount = max(0, entry.producedCount - removedProducedCount)
            if entry.producedCount == 0 {
                entry.lastProducedAt = nil
            }
            let hasNoProvenance = entry.provenance.isEmpty && entry.producedProvenance.isEmpty
            if (entry.count == 0 && entry.producedCount == 0) || hasNoProvenance {
                try vault.remove(recordKind, id)
            } else {
                try vault.put(recordKind, id, encoder.encode(entry))
            }
        }
    }

    static func wipeAllInTransaction(_ vault: MessageVault) throws {
        for id in try vault.ids(recordKind) {
            try vault.remove(recordKind, id)
        }
    }
}
