package co.fallsoft.vipi.mirror

/**
 * Built-in declarative animation clips (`idle_alive`, `wave_hello`, `morning_coffee`,
 * `listening_vinyl`, `alone_time_sleepy`, `walkie_talk`, `tickle_bounce`) for
 * [MirrorStarterAnimalPack].
 */
internal object MirrorStarterClips {
    fun buildAllClips(): List<MirrorAnimationClip> =
        buildIdleAndWaveClips() + buildCoffeeAndVinylClips() + buildSleepyAndOverlayClips()

    private fun buildIdleAndWaveClips(): List<MirrorAnimationClip> =
        listOf(
            MirrorAnimationClip(
                clipId = "idle_alive",
                layer = 0,
                priority = 0,
                blendMode = MirrorBlendMode.ADDITIVE,
                playbackMode = MirrorPlaybackMode.LOOP,
                durationMs = 4_000L,
                staticHeroMs = 0L,
                usePhaseOffset = true,
                boneTracks =
                    listOf(
                        MirrorBoneTrack(
                            "torso",
                            MirrorAnimProperty.TY,
                            listOf(
                                MirrorKeyframe(0L, 0.0),
                                MirrorKeyframe(2_000L, -2.5, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(4_000L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                        MirrorBoneTrack(
                            "ear_left",
                            MirrorAnimProperty.ROTATION_DEG,
                            listOf(
                                MirrorKeyframe(0L, 0.0),
                                MirrorKeyframe(1_400L, 0.0),
                                MirrorKeyframe(1_550L, -5.0, MirrorEasing.SPRING_SOFT),
                                MirrorKeyframe(1_750L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(4_000L, 0.0),
                            ),
                        ),
                        MirrorBoneTrack(
                            "tail",
                            MirrorAnimProperty.ROTATION_DEG,
                            listOf(
                                MirrorKeyframe(0L, -4.0),
                                MirrorKeyframe(2_000L, 6.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(4_000L, -4.0, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                    ),
                slotOverrides =
                    listOf(
                        MirrorSlotOverrideTrack(
                            "eyeState",
                            listOf(
                                MirrorSlotOverrideKeyframe(0L, null),
                                MirrorSlotOverrideKeyframe(2_600L, "eyes_blink_line"),
                                MirrorSlotOverrideKeyframe(2_760L, null),
                            ),
                        )
                    ),
            ),
            MirrorAnimationClip(
                clipId = "wave_hello",
                layer = 1,
                priority = 10,
                blendMode = MirrorBlendMode.OVERRIDE,
                playbackMode = MirrorPlaybackMode.LOOP,
                durationMs = 1_600L,
                staticHeroMs = 400L,
                boneTracks =
                    listOf(
                        MirrorBoneTrack(
                            "head",
                            MirrorAnimProperty.ROTATION_DEG,
                            listOf(
                                MirrorKeyframe(0L, 0.0),
                                MirrorKeyframe(400L, 5.0, MirrorEasing.SPRING_SOFT),
                                MirrorKeyframe(1_200L, 3.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(1_600L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                        MirrorBoneTrack(
                            "arm_right",
                            MirrorAnimProperty.ROTATION_DEG,
                            listOf(
                                MirrorKeyframe(0L, 0.0),
                                MirrorKeyframe(400L, -24.0, MirrorEasing.SPRING_SOFT),
                                MirrorKeyframe(800L, -10.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(1_200L, -22.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(1_600L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                    ),
                slotOverrides =
                    listOf(
                        MirrorSlotOverrideTrack(
                            "eyeState",
                            listOf(MirrorSlotOverrideKeyframe(0L, "eyes_happy_arc")),
                        )
                    ),
            ),
        )

    private fun buildCoffeeAndVinylClips(): List<MirrorAnimationClip> =
        listOf(
            MirrorAnimationClip(
                clipId = "morning_coffee",
                layer = 1,
                priority = 10,
                blendMode = MirrorBlendMode.OVERRIDE,
                playbackMode = MirrorPlaybackMode.LOOP,
                durationMs = 3_200L,
                staticHeroMs = 800L,
                boneTracks =
                    listOf(
                        MirrorBoneTrack(
                            "head",
                            MirrorAnimProperty.ROTATION_DEG,
                            listOf(
                                MirrorKeyframe(0L, 1.5),
                                MirrorKeyframe(800L, 3.5, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(2_000L, 1.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(3_200L, 1.5, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                        MirrorBoneTrack(
                            "prop_right",
                            MirrorAnimProperty.TY,
                            listOf(
                                MirrorKeyframe(0L, 0.0),
                                MirrorKeyframe(800L, -8.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(1_600L, -8.0, MirrorEasing.STEP),
                                MirrorKeyframe(3_200L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                    ),
                slotOverrides =
                    listOf(
                        MirrorSlotOverrideTrack(
                            "eyeState",
                            listOf(MirrorSlotOverrideKeyframe(0L, "eyes_happy_arc")),
                        ),
                        MirrorSlotOverrideTrack(
                            "mouthState",
                            listOf(MirrorSlotOverrideKeyframe(0L, "mouth_sip_smile")),
                        ),
                        MirrorSlotOverrideTrack(
                            "propOverride",
                            listOf(MirrorSlotOverrideKeyframe(0L, "matcha_cup")),
                        ),
                    ),
            ),
            MirrorAnimationClip(
                clipId = "listening_vinyl",
                layer = 1,
                priority = 10,
                blendMode = MirrorBlendMode.OVERRIDE,
                playbackMode = MirrorPlaybackMode.LOOP,
                durationMs = 2_400L,
                staticHeroMs = 600L,
                usePhaseOffset = true,
                boneTracks =
                    listOf(
                        MirrorBoneTrack(
                            "head",
                            MirrorAnimProperty.TY,
                            listOf(
                                MirrorKeyframe(0L, 0.0),
                                MirrorKeyframe(600L, 3.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(1_200L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(1_800L, 3.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(2_400L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                        MirrorBoneTrack(
                            "head",
                            MirrorAnimProperty.ROTATION_DEG,
                            listOf(
                                MirrorKeyframe(0L, -2.5),
                                MirrorKeyframe(1_200L, 2.5, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(2_400L, -2.5, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                    ),
                slotOverrides =
                    listOf(
                        MirrorSlotOverrideTrack(
                            "propOverride",
                            listOf(MirrorSlotOverrideKeyframe(0L, "headphones")),
                        )
                    ),
            ),
        )

    private fun buildSleepyAndOverlayClips(): List<MirrorAnimationClip> =
        listOf(
            MirrorAnimationClip(
                clipId = "alone_time_sleepy",
                layer = 1,
                priority = 10,
                blendMode = MirrorBlendMode.OVERRIDE,
                playbackMode = MirrorPlaybackMode.LOOP,
                durationMs = 4_800L,
                staticHeroMs = 1_200L,
                boneTracks =
                    listOf(
                        MirrorBoneTrack(
                            "head",
                            MirrorAnimProperty.ROTATION_DEG,
                            listOf(
                                MirrorKeyframe(0L, -3.5),
                                MirrorKeyframe(2_400L, -5.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(4_800L, -3.5, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                        MirrorBoneTrack(
                            "torso",
                            MirrorAnimProperty.SCALE_Y,
                            listOf(
                                MirrorKeyframe(0L, 1.0),
                                MirrorKeyframe(2_400L, 1.02, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(4_800L, 1.0, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                    ),
                slotOverrides =
                    listOf(
                        MirrorSlotOverrideTrack(
                            "eyeState",
                            listOf(MirrorSlotOverrideKeyframe(0L, "eyes_sleepy_closed")),
                        ),
                        MirrorSlotOverrideTrack(
                            "mouthState",
                            listOf(MirrorSlotOverrideKeyframe(0L, "mouth_calm_rest")),
                        ),
                        MirrorSlotOverrideTrack(
                            "propOverride",
                            listOf(MirrorSlotOverrideKeyframe(0L, "crescent_moon")),
                        ),
                    ),
            ),
            MirrorAnimationClip(
                clipId = "walkie_talk",
                layer = 2,
                priority = 20,
                blendMode = MirrorBlendMode.ADDITIVE,
                playbackMode = MirrorPlaybackMode.LOOP,
                durationMs = 720L,
                staticHeroMs = 0L,
                boneTracks =
                    listOf(
                        MirrorBoneTrack(
                            "head",
                            MirrorAnimProperty.TY,
                            listOf(
                                MirrorKeyframe(0L, 0.0),
                                MirrorKeyframe(180L, -1.5, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(360L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(540L, -1.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(720L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        )
                    ),
                slotOverrides =
                    listOf(
                        MirrorSlotOverrideTrack(
                            "mouthState",
                            listOf(
                                MirrorSlotOverrideKeyframe(0L, "mouth_warm_smile"),
                                MirrorSlotOverrideKeyframe(120L, "mouth_talk_mid"),
                                MirrorSlotOverrideKeyframe(260L, "mouth_talk_open"),
                                MirrorSlotOverrideKeyframe(440L, "mouth_talk_mid"),
                                MirrorSlotOverrideKeyframe(600L, "mouth_warm_smile"),
                            ),
                        )
                    ),
            ),
            MirrorAnimationClip(
                clipId = "tickle_bounce",
                layer = 2,
                priority = 30,
                blendMode = MirrorBlendMode.ADDITIVE,
                playbackMode = MirrorPlaybackMode.ONE_SHOT,
                durationMs = 400L,
                staticHeroMs = 0L,
                suppressWhenReducedMotion = true,
                boneTracks =
                    listOf(
                        MirrorBoneTrack(
                            "torso",
                            MirrorAnimProperty.TY,
                            listOf(
                                MirrorKeyframe(0L, 0.0),
                                MirrorKeyframe(160L, -10.0, MirrorEasing.SPRING_SOFT),
                                MirrorKeyframe(400L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                        MirrorBoneTrack(
                            "head",
                            MirrorAnimProperty.ROTATION_DEG,
                            listOf(
                                MirrorKeyframe(0L, 0.0),
                                MirrorKeyframe(120L, -7.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(260L, 7.0, MirrorEasing.EASE_IN_OUT_SINE),
                                MirrorKeyframe(400L, 0.0, MirrorEasing.EASE_IN_OUT_SINE),
                            ),
                        ),
                    ),
            ),
        )
}
