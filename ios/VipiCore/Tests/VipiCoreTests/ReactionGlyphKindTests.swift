import Foundation
import Testing
@testable import VipiCore

@Suite("ReactionGlyphKind")
struct ReactionGlyphKindTests {
    @Test("Maps all 6 primary reactions to canonical kinds")
    func mapsPrimarySix() {
        #expect(ReactionGlyphKind.resolve("❤️") == .heart)
        #expect(ReactionGlyphKind.resolve("👍") == .thumbsUp)
        #expect(ReactionGlyphKind.resolve("😂") == .joy)
        #expect(ReactionGlyphKind.resolve("😮") == .surprised)
        #expect(ReactionGlyphKind.resolve("😢") == .sad)
        #expect(ReactionGlyphKind.resolve("🙏") == .gratitude)
        #expect(ReactionGlyphKind.quickChoices.count == 6)
        #expect(Set(ReactionGlyphKind.quickChoices.map(ReactionGlyphKind.resolve)).count == 6)
    }

    @Test("Maps all 5 extended reactions to canonical kinds")
    func mapsExtendedFive() {
        #expect(ReactionGlyphKind.resolve("🔥") == .fire)
        #expect(ReactionGlyphKind.resolve("😍") == .heartEyes)
        #expect(ReactionGlyphKind.resolve("👏") == .clap)
        #expect(ReactionGlyphKind.resolve("✨") == .sparkles)
        #expect(ReactionGlyphKind.resolve("💯") == .hundred)
        #expect(ReactionGlyphKind.extendedChoices.count == 5)
        #expect(Set(ReactionGlyphKind.extendedChoices.map(ReactionGlyphKind.resolve)).count == 5)
    }

    @Test("Normalizes heart with and without U+FE0F identically")
    func normalizesVariationSelector() {
        let withVS16 = "\u{2764}\u{FE0F}"
        let withoutVS16 = "\u{2764}"
        #expect(ReactionGlyphKind.resolve(withVS16) == .heart)
        #expect(ReactionGlyphKind.resolve(withoutVS16) == .heart)
        #expect(ReactionGlyphKind.resolve(withVS16) == ReactionGlyphKind.resolve(withoutVS16))
        #expect(ReactionGlyphKind.resolve("\u{2728}\u{FE0F}") == .sparkles)
    }

    @Test("Preserves skin-tone variants unchanged as generic fallback for Android parity")
    func preservesSkinToneVariants() {
        let modifiers = ["\u{1F3FB}", "\u{1F3FC}", "\u{1F3FD}", "\u{1F3FE}", "\u{1F3FF}"]
        for mod in modifiers {
            let thumbs = "👍" + mod
            let gratitude = "🙏" + mod
            let clap = "👏" + mod
            #expect(ReactionGlyphKind.resolve(thumbs) == .generic(thumbs))
            #expect(!ReactionGlyphKind.resolve(thumbs).isCustomIllustrated)
            #expect(ReactionGlyphKind.resolve(thumbs).canonicalEmoji == thumbs)
            #expect(ReactionGlyphKind.resolve(gratitude) == .generic(gratitude))
            #expect(ReactionGlyphKind.resolve(clap) == .generic(clap))
        }
    }

    @Test("Preserves unknown emojis unchanged inside generic fallback")
    func preservesGenericFallback() {
        let unknown = ["🎉", "🚀", "👋🏽", "🫠", "☕️", ""]
        for emoji in unknown {
            let kind = ReactionGlyphKind.resolve(emoji)
            #expect(kind == .generic(emoji))
            #expect(!kind.isCustomIllustrated)
            #expect(kind.canonicalEmoji == emoji)
        }
    }

    @Test("Marks all 11 canonical kinds as custom illustrated and round-trips canonicalEmoji")
    func canonicalRoundTrip() {
        let allChoices = ReactionGlyphKind.quickChoices + ReactionGlyphKind.extendedChoices
        #expect(allChoices.count == 11)
        for emoji in allChoices {
            let kind = ReactionGlyphKind.resolve(emoji)
            #expect(kind.isCustomIllustrated)
            #expect(ReactionGlyphKind.resolve(kind.canonicalEmoji) == kind)
        }
    }

    @Test("Groups counts and deduplicates badge kinds canonically while keeping skin tones distinct")
    func groupsAndDeduplicatesBadges() {
        let sample = ["\u{2764}", "❤️", "👍🏻", "👍", "🔥", "🎉"]
        let counts = ReactionGlyphKind.groupedCounts(for: sample)
        #expect(counts[.heart] == 2)
        #expect(counts[.thumbsUp] == 1)
        #expect(counts[.generic("👍🏻")] == 1)
        #expect(counts[.fire] == 1)
        #expect(counts[.generic("🎉")] == 1)

        let badge = ReactionGlyphKind.badgeKinds(for: sample, limit: 3)
        #expect(badge.count == 3)
        #expect(Set(badge).count == 3)
        #expect(ReactionGlyphKind.badgeKinds(for: ["\u{2764}", "❤️"], limit: 3) == [.heart])
        #expect(ReactionGlyphKind.badgeKinds(for: sample, limit: 0).isEmpty)
    }
}
