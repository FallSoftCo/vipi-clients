import Foundation
import CryptoKit
import NaturalLanguage
import SwiftUI
@preconcurrency import Translation
import VipiCore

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

/// Every immutable chat message introduces at most one new translated word.
/// Model output is derivative display state; encrypted stored text is never rewritten.
@MainActor @Observable final class ConversationImmersion {
    struct Request: Identifiable {
        let id: UUID
        let text: String
        let pair: TranslationPair
        let epoch: UUID
        var priority: Bool = false
    }
    enum Phase: Equatable { case translating, ready, needsDownload, unsupported, failed, timedOut }
    enum ProviderError: Error, Equatable {
        case unavailable, timedOut, cancelled, modelNotReady, unsupported, preparation
    }
    private(set) var request: Request?
    private(set) var availability = LocalLanguageAvailability.checking
    private(set) var revision = 0
    private(set) var pair = TranslationPair(source: "en", target: "es")
    private(set) var mode = ImmersionMode.incremental
    private(set) var lastOutcome: LookupFirstOutcome?
    // Retained native diagnostic field: no lexical preparation runs in this path.
    var lexicalPreparation: String { "native words; no dictionary" }
    private var epoch = UUID()
    private var otherModeGeneration: UUID?
    private(set) var displayGeneration = UUID()
    private var closed = false
    #if DEBUG
    // Read-only identity/task capture for the explicitly owned root fixture.
    // Retain the real Tasks before close clears its registry; never create work here.
    var pendingPairQualificationClosed: Bool { closed }
    var pendingPairQualificationTasks: [(ImmersionRequestIdentity, Task<FullMessageTranslation?, Never>)] {
        inFlight.map { ($0.key, $0.value.1) }
    }
    #endif
    private var inputLanguages: [String: String] = [:]
    private var loadedInputLanguageKeys = Set<String>()
    private var translations: [ImmersionRequestIdentity: FullMessageTranslation] = [:]
    private weak var cacheVault: MessageVault?
    private let introducedWords = IntroducedWords()
    private var progressionTail: Task<Void, Never>?
    private typealias MessagePlan = MessageTranslationCache.MessagePlan
    private var transientPlans: [String: MessagePlan] = [:]
    private func originalHash(_ identity: ImmersionRequestIdentity) -> String {
        SHA256.hash(data: Data(identity.text.utf8)).map { String(format: "%02x", $0) }.joined()
    }
    private func planPrefix(_ messageID: String) -> String {
        (cacheVault?.opaqueID(scope: "word-plan-message-v1", value: messageID) ?? messageID) + "/"
    }
    private func planKey(_ identity: ImmersionRequestIdentity) -> String {
        MessageTranslationCache.planKey(
            vault: cacheVault, messageID: identity.messageID, source: identity.source,
            target: identity.target, inputLanguage: identity.inputLanguage, originalHash: originalHash(identity))
    }
    private func savedPlan(_ identity: ImmersionRequestIdentity) throws -> MessagePlan? {
        let key = planKey(identity)
        let plan: MessagePlan?
        if let vault = cacheVault {
            plan = try vault.transaction {
                guard let bytes = try vault.get("message-word-plan", key) else { return nil }
                return try JSONDecoder().decode(MessagePlan.self, from: bytes)
            }
        } else {
            plan = transientPlans[key]
        }
        guard let plan else { return nil }
        guard plan.originalSHA256 == originalHash(identity), LocalLanguageCatalog.codes.contains(plan.input) else {
            throw MessageVault.Failure.invalidRecord
        }
        try plan.validate(original: identity.text, target: identity.target)
        return plan
    }
    private func commit(
        _ value: FullMessageTranslation, plan: MessagePlan, introduced: IntroducedWord?,
        identity: ImmersionRequestIdentity
    ) throws {
        guard let bytes = encodedTranslation(value, identity: identity) else {
            throw MessageVault.Failure.invalidRecord
        }
        if let vault = cacheVault {
            try vault.transaction {
                if let introduced { try introducedWords.commit(introduced) }
                try vault.put("message-word-plan", planKey(identity), JSONEncoder().encode(plan))
                try vault.put("full-message-translation", durableKey(identity), bytes)
                try vault.remove("full-message-translation-failure", durableKey(identity))
            }
        } else {
            if let introduced { try introducedWords.commit(introduced) }
            transientPlans[planKey(identity)] = plan
        }
    }
    private func compose(_ words: [WordReplacement], input: String, identity: ImmersionRequestIdentity)
        -> FullMessageTranslation
    {
        func text(reading: Bool) -> String {
            let result = NSMutableString(string: identity.text)
            for word in words.reversed() {
                result.replaceCharacters(
                    in: NSRange(location: word.start, length: word.length),
                    with: reading ? (word.reading ?? word.target) : word.target)
            }
            return result as String
        }
        let hasGuide = words.contains { $0.reading != nil }
        return FullMessageTranslation(
            original: identity.text, practiceText: text(reading: false), meaningText: identity.text,
            inputLanguage: input, practiceLanguage: identity.target, meaningLanguage: identity.source,
            practiceReading: hasGuide ? text(reading: true) : nil,
            readingState: .init(
                status: hasGuide ? .available : .notNeeded, failure: nil, policy: FullSentenceReadings.statePolicy),
            words: words)
    }
    private func rebuild(_ plan: MessagePlan, identity: ImmersionRequestIdentity) async throws -> FullMessageTranslation
    {
        if plan.input == identity.target {
            return await targetTranslation(for: identity, active: epoch, timeout: fullTranslationTimeout)
        }
        var known: [String: IntroducedWord] = [:]
        for span in plan.spans where known[span.key] == nil {
            guard let word = try introducedWords.word(source: plan.input, target: identity.target, key: span.key) else {
                throw MessageVault.Failure.invalidRecord
            }
            let resolved = await readings.resolveDetailed(text: word.translation, language: identity.target)
            let state = FullSentenceReadings.state(
                text: word.translation, language: identity.target, reading: resolved.value, failure: resolved.failure)
            guard state.status != .unavailable else { throw ProviderError.unavailable }
            known[span.key] = IntroducedWord(
                source: word.source, target: word.target, key: word.key,
                translation: word.translation, reading: state.status == .available ? resolved.value?.text : nil)
        }
        let words = try plan.spans.map { span -> WordReplacement in
            guard let word = known[span.key],
                let range = Range(NSRange(location: span.start, length: span.length), in: identity.text)
            else { throw MessageVault.Failure.invalidRecord }
            return WordReplacement(
                start: span.start, length: span.length, source: String(identity.text[range]), target: word.translation,
                reading: word.reading)
        }
        return compose(words, input: plan.input, identity: identity)
    }
    private struct CachedFailure: Codable {
        let policy: String
        let messageID: String
        let source: String
        let target: String
        let originalSHA256: String
        let phase: String
    }
    private func savedFailure(_ identity: ImmersionRequestIdentity) -> Phase? {
        guard let vault = cacheVault,
            let data = try? vault.transaction({
                try vault.get("full-message-translation-failure", durableKey(identity))
            }),
            let saved = try? JSONDecoder().decode(CachedFailure.self, from: data),
            saved.policy == cachePolicy, saved.messageID.utf8.elementsEqual(identity.messageID.utf8),
            saved.source == identity.source, saved.target == identity.target,
            saved.originalSHA256
                == SHA256.hash(data: Data(identity.text.utf8)).map({ String(format: "%02x", $0) }).joined()
        else { return nil }
        if saved.phase == "timedOut" {
            try? vault.transaction { try vault.remove("full-message-translation-failure", durableKey(identity)) }
            return nil
        }
        return saved.phase == "failed" ? .failed : nil
    }
    private func saveFailure(_ phase: Phase, identity: ImmersionRequestIdentity) {
        // Never durably poison timed-out messages across relaunches.
        guard let vault = cacheVault, phase == .failed,
            let data = try? JSONEncoder().encode(
                CachedFailure(
                    policy: cachePolicy, messageID: identity.messageID,
                    source: identity.source, target: identity.target,
                    originalSHA256: SHA256.hash(data: Data(identity.text.utf8)).map { String(format: "%02x", $0) }
                        .joined(),
                    phase: "failed"))
        else { return }
        try? vault.transaction { try vault.put("full-message-translation-failure", durableKey(identity), data) }
    }
    private var cachePolicy: String {
        MessageTranslationCache.policy(full: mode == .fullMessages, controlled: nativeTranslation != nil)
    }
    func attachCache(_ vault: MessageVault) {
        cacheVault = vault
        introducedWords.vault = vault
        loadedInputLanguageKeys.removeAll()
    }
    private func durableKey(_ identity: ImmersionRequestIdentity) -> String {
        MessageTranslationCache.key(
            policy: cachePolicy, messageID: identity.messageID, source: identity.source,
            target: identity.target, inputLanguage: identity.inputLanguage, text: identity.text)
    }
    private func inputLanguageKey(for messageID: String) -> String {
        let messageHash = SHA256.hash(data: Data(messageID.utf8)).map { String(format: "%02x", $0) }.joined()
        let pairHash = SHA256.hash(data: Data((pair.source + "\u{0}" + pair.target).utf8))
            .map { String(format: "%02x", $0) }.joined()
        return messageHash + "/" + pairHash
    }
    private func resolvedInputLanguageOverride(for messageID: String) -> String? {
        if let cached = inputLanguages[messageID] { return cached }
        let key = inputLanguageKey(for: messageID)
        guard !loadedInputLanguageKeys.contains(key), let vault = cacheVault else { return nil }
        loadedInputLanguageKeys.insert(key)
        guard
            let data = try? vault.transaction({ try vault.get("message-input-language", key) }),
            let code = String(data: data, encoding: .utf8),
            [pair.source, pair.target].contains(code)
        else { return nil }
        inputLanguages[messageID] = code
        return code
    }
    private func saveInputLanguageOverride(_ language: String?, for messageID: String) {
        let key = inputLanguageKey(for: messageID)
        loadedInputLanguageKeys.insert(key)
        guard let vault = cacheVault else { return }
        try? vault.transaction {
            if let language {
                try vault.put("message-input-language", key, Data(language.utf8))
            } else {
                try vault.remove("message-input-language", key)
            }
        }
    }
    /// Explicit conversation deletion removes every pair's derivative cache,
    /// and rejects late model completions for those immutable message IDs.
    func forget(messageIDs: Set<String>) throws {
        for key in inFlight.keys.filter({ messageIDs.contains($0.messageID) }) {
            inFlight.removeValue(forKey: key)?.1.cancel()
        }
        for key in readingTasks.keys.filter({ messageIDs.contains($0.messageID) }) {
            readingTasks.removeValue(forKey: key)?.1.cancel()
        }
        for key in phases.keys.filter({ messageIDs.contains($0.messageID) }) {
            translations.removeValue(forKey: key)
            phases.removeValue(forKey: key)
            requiredPairs.removeValue(forKey: key)
        }
        warmQueue.removeAll { messageIDs.contains($0.id) }
        warmKnown.subtract(messageIDs)
        for key in residentCosts.keys.filter({ messageIDs.contains($0.messageID) }) {
            residentCosts.removeValue(forKey: key)
        }
        residentOrder.removeAll { messageIDs.contains($0.messageID) }
        readings.removeAll()
        readingRevision += 1
        revision += 1
        for id in messageIDs {
            let prefix = planPrefix(id)
            transientPlans = transientPlans.filter { !$0.key.hasPrefix(prefix) }
        }
        if let vault = cacheVault {
            try vault.transaction {
                for id in messageIDs {
                    while true {
                        let keys = try vault.pageIDs(
                            "message-word-plan", prefix: planPrefix(id), before: nil, limit: 100)
                        for key in keys { try vault.remove("message-word-plan", key) }
                        if keys.count < 100 { break }
                    }
                    let prefix = SHA256.hash(data: Data(id.utf8)).map { String(format: "%02x", $0) }.joined() + "/"
                    for namespace in [
                        "full-message-translation", "full-message-translation-failure", "message-input-language"
                    ] {
                        while true {
                            let keys = try vault.pageIDs(namespace, prefix: prefix, before: nil, limit: 100)
                            for key in keys { try vault.remove(namespace, key) }
                            if keys.count < 100 { break }
                        }
                    }
                }
            }
        }
    }
    private func savedTranslation(_ identity: ImmersionRequestIdentity) -> FullMessageTranslation? {
        guard (mode == .fullMessages || (try? savedPlan(identity)) != nil), let vault = cacheVault,
            let bytes = try? vault.transaction({ try vault.get("full-message-translation", durableKey(identity)) }),
            let saved = try? JSONDecoder().decode(MessageTranslationCache.Record.self, from: bytes),
            saved.policy == cachePolicy, saved.messageID.utf8.elementsEqual(identity.messageID.utf8),
            saved.source == identity.source, saved.target == identity.target,
            saved.value.original.utf8.elementsEqual(identity.text.utf8),
            saved.value.practiceLanguage == identity.target, saved.value.meaningLanguage == identity.source,
            !saved.value.practiceText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            !saved.value.meaningText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            bytes.count <= FullMessageBudget.recordBytes
        else { return nil }
        return saved.value
    }
    private func encodedTranslation(_ value: FullMessageTranslation, identity: ImmersionRequestIdentity) -> Data? {
        guard
            let bytes = try? JSONEncoder().encode(
                MessageTranslationCache.Record(
                    policy: cachePolicy, messageID: identity.messageID, source: identity.source,
                    target: identity.target, value: value)),
            bytes.count <= FullMessageBudget.recordBytes
        else { return nil }
        return bytes
    }
    private func saveTranslation(_ value: FullMessageTranslation, identity: ImmersionRequestIdentity) {
        guard let vault = cacheVault, let bytes = encodedTranslation(value, identity: identity) else { return }
        // Derivative cache failure cannot replace or erase the committed message.
        try? vault.transaction {
            try vault.put("full-message-translation", durableKey(identity), bytes)
            try vault.remove("full-message-translation-failure", durableKey(identity))
        }
    }
    private var residentOrder: [ImmersionRequestIdentity] = []
    private var residentCosts: [ImmersionRequestIdentity: Int] = [:]
    private let memoryCacheLimit: Int
    private let memoryCacheByteLimit: Int
    private var visibleTranslations: [ImmersionRequestIdentity: Int] = [:]
    var memoryCacheCount: Int { translations.count }
    var residentStateCount: Int { residentCosts.count }
    var residentMemoryBytes: Int { residentCosts.values.reduce(0, +) }
    private func touchResident(_ identity: ImmersionRequestIdentity) {
        let value = translations[identity]
        residentCosts[identity] =
            identity.text.utf8.count + identity.messageID.utf8.count + 128
            + (value?.practiceText.utf8.count ?? 0) + (value?.meaningText.utf8.count ?? 0)
            + (value?.practiceReading?.utf8.count ?? 0)
        residentOrder.removeAll { $0 == identity }
        residentOrder.append(identity)
        trimMemoryCache()
    }
    func retainVisible(_ identity: ImmersionRequestIdentity) {
        guard !closed, identity == self.identity(messageID: identity.messageID, text: identity.text) else { return }
        visibleTranslations[identity, default: 0] += 1
    }
    func releaseVisible(_ identity: ImmersionRequestIdentity) {
        if let count = visibleTranslations[identity] {
            if count > 1 {
                visibleTranslations[identity] = count - 1
            } else {
                visibleTranslations.removeValue(forKey: identity)
            }
        }
        trimMemoryCache()
    }
    private func remember(_ value: FullMessageTranslation, for identity: ImmersionRequestIdentity) {
        translations[identity] = value
        phases[identity] = .ready
        touchResident(identity)
    }
    private func trimMemoryCache() {
        // Mounted rows own their completed display until they leave the viewport.
        // Whole-history replay may retain only the bounded, unmounted cache.
        while residentCosts.count > memoryCacheLimit || residentMemoryBytes > memoryCacheByteLimit {
            guard
                let index = residentOrder.firstIndex(where: { key in
                    guard visibleTranslations[key] == nil, inFlight[key] == nil else { return false }
                    if key.generation == otherModeGeneration {
                        let current = withGeneration(key, epoch)
                        if visibleTranslations[current] != nil && translations[current] == nil { return false }
                    }
                    return true
                })
            else { return }
            let old = residentOrder.remove(at: index)
            residentCosts.removeValue(forKey: old)
            translations.removeValue(forKey: old)
            phases.removeValue(forKey: old)
            requiredPairs.removeValue(forKey: old)
        }
    }
    private(set) var phases: [ImmersionRequestIdentity: Phase] = [:]
    private(set) var missingPairs: [TranslationPair] = []
    private var requiredPairs: [ImmersionRequestIdentity: TranslationPair] = [:]
    private var inFlight: [ImmersionRequestIdentity: (UUID, Task<FullMessageTranslation?, Never>)] = [:]
    private var pending: [Request] = []
    private var replies: [UUID: CheckedContinuation<String?, Never>] = [:]
    private var deadlines: [UUID: Task<Void, Never>] = [:]
    private var requestTimeouts: [UUID: Duration] = [:]
    private struct WarmWork {
        let id: String
        let load: @MainActor () -> String?
    }
    private var warmQueue: [WarmWork] = []
    private var warmKnown = Set<String>()
    private var warmTask: Task<Void, Never>?
    private var timedOutRequests = Set<UUID>()
    private var providerFailures: [UUID: ProviderError] = [:]
    private let identify: (String) async throws -> String?
    private let customIdentify: Bool
    private let nativeTranslation: ((String, TranslationPair) async throws -> String)?
    private let modelStatus: (TranslationPair) async -> LocalLanguageAvailability
    private let fullTranslationTimeout: Duration
    private let readings: FullReadingCache
    private var readingRevision = 0
    private var readingTasks: [ImmersionRequestIdentity: (UUID, Task<Void, Never>)] = [:]
    private var swahili: [String: SwahiliTranslation] = [:]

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
        }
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
        readings = FullReadingCache(policy: FullSentenceReadings.policy, producer: fullReadingProducer)
    }
    func identity(messageID: String, text: String) -> ImmersionRequestIdentity {
        .init(
            messageID: messageID, text: text, source: pair.source, target: pair.target,
            inputLanguage: resolvedInputLanguageOverride(for: messageID), generation: epoch)
    }
    func inputLanguage(for id: String) -> String? { resolvedInputLanguageOverride(for: id) }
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
    private func invalidateMessage(_ id: String) {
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
    func resolvedInputLanguage(for identity: ImmersionRequestIdentity) -> String? {
        translation(for: identity)?.inputLanguage
    }
    func translation(for identity: ImmersionRequestIdentity) -> FullMessageTranslation? {
        guard !closed, identity == self.identity(messageID: identity.messageID, text: identity.text) else { return nil }
        return translations[identity]
    }
    private func withGeneration(_ key: ImmersionRequestIdentity, _ generation: UUID) -> ImmersionRequestIdentity {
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
        translation(for: identity(messageID: messageID ?? "anonymous", text: text))?.presentation
    }
    func configure(pair: TranslationPair, mode: ImmersionMode = .incremental) async {
        if !closed, self.pair == pair {
            guard self.mode != mode else { return }
            // Cancel stale provider/audio consumers, retaining the vocabulary and
            // immutable message plans. Full-message display never advances them.
            invalidateOutstanding(switchingMode: true)
            progressionTail = nil
        } else {
            close()
            closed = false
            self.pair = pair
        }
        self.mode = mode
        availability = .checking
        revision += 1
    }
    private var foregroundRetryExhausted: Set<ImmersionRequestIdentity> = []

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
        foregroundRetryExhausted.remove(identity)
        inFlight.removeValue(forKey: identity)?.1.cancel()
        phases.removeValue(forKey: identity)
        if let vault = cacheVault {
            try? vault.transaction { try vault.remove("full-message-translation-failure", durableKey(identity)) }
        }
        revision += 1
    }
    func fullReading(for result: ImmersionPresentation, identity: ImmersionRequestIdentity) -> FullReading? {
        guard !closed, identity == self.identity(messageID: identity.messageID, text: identity.text),
            let translated = result.translation
        else { return nil }
        _ = readingRevision
        return readings.cached(text: translated, language: identity.target)
    }
    func reading(for value: FullMessageTranslation) -> String? {
        _ = readingRevision
        return value.readingState?.status == .available ? value.practiceReading : nil
    }
    private func hasCurrentReadingState(_ value: FullMessageTranslation) -> Bool {
        let reading = value.practiceReading.map { FullReading(text: $0, provenance: .localTransliteration) }
        let failure: FullReading.Failure? =
            value.readingState?.failure == .outputLimit
            ? .outputLimit : value.readingState?.failure == .unresolved ? .unresolved : nil
        let expected = FullSentenceReadings.state(
            text: value.practiceText, language: value.practiceLanguage, reading: reading, failure: failure)
        return value.readingState == expected && (expected.status == .available || value.practiceReading == nil)
    }
    private func refreshReading(_ value: FullMessageTranslation, for identity: ImmersionRequestIdentity) async
        -> FullMessageTranslation
    {
        let preliminary = FullSentenceReadings.state(
            text: value.practiceText, language: value.practiceLanguage, reading: nil)
        let reading: FullReading?, failure: FullReading.Failure?
        if preliminary.canRetry {
            let resolved = await readings.resolveDetailed(text: value.practiceText, language: value.practiceLanguage)
            reading = resolved.value
            failure = resolved.failure
        } else {
            reading = nil
            failure = nil
        }
        let state = FullSentenceReadings.state(
            text: value.practiceText, language: value.practiceLanguage, reading: reading, failure: failure)
        let updated = value.withReading(state.status == .available ? reading?.text : nil, state: state)
        // A guide that fits its own cap can still overflow the complete encrypted
        // derivative. Drop only the guide, preserving translation/audio readiness.
        if state.status == .available, encodedTranslation(updated, identity: identity) == nil {
            return value.withReading(
                nil, state: .init(status: .unavailable, failure: .outputLimit, policy: FullSentenceReadings.statePolicy)
            )
        }
        return updated
    }
    func readingRetryPending(for identity: ImmersionRequestIdentity) -> Bool { readingTasks[identity] != nil }
    @discardableResult func retryReading(_ identity: ImmersionRequestIdentity) -> Task<Void, Never>? {
        guard !closed, identity == self.identity(messageID: identity.messageID, text: identity.text),
            let value = translations[identity], value.readingState?.canRetry == true, readingTasks[identity] == nil
        else { return nil }
        let token = UUID()
        readings.removeResolved(text: value.practiceText, language: value.practiceLanguage)
        let task = Task { @MainActor [weak self] in
            guard let self else { return }
            defer {
                if readingTasks[identity]?.0 == token {
                    readingTasks.removeValue(forKey: identity)
                    readingRevision += 1
                }
            }
            let updated = await refreshReading(value, for: identity)
            guard !closed, !Task.isCancelled,
                identity == self.identity(messageID: identity.messageID, text: identity.text),
                readingTasks[identity]?.0 == token
            else { return }
            saveTranslation(updated, identity: identity)
            remember(updated, for: identity)
            readingRevision += 1
        }
        readingTasks[identity] = (token, task)
        readingRevision += 1
        return task
    }
    func translatedMessage(for identity: ImmersionRequestIdentity) async -> FullMessageTranslation? {
        guard !closed, identity == self.identity(messageID: identity.messageID, text: identity.text), !Task.isCancelled
        else { return nil }
        if let saved = translations[identity] {
            lastOutcome = .init(
                result: saved.presentation, origin: .localFullContext, status: .ready,
                localTranslationCalls: 0, fallbackStatus: nil, cacheHit: true,
                resolvedInputLanguage: saved.inputLanguage)
            return saved
        }
        let stored = savedTranslation(identity)
        if stored == nil {
            if phases[identity] == nil, let saved = savedFailure(identity) {
                phases[identity] = saved
                touchResident(identity)
                return nil
            }
            // Visibility, foreground and history replay are not retry intents.
            // Keep an unresolved or failed message actionable until the user
            // explicitly retries it or model availability changes.
            if inFlight[identity] == nil, let phase = phases[identity],
                phase == .failed || phase == .timedOut || phase == .unsupported || phase == .needsDownload
            {
                return nil
            }
        }
        let entry: (UUID, Task<FullMessageTranslation?, Never>)
        if let pending = inFlight[identity] {
            entry = pending
        } else {
            let token = UUID()
            // Cache-hit reading refresh has the same message-scoped lifetime as
            // model work: forget must cancel it before any derivative can commit.
            let previous = progressionTail
            let task = Task<FullMessageTranslation?, Never> { @MainActor [weak self] in
                await previous?.value
                guard let self, !Task.isCancelled else { return nil }
                if let stored { return await restoreCachedTranslation(stored, for: identity) }
                return await translateMessage(identity)
            }
            entry = (token, task)
            inFlight[identity] = entry
            progressionTail = Task { _ = await task.value }
        }
        // Request lifetime belongs to the conversation, not a disappearing lazy row.
        // A cancelled waiter must not cancel another visible row or autoplay.
        let value = await entry.1.value
        if inFlight[identity]?.0 == entry.0 {
            inFlight.removeValue(forKey: identity)
            trimMemoryCache()
        }
        guard !Task.isCancelled, !closed, identity == self.identity(messageID: identity.messageID, text: identity.text)
        else { return nil }
        return value
    }
    private func restoreCachedTranslation(_ stored: FullMessageTranslation, for identity: ImmersionRequestIdentity)
        async -> FullMessageTranslation?
    {
        guard !closed, !Task.isCancelled, identity == self.identity(messageID: identity.messageID, text: identity.text)
        else { return nil }
        let needsRefresh = stored.words == nil && !hasCurrentReadingState(stored)
        let saved = needsRefresh ? await refreshReading(stored, for: identity) : stored
        guard !closed, !Task.isCancelled, identity == self.identity(messageID: identity.messageID, text: identity.text)
        else { return nil }
        if needsRefresh { saveTranslation(saved, identity: identity) }
        remember(saved, for: identity)
        readingRevision += 1
        lastOutcome = .init(
            result: saved.presentation, origin: .localFullContext, status: .ready,
            localTranslationCalls: 0, fallbackStatus: nil, cacheHit: true, resolvedInputLanguage: saved.inputLanguage)
        return saved
    }
    /// A history file contains original messages only. Reading one may repeat a
    /// known word, but restoring the archive must not count as new exposure.
    private func restoredFromHistory(_ identity: ImmersionRequestIdentity) throws -> Bool {
        guard let vault = cacheVault, let id = UUID(uuidString: identity.messageID) else { return false }
        return try vault.transaction {
            guard let data = try vault.get("imported", id.uuidString.lowercased()) else { return false }
            let message = try JSONDecoder().decode(HistoryBackupMessage.self, from: data)
            guard message.id == id, message.text.utf8.elementsEqual(identity.text.utf8) else {
                throw MessageVault.Failure.invalidRecord
            }
            return true
        }
    }
    private struct ClassifiedGroup {
        let range: Range<String.Index>
        let text: String
        let language: String
    }

    private func classifiedGroups(in text: String, forcedInput: String?) async -> [ClassifiedGroup] {
        if let forced = forcedInput {
            return [ClassifiedGroup(range: text.startIndex..<text.endIndex, text: text, language: forced)]
        }
        let spans = MessageLanguage.sentenceSpans(in: text)
        let detector = MessageLanguage()
        let custom: ((String) async throws -> String?)? = customIdentify ? identify : nil
        if spans.count <= 1 {
            let lang = await detector.classifySegment(
                text, source: pair.source, target: pair.target, customIdentify: custom)
            return [ClassifiedGroup(range: text.startIndex..<text.endIndex, text: text, language: lang)]
        }
        var groups: [ClassifiedGroup] = []
        for span in spans {
            let lang = await detector.classifySegment(
                span.text, source: pair.source, target: pair.target, customIdentify: custom)
            if let last = groups.last, last.language == lang {
                let merged = last.range.lowerBound..<span.range.upperBound
                groups[groups.count - 1] = ClassifiedGroup(
                    range: merged, text: String(text[merged]), language: lang)
            } else {
                groups.append(ClassifiedGroup(range: span.range, text: span.text, language: lang))
            }
        }
        if groups.count == 1, let only = groups.first {
            return [ClassifiedGroup(range: text.startIndex..<text.endIndex, text: text, language: only.language)]
        }
        return groups
    }

    private func resolveReverseMeaning(
        _ targetText: String, active: UUID, timeout: Duration, priority: Bool, valid: () -> Bool
    ) async -> String {
        let reversePair = TranslationPair(source: pair.target, target: pair.source)
        guard reversePair.valid else { return targetText }
        let status = await modelStatus(reversePair)
        guard valid(), status == .installed else { return targetText }
        do {
            let translated = try await enqueue(
                targetText, pair: reversePair, epoch: active, timeout: timeout, priority: priority
            ).trimmingCharacters(in: .whitespacesAndNewlines)
            guard valid(), !translated.isEmpty, translated.utf8.count <= FullMessageBudget.recordBytes else {
                return targetText
            }
            return translated
        } catch {
            return targetText
        }
    }

    private func targetTranslation(
        for identity: ImmersionRequestIdentity, active: UUID, timeout: Duration, priority: Bool = false
    ) async -> FullMessageTranslation {
        let meaning = await resolveReverseMeaning(
            identity.text, active: active, timeout: timeout, priority: priority
        ) {
            !closed && active == epoch && !Task.isCancelled
                && identity == self.identity(messageID: identity.messageID, text: identity.text)
        }
        let base = FullMessageTranslation(
            original: identity.text, practiceText: identity.text, meaningText: meaning,
            inputLanguage: pair.target, practiceLanguage: pair.target, meaningLanguage: pair.source)
        return await refreshReading(base, for: identity)
    }

    private func translateFullMessage(_ identity: ImmersionRequestIdentity) async -> FullMessageTranslation? {
        let active = epoch
        var readinessCalls = 0
        func valid() -> Bool {
            !closed && active == epoch && !Task.isCancelled
                && identity == self.identity(messageID: identity.messageID, text: identity.text)
        }
        func fail(_ phase: Phase, status: ImmersionStatus, calls: Int, input: String? = nil) -> FullMessageTranslation?
        {
            guard valid() else { return nil }
            phases[identity] = phase
            // A provider failure remains an explicit retry across eviction and
            // restart. Cancellation/timeout/model availability never becomes durable.
            if calls > 0 && phase == .failed { saveFailure(phase, identity: identity) }
            touchResident(identity)
            lastOutcome = .init(
                result: nil, origin: .localFullContext, status: status, localTranslationCalls: calls,
                fallbackStatus: nil, modelReadinessCalls: readinessCalls, resolvedInputLanguage: input)
            return nil
        }
        guard valid(), pair.valid else { return nil }
        phases[identity] = .translating
        touchResident(identity)
        lastOutcome = nil
        guard !identity.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            identity.text.utf8.count <= FullMessageBudget.sourceBytes
        else { return fail(.failed, status: .invalidInput, calls: 0) }
        let groups = await classifiedGroups(in: identity.text, forcedInput: identity.inputLanguage)
        guard valid() else { return nil }
        if groups.count == 1, let single = groups.first {
            let input =
                LocalLanguageCatalog.codes.contains(single.language) ? single.language : pair.source
            if input == pair.target {
                let value = await targetTranslation(
                    for: identity, active: active, timeout: fullTranslationTimeout,
                    priority: visibleTranslations[identity] != nil)
                guard valid(), encodedTranslation(value, identity: identity) != nil else { return nil }
                saveTranslation(value, identity: identity)
                remember(value, for: identity)
                readingRevision += 1
                lastOutcome = .init(
                    result: value.presentation, origin: .localFullContext, status: .ready, localTranslationCalls: 0,
                    fallbackStatus: nil, modelReadinessCalls: 0, resolvedInputLanguage: input)
                return value
            }
            let requestedPair = TranslationPair(source: input, target: pair.target)
            requiredPairs[identity] = requestedPair
            readinessCalls += 1
            let observed = await modelStatus(requestedPair)
            guard valid() else { return nil }
            availability = observed
            guard observed == .installed else {
                if observed == .downloadable, !missingPairs.contains(requestedPair) {
                    missingPairs.append(requestedPair)
                }
                return fail(
                    observed == .unsupported ? .unsupported : .needsDownload, status: .modelNotReady, calls: 0,
                    input: input)
            }
            var providerCalls = 0
            do {
                providerCalls += 1
                let actual = try await enqueue(
                    identity.text, pair: requestedPair, epoch: active, timeout: fullTranslationTimeout,
                    priority: visibleTranslations[identity] != nil)
                guard valid() else { return nil }
                guard !actual.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                    actual.utf8.count <= FullMessageBudget.recordBytes
                else { return fail(.failed, status: .invalidResult, calls: 1, input: input) }
                let base = FullMessageTranslation(
                    original: identity.text, practiceText: actual, meaningText: identity.text, inputLanguage: input,
                    practiceLanguage: pair.target, meaningLanguage: pair.source)
                let value = await refreshReading(base, for: identity)
                guard valid() else { return nil }
                guard encodedTranslation(value, identity: identity) != nil else {
                    return fail(.failed, status: .invalidResult, calls: providerCalls, input: input)
                }
                readingRevision += 1
                saveTranslation(value, identity: identity)
                remember(value, for: identity)
                lastOutcome = .init(
                    result: value.presentation, origin: .localFullContext, status: .ready,
                    localTranslationCalls: providerCalls,
                    fallbackStatus: nil, modelReadinessCalls: readinessCalls, resolvedInputLanguage: input)
                return value
            } catch is CancellationError { return nil } catch ProviderError.cancelled { return nil } catch ProviderError
                .modelNotReady
            { return fail(.needsDownload, status: .modelNotReady, calls: 0, input: input) } catch ProviderError
                .unsupported
            { return fail(.unsupported, status: .modelNotReady, calls: 0, input: input) } catch ProviderError
                .preparation
            {
                return fail(.failed, status: .error, calls: 0, input: input)
            } catch ProviderError.timedOut {
                return fail(.timedOut, status: .error, calls: providerCalls, input: input)
            } catch { return fail(.failed, status: .error, calls: providerCalls, input: input) }
        }

        // Mixed multi-sentence message: verify required forward directions up front,
        // keep pure-target sentences verbatim on the practice face, and reverse-translate them on hold.
        var checkedPairs = Set<TranslationPair>()
        for group in groups {
            let groupLang = LocalLanguageCatalog.codes.contains(group.language) ? group.language : pair.source
            guard groupLang != pair.target else { continue }
            let direction = TranslationPair(source: groupLang, target: pair.target)
            guard checkedPairs.insert(direction).inserted else { continue }
            requiredPairs[identity] = direction
            readinessCalls += 1
            let observed = await modelStatus(direction)
            guard valid() else { return nil }
            availability = observed
            guard observed == .installed else {
                if observed == .downloadable, !missingPairs.contains(direction) {
                    missingPairs.append(direction)
                }
                return fail(
                    observed == .unsupported ? .unsupported : .needsDownload, status: .modelNotReady, calls: 0,
                    input: pair.source)
            }
        }
        var providerCalls = 0
        var practice = ""
        var meaning = ""
        var cursor = identity.text.startIndex
        do {
            for group in groups {
                let gap = String(identity.text[cursor..<group.range.lowerBound])
                practice += gap
                meaning += gap
                let groupLang = LocalLanguageCatalog.codes.contains(group.language) ? group.language : pair.source
                if groupLang == pair.target {
                    practice += group.text
                    let reversed = await resolveReverseMeaning(
                        group.text, active: active, timeout: fullTranslationTimeout,
                        priority: visibleTranslations[identity] != nil, valid: valid)
                    guard valid() else { return nil }
                    meaning += reversed
                } else {
                    providerCalls += 1
                    let actual = try await enqueue(
                        group.text, pair: TranslationPair(source: groupLang, target: pair.target), epoch: active,
                        timeout: fullTranslationTimeout, priority: visibleTranslations[identity] != nil
                    ).trimmingCharacters(in: .whitespacesAndNewlines)
                    guard valid() else { return nil }
                    guard !actual.isEmpty else {
                        return fail(.failed, status: .invalidResult, calls: providerCalls, input: pair.source)
                    }
                    practice += actual
                    meaning += group.text
                }
                cursor = group.range.upperBound
            }
            let tail = String(identity.text[cursor...])
            practice += tail
            meaning += tail
            guard !practice.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                practice.utf8.count <= FullMessageBudget.recordBytes,
                meaning.utf8.count <= FullMessageBudget.recordBytes
            else { return fail(.failed, status: .invalidResult, calls: providerCalls, input: pair.source) }
            let base = FullMessageTranslation(
                original: identity.text, practiceText: practice, meaningText: meaning, inputLanguage: pair.source,
                practiceLanguage: pair.target, meaningLanguage: pair.source)
            let value = await refreshReading(base, for: identity)
            guard valid() else { return nil }
            guard encodedTranslation(value, identity: identity) != nil else {
                return fail(.failed, status: .invalidResult, calls: providerCalls, input: pair.source)
            }
            readingRevision += 1
            saveTranslation(value, identity: identity)
            remember(value, for: identity)
            lastOutcome = .init(
                result: value.presentation, origin: .localFullContext, status: .ready,
                localTranslationCalls: providerCalls, fallbackStatus: nil, modelReadinessCalls: readinessCalls,
                resolvedInputLanguage: pair.source)
            return value
        } catch is CancellationError { return nil } catch ProviderError.cancelled { return nil } catch ProviderError
            .modelNotReady
        { return fail(.needsDownload, status: .modelNotReady, calls: 0, input: pair.source) } catch ProviderError
            .unsupported
        { return fail(.unsupported, status: .modelNotReady, calls: 0, input: pair.source) } catch ProviderError
            .preparation
        { return fail(.failed, status: .error, calls: 0, input: pair.source) } catch ProviderError.timedOut {
            return fail(.timedOut, status: .error, calls: providerCalls, input: pair.source)
        } catch { return fail(.failed, status: .error, calls: providerCalls, input: pair.source) }
    }
    private func translateMessage(_ identity: ImmersionRequestIdentity) async -> FullMessageTranslation? {
        if mode == .fullMessages { return await translateFullMessage(identity) }
        let active = epoch
        func valid() -> Bool {
            !closed && active == epoch && !Task.isCancelled
                && identity == self.identity(messageID: identity.messageID, text: identity.text)
        }
        guard valid(), pair.valid, !identity.text.isEmpty, identity.text.utf8.count <= FullMessageBudget.sourceBytes
        else { return nil }
        phases[identity] = .translating
        touchResident(identity)
        var providerCalls = 0
        let deadline = ContinuousClock.now.advanced(by: fullTranslationTimeout)
        do {
            if let plan = try savedPlan(identity) {
                let value = try await rebuild(plan, identity: identity)
                guard valid() else { return nil }
                try commit(value, plan: plan, introduced: nil, identity: identity)
                remember(value, for: identity)
                readingRevision += 1
                lastOutcome = .init(
                    result: value.presentation, origin: .localFullContext, status: .ready,
                    localTranslationCalls: 0, fallbackStatus: nil, cacheHit: true, resolvedInputLanguage: plan.input)
                return value
            }
            let groups = await classifiedGroups(in: identity.text, forcedInput: identity.inputLanguage)
            guard valid() else { return nil }
            let input: String = {
                if groups.allSatisfy({ $0.language == pair.target }) { return pair.target }
                if groups.count == 1, let single = groups.first {
                    return LocalLanguageCatalog.codes.contains(single.language) ? single.language : pair.source
                }
                return pair.source
            }()
            if input == pair.target {
                let value = await targetTranslation(
                    for: identity, active: active, timeout: fullTranslationTimeout,
                    priority: visibleTranslations[identity] != nil)
                guard valid() else { return nil }
                try commit(
                    value, plan: MessagePlan(originalSHA256: originalHash(identity), input: input, spans: []),
                    introduced: nil, identity: identity)
                remember(value, for: identity)
                return value
            }
            let blockedTargetRanges: [NSRange] =
                groups.count > 1
                ? groups.filter { $0.language == pair.target }.map { NSRange($0.range, in: identity.text) }
                : []
            let distinctScripts = ScriptKind.hasDistinctScripts(source: input, target: pair.target)
            let tokens = IncrementalWords.tokens(identity.text, language: input).filter { token in
                !blockedTargetRanges.contains(where: { NSIntersectionRange($0, token.range).length > 0 })
                    && (!distinctScripts || !ScriptKind.containsLetters(token.text, matching: pair.target))
            }
            var known: [String: IntroducedWord] = [:]
            for token in tokens where known[token.key] == nil {
                if let word = try introducedWords.word(source: input, target: pair.target, key: token.key) {
                    known[token.key] = word
                }
            }
            let detector = MessageLanguage()
            let unknown =
                try restoredFromHistory(identity)
                ? []
                : tokens.filter { token in
                    guard known[token.key] == nil else { return false }
                    if !distinctScripts && !customIdentify
                        && detector.matchesShortTarget(token.text, target: pair.target, source: input)
                    {
                        return false
                    }
                    return true
                }
            let candidates = IncrementalWords.candidates(unknown, messageID: identity.messageID)
            var introduced: IntroducedWord?
            for candidate in candidates {
                let direction = TranslationPair(source: input, target: pair.target)
                requiredPairs[identity] = direction
                let available = await modelStatus(direction)
                guard valid() else { return nil }
                availability = available
                guard available == .installed else {
                    if available == .downloadable, !missingPairs.contains(direction) {
                        missingPairs.append(direction)
                    }
                    phases[identity] = available == .unsupported ? .unsupported : .needsDownload
                    return nil
                }
                providerCalls += 1
                let remaining = ContinuousClock.now.duration(to: deadline)
                guard remaining > .zero else { throw ProviderError.timedOut }
                let target = try await enqueue(
                    candidate.text, pair: direction, epoch: active, timeout: remaining,
                    priority: visibleTranslations[identity] != nil
                )
                .trimmingCharacters(in: .whitespacesAndNewlines)
                guard valid() else { return nil }
                guard !target.isEmpty, target.utf8.count <= FullMessageBudget.recordBytes else {
                    throw ProviderError.unavailable
                }
                if target.precomposedStringWithCanonicalMapping.caseInsensitiveCompare(
                    candidate.text.precomposedStringWithCanonicalMapping) != .orderedSame
                {
                    let resolved = await readings.resolveDetailed(text: target, language: pair.target)
                    guard valid() else { return nil }
                    let state = FullSentenceReadings.state(
                        text: target, language: pair.target, reading: resolved.value, failure: resolved.failure)
                    // A mandatory guide must actually exist before introducing
                    // the word. A retry keeps the same original message intact.
                    guard state.status != .unavailable else { throw ProviderError.unavailable }
                    let word = IntroducedWord(
                        source: input, target: pair.target, key: candidate.key,
                        translation: target, reading: state.status == .available ? resolved.value?.text : nil)
                    known[candidate.key] = word
                    introduced = word
                    break
                }
            }
            let words: [WordReplacement] = tokens.compactMap { token in
                guard let word = known[token.key] else { return nil }
                return .init(
                    start: token.range.location, length: token.range.length, source: token.text,
                    target: word.translation, reading: word.reading)
            }
            let value = compose(words, input: input, identity: identity)
            let plan = MessagePlan(
                originalSHA256: originalHash(identity), input: input,
                spans: tokens.filter { known[$0.key] != nil }.map {
                    .init(start: $0.range.location, length: $0.range.length, key: $0.key)
                })
            guard valid() else { return nil }
            try commit(value, plan: plan, introduced: introduced, identity: identity)
            guard valid() else { return nil }
            remember(value, for: identity)
            readingRevision += 1
            lastOutcome = .init(
                result: value.presentation, origin: .localFullContext, status: .ready,
                localTranslationCalls: providerCalls, fallbackStatus: nil, resolvedInputLanguage: input)
            return value
        } catch is CancellationError { return nil } catch ProviderError.cancelled { return nil } catch {
            guard valid() else { return nil }
            let phase: Phase = (error as? ProviderError) == .timedOut ? .timedOut : .failed
            phases[identity] = phase
            touchResident(identity)
            // A failed first translation commits nothing. A completed plan is
            // never reselected, including when a damaged cache/plan is retried.
            saveFailure(phase, identity: identity)
            return nil
        }
    }
    /// Newly loaded/sent/received messages translate even when their rows are
    /// outside the lazy viewport. One bounded feeder avoids model queue floods.
    @discardableResult func warm(_ messages: [(id: String, text: String)]) -> Task<Void, Never>? {
        guard !closed else { return nil }
        // Only the bounded, currently loaded viewport supplies raw text here.
        let unseen = messages.reversed().filter {
            let key = identity(messageID: $0.id, text: $0.text)
            return translations[key] == nil && phases[key] == nil && warmKnown.insert($0.id).inserted
        }
        .map { message in WarmWork(id: message.id, load: { message.text }) }
        warmQueue.insert(contentsOf: unseen, at: 0)
        startWarming()
        return warmTask
    }
    func warmStored(id: String, load: @escaping @MainActor () -> String?) {
        guard !closed, warmKnown.insert(id).inserted else { return }
        warmQueue.append(.init(id: id, load: load))
        startWarming()
    }
    private func startWarming() {
        guard warmTask == nil, !warmQueue.isEmpty else { return }
        let active = epoch
        warmTask = Task { @MainActor [weak self] in
            guard let self else { return }
            defer { if epoch == active { warmTask = nil } }
            while !Task.isCancelled, !closed, epoch == active, !warmQueue.isEmpty {
                while !Task.isCancelled, !closed, epoch == active,
                    inFlight.keys.contains(where: { visibleTranslations[$0] != nil })
                {
                    try? await Task.sleep(for: .milliseconds(45))
                }
                guard !Task.isCancelled, !closed, epoch == active, !warmQueue.isEmpty else { break }
                let next = warmQueue.removeFirst()
                if let text = next.load() { _ = await translatedMessage(for: identity(messageID: next.id, text: text)) }
                warmKnown.remove(next.id)
            }
        }
    }
    func prepareStoredMessage(id: String, text: String) async {
        guard !closed else { return }
        _ = await translatedMessage(for: identity(messageID: id, text: text))
    }
    private func enqueue(
        _ text: String, pair: TranslationPair, epoch active: UUID, timeout: Duration, priority: Bool = false
    ) async throws -> String {
        if let nativeTranslation {
            try Task.checkCancellation()
            let value = try await nativeTranslation(text, pair)
            try Task.checkCancellation()
            return value
        }
        let maxAttempts = 3
        for attempt in 1...maxAttempts {
            do {
                return try await enqueueAttempt(
                    text, pair: pair, epoch: active, timeout: timeout, priority: priority || attempt > 1)
            } catch ProviderError.timedOut where attempt < maxAttempts {
                guard !Task.isCancelled, !closed, active == epoch else { throw CancellationError() }
                let delayMs = attempt == 1 ? 250 : 1000
                try await Task.sleep(for: .milliseconds(delayMs))
            }
        }
        throw ProviderError.timedOut
    }

    private func enqueueAttempt(
        _ text: String, pair: TranslationPair, epoch active: UUID, timeout: Duration, priority: Bool
    ) async throws -> String {
        guard !closed, active == epoch, pair.valid, pending.count < 128 else { throw ProviderError.preparation }
        let id = UUID()
        return try await withTaskCancellationHandler {
            let translated: String? = await withCheckedContinuation { continuation in
                guard !Task.isCancelled, !closed, active == epoch else {
                    continuation.resume(returning: nil)
                    return
                }
                replies[id] = continuation
                requestTimeouts[id] = timeout
                let req = Request(id: id, text: text, pair: pair, epoch: active, priority: priority)
                if priority, let firstLow = pending.firstIndex(where: { !$0.priority }) {
                    pending.insert(req, at: firstLow)
                } else {
                    pending.append(req)
                }
                next()
            }
            let timedOut = timedOutRequests.remove(id) != nil
            let failure = providerFailures.removeValue(forKey: id)
            try Task.checkCancellation()
            if timedOut { throw ProviderError.timedOut }
            if let failure { throw failure }
            guard let translated else { throw ProviderError.unavailable }
            return translated
        } onCancel: {
            Task { @MainActor [weak self] in self?.cancel(id) }
        }
    }

    fileprivate func activeRequest(for pair: TranslationPair) -> Request? {
        guard !closed, let active = request, active.pair == pair, active.epoch == epoch else { return nil }
        return active
    }
    private func next() {
        guard request == nil, !pending.isEmpty else { return }
        let active = pending.removeFirst()
        request = active
        if let timeout = requestTimeouts[active.id] {
            deadlines[active.id] = Task { @MainActor [weak self] in
                do { try await Task.sleep(for: timeout) } catch { return }
                self?.cancel(active.id, timedOut: true)
            }
        }
    }
    private func cancel(_ id: UUID, timedOut: Bool = false) {
        if timedOut { timedOutRequests.insert(id) }
        requestTimeouts.removeValue(forKey: id)
        deadlines.removeValue(forKey: id)?.cancel()
        replies.removeValue(forKey: id)?.resume(returning: nil)
        pending.removeAll { $0.id == id }
        if request?.id == id {
            request = nil
            next()
        }
    }
    func finish(_ active: Request, translation: String?, failure: ProviderError = .unavailable) async {
        guard !closed, active.epoch == epoch, active.id == request?.id else { return }
        requestTimeouts.removeValue(forKey: active.id)
        if translation == nil { providerFailures[active.id] = failure }
        deadlines.removeValue(forKey: active.id)?.cancel()
        replies.removeValue(forKey: active.id)?.resume(returning: translation)
        request = nil
        next()
    }
    func translateSwahili(_ active: Request) async {
        guard !closed, active.epoch == epoch, active.id == request?.id else { return }
        let key = active.pair.source + "-" + active.pair.target
        if swahili[key] == nil { swahili[key] = try? SwahiliTranslation(pair: active.pair) }
        guard let translator = swahili[key] else {
            await finish(active, translation: nil)
            return
        }
        await finish(active, translation: try? await translator.translate(active.text))
    }
    private func invalidateOutstanding(switchingMode: Bool = false) {
        let outgoing = epoch
        warmTask?.cancel()
        warmTask = nil
        warmQueue.removeAll()
        warmKnown.removeAll()
        requestTimeouts.removeAll()
        for entry in inFlight.values { entry.1.cancel() }
        inFlight.removeAll()
        for task in deadlines.values { task.cancel() }
        deadlines.removeAll()
        for entry in readingTasks.values { entry.1.cancel() }
        readingTasks.removeAll()
        epoch = UUID()
        readings.removeAll()
        readingRevision += 1
        request = nil
        pending.removeAll()
        let outstanding = Array(replies.values)
        replies.removeAll()
        for reply in outstanding { reply.resume(returning: nil) }
        timedOutRequests.removeAll()
        providerFailures.removeAll()
        visibleTranslations.removeAll()
        missingPairs.removeAll()
        requiredPairs.removeAll()
        phases.removeAll()
        if switchingMode {
            // Both faces share the existing bounded LRU. Only finished values survive.
            // A fresh epoch still rejects every late provider callback and stale gesture.
            var order: [ImmersionRequestIdentity] = []
            var values: [ImmersionRequestIdentity: FullMessageTranslation] = [:]
            var costs: [ImmersionRequestIdentity: Int] = [:]
            for key in residentOrder {
                guard let value = translations[key], let cost = residentCosts[key] else { continue }
                let rebound = key.generation == outgoing ? key : withGeneration(key, epoch)
                order.append(rebound)
                values[rebound] = value
                costs[rebound] = cost
                phases[rebound] = .ready
            }
            residentOrder = order
            translations = values
            residentCosts = costs
            otherModeGeneration = outgoing
        } else {
            displayGeneration = UUID()
            otherModeGeneration = nil
            translations.removeAll()
            residentOrder.removeAll()
            residentCosts.removeAll()
        }
    }
    func close() {
        introducedWords.close()
        transientPlans.removeAll()
        progressionTail = nil
        cacheVault = nil
        closed = true
        invalidateOutstanding()
        inputLanguages.removeAll()
        loadedInputLanguageKeys.removeAll()
        swahili.removeAll()
        lastOutcome = nil
        revision += 1
    }
}

