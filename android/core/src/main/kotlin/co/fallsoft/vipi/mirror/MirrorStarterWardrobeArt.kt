package co.fallsoft.vipi.mirror

/** Modular headwear, hand props, and ambient FX parts for [MirrorStarterAnimalPack]. */
internal object MirrorStarterWardrobeArt {
    fun buildHeadwearParts(): List<MirrorPartDefinition> =
        buildHeadwearPartsA() + buildHeadwearPartsB()

    private fun buildHeadwearPartsA(): List<MirrorPartDefinition> =
        buildHeadwearPartsA1() + buildHeadwearPartsA2()

    private fun buildHeadwearPartsA1(): List<MirrorPartDefinition> =
        listOf(
            part(
                "beret",
                "Autumn Guava Beret",
                "headwear",
                "headwear",
                128.0,
                68.0,
                listOf("crop_top_hair"),
                gradStroke(
                    "M 92 78 C 88 53 116 44 148 49 C 168 53 174 68 164 78 C 142 69 114 69 92 78 Z",
                    linGrad(
                        96.0,
                        46.0,
                        166.0,
                        78.0,
                        "accent_primary:+0.32",
                        "accent_primary",
                        "accent_primary:-0.20",
                    ),
                    sw = 2.2,
                    shadow = MirrorShadowSpec(0.0, 4.5, 5.5, "line_ink", 0.24),
                ),
                fillStroke(
                    "M 98 71 C 118 65 142 65 160 72",
                    null,
                    "accent_primary:-0.26",
                    sw = 1.5,
                    opacity = 0.62,
                ),
                fillStroke(
                    "M 106 54 C 122 49 140 50 152 55",
                    null,
                    "accent_primary:+0.46",
                    sw = 1.9,
                    opacity = 0.56,
                ),
                fillStroke(
                    "M 129 46 Q 134 38 140 40",
                    null,
                    "line_ink",
                    sw = 2.4,
                ),
            )
        )

