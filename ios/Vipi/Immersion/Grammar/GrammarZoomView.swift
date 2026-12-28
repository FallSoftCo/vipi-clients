import NaturalLanguage
import SwiftUI
import VipiCore
import os

/// Presentation target for the `2×` full-screen offline grammar sheet.
struct GrammarSheetTarget: Identifiable, Equatable {
    let id: UUID
    let text: String
    let language: String
    let speech: SpeechPlayback?
    var allowCellularDownloads: Bool = CellularDownloadPreference.isAllowed()

    static func == (lhs: GrammarSheetTarget, rhs: GrammarSheetTarget) -> Bool {
        lhs.id == rhs.id && lhs.text == rhs.text && lhs.language == rhs.language
            && lhs.allowCellularDownloads == rhs.allowCellularDownloads
    }
}

/// Language-aware resolver ensuring chat actions and `ShareTranslateGrammarSheet` detect which
/// of the 65 offline grammar packs (`ar, en, es, fr, pt, it, de, ru, tr, he, fa, hi, ur, ja, ko, zh,
/// nl, pl, uk, sv, el, cs, ro, ca, da, nb, sk, hr, sr, bg, sl, is, sq, fi, hu, et, lt, lv, sw,
/// id, ms, vi, tl, af, az, eu, be, bs, mk, gl, ga, cy, th, bn, ta, te, mr, gu, kn, ml, ka, ug,
/// eo, ht, mt`) matches the text or its translated practice output instead of failing silently
/// when `targetLanguage` is unsupported (e.g. `"ne"` or `"ps"`).
enum GrammarLanguageDetector {
    private static let unsupportedCyrillicCodes: Set<String> = ["kk", "ky", "mn", "tg"]
    private static let unsupportedArabicScriptCodes: Set<String> = ["ps", "ckb"]
    private static let nonHindiDevanagariCodes: Set<String> = ["ne", "sa"]
    private static let nonHebrewScriptCodes: Set<String> = ["yi"]
    private static let belarusianDistinctChars = Set("ўЎ")
    private static let macedonianDistinctChars = Set("ѓЃќЌѕЅ")
    private static let ukrainianExclusiveChars = Set("єЄїЇґҐ")
    private static let sharedUkBeChars = Set("іІ")
    private static let serbianExclusiveChars = Set("ђЂћЋ")
    private static let sharedSrMkChars = Set("јЈљЉњЊџЏ")
    private static let nonBelarusianCyrillicChars = Set("ъЪиИ")
    private static let russianDistinctChars = Set("ёЁъЪыЫэЭ")
    private static let russianOnlyDistinctChars = Set("ёЁыЫэЭ")
    private static let uyghurDistinctChars = Set("\u{06D5}\u{06D0}\u{06C6}\u{06C7}\u{06C8}\u{06CB}\u{06AD}")
    private static let urduDistinctChars = Set(
        "\u{0679}\u{0688}\u{0691}\u{06BA}\u{06D2}\u{06BE}\u{06C1}\u{06C2}\u{06C3}\u{06D4}")
    private static let persianDistinctChars = Set("\u{067E}\u{0686}\u{0698}\u{06AF}\u{06A9}\u{06CC}")
    private static let arabicDistinctChars = Set("\u{0629}\u{0649}")
    private static let polishNonMalteseChars = Set("łŁąĄęĘśŚźŹ")
    private static let directScriptMap: [ScriptKind: GrammarLanguage] = [
        .hangul: .ko,
        .kana: .ja,
        .bengali: .bn,
        .gujarati: .gu,
        .tamil: .ta,
        .telugu: .te,
        .kannada: .kn,
        .malayalam: .ml,
        .thai: .th,
        .georgian: .ka,
        .greek: .el
    ]
    private static let latinHintRules: [(chars: Set<Character>, lang: GrammarLanguage)] = [
        (Set("ắằẳẵặấầẩẫậếềểễệốồổỗộớờởỡợứừửữựảạẻẽẹỉĩịỏọủũụỷỹỵơưƠƯ"), .vi),
        (Set("ĉĈĝĜĥĤĵĴŝŜŭŬ"), .eo),
        (Set("ħĦċĊġĠ"), .mt),
        (Set("əƏ"), .az),
        (Set("ŵŴŷŶ"), .cy),
        (Set("þÞðÐ"), .`is`),
        (Set("őŐűŰ"), .hu),
        (Set("ėĖįĮųŲ"), .lt),
        (Set("āĀēĒīĪģĢķĶļĻņŅ"), .lv),
        (Set("ĺĹŕŔľĽ"), .sk),
        (Set("șȘțȚăĂţŢ"), .ro),
        (Set("ğĞıİ"), .tr),
        (Set("łŁąĄęĘśŚźŹżŻ"), .pl),
        (Set("řŘěĚůŮ"), .cs),
        (Set("şŞ"), .tr),
        (Set("ßẞ"), .de),
        (Set("¿¡"), .es),
        (Set("ñÑ"), .es),
        (Set("ãÃõÕ"), .pt),
        (Set("œŒ"), .fr)
    ]

