import Foundation

/// Decision returned by `SlangTranslationAugmenter.augment(...)`.
public enum SlangAugmentResult: Sendable, Equatable {
    /// Complete slang/idiom translation ready to return directly (bypasses NMT).
    case directBypass(String, gloss: String?)
    /// Plain standard-register rewrite to feed into Apple Translation / Bergamot.
    case canonicalizedForNMT(String)
    /// Untouched text; proceed with normal NMT translation.
    case passthrough
}

/// Multi-language pre-NMT slang/idiom bypass & canonicalization pipeline shared by
/// `ConversationImmersion` and `NotificationImmersion` (NSE).
public enum SlangTranslationAugmenter {
    /// Canonicalizes BCP-47 tags to VSL1 base ISO-639-1 pack codes:
    /// `no`/`nn` -> `nb`, `fil` -> `tl`, `cmn`/`zh-*` -> `zh`, `pt-*` -> `pt`, `iw` -> `he`, `in` -> `id`.
    public static func canonicalLanguage(_ raw: String) -> String {
        let normalized = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .replacingOccurrences(of: "_", with: "-")
        guard !normalized.isEmpty else { return "" }
        let base = normalized.split(separator: "-", maxSplits: 1).first.map(String.init) ?? normalized
        switch base {
        case "no", "nn": return "nb"
        case "fil": return "tl"
        case "cmn": return "zh"
        case "iw": return "he"
        case "in": return "id"
        default: return base
        }
    }

    private static func slashCandidates(_ text: String) -> [String] {
        let parts = text.components(separatedBy: " / ")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        return parts.isEmpty ? [text] : parts
    }

    private static func firstCleanPhrase(_ text: String) -> String {
        slashCandidates(text).first ?? text
    }

    public static func augment(
        sourceLang: String,
        targetLang: String,
        text: String,
        packProvider: (String) -> Vsl1PackReader?
    ) -> SlangAugmentResult {
        augment(
            sourceLang: sourceLang,
            targetLang: targetLang,
            text: text,
            pairPackProvider: nil,
            packProvider: packProvider
        )
    }

    public static func augment(
        sourceLang: String,
        targetLang: String,
        text: String,
        pairPackProvider: ((String, String) -> Vsl2PairPackReader?)?,
        packProvider: (String) -> Vsl1PackReader?
    ) -> SlangAugmentResult {
        let src = canonicalLanguage(sourceLang)
        let dst = canonicalLanguage(targetLang)
        guard !src.isEmpty, !dst.isEmpty, src != dst,
            !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        else {
            return .passthrough
        }

        if let pairPackProvider,
            let direct = augmentDirectPair(
                src: src, dst: dst, text: text, pairPackProvider: pairPackProvider)
        {
            return direct
        }

        if dst == "en" {
            return augmentToEnglish(src: src, text: text, packProvider: packProvider)
        }
        if src == "en" {
            return augmentFromEnglish(dst: dst, text: text, packProvider: packProvider)
        }
        return augmentCrossLanguage(src: src, dst: dst, text: text, packProvider: packProvider)
    }

    private static func augmentDirectPair(
        src: String,
        dst: String,
        text: String,
        pairPackProvider: (String, String) -> Vsl2PairPackReader?
    ) -> SlangAugmentResult? {
        let (langA, langB) = src < dst ? (src, dst) : (dst, src)
        guard let pairPack = pairPackProvider(langA, langB),
            let hit = pairPack.lookupDirect(text: text, sourceLang: src, targetLang: dst),
            !hit.record.target.isEmpty
        else { return nil }
        let target = firstCleanPhrase(hit.record.target)
        let out = SlangNormalizer.reattachEnvelope(
            hit.envelope, replacement: target, targetLang: dst)
        let gloss = hit.record.gloss.isEmpty ? nil : hit.record.gloss
        return .directBypass(out, gloss: gloss)
    }

    private static func augmentToEnglish(
        src: String,
        text: String,
        packProvider: (String) -> Vsl1PackReader?
    ) -> SlangAugmentResult {
        guard let srcPack = packProvider(src) else { return .passthrough }
        if let hit = srcPack.lookupWholeUtterance(text: text, lang: src), !hit.record.primary.isEmpty {
            let primary = firstCleanPhrase(hit.record.primary)
            let out = SlangNormalizer.reattachEnvelope(
                hit.envelope, replacement: primary, targetLang: "en")
            let gloss = hit.record.gloss.isEmpty ? nil : hit.record.gloss
            return .directBypass(out, gloss: gloss)
        }
        let (rewritten, matched) = srcPack.applyShorthandRewrites(text: text, lang: src)
        return (!matched.isEmpty && rewritten != text) ? .canonicalizedForNMT(rewritten) : .passthrough
    }

