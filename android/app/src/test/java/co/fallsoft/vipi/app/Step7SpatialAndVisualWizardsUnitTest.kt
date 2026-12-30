package co.fallsoft.vipi.app

import co.fallsoft.vipi.chat.CustomSoundPreviewPulseState
import co.fallsoft.vipi.horizon.HorizonGeoBiomeAtlas
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.horizon.PlaceStudioVibe
import co.fallsoft.vipi.horizon.VisualHorizonTileCatalog
import co.fallsoft.vipi.mebot.resolvePersonalFloorLabel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 7 unit test suite covering:
 * 1. Unified bidirectional Spatial Floor stack (`+1 ↔ +0.5 ↔ 0 ↔ -1 ↔ -2 ↔ -3`),
 * 2. Condensed personal floor label (`resolvePersonalFloorLabel`),
 * 3. Zero `ModalBottomSheet` drawers across all wizards & Custom Sounds,
 * 4. Visual Horizon tile catalog coverage for every selectable place, home style, and vibe,
 * 5. Custom Sounds animated character vignette preview pulse state & wave math.
 */
class Step7SpatialAndVisualWizardsUnitTest {
    @Test
    fun `bidirectional spatial stack covers all ten transitions and edge clamps`() {
        val ordered = SpatialFloor.entries.sortedBy { it.rank }
        assertEquals(
            listOf(
                SpatialFloor.MINUS_3_PRIVACY_ACCOUNT,
                SpatialFloor.MINUS_2_ROUTINE_SOUNDS,
                SpatialFloor.MINUS_1_ME,
                SpatialFloor.ZERO_CHATS,
                SpatialFloor.PLUS_0_5_HORIZON,
                SpatialFloor.PLUS_1_BROADCASTS,
            ),
            ordered,
        )

        // Ascending pull DOWN (dy > 0, isAtTop = true)
        for (i in 0 until ordered.lastIndex) {
            val from = ordered[i]
            val expected = ordered[i + 1]
            assertEquals(
                "Expected ${from.wireId} -> ${expected.wireId} on pull DOWN at top",
                expected,
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor = from,
                    pullDistancePt = 110,
                    flingVelocityPtPerSec = 350,
                    isAtTop = true,
                    isAtBottom = false,
                ),
            )
            assertNull(
                "Must not ascend from ${from.wireId} when not at top",
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor = from,
                    pullDistancePt = 110,
                    flingVelocityPtPerSec = 350,
                    isAtTop = false,
                    isAtBottom = true,
                ),
            )
        }

        // Descending pull UP (dy < 0, isAtBottom = true)
        for (i in ordered.lastIndex downTo 1) {
            val from = ordered[i]
            val expected = ordered[i - 1]
            assertEquals(
                "Expected ${from.wireId} -> ${expected.wireId} on pull UP at bottom",
                expected,
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor = from,
                    pullDistancePt = -110,
                    flingVelocityPtPerSec = -350,
                    isAtTop = false,
                    isAtBottom = true,
                ),
            )
            assertNull(
                "Must not descend from ${from.wireId} when not at bottom",
                SpatialFloorTransitionEngine.resolveVerticalTransition(
                    currentFloor = from,
                    pullDistancePt = -110,
                    flingVelocityPtPerSec = -350,
                    isAtTop = true,
                    isAtBottom = false,
                ),
            )
        }

        // Side-room isolation on Floor -1 prevents descending to -2 from Mirror / Alone Time.
        assertNull(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor = SpatialFloor.MINUS_1_ME,
                pullDistancePt = -120,
                flingVelocityPtPerSec = -500,
                isAtTop = false,
                isAtBottom = true,
                sideRoom = FloorMinus1SideRoom.LEADING_MIRROR,
            )
        )

        // Clamps at top (+1) and bottom (-3)
        assertNull(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor = SpatialFloor.PLUS_1_BROADCASTS,
                pullDistancePt = 140,
                flingVelocityPtPerSec = 500,
                isAtTop = true,
            )
        )
        assertNull(
            SpatialFloorTransitionEngine.resolveVerticalTransition(
                currentFloor = SpatialFloor.MINUS_3_PRIVACY_ACCOUNT,
                pullDistancePt = -140,
                flingVelocityPtPerSec = -500,
                isAtBottom = true,
            )
        )
    }

    @Test
    fun `resolvePersonalFloorLabel trims to first name and falls back cleanly to You`() {
        assertEquals("Arjun", resolvePersonalFloorLabel("Arjun"))
        assertEquals("Arjun", resolvePersonalFloorLabel("Arjun Iyer"))
        assertEquals("Maya", resolvePersonalFloorLabel("   Maya   Lin  "))
        assertEquals("priya", resolvePersonalFloorLabel("@priya"))
        assertEquals("You", resolvePersonalFloorLabel(""))
        assertEquals("You", resolvePersonalFloorLabel("    "))
        assertEquals("You", resolvePersonalFloorLabel(null))
        assertEquals("You", resolvePersonalFloorLabel("@"))
    }

    @Test
    fun `wizards and custom sounds contain zero ModalBottomSheet drawer wrappers`() {
        val androidAppRoot = locateAndroidAppMainDir()
        val files =
            listOf(
                "app/CharacterEtiquetteWizard.kt",
                "app/EtiquetteSettingsSection.kt",
                "horizon/MeFirstRunWizardSheet.kt",
                "horizon/PlaceAndRitualsStudioSheet.kt",
                "chat/CustomSoundPickerSheet.kt",
            )
        for (rel in files) {
            val file = File(androidAppRoot, "co/fallsoft/vipi/$rel")
            assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
            val source = file.readText()
            assertFalse(
                "Forbidden ModalBottomSheet drawer found in $rel",
                source.contains("ModalBottomSheet("),
            )
            assertFalse(
                "Forbidden ModalBottomSheet import found in $rel",
                source.contains("import androidx.compose.material3.ModalBottomSheet"),
            )
        }
    }

    @Test
    fun `visual horizon tile catalog maps every selectable place home style and vibe to artwork`() {
        val atlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1
        val places =
            MeRoutinePlacementResolver.browsePlaces(
                atlas = atlas,
                query = "",
                parentId = null,
                limit = 32,
            )
        val homeBuildings = MeRoutinePlacementResolver.availableHomeBuildings()
        assertTrue("Expected featured atlas places to be non-empty", places.isNotEmpty())
        assertTrue("Expected available home buildings to be non-empty", homeBuildings.isNotEmpty())
        assertTrue(VisualHorizonTileCatalog.allCatalogEntriesHaveArtwork(places, homeBuildings))

        for (vibe in PlaceStudioVibe.entries) {
            val (_, skyPair) = VisualHorizonTileCatalog.resolveVibeArtworkBiome(vibe)
            assertNotEquals("Vibe $vibe must define non-zero top sky color", 0L, skyPair.first)
            assertNotEquals("Vibe $vibe must define non-zero horizon color", 0L, skyPair.second)
        }
    }

    @Test
    fun `custom sound preview pulse state sequences rings and floating notes cleanly`() {
        var state = CustomSoundPreviewPulseState()
        assertFalse(state.isAnimating)
        assertEquals(0, state.pulseSequence)
        assertNull(state.activePresetId)

        state = state.triggerPreview("chime", "  Soft Chime  ")
        assertTrue(state.isAnimating)
        assertEquals("chime", state.activePresetId)
        assertEquals(1, state.pulseSequence)
        assertEquals("Soft Chime", state.lastLabel)

        val r0 =
            CustomSoundPreviewPulseState.waveRingProgress(
                phase = 0.1f,
                ringIndex = 0,
                ringCount = 3,
            )
        val r1 =
            CustomSoundPreviewPulseState.waveRingProgress(
                phase = 0.1f,
                ringIndex = 1,
                ringCount = 3,
            )
        val r2 =
            CustomSoundPreviewPulseState.waveRingProgress(
                phase = 0.1f,
                ringIndex = 2,
                ringCount = 3,
            )
        assertTrue(r0 in 0f..1f && r1 in 0f..1f && r2 in 0f..1f)
        assertNotEquals(r0, r1)
        assertNotEquals(r1, r2)

        val (dx0, dy0) = CustomSoundPreviewPulseState.noteFloatOffset(phase = 0.2f, noteIndex = 0)
        val (dx1, dy1) = CustomSoundPreviewPulseState.noteFloatOffset(phase = 0.6f, noteIndex = 0)
        assertTrue("Rising note must drift upward over phase", dy1 < dy0)
        assertTrue("Horizontal sway must stay bounded", dx0 in -0.5f..0.5f && dx1 in -0.5f..0.5f)

        state = state.withRecording(true)
        assertTrue(state.isRecording)
        assertEquals(2, state.pulseSequence)
        state = state.withRecording(false).completePreview()
        assertFalse(state.isRecording)
        assertFalse(state.isAnimating)
    }

    private fun locateAndroidAppMainDir(): File {
        val candidates =
            listOf(
                File("src/main/java"),
                File("app/src/main/java"),
                File("android/app/src/main/java"),
            )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate android/app/src/main/java from ${File(".").absolutePath}")
    }
}
