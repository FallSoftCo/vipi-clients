import Foundation
import NaturalLanguage
import Observation
import os
@preconcurrency import Translation
import UIKit
import VipiCore

/// Serial off-`@MainActor` writer for derivative translation cache commits so
/// `saveTranslation` / `seedOutgoingTranslation` never block frame rendering and
/// cancel safely on `ConversationImmersion.close()`.
actor ImmersionCacheWriter {
    private let closed = OSAllocatedUnfairLock(initialState: false)
    private let paused = OSAllocatedUnfairLock(initialState: false)
    private let sessionBackgroundGate = OSAllocatedUnfairLock<VaultBackgroundGate?>(initialState: nil)

    nonisolated var isClosed: Bool {
        closed.withLock { $0 }
    }

    nonisolated var isPaused: Bool {
        paused.withLock { $0 }
    }

    nonisolated var currentSessionBackgroundGate: VaultBackgroundGate? {
        sessionBackgroundGate.withLock { $0 }
    }

    nonisolated var isPausedOrBackgrounded: Bool {
        paused.withLock { $0 } || (sessionBackgroundGate.withLock { $0 }?.isInBackground ?? false)
    }

    nonisolated var shouldAbort: Bool {
        isClosed || isPausedOrBackgrounded
    }

    nonisolated func setPaused(_ value: Bool) {
        paused.withLock { $0 = value }
    }

    nonisolated func attachSessionBackgroundGate(_ gate: VaultBackgroundGate?) {
        sessionBackgroundGate.withLock { $0 = gate }
    }

    nonisolated func invalidate() {
        closed.withLock { $0 = true }
    }

    func run<T: Sendable>(_ operation: @Sendable () -> T) -> T? {
        guard !shouldAbort else { return nil }
        return operation()
    }
}

struct ChatMessageArrival {
    let id: String
    let peer: UUID?
    let load: @MainActor () -> String?
    init(id: String, peer: UUID? = nil, load: @escaping @MainActor () -> String?) {
        self.id = id
        self.peer = peer
        self.load = load
    }
    /// Bounded visible/test demand. Durable production arrivals use weak-vault
    /// loaders, so a queued account backlog never retains message bodies.
    init(id: String, text: String, peer: UUID? = nil) { self.init(id: id, peer: peer, load: { text }) }
}

/// Internal SDK boundary shared by onboarding and conversations. Qualification
/// may supply controlled SDK responses; the Release app constructs native defaults.
@MainActor final class MessageTranslationServices {
    let status: (TranslationPair) async -> LocalLanguageAvailability
    let translate: ((String, TranslationPair) async throws -> String)?
    let prepare: (@MainActor (TranslationPair) async throws -> Void)?
    init(
        status: @escaping (TranslationPair) async -> LocalLanguageAvailability = {
            await LanguagePreparation.nativeStatus($0)
        },
        translate: ((String, TranslationPair) async throws -> String)? = nil,
        prepare: (@MainActor (TranslationPair) async throws -> Void)? = nil
    ) {
        self.status = status
        self.translate = translate
        self.prepare = prepare
    }
    func makeOwner() -> ConversationImmersion {
        ConversationImmersion(modelStatus: status, nativeTranslation: translate)
    }
    func makePreparation() -> LanguagePreparation {
        LanguagePreparation(status: { pair in await self.status(pair) }, nativePrepare: prepare)
    }
}

