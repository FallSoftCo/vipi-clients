import SwiftUI
import UIKit
import VipiCore

/// Editorial part-of-speech color families for Vipi's offline grammar breakdowns.
/// Every accent hex is verified WCAG AA (`>= 4.5:1` text / `>= 3:1` graphical contrast) against
/// both Light (`#FFFDF8` surface / `#FFF8EF` canvas) and Dark (`#30252C` surface / `#221B22` canvas).
enum GrammarPOSFamily: String, CaseIterable, Sendable, Identifiable {
    case verb
    case noun
    case modifier
    case function
    case phrase
    case other

    var id: String { rawValue }

    /// Families displayed in dynamic sentence legends (`.other` is neutral punctuation/fallback).
    static let legendOrder: [GrammarPOSFamily] = [.verb, .noun, .modifier, .function, .phrase]

    var shortLabel: String {
        switch self {
        case .verb: String(localized: "Verb")
        case .noun: String(localized: "Noun")
        case .modifier: String(localized: "Modifier")
        case .function: String(localized: "Function")
        case .phrase: String(localized: "Phrase")
        case .other: String(localized: "Word")
        }
    }

    var roleSummary: String {
        switch self {
        case .verb: String(localized: "Verb / Aux")
        case .noun: String(localized: "Noun / Pronoun")
        case .modifier: String(localized: "Adj / Adv")
        case .function: String(localized: "Particle / Prep")
        case .phrase: String(localized: "Phrase / Clause")
        case .other: String(localized: "Token")
        }
    }
}

/// Surface context used by inline grammar views so typography and POS accents stay
/// WCAG AA legible on neutral canvas surfaces as well as incoming and outgoing chat bubbles.
enum GrammarSurfaceStyle: Equatable, Sendable {
    case canvas
    case bubble(outgoing: Bool)

    var isOutgoingBubble: Bool {
        self == .bubble(outgoing: true)
    }
}

private struct GrammarSurfaceStyleKey: EnvironmentKey {
    static let defaultValue: GrammarSurfaceStyle = .canvas
}

extension EnvironmentValues {
    var grammarSurfaceStyle: GrammarSurfaceStyle {
        get { self[GrammarSurfaceStyleKey.self] }
        set { self[GrammarSurfaceStyleKey.self] = newValue }
    }
}

/// Centralized POS color resolver, human labeler, and WCAG-verified opaque sRGB palette.
enum GrammarAnatomyPalette {
    private static let lightAccents: [GrammarPOSFamily: UInt32] = [
        .verb: 0xA63C1C,
        .noun: 0x30527E,
        .modifier: 0x2B6749,
        .function: 0x835709,
        .phrase: 0x723F70,
        .other: 0x6D5263
    ]

    private static let darkAccents: [GrammarPOSFamily: UInt32] = [
        .verb: 0xF6A282,
        .noun: 0x9AC1F4,
        .modifier: 0x7ED0A4,
        .function: 0xEBC066,
        .phrase: 0xD9A4D6,
        .other: 0xD2BDBF
    ]

    /// Slightly deeper accents verified >= 4.5:1 (including 0.12 selected tint) on all 6 Light incoming bubbles.
    private static let incomingBubbleLightAccents: [GrammarPOSFamily: UInt32] = [
        .verb: 0x8A2E14,
        .noun: 0x264368,
        .modifier: 0x205239,
        .function: 0x6B4606,
        .phrase: 0x5E315C,
        .other: 0x563E4D
    ]

    /// Deep saturated accents verified >= 4.5:1 (including 0.12 selected tint) on all 6 Light outgoing bubbles.
    private static let outgoingBubbleLightAccents: [GrammarPOSFamily: UInt32] = [
        .verb: 0x6E1F0C,
        .noun: 0x1D3557,
        .modifier: 0x18432D,
        .function: 0x573704,
        .phrase: 0x4E234C,
        .other: 0x412335
    ]

    /// Luminous pastel accents verified >= 4.5:1 (including 0.12 selected tint) on all 6 Dark outgoing bubbles.
    private static let outgoingBubbleDarkAccents: [GrammarPOSFamily: UInt32] = [
        .verb: 0xFFE3D6,
        .noun: 0xDCEEFF,
        .modifier: 0xCDF7DE,
        .function: 0xFFECB8,
        .phrase: 0xFCE0FA,
        .other: 0xFFF0E8
    ]

