package co.fallsoft.vipi.mirror

import co.fallsoft.vipi.chat.CollabJsonValue

/**
 * Compiled starter humanoid-animal catalog (`< 40 KB` gzipped!) with 6 Guava & Ink species
 * (`red_fox`, `moon_bear`, `calico_cat`, `barn_owl`, `lop_rabbit`, `shiba_inu`), 5 headwear items
 * (`beret`, `beanie`, `hijab`, `sunhat`, `turban`), 3 outfits (`sweater`, `hoodie`,
 * `kimono_collar`), 4 hand props (`matcha_cup`, `headphones`, `lantern`, `crescent_moon`), and 7
 * declarative animation clips (`idle_alive`, `wave_hello`, `morning_coffee`, `listening_vinyl`,
 * `alone_time_sleepy`, `walkie_talk`, `tickle_bounce`).
 */
object MirrorStarterAnimalPack {
    val DEFAULT_SKELETON: List<MirrorBoneDefinition> =
        listOf(
            MirrorBoneDefinition("root", null, MirrorPoint(128.0, 212.0)),
            MirrorBoneDefinition("torso", "root", MirrorPoint(128.0, 184.0)),
            MirrorBoneDefinition("tail", "torso", MirrorPoint(96.0, 194.0)),
            MirrorBoneDefinition("wings", "torso", MirrorPoint(128.0, 168.0)),
            MirrorBoneDefinition("arm_left", "torso", MirrorPoint(88.0, 172.0)),
            MirrorBoneDefinition("prop_left", "arm_left", MirrorPoint(76.0, 160.0)),
            MirrorBoneDefinition("arm_right", "torso", MirrorPoint(168.0, 172.0)),
            MirrorBoneDefinition("prop_right", "arm_right", MirrorPoint(180.0, 160.0)),
            MirrorBoneDefinition("head", "torso", MirrorPoint(128.0, 126.0)),
            MirrorBoneDefinition("ear_left", "head", MirrorPoint(90.0, 74.0)),
            MirrorBoneDefinition("ear_right", "head", MirrorPoint(166.0, 74.0)),
            MirrorBoneDefinition("eyes", "head", MirrorPoint(128.0, 118.0)),
            MirrorBoneDefinition("brows", "head", MirrorPoint(128.0, 104.0)),
            MirrorBoneDefinition("nose_muzzle", "head", MirrorPoint(128.0, 132.0)),
            MirrorBoneDefinition("mouth", "head", MirrorPoint(128.0, 146.0)),
            MirrorBoneDefinition("glasses", "head", MirrorPoint(128.0, 118.0)),
            MirrorBoneDefinition("headwear", "head", MirrorPoint(128.0, 74.0)),
        )

    val DEFAULT_CLIP_MASKS: Map<String, MirrorClipMaskDefinition> =
        linkedMapOf(
            "crop_top_hair" to
                MirrorClipMaskDefinition(
                    maskId = "crop_top_hair",
                    targetSlots = linkedSetOf("hair_front", "hair_back"),
                    clipPathD = "M 40 76 Q 128 64 216 76 L 216 216 L 40 216 Z",
                ),
            "tuck_collar" to
                MirrorClipMaskDefinition(
                    maskId = "tuck_collar",
                    targetSlots = linkedSetOf("hair_back"),
                    clipPathD = "M 44 44 L 212 44 L 212 166 L 44 166 Z",
                ),
        )

    val CATALOG: MirrorCatalog by lazy {
        val partsMap = LinkedHashMap<String, MirrorPartDefinition>()
        for (p in buildAllParts()) partsMap[p.partId] = p
        val clipsMap = LinkedHashMap<String, MirrorAnimationClip>()
        for (c in MirrorStarterClips.buildAllClips()) clipsMap[c.clipId] = c
        MirrorCatalog(
            species = buildSpeciesProfiles(),
            parts = partsMap,
            clips = clipsMap,
            skeleton = DEFAULT_SKELETON,
            clipMasks = DEFAULT_CLIP_MASKS,
        )
    }

    fun exportCanonicalJson(): String {
        val cat = CATALOG
        val speciesObj = LinkedHashMap<String, CollabJsonValue>()
        for ((id, sp) in cat.species) {
            val dp = LinkedHashMap<String, CollabJsonValue>()
            for ((k, v) in sp.defaultParts) dp[k] = CollabJsonValue.Str(v)
            val dt = LinkedHashMap<String, CollabJsonValue>()
            for ((k, v) in sp.defaultTints) dt[k] = CollabJsonValue.Str(v)
            speciesObj[id] =
                CollabJsonValue.Obj(
                    linkedMapOf(
                        "defaultParts" to CollabJsonValue.Obj(dp),
                        "defaultTints" to CollabJsonValue.Obj(dt),
                        "displayName" to CollabJsonValue.Str(sp.displayName),
                        "speciesId" to CollabJsonValue.Str(sp.speciesId),
                    )
                )
        }
        val partsArr =
            cat.parts.values
                .sortedBy { it.partId }
                .map { MirrorPackCodec.partToJsonObj(it, includePartId = true) }
        val clipsArr = cat.clips.values.sortedBy { it.clipId }.map(MirrorPackCodec::clipToJsonObj)
        return CollabJsonValue.Obj(
                linkedMapOf(
                    "clips" to CollabJsonValue.Arr(clipsArr),
                    "format" to CollabJsonValue.Str("vipi-mirror-starter-animal-catalog-v1"),
                    "parts" to CollabJsonValue.Arr(partsArr),
                    "species" to CollabJsonValue.Obj(speciesObj),
                )
            )
            .toCanonicalJson()
    }