    /// Detects if `text` itself is written in one of the 65 offline grammar pack languages.
    static func detectTextLanguage(_ text: String, preferred: GrammarLanguage? = nil) -> GrammarLanguage? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, ScriptKind.containsAnyLetter(trimmed) else { return nil }
        if let scriptResult = detectNonLatinLanguage(trimmed, preferred: preferred) {
            return scriptResult.language
        }
        if let latinHint = detectLatinAccentLanguage(trimmed, preferred: preferred) {
            return latinHint
        }
        if let preferred, nlRecognizerUnsupportedLatinTargets.contains(preferred) {
            return nil
        }
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(trimmed)
        let hyps = recognizer.languageHypotheses(withMaximum: 4)
        if let dom = recognizer.dominantLanguage {
            let code = LocalLanguageCatalog.canonicalCode(dom.rawValue)
            let score = hyps[dom] ?? 0
            if let supported = GrammarLanguage.resolve(code), score >= 0.45 {
                return supported
            }
            if score >= 0.60 {
                return nil
            }
        }
        return nil
    }

    private enum ScriptDetectionResult {
        case matched(GrammarLanguage)
        case unsupportedNonLatin

        var language: GrammarLanguage? {
            if case .matched(let lang) = self { return lang }
            return nil
        }
    }

    private static let directScriptOrder: [ScriptKind] = [
        .hangul, .kana, .bengali, .gujarati, .tamil, .telugu, .kannada, .malayalam, .thai, .georgian, .greek
    ]

    private static func detectNonLatinLanguage(
        _ trimmed: String, preferred: GrammarLanguage?
    ) -> ScriptDetectionResult? {
        var found = Set<ScriptKind>()
        for scalar in trimmed.unicodeScalars {
            if let kind = ScriptKind.of(scalar), kind != .latin {
                found.insert(kind)
            }
        }
        for kind in directScriptOrder where found.contains(kind) {
            if let lang = directScriptMap[kind] { return .matched(lang) }
        }
        if found.contains(.han) {
            if preferred == .ja {
                let recognizer = NLLanguageRecognizer()
                recognizer.processString(trimmed)
                if recognizer.dominantLanguage == .japanese { return .matched(.ja) }
            }
            return .matched(.zh)
        }
        if found.contains(.hebrew) {
            return matchesExcludedDominant(trimmed, excluded: nonHebrewScriptCodes)
                ? .unsupportedNonLatin : .matched(.he)
        }
        if found.contains(.devanagari) {
            return detectDevanagariLanguage(trimmed, preferred: preferred)
        }
        if found.contains(.arabic) {
            return detectPersoArabicLanguage(trimmed, preferred: preferred)
        }
        if found.contains(.cyrillic) {
            return detectCyrillicLanguage(trimmed, preferred: preferred)
        }
        return nil
    }

    private static let nepaliDistinctSubstrings = ["तपाईं", "तपाईँ", "हुनुहुन्छ", "छैन", "गर्छु", "गर्नु"]

    private static func detectDevanagariLanguage(
        _ trimmed: String, preferred: GrammarLanguage?
    ) -> ScriptDetectionResult {
        if nepaliDistinctSubstrings.contains(where: { trimmed.contains($0) }) {
            return .unsupportedNonLatin
        }
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(trimmed)
        let domCode = recognizer.dominantLanguage.map { LocalLanguageCatalog.canonicalCode($0.rawValue) }
        if let domCode, nonHindiDevanagariCodes.contains(domCode) {
            return .unsupportedNonLatin
        }
        if trimmed.contains("\u{0933}") || domCode == "mr" || preferred == .mr {
            return .matched(.mr)
        }
        return .matched(.hi)
    }

    private static func detectCyrillicLanguage(
        _ trimmed: String, preferred: GrammarLanguage?
    ) -> ScriptDetectionResult {
        if trimmed.contains(where: { belarusianDistinctChars.contains($0) }) { return .matched(.be) }
        if trimmed.contains(where: { macedonianDistinctChars.contains($0) }) { return .matched(.mk) }
        if trimmed.contains(where: { ukrainianExclusiveChars.contains($0) }) { return .matched(.uk) }
        if trimmed.contains(where: { serbianExclusiveChars.contains($0) }) { return .matched(.sr) }
        if trimmed.contains(where: { sharedUkBeChars.contains($0) }) {
            let looksBe =
                preferred == .be
                || (trimmed.contains(where: { russianOnlyDistinctChars.contains($0) })
                    && !trimmed.contains(where: { nonBelarusianCyrillicChars.contains($0) }))
            return .matched(looksBe ? .be : .uk)
        }
        if trimmed.contains(where: { sharedSrMkChars.contains($0) }) {
            return .matched(preferred == .mk ? .mk : .sr)
        }
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(trimmed)
        if let dom = recognizer.dominantLanguage?.rawValue {
            let code = LocalLanguageCatalog.canonicalCode(dom)
            if code == "uk" { return .matched(.uk) }
            if code == "sr" { return .matched(.sr) }
            if code == "bg" { return .matched(.bg) }
            if code == "be" { return .matched(.be) }
            if code == "mk" { return .matched(.mk) }
            if unsupportedCyrillicCodes.contains(code) { return .unsupportedNonLatin }
        }
        if !trimmed.contains(where: { nonBelarusianCyrillicChars.contains($0) }), preferred == .be {
            return .matched(.be)
        }
        if !trimmed.contains(where: { russianDistinctChars.contains($0) }),
            let preferred, preferred == .uk || preferred == .sr || preferred == .mk
        {
            return .matched(preferred)
        }
        if !trimmed.contains(where: { russianOnlyDistinctChars.contains($0) }), preferred == .bg {
            return .matched(.bg)
        }
        return .matched(.ru)
    }

    private static func detectPersoArabicLanguage(
        _ trimmed: String, preferred: GrammarLanguage?
    ) -> ScriptDetectionResult {
        if matchesExcludedDominant(trimmed, excluded: unsupportedArabicScriptCodes) {
            return .unsupportedNonLatin
        }
        if trimmed.contains(where: { uyghurDistinctChars.contains($0) }) { return .matched(.ug) }
        if trimmed.contains(where: { urduDistinctChars.contains($0) }) { return .matched(.ur) }
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(trimmed)
        if let dom = recognizer.dominantLanguage?.rawValue {
            let code = LocalLanguageCatalog.canonicalCode(dom)
            if code == "ur" { return .matched(.ur) }
            if code == "fa" { return .matched(.fa) }
            if code == "ar" && !trimmed.contains(where: { persianDistinctChars.contains($0) })
                && !trimmed.contains("\u{200C}")
            {
                return .matched(.ar)
            }
        }
        if trimmed.contains(where: { persianDistinctChars.contains($0) }) || trimmed.contains("\u{200C}") {
            return .matched(preferred == .ur ? .ur : .fa)
        }
        if !trimmed.contains("\u{0629}"), preferred == .ug {
            return .matched(.ug)
        }
        if !trimmed.contains(where: { arabicDistinctChars.contains($0) }),
            let preferred, preferred == .fa || preferred == .ur
        {
            return .matched(preferred)
        }
        return .matched(.ar)
    }

    private static func matchesExcludedDominant(_ trimmed: String, excluded: Set<String>) -> Bool {
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(trimmed)
        guard let dom = recognizer.dominantLanguage?.rawValue else { return false }
        return excluded.contains(LocalLanguageCatalog.canonicalCode(dom))
    }

    private static func detectLatinAccentLanguage(
        _ trimmed: String, preferred: GrammarLanguage?
    ) -> GrammarLanguage? {
        if trimmed.contains("l·l") || trimmed.contains("L·L") || trimmed.contains("ŀ") || trimmed.contains("Ŀ") {
            return .ca
        }
        for rule in latinHintRules where trimmed.contains(where: { rule.chars.contains($0) }) {
            if rule.lang == .pl && preferred == .mt
                && !trimmed.contains(where: { polishNonMalteseChars.contains($0) })
            {
                return .mt
            }
            if rule.lang == .tr && preferred == .az { return .az }
            if rule.lang == .es && preferred == .gl && !trimmed.contains("¿") && !trimmed.contains("¡") {
                return .gl
            }
            if rule.lang == .pt && preferred == .et && trimmed.contains(where: { $0 == "õ" || $0 == "Õ" }) {
                return .et
            }
            return rule.lang
        }
        if trimmed.contains("đ") || trimmed.contains("Đ") {
            if preferred == .sr { return .sr }
            if preferred == .bs { return .bs }
            return .hr
        }
        return nil
    }

    /// Supported Latin-script packs that Apple's `NLLanguageRecognizer` does not natively model,
    /// so closed-world Latin guesses (e.g. Indonesian/Malay for Swahili or Spanish for Galician)
    /// must not veto an explicit supported `targetLanguage` unless the text carries an unsupported script.
    private static let nlRecognizerUnsupportedLatinTargets: Set<GrammarLanguage> = [
        .sw, .sq, .et, .lt, .lv, .sl, .sr, .`is`,
        .af, .az, .eu, .bs, .gl, .ga, .cy, .tl,
        .eo, .ht, .mt
    ]

    private static func isConfidentlyUnsupportedLanguage(
        _ text: String, targetLanguage: GrammarLanguage? = nil
    ) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return true }
        let unsupportedScripts: Set<ScriptKind> = [.other]
        for scalar in trimmed.unicodeScalars {
            if let kind = ScriptKind.of(scalar), unsupportedScripts.contains(kind) {
                return true
            }
        }
        if let targetLanguage, !ScriptKind.containsNonLatinLetters(trimmed),
            nlRecognizerUnsupportedLatinTargets.contains(targetLanguage)
        {
            return false
        }
        let recognizer = NLLanguageRecognizer()
        recognizer.processString(trimmed)
        guard let dom = recognizer.dominantLanguage else { return false }
        let code = LocalLanguageCatalog.canonicalCode(dom.rawValue)
        guard GrammarLanguage.resolve(code) == nil else { return false }
        let score = recognizer.languageHypotheses(withMaximum: 3)[dom] ?? 0
        return score >= 0.60
    }

    private struct ResolveCacheKey: Hashable, Sendable {
        let rawText: String
        let cachedPracticeText: String?
        let cachedPracticeLanguage: String?
        let cachedInputLanguage: String?
        let targetLanguage: String
        let knownLanguage: String
    }

    private enum ResolveCacheEntry: Sendable {
        case found(text: String, language: GrammarLanguage)
        case none
    }

    private struct ResolveCacheState: Sendable {
        var entries: [ResolveCacheKey: ResolveCacheEntry] = [:]
        var order: [ResolveCacheKey] = []
    }

    static let maxResolveCacheEntries = 256
    private static let resolveCache = OSAllocatedUnfairLock(initialState: ResolveCacheState())

    static func clearResolveCacheForTesting() {
        resolveCache.withLock { state in
            state.entries.removeAll(keepingCapacity: false)
            state.order.removeAll(keepingCapacity: false)
        }
    }

    static var resolveCacheCountForTesting: Int {
        resolveCache.withLock { $0.entries.count }
    }

    /// Resolves the best `(text, GrammarLanguage)` pair for a chat message or shared text snippet.
    /// Memoized in a bounded thread-safe LRU cache so SwiftUI `body` passes stay O(1).
    /// Returns `nil` when neither the text nor the translated practice output belongs to the 65 supported packs.
    static func resolveTarget(
        rawText: String,
        cachedPracticeText: String? = nil,
        cachedPracticeLanguage: String? = nil,
        cachedInputLanguage: String? = nil,
        targetLanguage: String,
        knownLanguage: String
    ) -> (text: String, language: GrammarLanguage)? {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }

        let key = ResolveCacheKey(
            rawText: rawText,
            cachedPracticeText: cachedPracticeText,
            cachedPracticeLanguage: cachedPracticeLanguage,
            cachedInputLanguage: cachedInputLanguage,
            targetLanguage: targetLanguage,
            knownLanguage: knownLanguage
        )
        if let cached = resolveCache.withLock({ state -> ResolveCacheEntry? in
            guard let entry = state.entries[key] else { return nil }
            if let idx = state.order.firstIndex(of: key), idx != state.order.count - 1 {
                state.order.remove(at: idx)
                state.order.append(key)
            }
            return entry
        }) {
            switch cached {
            case .found(let text, let language):
                return (text, language)
            case .none:
                return nil
            }
        }

        let resolved = computeTarget(
            rawText: rawText,
            trimmed: trimmed,
            cachedPracticeText: cachedPracticeText,
            cachedPracticeLanguage: cachedPracticeLanguage,
            cachedInputLanguage: cachedInputLanguage,
            targetLanguage: targetLanguage,
            knownLanguage: knownLanguage
        )
        let entry: ResolveCacheEntry = resolved.map { .found(text: $0.text, language: $0.language) } ?? .none
        resolveCache.withLock { state in
            if state.entries[key] == nil {
                while state.order.count >= maxResolveCacheEntries, let evicted = state.order.first {
                    state.order.removeFirst()
                    state.entries.removeValue(forKey: evicted)
                }
                state.order.append(key)
            }
            state.entries[key] = entry
        }
        return resolved
    }

    private static func computeTarget(
        rawText: String,
        trimmed: String,
        cachedPracticeText: String?,
        cachedPracticeLanguage: String?,
        cachedInputLanguage: String?,
        targetLanguage: String,
        knownLanguage: String
    ) -> (text: String, language: GrammarLanguage)? {
        if let pText = cachedPracticeText?.trimmingCharacters(in: .whitespacesAndNewlines),
            !pText.isEmpty,
            let pLang = cachedPracticeLanguage.flatMap(GrammarLanguage.resolve)
        {
            return (pText, pLang)
        }
        if let inLang = cachedInputLanguage.flatMap(GrammarLanguage.resolve) {
            return (rawText, inLang)
        }
        let preferred = GrammarLanguage.resolve(targetLanguage) ?? GrammarLanguage.resolve(knownLanguage)
        if let nonLatin = detectNonLatinLanguage(trimmed, preferred: preferred) {
            return nonLatin.language.map { (rawText, $0) }
        }
        if let detected = detectTextLanguage(trimmed, preferred: preferred) {
            return (rawText, detected)
        }
        if let tLang = GrammarLanguage.resolve(targetLanguage),
            !isConfidentlyUnsupportedLanguage(trimmed, targetLanguage: tLang)
        {
            return (rawText, tLang)
        }
        return nil
    }
}