    static let lightChipAlpha: CGFloat = 0.07
    static let lightSelectedChipAlpha: CGFloat = 0.11
    static let darkChipAlpha: CGFloat = 0.13
    static let darkSelectedChipAlpha: CGFloat = 0.17

    private static let lightSurfaceBase: UInt32 = 0xFFFDF8
    private static let darkSurfaceBase: UInt32 = 0x30252C

    /// Maps raw POS tags from any of the 65 offline grammar analyzers into an editorial color family.
    static func family(for pos: String) -> GrammarPOSFamily {
        let normalized = pos.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !normalized.isEmpty else { return .other }
        if matchesPhrase(normalized) { return .phrase }
        if matchesVerb(normalized) { return .verb }
        if matchesNoun(normalized) { return .noun }
        if matchesModifier(normalized) { return .modifier }
        if matchesFunction(normalized) { return .function }
        return .other
    }

    private static let roleKeywordRules: [(family: GrammarPOSFamily, keywords: [String])] = [
        (.verb, ["verb", "aux", "tense", "aspect", "mood"]),
        (.noun, ["root", "stem", "noun", "base", "pron"]),
        (.modifier, ["adj", "adv", "mod"]),
        (.phrase, ["phrase", "idiom", "clause"]),
        (.function, ["prefix", "suffix", "affix", "infix", "ending", "case", "part", "prep", "marker", "det", "clitic"])
    ]

    /// Maps morpheme block roles (`stem`, `root`, `prefix`, `suffix`, etc.) to a color family.
    static func family(forRole role: String, fallback: GrammarPOSFamily = .function) -> GrammarPOSFamily {
        let normalized = role.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !normalized.isEmpty else { return fallback }
        return roleKeywordRules.first { rule in
            rule.keywords.contains { normalized.contains($0) }
        }?.family ?? fallback
    }

    /// Returns unique grammatical families present in `message`, ordered consistently for legends.
    static func presentFamilies(in message: UniversalMessage) -> [GrammarPOSFamily] {
        var found = Set<GrammarPOSFamily>()
        for token in message.tokens where token.kind == "word" {
            if let pos = token.primary?.pos {
                let fam = family(for: pos)
                if fam != .other { found.insert(fam) }
            }
        }
        if !message.phrases.isEmpty || !message.constructions.isEmpty {
            found.insert(.phrase)
        }
        return GrammarPOSFamily.legendOrder.filter { found.contains($0) }
    }

    static func humanPOSLabel(for pos: String, family: GrammarPOSFamily) -> String {
        let raw = pos.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        switch raw {
        case "v", "verb", "vb": return String(localized: "Verb")
        case "aux", "auxiliary", "cop", "copula": return String(localized: "Auxiliary")
        case "n", "noun", "nn": return String(localized: "Noun")
        case "pron", "pronoun", "prp": return String(localized: "Pronoun")
        case "propn", "proper", "proper noun", "nnp": return String(localized: "Proper Noun")
        case "adj", "adjective", "jj": return String(localized: "Adjective")
        case "adv", "adverb", "rb": return String(localized: "Adverb")
        case "part", "particle", "prt", "ptcl": return String(localized: "Particle")
        case "prep", "preposition", "postp", "adp": return String(localized: "Preposition")
        case "conj", "conjunction", "cconj", "sconj": return String(localized: "Conjunction")
        case "det", "determiner", "art", "article": return String(localized: "Determiner")
        case "classifier", "clf", "counter", "measure": return String(localized: "Classifier")
        case "phrase", "idiom", "expr", "expression", "mwe": return String(localized: "Phrase")
        case "clause", "construction": return String(localized: "Clause")
        default:
            return raw.isEmpty ? family.shortLabel : family.shortLabel
        }
    }

    struct FeatureBadge: Identifiable, Equatable, Sendable {
        let id: String
        let key: String
        let value: String
        let shortText: String
    }

    private static let featureKeyOrder: [String] = [
        "tense", "aspect", "mood", "voice", "person", "number", "gender",
        "case", "definiteness", "polarity", "degree", "form", "register"
    ]