    private fun buildHeadwearPartsA2(): List<MirrorPartDefinition> =
        listOf(
            part(
                "beanie",
                "Knit Cuffed Beanie",
                "headwear",
                "headwear",
                128.0,
                68.0,
                listOf("crop_top_hair"),
                gradStroke(
                    "M 84 82 C 85 52 106 42 128 42 C 150 42 171 52 172 82 Z",
                    linGrad(
                        94.0,
                        42.0,
                        162.0,
                        80.0,
                        "accent_primary:+0.26",
                        "accent_primary",
                        "accent_primary:-0.20",
                    ),
                    sw = 2.2,
                    shadow = MirrorShadowSpec(0.0, 4.5, 5.5, "line_ink", 0.22),
                ),
                gradStroke(
                    "M 79 88 C 102 76 154 76 177 88 C 179 79 177 72 173 69 C 150 58 106 58 83 69 C 79 72 77 79 79 88 Z",
                    linGrad(
                        80.0,
                        62.0,
                        176.0,
                        88.0,
                        "accent_secondary:+0.24",
                        "accent_secondary",
                        "accent_secondary:-0.16",
                    ),
                    stroke = "line_ink",
                    sw = 2.0,
                ),
                fillStroke(
                    "M 96 67 L 95 79 M 112 63 L 112 76 M 128 62 L 128 75 M 144 63 L 144 76 M 160 67 L 161 79",
                    null,
                    "line_ink",
                    sw = 1.25,
                    opacity = 0.42,
                ),
                gradStroke(
                    ellipseD(128.0, 38.0, 8.8, 7.6),
                    radGrad(
                        125.0,
                        35.0,
                        10.0,
                        MirrorGradientStop(0.0, "accent_secondary:+0.32"),
                        MirrorGradientStop(1.0, "accent_secondary:-0.16"),
                    ),
                    stroke = "line_ink",
                    sw = 2.0,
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
                gradStroke(
                    "M 128 46 C 186 46 206 78 197 146 C 191 180 166 194 128 194 C 90 194 65 180 59 146 C 50 78 70 46 128 46 M 128 80 C 98 80 82 102 84 132 C 86 154 104 166 128 166 C 152 166 170 154 172 132 C 174 102 158 80 128 80 Z",
                    linGrad(
                        72.0,
                        48.0,
                        188.0,
                        192.0,
                        "accent_primary:+0.22",
                        "accent_primary",
                        "accent_primary:-0.18",
                    ),
                    sw = 2.3,
                    shadow = MirrorShadowSpec(0.0, 3.0, 4.5, "line_ink", 0.16),
                    rule = MirrorFillRule.EVENODD,
                ),
                fillStroke(
                    "M 70 156 Q 128 182 186 156 M 78 168 Q 128 190 178 168",
                    null,
                    "accent_secondary",
                    sw = 1.8,
                    opacity = 0.72,
                ),
                fillStroke(
                    "M 86 64 C 108 52 146 51 168 62",
                    null,
                    "accent_primary:+0.42",
                    sw = 2.0,
                    opacity = 0.45,
                ),
            ),
        )

    private fun buildHeadwearPartsB(): List<MirrorPartDefinition> =
        listOf(
            part(
                "sunhat",
                "Woven Brim Sunhat",
                "headwear",
                "headwear",
                128.0,
                68.0,
                listOf("crop_top_hair"),
                gradStroke(
                    "M 48 84 Q 128 63 208 84 Q 128 100 48 84 Z",
                    linGrad(
                        54.0,
                        70.0,
                        200.0,
                        96.0,
                        "accent_secondary:+0.26",
                        "accent_secondary",
                        "accent_secondary:-0.20",
                    ),
                    sw = 2.2,
                    shadow = MirrorShadowSpec(0.0, 5.0, 6.0, "line_ink", 0.24),
                ),
                gradStroke(
                    "M 86 77 C 88 50 108 44 128 44 C 148 44 168 50 170 77 Z",
                    linGrad(
                        92.0,
                        44.0,
                        164.0,
                        76.0,
                        "accent_secondary:+0.30",
                        "accent_secondary",
                        "accent_secondary:-0.16",
                    ),
                    sw = 2.2,
                ),
                gradStroke(
                    "M 86 77 Q 128 69 170 77 L 169 68 Q 128 60 87 68 Z",
                    linGrad(
                        86.0,
                        64.0,
                        170.0,
                        76.0,
                        "accent_primary:+0.22",
                        "accent_primary",
                        "accent_primary:-0.18",
                    ),
                    stroke = "line_ink",
                    sw = 1.8,
                ),
                fillStroke(
                    "M 72 82 Q 128 73 184 82",
                    null,
                    "accent_secondary:-0.28",
                    sw = 1.1,
                    opacity = 0.55,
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
                gradStroke(
                    "M 76 87 C 72 54 100 42 128 44 C 156 42 184 54 180 87 Q 128 70 76 87 Z",
                    linGrad(
                        80.0,
                        44.0,
                        178.0,
                        86.0,
                        "accent_primary:+0.24",
                        "accent_primary",
                        "accent_primary:-0.20",
                    ),
                    sw = 2.3,
                    shadow = MirrorShadowSpec(0.0, 4.5, 5.5, "line_ink", 0.22),
                ),
                fillStroke(
                    "M 86 68 Q 128 52 170 68 M 96 56 Q 128 46 160 56 M 120 76 L 136 46",
                    null,
                    "accent_secondary",
                    sw = 1.8,
                    opacity = 0.80,
                ),
            ),
        )

    fun buildHandPropParts(): List<MirrorPartDefinition> =
        buildHandPropPartsA() + buildHandPropPartsB() + buildHandPropPartsC()

    private fun buildHandPropPartsA(): List<MirrorPartDefinition> =
        buildHandPropPartsA1() + buildHandPropPartsA2()

    private fun buildHandPropPartsA1(): List<MirrorPartDefinition> =
        listOf(
            part(
                "matcha_cup",
                "Steaming Ceramic Matcha Cup",
                "prop_hand",
                "prop_right",
                166.0,
                174.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 140 166 L 174 166 C 174 186 168 198 157 198 C 146 198 140 186 140 166 Z",
                            linGrad(140.0, 166.0, 174.0, 198.0, "#FFF8EE", "#E6D2C0", "#C9A994"),
                            sw = 2.1,
                            shadow = MirrorShadowSpec(1.0, 4.0, 5.0, "line_ink", 0.22),
                        ),
                        fillStroke(
                            "M 173 172 C 184 171 184 188 172 188",
                            null,
                            "line_ink",
                            sw = 2.5,
                        ),
                        fillStroke(
                            "M 142 176 Q 157 181 172 176 L 171 184 Q 157 188 143 184 Z",
                            "accent_primary",
                            null,
                            opacity = 0.84,
                        ),
                        gradStroke(
                            ellipseD(157.0, 166.0, 16.5, 4.2),
                            linGrad(142.0, 164.0, 172.0, 168.0, "#7C9B6B", "#527046"),
                            stroke = "line_ink",
                            sw = 1.6,
                        ),
                        gradStroke(
                            ellipseD(138.0, 179.0, 7.2, 5.5),
                            radGrad(
                                136.0,
                                177.0,
                                8.0,
                                MirrorGradientStop(0.0, "fur_primary:+0.20"),
                                MirrorGradientStop(1.0, "fur_primary:-0.14"),
                            ),
                            stroke = "line_ink",
                            sw = 1.8,
                        ),
                        gradStroke(
                            ellipseD(175.5, 181.0, 6.2, 5.0),
                            radGrad(
                                174.0,
                                179.0,
                                7.0,
                                MirrorGradientStop(0.0, "fur_primary:+0.20"),
                                MirrorGradientStop(1.0, "fur_primary:-0.14"),
                            ),
                            stroke = "line_ink",
                            sw = 1.7,
                        ),
                        fillStroke(
                            "M 152 158 Q 147 148 154 139 M 162 158 Q 167 148 160 140",
                            null,
                            "#FFFDF8",
                            sw = 2.0,
                            opacity = 0.78,
                        ),
                    ),
            )
        )

