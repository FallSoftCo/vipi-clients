package co.fallsoft.vipi.horizon

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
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

    @Test
    fun downsampledPanoramaGroundAndSkyCoverFullLogicalWidth() {
        val stripW = HorizonBackdropCacheKey.MAX_PANORAMA_STRIP_PX
        val logicalW = 6000f
        val stripH = 240
        val stripScaleX = HorizonBackdropCacheKey.panoramaScaleX(logicalW, stripW)
        val place =
            HorizonFlattenedWorldPainter.resolveGeoBiomeFallback("us/nyc/brooklyn/williamsburg")!!
        val bitmap = Bitmap.createBitmap(stripW, stripH, Bitmap.Config.ARGB_8888)
        val canvas = AndroidCanvas(bitmap)
        val drawScope = CanvasDrawScope()
        drawScope.draw(
            density = Density(2f),
            layoutDirection = LayoutDirection.Ltr,
            canvas = ComposeCanvas(canvas),
            size = Size(stripW.toFloat(), stripH.toFloat()),
        ) {
            withTransform({ scale(scaleX = stripScaleX, scaleY = 1f, pivot = Offset.Zero) }) {
                with(HorizonFlattenedWorldPainter) {
                    drawBlendedGroundPlane(
                        zones = listOf(HorizonBiomeBlendZone(0.5f, place)),
                        groundY = 120f,
                        logicalWidthPx = logicalW,
                    )
                }
            }
        }
        // Without logicalWidthPx, pixels beyond stripW * stripScaleX (~2796) would remain
        // transparent.
        val rightEdgePixel = Color(bitmap.getPixel(stripW - 8, 180))
        val midStripPixel = Color(bitmap.getPixel(stripW / 2, 180))
        assertTrue(
            "Expected opaque ground at right edge of downsampled strip",
            rightEdgePixel.alpha > 0.99f,
        )
        assertTrue("Expected opaque ground at mid strip", midStripPixel.alpha > 0.99f)
        bitmap.recycle()
    }
}
