import Foundation
import VipiCore

struct LiveComposerSpokenSpan: Equatable, Sendable {
    let text: String
    let language: String
}

struct LiveComposerShallowSeed: Equatable, Sendable {
    struct Span: Equatable, Sendable {
        let start: Int
        let length: Int
        let key: String
    }

    let inputLanguage: String
    let spans: [Span]
    let introduced: IntroducedWord?
}

struct LiveComposerPreview: Equatable, Sendable {
    let originalText: String
    let displayText: String
    let spokenSpans: [LiveComposerSpokenSpan]
    let spokenLanguage: String
    let pauseBetweenSpans: Bool
    let isReverseMeaningCheck: Bool
    let translation: FullMessageTranslation
    let shallowSeed: LiveComposerShallowSeed?
    let pair: TranslationPair
    let mode: ImmersionMode

    var hasSpeakableAudio: Bool {
        !spokenSpans.isEmpty && spokenSpans.contains { SpeechChunks.hasSpokenContent($0.text) }
    }
}

// MARK: - Read-Only Draft Translation & Send Handoff

extension ConversationImmersion {
    /// Translates `draft` strictly on-device without writing `IntroducedWords` or
    /// `MessageVault` caches, and without queueing model downloads (`missingPairs`).
    func translateDraftReadOnly(_ draft: String, seedMessageID: String) async -> LiveComposerPreview? {
        let activeEpoch = epoch
        let activePair = pair
        let activeMode = mode
        func valid() -> Bool {
            !closed && activeEpoch == epoch && activePair == pair && activeMode == mode && !Task.isCancelled
        }

        guard valid(), activePair.valid,
            !draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
            draft.utf8.count <= FullMessageBudget.sourceBytes
        else { return nil }

        let timeout = min(fullTranslationTimeout, .seconds(8))
        let groups = await classifiedGroups(in: draft, forcedInput: nil)
        guard valid() else { return nil }

        if activeMode == .fullMessages {
            return await translateFullDraftReadOnly(
                draft, groups: groups, activeEpoch: activeEpoch, activePair: activePair,
                timeout: timeout, valid: valid)
        }
        return await translateShallowDraftReadOnly(
            draft, seedMessageID: seedMessageID, groups: groups, activeEpoch: activeEpoch,
            activePair: activePair, timeout: timeout, valid: valid)
    }

    /// Seeds the exact `FullMessageTranslation` (and commits shallow word plans only
    /// once the user actually sends) so the outgoing bubble lands with zero flicker.
    func seedOutgoingTranslation(_ prepared: LiveComposerPreview, messageID: String) {
        guard !closed, pair.valid,
            prepared.pair == pair,
            prepared.mode == mode,
            prepared.translation.practiceLanguage == pair.target,
            prepared.translation.meaningLanguage == pair.source
        else { return }

        let targetIdentity = identity(messageID: messageID, text: prepared.originalText)
        guard translations[targetIdentity] == nil else { return }
        let alreadyTarget = prepared.translation.inputLanguage == prepared.translation.practiceLanguage
        let hasImmersedContent = (prepared.mode == .fullMessages) || !(prepared.translation.words ?? []).isEmpty
        let needsQuotaCommit = !alreadyTarget && hasImmersedContent
        if needsQuotaCommit {
            guard quotaPreCheckBeforeTranslation(for: targetIdentity, isAlreadyTargetLanguage: false) else {
                return
            }
        }
        defer {
            if needsQuotaCommit {
                quotaReleasePendingImmersion(for: targetIdentity)
            }
        }

        if mode == .incremental, let shallowSeed = prepared.shallowSeed {
            commitIncrementalOutgoingSeed(
                prepared: prepared,
                targetIdentity: targetIdentity,
                shallowSeed: shallowSeed,
                needsQuotaCommit: needsQuotaCommit
            )
        } else {
            guard encodedTranslation(prepared.translation, identity: targetIdentity) != nil else { return }
            saveTranslation(prepared.translation, identity: targetIdentity)
            remember(prepared.translation, for: targetIdentity)
            if needsQuotaCommit {
                quotaCommitSuccessfulImmersion(for: targetIdentity, isAlreadyTargetLanguage: false)
            }
            readingRevision += 1
        }
        if alreadyTarget {
            recordProducedOutgoing(
                text: prepared.translation.practiceText,
                provenanceID: "m:" + messageID.lowercased()
            )
        }
    }