/// Pure SwiftUI wrapping flow layout (zero inner scroll) honoring explicit RTL/LTR physical coordinates.
struct GrammarFlowLayout: Layout {
    var spacing: CGFloat = 6
    var lineSpacing: CGFloat = 8
    var isRTL: Bool = false

    static func computePlacements(
        sizes: [CGSize],
        in bounds: CGRect,
        spacing: CGFloat = 6,
        lineSpacing: CGFloat = 8,
        isRTL: Bool = false
    ) -> (totalSize: CGSize, origins: [CGPoint]) {
        guard !sizes.isEmpty else {
            return (.zero, [])
        }
        let maxWidth = bounds.width.isFinite && bounds.width > 0 ? bounds.width : .greatestFiniteMagnitude
        var rows: [[(index: Int, size: CGSize)]] = [[]]
        var currentWidth: CGFloat = 0
        var maxRowWidth: CGFloat = 0

        for (index, size) in sizes.enumerated() {
            if currentWidth > 0 && currentWidth + size.width > maxWidth {
                maxRowWidth = max(maxRowWidth, max(0, currentWidth - spacing))
                rows.append([])
                currentWidth = 0
            }
            rows[rows.count - 1].append((index, size))
            currentWidth += size.width + spacing
        }
        maxRowWidth = max(maxRowWidth, max(0, currentWidth - spacing))

        var origins = Array(repeating: CGPoint.zero, count: sizes.count)
        var y = bounds.minY
        var totalHeight: CGFloat = 0

        for (rowIdx, row) in rows.enumerated() {
            let rowHeight = row.map(\.size.height).max() ?? 0
            if isRTL {
                var x = bounds.maxX
                for item in row {
                    x -= item.size.width
                    origins[item.index] = CGPoint(x: x, y: y + (rowHeight - item.size.height) * 0.5)
                    x -= spacing
                }
            } else {
                var x = bounds.minX
                for item in row {
                    origins[item.index] = CGPoint(x: x, y: y + (rowHeight - item.size.height) * 0.5)
                    x += item.size.width + spacing
                }
            }
            y += rowHeight + lineSpacing
            totalHeight += rowHeight + (rowIdx > 0 ? lineSpacing : 0)
        }

        let fittedWidth = maxWidth.isFinite ? min(maxWidth, maxRowWidth) : maxRowWidth
        return (CGSize(width: fittedWidth, height: totalHeight), origins)
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let sizes = subviews.map { $0.sizeThatFits(.unspecified) }
        let width = proposal.width ?? .greatestFiniteMagnitude
        let probeBounds = CGRect(x: 0, y: 0, width: width, height: 0)
        return Self.computePlacements(
            sizes: sizes,
            in: probeBounds,
            spacing: spacing,
            lineSpacing: lineSpacing,
            isRTL: isRTL
        ).totalSize
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let sizes = subviews.map { $0.sizeThatFits(.unspecified) }
        let origins = Self.computePlacements(
            sizes: sizes,
            in: bounds,
            spacing: spacing,
            lineSpacing: lineSpacing,
            isRTL: isRTL
        ).origins
        let physicalTopLeft = UnitPoint(x: 0, y: 0)
        for (idx, subview) in subviews.enumerated() where idx < origins.count {
            subview.place(
                at: origins[idx],
                anchor: physicalTopLeft,
                proposal: ProposedViewSize(sizes[idx])
            )
        }
    }
}