struct ConversationTranslationTask: View {
    let immersion: ConversationImmersion
    var body: some View {
        if let request = immersion.request {
            TranslationDirectionTask(pair: request.pair, immersion: immersion)
                .id("\(request.pair.source)->\(request.pair.target)")
        }
    }
}

private struct TranslationDirectionTask: View {
    let pair: TranslationPair
    let immersion: ConversationImmersion
    @State private var provider: LocalTranslationProvider?
    @State private var sessionGeneration = 0
    var body: some View {
        Group {
            if provider == .mlKit {
                Color.clear.frame(width: 0, height: 0).accessibilityHidden(true)
                    .task(id: "\(pair.source)->\(pair.target)->\(sessionGeneration)") {
                        while !Task.isCancelled, let active = immersion.activeRequest(for: pair) {
                            await immersion.translateSwahili(active)
                            await Task.yield()
                        }
                    }
            } else if provider == .apple {
                Color.clear.frame(width: 0, height: 0).accessibilityHidden(true)
                    .translationTask(source: pair.appleSource, target: pair.appleTarget) { session in
                        let readiness = await LocalTranslationCapability.resolve(pair)
                        guard readiness.provider == .apple, readiness.availability == .installed else {
                            if let active = immersion.activeRequest(for: pair) {
                                await immersion.finish(
                                    active, translation: nil,
                                    failure: readiness.availability == .unsupported ? .unsupported : .modelNotReady)
                            }
                            return
                        }
                        var prepared = false
                        do {
                            try await session.prepareTranslation()
                            prepared = true
                            while !Task.isCancelled, let active = immersion.activeRequest(for: pair) {
                                let result = try await session.translate(active.text)
                                await immersion.finish(active, translation: result.targetText)
                                await Task.yield()
                            }
                        } catch is CancellationError {
                            if let active = immersion.activeRequest(for: pair) {
                                await immersion.finish(active, translation: nil, failure: .cancelled)
                            }
                        } catch {
                            if let active = immersion.activeRequest(for: pair) {
                                await immersion.finish(
                                    active, translation: nil, failure: prepared ? .unavailable : .preparation)
                            }
                            sessionGeneration += 1
                        }
                    }
                    .id(sessionGeneration)
            } else {
                Color.clear.frame(width: 0, height: 0).accessibilityHidden(true)
            }
        }.task(id: "\(pair.source)->\(pair.target)") {
            let resolved = await LocalTranslationCapability.resolve(pair)
            guard !Task.isCancelled else { return }
            provider = resolved.provider
            if resolved.provider == .unsupported, let active = immersion.activeRequest(for: pair) {
                await immersion.finish(active, translation: nil, failure: .unsupported)
            }
        }
    }
}

