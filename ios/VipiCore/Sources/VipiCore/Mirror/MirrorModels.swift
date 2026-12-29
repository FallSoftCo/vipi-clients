import Foundation

/// Canonical protocol constants for Vipi's extensible layered & animatable `Mirror` vector avatar
/// engine (`Floor -1`), shared 1:1 with Kotlin `:core` via `qa/protocol/mirror-avatar-vectors-v1.json`.
public enum MirrorPolicy: Sendable {
    public static let schemaVersion: Int = 1
    public static let packFormatId: String = "vipi-avatar-pack-v1"
    public static let packMimeType: String = "application/x-vipi-avatar-pack"
    public static let packFileExtension: String = ".vipiavatarpack"
    public static let packUti: String = "co.fallsoft.vipi.avatarpack"

    public static let viewboxSize: Double = 256.0
    public static let fullBodyViewboxWidth: Double = 256.0
    public static let fullBodyViewboxHeight: Double = 340.0
    public static let fullBodyGroundY: Double = 318.0
    public static let opticalCenterX: Double = 128.0
    public static let opticalCenterY: Double = 128.0
    public static let safePortraitRadius: Double = 104.0
    public static let outerMaskRadius: Double = 120.0
    public static let maxStarterV3GzipBytes: Int = 2_097_152
    public static let corePackV3Sha256: String =
        "dbe53576b2cacf1083c1ff9c91c16a7d68072b9e613f8bc1b8b3d432b497ab6d"

    public static let minCoordinate: Double = -512.0
    public static let maxCoordinate: Double = 768.0
    public static let maxPartBytes: Int = 16_384
    public static let maxPathsPerPart: Int = 32
    public static let maxCommandsPerPart: Int = 512
    public static let maxStrokeWidth: Double = 24.0

    public static let maxBoneDepth: Int = 8
    public static let maxCustomBonesPerPack: Int = 32
    public static let maxPartsPerPack: Int = 24
    public static let maxClipsPerPack: Int = 16
    public static let maxPackBytes: Int = 262_144
    public static let maxStarterPackGzipBytes: Int = 40_960
    public static let maxIdentityWireBytes: Int = 4_096

    public static let minZIndex: Int = 0
    public static let maxZIndex: Int = 1_000
    public static let minZOffset: Int = -50
    public static let maxZOffset: Int = 50
    public static let defaultUnknownSlotZ: Int = 155
    public static let removedPartSentinel: String = "none"

    public static let canonicalSlotZ: [String: Int] = [
        "bg_shape": 10,
        "aura_back": 15,
        "tail": 25,
        "wings": 28,
        "hair_back": 30,
        "torso": 40,
        "outfit_base": 50,
        "outfit_outer": 55,
        "head": 60,
        "ears_back": 65,
        "ears_front": 75,
        "markings": 80,
        "eyes": 90,
        "eyebrows": 100,
        "nose_muzzle": 110,
        "mouth": 120,
        "glasses": 130,
        "hair_front": 140,
        "headwear": 150,
        "prop_hand": 160,
        "fx_overlay": 170
    ]

    /// Extended Mirror v3 full-body slot Z-band map (keeps v1/v2 `canonicalSlotZ` unchanged).
    public static let fullBodySlotZ: [String: Int] = [
        "shadow_ground": 5,
        "bg_shape": 10,
        "aura_back": 15,
        "tail": 25,
        "wings": 28,
        "hair_back": 30,
        "leg_l": 34,
        "leg_r": 35,
        "foot_l": 36,
        "foot_r": 37,
        "bottoms": 38,
        "shoes": 39,
        "pose_legs": 39,
        "torso": 40,
        "arm_l": 44,
        "arm_r": 46,
        "outfit_base": 50,
        "outfit_outer": 54,
        "hand_l": 56,
        "hand_r": 56,
        "pose_arms": 57,
        "scarf": 58,
        "head": 60,
        "ears_back": 65,
        "ears_front": 75,
        "markings": 80,
        "eyes": 90,
        "eyebrows": 100,
        "nose_muzzle": 110,
        "mouth": 120,
        "glasses": 130,
        "hair_front": 140,
        "headwear": 150,
        "prop_hand": 160,
        "fx_overlay": 170
    ]

    public static func resolveSlotZ(_ slot: String) -> Int {
        fullBodySlotZ[slot] ?? canonicalSlotZ[slot] ?? defaultUnknownSlotZ
    }

    public static let slotToWireShort: [String: String] = [
        "bg_shape": "bg",
        "aura_back": "ab",
        "tail": "tl",
        "wings": "wg",
        "hair_back": "hb",
        "torso": "tr",
        "outfit_base": "ob",
        "outfit_outer": "oo",
        "head": "hd",
        "ears_back": "eb",
        "ears_front": "ef",
        "markings": "mk",
        "eyes": "ey",
        "eyebrows": "bw",
        "nose_muzzle": "nm",
        "mouth": "mt",
        "glasses": "gl",
        "hair_front": "hf",
        "headwear": "hw",
        "prop_hand": "ph",
        "fx_overlay": "fx"
    ]

    public static let wireShortToSlot: [String: String] = Dictionary(
        uniqueKeysWithValues: slotToWireShort.map { ($0.value, $0.key) }
    )

    public static let canonicalTintRoles: Set<String> = [
        "fur_primary",
        "fur_secondary",
        "inner_ear",
        "eye",
        "accent_primary",
        "accent_secondary",
        "line_ink",
        "bg"
    ]

    public static let tintToWireShort: [String: String] = [
        "fur_primary": "fp",
        "fur_secondary": "fs",
        "inner_ear": "ie",
        "eye": "ey",
        "accent_primary": "a1",
        "accent_secondary": "a2",
        "line_ink": "ik",
        "bg": "bg"
    ]

    public static let wireShortToTint: [String: String] = Dictionary(
        uniqueKeysWithValues: tintToWireShort.map { ($0.value, $0.key) }
    )

