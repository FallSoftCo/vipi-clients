import Foundation
import VipiCore

extension ConversationImmersion {
    func normalizeRomanizedGroups(_ groups: [ClassifiedGroup]) async -> [Int: NormalizationResult] {
        let items: [(index: Int, text: String, assessment: RomanizedAssessment)] = groups.enumerated()
            .compactMap { idx, group in
                guard group.inputScript == .romanized, let assessment = group.romanizedAssessment else { return nil }
                return (index: idx, text: group.text, assessment: assessment)
            }
        return await RomanizedNormalizer.shared.normalizeBatchAsync(items)
    }

    private func eligibleRomanizedTokens(
        _ nativeTokens: [NormalizedToken],
        known: [String: IntroducedWord],
        input: String,
        allowNew: Bool
    ) async -> [NormalizedToken] {
        guard allowNew else { return [] }
        let polysemousForms = await RomanizedNormalizer.shared.polysemousFormsAsync(
            language: input, forms: nativeTokens.map(\.nativeForm))
        var seenCandidateKeys = Set<String>()
        return nativeTokens.filter { tok in
            let nativeKey = IncrementalWords.normalized(tok.nativeForm, language: input)
            return known[nativeKey] == nil && tok.confidenceMargin >= 0.25
                && !polysemousForms.contains(tok.nativeForm) && seenCandidateKeys.insert(nativeKey).inserted
        }
    }

    func translateRomanizedFullMessage(
        _ identity: ImmersionRequestIdentity,
        group: ClassifiedGroup,
        active: UUID
    ) async -> FullMessageTranslation? {
        func valid() -> Bool { isActiveIdentity(identity, active: active) }
        func fail(_ phase: Phase, calls: Int) -> FullMessageTranslation? {
            guard valid() else { return nil }
            phases[identity] = phase
            if calls > 0 && phase == .failed { saveFailure(phase, identity: identity) }
            touchResident(identity)
            lastOutcome = .init(localTranslationCalls: calls)
            return nil
        }

        let input = LocalLanguageCatalog.codes.contains(group.language) ? group.language : pair.source
        let normalized: NormalizationResult?
        if let assessment = group.romanizedAssessment {
            normalized = await RomanizedNormalizer.shared.normalizeAsync(identity.text, assessment: assessment)
        } else {
            normalized = nil
        }
        guard valid() else { return nil }

        // Pedagogical Abstention: Tier 2-4 veto-only or OOV/ambiguous Tier 1 preserves exact original.
        guard let normalized else {
            let abstained = FullMessageTranslation(
                original: identity.text, practiceText: identity.text, meaningText: identity.text,
                inputLanguage: input, practiceLanguage: pair.target, meaningLanguage: pair.source)
            guard encodedTranslation(abstained, identity: identity) != nil else { return nil }
            saveTranslation(abstained, identity: identity)
            remember(abstained, for: identity)
            readingRevision += 1
            lastOutcome = .init(localTranslationCalls: 0)
            return abstained
        }

        // Romanized utterance targeting its own language (e.g. hi-Latn in en -> hi):
        // display authentic native script on the practice face with phonological schwa-deleted guide.
        if input == pair.target {
            let meaning = await resolveReverseMeaning(
                normalized.normalizedText, active: active, timeout: fullTranslationTimeout,
                priority: visibleTranslations[identity] != nil
            ) { valid() }
            guard valid() else { return nil }
            let base = FullMessageTranslation(
                original: identity.text, practiceText: normalized.normalizedText, meaningText: meaning,
                inputLanguage: pair.target, practiceLanguage: pair.target, meaningLanguage: pair.source)
            let value = await refreshReading(base, for: identity)
            guard valid(), encodedTranslation(value, identity: identity) != nil else { return nil }
            saveTranslation(value, identity: identity)
            remember(value, for: identity)
            readingRevision += 1
            lastOutcome = .init(localTranslationCalls: 0)
            return value
        }

        let requestedPair = TranslationPair(source: input, target: pair.target)
        let isRestored = (try? restoredFromHistory(identity)) == true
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
                normalized.normalizedText, pair: requestedPair, epoch: active, timeout: fullTranslationTimeout,
                priority: visibleTranslations[identity] != nil
            ).trimmingCharacters(in: .whitespacesAndNewlines)
            guard valid() else { return nil }