    fun gzippedByteSize(): Int = MirrorPackCodec.gzipBytes(exportCanonicalJson()).size

    private fun part(
        id: String,
        name: String,
        slot: String,
        bone: String,
        ax: Double = 128.0,
        ay: Double = 128.0,
        masks: List<String> = emptyList(),
        vararg paths: MirrorVectorPrimitive,
    ): MirrorPartDefinition =
        MirrorPartDefinition(
            partId = id,
            name = name,
            slot = slot,
            boneId = bone,
            anchorPoint = MirrorPoint(ax, ay),
            clipMaskIds = masks,
            paths = paths.toList(),
        )

    private fun fillStroke(
        d: String,
        fill: String?,
        stroke: String? = "line_ink",
        sw: Double = 3.0,
        rule: MirrorFillRule = MirrorFillRule.NONZERO,
        opacity: Double = 1.0,
    ): MirrorVectorPrimitive =
        MirrorVectorPrimitive(
            d = d,
            fillRole = fill,
            strokeRole = stroke,
            strokeWidth = if (stroke == null) 0.0 else sw,
            fillRule = rule,
            opacity = opacity,
        )

    private fun species(
        id: String,
        name: String,
        parts: Map<String, String>,
        fur1: String,
        fur2: String,
        innerEar: String,
        eye: String,
        accent1: String,
        accent2: String,
        bgSlot: String,
    ): Pair<String, MirrorSpeciesProfile> =
        id to
            MirrorSpeciesProfile(
                speciesId = id,
                displayName = name,
                defaultParts = LinkedHashMap(parts),
                defaultTints =
                    linkedMapOf(
                        "fur_primary" to fur1,
                        "fur_secondary" to fur2,
                        "inner_ear" to innerEar,
                        "eye" to eye,
                        "accent_primary" to accent1,
                        "accent_secondary" to accent2,
                        "line_ink" to "#352233",
                        "bg" to bgSlot,
                    ),
            )

    private fun buildSpeciesProfiles(): Map<String, MirrorSpeciesProfile> {
        val out = LinkedHashMap<String, MirrorSpeciesProfile>(6)
        out.putAll(buildWoodlandSpeciesProfiles())
        out.putAll(buildCompanionSpeciesProfiles())
        return out
    }

    private fun buildWoodlandSpeciesProfiles(): Map<String, MirrorSpeciesProfile> =
        linkedMapOf(
            species(
                "red_fox",
                "Red Fox",
                mapOf(
                    "bg_shape" to "bg_guava_disc",
                    "tail" to "tail_fox_brush",
                    "torso" to "torso_cozy_base",
                    "outfit_base" to "sweater",
                    "head" to "head_red_fox",
                    "ears_front" to "ears_red_fox",
                    "markings" to "markings_fox_cheeks",
                    "eyes" to "eyes_warm_almond",
                    "eyebrows" to "brows_soft_arc",
                    "nose_muzzle" to "muzzle_fox_snout",
                    "mouth" to "mouth_warm_smile",
                    "hair_front" to "hair_crown_tuft",
                ),
                "#D96B43",
                "#FFF3E4",
                "#F4BAAA",
                "#352233",
                "#873852",
                "#F6DB8D",
                "slot:0",
            ),
            species(
                "moon_bear",
                "Moon Bear",
                mapOf(
                    "bg_shape" to "bg_guava_disc",
                    "tail" to "tail_bear_pom",
                    "torso" to "torso_cozy_base",
                    "outfit_base" to "hoodie",
                    "head" to "head_moon_bear",
                    "ears_back" to "ears_moon_bear",
                    "markings" to "markings_bear_crescent",
                    "eyes" to "eyes_warm_almond",
                    "eyebrows" to "brows_soft_arc",
                    "nose_muzzle" to "muzzle_bear_round",
                    "mouth" to "mouth_warm_smile",
                ),
                "#4A3A47",
                "#F6DB8D",
                "#C38779",
                "#352233",
                "#873852",
                "#FFF4E9",
                "slot:1",
            ),
            species(
                "barn_owl",
                "Barn Owl",
                mapOf(
                    "bg_shape" to "bg_guava_disc",
                    "wings" to "wings_owl_folded",
                    "torso" to "torso_cozy_base",
                    "outfit_base" to "kimono_collar",
                    "head" to "head_barn_owl",
                    "ears_front" to "ears_owl_tufts",
                    "markings" to "markings_owl_heart_disc",
                    "eyes" to "eyes_chill_round",
                    "eyebrows" to "brows_curious_tilt",
                    "nose_muzzle" to "muzzle_owl_beak",
                    "mouth" to "mouth_calm_rest",
                ),
                "#C69C72",
                "#FFF8EF",
                "#E3D4C9",
                "#352233",
                "#64334E",
                "#F6DB8D",
                "slot:2",
            ),
        )

