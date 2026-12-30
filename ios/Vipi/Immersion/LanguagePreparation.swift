import Foundation
import Observation
@preconcurrency import Translation

struct TranslationPair: Hashable, Sendable {
    let source: String
    let target: String
    var valid: Bool {
        source != target && LocalLanguageCatalog.codes.contains(source) && LocalLanguageCatalog.codes.contains(target)
    }
    var appleSource: Locale.Language { .init(identifier: LocalLanguageCatalog.appleIdentifier(source)) }
    var appleTarget: Locale.Language { .init(identifier: LocalLanguageCatalog.appleIdentifier(target)) }
}

enum LocalLanguageAvailability: Equatable { case checking, downloadable, installed, unsupported }
enum LocalTranslationProvider: Equatable { case apple, bergamot, unsupported }

/// A provider is chosen from actual pair support, never from a fixed shortlist.
/// Missing Apple models remain on Apple; unsupported pairs use Vipi's on-device Bergamot engine.
@MainActor enum LocalTranslationCapability {
    struct Resolution {
        let provider: LocalTranslationProvider
        let availability: LocalLanguageAvailability
    }
    static func resolve(_ pair: TranslationPair) async -> Resolution {
        guard pair.valid else { return .init(provider: .unsupported, availability: .unsupported) }
        let apple = await LanguageAvailability().status(from: pair.appleSource, to: pair.appleTarget)
        switch apple {
        case .installed: return .init(provider: .apple, availability: .installed)
        case .supported: return .init(provider: .apple, availability: .downloadable)
        case .unsupported: break
        @unknown default: break
        }
        guard SwahiliTranslation.supports(pair) else {
            return .init(provider: .unsupported, availability: .unsupported)
        }
        return .init(provider: .bergamot, availability: SwahiliTranslation.installed(pair) ? .installed : .downloadable)
    }
}

@MainActor @Observable final class LanguagePreparation {
    struct Request: Identifiable, Equatable {
        let id = UUID()
        let pair: TranslationPair
        let provider: LocalTranslationProvider
    }
    private(set) var pair: TranslationPair?
    private(set) var availability = LocalLanguageAvailability.checking
    private(set) var request: Request?
    private(set) var busy = false
    private(set) var prepared = false
    private(set) var provider = LocalTranslationProvider.unsupported
    private let nativePrepare: (@MainActor (TranslationPair) async throws -> Void)?
    private var preparationTask: Task<Void, Never>?
    var usesNativePresenter: Bool { nativePrepare == nil }
    private(set) var message: String?
    private var revision = UUID()
    private let status: @MainActor (TranslationPair) async -> LocalLanguageAvailability
    private let resolveProvider: @MainActor (TranslationPair) async -> LocalTranslationProvider

    private let remove: @MainActor (TranslationPair) async throws -> Void
    init(
        remove: @escaping @MainActor (TranslationPair) async throws -> Void = { pair in
            try await SwahiliTranslation.removeDownloads(pair)
        },
        status: @escaping @MainActor (TranslationPair) async -> LocalLanguageAvailability = LanguagePreparation
            .nativeStatus,
        resolveProvider: @escaping @MainActor (TranslationPair) async -> LocalTranslationProvider = {
            await LocalTranslationCapability.resolve($0).provider
        },
        nativePrepare: (@MainActor (TranslationPair) async throws -> Void)? = nil
    ) {
        self.status = status
        self.remove = remove
        self.nativePrepare = nativePrepare
        self.resolveProvider = resolveProvider
    }
    static func nativeStatus(_ pair: TranslationPair) async -> LocalLanguageAvailability {
        await LocalTranslationCapability.resolve(pair).availability
    }
    func refresh(_ pair: TranslationPair) async {
        guard !busy else { return }
        invalidate()
        self.pair = pair
        availability = .checking
        let active = revision
        let observed = pair.valid ? await status(pair) : .unsupported
        guard active == revision, !Task.isCancelled else { return }
        let resolved = pair.valid && nativePrepare == nil ? await resolveProvider(pair) : .unsupported
        guard active == revision, !Task.isCancelled else { return }
        provider = resolved
        availability = observed
    }
    /// Selecting a pair in onboarding is the download action. The same
    /// provider presenter remains mounted when the person leaves the page.
    func downloadSelectedPair(_ selected: TranslationPair) async {
        guard !Task.isCancelled else { return }
        if selected != pair { invalidate() }
        await refresh(selected)
        guard !Task.isCancelled, pair == selected else { return }
        SlangPackStore.shared.prefetchBestEffort(
            languages: [selected.source, selected.target, "en"],
            allowCellular: CellularDownloadPreference.isAllowed()
        )
        PronunciationPackStore.shared.prefetchBestEffort(allowCellular: CellularDownloadPreference.isAllowed())
        guard availability == .downloadable else { return }
        prepare()
    }

    var statusText: String {
        if busy {
            return request == nil
                ? String(localized: "Removing downloads…") : String(localized: "Preparing translation downloads…")
        }
        switch availability {
        case .checking: return String(localized: "Checking this device…")
        case .downloadable: return String(localized: "Translation needs a language download.")
        case .installed: return String(localized: "Languages downloaded")
        case .unsupported:
            return String(localized: "Translation isn’t supported for this language pair on this device.")
        }
    }

    func prepare() {
        guard !busy, !prepared, availability == .downloadable || availability == .installed, let pair, pair.valid else {
            return
        }
        message = nil
        prepared = false
        busy = true
        let active = Request(pair: pair, provider: provider)
        request = active
        SlangPackStore.shared.prefetchBestEffort(
            languages: [pair.source, pair.target, "en"],
            allowCellular: CellularDownloadPreference.isAllowed()
        )
        PronunciationPackStore.shared.prefetchBestEffort(allowCellular: CellularDownloadPreference.isAllowed())
        if let nativePrepare {
            preparationTask = Task { @MainActor [weak self] in
                do {
                    try await nativePrepare(pair)
                    try Task.checkCancellation()
                    self?.finish(active, availability: .installed, prepared: true)
                } catch {
                    self?.finish(
                        active, availability: .downloadable,
                        message: String(localized: "The download isn’t ready. Check your connection, then try again."))
                }
            }
        }
    }
    func finish(
        _ active: Request, availability observed: LocalLanguageAvailability, message: String? = nil,
        prepared: Bool = false
    ) {
        guard request?.id == active.id, pair == active.pair else { return }
        busy = false
        availability = observed
        self.message = message
        self.prepared = prepared
        // Keep the presenter alive while Apple's download sheet dismisses.
        // A finished request cannot run a second time.
    }
    func invalidate() {
        preparationTask?.cancel()
        preparationTask = nil
        revision = UUID()
        request = nil
        busy = false
        prepared = false
        message = nil
    }
    func removeDownloads() async {
        guard !busy, let pair, pair.valid, provider == .bergamot else { return }
        invalidate()
        busy = true
        let active = revision
        var failure: String?
        do { try await remove(pair) } catch is CancellationError {
            if active == revision { busy = false }
            return
        } catch { failure = String(localized: "These downloads couldn’t be removed. Please try again.") }
        guard active == revision, !Task.isCancelled else { return }
        let observed = await status(pair)
        guard active == revision, !Task.isCancelled else { return }
        availability = observed
        message = failure
        busy = false
    }
}
