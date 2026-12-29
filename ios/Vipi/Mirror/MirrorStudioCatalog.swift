import CoreGraphics
import Foundation
import VipiCore

/// Single horizontal icon category bar for Floor `-1` `Your Look` (modeled on Snapchat Bitmoji,
/// Reddit Avatar, and Duolingo — zero stacked text-pill rows).
enum MirrorLookCategory: String, CaseIterable, Identifiable, Sendable {
    case you
    case outfits
    case tops
    case eyewear
    case hats
    case shoes
    case props
    case mood

    var id: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .you: return String(localized: "You")
        case .outfits: return String(localized: "Outfits")
        case .tops: return String(localized: "Tops")
        case .eyewear: return String(localized: "Eyewear")
        case .hats: return String(localized: "Hats")
        case .shoes: return String(localized: "Shoes")
        case .props: return String(localized: "Props")
        case .mood: return String(localized: "Mood")
        }
    }

    var systemIconName: String {
        switch self {
        case .you: return "person.crop.circle"
        case .outfits: return "hanger"
        case .tops: return "tshirt"
        case .eyewear: return "eyeglasses"
        case .hats: return "graduationcap"
        case .shoes: return "shoe"
        case .props: return "cup.and.saucer"
        case .mood: return "face.smiling"
        }
    }
}

/// Exact optical zoom crop in `256 × 340` full-body viewBox units so every 3-column wardrobe tile
/// renders the illustrated item directly on the user's character without modifying `MirrorAvatarCanvas`.
enum MirrorPreviewCropZone: Sendable {
    case fullBody
    case hat
    case face
    case torso
    case lowerBody
    case prop
    case feet

    var zoom: CGFloat {
        switch self {
        case .fullBody: return 1.06
        case .hat: return 2.35
        case .face: return 2.55
        case .torso: return 2.15
        case .lowerBody: return 2.45
        case .prop: return 2.25
        case .feet: return 3.10
        }
    }

    var focusPoint: CGPoint {
        switch self {
        case .fullBody: return CGPoint(x: 128, y: 174)
        case .hat: return CGPoint(x: 128, y: 86)
        case .face: return CGPoint(x: 128, y: 112)
        case .torso: return CGPoint(x: 128, y: 206)
        case .lowerBody: return CGPoint(x: 128, y: 274)
        case .prop: return CGPoint(x: 148, y: 206)
        case .feet: return CGPoint(x: 128, y: 296)
        }
    }

    func computeTranslation(in size: CGSize) -> CGSize {
        let unit = min(size.width / 256.0, size.height / 340.0)
        let pt = focusPoint
        return CGSize(
            width: -zoom * (pt.x - 128.0) * unit,
            height: -zoom * (pt.y - 170.0) * unit
        )
    }
}

enum MirrorTintChannel: String, CaseIterable, Identifiable, Sendable {
    case furPrimary = "fur_primary"
    case furSecondary = "fur_secondary"
    case accentPrimary = "accent_primary"
    case accentSecondary = "accent_secondary"

    var id: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .furPrimary: return String(localized: "Primary Fur")
        case .furSecondary: return String(localized: "Secondary Fur")
        case .accentPrimary: return String(localized: "Outfit")
        case .accentSecondary: return String(localized: "Trim")
        }
    }

    var swatches: [String] {
        switch self {
        case .furPrimary:
            return ["#D96B43", "#4A3A47", "#C69C72", "#EAD7C7", "#DF9A57", "#FFF5EA", "#8D5B4C"]
        case .furSecondary:
            return ["#FFF3E4", "#FFFDF8", "#F6DB8D", "#D97E54", "#E8D5C4", "#F4BAAA"]
        case .accentPrimary:
            return ["#873852", "#D95B5B", "#64334E", "#41523B", "#3B5B6D", "#A14A3F"]
        case .accentSecondary:
            return ["#F6DB8D", "#FFF4E9", "#F4BAAA", "#E4D4E6", "#D8DCB4"]
        }
    }
}

struct MirrorWardrobeTileItem: Identifiable, Sendable {
    let slot: String
    let part: MirrorPartDefinition
    let cropZone: MirrorPreviewCropZone

    var id: String { "\(slot)-\(part.partId)" }
}

/// Pure domain taxonomy, 6-angle 360° turntable stepper, 36-species × 7-family grouping, angle-variant
/// wardrobe deduplication (`__3q` / `__prof` / `__back`), optical crop zone resolver, and
/// deterministic look randomizer for Floor `-1` `Your Look`.
enum MirrorStudioCatalog {
    static let angleVariantSuffixes: [String] = ["__3q", "__prof", "__back"]

    static let orderedFamilies: [MirrorSpeciesFamily] = [
        .woodland, .companion, .bird, .amphibian, .seaCreature, .dinosaur, .wildExotic
    ]

