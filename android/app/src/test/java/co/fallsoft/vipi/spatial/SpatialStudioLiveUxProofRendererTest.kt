package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.alonetime.AloneTimeDialGeometry
import co.fallsoft.vipi.alonetime.AloneTimeDurationPreset
import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonPlaceScenePackCodec
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSceneInput
import co.fallsoft.vipi.horizon.LivingHorizonUiState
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

            var angle = MirrorViewAngle.FRONT
            val visited = mutableSetOf(angle)
            repeat(5) {
                angle = MirrorStudioCatalog.stepTurnaroundAngle(angle, +1)
                visited += angle
            }
            assertEquals(MirrorViewAngle.FRONT, angle)
            assertEquals(5, visited.size)
            assertEquals(
                MirrorViewAngle.THREE_QUARTER_LEFT,
                MirrorStudioCatalog.stepTurnaroundAngle(MirrorViewAngle.FRONT, -1),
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

        assertNull(HorizonFlattenedWorldPainter.resolvePlaceScene("au/sydney"))
        val sydneyFallback = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback("au/sydney")
        assertNotNull(sydneyFallback)
        assertTrue(sydneyFallback!!.signatureBuildings.contains("sydney_sail_opera"))
        assertEquals(54, HorizonBuildingPackCodec.BUILDINGS_PACK_V1.buildings.size)
        assertEquals(35, HorizonPlaceScenePackCodec.PLACE_SCENES_V1.scenes.size)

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
    fun renderAllThreeHighResolutionSpatialStudioUxEvaluationProofBoards() {
        val targetDir =
            if (proofDir.exists() || proofDir.mkdirs()) proofDir
            else Files.createTempDirectory("ux-eval-proofs").toFile()

        val fMinus1 = File(targetDir, "ux_eval_floor_minus1_mirror_studio_proof.png")
        val fPlus05 = File(targetDir, "ux_eval_floor_plus05_living_horizon_proof.png")
        val fPlus1 = File(targetDir, "ux_eval_floor_plus1_broadcasts_proof.png")

        SpatialStudioSanctuaryHorizonProofBoards.renderFloorMinus1MirrorStudioProof(fMinus1)
        SpatialStudioHorizonProofBoard.renderFloorPlus05LivingHorizonProof(fPlus05)
        SpatialStudioBroadcastsProofBoard.renderFloorPlus1BroadcastsProof(fPlus1)

        assertTrue(fMinus1.isFile && fMinus1.length() > 180_000L)
        assertTrue(fPlus05.isFile && fPlus05.length() > 250_000L)
        assertTrue(fPlus1.isFile && fPlus1.length() > 180_000L)
    }
}
