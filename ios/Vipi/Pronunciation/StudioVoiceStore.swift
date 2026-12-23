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
