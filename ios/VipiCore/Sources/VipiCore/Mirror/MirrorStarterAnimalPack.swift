import Foundation

/// Compiled starter humanoid-animal catalog (`< 40 KB` gzipped!) with 6 Guava & Ink species
/// (`red_fox`, `moon_bear`, `calico_cat`, `barn_owl`, `lop_rabbit`, `shiba_inu`), 5 headwear items
/// (`beret`, `beanie`, `hijab`, `sunhat`, `turban`), 3 outfits (`sweater`, `hoodie`,
/// `kimono_collar`), 4 hand props (`matcha_cup`, `headphones`, `lantern`, `crescent_moon`), and 7
/// declarative animation clips (`idle_alive`, `wave_hello`, `morning_coffee`, `listening_vinyl`,
/// `alone_time_sleepy`, `walkie_talk`, `tickle_bounce`).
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

    private static func part(
        _ id: String,
        _ name: String,
        _ slot: String,
        _ bone: String,
        ax: Double = 128.0,
        ay: Double = 128.0,
        masks: [String] = [],
        _ paths: MirrorVectorPrimitive...
    ) -> MirrorPartDefinition {
        MirrorPartDefinition(
            partId: id,
            name: name,
            slot: slot,
            boneId: bone,
            anchorPoint: MirrorPoint(x: ax, y: ay),
            clipMaskIds: masks,
            paths: paths
        )
    }

    private static func fillStroke(
        _ d: String,
        _ fill: String?,
        stroke: String? = "line_ink",
        sw: Double = 3.0,
        rule: MirrorFillRule = .nonzero,
        opacity: Double = 1.0
    ) -> MirrorVectorPrimitive {
        MirrorVectorPrimitive(
            d: d,
            fillRole: fill,
            strokeRole: stroke,
            strokeWidth: stroke == nil ? 0.0 : sw,
            fillRule: rule,
            opacity: opacity
        )
    }

    private static func species(
        _ id: String,
        _ name: String,
        _ parts: [String: String],
        _ fur1: String,
        _ fur2: String,
        _ innerEar: String,
        _ eye: String,
        _ accent1: String,
        _ accent2: String,
        _ bgSlot: String
    ) -> (String, MirrorSpeciesProfile) {
        (
            id,
            MirrorSpeciesProfile(
                speciesId: id,
                displayName: name,
                defaultParts: parts,
                defaultTints: [
                    "fur_primary": fur1,
                    "fur_secondary": fur2,
                    "inner_ear": innerEar,
                    "eye": eye,
                    "accent_primary": accent1,
                    "accent_secondary": accent2,
                    "line_ink": "#352233",
                    "bg": bgSlot
                ]
            )
        )
    }

    private static func buildSpeciesProfiles() -> [String: MirrorSpeciesProfile] {
        var out = buildWoodlandSpeciesProfiles()
        for (k, v) in buildCompanionSpeciesProfiles() { out[k] = v }
        return out
    }

    private static func buildWoodlandSpeciesProfiles() -> [String: MirrorSpeciesProfile] {
        Dictionary(
            uniqueKeysWithValues: [
                species(
                    "red_fox",
                    "Red Fox",
                    [
                        "bg_shape": "bg_guava_disc",
                        "tail": "tail_fox_brush",
                        "torso": "torso_cozy_base",
                        "outfit_base": "sweater",
                        "head": "head_red_fox",
                        "ears_front": "ears_red_fox",
                        "markings": "markings_fox_cheeks",
                        "eyes": "eyes_warm_almond",
                        "eyebrows": "brows_soft_arc",
                        "nose_muzzle": "muzzle_fox_snout",
                        "mouth": "mouth_warm_smile",
                        "hair_front": "hair_crown_tuft"
                    ],
                    "#D96B43",
                    "#FFF3E4",
                    "#F4BAAA",
                    "#352233",
                    "#873852",
                    "#F6DB8D",
                    "slot:0"
                ),
                species(
                    "moon_bear",
                    "Moon Bear",
                    [
                        "bg_shape": "bg_guava_disc",
                        "tail": "tail_bear_pom",
                        "torso": "torso_cozy_base",
                        "outfit_base": "hoodie",
                        "head": "head_moon_bear",
                        "ears_back": "ears_moon_bear",
                        "markings": "markings_bear_crescent",
                        "eyes": "eyes_warm_almond",
                        "eyebrows": "brows_soft_arc",
                        "nose_muzzle": "muzzle_bear_round",
                        "mouth": "mouth_warm_smile"
                    ],
                    "#4A3A47",
                    "#F6DB8D",
                    "#C38779",
                    "#352233",
                    "#873852",
                    "#FFF4E9",
                    "slot:1"
                ),
                species(
                    "barn_owl",
                    "Barn Owl",
                    [
                        "bg_shape": "bg_guava_disc",
                        "wings": "wings_owl_folded",
                        "torso": "torso_cozy_base",
                        "outfit_base": "kimono_collar",
                        "head": "head_barn_owl",
                        "ears_front": "ears_owl_tufts",
                        "markings": "markings_owl_heart_disc",
                        "eyes": "eyes_chill_round",
                        "eyebrows": "brows_curious_tilt",
                        "nose_muzzle": "muzzle_owl_beak",
                        "mouth": "mouth_calm_rest"
                    ],
                    "#C69C72",
                    "#FFF8EF",
                    "#E3D4C9",
                    "#352233",
                    "#64334E",
                    "#F6DB8D",
                    "slot:2"
                )
            ]
        )
    }

    private static func buildCompanionSpeciesProfiles() -> [String: MirrorSpeciesProfile] {
        Dictionary(
            uniqueKeysWithValues: [
                species(
                    "calico_cat",
                    "Calico Cat",
                    [
                        "bg_shape": "bg_guava_disc",
                        "tail": "tail_cat_curl",
                        "torso": "torso_cozy_base",
                        "outfit_base": "sweater",
                        "head": "head_calico_cat",
                        "ears_front": "ears_calico_cat",
                        "markings": "markings_calico_patches",
                        "eyes": "eyes_warm_almond",
                        "eyebrows": "brows_soft_arc",
                        "nose_muzzle": "muzzle_cat_whiskers",
                        "mouth": "mouth_warm_smile",
                        "hair_front": "hair_crown_tuft"
                    ],
                    "#FFF5EA",
                    "#D97E54",
                    "#F4BAAA",
                    "#41523B",
                    "#873852",
                    "#F6DB8D",
                    "slot:3"
                ),
                species(
                    "lop_rabbit",
                    "Lop Rabbit",
                    [
                        "bg_shape": "bg_guava_disc",
                        "tail": "tail_rabbit_puff",
                        "torso": "torso_cozy_base",
                        "outfit_base": "sweater",
                        "head": "head_lop_rabbit",
                        "ears_front": "ears_lop_rabbit",
                        "markings": "markings_rabbit_blush",
                        "eyes": "eyes_warm_almond",
                        "eyebrows": "brows_soft_arc",
                        "nose_muzzle": "muzzle_rabbit_nose",
                        "mouth": "mouth_warm_smile",
                        "hair_front": "hair_crown_tuft"
                    ],
                    "#EAD7C7",
                    "#FFFDF8",
                    "#F4BAAA",
                    "#4A3528",
                    "#873852",
                    "#F6DB8D",
                    "slot:3"
                ),
                species(
                    "shiba_inu",
                    "Shiba Inu",
                    [
                        "bg_shape": "bg_guava_disc",
                        "tail": "tail_shiba_donut",
                        "torso": "torso_cozy_base",
                        "outfit_base": "hoodie",
                        "head": "head_shiba_inu",
                        "ears_front": "ears_shiba_inu",
                        "markings": "markings_shiba_urajiro",
                        "eyes": "eyes_happy_arc",
                        "eyebrows": "brows_shiba_dots",
                        "nose_muzzle": "muzzle_shiba_snout",
                        "mouth": "mouth_warm_smile"
                    ],
                    "#DF9A57",
                    "#FFF7EA",
                    "#F4BAAA",
                    "#352233",
                    "#873852",
                    "#F6DB8D",
                    "slot:0"
                )
            ]
        )
    }

    private static func buildAllParts() -> [MirrorPartDefinition] {
        buildBackdropAndTorsoParts()
            + buildTailAndWingParts()
            + buildSpeciesHeadParts()
            + buildWoodlandEarParts()
            + buildCompanionEarParts()
            + buildSpeciesMarkingParts()
            + buildSpeciesMuzzleParts()
            + buildEyeAndBrowParts()
            + buildMouthGlassesAndHairParts()
            + buildOutfitParts()
            + buildHeadwearParts()
            + buildHandPropParts()
    }

    private static func buildBackdropAndTorsoParts() -> [MirrorPartDefinition] {
        [
            part(
                "bg_guava_disc",
                "Guava Watercolor Disc",
                "bg_shape",
                "root",
                fillStroke(
                    "M 128 28 C 183.2 28 228 72.8 228 128 C 228 183.2 183.2 228 128 228 C 72.8 228 28 183.2 28 128 C 28 72.8 72.8 28 128 28 Z",
                    "bg",
                    sw: 2.0
                )
            ),
            part(
                "aura_morning_halo",
                "Morning Halo Ring",
                "aura_back",
                "root",
                fillStroke(
                    "M 128 42 C 175.5 42 214 80.5 214 128 C 214 175.5 175.5 214 128 214 C 80.5 214 42 175.5 42 128 C 42 80.5 80.5 42 128 42 Z",
                    nil,
                    stroke: "accent_secondary",
                    sw: 3.0,
                    opacity: 0.75
                )
            ),
            part(
                "torso_cozy_base",
                "Humanoid Animal Torso",
                "torso",
                "torso",
                ax: 128.0,
                ay: 184.0,
                fillStroke(
                    "M 78 214 C 80 172 98 158 128 158 C 158 158 176 172 178 214 C 163 223 146 228 128 228 C 110 228 93 223 78 214 Z",
                    "fur_primary"
                )
            )
        ]
    }

    private static func buildTailAndWingParts() -> [MirrorPartDefinition] {
        [
            part(
                "tail_fox_brush",
                "Fluffy Fox Brush Tail",
                "tail",
                "tail",
                ax: 96.0,
                ay: 194.0,
                fillStroke(
                    "M 92 198 C 58 196 42 170 50 148 C 60 138 78 150 96 184 Z",
                    "fur_primary"
                ),
                fillStroke(
                    "M 50 148 C 56 140 68 144 72 156 Q 58 160 50 148 Z",
                    "fur_secondary",
                    sw: 2.5
                )
            ),
            part(
                "tail_bear_pom",
                "Moon Bear Round Tail",
                "tail",
                "tail",
                ax: 96.0,
                ay: 194.0,
                fillStroke(
                    "M 82 190 C 68 188 66 170 80 168 C 92 168 94 184 82 190 Z",
                    "fur_primary"
                )
            ),
            part(
                "tail_cat_curl",
                "Calico Curved Tail",
                "tail",
                "tail",
                ax: 96.0,
                ay: 194.0,
                fillStroke(
                    "M 88 196 C 58 192 52 156 66 144 C 74 138 82 146 76 158 C 70 170 76 184 92 188 Z",
                    "fur_secondary"
                )
            ),
            part(
                "tail_rabbit_puff",
                "Cotton Puff Tail",
                "tail",
                "tail",
                ax: 96.0,
                ay: 194.0,
                fillStroke(
                    "M 80 192 C 64 190 62 170 78 166 C 92 164 94 186 80 192 Z",
                    "fur_secondary",
                    sw: 2.8
                )
            ),
            part(
                "tail_shiba_donut",
                "Shiba Curled Donut Tail",
                "tail",
                "tail",
                ax: 96.0,
                ay: 194.0,
                fillStroke(
                    "M 86 190 C 60 186 56 156 76 150 C 92 146 96 168 84 176 Z",
                    "fur_primary"
                )
            ),
            part(
                "wings_owl_folded",
                "Barn Owl Folded Wings",
                "wings",
                "wings",
                ax: 128.0,
                ay: 168.0,
                fillStroke(
                    "M 82 166 C 60 174 58 198 74 211 C 90 222 108 227 128 227 C 148 227 166 222 182 211 C 198 198 196 174 174 166 Z",
                    "fur_primary"
                )
            )
        ]
    }

    private static func buildSpeciesHeadParts() -> [MirrorPartDefinition] {
        [
            part(
                "head_red_fox",
                "Red Fox Head",
                "head",
                "head",
                ax: 128.0,
                ay: 126.0,
                fillStroke(
                    "M 128 74 C 166 74 188 102 184 132 C 180 156 154 168 128 168 C 102 168 76 156 72 132 C 68 102 90 74 128 74 Z",
                    "fur_primary",
                    sw: 3.2
                )
            ),
            part(
                "head_moon_bear",
                "Moon Bear Head",
                "head",
                "head",
                ax: 128.0,
                ay: 126.0,
                fillStroke(
                    "M 128 74 C 168 74 186 98 186 128 C 186 156 162 170 128 170 C 94 170 70 156 70 128 C 70 98 88 74 128 74 Z",
                    "fur_primary",
                    sw: 3.2
                )
            ),
            part(
                "head_calico_cat",
                "Calico Cat Head",
                "head",
                "head",
                ax: 128.0,
                ay: 126.0,
                fillStroke(
                    "M 128 76 C 164 76 184 100 182 128 C 180 154 156 166 128 166 C 100 166 76 154 74 128 C 72 100 92 76 128 76 Z",
                    "fur_primary",
                    sw: 3.2
                )
            ),
            part(
                "head_barn_owl",
                "Barn Owl Head",
                "head",
                "head",
                ax: 128.0,
                ay: 126.0,
                fillStroke(
                    "M 128 72 C 168 72 186 98 184 130 C 182 156 158 168 128 168 C 98 168 74 156 72 130 C 70 98 88 72 128 72 Z",
                    "fur_primary",
                    sw: 3.2
                )
            ),
            part(
                "head_lop_rabbit",
                "Lop Rabbit Head",
                "head",
                "head",
                ax: 128.0,
                ay: 126.0,
                fillStroke(
                    "M 128 78 C 162 78 180 102 180 130 C 180 154 158 168 128 168 C 98 168 76 154 76 130 C 76 102 94 78 128 78 Z",
                    "fur_primary",
                    sw: 3.2
                )
            ),
            part(
                "head_shiba_inu",
                "Shiba Inu Head",
                "head",
                "head",
                ax: 128.0,
                ay: 126.0,
                fillStroke(
                    "M 128 74 C 166 74 186 100 184 130 C 182 156 158 168 128 168 C 98 168 74 156 72 130 C 70 100 90 74 128 74 Z",
                    "fur_primary",
                    sw: 3.2
                )
            )
        ]
    }

    private static func buildWoodlandEarParts() -> [MirrorPartDefinition] {
        [
            part(
                "ears_red_fox",
                "Red Fox Pointed Ears",
                "ears_front",
                "ear_left",
                ax: 128.0,
                ay: 74.0,
                fillStroke(
                    "M 78 96 L 68 46 L 106 76 Z M 178 96 L 188 46 L 150 76 Z",
                    "fur_primary",
                    sw: 3.2
                ),
                fillStroke(
                    "M 82 88 L 75 56 L 99 76 Z M 174 88 L 181 56 L 157 76 Z",
                    "inner_ear",
                    stroke: nil
                )
            ),
            part(
                "ears_moon_bear",
                "Moon Bear Rounded Ears",
                "ears_back",
                "ear_left",
                ax: 128.0,
                ay: 74.0,
                fillStroke(
                    "M 72 90 C 62 74 74 56 92 62 C 102 66 104 78 98 88 Z M 184 90 C 194 74 182 56 164 62 C 154 66 152 78 158 88 Z",
                    "fur_primary",
                    sw: 3.2
                ),
                fillStroke(
                    "M 78 84 C 72 74 80 64 90 68 C 96 72 96 78 92 84 Z M 178 84 C 184 74 176 64 166 68 C 160 72 160 78 164 84 Z",
                    "inner_ear",
                    stroke: nil
                )
            ),
            part(
                "ears_owl_tufts",
                "Barn Owl Feather Tufts",
                "ears_front",
                "ear_left",
                ax: 128.0,
                ay: 74.0,
                fillStroke(
                    "M 82 82 Q 68 62 76 54 Q 94 60 102 76 Z M 174 82 Q 188 62 180 54 Q 162 60 154 76 Z",
                    "fur_primary"
                )
            )
        ]
    }

    private static func buildCompanionEarParts() -> [MirrorPartDefinition] {
        [
            part(
                "ears_calico_cat",
                "Calico Cat Ears",
                "ears_front",
                "ear_right",
                ax: 128.0,
                ay: 74.0,
                fillStroke(
                    "M 78 94 L 74 52 L 108 76 Z M 178 94 L 182 52 L 148 76 Z",
                    "fur_secondary",
                    sw: 3.2
                ),
                fillStroke(
                    "M 83 88 L 80 62 L 101 77 Z M 173 88 L 176 62 L 155 77 Z",
                    "inner_ear",
                    stroke: nil
                )
            ),
            part(
                "ears_lop_rabbit",
                "Velvet Lop Rabbit Ears",
                "ears_front",
                "ear_left",
                ax: 128.0,
                ay: 82.0,
                fillStroke(
                    "M 84 88 C 62 92 54 134 66 158 C 76 168 88 152 86 118 Z M 172 88 C 194 92 202 134 190 158 C 180 168 168 152 170 118 Z",
                    "fur_primary",
                    sw: 3.2
                ),
                fillStroke(
                    "M 78 102 C 66 110 64 138 72 150 C 78 152 82 140 80 116 Z M 178 102 C 190 110 192 138 184 150 C 178 152 174 140 176 116 Z",
                    "inner_ear",
                    stroke: nil
                )
            ),
            part(
                "ears_shiba_inu",
                "Shiba Pricked Ears",
                "ears_front",
                "ear_right",
                ax: 128.0,
                ay: 74.0,
                fillStroke(
                    "M 80 92 L 72 54 L 106 76 Z M 176 92 L 184 54 L 150 76 Z",
                    "fur_primary",
                    sw: 3.2
                ),
                fillStroke(
                    "M 84 86 L 78 62 L 100 77 Z M 172 86 L 178 62 L 156 77 Z",
                    "fur_secondary",
                    stroke: nil
                )
            )
        ]
    }

    private static func buildSpeciesMarkingParts() -> [MirrorPartDefinition] {
        [
            part(
                "markings_fox_cheeks",
                "Fox Cream Cheek Mask",
                "markings",
                "head",
                fillStroke(
                    "M 74 132 Q 100 122 128 136 Q 156 122 182 132 C 176 156 152 168 128 168 C 104 168 80 156 74 132 Z",
                    "fur_secondary",
                    stroke: nil
                )
            ),
            part(
                "markings_bear_crescent",
                "Moon Bear Chest Crescent",
                "markings",
                "torso",
                fillStroke(
                    "M 106 168 Q 128 186 150 168 Q 128 198 106 168 Z",
                    "fur_secondary",
                    sw: 2.0
                )
            ),
            part(
                "markings_calico_patches",
                "Calico Forehead & Cheek Patches",
                "markings",
                "head",
                fillStroke(
                    "M 84 88 C 98 78 114 82 110 98 C 104 108 86 106 84 88 Z",
                    "fur_secondary",
                    stroke: nil
                ),
                fillStroke(
                    "M 154 90 C 168 84 178 96 174 110 C 164 114 152 104 154 90 Z",
                    "line_ink",
                    stroke: nil,
                    opacity: 0.82
                )
            ),
            part(
                "markings_owl_heart_disc",
                "Barn Owl Heart Facial Disc",
                "markings",
                "head",
                fillStroke(
                    "M 128 96 C 114 82 82 90 82 122 C 82 148 106 162 128 164 C 150 162 174 148 174 122 C 174 90 142 82 128 96 Z",
                    "fur_secondary",
                    sw: 2.2
                )
            ),
            part(
                "markings_rabbit_blush",
                "Soft Guava Cheek Blush",
                "markings",
                "head",
                fillStroke(
                    "M 88 134 C 96 130 104 134 102 140 C 98 144 88 142 88 134 Z M 154 134 C 162 130 170 134 168 140 C 164 144 154 142 154 134 Z",
                    "inner_ear",
                    stroke: nil,
                    opacity: 0.75
                )
            ),
            part(
                "markings_shiba_urajiro",
                "Shiba Cream Urajiro Cheeks",
                "markings",
                "head",
                fillStroke(
                    "M 76 130 Q 102 120 128 132 Q 154 120 180 130 C 176 154 154 168 128 168 C 102 168 80 154 76 130 Z",
                    "fur_secondary",
                    stroke: nil
                )
            )
        ]
    }

    private static func buildSpeciesMuzzleParts() -> [MirrorPartDefinition] {
        [
            part(
                "muzzle_fox_snout",
                "Fox Button Nose",
                "nose_muzzle",
                "nose_muzzle",
                fillStroke("M 121 130 Q 128 126 135 130 Q 128 138 121 130 Z", "line_ink", stroke: nil)
            ),
            part(
                "muzzle_bear_round",
                "Bear Cream Snout",
                "nose_muzzle",
                "nose_muzzle",
                fillStroke(
                    "M 128 122 C 144 122 150 134 146 146 C 142 154 114 154 110 146 C 106 134 112 122 128 122 Z",
                    "fur_secondary",
                    sw: 2.2
                ),
                fillStroke("M 121 130 Q 128 126 135 130 Q 128 137 121 130 Z", "line_ink", stroke: nil)
            ),
            part(
                "muzzle_cat_whiskers",
                "Cat Pink Nose & Whiskers",
                "nose_muzzle",
                "nose_muzzle",
                fillStroke("M 123 130 L 133 130 L 128 136 Z", "inner_ear", sw: 2.0),
                fillStroke(
                    "M 68 128 L 88 131 M 68 136 L 88 136 M 188 128 L 168 131 M 188 136 L 168 136",
                    nil,
                    sw: 2.2
                )
            ),
            part(
                "muzzle_owl_beak",
                "Barn Owl Diamond Beak",
                "nose_muzzle",
                "nose_muzzle",
                fillStroke("M 128 124 L 135 134 L 128 144 L 121 134 Z", "accent_secondary", sw: 2.4)
            ),
            part(
                "muzzle_rabbit_nose",
                "Rabbit Y-Nose",
                "nose_muzzle",
                "nose_muzzle",
                fillStroke("M 123 130 Q 128 135 133 130 M 128 133 L 128 140", nil, sw: 2.5)
            ),
            part(
                "muzzle_shiba_snout",
                "Shiba Nose",
                "nose_muzzle",
                "nose_muzzle",
                fillStroke("M 122 129 Q 128 125 134 129 Q 128 137 122 129 Z", "line_ink", stroke: nil)
            )
        ]
    }

    private static func buildEyeAndBrowParts() -> [MirrorPartDefinition] {
        [
            part(
                "eyes_warm_almond",
                "Warm Almond Eyes",
                "eyes",
                "eyes",
                fillStroke(
                    "M 102 113 C 107.5 113 111 117.5 111 122 C 111 126.5 107.5 131 102 131 C 96.5 131 93 126.5 93 122 C 93 117.5 96.5 113 102 113 Z M 154 113 C 159.5 113 163 117.5 163 122 C 163 126.5 159.5 131 154 131 C 148.5 131 145 126.5 145 122 C 145 117.5 148.5 113 154 113 Z",
                    "eye",
                    stroke: nil
                ),
                fillStroke(
                    "M 104.5 116 C 106.5 116 108 117.5 108 119.5 C 108 121.5 106.5 123 104.5 123 C 102.5 123 101 121.5 101 119.5 C 101 117.5 102.5 116 104.5 116 Z M 156.5 116 C 158.5 116 160 117.5 160 119.5 C 160 121.5 158.5 123 156.5 123 C 154.5 123 153 121.5 153 119.5 C 153 117.5 154.5 116 156.5 116 Z",
                    "#FFFDF8",
                    stroke: nil
                )
            ),
            part(
                "eyes_happy_arc",
                "Happy Crescent Eyes",
                "eyes",
                "eyes",
                fillStroke("M 94 122 Q 102 112 110 122 M 146 122 Q 154 112 162 122", nil, stroke: "eye", sw: 3.2)
            ),
            part(
                "eyes_sleepy_closed",
                "Sleepy Closed Eyes",
                "eyes",
                "eyes",
                fillStroke("M 94 120 Q 102 128 110 120 M 146 120 Q 154 128 162 120", nil, stroke: "eye", sw: 3.0)
            ),
            part(
                "eyes_chill_round",
                "Owl Round Gaze",
                "eyes",
                "eyes",
                fillStroke(
                    "M 102 112 C 109 112 114 117 114 123 C 114 129 109 134 102 134 C 95 134 90 129 90 123 C 90 117 95 112 102 112 Z M 154 112 C 161 112 166 117 166 123 C 166 129 161 134 154 134 C 147 134 142 129 142 123 C 142 117 147 112 154 112 Z",
                    "eye",
                    stroke: nil
                ),
                fillStroke(
                    "M 105 115.5 C 107.2 115.5 109 117.3 109 119.5 C 109 121.7 107.2 123.5 105 123.5 C 102.8 123.5 101 121.7 101 119.5 C 101 117.3 102.8 115.5 105 115.5 Z M 157 115.5 C 159.2 115.5 161 117.3 161 119.5 C 161 121.7 159.2 123.5 157 123.5 C 154.8 123.5 153 121.7 153 119.5 C 153 117.3 154.8 115.5 157 115.5 Z",
                    "#FFFDF8",
                    stroke: nil
                )
            ),
            part(
                "eyes_blink_line",
                "Soft Blink Frame",
                "eyes",
                "eyes",
                fillStroke("M 94 122 L 110 122 M 146 122 L 162 122", nil, stroke: "eye", sw: 3.0)
            ),
            part(
                "brows_soft_arc",
                "Soft Relaxed Brows",
                "eyebrows",
                "brows",
                fillStroke("M 94 104 Q 102 100 110 104 M 146 104 Q 154 100 162 104", nil, sw: 2.6)
            ),
            part(
                "brows_curious_tilt",
                "Curious Raised Brow",
                "eyebrows",
                "brows",
                fillStroke("M 94 105 Q 102 102 110 105 M 146 101 Q 154 96 162 102", nil, sw: 2.8)
            ),
            part(
                "brows_shiba_dots",
                "Shiba Cream Brow Pips",
                "eyebrows",
                "brows",
                fillStroke(
                    "M 100 102 C 104 100 108 102 106 106 C 102 108 98 106 100 102 Z M 150 102 C 154 100 158 102 156 106 C 152 108 148 106 150 102 Z",
                    "fur_secondary",
                    sw: 1.8
                )
            )
        ]
    }

    private static func buildMouthGlassesAndHairParts() -> [MirrorPartDefinition] {
        [
            part(
                "mouth_warm_smile",
                "Warm Editorial Smile",
                "mouth",
                "mouth",
                fillStroke("M 118 144 Q 128 152 138 144", nil, sw: 2.8)
            ),
            part(
                "mouth_sip_smile",
                "Cozy Matcha Sip",
                "mouth",
                "mouth",
                fillStroke("M 122 145 Q 128 150 134 145", nil, sw: 2.8)
            ),
            part(
                "mouth_calm_rest",
                "Calm Restful Mouth",
                "mouth",
                "mouth",
                fillStroke("M 123 146 Q 128 148 133 146", nil, sw: 2.4)
            ),
            part(
                "mouth_talk_mid",
                "Walkie Talk Syllable Mid",
                "mouth",
                "mouth",
                fillStroke("M 120 144 Q 128 142 136 144 Q 128 154 120 144 Z", "accent_primary", sw: 2.4)
            ),
            part(
                "mouth_talk_open",
                "Walkie Talk Syllable Open",
                "mouth",
                "mouth",
                fillStroke("M 118 142 Q 128 140 138 142 C 138 154 118 154 118 142 Z", "accent_primary", sw: 2.6)
            ),
            part(
                "glasses_round_wire",
                "Round Wire Glasses",
                "glasses",
                "glasses",
                fillStroke(
                    "M 102 108 C 110 108 116 114 116 122 C 116 130 110 136 102 136 C 94 136 88 130 88 122 C 88 114 94 108 102 108 Z M 154 108 C 162 108 168 114 168 122 C 168 130 162 136 154 136 C 146 136 140 130 140 122 C 140 114 146 108 154 108 Z M 116 122 L 140 122",
                    nil,
                    sw: 2.6
                )
            ),
            part(
                "glasses_sun_shades",
                "Guava Sun Shades",
                "glasses",
                "glasses",
                fillStroke(
                    "M 86 112 L 118 112 L 114 132 L 90 132 Z M 138 112 L 170 112 L 166 132 L 142 132 Z M 118 118 L 138 118",
                    "line_ink",
                    stroke: "accent_secondary",
                    sw: 2.2,
                    opacity: 0.9
                )
            ),
            part(
                "hair_crown_tuft",
                "Fluffy Crown Tuft",
                "hair_front",
                "head",
                fillStroke("M 116 78 Q 124 58 132 72 Q 140 60 142 78 Z", "fur_primary", sw: 2.6)
            )
        ]
    }

    private static func buildOutfitParts() -> [MirrorPartDefinition] {
        [
            part(
                "sweater",
                "Ribbed Cozy Sweater",
                "outfit_base",
                "torso",
                fillStroke(
                    "M 78 214 C 80 173 98 160 128 160 C 158 160 176 173 178 214 C 163 223 146 228 128 228 C 110 228 93 223 78 214 Z",
                    "accent_primary"
                ),
                fillStroke("M 104 164 Q 128 178 152 164", nil, stroke: "accent_secondary", sw: 3.2)
            ),
            part(
                "hoodie",
                "Relaxed Drawstring Hoodie",
                "outfit_base",
                "torso",
                masks: ["tuck_collar"],
                fillStroke(
                    "M 76 213 C 78 171 96 158 128 158 C 160 158 178 171 180 213 C 164 223 147 228 128 228 C 109 228 92 223 76 213 Z",
                    "accent_primary"
                ),
                fillStroke(
                    "M 98 163 Q 128 176 158 163 M 116 171 L 116 196 M 140 171 L 140 196",
                    nil,
                    stroke: "accent_secondary",
                    sw: 2.6
                )
            ),
            part(
                "kimono_collar",
                "Layered Kimono Wrap Collar",
                "outfit_base",
                "torso",
                fillStroke(
                    "M 78 214 C 80 173 98 160 128 160 C 158 160 176 173 178 214 C 163 223 146 228 128 228 C 110 228 93 223 78 214 Z",
                    "accent_primary"
                ),
                fillStroke("M 104 162 L 138 227 M 152 162 L 121 204", nil, stroke: "accent_secondary", sw: 3.4)
            )
        ]
    }

    private static func buildHeadwearParts() -> [MirrorPartDefinition] {
        [
            part(
                "beret",
                "Autumn Guava Beret",
                "headwear",
                "headwear",
                ax: 128.0,
                ay: 68.0,
                masks: ["crop_top_hair"],
                fillStroke(
                    "M 74 82 C 74 52 112 40 154 45 C 182 49 192 67 182 82 Q 128 73 74 82 Z",
                    "accent_primary"
                ),
                fillStroke("M 128 43 Q 132 35 138 37", nil, sw: 3.0)
            ),
            part(
                "beanie",
                "Knit Cuffed Beanie",
                "headwear",
                "headwear",
                ax: 128.0,
                ay: 68.0,
                masks: ["crop_top_hair"],
                fillStroke("M 80 84 C 82 50 104 40 128 40 C 152 40 174 50 176 84 Z", "accent_primary"),
                fillStroke(
                    "M 76 86 Q 128 76 180 86 L 178 74 Q 128 66 78 74 Z",
                    "accent_secondary",
                    sw: 2.6
                )
            ),
            part(
                "hijab",
                "Soft Draped Hijab",
                "headwear",
                "headwear",
                ax: 128.0,
                ay: 96.0,
                masks: ["crop_top_hair", "tuck_collar"],
                fillStroke(
                    "M 128 50 C 180 50 198 78 192 142 C 188 176 164 190 128 190 C 92 190 68 176 64 142 C 58 78 76 50 128 50 M 128 78 C 98 78 82 100 84 130 C 86 154 104 166 128 166 C 152 166 170 154 172 130 C 174 100 158 78 128 78 Z",
                    "accent_primary",
                    rule: .evenodd
                ),
                fillStroke("M 78 158 Q 128 180 178 158", nil, stroke: "accent_secondary", sw: 2.4, opacity: 0.85)
            ),
            part(
                "sunhat",
                "Woven Brim Sunhat",
                "headwear",
                "headwear",
                ax: 128.0,
                ay: 68.0,
                masks: ["crop_top_hair"],
                fillStroke("M 54 84 Q 128 66 202 84 Q 128 96 54 84 Z", "accent_secondary", sw: 2.8),
                fillStroke("M 86 78 C 88 50 108 44 128 44 C 148 44 168 50 170 78 Z", "accent_secondary", sw: 2.8),
                fillStroke(
                    "M 86 78 Q 128 71 170 78 L 169 70 Q 128 64 87 70 Z",
                    "accent_primary",
                    sw: 2.4
                )
            ),
            part(
                "turban",
                "Pleated Wrapped Turban",
                "headwear",
                "headwear",
                ax: 128.0,
                ay: 68.0,
                masks: ["crop_top_hair"],
                fillStroke(
                    "M 76 88 C 72 54 100 42 128 44 C 156 42 184 54 180 88 Q 128 72 76 88 Z",
                    "accent_primary"
                ),
                fillStroke("M 86 70 Q 128 54 170 70 M 96 58 Q 128 48 160 58", nil, stroke: "accent_secondary", sw: 2.2)
            )
        ]
    }

    private static func buildHandPropParts() -> [MirrorPartDefinition] {
        [
            part(
                "matcha_cup",
                "Steaming Ceramic Matcha Cup",
                "prop_hand",
                "prop_right",
                ax: 180.0,
                ay: 164.0,
                fillStroke("M 166 158 L 196 158 L 192 184 Q 181 190 170 184 Z", "accent_secondary", sw: 2.6),
                fillStroke("M 168 166 L 194 166 L 193 174 L 169 174 Z", "accent_primary", sw: 2.0),
                fillStroke("M 177 150 Q 174 141 179 133 M 187 150 Q 190 141 185 133", nil, sw: 2.0, opacity: 0.78)
            ),
            part(
                "headphones",
                "Over-Ear Studio Headphones",
                "prop_hand",
                "head",
                ax: 128.0,
                ay: 118.0,
                fillStroke(
                    "M 68 122 C 64 68 94 48 128 48 C 162 48 192 68 188 122",
                    nil,
                    stroke: "accent_primary",
                    sw: 4.4
                ),
                fillStroke(
                    "M 68 108 C 73 108 76 112 76 118 L 76 132 C 76 138 73 142 68 142 C 63 142 60 138 60 132 L 60 118 C 60 112 63 108 68 108 Z M 188 108 C 193 108 196 112 196 118 L 196 132 C 196 138 193 142 188 142 C 183 142 180 138 180 132 L 180 118 C 180 112 183 108 188 108 Z",
                    "accent_primary",
                    sw: 2.6
                )
            ),
            part(
                "lantern",
                "Warm Twilight Paper Lantern",
                "prop_hand",
                "prop_right",
                ax: 186.0,
                ay: 156.0,
                fillStroke(
                    "M 186 144 C 202 144 204 174 186 176 C 168 174 170 144 186 144 Z",
                    "accent_secondary",
                    sw: 2.6
                ),
                fillStroke(
                    "M 186 131 L 186 144 M 179 144 L 193 144 M 180 176 L 192 176 M 186 176 L 186 186",
                    "accent_primary",
                    sw: 2.4
                ),
                fillStroke(
                    "M 173 155 Q 186 159 199 155 M 173 165 Q 186 169 199 165",
                    nil,
                    stroke: "accent_primary",
                    sw: 1.6,
                    opacity: 0.65
                )
            ),
            part(
                "crescent_moon",
                "Sleepy Crescent Moon Charm",
                "prop_hand",
                "prop_left",
                ax: 60.0,
                ay: 128.0,
                fillStroke(
                    "M 64 110 C 46 113 42 135 58 145 C 65 149 72 147 76 143 C 62 143 56 127 64 110 Z",
                    "accent_secondary",
                    sw: 2.4
                )
            )
        ]
    }
}
