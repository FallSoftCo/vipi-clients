package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.alonetime.AloneTimeDialGeometry
import co.fallsoft.vipi.alonetime.AloneTimeDurationPreset
import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonPlaceScenePackCodec
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSceneInput
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.mebot.MeCommuteMode
import co.fallsoft.vipi.mebot.MeDaytimeAnchor
import co.fallsoft.vipi.mebot.MeEveningAnchor
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeMorningVibe
import co.fallsoft.vipi.mebot.MeRoutineSlotKind
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mebot.MeWizardStep
import co.fallsoft.vipi.mebot.formatMeMarginDate
import co.fallsoft.vipi.mirror.MirrorAvatarPackEnvelope
import co.fallsoft.vipi.mirror.MirrorErasureTrigger
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorIdentityMode
import co.fallsoft.vipi.mirror.MirrorLayerGraph
import co.fallsoft.vipi.mirror.MirrorLocalVault
import co.fallsoft.vipi.mirror.MirrorLookCategory
import co.fallsoft.vipi.mirror.MirrorPackCodec
import co.fallsoft.vipi.mirror.MirrorPackKind
import co.fallsoft.vipi.mirror.MirrorPartDefinition
import co.fallsoft.vipi.mirror.MirrorPreviewCropZone
import co.fallsoft.vipi.mirror.MirrorStarterAnimalPack
import co.fallsoft.vipi.mirror.MirrorStudioCatalog
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import co.fallsoft.vipi.mirror.MirrorVectorPrimitive
import co.fallsoft.vipi.mirror.MirrorViewAngle
import java.io.File
import java.nio.file.Files
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Live Floor `-1` Mirror Studio (`core-pack-v3.json.gz`), Floor `+0.5` Living Horizon
 * (`place-scenes-v1.json.gz` + `54/54` `buildings-pack-v1.json.gz`), and Floor `+1` Broadcasts
 * wiring verification & high-resolution (`2640×2080`) UX evaluation proof renderer.
 */
class SpatialStudioLiveUxProofRendererTest {
    private val proofDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")