            // Gate 4: reject empty output or silent copy-through, abstaining cleanly.
            let accepted =
                actual.utf8.count <= FullMessageBudget.recordBytes
                && TranslationIntegrityGuard.isValidRomanizedTranslation(
                    rawOriginal: identity.text,
                    normalizedNative: normalized.normalizedText,
                    practiceText: actual,
                    inputLanguage: input,
                    targetLanguage: pair.target)
            let practice = accepted ? actual : identity.text
            let base = FullMessageTranslation(
                original: identity.text, practiceText: practice, meaningText: identity.text,
                inputLanguage: input, practiceLanguage: pair.target, meaningLanguage: pair.source)
            return await finishFullMessageCommit(
                base: base, identity: identity, active: active, providerCalls: providerCalls,
                isRestoredHistory: isRestored || !accepted)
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

    func translateRomanizedIncremental(
        _ identity: ImmersionRequestIdentity,
        group: ClassifiedGroup,
        active: UUID,
        deadline: ContinuousClock.Instant
    ) async throws -> FullMessageTranslation? {
        func valid() -> Bool { isActiveIdentity(identity, active: active) }

        let input = LocalLanguageCatalog.codes.contains(group.language) ? group.language : pair.source
        let normalized: NormalizationResult?
        if let assessment = group.romanizedAssessment {
            normalized = await RomanizedNormalizer.shared.normalizeAsync(identity.text, assessment: assessment)
        } else {
            normalized = nil
        }
        guard valid() else { return nil }

        // Pedagogical Abstention: commit 0 words and preserve exact authored original.
        guard let normalized else {
            let value = compose([], input: input, identity: identity)
            let plan = MessagePlan(originalSHA256: originalHash(identity), input: input, spans: [])
            try commit(value, plan: plan, introduced: nil, identity: identity)
            guard valid() else { return nil }
            remember(value, for: identity)
            readingRevision += 1
            lastOutcome = .init(localTranslationCalls: 0)
            return value
        }

        if input == pair.target {
            let meaning = await resolveReverseMeaning(
                normalized.normalizedText, active: active, timeout: fullTranslationTimeout,
                priority: visibleTranslations[identity] != nil
            ) { valid() }
            guard valid() else { return nil }
            let base = FullMessageTranslation(
                original: identity.text, practiceText: normalized.normalizedText, meaningText: meaning,
                inputLanguage: pair.target, practiceLanguage: pair.target, meaningLanguage: pair.source)
            let value = await refreshReading(base, for: identity)
            guard valid() else { return nil }
            try commit(
                value, plan: MessagePlan(originalSHA256: originalHash(identity), input: input, spans: []),
                introduced: nil, identity: identity)
            remember(value, for: identity)
            readingRevision += 1
            lastOutcome = .init(localTranslationCalls: 0)
            return value
        }

        // Native-script vocabulary keys ONLY: never store raw -Latn tokens in IntroducedWords.
        let nativeTokens = normalized.tokens.filter { !$0.isCodeMixLoanword && !$0.nativeForm.isEmpty }
        var known: [String: IntroducedWord] = [:]
        for tok in nativeTokens {
            let nativeKey = IncrementalWords.normalized(tok.nativeForm, language: input)
            if known[nativeKey] == nil,
                let word = try introducedWords.word(source: input, target: pair.target, key: nativeKey)
            {
                known[nativeKey] = word
            }
        }

        let allowNew = try !restoredFromHistory(identity)
        let eligible = await eligibleRomanizedTokens(nativeTokens, known: known, input: input, allowNew: allowNew)
        guard valid() else { return nil }
        if !nativeTokens.isEmpty {
            switch await checkShallowDirectionAndQuota(
                identity: identity, input: input, hasTokens: true,
                hasKnownWords: !known.isEmpty, hasUnknownCandidates: !eligible.isEmpty,
                isRestoredHistory: !allowNew, active: active)
            {
            case .proceed: break
            case .failed(let phase):
                phases[identity] = phase
                touchResident(identity)
                return nil
            case .paused, .aborted: return nil
            }
        }
        defer { quotaReleasePendingImmersion(for: identity) }

        var introduced: IntroducedWord?
        var providerCalls = 0
        if !eligible.isEmpty {
            let direction = TranslationPair(source: input, target: pair.target)
            let remFull = ContinuousClock.now.duration(to: deadline)
            guard remFull > .zero else { throw ProviderError.timedOut }
            providerCalls += 1
            let fullTarget: String?
            do {
                fullTarget = try await enqueue(
                    normalized.normalizedText, pair: direction, epoch: active, timeout: remFull,
                    priority: visibleTranslations[identity] != nil
                ).trimmingCharacters(in: .whitespacesAndNewlines)
            } catch is CancellationError {
                throw CancellationError()
            } catch ProviderError.cancelled {
                throw ProviderError.cancelled
            } catch ProviderError.timedOut {
                throw ProviderError.timedOut
            } catch ProviderError.modelNotReady {
                throw ProviderError.modelNotReady
            } catch ProviderError.unsupported {
                throw ProviderError.unsupported
            } catch {
                fullTarget = nil
            }
            guard valid() else { return nil }

            if let fullTarget,
                TranslationIntegrityGuard.isValidRomanizedTranslation(
                    rawOriginal: identity.text,
                    normalizedNative: normalized.normalizedText,
                    practiceText: fullTarget,
                    inputLanguage: input,
                    targetLanguage: pair.target)
            {
                let ordered = IncrementalWords.candidates(
                    eligible.map {
                        IncrementalWords.Token(
                            range: NSRange(location: $0.startUTF16, length: $0.endUTF16 - $0.startUTF16),
                            text: $0.nativeForm,
                            key: IncrementalWords.normalized($0.nativeForm, language: input),
                            preferred: true)
                    },
                    messageID: identity.messageID,
                    spacedBoosts: spacedCandidateBoosts(source: input, target: pair.target))
                for candidate in ordered {
                    let remaining = ContinuousClock.now.duration(to: deadline)
                    guard remaining > .zero else { throw ProviderError.timedOut }
                    providerCalls += 1
                    let rawTranslated = try await enqueue(
                        candidate.text, pair: direction, epoch: active, timeout: remaining,
                        priority: visibleTranslations[identity] != nil, allowSlangAugmentation: false
                    )
                    let strippedTranslated = TranslationIntegrityGuard.stripEdgeSentencePunctuation(rawTranslated)
                    let translated = TranslationIntegrityGuard.matchSourceCasing(
                        source: candidate.text, translation: strippedTranslated, targetLanguage: pair.target)
                    guard valid() else { return nil }
                    guard !translated.isEmpty, translated.utf8.count <= FullMessageBudget.recordBytes else {
                        continue
                    }
                    if translated.precomposedStringWithCanonicalMapping.caseInsensitiveCompare(
                        candidate.text.precomposedStringWithCanonicalMapping) == .orderedSame
                    {
                        continue
                    }
                    // Gate 3: Dual-Translation Context Attestation
                    guard
                        TranslationIntegrityGuard.isContextuallyAttested(
                            isolatedWordTranslation: translated,
                            fullSentenceTranslation: fullTarget,
                            targetLanguage: pair.target)
                    else { continue }

                    let resolved = await readings.resolveDetailed(text: translated, language: pair.target)
                    guard valid() else { return nil }
                    let state = FullSentenceReadings.state(
                        text: translated, language: pair.target, reading: resolved.value, failure: resolved.failure)
                    guard state.status != .unavailable else { continue }
                    let word = IntroducedWord(
                        source: input, target: pair.target, key: candidate.key,
                        translation: translated, reading: state.status == .available ? resolved.value?.text : nil)
                    known[candidate.key] = word
                    introduced = word
                    break
                }
            }
        }

        let words: [WordReplacement] = nativeTokens.compactMap { tok in
            let nativeKey = IncrementalWords.normalized(tok.nativeForm, language: input)
            guard let word = known[nativeKey] else { return nil }
            return .init(
                start: tok.startUTF16, length: tok.endUTF16 - tok.startUTF16, source: tok.raw,
                target: word.translation, reading: word.reading)
        }
        let spans: [MessagePlan.Span] = nativeTokens.compactMap { tok in
            let nativeKey = IncrementalWords.normalized(tok.nativeForm, language: input)
            guard known[nativeKey] != nil else { return nil }
            return .init(start: tok.startUTF16, length: tok.endUTF16 - tok.startUTF16, key: nativeKey)
        }
        let value = compose(words, input: input, identity: identity)
        let plan = MessagePlan(originalSHA256: originalHash(identity), input: input, spans: spans)
        guard valid() else { return nil }
        try commit(value, plan: plan, introduced: introduced, identity: identity, recordExposure: allowNew)
        guard valid() else { return nil }
        remember(value, for: identity)
        if !words.isEmpty || introduced != nil {
            quotaCommitSuccessfulImmersion(for: identity, isRestoredHistory: !allowNew)
        }
        readingRevision += 1
        lastOutcome = .init(localTranslationCalls: providerCalls)
        return value
    }