    static let turnaroundRing: [MirrorViewAngle] = [
        .front, .threeQuarterRight, .profileRight, .back, .profileLeft, .threeQuarterLeft
    ]

    static let poseClips: [String] = [
        "idle_alive",
        "wave_hi",
        "sip_coffee",
        "reading_book",
        "listening_music",
        "walking_stroll",
        "happy_hop",
        "celebrate",
        "stargaze",
        "idle_breathe"
    ]

    private static let familyHeroLeads: [MirrorSpeciesFamily: [String]] = [
        .woodland: ["red_fox", "cottontail_rabbit", "grizzly_bear", "hedgehog"],
        .companion: ["shiba_inu", "corgi", "tuxedo_cat"],
        .bird: ["barn_owl", "raven", "emperor_penguin"],
        .amphibian: ["tree_frog"],
        .seaCreature: ["octopus", "sea_otter", "axolotl"],
        .dinosaur: ["triceratops", "t_rex", "brachiosaurus"],
        .wildExotic: ["red_panda", "capybara", "fennec_fox"]
    ]

    static let allCustomizableWardrobeSlots: [String] = [
        "headwear", "outfit_base", "outfit_outer", "scarf", "bottoms", "shoes", "glasses", "prop_hand"
    ]

    /// Filters out internal multi-angle geometry companion parts (`__3q`, `__prof`, `__back`) so the
    /// visual wardrobe grid never displays duplicate angle-variant tiles.
    static func isInternalAngleVariantPart(_ partId: String) -> Bool {
        angleVariantSuffixes.contains { partId.hasSuffix($0) }
    }

    static func speciesInFamily(
        _ family: MirrorSpeciesFamily,
        catalog: MirrorCatalog
    ) -> [MirrorSpeciesProfile] {
        let matching = catalog.species.values.filter { $0.family == family }
        let leads = familyHeroLeads[family] ?? []
        let byId = Dictionary(uniqueKeysWithValues: matching.map { ($0.speciesId, $0) })
        let orderedLeads = leads.compactMap { byId[$0] }
        let leadIds = Set(orderedLeads.map(\.speciesId))
        let remainder = matching.filter { !leadIds.contains($0.speciesId) }
            .sorted { $0.displayName < $1.displayName }
        return orderedLeads + remainder
    }

    static func stepTurnaroundAngle(_ current: MirrorViewAngle, delta: Int) -> MirrorViewAngle {
        guard delta != 0 else { return current }
        let idx = turnaroundRing.firstIndex(of: current) ?? 0
        let count = turnaroundRing.count
        let nextIdx = ((idx + delta) % count + count) % count
        return turnaroundRing[nextIdx]
    }

    static func slots(for category: MirrorLookCategory) -> [String] {
        switch category {
        case .you, .mood: return []
        case .outfits: return ["outfit_outer", "scarf", "bottoms"]
        case .tops: return ["outfit_base"]
        case .eyewear: return ["glasses"]
        case .hats: return ["headwear"]
        case .shoes: return ["shoes"]
        case .props: return ["prop_hand"]
        }
    }

    static func cropZone(forSlot slot: String) -> MirrorPreviewCropZone {
        switch slot {
        case "headwear": return .hat
        case "glasses": return .face
        case "outfit_base", "outfit_outer", "scarf": return .torso
        case "bottoms": return .lowerBody
        case "prop_hand": return .prop
        case "shoes": return .feet
        default: return .fullBody
        }
    }

    static func isAnatomyDefaultPart(_ partId: String, slot: String, catalog: MirrorCatalog) -> Bool {
        if partId == "eyes_blink_line"
            || partId == "eyes_default"
            || partId == "brows_default"
            || partId == "mouth_default"
            || partId.hasPrefix("mouth_talk_")
            || partId.hasPrefix("expr_")
        {
            return true
        }
        return catalog.species.keys.contains { sid in
            partId == "\(slot)_\(sid)" || partId.hasPrefix("\(slot)_\(sid)_")
        }
    }

    static func wardrobeParts(
        for slot: String,
        speciesId: String,
        catalog: MirrorCatalog
    ) -> [MirrorPartDefinition] {
        catalog.parts.values
            .filter { part in
                part.slot == slot
                    && !isInternalAngleVariantPart(part.partId)
                    && !isAnatomyDefaultPart(part.partId, slot: slot, catalog: catalog)
                    && (part.speciesCompatibility.isEmpty || part.speciesCompatibility.contains(speciesId))
            }
            .sorted { $0.name < $1.name }
    }

