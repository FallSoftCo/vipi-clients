import Foundation
import VipiCore

/// Pure clip-ranking and playback-cycle capability helpers for `NativePronunciationStore`.
extension NativePronunciationStore {
    func cachedCapabilities(
        for spans: [(text: String, language: String)],
        hasNeuralTts: Bool = true
    ) -> PronunciationCapabilities {
        let nonEmpty = spans.filter { !$0.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
        guard !nonEmpty.isEmpty else {
            return PronunciationCapabilities(hasNeuralTts: hasNeuralTts)
        }

        let phrase = phraseCapabilities(for: nonEmpty)
        let words = wordCapabilities(for: nonEmpty)
        let humanAnchor = Self.selectAnchorMetadata(across: words.matches, studioOnly: false)
        let studioAnchor = Self.selectAnchorMetadata(across: words.matches, studioOnly: true)
        return PronunciationCapabilities(
            hasHumanPhrase: phrase.hasHuman,
            humanPhraseAccent: phrase.humanAccent,
            humanPhraseSpeaker: phrase.humanSpeaker,
            alternatePhraseAccent: phrase.altHumanAccent,
            alternatePhraseSpeaker: phrase.altHumanSpeaker,
            totalWordCount: words.total,
            matchedHumanWordCount: words.human,
            anchorWordAccent: humanAnchor.primaryAccent,
            anchorWordSpeaker: humanAnchor.primarySpeaker,
            alternateWordAccent: humanAnchor.alternateAccent,
            alternateWordSpeaker: humanAnchor.alternateSpeaker,
            hasNeuralTts: hasNeuralTts,
            hasStudioPhrase: phrase.hasStudio,
            studioPhraseAccent: phrase.studioAccent,
            studioPhraseSpeaker: phrase.studioSpeaker,
            alternateStudioPhraseAccent: phrase.altStudioAccent,
            alternateStudioPhraseSpeaker: phrase.altStudioSpeaker,
            matchedStudioWordCount: words.studio,
            matchedMixedWordCount: words.mixed,
            studioWordAccent: studioAnchor.primaryAccent,
            studioWordSpeaker: studioAnchor.primarySpeaker,
            alternateStudioWordAccent: studioAnchor.alternateAccent,
            alternateStudioWordSpeaker: studioAnchor.alternateSpeaker
        )
    }

    private struct PhraseCapabilitySummary {
        var hasHuman = false
        var humanAccent: String?
        var humanSpeaker: String?
        var altHumanAccent: String?
        var altHumanSpeaker: String?
        var hasStudio = false
        var studioAccent: String?
        var studioSpeaker: String?
        var altStudioAccent: String?
        var altStudioSpeaker: String?
    }

    private func phraseCapabilities(for nonEmpty: [(text: String, language: String)]) -> PhraseCapabilitySummary {
        var summary = PhraseCapabilitySummary()
        guard nonEmpty.count == 1, let single = nonEmpty.first,
            let match = cachedLookupTerm(rawText: single.text, language: single.language)
        else { return summary }
        if let primary = Self.preferredPrimaryClip(in: match, token: single.text, studioOnly: false) {
            summary.hasHuman = true
            summary.humanAccent = primary.clip.accentCode
            summary.humanSpeaker = primary.speaker.name
            if let alt = Self.preferredAlternateClip(
                in: match, excludingAccent: primary.clip.accentCode, token: single.text, studioOnly: false)
            {
                summary.altHumanAccent = alt.clip.accentCode
                summary.altHumanSpeaker = alt.speaker.name
            }
        }
        if let studioPrimary = Self.preferredPrimaryClip(in: match, token: single.text, studioOnly: true) {
            summary.hasStudio = true
            summary.studioAccent = studioPrimary.clip.accentCode
            summary.studioSpeaker = studioPrimary.speaker.name
            if let alt = Self.preferredAlternateStudioClip(
                in: match, excluding: studioPrimary, token: single.text)
            {
                summary.altStudioAccent = alt.clip.accentCode
                summary.altStudioSpeaker = alt.speaker.name
            }
        }
        return summary
    }

    private func wordCapabilities(
        for nonEmpty: [(text: String, language: String)]
    ) -> (total: Int, human: Int, studio: Int, mixed: Int, matches: [(token: String, match: PronunciationTermMatch)]) {
        var totalWords = 0
        var matchedHumanWords = 0
        var matchedStudioWords = 0
        var matchedMixedWords = 0
        var wordMatches: [(token: String, match: PronunciationTermMatch)] = []
        for span in nonEmpty {
            let tokens = PronunciationTokenizer.tokenize(span.text, language: span.language)
            totalWords += tokens.count
            if nonEmpty.count > 1,
                tokens.count >= PronunciationTextNormalizer.minStudioPhraseWords,
                StudioPhrasesStore.isEligiblePhrase(span.text, language: span.language),
                let phraseMatch = cachedLookupTerm(rawText: span.text, language: span.language),
                Self.preferredPrimaryClip(in: phraseMatch, token: span.text, studioOnly: true) != nil
            {
                matchedStudioWords += tokens.count
                matchedMixedWords += tokens.count
                wordMatches.append((token: span.text, match: phraseMatch))
                continue
            }

            var subPhraseCovered = Set<Int>()
            if tokens.count > PronunciationTextNormalizer.minStudioPhraseWords {
                let segments = StudioPhraseResolver.planGreedySubPhraseSpans(tokens) { key in
                    guard let match = cachedLookupTerm(rawText: key, language: span.language) else {
                        return false
                    }
                    return Self.preferredPrimaryClip(in: match, token: key, studioOnly: true) != nil
                }
                for segment in segments {
                    if case .phrase(let start, let end, let key) = segment,
                        let match = cachedLookupTerm(rawText: key, language: span.language)
                    {
                        for idx in start..<end { subPhraseCovered.insert(idx) }
                        wordMatches.append((token: key, match: match))
                    }
                }
            }

            for (tokenIdx, token) in tokens.enumerated() {
                let coveredByStudioSubPhrase = subPhraseCovered.contains(tokenIdx)
                if let match = cachedLookupTerm(rawText: token.token, language: span.language) {
                    let plausible = match.allClips.filter {
                        HumanSpeechStitcher.isClipSpeechDurationPlausible(
                            token: token.token, vadStartMs: Int($0.clip.vadStartMs), vadEndMs: Int($0.clip.vadEndMs))
                    }
                    if !plausible.isEmpty {
                        matchedMixedWords += 1
                        if plausible.contains(where: { !$0.isStudioVoice }) { matchedHumanWords += 1 }
                        if plausible.contains(where: { $0.isStudioVoice }) || coveredByStudioSubPhrase {
                            matchedStudioWords += 1
                        }
                        wordMatches.append((token: token.token, match: match))
                        continue
                    }
                }
                if let compound = resolveCompoundPartMatches(token: token.token, language: span.language) {
                    matchedMixedWords += 1
                    if compound.allHuman { matchedHumanWords += 1 }
                    if compound.allStudio || coveredByStudioSubPhrase { matchedStudioWords += 1 }
                    wordMatches.append(contentsOf: compound.matches)
                    continue
                }
                if coveredByStudioSubPhrase {
                    matchedStudioWords += 1
                    matchedMixedWords += 1
                }
            }
        }
        return (totalWords, matchedHumanWords, matchedStudioWords, matchedMixedWords, wordMatches)
    }

    private func resolveCompoundPartMatches(
        token: String,
        language: String
    ) -> (allHuman: Bool, allStudio: Bool, matches: [(token: String, match: PronunciationTermMatch)])? {
        let parts = PronunciationTextNormalizer.splitCompoundFallback(token, language: language)
        guard !parts.isEmpty else { return nil }
        var partMatches: [(token: String, match: PronunciationTermMatch)] = []
        var allHumanParts = true
        var allStudioParts = true
        partMatches.reserveCapacity(parts.count)
        for part in parts {
            guard let partMatch = cachedLookupTerm(rawText: part, language: language) else {
                return nil
            }
            let plausible = partMatch.allClips.filter {
                HumanSpeechStitcher.isClipSpeechDurationPlausible(
                    token: part, vadStartMs: Int($0.clip.vadStartMs), vadEndMs: Int($0.clip.vadEndMs))
            }
            guard !plausible.isEmpty else { return nil }
            if !plausible.contains(where: { !$0.isStudioVoice }) { allHumanParts = false }
            if !plausible.contains(where: { $0.isStudioVoice }) { allStudioParts = false }
            partMatches.append((token: part, match: partMatch))
        }
        return (allHumanParts, allStudioParts, partMatches)
    }

    nonisolated static func preferredPrimaryClip(
        in match: PronunciationTermMatch,
        token: String? = nil,
        studioOnly: Bool? = nil
    ) -> PronunciationClipRef? {
        let candidates = match.allClips.filter { ref in
            if let studioOnly, ref.isStudioVoice != studioOnly { return false }
            guard let token else { return true }
            return HumanSpeechStitcher.isClipSpeechDurationPlausible(
                token: token, vadStartMs: Int(ref.clip.vadStartMs), vadEndMs: Int(ref.clip.vadEndMs))
        }
        guard !candidates.isEmpty else { return nil }
        let sorted = candidates.sorted { lhs, rhs in
            let lScore = (lhs.clip.isAnchor ? 4 : 0) + (lhs.clip.isStudio ? 2 : 0) + (lhs.clip.isPhrase ? 1 : 0)
            let rScore = (rhs.clip.isAnchor ? 4 : 0) + (rhs.clip.isStudio ? 2 : 0) + (rhs.clip.isPhrase ? 1 : 0)
            if lScore != rScore { return lScore > rScore }
            return lhs.clip.index < rhs.clip.index
        }
        return sorted.first
    }

    nonisolated static func preferredAlternateClip(
        in match: PronunciationTermMatch,
        excludingAccent primaryAccent: String,
        token: String? = nil,
        studioOnly: Bool? = nil
    ) -> PronunciationClipRef? {
        let candidates = match.allClips.filter { ref in
            if let studioOnly, ref.isStudioVoice != studioOnly { return false }
            guard !ref.clip.accentCode.isEmpty,
                ref.clip.accentCode.caseInsensitiveCompare(primaryAccent) != .orderedSame
            else { return false }
            guard let token else { return true }
            return HumanSpeechStitcher.isClipSpeechDurationPlausible(
                token: token, vadStartMs: Int(ref.clip.vadStartMs), vadEndMs: Int(ref.clip.vadEndMs))
        }.sorted { lhs, rhs in
            let lScore = (lhs.clip.isStudio ? 2 : 0) + (lhs.clip.isAnchor ? 1 : 0)
            let rScore = (rhs.clip.isStudio ? 2 : 0) + (rhs.clip.isAnchor ? 1 : 0)
            if lScore != rScore { return lScore > rScore }
            return lhs.clip.index < rhs.clip.index
        }
        return candidates.first
    }

    nonisolated static func preferredAlternateStudioClip(
        in match: PronunciationTermMatch,
        excluding primary: PronunciationClipRef,
        token: String? = nil
    ) -> PronunciationClipRef? {
        if !primary.clip.accentCode.isEmpty,
            let diffAccent = preferredAlternateClip(
                in: match, excludingAccent: primary.clip.accentCode, token: token, studioOnly: true)
        {
            return diffAccent
        }
        return match.allClips.first { ref in
            guard ref.isStudioVoice, ref.speaker.name != primary.speaker.name else { return false }
            guard let token else { return true }
            return HumanSpeechStitcher.isClipSpeechDurationPlausible(
                token: token, vadStartMs: Int(ref.clip.vadStartMs), vadEndMs: Int(ref.clip.vadEndMs))
        }
    }

    private struct AnchorSummary {
        var primaryAccent: String?
        var primarySpeaker: String?
        var alternateAccent: String?
        var alternateSpeaker: String?
    }

    private static func selectAnchorMetadata(
        across matches: [(token: String, match: PronunciationTermMatch)],
        studioOnly: Bool
    ) -> AnchorSummary {
        guard !matches.isEmpty else { return AnchorSummary() }
        struct SpeakerTally {
            var count = 0
            var anchorCount = 0
            var studioCount = 0
            var name: String
            var accent: String
        }
        var tallies: [String: SpeakerTally] = [:]
        for entry in matches {
            let match = entry.match
            var countedInWord = Set<String>()
            for ref in match.allClips
            where ref.isStudioVoice == studioOnly
                && HumanSpeechStitcher.isClipSpeechDurationPlausible(
                    token: entry.token, vadStartMs: Int(ref.clip.vadStartMs), vadEndMs: Int(ref.clip.vadEndMs))
            {
                let key = "\(ref.speaker.source)|\(ref.speaker.name)"
                guard countedInWord.insert(key).inserted else { continue }
                var tally = tallies[key] ?? SpeakerTally(name: ref.speaker.name, accent: ref.clip.accentCode)
                tally.count += 1
                if ref.clip.isAnchor { tally.anchorCount += 1 }
                if ref.clip.isStudio { tally.studioCount += 1 }
                if tally.accent.isEmpty { tally.accent = ref.clip.accentCode }
                tallies[key] = tally
            }
        }
        let sorted = tallies.values.sorted { lhs, rhs in
            let ls = lhs.count * 100 + lhs.anchorCount * 30 + lhs.studioCount * 10
            let rs = rhs.count * 100 + rhs.anchorCount * 30 + rhs.studioCount * 10
            if ls != rs { return ls > rs }
            return lhs.name < rhs.name
        }
        guard let best = sorted.first else { return AnchorSummary() }
        let primaryAccent = best.accent
        var altAccent: String?
        var altSpeaker: String?
        if !primaryAccent.isEmpty {
            for entry in matches {
                if let alt = preferredAlternateClip(
                    in: entry.match, excludingAccent: primaryAccent, token: entry.token, studioOnly: studioOnly)
                {
                    altAccent = alt.clip.accentCode
                    altSpeaker = alt.speaker.name
                    break
                }
            }
        }
        if altSpeaker == nil, studioOnly, let second = sorted.first(where: { $0.name != best.name }) {
            altAccent = second.accent
            altSpeaker = second.name
        }
        return AnchorSummary(
            primaryAccent: primaryAccent,
            primarySpeaker: best.name,
            alternateAccent: altAccent,
            alternateSpeaker: altSpeaker
        )
    }
}
