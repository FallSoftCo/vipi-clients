package co.fallsoft.vipi.mirror

/**
 * Storybook risograph v2 species anatomy for [MirrorStarterAnimalPack]: sculpted heads, expressive
 * ears, layered fur markings, watercolor cheek blush, muzzles/noses/beaks, soulful eyes with upper
 * lids & double catchlights, eyebrows, and mouths.
 *
 * Every path endpoint stays strictly inside the `r <= 104` safe portrait circle centered at `(128,
 * 128)`.
 */
internal object MirrorStarterSpeciesArt {
    fun buildAllSpeciesArtParts(): List<MirrorPartDefinition> =
        buildHeadParts() +
            buildEarParts() +
            buildMarkingParts() +
            buildMuzzleParts() +
            buildEyeParts() +
            buildBrowParts() +
            buildMouthAndHairParts()

    private fun headGrad(base: String = "fur_primary"): MirrorGradientSpec =
        linGrad(90.0, 74.0, 168.0, 168.0, "$base:+0.22", base, "$base:-0.14")

    private fun earGrad(base: String = "fur_primary"): MirrorGradientSpec =
        linGrad(84.0, 48.0, 164.0, 98.0, "$base:+0.16", base, "$base:-0.16")

    private fun innerEarGrad(): MirrorGradientSpec =
        linGrad(90.0, 58.0, 130.0, 96.0, "inner_ear:+0.28", "inner_ear", "inner_ear:-0.14")

    private fun cheekBlush(
        cx: Double,
        cy: Double,
        rx: Double = 13.0,
        ry: Double = 8.5,
    ): MirrorVectorPrimitive =
        MirrorVectorPrimitive(
            d = ellipseD(cx, cy, rx, ry),
            fillGradient =
                radGrad(
                    cx,
                    cy,
                    rx * 1.05,
                    stop(0.0, "#EA897B", 0.50),
                    stop(0.6, "#F3B2A6", 0.24),
                    stop(1.0, "#F3B2A6", 0.0),
                ),
            strokeRole = null,
            strokeWidth = 0.0,
        )

    private fun buildHeadParts(): List<MirrorPartDefinition> = buildHeadPartsA() + buildHeadPartsB()