    static func wardrobeTiles(
        for category: MirrorLookCategory,
        speciesId: String,
        catalog: MirrorCatalog
    ) -> [MirrorWardrobeTileItem] {
        slots(for: category).flatMap { slot in
            let zone = cropZone(forSlot: slot)
            return wardrobeParts(for: slot, speciesId: speciesId, catalog: catalog).map { part in
                MirrorWardrobeTileItem(slot: slot, part: part, cropZone: zone)
            }
        }
    }

    static func countCustomizableWardrobeItems(catalog: MirrorCatalog) -> Int {
        allCustomizableWardrobeSlots.reduce(0) { acc, slot in
            acc
                + catalog.parts.values.filter { part in
                    part.slot == slot
                        && !isInternalAngleVariantPart(part.partId)
                        && !isAnatomyDefaultPart(part.partId, slot: slot, catalog: catalog)
                }.count
        }
    }

    static func equippedPart(
        for slot: String,
        identity: MirrorIdentityDescriptor,
        catalog: MirrorCatalog
    ) -> String? {
        let explicit = identity.parts[slot]
        if explicit == MirrorPolicy.removedPartSentinel { return nil }
        if let explicit { return explicit }
        guard let candidate = catalog.species[identity.speciesId]?.defaultParts[slot] else {
            return nil
        }
        return isAnatomyDefaultPart(candidate, slot: slot, catalog: catalog) ? nil : candidate
    }

    static func hasRemovableSelection(
        in category: MirrorLookCategory,
        identity: MirrorIdentityDescriptor,
        catalog: MirrorCatalog
    ) -> Bool {
        switch category {
        case .you: return false
        case .mood: return activeExpression(for: identity) != nil
        default:
            return slots(for: category).contains { slot in
                equippedPart(for: slot, identity: identity, catalog: catalog) != nil
            }
        }
    }

    static func clearCategorySelection(
        _ category: MirrorLookCategory,
        from current: MirrorIdentityDescriptor
    ) -> MirrorIdentityDescriptor {
        switch category {
        case .you: return current
        case .mood: return applyExpression(nil, to: current)
        default:
            return slots(for: category).reduce(current) { acc, slot in
                updateSlot(acc, slot: slot, partId: nil)
            }
        }
    }

    static func randomizeLook(
        from current: MirrorIdentityDescriptor,
        catalog: MirrorCatalog,
        seed: Int
    ) -> MirrorIdentityDescriptor {
        var state = UInt64(bitPattern: Int64(seed)) &* 0x9E37_79B9_7F4A_7C15 &+ 0x517C_C1B7_2722_0A95
        func nextIndex(_ bound: Int) -> Int {
            guard bound > 1 else { return 0 }
            state = state &* 6_364_136_223_846_793_005 &+ 1_442_695_040_888_963_407
            return Int((state >> 33) % UInt64(bound))
        }

        let allSpecies = catalog.species.keys.sorted()
        guard !allSpecies.isEmpty else { return current }
        var pickedSpecies = allSpecies[nextIndex(allSpecies.count)]
        if pickedSpecies == current.speciesId && allSpecies.count > 1 {
            let curIdx = allSpecies.firstIndex(of: pickedSpecies) ?? 0
            pickedSpecies = allSpecies[(curIdx + 1) % allSpecies.count]
        }

        var next = switchSpecies(current, to: pickedSpecies)
        func pickOptional(_ slot: String, chance: Int) {
            let candidates = wardrobeParts(for: slot, speciesId: pickedSpecies, catalog: catalog)
            if !candidates.isEmpty && nextIndex(100) < chance {
                next = updateSlot(next, slot: slot, partId: candidates[nextIndex(candidates.count)].partId)
            } else {
                next = updateSlot(next, slot: slot, partId: nil)
            }
        }
        pickOptional("outfit_base", chance: 75)
        pickOptional("outfit_outer", chance: 70)
        pickOptional("scarf", chance: 30)
        pickOptional("bottoms", chance: 60)
        pickOptional("shoes", chance: 80)
        pickOptional("glasses", chance: 55)
        pickOptional("headwear", chance: 55)
        pickOptional("prop_hand", chance: 50)

        let accents = MirrorTintChannel.accentPrimary.swatches
        let chosenAccent = accents[nextIndex(accents.count)]
        return MirrorIdentityDescriptor(
            version: next.version,
            revision: next.revision,
            mode: next.mode,
            speciesId: next.speciesId,
            parts: next.parts,
            tints: ["accent_primary": chosenAccent],
            fallbacks: next.fallbacks,
            phaseSeed: next.phaseSeed
        )
    }

    static func activeExpression(for identity: MirrorIdentityDescriptor) -> MirrorExpression? {
        MirrorExpression.allCases.first { expr in
            expr.slotOverrides.allSatisfy { slot, partId in identity.parts[slot] == partId }
        }
    }