/// Ownership: Per-conversation on-device immersion coordinator owning translation
/// requests, encrypted vault caching, resident memory budgets, and reading guides.
/// Threading: `@MainActor @Observable`; serializes incremental vocabulary progression
/// via `progressionTail`, bounds in-flight translation tasks by `epoch`, and offloads
/// reading generation to `FullReadingCache`.
/// Security: Treats translations as derivative display state only; never mutates
/// authoritative encrypted chat records and evicts/forgets cached keys on deletion.
@MainActor @Observable final class ConversationImmersion {
    struct Request: Identifiable {
        let id: UUID
        let text: String
        let pair: TranslationPair
        let epoch: UUID
        var priority: Bool = false
    }
    struct TranslationOutcome: Sendable, Equatable {
        let localTranslationCalls: Int
        let cacheHit: Bool
        init(localTranslationCalls: Int, cacheHit: Bool = false) {
            self.localTranslationCalls = localTranslationCalls
            self.cacheHit = cacheHit
        }
    }
    enum Phase: Equatable { case translating, ready, needsDownload, unsupported, failed, timedOut, quotaPaused }
    enum ProviderError: Error, Equatable {
        case unavailable, timedOut, cancelled, modelNotReady, unsupported, preparation
    }
    var request: Request?
    var activeSessionPair: TranslationPair?
    var availability = LocalLanguageAvailability.checking
    var revision = 0
    var pair = TranslationPair(source: "en", target: "es")
    var mode = ImmersionMode.incremental
    var lastOutcome: TranslationOutcome?
    var epoch = UUID()
    var otherModeGeneration: UUID?
    var displayGeneration = UUID()
    var closed = false
    #if DEBUG
    // Read-only identity/task capture for the explicitly owned root fixture.
    // Retain the real Tasks before close clears its registry; never create work here.
    var pendingPairQualificationClosed: Bool { closed }
    var pendingPairQualificationTasks: [(ImmersionRequestIdentity, Task<FullMessageTranslation?, Never>)] {
        inFlight.map { ($0.key, $0.value.1) }
    }
    #endif
    var inputLanguages: [String: String] = [:]
    @ObservationIgnored var loadedInputLanguageKeys = Set<String>()
    @ObservationIgnored var loadedInputLanguageMessageIDs = Set<String>()
    @ObservationIgnored var loadedInputLanguagePair: TranslationPair?
    var translations: [ImmersionRequestIdentity: FullMessageTranslation] = [:]
    var linkTitles: [ImmersionRequestIdentity: FullMessageTranslation] = [:]
    var encounteredEntries: [SpacedExposureStore.Entry] = []
    @ObservationIgnored var exposureClock: @MainActor () -> TimeInterval = { Date().timeIntervalSince1970 }
    @ObservationIgnored weak var cacheVault: MessageVault?
    @ObservationIgnored weak var quotaCoordinator: ImmersionQuotaCoordinator?
    @ObservationIgnored var quotaUnlockObserverID: UUID?
    @ObservationIgnored var checkoutHostTarget: ImmersionQuotaCoordinator.CheckoutHostTarget = .root
    @ObservationIgnored var quotaExemptExistingMessageIDs = Set<String>()
    @ObservationIgnored var quotaReservedMessageIDs = Set<String>()
    @ObservationIgnored var cacheWriter = ImmersionCacheWriter()
    @ObservationIgnored var cacheWriteTail: (id: UUID, task: Task<Void, Never>)?

    func trackCacheWrite(_ task: Task<Void, Never>) {
        let id = UUID()
        let previous = cacheWriteTail?.task
        let chained = Task {
            await previous?.value
            await task.value
        }
        cacheWriteTail = (id, chained)
    }

    func flushPendingCacheWrites() async {
        while let current = cacheWriteTail {
            await current.task.value
            if cacheWriteTail?.id == current.id {
                cacheWriteTail = nil
                break
            }
        }
    }
    let introducedWords = IntroducedWords()
    @ObservationIgnored var progressionTail: Task<Void, Never>?
    typealias MessagePlan = MessageTranslationCache.MessagePlan
    @ObservationIgnored var transientPlans: [String: MessagePlan] = [:]
    @ObservationIgnored var residentOrder: [ImmersionRequestIdentity] = []
    @ObservationIgnored var residentCosts: [ImmersionRequestIdentity: Int] = [:]
    let memoryCacheLimit: Int
    let memoryCacheByteLimit: Int
    @ObservationIgnored var visibleTranslations: [ImmersionRequestIdentity: Int] = [:]
    var phases: [ImmersionRequestIdentity: Phase] = [:]
    var missingPairs: [TranslationPair] = []
    var requiredPairs: [ImmersionRequestIdentity: TranslationPair] = [:]
    @ObservationIgnored var inFlight: [ImmersionRequestIdentity: (UUID, Task<FullMessageTranslation?, Never>)] = [:]
    @ObservationIgnored var pending: [Request] = []
    @ObservationIgnored var replies: [UUID: CheckedContinuation<String?, Never>] = [:]
    @ObservationIgnored var requestWaiters:
        [UUID: (pair: TranslationPair, continuation: CheckedContinuation<Request?, Never>)] = [:]
    @ObservationIgnored var deadlines: [UUID: Task<Void, Never>] = [:]
    @ObservationIgnored var requestTimeouts: [UUID: Duration] = [:]
    struct WarmWork {
        let id: String
        let load: @MainActor () -> String?
    }
    @ObservationIgnored var warmQueue: [WarmWork] = []
    @ObservationIgnored var warmKnown = Set<String>()
    @ObservationIgnored var warmTask: Task<Void, Never>?
    @ObservationIgnored var warmTaskToken: UUID?
    @ObservationIgnored var timedOutRequests = Set<UUID>()
    @ObservationIgnored var providerFailures: [UUID: ProviderError] = [:]
    let identify: (String) async throws -> String?
    let customIdentify: Bool
    let nativeTranslation: ((String, TranslationPair) async throws -> String)?
    let modelStatus: (TranslationPair) async -> LocalLanguageAvailability
    let fullTranslationTimeout: Duration
    @ObservationIgnored var isForegroundActive: @MainActor () -> Bool
    let readings: FullReadingCache
    var readingRevision = 0
    var readingTasks: [ImmersionRequestIdentity: (UUID, Task<Void, Never>)] = [:]
    @ObservationIgnored var swahili: [String: SwahiliTranslation] = [:]
    @ObservationIgnored var foregroundRetryExhausted: Set<ImmersionRequestIdentity> = []