    private func commitIncrementalOutgoingSeed(
        prepared: LiveComposerPreview,
        targetIdentity: ImmersionRequestIdentity,
        shallowSeed: LiveComposerShallowSeed,
        needsQuotaCommit: Bool
    ) {
        let plan = MessagePlan(
            originalSHA256: originalHash(targetIdentity),
            input: shallowSeed.inputLanguage,
            spans: shallowSeed.spans.map { .init(start: $0.start, length: $0.length, key: $0.key) }
        )
        if let vault = cacheVault {
            guard !cacheWriter.shouldAbort,
                encodedTranslation(prepared.translation, identity: targetIdentity) != nil,
                (try? JSONEncoder().encode(plan)) != nil
            else { return }
            if needsQuotaCommit {
                quotaCommitSuccessfulImmersion(for: targetIdentity, isAlreadyTargetLanguage: false)
            }
            persistShallowSeedOffMain(
                prepared: prepared, targetIdentity: targetIdentity, plan: plan,
                shallowSeed: shallowSeed, vault: vault)
            return
        }
        var introducedToCommit = shallowSeed.introduced
        if let introduced = shallowSeed.introduced,
            let existing = try? introducedWords.word(
                source: introduced.source, target: introduced.target, key: introduced.key)
        {
            guard existing.translation == introduced.translation else { return }
            introducedToCommit = nil
        }
        do {
            try commit(
                prepared.translation, plan: plan, introduced: introducedToCommit, identity: targetIdentity,
                recordExposure: true)
            remember(prepared.translation, for: targetIdentity)
            if needsQuotaCommit {
                quotaCommitSuccessfulImmersion(for: targetIdentity, isAlreadyTargetLanguage: false)
            }
            readingRevision += 1
        } catch {
            return
        }
    }

    func persistShallowSeedOffMain(
        prepared: LiveComposerPreview,
        targetIdentity: ImmersionRequestIdentity,
        plan: MessagePlan,
        shallowSeed: LiveComposerShallowSeed,
        vault: MessageVault
    ) {
        let writer = cacheWriter
        guard !writer.shouldAbort,
            let encoded = encodedTranslation(prepared.translation, identity: targetIdentity),
            let encodedPlan = try? JSONEncoder().encode(plan)
        else { return }
        let planStorageKey = planKey(targetIdentity)
        let translationKey = durableKey(targetIdentity)
        let now = exposureClock()
        let activePair = pair
        let activeMode = mode
        let translationValue = prepared.translation
        let messageIDValue = targetIdentity.messageID
        let introducedCandidate = shallowSeed.introduced
        let writeTask = Task.detached(priority: .userInitiated) { [weak self] in
            guard !writer.shouldAbort else { return }
            let committed =
                await writer.run { () -> Bool in
                    guard !writer.shouldAbort else { return false }
                    do {
                        return try vault.transaction(shouldAbort: { writer.shouldAbort }) {
                            guard !writer.shouldAbort else { throw CancellationError() }
                            var introducedToCommit = introducedCandidate
                            if let introduced = introducedCandidate {
                                let existing = try IntroducedWords.storedWord(
                                    vault: vault, source: introduced.source, target: introduced.target,
                                    key: introduced.key)
                                if let existing {
                                    guard existing.translation == introduced.translation else { return false }
                                    introducedToCommit = nil
                                }
                            }
                            if let introduced = introducedToCommit {
                                let id = vault.opaqueID(
                                    scope: "introduced-word-v1",
                                    value: [introduced.source, introduced.target, introduced.key]
                                        .joined(separator: "\u{0}"))
                                try vault.put("introduced-word", id, JSONEncoder().encode(introduced))
                            }
                            try SpacedExposureStore.recordChatEncountersInTransaction(
                                vault,
                                sourceLanguage: translationValue.inputLanguage,
                                targetLanguage: translationValue.practiceLanguage,
                                words: translationValue.words ?? [],
                                messageID: messageIDValue,
                                now: now
                            )
                            try vault.put("message-word-plan", planStorageKey, encodedPlan)
                            try vault.put("full-message-translation", translationKey, encoded)
                            try vault.remove("full-message-translation-failure", translationKey)
                            return true
                        }
                    } catch {
                        return false
                    }
                } == true
            if committed {
                await MainActor.run { [weak self] in
                    guard let self, !self.closed, !writer.shouldAbort, self.pair == activePair, self.mode == activeMode
                    else { return }
                    if self.translations[targetIdentity] == nil {
                        self.remember(translationValue, for: targetIdentity)
                        self.readingRevision += 1
                    }
                    Task { @MainActor [weak self] in
                        await self?.reloadEncounteredVocabAsync()
                    }
                }
            }
        }
        trackCacheWrite(writeTask)
    }

