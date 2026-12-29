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
}
