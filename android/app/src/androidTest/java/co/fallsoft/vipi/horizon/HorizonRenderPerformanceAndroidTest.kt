package co.fallsoft.vipi.horizon

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import co.fallsoft.vipi.mirror.MirrorFillRule
import co.fallsoft.vipi.mirror.MirrorPathCommand
import co.fallsoft.vipi.mirror.MirrorRenderCache
import kotlin.math.abs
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

    @Test
    fun downsampledPanoramaRitualVignetteHasNoClipSeamAndCoversFullWidth() {
        val stripW = HorizonBackdropCacheKey.MAX_PANORAMA_STRIP_PX
        val logicalW = 6000f
        val stripH = 240
        val density = Density(2f)
        val stripScaleX = HorizonBackdropCacheKey.panoramaScaleX(logicalW, stripW)
        val baseLayout =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = 390f,
                    viewportHeightPt = 120f,
                    expandFraction = 0.85f,
                    localMinuteOfDay = 17 * 60 + 30,
                    isRtl = false,
                    darkTheme = false,
                    reduceMotion = true,
                    aloneTimeActive = true,
                    activeRitualWindow = true,
                    compactedRiver = false,
                    peers = emptyList(),
                    broadcastItems = emptyList(),
                    heldAlertCount = 0,
                    commuteDelayMinutes = 0,
                    activeParcel = null,
                )
            )
        val sampleY =
            (HorizonArchitectureCatalog.promenadeMetrics(
                        baseLayout.canvasHeightPt,
                        baseLayout.expandFraction,
                    )
                    .groundYPt * density.density)
                .toInt()
                .coerceIn(0, stripH - 1)
        val dummyGrain =
            ShaderBrush(ImageShader(ImageBitmap(4, 4), TileMode.Repeated, TileMode.Repeated))

        fun renderWithVignette(alpha: Float): Bitmap {
            val bitmap = Bitmap.createBitmap(stripW, stripH, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(bitmap)
            val layout =
                baseLayout.copy(
                    skyWash =
                        baseLayout.skyWash.copy(
                            zenithArgb = 0xFF101018L,
                            upperMidArgb = 0xFF101018L,
                            lowerMidArgb = 0xFF101018L,
                            horizonGlowArgb = 0xFF101018L,
                            foregroundMeadowArgb = 0xFF101018L,
                            lampHaloArgb = 0xFFFFE599L,
                            ritualVignetteAlpha = alpha,
                        )
                )
            CanvasDrawScope().draw(
                density = density,
                layoutDirection = LayoutDirection.Ltr,
                canvas = ComposeCanvas(canvas),
                size = Size(stripW.toFloat(), stripH.toFloat()),
            ) {
                withTransform({ scale(scaleX = stripScaleX, scaleY = 1f, pivot = Offset.Zero) }) {
                    drawWatercolorAtmosphereAndHillsStatic(
                        layout = layout,
                        grainBrush = dummyGrain,
                        skyShaderBrush = null,
                        includeProceduralHills = false,
                        includePaperGrain = false,
                        skipSkyBaseWash = false,
                        logicalWidthPx = logicalW,
                    )
                }
            }
            return bitmap
        }

        val withVignette = renderWithVignette(0.32f)
        val withoutVignette = renderWithVignette(0f)
        fun vignetteRedDelta(x: Int): Float =
            Color(withVignette.getPixel(x, sampleY)).red -
                Color(withoutVignette.getPixel(x, sampleY)).red

        try {
            val centerDelta = vignetteRedDelta(stripW / 2)
            val leftSymDelta = vignetteRedDelta(1200)
            val rightSymDelta = vignetteRedDelta(2896)
            val beforeOldClip = vignetteRedDelta(2786)
            val afterOldClip = vignetteRedDelta(2806)
            val rightEdgeDelta = vignetteRedDelta(stripW - 100)

            assertTrue("Expected visible vignette at center, got $centerDelta", centerDelta > 0.2f)
            assertTrue(
                "Expected vignette past x=4096*stripScaleX at right edge, got $rightEdgeDelta",
                rightEdgeDelta > 0.05f,
            )
            assertTrue(
                "Expected vignette symmetric around logicalW/2 (left=$leftSymDelta right=$rightSymDelta)",
                abs(leftSymDelta - rightSymDelta) < 0.02f,
            )
            assertTrue(
                "Expected no clip seam at x=4096*stripScaleX (before=$beforeOldClip after=$afterOldClip)",
                abs(beforeOldClip - afterOldClip) < 0.02f,
            )
        } finally {
            withVignette.recycle()
            withoutVignette.recycle()
        }
    }
}