    static func applyExpression(
        _ expression: MirrorExpression?,
        to current: MirrorIdentityDescriptor
    ) -> MirrorIdentityDescriptor {
        var nextParts = current.parts
        if let expression {
            for (slot, partId) in expression.slotOverrides {
                nextParts[slot] = partId
            }
        } else {
            nextParts.removeValue(forKey: "eyes")
            nextParts.removeValue(forKey: "eyebrows")
            nextParts.removeValue(forKey: "mouth")
        }
        return MirrorIdentityDescriptor(
            version: current.version,
            revision: current.revision,
            mode: current.mode,
            speciesId: current.speciesId,
            parts: nextParts,
            tints: current.tints,
            fallbacks: current.fallbacks,
            phaseSeed: current.phaseSeed
        )
    }

    static func switchSpecies(
        _ current: MirrorIdentityDescriptor,
        to nextSpeciesId: String
    ) -> MirrorIdentityDescriptor {
        guard current.speciesId != nextSpeciesId else { return current }
        let preserved: Set<String> = [
            "headwear", "outfit_base", "outfit_outer", "scarf",
            "bottoms", "shoes", "glasses", "prop_hand", "aura_back"
        ]
        let keptParts = current.parts.filter { slot, partId in
            preserved.contains(slot) && !partId.hasPrefix("\(slot)_\(current.speciesId)")
        }
        return MirrorIdentityDescriptor(
            version: current.version,
            revision: current.revision,
            mode: current.mode,
            speciesId: nextSpeciesId,
            parts: keptParts,
            tints: current.tints,
            fallbacks: current.fallbacks,
            phaseSeed: current.phaseSeed
        )
    }

    static func updateSlot(
        _ current: MirrorIdentityDescriptor,
        slot: String,
        partId: String?
    ) -> MirrorIdentityDescriptor {
        var nextParts = current.parts
        nextParts[slot] = partId ?? MirrorPolicy.removedPartSentinel
        return MirrorIdentityDescriptor(
            version: current.version,
            revision: current.revision,
            mode: current.mode,
            speciesId: current.speciesId,
            parts: nextParts,
            tints: current.tints,
            fallbacks: current.fallbacks,
            phaseSeed: current.phaseSeed
        )
    }

    static func localizedFamilyTitle(_ family: MirrorSpeciesFamily) -> String {
        switch family {
        case .woodland: return String(localized: "Woodland")
        case .companion: return String(localized: "Felines & Canines")
        case .bird: return String(localized: "Birds")
        case .amphibian: return String(localized: "Small & Cozy")
        case .seaCreature: return String(localized: "Sea Creatures")
        case .dinosaur: return String(localized: "Dinosaurs")
        case .wildExotic: return String(localized: "Land & Sky")
        }
    }

    static func localizedExpressionTitle(_ expr: MirrorExpression) -> String {
        switch expr {
        case .calmWarm: return String(localized: "Calm Warm")
        case .joyfulSmile: return String(localized: "Joyful")
        case .laughingCrinkle: return String(localized: "Laughing")
        case .curiousTilt: return String(localized: "Curious")
        case .sleepyCozy: return String(localized: "Sleepy")
        case .focusedReading: return String(localized: "Focused")
        case .surprisedOh: return String(localized: "Surprised")
        case .shyBlush: return String(localized: "Shy")
        case .determined: return String(localized: "Determined")
        case .playfulWink: return String(localized: "Wink")
        }
    }

    static func localizedClipName(_ clipId: String) -> String {
        switch clipId {
        case "idle_alive": return String(localized: "Idle")
        case "wave_hi", "wave_hello": return String(localized: "Wave")
        case "sip_coffee", "morning_coffee": return String(localized: "Matcha")
        case "reading_book": return String(localized: "Reading")
        case "listening_music", "listening_vinyl": return String(localized: "Music")
        case "walking_stroll": return String(localized: "Stroll")
        case "happy_hop", "tickle_bounce": return String(localized: "Hop")
        case "celebrate": return String(localized: "Celebrate")
        case "stargaze", "alone_time_sleepy": return String(localized: "Stargaze")
        case "idle_breathe": return String(localized: "Breathe")
        case "walkie_talk": return String(localized: "Walkie")
        default: return clipId
        }
    }

    static func localizedSpeciesName(_ speciesId: String, catalog: MirrorCatalog) -> String {
        switch speciesId {
        case "red_fox": return String(localized: "Red Fox")
        case "moon_bear": return String(localized: "Moon Bear")
        case "calico_cat": return String(localized: "Calico Cat")
        case "barn_owl": return String(localized: "Barn Owl")
        case "lop_rabbit": return String(localized: "Lop Rabbit")
        case "shiba_inu": return String(localized: "Shiba Inu")
        default: return catalog.species[speciesId]?.displayName ?? speciesId
        }
    }
}
