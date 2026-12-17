import Foundation
import VipiCore

/// Ownership: Bounded LRU-2 on-device neural machine translation actor backed by
/// `VipiBergamot.xcframework` (`ios-arm64` + `ios-arm64-simulator`).
/// Threading: Swift `actor` serializing native handle lifecycle and executing blocking C++
/// inference off `@MainActor`. Automatically unloads resident models after idle expiry or
/// `UIApplication.didReceiveMemoryWarningNotification` so peak RAM returns to baseline (~2 MiB).
/// Security: Strictly offline during translation (never triggers network downloads); masks URLs,
/// code blocks, and `@handles` via `BergamotTextGuard`.
actor BergamotTranslationEngine {
    static let shared = BergamotTranslationEngine()

    private struct DirectionKey: Hashable {
        let languageCode: String
        let enToXx: Bool
    }

    private struct LoadedModel {
        let handle: UInt64
        let resolved: ResolvedBergamotDirection
        var lastUsedOrder: UInt64
    }

    private let store: BergamotPackStore
    private let maxLoadedModels: Int
    private let workspaceMB: Int32
    private let idleUnloadDelay: Duration
    private var loaded: [DirectionKey: LoadedModel] = [:]
    private var useCounter: UInt64 = 0
    private var idleTask: Task<Void, Never>?

    init(
        store: BergamotPackStore = .shared,
        maxLoadedModels: Int = 2,
        workspaceMB: Int32 = 96,
        idleUnloadDelay: Duration = .seconds(90)
    ) {
        self.store = store
        self.maxLoadedModels = max(1, maxLoadedModels)
        self.workspaceMB = workspaceMB
        self.idleUnloadDelay = idleUnloadDelay
    }

    var loadedModelCount: Int { loaded.count }

    func translate(_ text: String, source: String, target: String) async throws -> String {
        let src = LocalLanguageCatalog.canonicalCode(source)
        let dst = LocalLanguageCatalog.canonicalCode(target)
        guard src != dst, BergamotCatalogParser.supportsPair(source: src, target: dst) else {
            throw BergamotPackError.unsupportedLanguage("\(src)->\(dst)")
        }
        guard BergamotNative.isSupported else {
            throw BergamotNativeError.unsupported
        }
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            text.utf8.count <= FullMessageBudget.sourceBytes
        else {
            throw BergamotNativeError.invalidArgument("Empty or oversized input")
        }
        try Task.checkCancellation()

        if src == "en" {
            return try await translateLeg(text, languageCode: dst, enToXx: true)
        }
        if dst == "en" {
            return try await translateLeg(text, languageCode: src, enToXx: false)
        }
        let pivotEnglish = try await translateLeg(text, languageCode: src, enToXx: false)
        try Task.checkCancellation()
        return try await translateLeg(pivotEnglish, languageCode: dst, enToXx: true)
    }

    func evictLanguage(_ code: String) {
        let canonical = LocalLanguageCatalog.canonicalCode(code)
        for enToXx in [true, false] {
            if let entry = loaded.removeValue(forKey: DirectionKey(languageCode: canonical, enToXx: enToXx)) {
                BergamotNative.destroyModel(entry.handle)
            }
        }
        if loaded.isEmpty {
            idleTask?.cancel()
            idleTask = nil
        }
    }

    func evictAll() {
        idleTask?.cancel()
        idleTask = nil
        let handles = loaded.values.map(\.handle)
        loaded.removeAll()
        for handle in handles {
            BergamotNative.destroyModel(handle)
        }
    }

    func removeLanguageAndFiles(_ code: String) throws {
        evictLanguage(code)
        try store.removeLanguage(code)
    }

    private func translateLeg(_ text: String, languageCode: String, enToXx: Bool) async throws -> String {
        let masked = BergamotTextGuard.maskLiterals(text)
        let segments = BergamotTextGuard.splitPreservingLayout(masked.masked, placeholders: masked.placeholders)
        if segments.allSatisfy({ !$0.needsTranslation }) {
            return text
        }
        let key = DirectionKey(languageCode: languageCode, enToXx: enToXx)
        let handle = try ensureLoaded(key: key)
        var translatedCores: [String] = []
        translatedCores.reserveCapacity(segments.count)
        for seg in segments {
            try Task.checkCancellation()
            if seg.needsTranslation {
                let rawOut = try BergamotNative.translate(handle: handle, text: seg.core)
                translatedCores.append(rawOut.trimmingCharacters(in: .whitespacesAndNewlines))
            } else {
                translatedCores.append(seg.core)
            }
        }
        scheduleIdleUnload()
        let reassembled = BergamotTextGuard.reassemble(segments: segments, translatedCores: translatedCores)
        if masked.placeholders.isEmpty {
            return reassembled
        }
        if let restored = BergamotTextGuard.restoreLiterals(reassembled, placeholders: masked.placeholders) {
            return restored
        }
        // Fallback: translate raw without placeholders if SentencePiece garbled a placeholder token.
        let fallback = try BergamotNative.translate(handle: handle, text: text)
        scheduleIdleUnload()
        return fallback
    }

    private func ensureLoaded(key: DirectionKey) throws -> UInt64 {
        if var existing = loaded[key] {
            useCounter += 1
            existing.lastUsedOrder = useCounter
            loaded[key] = existing
            return existing.handle
        }
        let resolved = try store.resolveDirection(languageCode: key.languageCode, enToXx: key.enToXx)
        while loaded.count >= maxLoadedModels {
            if let victim = loaded.min(by: { $0.value.lastUsedOrder < $1.value.lastUsedOrder })?.key,
                let removed = loaded.removeValue(forKey: victim)
            {
                BergamotNative.destroyModel(removed.handle)
            } else {
                break
            }
        }
        let handle = try BergamotNative.createModel(
            modelPath: resolved.modelPath,
            vocabPaths: resolved.vocabPaths,
            shortlistPath: resolved.shortlistPath,
            workspaceMB: workspaceMB
        )
        useCounter += 1
        loaded[key] = LoadedModel(handle: handle, resolved: resolved, lastUsedOrder: useCounter)
        return handle
    }

    private func scheduleIdleUnload() {
        idleTask?.cancel()
        let delay = idleUnloadDelay
        idleTask = Task { [weak self] in
            do {
                try await Task.sleep(for: delay)
            } catch {
                return
            }
            guard !Task.isCancelled else { return }
            await self?.evictAll()
        }
    }
}
