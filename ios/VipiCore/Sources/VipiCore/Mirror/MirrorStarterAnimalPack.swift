import Foundation

/// Compiled v2 storybook-risograph starter humanoid-animal catalog (`< 40 KB` gzipped).
public enum MirrorStarterAnimalPack: Sendable {
    public static let defaultSkeleton: [MirrorBoneDefinition] = [
        MirrorBoneDefinition(boneId: "root", parentBoneId: nil, pivot: MirrorPoint(x: 128.0, y: 212.0)),
        MirrorBoneDefinition(boneId: "torso", parentBoneId: "root", pivot: MirrorPoint(x: 128.0, y: 184.0)),
        MirrorBoneDefinition(boneId: "tail", parentBoneId: "torso", pivot: MirrorPoint(x: 96.0, y: 194.0)),
        MirrorBoneDefinition(boneId: "wings", parentBoneId: "torso", pivot: MirrorPoint(x: 128.0, y: 168.0)),
        MirrorBoneDefinition(boneId: "arm_left", parentBoneId: "torso", pivot: MirrorPoint(x: 88.0, y: 172.0)),
        MirrorBoneDefinition(boneId: "prop_left", parentBoneId: "arm_left", pivot: MirrorPoint(x: 76.0, y: 160.0)),
        MirrorBoneDefinition(boneId: "arm_right", parentBoneId: "torso", pivot: MirrorPoint(x: 168.0, y: 172.0)),
        MirrorBoneDefinition(boneId: "prop_right", parentBoneId: "arm_right", pivot: MirrorPoint(x: 180.0, y: 160.0)),
        MirrorBoneDefinition(boneId: "head", parentBoneId: "torso", pivot: MirrorPoint(x: 128.0, y: 126.0)),
        MirrorBoneDefinition(boneId: "ear_left", parentBoneId: "head", pivot: MirrorPoint(x: 90.0, y: 74.0)),
        MirrorBoneDefinition(boneId: "ear_right", parentBoneId: "head", pivot: MirrorPoint(x: 166.0, y: 74.0)),
        MirrorBoneDefinition(boneId: "eyes", parentBoneId: "head", pivot: MirrorPoint(x: 128.0, y: 118.0)),
        MirrorBoneDefinition(boneId: "brows", parentBoneId: "head", pivot: MirrorPoint(x: 128.0, y: 104.0)),
        MirrorBoneDefinition(boneId: "nose_muzzle", parentBoneId: "head", pivot: MirrorPoint(x: 128.0, y: 132.0)),
        MirrorBoneDefinition(boneId: "mouth", parentBoneId: "head", pivot: MirrorPoint(x: 128.0, y: 146.0)),
        MirrorBoneDefinition(boneId: "glasses", parentBoneId: "head", pivot: MirrorPoint(x: 128.0, y: 118.0)),
        MirrorBoneDefinition(boneId: "headwear", parentBoneId: "head", pivot: MirrorPoint(x: 128.0, y: 74.0))
    ]

    public static let defaultClipMasks: [String: MirrorClipMaskDefinition] = [
        "crop_top_hair": MirrorClipMaskDefinition(
            maskId: "crop_top_hair",
            targetSlots: ["hair_front", "hair_back"],
            clipPathD: "M 40 76 Q 128 64 216 76 L 216 216 L 40 216 Z"
        ),
        "tuck_collar": MirrorClipMaskDefinition(
            maskId: "tuck_collar",
            targetSlots: ["hair_back"],
            clipPathD: "M 44 44 L 212 44 L 212 166 L 44 166 Z"
        )
    ]

    public static let catalog: MirrorCatalog = {
        var partsMap: [String: MirrorPartDefinition] = [:]
        for p in buildAllParts() { partsMap[p.partId] = p }
        var clipsMap: [String: MirrorAnimationClip] = [:]
        for c in MirrorStarterClips.buildAllClips() { clipsMap[c.clipId] = c }
        return MirrorCatalog(
            species: buildSpeciesProfiles(),
            parts: partsMap,
            clips: clipsMap,
            skeleton: defaultSkeleton,
            clipMasks: defaultClipMasks
        )
    }()

    public static func exportCanonicalJson() -> String {
        let cat = catalog
        var speciesObj: [String: CollabJsonValue] = [:]
        for (id, sp) in cat.species {
            speciesObj[id] = .object([
                "defaultParts": .object(sp.defaultParts.mapValues { .string($0) }),
                "defaultTints": .object(sp.defaultTints.mapValues { .string($0) }),
                "displayName": .string(sp.displayName),
                "speciesId": .string(sp.speciesId)
            ])
        }
        let partsArr = cat.parts.values
            .sorted { $0.partId < $1.partId }
            .map { MirrorPackCodec.partToJsonObj($0, includePartId: true) }
        let clipsArr = cat.clips.values
            .sorted { $0.clipId < $1.clipId }
            .map(MirrorPackCodec.clipToJsonObj)
        return CollabJsonValue.object([
            "clips": .array(clipsArr),
            "format": .string("vipi-mirror-starter-animal-catalog-v1"),
            "parts": .array(partsArr),
            "species": .object(speciesObj)
        ]).canonicalJSONString
    }

    public static func gzippedByteSize() -> Int {
        MirrorPackCodec.gzipBytes(exportCanonicalJson()).count
    }

