import Foundation
import VipiCore

/// Disjoint Studio Voice (`studio-v1/`, `.vpack` v2, `license_id = 7`) store wrapper.
///
/// Strictly isolated from open-licensed human `.vpack` v1 packs (`NativePronunciationStore`):
/// - Separate on-disk directories (`StudioVoicePacks` / `StudioVoiceBuckets`).
/// - Dedicated unauthenticated `PronunciationCdnClient.studio()` targeting `studio-v1/catalog-v1.json`.
/// - Honest `"Studio Voice"` labels (never labeled as human-recorded or Creative Commons audio).
@MainActor
final class StudioVoiceStore {
    static let shared = StudioVoiceStore()

    let store: NativePronunciationStore

    init(
        storage: NativePronunciationStorage = NativePronunciationStorage(allowStudio: true),
        cdnClient: PronunciationCdnClient = .studio(),
        defaults: UserDefaults = .standard
    ) {
        precondition(storage.allowStudio, "StudioVoiceStore requires allowStudio storage")
        precondition(cdnClient.allowStudio, "StudioVoiceStore requires allowStudio CDN client")
        self.store = NativePronunciationStore(
            storage: storage,
            cdnClient: cdnClient,
            defaults: defaults
        )
    }

    /// Wipes all cached Studio Voice packs, Blooms, and buckets on local account erasure.
    func resetForAccountDeletion() {
        store.resetForAccountDeletion()
    }
}

/// Disjoint Studio Phrases (`studio-phrases-v1/`, `.vpack` v2, `license_id = 7`) store wrapper
/// for everyday `2...6` word conversational phrases.
///
/// Strictly isolated from both human `v1/` packs and single-word `studio-v1/` packs:
/// - Separate backup-excluded directories (`StudioPhrasePacks` / `StudioPhraseBuckets`).
/// - Dedicated unauthenticated `PronunciationCdnClient.studioPhrases()` targeting
///   `studio-phrases-v1/catalog-v1.json`.
/// - Consulted only for `2...6` word phrases so single-word taps stay on `v1/` + `studio-v1/`.
/// - Atomically wiped on account deletion, sign-out, and account switch.
@MainActor
final class StudioPhrasesStore {
    static let shared = StudioPhrasesStore()
    static let catalogURLString = PronunciationCatalogParser.studioPhrasesCatalogUrl
    static let coreFolderName = "StudioPhrasePacks"
    static let bucketsFolderName = "StudioPhraseBuckets"

    let store: NativePronunciationStore

    init(
        storage: NativePronunciationStorage = NativePronunciationStorage(
            allowStudio: true, isStudioPhrases: true),
        cdnClient: PronunciationCdnClient = .studioPhrases(),
        defaults: UserDefaults = .standard
    ) {
        precondition(
            storage.allowStudio && storage.isStudioPhrases,
            "StudioPhrasesStore requires allowStudio + isStudioPhrases storage")
        precondition(
            cdnClient.allowStudio && cdnClient.isStudioPhrases,
            "StudioPhrasesStore requires allowStudio + isStudioPhrases CDN client")
        self.store = NativePronunciationStore(
            storage: storage,
            cdnClient: cdnClient,
            defaults: defaults
        )
    }

    /// Returns `true` iff `text` tokenizes to an everyday `2...6` word phrase eligible for
    /// `studio-phrases-v1/` lookup (using `NLTokenizer` for `ja`/`zh`/`th`).
    nonisolated static func isEligiblePhrase(_ text: String, language: String) -> Bool {
        let baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        guard !baseLang.isEmpty, !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return false
        }
        let wordCount = PronunciationTokenizer.tokenize(text, language: baseLang).reduce(0) {
            $0 + ($1.canonicalKey.isEmpty ? 0 : 1)
        }
        return PronunciationTextNormalizer.isStudioPhraseWordCount(wordCount)
    }

    /// Routes `canonicalPhraseKey` using canonical high-bits against catalog `numBuckets`.
    nonisolated static func routeBucketHex(
        language: String,
        canonicalPhraseKey: String,
        numBuckets: Int
    ) throws -> String {
        try StudioPhraseResolver.routeBucketHex(
            language: language,
            canonicalPhraseKey: canonicalPhraseKey,
            numBuckets: numBuckets
        )
    }

    /// Wipes all cached `StudioPhrasePacks` and `StudioPhraseBuckets` on account deletion.
    func resetForAccountDeletion() {
        store.wipeAllForLifecycleReset()
    }

    /// Wipes all cached `StudioPhrasePacks` and `StudioPhraseBuckets` on sign-out or account switch.
    func clearForAccountSwitch() {
        store.wipeAllForLifecycleReset()
    }
}

/// Honest user-facing badge labels for disjoint Studio Voice audio clips.
enum StudioVoiceLabel {
    static let base = "Studio Voice"
    static let slow = "Studio Voice · Slow"
    static let catalogPath = PronunciationCatalogParser.studioCatalogPath

    static func format(accent: String? = nil, slow: Bool = false) -> String {
        let trimmed = accent?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let hasRegional = {
            let parts = trimmed.split(whereSeparator: { $0 == "-" || $0 == "_" })
            return parts.count >= 2 && !parts[0].isEmpty && !parts[1].isEmpty
        }()
        if slow && hasRegional {
            return "\(Self.slow) · \(trimmed)"
        }
        if slow {
            return Self.slow
        }
        if hasRegional {
            return "\(Self.base) · \(trimmed)"
        }
        return Self.base
    }
}
