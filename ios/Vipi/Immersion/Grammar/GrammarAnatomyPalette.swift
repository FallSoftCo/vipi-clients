import SwiftUI
import UIKit
import VipiCore

/// Editorial part-of-speech color families for Vipi's `1×` and `2×` offline Grammar Lens.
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

    static func accentColor(for family: GrammarPOSFamily) -> Color {
        Color(uiColor: accentUIColor(for: family))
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

    var body: some View {
        if !families.isEmpty {
            GrammarFlowLayout(spacing: 8, lineSpacing: 4, isRTL: isRTL) {
                ForEach(families) { family in
                    HStack(spacing: 4) {
                        Circle()
                            .fill(GrammarAnatomyPalette.accentColor(for: family))
                            .frame(width: 6, height: 6)
                        Text(family.shortLabel)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(VipiPalette.color(.secondary))
                    }
                    .accessibilityElement(children: .combine)
                }
            }
        }
    }
}

/// Colored POS badge capsule (`Verb`, `Noun`, `Adjective`, etc.) guaranteed WCAG AA on tinted surface.
struct GrammarPOSBadge: View {
    let pos: String
    let family: GrammarPOSFamily

    var body: some View {
        Text(GrammarAnatomyPalette.humanPOSLabel(for: pos, family: family))
            .font(.caption2.weight(.bold))
            .foregroundStyle(GrammarAnatomyPalette.accentColor(for: family))
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(GrammarAnatomyPalette.chipBackground(for: family), in: Capsule())
            .overlay(Capsule().strokeBorder(GrammarAnatomyPalette.borderColor(for: family), lineWidth: 1))
    }
}

/// Visual `hablar → hablaste` transformation pill shown when `lemma` differs from `surface`.
struct GrammarTransformationPill: View {
    let lemma: String
    let surface: String
    let family: GrammarPOSFamily

    var body: some View {
        HStack(spacing: 4) {
            Text(lemma)
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiPalette.color(.secondary))
            Image(systemName: "arrow.right")
                .font(.caption2.weight(.bold))
                .foregroundStyle(GrammarAnatomyPalette.accentColor(for: family))
                .flipsForRightToLeftLayoutDirection(true)
            Text(surface)
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.ink))
        }
        .padding(.horizontal, 9)
        .padding(.vertical, 4)
        .background(VipiPalette.color(.canvas), in: Capsule())
        .overlay(Capsule().strokeBorder(VipiPalette.color(.separator), lineWidth: 0.75))
        .accessibilityElement(children: .combine)
    }
}

/// Tactile grid of compact morphological feature capsules.
struct GrammarFeatureChipGrid: View {
    let features: [String: String]
    let family: GrammarPOSFamily
    var isRTL: Bool = false

    var body: some View {
        let badges = GrammarAnatomyPalette.humanFeatureBadges(from: features)
        if !badges.isEmpty {
            GrammarFlowLayout(spacing: 6, lineSpacing: 6, isRTL: isRTL) {
                ForEach(badges) { badge in
                    Text(badge.shortText)
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(GrammarAnatomyPalette.chipBackground(for: family), in: Capsule())
                        .overlay(
                            Capsule().strokeBorder(
                                GrammarAnatomyPalette.borderColor(for: family).opacity(0.8),
                                lineWidth: 0.75
                            )
                        )
                }
            }
            .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        }
    }
}

/// Ceramic interlinear anatomy pill with subtle POS-tinted surface and crisp `2pt` POS accent bar.
struct GrammarAnatomyWordPill: View {
    let word: String
    let gloss: String?
    let family: GrammarPOSFamily
    var isSelected: Bool = false
    var isHighlighted: Bool = false
    var serifWord: Bool = false
    var compact: Bool = true
    let action: () -> Void

    private var accent: Color { GrammarAnatomyPalette.accentColor(for: family) }

