package co.fallsoft.vipi.spatial

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import co.fallsoft.vipi.alonetime.AloneTimeDialGeometry
import co.fallsoft.vipi.alonetime.AloneTimeDurationPreset
import co.fallsoft.vipi.alonetime.AloneTimeLocalStore
import co.fallsoft.vipi.alonetime.AloneTimeSanctuarySheet
import co.fallsoft.vipi.broadcasts.BroadcastDeckResult
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastInnerEnvelope
import co.fallsoft.vipi.broadcasts.BroadcastsDeckEngine
import co.fallsoft.vipi.broadcasts.DailyRitualMomentPolicy
import co.fallsoft.vipi.broadcasts.DecryptedBroadcastRecord
import co.fallsoft.vipi.broadcasts.Floor1BroadcastsActions
import co.fallsoft.vipi.broadcasts.Floor1BroadcastsScreen
import co.fallsoft.vipi.broadcasts.Floor1BroadcastsUiState
import co.fallsoft.vipi.broadcasts.GreetingRitualKind
import co.fallsoft.vipi.chat.WalkieSwipeChatRow
import co.fallsoft.vipi.chat.WalkieSwipeRowActions
import co.fallsoft.vipi.chat.WalkieSwipeRowController
import co.fallsoft.vipi.chat.WalkieSwipeRowUiState
import co.fallsoft.vipi.horizon.HorizonBroadcastBubbleItem
import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonConnectorPackCodec
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonGeoBiomeAtlas
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPlaceScenePackCodec
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.LivingHorizonActions
import co.fallsoft.vipi.horizon.LivingHorizonCanvas
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.horizon.MeFirstRunWizardSurface
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeSpaceScreen
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mebot.MeWizardStep
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorErasureTrigger
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorLayerGraph
import co.fallsoft.vipi.mirror.MirrorLocalVault
import co.fallsoft.vipi.mirror.MirrorLookCategory
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.mirror.MirrorStudioCatalog
import co.fallsoft.vipi.mirror.MirrorStudioSheet
import co.fallsoft.vipi.mirror.MirrorViewAngle
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical ARM64 Android device verification suite (`Pixel 6`) exercising:
 * 1. SHA-256 verified `core-pack-v3.json.gz` (`36` species × `38` zero-stroke wardrobes + `z=104`
 *    per-angle glasses across `FRONT` / `3/4` / `PROFILE` / `BACK`) via [MirrorLocalVault].
 * 2. SHA-256 verified `place-scenes-v1.json.gz` (`v6.2` Williamsburg, Midtown, Park Slope,
 *    Lauterbrunnen, Marrakech) & `buildings-pack-v1.json.gz` (`54` studio buildings).
 * 3. Real hardware-accelerated Canvas rasterization of Floor `-1` [MirrorStudioSheet], Floor `+0.5`
 *    [LivingHorizonCanvas], and Floor `+1` [Floor1BroadcastsScreen] with non-trivial pixel variance
 *    & distinct solar lighting output.
 * 4. Atomic account-erasure wiping `mirror_vault_v1` completely on disk.
 */
