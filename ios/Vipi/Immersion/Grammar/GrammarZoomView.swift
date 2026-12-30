import NaturalLanguage
import SwiftUI
import VipiCore
import os

/// Presentation target for the full-screen offline grammar breakdown sheet.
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

/// Inline interlinear grammar view rendered directly on an open surface inside a chat bubble
/// or note (zero nested boxes, zero language dropdown, zero detours to a separate packs screen).
struct GrammarZoomInlineView: View {
    static let maxInlineWords = 14

    let text: String
    let language: String
    let messageID: String
    var speech: SpeechPlayback? = nil
    var allowCellularDownloads: Bool = CellularDownloadPreference.isAllowed()
    var packStore: GrammarPackStore = .shared
    var inBubble: Bool = false
    let onExpandFull: () -> Void
    let onCollapse: () -> Void

    @State private var analysis: UniversalMessage?
    @State private var sentenceExplanation: GrammarSentenceExplanation?
    @State private var analysisError: String?
    @State private var selectedTokenIndex: Int?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.vipiOutgoingMessage) private var isOutgoing
    @Environment(\.vipiThemeId) private var themeId

    private var resolvedLanguage: GrammarLanguage? { GrammarLanguage.resolve(language) }
    private var canonicalLang: String { resolvedLanguage?.rawValue ?? language }
    private var languageDisplayName: String { GrammarLabView.localizedName(for: canonicalLang) }
    private var isRTL: Bool { resolvedLanguage?.isRTL ?? false }
    private var downloadState: GrammarPackStore.DownloadState { packStore.state(for: canonicalLang) }
    private var surfaceStyle: GrammarSurfaceStyle { inBubble ? .bubble(outgoing: isOutgoing) : .canvas }
    private var primaryInk: Color { GrammarAnatomyPalette.primaryInk(on: surfaceStyle, theme: themeId) }
    private var secondaryInk: Color { GrammarAnatomyPalette.secondaryInk(on: surfaceStyle, theme: themeId) }
    private var actionInk: Color { GrammarAnatomyPalette.actionInk(on: surfaceStyle, theme: themeId) }
    private var dividerColor: Color { GrammarAnatomyPalette.dividerColor(on: surfaceStyle, theme: themeId) }
    private var onActionInk: Color {
        VipiPalette.color(surfaceStyle.isOutgoingBubble ? .outgoing : .onAction, theme: themeId)
    }

    private var isInstalled: Bool {
        _ = packStore.states[canonicalLang]
        return packStore.installedLanguages.contains(canonicalLang) || packStore.isInstalled(canonicalLang)
    }

    var body: some View {
        VStack(alignment: isRTL ? .trailing : .leading, spacing: inBubble ? 8 : 10) {
            if !inBubble {
                headerBar
            }
            if resolvedLanguage == nil {
                Text("Couldn’t analyze this message offline.")
                    .font(.caption)
                    .foregroundStyle(secondaryInk)
            } else if !isInstalled {
                packDownloadPrompt
            } else if let analysis {
                inlineTokensBody(analysis)
            } else if let analysisError {
                Text(analysisError)
                    .font(.caption)
                    .foregroundStyle(secondaryInk)
            } else {
                ProgressView()
                    .controlSize(.small)
                    .tint(secondaryInk)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.vertical, 6)
            }
        }
        .padding(.horizontal, 6)
        .padding(.vertical, 4)
        .frame(maxWidth: inBubble ? .infinity : nil, alignment: isRTL ? .trailing : .leading)
        .environment(\.grammarSurfaceStyle, surfaceStyle)
        .environment(\.layoutDirection, isRTL ? .rightToLeft : .leftToRight)
        .task(id: "\(canonicalLang)|\(text)|\(isInstalled)") {
            await loadAnalysisIfReady()
        }
        .modifier(
            InBubbleGrammarAccessibilityActions(
                enabled: inBubble,
                canExpand: resolvedLanguage != nil,
                onExpandFull: onExpandFull,
                onCollapse: onCollapse
            )
        )
        .accessibilityIdentifier("grammar-inline-1x")
    }

    private var headerBar: some View {
        HStack(alignment: .center, spacing: 2) {
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text("Grammar")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(primaryInk)
                    .lineLimit(1)
                if resolvedLanguage != nil {
                    Text(languageDisplayName)
                        .font(.caption)
                        .foregroundStyle(secondaryInk)
                        .lineLimit(1)
                        .minimumScaleFactor(0.85)
                }
            }
            Spacer(minLength: 4)
            if let speech, resolvedLanguage != nil {
                Button {
                    speech.cycleTap(message: messageID, spans: [(text, canonicalLang)])
                } label: {
                    Image(systemName: "speaker.wave.2")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(secondaryInk)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle(scale: 0.94))
                .accessibilityLabel("Play message")
                .accessibilityIdentifier("grammar-inline-listen")
            }
            if resolvedLanguage != nil {
                Button(action: onExpandFull) {
                    Image(systemName: "arrow.up.left.and.arrow.down.right")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(secondaryInk)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle(scale: 0.94))
                .accessibilityLabel("Open full grammar breakdown")
                .accessibilityIdentifier("grammar-inline-expand")
            }
            Button(action: onCollapse) {
                Image(systemName: "xmark")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(secondaryInk)
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Close grammar breakdown")
            .accessibilityIdentifier("grammar-inline-close")
        }
        .frame(minHeight: 32)
        .overlay(alignment: .bottom) {
            Divider().overlay(dividerColor)
        }
    }

    @ViewBuilder private var packDownloadPrompt: some View {
        let sizeText = packStore.gzipSizeMiB(for: canonicalLang).map { String(format: "%.1f MiB", $0) } ?? ""
        VStack(alignment: .leading, spacing: 8) {
            switch downloadState {
            case .downloading(let progress):
                let clamped = max(0, min(1, progress))
                ProgressView(value: clamped)
                    .tint(actionInk)
                    .accessibilityIdentifier("grammar-download-progress")
                Text(
                    String(
                        format: String(localized: "Downloading %@ grammar… %lld%%"),
                        languageDisplayName,
                        Int64((clamped * 100).rounded())
                    )
                )
                .font(.caption)
                .foregroundStyle(secondaryInk)
            case .verifying:
                ProgressView()
                    .controlSize(.small)
                    .tint(secondaryInk)
                Text("Preparing offline notes…")
                    .font(.caption)
                    .foregroundStyle(secondaryInk)
            case .failed(let message):
                Text(message)
                    .font(.caption)
                    .foregroundStyle(
                        VipiPalette.color(surfaceStyle.isOutgoingBubble ? .outgoingFailed : .failed, theme: themeId)
                    )
                    .accessibilityIdentifier("grammar-download-error")
                downloadButton(label: String(localized: "Try again"), sizeText: "")
            case .idle, .installed:
                Text(
                    String(
                        format: String(localized: "Download %@ once to explore word breakdowns offline."),
                        languageDisplayName
                    )
                )
                .font(.caption)
                .foregroundStyle(secondaryInk)
                downloadButton(
                    label: String(format: String(localized: "Download %@"), languageDisplayName),
                    sizeText: sizeText
                )
            }
        }
        .padding(.vertical, 4)
    }

    private func downloadButton(label: String, sizeText: String) -> some View {
        Button {
            let lang = canonicalLang
            let allowCellular = allowCellularDownloads
            Task { _ = try? await packStore.ensurePackInstalled(lang, allowCellular: allowCellular) }
        } label: {
            Label(sizeText.isEmpty ? label : "\(label) (\(sizeText))", systemImage: "arrow.down.circle.fill")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(onActionInk)
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .background(actionInk, in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("grammar-download-button")
    }

    @ViewBuilder private func inlineTokensBody(_ message: UniversalMessage) -> some View {
        let wordEntries = Array(message.tokens.enumerated().filter { $0.element.kind == "word" })
        let shown = Array(wordEntries.prefix(Self.maxInlineWords))
        let families = GrammarAnatomyPalette.presentFamilies(in: message)

        GrammarFlowLayout(spacing: 10, lineSpacing: 12, isRTL: isRTL) {
            ForEach(shown, id: \.offset) { idx, token in
                let family = GrammarAnatomyPalette.family(for: token.primary?.pos ?? "")
                GrammarAnatomyWordPill(
                    word: token.raw,
                    gloss: token.primary?.shortGloss,
                    family: family,
                    isSelected: selectedTokenIndex == idx,
                    serifWord: !isRTL,
                    compact: true
                ) {
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                        selectedTokenIndex = selectedTokenIndex == idx ? nil : idx
                    }
                    if let speech {
                        speech.cycleTap(message: messageID, spans: [(token.raw, canonicalLang)])
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)

        if let summary = sentenceExplanation?.summary, !summary.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Rectangle()
                    .fill(dividerColor)
                    .frame(height: 0.5)
                Text(summary)
                    .font(.footnote)
                    .lineSpacing(2.5)
                    .foregroundStyle(secondaryInk)
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .environment(\.layoutDirection, .leftToRight)
            }
            .padding(.top, 2)
            .accessibilityIdentifier("grammar-inline-sentence-explanation")
        }

        if !inBubble && !families.isEmpty {
            GrammarPOSLegendBar(families: families, isRTL: isRTL)
                .padding(.top, 2)
        }

        if let idx = selectedTokenIndex, message.tokens.indices.contains(idx) {
            let token = message.tokens[idx]
            GrammarWordSpotlightStrip(token: token, isRTL: isRTL, canSpeak: speech != nil) {
                speech?.cycleTap(message: "\(messageID)-\(token.raw)", spans: [(token.raw, canonicalLang)])
            }
            .transition(reduceMotion ? .opacity : .move(edge: .top).combined(with: .opacity))
        }

        if !inBubble {
            Button(action: onExpandFull) {
                HStack(spacing: 5) {
                    Text(
                        wordEntries.count > Self.maxInlineWords
                            ? String(format: String(localized: "Full breakdown (%lld words)"), wordEntries.count)
                            : String(localized: "Full breakdown")
                    )
                    .font(.caption.weight(.semibold))
                    Image(systemName: "arrow.up.right")
                        .font(.caption2.weight(.bold))
                }
                .foregroundStyle(actionInk)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }

    private struct InBubbleGrammarAccessibilityActions: ViewModifier {
        let enabled: Bool
        let canExpand: Bool
        let onExpandFull: () -> Void
        let onCollapse: () -> Void

        func body(content: Content) -> some View {
            if enabled {
                if canExpand {
                    content
                        .accessibilityAction(named: Text("Expand full grammar"), onExpandFull)
                        .accessibilityAction(named: Text("Collapse grammar"), onCollapse)
                } else {
                    content
                        .accessibilityAction(named: Text("Collapse grammar"), onCollapse)
                }
            } else {
                content
            }
        }
    }

    private func loadAnalysisIfReady() async {
        guard resolvedLanguage != nil, let dbURL = packStore.databaseURL(for: canonicalLang) else {
            analysis = nil
            sentenceExplanation = nil
            analysisError = nil
            selectedTokenIndex = nil
            return
        }
        analysisError = nil
        do {
            let result = try await GrammarEngine.shared.explain(text: text, language: canonicalLang, databaseURL: dbURL)
            let concepts = await GrammarEngine.shared.concepts(language: canonicalLang)
            guard !Task.isCancelled else { return }
            analysis = result
            sentenceExplanation = GrammarSentenceExplainer.explain(result, concepts: concepts)
            selectedTokenIndex = nil
        } catch {
            if !Task.isCancelled { analysisError = String(localized: "Couldn’t analyze this message offline.") }
        }
    }
}