    private func resolveReadOnlyReverseMeaning(
        _ targetText: String, activeEpoch: UUID, activePair: TranslationPair,
        timeout: Duration, valid: () -> Bool
    ) async -> String? {
        let reversePair = TranslationPair(source: activePair.target, target: activePair.source)
        guard reversePair.valid else { return nil }
        let status = await modelStatus(reversePair)
        guard valid(), status == .installed else { return nil }
        do {
            let translated = try await enqueue(
                targetText, pair: reversePair, epoch: activeEpoch, timeout: timeout, priority: true
            ).trimmingCharacters(in: .whitespacesAndNewlines)
            guard valid(), !translated.isEmpty, translated.utf8.count <= FullMessageBudget.recordBytes else {
                return nil
            }
            return translated
        } catch {
            return nil
        }
    }

    private func refreshReadOnlyReading(_ value: FullMessageTranslation) async -> FullMessageTranslation {
        let preliminary = FullSentenceReadings.state(
            text: value.practiceText, language: value.practiceLanguage, reading: nil)
        let reading: FullReading?
        let failure: FullReading.Failure?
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
        return value.withReading(state.status == .available ? reading?.text : nil, state: state)
    }

    private func buildReverseTargetPreview(
        draft: String,
        targetPracticeText: String,
        activeEpoch: UUID,
        activePair: TranslationPair,
        timeout: Duration,
        requireReverseTranslation: Bool,
        mode: ImmersionMode,
        valid: () -> Bool
    ) async -> LiveComposerPreview? {
        let meaning = await resolveReadOnlyReverseMeaning(
            targetPracticeText, activeEpoch: activeEpoch, activePair: activePair,
            timeout: timeout, valid: valid)
        guard valid() else { return nil }
        if requireReverseTranslation && meaning == nil { return nil }
        let resolvedMeaning = meaning ?? targetPracticeText
        let base = FullMessageTranslation(
            original: draft, practiceText: targetPracticeText, meaningText: resolvedMeaning,
            inputLanguage: activePair.target, practiceLanguage: activePair.target, meaningLanguage: activePair.source)
        let value = await refreshReadOnlyReading(base)
        guard valid() else { return nil }
        return LiveComposerPreview(
            originalText: draft,
            displayText: resolvedMeaning,
            spokenSpans: [.init(text: targetPracticeText, language: activePair.target)],
            spokenLanguage: activePair.target,
            pauseBetweenSpans: false,
            isReverseMeaningCheck: meaning != nil,
            translation: value,
            shallowSeed: mode == .incremental
                ? LiveComposerShallowSeed(inputLanguage: activePair.target, spans: [], introduced: nil) : nil,
            pair: activePair,
            mode: mode
        )
    }

    private func areMixedDraftPairsInstalled(
        groups: [ClassifiedGroup],
        normalizedByGroup: [Int: NormalizationResult],
        activePair: TranslationPair,
        valid: () -> Bool
    ) async -> Bool {
        var checkedPairs = Set<TranslationPair>()
        for (idx, group) in groups.enumerated() {
            if group.inputScript == .romanized && normalizedByGroup[idx] == nil { continue }
            let groupLang = LocalLanguageCatalog.codes.contains(group.language) ? group.language : activePair.source
            guard groupLang != activePair.target else { continue }
            let direction = TranslationPair(source: groupLang, target: activePair.target)
            guard checkedPairs.insert(direction).inserted else { continue }
            guard direction.valid, await modelStatus(direction) == .installed, valid() else { return false }
        }
        return true
    }

