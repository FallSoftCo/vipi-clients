package co.fallsoft.vipi.walkieflow

import co.fallsoft.vipi.horizon.HorizonPlaceSceneStore
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCircleCameraAndShardedPickerCoreTest {
    @Test
    fun cameraPolicyGatesStrictlyOnExpressVideoCircleAuthorizedForegroundAndCallIdle() {
        val idle =
            VideoCircleCameraPolicy.evaluate(
                swipePhase = ChatRowSwipePhase.IDLE,
                permission = VideoCircleCameraPermissionState.AUTHORIZED,
                isAppForeground = true,
                hasActiveSurfaceOrSession = true,
            )
        assertFalse(idle.shouldRunSession)
        assertEquals(VideoCircleCameraLens.NONE, idle.selectedLens)
        assertFalse(idle.showLivePreviewLayer)
        assertTrue(idle.showFallbackGlyph)

        val ptt =
            VideoCircleCameraPolicy.evaluate(
                swipePhase = ChatRowSwipePhase.EXPRESS_WALKIE_PTT,
                permission = VideoCircleCameraPermissionState.AUTHORIZED,
                isAppForeground = true,
                hasActiveSurfaceOrSession = true,
            )
        assertFalse(ptt.shouldRunSession)
        assertTrue(ptt.showFallbackGlyph)

        val liveFront =
            VideoCircleCameraPolicy.evaluate(
                swipePhase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
                permission = VideoCircleCameraPermissionState.AUTHORIZED,
                isAppForeground = true,
                hasFrontCamera = true,
                hasBackCamera = true,
                hasActiveSurfaceOrSession = true,
            )
        assertTrue(liveFront.shouldRunSession)
        assertEquals(VideoCircleCameraLens.FRONT, liveFront.selectedLens)
        assertTrue(liveFront.showLivePreviewLayer)
        assertFalse(liveFront.showFallbackGlyph)

        val warmingSurface =
            VideoCircleCameraPolicy.evaluate(
                swipePhase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
                permission = VideoCircleCameraPermissionState.AUTHORIZED,
                isAppForeground = true,
                hasActiveSurfaceOrSession = false,
            )
        assertTrue(warmingSurface.shouldRunSession)
        assertFalse(warmingSurface.showLivePreviewLayer)
        assertTrue(warmingSurface.showFallbackGlyph)

        val rearFallback =
            VideoCircleCameraPolicy.evaluate(
                swipePhase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
                permission = VideoCircleCameraPermissionState.AUTHORIZED,
                isAppForeground = true,
                hasFrontCamera = false,
                hasBackCamera = true,
                hasActiveSurfaceOrSession = true,
            )
        assertTrue(rearFallback.shouldRunSession)
        assertEquals(VideoCircleCameraLens.BACK, rearFallback.selectedLens)

        for (unauth in
            listOf(
                VideoCircleCameraPermissionState.NOT_DETERMINED,
                VideoCircleCameraPermissionState.DENIED,
                VideoCircleCameraPermissionState.RESTRICTED,
            )) {
            val d =
                VideoCircleCameraPolicy.evaluate(
                    swipePhase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
                    permission = unauth,
                    isAppForeground = true,
                    hasActiveSurfaceOrSession = true,
                )
            assertFalse("Permission $unauth must never start camera session", d.shouldRunSession)
            assertEquals(VideoCircleCameraLens.NONE, d.selectedLens)
            assertTrue(d.showFallbackGlyph)
        }

        val cancelSlide =
            VideoCircleCameraPolicy.evaluate(
                swipePhase = ChatRowSwipePhase.EXPRESS_CANCEL_ZONE,
                permission = VideoCircleCameraPermissionState.AUTHORIZED,
                isAppForeground = true,
                hasActiveSurfaceOrSession = true,
            )
        assertFalse(cancelSlide.shouldRunSession)
        assertTrue(cancelSlide.showFallbackGlyph)

        val backgrounded =
            VideoCircleCameraPolicy.evaluate(
                swipePhase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
                permission = VideoCircleCameraPermissionState.AUTHORIZED,
                isAppForeground = false,
                hasActiveSurfaceOrSession = true,
            )
        assertFalse(backgrounded.shouldRunSession)

        val voiceCallYield =
            VideoCircleCameraPolicy.evaluate(
                swipePhase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
                permission = VideoCircleCameraPermissionState.AUTHORIZED,
                isAppForeground = true,
                isVoiceCallActive = true,
                hasActiveSurfaceOrSession = true,
            )
        assertFalse(voiceCallYield.shouldRunSession)

        val headless =
            VideoCircleCameraPolicy.evaluate(
                swipePhase = ChatRowSwipePhase.EXPRESS_VIDEO_CIRCLE,
                permission = VideoCircleCameraPermissionState.AUTHORIZED,
                isAppForeground = true,
                isInspectionOrHeadless = true,
                hasActiveSurfaceOrSession = true,
            )
        assertFalse(headless.shouldRunSession)
    }

    @Test
    fun beat3NeighborhoodPickerSurfacesShardedScenesAndSlugSearch() {
        val store = HorizonPlaceSceneStore.DEFAULT
        assertTrue(store.allPlaceIds().size >= 62)
        assertTrue(MeRoutinePlacementResolver.hasStudioPlaceScene("us/nyc/brooklyn/dumbo", store))
        assertTrue(MeRoutinePlacementResolver.hasStudioPlaceScene("us/portland", store))
        assertTrue(MeRoutinePlacementResolver.hasStudioPlaceScene("au/sydney", store))
        assertFalse(MeRoutinePlacementResolver.hasStudioPlaceScene("zz/unmapped/nowhere", store))

        val initial = MeRoutinePlacementResolver.browsePlaces(limit = 28, sceneStore = store)
        val initialIds = initial.map { it.id }.toSet()
        for (expected in
            listOf(
                "us/nyc/brooklyn/dumbo",
                "us/nyc/manhattan/soho",
                "us/nyc/manhattan/west_village",
                "us/nyc/queens/astoria",
                "us/portland",
                "us/la/santa_monica",
                "us/la/silver_lake",
                "us/la/venice",
                "us/miami/south_beach",
                "us/miami/wynwood",
                "us/napa_valley",
            )) {
            assertTrue("Expected Beat 3 picker to surface $expected", expected in initialIds)
        }

        val licSearch = MeRoutinePlacementResolver.browsePlaces(query = "lic", sceneStore = store)
        assertEquals("us/nyc/queens/lic", licSearch.firstOrNull()?.id)

        val dumboSearch =
            MeRoutinePlacementResolver.browsePlaces(query = "DUMBO", sceneStore = store)
        assertEquals("us/nyc/brooklyn/dumbo", dumboSearch.firstOrNull()?.id)

        val brooklynChildren =
            MeRoutinePlacementResolver.browsePlaces(
                parentId = "us/nyc/brooklyn",
                sceneStore = store,
            )
        val brooklynIds = brooklynChildren.map { it.id }
        assertTrue("us/nyc/brooklyn/dumbo" in brooklynIds)
        assertTrue("us/nyc/brooklyn/greenpoint" in brooklynIds)
        assertTrue("us/nyc/brooklyn/bushwick" in brooklynIds)

        val overrideDumbo =
            MeRoutinePlacementResolver.parseZeroLlmChatOverride(
                rawText = "I'm in DUMBO today",
                nowMs = 1_000L,
            )
        assertNotNull(overrideDumbo)
        assertEquals("us/nyc/brooklyn/dumbo", overrideDumbo?.placeIdOverride)

        val missingShardStore =
            HorizonPlaceSceneStore(
                manifest = store.manifest,
                resourceLoader = { null },
            )
        org.junit.Assert.assertNull(
            "Missing shard resource must fail closed to null without throwing so 54/54 building fallback activates",
            missingShardStore.byId("us/nyc/brooklyn/dumbo"),
        )
        assertNotNull(
            "Frozen core shard must still resolve even when regional shard resource is unavailable",
            missingShardStore.byId("us/nyc/brooklyn/williamsburg"),
        )
    }
}