    private static func augmentFromEnglish(
        dst: String,
        text: String,
        packProvider: (String) -> Vsl1PackReader?
    ) -> SlangAugmentResult {
        if let dstPack = packProvider(dst),
            let hit = dstPack.lookupEnglishToLocal(enText: text),
            !hit.record.primary.isEmpty
        {
            let primary = firstCleanPhrase(hit.record.primary)
            let out = SlangNormalizer.reattachEnvelope(
                hit.envelope, replacement: primary, targetLang: dst)
            return .directBypass(out, gloss: nil)
        }
        guard let enPack = packProvider("en") else { return .passthrough }
        if let hit = enPack.lookupWholeUtterance(text: text, lang: "en"), !hit.record.canon.isEmpty {
            let out = SlangNormalizer.reattachEnvelope(
                hit.envelope, replacement: hit.record.canon, targetLang: "en")
            return .canonicalizedForNMT(out)
        }
        let (rewritten, matched) = enPack.applyShorthandRewrites(text: text, lang: "en")
        return (!matched.isEmpty && rewritten != text) ? .canonicalizedForNMT(rewritten) : .passthrough
    }

    private static func augmentCrossLanguage(
        src: String,
        dst: String,
        text: String,
        packProvider: (String) -> Vsl1PackReader?
    ) -> SlangAugmentResult {
        guard let srcPack = packProvider(src) else { return .passthrough }
        if let srcHit = srcPack.lookupWholeUtterance(text: text, lang: src) {
            if !srcHit.record.primary.isEmpty, let dstPack = packProvider(dst) {
                for candidate in slashCandidates(srcHit.record.primary) {
                    if let dstHit = dstPack.lookupEnglishToLocal(
                        enText: candidate, polarity: srcHit.envelope.polarity),
                        !dstHit.record.primary.isEmpty
                    {
                        let primary = firstCleanPhrase(dstHit.record.primary)
                        let out = SlangNormalizer.reattachEnvelope(
                            srcHit.envelope, replacement: primary, targetLang: dst)
                        let gloss = srcHit.record.gloss.isEmpty ? nil : srcHit.record.gloss
                        return .directBypass(out, gloss: gloss)
                    }
                }
            }
            if !srcHit.record.canon.isEmpty {
                let out = SlangNormalizer.reattachEnvelope(
                    srcHit.envelope, replacement: srcHit.record.canon, targetLang: src)
                return .canonicalizedForNMT(out)
            }
        }
        let (rewritten, matched) = srcPack.applyShorthandRewrites(text: text, lang: src)
        return (!matched.isEmpty && rewritten != text) ? .canonicalizedForNMT(rewritten) : .passthrough
    }

    // MARK: - Short-Phrase VSL1 Sec 1 / Sec 2 Source-Language Hint

    /// Common English words that must never be stolen by a non-English VSL1 Sec 1 / Sec 2 entry
    /// when `NLLanguageRecognizer` predicts `"en"` (e.g. `"no way"`, `"no worries"`, `"noooo"`).
    private static let commonEnglishWords: Set<String> = [
        "a", "about", "abs", "ace", "after", "all", "also", "am", "an", "and", "any", "app", "are", "as", "at",
        "back", "bad", "be", "because", "been", "before", "being", "bro", "but", "buy", "by", "bye",
        "call", "can", "cant", "cc", "check", "clock", "come", "coming", "config", "cool", "could",
        "day", "dew", "did", "didnt", "do", "does", "doing", "done", "dont", "down", "dsl", "dude",
        "even", "fine", "for", "from", "get", "give", "go", "going", "good", "got", "grave", "great",
        "had", "has", "have", "he", "hello", "help", "her", "here", "hey", "hi", "him", "his", "how",
        "i", "idk", "if", "im", "in", "install", "into", "is", "issue", "it", "its",
        "just", "know", "lap", "let", "lets", "like", "lol", "lmao",
        "made", "make", "man", "map", "me", "merge", "message", "moment", "more", "morning", "most", "msg", "much",
        "my",
        "nap", "need", "new", "nice", "night", "no", "not", "now",
        "of", "off", "ok", "okay", "old", "omg", "on", "one", "only", "open", "or", "other", "our", "out", "over",
        "pat", "pb", "please", "power", "pr", "problem", "protocol", "put",
        "quick",
        "real", "really", "rep", "right",
        "saw", "say", "see", "self", "send", "sent", "server", "she", "should", "so", "some", "sorry", "still",
        "super", "sure", "sync",
        "take", "tap", "tbh", "tell", "text", "than", "thank", "thanks", "that", "the", "their", "them", "then",
        "there", "they", "theyre", "think", "this", "time", "to", "today", "told", "tomorrow", "tonight",
        "too", "took", "top", "toy", "two",
        "up", "update", "us", "use",
        "very", "want", "was", "way", "we", "well", "were", "what", "when", "where", "who", "why",
        "will", "with", "wont", "working", "worries", "worry", "would", "wtf",
        "yeah", "yep", "yes", "you", "your", "youre"
    ]

