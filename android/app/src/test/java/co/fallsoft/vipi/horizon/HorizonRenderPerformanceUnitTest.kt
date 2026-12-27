package co.fallsoft.vipi.horizon

import androidx.compose.ui.graphics.Color
import co.fallsoft.vipi.ui.ConversationWaterAnimationPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HorizonRenderPerformanceUnitTest {
    @Test
    fun hexColorAndGradientStopCachesReuseParsedEntries() {
        HorizonPackRenderCache.clearForTests()
        val c1 = parsePackHex("#C4553F", 1f)
        val c2 = parsePackHex("#C4553F", 0.5f)
        assertNotNull(c1)
        assertNotNull(c2)
        assertEquals(1, HorizonPackRenderCache.cachedRgbCount())
        assertEquals(c1!!.red, c2!!.red, 0.005f)
        assertEquals(Color(0xFFC4553FL).green, c1.green, 0.005f)
        // Compose packs Color channels to 8-bit sRGB (128/255 ≈ 0.50196f).
        assertEquals(0.5f, c2.alpha, 0.005f)

        val grad =
            HorizonPackGradient(
                isRadial = false,
                x0 = 0f,
                y0 = 0f,
                x1 = 0f,
                y1 = 100f,
                radius = 0f,
                stops =
                    listOf(
                        HorizonPackGradStop(1f, "#1A1A2E", 1f),
                        HorizonPackGradStop(0f, "#FFF6E4", 0.8f),
                    ),
            )
        val s1 = HorizonPackRenderCache.getOrParseGradientStops(grad)
        val s2 = HorizonPackRenderCache.getOrParseGradientStops(grad)
        assertNotNull(s1)
        assertSame(s1, s2)
        assertEquals(0f, s1!!.stops[0].offset, 0.0001f)
        assertEquals(1f, s1.stops[1].offset, 0.0001f)
        assertEquals(1, HorizonPackRenderCache.cachedGradientCount())
    }

    @Test
    fun backdropCacheKeyIgnoresSmallSubMinuteTicksAndInvalidatesOnVisualChanges() {
        val baseInput =
            HorizonBackdropCacheInput(
                widthPx = 1080f,
                heightPx = 420f,
                localMinuteOfDay = 540,
                placeIds = listOf("us/nyc/brooklyn/williamsburg"),
                selfBuildingId = "brownstone_home",
                peerBuildingIds = mapOf("p1" to "cafe_corner"),
                foregroundBuildingIds = listOf("brownstone_home", "cafe_corner"),
                expandFraction = 0.0f,
                darkTheme = false,
                aloneTimeActive = false,
                panOffsetPx = 0f,
                activeStudioScene = true,
                activeRitualWindow = false,
                hasTimezoneStops = false,
            )
        val base = HorizonBackdropCacheKey.from(baseInput)
        val sameBucket = HorizonBackdropCacheKey.from(baseInput.copy(localMinuteOfDay = 541))
        assertEquals(base, sameBucket)

        val differentTheme = sameBucket.copy(darkTheme = true)
        val differentPan = sameBucket.copy(panBucketPx = 12)
        val differentAlone = sameBucket.copy(aloneTimeActive = true)
        val differentMinuteBucket = sameBucket.copy(minuteBucket = base.minuteBucket + 1)
        assertNotEquals(base, differentTheme)
        assertNotEquals(base, differentPan)
        assertNotEquals(base, differentAlone)
        assertNotEquals(base, differentMinuteBucket)
    }

    @Test
    fun backdropCacheKeySanitizesNaNAndInfinity() {
        val key =
            HorizonBackdropCacheKey.from(
                HorizonBackdropCacheInput(
                    widthPx = Float.NaN,
                    heightPx = Float.POSITIVE_INFINITY,
                    localMinuteOfDay = -30,
                    placeIds = emptyList(),
                    selfBuildingId = null,
                    peerBuildingIds = emptyMap(),
                    foregroundBuildingIds = emptyList(),
                    expandFraction = Float.NaN,
                    darkTheme = false,
                    aloneTimeActive = false,
                    panOffsetPx = Float.NEGATIVE_INFINITY,
                    activeStudioScene = false,
                    activeRitualWindow = false,
                    hasTimezoneStops = false,
                )
            )
        assertEquals(1, key.widthPx)
        assertEquals(1, key.heightPx)
        assertEquals(0, key.expandBucket)
        assertEquals(0, key.panBucketPx)
        assertTrue(key.minuteBucket in 0 until 720)
    }

    @Test
    fun mirrorSceneCacheReusesCompiledScenes() {
        co.fallsoft.vipi.mirror.MirrorRenderCache.clearForTests()
        val ensemble = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(0)
        val identity =
            co.fallsoft.vipi.mirror.MirrorIdentityDescriptor(
                revision = 1L,
                speciesId = ensemble.speciesId,
                parts = ensemble.parts,
            )
        val clips = listOf(co.fallsoft.vipi.mirror.MirrorActiveClipInstance(clipId = "idle_alive"))
        val s1 =
            co.fallsoft.vipi.mirror.MirrorRenderCache.getOrCompileScene(
                identity = identity,
                appearance = co.fallsoft.vipi.mirror.MirrorAppearance.LIGHT,
                activeClips = clips,
                quantizedMs = 0L,
                reduceMotion = false,
            )
        val s2 =
            co.fallsoft.vipi.mirror.MirrorRenderCache.getOrCompileScene(
                identity = identity,
                appearance = co.fallsoft.vipi.mirror.MirrorAppearance.LIGHT,
                activeClips = clips,
                quantizedMs = 0L,
                reduceMotion = false,
            )
        assertSame(s1, s2)
        assertEquals(1L, co.fallsoft.vipi.mirror.MirrorRenderCache.sceneCacheMisses)
        assertEquals(1L, co.fallsoft.vipi.mirror.MirrorRenderCache.sceneCacheHits)
        assertEquals(1, co.fallsoft.vipi.mirror.MirrorRenderCache.cachedSceneCount())
    }

    @Test
    fun buildingSpriteCacheRejectsNonFiniteAndNonPositiveWidths() {
        HorizonPackRenderCache.clearForTests()
        val building = HorizonBuildingPackCodec.BUILDINGS_PACK_V1.buildings.first()
        val density = androidx.compose.ui.unit.Density(2f)
        for (badWidth in
            listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0f, -12f)) {
            val sprite =
                HorizonPackRenderCache.getOrRenderBuildingSprite(
                    building = building,
                    targetWidthPx = badWidth,
                    nightGlow = 0.5f,
                    opacity = 1f,
                    density = density,
                )
            assertEquals(null, sprite)
        }
        assertEquals(0, HorizonPackRenderCache.cachedBuildingSpriteCount())
    }

    @Test
    fun animationPolicyPausesOnlyWhenBackgroundReducedOrRestingCompact() {
        assertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = false,
                reduceMotion = false,
                isInteracting = true,
                expandFraction = 1f,
            )
        )
        assertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = true,
                isInteracting = true,
                expandFraction = 1f,
            )
        )
        assertTrue(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = false,
                isInteracting = false,
                expandFraction = 0f,
            )
        )
        assertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = false,
                isInteracting = true,
                expandFraction = 0f,
            )
        )
        assertFalse(
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = true,
                reduceMotion = false,
                isInteracting = false,
                expandFraction = 0.6f,
            )
        )
    }

    @Test
    fun conversationWaterScenePausesOnListSurfaceCalmWatermarkAndRestingChats() {
        // Resting Floor 0 inbox / Archived Chats (listSurface = true) MUST pause at 0 FPS.
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = true,
                calmWatermark = false,
                animateMotion = true,
            )
        )
        // Onboarding calm watermark MUST pause at 0 FPS.
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = false,
                calmWatermark = true,
                animateMotion = true,
            )
        )
        // Default resting 1:1/group chat (animateMotion = false) MUST pause at 0 FPS.
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = false,
                calmWatermark = false,
                animateMotion = false,
            )
        )
        // Background, disabled pref, reduced motion, or high contrast MUST pause.
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = false,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = false,
                calmWatermark = false,
                animateMotion = true,
            )
        )
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = false,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = false,
                calmWatermark = false,
                animateMotion = true,
            )
        )
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = false,
                plainBackground = false,
                listSurface = false,
                calmWatermark = false,
                animateMotion = true,
            )
        )
        assertFalse(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = true,
                listSurface = false,
                calmWatermark = false,
                animateMotion = true,
            )
        )
        // Explicit opt-in on active non-list, non-watermark surface animates.
        assertTrue(
            ConversationWaterAnimationPolicy.shouldAnimate(
                foreground = true,
                motionEnabled = true,
                systemMotionAllowed = true,
                plainBackground = false,
                listSurface = false,
                calmWatermark = false,
                animateMotion = true,
            )
        )
    }
}