@RunWith(AndroidJUnit4::class)
class SpatialStudioHardwareDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun hardwarePacksVerifySha256RasterizeLiveSpatialFloorsAndWipeVaultAtomically() {
        val tempRoot = Files.createTempDirectory("spatial-studio-hw").toFile()
        try {
            val vaultDir = File(tempRoot, "mirror_vault_v1")
            val exportDir = File(tempRoot, "mirror_gift_exports_v1")
            val vault =
                MirrorLocalVault.createForDirectory(
                    vaultRootDir = vaultDir,
                    giftExportCacheDir = exportDir,
                )

            // 1. Verify live MirrorLocalVault -> core-pack-v3.json.gz (36 species × 38 wardrobes +
            // z=104 glasses + __3q/__prof/__back variant deduplication)
            val catalog = vault.currentCatalog()
            assertEquals(36, catalog.species.size)
            assertEquals(38, MirrorStudioCatalog.countCustomizableWardrobeItems(catalog))
            val baseGlass = requireNotNull(catalog.parts["glasses_round"])
            val augmentedParts = LinkedHashMap(catalog.parts)
            for (suffix in listOf("__3q", "__prof", "__back")) {
                val vid = "glasses_round$suffix"
                augmentedParts[vid] = baseGlass.copy(partId = vid)
            }
            assertEquals(
                38,
                MirrorStudioCatalog.countCustomizableWardrobeItems(
                    catalog.copy(parts = augmentedParts)
                ),
            )
            assertEquals(8, MirrorLookCategory.entries.size)
            assertEquals(
                "45:00",
                AloneTimeDialGeometry.dialDisplayNumerals(AloneTimeDurationPreset.MINUTES_45),
            )
            for (sid in listOf("red_fox", "triceratops", "octopus", "barn_owl")) {
                val id =
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = sid,
                        parts = mapOf("glasses" to "glasses_round", "headwear" to "beret_guava"),
                    )
                for (angle in MirrorStudioCatalog.TURNAROUND_RING) {
                    val scene =
                        MirrorLayerGraph.compileScene(
                            identity = id,
                            catalog = catalog,
                            framing = MirrorFraming.FULL_BODY,
                            viewAngle = angle,
                        )
                    assertTrue("Invalid v3 scene for $sid @ $angle", scene.valid)
                    if (angle == MirrorViewAngle.BACK) {
                        assertFalse(scene.layers.any { it.slot == "glasses" })
                    } else {
                        val gIdx = scene.layers.indexOfFirst { it.slot == "glasses" }
                        assertTrue(gIdx >= 0)
                        val mIdx = scene.layers.indexOfFirst { it.slot == "nose_muzzle" }
                        if (mIdx >= 0 && angle != MirrorViewAngle.FRONT) {
                            assertTrue(gIdx < mIdx)
                        }
                    }
                }
            }

            vault.saveActiveIdentity(
                MirrorIdentityDescriptor(
                    revision = 1L,
                    speciesId = "red_fox",
                    parts =
                        mapOf(
                            "glasses" to "glasses_round",
                            "headwear" to "beret_guava",
                            "outfit_outer" to "trench_editorial",
                            "scarf" to "scarf_knit",
                        ),
                )
            )
            assertTrue(File(vaultDir, "mirror-active-identity-v1.json").isFile)

            // 2. Verify SHA-256 verified Horizon sharded scene store (62+ core + shard-02 scenes,
            // 54 studio buildings, 221 geo places)
            val sceneStore = co.fallsoft.vipi.horizon.HorizonPlaceSceneStore.DEFAULT
            sceneStore.clearCache()
            assertTrue(sceneStore.allPlaceIds().size >= 62)
            val placePack = HorizonPlaceScenePackCodec.PLACE_SCENES_V1
            assertTrue(placePack.scenes.size >= 35)
            for (id in
                listOf(
                    "us/ny/nyc/brooklyn/williamsburg",
                    "us/nyc/manhattan/midtown",
                    "us/nyc/brooklyn/park_slope",
                    "ch/bernese_oberland/lauterbrunnen",
                    "ma/marrakech/medina/jemaa",
                    "us/nyc/brooklyn/dumbo",
                    "us/nyc/manhattan/soho",
                    "us/nyc/manhattan/west_village",
                    "us/nyc/queens/astoria",
                    "us/portland",
                    "us/or/portland",
                )) {
                val scene = HorizonFlattenedWorldPainter.resolvePlaceScene(id)
                assertNotNull("Expected live place scene for $id", scene)
                assertTrue(scene!!.totalPrimitives() > 50)
            }
            assertTrue("shard-02" in sceneStore.cachedShardIds())
            assertEquals(54, HorizonBuildingPackCodec.BUILDINGS_PACK_V1.buildings.size)
            assertEquals(221, HorizonGeoBiomeAtlas.WORLD_ATLAS_V1.nodes.size)
            assertEquals(36, HorizonConnectorPackCodec.CONNECTORS_PACK_V1.connectors.size)