    private func translateFullDraftReadOnly(
        _ draft: String,
        groups: [ClassifiedGroup],
        activeEpoch: UUID,
        activePair: TranslationPair,
        timeout: Duration,
        valid: () -> Bool
    ) async -> LiveComposerPreview? {
        if groups.count == 1, let single = groups.first {
            let input = LocalLanguageCatalog.codes.contains(single.language) ? single.language : activePair.source
            var sourceForTranslation = draft
            var romanizedNative: String?

            if single.inputScript == .romanized {
                guard let assessment = single.romanizedAssessment,
                    let normalized = await RomanizedNormalizer.shared.normalizeAsync(draft, assessment: assessment)
                else { return nil }
                guard valid() else { return nil }
                if input == activePair.target {
                    return await buildReverseTargetPreview(
                        draft: draft, targetPracticeText: normalized.normalizedText,
                        activeEpoch: activeEpoch, activePair: activePair, timeout: timeout,
                        requireReverseTranslation: false, mode: .fullMessages, valid: valid)
                }
                romanizedNative = normalized.normalizedText
                sourceForTranslation = normalized.normalizedText
            } else if input == activePair.target {
                return await buildReverseTargetPreview(
                    draft: draft, targetPracticeText: draft,
                    activeEpoch: activeEpoch, activePair: activePair, timeout: timeout,
                    requireReverseTranslation: true, mode: .fullMessages, valid: valid)
            }

            let direction = TranslationPair(source: input, target: activePair.target)
            guard direction.valid, await modelStatus(direction) == .installed, valid() else { return nil }
            do {
                let actual = try await enqueue(
                    sourceForTranslation, pair: direction, epoch: activeEpoch, timeout: timeout, priority: true
                ).trimmingCharacters(in: .whitespacesAndNewlines)
                guard valid(), !actual.isEmpty, actual.utf8.count <= FullMessageBudget.recordBytes else { return nil }
                if let native = romanizedNative,
                    !TranslationIntegrityGuard.isValidRomanizedTranslation(
                        rawOriginal: draft, normalizedNative: native, practiceText: actual,
                        inputLanguage: input, targetLanguage: activePair.target)
                {
                    return nil
                }
                let base = FullMessageTranslation(
                    original: draft, practiceText: actual, meaningText: draft, inputLanguage: input,
                    practiceLanguage: activePair.target, meaningLanguage: activePair.source)
                let value = await refreshReadOnlyReading(base)
                guard valid() else { return nil }
                return LiveComposerPreview(
                    originalText: draft, displayText: actual,
                    spokenSpans: [.init(text: actual, language: activePair.target)],
                    spokenLanguage: activePair.target, pauseBetweenSpans: false,
                    isReverseMeaningCheck: false, translation: value, shallowSeed: nil,
                    pair: activePair, mode: .fullMessages)
            } catch {
                return nil
            }
        }

        // Mixed multi-sentence draft: verify required installed pairs before calling enqueue.
        let normalizedByGroup = await normalizeRomanizedGroups(groups)
        guard valid(),
            await areMixedDraftPairsInstalled(
                groups: groups, normalizedByGroup: normalizedByGroup, activePair: activePair, valid: valid)
        else { return nil }

        var practice = ""
        var meaning = ""
        var cursor = draft.startIndex
        do {
            for (idx, group) in groups.enumerated() {
                let gap = String(draft[cursor..<group.range.lowerBound])
                practice += gap
                meaning += gap
                let groupLang = LocalLanguageCatalog.codes.contains(group.language) ? group.language : activePair.source
                let sourceSegment = normalizedByGroup[idx]?.normalizedText ?? group.text
                if group.inputScript == .romanized && normalizedByGroup[idx] == nil {
                    practice += group.text
                    meaning += group.text
                } else if groupLang == activePair.target {
                    practice += sourceSegment
                    let reversed = await resolveReadOnlyReverseMeaning(
                        sourceSegment, activeEpoch: activeEpoch, activePair: activePair,
                        timeout: timeout, valid: valid)
                    guard valid() else { return nil }
                    meaning += reversed ?? sourceSegment
                } else {
                    let actual = try await enqueue(
                        sourceSegment, pair: TranslationPair(source: groupLang, target: activePair.target),
                        epoch: activeEpoch, timeout: timeout, priority: true
                    ).trimmingCharacters(in: .whitespacesAndNewlines)
                    guard valid(), !actual.isEmpty else { return nil }
                    if let norm = normalizedByGroup[idx],
                        !TranslationIntegrityGuard.isValidRomanizedTranslation(
                            rawOriginal: group.text, normalizedNative: norm.normalizedText, practiceText: actual,
                            inputLanguage: groupLang, targetLanguage: activePair.target)
                    {
                        practice += group.text
                    } else {
                        practice += actual
                    }
                    meaning += group.text
                }
                cursor = group.range.upperBound
            }
            let tail = String(draft[cursor...])
            practice += tail
            meaning += tail
            guard !practice.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                practice.utf8.count <= FullMessageBudget.recordBytes,
                meaning.utf8.count <= FullMessageBudget.recordBytes
            else { return nil }

            let base = FullMessageTranslation(
                original: draft, practiceText: practice, meaningText: meaning, inputLanguage: activePair.source,
                practiceLanguage: activePair.target, meaningLanguage: activePair.source)
            let value = await refreshReadOnlyReading(base)
            guard valid() else { return nil }

            let allTarget = groups.allSatisfy {
                (LocalLanguageCatalog.codes.contains($0.language) ? $0.language : activePair.source)
                    == activePair.target
            }
            return LiveComposerPreview(
                originalText: draft,
                displayText: allTarget ? meaning : practice,
                spokenSpans: [.init(text: allTarget ? draft : practice, language: activePair.target)],
                spokenLanguage: activePair.target,
                pauseBetweenSpans: false,
                isReverseMeaningCheck: allTarget,
                translation: value,
                shallowSeed: nil,
                pair: activePair,
                mode: .fullMessages
            )
        } catch {
            return nil
        }
    }