    private static func buildSpeciesProfiles() -> [String: MirrorSpeciesProfile] {
        [
            "barn_owl": MirrorSpeciesProfile(
                speciesId: "barn_owl",
                displayName: "Barn Owl",
                defaultParts: ["bg_shape": "bg_guava_disc", "ears_front": "ears_owl_tufts", "eyebrows": "brows_curious_tilt", "eyes": "eyes_chill_round", "head": "head_barn_owl", "markings": "markings_owl_heart_disc", "mouth": "mouth_calm_rest", "nose_muzzle": "muzzle_owl_beak", "outfit_base": "kimono_collar", "torso": "torso_cozy_base", "wings": "wings_owl_folded"],
                defaultTints: ["accent_primary": "#6A3B54", "accent_secondary": "#ECC978", "bg": "slot:2", "eye": "#38222B", "fur_primary": "#C8A17A", "fur_secondary": "#FFF7EC", "inner_ear": "#E6D3C3", "line_ink": "#3B242D"]
            ),
            "calico_cat": MirrorSpeciesProfile(
                speciesId: "calico_cat",
                displayName: "Calico Cat",
                defaultParts: ["bg_shape": "bg_guava_disc", "ears_front": "ears_calico_cat", "eyebrows": "brows_soft_arc", "eyes": "eyes_warm_almond", "head": "head_calico_cat", "markings": "markings_calico_patches", "mouth": "mouth_cat_w", "nose_muzzle": "muzzle_cat_whiskers", "outfit_base": "sweater", "tail": "tail_cat_curl", "torso": "torso_cozy_base"],
                defaultTints: ["accent_primary": "#8A455A", "accent_secondary": "#F4D688", "bg": "slot:3", "eye": "#3C4F38", "fur_primary": "#FDF3E7", "fur_secondary": "#DA8052", "inner_ear": "#F1AEA0", "line_ink": "#3B242D"]
            ),
            "lop_rabbit": MirrorSpeciesProfile(
                speciesId: "lop_rabbit",
                displayName: "Lop Rabbit",
                defaultParts: ["bg_shape": "bg_guava_disc", "ears_front": "ears_lop_rabbit", "eyebrows": "brows_soft_arc", "eyes": "eyes_warm_almond", "head": "head_lop_rabbit", "markings": "markings_rabbit_blush", "mouth": "mouth_cat_w", "nose_muzzle": "muzzle_rabbit_nose", "outfit_base": "sweater", "tail": "tail_rabbit_puff", "torso": "torso_cozy_base"],
                defaultTints: ["accent_primary": "#8A455A", "accent_secondary": "#F4D688", "bg": "slot:3", "eye": "#4B352C", "fur_primary": "#EBD7C7", "fur_secondary": "#FFFDF7", "inner_ear": "#F2B3A6", "line_ink": "#3B242D"]
            ),
            "moon_bear": MirrorSpeciesProfile(
                speciesId: "moon_bear",
                displayName: "Moon Bear",
                defaultParts: ["bg_shape": "bg_guava_disc", "ears_back": "ears_moon_bear", "eyebrows": "brows_soft_arc", "eyes": "eyes_warm_almond", "head": "head_moon_bear", "markings": "markings_bear_crescent", "mouth": "mouth_warm_smile", "nose_muzzle": "muzzle_bear_round", "outfit_base": "hoodie", "tail": "tail_bear_pom", "torso": "torso_cozy_base"],
                defaultTints: ["accent_primary": "#873852", "accent_secondary": "#FFF4E9", "bg": "slot:1", "eye": "#352128", "fur_primary": "#534149", "fur_secondary": "#F3DB99", "inner_ear": "#C69386", "line_ink": "#3B242D"]
            ),
            "red_fox": MirrorSpeciesProfile(
                speciesId: "red_fox",
                displayName: "Red Fox",
                defaultParts: ["bg_shape": "bg_guava_disc", "ears_front": "ears_red_fox", "eyebrows": "brows_soft_arc", "eyes": "eyes_warm_almond", "hair_front": "hair_crown_tuft", "head": "head_red_fox", "markings": "markings_fox_cheeks", "mouth": "mouth_warm_smile", "nose_muzzle": "muzzle_fox_snout", "outfit_base": "sweater", "tail": "tail_fox_brush", "torso": "torso_cozy_base"],
                defaultTints: ["accent_primary": "#8A455A", "accent_secondary": "#F4D688", "bg": "slot:0", "eye": "#3A2229", "fur_primary": "#D86E42", "fur_secondary": "#FFF3E2", "inner_ear": "#F2B3A0", "line_ink": "#3B242D"]
            ),
            "shiba_inu": MirrorSpeciesProfile(
                speciesId: "shiba_inu",
                displayName: "Shiba Inu",
                defaultParts: ["bg_shape": "bg_guava_disc", "ears_front": "ears_shiba_inu", "eyebrows": "brows_shiba_dots", "eyes": "eyes_happy_arc", "head": "head_shiba_inu", "markings": "markings_shiba_urajiro", "mouth": "mouth_warm_smile", "nose_muzzle": "muzzle_shiba_snout", "outfit_base": "hoodie", "tail": "tail_shiba_donut", "torso": "torso_cozy_base"],
                defaultTints: ["accent_primary": "#7D4256", "accent_secondary": "#F4D688", "bg": "slot:0", "eye": "#3B242D", "fur_primary": "#DF9B57", "fur_secondary": "#FFF6E8", "inner_ear": "#F2B3A0", "line_ink": "#3B242D"]
            )
        ]
    }

    private static func buildAllParts() -> [MirrorPartDefinition] {
        buildPackGroup0() + buildPackGroup1() + buildPackGroup2() + buildPackGroup3() + buildPackGroup4() + buildPackGroup5() + buildPackGroup6()
            + MirrorStarterSpeciesArt.buildAllSpeciesArtParts()
    }