    private final class WeakInstance {
        weak var value: ConversationImmersion?
        init(_ value: ConversationImmersion) { self.value = value }
    }
    private static var activeInstances: [ObjectIdentifier: WeakInstance] = [:]

    private static func registerActive(_ instance: ConversationImmersion) {
        if activeInstances.count > 32 {
            activeInstances = activeInstances.filter { $0.value.value != nil }
        }
        activeInstances[ObjectIdentifier(instance)] = WeakInstance(instance)
    }

    static func evictActiveMemoryCaches() {
        var live: [ObjectIdentifier: WeakInstance] = [:]
        for (id, ref) in activeInstances {
            guard let instance = ref.value else { continue }
            live[id] = ref
            instance.handleMemoryWarning()
        }
        activeInstances = live
    }

    init(
        modelStatus: @escaping (TranslationPair) async -> LocalLanguageAvailability = {
            await LanguagePreparation.nativeStatus($0)
        },
        fullTranslationTimeout: Duration = .seconds(30),
        memoryCacheLimit: Int = 128,
        memoryCacheByteLimit: Int = FullMessageBudget.residentBytes,
        identify: ((String) async throws -> String?)? = nil,
        nativeTranslation: ((String, TranslationPair) async throws -> String)? = nil,
        fullReadingProducer: @escaping FullReadingCache.Producer = {
            FullSentenceReadings.resolveDetailed($0, language: $1)
        },
        isForegroundActive: (@MainActor () -> Bool)? = nil
    ) {
        precondition(fullTranslationTimeout > .zero && fullTranslationTimeout <= .seconds(30))
        precondition(memoryCacheLimit > 0 && memoryCacheByteLimit > 0)
        self.memoryCacheLimit = memoryCacheLimit
        self.memoryCacheByteLimit = memoryCacheByteLimit
        self.modelStatus = modelStatus
        self.fullTranslationTimeout = fullTranslationTimeout
        self.customIdentify = identify != nil
        self.identify = identify ?? { try await MessageLanguage().identify($0) }
        self.nativeTranslation = nativeTranslation
        self.isForegroundActive = isForegroundActive ?? { UIApplication.shared.applicationState == .active }
        readings = FullReadingCache(policy: FullSentenceReadings.policy, producer: fullReadingProducer)
        Self.registerActive(self)
    }
    func identity(messageID: String, text: String) -> ImmersionRequestIdentity {
        .init(
            messageID: messageID, text: text, source: pair.source, target: pair.target,
            inputLanguage: resolvedInputLanguageOverride(for: messageID), generation: epoch)
    }
    /// Pure in-memory identity lookup safe to call from SwiftUI `View.body` (never reads `MessageVault`).
    func memoryIdentity(messageID: String, text: String) -> ImmersionRequestIdentity {
        .init(
            messageID: messageID, text: text, source: pair.source, target: pair.target,
            inputLanguage: inputLanguages[messageID], generation: epoch)
    }
    func selectInputLanguage(_ language: String?, for id: String) {
        guard !closed, language == nil || [pair.source, pair.target].contains(language!),
            resolvedInputLanguageOverride(for: id) != language
        else { return }
        inputLanguages[id] = language
        saveInputLanguageOverride(language, for: id)
        invalidateMessage(id)
        revision += 1
    }
    func toggleInputLanguage(for identity: ImmersionRequestIdentity) {
        guard !closed else { return }
        let current =
            translations[identity]?.inputLanguage ?? resolvedInputLanguageOverride(for: identity.messageID)
            ?? identity.inputLanguage ?? pair.source
        let next = current == pair.source ? pair.target : pair.source
        selectInputLanguage(next, for: identity.messageID)
    }
    func invalidateMessage(_ id: String) {
        for key in inFlight.keys where key.messageID == id {
            inFlight.removeValue(forKey: key)?.1.cancel()
        }
        for key in readingTasks.keys where key.messageID == id {
            readingTasks.removeValue(forKey: key)?.1.cancel()
        }
        for key in phases.keys where key.messageID == id {
            phases.removeValue(forKey: key)
            requiredPairs.removeValue(forKey: key)
        }
        warmQueue.removeAll { $0.id == id }
        warmKnown.remove(id)
    }
    func translation(for identity: ImmersionRequestIdentity) -> FullMessageTranslation? {
        guard !closed, identity == self.identity(messageID: identity.messageID, text: identity.text) else { return nil }
        return translations[identity]
    }
    func withGeneration(_ key: ImmersionRequestIdentity, _ generation: UUID) -> ImmersionRequestIdentity {
        .init(
            messageID: key.messageID, text: key.text, source: key.source, target: key.target,
            inputLanguage: key.inputLanguage, generation: generation)
    }
    func previousModeTranslation(for key: ImmersionRequestIdentity) -> FullMessageTranslation? {
        guard key.generation == epoch, let otherModeGeneration else { return nil }
        return translations[withGeneration(key, otherModeGeneration)]
    }
    func phase(for identity: ImmersionRequestIdentity) -> Phase { phases[identity] ?? .translating }
    func requiredPair(for identity: ImmersionRequestIdentity) -> TranslationPair { requiredPairs[identity] ?? pair }
    func cached(_ text: String, messageID: String? = nil) -> ImmersionPresentation? {
        cachedTranslation(text, messageID: messageID)?.presentation
    }
    /// Pure in-memory lookup safe to invoke during `View.body` evaluation (never reads `MessageVault`).
    func cachedTranslation(_ text: String, messageID: String? = nil) -> FullMessageTranslation? {
        guard !closed else { return nil }
        return translations[memoryIdentity(messageID: messageID ?? "anonymous", text: text)]
    }
    func configure(pair: TranslationPair, mode: ImmersionMode = .incremental) async {
        if !closed, self.pair == pair {
            guard self.mode != mode else { return }
            // Cancel stale provider/audio consumers, retaining the vocabulary and
            // immutable message plans. Full-message display never advances them.
            invalidateOutstanding(switchingMode: true)
            progressionTail = nil
        } else {
            let previousVault = cacheVault
            let previousGate = cacheWriter.currentSessionBackgroundGate
            let wasPaused = cacheWriter.isPaused
            close()
            // Replace the invalidated writer so pair changes never strand `shouldAbort == true`,
            // while preserving active background-lock state and any attached vault.
            let nextWriter = ImmersionCacheWriter()
            nextWriter.attachSessionBackgroundGate(previousGate)
            if wasPaused { nextWriter.setPaused(true) }
            cacheWriter = nextWriter
            closed = false
            self.pair = pair
            Self.registerActive(self)
            if let previousVault { attachCache(previousVault) }
        }
        self.mode = mode
        availability = .checking
        revision += 1
    }
    func isActiveIdentity(_ identity: ImmersionRequestIdentity, active: UUID) -> Bool {
        !closed && !cacheWriter.shouldAbort && active == epoch && !Task.isCancelled
            && identity == self.identity(messageID: identity.messageID, text: identity.text)
    }