    private func translateShallowDraftReadOnly(
        _ draft: String,
        seedMessageID: String,
        groups: [ClassifiedGroup],
        activeEpoch: UUID,
        activePair: TranslationPair,
        timeout: Duration,
        valid: () -> Bool
    ) async -> LiveComposerPreview? {
        if groups.count == 1, let single = groups.first, single.inputScript == .romanized {
            let input = LocalLanguageCatalog.codes.contains(single.language) ? single.language : activePair.source
            guard let assessment = single.romanizedAssessment,
                let normalized = await RomanizedNormalizer.shared.normalizeAsync(draft, assessment: assessment)
            else { return nil }
            guard valid() else { return nil }
            if input == activePair.target {
                return await buildReverseTargetPreview(
                    draft: draft, targetPracticeText: normalized.normalizedText,
                    activeEpoch: activeEpoch, activePair: activePair, timeout: timeout,
                    requireReverseTranslation: false, mode: .incremental, valid: valid)
            }
            let nativeTokens = normalized.tokens.filter { !$0.isCodeMixLoanword && !$0.nativeForm.isEmpty }
            let polysemousForms = await RomanizedNormalizer.shared.polysemousFormsAsync(
                language: input, forms: nativeTokens.map(\.nativeForm))
            guard valid() else { return nil }
            let tokenInputs = nativeTokens.map { tok in
                (
                    range: NSRange(location: tok.startUTF16, length: tok.endUTF16 - tok.startUTF16),
                    sourceText: tok.raw,
                    lookupText: tok.nativeForm,
                    key: IncrementalWords.normalized(tok.nativeForm, language: input),
                    eligibleForNew: tok.confidenceMargin >= 0.25 && !polysemousForms.contains(tok.nativeForm)
                )
            }
            return await resolveShallowPreviewTokens(
                draft: draft, seedMessageID: seedMessageID, input: input, tokens: tokenInputs,
                romanizedSentence: normalized.normalizedText, activeEpoch: activeEpoch,
                activePair: activePair, timeout: timeout, valid: valid)
        }

        if groups.allSatisfy({ $0.inputScript == .romanized }) { return nil }

        let input: String = {
            if groups.allSatisfy({ $0.language == activePair.target && $0.inputScript == .native }) {
                return activePair.target
            }
            if groups.count == 1, let single = groups.first {
                return LocalLanguageCatalog.codes.contains(single.language) ? single.language : activePair.source
            }
            return activePair.source
        }()

        if input == activePair.target {
            return await buildReverseTargetPreview(
                draft: draft, targetPracticeText: draft,
                activeEpoch: activeEpoch, activePair: activePair, timeout: timeout,
                requireReverseTranslation: true, mode: .incremental, valid: valid)
        }

        let blockedTargetRanges: [NSRange] =
            groups.count > 1
            ? groups.filter { $0.language == activePair.target || $0.inputScript == .romanized }
                .map { NSRange($0.range, in: draft) }
            : []
        let distinctScripts = ScriptKind.hasDistinctScripts(source: input, target: activePair.target)
        let rawTokens = IncrementalWords.tokens(draft, language: input).filter { token in
            !blockedTargetRanges.contains(where: { NSIntersectionRange($0, token.range).length > 0 })
                && (!distinctScripts || !ScriptKind.containsLetters(token.text, matching: activePair.target))
        }
        let detector = MessageLanguage()
        let tokenInputs: [(range: NSRange, sourceText: String, lookupText: String, key: String, eligibleForNew: Bool)]
        if !distinctScripts && !customIdentify {
            let targetCode = activePair.target
            let texts = rawTokens.map(\.text)
            let cognateFlags = await Task.detached(priority: .userInitiated) {
                texts.map { detector.matchesShortTarget($0, target: targetCode, source: input) }
            }.value
            tokenInputs = zip(rawTokens, cognateFlags).map { token, isCognate in
                (
                    range: token.range, sourceText: token.text, lookupText: token.text,
                    key: token.key, eligibleForNew: !isCognate
                )
            }
        } else {
            tokenInputs = rawTokens.map { token in
                (
                    range: token.range, sourceText: token.text, lookupText: token.text,
                    key: token.key, eligibleForNew: true
                )
            }
        }
        return await resolveShallowPreviewTokens(
            draft: draft, seedMessageID: seedMessageID, input: input, tokens: tokenInputs,
            romanizedSentence: nil, activeEpoch: activeEpoch,
            activePair: activePair, timeout: timeout, valid: valid)
    }