    private static let featureValueLabels: [String: String] = [
        "past": "Past", "pret": "Preterite", "preterite": "Preterite",
        "impf": "Imperfect", "imperfect": "Imperfect", "pres": "Present", "present": "Present",
        "fut": "Future", "future": "Future", "cond": "Conditional", "perf": "Perfect",
        "prog": "Progressive", "sg": "Sg", "sing": "Sg", "singular": "Sg",
        "pl": "Pl", "plural": "Pl", "du": "Dual", "dual": "Dual",
        "1": "1st", "2": "2nd", "3": "3rd", "1st": "1st", "2nd": "2nd", "3rd": "3rd",
        "m": "Masc", "masc": "Masc", "masculine": "Masc",
        "f": "Fem", "fem": "Fem", "feminine": "Fem",
        "n": "Neut", "neut": "Neut", "neuter": "Neut",
        "ind": "Indicative", "subj": "Subjunctive", "imp": "Imperative",
        "inf": "Infinitive", "part": "Participle", "ger": "Gerund",
        "act": "Active", "pass": "Passive", "mid": "Middle",
        "neg": "Negative", "pos": "Affirmative",
        "nom": "Nom", "acc": "Acc", "dat": "Dat", "gen": "Gen",
        "loc": "Loc", "ins": "Inst", "voc": "Voc", "abl": "Abl",
        "def": "Definite", "indef": "Indefinite",
        "comp": "Comparative", "sup": "Superlative"
    ]