            // 3-5. Hardware Canvas rasterization of Floor -1 MirrorStudioSheet, Floor 0 contextual
            // Daily Ritual strip, Floor +0.5 Multi-Timezone LivingHorizonCanvas, and Floor +1
            // Full-View Broadcasts Over Full-Screen Horizon
            val mayaId = "33333333-3333-4333-8333-333333333333"
            val kenjiId = "44444444-4444-4444-8444-444444444444"
            val peers =
                listOf(
                    HorizonPeerPresence(
                        mayaId,
                        "Maya Lin",
                        HorizonPresenceZone.CAFE,
                        isWalkieReady = true,
                        avatarSlot = 0,
                    ),
                    HorizonPeerPresence(
                        kenjiId,
                        "Kenji Sato",
                        HorizonPresenceZone.PARK,
                        avatarSlot = 4,
                    ),
                    HorizonPeerPresence(
                        "p3",
                        "Sofia Alvarez",
                        HorizonPresenceZone.STUDY,
                        avatarSlot = 2,
                    ),
                )
            val broadcasts =
                listOf(
                    HorizonBroadcastBubbleItem(mayaId, "Maya Lin", 0, true),
                    HorizonBroadcastBubbleItem(kenjiId, "Kenji Sato", 4, true),
                )
            val goldenHorizonState =
                LivingHorizonUiState(
                    expandFraction = 1f,
                    fullFillHeightDp = 520f,
                    localMinuteOfDay = 17 * 60 + 45,
                    peers = peers,
                    broadcastItems = broadcasts,
                    broadcastSnippetsBySender = mapOf(mayaId to "☕ Cardamom buns on the pier"),
                    placeId = "us/ny/nyc/brooklyn/williamsburg",
                    peerPlaceIds = listOf("ch/bernese_oberland/lauterbrunnen"),
                )
            val nightHorizonState =
                goldenHorizonState.copy(
                    localMinuteOfDay = 21 * 60 + 45,
                    placeId = "ma/marrakech/medina/jemaa",
                    peerPlaceIds = emptyList(),
                )
            val shard02HorizonState =
                goldenHorizonState.copy(
                    localMinuteOfDay = 16 * 60 + 20,
                    placeId = "us/nyc/brooklyn/dumbo",
                    peerPlaceIds = listOf("us/portland"),
                )
            val nowMs = 1_766_651_400_000L
            val deck: BroadcastDeckResult =
                BroadcastsDeckEngine.buildBroadcastDeck(
                    records =
                        listOf(
                            DecryptedBroadcastRecord(
                                authenticatedSenderId = mayaId,
                                senderDisplayName = "Maya Lin",
                                envelope =
                                    BroadcastInnerEnvelope(
                                        broadcastId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa",
                                        sentAtMs = nowMs - 2_000L,
                                        expiresAtMs = nowMs + 18 * 3_600_000L,
                                        audienceSubsetId = "circle.close",
                                        keyEpoch = 1,
                                        content =
                                            BroadcastInnerContent.StatusNote(
                                                text =
                                                    "Golden light on the Williamsburg pier before sunset",
                                                moodEmoji = "☕",
                                            ),
                                    ),
                                receivedAtMs = nowMs,
                            ),
                            DecryptedBroadcastRecord(
                                authenticatedSenderId = kenjiId,
                                senderDisplayName = "Kenji Sato",
                                envelope =
                                    BroadcastInnerEnvelope(
                                        broadcastId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb",
                                        sentAtMs = nowMs - 1_000L,
                                        expiresAtMs = nowMs + 3_600_000L,
                                        audienceSubsetId = "circle.close",
                                        keyEpoch = 1,
                                        content =
                                            BroadcastInnerContent.GreetingRitual(
                                                ritualKind = GreetingRitualKind.MORNING,
                                                sceneId = "sunrise_bloom",
                                                note = "Morning sun!",
                                            ),
                                    ),
                                receivedAtMs = nowMs,
                            ),
                        ),
                    nowMs = nowMs,
                    localZoneId = "UTC",
                    peerTimezoneHints = emptyMap(),
                    selfUserId = "11111111-1111-4111-8111-111111111111",
                )
            assertNotNull(DailyRitualMomentPolicy.evaluate(nowMs, "UTC", deck))
            assertEquals(1, DailyRitualMomentPolicy.floor1BroadcastCards(deck).size)