/// `1×` inline blown-up gloss rendered inside a chat bubble without nested vertical scrolling.
/// Caps inline words at 14 and offers one-tap expansion to the `2×` full-screen sheet.
struct GrammarZoomInlineView: View {
    static let maxInlineWords = 14

    let text: String
    let language: String
    let messageID: String
    var speech: SpeechPlayback? = nil
    var allowCellularDownloads: Bool = CellularDownloadPreference.isAllowed()
    let onExpandFull: () -> Void
    let onCollapse: () -> Void

    @State private var analysis: UniversalMessage?
    @State private var analysisError: String?
    @State private var packStore = GrammarPackStore.shared

    private var resolvedLanguage: GrammarLanguage? { GrammarLanguage.resolve(language) }
    private var canonicalLang: String { resolvedLanguage?.rawValue ?? language }
    private var isRTL: Bool { resolvedLanguage?.isRTL ?? false }
    private var downloadState: GrammarPackStore.DownloadState { packStore.state(for: canonicalLang) }

    var body: some View {
        VStack(alignment: isRTL ? .trailing : .leading, spacing: 8) {
            headerBar
            if resolvedLanguage == nil {
                Text("Couldn’t analyze this message offline.")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            } else if !packStore.isInstalled(canonicalLang) {
                packDownloadPrompt
            } else if let analysis {
                inlineTokensBody(analysis)
            } else if let analysisError {
                Text(analysisError)
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            } else {
                ProgressView()
                    .controlSize(.small)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.vertical, 6)
            }
        }
        .padding(12)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiPalette.color(.outline).opacity(0.45), lineWidth: 1)
        )
        .environment(\.layoutDirection, isRTL ? .rightToLeft : .leftToRight)
        .task(id: "\(canonicalLang)|\(text)|\(packStore.isInstalled(canonicalLang))") {
            await loadAnalysisIfReady()
        }
        .accessibilityIdentifier("grammar-inline-1x")
    }

    private var headerBar: some View {
        HStack(spacing: 8) {
            Label("Grammar", systemImage: "text.magnifyingglass")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.action))
            Spacer(minLength: 4)
            if resolvedLanguage != nil {
                Button(action: onExpandFull) {
                    Image(systemName: "arrow.up.left.and.arrow.down.right")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Open full grammar breakdown")
            }
            Button(action: onCollapse) {
                Image(systemName: "xmark")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.secondary))
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Close grammar breakdown")
        }
        .frame(minHeight: 44)
    }

    @ViewBuilder private var packDownloadPrompt: some View {
        let sizeText = packStore.gzipSizeMiB(for: canonicalLang).map { String(format: "%.1f MiB", $0) } ?? ""
        VStack(alignment: .leading, spacing: 8) {
            switch downloadState {
            case .downloading(let progress):
                ProgressView(value: progress)
                    .tint(VipiPalette.color(.action))
                Text("Downloading offline grammar pack…")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            case .verifying:
                ProgressView()
                    .controlSize(.small)
                Text("Verifying grammar pack…")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            case .failed(let message):
                Text(message)
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.failed))
                downloadButton(sizeText: sizeText)
            case .idle, .installed:
                Text("Download this offline language pack to explore grammar.")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
                downloadButton(sizeText: sizeText)
            }
        }
    }

    private func downloadButton(sizeText: String) -> some View {
        Button {
            let lang = canonicalLang
            let allowCellular = allowCellularDownloads
            Task { _ = try? await packStore.ensurePackInstalled(lang, allowCellular: allowCellular) }
        } label: {
            HStack(spacing: 6) {
                Image(systemName: "arrow.down.circle.fill")
                Text(
                    sizeText.isEmpty
                        ? String(localized: "Download pack")
                        : String(format: String(localized: "Download pack (%@)"), sizeText))
            }
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(VipiPalette.color(.onAction))
            .padding(.horizontal, 14)
            .frame(minHeight: 44)
            .background(VipiPalette.color(.action), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("grammar-download-button")
    }

    @ViewBuilder private func inlineTokensBody(_ message: UniversalMessage) -> some View {
        let wordTokens = message.tokens.filter { $0.kind == "word" }
        let shown = Array(wordTokens.prefix(Self.maxInlineWords))
        GrammarFlowLayout(spacing: 6, lineSpacing: 8, isRTL: isRTL) {
            ForEach(Array(shown.enumerated()), id: \.offset) { _, token in
                inlineChip(token)
            }
        }
        .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        if wordTokens.count > Self.maxInlineWords {
            Button(action: onExpandFull) {
                Text(String(format: String(localized: "Full breakdown (%lld words)"), wordTokens.count))
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.action))
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        } else {
            Button(action: onExpandFull) {
                Text("Explore grammar & concepts")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.action))
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }

    private func inlineChip(_ token: UniversalToken) -> some View {
        let gloss = token.primary?.shortGloss ?? ""
        return Button {
            if let speech {
                speech.cycleTap(message: messageID, spans: [(token.raw, canonicalLang)])
            }
        } label: {
            VStack(alignment: .center, spacing: 2) {
                Text(token.raw)
                    .font(.body.weight(.medium))
                    .foregroundStyle(VipiPalette.color(.ink))
                if !gloss.isEmpty {
                    Text(gloss)
                        .font(.caption2)
                        .foregroundStyle(VipiPalette.color(.secondary))
                        .lineLimit(1)
                }
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 6)
            .frame(minWidth: 44, minHeight: 44)
            .background(VipiPalette.color(.subdued), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(gloss.isEmpty ? token.raw : "\(token.raw), \(gloss)")
    }

    private func loadAnalysisIfReady() async {
        guard resolvedLanguage != nil, let dbURL = packStore.databaseURL(for: canonicalLang) else {
            analysis = nil
            analysisError = nil
            return
        }
        analysisError = nil
        do {
            let result = try await GrammarEngine.shared.explain(
                text: text,
                language: canonicalLang,
                databaseURL: dbURL
            )
            guard !Task.isCancelled else { return }
            analysis = result
        } catch {
            guard !Task.isCancelled else { return }
            analysisError = String(localized: "Couldn’t analyze this message offline.")
        }
    }
}