    enum NativeCandidateOutcome {
        case selected(IntroducedWord?, calls: Int)
        case aborted
    }

    func selectAttestedNativeWord(
        identity: ImmersionRequestIdentity,
        input: String,
        distinctTokenCount: Int,
        candidates: [IncrementalWords.Token],
        active: UUID,
        deadline: ContinuousClock.Instant
    ) async throws -> NativeCandidateOutcome {
        func valid() -> Bool { isActiveIdentity(identity, active: active) }
        guard !candidates.isEmpty else { return .selected(nil, calls: 0) }
        let direction = TranslationPair(source: input, target: pair.target)
        requiredPairs[identity] = direction
        let available = await modelStatus(direction)
        guard valid() else { return .aborted }
        availability = available
        guard available == .installed else {
            if available == .downloadable, !missingPairs.contains(direction) {
                missingPairs.append(direction)
            }
            phases[identity] = available == .unsupported ? .unsupported : .needsDownload
            return .aborted
        }
        var calls = 0
        var fullSentenceTarget: String?
        if distinctTokenCount >= 2 {
            let (sentence, called) = try await resolveContextSentenceForGate3(
                identity: identity, direction: direction, active: active, deadline: deadline)
            if called { calls += 1 }
            guard valid() else { return .aborted }
            fullSentenceTarget = sentence
        }
        var gate3Rejections = 0
        for candidate in candidates {
            let remaining = ContinuousClock.now.duration(to: deadline)
            guard remaining > .zero else { throw ProviderError.timedOut }
            calls += 1
            let rawTarget = try await enqueue(
                candidate.text, pair: direction, epoch: active, timeout: remaining,
                priority: visibleTranslations[identity] != nil, allowSlangAugmentation: false
            )
            let cleanedTarget = TranslationIntegrityGuard.stripEdgeSentencePunctuation(rawTarget)
            guard valid() else { return .aborted }
            let sourcePrefix = (identity.text as NSString).substring(to: candidate.range.location)
            let strippedArticle = TranslationIntegrityGuard.stripRedundantLeadingArticle(
                sourcePrefix: sourcePrefix, translation: cleanedTarget, targetLanguage: pair.target)
            let target = TranslationIntegrityGuard.matchSourceCasing(
                source: candidate.text, translation: strippedArticle, targetLanguage: pair.target)
            guard !target.isEmpty, target.utf8.count <= FullMessageBudget.recordBytes else {
                continue
            }
            if target.precomposedStringWithCanonicalMapping.caseInsensitiveCompare(
                candidate.text.precomposedStringWithCanonicalMapping) != .orderedSame
            {
                if let fullSentenceTarget,
                    !TranslationIntegrityGuard.isContextuallyAttested(
                        isolatedWordTranslation: target,
                        fullSentenceTranslation: fullSentenceTarget,
                        targetLanguage: pair.target)
                {
                    gate3Rejections += 1
                    if gate3Rejections >= 6 { break }
                    continue
                }
                let resolved = await readings.resolveDetailed(text: target, language: pair.target)
                guard valid() else { return .aborted }
                let state = FullSentenceReadings.state(
                    text: target, language: pair.target, reading: resolved.value, failure: resolved.failure)
                // Skip only the candidate whose reading guide is unavailable instead of failing the message.
                guard state.status != .unavailable else {
                    continue
                }
                let word = IntroducedWord(
                    source: input, target: pair.target, key: candidate.key,
                    translation: target, reading: state.status == .available ? resolved.value?.text : nil)
                return .selected(word, calls: calls)
            }
        }
        return .selected(nil, calls: calls)
    }