    private static func buildPackGroup0() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "aura_morning_halo",
                name: "Morning Halo Ring",
                slot: "aura_back",
                boneId: "root",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 128.0 38.0 C 175.5 38.0 214.0 76.5 214.0 124.0 C 214.0 171.5 175.5 210.0 128.0 210.0 C 80.5 210.0 42.0 171.5 42.0 124.0 C 42.0 76.5 80.5 38.0 128.0 38.0 Z", strokeRole: "accent_secondary:+0.10", strokeWidth: 1.5, opacity: 0.85, fillGradient: MirrorGradientSpec(kind: .radial, x0: 128, y0: 124, radius: 86, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_secondary:+0.35", opacity: 0.4), MirrorGradientStop(offset: 0.75, colorRef: "accent_secondary", opacity: 0.14), MirrorGradientStop(offset: 1, colorRef: "accent_secondary", opacity: 0)]))
                ]
            ),
            MirrorPartDefinition(
                partId: "beanie",
                name: "Knit Cuffed Beanie",
                slot: "headwear",
                boneId: "headwear",
                anchorPoint: MirrorPoint(x: 128, y: 68), clipMaskIds: ["crop_top_hair"],
                paths: [
                    MirrorVectorPrimitive(d: "M 84 82 C 85 52 106 42 128 42 C 150 42 171 52 172 82 Z", strokeRole: "line_ink", strokeWidth: 2.2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 94, y0: 42, x1: 162, y1: 80, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.26"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.20")]), shadow: MirrorShadowSpec(dx: 0, dy: 4.5, blur: 5.5, colorRef: "line_ink", opacity: 0.22)),
                    MirrorVectorPrimitive(d: "M 79 88 C 102 76 154 76 177 88 C 179 79 177 72 173 69 C 150 58 106 58 83 69 C 79 72 77 79 79 88 Z", strokeRole: "line_ink", strokeWidth: 2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 80, y0: 62, x1: 176, y1: 88, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_secondary:+0.24"), MirrorGradientStop(offset: 0.55, colorRef: "accent_secondary"), MirrorGradientStop(offset: 1, colorRef: "accent_secondary:-0.16")])),
                    MirrorVectorPrimitive(d: "M 96 67 L 95 79 M 112 63 L 112 76 M 128 62 L 128 75 M 144 63 L 144 76 M 160 67 L 161 79", strokeRole: "line_ink", strokeWidth: 1.25, opacity: 0.42),
                    MirrorVectorPrimitive(d: "M 128.0 30.4 C 132.9 30.4 136.8 33.8 136.8 38.0 C 136.8 42.2 132.9 45.6 128.0 45.6 C 123.1 45.6 119.2 42.2 119.2 38.0 C 119.2 33.8 123.1 30.4 128.0 30.4 Z", strokeRole: "line_ink", strokeWidth: 2, fillGradient: MirrorGradientSpec(kind: .radial, x0: 125, y0: 35, radius: 10, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_secondary:+0.32"), MirrorGradientStop(offset: 1, colorRef: "accent_secondary:-0.16")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "beret",
                name: "Autumn Guava Beret",
                slot: "headwear",
                boneId: "headwear",
                anchorPoint: MirrorPoint(x: 128, y: 68), clipMaskIds: ["crop_top_hair"],
                paths: [
                    MirrorVectorPrimitive(d: "M 92 78 C 88 53 116 44 148 49 C 168 53 174 68 164 78 C 142 69 114 69 92 78 Z", strokeRole: "line_ink", strokeWidth: 2.2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 96, y0: 46, x1: 166, y1: 78, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.32"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.20")]), shadow: MirrorShadowSpec(dx: 0, dy: 4.5, blur: 5.5, colorRef: "line_ink", opacity: 0.24)),
                    MirrorVectorPrimitive(d: "M 98 71 C 118 65 142 65 160 72", strokeRole: "accent_primary:-0.26", strokeWidth: 1.5, opacity: 0.62),
                    MirrorVectorPrimitive(d: "M 106 54 C 122 49 140 50 152 55", strokeRole: "accent_primary:+0.46", strokeWidth: 1.9, opacity: 0.56),
                    MirrorVectorPrimitive(d: "M 129 46 Q 134 38 140 40", strokeRole: "line_ink", strokeWidth: 2.4)
                ]
            ),
            MirrorPartDefinition(
                partId: "bg_guava_disc",
                name: "Guava Watercolor Disc",
                slot: "bg_shape",
                boneId: "root",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 128.0 28.0 C 183.2 28.0 228.0 72.8 228.0 128.0 C 228.0 183.2 183.2 228.0 128.0 228.0 C 72.8 228.0 28.0 183.2 28.0 128.0 C 28.0 72.8 72.8 28.0 128.0 28.0 Z", strokeRole: "bg:-0.18", strokeWidth: 1.4, fillGradient: MirrorGradientSpec(kind: .radial, x0: 128, y0: 118, radius: 120, stops: [MirrorGradientStop(offset: 0, colorRef: "bg:+0.28"), MirrorGradientStop(offset: 0.65, colorRef: "bg"), MirrorGradientStop(offset: 1, colorRef: "bg:-0.08")])),
                    MirrorVectorPrimitive(d: "M 84.0 44.0 C 112.7 44.0 136.0 63.7 136.0 88.0 C 136.0 112.3 112.7 132.0 84.0 132.0 C 55.3 132.0 32.0 112.3 32.0 88.0 C 32.0 63.7 55.3 44.0 84.0 44.0 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 84, y0: 88, radius: 52, stops: [MirrorGradientStop(offset: 0, colorRef: "bg:+0.46", opacity: 0.34), MirrorGradientStop(offset: 1, colorRef: "bg:+0.20", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 172.0 58.0 C 197.4 58.0 218.0 75.0 218.0 96.0 C 218.0 117.0 197.4 134.0 172.0 134.0 C 146.6 134.0 126.0 117.0 126.0 96.0 C 126.0 75.0 146.6 58.0 172.0 58.0 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 172, y0: 96, radius: 46, stops: [MirrorGradientStop(offset: 0, colorRef: "bg:-0.14", opacity: 0.22), MirrorGradientStop(offset: 1, colorRef: "bg:-0.14", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 156.0 132.0 C 185.8 132.0 210.0 150.8 210.0 174.0 C 210.0 197.2 185.8 216.0 156.0 216.0 C 126.2 216.0 102.0 197.2 102.0 174.0 C 102.0 150.8 126.2 132.0 156.0 132.0 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 156, y0: 174, radius: 54, stops: [MirrorGradientStop(offset: 0, colorRef: "bg:-0.18", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "bg:-0.18", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 86.0 134.0 C 110.3 134.0 130.0 150.1 130.0 170.0 C 130.0 189.9 110.3 206.0 86.0 206.0 C 61.7 206.0 42.0 189.9 42.0 170.0 C 42.0 150.1 61.7 134.0 86.0 134.0 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 86, y0: 170, radius: 44, stops: [MirrorGradientStop(offset: 0, colorRef: "bg:+0.32", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "bg:+0.10", opacity: 0)]))
                ]
            ),
            MirrorPartDefinition(
                partId: "crescent_moon",
                name: "Sleepy Crescent Moon Charm",
                slot: "prop_hand",
                boneId: "prop_left",
                anchorPoint: MirrorPoint(x: 64, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 64.0 102.0 C 78.4 102.0 90.0 113.6 90.0 128.0 C 90.0 142.4 78.4 154.0 64.0 154.0 C 49.6 154.0 38.0 142.4 38.0 128.0 C 38.0 113.6 49.6 102.0 64.0 102.0 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 64, y0: 128, radius: 26, stops: [MirrorGradientStop(offset: 0, colorRef: "#FFE9A8", opacity: 0.48), MirrorGradientStop(offset: 1, colorRef: "#FFE9A8", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 68 109 C 47 112 43 136 60 146 C 68 150 75 147 79 142 C 64 143 57 126 68 109 Z", strokeRole: "line_ink", strokeWidth: 1.9, fillGradient: MirrorGradientSpec(kind: .linear, x0: 48, y0: 110, x1: 76, y1: 146, stops: [MirrorGradientStop(offset: 0, colorRef: "#FFF9DC"), MirrorGradientStop(offset: 0.55, colorRef: "accent_secondary"), MirrorGradientStop(offset: 1, colorRef: "#E5B454")]))
                ]
            )
        ]
    }

    private static func buildPackGroup1() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "fx_music_notes",
                name: "Floating Vinyl Notes",
                slot: "fx_overlay",
                boneId: "root",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 192 78 L 192 104 M 192 78 L 208 72 L 208 98", strokeRole: "accent_primary", strokeWidth: 2.4),
                    MirrorVectorPrimitive(d: "M 187.5 100.6 C 190.0 100.6 192.0 102.1 192.0 104.0 C 192.0 105.9 190.0 107.4 187.5 107.4 C 185.0 107.4 183.0 105.9 183.0 104.0 C 183.0 102.1 185.0 100.6 187.5 100.6 Z M 203.5 94.6 C 206.0 94.6 208.0 96.1 208.0 98.0 C 208.0 99.9 206.0 101.4 203.5 101.4 C 201.0 101.4 199.0 99.9 199.0 98.0 C 199.0 96.1 201.0 94.6 203.5 94.6 Z", fillRole: "accent_primary")
                ]
            ),
            MirrorPartDefinition(
                partId: "fx_rain_drops",
                name: "Gentle Rain Drops",
                slot: "fx_overlay",
                boneId: "root",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 176 74 L 170 86 M 194 92 L 188 104 M 168 112 L 163 122 M 58 110 L 52 122 M 186 128 L 181 138", strokeRole: "#6A8F9B", strokeWidth: 2.1, opacity: 0.72)
                ]
            ),
            MirrorPartDefinition(
                partId: "fx_sleepy_zzz",
                name: "Sleepy Twilight Zzz",
                slot: "fx_overlay",
                boneId: "root",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 176 72 L 188 72 L 176 84 L 188 84 M 194 56 L 203 56 L 194 65 L 203 65", strokeRole: "accent_primary", strokeWidth: 2.2, opacity: 0.85)
                ]
            ),
            MirrorPartDefinition(
                partId: "fx_sparkles_joy",
                name: "Storybook Joy Sparkles",
                slot: "fx_overlay",
                boneId: "root",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 62 76 L 65 84 L 73 87 L 65 90 L 62 98 L 59 90 L 51 87 L 59 84 Z M 196 86 L 198.5 92.5 L 205 95 L 198.5 97.5 L 196 104 L 193.5 97.5 L 187 95 L 193.5 92.5 Z M 184 58 L 186 63 L 191 65 L 186 67 L 184 72 L 182 67 L 177 65 L 182 63 Z", fillRole: "accent_secondary", strokeRole: "line_ink", strokeWidth: 1.3)
                ]
            ),
            MirrorPartDefinition(
                partId: "fx_steam_curls",
                name: "Warm Steam Wisps",
                slot: "fx_overlay",
                boneId: "root",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 192 108 Q 198 96 191 86 Q 186 78 193 70 M 204 116 Q 210 104 203 94 Q 198 86 204 78", strokeRole: "#FFFDF8", strokeWidth: 2.3, opacity: 0.88)
                ]
            )
        ]
    }

    private static func buildPackGroup2() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "glasses_round_wire",
                name: "Round Wire Glasses",
                slot: "glasses",
                boneId: "glasses",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 103.0 105.6 C 112.1 105.6 119.4 112.9 119.4 122.0 C 119.4 131.1 112.1 138.4 103.0 138.4 C 93.9 138.4 86.6 131.1 86.6 122.0 C 86.6 112.9 93.9 105.6 103.0 105.6 Z", strokeRole: "#4D3028", strokeWidth: 1.9, fillGradient: MirrorGradientSpec(kind: .radial, x0: 97, y0: 115, radius: 20, stops: [MirrorGradientStop(offset: 0, colorRef: "#FFFFFF", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#FFF3E2", opacity: 0.03)]), shadow: MirrorShadowSpec(dx: 0, dy: 1.8, blur: 2.2, colorRef: "line_ink", opacity: 0.14)),
                    MirrorVectorPrimitive(d: "M 153.0 105.6 C 162.1 105.6 169.4 112.9 169.4 122.0 C 169.4 131.1 162.1 138.4 153.0 138.4 C 143.9 138.4 136.6 131.1 136.6 122.0 C 136.6 112.9 143.9 105.6 153.0 105.6 Z", strokeRole: "#4D3028", strokeWidth: 1.9, fillGradient: MirrorGradientSpec(kind: .radial, x0: 147, y0: 115, radius: 20, stops: [MirrorGradientStop(offset: 0, colorRef: "#FFFFFF", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#FFF3E2", opacity: 0.03)]), shadow: MirrorShadowSpec(dx: 0, dy: 1.8, blur: 2.2, colorRef: "line_ink", opacity: 0.14)),
                    MirrorVectorPrimitive(d: "M 119.5 121 Q 128 117 136.5 121 M 86.5 119 L 76 115 M 169.5 119 L 180 115", strokeRole: "#4D3028", strokeWidth: 1.9),
                    MirrorVectorPrimitive(d: "M 92 113 Q 97 109 102 110 M 142 113 Q 147 109 152 110", strokeRole: "#FFFFFF", strokeWidth: 1.3, opacity: 0.58)
                ]
            ),
            MirrorPartDefinition(
                partId: "glasses_sun_shades",
                name: "Guava Sun Shades",
                slot: "glasses",
                boneId: "glasses",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 84 117 C 84 111 116 111 118 117 C 120 128 115 138 101 138 C 88 138 84 129 84 117 Z", strokeRole: "accent_secondary", strokeWidth: 1.9, opacity: 0.94, fillGradient: MirrorGradientSpec(kind: .linear, x0: 86, y0: 112, x1: 116, y1: 138, stops: [MirrorGradientStop(offset: 0, colorRef: "line_ink:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "line_ink"), MirrorGradientStop(offset: 1, colorRef: "line_ink:-0.18")]), shadow: MirrorShadowSpec(dx: 0, dy: 2.5, blur: 3, colorRef: "line_ink", opacity: 0.22)),
                    MirrorVectorPrimitive(d: "M 138 117 C 140 111 172 111 172 117 C 172 129 168 138 155 138 C 141 138 136 128 138 117 Z", strokeRole: "accent_secondary", strokeWidth: 1.9, opacity: 0.94, fillGradient: MirrorGradientSpec(kind: .linear, x0: 140, y0: 112, x1: 170, y1: 138, stops: [MirrorGradientStop(offset: 0, colorRef: "line_ink:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "line_ink"), MirrorGradientStop(offset: 1, colorRef: "line_ink:-0.18")]), shadow: MirrorShadowSpec(dx: 0, dy: 2.5, blur: 3, colorRef: "line_ink", opacity: 0.22)),
                    MirrorVectorPrimitive(d: "M 118 119 Q 128 116 138 119", strokeRole: "accent_secondary", strokeWidth: 2),
                    MirrorVectorPrimitive(d: "M 90 120 L 100 133 M 96 118 L 104 129 M 144 120 L 154 133 M 150 118 L 158 129", strokeRole: "#FFF6E8", strokeWidth: 1.4, opacity: 0.34)
                ]
            ),
            MirrorPartDefinition(
                partId: "headphones",
                name: "Over-Ear Studio Headphones",
                slot: "prop_hand",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 118),
                paths: [
                    MirrorVectorPrimitive(d: "M 68 118 C 64 62 94 46 128 46 C 162 46 192 62 188 118", strokeRole: "line_ink", strokeWidth: 7.2),
                    MirrorVectorPrimitive(d: "M 68 118 C 64 62 94 46 128 46 C 162 46 192 62 188 118", strokeRole: "accent_primary:+0.14", strokeWidth: 3.8),
                    MirrorVectorPrimitive(d: "M 68 106 C 74 106 78 111 78 118 L 78 134 C 78 141 74 146 68 146 C 62 146 58 141 58 134 L 58 118 C 58 111 62 106 68 106 Z", strokeRole: "line_ink", strokeWidth: 2.2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 58, y0: 106, x1: 78, y1: 146, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.26"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.20")]), shadow: MirrorShadowSpec(dx: 2, dy: 3, blur: 4, colorRef: "line_ink", opacity: 0.22)),
                    MirrorVectorPrimitive(d: "M 188 106 C 194 106 198 111 198 118 L 198 134 C 198 141 194 146 188 146 C 182 146 178 141 178 134 L 178 118 C 178 111 182 106 188 106 Z", strokeRole: "line_ink", strokeWidth: 2.2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 178, y0: 106, x1: 198, y1: 146, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.26"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.20")]), shadow: MirrorShadowSpec(dx: -2, dy: 3, blur: 4, colorRef: "line_ink", opacity: 0.22))
                ]
            ),
            MirrorPartDefinition(
                partId: "hijab",
                name: "Soft Draped Hijab",
                slot: "headwear",
                boneId: "headwear",
                anchorPoint: MirrorPoint(x: 128, y: 96), clipMaskIds: ["crop_top_hair", "tuck_collar"],
                paths: [
                    MirrorVectorPrimitive(d: "M 128 46 C 186 46 206 78 197 146 C 191 180 166 194 128 194 C 90 194 65 180 59 146 C 50 78 70 46 128 46 M 128 80 C 98 80 82 102 84 132 C 86 154 104 166 128 166 C 152 166 170 154 172 132 C 174 102 158 80 128 80 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillRule: .evenodd, fillGradient: MirrorGradientSpec(kind: .linear, x0: 72, y0: 48, x1: 188, y1: 192, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.18")]), shadow: MirrorShadowSpec(dx: 0, dy: 3, blur: 4.5, colorRef: "line_ink", opacity: 0.16)),
                    MirrorVectorPrimitive(d: "M 70 156 Q 128 182 186 156 M 78 168 Q 128 190 178 168", strokeRole: "accent_secondary", strokeWidth: 1.8, opacity: 0.72),
                    MirrorVectorPrimitive(d: "M 86 64 C 108 52 146 51 168 62", strokeRole: "accent_primary:+0.42", strokeWidth: 2, opacity: 0.45)
                ]
            ),
            MirrorPartDefinition(
                partId: "hoodie",
                name: "Relaxed Drawstring Hoodie",
                slot: "outfit_base",
                boneId: "torso",
                anchorPoint: MirrorPoint(x: 128, y: 128), clipMaskIds: ["tuck_collar"],
                paths: [
                    MirrorVectorPrimitive(d: "M 74 209 C 77 170 96 158 128 158 C 160 158 179 170 182 209 C 166 221 147 227 128 227 C 109 227 90 221 74 209 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 96, y0: 158, x1: 166, y1: 224, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.20"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.18")])),
                    MirrorVectorPrimitive(d: "M 94 164 C 102 178 120 182 128 175 C 136 182 154 178 162 164 C 154 160 102 160 94 164 Z", strokeRole: "line_ink", strokeWidth: 1.8, fillGradient: MirrorGradientSpec(kind: .linear, x0: 98, y0: 160, x1: 158, y1: 180, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.26"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.12")])),
                    MirrorVectorPrimitive(d: "M 116 174 C 115 184 115 194 116 202 M 140 174 C 141 184 141 194 140 202", strokeRole: "accent_secondary", strokeWidth: 2.4),
                    MirrorVectorPrimitive(d: "M 116.0 200.4 C 117.3 200.4 118.3 201.6 118.3 203.0 C 118.3 204.4 117.3 205.6 116.0 205.6 C 114.7 205.6 113.7 204.4 113.7 203.0 C 113.7 201.6 114.7 200.4 116.0 200.4 Z M 140.0 200.4 C 141.3 200.4 142.3 201.6 142.3 203.0 C 142.3 204.4 141.3 205.6 140.0 205.6 C 138.7 205.6 137.7 204.4 137.7 203.0 C 137.7 201.6 138.7 200.4 140.0 200.4 Z", fillRole: "accent_secondary", strokeRole: "line_ink", strokeWidth: 1.2),
                    MirrorVectorPrimitive(d: "M 98 182 Q 100 198 98 214 M 158 182 Q 156 198 158 214", strokeRole: "accent_primary:-0.26", strokeWidth: 1.4, opacity: 0.48)
                ]
            )
        ]
    }

    private static func buildPackGroup3() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "kimono_collar",
                name: "Layered Kimono Wrap Collar",
                slot: "outfit_base",
                boneId: "torso",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 76 210 C 78 172 96 160 128 160 C 160 160 178 172 180 210 C 165 221 147 227 128 227 C 109 227 91 221 76 210 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 98, y0: 160, x1: 168, y1: 224, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.18"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.20")])),
                    MirrorVectorPrimitive(d: "M 102 162 L 136 226 L 146 224 L 114 162 Z", strokeRole: "line_ink", strokeWidth: 1.6, fillGradient: MirrorGradientSpec(kind: .linear, x0: 102, y0: 162, x1: 146, y1: 226, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_secondary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "accent_secondary"), MirrorGradientStop(offset: 1, colorRef: "accent_secondary:-0.12")])),
                    MirrorVectorPrimitive(d: "M 154 162 L 122 204 L 115 198 L 144 162 Z", strokeRole: "line_ink", strokeWidth: 1.6, fillGradient: MirrorGradientSpec(kind: .linear, x0: 154, y0: 162, x1: 118, y1: 202, stops: [MirrorGradientStop(offset: 0, colorRef: "#FFF7EC"), MirrorGradientStop(offset: 1, colorRef: "accent_secondary:+0.15")])),
                    MirrorVectorPrimitive(d: "M 96 178 Q 92 196 90 214 M 160 178 Q 164 196 166 214", strokeRole: "accent_primary:-0.28", strokeWidth: 1.5, opacity: 0.55)
                ]
            ),
            MirrorPartDefinition(
                partId: "lantern",
                name: "Warm Twilight Paper Lantern",
                slot: "prop_hand",
                boneId: "prop_right",
                anchorPoint: MirrorPoint(x: 186, y: 160),
                paths: [
                    MirrorVectorPrimitive(d: "M 186.0 128.0 C 203.7 128.0 218.0 142.3 218.0 160.0 C 218.0 177.7 203.7 192.0 186.0 192.0 C 168.3 192.0 154.0 177.7 154.0 160.0 C 154.0 142.3 168.3 128.0 186.0 128.0 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 186, y0: 160, radius: 32, stops: [MirrorGradientStop(offset: 0, colorRef: "#FFE29A", opacity: 0.56), MirrorGradientStop(offset: 0.55, colorRef: "#F9B86B", opacity: 0.22), MirrorGradientStop(offset: 1, colorRef: "#F9B86B", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 186 142 C 203 142 205 174 186 178 C 167 174 169 142 186 142 Z", strokeRole: "line_ink", strokeWidth: 2, fillGradient: MirrorGradientSpec(kind: .radial, x0: 182, y0: 156, radius: 20, stops: [MirrorGradientStop(offset: 0, colorRef: "#FFF9E0"), MirrorGradientStop(offset: 0.55, colorRef: "accent_secondary"), MirrorGradientStop(offset: 1, colorRef: "#D97F43")])),
                    MirrorVectorPrimitive(d: "M 186 128 L 186 142 M 178 142 L 194 142 M 179 178 L 193 178 M 186 178 L 186 188", strokeRole: "line_ink", strokeWidth: 2.2),
                    MirrorVectorPrimitive(d: "M 171 154 Q 186 159 201 154 M 171 165 Q 186 170 201 165", strokeRole: "accent_primary", strokeWidth: 1.3, opacity: 0.55)
                ]
            ),
            MirrorPartDefinition(
                partId: "matcha_cup",
                name: "Steaming Ceramic Matcha Cup",
                slot: "prop_hand",
                boneId: "prop_right",
                anchorPoint: MirrorPoint(x: 166, y: 174),
                paths: [
                    MirrorVectorPrimitive(d: "M 140 166 L 174 166 C 174 186 168 198 157 198 C 146 198 140 186 140 166 Z", strokeRole: "line_ink", strokeWidth: 2.1, fillGradient: MirrorGradientSpec(kind: .linear, x0: 140, y0: 166, x1: 174, y1: 198, stops: [MirrorGradientStop(offset: 0, colorRef: "#FFF8EE"), MirrorGradientStop(offset: 0.55, colorRef: "#E6D2C0"), MirrorGradientStop(offset: 1, colorRef: "#C9A994")]), shadow: MirrorShadowSpec(dx: 1, dy: 4, blur: 5, colorRef: "line_ink", opacity: 0.22)),
                    MirrorVectorPrimitive(d: "M 173 172 C 184 171 184 188 172 188", strokeRole: "line_ink", strokeWidth: 2.5),
                    MirrorVectorPrimitive(d: "M 142 176 Q 157 181 172 176 L 171 184 Q 157 188 143 184 Z", fillRole: "accent_primary", opacity: 0.84),
                    MirrorVectorPrimitive(d: "M 157.0 161.8 C 166.1 161.8 173.5 163.7 173.5 166.0 C 173.5 168.3 166.1 170.2 157.0 170.2 C 147.9 170.2 140.5 168.3 140.5 166.0 C 140.5 163.7 147.9 161.8 157.0 161.8 Z", strokeRole: "line_ink", strokeWidth: 1.6, fillGradient: MirrorGradientSpec(kind: .linear, x0: 142, y0: 164, x1: 172, y1: 168, stops: [MirrorGradientStop(offset: 0, colorRef: "#7C9B6B"), MirrorGradientStop(offset: 1, colorRef: "#527046")])),
                    MirrorVectorPrimitive(d: "M 138.0 173.5 C 142.0 173.5 145.2 176.0 145.2 179.0 C 145.2 182.0 142.0 184.5 138.0 184.5 C 134.0 184.5 130.8 182.0 130.8 179.0 C 130.8 176.0 134.0 173.5 138.0 173.5 Z", strokeRole: "line_ink", strokeWidth: 1.8, fillGradient: MirrorGradientSpec(kind: .radial, x0: 136, y0: 177, radius: 8, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.20"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")])),
                    MirrorVectorPrimitive(d: "M 175.5 176.0 C 178.9 176.0 181.7 178.2 181.7 181.0 C 181.7 183.8 178.9 186.0 175.5 186.0 C 172.1 186.0 169.3 183.8 169.3 181.0 C 169.3 178.2 172.1 176.0 175.5 176.0 Z", strokeRole: "line_ink", strokeWidth: 1.7, fillGradient: MirrorGradientSpec(kind: .radial, x0: 174, y0: 179, radius: 7, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.20"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")])),
                    MirrorVectorPrimitive(d: "M 152 158 Q 147 148 154 139 M 162 158 Q 167 148 160 140", strokeRole: "#FFFDF8", strokeWidth: 2, opacity: 0.78)
                ]
            ),
            MirrorPartDefinition(
                partId: "open_book",
                name: "Storybook Hardcover",
                slot: "prop_hand",
                boneId: "torso",
                anchorPoint: MirrorPoint(x: 128, y: 192),
                paths: [
                    MirrorVectorPrimitive(d: "M 86 178 Q 108 171 128 178 Q 148 171 170 178 L 166 210 Q 146 204 128 212 Q 110 204 90 210 Z", strokeRole: "line_ink", strokeWidth: 2.1, fillGradient: MirrorGradientSpec(kind: .linear, x0: 86, y0: 174, x1: 170, y1: 210, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.20")]), shadow: MirrorShadowSpec(dx: 0, dy: 4, blur: 5, colorRef: "line_ink", opacity: 0.24)),
                    MirrorVectorPrimitive(d: "M 91 176 Q 110 170 128 178 L 128 206 Q 110 199 94 205 Z", strokeRole: "line_ink", strokeWidth: 1.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 91, y0: 174, x1: 128, y1: 206, stops: [MirrorGradientStop(offset: 0, colorRef: "#FFFDF8"), MirrorGradientStop(offset: 1, colorRef: "#EFE3D0")])),
                    MirrorVectorPrimitive(d: "M 128 178 Q 146 170 165 176 L 162 205 Q 146 199 128 206 Z", strokeRole: "line_ink", strokeWidth: 1.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 128, y0: 174, x1: 165, y1: 206, stops: [MirrorGradientStop(offset: 0, colorRef: "#EFE3D0"), MirrorGradientStop(offset: 1, colorRef: "#FFFDF8")])),
                    MirrorVectorPrimitive(d: "M 98 184 Q 110 180 121 185 M 99 191 Q 110 187 121 192 M 135 185 Q 146 180 158 184 M 135 192 Q 146 187 157 191", strokeRole: "line_ink", strokeWidth: 1.1, opacity: 0.4),
                    MirrorVectorPrimitive(d: "M 92.0 188.5 C 95.9 188.5 99.0 191.0 99.0 194.0 C 99.0 197.0 95.9 199.5 92.0 199.5 C 88.1 199.5 85.0 197.0 85.0 194.0 C 85.0 191.0 88.1 188.5 92.0 188.5 Z", strokeRole: "line_ink", strokeWidth: 1.7, fillGradient: MirrorGradientSpec(kind: .radial, x0: 90, y0: 192, radius: 8, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.18"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")])),
                    MirrorVectorPrimitive(d: "M 164.0 188.5 C 167.9 188.5 171.0 191.0 171.0 194.0 C 171.0 197.0 167.9 199.5 164.0 199.5 C 160.1 199.5 157.0 197.0 157.0 194.0 C 157.0 191.0 160.1 188.5 164.0 188.5 Z", strokeRole: "line_ink", strokeWidth: 1.7, fillGradient: MirrorGradientSpec(kind: .radial, x0: 162, y0: 192, radius: 8, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.18"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "ramen_bowl",
                name: "Steaming Ramen Bowl",
                slot: "prop_hand",
                boneId: "prop_right",
                anchorPoint: MirrorPoint(x: 138, y: 186),
                paths: [
                    MirrorVectorPrimitive(d: "M 118 178 L 176 178 C 176 202 165 212 147 212 C 129 212 118 202 118 178 Z", strokeRole: "line_ink", strokeWidth: 2.1, fillGradient: MirrorGradientSpec(kind: .linear, x0: 118, y0: 178, x1: 176, y1: 212, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.20"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.22")]), shadow: MirrorShadowSpec(dx: 0, dy: 4, blur: 5, colorRef: "line_ink", opacity: 0.22)),
                    MirrorVectorPrimitive(d: "M 147.0 171.5 C 162.5 171.5 175.0 174.4 175.0 178.0 C 175.0 181.6 162.5 184.5 147.0 184.5 C 131.5 184.5 119.0 181.6 119.0 178.0 C 119.0 174.4 131.5 171.5 147.0 171.5 Z", strokeRole: "line_ink", strokeWidth: 1.8, fillGradient: MirrorGradientSpec(kind: .linear, x0: 122, y0: 174, x1: 172, y1: 182, stops: [MirrorGradientStop(offset: 0, colorRef: "#F9DFA0"), MirrorGradientStop(offset: 1, colorRef: "#D98E45")])),
                    MirrorVectorPrimitive(d: "M 132 178 Q 140 172 148 178 Q 156 172 164 178", strokeRole: "#FFF4D0", strokeWidth: 2.1),
                    MirrorVectorPrimitive(d: "M 150 172 L 184 156 M 156 175 L 187 162", strokeRole: "#7A4E36", strokeWidth: 2.1),
                    MirrorVectorPrimitive(d: "M 140 169 Q 137 162 141 156 M 152 167 Q 155 160 151 154", strokeRole: "#FFFDF8", strokeWidth: 1.9, opacity: 0.72),
                    MirrorVectorPrimitive(d: "M 119.0 186.5 C 123.0 186.5 126.2 189.0 126.2 192.0 C 126.2 195.0 123.0 197.5 119.0 197.5 C 115.0 197.5 111.8 195.0 111.8 192.0 C 111.8 189.0 115.0 186.5 119.0 186.5 Z", strokeRole: "line_ink", strokeWidth: 1.7, fillGradient: MirrorGradientSpec(kind: .radial, x0: 117, y0: 190, radius: 8, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.20"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")]))
                ]
            )
        ]
    }

    private static func buildPackGroup4() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "scarf_coat",
                name: "Wool Coat & Knit Scarf",
                slot: "outfit_base",
                boneId: "torso",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 76 210 C 78 172 96 160 128 160 C 160 160 178 172 180 210 C 165 221 147 227 128 227 C 109 227 91 221 76 210 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 98, y0: 160, x1: 166, y1: 226, stops: [MirrorGradientStop(offset: 0, colorRef: "#5E5A5E"), MirrorGradientStop(offset: 1, colorRef: "#3B373D")])),
                    MirrorVectorPrimitive(d: "M 92 162 C 110 170 146 170 164 162 C 166 178 150 186 128 186 C 106 186 90 178 92 162 Z", strokeRole: "line_ink", strokeWidth: 2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 92, y0: 162, x1: 164, y1: 186, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.20"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.16")]), shadow: MirrorShadowSpec(dx: 0, dy: 3.5, blur: 4.5, colorRef: "line_ink", opacity: 0.22)),
                    MirrorVectorPrimitive(d: "M 134 180 L 154 176 L 160 216 L 140 218 Z", strokeRole: "line_ink", strokeWidth: 1.9, fillGradient: MirrorGradientSpec(kind: .linear, x0: 134, y0: 176, x1: 160, y1: 218, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.14"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.18")])),
                    MirrorVectorPrimitive(d: "M 104 166 L 102 180 M 118 169 L 118 184 M 132 169 L 132 184 M 148 166 L 150 180 M 138 194 L 156 192 M 139 204 L 158 202", strokeRole: "accent_secondary", strokeWidth: 2, opacity: 0.72)
                ]
            ),
            MirrorPartDefinition(
                partId: "sunhat",
                name: "Woven Brim Sunhat",
                slot: "headwear",
                boneId: "headwear",
                anchorPoint: MirrorPoint(x: 128, y: 68), clipMaskIds: ["crop_top_hair"],
                paths: [
                    MirrorVectorPrimitive(d: "M 48 84 Q 128 63 208 84 Q 128 100 48 84 Z", strokeRole: "line_ink", strokeWidth: 2.2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 54, y0: 70, x1: 200, y1: 96, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_secondary:+0.26"), MirrorGradientStop(offset: 0.55, colorRef: "accent_secondary"), MirrorGradientStop(offset: 1, colorRef: "accent_secondary:-0.20")]), shadow: MirrorShadowSpec(dx: 0, dy: 5, blur: 6, colorRef: "line_ink", opacity: 0.24)),
                    MirrorVectorPrimitive(d: "M 86 77 C 88 50 108 44 128 44 C 148 44 168 50 170 77 Z", strokeRole: "line_ink", strokeWidth: 2.2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 92, y0: 44, x1: 164, y1: 76, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_secondary:+0.30"), MirrorGradientStop(offset: 0.55, colorRef: "accent_secondary"), MirrorGradientStop(offset: 1, colorRef: "accent_secondary:-0.16")])),
                    MirrorVectorPrimitive(d: "M 86 77 Q 128 69 170 77 L 169 68 Q 128 60 87 68 Z", strokeRole: "line_ink", strokeWidth: 1.8, fillGradient: MirrorGradientSpec(kind: .linear, x0: 86, y0: 64, x1: 170, y1: 76, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.18")])),
                    MirrorVectorPrimitive(d: "M 72 82 Q 128 73 184 82", strokeRole: "accent_secondary:-0.28", strokeWidth: 1.1, opacity: 0.55)
                ]
            ),
            MirrorPartDefinition(
                partId: "sweater",
                name: "Ribbed Cozy Sweater",
                slot: "outfit_base",
                boneId: "torso",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 76 210 C 78 172 96 160 128 160 C 160 160 178 172 180 210 C 165 221 147 227 128 227 C 109 227 91 221 76 210 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 98, y0: 158, x1: 168, y1: 226, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.20")])),
                    MirrorVectorPrimitive(d: "M 100 162 Q 128 179 156 162 C 153 175 141 182 128 182 C 115 182 103 175 100 162 Z", strokeRole: "line_ink", strokeWidth: 1.8, fillGradient: MirrorGradientSpec(kind: .linear, x0: 102, y0: 162, x1: 154, y1: 180, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.30"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.06")]), shadow: MirrorShadowSpec(dx: 0, dy: 2.5, blur: 3.5, colorRef: "line_ink", opacity: 0.16)),
                    MirrorVectorPrimitive(d: "M 96 172 C 92 186 90 202 89 216 M 160 172 C 164 186 166 202 167 216", strokeRole: "line_ink", strokeWidth: 1.6, opacity: 0.42),
                    MirrorVectorPrimitive(d: "M 104 184 L 103 221 M 116 186 L 116 224 M 128 187 L 128 225 M 140 186 L 140 224 M 152 184 L 153 221", strokeRole: "accent_primary:-0.24", strokeWidth: 1.25, opacity: 0.4),
                    MirrorVectorPrimitive(d: "M 108 168 L 107 176 M 118 172 L 118 180 M 128 173 L 128 181 M 138 172 L 138 180 M 148 168 L 149 176", strokeRole: "accent_primary:-0.28", strokeWidth: 1.25, opacity: 0.46),
                    MirrorVectorPrimitive(d: "M 84 205 Q 128 218 172 205", strokeRole: "accent_primary:-0.24", strokeWidth: 1.3, opacity: 0.35)
                ]
            ),
            MirrorPartDefinition(
                partId: "tail_bear_pom",
                name: "Moon Bear Round Tail",
                slot: "tail",
                boneId: "tail",
                anchorPoint: MirrorPoint(x: 96, y: 194),
                paths: [
                    MirrorVectorPrimitive(d: "M 78.0 167.0 C 85.2 167.0 91.0 172.4 91.0 179.0 C 91.0 185.6 85.2 191.0 78.0 191.0 C 70.8 191.0 65.0 185.6 65.0 179.0 C 65.0 172.4 70.8 167.0 78.0 167.0 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillGradient: MirrorGradientSpec(kind: .radial, x0: 74, y0: 174, radius: 15, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.24"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "tail_cat_curl",
                name: "Calico Curved Tail",
                slot: "tail",
                boneId: "tail",
                anchorPoint: MirrorPoint(x: 162, y: 194),
                paths: [
                    MirrorVectorPrimitive(d: "M 164 198 C 192 192 204 162 194 139 C 188 128 176 132 180 144 C 186 158 178 180 158 188 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 170, y0: 132, x1: 198, y1: 194, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary:-0.16")])),
                    MirrorVectorPrimitive(d: "M 194 139 C 188 128 176 132 180 144 Q 186 146 194 146 Z", fillRole: "line_ink", opacity: 0.85)
                ]
            )
        ]
    }

    private static func buildPackGroup5() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "tail_fox_brush",
                name: "Fluffy Fox Brush Tail",
                slot: "tail",
                boneId: "tail",
                anchorPoint: MirrorPoint(x: 162, y: 194),
                paths: [
                    MirrorVectorPrimitive(d: "M 162 203 C 187 193 212 160 204 121 C 193 111 174 132 162 178 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 168, y0: 118, x1: 206, y1: 198, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.18")]), shadow: MirrorShadowSpec(dx: 2, dy: 4, blur: 5, colorRef: "line_ink", opacity: 0.16)),
                    MirrorVectorPrimitive(d: "M 204 121 C 199 113 186 117 181 131 Q 187 129 189 136 Q 195 133 198 140 Q 203 137 205 143 C 207 134 206 126 204 121 Z", strokeRole: "line_ink", strokeWidth: 1.6, fillGradient: MirrorGradientSpec(kind: .linear, x0: 182, y0: 114, x1: 205, y1: 140, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.24"), MirrorGradientStop(offset: 0.55, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary:-0.08")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "tail_rabbit_puff",
                name: "Cotton Puff Tail",
                slot: "tail",
                boneId: "tail",
                anchorPoint: MirrorPoint(x: 162, y: 194),
                paths: [
                    MirrorVectorPrimitive(d: "M 168 184 C 166 172 178 164 188 171 C 198 172 199 186 189 192 C 180 198 169 193 168 184 Z", strokeRole: "line_ink", strokeWidth: 2.2, fillGradient: MirrorGradientSpec(kind: .radial, x0: 180, y0: 176, radius: 18, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.20"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary:-0.12")]), shadow: MirrorShadowSpec(dx: 1.5, dy: 3, blur: 4, colorRef: "line_ink", opacity: 0.14))
                ]
            ),
            MirrorPartDefinition(
                partId: "tail_shiba_donut",
                name: "Shiba Curled Donut Tail",
                slot: "tail",
                boneId: "tail",
                anchorPoint: MirrorPoint(x: 162, y: 194),
                paths: [
                    MirrorVectorPrimitive(d: "M 164 196 C 194 190 206 164 190 148 C 176 136 160 152 170 168 C 176 176 170 184 160 184 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 170, y0: 144, x1: 198, y1: 190, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")])),
                    MirrorVectorPrimitive(d: "M 186 154 C 182 146 171 149 169 158 Q 178 156 186 154 Z", fillRole: "fur_secondary")
                ]
            ),
            MirrorPartDefinition(
                partId: "torso_cozy_base",
                name: "Humanoid Animal Torso",
                slot: "torso",
                boneId: "torso",
                anchorPoint: MirrorPoint(x: 128, y: 184),
                paths: [
                    MirrorVectorPrimitive(d: "M 76 210 C 78 171 98 158 128 158 C 158 158 178 171 180 210 C 165 221 147 227 128 227 C 109 227 91 221 76 210 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 102, y0: 158, x1: 162, y1: 224, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "turban",
                name: "Pleated Wrapped Turban",
                slot: "headwear",
                boneId: "headwear",
                anchorPoint: MirrorPoint(x: 128, y: 68), clipMaskIds: ["crop_top_hair"],
                paths: [
                    MirrorVectorPrimitive(d: "M 76 87 C 72 54 100 42 128 44 C 156 42 184 54 180 87 Q 128 70 76 87 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 80, y0: 44, x1: 178, y1: 86, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:+0.24"), MirrorGradientStop(offset: 0.55, colorRef: "accent_primary"), MirrorGradientStop(offset: 1, colorRef: "accent_primary:-0.20")]), shadow: MirrorShadowSpec(dx: 0, dy: 4.5, blur: 5.5, colorRef: "line_ink", opacity: 0.22)),
                    MirrorVectorPrimitive(d: "M 86 68 Q 128 52 170 68 M 96 56 Q 128 46 160 56 M 120 76 L 136 46", strokeRole: "accent_secondary", strokeWidth: 1.8, opacity: 0.8)
                ]
            )
        ]
    }

    private static func buildPackGroup6() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "umbrella_rain",
                name: "Sage Rain Umbrella",
                slot: "prop_hand",
                boneId: "root",
                anchorPoint: MirrorPoint(x: 128, y: 92),
                paths: [
                    MirrorVectorPrimitive(d: "M 70 62 C 62 104 60 144 62 168 C 63 175 74 176 75 168", strokeRole: "line_ink", strokeWidth: 2.5),
                    MirrorVectorPrimitive(d: "M 40 76 C 54 40 108 32 150 56 Q 126 56 112 71 Q 96 58 78 73 Q 58 62 40 76 Z", strokeRole: "line_ink", strokeWidth: 2.2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 48, y0: 38, x1: 144, y1: 74, stops: [MirrorGradientStop(offset: 0, colorRef: "#8BA69A"), MirrorGradientStop(offset: 0.55, colorRef: "#5F7E73"), MirrorGradientStop(offset: 1, colorRef: "#465F57")]), shadow: MirrorShadowSpec(dx: 0, dy: 5, blur: 6, colorRef: "line_ink", opacity: 0.24)),
                    MirrorVectorPrimitive(d: "M 96 40 Q 95 56 78 73 M 96 40 Q 112 55 112 71 M 96 40 L 99 33", strokeRole: "line_ink", strokeWidth: 1.5, opacity: 0.72)
                ]
            ),
            MirrorPartDefinition(
                partId: "wings_owl_folded",
                name: "Barn Owl Folded Wings",
                slot: "wings",
                boneId: "wings",
                anchorPoint: MirrorPoint(x: 128, y: 168),
                paths: [
                    MirrorVectorPrimitive(d: "M 84 164 C 58 172 56 196 74 210 C 90 222 108 226 128 226 C 148 226 166 222 182 210 C 200 196 198 172 172 164 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 84, y0: 164, x1: 174, y1: 224, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.18"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.18")])),
                    MirrorVectorPrimitive(d: "M 76 186 Q 82 192 88 186 M 74 198 Q 81 204 88 198 M 168 186 Q 174 192 180 186 M 168 198 Q 175 204 182 198", strokeRole: "fur_primary:-0.28", strokeWidth: 1.6, opacity: 0.72)
                ]
            )
        ]
    }
}