    private fun buildCompanionSpeciesProfiles(): Map<String, MirrorSpeciesProfile> =
        linkedMapOf(
            species(
                "calico_cat",
                "Calico Cat",
                mapOf(
                    "bg_shape" to "bg_guava_disc",
                    "tail" to "tail_cat_curl",
                    "torso" to "torso_cozy_base",
                    "outfit_base" to "sweater",
                    "head" to "head_calico_cat",
                    "ears_front" to "ears_calico_cat",
                    "markings" to "markings_calico_patches",
                    "eyes" to "eyes_warm_almond",
                    "eyebrows" to "brows_soft_arc",
                    "nose_muzzle" to "muzzle_cat_whiskers",
                    "mouth" to "mouth_warm_smile",
                    "hair_front" to "hair_crown_tuft",
                ),
                "#FFF5EA",
                "#D97E54",
                "#F4BAAA",
                "#41523B",
                "#873852",
                "#F6DB8D",
                "slot:3",
            ),
            species(
                "lop_rabbit",
                "Lop Rabbit",
                mapOf(
                    "bg_shape" to "bg_guava_disc",
                    "tail" to "tail_rabbit_puff",
                    "torso" to "torso_cozy_base",
                    "outfit_base" to "sweater",
                    "head" to "head_lop_rabbit",
                    "ears_front" to "ears_lop_rabbit",
                    "markings" to "markings_rabbit_blush",
                    "eyes" to "eyes_warm_almond",
                    "eyebrows" to "brows_soft_arc",
                    "nose_muzzle" to "muzzle_rabbit_nose",
                    "mouth" to "mouth_warm_smile",
                    "hair_front" to "hair_crown_tuft",
                ),
                "#EAD7C7",
                "#FFFDF8",
                "#F4BAAA",
                "#4A3528",
                "#873852",
                "#F6DB8D",
                "slot:3",
            ),
            species(
                "shiba_inu",
                "Shiba Inu",
                mapOf(
                    "bg_shape" to "bg_guava_disc",
                    "tail" to "tail_shiba_donut",
                    "torso" to "torso_cozy_base",
                    "outfit_base" to "hoodie",
                    "head" to "head_shiba_inu",
                    "ears_front" to "ears_shiba_inu",
                    "markings" to "markings_shiba_urajiro",
                    "eyes" to "eyes_happy_arc",
                    "eyebrows" to "brows_shiba_dots",
                    "nose_muzzle" to "muzzle_shiba_snout",
                    "mouth" to "mouth_warm_smile",
                ),
                "#DF9A57",
                "#FFF7EA",
                "#F4BAAA",
                "#352233",
                "#873852",
                "#F6DB8D",
                "slot:0",
            ),
        )

    private fun buildAllParts(): List<MirrorPartDefinition> =
        buildBackdropAndTorsoParts() +
            buildTailAndWingParts() +
            buildSpeciesHeadParts() +
            buildWoodlandEarParts() +
            buildCompanionEarParts() +
            buildSpeciesMarkingParts() +
            buildSpeciesMuzzleParts() +
            buildEyeParts() +
            buildBrowParts() +
            buildMouthGlassesAndHairParts() +
            buildOutfitParts() +
            buildHeadwearParts() +
            buildHandPropParts()

    private fun buildBackdropAndTorsoParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "bg_guava_disc",
                "Guava Watercolor Disc",
                "bg_shape",
                "root",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 28 C 183.2 28 228 72.8 228 128 C 228 183.2 183.2 228 128 228 C 72.8 228 28 183.2 28 128 C 28 72.8 72.8 28 128 28 Z",
                            "bg",
                            sw = 2.0,
                        )
                    ),
            ),
            part(
                "aura_morning_halo",
                "Morning Halo Ring",
                "aura_back",
                "root",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 42 C 175.5 42 214 80.5 214 128 C 214 175.5 175.5 214 128 214 C 80.5 214 42 175.5 42 128 C 42 80.5 80.5 42 128 42 Z",
                            null,
                            "accent_secondary",
                            3.0,
                            opacity = 0.75,
                        )
                    ),
            ),
            part(
                "torso_cozy_base",
                "Humanoid Animal Torso",
                "torso",
                "torso",
                128.0,
                184.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 78 214 C 80 172 98 158 128 158 C 158 158 176 172 178 214 C 163 223 146 228 128 228 C 110 228 93 223 78 214 Z",
                            "fur_primary",
                        )
                    ),
            ),
        )

    private fun buildTailAndWingParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "tail_fox_brush",
                "Fluffy Fox Brush Tail",
                "tail",
                "tail",
                96.0,
                194.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 92 198 C 58 196 42 170 50 148 C 60 138 78 150 96 184 Z",
                            "fur_primary",
                        ),
                        fillStroke(
                            "M 50 148 C 56 140 68 144 72 156 Q 58 160 50 148 Z",
                            "fur_secondary",
                            sw = 2.5,
                        ),
                    ),
            ),
            part(
                "tail_bear_pom",
                "Moon Bear Round Tail",
                "tail",
                "tail",
                96.0,
                194.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 82 190 C 68 188 66 170 80 168 C 92 168 94 184 82 190 Z",
                            "fur_primary",
                        )
                    ),
            ),
            part(
                "tail_cat_curl",
                "Calico Curved Tail",
                "tail",
                "tail",
                96.0,
                194.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 88 196 C 58 192 52 156 66 144 C 74 138 82 146 76 158 C 70 170 76 184 92 188 Z",
                            "fur_secondary",
                        )
                    ),
            ),
            part(
                "tail_rabbit_puff",
                "Cotton Puff Tail",
                "tail",
                "tail",
                96.0,
                194.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 80 192 C 64 190 62 170 78 166 C 92 164 94 186 80 192 Z",
                            "fur_secondary",
                            sw = 2.8,
                        )
                    ),
            ),
            part(
                "tail_shiba_donut",
                "Shiba Curled Donut Tail",
                "tail",
                "tail",
                96.0,
                194.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 86 190 C 60 186 56 156 76 150 C 92 146 96 168 84 176 Z",
                            "fur_primary",
                        )
                    ),
            ),
            part(
                "wings_owl_folded",
                "Barn Owl Folded Wings",
                "wings",
                "wings",
                128.0,
                168.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 82 166 C 60 174 58 198 74 211 C 90 222 108 227 128 227 C 148 227 166 222 182 211 C 198 198 196 174 174 166 Z",
                            "fur_primary",
                        )
                    ),
            ),
        )

    private fun buildSpeciesHeadParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "head_red_fox",
                "Red Fox Head",
                "head",
                "head",
                128.0,
                126.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 74 C 166 74 188 102 184 132 C 180 156 154 168 128 168 C 102 168 76 156 72 132 C 68 102 90 74 128 74 Z",
                            "fur_primary",
                            sw = 3.2,
                        )
                    ),
            ),
            part(
                "head_moon_bear",
                "Moon Bear Head",
                "head",
                "head",
                128.0,
                126.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 74 C 168 74 186 98 186 128 C 186 156 162 170 128 170 C 94 170 70 156 70 128 C 70 98 88 74 128 74 Z",
                            "fur_primary",
                            sw = 3.2,
                        )
                    ),
            ),
            part(
                "head_calico_cat",
                "Calico Cat Head",
                "head",
                "head",
                128.0,
                126.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 76 C 164 76 184 100 182 128 C 180 154 156 166 128 166 C 100 166 76 154 74 128 C 72 100 92 76 128 76 Z",
                            "fur_primary",
                            sw = 3.2,
                        )
                    ),
            ),
            part(
                "head_barn_owl",
                "Barn Owl Head",
                "head",
                "head",
                128.0,
                126.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 72 C 168 72 186 98 184 130 C 182 156 158 168 128 168 C 98 168 74 156 72 130 C 70 98 88 72 128 72 Z",
                            "fur_primary",
                            sw = 3.2,
                        )
                    ),
            ),
            part(
                "head_lop_rabbit",
                "Lop Rabbit Head",
                "head",
                "head",
                128.0,
                126.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 78 C 162 78 180 102 180 130 C 180 154 158 168 128 168 C 98 168 76 154 76 130 C 76 102 94 78 128 78 Z",
                            "fur_primary",
                            sw = 3.2,
                        )
                    ),
            ),
            part(
                "head_shiba_inu",
                "Shiba Inu Head",
                "head",
                "head",
                128.0,
                126.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 74 C 166 74 186 100 184 130 C 182 156 158 168 128 168 C 98 168 74 156 72 130 C 70 100 90 74 128 74 Z",
                            "fur_primary",
                            sw = 3.2,
                        )
                    ),
            ),
        )

    private fun buildWoodlandEarParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "ears_red_fox",
                "Red Fox Pointed Ears",
                "ears_front",
                "ear_left",
                128.0,
                74.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 78 96 L 68 46 L 106 76 Z M 178 96 L 188 46 L 150 76 Z",
                            "fur_primary",
                            sw = 3.2,
                        ),
                        fillStroke(
                            "M 82 88 L 75 56 L 99 76 Z M 174 88 L 181 56 L 157 76 Z",
                            "inner_ear",
                            null,
                        ),
                    ),
            ),
            part(
                "ears_moon_bear",
                "Moon Bear Rounded Ears",
                "ears_back",
                "ear_left",
                128.0,
                74.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 72 90 C 62 74 74 56 92 62 C 102 66 104 78 98 88 Z M 184 90 C 194 74 182 56 164 62 C 154 66 152 78 158 88 Z",
                            "fur_primary",
                            sw = 3.2,
                        ),
                        fillStroke(
                            "M 78 84 C 72 74 80 64 90 68 C 96 72 96 78 92 84 Z M 178 84 C 184 74 176 64 166 68 C 160 72 160 78 164 84 Z",
                            "inner_ear",
                            null,
                        ),
                    ),
            ),
            part(
                "ears_owl_tufts",
                "Barn Owl Feather Tufts",
                "ears_front",
                "ear_left",
                128.0,
                74.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 82 82 Q 68 62 76 54 Q 94 60 102 76 Z M 174 82 Q 188 62 180 54 Q 162 60 154 76 Z",
                            "fur_primary",
                        )
                    ),
            ),
        )

    private fun buildCompanionEarParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "ears_calico_cat",
                "Calico Cat Ears",
                "ears_front",
                "ear_right",
                128.0,
                74.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 78 94 L 74 52 L 108 76 Z M 178 94 L 182 52 L 148 76 Z",
                            "fur_secondary",
                            sw = 3.2,
                        ),
                        fillStroke(
                            "M 83 88 L 80 62 L 101 77 Z M 173 88 L 176 62 L 155 77 Z",
                            "inner_ear",
                            null,
                        ),
                    ),
            ),
            part(
                "ears_lop_rabbit",
                "Velvet Lop Rabbit Ears",
                "ears_front",
                "ear_left",
                128.0,
                82.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 84 88 C 62 92 54 134 66 158 C 76 168 88 152 86 118 Z M 172 88 C 194 92 202 134 190 158 C 180 168 168 152 170 118 Z",
                            "fur_primary",
                            sw = 3.2,
                        ),
                        fillStroke(
                            "M 78 102 C 66 110 64 138 72 150 C 78 152 82 140 80 116 Z M 178 102 C 190 110 192 138 184 150 C 178 152 174 140 176 116 Z",
                            "inner_ear",
                            null,
                        ),
                    ),
            ),
            part(
                "ears_shiba_inu",
                "Shiba Pricked Ears",
                "ears_front",
                "ear_right",
                128.0,
                74.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 80 92 L 72 54 L 106 76 Z M 176 92 L 184 54 L 150 76 Z",
                            "fur_primary",
                            sw = 3.2,
                        ),
                        fillStroke(
                            "M 84 86 L 78 62 L 100 77 Z M 172 86 L 178 62 L 156 77 Z",
                            "fur_secondary",
                            null,
                        ),
                    ),
            ),
        )

    private fun buildSpeciesMarkingParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "markings_fox_cheeks",
                "Fox Cream Cheek Mask",
                "markings",
                "head",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 74 132 Q 100 122 128 136 Q 156 122 182 132 C 176 156 152 168 128 168 C 104 168 80 156 74 132 Z",
                            "fur_secondary",
                            null,
                        )
                    ),
            ),
            part(
                "markings_bear_crescent",
                "Moon Bear Chest Crescent",
                "markings",
                "torso",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 106 168 Q 128 186 150 168 Q 128 198 106 168 Z",
                            "fur_secondary",
                            sw = 2.0,
                        )
                    ),
            ),
            part(
                "markings_calico_patches",
                "Calico Forehead & Cheek Patches",
                "markings",
                "head",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 84 88 C 98 78 114 82 110 98 C 104 108 86 106 84 88 Z",
                            "fur_secondary",
                            null,
                        ),
                        fillStroke(
                            "M 154 90 C 168 84 178 96 174 110 C 164 114 152 104 154 90 Z",
                            "line_ink",
                            null,
                            opacity = 0.82,
                        ),
                    ),
            ),
            part(
                "markings_owl_heart_disc",
                "Barn Owl Heart Facial Disc",
                "markings",
                "head",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 96 C 114 82 82 90 82 122 C 82 148 106 162 128 164 C 150 162 174 148 174 122 C 174 90 142 82 128 96 Z",
                            "fur_secondary",
                            sw = 2.2,
                        )
                    ),
            ),
            part(
                "markings_rabbit_blush",
                "Soft Guava Cheek Blush",
                "markings",
                "head",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 88 134 C 96 130 104 134 102 140 C 98 144 88 142 88 134 Z M 154 134 C 162 130 170 134 168 140 C 164 144 154 142 154 134 Z",
                            "inner_ear",
                            null,
                            opacity = 0.75,
                        )
                    ),
            ),
            part(
                "markings_shiba_urajiro",
                "Shiba Cream Urajiro Cheeks",
                "markings",
                "head",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 76 130 Q 102 120 128 132 Q 154 120 180 130 C 176 154 154 168 128 168 C 102 168 80 154 76 130 Z",
                            "fur_secondary",
                            null,
                        )
                    ),
            ),
        )

    private fun buildSpeciesMuzzleParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "muzzle_fox_snout",
                "Fox Button Nose",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 121 130 Q 128 126 135 130 Q 128 138 121 130 Z",
                            "line_ink",
                            null,
                        )
                    ),
            ),
            part(
                "muzzle_bear_round",
                "Bear Cream Snout",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 122 C 144 122 150 134 146 146 C 142 154 114 154 110 146 C 106 134 112 122 128 122 Z",
                            "fur_secondary",
                            sw = 2.2,
                        ),
                        fillStroke(
                            "M 121 130 Q 128 126 135 130 Q 128 137 121 130 Z",
                            "line_ink",
                            null,
                        ),
                    ),
            ),
            part(
                "muzzle_cat_whiskers",
                "Cat Pink Nose & Whiskers",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        fillStroke("M 123 130 L 133 130 L 128 136 Z", "inner_ear", sw = 2.0),
                        fillStroke(
                            "M 68 128 L 88 131 M 68 136 L 88 136 M 188 128 L 168 131 M 188 136 L 168 136",
                            null,
                            sw = 2.2,
                        ),
                    ),
            ),
            part(
                "muzzle_owl_beak",
                "Barn Owl Diamond Beak",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 128 124 L 135 134 L 128 144 L 121 134 Z",
                            "accent_secondary",
                            sw = 2.4,
                        )
                    ),
            ),
            part(
                "muzzle_rabbit_nose",
                "Rabbit Y-Nose",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 123 130 Q 128 135 133 130 M 128 133 L 128 140",
                            null,
                            sw = 2.5,
                        )
                    ),
            ),
            part(
                "muzzle_shiba_snout",
                "Shiba Nose",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 122 129 Q 128 125 134 129 Q 128 137 122 129 Z",
                            "line_ink",
                            null,
                        )
                    ),
            ),
        )

    private fun buildEyeParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "eyes_warm_almond",
                "Warm Almond Eyes",
                "eyes",
                "eyes",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 102 113 C 107.5 113 111 117.5 111 122 C 111 126.5 107.5 131 102 131 C 96.5 131 93 126.5 93 122 C 93 117.5 96.5 113 102 113 Z M 154 113 C 159.5 113 163 117.5 163 122 C 163 126.5 159.5 131 154 131 C 148.5 131 145 126.5 145 122 C 145 117.5 148.5 113 154 113 Z",
                            "eye",
                            null,
                        ),
                        fillStroke(
                            "M 104.5 116 C 106.5 116 108 117.5 108 119.5 C 108 121.5 106.5 123 104.5 123 C 102.5 123 101 121.5 101 119.5 C 101 117.5 102.5 116 104.5 116 Z M 156.5 116 C 158.5 116 160 117.5 160 119.5 C 160 121.5 158.5 123 156.5 123 C 154.5 123 153 121.5 153 119.5 C 153 117.5 154.5 116 156.5 116 Z",
                            "#FFFDF8",
                            null,
                        ),
                    ),
            ),
            part(
                "eyes_happy_arc",
                "Happy Crescent Eyes",
                "eyes",
                "eyes",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 94 122 Q 102 112 110 122 M 146 122 Q 154 112 162 122",
                            null,
                            "eye",
                            3.2,
                        )
                    ),
            ),
            part(
                "eyes_sleepy_closed",
                "Sleepy Closed Eyes",
                "eyes",
                "eyes",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 94 120 Q 102 128 110 120 M 146 120 Q 154 128 162 120",
                            null,
                            "eye",
                            3.0,
                        )
                    ),
            ),
            part(
                "eyes_chill_round",
                "Owl Round Gaze",
                "eyes",
                "eyes",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 102 112 C 109 112 114 117 114 123 C 114 129 109 134 102 134 C 95 134 90 129 90 123 C 90 117 95 112 102 112 Z M 154 112 C 161 112 166 117 166 123 C 166 129 161 134 154 134 C 147 134 142 129 142 123 C 142 117 147 112 154 112 Z",
                            "eye",
                            null,
                        ),
                        fillStroke(
                            "M 105 115.5 C 107.2 115.5 109 117.3 109 119.5 C 109 121.7 107.2 123.5 105 123.5 C 102.8 123.5 101 121.7 101 119.5 C 101 117.3 102.8 115.5 105 115.5 Z M 157 115.5 C 159.2 115.5 161 117.3 161 119.5 C 161 121.7 159.2 123.5 157 123.5 C 154.8 123.5 153 121.7 153 119.5 C 153 117.3 154.8 115.5 157 115.5 Z",
                            "#FFFDF8",
                            null,
                        ),
                    ),
            ),
            part(
                "eyes_blink_line",
                "Soft Blink Frame",
                "eyes",
                "eyes",
                paths =
                    arrayOf(fillStroke("M 94 122 L 110 122 M 146 122 L 162 122", null, "eye", 3.0)),
            ),
        )

    private fun buildBrowParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "brows_soft_arc",
                "Soft Relaxed Brows",
                "eyebrows",
                "brows",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 94 104 Q 102 100 110 104 M 146 104 Q 154 100 162 104",
                            null,
                            sw = 2.6,
                        )
                    ),
            ),
            part(
                "brows_curious_tilt",
                "Curious Raised Brow",
                "eyebrows",
                "brows",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 94 105 Q 102 102 110 105 M 146 101 Q 154 96 162 102",
                            null,
                            sw = 2.8,
                        )
                    ),
            ),
            part(
                "brows_shiba_dots",
                "Shiba Cream Brow Pips",
                "eyebrows",
                "brows",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 100 102 C 104 100 108 102 106 106 C 102 108 98 106 100 102 Z M 150 102 C 154 100 158 102 156 106 C 152 108 148 106 150 102 Z",
                            "fur_secondary",
                            sw = 1.8,
                        )
                    ),
            ),
        )

    private fun buildMouthGlassesAndHairParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "mouth_warm_smile",
                "Warm Editorial Smile",
                "mouth",
                "mouth",
                paths = arrayOf(fillStroke("M 118 144 Q 128 152 138 144", null, sw = 2.8)),
            ),
            part(
                "mouth_sip_smile",
                "Cozy Matcha Sip",
                "mouth",
                "mouth",
                paths = arrayOf(fillStroke("M 122 145 Q 128 150 134 145", null, sw = 2.8)),
            ),
            part(
                "mouth_calm_rest",
                "Calm Restful Mouth",
                "mouth",
                "mouth",
                paths = arrayOf(fillStroke("M 123 146 Q 128 148 133 146", null, sw = 2.4)),
            ),
            part(
                "mouth_talk_mid",
                "Walkie Talk Syllable Mid",
                "mouth",
                "mouth",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 120 144 Q 128 142 136 144 Q 128 154 120 144 Z",
                            "accent_primary",
                            sw = 2.4,
                        )
                    ),
            ),
            part(
                "mouth_talk_open",
                "Walkie Talk Syllable Open",
                "mouth",
                "mouth",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 118 142 Q 128 140 138 142 C 138 154 118 154 118 142 Z",
                            "accent_primary",
                            sw = 2.6,
                        )
                    ),
            ),
            part(
                "glasses_round_wire",
                "Round Wire Glasses",
                "glasses",
                "glasses",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 102 108 C 110 108 116 114 116 122 C 116 130 110 136 102 136 C 94 136 88 130 88 122 C 88 114 94 108 102 108 Z M 154 108 C 162 108 168 114 168 122 C 168 130 162 136 154 136 C 146 136 140 130 140 122 C 140 114 146 108 154 108 Z M 116 122 L 140 122",
                            null,
                            sw = 2.6,
                        )
                    ),
            ),
            part(
                "glasses_sun_shades",
                "Guava Sun Shades",
                "glasses",
                "glasses",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 86 112 L 118 112 L 114 132 L 90 132 Z M 138 112 L 170 112 L 166 132 L 142 132 Z M 118 118 L 138 118",
                            "line_ink",
                            "accent_secondary",
                            2.2,
                            opacity = 0.9,
                        )
                    ),
            ),
            part(
                "hair_crown_tuft",
                "Fluffy Crown Tuft",
                "hair_front",
                "head",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 116 78 Q 124 58 132 72 Q 140 60 142 78 Z",
                            "fur_primary",
                            sw = 2.6,
                        )
                    ),
            ),
        )

    private fun buildOutfitParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "sweater",
                "Ribbed Cozy Sweater",
                "outfit_base",
                "torso",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 78 214 C 80 173 98 160 128 160 C 158 160 176 173 178 214 C 163 223 146 228 128 228 C 110 228 93 223 78 214 Z",
                            "accent_primary",
                        ),
                        fillStroke("M 104 164 Q 128 178 152 164", null, "accent_secondary", 3.2),
                    ),
            ),
            part(
                "hoodie",
                "Relaxed Drawstring Hoodie",
                "outfit_base",
                "torso",
                masks = listOf("tuck_collar"),
                paths =
                    arrayOf(
                        fillStroke(
                            "M 76 213 C 78 171 96 158 128 158 C 160 158 178 171 180 213 C 164 223 147 228 128 228 C 109 228 92 223 76 213 Z",
                            "accent_primary",
                        ),
                        fillStroke(
                            "M 98 163 Q 128 176 158 163 M 116 171 L 116 196 M 140 171 L 140 196",
                            null,
                            "accent_secondary",
                            2.6,
                        ),
                    ),
            ),
            part(
                "kimono_collar",
                "Layered Kimono Wrap Collar",
                "outfit_base",
                "torso",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 78 214 C 80 173 98 160 128 160 C 158 160 176 173 178 214 C 163 223 146 228 128 228 C 110 228 93 223 78 214 Z",
                            "accent_primary",
                        ),
                        fillStroke(
                            "M 104 162 L 138 227 M 152 162 L 121 204",
                            null,
                            "accent_secondary",
                            3.4,
                        ),
                    ),
            ),
        )

    private fun buildHeadwearParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "beret",
                "Autumn Guava Beret",
                "headwear",
                "headwear",
                128.0,
                68.0,
                listOf("crop_top_hair"),
                fillStroke(
                    "M 74 82 C 74 52 112 40 154 45 C 182 49 192 67 182 82 Q 128 73 74 82 Z",
                    "accent_primary",
                ),
                fillStroke("M 128 43 Q 132 35 138 37", null, sw = 3.0),
            ),
            part(
                "beanie",
                "Knit Cuffed Beanie",
                "headwear",
                "headwear",
                128.0,
                68.0,
                listOf("crop_top_hair"),
                fillStroke(
                    "M 80 84 C 82 50 104 40 128 40 C 152 40 174 50 176 84 Z",
                    "accent_primary",
                ),
                fillStroke(
                    "M 76 86 Q 128 76 180 86 L 178 74 Q 128 66 78 74 Z",
                    "accent_secondary",
                    sw = 2.6,
                ),
            ),
            part(
                "hijab",
                "Soft Draped Hijab",
                "headwear",
                "headwear",
                128.0,
                96.0,
                listOf("crop_top_hair", "tuck_collar"),
                fillStroke(
                    "M 128 50 C 180 50 198 78 192 142 C 188 176 164 190 128 190 C 92 190 68 176 64 142 C 58 78 76 50 128 50 M 128 78 C 98 78 82 100 84 130 C 86 154 104 166 128 166 C 152 166 170 154 172 130 C 174 100 158 78 128 78 Z",
                    "accent_primary",
                    rule = MirrorFillRule.EVENODD,
                ),
                fillStroke(
                    "M 78 158 Q 128 180 178 158",
                    null,
                    "accent_secondary",
                    2.4,
                    opacity = 0.85,
                ),
            ),
            part(
                "sunhat",
                "Woven Brim Sunhat",
                "headwear",
                "headwear",
                128.0,
                68.0,
                listOf("crop_top_hair"),
                fillStroke(
                    "M 54 84 Q 128 66 202 84 Q 128 96 54 84 Z",
                    "accent_secondary",
                    sw = 2.8,
                ),
                fillStroke(
                    "M 86 78 C 88 50 108 44 128 44 C 148 44 168 50 170 78 Z",
                    "accent_secondary",
                    sw = 2.8,
                ),
                fillStroke(
                    "M 86 78 Q 128 71 170 78 L 169 70 Q 128 64 87 70 Z",
                    "accent_primary",
                    sw = 2.4,
                ),
            ),
            part(
                "turban",
                "Pleated Wrapped Turban",
                "headwear",
                "headwear",
                128.0,
                68.0,
                listOf("crop_top_hair"),
                fillStroke(
                    "M 76 88 C 72 54 100 42 128 44 C 156 42 184 54 180 88 Q 128 72 76 88 Z",
                    "accent_primary",
                ),
                fillStroke(
                    "M 86 70 Q 128 54 170 70 M 96 58 Q 128 48 160 58",
                    null,
                    "accent_secondary",
                    2.2,
                ),
            ),
        )

    private fun buildHandPropParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "matcha_cup",
                "Steaming Ceramic Matcha Cup",
                "prop_hand",
                "prop_right",
                180.0,
                164.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 166 158 L 196 158 L 192 184 Q 181 190 170 184 Z",
                            "accent_secondary",
                            sw = 2.6,
                        ),
                        fillStroke(
                            "M 168 166 L 194 166 L 193 174 L 169 174 Z",
                            "accent_primary",
                            sw = 2.0,
                        ),
                        fillStroke(
                            "M 177 150 Q 174 141 179 133 M 187 150 Q 190 141 185 133",
                            null,
                            sw = 2.0,
                            opacity = 0.78,
                        ),
                    ),
            ),
            part(
                "headphones",
                "Over-Ear Studio Headphones",
                "prop_hand",
                "head",
                128.0,
                118.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 68 122 C 64 68 94 48 128 48 C 162 48 192 68 188 122",
                            null,
                            "accent_primary",
                            4.4,
                        ),
                        fillStroke(
                            "M 68 108 C 73 108 76 112 76 118 L 76 132 C 76 138 73 142 68 142 C 63 142 60 138 60 132 L 60 118 C 60 112 63 108 68 108 Z M 188 108 C 193 108 196 112 196 118 L 196 132 C 196 138 193 142 188 142 C 183 142 180 138 180 132 L 180 118 C 180 112 183 108 188 108 Z",
                            "accent_primary",
                            sw = 2.6,
                        ),
                    ),
            ),
            part(
                "lantern",
                "Warm Twilight Paper Lantern",
                "prop_hand",
                "prop_right",
                186.0,
                156.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 186 144 C 202 144 204 174 186 176 C 168 174 170 144 186 144 Z",
                            "accent_secondary",
                            sw = 2.6,
                        ),
                        fillStroke(
                            "M 186 131 L 186 144 M 179 144 L 193 144 M 180 176 L 192 176 M 186 176 L 186 186",
                            "accent_primary",
                            sw = 2.4,
                        ),
                        fillStroke(
                            "M 173 155 Q 186 159 199 155 M 173 165 Q 186 169 199 165",
                            null,
                            "accent_primary",
                            1.6,
                            opacity = 0.65,
                        ),
                    ),
            ),
            part(
                "crescent_moon",
                "Sleepy Crescent Moon Charm",
                "prop_hand",
                "prop_left",
                60.0,
                128.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 64 110 C 46 113 42 135 58 145 C 65 149 72 147 76 143 C 62 143 56 127 64 110 Z",
                            "accent_secondary",
                            sw = 2.4,
                        )
                    ),
            ),
        )
}
