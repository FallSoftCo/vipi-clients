import Foundation

/// Canonical illustrated reaction categories mapped from Unicode emoji strings.
public enum ReactionGlyphKind: Equatable, Hashable, Sendable {
    // Primary 6 quick reactions
    case heart
    case thumbsUp
    case joy
    case surprised
    case sad
    case gratitude

    // Extended 5 quick reactions
    case fire
    case heartEyes
    case clap
    case sparkles
    case hundred

    // Any other valid Unicode emoji falls back cleanly to native rendering
    case generic(String)

    public static let quickChoices: [String] = ["👍", "❤️", "😂", "😮", "😢", "🙏"]
    public static let extendedChoices: [String] = ["🔥", "😍", "👏", "✨", "💯"]

    public var isCustomIllustrated: Bool {
        switch self {
        case .generic:
            return false
        default:
            return true
        }
    }

    public var canonicalEmoji: String {
        switch self {
        case .heart: return "❤️"
        case .thumbsUp: return "👍"
        case .joy: return "😂"
        case .surprised: return "😮"
        case .sad: return "😢"
        case .gratitude: return "🙏"
        case .fire: return "🔥"
        case .heartEyes: return "😍"
        case .clap: return "👏"
        case .sparkles: return "✨"
        case .hundred: return "💯"
        case .generic(let raw): return raw
        }
    }

    /// Maps a Unicode emoji string to its canonical illustrated reaction kind.
    ///
    /// Strips ONLY `U+FE0F` variation selector-16 so `"❤"` and `"❤️"` unify while preserving
    /// Fitzpatrick skin-tone modifiers (`U+1F3FB`...`U+1F3FF`) as `.generic(emoji)` to match Android.
    public static func resolve(_ emoji: String) -> ReactionGlyphKind {
        let lookup = stripVariationSelector(emoji)
        switch lookup {
        case "❤": return .heart
        case "👍": return .thumbsUp
        case "😂": return .joy
        case "😮": return .surprised
        case "😢": return .sad
        case "🙏": return .gratitude
        case "🔥": return .fire
        case "😍": return .heartEyes
        case "👏": return .clap
        case "✨": return .sparkles
        case "💯": return .hundred
        default: return .generic(emoji)
        }
    }

    /// Strips ONLY variation selector-16 (`U+FE0F`), preserving Fitzpatrick skin-tone modifiers.
    public static func stripVariationSelector(_ emoji: String) -> String {
        var scalars = String.UnicodeScalarView()
        scalars.reserveCapacity(emoji.unicodeScalars.count)
        for scalar in emoji.unicodeScalars where scalar.value != 0xFE0F {
            scalars.append(scalar)
        }
        return String(scalars)
    }

    /// Counts active reaction emojis grouped by canonical glyph kind so `"❤"` and `"❤️"` unify.
    public static func groupedCounts(for emojis: [String]) -> [ReactionGlyphKind: Int] {
        var counts: [ReactionGlyphKind: Int] = [:]
        for emoji in emojis {
            let kind = resolve(emoji)
            counts[kind, default: 0] += 1
        }
        return counts
    }

    /// Deterministic top badge kinds sorted by canonical emoji (deduplicating `"❤"` and `"❤️"`).
    public static func badgeKinds(for emojis: [String], limit: Int = 3) -> [ReactionGlyphKind] {
        guard limit > 0 else { return [] }
        let unique = Set(emojis.map(resolve))
        return Array(unique.sorted { $0.canonicalEmoji < $1.canonicalEmoji }.prefix(limit))
    }
}
