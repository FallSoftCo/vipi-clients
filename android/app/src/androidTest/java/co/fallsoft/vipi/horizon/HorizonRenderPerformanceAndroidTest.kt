package co.fallsoft.vipi.horizon

import androidx.test.ext.junit.runners.AndroidJUnit4
import co.fallsoft.vipi.mirror.MirrorFillRule
import co.fallsoft.vipi.mirror.MirrorPathCommand
import co.fallsoft.vipi.mirror.MirrorRenderCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HorizonRenderPerformanceAndroidTest {
    @Test
    fun svgPathCacheHitsOnRepeatCallsAndMatchesUncachedBounds() {
        HorizonPackRenderCache.clearForTests()
        val d = "M0,0 L40,0 Q55,10 55,25 C55,40 35,50 20,50 H5 V10 Z"
        val first = parseSvgPath(d)
        assertEquals(0L, HorizonPackRenderCache.pathCacheHits)
        assertEquals(1L, HorizonPackRenderCache.pathCacheMisses)

        val second = parseSvgPath(d)
        assertSame(first, second)
        assertEquals(1L, HorizonPackRenderCache.pathCacheHits)
        assertEquals(1L, HorizonPackRenderCache.pathCacheMisses)
        assertEquals(1, HorizonPackRenderCache.cachedPathCount())

        val uncached = parseSvgPathUncached(d)
        assertEquals(uncached.getBounds(), first.getBounds())
    }

    @Test
    fun mirrorRenderCacheHitsForIdenticalCommands() {
        MirrorRenderCache.clearForTests()
        val cmds =
            listOf(
                MirrorPathCommand.MoveTo(10.0, 10.0),
                MirrorPathCommand.LineTo(60.0, 10.0),
                MirrorPathCommand.LineTo(60.0, 60.0),
                MirrorPathCommand.Close,
            )
        val p1 = MirrorRenderCache.getOrBuildPath(cmds, MirrorFillRule.NONZERO)
        val p2 = MirrorRenderCache.getOrBuildPath(cmds, MirrorFillRule.NONZERO)
        assertSame(p1, p2)
        assertEquals(1L, MirrorRenderCache.pathCacheMisses)
        assertEquals(1L, MirrorRenderCache.pathCacheHits)
        assertTrue(MirrorRenderCache.cachedPathCount() == 1)
    }
}