    private func resolveShallowPreviewTokens(
        draft: String,
        seedMessageID: String,
        input: String,
        tokens: [(range: NSRange, sourceText: String, lookupText: String, key: String, eligibleForNew: Bool)],
        romanizedSentence: String?,
        activeEpoch: UUID,
        activePair: TranslationPair,
        timeout: Duration,
        valid: () -> Bool
    ) async -> LiveComposerPreview? {
        var known: [String: IntroducedWord] = [:]
        for token in tokens where known[token.key] == nil {
            if let word = try? introducedWords.word(source: input, target: activePair.target, key: token.key) {
                known[token.key] = word
            }
        }
        let candidateTokens = tokens.filter { known[$0.key] == nil && $0.eligibleForNew }.map {
            IncrementalWords.Token(
                range: $0.range, text: $0.lookupText, key: $0.key,
                preferred: !TranslationIntegrityGuard.isLowPriorityFunctionWord($0.lookupText, language: input))
        }
        let ordered = IncrementalWords.candidates(
            candidateTokens,
            messageID: seedMessageID,
            spacedBoosts: spacedCandidateBoosts(source: input, target: activePair.target))
        let direction = TranslationPair(source: input, target: activePair.target)
        var introduced: IntroducedWord?
        if !ordered.isEmpty, direction.valid, await modelStatus(direction) == .installed, valid() {
            if let selected = await selectReadOnlyWord(
                draft: draft, distinctTokenCount: Set(tokens.map(\.key)).count,
                orderedCandidates: ordered, direction: direction, input: input,
                romanizedSentence: romanizedSentence, activeEpoch: activeEpoch,
                activePair: activePair, timeout: timeout, valid: valid)
            {
                known[selected.key] = selected
                introduced = selected
            }
        }
        guard valid() else { return nil }

        let words: [WordReplacement] = tokens.compactMap { token in
            guard let word = known[token.key] else { return nil }
            return .init(
                start: token.range.location, length: token.range.length, source: token.sourceText,
                target: word.translation, reading: word.reading)
        }
        let spans: [LiveComposerShallowSeed.Span] = tokens.compactMap { token in
            guard known[token.key] != nil else { return nil }
            return .init(start: token.range.location, length: token.range.length, key: token.key)
        }
        let translation = compose(words, input: input, identity: identity(messageID: seedMessageID, text: draft))
        let spokenSpans = translation.practiceSpeech.map {
            LiveComposerSpokenSpan(text: $0.text, language: $0.language)
        }
        return LiveComposerPreview(
            originalText: draft,
            displayText: translation.practiceText,
            spokenSpans: spokenSpans,
            spokenLanguage: activePair.target,
            pauseBetweenSpans: true,
            isReverseMeaningCheck: false,
            translation: translation,
            shallowSeed: LiveComposerShallowSeed(inputLanguage: input, spans: spans, introduced: introduced),
            pair: activePair,
            mode: .incremental
        )
    }