    public static let overrideChannelToSlot: [String: String] = [
        "eyeState": "eyes",
        "mouthState": "mouth",
        "browState": "eyebrows",
        "propOverride": "prop_hand"
    ]

    public static let localOnlyVaultKinds: Set<String> = [
        "mirror-identity",
        "mirror-peer-identities",
        "mirror-custom-parts",
        "mirror-gift-inbox",
        "mirror-pack-catalog"
    ]

    public static let localOnlyVaultKeys: [String] = [
        "mirror-active-identity-v1",
        "mirror-custom-parts-index-v1",
        "mirror-equipped-packs-v1",
        "mirror-gift-receipts-v1",
        "mirror-peer-avatar-cache-v1"
    ]

    public static func isValidIdentifier(_ raw: String, minLen: Int = 2, maxLen: Int = 64) -> Bool {
        let scalars = Array(raw.unicodeScalars)
        guard (minLen...maxLen).contains(scalars.count) else { return false }
        let first = scalars[0].value
        guard first >= 0x61 && first <= 0x7A else { return false }
        return scalars.allSatisfy { s in
            let v = s.value
            return (v >= 0x61 && v <= 0x7A) || (v >= 0x30 && v <= 0x39) || v == 0x5F || v == 0x3A
        }
    }

    public static func isValidOpenSlotName(_ raw: String) -> Bool {
        let scalars = Array(raw.unicodeScalars)
        guard (3...32).contains(scalars.count) else { return false }
        let first = scalars[0].value
        guard first >= 0x61 && first <= 0x7A else { return false }
        return scalars.allSatisfy { s in
            let v = s.value
            return (v >= 0x61 && v <= 0x7A) || (v >= 0x30 && v <= 0x39) || v == 0x5F
        }
    }

    public static func resolveOverrideSlot(_ channel: String) -> String {
        overrideChannelToSlot[channel] ?? channel
    }
}

/// Exact Guava & Ink (`design/palette.json` v4) tokens for offline avatar tinting.
public enum MirrorGuavaPalette: Sendable {
    public static let avatarLight: [String] = ["#FAD2AF", "#E4D4E6", "#D8DCB4", "#F3C3C3"]
    public static let avatarDark: [String] = ["#5C4233", "#4F3E52", "#434832", "#5E3C45"]

    public static let lightInk: String = "#352233"
    public static let darkInk: String = "#F9ECE4"
    public static let highContrastLightInk: String = "#2B1627"
    public static let highContrastDarkInk: String = "#FFF9F1"

    public static let lightAction: String = "#873852"
    public static let darkAction: String = "#F3ABAB"
    public static let highContrastLightAction: String = "#552239"

    public static let practiceGoldLight: String = "#F6DB8D"
    public static let practiceGoldDark: String = "#FFE5A6"
    public static let outgoingGuava: String = "#F4BAAA"
    public static let outgoingEdge: String = "#C38779"
    public static let surfaceParchment: String = "#FFFDF8"
    public static let twilightCanvas: String = "#221B22"

    public static func normalizeHexColor(_ raw: String) -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        let scalars = Array(trimmed.unicodeScalars)
        guard scalars.count == 7, scalars[0].value == 0x23 else { return nil }
        let upper = trimmed.uppercased()
        for s in upper.unicodeScalars.dropFirst() {
            let v = s.value
            let isHex = (v >= 0x30 && v <= 0x39) || (v >= 0x41 && v <= 0x46)
            if !isHex { return nil }
        }
        return upper
    }

    public static func resolveBackgroundSlotHex(
        slotIndex: Int,
        appearance: MirrorAppearance
    ) -> String {
        let safeIdx = ((slotIndex % 4) + 4) % 4
        switch appearance {
        case .light, .increasedContrastLight:
            return avatarLight[safeIdx]
        case .dark, .increasedContrastDark:
            return avatarDark[safeIdx]
        }
    }

    public static func defaultLineInk(_ appearance: MirrorAppearance) -> String {
        switch appearance {
        case .increasedContrastLight, .increasedContrastDark:
            return highContrastLightInk
        case .light, .dark:
            return lightInk
        }
    }
}

public enum MirrorIdentityMode: String, Codable, Sendable, CaseIterable {
    case avatar
    case photo
    case hybrid