    private fun buildHeadPartsA(): List<MirrorPartDefinition> =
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
                        gradStroke(
                            "M 128 74 C 153 74 170 86 175 107 C 185 117 191 128 184 137 C 188 142 180 150 171 151 C 159 163 144 169 128 169 C 112 169 97 163 85 151 C 76 150 68 142 72 137 C 65 128 71 117 81 107 C 86 86 103 74 128 74 Z",
                            headGrad(),
                            sw = 2.3,
                            shadow = softShadow(0.0, 4.5, 6.0, "line_ink", 0.18),
                        ),
                        fillStroke(
                            "M 103 83 C 117 77 134 77 148 81",
                            null,
                            "fur_primary:+0.45",
                            sw = 2.0,
                            opacity = 0.52,
                        ),
                        fillStroke(
                            "M 86 151 C 98 162 113 167 128 167 C 143 167 158 162 170 151 C 158 160 143 164 128 164 C 113 164 98 160 86 151 Z",
                            "fur_primary:-0.20",
                            null,
                            opacity = 0.22,
                        ),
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
                        gradStroke(
                            "M 128 74 C 160 74 182 94 184 124 C 185 150 162 169 128 169 C 94 169 71 150 72 124 C 74 94 96 74 128 74 Z",
                            headGrad(),
                            sw = 2.5,
                            shadow = softShadow(0.0, 4.5, 6.5, "line_ink", 0.22),
                        ),
                        fillStroke(
                            "M 96 92 C 110 80 130 78 148 83",
                            null,
                            "fur_primary:+0.38",
                            sw = 2.2,
                            opacity = 0.52,
                        ),
                        fillStroke(
                            "M 118 76 Q 124 68 128 75 Q 134 69 138 77",
                            "fur_primary",
                            "line_ink",
                            sw = 1.9,
                        ),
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
                        gradStroke(
                            "M 128 76 C 158 76 180 96 182 125 C 183 148 164 167 128 167 C 92 167 73 148 74 125 C 76 96 98 76 128 76 Z",
                            headGrad(),
                            sw = 2.4,
                            shadow = softShadow(0.0, 4.0, 5.5, "line_ink", 0.18),
                        ),
                        fillStroke(
                            "M 76 128 L 71 131 L 76 136 M 180 128 L 185 131 L 180 136",
                            "fur_primary",
                            "line_ink",
                            sw = 1.8,
                        ),
                        fillStroke(
                            "M 102 84 C 118 79 136 80 148 84",
                            null,
                            "#FFFFFF",
                            sw = 2.0,
                            opacity = 0.45,
                        ),
                    ),
            ),
        )

    private fun buildHeadPartsB(): List<MirrorPartDefinition> =
        listOf(
            part(
                "head_barn_owl",
                "Barn Owl Head",
                "head",
                "head",
                128.0,
                126.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 128 71 C 162 71 183 96 181 128 C 179 156 158 171 128 171 C 98 171 77 156 75 128 C 73 96 94 71 128 71 Z",
                            headGrad(),
                            sw = 2.4,
                            shadow = softShadow(0.0, 4.5, 6.0, "line_ink", 0.20),
                        ),
                        fillStroke(
                            "M 104 82 Q 108 86 112 82 M 120 79 Q 124 83 128 79 M 136 80 Q 140 84 144 80 M 150 84 Q 154 88 158 84",
                            null,
                            "fur_primary:-0.26",
                            sw = 1.6,
                            opacity = 0.65,
                        ),
                        fillStroke(
                            "M 86 102 Q 90 105 94 102 M 162 102 Q 166 105 170 102 M 82 118 Q 86 121 90 118 M 166 118 Q 170 121 174 118",
                            null,
                            "fur_primary:-0.24",
                            sw = 1.5,
                            opacity = 0.55,
                        ),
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
                        gradStroke(
                            "M 128 77 C 157 77 176 96 179 124 C 182 149 162 167 128 167 C 94 167 74 149 77 124 C 80 96 99 77 128 77 Z",
                            headGrad(),
                            sw = 2.3,
                            shadow = softShadow(0.0, 4.0, 5.5, "line_ink", 0.16),
                        ),
                        fillStroke(
                            "M 102 86 C 118 80 138 80 152 87",
                            null,
                            "fur_primary:+0.45",
                            sw = 2.2,
                            opacity = 0.55,
                        ),
                        fillStroke(
                            "M 84 148 C 97 160 113 165 128 165 C 143 165 159 160 172 148 C 158 157 143 161 128 161 C 113 161 98 157 84 148 Z",
                            "fur_primary:-0.16",
                            null,
                            opacity = 0.20,
                        ),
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
                        gradStroke(
                            "M 128 73 C 156 73 176 89 180 112 C 187 124 186 142 174 152 C 162 164 146 168 128 168 C 110 168 94 164 82 152 C 70 142 69 124 76 112 C 80 89 100 73 128 73 Z",
                            headGrad(),
                            sw = 2.4,
                            shadow = softShadow(0.0, 4.0, 5.8, "line_ink", 0.18),
                        ),
                        fillStroke(
                            "M 100 84 C 116 78 136 78 152 84",
                            null,
                            "fur_primary:+0.40",
                            sw = 2.0,
                            opacity = 0.50,
                        ),
                    ),
            ),
        )

    private fun buildEarParts(): List<MirrorPartDefinition> =
        buildEarPartsA() + buildEarPartsB() + buildEarPartsC()

    private fun buildEarPartsA(): List<MirrorPartDefinition> =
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
                        gradStroke(
                            "M 79 98 C 68 78 64 56 71 42 C 83 41 98 59 109 79 Z",
                            earGrad(),
                            sw = 2.3,
                            shadow = softShadow(-1.0, 3.0, 4.0, "line_ink", 0.14),
                        ),
                        gradStroke(
                            "M 177 98 C 188 78 192 56 185 42 C 173 41 158 59 147 79 Z",
                            earGrad(),
                            sw = 2.3,
                            shadow = softShadow(1.0, 3.0, 4.0, "line_ink", 0.14),
                        ),
                        fillStroke(
                            "M 71 42 C 76 41 83 47 86 55 C 78 53 73 54 68 60 C 67 53 68 46 71 42 Z",
                            "line_ink",
                            null,
                            opacity = 0.85,
                        ),
                        fillStroke(
                            "M 185 42 C 180 41 173 47 170 55 C 178 53 183 54 188 60 C 189 53 188 46 185 42 Z",
                            "line_ink",
                            null,
                            opacity = 0.85,
                        ),
                        gradStroke(
                            "M 84 91 C 78 76 75 61 79 52 C 87 55 96 67 102 80 Z",
                            linGrad(
                                80.0,
                                52.0,
                                102.0,
                                88.0,
                                "fur_secondary:+0.20",
                                "inner_ear",
                                "inner_ear:-0.12",
                            ),
                            stroke = null,
                        ),
                        gradStroke(
                            "M 172 91 C 178 76 181 61 177 52 C 169 55 160 67 154 80 Z",
                            linGrad(
                                176.0,
                                52.0,
                                154.0,
                                88.0,
                                "fur_secondary:+0.20",
                                "inner_ear",
                                "inner_ear:-0.12",
                            ),
                            stroke = null,
                        ),
                        fillStroke(
                            "M 87 86 Q 92 78 96 81 M 169 86 Q 164 78 160 81 M 85 77 Q 91 71 95 74 M 171 77 Q 165 71 161 74",
                            null,
                            "fur_secondary",
                            sw = 2.0,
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
                        gradStroke(
                            "M 74 96 C 61 82 65 59 84 56 C 98 54 108 66 104 82 Z",
                            earGrad(),
                            sw = 2.4,
                        ),
                        gradStroke(
                            "M 182 96 C 195 82 191 59 172 56 C 158 54 148 66 152 82 Z",
                            earGrad(),
                            sw = 2.4,
                        ),
                        gradStroke(
                            "M 78 88 C 71 78 75 65 86 64 C 95 63 100 71 97 81 Z",
                            innerEarGrad(),
                            stroke = null,
                        ),
                        gradStroke(
                            "M 178 88 C 185 78 181 65 170 64 C 161 63 156 71 159 81 Z",
                            innerEarGrad(),
                            stroke = null,
                        ),
                    ),
            ),
        )

    private fun buildEarPartsB(): List<MirrorPartDefinition> =
        listOf(
            part(
                "ears_owl_tufts",
                "Barn Owl Feather Tufts",
                "ears_front",
                "ear_left",
                128.0,
                74.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 84 85 C 72 74 71 60 80 55 C 88 55 96 66 102 77 Z",
                            earGrad(),
                            sw = 2.2,
                        ),
                        gradStroke(
                            "M 172 85 C 184 74 185 60 176 55 C 168 55 160 66 154 77 Z",
                            earGrad(),
                            sw = 2.2,
                        ),
                        fillStroke(
                            "M 84 72 Q 87 67 91 71 M 172 72 Q 169 67 165 71",
                            null,
                            "fur_primary:-0.28",
                            sw = 1.4,
                            opacity = 0.7,
                        ),
                    ),
            ),
            part(
                "ears_calico_cat",
                "Calico Cat Ears",
                "ears_front",
                "ear_right",
                128.0,
                74.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 80 94 C 74 76 74 58 80 50 C 89 51 100 64 110 80 Z",
                            linGrad(
                                78.0,
                                50.0,
                                108.0,
                                88.0,
                                "fur_secondary:+0.14",
                                "fur_secondary",
                                "fur_secondary:-0.12",
                            ),
                            sw = 2.4,
                        ),
                        gradStroke(
                            "M 176 94 C 182 76 182 58 176 50 C 167 51 156 64 146 80 Z",
                            linGrad(176.0, 50.0, 150.0, 88.0, "#5B4A50", "#3D2B33"),
                            sw = 2.4,
                        ),
                        gradStroke(
                            "M 85 88 C 82 74 82 64 85 59 C 92 61 98 70 103 80 Z",
                            innerEarGrad(),
                            stroke = null,
                        ),
                        gradStroke(
                            "M 171 88 C 174 74 174 64 171 59 C 164 61 158 70 153 80 Z",
                            innerEarGrad(),
                            stroke = null,
                            opacity = 0.85,
                        ),
                    ),
            ),
        )

    private fun buildEarPartsC(): List<MirrorPartDefinition> =
        listOf(
            part(
                "ears_lop_rabbit",
                "Velvet Lop Rabbit Ears",
                "ears_front",
                "ear_left",
                128.0,
                82.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 88 86 C 67 88 53 116 56 146 C 58 164 70 166 78 154 C 84 142 84 116 90 96 Z",
                            linGrad(
                                62.0,
                                88.0,
                                82.0,
                                160.0,
                                "fur_primary:+0.20",
                                "fur_primary",
                                "fur_primary:-0.16",
                            ),
                            sw = 2.3,
                            shadow = softShadow(-2.0, 4.0, 5.0, "line_ink", 0.16),
                        ),
                        gradStroke(
                            "M 168 86 C 189 88 203 116 200 146 C 198 164 186 166 178 154 C 172 142 172 116 166 96 Z",
                            linGrad(
                                194.0,
                                88.0,
                                174.0,
                                160.0,
                                "fur_primary:+0.20",
                                "fur_primary",
                                "fur_primary:-0.16",
                            ),
                            sw = 2.3,
                            shadow = softShadow(2.0, 4.0, 5.0, "line_ink", 0.16),
                        ),
                        gradStroke(
                            "M 81 102 C 68 110 62 134 65 149 C 69 154 74 146 77 132 Z",
                            innerEarGrad(),
                            stroke = null,
                            opacity = 0.85,
                        ),
                        gradStroke(
                            "M 175 102 C 188 110 194 134 191 149 C 187 154 182 146 179 132 Z",
                            innerEarGrad(),
                            stroke = null,
                            opacity = 0.85,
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
                        gradStroke(
                            "M 82 94 C 74 78 72 60 79 52 C 88 53 98 64 108 79 Z",
                            earGrad(),
                            sw = 2.4,
                        ),
                        gradStroke(
                            "M 174 94 C 182 78 184 60 177 52 C 168 53 158 64 148 79 Z",
                            earGrad(),
                            sw = 2.4,
                        ),
                        gradStroke(
                            "M 87 88 C 82 76 80 66 84 60 C 90 62 97 70 101 80 Z",
                            linGrad(
                                84.0,
                                60.0,
                                96.0,
                                88.0,
                                "fur_secondary:+0.10",
                                "fur_secondary",
                                "inner_ear:+0.12",
                            ),
                            stroke = null,
                        ),
                        gradStroke(
                            "M 169 88 C 174 76 176 66 172 60 C 166 62 159 70 155 80 Z",
                            linGrad(
                                172.0,
                                60.0,
                                160.0,
                                88.0,
                                "fur_secondary:+0.10",
                                "fur_secondary",
                                "inner_ear:+0.12",
                            ),
                            stroke = null,
                        ),
                    ),
            ),
        )

    private fun buildMarkingParts(): List<MirrorPartDefinition> =
        buildMarkingPartsA() + buildMarkingPartsB()

    private fun buildMarkingPartsA(): List<MirrorPartDefinition> =
        listOf(
            part(
                "markings_fox_cheeks",
                "Fox Cream Cheek Mask",
                "markings",
                "head",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 76 135 C 88 124 108 122 128 134 C 148 122 168 124 180 135 C 183 139 178 145 170 148 C 158 161 143 167 128 167 C 113 167 98 161 86 148 C 78 145 73 139 76 135 Z",
                            linGrad(
                                128.0,
                                124.0,
                                128.0,
                                168.0,
                                "fur_secondary:+0.20",
                                "fur_secondary",
                                "fur_secondary:-0.10",
                            ),
                            stroke = null,
                        ),
                        fillStroke(
                            "M 96 144 Q 104 148 110 144 M 146 144 Q 152 148 160 144",
                            null,
                            "fur_primary:+0.15",
                            sw = 1.2,
                            opacity = 0.25,
                        ),
                        cheekBlush(93.0, 134.0, 12.5, 7.5),
                        cheekBlush(163.0, 134.0, 12.5, 7.5),
                    ),
            ),
            part(
                "markings_bear_crescent",
                "Moon Bear Chest Crescent",
                "markings",
                "torso",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 103 171 Q 128 190 153 171 Q 128 205 103 171 Z",
                            linGrad(
                                128.0,
                                170.0,
                                128.0,
                                200.0,
                                "fur_secondary:+0.25",
                                "fur_secondary",
                                "fur_secondary:-0.12",
                            ),
                            stroke = "fur_secondary:-0.25",
                            sw = 1.3,
                        ),
                        cheekBlush(92.0, 134.0, 12.0, 7.5),
                        cheekBlush(164.0, 134.0, 12.0, 7.5),
                    ),
            ),
            part(
                "markings_calico_patches",
                "Calico Forehead & Cheek Patches",
                "markings",
                "head",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 80 100 C 90 80 112 76 122 86 C 122 98 110 108 96 108 C 86 108 79 105 80 100 Z",
                            linGrad(
                                86.0,
                                80.0,
                                118.0,
                                108.0,
                                "fur_secondary:+0.16",
                                "fur_secondary",
                                "fur_secondary:-0.10",
                            ),
                            stroke = null,
                        ),
                        gradStroke(
                            "M 148 80 C 166 84 180 98 180 118 C 170 116 156 108 152 96 C 150 90 148 84 148 80 Z",
                            linGrad(152.0, 82.0, 178.0, 114.0, "#5B4A50", "#3D2B33"),
                            stroke = null,
                            opacity = 0.90,
                        ),
                        fillStroke(
                            "M 76 140 C 82 134 90 138 92 146 C 90 154 80 152 76 140 Z",
                            "fur_secondary",
                            null,
                            opacity = 0.72,
                        ),
                        cheekBlush(94.0, 133.0, 11.5, 7.0),
                        cheekBlush(162.0, 133.0, 11.5, 7.0),
                    ),
            ),
        )

    private fun buildMarkingPartsB(): List<MirrorPartDefinition> =
        listOf(
            part(
                "markings_owl_heart_disc",
                "Barn Owl Heart Facial Disc",
                "markings",
                "head",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 128 96 C 114 78 82 86 81 120 C 80 148 104 164 128 166 C 152 164 176 148 175 120 C 174 86 142 78 128 96 Z",
                            radGrad(
                                128.0,
                                124.0,
                                56.0,
                                stop(0.0, "fur_secondary:+0.22", 1.0),
                                stop(0.75, "fur_secondary", 1.0),
                                stop(1.0, "fur_primary:+0.14", 1.0),
                            ),
                            stroke = "fur_primary:-0.20",
                            sw = 1.9,
                            shadow = softShadow(0.0, 2.0, 4.0, "fur_primary:-0.30", 0.25),
                        ),
                        fillStroke(
                            "M 128 96 C 116 82 87 89 85 118",
                            null,
                            "fur_secondary:+0.40",
                            sw = 1.6,
                            opacity = 0.7,
                        ),
                        cheekBlush(94.0, 136.0, 10.5, 6.5),
                        cheekBlush(162.0, 136.0, 10.5, 6.5),
                    ),
            ),
            part(
                "markings_rabbit_blush",
                "Soft Guava Cheek Blush",
                "markings",
                "head",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 106 130 C 114 124 142 124 150 130 C 155 144 144 160 128 160 C 112 160 101 144 106 130 Z",
                            radGrad(
                                128.0,
                                142.0,
                                30.0,
                                stop(0.0, "fur_secondary:+0.20", 0.85),
                                stop(1.0, "fur_secondary", 0.0),
                            ),
                            stroke = null,
                        ),
                        cheekBlush(93.0, 134.0, 14.0, 8.5),
                        cheekBlush(163.0, 134.0, 14.0, 8.5),
                    ),
            ),
            part(
                "markings_shiba_urajiro",
                "Shiba Cream Urajiro Cheeks",
                "markings",
                "head",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 76 130 C 86 118 106 116 116 126 C 122 132 134 132 140 126 C 150 116 170 118 180 130 C 180 150 158 166 128 166 C 98 166 76 150 76 130 Z",
                            linGrad(
                                128.0,
                                118.0,
                                128.0,
                                166.0,
                                "fur_secondary:+0.22",
                                "fur_secondary",
                                "fur_secondary:-0.08",
                            ),
                            stroke = null,
                        ),
                        cheekBlush(94.0, 136.0, 12.5, 7.5),
                        cheekBlush(162.0, 136.0, 12.5, 7.5),
                    ),
            ),
        )

    private fun buildMuzzleParts(): List<MirrorPartDefinition> =
        buildMuzzlePartsA() + buildMuzzlePartsB()

    private fun buildMuzzlePartsA(): List<MirrorPartDefinition> =
        listOf(
            part(
                "muzzle_fox_snout",
                "Fox Button Nose",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 121 131 C 123 127 133 127 135 131 C 135 135 131 139 128 139 C 125 139 121 135 121 131 Z",
                            "line_ink",
                            null,
                        ),
                        fillStroke(
                            "M 124 130 C 125.5 128.8 128 128.8 129 130 C 127.5 131.2 125.2 131.2 124 130 Z",
                            "#FFF8F0",
                            null,
                            opacity = 0.72,
                        ),
                    ),
            ),
            part(
                "muzzle_bear_round",
                "Bear Cream Snout",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 128 124 C 145 124 152 135 148 148 C 144 157 112 157 108 148 C 104 135 111 124 128 124 Z",
                            linGrad(
                                128.0,
                                124.0,
                                128.0,
                                156.0,
                                "fur_secondary:+0.30",
                                "fur_secondary",
                                "fur_secondary:-0.14",
                            ),
                            stroke = "line_ink",
                            sw = 1.6,
                            shadow = softShadow(0.0, 2.0, 3.0, "line_ink", 0.14),
                        ),
                        fillStroke(
                            "M 120 132 C 122 127 134 127 136 132 C 136 137 131 140 128 140 C 125 140 120 137 120 132 Z",
                            "line_ink",
                            null,
                        ),
                        fillStroke(
                            "M 123 131 C 125 129.5 128 129.5 129 131 C 127 132 124.5 132 123 131 Z",
                            "#FFF8F0",
                            null,
                            opacity = 0.75,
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
                        gradStroke(
                            "M 123 131 C 125 128.5 131 128.5 133 131 C 133 134 130 137 128 137 C 126 137 123 134 123 131 Z",
                            linGrad(
                                124.0,
                                129.0,
                                132.0,
                                137.0,
                                "inner_ear:+0.20",
                                "inner_ear",
                                "inner_ear:-0.20",
                            ),
                            stroke = "line_ink",
                            sw = 1.4,
                        ),
                        fillStroke(
                            "M 66 126 Q 78 128 90 131 M 65 135 Q 78 135 89 136 M 68 143 Q 80 140 90 139 M 190 126 Q 178 128 166 131 M 191 135 Q 178 135 167 136 M 188 143 Q 176 140 166 139",
                            null,
                            "line_ink",
                            sw = 1.5,
                            opacity = 0.80,
                        ),
                    ),
            ),
        )

    private fun buildMuzzlePartsB(): List<MirrorPartDefinition> =
        listOf(
            part(
                "muzzle_owl_beak",
                "Barn Owl Sculpted Beak",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 128 123 C 133 128 135 134 128 143 C 121 134 123 128 128 123 Z",
                            linGrad(
                                124.0,
                                124.0,
                                134.0,
                                142.0,
                                "accent_secondary:+0.28",
                                "accent_secondary",
                                "accent_secondary:-0.25",
                            ),
                            stroke = "line_ink",
                            sw = 1.8,
                            shadow = softShadow(0.0, 2.0, 2.5, "line_ink", 0.22),
                        ),
                        fillStroke(
                            "M 126 127 L 128 134",
                            null,
                            "#FFFDF8",
                            sw = 1.3,
                            opacity = 0.65,
                        ),
                    ),
            ),
            part(
                "muzzle_rabbit_nose",
                "Rabbit Pink Nose",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 123.5 131 C 125 128.5 131 128.5 132.5 131 C 132.5 133.5 129.8 136 128 136 C 126.2 136 123.5 133.5 123.5 131 Z",
                            linGrad(
                                124.0,
                                129.0,
                                132.0,
                                136.0,
                                "inner_ear:+0.24",
                                "inner_ear",
                                "inner_ear:-0.18",
                            ),
                            stroke = "line_ink",
                            sw = 1.3,
                        ),
                        fillStroke(
                            "M 128 136 L 128 141",
                            null,
                            "line_ink",
                            sw = 1.6,
                        ),
                    ),
            ),
            part(
                "muzzle_shiba_snout",
                "Shiba Button Nose",
                "nose_muzzle",
                "nose_muzzle",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 121.5 131 C 123.5 127 132.5 127 134.5 131 C 134.5 135 131 138.5 128 138.5 C 125 138.5 121.5 135 121.5 131 Z",
                            "line_ink",
                            null,
                        ),
                        fillStroke(
                            "M 124 130 C 125.5 128.8 128 128.8 129 130 C 127.5 131 125.5 131 124 130 Z",
                            "#FFF8F0",
                            null,
                            opacity = 0.72,
                        ),
                    ),
            ),
        )

    private fun buildEyeParts(): List<MirrorPartDefinition> = buildEyePartsA() + buildEyePartsB()

    private fun buildEyePartsA(): List<MirrorPartDefinition> =
        listOf(
            part(
                "eyes_warm_almond",
                "Warm Storybook Eyes",
                "eyes",
                "eyes",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 103 112 C 109.5 112 113 117 113 122 C 113 127.5 109 132 103 132 C 97 132 93 127.5 93 122 C 93 117 96.5 112 103 112 Z",
                            linGrad(103.0, 112.0, 103.0, 132.0, "eye:-0.25", "eye", "eye:+0.18"),
                            stroke = null,
                        ),
                        gradStroke(
                            "M 153 112 C 159.5 112 163 117 163 122 C 163 127.5 159 132 153 132 C 147 132 143 127.5 143 122 C 143 117 146.5 112 153 112 Z",
                            linGrad(153.0, 112.0, 153.0, 132.0, "eye:-0.25", "eye", "eye:+0.18"),
                            stroke = null,
                        ),
                        fillStroke(
                            "M 91.5 117.5 C 96 110.5 108 110.5 113.5 117 M 142.5 117 C 148 110.5 160 110.5 164.5 117.5",
                            null,
                            "line_ink",
                            sw = 2.6,
                        ),
                        fillStroke(
                            ellipseD(100.0, 118.2, 3.0, 3.2) +
                                " " +
                                ellipseD(150.0, 118.2, 3.0, 3.2),
                            "#FFFDF8",
                            null,
                        ),
                        fillStroke(
                            ellipseD(106.5, 125.0, 1.5, 1.5) +
                                " " +
                                ellipseD(156.5, 125.0, 1.5, 1.5),
                            "#FFF3E2",
                            null,
                            opacity = 0.85,
                        ),
                    ),
            ),
            part(
                "eyes_chill_round",
                "Soulful Round Eyes",
                "eyes",
                "eyes",
                paths =
                    arrayOf(
                        gradStroke(
                            ellipseD(103.0, 122.0, 11.5, 11.8),
                            linGrad(103.0, 111.0, 103.0, 133.0, "eye:-0.30", "eye", "#A06D3E"),
                            stroke = "line_ink",
                            sw = 1.6,
                        ),
                        gradStroke(
                            ellipseD(153.0, 122.0, 11.5, 11.8),
                            linGrad(153.0, 111.0, 153.0, 133.0, "eye:-0.30", "eye", "#A06D3E"),
                            stroke = "line_ink",
                            sw = 1.6,
                        ),
                        fillStroke(
                            ellipseD(103.0, 121.0, 6.2, 6.5) +
                                " " +
                                ellipseD(153.0, 121.0, 6.2, 6.5),
                            "#26171E",
                            null,
                        ),
                        fillStroke(
                            ellipseD(99.5, 117.5, 3.4, 3.4) +
                                " " +
                                ellipseD(149.5, 117.5, 3.4, 3.4),
                            "#FFFDF8",
                            null,
                        ),
                        fillStroke(
                            ellipseD(106.8, 125.6, 1.6, 1.6) +
                                " " +
                                ellipseD(156.8, 125.6, 1.6, 1.6),
                            "#FFE8BF",
                            null,
                            opacity = 0.90,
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
                            "M 93 122 Q 103 111 113 122 M 143 122 Q 153 111 163 122",
                            null,
                            "eye",
                            sw = 3.0,
                        ),
                        fillStroke(
                            "M 92 121 L 90 118 M 164 121 L 166 118",
                            null,
                            "eye",
                            sw = 1.9,
                        ),
                    ),
            ),
        )

    private fun buildEyePartsB(): List<MirrorPartDefinition> =
        listOf(
            part(
                "eyes_sparkle_joy",
                "Sparkling Joy Eyes",
                "eyes",
                "eyes",
                paths =
                    arrayOf(
                        gradStroke(
                            ellipseD(103.0, 121.5, 10.6, 11.2),
                            linGrad(103.0, 111.0, 103.0, 132.0, "eye:-0.30", "eye", "eye:+0.28"),
                            stroke = null,
                        ),
                        gradStroke(
                            ellipseD(153.0, 121.5, 10.6, 11.2),
                            linGrad(153.0, 111.0, 153.0, 132.0, "eye:-0.30", "eye", "eye:+0.28"),
                            stroke = null,
                        ),
                        fillStroke(
                            "M 91.5 117.5 C 96 109.5 109 109.5 114.5 117 M 141.5 117 C 147 109.5 160 109.5 164.5 117.5",
                            null,
                            "line_ink",
                            sw = 2.6,
                        ),
                        fillStroke(
                            ellipseD(99.5, 117.2, 4.2, 4.5) +
                                " " +
                                ellipseD(149.5, 117.2, 4.2, 4.5),
                            "#FFFDF8",
                            null,
                        ),
                        fillStroke(
                            ellipseD(107.0, 126.0, 2.1, 2.1) +
                                " " +
                                ellipseD(157.0, 126.0, 2.1, 2.1),
                            "#FFE8B5",
                            null,
                        ),
                        fillStroke(
                            ellipseD(105.0, 114.8, 1.3, 1.3) +
                                " " +
                                ellipseD(155.0, 114.8, 1.3, 1.3),
                            "#FFFFFF",
                            null,
                            opacity = 0.88,
                        ),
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
                            "M 94 121 Q 103 128 112 121 M 144 121 Q 153 128 162 121",
                            null,
                            "eye",
                            sw = 2.6,
                        ),
                        fillStroke(
                            "M 95 123 L 92 125.5 M 103 125.5 L 103 128 M 161 123 L 164 125.5 M 153 125.5 L 153 128",
                            null,
                            "eye",
                            sw = 1.6,
                            opacity = 0.75,
                        ),
                    ),
            ),
            part(
                "eyes_blink_line",
                "Soft Blink Frame",
                "eyes",
                "eyes",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 94 122 Q 103 123 112 122 M 144 122 Q 153 123 162 122",
                            null,
                            "eye",
                            sw = 2.6,
                        )
                    ),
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
                            "M 95 103 Q 103 98.5 111 103 M 145 103 Q 153 98.5 161 103",
                            null,
                            "line_ink",
                            sw = 2.1,
                            opacity = 0.85,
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
                            "M 95 104 Q 103 101 111 104 M 145 100 Q 153 94.5 161 101",
                            null,
                            "line_ink",
                            sw = 2.2,
                            opacity = 0.85,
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
                        gradStroke(
                            ellipseD(103.0, 102.0, 5.2, 3.6),
                            linGrad(
                                103.0,
                                99.0,
                                103.0,
                                106.0,
                                "fur_secondary:+0.20",
                                "fur_secondary",
                            ),
                            stroke = null,
                        ),
                        gradStroke(
                            ellipseD(153.0, 102.0, 5.2, 3.6),
                            linGrad(
                                153.0,
                                99.0,
                                153.0,
                                106.0,
                                "fur_secondary:+0.20",
                                "fur_secondary",
                            ),
                            stroke = null,
                        ),
                    ),
            ),
        )

    private fun buildMouthAndHairParts(): List<MirrorPartDefinition> =
        buildMouthPartsA() + buildMouthPartsB()

    private fun buildMouthPartsA(): List<MirrorPartDefinition> =
        listOf(
            part(
                "mouth_warm_smile",
                "Warm Editorial Smile",
                "mouth",
                "mouth",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 118 143 Q 123 148 128 143 Q 133 148 138 143",
                            null,
                            "line_ink",
                            sw = 2.2,
                        )
                    ),
            ),
            part(
                "mouth_cat_w",
                "Playful Storybook Smile",
                "mouth",
                "mouth",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 117 142 Q 122.5 149.5 128 142 Q 133.5 149.5 139 142",
                            null,
                            "line_ink",
                            sw = 2.2,
                        )
                    ),
            ),
            part(
                "mouth_sip_smile",
                "Cozy Matcha Sip",
                "mouth",
                "mouth",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 122 144 Q 128 149.5 134 144",
                            null,
                            "line_ink",
                            sw = 2.2,
                        )
                    ),
            ),
            part(
                "mouth_calm_rest",
                "Calm Restful Mouth",
                "mouth",
                "mouth",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 122 145 Q 128 147.5 134 145",
                            null,
                            "line_ink",
                            sw = 2.0,
                            opacity = 0.88,
                        )
                    ),
            ),
        )

    private fun buildMouthPartsB(): List<MirrorPartDefinition> =
        listOf(
            part(
                "mouth_laugh_open",
                "Joyful Open Laugh",
                "mouth",
                "mouth",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 115 141 Q 128 138.5 141 141 C 141 154 134 157 128 157 C 122 157 115 154 115 141 Z",
                            linGrad(128.0, 140.0, 128.0, 157.0, "#6E2A3F", "#9E3E52"),
                            stroke = "line_ink",
                            sw = 2.1,
                        ),
                        fillStroke(
                            "M 121 152 Q 128 147 135 152 C 132 156 124 156 121 152 Z",
                            "#F29B92",
                            null,
                        ),
                        fillStroke(
                            "M 118 141.5 Q 128 139.5 138 141.5 L 136 144 Q 128 143 120 144 Z",
                            "#FFFDF8",
                            null,
                        ),
                    ),
            ),
            part(
                "mouth_talk_mid",
                "Walkie Talk Syllable Mid",
                "mouth",
                "mouth",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 120 143 Q 128 140.5 136 143 Q 128 153 120 143 Z",
                            linGrad(
                                128.0,
                                141.0,
                                128.0,
                                152.0,
                                "accent_primary:-0.20",
                                "accent_primary",
                            ),
                            stroke = "line_ink",
                            sw = 2.0,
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
                        gradStroke(
                            "M 118 141 Q 128 139 138 141 C 138 153 118 153 118 141 Z",
                            linGrad(128.0, 140.0, 128.0, 153.0, "#6E2A3F", "#A64B5F"),
                            stroke = "line_ink",
                            sw = 2.1,
                        ),
                        fillStroke(
                            "M 122 149 Q 128 145.5 134 149 C 132 152 124 152 122 149 Z",
                            "#F29B92",
                            null,
                        ),
                    ),
            ),
            part(
                "hair_crown_tuft",
                "Fluffy Crown Tuft",
                "hair_front",
                "head",
                paths =
                    arrayOf(
                        gradStroke(
                            "M 119 76 Q 123 68 128 74 Q 133 67 137 76",
                            linGrad(120.0, 68.0, 136.0, 76.0, "fur_primary:+0.22", "fur_primary"),
                            stroke = "line_ink",
                            sw = 1.9,
                        )
                    ),
            ),
        )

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
        MirrorStarterAnimalPack.part(id, name, slot, bone, ax, ay, masks, *paths)

    private fun fillStroke(
        d: String,
        fill: String?,
        stroke: String? = "line_ink",
        sw: Double = 2.4,
        rule: MirrorFillRule = MirrorFillRule.NONZERO,
        opacity: Double = 1.0,
    ): MirrorVectorPrimitive =
        MirrorStarterAnimalPack.fillStroke(d, fill, stroke, sw, rule, opacity)

    private fun gradStroke(
        d: String,
        gradient: MirrorGradientSpec,
        stroke: String? = "line_ink",
        sw: Double = 2.4,
        opacity: Double = 1.0,
        shadow: MirrorShadowSpec? = null,
        rule: MirrorFillRule = MirrorFillRule.NONZERO,
    ): MirrorVectorPrimitive =
        MirrorStarterAnimalPack.gradStroke(d, gradient, stroke, sw, opacity, shadow, rule)

    private fun linGrad(
        x0: Double,
        y0: Double,
        x1: Double,
        y1: Double,
        c0: String,
        c1: String,
        c2: String? = null,
    ): MirrorGradientSpec = MirrorStarterAnimalPack.linGrad(x0, y0, x1, y1, c0, c1, c2)

    private fun radGrad(
        cx: Double,
        cy: Double,
        r: Double,
        vararg stops: MirrorGradientStop,
    ): MirrorGradientSpec =
        MirrorGradientSpec(MirrorGradientKind.RADIAL, cx, cy, 0.0, 0.0, r, stops.toList())

    private fun stop(offset: Double, colorRef: String, opacity: Double = 1.0): MirrorGradientStop =
        MirrorGradientStop(offset, colorRef, opacity)

    private fun softShadow(
        dx: Double,
        dy: Double,
        blur: Double,
        colorRef: String = "line_ink",
        opacity: Double = 0.22,
    ): MirrorShadowSpec = MirrorShadowSpec(dx, dy, blur, colorRef, opacity)

    private fun ellipseD(cx: Double, cy: Double, rx: Double, ry: Double): String =
        MirrorStarterAnimalPack.ellipseD(cx, cy, rx, ry)
}