/// Sent, received and Bot rows share the same full local translation path.
struct ConversationImmersionText: View {
    let text: String
    let id: String
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    let paused: Bool
    var metadata: AnyView? = nil
    let onVoiceHelp: () -> Void
    var onTranslationSetup: ((TranslationPair) -> Void)? = nil
    var onReport: (() -> Void)? = nil
    var playback: ChatAutoplay? = nil
    var accessibilityMessageContext: String? = nil
    @Environment(AppState.self) private var state
    @Environment(\.vipiOutgoingMessage) private var outgoingMessage
    @Environment(\.scenePhase) private var scenePhase
    @State private var frame = CGRect.zero
    @State private var retainedIdentity: ImmersionRequestIdentity?
    private func retainMountedTranslation() {
        guard retainedIdentity != identity else { return }
        if let old = retainedIdentity { immersion.releaseVisible(old) }
        retainedIdentity = identity
        immersion.retainVisible(identity)
    }
    private var identity: ImmersionRequestIdentity { immersion.identity(messageID: id, text: text) }
    private struct RunKey: Equatable {
        let identity: ImmersionRequestIdentity
        let revision: Int
        let foreground: Bool
    }
    private func pendingActivation(_ start: Bool) -> Bool {
        switch immersion.phase(for: identity) {
        case .needsDownload, .unsupported:
            onTranslationSetup?(immersion.requiredPair(for: identity))
            return true
        case .failed, .timedOut:
            immersion.retry(identity)
            return false
        default: return false
        }
    }
    private func registerPending() {
        guard immersion.translation(for: identity) == nil,
            immersion.phase(for: identity) != .translating || immersion.previousModeTranslation(for: identity) == nil
        else { return }
        state.chatReading.register(.init(identity: identity, frame: frame, activate: pendingActivation))
    }
    private var failureText: String {
        switch immersion.phase(for: identity) {
        case .needsDownload: String(localized: "Translation needs a language download.")
        case .unsupported: String(localized: "Translation isn’t supported for this language pair on this device.")
        case .timedOut: String(localized: "Translation took too long. Try again.")
        default:
            immersion.mode == .fullMessages
                ? String(localized: "Translation failed. Tap to retry.")
                : String(localized: "Couldn’t add a practice word. Tap to retry.")
        }
    }
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            let ready = immersion.translation(for: identity)
            let previous =
                immersion.phase(for: identity) == .translating ? immersion.previousModeTranslation(for: identity) : nil
            if let value = ready ?? previous {
                ImmersionBubble(
                    result: value.presentation, speech: speech, sourceLanguage: value.meaningLanguage,
                    targetLanguage: value.practiceLanguage, messageID: id, interactionPaused: paused,
                    fullReading: immersion.reading(for: value),
                    readingUnavailable: value.readingState?.status == .unavailable,
                    readingCanRetry: ready != nil && value.readingState?.canRetry == true,
                    readingRetryPending: immersion.readingRetryPending(for: identity),
                    onReadingRetry: { _ = immersion.retryReading(identity) }, embedded: true, metadata: metadata,
                    accessibilityMessageContext: accessibilityMessageContext,
                    onVoiceHelp: onVoiceHelp, originalMessage: value.original, inputLanguage: value.inputLanguage,
                    meaningText: value.meaningText,
                    onToggleLanguage: immersion.pair.source != immersion.pair.target
                        ? { immersion.toggleInputLanguage(for: identity) } : nil,
                    onReport: onReport, reading: state.chatReading, identity: identity, incremental: value.words != nil,
                    transitionFace: .init(
                        scope: immersion.displayGeneration, message: id,
                        mode: ready == nil ? immersion.mode.next : immersion.mode))
                if let failure = playback?.failure(for: id) {
                    Button {
                        state.chatReading.activate(identity)
                    } label: {
                        Text(failure).font(.subheadline).foregroundStyle(VipiDesign.messageSecondary(outgoingMessage))
                            .fixedSize(horizontal: false, vertical: true).frame(minHeight: 44, alignment: .leading)
                            .contentShape(Rectangle())
                    }.buttonStyle(.plain).padding(.horizontal, 15).accessibilityIdentifier("message-playback-retry")
                }
            } else {
                BubbleFooterColumnLayout(outgoing: outgoingMessage, spacing: 6) {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(text).font(.body).fixedSize(horizontal: false, vertical: true)
                            .accessibilityHint(accessibilityMessageContext ?? "")
                        if immersion.phase(for: identity) != .translating {
                            Button {
                                state.chatReading.activate(identity)
                            } label: {
                                Text(failureText).font(.subheadline).fixedSize(horizontal: false, vertical: true)
                                    .frame(minHeight: 44, alignment: .leading).contentShape(Rectangle())
                            }.buttonStyle(.plain).foregroundStyle(VipiDesign.messageSecondary(outgoingMessage))
                                .accessibilityIdentifier("message-translation-retry")
                        }
                    }
                    if let metadata { metadata }
                }.padding(.horizontal, 12).padding(.top, 9).padding(.bottom, metadata == nil ? 2 : 10)
            }
        }
        .onGeometryChange(for: CGRect.self) {
            $0.frame(in: .global)
        } action: {
            frame = $0
            registerPending()
        }
        .onAppear {
            retainMountedTranslation()
            registerPending()
        }
        .task(id: RunKey(identity: identity, revision: immersion.revision, foreground: scenePhase == .active)) {
            guard scenePhase == .active else { return }
            retainMountedTranslation()
            _ = await immersion.translatedMessage(for: identity)
        }
        .onChange(of: identity) { old, _ in
            retainMountedTranslation()
            state.chatReading.remove(old)
        }
        .onDisappear {
            if let retainedIdentity { immersion.releaseVisible(retainedIdentity) }
            retainedIdentity = nil
            state.chatReading.remove(identity)
        }
        .onChange(of: scenePhase) { _, phase in if phase != .active { state.chatReading.cancelInteractions() } }
    }
}
