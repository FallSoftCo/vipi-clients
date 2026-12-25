import Foundation

/// Built-in declarative animation clips (`idle_alive`, `wave_hello`, `morning_coffee`,
/// `listening_vinyl`, `alone_time_sleepy`, `walkie_talk`, `tickle_bounce`) for
/// `MirrorStarterAnimalPack`.
enum MirrorStarterClips: Sendable {
    static func buildAllClips() -> [MirrorAnimationClip] {
        buildIdleAndWaveClips() + buildCoffeeAndVinylClips() + buildSleepyAndOverlayClips()
    }

    private static func buildIdleAndWaveClips() -> [MirrorAnimationClip] {
        [
            MirrorAnimationClip(
                clipId: "idle_alive",
                layer: 0,
                priority: 0,
                blendMode: .additive,
                playbackMode: .loop,
                durationMs: 4_000,
                staticHeroMs: 0,
                usePhaseOffset: true,
                boneTracks: [
                    MirrorBoneTrack(
                        boneId: "torso",
                        property: .ty,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 0.0),
                            MirrorKeyframe(timeMs: 2_000, value: -2.5, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 4_000, value: 0.0, easing: .easeInOutSine)
                        ]
                    ),
                    MirrorBoneTrack(
                        boneId: "ear_left",
                        property: .rotationDeg,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 0.0),
                            MirrorKeyframe(timeMs: 1_400, value: 0.0),
                            MirrorKeyframe(timeMs: 1_550, value: -5.0, easing: .springSoft),
                            MirrorKeyframe(timeMs: 1_750, value: 0.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 4_000, value: 0.0)
                        ]
                    ),
                    MirrorBoneTrack(
                        boneId: "tail",
                        property: .rotationDeg,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: -4.0),
                            MirrorKeyframe(timeMs: 2_000, value: 6.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 4_000, value: -4.0, easing: .easeInOutSine)
                        ]
                    )
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(
                        channel: "eyeState",
                        keyframes: [
                            MirrorSlotOverrideKeyframe(timeMs: 0, partId: nil),
                            MirrorSlotOverrideKeyframe(timeMs: 2_600, partId: "eyes_blink_line"),
                            MirrorSlotOverrideKeyframe(timeMs: 2_760, partId: nil)
                        ]
                    )
                ]
            ),
            MirrorAnimationClip(
                clipId: "wave_hello",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 1_600,
                staticHeroMs: 400,
                boneTracks: [
                    MirrorBoneTrack(
                        boneId: "head",
                        property: .rotationDeg,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 0.0),
                            MirrorKeyframe(timeMs: 400, value: 5.0, easing: .springSoft),
                            MirrorKeyframe(timeMs: 1_200, value: 3.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 1_600, value: 0.0, easing: .easeInOutSine)
                        ]
                    ),
                    MirrorBoneTrack(
                        boneId: "arm_right",
                        property: .rotationDeg,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 0.0),
                            MirrorKeyframe(timeMs: 400, value: -24.0, easing: .springSoft),
                            MirrorKeyframe(timeMs: 800, value: -10.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 1_200, value: -22.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 1_600, value: 0.0, easing: .easeInOutSine)
                        ]
                    )
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(
                        channel: "eyeState",
                        keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "eyes_happy_arc")]
                    )
                ]
            )
        ]
    }

    private static func buildCoffeeAndVinylClips() -> [MirrorAnimationClip] {
        [
            MirrorAnimationClip(
                clipId: "morning_coffee",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 3_200,
                staticHeroMs: 800,
                boneTracks: [
                    MirrorBoneTrack(
                        boneId: "head",
                        property: .rotationDeg,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 1.5),
                            MirrorKeyframe(timeMs: 800, value: 3.5, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 2_000, value: 1.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 3_200, value: 1.5, easing: .easeInOutSine)
                        ]
                    ),
                    MirrorBoneTrack(
                        boneId: "prop_right",
                        property: .ty,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 0.0),
                            MirrorKeyframe(timeMs: 800, value: -8.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 1_600, value: -8.0, easing: .step),
                            MirrorKeyframe(timeMs: 3_200, value: 0.0, easing: .easeInOutSine)
                        ]
                    )
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(
                        channel: "eyeState",
                        keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "eyes_happy_arc")]
                    ),
                    MirrorSlotOverrideTrack(
                        channel: "mouthState",
                        keyframes: [
                            MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_sip_smile")
                        ]
                    ),
                    MirrorSlotOverrideTrack(
                        channel: "propOverride",
                        keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "matcha_cup")]
                    )
                ]
            ),
            MirrorAnimationClip(
                clipId: "listening_vinyl",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 2_400,
                staticHeroMs: 600,
                usePhaseOffset: true,
                boneTracks: [
                    MirrorBoneTrack(
                        boneId: "head",
                        property: .ty,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 0.0),
                            MirrorKeyframe(timeMs: 600, value: 3.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 1_200, value: 0.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 1_800, value: 3.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 2_400, value: 0.0, easing: .easeInOutSine)
                        ]
                    ),
                    MirrorBoneTrack(
                        boneId: "head",
                        property: .rotationDeg,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: -2.5),
                            MirrorKeyframe(timeMs: 1_200, value: 2.5, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 2_400, value: -2.5, easing: .easeInOutSine)
                        ]
                    )
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(
                        channel: "propOverride",
                        keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "headphones")]
                    )
                ]
            )
        ]
    }

    private static func buildSleepyAndOverlayClips() -> [MirrorAnimationClip] {
        [
            MirrorAnimationClip(
                clipId: "alone_time_sleepy",
                layer: 1,
                priority: 10,
                blendMode: .override,
                playbackMode: .loop,
                durationMs: 4_800,
                staticHeroMs: 1_200,
                boneTracks: [
                    MirrorBoneTrack(
                        boneId: "head",
                        property: .rotationDeg,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: -3.5),
                            MirrorKeyframe(timeMs: 2_400, value: -5.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 4_800, value: -3.5, easing: .easeInOutSine)
                        ]
                    ),
                    MirrorBoneTrack(
                        boneId: "torso",
                        property: .scaleY,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 1.0),
                            MirrorKeyframe(timeMs: 2_400, value: 1.02, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 4_800, value: 1.0, easing: .easeInOutSine)
                        ]
                    )
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(
                        channel: "eyeState",
                        keyframes: [
                            MirrorSlotOverrideKeyframe(timeMs: 0, partId: "eyes_sleepy_closed")
                        ]
                    ),
                    MirrorSlotOverrideTrack(
                        channel: "mouthState",
                        keyframes: [
                            MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_calm_rest")
                        ]
                    ),
                    MirrorSlotOverrideTrack(
                        channel: "propOverride",
                        keyframes: [MirrorSlotOverrideKeyframe(timeMs: 0, partId: "crescent_moon")]
                    )
                ]
            ),
            MirrorAnimationClip(
                clipId: "walkie_talk",
                layer: 2,
                priority: 20,
                blendMode: .additive,
                playbackMode: .loop,
                durationMs: 720,
                staticHeroMs: 0,
                boneTracks: [
                    MirrorBoneTrack(
                        boneId: "head",
                        property: .ty,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 0.0),
                            MirrorKeyframe(timeMs: 180, value: -1.5, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 360, value: 0.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 540, value: -1.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 720, value: 0.0, easing: .easeInOutSine)
                        ]
                    )
                ],
                slotOverrides: [
                    MirrorSlotOverrideTrack(
                        channel: "mouthState",
                        keyframes: [
                            MirrorSlotOverrideKeyframe(timeMs: 0, partId: "mouth_warm_smile"),
                            MirrorSlotOverrideKeyframe(timeMs: 120, partId: "mouth_talk_mid"),
                            MirrorSlotOverrideKeyframe(timeMs: 260, partId: "mouth_talk_open"),
                            MirrorSlotOverrideKeyframe(timeMs: 440, partId: "mouth_talk_mid"),
                            MirrorSlotOverrideKeyframe(timeMs: 600, partId: "mouth_warm_smile")
                        ]
                    )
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
                suppressWhenReducedMotion: true,
                boneTracks: [
                    MirrorBoneTrack(
                        boneId: "torso",
                        property: .ty,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 0.0),
                            MirrorKeyframe(timeMs: 160, value: -10.0, easing: .springSoft),
                            MirrorKeyframe(timeMs: 400, value: 0.0, easing: .easeInOutSine)
                        ]
                    ),
                    MirrorBoneTrack(
                        boneId: "head",
                        property: .rotationDeg,
                        keyframes: [
                            MirrorKeyframe(timeMs: 0, value: 0.0),
                            MirrorKeyframe(timeMs: 120, value: -7.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 260, value: 7.0, easing: .easeInOutSine),
                            MirrorKeyframe(timeMs: 400, value: 0.0, easing: .easeInOutSine)
                        ]
                    )
                ]
            )
        ]
    }
}