    func attachBackgroundGate(_ gate: VaultBackgroundGate) {
        cacheWriter.attachSessionBackgroundGate(gate)
    }

    func pauseForBackground() {
        guard !closed else { return }
        cacheWriter.setPaused(true)
        warmTask?.cancel()
        warmTask = nil
        warmTaskToken = nil
        for entry in inFlight.values { entry.1.cancel() }
        inFlight.removeAll()
        progressionTail = nil
        for entry in readingTasks.values { entry.1.cancel() }
        readingTasks.removeAll()
        for task in deadlines.values { task.cancel() }
        deadlines.removeAll()
    }

    func resumeForegroundTranslations() {
        guard !closed else { return }
        cacheWriter.setPaused(false)
        if let active = request {
            armDeadline(for: active)
        }
        var cleared = false
        for (identity, phase) in phases where phase == .timedOut {
            foregroundRetryExhausted.remove(identity)
            phases.removeValue(forKey: identity)
            cleared = true
        }
        if cleared { revision += 1 }
        if !warmQueue.isEmpty && !cacheWriter.isPausedOrBackgrounded {
            startWarming()
        }
    }

    func retryTransientTimeouts() {
        guard !closed else { return }
        var cleared = false
        for (identity, phase) in phases where phase == .timedOut {
            guard !foregroundRetryExhausted.contains(identity) else { continue }
            foregroundRetryExhausted.insert(identity)
            phases.removeValue(forKey: identity)
            cleared = true
        }
        if cleared { revision += 1 }
    }