    private fun buildHandPropPartsA2(): List<MirrorPartDefinition> =
        listOf(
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
                            "M 68 118 C 64 62 94 46 128 46 C 162 46 192 62 188 118",
                            null,
                            "line_ink",
                            sw = 7.2,
                        ),
                        fillStroke(
                            "M 68 118 C 64 62 94 46 128 46 C 162 46 192 62 188 118",
                            null,
                            "accent_primary:+0.14",
                            sw = 3.8,
                        ),
                        gradStroke(
                            "M 68 106 C 74 106 78 111 78 118 L 78 134 C 78 141 74 146 68 146 C 62 146 58 141 58 134 L 58 118 C 58 111 62 106 68 106 Z",
                            linGrad(
                                58.0,
                                106.0,
                                78.0,
                                146.0,
                                "accent_primary:+0.26",
                                "accent_primary",
                                "accent_primary:-0.20",
                            ),
                            sw = 2.2,
                            shadow = MirrorShadowSpec(2.0, 3.0, 4.0, "line_ink", 0.22),
                        ),
                        gradStroke(
                            "M 188 106 C 194 106 198 111 198 118 L 198 134 C 198 141 194 146 188 146 C 182 146 178 141 178 134 L 178 118 C 178 111 182 106 188 106 Z",
                            linGrad(
                                178.0,
                                106.0,
                                198.0,
                                146.0,
                                "accent_primary:+0.26",
                                "accent_primary",
                                "accent_primary:-0.20",
                            ),
                            sw = 2.2,
                            shadow = MirrorShadowSpec(-2.0, 3.0, 4.0, "line_ink", 0.22),
                        ),
                    ),
            ),
            part(
                "lantern",
                "Warm Twilight Paper Lantern",
                "prop_hand",
                "prop_right",
                186.0,
                160.0,
                paths =
                    arrayOf(
                        gradStroke(
                            ellipseD(186.0, 160.0, 32.0, 32.0),
                            radGrad(
                                186.0,
                                160.0,
                                32.0,
                                MirrorGradientStop(0.0, "#FFE29A", 0.56),
                                MirrorGradientStop(0.55, "#F9B86B", 0.22),
                                MirrorGradientStop(1.0, "#F9B86B", 0.0),
                            ),
                            stroke = null,
                        ),
                        gradStroke(
                            "M 186 142 C 203 142 205 174 186 178 C 167 174 169 142 186 142 Z",
                            radGrad(
                                182.0,
                                156.0,
                                20.0,
                                MirrorGradientStop(0.0, "#FFF9E0"),
                                MirrorGradientStop(0.55, "accent_secondary"),
                                MirrorGradientStop(1.0, "#D97F43"),
                            ),
                            stroke = "line_ink",
                            sw = 2.0,
                        ),
                        fillStroke(
                            "M 186 128 L 186 142 M 178 142 L 194 142 M 179 178 L 193 178 M 186 178 L 186 188",
                            null,
                            "line_ink",
                            sw = 2.2,
                        ),
                        fillStroke(
                            "M 171 154 Q 186 159 201 154 M 171 165 Q 186 170 201 165",
                            null,
                            "accent_primary",
                            sw = 1.3,
                            opacity = 0.55,
                        ),
                    ),
            ),
        )

    private fun buildHandPropPartsB(): List<MirrorPartDefinition> =
        listOf(
            part(
                "crescent_moon",
                "Sleepy Crescent Moon Charm",
                "prop_hand",
                "prop_left",
                64.0,
                128.0,
                paths =
                    arrayOf(
                        gradStroke(
                            ellipseD(64.0, 128.0, 26.0, 26.0),
                            radGrad(
                                64.0,
                                128.0,
                                26.0,
                                MirrorGradientStop(0.0, "#FFE9A8", 0.48),
                                MirrorGradientStop(1.0, "#FFE9A8", 0.0),
                            ),
                            stroke = null,
                        ),
                        gradStroke(
                            "M 68 109 C 47 112 43 136 60 146 C 68 150 75 147 79 142 C 64 143 57 126 68 109 Z",
                            linGrad(
                                48.0,
                                110.0,
                                76.0,
                                146.0,
                                "#FFF9DC",
                                "accent_secondary",
                                "#E5B454",
                            ),
                            stroke = "line_ink",
                            sw = 1.9,
                        ),
                    ),
            ),
            part(
                "open_book",
                "Storybook Hardcover",
                "prop_hand",
                "torso",
                128.0,
                192.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 86 178 Q 108 171 128 178 Q 148 171 170 178 L 166 210 Q 146 204 128 212 Q 110 204 90 210 Z",
                            linGrad(
                                86.0,
                                174.0,
                                170.0,
                                210.0,
                                "accent_primary:+0.16",
                                "accent_primary",
                                "accent_primary:-0.20",
                            ),
                            sw = 2.1,
                            shadow = MirrorShadowSpec(0.0, 4.0, 5.0, "line_ink", 0.24),
                        ),
                        gradStroke(
                            "M 91 176 Q 110 170 128 178 L 128 206 Q 110 199 94 205 Z",
                            linGrad(91.0, 174.0, 128.0, 206.0, "#FFFDF8", "#EFE3D0"),
                            stroke = "line_ink",
                            sw = 1.4,
                        ),
                        gradStroke(
                            "M 128 178 Q 146 170 165 176 L 162 205 Q 146 199 128 206 Z",
                            linGrad(128.0, 174.0, 165.0, 206.0, "#EFE3D0", "#FFFDF8"),
                            stroke = "line_ink",
                            sw = 1.4,
                        ),
                        fillStroke(
                            "M 98 184 Q 110 180 121 185 M 99 191 Q 110 187 121 192 M 135 185 Q 146 180 158 184 M 135 192 Q 146 187 157 191",
                            null,
                            "line_ink",
                            sw = 1.1,
                            opacity = 0.40,
                        ),
                        gradStroke(
                            ellipseD(92.0, 194.0, 7.0, 5.5),
                            radGrad(
                                90.0,
                                192.0,
                                8.0,
                                MirrorGradientStop(0.0, "fur_primary:+0.18"),
                                MirrorGradientStop(1.0, "fur_primary:-0.14"),
                            ),
                            stroke = "line_ink",
                            sw = 1.7,
                        ),
                        gradStroke(
                            ellipseD(164.0, 194.0, 7.0, 5.5),
                            radGrad(
                                162.0,
                                192.0,
                                8.0,
                                MirrorGradientStop(0.0, "fur_primary:+0.18"),
                                MirrorGradientStop(1.0, "fur_primary:-0.14"),
                            ),
                            stroke = "line_ink",
                            sw = 1.7,
                        ),
                    ),
            ),
        )

    private fun buildHandPropPartsC(): List<MirrorPartDefinition> =
        listOf(
            part(
                "umbrella_rain",
                "Sage Rain Umbrella",
                "prop_hand",
                "root",
                128.0,
                92.0,
                paths =
                    arrayOf(
                        fillStroke(
                            "M 70 62 C 62 104 60 144 62 168 C 63 175 74 176 75 168",
                            null,
                            "line_ink",
                            sw = 2.5,
                        ),
                        gradStroke(
                            "M 40 76 C 54 40 108 32 150 56 Q 126 56 112 71 Q 96 58 78 73 Q 58 62 40 76 Z",
                            linGrad(48.0, 38.0, 144.0, 74.0, "#8BA69A", "#5F7E73", "#465F57"),
                            sw = 2.2,
                            shadow = MirrorShadowSpec(0.0, 5.0, 6.0, "line_ink", 0.24),
                        ),
                        fillStroke(
                            "M 96 40 Q 95 56 78 73 M 96 40 Q 112 55 112 71 M 96 40 L 99 33",
                            null,
                            "line_ink",
                            sw = 1.5,
                            opacity = 0.72,
                        ),
                    ),
            ),
            part(
                "ramen_bowl",
                "Steaming Ramen Bowl",
                "prop_hand",
                "prop_right",
                138.0,
                186.0,
                paths =
                    arrayOf(
                        gradStroke(
                            "M 118 178 L 176 178 C 176 202 165 212 147 212 C 129 212 118 202 118 178 Z",
                            linGrad(
                                118.0,
                                178.0,
                                176.0,
                                212.0,
                                "accent_primary:+0.20",
                                "accent_primary",
                                "accent_primary:-0.22",
                            ),
                            sw = 2.1,
                            shadow = MirrorShadowSpec(0.0, 4.0, 5.0, "line_ink", 0.22),
                        ),
                        gradStroke(
                            ellipseD(147.0, 178.0, 28.0, 6.5),
                            linGrad(122.0, 174.0, 172.0, 182.0, "#F9DFA0", "#D98E45"),
                            stroke = "line_ink",
                            sw = 1.8,
                        ),
                        fillStroke(
                            "M 132 178 Q 140 172 148 178 Q 156 172 164 178",
                            null,
                            "#FFF4D0",
                            sw = 2.1,
                        ),
                        fillStroke(
                            "M 150 172 L 184 156 M 156 175 L 187 162",
                            null,
                            "#7A4E36",
                            sw = 2.1,
                        ),
                        fillStroke(
                            "M 140 169 Q 137 162 141 156 M 152 167 Q 155 160 151 154",
                            null,
                            "#FFFDF8",
                            sw = 1.9,
                            opacity = 0.72,
                        ),
                        gradStroke(
                            ellipseD(119.0, 192.0, 7.2, 5.5),
                            radGrad(
                                117.0,
                                190.0,
                                8.0,
                                MirrorGradientStop(0.0, "fur_primary:+0.20"),
                                MirrorGradientStop(1.0, "fur_primary:-0.14"),
                            ),
                            stroke = "line_ink",
                            sw = 1.7,
                        ),
                    ),
            ),
        )

    fun buildAmbientFxParts(): List<MirrorPartDefinition> =
        listOf(
            part(
                "fx_steam_curls",
                "Warm Steam Wisps",
                "fx_overlay",
                "root",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 192 108 Q 198 96 191 86 Q 186 78 193 70 M 204 116 Q 210 104 203 94 Q 198 86 204 78",
                            null,
                            "#FFFDF8",
                            sw = 2.3,
                            opacity = 0.88,
                        )
                    ),
            ),
            part(
                "fx_sparkles_joy",
                "Storybook Joy Sparkles",
                "fx_overlay",
                "root",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 62 76 L 65 84 L 73 87 L 65 90 L 62 98 L 59 90 L 51 87 L 59 84 Z M 196 86 L 198.5 92.5 L 205 95 L 198.5 97.5 L 196 104 L 193.5 97.5 L 187 95 L 193.5 92.5 Z M 184 58 L 186 63 L 191 65 L 186 67 L 184 72 L 182 67 L 177 65 L 182 63 Z",
                            "accent_secondary",
                            "line_ink",
                            sw = 1.3,
                        )
                    ),
            ),
            part(
                "fx_music_notes",
                "Floating Vinyl Notes",
                "fx_overlay",
                "root",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 192 78 L 192 104 M 192 78 L 208 72 L 208 98",
                            null,
                            "accent_primary",
                            sw = 2.4,
                        ),
                        fillStroke(
                            ellipseD(187.5, 104.0, 4.5, 3.4) +
                                " " +
                                ellipseD(203.5, 98.0, 4.5, 3.4),
                            "accent_primary",
                            null,
                        ),
                    ),
            ),
            part(
                "fx_rain_drops",
                "Gentle Rain Drops",
                "fx_overlay",
                "root",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 176 74 L 170 86 M 194 92 L 188 104 M 168 112 L 163 122 M 58 110 L 52 122 M 186 128 L 181 138",
                            null,
                            "#6A8F9B",
                            sw = 2.1,
                            opacity = 0.72,
                        )
                    ),
            ),
            part(
                "fx_sleepy_zzz",
                "Sleepy Twilight Zzz",
                "fx_overlay",
                "root",
                paths =
                    arrayOf(
                        fillStroke(
                            "M 176 72 L 188 72 L 176 84 L 188 84 M 194 56 L 203 56 L 194 65 L 203 65",
                            null,
                            "accent_primary",
                            sw = 2.2,
                            opacity = 0.85,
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
    ): MirrorGradientSpec = MirrorStarterAnimalPack.radGrad(cx, cy, r, *stops)

    private fun ellipseD(cx: Double, cy: Double, rx: Double, ry: Double): String =
        MirrorStarterAnimalPack.ellipseD(cx, cy, rx, ry)
}