    /// Converts morphological feature dictionary entries into concise scannable badge chips.
    static func humanFeatureBadges(from features: [String: String]) -> [FeatureBadge] {
        let sortedKeys = features.keys.sorted { lhs, rhs in
            let lIdx = featureKeyOrder.firstIndex(of: lhs.lowercased()) ?? Int.max
            let rIdx = featureKeyOrder.firstIndex(of: rhs.lowercased()) ?? Int.max
            if lIdx != rIdx { return lIdx < rIdx }
            return lhs < rhs
        }
        return sortedKeys.compactMap { rawKey in
            let rawValue = (features[rawKey] ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            guard !rawValue.isEmpty else { return nil }
            let cleanKey = rawKey.trimmingCharacters(in: .whitespacesAndNewlines)
                .replacingOccurrences(of: "_", with: " ")
                .capitalized
            let mappedVal =
                featureValueLabels[rawValue.lowercased()]
                ?? rawValue.replacingOccurrences(of: "_", with: " ").capitalized
            let shortText: String
            switch cleanKey.lowercased() {
            case "tense", "aspect", "mood", "voice", "polarity", "gender", "number":
                shortText = mappedVal
            default:
                shortText = "\(cleanKey): \(mappedVal)"
            }
            return FeatureBadge(id: "\(rawKey)=\(rawValue)", key: cleanKey, value: mappedVal, shortText: shortText)
        }
    }

    static func accentHex(for family: GrammarPOSFamily, dark: Bool) -> UInt32 {
        (dark ? darkAccents : lightAccents)[family] ?? (dark ? 0xD2BDBF : 0x6D5263)
    }

    static func accentHex(
        for family: GrammarPOSFamily,
        on surface: GrammarSurfaceStyle,
        dark: Bool
    ) -> UInt32 {
        switch surface {
        case .canvas:
            return accentHex(for: family, dark: dark)
        case .bubble(outgoing: false):
            return (dark ? darkAccents : incomingBubbleLightAccents)[family]
                ?? accentHex(for: family, dark: dark)
        case .bubble(outgoing: true):
            return (dark ? outgoingBubbleDarkAccents : outgoingBubbleLightAccents)[family]
                ?? accentHex(for: family, dark: dark)
        }
    }

    static func accentColor(for family: GrammarPOSFamily) -> Color {
        Color(uiColor: accentUIColor(for: family))
    }

    static func accentColor(for family: GrammarPOSFamily, on surface: GrammarSurfaceStyle) -> Color {
        if surface == .canvas { return accentColor(for: family) }
        return Color(
            uiColor: UIColor { traits in
                let dark = traits.userInterfaceStyle == .dark
                return uiColor(hex: accentHex(for: family, on: surface, dark: dark))
            }
        )
    }

    static func primaryInk(on surface: GrammarSurfaceStyle, theme: VipiThemeId) -> Color {
        VipiPalette.color(surface.isOutgoingBubble ? .outgoingInk : .ink, theme: theme)
    }

    static func secondaryInk(on surface: GrammarSurfaceStyle, theme: VipiThemeId) -> Color {
        VipiPalette.color(surface.isOutgoingBubble ? .outgoingSecondary : .secondary, theme: theme)
    }

    static func actionInk(on surface: GrammarSurfaceStyle, theme: VipiThemeId) -> Color {
        VipiPalette.color(surface.isOutgoingBubble ? .outgoingFocus : .action, theme: theme)
    }

    static func dividerColor(on surface: GrammarSurfaceStyle, theme: VipiThemeId) -> Color {
        surface.isOutgoingBubble
            ? VipiPalette.color(.outgoingSecondary, theme: theme).opacity(0.28)
            : VipiPalette.color(.separator, theme: theme).opacity(0.65)
    }

    static func accentUIColor(for family: GrammarPOSFamily) -> UIColor {
        UIColor { traits in
            let dark = traits.userInterfaceStyle == .dark
            return uiColor(hex: accentHex(for: family, dark: dark))
        }
    }

    /// Opaque blended ceramic pill surface preserving `>= 4.5:1` WCAG AA contrast for POS accent
    /// text on both unselected and selected chips in Light and Dark modes.
    static func chipBackground(for family: GrammarPOSFamily, selected: Bool = false) -> Color {
        Color(
            uiColor: UIColor { traits in
                let dark = traits.userInterfaceStyle == .dark
                let base = dark ? darkSurfaceBase : lightSurfaceBase
                let accent = accentHex(for: family, dark: dark)
                let alpha: CGFloat =
                    selected
                    ? (dark ? darkSelectedChipAlpha : lightSelectedChipAlpha)
                    : (dark ? darkChipAlpha : lightChipAlpha)
                return uiColor(hex: blendHex(foreground: accent, background: base, alpha: alpha))
            }
        )
    }

    static func borderColor(for family: GrammarPOSFamily, selected: Bool = false) -> Color {
        accentColor(for: family).opacity(selected ? 0.85 : 0.28)
    }

    static func blendHex(foreground: UInt32, background: UInt32, alpha: CGFloat) -> UInt32 {
        let a = max(0, min(1, alpha))
        let fr = CGFloat((foreground >> 16) & 0xFF)
        let fg = CGFloat((foreground >> 8) & 0xFF)
        let fb = CGFloat(foreground & 0xFF)
        let br = CGFloat((background >> 16) & 0xFF)
        let bg = CGFloat((background >> 8) & 0xFF)
        let bb = CGFloat(background & 0xFF)
        let r = UInt32((fr * a + br * (1 - a)).rounded())
        let g = UInt32((fg * a + bg * (1 - a)).rounded())
        let b = UInt32((fb * a + bb * (1 - a)).rounded())
        return (r << 16) | (g << 8) | b
    }

    private static func uiColor(hex: UInt32) -> UIColor {
        UIColor(
            red: CGFloat((hex >> 16) & 0xFF) / 255.0,
            green: CGFloat((hex >> 8) & 0xFF) / 255.0,
            blue: CGFloat(hex & 0xFF) / 255.0,
            alpha: 1.0
        )
    }

    private static func matchesVerb(_ s: String) -> Bool {
        s == "v" || s == "vb" || s == "verb" || s == "aux" || s == "cop"
            || s.hasPrefix("verb") || s.hasPrefix("aux") || s.contains("copula")
            || s.contains("participle") || s.contains("gerund") || s.contains("infinitive")
    }

    private static func matchesNoun(_ s: String) -> Bool {
        s == "n" || s == "nn" || s == "nnp" || s == "prp" || s == "pron" || s == "propn"
            || s.hasPrefix("noun") || s.hasPrefix("pron") || s.hasPrefix("proper")
            || s.contains("substantive")
    }

    private static func matchesModifier(_ s: String) -> Bool {
        s == "jj" || s == "rb" || s == "adj" || s == "adv"
            || s.hasPrefix("adj") || s.hasPrefix("adv") || s.contains("modifier")
    }

    private static func matchesFunction(_ s: String) -> Bool {
        let exact: Set<String> = [
            "part", "prt", "ptcl", "prep", "postp", "adp", "conj", "cconj", "sconj",
            "det", "art", "clf", "in", "cc", "dt", "to", "rp", "intj"
        ]
        if exact.contains(s) { return true }
        return s.hasPrefix("part") || s.hasPrefix("prep") || s.hasPrefix("conj")
            || s.hasPrefix("det") || s.hasPrefix("art") || s.hasPrefix("classif")
            || s.hasPrefix("counter") || s.hasPrefix("measure") || s.hasPrefix("adpos")
            || s.hasPrefix("postpos") || s.contains("clitic")
    }

    private static func matchesPhrase(_ s: String) -> Bool {
        s == "mwe" || s == "expr" || s.contains("phrase") || s.contains("idiom")
            || s.contains("construct") || s.contains("clause") || s.contains("expression")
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
        guard !sizes.isEmpty else { return (.zero, []) }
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
        return Self.computePlacements(
            sizes: sizes,
            in: CGRect(x: 0, y: 0, width: width, height: 0),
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
            subview.place(at: origins[idx], anchor: physicalTopLeft, proposal: ProposedViewSize(sizes[idx]))
        }
    }
}

/// Compact dynamic legend showing only grammatical roles actually present in the sentence.
struct GrammarPOSLegendBar: View {
    let families: [GrammarPOSFamily]
    var isRTL: Bool = false
    @Environment(\.grammarSurfaceStyle) private var surfaceStyle
    @Environment(\.vipiThemeId) private var themeId