    func refreshAvailability() async {
        let active = epoch, value = await modelStatus(pair)
        guard !closed, active == epoch, !Task.isCancelled else { return }
        availability = value
        if value == .installed {
            missingPairs.removeAll { $0 == pair }
        }
        var refreshedMissing: [TranslationPair] = []
        for missing in missingPairs where await modelStatus(missing) != .installed {
            refreshedMissing.append(missing)
        }
        guard !closed, active == epoch, !Task.isCancelled else { return }
        missingPairs = refreshedMissing
        for (identity, phase) in phases where phase == .needsDownload || phase == .unsupported || phase == .timedOut {
            if phase == .timedOut {
                foregroundRetryExhausted.remove(identity)
                phases.removeValue(forKey: identity)
                continue
            }
            let needed = requiredPairs[identity] ?? pair
            if !refreshedMissing.contains(needed) {
                phases.removeValue(forKey: identity)
            }
        }
        revision += 1
    }
    func retry(_ identity: ImmersionRequestIdentity) {
        guard !closed, identity == self.identity(messageID: identity.messageID, text: identity.text) else { return }
        if phases[identity] == .quotaPaused {
            handleExplicitPausedTap(identity)
            return
        }
        foregroundRetryExhausted.remove(identity)
        inFlight.removeValue(forKey: identity)?.1.cancel()
        phases.removeValue(forKey: identity)
        if let vault = cacheVault, !cacheWriter.shouldAbort {
            let writer = cacheWriter
            try? vault.transaction(shouldAbort: { writer.shouldAbort }) {
                try vault.remove("full-message-translation-failure", durableKey(identity))
            }
        }
        revision += 1
    }
    func reloadEncounteredVocab() {
        guard !closed, let vault = cacheVault else {
            encounteredEntries = []
            return
        }
        guard !cacheWriter.shouldAbort else { return }
        let writer = cacheWriter
        encounteredEntries = SpacedExposureStore.loadAll(vault, shouldAbort: { writer.shouldAbort })
    }

    func reloadEncounteredVocabAsync() async {
        guard !closed, let vault = cacheVault else {
            encounteredEntries = []
            return
        }
        guard !cacheWriter.shouldAbort else { return }
        let writer = cacheWriter
        let loaded = await Task.detached(priority: .userInitiated) {
            await writer.run {
                guard !writer.shouldAbort else { return nil as [SpacedExposureStore.Entry]? }
                return try? vault.readTransaction(shouldAbort: { writer.shouldAbort }) {
                    try SpacedExposureStore.loadAllInTransaction(vault)
                }
            } ?? nil
        }.value
        guard !closed, !cacheWriter.shouldAbort, cacheVault === vault, let loaded else { return }
        encounteredEntries = loaded
    }

    func spacedCandidateBoosts(source: String, target: String) -> [String: Double] {
        SpacedExposureStore.spacedBoosts(
            entries: encounteredEntries,
            sourceLanguage: source,
            targetLanguage: target,
            now: exposureClock()
        )
    }

    func wordsReadyToProduce(limit: Int = 8) -> [SpacedExposureStore.Entry] {
        SpacedExposureStore.wordsReadyToProduce(
            entries: encounteredEntries,
            targetLanguage: pair.target,
            limit: limit
        )
    }

