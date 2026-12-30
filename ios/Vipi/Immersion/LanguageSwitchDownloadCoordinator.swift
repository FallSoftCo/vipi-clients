import SwiftUI
@preconcurrency import Translation

@MainActor @Observable final class LanguageSwitchDownloadCoordinator {
    private(set) var active: LanguagePreparation.Request?
    private(set) var downloadingNames: String?
    private(set) var errorMessage: String?
    var busy: Bool { active != nil || !queue.isEmpty }
    var onCompleted: (@MainActor () -> Void)?
    private var queue: [TranslationPair] = []
    private var prepareTask: Task<Void, Never>?
    private var revision = UUID()
    private let pronunciationStore: NativePronunciationStore
    private let allowCellularProvider: @MainActor () -> Bool

    init(
        pronunciationStore: NativePronunciationStore = .shared,
        allowCellularProvider: @escaping @MainActor () -> Bool = { CellularDownloadPreference.isAllowed() }
    ) {
        self.pronunciationStore = pronunciationStore
        self.allowCellularProvider = allowCellularProvider
    }

    func cancel() {
        prepareTask?.cancel()
        prepareTask = nil
        revision = UUID()
        queue.removeAll()
        active = nil
        downloadingNames = nil
        errorMessage = nil
    }

    /// Computes only the configured forward/reverse pairs for an explicit language switch.
    /// Never scans free-form chat history with CLD3/NL to auto-queue unsolicited third-party languages.
    static func pairsForConfiguredSwitch(
        languages: Set<String>, source: String, target: String
    ) -> [TranslationPair] {
        var candidates: [TranslationPair] = []
        let canonicalSource = LocalLanguageCatalog.canonicalCode(source)
        let canonicalTarget = LocalLanguageCatalog.canonicalCode(target)
        let direct = TranslationPair(source: canonicalSource, target: canonicalTarget)
        if direct.valid { candidates.append(direct) }
        let allowed = Set([canonicalSource]).union(languages.map(LocalLanguageCatalog.canonicalCode)).sorted()
        for lang in allowed where lang != canonicalTarget {
            let forward = TranslationPair(source: lang, target: canonicalTarget)
            if forward.valid && !candidates.contains(forward) { candidates.append(forward) }
            let reverse = TranslationPair(source: canonicalTarget, target: lang)
            if reverse.valid && !candidates.contains(reverse) { candidates.append(reverse) }
        }
        return candidates
    }

    /// Gates automatic missing-pair downloads strictly to the conversation's configured known/target pair.
    static func filterConfiguredPairs(
        _ pairs: [TranslationPair], source: String, target: String
    ) -> [TranslationPair] {
        let configured = Set([
            LocalLanguageCatalog.canonicalCode(source),
            LocalLanguageCatalog.canonicalCode(target)
        ])
        return pairs.filter { pair in
            pair.valid
                && configured.contains(LocalLanguageCatalog.canonicalCode(pair.source))
                && configured.contains(LocalLanguageCatalog.canonicalCode(pair.target))
        }
    }

    func request(
        languages: Set<String>, source: String, target: String, sampleTexts: [String] = [],
        allowCellular: Bool? = nil
    ) {
        _ = sampleTexts
        let resolvedAllowCellular = allowCellular ?? allowCellularProvider()
        _ = pronunciationStore.startCorePackDownload(for: target, allowCellular: resolvedAllowCellular)
        SlangPackStore.shared.prefetchBestEffort(
            languages: [source, target, "en"],
            allowCellular: resolvedAllowCellular
        )
        PronunciationPackStore.shared.prefetchBestEffort(allowCellular: resolvedAllowCellular)
        prepareTask?.cancel()
        let run = UUID()
        revision = run
        errorMessage = nil
        queue.removeAll()
        active = nil
        downloadingNames = nil
        let candidates = Self.pairsForConfiguredSwitch(languages: languages, source: source, target: target)
        prepareTask = Task { @MainActor [weak self] in
            guard let self else { return }
            guard !Task.isCancelled, self.revision == run else { return }
            await self.enqueuePairs(candidates, run: run)
        }
    }

    func request(pairs: [TranslationPair], allowCellular: Bool? = nil) {
        let resolvedAllowCellular = allowCellular ?? allowCellularProvider()
        if let firstValid = pairs.first(where: \.valid) {
            _ = pronunciationStore.startCorePackDownload(for: firstValid.target, allowCellular: resolvedAllowCellular)
            SlangPackStore.shared.prefetchBestEffort(
                languages: [firstValid.source, firstValid.target, "en"],
                allowCellular: resolvedAllowCellular
            )
            PronunciationPackStore.shared.prefetchBestEffort(allowCellular: resolvedAllowCellular)
        }
        prepareTask?.cancel()
        let run = UUID()
        revision = run
        errorMessage = nil
        queue.removeAll()
        active = nil
        downloadingNames = nil
        prepareTask = Task { @MainActor [weak self] in
            guard let self else { return }
            await self.enqueuePairs(pairs.filter(\.valid), run: run)
        }
    }

