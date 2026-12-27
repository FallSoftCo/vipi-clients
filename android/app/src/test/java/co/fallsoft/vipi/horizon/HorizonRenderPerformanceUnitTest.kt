package co.fallsoft.vipi.horizon

import androidx.compose.ui.graphics.Color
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
}