    /// Persists active target-language production (sent message, teleprompter voice note, or
    /// prosody shadowing) off-`@MainActor` in the encrypted `MessageVault` without touching quota.
    func recordProducedOutgoing(text: String, provenanceID: String) {
        guard !closed, pair.valid, let vault = cacheVault else { return }
        let writer = cacheWriter
        guard !writer.shouldAbort else { return }
        let targetLang = pair.target
        let now = exposureClock()
        let writeTask = Task.detached(priority: .utility) { [weak self] in
            guard !writer.shouldAbort else { return }
            let wrote =
                await writer.run { () -> Bool in
                    guard !writer.shouldAbort else { return false }
                    do {
                        try vault.transaction(shouldAbort: { writer.shouldAbort }) {
                            try SpacedExposureStore.recordProducedWordsInTransaction(
                                vault,
                                targetLanguage: targetLang,
                                text: text,
                                provenanceID: provenanceID,
                                now: now
                            )
                        }
                        return true
                    } catch {
                        return false
                    }
                } == true
            if wrote {
                await MainActor.run { [weak self] in
                    guard let self, !self.closed, !writer.shouldAbort else { return }
                    Task { @MainActor [weak self] in
                        await self?.reloadEncounteredVocabAsync()
                    }
                }
            }
        }
        trackCacheWrite(writeTask)
    }

    func familiarWordIDs(for value: FullMessageTranslation) -> Set<Int> {
        guard let words = value.words, !words.isEmpty, !encounteredEntries.isEmpty else { return [] }
        let counts = SpacedExposureStore.familiarityCounts(
            entries: encounteredEntries,
            targetLanguage: value.practiceLanguage
        )
        guard !counts.isEmpty else { return [] }
        let spans = value.presentation.spans
        var ids = Set<Int>()
        for (index, word) in words.enumerated() where index < spans.count {
            let lemma = SpacedExposureStore.normalizedLemma(word.target, language: value.practiceLanguage)
            if SpacedExposureScorer.shouldSoftenHighlight(count: counts[lemma] ?? 0) {
                ids.insert(spans[index].id)
            }
        }
        return ids
    }

    func readingsGraduated(for value: FullMessageTranslation) -> Bool {
        guard value.readingState?.status == .available, value.practiceReading != nil,
            !encounteredEntries.isEmpty
        else { return false }
        let counts = SpacedExposureStore.familiarityCounts(
            entries: encounteredEntries,
            targetLanguage: value.practiceLanguage
        )
        guard !counts.isEmpty else { return false }
        if let words = value.words {
            let readingWords = words.filter { $0.reading != nil && $0.reading != $0.target }
            guard !readingWords.isEmpty else { return false }
            return readingWords.allSatisfy { word in
                let lemma = SpacedExposureStore.normalizedLemma(word.target, language: value.practiceLanguage)
                return SpacedExposureScorer.shouldGraduateReading(count: counts[lemma] ?? 0)
            }
        }
        let tokenizer = NLTokenizer(unit: .word)
        tokenizer.string = value.practiceText
        tokenizer.setLanguage(NLLanguage(rawValue: value.practiceLanguage))
        var tokens: [String] = []
        tokenizer.enumerateTokens(in: value.practiceText.startIndex..<value.practiceText.endIndex) { range, _ in
            let token = String(value.practiceText[range])
            if token.unicodeScalars.contains(where: CharacterSet.letters.contains) {
                tokens.append(token)
            }
            return true
        }
        guard !tokens.isEmpty else { return false }
        return tokens.allSatisfy { token in
            let lemma = SpacedExposureStore.normalizedLemma(token, language: value.practiceLanguage)
            return SpacedExposureScorer.shouldGraduateReading(count: counts[lemma] ?? 0)
        }
    }

    func close() {
        Self.activeInstances.removeValue(forKey: ObjectIdentifier(self))
        releaseAllPendingQuotaReservations()
        detachQuotaCoordinator()
        quotaExemptExistingMessageIDs.removeAll()
        cacheWriter.invalidate()
        cacheWriteTail = nil
        introducedWords.close()
        transientPlans.removeAll()
        linkTitles.removeAll()
        encounteredEntries.removeAll()
        progressionTail = nil
        cacheVault = nil
        closed = true
        invalidateOutstanding()
        inputLanguages.removeAll()
        loadedInputLanguageKeys.removeAll()
        loadedInputLanguageMessageIDs.removeAll()
        loadedInputLanguagePair = nil
        swahili.removeAll()
        lastOutcome = nil
        revision += 1
    }
}