    var body: some View {
        if !families.isEmpty {
            GrammarFlowLayout(spacing: 8, lineSpacing: 4, isRTL: isRTL) {
                ForEach(families) { family in
                    HStack(spacing: 4) {
                        Circle()
                            .fill(GrammarAnatomyPalette.accentColor(for: family, on: surfaceStyle))
                            .frame(width: 6, height: 6)
                        Text(family.shortLabel)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(GrammarAnatomyPalette.secondaryInk(on: surfaceStyle, theme: themeId))
                    }
                    .accessibilityElement(children: .combine)
                }
            }
        }
    }
}

/// Flat editorial POS label (`Verb`, `Noun`, `Adjective`, etc.) rendered in WCAG-AA ink with no box.
struct GrammarPOSBadge: View {
    let pos: String
    let family: GrammarPOSFamily
    @Environment(\.grammarSurfaceStyle) private var surfaceStyle

    var body: some View {
        let accent = GrammarAnatomyPalette.accentColor(for: family, on: surfaceStyle)
        HStack(spacing: 4) {
            Circle()
                .fill(accent)
                .frame(width: 5, height: 5)
            Text(GrammarAnatomyPalette.humanPOSLabel(for: pos, family: family))
                .font(.caption.weight(.semibold))
                .foregroundStyle(accent)
        }
        .accessibilityElement(children: .combine)
    }
}

/// Flat inline `hablar → hablaste` transformation line shown when `lemma` differs from `surface`.
struct GrammarTransformationPill: View {
    let lemma: String
    let surface: String
    let family: GrammarPOSFamily
    @Environment(\.grammarSurfaceStyle) private var surfaceStyle
    @Environment(\.vipiThemeId) private var themeId

    var body: some View {
        HStack(spacing: 4) {
            Text(lemma)
                .font(.caption.weight(.medium))
                .foregroundStyle(GrammarAnatomyPalette.secondaryInk(on: surfaceStyle, theme: themeId))
            Image(systemName: "arrow.right")
                .font(.caption2.weight(.bold))
                .foregroundStyle(GrammarAnatomyPalette.accentColor(for: family, on: surfaceStyle))
                .flipsForRightToLeftLayoutDirection(true)
            Text(surface)
                .font(.caption.weight(.semibold))
                .foregroundStyle(GrammarAnatomyPalette.primaryInk(on: surfaceStyle, theme: themeId))
        }
        .accessibilityElement(children: .combine)
    }
}

/// Lightweight inline dot-separated morphological trait line with zero enclosing capsule boxes.
struct GrammarFeatureChipGrid: View {
    let features: [String: String]
    let family: GrammarPOSFamily
    var isRTL: Bool = false
    @Environment(\.grammarSurfaceStyle) private var surfaceStyle
    @Environment(\.vipiThemeId) private var themeId

