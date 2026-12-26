import Foundation
import VipiCore

enum MirrorWardrobeTab: String, CaseIterable, Identifiable {
    case headwear
    case tops
    case outerwear
    case bottoms
    case footwear
    case eyewear
    case props
    case expression

    var id: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .headwear: return String(localized: "Headwear")
        case .tops: return String(localized: "Tops")
        case .outerwear: return String(localized: "Outerwear")
        case .bottoms: return String(localized: "Bottoms")
        case .footwear: return String(localized: "Footwear")
        case .eyewear: return String(localized: "Eyewear")
        case .props: return String(localized: "Props")
        case .expression: return String(localized: "Expression")
        }
    }
}

enum MirrorTintChannel: String, CaseIterable, Identifiable {
    case furPrimary = "fur_primary"
    case furSecondary = "fur_secondary"
    case accentPrimary = "accent_primary"
    case accentSecondary = "accent_secondary"
    case bg

    var id: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .furPrimary: return String(localized: "Primary Fur")
        case .furSecondary: return String(localized: "Secondary Fur")
        case .accentPrimary: return String(localized: "Outfit")
        case .accentSecondary: return String(localized: "Trim")
        case .bg: return String(localized: "Backdrop")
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
        case .bg:
            return ["slot:0", "slot:1", "slot:2", "slot:3"]
        }
    }
}

struct MirrorSlotGroupSpec: Sendable {
    let slot: String
    let heading: String?
    let allowNone: Bool
}

/// Pure domain taxonomy, 5-angle turntable stepper, 36-species × 7-family grouping, and 38-item
/// zero-stroke wardrobe slot resolver for Floor `-1` `MirrorStudioSheet`.
enum MirrorStudioCatalog {
    static let orderedFamilies: [MirrorSpeciesFamily] = [
        .woodland, .companion, .bird, .amphibian, .seaCreature, .dinosaur, .wildExotic
    ]

    static let turnaroundRing: [MirrorViewAngle] = [
        .threeQuarterLeft, .front, .threeQuarterRight, .profileRight, .back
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
        let idx = turnaroundRing.firstIndex(of: current) ?? 1
        let count = turnaroundRing.count
        let nextIdx = ((idx + delta) % count + count) % count
        return turnaroundRing[nextIdx]
    }

    static func slotGroups(for tab: MirrorWardrobeTab) -> [MirrorSlotGroupSpec] {
        switch tab {
        case .headwear: return [MirrorSlotGroupSpec(slot: "headwear", heading: nil, allowNone: true)]
        case .tops: return [MirrorSlotGroupSpec(slot: "outfit_base", heading: nil, allowNone: true)]
        case .outerwear:
            return [
                MirrorSlotGroupSpec(slot: "outfit_outer", heading: nil, allowNone: true),
                MirrorSlotGroupSpec(slot: "scarf", heading: String(localized: "Scarf"), allowNone: true)
            ]
        case .bottoms: return [MirrorSlotGroupSpec(slot: "bottoms", heading: nil, allowNone: true)]
        case .footwear: return [MirrorSlotGroupSpec(slot: "shoes", heading: nil, allowNone: true)]
        case .eyewear: return [MirrorSlotGroupSpec(slot: "glasses", heading: nil, allowNone: true)]
        case .props: return [MirrorSlotGroupSpec(slot: "prop_hand", heading: nil, allowNone: true)]
        case .expression: return []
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
                    && !isAnatomyDefaultPart(part.partId, slot: slot, catalog: catalog)
                    && (part.speciesCompatibility.isEmpty || part.speciesCompatibility.contains(speciesId))
            }
            .sorted { $0.name < $1.name }
    }

    static func countCustomizableWardrobeItems(catalog: MirrorCatalog) -> Int {
        allCustomizableWardrobeSlots.reduce(0) { acc, slot in
            acc
                + catalog.parts.values.filter { part in
                    part.slot == slot && !isAnatomyDefaultPart(part.partId, slot: slot, catalog: catalog)
                }.count
        }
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

    static func localizedAngleTitle(_ angle: MirrorViewAngle) -> String {
        switch angle {
        case .threeQuarterLeft: return String(localized: "3/4 Left")
        case .front: return String(localized: "Front")
        case .threeQuarterRight: return String(localized: "3/4 Right")
        case .profileRight: return String(localized: "Profile")
        case .back: return String(localized: "Back")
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