            val meStore =
                MeSpaceStore(
                        noBackupFilesDir = File(tempRoot, "me_hw"),
                        prefs = null,
                        knownLanguage = "en",
                        targetLanguage = "en",
                    )
                    .also {
                        it.processTurn("Golden light along the Williamsburg pier before dinner.")
                    }
            val aloneStore =
                AloneTimeLocalStore(
                    noBackupFilesDir = File(tempRoot, "alone_hw"),
                    prefs = null,
                )

            val walkieMayaController = WalkieSwipeRowController()
            val walkieKenjiController = WalkieSwipeRowController()
            var activeStage by mutableIntStateOf(0)
            compose.mainClock.autoAdvance = false
            compose.setContent {
                VipiTheme(appearance = Appearance.LIGHT) {
                    when (activeStage) {
                        0 ->
                            Box(
                                modifier = Modifier.size(390.dp, 760.dp).testTag("hw-mirror-studio")
                            ) {
                                MirrorStudioSheet(vault = vault, onClose = {})
                            }
                        1 ->
                            Box(modifier = Modifier.fillMaxWidth().testTag("hw-living-horizon")) {
                                LivingHorizonCanvas(
                                    state = goldenHorizonState,
                                    actions = LivingHorizonActions(),
                                    reduceMotionOverride = true,
                                )
                            }
                        2 ->
                            Box(
                                modifier =
                                    Modifier.fillMaxWidth().testTag("hw-living-horizon-night")
                            ) {
                                LivingHorizonCanvas(
                                    state = nightHorizonState,
                                    actions = LivingHorizonActions(),
                                    reduceMotionOverride = true,
                                )
                            }
                        9 ->
                            Box(
                                modifier =
                                    Modifier.fillMaxWidth().testTag("hw-living-horizon-shard02")
                            ) {
                                LivingHorizonCanvas(
                                    state = shard02HorizonState,
                                    actions = LivingHorizonActions(),
                                    reduceMotionOverride = true,
                                )
                            }
                        3 ->
                            Box(
                                modifier =
                                    Modifier.size(390.dp, 760.dp).testTag("hw-floor1-broadcasts")
                            ) {
                                Floor1BroadcastsScreen(
                                    state =
                                        Floor1BroadcastsUiState(
                                            deck = deck,
                                            nowMs = nowMs,
                                            localZoneId = "UTC",
                                            initialFocusedSenderId = mayaId,
                                            horizonPeers = peers,
                                        ),
                                    actions = Floor1BroadcastsActions(),
                                )
                            }
                        6 ->
                            Box(modifier = Modifier.fillMaxWidth().testTag("hw-floor0-ritual")) {
                                LivingHorizonCanvas(
                                    state =
                                        nightHorizonState.copy(
                                            expandFraction = 0.2f,
                                            fullFillHeightDp = 156f,
                                            fixedHeightPt = 156f,
                                            showDiegeticRitualObject = true,
                                            diegeticRitualLit = true,
                                        ),
                                    actions = LivingHorizonActions(),
                                    reduceMotionOverride = true,
                                )
                            }
                        7 ->
                            Box(modifier = Modifier.size(390.dp, 760.dp).testTag("hw-me-wizard")) {
                                MeFirstRunWizardSurface(
                                    store = meStore,
                                    colors = meStore.activeTheme.resolveColors(false),
                                    mirrorVault = vault,
                                    onOpenYourLook = {},
                                )
                            }
                        8 ->
                            Column(
                                modifier =
                                    Modifier.size(390.dp, 320.dp).testTag("hw-walkie-zero-reflow")
                            ) {
                                WalkieSwipeChatRow(
                                    state = WalkieSwipeRowUiState("maya", "Maya Lin"),
                                    actions = WalkieSwipeRowActions(),
                                    controller = walkieMayaController,
                                    reduceMotionOverride = false,
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth().height(74.dp))
                                }
                                WalkieSwipeChatRow(
                                    state = WalkieSwipeRowUiState("kenji", "Kenji Sato"),
                                    actions = WalkieSwipeRowActions(),
                                    controller = walkieKenjiController,
                                    reduceMotionOverride = false,
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth().height(74.dp))
                                }
                            }
                        4 ->
                            Box(modifier = Modifier.size(390.dp, 760.dp).testTag("hw-me-space")) {
                                MeSpaceScreen(
                                    store = meStore,
                                    slots =
                                        co.fallsoft.vipi.mebot.MeSpaceScreenSlots(
                                            portraitBadgeContent = {
                                                MirrorAvatarCanvas(
                                                    identity = vault.loadOrDefaultIdentity(),
                                                    catalog = catalog,
                                                    surface = MirrorRenderSurface.MIRROR_STUDIO,
                                                    activeClips = emptyList(),
                                                    reduceMotion = true,
                                                    showHybridCornerBadge = false,
                                                    stageOptions =
                                                        MirrorAvatarStageOptions(
                                                            borderless = false,
                                                            framing = MirrorFraming.PORTRAIT,
                                                        ),
                                                    modifier =
                                                        Modifier.size(40.dp).clip(CircleShape),
                                                )
                                            }
                                        ),
                                )
                            }
                        else ->
                            Box(modifier = Modifier.size(390.dp, 760.dp).testTag("hw-alone-time")) {
                                AloneTimeSanctuarySheet(store = aloneStore)
                            }
                    }
                }
            }
            compose.mainClock.advanceTimeBy(64L)
            val mirrorStats =
                analyzeBitmap(compose.onNodeWithTag("hw-mirror-studio").captureToImage())
            assertTrue(
                "MirrorStudioSheet hardware render must have rich non-trivial color diversity (${mirrorStats.distinctQuantizedColors})",
                mirrorStats.distinctQuantizedColors >= 24,
            )
            assertTrue(
                "MirrorStudioSheet luminance stddev must be non-trivial",
                mirrorStats.lumaStdDev > 0.04,
            )

            compose.runOnUiThread { activeStage = 1 }
            compose.mainClock.advanceTimeBy(64L)
            val goldenStats =
                analyzeBitmap(compose.onNodeWithTag("hw-living-horizon").captureToImage())
            assertTrue(
                "Williamsburg Golden Horizon must rasterize rich gouache palette (${goldenStats.distinctQuantizedColors})",
                goldenStats.distinctQuantizedColors >= 40,
            )

            compose.runOnUiThread { activeStage = 2 }
            compose.mainClock.advanceTimeBy(64L)
            val nightStats =
                analyzeBitmap(compose.onNodeWithTag("hw-living-horizon-night").captureToImage())
            assertTrue(nightStats.distinctQuantizedColors >= 32)
            assertTrue(
                "Marrakech Night mean luminance (${nightStats.meanLuma}) must be darker than Williamsburg Golden (${goldenStats.meanLuma})",
                nightStats.meanLuma < goldenStats.meanLuma,
            )

            compose.runOnUiThread { activeStage = 9 }
            compose.mainClock.advanceTimeBy(64L)
            val shard02Stats =
                analyzeBitmap(compose.onNodeWithTag("hw-living-horizon-shard02").captureToImage())
            assertTrue(
                "Shard-02 DUMBO + Portland panorama must rasterize richly on GPU Canvas (${shard02Stats.distinctQuantizedColors})",
                shard02Stats.distinctQuantizedColors >= 32,
            )

            compose.runOnUiThread { activeStage = 3 }
            compose.mainClock.advanceTimeBy(64L)
            val floor1Stats =
                analyzeBitmap(compose.onNodeWithTag("hw-floor1-broadcasts").captureToImage())
            assertTrue(
                "Floor +1 Full-View Broadcasts Over Horizon must rasterize full gouache scene + postcard (${floor1Stats.distinctQuantizedColors})",
                floor1Stats.distinctQuantizedColors >= 32,
            )

            compose.runOnUiThread { activeStage = 6 }
            compose.mainClock.advanceTimeBy(64L)
            val ritualStripStats =
                analyzeBitmap(compose.onNodeWithTag("hw-floor0-ritual").captureToImage())
            assertTrue(
                "Diegetic Horizon ritual lantern must rasterize cleanly (${ritualStripStats.distinctQuantizedColors})",
                ritualStripStats.distinctQuantizedColors >= 8,
            )

            compose.runOnUiThread {
                meStore.openSetupWizard(MeWizardStep.YOUR_RHYTHM)
                meStore.updateHorizonRhythm(
                    MeHorizonRhythmConfig(primaryPlaceId = "us/nyc/brooklyn/williamsburg")
                )
                activeStage = 7
            }
            compose.mainClock.advanceTimeBy(64L)
            val wizardStats = analyzeBitmap(compose.onNodeWithTag("hw-me-wizard").captureToImage())
            assertTrue(
                "Me 5-Beat Wizard Step 4 (Live Day-Scrub Horizon + Studio Building) must rasterize richly (${wizardStats.distinctQuantizedColors})",
                wizardStats.distinctQuantizedColors >= 24,
            )
            assertEquals(
                "artisan_pottery_studio",
                MeRoutinePlacementResolver.resolve(meStore.horizonRhythm, 3, 780).buildingId,
            )

            compose.runOnUiThread {
                meStore.completeFirstRunWizard()
                activeStage = 4
            }
            compose.mainClock.advanceTimeBy(64L)
            val meStats = analyzeBitmap(compose.onNodeWithTag("hw-me-space").captureToImage())
            assertTrue(
                "MeSpaceScreen with live Mirror portrait & subtle Horizon chip must rasterize cleanly (${meStats.distinctQuantizedColors})",
                meStats.distinctQuantizedColors >= 12,
            )

            // Verify Floor 0 Walkie PTT pulsing avatar + 172dp morphing Video Circle ZERO vertical
            // list reflow on real ARM64 hardware!
            val mayaCfg =
                WalkieSwipeRowUiState("maya", "Maya Lin")
                    .toSwipeConfig(isRtl = false, reduceMotion = false)
            compose.runOnUiThread { activeStage = 8 }
            compose.mainClock.advanceTimeBy(64L)
            val kenjiYIdle =
                compose
                    .onNodeWithTag("walkie-swipe-row-kenji")
                    .fetchSemanticsNode()
                    .positionInRoot
                    .y

            val dragBaseMs = System.currentTimeMillis()
            compose.runOnUiThread {
                walkieMayaController.onDragBegan(mayaCfg, 60, 390, dragBaseMs)
                walkieMayaController.onDragDelta(mayaCfg, 76, 0, dragBaseMs + 250L)
            }
            compose.mainClock.advanceTimeBy(64L)
            compose.onNodeWithTag("walkie-avatar-pulse-halo", useUnmergedTree = true).assertExists()
            val kenjiYWalkie =
                compose
                    .onNodeWithTag("walkie-swipe-row-kenji")
                    .fetchSemanticsNode()
                    .positionInRoot
                    .y
            assertEquals(
                "Neighboring chat row Y must not shift during Walkie PTT",
                kenjiYIdle,
                kenjiYWalkie,
                0.01f,
            )

            compose.runOnUiThread {
                walkieMayaController.onDragDelta(mayaCfg, 152, 0, dragBaseMs + 1_400L)
            }
            compose.mainClock.advanceTimeBy(64L)
            compose.onNodeWithTag("video-circle-viewfinder", useUnmergedTree = true).assertExists()
            val hasCameraFallbackOrLive =
                compose
                    .onAllNodes(
                        androidx.compose.ui.test
                            .hasTestTag("video-circle-camera-fallback")
                            .or(androidx.compose.ui.test.hasTestTag("video-circle-live-camerax")),
                        useUnmergedTree = true,
                    )
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            assertTrue(
                "172dp Video Circle must mount hardware-safe live CameraX or permission-aware fallback node",
                hasCameraFallbackOrLive,
            )
            val kenjiYVideoCircle =
                compose
                    .onNodeWithTag("walkie-swipe-row-kenji")
                    .fetchSemanticsNode()
                    .positionInRoot
                    .y
            assertEquals(
                "Neighboring chat row Y must suffer ZERO vertical reflow during 172dp Video Circle morph",
                kenjiYIdle,
                kenjiYVideoCircle,
                0.01f,
            )
            compose.runOnUiThread { walkieMayaController.onDragCancelled("maya") }

            compose.runOnUiThread { activeStage = 5 }
            compose.mainClock.advanceTimeBy(64L)
            val aloneStats = analyzeBitmap(compose.onNodeWithTag("hw-alone-time").captureToImage())
            assertTrue(
                "AloneTime twilight lunar dial must rasterize rich twilight gradient (${aloneStats.distinctQuantizedColors})",
                aloneStats.distinctQuantizedColors >= 12,
            )
            assertTrue(
                "AloneTime twilight sky (${aloneStats.meanLuma}) must be darker than warm paper Me (${meStats.meanLuma})",
                aloneStats.meanLuma < meStats.meanLuma,
            )

            // 6. Atomic account-erasure wiping mirror_vault_v1 completely
            val receipt = vault.eraseForTrigger(MirrorErasureTrigger.ACCOUNT_DELETION)
            assertTrue(receipt.wipedVaultKinds.isNotEmpty())
            assertFalse(
                "mirror_vault_v1 must be completely removed on account erasure",
                vaultDir.exists(),
            )
            assertFalse(
                "mirror_gift_exports_v1 must be completely removed on account erasure",
                exportDir.exists(),
            )
            assertNull(vault.currentState.activeIdentity)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    private data class PixelStats(
        val distinctQuantizedColors: Int,
        val meanLuma: Double,
        val lumaStdDev: Double,
    )

    private fun analyzeBitmap(bitmap: ImageBitmap): PixelStats {
        val pm = bitmap.toPixelMap()
        val buckets = HashSet<Int>()
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        val stepX = (pm.width / 64).coerceAtLeast(1)
        val stepY = (pm.height / 64).coerceAtLeast(1)
        var y = 0
        while (y < pm.height) {
            var x = 0
            while (x < pm.width) {
                val c = pm[x, y]
                val qr = (c.red * 15f).toInt().coerceIn(0, 15)
                val qg = (c.green * 15f).toInt().coerceIn(0, 15)
                val qb = (c.blue * 15f).toInt().coerceIn(0, 15)
                buckets += (qr shl 8) or (qg shl 4) or qb
                val luma = 0.299 * c.red + 0.587 * c.green + 0.114 * c.blue
                sum += luma
                sumSq += luma * luma
                count++
                x += stepX
            }
            y += stepY
        }
        val mean = sum / count.coerceAtLeast(1)
        val variance = (sumSq / count.coerceAtLeast(1) - mean * mean).coerceAtLeast(0.0)
        return PixelStats(buckets.size, mean, kotlin.math.sqrt(variance))
    }
}