    var body: some View {
        let badges = GrammarAnatomyPalette.humanFeatureBadges(from: features)
        if !badges.isEmpty {
            Text(badges.map(\.shortText).joined(separator: " · "))
                .font(.caption)
                .foregroundStyle(GrammarAnatomyPalette.secondaryInk(on: surfaceStyle, theme: themeId))
                .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

/// Box-free editorial interlinear word with WCAG-AA part-of-speech ink, a subtle bottom underline,
/// and a lightweight gloss resting directly beneath on an open surface.
struct GrammarAnatomyWordPill: View {
    let word: String
    let gloss: String?
    let family: GrammarPOSFamily
    var isSelected: Bool = false
    var isHighlighted: Bool = false
    var serifWord: Bool = false
    var compact: Bool = true
    let action: () -> Void
    @Environment(\.grammarSurfaceStyle) private var surfaceStyle
    @Environment(\.vipiThemeId) private var themeId

    private var accent: Color { GrammarAnatomyPalette.accentColor(for: family, on: surfaceStyle) }

    private var wordFont: Font {
        let weight: Font.Weight = isSelected || isHighlighted ? .bold : .semibold
        if serifWord {
            return .system(compact ? .body : .title2, design: .serif).weight(weight)
        }
        return (compact ? Font.body : Font.title3).weight(weight)
    }

    var body: some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: compact ? 2 : 3) {
                Text(word)
                    .font(wordFont)
                    .foregroundStyle(accent)
                    .lineLimit(1)
                Rectangle()
                    .fill(accent.opacity(isSelected ? 1.0 : (isHighlighted ? 0.85 : 0.38)))
                    .frame(height: isSelected ? 2.5 : (isHighlighted ? 1.75 : 1.0))
                if let gloss, !gloss.isEmpty {
                    Text(gloss)
                        .font(.caption2.weight(isSelected ? .semibold : .regular))
                        .foregroundStyle(
                            isSelected
                                ? accent : GrammarAnatomyPalette.secondaryInk(on: surfaceStyle, theme: themeId)
                        )
                        .lineLimit(1)
                }
            }
            .fixedSize(horizontal: true, vertical: false)
            .padding(.horizontal, compact ? 3 : 5)
            .padding(.vertical, compact ? 4 : 6)
            .frame(minWidth: 28, minHeight: 44, alignment: .bottomLeading)
            .background(
                (isSelected || isHighlighted)
                    ? accent.opacity(isSelected ? 0.12 : 0.07)
                    : Color.clear,
                in: RoundedRectangle(cornerRadius: 4, style: .continuous)
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle(scale: 0.97))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityLabel(gloss.flatMap { $0.isEmpty ? nil : "\(word), \($0)" } ?? word)
    }
}

/// Flat inline word breakdown resting directly beneath the interlinear sentence below a hairline.
struct GrammarWordSpotlightStrip: View {
    let token: UniversalToken
    let isRTL: Bool
    let canSpeak: Bool
    let onSpeak: () -> Void
    @Environment(\.grammarSurfaceStyle) private var surfaceStyle
    @Environment(\.vipiThemeId) private var themeId

    var body: some View {
        let entry = token.primary
        let family = GrammarAnatomyPalette.family(for: entry?.pos ?? "")
        let accent = GrammarAnatomyPalette.accentColor(for: family, on: surfaceStyle)
        VStack(alignment: isRTL ? .trailing : .leading, spacing: 6) {
            Rectangle()
                .fill(accent.opacity(0.42))
                .frame(height: 1)
            HStack(alignment: .center, spacing: 8) {
                VStack(alignment: isRTL ? .trailing : .leading, spacing: 2) {
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text(token.raw)
                            .font(.system(.headline, design: isRTL ? .default : .serif).weight(.bold))
                            .foregroundStyle(accent)
                        if let entry {
                            GrammarPOSBadge(pos: entry.pos, family: family)
                        }
                    }
                    if let gloss = entry?.shortGloss, !gloss.isEmpty {
                        Text(gloss)
                            .font(.subheadline)
                            .foregroundStyle(GrammarAnatomyPalette.primaryInk(on: surfaceStyle, theme: themeId))
                    }
                }
                Spacer(minLength: 4)
                if canSpeak {
                    Button(action: onSpeak) {
                        Image(systemName: "speaker.wave.2")
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(accent)
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(VipiPressStyle(scale: 0.94))
                    .accessibilityLabel(String(format: String(localized: "Play %@"), token.raw))
                }
            }
            if let entry, !entry.lemma.isEmpty, entry.lemma.caseInsensitiveCompare(token.raw) != .orderedSame {
                GrammarTransformationPill(lemma: entry.lemma, surface: token.raw, family: family)
            }
            if let entry, !entry.features.isEmpty {
                GrammarFeatureChipGrid(features: entry.features, family: family, isRTL: isRTL)
            }
        }
        .padding(.top, 2)
        .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        .accessibilityIdentifier("grammar-inline-spotlight")
    }
}