    private func enqueuePairs(_ candidates: [TranslationPair], run: UUID) async {
        var downloadable: [(TranslationPair, LocalTranslationProvider)] = []
        for pair in candidates {
            guard !Task.isCancelled, revision == run else { return }
            let resolved = await LocalTranslationCapability.resolve(pair)
            if resolved.availability == .downloadable {
                downloadable.append((pair, resolved.provider))
            }
        }
        guard !Task.isCancelled, revision == run else { return }
        guard !downloadable.isEmpty else {
            onCompleted?()
            return
        }
        downloadingNames =
            downloadable
            .flatMap { [$0.0.source, $0.0.target] }
            .reduce(into: [String]()) { if !$0.contains($1) { $0.append($1) } }
            .map { VipiLanguage.named($0).localizedName }
            .joined(separator: ", ")
        queue = Array(downloadable.dropFirst().map(\.0))
        if let first = downloadable.first {
            active = .init(pair: first.0, provider: first.1)
        }
    }

    func finish(_ completed: LanguagePreparation.Request, error: String?) {
        guard active?.id == completed.id else { return }
        if let error { errorMessage = error }
        advanceQueue()
    }

    private func advanceQueue() {
        guard !queue.isEmpty else {
            active = nil
            downloadingNames = nil
            onCompleted?()
            return
        }
        let nextPair = queue.removeFirst()
        let run = revision
        Task { @MainActor [weak self] in
            guard let self, self.revision == run else { return }
            let resolved = await LocalTranslationCapability.resolve(nextPair)
            guard self.revision == run else { return }
            if resolved.availability == .downloadable {
                self.active = .init(pair: nextPair, provider: resolved.provider)
            } else {
                self.advanceQueue()
            }
        }
    }
}

struct LanguageSwitchDownloadHost: View {
    let coordinator: LanguageSwitchDownloadCoordinator
    private var visible: Bool { coordinator.busy || coordinator.errorMessage != nil }

    var body: some View {
        ZStack {
            if visible {
                VStack(spacing: 4) {
                    if let names = coordinator.downloadingNames, coordinator.busy {
                        HStack(spacing: 8) {
                            ProgressView().controlSize(.small)
                            Text("Downloading \(names)…")
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                        .padding(.vertical, 4)
                    }
                    if let error = coordinator.errorMessage {
                        Text(error)
                            .font(.caption)
                            .foregroundStyle(VipiDesign.destructiveText)
                            .padding(.vertical, 2)
                    }
                    if let request = coordinator.active {
                        LanguageSwitchStepTask(request: request, coordinator: coordinator).id(request.id)
                    }
                }
                .vipiBannerTransition()
            }
        }
        .vipiBannerAnimation(isPresented: visible, value: visible)
    }
}

private struct LanguageSwitchStepTask: View {
    let request: LanguagePreparation.Request
    let coordinator: LanguageSwitchDownloadCoordinator
    @State private var submitted = false
    var body: some View {
        if request.provider == .bergamot {
            Color.clear.frame(height: 0).accessibilityHidden(true).task {
                guard !submitted else { return }
                submitted = true
                do {
                    let translator = try SwahiliTranslation(pair: request.pair)
                    try await translator.prepare()
                    coordinator.finish(request, error: nil)
                } catch {
                    coordinator.finish(
                        request,
                        error: String(localized: "The download isn’t ready. Check your connection, then try again."))
                }
            }
        } else if request.provider == .apple {
            Color.clear.frame(height: 0).accessibilityHidden(true)
                .translationTask(source: request.pair.appleSource, target: request.pair.appleTarget) { session in
                    guard !submitted else { return }
                    submitted = true
                    do {
                        try await session.prepareTranslation()
                        coordinator.finish(request, error: nil)
                    } catch is CancellationError {
                        coordinator.finish(request, error: nil)
                    } catch {
                        coordinator.finish(
                            request,
                            error: String(localized: "The download isn’t ready. Check your connection, then try again.")
                        )
                    }
                }
        } else {
            Color.clear.frame(height: 0).accessibilityHidden(true).task {
                guard !submitted else { return }
                submitted = true
                coordinator.finish(request, error: nil)
            }
        }
    }
}