    private var wordFont: Font {
        let weight: Font.Weight = isSelected || isHighlighted ? .bold : .semibold
        if serifWord {
            return .system(compact ? .body : .title3, design: .serif).weight(weight)
        }
        return (compact ? Font.subheadline : Font.body).weight(weight)
    }

    var body: some View {
        Button(action: action) {
            VStack(spacing: compact ? 2 : 3) {
                Text(word)
                    .font(wordFont)
                    .foregroundStyle(VipiPalette.color(.ink))
                    .lineLimit(1)
                if let gloss, !gloss.isEmpty {
                    Text(gloss)
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(accent)
                        .lineLimit(1)
                }
            }
            .padding(.horizontal, compact ? 9 : 12)
            .padding(.top, compact ? 6 : 8)
            .padding(.bottom, compact ? 7 : 9)
            .frame(minWidth: 44, minHeight: 44)
            .background(
                GrammarAnatomyPalette.chipBackground(for: family, selected: isSelected || isHighlighted),
                in: RoundedRectangle(cornerRadius: 11, style: .continuous)
            )
            .overlay(alignment: .bottom) {
                RoundedRectangle(cornerRadius: 1, style: .continuous)
                    .fill(accent.opacity(isSelected ? 1.0 : 0.85))
                    .frame(height: isSelected ? 3 : 2)
                    .padding(.horizontal, 6)
                    .padding(.bottom, 2)
            }
            .overlay(
                RoundedRectangle(cornerRadius: 11, style: .continuous)
                    .strokeBorder(
                        isSelected
                            ? accent
                            : (isHighlighted ? accent.opacity(0.65) : GrammarAnatomyPalette.borderColor(for: family)),
                        lineWidth: isSelected ? 1.75 : 0.9
                    )
            )
        }
        .buttonStyle(VipiPressStyle(scale: 0.96))
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityLabel(gloss.flatMap { $0.isEmpty ? nil : "\(word), \($0)" } ?? word)
    }
}

/// Scannable `1×` Word Spotlight Strip shown directly beneath the interlinear pills on tap.
struct GrammarWordSpotlightStrip: View {
    let token: UniversalToken
    let isRTL: Bool
    let canSpeak: Bool
    let onSpeak: () -> Void

    var body: some View {
        let entry = token.primary
        let family = GrammarAnatomyPalette.family(for: entry?.pos ?? "")
        let accent = GrammarAnatomyPalette.accentColor(for: family)
        VStack(alignment: isRTL ? .trailing : .leading, spacing: 7) {
            HStack(spacing: 8) {
                if canSpeak {
                    Button(action: onSpeak) {
                        Image(systemName: "speaker.wave.2.fill")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(accent)
                            .frame(width: 44, height: 44)
                            .background(GrammarAnatomyPalette.chipBackground(for: family), in: Circle())
                    }
                    .buttonStyle(VipiPressStyle(scale: 0.94))
                    .accessibilityLabel(String(format: String(localized: "Play %@"), token.raw))
                }
                VStack(alignment: isRTL ? .trailing : .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(token.raw)
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(VipiPalette.color(.ink))
                        if let entry {
                            GrammarPOSBadge(pos: entry.pos, family: family)
                        }
                    }
                    if let gloss = entry?.shortGloss, !gloss.isEmpty {
                        Text(gloss)
                            .font(.caption.weight(.medium))
                            .foregroundStyle(VipiPalette.color(.secondary))
                    }
                }
                Spacer(minLength: 4)
            }
            if let entry, !entry.lemma.isEmpty, entry.lemma.caseInsensitiveCompare(token.raw) != .orderedSame {
                GrammarTransformationPill(lemma: entry.lemma, surface: token.raw, family: family)
            }
            if let entry, !entry.features.isEmpty {
                GrammarFeatureChipGrid(features: entry.features, family: family, isRTL: isRTL)
            }
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        .background(VipiPalette.color(.canvas), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(GrammarAnatomyPalette.borderColor(for: family), lineWidth: 1)
        )
        .accessibilityIdentifier("grammar-inline-spotlight")
    }
}