    public static func fromWireName(_ raw: String) -> MirrorIdentityMode? {
        MirrorIdentityMode(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public enum MirrorAppearance: String, Codable, Sendable, CaseIterable {
    case light
    case dark
    case increasedContrastLight = "increased_contrast_light"
    case increasedContrastDark = "increased_contrast_dark"

    public static func fromWireName(_ raw: String) -> MirrorAppearance? {
        MirrorAppearance(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public enum MirrorRenderSurface: String, Codable, Sendable, CaseIterable {
    case chatList = "chat_list"
    case callHeader = "call_header"
    case horizon
    case vipitown
    case ritualBroadcast = "ritual_broadcast"
    case reactionSticker = "reaction_sticker"
    case partyGame = "party_game"
    case mirrorStudio = "mirror_studio"

    public static func fromWireName(_ raw: String) -> MirrorRenderSurface? {
        MirrorRenderSurface(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public enum MirrorSurfacePresentation: String, Codable, Sendable, CaseIterable {
    case vectorAvatar = "vector_avatar"
    case profilePhoto = "profile_photo"
    case monogramFallback = "monogram_fallback"

    public static func fromWireName(_ raw: String) -> MirrorSurfacePresentation? {
        MirrorSurfacePresentation(
            rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        )
    }
}

public enum MirrorFillRule: String, Codable, Sendable, CaseIterable {
    case nonzero
    case evenodd

    public static func fromWireName(_ raw: String) -> MirrorFillRule? {
        MirrorFillRule(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public enum MirrorLineCap: String, Codable, Sendable, CaseIterable {
    case round
    case butt
    case square

    public static func fromWireName(_ raw: String) -> MirrorLineCap? {
        MirrorLineCap(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public struct MirrorPoint: Equatable, Sendable {
    public let x: Double
    public let y: Double

    public init(x: Double, y: Double) {
        self.x = x
        self.y = y
    }

    public var isFiniteAndInBounds: Bool {
        x.isFinite
            && y.isFinite
            && (MirrorPolicy.minCoordinate...MirrorPolicy.maxCoordinate).contains(x)
            && (MirrorPolicy.minCoordinate...MirrorPolicy.maxCoordinate).contains(y)
    }

    public var distanceFromOpticalCenter: Double {
        hypot(x - MirrorPolicy.opticalCenterX, y - MirrorPolicy.opticalCenterY)
    }
}

public enum MirrorPathCommand: Equatable, Sendable {
    case moveTo(x: Double, y: Double)
    case lineTo(x: Double, y: Double)
    case cubicTo(x1: Double, y1: Double, x2: Double, y2: Double, x: Double, y: Double)
    case quadTo(x1: Double, y1: Double, x: Double, y: Double)
    case close
}

public enum MirrorGradientKind: String, Equatable, Sendable {
    case linear = "linear"
    case radial = "radial"

    public static func fromWireName(_ raw: String) -> MirrorGradientKind? {
        Self(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public struct MirrorGradientStop: Equatable, Sendable {
    public let offset: Double
    public let colorRef: String
    public let opacity: Double

    public init(offset: Double, colorRef: String, opacity: Double = 1.0) {
        self.offset = offset
        self.colorRef = colorRef
        self.opacity = opacity
    }
}

public struct MirrorGradientSpec: Equatable, Sendable {
    public let kind: MirrorGradientKind
    public let x0: Double
    public let y0: Double
    public let x1: Double
    public let y1: Double
    public let radius: Double
    public let stops: [MirrorGradientStop]

    public init(
        kind: MirrorGradientKind,
        x0: Double,
        y0: Double,
        x1: Double = 0.0,
        y1: Double = 0.0,
        radius: Double = 0.0,
        stops: [MirrorGradientStop]
    ) {
        self.kind = kind
        self.x0 = x0
        self.y0 = y0
        self.x1 = x1
        self.y1 = y1
        self.radius = radius
        self.stops = stops
    }
}

public struct MirrorShadowSpec: Equatable, Sendable {
    public let dx: Double
    public let dy: Double
    public let blur: Double
    public let colorRef: String
    public let opacity: Double

    public init(
        dx: Double,
        dy: Double,
        blur: Double,
        colorRef: String = "line_ink",
        opacity: Double = 0.24
    ) {
        self.dx = dx
        self.dy = dy
        self.blur = blur
        self.colorRef = colorRef
        self.opacity = opacity
    }
}

public enum MirrorFraming: String, Codable, Sendable, CaseIterable {
    case portrait
    case fullBody = "full_body"

    public static func fromWireName(_ raw: String) -> MirrorFraming? {
        Self(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

/// First-class camera perspective for Mirror v3.1 multi-angle scenes so head, torso, clothing,
/// and shoes share one coherent camera direction.
public enum MirrorViewAngle: String, Codable, Sendable, CaseIterable {
    case front
    case threeQuarterRight = "three_quarter_right"
    case threeQuarterLeft = "three_quarter_left"
    case profileRight = "profile_right"
    case profileLeft = "profile_left"
    case back

    public var isMirroredHorizontal: Bool {
        self == .threeQuarterLeft || self == .profileLeft
    }

    public func effectiveAngle() -> MirrorViewAngle {
        switch self {
        case .threeQuarterLeft: return .threeQuarterRight
        case .profileLeft: return .profileRight
        default: return self
        }
    }

    public static func fromWireName(_ raw: String) -> MirrorViewAngle? {
        Self(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

/// Ten calm-editorial (non-chibi) facial expressions synced across eyes, brows, and mouth/beak in
/// Mirror v3.2.
public enum MirrorExpression: String, Codable, Sendable, CaseIterable {
    case calmWarm = "calm_warm"
    case joyfulSmile = "joyful_smile"
    case laughingCrinkle = "laughing_crinkle"
    case curiousTilt = "curious_tilt"
    case sleepyCozy = "sleepy_cozy"
    case focusedReading = "focused_reading"
    case surprisedOh = "surprised_oh"
    case shyBlush = "shy_blush"
    case determined
    case playfulWink = "playful_wink"

    public var slotOverrides: [String: String] {
        [
            "eyes": "expr_eyes_\(rawValue)",
            "eyebrows": "expr_brows_\(rawValue)",
            "mouth": "expr_mouth_\(rawValue)"
        ]
    }

    public static func fromWireName(_ raw: String) -> MirrorExpression? {
        Self(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

/// Structured species family taxonomy for scaling Mirror to hundreds of classes (v4.0).
public enum MirrorSpeciesFamily: String, Codable, Sendable, CaseIterable {
    case woodland
    case companion
    case bird
    case amphibian
    case seaCreature = "sea_creature"
    case dinosaur
    case wildExotic = "wild_exotic"

    public static func fromWireName(_ raw: String) -> MirrorSpeciesFamily? {
        Self(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

/// Biome affinity tag matching VipiTown streetscapes (`rural`, `suburban`, `urban`, `universal`).
public enum MirrorOutfitBiome: String, Codable, Sendable, CaseIterable {
    case rural
    case suburban
    case urban
    case universal

    public static func fromWireName(_ raw: String) -> MirrorOutfitBiome? {
        Self(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public struct MirrorPortraitCrop: Equatable, Sendable {
    public let centerX: Double
    public let centerY: Double
    public let size: Double

    public init(centerX: Double = 128.0, centerY: Double = 116.0, size: Double = 192.0) {
        self.centerX = centerX
        self.centerY = centerY
        self.size = size
    }
}

public struct MirrorSpeciesFit: Equatable, Sendable {
    public let paths: [MirrorVectorPrimitive]?
    public let boneId: String?
    public let zOffset: Int?
    public let tx: Double
    public let ty: Double
    public let scaleX: Double
    public let scaleY: Double
    public let rotationDeg: Double
    public let hidden: Bool
    public let clipMaskIds: [String]?

    public init(
        paths: [MirrorVectorPrimitive]? = nil,
        boneId: String? = nil,
        zOffset: Int? = nil,
        tx: Double = 0.0,
        ty: Double = 0.0,
        scaleX: Double = 1.0,
        scaleY: Double = 1.0,
        rotationDeg: Double = 0.0,
        hidden: Bool = false,
        clipMaskIds: [String]? = nil
    ) {
        self.paths = paths
        self.boneId = boneId
        self.zOffset = zOffset
        self.tx = tx
        self.ty = ty
        self.scaleX = scaleX
        self.scaleY = scaleY
        self.rotationDeg = rotationDeg
        self.hidden = hidden
        self.clipMaskIds = clipMaskIds
    }
}

public struct MirrorVectorPrimitive: Equatable, Sendable {
    public let d: String
    public let fillRole: String?
    public let strokeRole: String?
    public let strokeWidth: Double
    public let fillRule: MirrorFillRule
    public let lineCap: MirrorLineCap
    public let opacity: Double
    public let fillGradient: MirrorGradientSpec?
    public let shadow: MirrorShadowSpec?
    public let boneId: String?

    public init(
        d: String,
        fillRole: String? = nil,
        strokeRole: String? = nil,
        strokeWidth: Double = 0.0,
        fillRule: MirrorFillRule = .nonzero,
        lineCap: MirrorLineCap = .round,
        opacity: Double = 1.0,
        fillGradient: MirrorGradientSpec? = nil,
        shadow: MirrorShadowSpec? = nil,
        boneId: String? = nil
    ) {
        self.d = d
        self.fillRole = fillRole
        self.strokeRole = strokeRole
        self.strokeWidth = strokeWidth
        self.fillRule = fillRule
        self.lineCap = lineCap
        self.opacity = opacity
        self.fillGradient = fillGradient
        self.shadow = shadow
        self.boneId = boneId
    }
}

public struct MirrorClipMaskDefinition: Equatable, Sendable {
    public let maskId: String
    public let targetSlots: Set<String>
    public let clipPathD: String

    public init(maskId: String, targetSlots: Set<String>, clipPathD: String) {
        self.maskId = maskId
        self.targetSlots = targetSlots
        self.clipPathD = clipPathD
    }
}

public struct MirrorPartDefinition: Equatable, Sendable {
    public let partId: String
    public let name: String
    public let slot: String
    public let speciesCompatibility: Set<String>
    public let baseZIndex: Int?
    public let zOffset: Int
    public let boneId: String
    public let anchorPoint: MirrorPoint
    public let clipMaskIds: [String]
    public let tintRoles: [String: String]
    public let fallbackPartId: String?
    public let paths: [MirrorVectorPrimitive]
    public let speciesFits: [String: MirrorSpeciesFit]
    public let biome: MirrorOutfitBiome

    public init(
        partId: String,
        name: String,
        slot: String,
        speciesCompatibility: Set<String> = [],
        baseZIndex: Int? = nil,
        zOffset: Int = 0,
        boneId: String = "head",
        anchorPoint: MirrorPoint = MirrorPoint(x: 128.0, y: 128.0),
        clipMaskIds: [String] = [],
        tintRoles: [String: String] = [:],
        fallbackPartId: String? = nil,
        paths: [MirrorVectorPrimitive],
        speciesFits: [String: MirrorSpeciesFit] = [:],
        biome: MirrorOutfitBiome = .universal
    ) {
        self.partId = partId
        self.name = name
        self.slot = slot
        self.speciesCompatibility = speciesCompatibility
        self.baseZIndex = baseZIndex
        self.zOffset = zOffset
        self.boneId = boneId
        self.anchorPoint = anchorPoint
        self.clipMaskIds = clipMaskIds
        self.tintRoles = tintRoles
        self.fallbackPartId = fallbackPartId
        self.paths = paths
        self.speciesFits = speciesFits
        self.biome = biome
    }

    public var resolvedBaseZ: Int {
        baseZIndex ?? MirrorPolicy.resolveSlotZ(slot)
    }

    public var effectiveZ: Int {
        min(MirrorPolicy.maxZIndex, max(MirrorPolicy.minZIndex, resolvedBaseZ + zOffset))
    }

    public func effectiveZ(zOffsetOverride: Int?) -> Int {
        min(
            MirrorPolicy.maxZIndex,
            max(MirrorPolicy.minZIndex, resolvedBaseZ + (zOffsetOverride ?? zOffset)))
    }
}

public struct MirrorBoneDefinition: Equatable, Sendable {
    public let boneId: String
    public let parentBoneId: String?
    public let pivot: MirrorPoint

    public init(boneId: String, parentBoneId: String?, pivot: MirrorPoint) {
        self.boneId = boneId
        self.parentBoneId = parentBoneId
        self.pivot = pivot
    }
}

public enum MirrorAnimProperty: String, Codable, Sendable, CaseIterable {
    case tx
    case ty
    case rotationDeg
    case scaleX
    case scaleY
    case opacity

    public var defaultRestValue: Double {
        switch self {
        case .tx, .ty, .rotationDeg: return 0.0
        case .scaleX, .scaleY, .opacity: return 1.0
        }
    }

    public static func fromWireName(_ raw: String) -> MirrorAnimProperty? {
        MirrorAnimProperty(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines))
    }
}

public enum MirrorEasing: String, Codable, Sendable, CaseIterable {
    case linear
    case easeInOutSine
    case springSoft
    case step

    public static func fromWireName(_ raw: String) -> MirrorEasing? {
        MirrorEasing(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines))
    }
}

public enum MirrorPlaybackMode: String, Codable, Sendable, CaseIterable {
    case loop
    case pingPong = "ping_pong"
    case oneShot = "one_shot"

    public static func fromWireName(_ raw: String) -> MirrorPlaybackMode? {
        MirrorPlaybackMode(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public enum MirrorBlendMode: String, Codable, Sendable, CaseIterable {
    case additive
    case override

    public static func fromWireName(_ raw: String) -> MirrorBlendMode? {
        MirrorBlendMode(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public struct MirrorKeyframe: Equatable, Sendable {
    public let timeMs: Int64
    public let value: Double
    public let easing: MirrorEasing

    public init(timeMs: Int64, value: Double, easing: MirrorEasing = .linear) {
        self.timeMs = timeMs
        self.value = value
        self.easing = easing
    }
}

public struct MirrorBoneTrack: Equatable, Sendable {
    public let boneId: String
    public let property: MirrorAnimProperty
    public let keyframes: [MirrorKeyframe]

    public init(boneId: String, property: MirrorAnimProperty, keyframes: [MirrorKeyframe]) {
        self.boneId = boneId
        self.property = property
        self.keyframes = keyframes
    }
}

public struct MirrorSlotOverrideKeyframe: Equatable, Sendable {
    public let timeMs: Int64
    public let partId: String?

    public init(timeMs: Int64, partId: String?) {
        self.timeMs = timeMs
        self.partId = partId
    }
}

public struct MirrorSlotOverrideTrack: Equatable, Sendable {
    public let channel: String
    public let keyframes: [MirrorSlotOverrideKeyframe]

    public init(channel: String, keyframes: [MirrorSlotOverrideKeyframe]) {
        self.channel = channel
        self.keyframes = keyframes
    }
}

public struct MirrorAnimationClip: Equatable, Sendable {
    public let clipId: String
    public let layer: Int
    public let priority: Int
    public let blendMode: MirrorBlendMode
    public let playbackMode: MirrorPlaybackMode
    public let durationMs: Int64
    public let staticHeroMs: Int64
    public let usePhaseOffset: Bool
    public let suppressWhenReducedMotion: Bool
    public let boneTracks: [MirrorBoneTrack]
    public let slotOverrides: [MirrorSlotOverrideTrack]

    public init(
        clipId: String,
        layer: Int = 1,
        priority: Int = 0,
        blendMode: MirrorBlendMode = .override,
        playbackMode: MirrorPlaybackMode = .loop,
        durationMs: Int64,
        staticHeroMs: Int64 = 0,
        usePhaseOffset: Bool = false,
        suppressWhenReducedMotion: Bool = false,
        boneTracks: [MirrorBoneTrack] = [],
        slotOverrides: [MirrorSlotOverrideTrack] = []
    ) {
        self.clipId = clipId
        self.layer = layer
        self.priority = priority
        self.blendMode = blendMode
        self.playbackMode = playbackMode
        self.durationMs = durationMs
        self.staticHeroMs = staticHeroMs
        self.usePhaseOffset = usePhaseOffset
        self.suppressWhenReducedMotion = suppressWhenReducedMotion
        self.boneTracks = boneTracks
        self.slotOverrides = slotOverrides
    }
}

public struct MirrorActiveClipInstance: Equatable, Sendable {
    public let clipId: String
    public let startTimeMs: Int64
    public let weight: Double
    public let layerOverride: Int?
    public let priorityOverride: Int?
    public let holdEndFrame: Bool

    public init(
        clipId: String,
        startTimeMs: Int64 = 0,
        weight: Double = 1.0,
        layerOverride: Int? = nil,
        priorityOverride: Int? = nil,
        holdEndFrame: Bool = false
    ) {
        self.clipId = clipId
        self.startTimeMs = startTimeMs
        self.weight = weight
        self.layerOverride = layerOverride
        self.priorityOverride = priorityOverride
        self.holdEndFrame = holdEndFrame
    }
}

/// 2D affine matrix `[a, c, tx; b, d, ty; 0, 0, 1]` matching CoreGraphics `CGAffineTransform`.
public struct MirrorTransform2D: Equatable, Sendable {
    public static let identity = MirrorTransform2D(a: 1.0, b: 0.0, c: 0.0, d: 1.0, tx: 0.0, ty: 0.0)

    public let a: Double
    public let b: Double
    public let c: Double
    public let d: Double
    public let tx: Double
    public let ty: Double

    public init(a: Double, b: Double, c: Double, d: Double, tx: Double, ty: Double) {
        self.a = a
        self.b = b
        self.c = c
        self.d = d
        self.tx = tx
        self.ty = ty
    }

    public func multiply(_ local: MirrorTransform2D) -> MirrorTransform2D {
        MirrorTransform2D(
            a: a * local.a + c * local.b,
            b: b * local.a + d * local.b,
            c: a * local.c + c * local.d,
            d: b * local.c + d * local.d,
            tx: a * local.tx + c * local.ty + tx,
            ty: b * local.tx + d * local.ty + ty
        )
    }

    public func transformPoint(_ point: MirrorPoint) -> MirrorPoint {
        MirrorPoint(
            x: a * point.x + c * point.y + tx,
            y: b * point.x + d * point.y + ty
        )
    }

    public static func aroundPivot(
        pivot: MirrorPoint,
        dx: Double,
        dy: Double,
        rotationDeg: Double,
        scaleX: Double,
        scaleY: Double
    ) -> MirrorTransform2D {
        let rad = rotationDeg * .pi / 180.0
        let cosR = cos(rad)
        let sinR = sin(rad)
        let mA = cosR * scaleX
        let mB = sinR * scaleX
        let mC = -sinR * scaleY
        let mD = cosR * scaleY
        let mTx = pivot.x + dx - mA * pivot.x - mC * pivot.y
        let mTy = pivot.y + dy - mB * pivot.x - mD * pivot.y
        return MirrorTransform2D(a: mA, b: mB, c: mC, d: mD, tx: mTx, ty: mTy)
    }
}

public struct MirrorEvaluatedBone: Equatable, Sendable {
    public let boneId: String
    public let parentBoneId: String?
    public let depth: Int
    public let localTx: Double
    public let localTy: Double
    public let localRotationDeg: Double
    public let localScaleX: Double
    public let localScaleY: Double
    public let localOpacity: Double
    public let worldTransform: MirrorTransform2D
    public let worldOpacity: Double

    public init(
        boneId: String,
        parentBoneId: String?,
        depth: Int,
        localTx: Double,
        localTy: Double,
        localRotationDeg: Double,
        localScaleX: Double,
        localScaleY: Double,
        localOpacity: Double,
        worldTransform: MirrorTransform2D,
        worldOpacity: Double
    ) {
        self.boneId = boneId
        self.parentBoneId = parentBoneId
        self.depth = depth
        self.localTx = localTx
        self.localTy = localTy
        self.localRotationDeg = localRotationDeg
        self.localScaleX = localScaleX
        self.localScaleY = localScaleY
        self.localOpacity = localOpacity
        self.worldTransform = worldTransform
        self.worldOpacity = worldOpacity
    }
}

public struct MirrorRigEvaluationResult: Equatable, Sendable {
    public let valid: Bool
    public let errorReason: String?
    public let reduceMotionApplied: Bool
    public let evaluatedAtMs: Int64
    public let phaseOffsetsByClip: [String: Int64]
    public let bones: [String: MirrorEvaluatedBone]
    public let slotPartOverrides: [String: String]

    public init(
        valid: Bool,
        errorReason: String?,
        reduceMotionApplied: Bool,
        evaluatedAtMs: Int64,
        phaseOffsetsByClip: [String: Int64],
        bones: [String: MirrorEvaluatedBone],
        slotPartOverrides: [String: String]
    ) {
        self.valid = valid
        self.errorReason = errorReason
        self.reduceMotionApplied = reduceMotionApplied
        self.evaluatedAtMs = evaluatedAtMs
        self.phaseOffsetsByClip = phaseOffsetsByClip
        self.bones = bones
        self.slotPartOverrides = slotPartOverrides
    }
}

public struct MirrorResolvedGradientStop: Equatable, Sendable {
    public let offset: Double
    public let hex: String
    public let opacity: Double

    public init(offset: Double, hex: String, opacity: Double) {
        self.offset = offset
        self.hex = hex
        self.opacity = opacity
    }
}

public struct MirrorResolvedGradient: Equatable, Sendable {
    public let kind: MirrorGradientKind
    public let x0: Double
    public let y0: Double
    public let x1: Double
    public let y1: Double
    public let radius: Double
    public let stops: [MirrorResolvedGradientStop]

    public init(
        kind: MirrorGradientKind,
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
        radius: Double,
        stops: [MirrorResolvedGradientStop]
    ) {
        self.kind = kind
        self.x0 = x0
        self.y0 = y0
        self.x1 = x1
        self.y1 = y1
        self.radius = radius
        self.stops = stops
    }
}

public struct MirrorResolvedShadow: Equatable, Sendable {
    public let dx: Double
    public let dy: Double
    public let blur: Double
    public let hex: String
    public let opacity: Double

    public init(dx: Double, dy: Double, blur: Double, hex: String, opacity: Double) {
        self.dx = dx
        self.dy = dy
        self.blur = blur
        self.hex = hex
        self.opacity = opacity
    }
}

public struct MirrorResolvedPrimitive: Equatable, Sendable {
    public let commands: [MirrorPathCommand]
    public let fillHex: String?
    public let strokeHex: String?
    public let strokeWidth: Double
    public let fillRule: MirrorFillRule
    public let lineCap: MirrorLineCap
    public let opacity: Double
    public let fillGradient: MirrorResolvedGradient?
    public let shadow: MirrorResolvedShadow?

    public init(
        commands: [MirrorPathCommand],
        fillHex: String?,
        strokeHex: String?,
        strokeWidth: Double,
        fillRule: MirrorFillRule,
        lineCap: MirrorLineCap,
        opacity: Double,
        fillGradient: MirrorResolvedGradient? = nil,
        shadow: MirrorResolvedShadow? = nil
    ) {
        self.commands = commands
        self.fillHex = fillHex
        self.strokeHex = strokeHex
        self.strokeWidth = strokeWidth
        self.fillRule = fillRule
        self.lineCap = lineCap
        self.opacity = opacity
        self.fillGradient = fillGradient
        self.shadow = shadow
    }
}

public struct MirrorResolvedClipMask: Equatable, Sendable {
    public let maskId: String
    public let commands: [MirrorPathCommand]

    public init(maskId: String, commands: [MirrorPathCommand]) {
        self.maskId = maskId
        self.commands = commands
    }
}

public struct MirrorCompiledLayer: Equatable, Sendable {
    public let slot: String
    public let partId: String
    public let effectiveZ: Int
    public let boneId: String
    public let anchorPoint: MirrorPoint
    public let worldTransform: MirrorTransform2D
    public let worldOpacity: Double
    public let appliedClipMasks: [MirrorResolvedClipMask]
    public let primitives: [MirrorResolvedPrimitive]

    public init(
        slot: String,
        partId: String,
        effectiveZ: Int,
        boneId: String,
        anchorPoint: MirrorPoint,
        worldTransform: MirrorTransform2D,
        worldOpacity: Double,
        appliedClipMasks: [MirrorResolvedClipMask],
        primitives: [MirrorResolvedPrimitive]
    ) {
        self.slot = slot
        self.partId = partId
        self.effectiveZ = effectiveZ
        self.boneId = boneId
        self.anchorPoint = anchorPoint
        self.worldTransform = worldTransform
        self.worldOpacity = worldOpacity
        self.appliedClipMasks = appliedClipMasks
        self.primitives = primitives
    }
}

public struct MirrorCompiledScene: Equatable, Sendable {
    public let valid: Bool
    public let errorReason: String?
    public let speciesId: String
    public let mode: MirrorIdentityMode
    public let appearance: MirrorAppearance
    public let layers: [MirrorCompiledLayer]
    public let activeClipMaskIds: [String]
    public let degradedSlots: [String]
    public let usedFallbackSlots: [String: String]
    public let rig: MirrorRigEvaluationResult
    public let framing: MirrorFraming
    public let viewBoxWidth: Double
    public let viewBoxHeight: Double
    public let portraitCrop: MirrorPortraitCrop?
    public let appliedSpeciesFitSlots: [String: String]
    public let viewAngle: MirrorViewAngle
    public let resolvedViewAngle: MirrorViewAngle
    public let mirrorHorizontal: Bool
    public let usedAngleFallback: Bool

    public init(
        valid: Bool,
        errorReason: String?,
        speciesId: String,
        mode: MirrorIdentityMode,
        appearance: MirrorAppearance,
        layers: [MirrorCompiledLayer],
        activeClipMaskIds: [String],
        degradedSlots: [String],
        usedFallbackSlots: [String: String],
        rig: MirrorRigEvaluationResult,
        framing: MirrorFraming = .portrait,
        viewBoxWidth: Double = MirrorPolicy.viewboxSize,
        viewBoxHeight: Double = MirrorPolicy.viewboxSize,
        portraitCrop: MirrorPortraitCrop? = nil,
        appliedSpeciesFitSlots: [String: String] = [:],
        viewAngle: MirrorViewAngle = .front,
        resolvedViewAngle: MirrorViewAngle = .front,
        mirrorHorizontal: Bool = false,
        usedAngleFallback: Bool = false
    ) {
        self.valid = valid
        self.errorReason = errorReason
        self.speciesId = speciesId
        self.mode = mode
        self.appearance = appearance
        self.layers = layers
        self.activeClipMaskIds = activeClipMaskIds
        self.degradedSlots = degradedSlots
        self.usedFallbackSlots = usedFallbackSlots
        self.rig = rig
        self.framing = framing
        self.viewBoxWidth = viewBoxWidth
        self.viewBoxHeight = viewBoxHeight
        self.portraitCrop = portraitCrop
        self.appliedSpeciesFitSlots = appliedSpeciesFitSlots
        self.viewAngle = viewAngle
        self.resolvedViewAngle = resolvedViewAngle
        self.mirrorHorizontal = mirrorHorizontal
        self.usedAngleFallback = usedAngleFallback
    }
}

public struct MirrorSpeciesProfile: Equatable, Sendable {
    public let speciesId: String
    public let displayName: String
    public let defaultParts: [String: String]
    public let defaultTints: [String: String]
    public let speciesClass: String
    public let fullBody: Bool
    public let portraitCrop: MirrorPortraitCrop?
    public let bonePivots: [String: MirrorPoint]
    public let defaultPartsByAngle: [String: [String: String]]
    public let family: MirrorSpeciesFamily
    public let biome: MirrorOutfitBiome

    public init(
        speciesId: String,
        displayName: String,
        defaultParts: [String: String],
        defaultTints: [String: String],
        speciesClass: String = "mammal",
        fullBody: Bool = false,
        portraitCrop: MirrorPortraitCrop? = nil,
        bonePivots: [String: MirrorPoint] = [:],
        defaultPartsByAngle: [String: [String: String]] = [:],
        family: MirrorSpeciesFamily = .woodland,
        biome: MirrorOutfitBiome = .universal
    ) {
        self.speciesId = speciesId
        self.displayName = displayName
        self.defaultParts = defaultParts
        self.defaultTints = defaultTints
        self.speciesClass = speciesClass
        self.fullBody = fullBody
        self.portraitCrop = portraitCrop
        self.bonePivots = bonePivots
        self.defaultPartsByAngle = defaultPartsByAngle
        self.family = family
        self.biome = biome
    }
}

public struct MirrorCatalog: Equatable, Sendable {
    public let species: [String: MirrorSpeciesProfile]
    public let parts: [String: MirrorPartDefinition]
    public let clips: [String: MirrorAnimationClip]
    public let skeleton: [MirrorBoneDefinition]
    public let clipMasks: [String: MirrorClipMaskDefinition]
    public let fullBodyViewBox: (Double, Double)?

    public static func == (lhs: MirrorCatalog, rhs: MirrorCatalog) -> Bool {
        lhs.species == rhs.species
            && lhs.parts == rhs.parts
            && lhs.clips == rhs.clips
            && lhs.skeleton == rhs.skeleton
            && lhs.clipMasks == rhs.clipMasks
            && lhs.fullBodyViewBox?.0 == rhs.fullBodyViewBox?.0
            && lhs.fullBodyViewBox?.1 == rhs.fullBodyViewBox?.1
    }

    public init(
        species: [String: MirrorSpeciesProfile],
        parts: [String: MirrorPartDefinition],
        clips: [String: MirrorAnimationClip],
        skeleton: [MirrorBoneDefinition],
        clipMasks: [String: MirrorClipMaskDefinition],
        fullBodyViewBox: (Double, Double)? = nil
    ) {
        self.species = species
        self.parts = parts
        self.clips = clips
        self.skeleton = skeleton
        self.clipMasks = clipMasks
        self.fullBodyViewBox = fullBodyViewBox
    }

    public func mergingPack(_ pack: MirrorAvatarPackEnvelope) -> MirrorCatalog {
        var nextParts = parts
        for p in pack.parts { nextParts[p.partId] = p }
        var nextClips = clips
        for c in pack.customClips { nextClips[c.clipId] = c }
        let existingIds = Set(skeleton.map(\.boneId))
        let nextBones = skeleton + pack.customBones.filter { !existingIds.contains($0.boneId) }
        var nextMasks = clipMasks
        for m in pack.customClipMasks { nextMasks[m.maskId] = m }
        return MirrorCatalog(
            species: species,
            parts: nextParts,
            clips: nextClips,
            skeleton: nextBones,
            clipMasks: nextMasks
        )
    }
}

public struct MirrorIdentityDescriptor: Equatable, Sendable {
    public let version: Int
    public let revision: Int64
    public let mode: MirrorIdentityMode
    public let speciesId: String
    public let parts: [String: String]
    public let tints: [String: String]
    public let fallbacks: [String: String]
    public let phaseSeed: String?

    public init(
        version: Int = MirrorPolicy.schemaVersion,
        revision: Int64,
        mode: MirrorIdentityMode = .hybrid,
        speciesId: String,
        parts: [String: String] = [:],
        tints: [String: String] = [:],
        fallbacks: [String: String] = [:],
        phaseSeed: String? = nil
    ) {
        self.version = version
        self.revision = revision
        self.mode = mode
        self.speciesId = speciesId
        self.parts = parts
        self.tints = tints
        self.fallbacks = fallbacks
        self.phaseSeed = phaseSeed
    }
}

public struct MirrorIdentityDecodeResult: Equatable, Sendable {
    public let identity: MirrorIdentityDescriptor?
    public let errorReason: String?

    public init(identity: MirrorIdentityDescriptor?, errorReason: String?) {
        self.identity = identity
        self.errorReason = errorReason
    }
}

public struct MirrorIdentityUpdateDecision: Equatable, Sendable {
    public let accepted: Bool
    public let reason: String

    public init(accepted: Bool, reason: String) {
        self.accepted = accepted
        self.reason = reason
    }
}

public struct MirrorRigDelta: Equatable, Sendable {
    public let clipId: String
    public let layer: Int?
    public let weight: Double?
    public let seed: Int64?

    public init(clipId: String, layer: Int? = nil, weight: Double? = nil, seed: Int64? = nil) {
        self.clipId = clipId
        self.layer = layer
        self.weight = weight
        self.seed = seed
    }
}

public struct MirrorRigDeltaDecodeResult: Equatable, Sendable {
    public let delta: MirrorRigDelta?
    public let errorReason: String?

    public init(delta: MirrorRigDelta?, errorReason: String?) {
        self.delta = delta
        self.errorReason = errorReason
    }
}

public enum MirrorPackKind: String, Codable, Sendable, CaseIterable {
    case singlePartGift = "single_part_gift"
    case fullAvatarGift = "full_avatar_gift"
    case communityPack = "community_pack"

    public static func fromWireName(_ raw: String) -> MirrorPackKind? {
        MirrorPackKind(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public struct MirrorAvatarPackEnvelope: Equatable, Sendable {
    public let format: String
    public let schemaVersion: Int
    public let packId: String
    public let kind: MirrorPackKind
    public let title: String
    public let authorLabel: String?
    public let createdAtMs: Int64
    public let parts: [MirrorPartDefinition]
    public let customBones: [MirrorBoneDefinition]
    public let customClipMasks: [MirrorClipMaskDefinition]
    public let customClips: [MirrorAnimationClip]
    public let giftedIdentity: MirrorIdentityDescriptor?
    public let previewClipId: String?

    public init(
        format: String = MirrorPolicy.packFormatId,
        schemaVersion: Int = MirrorPolicy.schemaVersion,
        packId: String,
        kind: MirrorPackKind,
        title: String,
        authorLabel: String? = nil,
        createdAtMs: Int64,
        parts: [MirrorPartDefinition],
        customBones: [MirrorBoneDefinition] = [],
        customClipMasks: [MirrorClipMaskDefinition] = [],
        customClips: [MirrorAnimationClip] = [],
        giftedIdentity: MirrorIdentityDescriptor? = nil,
        previewClipId: String? = nil
    ) {
        self.format = format
        self.schemaVersion = schemaVersion
        self.packId = packId
        self.kind = kind
        self.title = title
        self.authorLabel = authorLabel
        self.createdAtMs = createdAtMs
        self.parts = parts
        self.customBones = customBones
        self.customClipMasks = customClipMasks
        self.customClips = customClips
        self.giftedIdentity = giftedIdentity
        self.previewClipId = previewClipId
    }
}

public struct MirrorPackValidationResult: Equatable, Sendable {
    public let valid: Bool
    public let envelope: MirrorAvatarPackEnvelope?
    public let errorReason: String?
    public let computedPackId: String?
    public let deduplicatedPartIds: [String]

    public init(
        valid: Bool,
        envelope: MirrorAvatarPackEnvelope?,
        errorReason: String?,
        computedPackId: String?,
        deduplicatedPartIds: [String] = []
    ) {
        self.valid = valid
        self.envelope = envelope
        self.errorReason = errorReason
        self.computedPackId = computedPackId
        self.deduplicatedPartIds = deduplicatedPartIds
    }
}

public enum MirrorErasureTrigger: String, Codable, Sendable, CaseIterable {
    case accountDeletion = "account_deletion"
    case signOut = "sign_out"
    case peerBlockedOrRemoved = "peer_blocked_or_removed"
    case deviceReplacement = "device_replacement"

    public static func fromWireName(_ raw: String) -> MirrorErasureTrigger? {
        MirrorErasureTrigger(
            rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        )
    }
}

public struct MirrorLocalVaultState: Equatable, Sendable {
    public let activeIdentity: MirrorIdentityDescriptor?
    public let peerIdentities: [String: MirrorIdentityDescriptor]
    public let customPartsById: [String: MirrorPartDefinition]
    public let installedPackIds: Set<String>
    public let giftSenderByPackId: [String: String]

    public init(
        activeIdentity: MirrorIdentityDescriptor? = nil,
        peerIdentities: [String: MirrorIdentityDescriptor] = [:],
        customPartsById: [String: MirrorPartDefinition] = [:],
        installedPackIds: Set<String> = [],
        giftSenderByPackId: [String: String] = [:]
    ) {
        self.activeIdentity = activeIdentity
        self.peerIdentities = peerIdentities
        self.customPartsById = customPartsById
        self.installedPackIds = installedPackIds
        self.giftSenderByPackId = giftSenderByPackId
    }
}

public struct MirrorErasureResult: Equatable, Sendable {
    public let trigger: MirrorErasureTrigger
    public let wipedVaultKinds: [String]
    public let wipedVaultKeys: [String]
    public let remainingState: MirrorLocalVaultState

    public init(
        trigger: MirrorErasureTrigger,
        wipedVaultKinds: [String],
        wipedVaultKeys: [String],
        remainingState: MirrorLocalVaultState
    ) {
        self.trigger = trigger
        self.wipedVaultKinds = wipedVaultKinds
        self.wipedVaultKeys = wipedVaultKeys
        self.remainingState = remainingState
    }
}
