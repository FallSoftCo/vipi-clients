import Foundation
import VipiCore

/// On-device neural translation adapter backed by Vipi's vendored MPL-2.0 Bergamot engine
/// (`VipiBergamot.xcframework`) and on-demand SHA-256-verified packs from
/// `https://voices.mambovipi.app/models/bergamot/v1/` (64 verified languages including Swahili).
/// Downloading remains an explicit preparation action; translating is 100% offline and never
/// triggers network requests or sends message text off-device.
@MainActor final class SwahiliTranslation {
    enum Failure: Error { case invalidPair, modelsMissing, emptyResult }
    let pair: TranslationPair
    private let store: BergamotPackStore
    private let engine: BergamotTranslationEngine

    init(
        pair: TranslationPair,
        store: BergamotPackStore = .shared,
        engine: BergamotTranslationEngine = .shared
    ) throws {
        guard Self.supports(pair, store: store) else { throw Failure.invalidPair }
        self.pair = pair
        self.store = store
        self.engine = engine
    }

    static func supports(_ pair: TranslationPair, store: BergamotPackStore = .shared) -> Bool {
        BergamotNative.isSupported && store.supportsPair(pair)
    }

    static func installed(_ pair: TranslationPair, store: BergamotPackStore = .shared) -> Bool {
        guard supports(pair, store: store) else { return false }
        return store.isPairInstalled(pair)
    }

    func prepare() async throws {
        try Task.checkCancellation()
        try await store.ensurePairInstalled(pair)
        try Task.checkCancellation()
        guard Self.installed(pair, store: store) else { throw Failure.modelsMissing }
    }

    func translate(_ text: String) async throws -> String {
        try Task.checkCancellation()
        guard Self.installed(pair, store: store) else { throw Failure.modelsMissing }
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            text.utf8.count <= FullMessageBudget.sourceBytes
        else { throw Failure.emptyResult }
        let result = try await engine.translate(text, source: pair.source, target: pair.target)
        try Task.checkCancellation()
        guard !result.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            throw Failure.emptyResult
        }
        return result
    }

    static func removeDownloads(
        _ pair: TranslationPair,
        store: BergamotPackStore = .shared,
        engine: BergamotTranslationEngine = .shared
    ) async throws {
        guard supports(pair, store: store) else { throw Failure.invalidPair }
        for code in BergamotCatalogParser.requiredPacks(source: pair.source, target: pair.target) {
            try await engine.removeLanguageAndFiles(code)
        }
    }
}