    private func selectReadOnlyWord(
        draft: String,
        distinctTokenCount: Int,
        orderedCandidates: [IncrementalWords.Token],
        direction: TranslationPair,
        input: String,
        romanizedSentence: String?,
        activeEpoch: UUID,
        activePair: TranslationPair,
        timeout: Duration,
        valid: () -> Bool
    ) async -> IntroducedWord? {
        var fullSentenceTarget: String?
        if let romanizedSentence {
            guard
                let sentence = try? await enqueue(
                    romanizedSentence, pair: direction, epoch: activeEpoch, timeout: timeout, priority: true
                ).trimmingCharacters(in: .whitespacesAndNewlines),
                valid(),
                TranslationIntegrityGuard.isValidRomanizedTranslation(
                    rawOriginal: draft, normalizedNative: romanizedSentence, practiceText: sentence,
                    inputLanguage: input, targetLanguage: activePair.target)
            else { return nil }
            fullSentenceTarget = sentence
        } else if distinctTokenCount >= 2 {
            if let sentence = try? await enqueue(
                draft, pair: direction, epoch: activeEpoch, timeout: timeout, priority: true
            ).trimmingCharacters(in: .whitespacesAndNewlines),
                valid(),
                sentence.utf8.count <= FullMessageBudget.recordBytes,
                TranslationIntegrityGuard.shouldEnforceContextAttestation(
                    sourceSentence: draft, fullSentenceTranslation: sentence)
            {
                fullSentenceTarget = sentence
            }
        }
        guard valid() else { return nil }

        var gate3Rejections = 0
        for candidate in orderedCandidates {
            guard valid() else { return nil }
            do {
                let rawTarget = try await enqueue(
                    candidate.text, pair: direction, epoch: activeEpoch, timeout: timeout, priority: true,
                    allowSlangAugmentation: false
                )
                let strippedTarget = TranslationIntegrityGuard.stripEdgeSentencePunctuation(rawTarget)
                let target = TranslationIntegrityGuard.matchSourceCasing(
                    source: candidate.text, translation: strippedTarget, targetLanguage: activePair.target)
                guard valid(), !target.isEmpty, target.utf8.count <= FullMessageBudget.recordBytes else { continue }
                guard
                    target.precomposedStringWithCanonicalMapping.caseInsensitiveCompare(
                        candidate.text.precomposedStringWithCanonicalMapping) != .orderedSame
                else { continue }
                if let fullSentenceTarget,
                    !TranslationIntegrityGuard.isContextuallyAttested(
                        isolatedWordTranslation: target, fullSentenceTranslation: fullSentenceTarget,
                        targetLanguage: activePair.target)
                {
                    gate3Rejections += 1
                    if gate3Rejections >= 6 { break }
                    continue
                }
                let resolved = await readings.resolveDetailed(text: target, language: activePair.target)
                guard valid() else { return nil }
                let state = FullSentenceReadings.state(
                    text: target, language: activePair.target, reading: resolved.value, failure: resolved.failure)
                guard state.status != .unavailable else { continue }
                return IntroducedWord(
                    source: input, target: activePair.target, key: candidate.key,
                    translation: target, reading: state.status == .available ? resolved.value?.text : nil)
            } catch {
                return nil
            }
        }
        return nil
    }
}