    /// Unambiguous English markers absent from common Spanish/French/Romance vocabulary.
    /// Presence of any marker in non-shorthand tokens prevents Sec 2 shorthand hints (e.g. `"check ntp tomorrow"`).
    private static let strongEnglishMarkers: Set<String> = [
        "about", "after", "already", "always", "and", "are", "because", "been", "before", "being",
        "call", "cannot", "cant", "check", "clock", "coming", "config", "could",
        "did", "didnt", "does", "doing", "done", "dont", "down",
        "from", "getting", "going", "good", "great",
        "had", "has", "have", "hello", "help", "here", "his", "how",
        "im", "install", "into", "is", "issue", "its",
        "just", "know", "lets", "like",
        "made", "make", "message", "more", "morning", "most", "much", "my",
        "need", "never", "night", "not", "now",
        "off", "only", "other", "our", "out", "over",
        "please", "problem", "protocol",
        "really", "right",
        "see", "send", "sent", "server", "she", "should", "some", "sorry", "still", "sync",
        "take", "text", "than", "thank", "thanks", "that", "the", "their", "them", "then",
        "there", "they", "theyre", "think", "this", "time", "today", "tomorrow", "tonight", "too",
        "update", "very", "want", "was", "way", "were", "what", "when", "where", "who", "why",
        "will", "with", "wont", "working", "worries", "worry", "would",
        "you", "your", "youre"
    ]

    private static func normalizedWordTokens(_ text: String) -> [String] {
        var tokens: [String] = []
        var current = String.UnicodeScalarView()
        let lower = SlangNormalizer.unifyQuotesAndLower(text, lang: "en")
        for scalar in lower.unicodeScalars {
            if scalar.properties.isAlphabetic || scalar.value == 0x27 {
                current.append(scalar)
            } else if !current.isEmpty {
                let raw = String(current).replacingOccurrences(of: "'", with: "")
                if !raw.isEmpty { tokens.append(raw) }
                current.removeAll(keepingCapacity: true)
            }
        }
        if !current.isEmpty {
            let raw = String(current).replacingOccurrences(of: "'", with: "")
            if !raw.isEmpty { tokens.append(raw) }
        }
        return tokens
    }

    private static func isCommonEnglishWord(_ token: String) -> Bool {
        let cleaned = token.replacingOccurrences(of: "'", with: "")
        guard !cleaned.isEmpty else { return false }
        for candidate in SlangNormalizer.elongationCandidates(cleaned) {
            if commonEnglishWords.contains(candidate) { return true }
        }
        return false
    }

    private static func orderedNonEnglishCandidateLanguages(
        known: String,
        target: String,
        installedLanguages: [String]
    ) -> [String] {
        var candidates: [String] = []
        var seen = Set<String>(["en"])
        if !target.isEmpty, seen.insert(target).inserted { candidates.append(target) }
        if !known.isEmpty, seen.insert(known).inserted { candidates.append(known) }
        for raw in installedLanguages.map(canonicalLanguage).sorted()
        where !raw.isEmpty && seen.insert(raw).inserted {
            candidates.append(raw)
        }
        return candidates
    }

    private static func hasTwoHopDirectBypass(
        hit: (record: Vsl1Record, envelope: SlangNormalizedEnvelope),
        target: String,
        targetPack: Vsl1PackReader?
    ) -> Bool {
        guard !target.isEmpty, !hit.record.primary.isEmpty else { return false }
        if target == "en" { return true }
        guard let targetPack else { return false }
        return slashCandidates(hit.record.primary).contains { candidate in
            guard let dstHit = targetPack.lookupEnglishToLocal(enText: candidate, polarity: hit.envelope.polarity)
            else { return false }
            return !dstHit.record.primary.isEmpty
        }
    }

