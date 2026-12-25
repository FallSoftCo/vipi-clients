import Foundation

/// Storybook risograph v2 species anatomy for `MirrorStarterAnimalPack`.
enum MirrorStarterSpeciesArt: Sendable {
    static func buildAllSpeciesArtParts() -> [MirrorPartDefinition] {
        buildSpeciesGroup0() + buildSpeciesGroup1() + buildSpeciesGroup2() + buildSpeciesGroup3() + buildSpeciesGroup4() + buildSpeciesGroup5() + buildSpeciesGroup6() + buildSpeciesGroup7() + buildSpeciesGroup8()
    }

    private static func buildSpeciesGroup0() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "brows_curious_tilt",
                name: "Curious Raised Brow",
                slot: "eyebrows",
                boneId: "brows",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 95 104 Q 103 101 111 104 M 145 100 Q 153 94.5 161 101", strokeRole: "line_ink", strokeWidth: 2.2, opacity: 0.85)
                ]
            ),
            MirrorPartDefinition(
                partId: "brows_shiba_dots",
                name: "Shiba Cream Brow Pips",
                slot: "eyebrows",
                boneId: "brows",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 103.0 98.4 C 105.9 98.4 108.2 100.0 108.2 102.0 C 108.2 104.0 105.9 105.6 103.0 105.6 C 100.1 105.6 97.8 104.0 97.8 102.0 C 97.8 100.0 100.1 98.4 103.0 98.4 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 103, y0: 99, x1: 103, y1: 106, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.20"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary")])),
                    MirrorVectorPrimitive(d: "M 153.0 98.4 C 155.9 98.4 158.2 100.0 158.2 102.0 C 158.2 104.0 155.9 105.6 153.0 105.6 C 150.1 105.6 147.8 104.0 147.8 102.0 C 147.8 100.0 150.1 98.4 153.0 98.4 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 153, y0: 99, x1: 153, y1: 106, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.20"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "brows_soft_arc",
                name: "Soft Relaxed Brows",
                slot: "eyebrows",
                boneId: "brows",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 95 103 Q 103 98.5 111 103 M 145 103 Q 153 98.5 161 103", strokeRole: "line_ink", strokeWidth: 2.1, opacity: 0.85)
                ]
            ),
            MirrorPartDefinition(
                partId: "ears_calico_cat",
                name: "Calico Cat Ears",
                slot: "ears_front",
                boneId: "ear_right",
                anchorPoint: MirrorPoint(x: 128, y: 74),
                paths: [
                    MirrorVectorPrimitive(d: "M 80 94 C 74 76 74 58 80 50 C 89 51 100 64 110 80 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 78, y0: 50, x1: 108, y1: 88, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.14"), MirrorGradientStop(offset: 0.55, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary:-0.12")])),
                    MirrorVectorPrimitive(d: "M 176 94 C 182 76 182 58 176 50 C 167 51 156 64 146 80 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 176, y0: 50, x1: 150, y1: 88, stops: [MirrorGradientStop(offset: 0, colorRef: "#5B4A50"), MirrorGradientStop(offset: 1, colorRef: "#3D2B33")])),
                    MirrorVectorPrimitive(d: "M 85 88 C 82 74 82 64 85 59 C 92 61 98 70 103 80 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 58, x1: 130, y1: 96, stops: [MirrorGradientStop(offset: 0, colorRef: "inner_ear:+0.28"), MirrorGradientStop(offset: 0.55, colorRef: "inner_ear"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:-0.14")])),
                    MirrorVectorPrimitive(d: "M 171 88 C 174 74 174 64 171 59 C 164 61 158 70 153 80 Z", opacity: 0.85, fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 58, x1: 130, y1: 96, stops: [MirrorGradientStop(offset: 0, colorRef: "inner_ear:+0.28"), MirrorGradientStop(offset: 0.55, colorRef: "inner_ear"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:-0.14")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "ears_lop_rabbit",
                name: "Velvet Lop Rabbit Ears",
                slot: "ears_front",
                boneId: "ear_left",
                anchorPoint: MirrorPoint(x: 128, y: 82),
                paths: [
                    MirrorVectorPrimitive(d: "M 88 86 C 67 88 53 116 56 146 C 58 164 70 166 78 154 C 84 142 84 116 90 96 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 62, y0: 88, x1: 82, y1: 160, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.20"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")]), shadow: MirrorShadowSpec(dx: -2, dy: 4, blur: 5, colorRef: "line_ink", opacity: 0.16)),
                    MirrorVectorPrimitive(d: "M 168 86 C 189 88 203 116 200 146 C 198 164 186 166 178 154 C 172 142 172 116 166 96 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 194, y0: 88, x1: 174, y1: 160, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.20"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")]), shadow: MirrorShadowSpec(dx: 2, dy: 4, blur: 5, colorRef: "line_ink", opacity: 0.16)),
                    MirrorVectorPrimitive(d: "M 81 102 C 68 110 62 134 65 149 C 69 154 74 146 77 132 Z", opacity: 0.85, fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 58, x1: 130, y1: 96, stops: [MirrorGradientStop(offset: 0, colorRef: "inner_ear:+0.28"), MirrorGradientStop(offset: 0.55, colorRef: "inner_ear"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:-0.14")])),
                    MirrorVectorPrimitive(d: "M 175 102 C 188 110 194 134 191 149 C 187 154 182 146 179 132 Z", opacity: 0.85, fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 58, x1: 130, y1: 96, stops: [MirrorGradientStop(offset: 0, colorRef: "inner_ear:+0.28"), MirrorGradientStop(offset: 0.55, colorRef: "inner_ear"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:-0.14")]))
                ]
            )
        ]
    }

    private static func buildSpeciesGroup1() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "ears_moon_bear",
                name: "Moon Bear Rounded Ears",
                slot: "ears_back",
                boneId: "ear_left",
                anchorPoint: MirrorPoint(x: 128, y: 74),
                paths: [
                    MirrorVectorPrimitive(d: "M 74 96 C 61 82 65 59 84 56 C 98 54 108 66 104 82 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 84, y0: 48, x1: 164, y1: 98, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")])),
                    MirrorVectorPrimitive(d: "M 182 96 C 195 82 191 59 172 56 C 158 54 148 66 152 82 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 84, y0: 48, x1: 164, y1: 98, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")])),
                    MirrorVectorPrimitive(d: "M 78 88 C 71 78 75 65 86 64 C 95 63 100 71 97 81 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 58, x1: 130, y1: 96, stops: [MirrorGradientStop(offset: 0, colorRef: "inner_ear:+0.28"), MirrorGradientStop(offset: 0.55, colorRef: "inner_ear"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:-0.14")])),
                    MirrorVectorPrimitive(d: "M 178 88 C 185 78 181 65 170 64 C 161 63 156 71 159 81 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 58, x1: 130, y1: 96, stops: [MirrorGradientStop(offset: 0, colorRef: "inner_ear:+0.28"), MirrorGradientStop(offset: 0.55, colorRef: "inner_ear"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:-0.14")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "ears_owl_tufts",
                name: "Barn Owl Feather Tufts",
                slot: "ears_front",
                boneId: "ear_left",
                anchorPoint: MirrorPoint(x: 128, y: 74),
                paths: [
                    MirrorVectorPrimitive(d: "M 84 85 C 72 74 71 60 80 55 C 88 55 96 66 102 77 Z", strokeRole: "line_ink", strokeWidth: 2.2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 84, y0: 48, x1: 164, y1: 98, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")])),
                    MirrorVectorPrimitive(d: "M 172 85 C 184 74 185 60 176 55 C 168 55 160 66 154 77 Z", strokeRole: "line_ink", strokeWidth: 2.2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 84, y0: 48, x1: 164, y1: 98, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")])),
                    MirrorVectorPrimitive(d: "M 84 72 Q 87 67 91 71 M 172 72 Q 169 67 165 71", strokeRole: "fur_primary:-0.28", strokeWidth: 1.4, opacity: 0.7)
                ]
            ),
            MirrorPartDefinition(
                partId: "ears_red_fox",
                name: "Red Fox Pointed Ears",
                slot: "ears_front",
                boneId: "ear_left",
                anchorPoint: MirrorPoint(x: 128, y: 74),
                paths: [
                    MirrorVectorPrimitive(d: "M 79 98 C 68 78 64 56 71 42 C 83 41 98 59 109 79 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 84, y0: 48, x1: 164, y1: 98, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")]), shadow: MirrorShadowSpec(dx: -1, dy: 3, blur: 4, colorRef: "line_ink", opacity: 0.14)),
                    MirrorVectorPrimitive(d: "M 177 98 C 188 78 192 56 185 42 C 173 41 158 59 147 79 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 84, y0: 48, x1: 164, y1: 98, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")]), shadow: MirrorShadowSpec(dx: 1, dy: 3, blur: 4, colorRef: "line_ink", opacity: 0.14)),
                    MirrorVectorPrimitive(d: "M 71 42 C 76 41 83 47 86 55 C 78 53 73 54 68 60 C 67 53 68 46 71 42 Z", fillRole: "line_ink", opacity: 0.85),
                    MirrorVectorPrimitive(d: "M 185 42 C 180 41 173 47 170 55 C 178 53 183 54 188 60 C 189 53 188 46 185 42 Z", fillRole: "line_ink", opacity: 0.85),
                    MirrorVectorPrimitive(d: "M 84 91 C 78 76 75 61 79 52 C 87 55 96 67 102 80 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 80, y0: 52, x1: 102, y1: 88, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.20"), MirrorGradientStop(offset: 0.55, colorRef: "inner_ear"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:-0.12")])),
                    MirrorVectorPrimitive(d: "M 172 91 C 178 76 181 61 177 52 C 169 55 160 67 154 80 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 176, y0: 52, x1: 154, y1: 88, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.20"), MirrorGradientStop(offset: 0.55, colorRef: "inner_ear"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:-0.12")])),
                    MirrorVectorPrimitive(d: "M 87 86 Q 92 78 96 81 M 169 86 Q 164 78 160 81 M 85 77 Q 91 71 95 74 M 171 77 Q 165 71 161 74", strokeRole: "fur_secondary", strokeWidth: 2)
                ]
            ),
            MirrorPartDefinition(
                partId: "ears_shiba_inu",
                name: "Shiba Pricked Ears",
                slot: "ears_front",
                boneId: "ear_right",
                anchorPoint: MirrorPoint(x: 128, y: 74),
                paths: [
                    MirrorVectorPrimitive(d: "M 82 94 C 74 78 72 60 79 52 C 88 53 98 64 108 79 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 84, y0: 48, x1: 164, y1: 98, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")])),
                    MirrorVectorPrimitive(d: "M 174 94 C 182 78 184 60 177 52 C 168 53 158 64 148 79 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 84, y0: 48, x1: 164, y1: 98, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.16")])),
                    MirrorVectorPrimitive(d: "M 87 88 C 82 76 80 66 84 60 C 90 62 97 70 101 80 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 84, y0: 60, x1: 96, y1: 88, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.10"), MirrorGradientStop(offset: 0.55, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:+0.12")])),
                    MirrorVectorPrimitive(d: "M 169 88 C 174 76 176 66 172 60 C 166 62 159 70 155 80 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 172, y0: 60, x1: 160, y1: 88, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.10"), MirrorGradientStop(offset: 0.55, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:+0.12")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "eyes_blink_line",
                name: "Soft Blink Frame",
                slot: "eyes",
                boneId: "eyes",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 94 122 Q 103 123 112 122 M 144 122 Q 153 123 162 122", strokeRole: "eye", strokeWidth: 2.6)
                ]
            )
        ]
    }

    private static func buildSpeciesGroup2() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "eyes_chill_round",
                name: "Soulful Round Eyes",
                slot: "eyes",
                boneId: "eyes",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 103.0 110.2 C 109.4 110.2 114.5 115.5 114.5 122.0 C 114.5 128.5 109.4 133.8 103.0 133.8 C 96.6 133.8 91.5 128.5 91.5 122.0 C 91.5 115.5 96.6 110.2 103.0 110.2 Z", strokeRole: "line_ink", strokeWidth: 1.6, fillGradient: MirrorGradientSpec(kind: .linear, x0: 103, y0: 111, x1: 103, y1: 133, stops: [MirrorGradientStop(offset: 0, colorRef: "eye:-0.30"), MirrorGradientStop(offset: 0.55, colorRef: "eye"), MirrorGradientStop(offset: 1, colorRef: "#A06D3E")])),
                    MirrorVectorPrimitive(d: "M 153.0 110.2 C 159.4 110.2 164.5 115.5 164.5 122.0 C 164.5 128.5 159.4 133.8 153.0 133.8 C 146.6 133.8 141.5 128.5 141.5 122.0 C 141.5 115.5 146.6 110.2 153.0 110.2 Z", strokeRole: "line_ink", strokeWidth: 1.6, fillGradient: MirrorGradientSpec(kind: .linear, x0: 153, y0: 111, x1: 153, y1: 133, stops: [MirrorGradientStop(offset: 0, colorRef: "eye:-0.30"), MirrorGradientStop(offset: 0.55, colorRef: "eye"), MirrorGradientStop(offset: 1, colorRef: "#A06D3E")])),
                    MirrorVectorPrimitive(d: "M 103.0 114.5 C 106.4 114.5 109.2 117.4 109.2 121.0 C 109.2 124.6 106.4 127.5 103.0 127.5 C 99.6 127.5 96.8 124.6 96.8 121.0 C 96.8 117.4 99.6 114.5 103.0 114.5 Z M 153.0 114.5 C 156.4 114.5 159.2 117.4 159.2 121.0 C 159.2 124.6 156.4 127.5 153.0 127.5 C 149.6 127.5 146.8 124.6 146.8 121.0 C 146.8 117.4 149.6 114.5 153.0 114.5 Z", fillRole: "#26171E"),
                    MirrorVectorPrimitive(d: "M 99.5 114.1 C 101.4 114.1 102.9 115.6 102.9 117.5 C 102.9 119.4 101.4 120.9 99.5 120.9 C 97.6 120.9 96.1 119.4 96.1 117.5 C 96.1 115.6 97.6 114.1 99.5 114.1 Z M 149.5 114.1 C 151.4 114.1 152.9 115.6 152.9 117.5 C 152.9 119.4 151.4 120.9 149.5 120.9 C 147.6 120.9 146.1 119.4 146.1 117.5 C 146.1 115.6 147.6 114.1 149.5 114.1 Z", fillRole: "#FFFDF8"),
                    MirrorVectorPrimitive(d: "M 106.8 124.0 C 107.7 124.0 108.4 124.7 108.4 125.6 C 108.4 126.5 107.7 127.2 106.8 127.2 C 105.9 127.2 105.2 126.5 105.2 125.6 C 105.2 124.7 105.9 124.0 106.8 124.0 Z M 156.8 124.0 C 157.7 124.0 158.4 124.7 158.4 125.6 C 158.4 126.5 157.7 127.2 156.8 127.2 C 155.9 127.2 155.2 126.5 155.2 125.6 C 155.2 124.7 155.9 124.0 156.8 124.0 Z", fillRole: "#FFE8BF", opacity: 0.9)
                ]
            ),
            MirrorPartDefinition(
                partId: "eyes_happy_arc",
                name: "Happy Crescent Eyes",
                slot: "eyes",
                boneId: "eyes",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 93 122 Q 103 111 113 122 M 143 122 Q 153 111 163 122", strokeRole: "eye", strokeWidth: 3),
                    MirrorVectorPrimitive(d: "M 92 121 L 90 118 M 164 121 L 166 118", strokeRole: "eye", strokeWidth: 1.9)
                ]
            ),
            MirrorPartDefinition(
                partId: "eyes_sleepy_closed",
                name: "Sleepy Closed Eyes",
                slot: "eyes",
                boneId: "eyes",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 94 121 Q 103 128 112 121 M 144 121 Q 153 128 162 121", strokeRole: "eye", strokeWidth: 2.6),
                    MirrorVectorPrimitive(d: "M 95 123 L 92 125.5 M 103 125.5 L 103 128 M 161 123 L 164 125.5 M 153 125.5 L 153 128", strokeRole: "eye", strokeWidth: 1.6, opacity: 0.75)
                ]
            ),
            MirrorPartDefinition(
                partId: "eyes_sparkle_joy",
                name: "Sparkling Joy Eyes",
                slot: "eyes",
                boneId: "eyes",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 103.0 110.3 C 108.9 110.3 113.6 115.3 113.6 121.5 C 113.6 127.7 108.9 132.7 103.0 132.7 C 97.1 132.7 92.4 127.7 92.4 121.5 C 92.4 115.3 97.1 110.3 103.0 110.3 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 103, y0: 111, x1: 103, y1: 132, stops: [MirrorGradientStop(offset: 0, colorRef: "eye:-0.30"), MirrorGradientStop(offset: 0.55, colorRef: "eye"), MirrorGradientStop(offset: 1, colorRef: "eye:+0.28")])),
                    MirrorVectorPrimitive(d: "M 153.0 110.3 C 158.9 110.3 163.6 115.3 163.6 121.5 C 163.6 127.7 158.9 132.7 153.0 132.7 C 147.1 132.7 142.4 127.7 142.4 121.5 C 142.4 115.3 147.1 110.3 153.0 110.3 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 153, y0: 111, x1: 153, y1: 132, stops: [MirrorGradientStop(offset: 0, colorRef: "eye:-0.30"), MirrorGradientStop(offset: 0.55, colorRef: "eye"), MirrorGradientStop(offset: 1, colorRef: "eye:+0.28")])),
                    MirrorVectorPrimitive(d: "M 91.5 117.5 C 96 109.5 109 109.5 114.5 117 M 141.5 117 C 147 109.5 160 109.5 164.5 117.5", strokeRole: "line_ink", strokeWidth: 2.6),
                    MirrorVectorPrimitive(d: "M 99.5 112.7 C 101.8 112.7 103.7 114.7 103.7 117.2 C 103.7 119.7 101.8 121.7 99.5 121.7 C 97.2 121.7 95.3 119.7 95.3 117.2 C 95.3 114.7 97.2 112.7 99.5 112.7 Z M 149.5 112.7 C 151.8 112.7 153.7 114.7 153.7 117.2 C 153.7 119.7 151.8 121.7 149.5 121.7 C 147.2 121.7 145.3 119.7 145.3 117.2 C 145.3 114.7 147.2 112.7 149.5 112.7 Z", fillRole: "#FFFDF8"),
                    MirrorVectorPrimitive(d: "M 107.0 123.9 C 108.2 123.9 109.1 124.8 109.1 126.0 C 109.1 127.2 108.2 128.1 107.0 128.1 C 105.8 128.1 104.9 127.2 104.9 126.0 C 104.9 124.8 105.8 123.9 107.0 123.9 Z M 157.0 123.9 C 158.2 123.9 159.1 124.8 159.1 126.0 C 159.1 127.2 158.2 128.1 157.0 128.1 C 155.8 128.1 154.9 127.2 154.9 126.0 C 154.9 124.8 155.8 123.9 157.0 123.9 Z", fillRole: "#FFE8B5"),
                    MirrorVectorPrimitive(d: "M 105.0 113.5 C 105.7 113.5 106.3 114.1 106.3 114.8 C 106.3 115.5 105.7 116.1 105.0 116.1 C 104.3 116.1 103.7 115.5 103.7 114.8 C 103.7 114.1 104.3 113.5 105.0 113.5 Z M 155.0 113.5 C 155.7 113.5 156.3 114.1 156.3 114.8 C 156.3 115.5 155.7 116.1 155.0 116.1 C 154.3 116.1 153.7 115.5 153.7 114.8 C 153.7 114.1 154.3 113.5 155.0 113.5 Z", fillRole: "#FFFFFF", opacity: 0.88)
                ]
            ),
            MirrorPartDefinition(
                partId: "eyes_warm_almond",
                name: "Warm Storybook Eyes",
                slot: "eyes",
                boneId: "eyes",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 103 112 C 109.5 112 113 117 113 122 C 113 127.5 109 132 103 132 C 97 132 93 127.5 93 122 C 93 117 96.5 112 103 112 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 103, y0: 112, x1: 103, y1: 132, stops: [MirrorGradientStop(offset: 0, colorRef: "eye:-0.25"), MirrorGradientStop(offset: 0.55, colorRef: "eye"), MirrorGradientStop(offset: 1, colorRef: "eye:+0.18")])),
                    MirrorVectorPrimitive(d: "M 153 112 C 159.5 112 163 117 163 122 C 163 127.5 159 132 153 132 C 147 132 143 127.5 143 122 C 143 117 146.5 112 153 112 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 153, y0: 112, x1: 153, y1: 132, stops: [MirrorGradientStop(offset: 0, colorRef: "eye:-0.25"), MirrorGradientStop(offset: 0.55, colorRef: "eye"), MirrorGradientStop(offset: 1, colorRef: "eye:+0.18")])),
                    MirrorVectorPrimitive(d: "M 91.5 117.5 C 96 110.5 108 110.5 113.5 117 M 142.5 117 C 148 110.5 160 110.5 164.5 117.5", strokeRole: "line_ink", strokeWidth: 2.6),
                    MirrorVectorPrimitive(d: "M 100.0 115.0 C 101.7 115.0 103.0 116.4 103.0 118.2 C 103.0 120.0 101.7 121.4 100.0 121.4 C 98.3 121.4 97.0 120.0 97.0 118.2 C 97.0 116.4 98.3 115.0 100.0 115.0 Z M 150.0 115.0 C 151.7 115.0 153.0 116.4 153.0 118.2 C 153.0 120.0 151.7 121.4 150.0 121.4 C 148.3 121.4 147.0 120.0 147.0 118.2 C 147.0 116.4 148.3 115.0 150.0 115.0 Z", fillRole: "#FFFDF8"),
                    MirrorVectorPrimitive(d: "M 106.5 123.5 C 107.3 123.5 108.0 124.2 108.0 125.0 C 108.0 125.8 107.3 126.5 106.5 126.5 C 105.7 126.5 105.0 125.8 105.0 125.0 C 105.0 124.2 105.7 123.5 106.5 123.5 Z M 156.5 123.5 C 157.3 123.5 158.0 124.2 158.0 125.0 C 158.0 125.8 157.3 126.5 156.5 126.5 C 155.7 126.5 155.0 125.8 155.0 125.0 C 155.0 124.2 155.7 123.5 156.5 123.5 Z", fillRole: "#FFF3E2", opacity: 0.85)
                ]
            )
        ]
    }

    private static func buildSpeciesGroup3() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "hair_crown_tuft",
                name: "Fluffy Crown Tuft",
                slot: "hair_front",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 119 76 Q 123 68 128 74 Q 133 67 137 76", strokeRole: "line_ink", strokeWidth: 1.9, fillGradient: MirrorGradientSpec(kind: .linear, x0: 120, y0: 68, x1: 136, y1: 76, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.22"), MirrorGradientStop(offset: 1, colorRef: "fur_primary")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "head_barn_owl",
                name: "Barn Owl Head",
                slot: "head",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 126),
                paths: [
                    MirrorVectorPrimitive(d: "M 128 71 C 162 71 183 96 181 128 C 179 156 158 171 128 171 C 98 171 77 156 75 128 C 73 96 94 71 128 71 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 74, x1: 168, y1: 168, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")]), shadow: MirrorShadowSpec(dx: 0, dy: 4.5, blur: 6, colorRef: "line_ink", opacity: 0.2)),
                    MirrorVectorPrimitive(d: "M 104 82 Q 108 86 112 82 M 120 79 Q 124 83 128 79 M 136 80 Q 140 84 144 80 M 150 84 Q 154 88 158 84", strokeRole: "fur_primary:-0.26", strokeWidth: 1.6, opacity: 0.65),
                    MirrorVectorPrimitive(d: "M 86 102 Q 90 105 94 102 M 162 102 Q 166 105 170 102 M 82 118 Q 86 121 90 118 M 166 118 Q 170 121 174 118", strokeRole: "fur_primary:-0.24", strokeWidth: 1.5, opacity: 0.55)
                ]
            ),
            MirrorPartDefinition(
                partId: "head_calico_cat",
                name: "Calico Cat Head",
                slot: "head",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 126),
                paths: [
                    MirrorVectorPrimitive(d: "M 128 76 C 158 76 180 96 182 125 C 183 148 164 167 128 167 C 92 167 73 148 74 125 C 76 96 98 76 128 76 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 74, x1: 168, y1: 168, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")]), shadow: MirrorShadowSpec(dx: 0, dy: 4, blur: 5.5, colorRef: "line_ink", opacity: 0.18)),
                    MirrorVectorPrimitive(d: "M 76 128 L 71 131 L 76 136 M 180 128 L 185 131 L 180 136", fillRole: "fur_primary", strokeRole: "line_ink", strokeWidth: 1.8),
                    MirrorVectorPrimitive(d: "M 102 84 C 118 79 136 80 148 84", strokeRole: "#FFFFFF", strokeWidth: 2, opacity: 0.45)
                ]
            ),
            MirrorPartDefinition(
                partId: "head_lop_rabbit",
                name: "Lop Rabbit Head",
                slot: "head",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 126),
                paths: [
                    MirrorVectorPrimitive(d: "M 128 77 C 157 77 176 96 179 124 C 182 149 162 167 128 167 C 94 167 74 149 77 124 C 80 96 99 77 128 77 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 74, x1: 168, y1: 168, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")]), shadow: MirrorShadowSpec(dx: 0, dy: 4, blur: 5.5, colorRef: "line_ink", opacity: 0.16)),
                    MirrorVectorPrimitive(d: "M 102 86 C 118 80 138 80 152 87", strokeRole: "fur_primary:+0.45", strokeWidth: 2.2, opacity: 0.55),
                    MirrorVectorPrimitive(d: "M 84 148 C 97 160 113 165 128 165 C 143 165 159 160 172 148 C 158 157 143 161 128 161 C 113 161 98 157 84 148 Z", fillRole: "fur_primary:-0.16", opacity: 0.2)
                ]
            ),
            MirrorPartDefinition(
                partId: "head_moon_bear",
                name: "Moon Bear Head",
                slot: "head",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 126),
                paths: [
                    MirrorVectorPrimitive(d: "M 128 74 C 160 74 182 94 184 124 C 185 150 162 169 128 169 C 94 169 71 150 72 124 C 74 94 96 74 128 74 Z", strokeRole: "line_ink", strokeWidth: 2.5, fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 74, x1: 168, y1: 168, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")]), shadow: MirrorShadowSpec(dx: 0, dy: 4.5, blur: 6.5, colorRef: "line_ink", opacity: 0.22)),
                    MirrorVectorPrimitive(d: "M 96 92 C 110 80 130 78 148 83", strokeRole: "fur_primary:+0.38", strokeWidth: 2.2, opacity: 0.52),
                    MirrorVectorPrimitive(d: "M 118 76 Q 124 68 128 75 Q 134 69 138 77", fillRole: "fur_primary", strokeRole: "line_ink", strokeWidth: 1.9)
                ]
            )
        ]
    }

    private static func buildSpeciesGroup4() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "head_red_fox",
                name: "Red Fox Head",
                slot: "head",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 126),
                paths: [
                    MirrorVectorPrimitive(d: "M 128 74 C 153 74 170 86 175 107 C 185 117 191 128 184 137 C 188 142 180 150 171 151 C 159 163 144 169 128 169 C 112 169 97 163 85 151 C 76 150 68 142 72 137 C 65 128 71 117 81 107 C 86 86 103 74 128 74 Z", strokeRole: "line_ink", strokeWidth: 2.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 74, x1: 168, y1: 168, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")]), shadow: MirrorShadowSpec(dx: 0, dy: 4.5, blur: 6, colorRef: "line_ink", opacity: 0.18)),
                    MirrorVectorPrimitive(d: "M 103 83 C 117 77 134 77 148 81", strokeRole: "fur_primary:+0.45", strokeWidth: 2, opacity: 0.52),
                    MirrorVectorPrimitive(d: "M 86 151 C 98 162 113 167 128 167 C 143 167 158 162 170 151 C 158 160 143 164 128 164 C 113 164 98 160 86 151 Z", fillRole: "fur_primary:-0.20", opacity: 0.22)
                ]
            ),
            MirrorPartDefinition(
                partId: "head_shiba_inu",
                name: "Shiba Inu Head",
                slot: "head",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 126),
                paths: [
                    MirrorVectorPrimitive(d: "M 128 73 C 156 73 176 89 180 112 C 187 124 186 142 174 152 C 162 164 146 168 128 168 C 110 168 94 164 82 152 C 70 142 69 124 76 112 C 80 89 100 73 128 73 Z", strokeRole: "line_ink", strokeWidth: 2.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 90, y0: 74, x1: 168, y1: 168, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_primary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "fur_primary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:-0.14")]), shadow: MirrorShadowSpec(dx: 0, dy: 4, blur: 5.8, colorRef: "line_ink", opacity: 0.18)),
                    MirrorVectorPrimitive(d: "M 100 84 C 116 78 136 78 152 84", strokeRole: "fur_primary:+0.40", strokeWidth: 2, opacity: 0.5)
                ]
            ),
            MirrorPartDefinition(
                partId: "markings_bear_crescent",
                name: "Moon Bear Chest Crescent",
                slot: "markings",
                boneId: "torso",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 103 171 Q 128 190 153 171 Q 128 205 103 171 Z", strokeRole: "fur_secondary:-0.25", strokeWidth: 1.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 128, y0: 170, x1: 128, y1: 200, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.25"), MirrorGradientStop(offset: 0.55, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary:-0.12")])),
                    MirrorVectorPrimitive(d: "M 92.0 126.5 C 98.6 126.5 104.0 129.9 104.0 134.0 C 104.0 138.1 98.6 141.5 92.0 141.5 C 85.4 141.5 80.0 138.1 80.0 134.0 C 80.0 129.9 85.4 126.5 92.0 126.5 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 92, y0: 134, radius: 12.600000000000001, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 164.0 126.5 C 170.6 126.5 176.0 129.9 176.0 134.0 C 176.0 138.1 170.6 141.5 164.0 141.5 C 157.4 141.5 152.0 138.1 152.0 134.0 C 152.0 129.9 157.4 126.5 164.0 126.5 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 164, y0: 134, radius: 12.600000000000001, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)]))
                ]
            ),
            MirrorPartDefinition(
                partId: "markings_calico_patches",
                name: "Calico Forehead & Cheek Patches",
                slot: "markings",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 80 100 C 90 80 112 76 122 86 C 122 98 110 108 96 108 C 86 108 79 105 80 100 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 86, y0: 80, x1: 118, y1: 108, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.16"), MirrorGradientStop(offset: 0.55, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary:-0.10")])),
                    MirrorVectorPrimitive(d: "M 148 80 C 166 84 180 98 180 118 C 170 116 156 108 152 96 C 150 90 148 84 148 80 Z", opacity: 0.9, fillGradient: MirrorGradientSpec(kind: .linear, x0: 152, y0: 82, x1: 178, y1: 114, stops: [MirrorGradientStop(offset: 0, colorRef: "#5B4A50"), MirrorGradientStop(offset: 1, colorRef: "#3D2B33")])),
                    MirrorVectorPrimitive(d: "M 76 140 C 82 134 90 138 92 146 C 90 154 80 152 76 140 Z", fillRole: "fur_secondary", opacity: 0.72),
                    MirrorVectorPrimitive(d: "M 94.0 126.0 C 100.4 126.0 105.5 129.1 105.5 133.0 C 105.5 136.9 100.4 140.0 94.0 140.0 C 87.6 140.0 82.5 136.9 82.5 133.0 C 82.5 129.1 87.6 126.0 94.0 126.0 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 94, y0: 133, radius: 12.075000000000001, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 162.0 126.0 C 168.4 126.0 173.5 129.1 173.5 133.0 C 173.5 136.9 168.4 140.0 162.0 140.0 C 155.6 140.0 150.5 136.9 150.5 133.0 C 150.5 129.1 155.6 126.0 162.0 126.0 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 162, y0: 133, radius: 12.075000000000001, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)]))
                ]
            ),
            MirrorPartDefinition(
                partId: "markings_fox_cheeks",
                name: "Fox Cream Cheek Mask",
                slot: "markings",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 76 135 C 88 124 108 122 128 134 C 148 122 168 124 180 135 C 183 139 178 145 170 148 C 158 161 143 167 128 167 C 113 167 98 161 86 148 C 78 145 73 139 76 135 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 128, y0: 124, x1: 128, y1: 168, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.20"), MirrorGradientStop(offset: 0.55, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary:-0.10")])),
                    MirrorVectorPrimitive(d: "M 96 144 Q 104 148 110 144 M 146 144 Q 152 148 160 144", strokeRole: "fur_primary:+0.15", strokeWidth: 1.2, opacity: 0.25),
                    MirrorVectorPrimitive(d: "M 93.0 126.5 C 99.9 126.5 105.5 129.9 105.5 134.0 C 105.5 138.1 99.9 141.5 93.0 141.5 C 86.1 141.5 80.5 138.1 80.5 134.0 C 80.5 129.9 86.1 126.5 93.0 126.5 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 93, y0: 134, radius: 13.125, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 163.0 126.5 C 169.9 126.5 175.5 129.9 175.5 134.0 C 175.5 138.1 169.9 141.5 163.0 141.5 C 156.1 141.5 150.5 138.1 150.5 134.0 C 150.5 129.9 156.1 126.5 163.0 126.5 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 163, y0: 134, radius: 13.125, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)]))
                ]
            )
        ]
    }

    private static func buildSpeciesGroup5() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "markings_owl_heart_disc",
                name: "Barn Owl Heart Facial Disc",
                slot: "markings",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 128 96 C 114 78 82 86 81 120 C 80 148 104 164 128 166 C 152 164 176 148 175 120 C 174 86 142 78 128 96 Z", strokeRole: "fur_primary:-0.20", strokeWidth: 1.9, fillGradient: MirrorGradientSpec(kind: .radial, x0: 128, y0: 124, radius: 56, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.22"), MirrorGradientStop(offset: 0.75, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "fur_primary:+0.14")]), shadow: MirrorShadowSpec(dx: 0, dy: 2, blur: 4, colorRef: "fur_primary:-0.30", opacity: 0.25)),
                    MirrorVectorPrimitive(d: "M 128 96 C 116 82 87 89 85 118", strokeRole: "fur_secondary:+0.40", strokeWidth: 1.6, opacity: 0.7),
                    MirrorVectorPrimitive(d: "M 94.0 129.5 C 99.8 129.5 104.5 132.4 104.5 136.0 C 104.5 139.6 99.8 142.5 94.0 142.5 C 88.2 142.5 83.5 139.6 83.5 136.0 C 83.5 132.4 88.2 129.5 94.0 129.5 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 94, y0: 136, radius: 11.025, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 162.0 129.5 C 167.8 129.5 172.5 132.4 172.5 136.0 C 172.5 139.6 167.8 142.5 162.0 142.5 C 156.2 142.5 151.5 139.6 151.5 136.0 C 151.5 132.4 156.2 129.5 162.0 129.5 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 162, y0: 136, radius: 11.025, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)]))
                ]
            ),
            MirrorPartDefinition(
                partId: "markings_rabbit_blush",
                name: "Soft Guava Cheek Blush",
                slot: "markings",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 106 130 C 114 124 142 124 150 130 C 155 144 144 160 128 160 C 112 160 101 144 106 130 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 128, y0: 142, radius: 30, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.20", opacity: 0.85), MirrorGradientStop(offset: 1, colorRef: "fur_secondary", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 93.0 125.5 C 100.7 125.5 107.0 129.3 107.0 134.0 C 107.0 138.7 100.7 142.5 93.0 142.5 C 85.3 142.5 79.0 138.7 79.0 134.0 C 79.0 129.3 85.3 125.5 93.0 125.5 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 93, y0: 134, radius: 14.700000000000001, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 163.0 125.5 C 170.7 125.5 177.0 129.3 177.0 134.0 C 177.0 138.7 170.7 142.5 163.0 142.5 C 155.3 142.5 149.0 138.7 149.0 134.0 C 149.0 129.3 155.3 125.5 163.0 125.5 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 163, y0: 134, radius: 14.700000000000001, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)]))
                ]
            ),
            MirrorPartDefinition(
                partId: "markings_shiba_urajiro",
                name: "Shiba Cream Urajiro Cheeks",
                slot: "markings",
                boneId: "head",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 76 130 C 86 118 106 116 116 126 C 122 132 134 132 140 126 C 150 116 170 118 180 130 C 180 150 158 166 128 166 C 98 166 76 150 76 130 Z", fillGradient: MirrorGradientSpec(kind: .linear, x0: 128, y0: 118, x1: 128, y1: 166, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.22"), MirrorGradientStop(offset: 0.55, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary:-0.08")])),
                    MirrorVectorPrimitive(d: "M 94.0 128.5 C 100.9 128.5 106.5 131.9 106.5 136.0 C 106.5 140.1 100.9 143.5 94.0 143.5 C 87.1 143.5 81.5 140.1 81.5 136.0 C 81.5 131.9 87.1 128.5 94.0 128.5 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 94, y0: 136, radius: 13.125, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)])),
                    MirrorVectorPrimitive(d: "M 162.0 128.5 C 168.9 128.5 174.5 131.9 174.5 136.0 C 174.5 140.1 168.9 143.5 162.0 143.5 C 155.1 143.5 149.5 140.1 149.5 136.0 C 149.5 131.9 155.1 128.5 162.0 128.5 Z", fillGradient: MirrorGradientSpec(kind: .radial, x0: 162, y0: 136, radius: 13.125, stops: [MirrorGradientStop(offset: 0, colorRef: "#EA897B", opacity: 0.5), MirrorGradientStop(offset: 0.6, colorRef: "#F3B2A6", opacity: 0.24), MirrorGradientStop(offset: 1, colorRef: "#F3B2A6", opacity: 0)]))
                ]
            ),
            MirrorPartDefinition(
                partId: "mouth_calm_rest",
                name: "Calm Restful Mouth",
                slot: "mouth",
                boneId: "mouth",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 122 145 Q 128 147.5 134 145", strokeRole: "line_ink", strokeWidth: 2, opacity: 0.88)
                ]
            ),
            MirrorPartDefinition(
                partId: "mouth_cat_w",
                name: "Playful Storybook Smile",
                slot: "mouth",
                boneId: "mouth",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 117 142 Q 122.5 149.5 128 142 Q 133.5 149.5 139 142", strokeRole: "line_ink", strokeWidth: 2.2)
                ]
            )
        ]
    }

    private static func buildSpeciesGroup6() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "mouth_laugh_open",
                name: "Joyful Open Laugh",
                slot: "mouth",
                boneId: "mouth",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 115 141 Q 128 138.5 141 141 C 141 154 134 157 128 157 C 122 157 115 154 115 141 Z", strokeRole: "line_ink", strokeWidth: 2.1, fillGradient: MirrorGradientSpec(kind: .linear, x0: 128, y0: 140, x1: 128, y1: 157, stops: [MirrorGradientStop(offset: 0, colorRef: "#6E2A3F"), MirrorGradientStop(offset: 1, colorRef: "#9E3E52")])),
                    MirrorVectorPrimitive(d: "M 121 152 Q 128 147 135 152 C 132 156 124 156 121 152 Z", fillRole: "#F29B92"),
                    MirrorVectorPrimitive(d: "M 118 141.5 Q 128 139.5 138 141.5 L 136 144 Q 128 143 120 144 Z", fillRole: "#FFFDF8")
                ]
            ),
            MirrorPartDefinition(
                partId: "mouth_sip_smile",
                name: "Cozy Matcha Sip",
                slot: "mouth",
                boneId: "mouth",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 122 144 Q 128 149.5 134 144", strokeRole: "line_ink", strokeWidth: 2.2)
                ]
            ),
            MirrorPartDefinition(
                partId: "mouth_talk_mid",
                name: "Walkie Talk Syllable Mid",
                slot: "mouth",
                boneId: "mouth",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 120 143 Q 128 140.5 136 143 Q 128 153 120 143 Z", strokeRole: "line_ink", strokeWidth: 2, fillGradient: MirrorGradientSpec(kind: .linear, x0: 128, y0: 141, x1: 128, y1: 152, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_primary:-0.20"), MirrorGradientStop(offset: 1, colorRef: "accent_primary")]))
                ]
            ),
            MirrorPartDefinition(
                partId: "mouth_talk_open",
                name: "Walkie Talk Syllable Open",
                slot: "mouth",
                boneId: "mouth",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 118 141 Q 128 139 138 141 C 138 153 118 153 118 141 Z", strokeRole: "line_ink", strokeWidth: 2.1, fillGradient: MirrorGradientSpec(kind: .linear, x0: 128, y0: 140, x1: 128, y1: 153, stops: [MirrorGradientStop(offset: 0, colorRef: "#6E2A3F"), MirrorGradientStop(offset: 1, colorRef: "#A64B5F")])),
                    MirrorVectorPrimitive(d: "M 122 149 Q 128 145.5 134 149 C 132 152 124 152 122 149 Z", fillRole: "#F29B92")
                ]
            ),
            MirrorPartDefinition(
                partId: "mouth_warm_smile",
                name: "Warm Editorial Smile",
                slot: "mouth",
                boneId: "mouth",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 118 143 Q 123 148 128 143 Q 133 148 138 143", strokeRole: "line_ink", strokeWidth: 2.2)
                ]
            )
        ]
    }

    private static func buildSpeciesGroup7() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "muzzle_bear_round",
                name: "Bear Cream Snout",
                slot: "nose_muzzle",
                boneId: "nose_muzzle",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 128 124 C 145 124 152 135 148 148 C 144 157 112 157 108 148 C 104 135 111 124 128 124 Z", strokeRole: "line_ink", strokeWidth: 1.6, fillGradient: MirrorGradientSpec(kind: .linear, x0: 128, y0: 124, x1: 128, y1: 156, stops: [MirrorGradientStop(offset: 0, colorRef: "fur_secondary:+0.30"), MirrorGradientStop(offset: 0.55, colorRef: "fur_secondary"), MirrorGradientStop(offset: 1, colorRef: "fur_secondary:-0.14")]), shadow: MirrorShadowSpec(dx: 0, dy: 2, blur: 3, colorRef: "line_ink", opacity: 0.14)),
                    MirrorVectorPrimitive(d: "M 120 132 C 122 127 134 127 136 132 C 136 137 131 140 128 140 C 125 140 120 137 120 132 Z", fillRole: "line_ink"),
                    MirrorVectorPrimitive(d: "M 123 131 C 125 129.5 128 129.5 129 131 C 127 132 124.5 132 123 131 Z", fillRole: "#FFF8F0", opacity: 0.75)
                ]
            ),
            MirrorPartDefinition(
                partId: "muzzle_cat_whiskers",
                name: "Cat Pink Nose & Whiskers",
                slot: "nose_muzzle",
                boneId: "nose_muzzle",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 123 131 C 125 128.5 131 128.5 133 131 C 133 134 130 137 128 137 C 126 137 123 134 123 131 Z", strokeRole: "line_ink", strokeWidth: 1.4, fillGradient: MirrorGradientSpec(kind: .linear, x0: 124, y0: 129, x1: 132, y1: 137, stops: [MirrorGradientStop(offset: 0, colorRef: "inner_ear:+0.20"), MirrorGradientStop(offset: 0.55, colorRef: "inner_ear"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:-0.20")])),
                    MirrorVectorPrimitive(d: "M 66 126 Q 78 128 90 131 M 65 135 Q 78 135 89 136 M 68 143 Q 80 140 90 139 M 190 126 Q 178 128 166 131 M 191 135 Q 178 135 167 136 M 188 143 Q 176 140 166 139", strokeRole: "line_ink", strokeWidth: 1.5, opacity: 0.8)
                ]
            ),
            MirrorPartDefinition(
                partId: "muzzle_fox_snout",
                name: "Fox Button Nose",
                slot: "nose_muzzle",
                boneId: "nose_muzzle",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 121 131 C 123 127 133 127 135 131 C 135 135 131 139 128 139 C 125 139 121 135 121 131 Z", fillRole: "line_ink"),
                    MirrorVectorPrimitive(d: "M 124 130 C 125.5 128.8 128 128.8 129 130 C 127.5 131.2 125.2 131.2 124 130 Z", fillRole: "#FFF8F0", opacity: 0.72)
                ]
            ),
            MirrorPartDefinition(
                partId: "muzzle_owl_beak",
                name: "Barn Owl Sculpted Beak",
                slot: "nose_muzzle",
                boneId: "nose_muzzle",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 128 123 C 133 128 135 134 128 143 C 121 134 123 128 128 123 Z", strokeRole: "line_ink", strokeWidth: 1.8, fillGradient: MirrorGradientSpec(kind: .linear, x0: 124, y0: 124, x1: 134, y1: 142, stops: [MirrorGradientStop(offset: 0, colorRef: "accent_secondary:+0.28"), MirrorGradientStop(offset: 0.55, colorRef: "accent_secondary"), MirrorGradientStop(offset: 1, colorRef: "accent_secondary:-0.25")]), shadow: MirrorShadowSpec(dx: 0, dy: 2, blur: 2.5, colorRef: "line_ink", opacity: 0.22)),
                    MirrorVectorPrimitive(d: "M 126 127 L 128 134", strokeRole: "#FFFDF8", strokeWidth: 1.3, opacity: 0.65)
                ]
            ),
            MirrorPartDefinition(
                partId: "muzzle_rabbit_nose",
                name: "Rabbit Pink Nose",
                slot: "nose_muzzle",
                boneId: "nose_muzzle",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 123.5 131 C 125 128.5 131 128.5 132.5 131 C 132.5 133.5 129.8 136 128 136 C 126.2 136 123.5 133.5 123.5 131 Z", strokeRole: "line_ink", strokeWidth: 1.3, fillGradient: MirrorGradientSpec(kind: .linear, x0: 124, y0: 129, x1: 132, y1: 136, stops: [MirrorGradientStop(offset: 0, colorRef: "inner_ear:+0.24"), MirrorGradientStop(offset: 0.55, colorRef: "inner_ear"), MirrorGradientStop(offset: 1, colorRef: "inner_ear:-0.18")])),
                    MirrorVectorPrimitive(d: "M 128 136 L 128 141", strokeRole: "line_ink", strokeWidth: 1.6)
                ]
            )
        ]
    }

    private static func buildSpeciesGroup8() -> [MirrorPartDefinition] {
        [
            MirrorPartDefinition(
                partId: "muzzle_shiba_snout",
                name: "Shiba Button Nose",
                slot: "nose_muzzle",
                boneId: "nose_muzzle",
                anchorPoint: MirrorPoint(x: 128, y: 128),
                paths: [
                    MirrorVectorPrimitive(d: "M 121.5 131 C 123.5 127 132.5 127 134.5 131 C 134.5 135 131 138.5 128 138.5 C 125 138.5 121.5 135 121.5 131 Z", fillRole: "line_ink"),
                    MirrorVectorPrimitive(d: "M 124 130 C 125.5 128.8 128 128.8 129 130 C 127.5 131 125.5 131 124 130 Z", fillRole: "#FFF8F0", opacity: 0.72)
                ]
            )
        ]
    }
}
