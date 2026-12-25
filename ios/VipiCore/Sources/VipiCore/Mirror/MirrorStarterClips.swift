import Foundation

/// Built-in declarative animation clips (`13` total) for `MirrorStarterAnimalPack`.
enum MirrorStarterClips: Sendable {
    static func buildAllClips() -> [MirrorAnimationClip] {
        buildClipGroup0() + buildClipGroup1() + buildClipGroup2() + buildClipGroup3()
    }

    private static func buildClipGroup0() -> [MirrorAnimationClip] {
        [
            MirrorAnimationClip(
                clipId: "alone_time_sleepy",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 4800,
                staticHeroMs: 1200,
                usePhaseOffset: false,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "head", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -3.5, easing: .linear), MirrorKeyframe(timeMs: 2400, value: -5, easing: .easeInOutSine), MirrorKeyframe(timeMs: 4800, value: -3.5, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "torso", property: .scaleY, keyframes: [MirrorKeyframe(timeMs: 0, value: 1, easing: .linear), MirrorKeyframe(timeMs: 2400, value: 1.02, easing: .easeInOutSine), MirrorKeyframe(timeMs: 4800, value: 1, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "eyeState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "eyes_sleepy_closed")]),
                    MirrorSlotOverrideTrack(channel: "mouthState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_calm_rest")]),
                    MirrorSlotOverrideTrack(channel: "propOverride", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "crescent_moon")])
                ]
            ),
            MirrorAnimationClip(
                clipId: "celebrate_sparkle",
                layer: 1,
                priority: 14,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 1800,
                staticHeroMs: 450,
                usePhaseOffset: false,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "torso", property: .ty, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 450, value: -6.5, easing: .springSoft), MirrorKeyframe(timeMs: 900, value: 0, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1350, value: -4, easing: .springSoft), MirrorKeyframe(timeMs: 1800, value: 0, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "tail", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -8, easing: .linear), MirrorKeyframe(timeMs: 450, value: 10, easing: .springSoft), MirrorKeyframe(timeMs: 900, value: -8, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1800, value: -8, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "eyeState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "eyes_sparkle_joy")]),
                    MirrorSlotOverrideTrack(channel: "mouthState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_laugh_open")]),
                    MirrorSlotOverrideTrack(channel: "fx_overlay", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "fx_sparkles_joy")])
                ]
            ),
            MirrorAnimationClip(
                clipId: "cooking_ramen",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 2800,
                staticHeroMs: 700,
                usePhaseOffset: false,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "head", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -2, easing: .linear), MirrorKeyframe(timeMs: 700, value: 3, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1400, value: -1, easing: .easeInOutSine), MirrorKeyframe(timeMs: 2800, value: -2, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "tail", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -5, easing: .linear), MirrorKeyframe(timeMs: 1400, value: 7, easing: .easeInOutSine), MirrorKeyframe(timeMs: 2800, value: -5, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "eyeState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "eyes_sparkle_joy")]),
                    MirrorSlotOverrideTrack(channel: "mouthState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_warm_smile")]),
                    MirrorSlotOverrideTrack(channel: "propOverride", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "ramen_bowl")]),
                    MirrorSlotOverrideTrack(channel: "fx_overlay", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "fx_steam_curls")])
                ]
            ),
            MirrorAnimationClip(
                clipId: "idle_alive",
                layer: 0,
                priority: 0,
                blendMode: .additive,
                playbackMode: .loop,
                durationMs: 4000,
                staticHeroMs: 0,
                usePhaseOffset: true,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "torso", property: .ty, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 2000, value: -2.5, easing: .easeInOutSine), MirrorKeyframe(timeMs: 4000, value: 0, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "ear_left", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 1400, value: 0, easing: .linear), MirrorKeyframe(timeMs: 1550, value: -5, easing: .springSoft), MirrorKeyframe(timeMs: 1750, value: 0, easing: .easeInOutSine), MirrorKeyframe(timeMs: 4000, value: 0, easing: .linear)]),
                    MirrorBoneTrack(boneId: "tail", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -4, easing: .linear), MirrorKeyframe(timeMs: 2000, value: 6, easing: .easeInOutSine), MirrorKeyframe(timeMs: 4000, value: -4, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "eyeState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: nil), MirrorSlotOverrideKeyframe(timeMs: 2600, partId: "eyes_blink_line"), MirrorSlotOverrideKeyframe(timeMs: 2760, partId: nil)])
                ]
            )
        ]
    }

    private static func buildClipGroup1() -> [MirrorAnimationClip] {
        [
            MirrorAnimationClip(
                clipId: "laughing_joy",
                layer: 1,
                priority: 12,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 1200,
                staticHeroMs: 300,
                usePhaseOffset: false,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "torso", property: .ty, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 300, value: -4.5, easing: .springSoft), MirrorKeyframe(timeMs: 600, value: 0, easing: .easeInOutSine), MirrorKeyframe(timeMs: 900, value: -3.5, easing: .springSoft), MirrorKeyframe(timeMs: 1200, value: 0, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "head", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -3, easing: .linear), MirrorKeyframe(timeMs: 300, value: 4, easing: .easeInOutSine), MirrorKeyframe(timeMs: 900, value: -4, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1200, value: -3, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "eyeState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "eyes_happy_arc")]),
                    MirrorSlotOverrideTrack(channel: "mouthState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_laugh_open")]),
                    MirrorSlotOverrideTrack(channel: "fx_overlay", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "fx_sparkles_joy")])
                ]
            ),
            MirrorAnimationClip(
                clipId: "listening_vinyl",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 2400,
                staticHeroMs: 600,
                usePhaseOffset: true,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "head", property: .ty, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 600, value: 3, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1200, value: 0, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1800, value: 3, easing: .easeInOutSine), MirrorKeyframe(timeMs: 2400, value: 0, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "head", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -2.5, easing: .linear), MirrorKeyframe(timeMs: 1200, value: 2.5, easing: .easeInOutSine), MirrorKeyframe(timeMs: 2400, value: -2.5, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "propOverride", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "headphones")])
                ]
            ),
            MirrorAnimationClip(
                clipId: "morning_coffee",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 3200,
                staticHeroMs: 800,
                usePhaseOffset: false,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "head", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: 1.5, easing: .linear), MirrorKeyframe(timeMs: 800, value: 3.5, easing: .easeInOutSine), MirrorKeyframe(timeMs: 2000, value: 1, easing: .easeInOutSine), MirrorKeyframe(timeMs: 3200, value: 1.5, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "prop_right", property: .ty, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 800, value: -8, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1600, value: -8, easing: .step), MirrorKeyframe(timeMs: 3200, value: 0, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "eyeState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "eyes_happy_arc")]),
                    MirrorSlotOverrideTrack(channel: "mouthState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_sip_smile")]),
                    MirrorSlotOverrideTrack(channel: "propOverride", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "matcha_cup")])
                ]
            ),
            MirrorAnimationClip(
                clipId: "rainy_umbrella",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 3600,
                staticHeroMs: 900,
                usePhaseOffset: false,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "head", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -2, easing: .linear), MirrorKeyframe(timeMs: 1800, value: 2, easing: .easeInOutSine), MirrorKeyframe(timeMs: 3600, value: -2, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "torso", property: .ty, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 1800, value: -2, easing: .easeInOutSine), MirrorKeyframe(timeMs: 3600, value: 0, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "mouthState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_calm_rest")]),
                    MirrorSlotOverrideTrack(channel: "propOverride", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "umbrella_rain")]),
                    MirrorSlotOverrideTrack(channel: "fx_overlay", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "fx_rain_drops")])
                ]
            )
        ]
    }

    private static func buildClipGroup2() -> [MirrorAnimationClip] {
        [
            MirrorAnimationClip(
                clipId: "reading_book",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 4000,
                staticHeroMs: 1000,
                usePhaseOffset: false,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "head", property: .ty, keyframes: [MirrorKeyframe(timeMs: 0, value: 2, easing: .linear), MirrorKeyframe(timeMs: 2000, value: 4, easing: .easeInOutSine), MirrorKeyframe(timeMs: 4000, value: 2, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "head", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: 1.5, easing: .linear), MirrorKeyframe(timeMs: 2000, value: -1.5, easing: .easeInOutSine), MirrorKeyframe(timeMs: 4000, value: 1.5, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "mouthState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_calm_rest")]),
                    MirrorSlotOverrideTrack(channel: "propOverride", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "open_book")])
                ]
            ),
            MirrorAnimationClip(
                clipId: "tickle_bounce",
                layer: 2,
                priority: 30,
                blendMode: .additive,
                playbackMode: .oneShot,
                durationMs: 400,
                staticHeroMs: 0,
                usePhaseOffset: false,
                suppressWhenReducedMotion: true,
                boneTracks: [
                    MirrorBoneTrack(boneId: "torso", property: .ty, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 160, value: -10, easing: .springSoft), MirrorKeyframe(timeMs: 400, value: 0, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "head", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 120, value: -7, easing: .easeInOutSine), MirrorKeyframe(timeMs: 260, value: 7, easing: .easeInOutSine), MirrorKeyframe(timeMs: 400, value: 0, easing: .easeInOutSine)])
                ],
                slotOverrides: []
            ),
            MirrorAnimationClip(
                clipId: "walkie_talk",
                layer: 2,
                priority: 20,
                blendMode: .additive,
                playbackMode: .loop,
                durationMs: 720,
                staticHeroMs: 0,
                usePhaseOffset: false,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "head", property: .ty, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 180, value: -1.5, easing: .easeInOutSine), MirrorKeyframe(timeMs: 360, value: 0, easing: .easeInOutSine), MirrorKeyframe(timeMs: 540, value: -1, easing: .easeInOutSine), MirrorKeyframe(timeMs: 720, value: 0, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "mouthState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_warm_smile"), MirrorSlotOverrideKeyframe(timeMs: 120, partId: "mouth_talk_mid"), MirrorSlotOverrideKeyframe(timeMs: 260, partId: "mouth_talk_open"), MirrorSlotOverrideKeyframe(timeMs: 440, partId: "mouth_talk_mid"), MirrorSlotOverrideKeyframe(timeMs: 600, partId: "mouth_warm_smile")])
                ]
            ),
            MirrorAnimationClip(
                clipId: "walking_stroll",
                layer: 1,
                priority: 8,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 1100,
                staticHeroMs: 275,
                usePhaseOffset: true,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "torso", property: .ty, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 275, value: -4.2, easing: .easeInOutSine), MirrorKeyframe(timeMs: 550, value: 0, easing: .easeInOutSine), MirrorKeyframe(timeMs: 825, value: -4.2, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1100, value: 0, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "torso", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -2.5, easing: .linear), MirrorKeyframe(timeMs: 550, value: 2.5, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1100, value: -2.5, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "head", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: 2, easing: .linear), MirrorKeyframe(timeMs: 550, value: -2, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1100, value: 2, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "arm_left", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -10, easing: .linear), MirrorKeyframe(timeMs: 550, value: 10, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1100, value: -10, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "arm_right", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: 10, easing: .linear), MirrorKeyframe(timeMs: 550, value: -10, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1100, value: 10, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "ear_left", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -2, easing: .linear), MirrorKeyframe(timeMs: 275, value: 2.5, easing: .easeInOutSine), MirrorKeyframe(timeMs: 550, value: -2, easing: .easeInOutSine), MirrorKeyframe(timeMs: 825, value: 2.5, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1100, value: -2, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "tail", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: -7, easing: .linear), MirrorKeyframe(timeMs: 550, value: 8, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1100, value: -7, easing: .easeInOutSine)])
                ],
                slotOverrides: []
            )
        ]
    }

    private static func buildClipGroup3() -> [MirrorAnimationClip] {
        [
            MirrorAnimationClip(
                clipId: "wave_hello",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 1600,
                staticHeroMs: 400,
                usePhaseOffset: false,
                suppressWhenReducedMotion: false,
                boneTracks: [
                    MirrorBoneTrack(boneId: "head", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 400, value: 5, easing: .springSoft), MirrorKeyframe(timeMs: 1200, value: 3, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1600, value: 0, easing: .easeInOutSine)]),
                    MirrorBoneTrack(boneId: "arm_right", property: .rotationDeg, keyframes: [MirrorKeyframe(timeMs: 0, value: 0, easing: .linear), MirrorKeyframe(timeMs: 400, value: -24, easing: .springSoft), MirrorKeyframe(timeMs: 800, value: -10, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1200, value: -22, easing: .easeInOutSine), MirrorKeyframe(timeMs: 1600, value: 0, easing: .easeInOutSine)])
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(channel: "eyeState", keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "eyes_happy_arc")])
                ]
            )
        ]
    }
}