    private static func resolveSec1LanguageHint(
        trimmed: String,
        known: String,
        target: String,
        englishContext: Bool,
        candidateLangs: [String],
        enPack: Vsl1PackReader?,
        packProvider: (String) -> Vsl1PackReader?
    ) -> String? {
        if enPack?.lookupWholeUtterance(text: trimmed, lang: "en") != nil { return nil }
        let targetPack = (!target.isEmpty && target != "en") ? packProvider(target) : nil
        if targetPack?.lookupEnglishToLocal(enText: trimmed) != nil { return nil }
        let env = SlangNormalizer.normalizeForLookup(trimmed, lang: "en")
        let coreTokens = normalizedWordTokens(env.coreNorm)
        let hasNonASCII = env.coreNorm.unicodeScalars.contains(where: { !$0.isASCII })
        if englishContext, !coreTokens.isEmpty, coreTokens.allSatisfy(isCommonEnglishWord) {
            return nil
        }
        for candidate in candidateLangs {
            let isThirdLanguage = candidate != target && candidate != known
            if isThirdLanguage && coreTokens.count < 2 && !hasNonASCII { continue }
            guard let pack = packProvider(candidate) else { continue }
            if englishContext, pack.lookupEnglishToLocal(enText: trimmed) != nil { continue }
            guard let hit = pack.lookupWholeUtterance(text: trimmed, lang: candidate) else { continue }
            if isThirdLanguage && !hasTwoHopDirectBypass(hit: hit, target: target, targetPack: targetPack) {
                continue
            }
            return candidate
        }
        return nil
    }

    private static func resolveSec2LanguageHint(
        trimmed: String,
        known: String,
        target: String,
        predicted: String?,
        predictedConfidence: Double,
        englishContext: Bool,
        enPack: Vsl1PackReader?,
        packProvider: (String) -> Vsl1PackReader?
    ) -> String? {
        guard !target.isEmpty, target != "en", target != known,
            let targetPack = packProvider(target)
        else { return nil }
        if predicted == "en", predictedConfidence >= 0.85 { return nil }
        let allTokens = normalizedWordTokens(trimmed)
        guard !allTokens.isEmpty, allTokens.count <= 12 else { return nil }
        if englishContext, let enPack, !enPack.applyShorthandRewrites(text: trimmed, lang: "en").matched.isEmpty {
            return nil
        }
        let (rewritten, matched) = targetPack.applyShorthandRewrites(text: trimmed, lang: target)
        guard !matched.isEmpty, rewritten != trimmed else { return nil }
        guard matched.contains(where: { !isCommonEnglishWord($0.key) }) else { return nil }
        if englishContext {
            let matchedKeys = Set(matched.flatMap { normalizedWordTokens($0.key) })
            let remainingTokens = allTokens.filter { !matchedKeys.contains($0) }
            if remainingTokens.contains(where: { strongEnglishMarkers.contains($0) }) { return nil }
        }
        return target
    }

    /// Resolves a deterministic `VSL1` Sec 1 / Sec 2 source-language hint when `NLLanguageRecognizer`
    /// misclassifies short foreign slang or shorthand (e.g. `"no mames"`, `"ntp, nos vemos manana"`)
    /// as `"en"` or returns low-confidence / `nil`.
    public static func resolveSourceLanguageHint(
        text: String,
        knownLang: String,
        targetLang: String,
        predictedLang: String?,
        predictedConfidence: Double = 0.0,
        installedLanguages: [String] = [],
        packProvider: (String) -> Vsl1PackReader?
    ) -> String? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.utf8.count <= 256 else { return nil }

        let known = canonicalLanguage(knownLang)
        let target = canonicalLanguage(targetLang)
        let predicted = predictedLang.map(canonicalLanguage).flatMap { $0.isEmpty ? nil : $0 }
        if let predicted, !target.isEmpty, predicted == target { return nil }

        let shouldProbe =
            predicted == nil || predicted == "en" || predicted == known || predictedConfidence < 0.85
        guard shouldProbe else { return nil }

        let candidateLangs = orderedNonEnglishCandidateLanguages(
            known: known, target: target, installedLanguages: installedLanguages)
        guard !candidateLangs.isEmpty else { return nil }

        let enPack = packProvider("en")
        let englishContext = predicted == "en" || known == "en"
        if let sec1Hit = resolveSec1LanguageHint(
            trimmed: trimmed, known: known, target: target, englishContext: englishContext,
            candidateLangs: candidateLangs, enPack: enPack, packProvider: packProvider
        ) {
            return sec1Hit
        }
        return resolveSec2LanguageHint(
            trimmed: trimmed, known: known, target: target,
            predicted: predicted, predictedConfidence: predictedConfidence,
            englishContext: englishContext, enPack: enPack, packProvider: packProvider
        )
    }
}
