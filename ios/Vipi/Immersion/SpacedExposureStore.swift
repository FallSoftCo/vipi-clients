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

        var asRecord: SpacedExposureScorer.EncounterRecord {
            SpacedExposureScorer.EncounterRecord(
                language: language,
                lemma: lemma,
                sourceLanguage: sourceLanguage,
                sourceLemma: sourceLemma,
                count: count,
                firstSeenAt: firstSeenAt,
                lastSeenAt: lastSeenAt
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
            guard removedCount > 0 else { continue }
            entry.count = max(0, entry.count - removedCount)
            if entry.count == 0 || entry.provenance.isEmpty {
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
