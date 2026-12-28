import CryptoKit
import Foundation
import VipiCore

extension ConversationImmersion {
    func originalHash(_ identity: ImmersionRequestIdentity) -> String {
        SHA256.hash(data: Data(identity.text.utf8)).map { String(format: "%02x", $0) }.joined()
    }
    func planPrefix(_ messageID: String) -> String {
        (cacheVault?.opaqueID(scope: "word-plan-message-v1", value: messageID) ?? messageID) + "/"
    }
    func planKey(_ identity: ImmersionRequestIdentity) -> String {
        MessageTranslationCache.planKey(
            vault: cacheVault, messageID: identity.messageID, source: identity.source,
            target: identity.target, inputLanguage: identity.inputLanguage, originalHash: originalHash(identity))
    }
    func savedPlan(_ identity: ImmersionRequestIdentity) throws -> MessagePlan? {
        let key = planKey(identity)
        let plan: MessagePlan?
        if let vault = cacheVault {
            guard !cacheWriter.shouldAbort else { throw CancellationError() }
            let writer = cacheWriter
            plan = try vault.readTransaction(shouldAbort: { writer.shouldAbort }) {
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
    func commit(
        _ value: FullMessageTranslation, plan: MessagePlan, introduced: IntroducedWord?,
        identity: ImmersionRequestIdentity, recordExposure: Bool = false
    ) throws {
        guard let bytes = encodedTranslation(value, identity: identity) else {
            throw MessageVault.Failure.invalidRecord
        }
        if let vault = cacheVault {
            guard !cacheWriter.shouldAbort else { throw CancellationError() }
            let writer = cacheWriter
            try vault.transaction(shouldAbort: { writer.shouldAbort }) {
                if let introduced { try introducedWords.commit(introduced) }
                if recordExposure {
                    try SpacedExposureStore.recordChatEncountersInTransaction(
                        vault,
                        sourceLanguage: value.inputLanguage,
                        targetLanguage: value.practiceLanguage,
                        words: value.words ?? [],
                        messageID: identity.messageID,
                        now: exposureClock()
                    )
                }
                try vault.put("message-word-plan", planKey(identity), JSONEncoder().encode(plan))
                try vault.put("full-message-translation", durableKey(identity), bytes)
                try vault.remove("full-message-translation-failure", durableKey(identity))
            }
            if recordExposure && !cacheWriter.shouldAbort {
                reloadEncounteredVocab()
            }
        } else {
            if let introduced { try introducedWords.commit(introduced) }
            transientPlans[planKey(identity)] = plan
        }
    }
    func compose(_ words: [WordReplacement], input: String, identity: ImmersionRequestIdentity)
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
    func rebuild(_ plan: MessagePlan, identity: ImmersionRequestIdentity) async throws -> FullMessageTranslation {
        if plan.input == identity.target {
            if RomanizedScriptShield.tier(for: identity.target) != nil,
                !ScriptKind.containsNonLatinLetters(identity.text),
                let assessment = RomanizedScriptShield.assess(
                    identity.text, source: identity.source, target: identity.target),
                assessment.language == identity.target,
                let normalized = await RomanizedNormalizer.shared.normalizeAsync(identity.text, assessment: assessment)
            {
                guard !closed, !cacheWriter.shouldAbort, !Task.isCancelled else { throw CancellationError() }
                let meaning = await resolveReverseMeaning(
                    normalized.normalizedText, active: epoch, timeout: fullTranslationTimeout, priority: false
                ) { !closed && !Task.isCancelled }
                let base = FullMessageTranslation(
                    original: identity.text, practiceText: normalized.normalizedText, meaningText: meaning,
                    inputLanguage: identity.target, practiceLanguage: identity.target, meaningLanguage: identity.source)
                return await refreshReading(base, for: identity)
            }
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
            let cleanedTranslation = TranslationIntegrityGuard.stripEdgeSentencePunctuation(word.translation)
            let cleanedReading = resolved.value.map {
                TranslationIntegrityGuard.stripEdgeSentencePunctuation($0.text)
            }
            known[span.key] = IntroducedWord(
                source: word.source, target: word.target, key: word.key,
                translation: cleanedTranslation, reading: state.status == .available ? cleanedReading : nil)
        }
        let words = try plan.spans.map { span -> WordReplacement in
            guard let word = known[span.key],
                let range = Range(NSRange(location: span.start, length: span.length), in: identity.text)
            else { throw MessageVault.Failure.invalidRecord }
            let sourceText = String(identity.text[range])
            let casedTarget = TranslationIntegrityGuard.matchSourceCasing(
                source: sourceText, translation: word.translation, targetLanguage: identity.target)
            return WordReplacement(
                start: span.start, length: span.length, source: sourceText, target: casedTarget,
                reading: word.reading)
        }
        return compose(words, input: plan.input, identity: identity)
    }
    func refreshShallowWordReadings(_ stored: FullMessageTranslation, for identity: ImmersionRequestIdentity) async
        -> FullMessageTranslation
    {
        guard let existingWords = stored.words, !existingWords.isEmpty else {
            return stored.withReading(
                nil, state: .init(status: .notNeeded, failure: nil, policy: FullSentenceReadings.statePolicy))
        }
        var cache: [String: (String?, FullMessageReadingState)] = [:]
        var updatedWords: [WordReplacement] = []
        updatedWords.reserveCapacity(existingWords.count)
        for word in existingWords {
            let entry: (String?, FullMessageReadingState)
            if let hit = cache[word.target] {
                entry = hit
            } else {
                let resolved = await readings.resolveDetailed(text: word.target, language: stored.practiceLanguage)
                let state = FullSentenceReadings.state(
                    text: word.target, language: stored.practiceLanguage, reading: resolved.value,
                    failure: resolved.failure)
                let computed = (state.status == .available ? resolved.value?.text : nil, state)
                cache[word.target] = computed
                entry = computed
            }
            updatedWords.append(
                WordReplacement(
                    start: word.start, length: word.length, source: word.source,
                    target: word.target, reading: entry.0))
        }
        let recomposed = compose(updatedWords, input: stored.inputLanguage, identity: identity)
        let firstFailure = cache.values.first { $0.1.status == .unavailable }?.1.failure
        let hasGuide = updatedWords.contains { $0.reading != nil }
        let finalState = FullMessageReadingState(
            status: hasGuide ? .available : (firstFailure != nil ? .unavailable : .notNeeded),
            failure: hasGuide ? nil : firstFailure,
            policy: FullSentenceReadings.statePolicy)
        let updated = FullMessageTranslation(
            original: stored.original, practiceText: recomposed.practiceText, meaningText: stored.meaningText,
            inputLanguage: stored.inputLanguage, practiceLanguage: stored.practiceLanguage,
            meaningLanguage: stored.meaningLanguage,
            practiceReading: hasGuide ? recomposed.practiceReading : nil,
            readingState: finalState,
            words: updatedWords)
        if finalState.status == .available, encodedTranslation(updated, identity: identity) == nil {
            return stored.withReading(
                nil, state: .init(status: .unavailable, failure: .outputLimit, policy: FullSentenceReadings.statePolicy)
            )
        }
        return updated
    }
    struct CachedFailure: Codable {
        let policy: String
        let messageID: String
        let source: String
        let target: String
        let originalSHA256: String
        let phase: String
    }
    func savedFailure(_ identity: ImmersionRequestIdentity) -> Phase? {
        let writer = cacheWriter
        guard !writer.shouldAbort, let vault = cacheVault,
            let data = try? vault.readTransaction(
                shouldAbort: { writer.shouldAbort },
                { try vault.get("full-message-translation-failure", durableKey(identity)) }),
            let saved = try? JSONDecoder().decode(CachedFailure.self, from: data),
            saved.policy == cachePolicy, saved.messageID.utf8.elementsEqual(identity.messageID.utf8),
            saved.source == identity.source, saved.target == identity.target,
            saved.originalSHA256
                == SHA256.hash(data: Data(identity.text.utf8)).map({ String(format: "%02x", $0) }).joined()
        else { return nil }
        if saved.phase == "timedOut" {
            if !writer.shouldAbort {
                try? vault.transaction(shouldAbort: { writer.shouldAbort }) {
                    try vault.remove("full-message-translation-failure", durableKey(identity))
                }
            }
            return nil
        }
        return saved.phase == "failed" ? .failed : nil
    }
    func saveFailure(_ phase: Phase, identity: ImmersionRequestIdentity) {
        // Never durably poison timed-out messages across relaunches.
        let writer = cacheWriter
        guard !writer.shouldAbort, let vault = cacheVault, phase == .failed,
            let data = try? JSONEncoder().encode(
                CachedFailure(
                    policy: cachePolicy, messageID: identity.messageID,
                    source: identity.source, target: identity.target,
                    originalSHA256: SHA256.hash(data: Data(identity.text.utf8)).map { String(format: "%02x", $0) }
                        .joined(),
                    phase: "failed"))
        else { return }
        try? vault.transaction(shouldAbort: { writer.shouldAbort }) {
            try vault.put("full-message-translation-failure", durableKey(identity), data)
        }
    }
    var cachePolicy: String {
        MessageTranslationCache.policy(full: mode == .fullMessages, controlled: nativeTranslation != nil)
    }
    func attachCache(_ vault: MessageVault) {
        cacheVault = vault
        introducedWords.vault = vault
        let writer = cacheWriter
        introducedWords.shouldAbort = { writer.shouldAbort }
        loadedInputLanguageKeys.removeAll()
        loadedInputLanguageMessageIDs.removeAll()
        loadedInputLanguagePair = nil
        reloadEncounteredVocab()
    }
    func durableKey(_ identity: ImmersionRequestIdentity) -> String {
        MessageTranslationCache.key(
            policy: cachePolicy, messageID: identity.messageID, source: identity.source,
            target: identity.target, inputLanguage: identity.inputLanguage, text: identity.text)
    }
    func inputLanguageKey(for messageID: String) -> String {
        let messageHash = SHA256.hash(data: Data(messageID.utf8)).map { String(format: "%02x", $0) }.joined()
        let pairHash = SHA256.hash(data: Data((pair.source + "\u{0}" + pair.target).utf8))
            .map { String(format: "%02x", $0) }.joined()
        return messageHash + "/" + pairHash
    }
    func resolvedInputLanguageOverride(for messageID: String) -> String? {
        if let cached = inputLanguages[messageID] { return cached }
        guard let vault = cacheVault else { return nil }
        let writer = cacheWriter
        guard !writer.shouldAbort else { return nil }
        if loadedInputLanguagePair != pair {
            loadedInputLanguagePair = pair
            loadedInputLanguageMessageIDs.removeAll()
        }
        guard !loadedInputLanguageMessageIDs.contains(messageID) else { return nil }
        loadedInputLanguageMessageIDs.insert(messageID)
        let key = inputLanguageKey(for: messageID)
        guard !loadedInputLanguageKeys.contains(key) else { return nil }
        loadedInputLanguageKeys.insert(key)
        guard
            let data = try? vault.readTransaction(
                shouldAbort: { writer.shouldAbort }, { try vault.get("message-input-language", key) }),
            let code = String(data: data, encoding: .utf8),
            [pair.source, pair.target].contains(code)
        else { return nil }
        inputLanguages[messageID] = code
        return code
    }
    func saveInputLanguageOverride(_ language: String?, for messageID: String) {
        if loadedInputLanguagePair == pair {
            loadedInputLanguageMessageIDs.insert(messageID)
        }
        let key = inputLanguageKey(for: messageID)
        loadedInputLanguageKeys.insert(key)
        let writer = cacheWriter
        guard !writer.shouldAbort, let vault = cacheVault else { return }
        try? vault.transaction(shouldAbort: { writer.shouldAbort }) {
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
        for key in translations.keys.filter({ messageIDs.contains($0.messageID) }) {
            translations.removeValue(forKey: key)
        }
        for key in linkTitles.keys.filter({ messageIDs.contains($0.messageID) }) {
            linkTitles.removeValue(forKey: key)
        }
        for key in phases.keys.filter({ messageIDs.contains($0.messageID) }) {
            phases.removeValue(forKey: key)
        }
        for key in requiredPairs.keys.filter({ messageIDs.contains($0.messageID) }) {
            requiredPairs.removeValue(forKey: key)
        }
        foregroundRetryExhausted = foregroundRetryExhausted.filter { !messageIDs.contains($0.messageID) }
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
            inputLanguages.removeValue(forKey: id)
            loadedInputLanguageMessageIDs.remove(id)
            let inputPrefix = SHA256.hash(data: Data(id.utf8)).map { String(format: "%02x", $0) }.joined() + "/"
            loadedInputLanguageKeys = loadedInputLanguageKeys.filter { !$0.hasPrefix(inputPrefix) }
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
                try SpacedExposureStore.wipeInTransaction(vault, attachmentIDs: [], messageIDs: messageIDs)
            }
            reloadEncounteredVocab()
        }
    }
    func savedTranslation(_ identity: ImmersionRequestIdentity) -> FullMessageTranslation? {
        let writer = cacheWriter
        guard !writer.shouldAbort else { return nil }
        let plan: MessagePlan? = mode == .fullMessages ? nil : (try? savedPlan(identity))
        guard (mode == .fullMessages || plan != nil), !writer.shouldAbort, let vault = cacheVault,
            let bytes = try? vault.readTransaction(
                shouldAbort: { writer.shouldAbort },
                { try vault.get("full-message-translation", durableKey(identity)) }),
            let saved = try? JSONDecoder().decode(MessageTranslationCache.Record.self, from: bytes),
            saved.policy == cachePolicy, saved.messageID.utf8.elementsEqual(identity.messageID.utf8),
            saved.source == identity.source, saved.target == identity.target,
            saved.value.original.utf8.elementsEqual(identity.text.utf8),
            saved.value.practiceLanguage == identity.target, saved.value.meaningLanguage == identity.source,
            !saved.value.practiceText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            !saved.value.meaningText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            bytes.count <= FullMessageBudget.recordBytes
        else { return nil }
        if let plan, shouldHealEmptyShallowPlan(plan, cached: saved.value, identity: identity) {
            removeStaleEmptyPlan(identity)
            return nil
        }
        return cleanCachedShallowPunctuation(saved.value, identity: identity)
    }
    private func cleanCachedShallowPunctuation(
        _ value: FullMessageTranslation,
        identity: ImmersionRequestIdentity
    ) -> FullMessageTranslation {
        guard let words = value.words, !words.isEmpty else { return value }
        var changed = false
        let cleanedWords = words.map { word -> WordReplacement in
            let strippedTarget = TranslationIntegrityGuard.stripEdgeSentencePunctuation(word.target)
            let cleanedTarget = TranslationIntegrityGuard.matchSourceCasing(
                source: word.source, translation: strippedTarget, targetLanguage: value.practiceLanguage)
            let cleanedReading = word.reading.map { TranslationIntegrityGuard.stripEdgeSentencePunctuation($0) }
            if cleanedTarget != word.target || cleanedReading != word.reading {
                changed = true
            }
            return WordReplacement(
                start: word.start, length: word.length, source: word.source,
                target: cleanedTarget, reading: cleanedReading)
        }
        guard changed else { return value }
        return compose(cleanedWords, input: value.inputLanguage, identity: identity)
    }
    func shouldHealEmptyShallowPlan(
        _ plan: MessagePlan, cached: FullMessageTranslation?, identity: ImmersionRequestIdentity
    ) -> Bool {
        guard plan.spans.isEmpty, plan.input != identity.target else { return false }
        if let cached, cached.readingState?.policy == FullSentenceReadings.statePolicy {
            return false
        }
        guard (try? restoredFromHistory(identity)) != true else { return false }
        guard RomanizedScriptShield.assess(identity.text, source: identity.source, target: identity.target) == nil
        else { return false }
        let distinctScripts = ScriptKind.hasDistinctScripts(source: plan.input, target: identity.target)
        return IncrementalWords.tokens(identity.text, language: plan.input).contains { token in
            !distinctScripts || !ScriptKind.containsLetters(token.text, matching: identity.target)
        }
    }
    func removeStaleEmptyPlan(_ identity: ImmersionRequestIdentity) {
        transientPlans.removeValue(forKey: planKey(identity))
        let writer = cacheWriter
        guard !writer.shouldAbort, let vault = cacheVault else { return }
        try? vault.transaction(shouldAbort: { writer.shouldAbort }) {
            try vault.remove("message-word-plan", planKey(identity))
            try vault.remove("full-message-translation", durableKey(identity))
        }
    }
    func encodedTranslation(_ value: FullMessageTranslation, identity: ImmersionRequestIdentity) -> Data? {
        guard
            let bytes = try? JSONEncoder().encode(
                MessageTranslationCache.Record(
                    policy: cachePolicy, messageID: identity.messageID, source: identity.source,
                    target: identity.target, value: value)),
            bytes.count <= FullMessageBudget.recordBytes
        else { return nil }
        return bytes
    }
    func saveTranslation(_ value: FullMessageTranslation, identity: ImmersionRequestIdentity) {
        let writer = cacheWriter
        guard !writer.shouldAbort, let vault = cacheVault, let bytes = encodedTranslation(value, identity: identity)
        else { return }
        let key = durableKey(identity)
        // Derivative cache failure cannot replace or erase the committed message.
        let writeTask = Task.detached(priority: .userInitiated) {
            _ = await writer.run {
                guard !writer.shouldAbort else { return }
                try? vault.transaction(shouldAbort: { writer.shouldAbort }) {
                    guard !writer.shouldAbort else { throw CancellationError() }
                    try vault.put("full-message-translation", key, bytes)
                    try vault.remove("full-message-translation-failure", key)
                }
            }
        }
        trackCacheWrite(writeTask)
    }
    var memoryCacheCount: Int { translations.count }
    var residentStateCount: Int { residentCosts.count }
    var residentMemoryBytes: Int { residentCosts.values.reduce(0, +) }
    func touchResident(_ identity: ImmersionRequestIdentity) {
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
    func remember(_ value: FullMessageTranslation, for identity: ImmersionRequestIdentity) {
        translations[identity] = value
        phases[identity] = .ready
        touchResident(identity)
    }
    func trimMemoryCache() {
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
    func handleMemoryWarning() {
        var keptOrder: [ImmersionRequestIdentity] = []
        for key in residentOrder {
            if visibleTranslations[key] != nil || inFlight[key] != nil {
                keptOrder.append(key)
            } else {
                residentCosts.removeValue(forKey: key)
                translations.removeValue(forKey: key)
                phases.removeValue(forKey: key)
                requiredPairs.removeValue(forKey: key)
            }
        }
        residentOrder = keptOrder
        linkTitles.removeAll()
        readings.removeAll()
        swahili.removeAll()
    }

    nonisolated static func cachedTranslationTextsInTransaction(
        _ vault: MessageVault,
        messageID: String
    ) -> [String] {
        let decoder = JSONDecoder()
        var texts: [String] = []
        for rawID in [messageID, messageID.lowercased()] {
            let prefix = SHA256.hash(data: Data(rawID.utf8)).map { String(format: "%02x", $0) }.joined() + "/"
            guard let keys = try? vault.pageIDs("full-message-translation", prefix: prefix, before: nil, limit: 16)
            else { continue }
            for key in keys {
                guard let bytes = try? vault.get("full-message-translation", key),
                    let saved = try? decoder.decode(MessageTranslationCache.Record.self, from: bytes),
                    bytes.count <= FullMessageBudget.recordBytes
                else { continue }
                texts.append(saved.value.original)
                texts.append(saved.value.practiceText)
                if saved.value.meaningText != saved.value.original {
                    texts.append(saved.value.meaningText)
                }
                if let reading = saved.value.practiceReading, !reading.isEmpty {
                    texts.append(reading)
                }
            }
        }
        return texts
    }
}
