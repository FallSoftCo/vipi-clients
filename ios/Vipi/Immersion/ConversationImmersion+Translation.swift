import Foundation
import NaturalLanguage
import VipiCore

extension ConversationImmersion {
    func reading(for value: FullMessageTranslation) -> String? {
        _ = readingRevision
        return value.readingState?.status == .available ? value.practiceReading : nil
    }
    func hasCurrentReadingState(_ value: FullMessageTranslation) -> Bool {
        let reading = value.practiceReading.map { FullReading(text: $0, provenance: .localTransliteration) }
        let failure: FullReading.Failure? =
            value.readingState?.failure == .outputLimit
            ? .outputLimit : value.readingState?.failure == .unresolved ? .unresolved : nil
        let expected = FullSentenceReadings.state(
            text: value.practiceText, language: value.practiceLanguage, reading: reading, failure: failure)
        return value.readingState == expected && (expected.status == .available || value.practiceReading == nil)
    }
    func refreshReading(_ value: FullMessageTranslation, for identity: ImmersionRequestIdentity) async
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
        guard !closed, !cacheWriter.shouldAbort,
            identity == self.identity(messageID: identity.messageID, text: identity.text), !Task.isCancelled
        else { return nil }
        if let saved = translations[identity] {
            lastOutcome = .init(localTranslationCalls: 0, cacheHit: true)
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
                    || phase == .quotaPaused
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
            // Only uncached incremental progression advances vocabulary sequentially.
            let needsProgression = mode == .incremental && stored == nil
            let previous = needsProgression ? progressionTail : nil
            let task = Task<FullMessageTranslation?, Never> { @MainActor [weak self] in
                if let previous { await previous.value }
                guard let self, !Task.isCancelled, !self.cacheWriter.shouldAbort else { return nil }
                if let stored { return await restoreCachedTranslation(stored, for: identity) }
                return await translateMessage(identity)
            }
            entry = (token, task)
            inFlight[identity] = entry
            if needsProgression {
                progressionTail = Task { _ = await task.value }
            }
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
    func restoreCachedTranslation(_ stored: FullMessageTranslation, for identity: ImmersionRequestIdentity)
        async -> FullMessageTranslation?
    {
        guard !closed, !Task.isCancelled, identity == self.identity(messageID: identity.messageID, text: identity.text)
        else { return nil }
        let saved: FullMessageTranslation
        let needsRefresh: Bool
        if stored.words != nil {
            needsRefresh = stored.readingState?.policy != FullSentenceReadings.statePolicy
            saved = needsRefresh ? await refreshShallowWordReadings(stored, for: identity) : stored
        } else {
            needsRefresh = !hasCurrentReadingState(stored)
            saved = needsRefresh ? await refreshReading(stored, for: identity) : stored
        }
        guard !closed, !Task.isCancelled, identity == self.identity(messageID: identity.messageID, text: identity.text)
        else { return nil }
        if needsRefresh { saveTranslation(saved, identity: identity) }
        remember(saved, for: identity)
        readingRevision += 1
        lastOutcome = .init(localTranslationCalls: 0, cacheHit: true)
        return saved
    }
    /// A history file contains original messages only. Reading one may repeat a
    /// known word, but restoring the archive must not count as new exposure.
    func restoredFromHistory(_ identity: ImmersionRequestIdentity) throws -> Bool {
        let writer = cacheWriter
        guard !writer.shouldAbort else { throw CancellationError() }
        guard let vault = cacheVault, let id = UUID(uuidString: identity.messageID) else { return false }
        return try vault.readTransaction(shouldAbort: { writer.shouldAbort }) {
            guard let data = try vault.get("imported", id.uuidString.lowercased()) else { return false }
            let message = try JSONDecoder().decode(HistoryBackupMessage.self, from: data)
            guard message.id == id, message.text.utf8.elementsEqual(identity.text.utf8) else {
                throw MessageVault.Failure.invalidRecord
            }
            return true
        }
    }
    struct ClassifiedGroup: Sendable {
        let range: Range<String.Index>
        let text: String
        let language: String
        let inputScript: InputScript
        let romanizedAssessment: RomanizedAssessment?

        init(
            range: Range<String.Index>, text: String, language: String,
            inputScript: InputScript = .native, romanizedAssessment: RomanizedAssessment? = nil
        ) {
            self.range = range
            self.text = text
            self.language = language
            self.inputScript = inputScript
            self.romanizedAssessment = romanizedAssessment
        }
    }

    private func romanizedAssessmentForSegment(
        _ segment: String, detector: MessageLanguage
    ) async -> RomanizedAssessment? {
        if customIdentify {
            if let raw = try? await identify(segment), RomanizedScriptShield.parseExplicitLatnBase(raw) != nil {
                return RomanizedScriptShield.assess(
                    segment, rawHypotheses: [(raw, 0.95)], source: pair.source, target: pair.target)
            }
            return RomanizedScriptShield.assess(segment, source: pair.source, target: pair.target)
        }
        return await detector.assessRomanized(segment, source: pair.source, target: pair.target)
    }

    nonisolated private static func mergeClassifiedGroup(
        _ group: ClassifiedGroup, range: Range<String.Index>, in text: String, into groups: inout [ClassifiedGroup]
    ) {
        if let last = groups.last, last.language == group.language,
            last.inputScript == .native && group.inputScript == .native
        {
            let merged = last.range.lowerBound..<range.upperBound
            groups[groups.count - 1] = ClassifiedGroup(
                range: merged, text: String(text[merged]), language: group.language)
        } else {
            groups.append(group)
        }
    }

    nonisolated private static func finalizeClassifiedGroups(
        _ groups: [ClassifiedGroup], text: String
    ) -> [ClassifiedGroup] {
        if groups.count == 1, let only = groups.first {
            return [
                ClassifiedGroup(
                    range: text.startIndex..<text.endIndex, text: text, language: only.language,
                    inputScript: only.inputScript, romanizedAssessment: only.romanizedAssessment)
            ]
        }
        return groups
    }

    nonisolated private static func classifySingleOffMain(
        _ segment: String, range: Range<String.Index>, detector: MessageLanguage, source: String, target: String
    ) async -> ClassifiedGroup {
        let raw = MessageLanguage.identifyRawHypothesesSync(segment)
        if let assessment = RomanizedScriptShield.assess(
            segment, rawHypotheses: raw, source: source, target: target)
        {
            return ClassifiedGroup(
                range: range, text: segment, language: assessment.language,
                inputScript: .romanized, romanizedAssessment: assessment)
        }
        let lang = await detector.classifySegment(segment, source: source, target: target, customIdentify: nil)
        return ClassifiedGroup(range: range, text: segment, language: lang)
    }

    private func classifySingleWithCustomIdentify(
        _ segment: String, range: Range<String.Index>, detector: MessageLanguage,
        custom: @escaping @MainActor (String) async throws -> String?
    ) async -> ClassifiedGroup {
        if let assessment = await romanizedAssessmentForSegment(segment, detector: detector) {
            return ClassifiedGroup(
                range: range, text: segment, language: assessment.language,
                inputScript: .romanized, romanizedAssessment: assessment)
        }
        let lang = await detector.classifySegment(
            segment, source: pair.source, target: pair.target, customIdentify: custom)
        return ClassifiedGroup(range: range, text: segment, language: lang)
    }

    func classifiedGroups(in text: String, forcedInput: String?) async -> [ClassifiedGroup] {
        let activeSource = pair.source
        let activeTarget = pair.target
        if let forced = forcedInput {
            return await Task.detached(priority: .userInitiated) {
                if RomanizedScriptShield.tier(for: forced) != nil,
                    !ScriptKind.containsNonLatinLetters(text),
                    let assessment = RomanizedScriptShield.assess(text, source: activeSource, target: activeTarget),
                    assessment.language == forced
                {
                    return [
                        ClassifiedGroup(
                            range: text.startIndex..<text.endIndex, text: text, language: forced,
                            inputScript: .romanized, romanizedAssessment: assessment)
                    ]
                }
                return [ClassifiedGroup(range: text.startIndex..<text.endIndex, text: text, language: forced)]
            }.value
        }
        let detector = MessageLanguage()
        if !customIdentify {
            return await Task.detached(priority: .userInitiated) {
                let spans = MessageLanguage.sentenceSpans(in: text)
                if spans.count <= 1 {
                    return [
                        await Self.classifySingleOffMain(
                            text, range: text.startIndex..<text.endIndex, detector: detector,
                            source: activeSource, target: activeTarget)
                    ]
                }
                var groups: [ClassifiedGroup] = []
                for span in spans {
                    let group = await Self.classifySingleOffMain(
                        span.text, range: span.range, detector: detector,
                        source: activeSource, target: activeTarget)
                    Self.mergeClassifiedGroup(group, range: span.range, in: text, into: &groups)
                }
                return Self.finalizeClassifiedGroups(groups, text: text)
            }.value
        }
        let spans = await Task.detached(priority: .userInitiated) { MessageLanguage.sentenceSpans(in: text) }.value
        let custom: @MainActor (String) async throws -> String? = { @MainActor [weak self] segment in
            guard let self else { return nil }
            return try await self.identify(segment)
        }
        if spans.count <= 1 {
            return [
                await classifySingleWithCustomIdentify(
                    text, range: text.startIndex..<text.endIndex, detector: detector, custom: custom)
            ]
        }
        var groups: [ClassifiedGroup] = []
        for span in spans {
            let group = await classifySingleWithCustomIdentify(
                span.text, range: span.range, detector: detector, custom: custom)
            Self.mergeClassifiedGroup(group, range: span.range, in: text, into: &groups)
        }
        return Self.finalizeClassifiedGroups(groups, text: text)
    }

    func resolveReverseMeaning(
        _ targetText: String, active: UUID, timeout: Duration, priority: Bool, valid: () -> Bool
    ) async -> String {
        let reversePair = TranslationPair(source: pair.target, target: pair.source)
        guard reversePair.valid else { return targetText }
        if case .directBypass(let bypassed, _) = SlangTranslationAugmenter.augment(
            sourceLang: reversePair.source,
            targetLang: reversePair.target,
            text: targetText,
            packProvider: { SlangPackStore.shared.reader(for: $0) }
        ) {
            let trimmed = bypassed.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty, trimmed.utf8.count <= FullMessageBudget.recordBytes {
                return trimmed
            }
        }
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

    func targetTranslation(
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

    private func commitDirectSlangBypassIfAvailable(
        identity: ImmersionRequestIdentity,
        input: String,
        active: UUID,
        isRestored: Bool
    ) async -> (handled: Bool, value: FullMessageTranslation?) {
        guard
            case .directBypass(let bypassed, _) = SlangTranslationAugmenter.augment(
                sourceLang: input,
                targetLang: pair.target,
                text: identity.text,
                packProvider: { SlangPackStore.shared.reader(for: $0) }
            )
        else {
            return (false, nil)
        }
        let cleanPractice = bypassed.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanPractice.isEmpty, cleanPractice.utf8.count <= FullMessageBudget.recordBytes else {
            return (false, nil)
        }
        guard quotaPreCheckBeforeTranslation(for: identity, isRestoredHistory: isRestored) else {
            return (true, nil)
        }
        defer { quotaReleasePendingImmersion(for: identity) }
        let meaningText: String
        if input != pair.source,
            case .directBypass(let bypassedMeaning, _) = SlangTranslationAugmenter.augment(
                sourceLang: input,
                targetLang: pair.source,
                text: identity.text,
                packProvider: { SlangPackStore.shared.reader(for: $0) }
            )
        {
            meaningText = bypassedMeaning
        } else {
            meaningText = identity.text
        }
        let base = FullMessageTranslation(
            original: identity.text, practiceText: cleanPractice, meaningText: meaningText,
            inputLanguage: input, practiceLanguage: pair.target, meaningLanguage: pair.source)
        let committed = await finishFullMessageCommit(
            base: base, identity: identity, active: active, providerCalls: 0,
            isRestoredHistory: isRestored)
        return (true, committed)
    }

    func translateFullMessage(_ identity: ImmersionRequestIdentity) async -> FullMessageTranslation? {
        let active = epoch
        func valid() -> Bool { isActiveIdentity(identity, active: active) }
        func fail(_ phase: Phase, calls: Int) -> FullMessageTranslation? {
            guard valid() else { return nil }
            phases[identity] = phase
            // A provider failure remains an explicit retry across eviction and
            // restart. Cancellation/timeout/model availability never becomes durable.
            if calls > 0 && phase == .failed { saveFailure(phase, identity: identity) }
            touchResident(identity)
            lastOutcome = .init(localTranslationCalls: calls)
            return nil
        }
        guard valid(), pair.valid else { return nil }
        phases[identity] = .translating
        touchResident(identity)
        lastOutcome = nil
        guard !identity.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            identity.text.utf8.count <= FullMessageBudget.sourceBytes
        else { return fail(.failed, calls: 0) }
        let groups = await classifiedGroups(in: identity.text, forcedInput: identity.inputLanguage)
        guard valid() else { return nil }
        if groups.count == 1, let single = groups.first {
            if single.inputScript == .romanized {
                return await translateRomanizedFullMessage(identity, group: single, active: active)
            }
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
                lastOutcome = .init(localTranslationCalls: 0)
                return value
            }
            let requestedPair = TranslationPair(source: input, target: pair.target)
            let isRestored = (try? restoredFromHistory(identity)) == true
            let bypass = await commitDirectSlangBypassIfAvailable(
                identity: identity, input: input, active: active, isRestored: isRestored)
            if bypass.handled { return bypass.value }
            switch await checkDirectionInstalledAndQuota(
                identity: identity, direction: requestedPair, active: active, isRestoredHistory: isRestored)
            {
            case .proceed: break
            case .failed(let phase): return fail(phase, calls: 0)
            case .paused, .aborted: return nil
            }
            defer { quotaReleasePendingImmersion(for: identity) }
            var providerCalls = 0
            do {
                providerCalls += 1
                let actual = try await enqueue(
                    identity.text, pair: requestedPair, epoch: active, timeout: fullTranslationTimeout,
                    priority: visibleTranslations[identity] != nil)
                guard valid() else { return nil }
                guard !actual.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                    actual.utf8.count <= FullMessageBudget.recordBytes
                else { return fail(.failed, calls: 1) }
                let base = FullMessageTranslation(
                    original: identity.text, practiceText: actual, meaningText: identity.text, inputLanguage: input,
                    practiceLanguage: pair.target, meaningLanguage: pair.source)
                return await finishFullMessageCommit(
                    base: base, identity: identity, active: active, providerCalls: providerCalls,
                    isRestoredHistory: isRestored)
            } catch is CancellationError { return nil } catch ProviderError.cancelled { return nil } catch ProviderError
                .modelNotReady
            { return fail(.needsDownload, calls: 0) } catch ProviderError.unsupported {
                return fail(.unsupported, calls: 0)
            } catch ProviderError.preparation {
                return fail(.failed, calls: 0)
            } catch ProviderError.timedOut {
                return fail(.timedOut, calls: providerCalls)
            } catch { return fail(.failed, calls: providerCalls) }
        }

        // Mixed multi-sentence message: normalize Tier 1 Romanized pieces locally, verify
        // required forward directions up front, keep pure-target sentences verbatim, and abstain
        // cleanly on Tier 2-4 or OOV Romanized pieces.
        let normalizedByGroup = await normalizeRomanizedGroups(groups)
        guard valid() else { return nil }
        var checkedPairs = Set<TranslationPair>()
        for (idx, group) in groups.enumerated() {
            let groupLang = LocalLanguageCatalog.codes.contains(group.language) ? group.language : pair.source
            if group.inputScript == .romanized {
                if normalizedByGroup[idx] != nil {
                    guard groupLang != pair.target else { continue }
                } else {
                    continue
                }
            }
            guard groupLang != pair.target else { continue }
            let direction = TranslationPair(source: groupLang, target: pair.target)
            guard checkedPairs.insert(direction).inserted else { continue }
            requiredPairs[identity] = direction
            let observed = await modelStatus(direction)
            guard valid() else { return nil }
            availability = observed
            guard observed == .installed else {
                if observed == .downloadable, !missingPairs.contains(direction) {
                    missingPairs.append(direction)
                }
                return fail(observed == .unsupported ? .unsupported : .needsDownload, calls: 0)
            }
        }
        let isRestoredMixed = (try? restoredFromHistory(identity)) == true
        if !checkedPairs.isEmpty,
            !quotaPreCheckBeforeTranslation(for: identity, isRestoredHistory: isRestoredMixed)
        {
            return nil
        }
        defer { quotaReleasePendingImmersion(for: identity) }
        var providerCalls = 0
        var practice = ""
        var meaning = ""
        var cursor = identity.text.startIndex
        do {
            for (idx, group) in groups.enumerated() {
                let gap = String(identity.text[cursor..<group.range.lowerBound])
                practice += gap
                meaning += gap
                let groupLang = LocalLanguageCatalog.codes.contains(group.language) ? group.language : pair.source
                if group.inputScript == .romanized {
                    guard let norm = normalizedByGroup[idx] else {
                        practice += group.text
                        meaning += group.text
                        cursor = group.range.upperBound
                        continue
                    }
                    if groupLang == pair.target {
                        practice += norm.normalizedText
                        let reversed = await resolveReverseMeaning(
                            norm.normalizedText, active: active, timeout: fullTranslationTimeout,
                            priority: visibleTranslations[identity] != nil, valid: valid)
                        guard valid() else { return nil }
                        meaning += reversed
                    } else {
                        providerCalls += 1
                        let actual = try await enqueue(
                            norm.normalizedText, pair: TranslationPair(source: groupLang, target: pair.target),
                            epoch: active, timeout: fullTranslationTimeout,
                            priority: visibleTranslations[identity] != nil
                        ).trimmingCharacters(in: .whitespacesAndNewlines)
                        guard valid() else { return nil }
                        if TranslationIntegrityGuard.isValidRomanizedTranslation(
                            rawOriginal: group.text, normalizedNative: norm.normalizedText, practiceText: actual,
                            inputLanguage: groupLang, targetLanguage: pair.target)
                        {
                            practice += actual
                        } else {
                            practice += group.text
                        }
                        meaning += group.text
                    }
                } else if groupLang == pair.target {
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
                        return fail(.failed, calls: providerCalls)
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
            else { return fail(.failed, calls: providerCalls) }
            let base = FullMessageTranslation(
                original: identity.text, practiceText: practice, meaningText: meaning, inputLanguage: pair.source,
                practiceLanguage: pair.target, meaningLanguage: pair.source)
            return await finishFullMessageCommit(
                base: base, identity: identity, active: active, providerCalls: providerCalls,
                isRestoredHistory: isRestoredMixed || checkedPairs.isEmpty)
        } catch is CancellationError { return nil } catch ProviderError.cancelled { return nil } catch ProviderError
            .modelNotReady
        { return fail(.needsDownload, calls: 0) } catch ProviderError.unsupported {
            return fail(.unsupported, calls: 0)
        } catch ProviderError.preparation {
            return fail(.failed, calls: 0)
        } catch ProviderError.timedOut {
            return handleTimeoutInFullMessage(identity: identity, calls: providerCalls)
        } catch { return fail(.failed, calls: providerCalls) }
    }
    private func handleTimeoutInFullMessage(
        identity: ImmersionRequestIdentity, calls: Int
    ) -> FullMessageTranslation? {
        guard isForegroundActive() else {
            phases.removeValue(forKey: identity)
            return nil
        }
        phases[identity] = .timedOut
        touchResident(identity)
        lastOutcome = .init(localTranslationCalls: calls)
        return nil
    }
    private func unknownIncrementalTokens(
        _ tokens: [IncrementalWords.Token],
        knownKeys: Set<String>,
        isRestored: Bool,
        distinctScripts: Bool,
        input: String
    ) async -> [IncrementalWords.Token] {
        guard !isRestored else { return [] }
        let candidateTokens = tokens.filter { !knownKeys.contains($0.key) }
        guard !distinctScripts && !customIdentify else { return candidateTokens }
        let detector = MessageLanguage()
        let targetCode = pair.target
        let tokenTexts = candidateTokens.map(\.text)
        let matchedFlags = await Task.detached(priority: .userInitiated) {
            tokenTexts.map { detector.matchesShortTarget($0, target: targetCode, source: input) }
        }.value
        return zip(candidateTokens, matchedFlags).compactMap { $1 ? nil : $0 }
    }

    private func handleShallowError(_ error: Error, identity: ImmersionRequestIdentity) -> FullMessageTranslation? {
        let isTimeout = (error as? ProviderError) == .timedOut
        guard !isTimeout || isForegroundActive() else {
            phases.removeValue(forKey: identity)
            return nil
        }
        let phase: Phase = isTimeout ? .timedOut : .failed
        phases[identity] = phase
        touchResident(identity)
        if phase == .failed {
            saveFailure(phase, identity: identity)
        }
        return nil
    }
    func translateMessage(_ identity: ImmersionRequestIdentity) async -> FullMessageTranslation? {
        if mode == .fullMessages { return await translateFullMessage(identity) }
        let active = epoch
        func valid() -> Bool { isActiveIdentity(identity, active: active) }
        guard valid(), pair.valid, !identity.text.isEmpty, identity.text.utf8.count <= FullMessageBudget.sourceBytes
        else { return nil }
        phases[identity] = .translating
        touchResident(identity)
        var providerCalls = 0
        let deadline = ContinuousClock.now.advanced(by: fullTranslationTimeout)
        do {
            if let plan = try savedPlan(identity) {
                if shouldHealEmptyShallowPlan(plan, cached: nil, identity: identity) {
                    removeStaleEmptyPlan(identity)
                } else {
                    let value = try await rebuild(plan, identity: identity)
                    guard valid() else { return nil }
                    try commit(value, plan: plan, introduced: nil, identity: identity)
                    remember(value, for: identity)
                    readingRevision += 1
                    lastOutcome = .init(localTranslationCalls: 0, cacheHit: true)
                    return value
                }
            }
            let groups = await classifiedGroups(in: identity.text, forcedInput: identity.inputLanguage)
            guard valid() else { return nil }
            if groups.count == 1, let single = groups.first, single.inputScript == .romanized {
                return try await translateRomanizedIncremental(
                    identity, group: single, active: active, deadline: deadline)
            }
            if groups.allSatisfy({ $0.inputScript == .romanized }) {
                let input =
                    LocalLanguageCatalog.codes.contains(groups.first?.language ?? "")
                    ? groups.first!.language : pair.source
                let value = compose([], input: input, identity: identity)
                let plan = MessagePlan(originalSHA256: originalHash(identity), input: input, spans: [])
                try commit(value, plan: plan, introduced: nil, identity: identity)
                guard valid() else { return nil }
                remember(value, for: identity)
                readingRevision += 1
                lastOutcome = .init(localTranslationCalls: 0)
                return value
            }
            let input: String = {
                if groups.allSatisfy({ $0.language == pair.target && $0.inputScript == .native }) { return pair.target }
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
                ? groups.filter { $0.language == pair.target || $0.inputScript == .romanized }
                    .map { NSRange($0.range, in: identity.text) }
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
            let isRestored = try restoredFromHistory(identity)
            let unknown = await unknownIncrementalTokens(
                tokens, knownKeys: Set(known.keys), isRestored: isRestored,
                distinctScripts: distinctScripts, input: input)
            let distinctTokenCount = Set(tokens.map(\.key)).count
            let candidates = IncrementalWords.candidates(
                unknown,
                messageID: identity.messageID,
                spacedBoosts: spacedCandidateBoosts(source: input, target: pair.target))
            guard
                await applyShallowDirectionAndQuota(
                    identity: identity, input: input, hasTokens: !tokens.isEmpty,
                    hasKnownWords: !known.isEmpty, hasUnknownCandidates: !candidates.isEmpty,
                    isRestoredHistory: isRestored, active: active)
            else { return nil }
            defer { quotaReleasePendingImmersion(for: identity) }
            var introduced: IntroducedWord?
            switch try await selectAttestedNativeWord(
                identity: identity, input: input, distinctTokenCount: distinctTokenCount,
                candidates: candidates, active: active, deadline: deadline)
            {
            case .aborted:
                return nil
            case .selected(let word, let calls):
                providerCalls += calls
                if let word {
                    known[word.key] = word
                    introduced = word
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
            try commit(value, plan: plan, introduced: introduced, identity: identity, recordExposure: !isRestored)
            guard valid() else { return nil }
            remember(value, for: identity)
            if !words.isEmpty || introduced != nil {
                quotaCommitSuccessfulImmersion(for: identity, isRestoredHistory: isRestored)
            }
            readingRevision += 1
            lastOutcome = .init(localTranslationCalls: providerCalls)
            return value
        } catch is CancellationError { return nil } catch ProviderError.cancelled { return nil } catch ProviderError
            .modelNotReady
        {
            guard valid() else { return nil }
            phases[identity] = .needsDownload
            touchResident(identity)
            return nil
        } catch ProviderError.unsupported {
            guard valid() else { return nil }
            phases[identity] = .unsupported
            touchResident(identity)
            return nil
        } catch {
            guard valid() else { return nil }
            return handleShallowError(error, identity: identity)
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
        guard !cacheWriter.isPausedOrBackgrounded else { return nil }
        startWarming()
        return warmTask
    }
}
