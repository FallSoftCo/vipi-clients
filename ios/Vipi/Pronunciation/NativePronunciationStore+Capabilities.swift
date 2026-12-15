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

        var hasHumanPhrase = false
        var phraseAccent: String?
        var phraseSpeaker: String?
        var altPhraseAccent: String?
        var altPhraseSpeaker: String?

        if nonEmpty.count == 1, let single = nonEmpty.first {
            if let match = cachedLookupTerm(rawText: single.text, language: single.language),
                let primary = Self.preferredPrimaryClip(in: match)
            {
                hasHumanPhrase = true
                phraseAccent = primary.clip.accentCode
                phraseSpeaker = primary.speaker.name
                if let alt = Self.preferredAlternateClip(in: match, excludingAccent: primary.clip.accentCode) {
                    altPhraseAccent = alt.clip.accentCode
                    altPhraseSpeaker = alt.speaker.name
                }
            }
        }

        var totalWords = 0
        var matchedWords = 0
        var wordMatches: [PronunciationTermMatch] = []
        for span in nonEmpty {
            let tokens = PronunciationTokenizer.tokenize(span.text, language: span.language)
            totalWords += tokens.count
            for token in tokens {
                if let match = cachedLookupTerm(rawText: token.token, language: span.language),
                    !match.term.clips.isEmpty
                {
                    matchedWords += 1
                    wordMatches.append(match)
                    continue
                }
                let parts = PronunciationTextNormalizer.splitCompoundFallback(token.token, language: span.language)
                guard !parts.isEmpty else { continue }
                var partMatches: [PronunciationTermMatch] = []
                partMatches.reserveCapacity(parts.count)
                for part in parts {
                    guard let partMatch = cachedLookupTerm(rawText: part, language: span.language),
                        !partMatch.term.clips.isEmpty
                    else {
                        partMatches.removeAll()
                        break
                    }
                    partMatches.append(partMatch)
                }
                if partMatches.count == parts.count {
                    matchedWords += 1
                    wordMatches.append(contentsOf: partMatches)
                }
            }
        }

        let anchor = Self.selectAnchorMetadata(across: wordMatches)
        return PronunciationCapabilities(
            hasHumanPhrase: hasHumanPhrase,
            humanPhraseAccent: phraseAccent,
            humanPhraseSpeaker: phraseSpeaker,
            alternatePhraseAccent: altPhraseAccent,
            alternatePhraseSpeaker: altPhraseSpeaker,
            totalWordCount: totalWords,
            matchedHumanWordCount: matchedWords,
            anchorWordAccent: anchor.primaryAccent,
            anchorWordSpeaker: anchor.primarySpeaker,
            alternateWordAccent: anchor.alternateAccent,
            alternateWordSpeaker: anchor.alternateSpeaker,
            hasNeuralTts: hasNeuralTts
        )
    }

    nonisolated static func preferredPrimaryClip(in match: PronunciationTermMatch) -> (
        clip: VpackClip, speaker: VpackSpeaker
    )? {
        guard !match.term.clips.isEmpty else { return nil }
        let sorted = match.term.clips.sorted { lhs, rhs in
            let lScore = (lhs.isAnchor ? 4 : 0) + (lhs.isStudio ? 2 : 0) + (lhs.isPhrase ? 1 : 0)
            let rScore = (rhs.isAnchor ? 4 : 0) + (rhs.isStudio ? 2 : 0) + (rhs.isPhrase ? 1 : 0)
            if lScore != rScore { return lScore > rScore }
            return lhs.index < rhs.index
        }
        guard let best = sorted.first else { return nil }
        return (best, match.reader.speaker(for: best))
    }

    nonisolated static func preferredAlternateClip(
        in match: PronunciationTermMatch,
        excludingAccent primaryAccent: String
    ) -> (clip: VpackClip, speaker: VpackSpeaker)? {
        let candidates = match.term.clips.filter { clip in
            !clip.accentCode.isEmpty && clip.accentCode.caseInsensitiveCompare(primaryAccent) != .orderedSame
        }.sorted { lhs, rhs in
            let lScore = (lhs.isStudio ? 2 : 0) + (lhs.isAnchor ? 1 : 0)
            let rScore = (rhs.isStudio ? 2 : 0) + (rhs.isAnchor ? 1 : 0)
            if lScore != rScore { return lScore > rScore }
            return lhs.index < rhs.index
        }
        guard let best = candidates.first else { return nil }
        return (best, match.reader.speaker(for: best))
    }

    private struct AnchorSummary {
        var primaryAccent: String?
        var primarySpeaker: String?
        var alternateAccent: String?
        var alternateSpeaker: String?
    }

    private static func selectAnchorMetadata(across matches: [PronunciationTermMatch]) -> AnchorSummary {
        guard !matches.isEmpty else { return AnchorSummary() }
        struct SpeakerTally {
            var count = 0
            var anchorCount = 0
            var studioCount = 0
            var name: String
            var accent: String
        }
        var tallies: [String: SpeakerTally] = [:]
        for match in matches {
            var countedInWord = Set<String>()
            for clip in match.term.clips {
                let speaker = match.reader.speaker(for: clip)
                let key = "\(speaker.source)|\(speaker.name)"
                guard countedInWord.insert(key).inserted else { continue }
                var entry = tallies[key] ?? SpeakerTally(name: speaker.name, accent: clip.accentCode)
                entry.count += 1
                if clip.isAnchor { entry.anchorCount += 1 }
                if clip.isStudio { entry.studioCount += 1 }
                if entry.accent.isEmpty { entry.accent = clip.accentCode }
                tallies[key] = entry
            }
        }
        let best = tallies.values.max { lhs, rhs in
            let ls = lhs.count * 100 + lhs.anchorCount * 30 + lhs.studioCount * 10
            let rs = rhs.count * 100 + rhs.anchorCount * 30 + rhs.studioCount * 10
            if ls != rs { return ls < rs }
            return lhs.name > rhs.name
        }
        let primaryAccent = best?.accent
        var altAccent: String?
        var altSpeaker: String?
        if let primaryAccent, !primaryAccent.isEmpty {
            for match in matches {
                if let alt = preferredAlternateClip(in: match, excludingAccent: primaryAccent) {
                    altAccent = alt.clip.accentCode
                    altSpeaker = alt.speaker.name
                    break
                }
            }
        }
        return AnchorSummary(
            primaryAccent: primaryAccent,
            primarySpeaker: best?.name,
            alternateAccent: altAccent,
            alternateSpeaker: altSpeaker
        )
    }
}
