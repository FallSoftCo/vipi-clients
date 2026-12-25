package co.fallsoft.vipi.mirror

import co.fallsoft.vipi.chat.CollabJsonValue

/**
 * Compiled v2 storybook-risograph starter humanoid-animal catalog (`< 40 KB` gzipped) with 6 Guava
 * & Ink species, multi-stop linear/radial gradients, soft inter-layer contact shadows, modular
 * wardrobe (`beret`, `beanie`, `hijab`, `sunhat`, `turban`, `sweater`, `hoodie`, `kimono_collar`,
 * `scarf_coat`), hand props (`matcha_cup`, `headphones`, `lantern`, `crescent_moon`, `open_book`,
 * `umbrella_rain`, `ramen_bowl`), ambient FX (`fx_steam_curls`, `fx_music_notes`,
 * `fx_sparkles_joy`, `fx_rain_drops`, `fx_sleepy_zzz`), and 12 living clips.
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

    internal fun part(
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

    internal fun fillStroke(
        d: String,
        fill: String?,
        stroke: String? = "line_ink",
        sw: Double = 2.4,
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

    internal fun gradStroke(
        d: String,
        gradient: MirrorGradientSpec,
        stroke: String? = "line_ink",
        sw: Double = 2.4,
        opacity: Double = 1.0,
        shadow: MirrorShadowSpec? = null,
        rule: MirrorFillRule = MirrorFillRule.NONZERO,
    ): MirrorVectorPrimitive =
        MirrorVectorPrimitive(
            d = d,
            fillRole = null,
            strokeRole = stroke,
            strokeWidth = if (stroke == null) 0.0 else sw,
            fillRule = rule,
            opacity = opacity,
            fillGradient = gradient,
            shadow = shadow,
        )

    internal fun linGrad(
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
        c0: String,
        c1: String,
        c2: String? = null,
    ): MirrorGradientSpec =
        MirrorGradientSpec(
            kind = MirrorGradientKind.LINEAR,
            x0 = x0,
            y0 = y0,
            x1 = x1,
            y1 = y1,
            stops =
                if (c2 == null) {
                    listOf(MirrorGradientStop(0.0, c0), MirrorGradientStop(1.0, c1))
                } else {
                    listOf(
                        MirrorGradientStop(0.0, c0),
                        MirrorGradientStop(0.55, c1),
                        MirrorGradientStop(1.0, c2),
                    )
                },
        )

    internal fun radGrad(
        cx: Double,
        cy: Double,
        r: Double,
        vararg stops: MirrorGradientStop,
    ): MirrorGradientSpec =
        MirrorGradientSpec(MirrorGradientKind.RADIAL, cx, cy, 0.0, 0.0, r, stops.toList())

    internal fun ellipseD(cx: Double, cy: Double, rx: Double, ry: Double): String {
        val kx = rx * 0.5522
        val ky = ry * 0.5522
        fun f(v: Double): String = String.format(java.util.Locale.ROOT, "%.1f", v)
        return "M ${f(cx)} ${f(cy - ry)} C ${f(cx + kx)} ${f(cy - ry)} ${f(cx + rx)} ${f(cy - ky)} ${f(cx + rx)} ${f(cy)} C ${f(cx + rx)} ${f(cy + ky)} ${f(cx + kx)} ${f(cy + ry)} ${f(cx)} ${f(cy + ry)} C ${f(cx - kx)} ${f(cy + ry)} ${f(cx - rx)} ${f(cy + ky)} ${f(cx - rx)} ${f(cy)} C ${f(cx - rx)} ${f(cy - ky)} ${f(cx - kx)} ${f(cy - ry)} ${f(cx)} ${f(cy - ry)} Z"
    }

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
                        "line_ink" to "#3B242D",
                        "bg" to bgSlot,
                    ),
            )

    private fun buildSpeciesProfiles(): Map<String, MirrorSpeciesProfile> =
        linkedMapOf<String, MirrorSpeciesProfile>().apply {
            putAll(buildWoodlandProfiles())
            putAll(buildCompanionProfiles())
        }

    private fun buildWoodlandProfiles(): Map<String, MirrorSpeciesProfile> =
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
                "#D86E42",
                "#FFF3E2",
                "#F2B3A0",
                "#3A2229",
                "#8A455A",
                "#F4D688",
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
                "#534149",
                "#F3DB99",
                "#C69386",
                "#352128",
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
                "#C8A17A",
                "#FFF7EC",
                "#E6D3C3",
                "#38222B",
                "#6A3B54",
                "#ECC978",
                "slot:2",
            ),
        )

    private fun buildCompanionProfiles(): Map<String, MirrorSpeciesProfile> =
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
                    "mouth" to "mouth_cat_w",
                ),
                "#FDF3E7",
                "#DA8052",
                "#F1AEA0",
                "#3C4F38",
                "#8A455A",
                "#F4D688",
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
                    "mouth" to "mouth_cat_w",
                ),
                "#EBD7C7",
                "#FFFDF7",
                "#F2B3A6",
                "#4B352C",
                "#8A455A",
                "#F4D688",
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
                "#DF9B57",
                "#FFF6E8",
                "#F2B3A0",
                "#3B242D",
                "#7D4256",
                "#F4D688",
                "slot:0",
            ),
        )

    private fun buildAllParts(): List<MirrorPartDefinition> =
        buildBackdropAndTorsoParts() +
            buildTailAndWingParts() +
            MirrorStarterSpeciesArt.buildAllSpeciesArtParts() +
            buildEyewearParts() +
            buildOutfitParts() +
            MirrorStarterWardrobeArt.buildHeadwearParts() +
            MirrorStarterWardrobeArt.buildHandPropParts() +
            MirrorStarterWardrobeArt.buildAmbientFxParts()

    private fun buildBackdropAndTorsoParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "bg_guava_disc",
                "Guava Watercolor Disc",
                "bg_shape",
                "root",
                paths =
                    arrayOf(
                        gradStroke(
                            ellipseD(128.0, 128.0, 100.0, 100.0),
                            radGrad(
                                128.0,
                                118.0,
                                120.0,
                                MirrorGradientStop(0.0, "bg:+0.28"),
                                MirrorGradientStop(0.65, "bg"),
                                MirrorGradientStop(1.0, "bg:-0.08"),
                            ),
                            stroke = "bg:-0.18",
                            sw = 1.4,
                        ),
                        gradStroke(
                            ellipseD(84.0, 88.0, 52.0, 44.0),
                            radGrad(
                                84.0,
                                88.0,
                                52.0,
                                MirrorGradientStop(0.0, "bg:+0.46", 0.34),
                                MirrorGradientStop(1.0, "bg:+0.20", 0.0),
                            ),
                            stroke = null,
                        ),
                        gradStroke(
                            ellipseD(172.0, 96.0, 46.0, 38.0),
                            radGrad(
                                172.0,
                                96.0,
                                46.0,
                                MirrorGradientStop(0.0, "bg:-0.14", 0.22),
                                MirrorGradientStop(1.0, "bg:-0.14", 0.0),
                            ),
                            stroke = null,
                        ),
                        gradStroke(
                            ellipseD(156.0, 174.0, 54.0, 42.0),
                            radGrad(
                                156.0,
                                174.0,
                                54.0,
                                MirrorGradientStop(0.0, "bg:-0.18", 0.24),
                                MirrorGradientStop(1.0, "bg:-0.18", 0.0),
                            ),
                            stroke = null,
                        ),
                        gradStroke(
                            ellipseD(86.0, 170.0, 44.0, 36.0),
                            radGrad(
                                86.0,
                                170.0,
                                44.0,
                                MirrorGradientStop(0.0, "bg:+0.32", 0.24),
                                MirrorGradientStop(1.0, "bg:+0.10", 0.0),
                            ),
                            stroke = null,
                        ),
                    ),
            ),
            part(
                "aura_morning_halo",
                "Morning Halo Ring",
                "aura_back",
                "root",
                paths =
                    arrayOf(
                        gradStroke(
                            ellipseD(128.0, 124.0, 86.0, 86.0),
                            radGrad(
                                128.0,
                                124.0,
                                86.0,
                                MirrorGradientStop(0.0, "accent_secondary:+0.35", 0.40),
                                MirrorGradientStop(0.75, "accent_secondary", 0.14),
                                MirrorGradientStop(1.0, "accent_secondary", 0.0),
                            ),
                            stroke = "accent_secondary:+0.10",
                            sw = 1.5,
                            opacity = 0.85,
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
                        gradStroke(
                            "M 76 210 C 78 171 98 158 128 158 C 158 158 178 171 180 210 C 165 221 147 227 128 227 C 109 227 91 221 76 210 Z",
                            linGrad(
                                102.0,
                                158.0,
                                162.0,
                                224.0,
                                "fur_primary:+0.16",
                                "fur_primary",
                                "fur_primary:-0.16",
                            ),
                            sw = 2.4,
                        )
                    ),
            ),
        )

    private fun buildTailAndWingParts(): List<MirrorPartDefinition> =
        buildTailPartsA() + buildTailPartsB()

    private fun buildTailPartsA(): List<MirrorPartDefinition> =
        listOf(
            part(
                "tail_fox_brush",
                "Fluffy Fox Brush Tail",
                "tail",
                "tail",
                162.0,
                194.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 162 203 C 187 193 212 160 204 121 C 193 111 174 132 162 178 Z",
                            linGrad(
                                168.0,
                                118.0,
                                206.0,
                                198.0,
                                "fur_primary:+0.22",
                                "fur_primary",
                                "fur_primary:-0.18",
                            ),
                            sw = 2.3,
                            shadow = MirrorShadowSpec(2.0, 4.0, 5.0, "line_ink", 0.16),
                        ),
                        gradStroke(
                            "M 204 121 C 199 113 186 117 181 131 Q 187 129 189 136 Q 195 133 198 140 Q 203 137 205 143 C 207 134 206 126 204 121 Z",
                            linGrad(
                                182.0,
                                114.0,
                                205.0,
                                140.0,
                                "fur_secondary:+0.24",
                                "fur_secondary",
                                "fur_secondary:-0.08",
                            ),
                            stroke = "line_ink",
                            sw = 1.6,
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
                        gradStroke(
                            ellipseD(78.0, 179.0, 13.0, 12.0),
                            radGrad(
                                74.0,
                                174.0,
                                15.0,
                                MirrorGradientStop(0.0, "fur_primary:+0.24"),
                                MirrorGradientStop(1.0, "fur_primary:-0.16"),
                            ),
                            sw = 2.3,
                        )
                    ),
            ),
            part(
                "tail_cat_curl",
                "Calico Curved Tail",
                "tail",
                "tail",
                162.0,
                194.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 164 198 C 192 192 204 162 194 139 C 188 128 176 132 180 144 C 186 158 178 180 158 188 Z",
                            linGrad(
                                170.0,
                                132.0,
                                198.0,
                                194.0,
                                "fur_secondary:+0.16",
                                "fur_secondary",
                                "fur_secondary:-0.16",
                            ),
                            sw = 2.4,
                        ),
                        fillStroke(
                            "M 194 139 C 188 128 176 132 180 144 Q 186 146 194 146 Z",
                            "line_ink",
                            null,
                            opacity = 0.85,
                        ),
                    ),
            ),
        )

    private fun buildTailPartsB(): List<MirrorPartDefinition> =
        listOf(
            part(
                "tail_rabbit_puff",
                "Cotton Puff Tail",
                "tail",
                "tail",
                162.0,
                194.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 168 184 C 166 172 178 164 188 171 C 198 172 199 186 189 192 C 180 198 169 193 168 184 Z",
                            radGrad(
                                180.0,
                                176.0,
                                18.0,
                                MirrorGradientStop(0.0, "fur_secondary:+0.20"),
                                MirrorGradientStop(1.0, "fur_secondary:-0.12"),
                            ),
                            sw = 2.2,
                            shadow = MirrorShadowSpec(1.5, 3.0, 4.0, "line_ink", 0.14),
                        )
                    ),
            ),
            part(
                "tail_shiba_donut",
                "Shiba Curled Donut Tail",
                "tail",
                "tail",
                162.0,
                194.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 164 196 C 194 190 206 164 190 148 C 176 136 160 152 170 168 C 176 176 170 184 160 184 Z",
                            linGrad(
                                170.0,
                                144.0,
                                198.0,
                                190.0,
                                "fur_primary:+0.22",
                                "fur_primary",
                                "fur_primary:-0.16",
                            ),
                            sw = 2.4,
                        ),
                        fillStroke(
                            "M 186 154 C 182 146 171 149 169 158 Q 178 156 186 154 Z",
                            "fur_secondary",
                            null,
                        ),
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
                        gradStroke(
                            "M 84 164 C 58 172 56 196 74 210 C 90 222 108 226 128 226 C 148 226 166 222 182 210 C 200 196 198 172 172 164 Z",
                            linGrad(
                                84.0,
                                164.0,
                                174.0,
                                224.0,
                                "fur_primary:+0.18",
                                "fur_primary",
                                "fur_primary:-0.18",
                            ),
                            sw = 2.4,
                        ),
                        fillStroke(
                            "M 76 186 Q 82 192 88 186 M 74 198 Q 81 204 88 198 M 168 186 Q 174 192 180 186 M 168 198 Q 175 204 182 198",
                            null,
                            "fur_primary:-0.28",
                            sw = 1.6,
                            opacity = 0.72,
                        ),
                    ),
            ),
        )

    private fun buildEyewearParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "glasses_round_wire",
                "Round Wire Glasses",
                "glasses",
                "glasses",
                paths =
                    arrayOf(
                        gradStroke(
                            ellipseD(103.0, 122.0, 16.4, 16.4),
                            radGrad(
                                97.0,
                                115.0,
                                20.0,
                                MirrorGradientStop(0.0, "#FFFFFF", 0.24),
                                MirrorGradientStop(1.0, "#FFF3E2", 0.03),
                            ),
                            stroke = "#4D3028",
                            sw = 1.9,
                            shadow = MirrorShadowSpec(0.0, 1.8, 2.2, "line_ink", 0.14),
                        ),
                        gradStroke(
                            ellipseD(153.0, 122.0, 16.4, 16.4),
                            radGrad(
                                147.0,
                                115.0,
                                20.0,
                                MirrorGradientStop(0.0, "#FFFFFF", 0.24),
                                MirrorGradientStop(1.0, "#FFF3E2", 0.03),
                            ),
                            stroke = "#4D3028",
                            sw = 1.9,
                            shadow = MirrorShadowSpec(0.0, 1.8, 2.2, "line_ink", 0.14),
                        ),
                        fillStroke(
                            "M 119.5 121 Q 128 117 136.5 121 M 86.5 119 L 76 115 M 169.5 119 L 180 115",
                            null,
                            "#4D3028",
                            sw = 1.9,
                        ),
                        fillStroke(
                            "M 92 113 Q 97 109 102 110 M 142 113 Q 147 109 152 110",
                            null,
                            "#FFFFFF",
                            sw = 1.3,
                            opacity = 0.58,
                        ),
                    ),
            ),
            part(
                "glasses_sun_shades",
                "Guava Sun Shades",
                "glasses",
                "glasses",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 84 117 C 84 111 116 111 118 117 C 120 128 115 138 101 138 C 88 138 84 129 84 117 Z",
                            linGrad(
                                86.0,
                                112.0,
                                116.0,
                                138.0,
                                "line_ink:+0.16",
                                "line_ink",
                                "line_ink:-0.18",
                            ),
                            stroke = "accent_secondary",
                            sw = 1.9,
                            opacity = 0.94,
                            shadow = MirrorShadowSpec(0.0, 2.5, 3.0, "line_ink", 0.22),
                        ),
                        gradStroke(
                            "M 138 117 C 140 111 172 111 172 117 C 172 129 168 138 155 138 C 141 138 136 128 138 117 Z",
                            linGrad(
                                140.0,
                                112.0,
                                170.0,
                                138.0,
                                "line_ink:+0.16",
                                "line_ink",
                                "line_ink:-0.18",
                            ),
                            stroke = "accent_secondary",
                            sw = 1.9,
                            opacity = 0.94,
                            shadow = MirrorShadowSpec(0.0, 2.5, 3.0, "line_ink", 0.22),
                        ),
                        fillStroke(
                            "M 118 119 Q 128 116 138 119",
                            null,
                            "accent_secondary",
                            sw = 2.0,
                        ),
                        fillStroke(
                            "M 90 120 L 100 133 M 96 118 L 104 129 M 144 120 L 154 133 M 150 118 L 158 129",
                            null,
                            "#FFF6E8",
                            sw = 1.4,
                            opacity = 0.34,
                        ),
                    ),
            ),
        )

    private fun buildOutfitParts(): List<MirrorPartDefinition> =
        buildOutfitPartsA() + buildOutfitPartsB()

    private fun buildOutfitPartsA(): List<MirrorPartDefinition> =
        buildOutfitPartsA1() + buildOutfitPartsA2()

    private fun buildOutfitPartsA1(): List<MirrorPartDefinition> =
        listOf(
            part(
                "sweater",
                "Ribbed Cozy Sweater",
                "outfit_base",
                "torso",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 76 210 C 78 172 96 160 128 160 C 160 160 178 172 180 210 C 165 221 147 227 128 227 C 109 227 91 221 76 210 Z",
                            linGrad(
                                98.0,
                                158.0,
                                168.0,
                                226.0,
                                "accent_primary:+0.22",
                                "accent_primary",
                                "accent_primary:-0.20",
                            ),
                            sw = 2.3,
                        ),
                        gradStroke(
                            "M 100 162 Q 128 179 156 162 C 153 175 141 182 128 182 C 115 182 103 175 100 162 Z",
                            linGrad(
                                102.0,
                                162.0,
                                154.0,
                                180.0,
                                "accent_primary:+0.30",
                                "accent_primary:-0.06",
                            ),
                            stroke = "line_ink",
                            sw = 1.8,
                            shadow = MirrorShadowSpec(0.0, 2.5, 3.5, "line_ink", 0.16),
                        ),
                        fillStroke(
                            "M 96 172 C 92 186 90 202 89 216 M 160 172 C 164 186 166 202 167 216",
                            null,
                            "line_ink",
                            sw = 1.6,
                            opacity = 0.42,
                        ),
                        fillStroke(
                            "M 104 184 L 103 221 M 116 186 L 116 224 M 128 187 L 128 225 M 140 186 L 140 224 M 152 184 L 153 221",
                            null,
                            "accent_primary:-0.24",
                            sw = 1.25,
                            opacity = 0.40,
                        ),
                        fillStroke(
                            "M 108 168 L 107 176 M 118 172 L 118 180 M 128 173 L 128 181 M 138 172 L 138 180 M 148 168 L 149 176",
                            null,
                            "accent_primary:-0.28",
                            sw = 1.25,
                            opacity = 0.46,
                        ),
                        fillStroke(
                            "M 84 205 Q 128 218 172 205",
                            null,
                            "accent_primary:-0.24",
                            sw = 1.3,
                            opacity = 0.35,
                        ),
                    ),
            )
        )

    private fun buildOutfitPartsA2(): List<MirrorPartDefinition> =
        listOf(
            part(
                "hoodie",
                "Relaxed Drawstring Hoodie",
                "outfit_base",
                "torso",
                masks = listOf("tuck_collar"),
                paths =
                    arrayOf(
                        gradStroke(
                            "M 74 209 C 77 170 96 158 128 158 C 160 158 179 170 182 209 C 166 221 147 227 128 227 C 109 227 90 221 74 209 Z",
                            linGrad(
                                96.0,
                                158.0,
                                166.0,
                                224.0,
                                "accent_primary:+0.20",
                                "accent_primary",
                                "accent_primary:-0.18",
                            ),
                            sw = 2.4,
                        ),
                        gradStroke(
                            "M 94 164 C 102 178 120 182 128 175 C 136 182 154 178 162 164 C 154 160 102 160 94 164 Z",
                            linGrad(
                                98.0,
                                160.0,
                                158.0,
                                180.0,
                                "accent_primary:+0.26",
                                "accent_primary:-0.12",
                            ),
                            stroke = "line_ink",
                            sw = 1.8,
                        ),
                        fillStroke(
                            "M 116 174 C 115 184 115 194 116 202 M 140 174 C 141 184 141 194 140 202",
                            null,
                            "accent_secondary",
                            sw = 2.4,
                        ),
                        fillStroke(
                            ellipseD(116.0, 203.0, 2.3, 2.6) +
                                " " +
                                ellipseD(140.0, 203.0, 2.3, 2.6),
                            "accent_secondary",
                            "line_ink",
                            sw = 1.2,
                        ),
                        fillStroke(
                            "M 98 182 Q 100 198 98 214 M 158 182 Q 156 198 158 214",
                            null,
                            "accent_primary:-0.26",
                            sw = 1.4,
                            opacity = 0.48,
                        ),
                    ),
            )
        )

    private fun buildOutfitPartsB(): List<MirrorPartDefinition> =
        listOf(
            part(
                "kimono_collar",
                "Layered Kimono Wrap Collar",
                "outfit_base",
                "torso",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 76 210 C 78 172 96 160 128 160 C 160 160 178 172 180 210 C 165 221 147 227 128 227 C 109 227 91 221 76 210 Z",
                            linGrad(
                                98.0,
                                160.0,
                                168.0,
                                224.0,
                                "accent_primary:+0.18",
                                "accent_primary",
                                "accent_primary:-0.20",
                            ),
                            sw = 2.4,
                        ),
                        gradStroke(
                            "M 102 162 L 136 226 L 146 224 L 114 162 Z",
                            linGrad(
                                102.0,
                                162.0,
                                146.0,
                                226.0,
                                "accent_secondary:+0.22",
                                "accent_secondary",
                                "accent_secondary:-0.12",
                            ),
                            stroke = "line_ink",
                            sw = 1.6,
                        ),
                        gradStroke(
                            "M 154 162 L 122 204 L 115 198 L 144 162 Z",
                            linGrad(
                                154.0,
                                162.0,
                                118.0,
                                202.0,
                                "#FFF7EC",
                                "accent_secondary:+0.15",
                            ),
                            stroke = "line_ink",
                            sw = 1.6,
                        ),
                        fillStroke(
                            "M 96 178 Q 92 196 90 214 M 160 178 Q 164 196 166 214",
                            null,
                            "accent_primary:-0.28",
                            sw = 1.5,
                            opacity = 0.55,
                        ),
                    ),
            ),
            part(
                "scarf_coat",
                "Wool Coat & Knit Scarf",
                "outfit_base",
                "torso",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 76 210 C 78 172 96 160 128 160 C 160 160 178 172 180 210 C 165 221 147 227 128 227 C 109 227 91 221 76 210 Z",
                            linGrad(98.0, 160.0, 166.0, 226.0, "#5E5A5E", "#3B373D"),
                            sw = 2.4,
                        ),
                        gradStroke(
                            "M 92 162 C 110 170 146 170 164 162 C 166 178 150 186 128 186 C 106 186 90 178 92 162 Z",
                            linGrad(
                                92.0,
                                162.0,
                                164.0,
                                186.0,
                                "accent_primary:+0.20",
                                "accent_primary",
                                "accent_primary:-0.16",
                            ),
                            stroke = "line_ink",
                            sw = 2.0,
                            shadow = MirrorShadowSpec(0.0, 3.5, 4.5, "line_ink", 0.22),
                        ),
                        gradStroke(
                            "M 134 180 L 154 176 L 160 216 L 140 218 Z",
                            linGrad(
                                134.0,
                                176.0,
                                160.0,
                                218.0,
                                "accent_primary:+0.14",
                                "accent_primary",
                                "accent_primary:-0.18",
                            ),
                            stroke = "line_ink",
                            sw = 1.9,
                        ),
                        fillStroke(
                            "M 104 166 L 102 180 M 118 169 L 118 184 M 132 169 L 132 184 M 148 166 L 150 180 M 138 194 L 156 192 M 139 204 L 158 202",
                            null,
                            "accent_secondary",
                            sw = 2.0,
                            opacity = 0.72,
                        ),
                    ),
            ),
        )
}