    func resolveContextSentenceForGate3(
        identity: ImmersionRequestIdentity,
        direction: TranslationPair,
        active: UUID,
        deadline: ContinuousClock.Instant
    ) async throws -> (text: String?, called: Bool) {
        let remaining = ContinuousClock.now.duration(to: deadline)
        guard remaining > .zero else { throw ProviderError.timedOut }
        do {
            let translated = try await enqueue(
                identity.text, pair: direction, epoch: active, timeout: remaining,
                priority: visibleTranslations[identity] != nil
            ).trimmingCharacters(in: .whitespacesAndNewlines)
            guard translated.utf8.count <= FullMessageBudget.recordBytes,
                TranslationIntegrityGuard.shouldEnforceContextAttestation(
                    sourceSentence: identity.text, fullSentenceTranslation: translated)
            else {
                return (nil, true)
            }
            return (translated, true)
        } catch is CancellationError {
            throw CancellationError()
        } catch ProviderError.cancelled {
            throw ProviderError.cancelled
        } catch ProviderError.timedOut {
            throw ProviderError.timedOut
        } catch ProviderError.modelNotReady {
            throw ProviderError.modelNotReady
        } catch ProviderError.unsupported {
            throw ProviderError.unsupported
        } catch {
            return (nil, true)
        }
    }
}