    @Test
    fun mirrorLocalVaultMergesCorePackV336x38Z104Glasses5AnglesAndWipesCleanly() {
        val tempRoot = Files.createTempDirectory("mirror-live-wire-test").toFile()
        try {
            val vault =
                MirrorLocalVault.createForDirectory(
                    vaultRootDir = File(tempRoot, "mirror_vault_v1"),
                    giftExportCacheDir = File(tempRoot, "mirror_gift_exports_v1"),
                )
            val catalog = vault.currentCatalog()
            assertEquals(36, catalog.species.size)
            assertEquals(7, MirrorStudioCatalog.ORDERED_FAMILIES.size)
            for (family in MirrorStudioCatalog.ORDERED_FAMILIES) {
                assertTrue(
                    "Family $family must be populated",
                    MirrorStudioCatalog.speciesInFamily(catalog, family).isNotEmpty(),
                )
            }
            assertEquals(38, MirrorStudioCatalog.countCustomizableWardrobeItems(catalog))

            assertEquals(
                listOf(
                    MirrorViewAngle.FRONT,
                    MirrorViewAngle.THREE_QUARTER_RIGHT,
                    MirrorViewAngle.PROFILE_RIGHT,
                    MirrorViewAngle.BACK,
                    MirrorViewAngle.PROFILE_LEFT,
                    MirrorViewAngle.THREE_QUARTER_LEFT,
                ),
                MirrorStudioCatalog.TURNAROUND_RING,
            )
            var angle = MirrorViewAngle.FRONT
            val visited = mutableSetOf(angle)
            repeat(6) {
                angle = MirrorStudioCatalog.stepTurnaroundAngle(angle, +1)
                visited += angle
            }
            assertEquals(MirrorViewAngle.FRONT, angle)
            assertEquals(6, visited.size)
            assertEquals(
                MirrorViewAngle.THREE_QUARTER_LEFT,
                MirrorStudioCatalog.stepTurnaroundAngle(MirrorViewAngle.FRONT, -1),
            )
            assertEquals(
                MirrorViewAngle.PROFILE_LEFT,
                MirrorStudioCatalog.stepTurnaroundAngle(MirrorViewAngle.BACK, +1),
            )

            for (speciesId in listOf("red_fox", "triceratops", "octopus", "barn_owl")) {
                for (glassId in listOf("glasses_round", "cat_eye_glasses")) {
                    val id =
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            speciesId = speciesId,
                            parts =
                                mapOf(
                                    "glasses" to glassId,
                                    "outfit_outer" to "trench_editorial",
                                ),
                        )
                    for (view in
                        listOf(
                            MirrorViewAngle.FRONT,
                            MirrorViewAngle.THREE_QUARTER_RIGHT,
                            MirrorViewAngle.PROFILE_RIGHT,
                            MirrorViewAngle.PROFILE_LEFT,
                            MirrorViewAngle.THREE_QUARTER_LEFT,
                        )) {
                        val scene =
                            MirrorLayerGraph.compileScene(
                                id,
                                catalog,
                                viewAngle = view,
                                framing = MirrorFraming.FULL_BODY,
                            )
                        assertTrue(scene.valid)
                        val glassIdx = scene.layers.indexOfFirst { it.slot == "glasses" }
                        assertTrue("Glasses must render on $speciesId @ $view", glassIdx >= 0)
                        val muzzleIdx = scene.layers.indexOfFirst { it.slot == "nose_muzzle" }
                        if (muzzleIdx >= 0 && view != MirrorViewAngle.FRONT) {
                            assertTrue(
                                "z=104 glasses must render behind z=110 nose_muzzle on $speciesId @ $view",
                                glassIdx < muzzleIdx,
                            )
                        }
                    }
                    val backScene =
                        MirrorLayerGraph.compileScene(
                            id,
                            catalog,
                            viewAngle = MirrorViewAngle.BACK,
                            framing = MirrorFraming.FULL_BODY,
                        )
                    assertTrue(backScene.valid)
                    assertFalse(
                        "Glasses must hide cleanly on BACK view",
                        backScene.layers.any { it.slot == "glasses" },
                    )
                }
            }

            val legacy =
                MirrorIdentityDescriptor(
                    revision = 2L,
                    mode = MirrorIdentityMode.AVATAR,
                    speciesId = "calico_cat",
                    parts = mapOf("headwear" to "beret", "prop_hand" to "matcha_cup"),
                )
            assertEquals(
                legacy,
                MirrorV3CatalogCodec.upgradeLegacyIdentity(legacy, MirrorStarterAnimalPack.CATALOG),
            )
            val upgraded = MirrorV3CatalogCodec.upgradeLegacyIdentity(legacy, catalog)
            assertEquals("tuxedo_cat", upgraded.speciesId)
            assertEquals("beret_guava", upgraded.parts["headwear"])
            assertEquals("coffee_cup", upgraded.parts["prop_hand"])

            val draftGiftPart =
                MirrorPartDefinition(
                    partId = "vp1:pending",
                    name = "Studio Maple Pin",
                    slot = "headwear",
                    boneId = "headwear",
                    paths =
                        listOf(
                            MirrorVectorPrimitive(
                                d = "M 92 72 L 108 54 L 124 72 Z",
                                fillRole = "accent_primary",
                            )
                        ),
                )
            val giftPart =
                draftGiftPart.copy(
                    partId = MirrorPackCodec.computeContentAddressedPartId(draftGiftPart)
                )
            val unsignedGift =
                MirrorAvatarPackEnvelope(
                    packId = "vpack1:pending",
                    kind = MirrorPackKind.SINGLE_PART_GIFT,
                    title = "Maple Pin Gift",
                    authorLabel = "Maya",
                    createdAtMs = 1_766_651_400_000L,
                    parts = listOf(giftPart),
                )
            val signedGift =
                unsignedGift.copy(
                    packId = MirrorPackCodec.computeContentAddressedPackId(unsignedGift)
                )
            val installRes = vault.installAvatarPack(MirrorPackCodec.encodePackJson(signedGift))
            assertTrue(installRes.valid)
            assertTrue(vault.currentCatalog().parts.containsKey(giftPart.partId))

            vault.saveActiveIdentity(upgraded)
            assertTrue(File(vault.vaultRootDir, "mirror-active-identity-v1.json").isFile)
            val eraseReceipt = vault.eraseForTrigger(MirrorErasureTrigger.ACCOUNT_DELETION)
            assertTrue(eraseReceipt.wipedVaultKinds.isNotEmpty())
            assertFalse(vault.vaultRootDir.exists())
            assertNull(vault.currentState.activeIdentity)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun yourLookAngleVariantDeduplicationOpticalCropRandomizerMeMarginAndLunarDialInvariants() {
        val catalog = MirrorV3CatalogCodec.CORE_PACK_V3
        assertTrue(MirrorStudioCatalog.isInternalAngleVariantPart("glasses_round__3q"))
        assertTrue(MirrorStudioCatalog.isInternalAngleVariantPart("trench_editorial__prof"))
        assertTrue(MirrorStudioCatalog.isInternalAngleVariantPart("beret_guava__back"))
        assertFalse(MirrorStudioCatalog.isInternalAngleVariantPart("glasses_round"))

        val baseGlass = requireNotNull(catalog.parts["glasses_round"])
        val extraVariants = LinkedHashMap(catalog.parts)
        for (suffix in listOf("__3q", "__prof", "__back")) {
            val id = "glasses_round$suffix"
            extraVariants[id] = baseGlass.copy(partId = id, name = "Round Glasses $suffix")
        }
        val augmented = catalog.copy(parts = extraVariants)
        assertEquals(
            MirrorStudioCatalog.wardrobePartsForSlot(catalog, "glasses", "red_fox").size,
            MirrorStudioCatalog.wardrobePartsForSlot(augmented, "glasses", "red_fox").size,
        )
        assertEquals(38, MirrorStudioCatalog.countCustomizableWardrobeItems(augmented))

        assertEquals(8, MirrorLookCategory.entries.size)
        val dressed =
            MirrorIdentityDescriptor(
                revision = 1L,
                speciesId = "red_fox",
                parts =
                    mapOf(
                        "glasses" to "glasses_round",
                        "outfit_outer" to "trench_editorial",
                        "scarf" to "scarf_knit",
                    ),
            )
        assertTrue(
            MirrorStudioCatalog.hasRemovableSelection(dressed, MirrorLookCategory.EYEWEAR, catalog)
        )
        val clearedEyewear =
            MirrorStudioCatalog.clearCategorySelection(dressed, MirrorLookCategory.EYEWEAR)
        assertFalse(
            MirrorStudioCatalog.hasRemovableSelection(
                clearedEyewear,
                MirrorLookCategory.EYEWEAR,
                catalog,
            )
        )
        assertTrue(
            MirrorStudioCatalog.hasRemovableSelection(
                clearedEyewear,
                MirrorLookCategory.OUTFITS,
                catalog,
            )
        )

        val randA = MirrorStudioCatalog.randomizeLook(dressed, catalog, seed = 7)
        val randB = MirrorStudioCatalog.randomizeLook(dressed, catalog, seed = 7)
        assertEquals(randA, randB)
        assertNotEquals(dressed.speciesId, randA.speciesId)

        val (faceTx, faceTy) = MirrorPreviewCropZone.FACE.computeTranslationPx(100f, 100f)
        assertEquals(0f, faceTx, 0.001f)
        assertTrue("FACE crop must shift head down into tile center", faceTy > 25f)
        val (_, feetTy) = MirrorPreviewCropZone.FEET.computeTranslationPx(100f, 100f)
        assertTrue("FEET crop must shift shoes up into tile center", feetTy < -80f)

        val margin = formatMeMarginDate(1_766_686_800_000L, ZoneId.of("UTC"), Locale.US)
        assertEquals("DEC", margin.monthUpper)
        assertEquals("25", margin.dayNumber)

        assertEquals(
            "45:00",
            AloneTimeDialGeometry.dialDisplayNumerals(AloneTimeDurationPreset.MINUTES_45),
        )
        assertEquals(
            "07:00",
            AloneTimeDialGeometry.dialDisplayNumerals(AloneTimeDurationPreset.UNTIL_MORNING),
        )
        assertEquals(
            AloneTimeDurationPreset.MINUTES_90,
            AloneTimeDialGeometry.stepNextPreset(AloneTimeDurationPreset.MINUTES_45),
        )
        assertEquals(
            AloneTimeDurationPreset.MINUTES_25,
            AloneTimeDialGeometry.presetForClockwiseDegrees(40f),
        )
        assertEquals(
            AloneTimeDurationPreset.MINUTES_45,
            AloneTimeDialGeometry.presetForClockwiseDegrees(160f),
        )
        assertEquals(
            AloneTimeDurationPreset.MINUTES_90,
            AloneTimeDialGeometry.presetForClockwiseDegrees(250f),
        )
        assertEquals(
            AloneTimeDurationPreset.UNTIL_MORNING,
            AloneTimeDialGeometry.presetForClockwiseDegrees(330f),
        )
    }

    @Test
    fun livingHorizonPlaceSceneResolverViewportParallaxAnd54BuildingFallbackInvariants() {
        val defaultState = LivingHorizonUiState()
        assertEquals("us/ny/nyc/brooklyn/williamsburg", defaultState.placeId)
        assertEquals(
            "us/nyc/brooklyn/williamsburg",
            HorizonFlattenedWorldPainter.normalizePlaceId(defaultState.placeId),
        )

        val williamsburg = HorizonFlattenedWorldPainter.resolvePlaceScene(defaultState.placeId)
        assertNotNull(williamsburg)
        assertEquals("us/nyc/brooklyn/williamsburg", williamsburg?.id)
        assertNotNull(HorizonFlattenedWorldPainter.resolvePlaceScene("us/nyc/manhattan/midtown"))
        assertNotNull(HorizonFlattenedWorldPainter.resolvePlaceScene("us/nyc/brooklyn/park_slope"))
        assertNotNull(
            HorizonFlattenedWorldPainter.resolvePlaceScene("ch/bernese_oberland/lauterbrunnen")
        )
        assertNotNull(HorizonFlattenedWorldPainter.resolvePlaceScene("ma/marrakech/medina/jemaa"))

        assertNotNull(HorizonFlattenedWorldPainter.resolvePlaceScene("au/sydney"))
        assertNull(HorizonFlattenedWorldPainter.resolvePlaceScene("zz/unmapped/nowhere"))
        val sydneyFallback = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback("au/sydney")
        assertNotNull(sydneyFallback)
        assertTrue(sydneyFallback!!.signatureBuildings.contains("sydney_sail_opera"))
        assertEquals(70, HorizonBuildingPackCodec.BUILDINGS_PACK_V1.buildings.size)
        assertTrue(HorizonPlaceScenePackCodec.PLACE_SCENES_V1.scenes.size >= 35)

        val collapsedVp = HorizonFlattenedWorldPainter.computePlaceSceneViewport(390f, 116f, 0f)
        val expandedVp = HorizonFlattenedWorldPainter.computePlaceSceneViewport(390f, 540f, 1f)
        assertTrue(collapsedVp.promenadeFootFraction in 0.78f..0.88f)
        assertTrue(expandedVp.promenadeFootFraction in 0.78f..0.88f)
        assertTrue(HorizonFlattenedWorldPainter.layerVerticalParallaxUnits("far_horizon", 0f) > 8f)
        assertEquals(
            0f,
            HorizonFlattenedWorldPainter.layerVerticalParallaxUnits("far_horizon", 1f),
            0.001f,
        )
        assertEquals(
            0f,
            HorizonFlattenedWorldPainter.layerVerticalParallaxUnits("mid_architecture", 0f),
            0.001f,
        )

        assertEquals(0f, HorizonFlattenedWorldPainter.computeSolarNightGlow(12 * 60), 0.001f)
        assertTrue(HorizonFlattenedWorldPainter.computeSolarNightGlow(19 * 60 + 30) > 0.6f)
        assertEquals(1f, HorizonFlattenedWorldPainter.computeSolarNightGlow(22 * 60), 0.001f)
        assertTrue(
            HorizonFlattenedWorldPainter.computeSolarNightGlow(22 * 60, aloneTimeActive = true) <
                HorizonFlattenedWorldPainter.computeSolarNightGlow(22 * 60, aloneTimeActive = false)
        )

        val calmLayout =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    390f,
                    540f,
                    expandFraction = 0f,
                    localMinuteOfDay = 540,
                    peers = emptyList(),
                )
            )
        assertTrue(calmLayout.isCalmEmptyDaySky)
    }

    @Test
    fun meFirstRunWizardRhythmResolverZeroGpsPrivacyAndZeroLlmOverrides() {
        val defaultCfg = MeHorizonRhythmConfig()
        assertNull(defaultCfg.primaryPlaceId)
        assertFalse("GPS auto-update must default strictly to false", defaultCfg.gpsAutoUpdateOptIn)

        val configured =
            defaultCfg.copy(
                primaryPlaceId = "us/nyc/brooklyn/williamsburg",
                wakeMinuteOfDay = 450, // 07:30
                morningVibe = MeMorningVibe.COFFEE_RUN,
                commuteMode = MeCommuteMode.TRAIN_SUBWAY,
                daytimeAnchor = MeDaytimeAnchor.OFFICE,
                daytimeStartMinute = 570, // 09:30
                daytimeEndMinute = 1050, // 17:30
                secondaryDaytimePlaceId = "us/nyc/manhattan/midtown",
                eveningAnchors = listOf(MeEveningAnchor.GYM_RUN, MeEveningAnchor.READING_WIND_DOWN),
                slowerWeekends = true,
                sleepStartMinute = 1350, // 22:30
            )

        val morning =
            MeRoutinePlacementResolver.resolve(
                config = configured,
                dayOfWeekIso1To7 = 2,
                localMinuteOfDay = 480,
            )
        assertEquals(MeRoutineSlotKind.MORNING_START, morning.slotKind)
        assertEquals("neighborhood_bakery", morning.buildingId)
        assertEquals("us/nyc/brooklyn/williamsburg", morning.neighborhoodId)
        assertFalse(morning.isQuietHours)

        val commute =
            MeRoutinePlacementResolver.resolve(
                config = configured,
                dayOfWeekIso1To7 = 2,
                localMinuteOfDay = 545,
            )
        assertEquals(MeRoutineSlotKind.COMMUTE_OUT, commute.slotKind)
        assertEquals("big_ben_clock_spire", commute.buildingId)

        val midday =
            MeRoutinePlacementResolver.resolve(
                config = configured,
                dayOfWeekIso1To7 = 2,
                localMinuteOfDay = 780,
            )
        assertEquals(MeRoutineSlotKind.DAYTIME_ANCHOR, midday.slotKind)
        assertEquals("modern_office_tower", midday.buildingId)
        assertEquals("us/nyc/manhattan/midtown", midday.neighborhoodId)

        val saturdayMorning =
            MeRoutinePlacementResolver.resolve(
                config = configured,
                dayOfWeekIso1To7 = 6,
                localMinuteOfDay = 495, // 08:15 -> still sleeping on slower weekend (wake = 09:00)!
            )
        assertEquals(MeRoutineSlotKind.SLEEP_QUIET, saturdayMorning.slotKind)
        assertTrue(saturdayMorning.isQuietHours)
        assertTrue(saturdayMorning.dimmedLantern)

        val sundayMidday =
            MeRoutinePlacementResolver.resolve(
                config = configured,
                dayOfWeekIso1To7 = 7,
                localMinuteOfDay = 780,
            )
        assertEquals(MeRoutineSlotKind.DAYTIME_ANCHOR, sundayMidday.slotKind)
        assertEquals("neighborhood_bakery", sundayMidday.buildingId) // OFFICE shifts to CAFE!

        val earlyEvening =
            MeRoutinePlacementResolver.resolve(
                config = configured,
                dayOfWeekIso1To7 = 3,
                localMinuteOfDay = 1110, // 18:30
            )
        assertEquals(MeRoutineSlotKind.EVENING_ANCHOR, earlyEvening.slotKind)
        assertEquals("community_dojo", earlyEvening.buildingId)

        val lateEvening =
            MeRoutinePlacementResolver.resolve(
                config = configured,
                dayOfWeekIso1To7 = 3,
                localMinuteOfDay = 1245, // 20:45
            )
        assertEquals(MeRoutineSlotKind.EVENING_ANCHOR, lateEvening.slotKind)
        assertEquals("corner_bookshop", lateEvening.buildingId)

        val lateNight =
            MeRoutinePlacementResolver.resolve(
                config = configured,
                dayOfWeekIso1To7 = 3,
                localMinuteOfDay = 1410, // 23:30
            )
        assertEquals(MeRoutineSlotKind.SLEEP_QUIET, lateNight.slotKind)
        assertTrue(lateNight.isQuietHours && lateNight.dimmedLantern)

        val searchWill = MeRoutinePlacementResolver.browsePlaces(query = "williams")
        assertTrue(searchWill.any { it.id == "us/nyc/brooklyn/williamsburg" })

        val nowMs = 1_766_700_000_000L
        val ov =
            MeRoutinePlacementResolver.parseZeroLlmChatOverride(
                rawText = "working from a cafe in Park Slope today",
                nowMs = nowMs,
            )
        assertNotNull(ov)
        assertEquals("us/nyc/brooklyn/park_slope", ov!!.placeIdOverride)
        assertEquals(MeDaytimeAnchor.CAFE, ov.daytimeAnchorOverride)
        assertNull(
            MeRoutinePlacementResolver.parseZeroLlmChatOverride(
                rawText = "yesterday I was working from a cafe in Park Slope",
                nowMs = nowMs,
            )
        )

        val overridden =
            MeRoutinePlacementResolver.resolve(
                config = configured,
                dayOfWeekIso1To7 = 2,
                localMinuteOfDay = 780,
                nowMs = nowMs + 1_000L,
                activeOverride = ov,
            )
        assertEquals("us/nyc/brooklyn/park_slope", overridden.neighborhoodId)
        assertEquals("neighborhood_bakery", overridden.buildingId)

        val expired =
            MeRoutinePlacementResolver.resolve(
                config = configured,
                dayOfWeekIso1To7 = 2,
                localMinuteOfDay = 780,
                nowMs = ov.expiresAtMs + 1L,
                activeOverride = ov,
            )
        assertEquals("us/nyc/manhattan/midtown", expired.neighborhoodId)
        assertEquals("modern_office_tower", expired.buildingId)

        val tmpDir = Files.createTempDirectory("me-wizard-store-test").toFile()
        try {
            val store = MeSpaceStore(noBackupFilesDir = tmpDir, clockMs = { nowMs })
            assertTrue(store.shouldPresentSetupWizard)
            assertEquals(MeWizardStep.JUST_YOURS, store.wizardStep)
            repeat(4) { store.advanceWizardStep() }
            assertEquals(MeWizardStep.YOUR_FEEL, store.wizardStep)
            store.advanceWizardStep()
            assertTrue(store.hasCompletedFirstRunWizard)
            assertFalse(store.shouldPresentSetupWizard)

            store.openSetupWizard(MeWizardStep.PLACE_HORIZON)
            assertTrue(store.shouldPresentSetupWizard)
            assertEquals(MeWizardStep.PLACE_HORIZON, store.wizardStep)
            store.skipFirstRunWizard()
            assertFalse(store.shouldPresentSetupWizard)

            store.processTurn("I'm in Park Slope", nowMs = nowMs)
            assertEquals("us/nyc/brooklyn/park_slope", store.effectiveHorizonPlaceId(nowMs))

            val reloaded = MeSpaceStore(noBackupFilesDir = tmpDir, clockMs = { nowMs })
            assertTrue(reloaded.hasCompletedFirstRunWizard)
            assertEquals("us/nyc/brooklyn/park_slope", reloaded.effectiveHorizonPlaceId(nowMs))

            MeSpaceStore.clearForAccountDeletion(tmpDir, null)
            assertFalse(reloaded.hasCompletedFirstRunWizard)
            assertNull(reloaded.horizonRhythm.primaryPlaceId)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun renderAllHighResolutionSpatialStudioUxEvaluationProofBoards() {
        val targetDir =
            if (proofDir.exists() || proofDir.mkdirs()) proofDir
            else Files.createTempDirectory("ux-eval-proofs").toFile()

        val fMinus1 = File(targetDir, "ux_eval_floor_minus1_mirror_studio_proof.png")
        val fPlus05 = File(targetDir, "ux_eval_floor_plus05_living_horizon_proof.png")
        val fPlus1 = File(targetDir, "ux_eval_floor_plus1_broadcasts_proof.png")
        val fMeWiz = File(targetDir, "ux_eval_floor_minus1_me_wizard_proof.png")
        val fWalkie = File(targetDir, "ux_eval_floor0_walkie_video_circle_proof.png")

        SpatialStudioSanctuaryHorizonProofBoards.renderFloorMinus1MirrorStudioProof(fMinus1)
        SpatialStudioHorizonProofBoard.renderFloorPlus05LivingHorizonProof(fPlus05)
        SpatialStudioBroadcastsProofBoard.renderFloorPlus1BroadcastsProof(fPlus1)
        SpatialStudioMeWizardProofBoard.renderMeWizardProof(fMeWiz)
        SpatialStudioWalkieVideoCircleProofBoard.renderWalkieVideoCircleProof(fWalkie)

        assertTrue(fMinus1.isFile && fMinus1.length() > 180_000L)
        assertTrue(fPlus05.isFile && fPlus05.length() > 250_000L)
        assertTrue(fPlus1.isFile && fPlus1.length() > 180_000L)
        assertTrue(fMeWiz.isFile && fMeWiz.length() > 250_000L)
        assertTrue(fWalkie.isFile && fWalkie.length() > 250_000L)
    }
}
