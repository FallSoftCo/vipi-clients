package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonStructureId
import co.fallsoft.vipi.horizon.PromenadeFriendArchetype
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.QuadCurve2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 2+ High-DPI v3 Studio Proof Renderer with ZERO missing glyph boxes (all UI glyphs
 * vector-drawn!), sun-aware Broadcast positioning, rich botanical watercolor sprigs, miniature
 * Horizon strip in "Me", AND Warm Espresso Midnight "Me" editorial showcase!
 */
class HorizonV3StudioProofRenderer {

    private val outputDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")

    @Test
    fun renderV3StudioProofs() {
        if (!outputDir.exists()) return
        val unfoldFile = File(outputDir, "horizon_v32_streetscape_unfold_proof.png")
        val galleryFile = File(outputDir, "horizon_v32_buildings_closeup_sheet.png")
        val floor1File = File(outputDir, "floor_minus1_v3_editorial_proof.png")

        renderStreetscapeUnfoldSheet(unfoldFile)
        renderBuildingsCloseupSheet(galleryFile)
        renderFloorMinus1EditorialSheet(floor1File)

        assertTrue(unfoldFile.isFile && unfoldFile.length() > 80_000L)
        assertTrue(galleryFile.isFile && galleryFile.length() > 80_000L)
        assertTrue(floor1File.isFile && floor1File.length() > 80_000L)
    }

    private fun newCanvas(w: Int, h: Int): Pair<BufferedImage, Graphics2D> {
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(
            RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB,
        )
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        return img to g
    }

    private fun serif(style: Int, size: Int) = Font("Noto Serif Display", style, size)

    private fun bodySerif(style: Int, size: Int) = Font("P052", style, size)

    private fun sans(style: Int, size: Int) = Font("Lato", style, size)

    // Crisp vector UI icons (ZERO font tofu boxes!)
    private fun drawAtlasGridIcon(g: Graphics2D, x: Double, y: Double, s: Double, col: Color) {
        val prev = g.stroke
        g.color = col
        g.stroke = BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val r = RoundRectangle2D.Double(x, y, s, s, s * 0.22, s * 0.22)
        g.draw(r)
        g.draw(Line2D.Double(x + s * 0.5, y + 1, x + s * 0.5, y + s - 1))
        g.draw(Line2D.Double(x + 1, y + s * 0.5, x + s - 1, y + s * 0.5))
        g.stroke = prev
    }

    private fun drawSearchIcon(g: Graphics2D, x: Double, y: Double, s: Double, col: Color) {
        val prev = g.stroke
        g.color = col
        g.stroke = BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(Ellipse2D.Double(x, y, s * 0.72, s * 0.72))
        g.draw(Line2D.Double(x + s * 0.62, y + s * 0.62, x + s * 0.96, y + s * 0.96))
        g.stroke = prev
    }

    private fun drawMiniMoonIcon(g: Graphics2D, cx: Double, cy: Double, r: Double, col: Color) {
        val m = Area(Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2))
        m.subtract(
            Area(
                Ellipse2D.Double(
                    cx + r * 0.34 - r * 0.78,
                    cy - r * 0.16 - r * 0.78,
                    r * 1.56,
                    r * 1.56,
                )
            )
        )
        g.color = col
        g.fill(m)
    }

    private fun drawCheckIcon(g: Graphics2D, x: Double, y: Double, s: Double, col: Color) {
        val prev = g.stroke
        g.color = col
        g.stroke = BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(Line2D.Double(x, y + s * 0.52, x + s * 0.34, y + s * 0.86))
        g.draw(Line2D.Double(x + s * 0.34, y + s * 0.86, x + s * 0.96, y + s * 0.14))
        g.stroke = prev
    }

    private fun drawUpArrowIcon(g: Graphics2D, x: Double, y: Double, s: Double, col: Color) {
        val prev = g.stroke
        g.color = col
        g.stroke = BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(Line2D.Double(x + s * 0.5, y + s * 0.9, x + s * 0.5, y + s * 0.12))
        g.draw(Line2D.Double(x + s * 0.18, y + s * 0.42, x + s * 0.5, y + s * 0.12))
        g.draw(Line2D.Double(x + s * 0.82, y + s * 0.42, x + s * 0.5, y + s * 0.12))
        g.stroke = prev
    }

    // -------------------------------------------------------------------------
    // SHEET 1: 3×3 STREETSCAPE & UNFOLD PROOF
    // -------------------------------------------------------------------------
    private fun renderStreetscapeUnfoldSheet(out: File) {
        val W = 3000
        val H = 2780
        val (img, g) = newCanvas(W, H)
        g.color = Color(0xFFF9F4EC.toInt())
        g.fillRect(0, 0, W, H)
        HorizonV3ScenePainter.drawPaperGrain(
            g,
            0.0,
            0.0,
            W.toDouble(),
            H.toDouble(),
            Color(0xFF3E2B2A.toInt()),
            0.022f,
        )

        g.color = Color(0xFF24181A.toInt())
        g.font = serif(Font.BOLD, 48)
        g.drawString("Living Horizon", 78, 106)
        g.color = Color(0xFF6A5854.toInt())
        g.font = sans(Font.PLAIN, 19)
        g.drawString(
            "Low sight-line town unfolding from resting band (0.0) to full vista (1.0)",
            78,
            142,
        )

        val phases =
            listOf(
                Triple(
                    HorizonSkyPhase.DAWN,
                    "Dawn · 06:20",
                    "Lavender-peach morning mist & pale stars",
                ),
                Triple(
                    HorizonSkyPhase.GOLDEN_HOUR,
                    "Golden Hour · 17:40",
                    "Honey sun corona, warm roofs & amber spill",
                ),
                Triple(
                    HorizonSkyPhase.TWILIGHT,
                    "Starry Night · 22:15",
                    "Indigo Milky Way, shooting star & fireflies",
                ),
            )
        val rows =
            listOf(
                Triple(0.0f, 340.0, "Resting band · 0.0"),
                Triple(0.5f, 520.0, "Mid-unfold · 0.5"),
                Triple(1.0f, 800.0, "Full vista · 1.0"),
            )

        val colW = 900.0
        val colGap = 72.0
        val startX = 78.0
        var curY = 194.0

        for ((colIdx, ph) in phases.withIndex()) {
            val cx = startX + colIdx * (colW + colGap)
            g.color = Color(0xFF2B1D20.toInt())
            g.font = serif(Font.BOLD, 24)
            g.drawString(ph.second, cx.toInt(), (curY + 26).toInt())
            g.color = Color(0xFF75625E.toInt())
            g.font = sans(Font.PLAIN, 15)
            g.drawString(ph.third, cx.toInt(), (curY + 48).toInt())
        }
        curY += 66.0

        for ((expand, rowH, rowLabel) in rows) {
            g.color = Color(0xFF6E5A54.toInt())
            g.font = serif(Font.ITALIC, 18)
            g.drawString(rowLabel, startX.toInt(), (curY + 14).toInt())
            g.color = HorizonV3ScenePainter.alpha(Color(0xFF3E2B2A.toInt()), 0.14f)
            g.stroke = BasicStroke(0.9f)
            g.draw(Line2D.Double(startX + 180, curY + 9, W - 78.0, curY + 9))
            curY += 26.0

            for ((colIdx, ph) in phases.withIndex()) {
                val px = startX + colIdx * (colW + colGap)
                renderTownViewport(g, px, curY, colW, rowH, ph.first, expand)
            }
            curY += rowH + 34.0
        }

        // Zoomed street-level composite showcase: real Mirror v3 full-body characters + Horizon
        // v3.2 architecture
        g.color = Color(0xFF6E5A54.toInt())
        g.font = serif(Font.ITALIC, 18)
        g.drawString(
            "Street-level composite · Mirror v3.1 full-body packs",
            startX.toInt(),
            (curY + 14).toInt(),
        )
        g.color = HorizonV3ScenePainter.alpha(Color(0xFF3E2B2A.toInt()), 0.14f)
        g.stroke = BasicStroke(0.9f)
        g.draw(Line2D.Double(startX + 430, curY + 9, W - 78.0, curY + 9))
        curY += 26.0
        renderZoomedCompositeStrip(g, startX, curY, W - startX * 2, 520.0)

        g.dispose()
        ImageIO.write(img, "png", out)
    }

    private fun renderZoomedCompositeStrip(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
    ) {
        val halfW = (w - 36.0) * 0.5
        val panels =
            listOf(
                Triple(x, HorizonSkyPhase.GOLDEN_HOUR, "Golden Hour · sunlit front & rim"),
                Triple(
                    x + halfW + 36.0,
                    HorizonSkyPhase.TWILIGHT,
                    "Starry Night · chochin & amber rim",
                ),
            )
        for ((px, phase, _) in panels) {
            val pal = HorizonV3ScenePainter.paletteFor(phase)
            val prevClip = g.clip
            val frame = RoundRectangle2D.Double(px, y, halfW, h, 24.0, 24.0)
            g.color = HorizonV3ScenePainter.alpha(Color(0xFF28191B.toInt()), 0.14f)
            g.fill(RoundRectangle2D.Double(px + 2, y + 8, halfW, h, 24.0, 24.0))
            g.clip(frame)
            val groundY = y + h * 0.78
            HorizonV3ScenePainter.drawSkyPlane(g, px, y, halfW, h, pal, 0.85f)
            HorizonV3ScenePainter.drawDistantSkylinePlane(g, px, y, halfW, h, groundY, pal, 0.85f)
            HorizonV3ScenePainter.drawMidgroundStreetInfill(g, px, halfW, groundY, pal, 0.85f)
            val streetLine =
                listOf(
                    Triple(HorizonStructureId.CAFE_BAKERY, 0.16, 1.00),
                    Triple(HorizonStructureId.OFFICE, 0.39, 0.96),
                    Triple(HorizonStructureId.MARKET_BAZAAR, 0.61, 1.02),
                    Triple(HorizonStructureId.LIBRARY, 0.87, 0.98),
                )
            for ((id, frac, sc) in streetLine) {
                HorizonV3StructuresPainter.drawStructure(
                    g,
                    id,
                    px + halfW * frac,
                    groundY,
                    290.0 * sc,
                    255.0 * sc,
                    pal,
                )
            }
            val lamps = listOf(0.06, 0.28, 0.51, 0.75, 0.95)
            HorizonV3ScenePainter.drawStreetLampsAndFestoonLights(
                g,
                px,
                halfW,
                groundY,
                pal,
                0.85f,
                lamps,
            )
            HorizonV3ScenePainter.drawCobblestonePromenade(
                g,
                px,
                y,
                halfW,
                h,
                groundY,
                pal,
                0.85f,
                lamps,
                listOf(0.16, 0.39, 0.63, 0.87),
            )
            val cast =
                listOf(
                    Triple("red_fox", "sip_coffee", 0.15 to true),
                    Triple("grizzly_bear", "listening_music", 0.36 to false),
                    Triple("tuxedo_cat", "reading_book", 0.56 to true),
                    Triple("barn_owl", if (pal.isNight) "stargaze" else "wave_hi", 0.77 to false),
                    Triple("red_panda", "walking_stroll", 0.90 to false),
                )
            val names = listOf("Maya", "Kenji", "Sofia", "Amir", "Hana")
            cast.forEachIndexed { idx, (sp, act, posDir) ->
                HorizonV3MirrorComposite.drawMirrorPromenadeFriend(
                    g,
                    speciesId = sp,
                    activityClipId = act,
                    cx = px + halfW * posDir.first,
                    footY = groundY + 34.0 + (idx % 2) * 8.0,
                    charHeightPx = 138.0,
                    facingRight = posDir.second,
                    timeMs = 275L + idx * 140L,
                    label = names[idx],
                    pal = pal,
                    nightLantern = idx % 2 == 0,
                )
            }
            HorizonV3ScenePainter.drawPaperGrain(
                g,
                px,
                y,
                halfW,
                h,
                pal.ink,
                if (pal.isNight) 0.032f else 0.024f,
            )
            g.clip = prevClip
            g.color = HorizonV3ScenePainter.alpha(Color(0xFF3E292B.toInt()), 0.22f)
            g.stroke = BasicStroke(1.4f)
            g.draw(frame)
        }
    }

    private fun renderTownViewport(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        phase: HorizonSkyPhase,
        expand: Float,
    ) {
        val pal = HorizonV3ScenePainter.paletteFor(phase)
        val prevClip = g.clip
        val frameShape = RoundRectangle2D.Double(x, y, w, h, 26.0, 26.0)
        g.color = HorizonV3ScenePainter.alpha(Color(0xFF28191B.toInt()), 0.14f)
        g.fill(RoundRectangle2D.Double(x + 2, y + 8, w, h, 26.0, 26.0))
        g.clip(frameShape)

        val viewportSceneH = if (expand == 0.0f) h * 0.64 else h
        val groundY =
            when {
                expand == 0.0f -> y + viewportSceneH * 0.80
                expand < 0.75f -> y + viewportSceneH * 0.72
                else -> y + viewportSceneH * 0.64
            }

        HorizonV3ScenePainter.drawSkyPlane(g, x, y, w, viewportSceneH, pal, expand)
        HorizonV3ScenePainter.drawDistantSkylinePlane(
            g,
            x,
            y,
            w,
            viewportSceneH,
            groundY,
            pal,
            expand,
        )
        HorizonV3ScenePainter.drawMidgroundStreetInfill(g, x, w, groundY, pal, expand)

        val streetLine =
            listOf(
                Triple(HorizonStructureId.CAFE_BAKERY, 0.14, 1.00),
                Triple(HorizonStructureId.HOME, 0.34, 0.96),
                Triple(HorizonStructureId.PARK, 0.52, 0.98),
                Triple(HorizonStructureId.LIBRARY, 0.70, 1.04),
                Triple(HorizonStructureId.TRAIN_SUBWAY, 0.88, 0.96),
            )
        val baseBldgW = (118.0 + 42.0 * expand) * (w / 900.0) * 1.48
        val baseBldgH = (96.0 + 46.0 * expand) * (w / 900.0) * 1.48
        val glowFracs = mutableListOf<Double>()
        for ((id, frac, scaleMul) in streetLine) {
            glowFracs += frac
            HorizonV3StructuresPainter.drawStructure(
                g,
                id,
                x + w * frac,
                groundY,
                baseBldgW * scaleMul,
                baseBldgH * scaleMul,
                pal,
            )
        }

        val lampFracs = listOf(0.05, 0.25, 0.44, 0.62, 0.80, 0.96)
        HorizonV3ScenePainter.drawStreetLampsAndFestoonLights(
            g,
            x,
            w,
            groundY,
            pal,
            expand,
            lampFracs,
        )
        HorizonV3ScenePainter.drawCobblestonePromenade(
            g,
            x,
            y,
            w,
            viewportSceneH,
            groundY,
            pal,
            expand,
            lampFracs,
            glowFracs,
        )

        val charH = (52.0 + 36.0 * expand) * (w / 900.0) * 1.18
        val walkY = groundY + (16.0 + 22.0 * expand) * (w / 900.0)
        val cast =
            listOf(
                Triple("red_fox", "sip_coffee", 0.19),
                Triple("grizzly_bear", "listening_music", 0.40),
                Triple("tuxedo_cat", "reading_book", 0.59),
                Triple("barn_owl", if (pal.isNight) "stargaze" else "wave_hi", 0.78),
            )
        val names = listOf("Maya", "Kenji", "Sofia", "Amir")
        val dirs = listOf(true, false, true, false)
        cast.forEachIndexed { idx, (speciesId, actClip, fx) ->
            HorizonV3MirrorComposite.drawMirrorPromenadeFriend(
                g,
                speciesId = speciesId,
                activityClipId = actClip,
                cx = x + w * fx,
                footY = walkY,
                charHeightPx = charH,
                facingRight = dirs[idx],
                timeMs = 275L + idx * 160L,
                label = if (expand >= 0.45f) names[idx] else null,
                pal = pal,
                nightLantern = idx == 0 || idx == 3,
            )
        }

        HorizonV3ScenePainter.drawPaperGrain(
            g,
            x,
            y,
            w,
            viewportSceneH,
            pal.ink,
            if (pal.isNight) 0.032f else 0.028f,
        )

        // Spatially distributed, horizontally scrollable floating Broadcast postcards inside the
        // sky!
        if (expand >= 0.45f) {
            drawSpatialBroadcastSkyStrip(
                g,
                x,
                y + (if (expand < 0.75f) 18.0 else 30.0),
                w,
                expand,
                pal.isNight,
                phase,
            )
        }

        if (expand >= 0.45f) {
            val curbY = (groundY + (22.0 + 50.0 * expand) * (w / 560.0)).coerceAtMost(y + h)
            drawHeldEnvelopePebble(g, x + 36.0, curbY + 14.0, 52.0, 36.0, "×2", pal.isNight)
        }

        if (expand >= 0.9f) {
            drawParcelTerraceCard(g, x + w * 0.5 - 180.0, y + h - 86.0, 360.0, 62.0, pal.isNight)
        }

        if (expand == 0.0f) {
            val listTop = y + viewportSceneH
            g.color = Color(0xFFFAF6F0.toInt())
            g.fillRect(x.toInt(), listTop.toInt(), w.toInt(), (y + h - listTop).toInt())
            g.paint =
                LinearGradientPaint(
                    x.toFloat(),
                    listTop.toFloat(),
                    x.toFloat(),
                    (listTop + 14).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(
                        HorizonV3ScenePainter.alpha(Color(0xFF3E242D.toInt()), 0.14f),
                        HorizonV3ScenePainter.alpha(Color(0xFFFAF6F0.toInt()), 0f),
                    ),
                )
            g.fillRect(x.toInt(), listTop.toInt(), w.toInt(), 14)
            val rows =
                listOf(
                    Triple("ML", "Maya Lin", "Bonjour ! Coffee walk at 9?"),
                    Triple("KS", "Kenji Sato", "Voice note · 0:14 · Offline caption"),
                    Triple("SA", "Sofia Alvarez", "¡Nos vemos en el parque esta tarde!"),
                )
            rows.forEachIndexed { idx, (mono, name, preview) ->
                val ry = listTop + 12.0 + idx * 36.0
                val avColors =
                    listOf(
                        Color(0xFFEAC1B6.toInt()),
                        Color(0xFFC5DAC8.toInt()),
                        Color(0xFFF3DDA8.toInt()),
                    )
                g.color = avColors[idx]
                g.fill(Ellipse2D.Double(x + 22, ry, 26.0, 26.0))
                g.color = Color(0xFF3D282C.toInt())
                g.font = sans(Font.BOLD, 10)
                g.drawString(mono, (x + 28).toInt(), (ry + 17).toInt())
                g.font = sans(Font.BOLD, 13)
                g.drawString(name, (x + 60).toInt(), (ry + 12).toInt())
                g.color = Color(0xFF7A6864.toInt())
                g.font = sans(Font.PLAIN, 12)
                g.drawString(preview, (x + 60).toInt(), (ry + 26).toInt())
                g.color = HorizonV3ScenePainter.alpha(Color(0xFF3D282C.toInt()), 0.08f)
                g.draw(Line2D.Double(x + 60, ry + 32, x + w - 22, ry + 32))
            }
        }

        g.clip = prevClip
        g.color = HorizonV3ScenePainter.alpha(Color(0xFF3E292B.toInt()), 0.22f)
        g.stroke = BasicStroke(1.5f)
        g.draw(frameShape)
    }

    /**
     * Horizontally scrollable floating postcard vignettes distributed spatially across the Horizon
     * sky.
     */
    private fun drawSpatialBroadcastSkyStrip(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        expand: Float,
        isNight: Boolean,
        phase: HorizonSkyPhase,
    ) {
        val cardW = 246.0
        val cardH = if (expand < 0.75f) 58.0 else 64.0
        val gap = 28.0
        val items =
            listOf(
                Triple("LH", "Layla · River coffee walk?", Color(0xFFDFB8BD.toInt())) to 0.0,
                Triple("NR", "Noor · Sunset sketch at park", Color(0xFFC2D4C0.toInt())) to 14.0,
                Triple("OZ", "Omar · Kyoto playlist live", Color(0xFFEED3A2.toInt())) to 2.0,
                Triple("ML", "Maya · Fresh croissants out", Color(0xFFD0C4DE.toInt())) to 12.0,
            )
        val startX = x + 30.0
        val sunX = x + w * (0.08 + 0.84 * HorizonV3ScenePainter.lampFracFor(phase))
        items.forEachIndexed { idx, (triple, staggerY) ->
            val (mono, quote, avCol) = triple
            val cx = startX + idx * (cardW + gap)
            if (cx > x + w - 12.0) return@forEachIndexed
            val baseCy = y + staggerY
            val distSun = kotlin.math.abs((cx + cardW * 0.5) - sunX)
            val adjY = if (expand >= 0.9f && distSun < 110.0) baseCy + 10.0 else baseCy

            val bg = if (isNight) Color(0xFF282038.toInt()) else Color(0xFFFFFCF6.toInt())
            val ink = if (isNight) Color(0xFFF6EBE0.toInt()) else Color(0xFF342228.toInt())
            val sub = if (isNight) Color(0xFFD2C3CC.toInt()) else Color(0xFF6B5854.toInt())

            // Whisper-light cloud-tinted sky note: no hard border, no drop-shadow card, no helper
            // chrome
            g.color = HorizonV3ScenePainter.alpha(bg, if (isNight) 0.72f else 0.78f)
            g.fill(RoundRectangle2D.Double(cx, adjY, cardW, cardH, cardH, cardH))

            g.color = avCol
            g.fill(Ellipse2D.Double(cx + 12, adjY + (cardH - 28.0) * 0.5, 28.0, 28.0))
            g.color = Color(0xFF342228.toInt())
            g.font = sans(Font.BOLD, 10)
            g.drawString(mono, (cx + 19).toInt(), (adjY + cardH * 0.5 + 3.5).toInt())

            val parts = quote.split(" · ")
            g.color = ink
            g.font = sans(Font.BOLD, 13)
            g.drawString(parts.first(), (cx + 50).toInt(), (adjY + cardH * 0.43).toInt())
            g.color = sub
            g.font = sans(Font.PLAIN, 12)
            g.drawString(parts.last(), (cx + 50).toInt(), (adjY + cardH * 0.73).toInt())

            g.color = HorizonV3ScenePainter.alpha(bg, if (isNight) 0.64f else 0.74f)
            g.fill(Ellipse2D.Double(cx + 26, adjY + cardH + 6, 6.0, 6.0))
            g.fill(Ellipse2D.Double(cx + 32, adjY + cardH + 15, 3.8, 3.8))
        }
    }

    private fun drawHeldEnvelopePebble(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        badge: String,
        isNight: Boolean,
    ) {
        g.color = HorizonV3ScenePainter.alpha(Color.BLACK, 0.20f)
        g.fill(RoundRectangle2D.Double(x + 2, y + 4, w, h, 10.0, 10.0))
        g.color = Color(0xFFFFFBF4.toInt())
        g.fill(RoundRectangle2D.Double(x, y, w, h, 10.0, 10.0))
        g.color = Color(0xFF5A4042.toInt())
        g.stroke = BasicStroke(1.3f)
        g.draw(RoundRectangle2D.Double(x, y, w, h, 10.0, 10.0))
        val flap =
            Path2D.Double().apply {
                moveTo(x + 6, y + 7)
                lineTo(x + w * 0.5, y + h * 0.58)
                lineTo(x + w - 6, y + 7)
            }
        g.draw(flap)
        g.color = Color(0xFFBC4749.toInt())
        g.fill(Ellipse2D.Double(x + w * 0.5 - 6, y + h * 0.58 - 6, 12.0, 12.0))
        g.color = if (isNight) Color(0xFF282035.toInt()) else Color(0xFFFFFCF6.toInt())
        g.fill(RoundRectangle2D.Double(x + w + 6.0, y + h * 0.5 - 10.0, 28.0, 20.0, 20.0, 20.0))
        g.color = if (isNight) Color(0xFFFFF2DE.toInt()) else Color(0xFF3E292B.toInt())
        g.font = sans(Font.BOLD, 11)
        g.drawString(badge, (x + w + 12.5).toInt(), (y + h * 0.5 + 4.0).toInt())
    }

    private fun drawParcelTerraceCard(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        isNight: Boolean,
    ) {
        val py = y + 6.0
        val ph = h - 12.0
        g.color =
            HorizonV3ScenePainter.alpha(
                if (isNight) Color(0xFF2B2234.toInt()) else Color(0xFFFFFCF6.toInt()),
                0.88f,
            )
        g.fill(RoundRectangle2D.Double(x + 14.0, py, w - 28.0, ph, ph, ph))
        g.color = Color(0xFFD99E5C.toInt())
        g.fill(Ellipse2D.Double(x + 26, py + 11, 28.0, 28.0))
        g.color = Color(0xFF3A2322.toInt())
        g.font = serif(Font.BOLD, 14)
        g.drawString("V", (x + 35).toInt(), (py + 30).toInt())
        g.color = if (isNight) Color(0xFFF6EBE0.toInt()) else Color(0xFF2B1C1E.toInt())
        g.font = serif(Font.BOLD, 15)
        g.drawString("Parcel #1 · Voice & Cutouts", (x + 66).toInt(), (py + 30).toInt())
        g.color = Color(0xFFAE3F44.toInt())
        g.font = sans(Font.BOLD, 13)
        g.drawString("Open →", (x + w - 82).toInt(), (py + 30).toInt())
    }

    // -------------------------------------------------------------------------
    // SHEET 2: 2×5 CLOSE-UP ARCHITECTURAL GALLERY
    // -------------------------------------------------------------------------
    private fun renderBuildingsCloseupSheet(out: File) {
        val W = 3000
        val H = 1620
        val (img, g) = newCanvas(W, H)
        g.color = Color(0xFFF8F2E8.toInt())
        g.fillRect(0, 0, W, H)
        HorizonV3ScenePainter.drawPaperGrain(
            g,
            0.0,
            0.0,
            W.toDouble(),
            H.toDouble(),
            Color(0xFF3E2B2A.toInt()),
            0.022f,
        )

        g.color = Color(0xFF24181A.toInt())
        g.font = serif(Font.BOLD, 46)
        g.drawString("VipiTown Architectural Study", 78, 102)
        g.color = Color(0xFF6A5854.toInt())
        g.font = sans(Font.PLAIN, 19)
        g.drawString(
            "Ten lineless two-plane cut-paper structures with twilight window insets",
            78,
            138,
        )

        val items =
            listOf(
                Triple(
                    HorizonStructureId.CAFE_BAKERY,
                    "Parisian Café",
                    "Zinc mansard · dormer · iron balcony",
                ),
                Triple(
                    HorizonStructureId.PARK,
                    "Park Gazebo",
                    "Octagonal eaves · wisteria · organic canopy",
                ),
                Triple(
                    HorizonStructureId.HOME,
                    "Cat-Slide Cottage",
                    "Asymmetric roof · ivy chimney · stone wall",
                ),
                Triple(
                    HorizonStructureId.SLEEPING,
                    "Thatched Retreat",
                    "Eyebrow thatch · Dutch door · fireflies",
                ),
                Triple(
                    HorizonStructureId.LIBRARY,
                    "Rotunda Library",
                    "Clerestory drum · cupola · bookshelves",
                ),
                Triple(
                    HorizonStructureId.OFFICE,
                    "Sawtooth Loft",
                    "3-bay skylights · iron fire escape · ivy",
                ),
                Triple(
                    HorizonStructureId.TRAIN_SUBWAY,
                    "Clocktower Station",
                    "Corbeled tower · iron lattice vault",
                ),
                Triple(
                    HorizonStructureId.MARKET_BAZAAR,
                    "Market & Noren",
                    "Produce crates · kawara · chochin lanterns",
                ),
                Triple(
                    HorizonStructureId.GYM_POOL,
                    "Timber Bathhouse",
                    "Cedar ribs · lap pool · coral umbrella",
                ),
                Triple(
                    HorizonStructureId.AIRPORT,
                    "Gull-Wing Terminal",
                    "V-struts · catwalk cab · beacon glow",
                ),
            )
        val dayPal = HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.DAYLIGHT)
        val nightPal = HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.TWILIGHT)

        val cols = 5
        val cardW = 542.0
        val cardH = 656.0
        val gapX = 33.0
        val gapY = 38.0
        val startX = 78.0
        val startY = 196.0

        items.forEachIndexed { idx, (id, title, subtitle) ->
            val col = idx % cols
            val row = idx / cols
            val cx = startX + col * (cardW + gapX)
            val cy = startY + row * (cardH + gapY)
            g.color = HorizonV3ScenePainter.alpha(Color(0xFF362224.toInt()), 0.08f)
            g.fill(RoundRectangle2D.Double(cx + 2, cy + 7, cardW, cardH, 26.0, 26.0))
            val cardShape = RoundRectangle2D.Double(cx, cy, cardW, cardH, 26.0, 26.0)
            g.color = Color(0xFFFFFCF7.toInt())
            g.fill(cardShape)

            val prev = g.clip
            g.clip(RoundRectangle2D.Double(cx + 12, cy + 12, cardW - 24, cardH - 122, 20.0, 20.0))
            g.paint =
                LinearGradientPaint(
                    cx.toFloat(),
                    (cy + 12).toFloat(),
                    cx.toFloat(),
                    (cy + cardH - 110).toFloat(),
                    floatArrayOf(0f, 0.65f, 1f),
                    arrayOf(
                        Color(0xFFD6E6E6.toInt()),
                        Color(0xFFFDF0D9.toInt()),
                        Color(0xFFE7DACB.toInt()),
                    ),
                )
            g.fillRect(
                (cx + 12).toInt(),
                (cy + 12).toInt(),
                (cardW - 24).toInt(),
                (cardH - 122).toInt(),
            )

            val baseY = cy + cardH - 158.0
            HorizonV3ScenePainter.drawCobblestonePromenade(
                g,
                cx + 12,
                cy + 12,
                cardW - 24,
                cardH - 122,
                baseY,
                dayPal,
                0.45f,
                emptyList(),
                listOf(0.5),
            )
            HorizonV3StructuresPainter.drawStructure(
                g,
                id,
                cx + cardW * 0.5,
                baseY,
                390.0,
                315.0,
                dayPal,
            )

            val inR = 68.0
            val inCx = cx + cardW - 94.0
            val inCy = cy + 94.0
            val insetClip = Ellipse2D.Double(inCx - inR, inCy - inR, inR * 2, inR * 2)
            val prev2 = g.clip
            g.clip(insetClip)
            g.paint =
                LinearGradientPaint(
                    inCx.toFloat(),
                    (inCy - inR).toFloat(),
                    inCx.toFloat(),
                    (inCy + inR).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0xFF171A30.toInt()), Color(0xFF473352.toInt())),
                )
            g.fillRect(
                (inCx - inR).toInt(),
                (inCy - inR).toInt(),
                (inR * 2).toInt(),
                (inR * 2).toInt(),
            )
            g.color = HorizonV3ScenePainter.alpha(Color(0xFFFFF4DC.toInt()), 0.85f)
            g.fill(Ellipse2D.Double(inCx - 38, inCy - 40, 3.0, 3.0))
            g.fill(Ellipse2D.Double(inCx + 28, inCy - 46, 2.6, 2.6))
            g.fill(Ellipse2D.Double(inCx - 12, inCy - 52, 2.2, 2.2))
            HorizonV3StructuresPainter.drawStructure(
                g,
                id,
                inCx,
                inCy + 42.0,
                102.0,
                82.0,
                nightPal,
            )
            g.clip = prev2
            g.color = Color(0xFFFFFCF7.toInt())
            g.stroke = BasicStroke(3.2f)
            g.draw(insetClip)
            g.clip = prev

            g.color = HorizonV3ScenePainter.alpha(Color(0xFF3E292B.toInt()), 0.12f)
            g.stroke = BasicStroke(1.2f)
            g.draw(cardShape)

            g.color = Color(0xFF9C7E74.toInt())
            g.font = sans(Font.BOLD, 12)
            g.drawString(
                String.format("%02d", idx + 1),
                (cx + 24).toInt(),
                (cy + cardH - 72).toInt(),
            )
            g.color = Color(0xFF281A1C.toInt())
            g.font = serif(Font.BOLD, 25)
            g.drawString(title, (cx + 52).toInt(), (cy + cardH - 68).toInt())
            g.color = Color(0xFF6E5B57.toInt())
            g.font = sans(Font.PLAIN, 15)
            g.drawString(subtitle, (cx + 24).toInt(), (cy + cardH - 38).toInt())
        }

        g.dispose()
        ImageIO.write(img, "png", out)
    }

    // -------------------------------------------------------------------------
    // SHEET 3: FLOOR -1 EDITORIAL CRAFT PROOF (ZERO TOFU, LUSH BOTANICALS!)
    // -------------------------------------------------------------------------
    private fun renderFloorMinus1EditorialSheet(out: File) {
        val W = 3000
        val H = 1940
        val (img, g) = newCanvas(W, H)
        g.color = Color(0xFFF6EFE5.toInt())
        g.fillRect(0, 0, W, H)
        HorizonV3ScenePainter.drawPaperGrain(
            g,
            0.0,
            0.0,
            W.toDouble(),
            H.toDouble(),
            Color(0xFF3A2628.toInt()),
            0.025f,
        )

        g.color = Color(0xFF231719.toInt())
        g.font = serif(Font.BOLD, 46)
        g.drawString("“Me”,", 82, 108)
        g.drawString("[", 218, 108)
        drawAtlasGridIcon(g, 240.0, 76.0, 32.0, Color(0xFF231719.toInt()))
        g.drawString("] Capability Atlas & Alone Time", 284, 108)
        g.color = Color(0xFF6E5B57.toInt())
        g.font = sans(Font.PLAIN, 19)
        g.drawString(
            "Editorial typography directly on parchment with botanical washes and moon-phase sanctuary",
            82,
            142,
        )

        val swatches =
            listOf(
                Triple(
                    "Guava Cream",
                    "Warm sunlit paper",
                    listOf(
                        Color(0xFF8C7E9E.toInt()),
                        Color(0xFFF2C2A8.toInt()),
                        Color(0xFFFAF4EC.toInt()),
                    ) to Color(0xFFBC4F52.toInt()),
                ),
                Triple(
                    "Warm Espresso",
                    "Candlelight midnight",
                    listOf(
                        Color(0xFF1A1628.toInt()),
                        Color(0xFF4A3142.toInt()),
                        Color(0xFF211B1B.toInt()),
                    ) to Color(0xFFE09F72.toInt()),
                ),
                Triple(
                    "Cedar Dusk",
                    "Twilight plum slate",
                    listOf(
                        Color(0xFF1E2238.toInt()),
                        Color(0xFF56425E.toInt()),
                        Color(0xFF232028.toInt()),
                    ) to Color(0xFFD69F92.toInt()),
                ),
                Triple(
                    "Mist Paper",
                    "Botanical morning fog",
                    listOf(
                        Color(0xFF9EBFC4.toInt()),
                        Color(0xFFDCE7E0.toInt()),
                        Color(0xFFF5F6F2.toInt()),
                    ) to Color(0xFF627E6A.toInt()),
                ),
            )
        val swW = 682.0
        val swGap = 36.0
        swatches.forEachIndexed { i, (title, sub, skyAndAccent) ->
            val sx = 82.0 + i * (swW + swGap)
            val sy = 186.0
            val dark = i == 1 || i == 2
            g.color = HorizonV3ScenePainter.alpha(Color(0xFF2B1C1E.toInt()), 0.10f)
            g.fill(RoundRectangle2D.Double(sx + 2, sy + 5, swW, 108.0, 22.0, 22.0))
            g.color = if (dark) Color(0xFF1F191C.toInt()) else Color(0xFFFFFCF7.toInt())
            g.fill(RoundRectangle2D.Double(sx, sy, swW, 108.0, 22.0, 22.0))
            val miniX = sx + 22
            val miniY = sy + 18
            val miniW = 148.0
            val miniH = 72.0
            val prev = g.clip
            g.clip(RoundRectangle2D.Double(miniX, miniY, miniW, miniH, 14.0, 14.0))
            g.paint =
                LinearGradientPaint(
                    miniX.toFloat(),
                    miniY.toFloat(),
                    miniX.toFloat(),
                    (miniY + miniH).toFloat(),
                    floatArrayOf(0f, 0.55f, 1f),
                    skyAndAccent.first.toTypedArray(),
                )
            g.fillRect(miniX.toInt(), miniY.toInt(), miniW.toInt(), miniH.toInt())
            g.color =
                HorizonV3ScenePainter.alpha(
                    if (dark) Color(0xFF14111A.toInt()) else Color(0xFF473036.toInt()),
                    0.42f,
                )
            g.fill(
                Path2D.Double().apply {
                    moveTo(miniX, miniY + miniH)
                    lineTo(miniX, miniY + miniH * 0.65)
                    quadTo(
                        miniX + miniW * 0.42,
                        miniY + miniH * 0.48,
                        miniX + miniW,
                        miniY + miniH * 0.68,
                    )
                    lineTo(miniX + miniW, miniY + miniH)
                    closePath()
                }
            )
            g.color = Color(0xFFFFEAB5.toInt())
            g.fill(Ellipse2D.Double(miniX + miniW * 0.68, miniY + miniH * 0.24, 14.0, 14.0))
            g.clip = prev

            g.color = if (dark) Color(0xFFF6EBE0.toInt()) else Color(0xFF281A1C.toInt())
            g.font = serif(Font.BOLD, 24)
            g.drawString(title, (sx + 190).toInt(), (sy + 48).toInt())
            g.color = if (dark) Color(0xFFB8A6A4.toInt()) else Color(0xFF75625E.toInt())
            g.font = sans(Font.PLAIN, 14)
            g.drawString(sub, (sx + 190).toInt(), (sy + 74).toInt())
            g.color = skyAndAccent.second
            g.fill(Ellipse2D.Double(sx + swW - 56, sy + 38, 32.0, 32.0))
        }

        val phoneW = 682.0
        val phoneH = 1520.0
        val py = 330.0
        val pGap = 36.0
        val startX = 82.0

        drawEditorialPhone(
            g,
            startX,
            py,
            phoneW,
            phoneH,
            Color(0xFFFAF4EB.toInt()),
            dark = false,
        ) { ix, iy, iw, ih ->
            drawMeEditorialScreen(g, ix, iy, iw, ih, dark = false)
        }
        drawPanelLabel(
            g,
            startX,
            py + phoneH + 30,
            "01 · “Me” Journal (Guava Cream)",
            "Serif masthead · miniature Horizon · botanical wash",
        )

        val p2x = startX + phoneW + pGap
        drawEditorialPhone(g, p2x, py, phoneW, phoneH, Color(0xFFFAF5EE.toInt()), dark = false) {
            ix,
            iy,
            iw,
            ih ->
            drawAtlasEditorialScreen(g, ix, iy, iw, ih)
        }
        drawPanelLabel(
            g,
            p2x,
            py + phoneH + 30,
            "02 · Capability Atlas",
            "Borderless magazine index · serif numerals",
        )

        val p3x = p2x + phoneW + pGap
        drawEditorialPhone(g, p3x, py, phoneW, phoneH, Color(0xFFF3ECE4.toInt()), dark = false) {
            ix,
            iy,
            iw,
            ih ->
            drawAloneTimeEditorialScreen(g, ix, iy, iw, ih, dark = false)
        }
        drawPanelLabel(
            g,
            p3x,
            py + phoneH + 30,
            "03 · Alone Time (Parchment)",
            "Orbital moon-phase halo · breathing cadence",
        )

        val p4x = p3x + phoneW + pGap
        drawEditorialPhone(g, p4x, py, phoneW, phoneH, Color(0xFF1F181A.toInt()), dark = true) {
            ix,
            iy,
            iw,
            ih ->
            drawMeEditorialScreen(g, ix, iy, iw, ih, dark = true)
        }
        drawPanelLabel(
            g,
            p4x,
            py + phoneH + 30,
            "04 · “Me” Journal (Warm Espresso)",
            "Candlelight dark theme · golden ochre accents",
        )

        g.dispose()
        ImageIO.write(img, "png", out)
    }

    private fun drawEditorialPhone(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        bg: Color,
        dark: Boolean,
        content: (Double, Double, Double, Double) -> Unit,
    ) {
        g.color = HorizonV3ScenePainter.alpha(Color(0xFF1E1315.toInt()), 0.16f)
        g.fill(RoundRectangle2D.Double(x + 4, y + 10, w, h, 48.0, 48.0))
        val outer = RoundRectangle2D.Double(x, y, w, h, 48.0, 48.0)
        g.color = if (dark) Color(0xFF120E11.toInt()) else Color(0xFF3E292B.toInt())
        g.fill(outer)
        val pad = 12.0
        val ix = x + pad
        val iy = y + pad
        val iw = w - pad * 2
        val ih = h - pad * 2
        val inner = RoundRectangle2D.Double(ix, iy, iw, ih, 38.0, 38.0)
        val prev = g.clip
        g.clip(inner)
        g.color = bg
        g.fillRect(ix.toInt(), iy.toInt(), iw.toInt(), ih.toInt())
        content(ix, iy, iw, ih)
        HorizonV3ScenePainter.drawPaperGrain(
            g,
            ix,
            iy,
            iw,
            ih,
            if (dark) Color(0xFFFFEEDB.toInt()) else Color(0xFF3B2428.toInt()),
            if (dark) 0.022f else 0.026f,
        )
        g.clip = prev
    }

    private fun drawOrnamentalRule(g: Graphics2D, x: Double, y: Double, w: Double, color: Color) {
        g.color = HorizonV3ScenePainter.alpha(color, 0.22f)
        g.stroke = BasicStroke(1.0f)
        val mid = x + w * 0.5
        g.draw(Line2D.Double(x, y, mid - 12, y))
        g.draw(Line2D.Double(mid + 12, y, x + w, y))
        val d =
            Path2D.Double().apply {
                moveTo(mid, y - 4.2)
                lineTo(mid + 4.8, y)
                lineTo(mid, y + 4.2)
                lineTo(mid - 4.8, y)
                closePath()
            }
        g.color = HorizonV3ScenePainter.alpha(color, 0.40f)
        g.fill(d)
    }

    /** Delicate translucent watercolor olive/eucalyptus branch with organic overlapping leaves! */
    private fun drawBotanicalBranch(
        g: Graphics2D,
        x: Double,
        y: Double,
        scale: Double,
        baseCol: Color,
        blossomCol: Color,
        flip: Boolean,
    ) {
        val prev = g.transform
        if (flip) {
            g.translate(x, y)
            g.scale(-1.0, 1.0)
            g.translate(-x, -y)
        }
        // Soft watercolor pigment bloom behind branch
        val gr = (scale * 0.85).toFloat()
        g.paint =
            RadialGradientPaint(
                x.toFloat(),
                y.toFloat(),
                gr,
                floatArrayOf(0f, 1f),
                arrayOf(
                    HorizonV3ScenePainter.alpha(blossomCol, 0.14f),
                    HorizonV3ScenePainter.alpha(blossomCol, 0f),
                ),
            )
        g.fill(Ellipse2D.Double(x - gr, y - gr, gr * 2.0, gr * 2.0))

        g.color = HorizonV3ScenePainter.alpha(baseCol, 0.40f)
        g.stroke = BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(
            QuadCurve2D.Double(
                x - scale * 0.65,
                y + scale * 0.45,
                x - scale * 0.05,
                y + scale * 0.05,
                x + scale * 0.68,
                y - scale * 0.48,
            )
        )

        val leaves =
            listOf(
                Triple(-0.36, 0.24, -0.82),
                Triple(-0.18, 0.14, 0.35),
                Triple(-0.02, 0.02, -0.78),
                Triple(0.16, -0.09, 0.42),
                Triple(0.32, -0.22, -0.72),
                Triple(0.50, -0.34, 0.28),
            )
        leaves.forEachIndexed { idx, (dx, dy, ang) ->
            val lx = x + scale * dx
            val ly = y + scale * dy
            val tx = g.transform
            g.rotate(ang, lx, ly)
            val lw = scale * (0.28 + (idx % 2) * 0.08)
            val lh = scale * 0.115
            val leaf =
                Path2D.Double().apply {
                    moveTo(lx - lw * 0.5, ly)
                    quadTo(lx, ly - lh, lx + lw * 0.5, ly)
                    quadTo(lx, ly + lh, lx - lw * 0.5, ly)
                    closePath()
                }
            g.color =
                HorizonV3ScenePainter.alpha(
                    if (idx % 2 == 0) baseCol else blossomCol,
                    if (idx % 2 == 0) 0.24f else 0.18f,
                )
            g.fill(leaf)
            g.color = HorizonV3ScenePainter.alpha(baseCol, 0.34f)
            g.stroke = BasicStroke(0.75f)
            g.draw(Line2D.Double(lx - lw * 0.42, ly, lx + lw * 0.42, ly))
            g.transform = tx
        }
        g.transform = prev
    }

    private fun drawMeEditorialScreen(
        g: Graphics2D,
        ix: Double,
        iy: Double,
        iw: Double,
        ih: Double,
        dark: Boolean,
    ) {
        val washTop = if (dark) Color(0xFF422C38.toInt()) else Color(0xFFF3CFC0.toInt())
        val bg = if (dark) Color(0xFF1F181A.toInt()) else Color(0xFFFAF4EB.toInt())
        val ink = if (dark) Color(0xFFF6EBE0.toInt()) else Color(0xFF281A1C.toInt())
        val muted = if (dark) Color(0xFFBBA8A4.toInt()) else Color(0xFF75605B.toInt())
        val accent = if (dark) Color(0xFFE09F72.toInt()) else Color(0xFFBC484C.toInt())
        val cardFill = if (dark) Color(0xFF2B2125.toInt()) else Color(0xFFF3DED5.toInt())
        val surface = if (dark) Color(0xFF2C2327.toInt()) else Color(0xFFFFFCF8.toInt())

        g.paint =
            LinearGradientPaint(
                ix.toFloat(),
                iy.toFloat(),
                ix.toFloat(),
                (iy + 250).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(washTop, bg),
            )
        g.fillRect(ix.toInt(), iy.toInt(), iw.toInt(), 250)
        drawBotanicalBranch(
            g,
            ix + iw - 92,
            iy + 110,
            96.0,
            if (dark) Color(0xFFB09E88.toInt()) else Color(0xFF6B8A68.toInt()),
            accent,
            false,
        )
        drawBotanicalBranch(
            g,
            ix + 86,
            iy + 130,
            72.0,
            if (dark) Color(0xFF9F8490.toInt()) else Color(0xFFB87F78.toInt()),
            if (dark) Color(0xFFD6A888.toInt()) else Color(0xFFE6B5A8.toInt()),
            true,
        )

        g.color = HorizonV3ScenePainter.alpha(surface, 0.78f)
        g.fill(RoundRectangle2D.Double(ix + 24, iy + 30, 128.0, 40.0, 40.0, 40.0))
        g.fill(RoundRectangle2D.Double(ix + iw - 178, iy + 30, 154.0, 40.0, 40.0, 40.0))
        g.color = ink
        g.font = sans(Font.BOLD, 14)
        g.drawString("← Mirror", (ix + 50).toInt(), (iy + 55).toInt())
        g.drawString("Alone Time →", (ix + iw - 152).toInt(), (iy + 55).toInt())

        g.font = serif(Font.BOLD, 44)
        val title = "Me"
        g.drawString(
            title,
            (ix + iw * 0.5 - g.fontMetrics.stringWidth(title) * 0.5).toInt(),
            (iy + 122).toInt(),
        )
        drawOrnamentalRule(g, ix + 44, iy + 158, iw - 88, ink)

        g.color = muted
        g.font = sans(Font.PLAIN, 14)
        g.drawString("Saved on device", (ix + 44).toInt(), (iy + 200).toInt())
        g.color = accent
        g.font = sans(Font.BOLD, 14)
        g.drawString("Undo (3)", (ix + iw - 108).toInt(), (iy + 200).toInt())

        // Direct-on-parchment editorial pull-quote (no nested card box!)
        g.color = accent
        g.fillRect((ix + 46).toInt(), (iy + 250).toInt(), 3, 92)
        g.color = ink
        g.font = bodySerif(Font.ITALIC, 23)
        g.drawString(
            "“Couldn’t sleep 11 to 7 last night after a",
            (ix + 68).toInt(),
            (iy + 280).toInt(),
        )
        g.drawString("warm espresso — narrative guard kept", (ix + 68).toInt(), (iy + 312).toInt())
        g.drawString("#tokyo @maya_c safely private.”", (ix + 68).toInt(), (iy + 344).toInt())
        g.color = HorizonV3ScenePainter.alpha(ink, 0.12f)
        g.stroke = BasicStroke(0.9f)
        g.draw(Line2D.Double(ix + 44, iy + 382, ix + iw - 44, iy + 382))

        // Drawn vector checklist directly on parchment
        g.color = ink
        g.font = serif(Font.BOLD, 22)
        g.drawString("Checklist", (ix + 44).toInt(), (iy + 428).toInt())
        g.color = accent
        g.fill(RoundRectangle2D.Double(ix + 44, iy + 455, 22.0, 22.0, 6.0, 6.0))
        drawCheckIcon(
            g,
            ix + 48.0,
            iy + 459.0,
            14.0,
            if (dark) Color(0xFF1F181A.toInt()) else Color.WHITE,
        )
        g.color = muted
        g.font = bodySerif(Font.PLAIN, 22)
        g.drawString("Pack passport & Kyoto rail pass", (ix + 80).toInt(), (iy + 474).toInt())
        g.color = HorizonV3ScenePainter.alpha(ink, 0.38f)
        g.stroke = BasicStroke(1.5f)
        g.draw(RoundRectangle2D.Double(ix + 44, iy + 500, 22.0, 22.0, 6.0, 6.0))
        g.color = ink
        g.drawString("Charge noise-canceling headphones", (ix + 80).toInt(), (iy + 518).toInt())
        drawOrnamentalRule(g, ix + 44, iy + 566, iw - 88, ink)

        // Direct-on-parchment etiquette confirmation (zero shaded card box!)
        g.color = ink
        g.font = serif(Font.BOLD, 22)
        g.drawString(
            "“Quiet Maya tonight” — Apply etiquette?",
            (ix + 44).toInt(),
            (iy + 628).toInt(),
        )
        g.color = accent
        g.fill(RoundRectangle2D.Double(ix + 44, iy + 658, 126.0, 42.0, 42.0, 42.0))
        g.color = if (dark) Color(0xFF1F181A.toInt()) else Color.WHITE
        g.font = sans(Font.BOLD, 15)
        g.drawString("Confirm", (ix + 78).toInt(), (iy + 684).toInt())
        g.color = ink
        g.font = sans(Font.PLAIN, 15)
        g.drawString("Keep as note", (ix + 196).toInt(), (iy + 684).toInt())
        drawOrnamentalRule(g, ix + 44, iy + 742, iw - 88, ink)

        // Borderless paired Horizon vignette directly on parchment (no eyebrow!)
        val miniX = ix + 38
        val miniY = iy + 786
        val miniW = iw - 76
        val miniH = 224.0
        val prev = g.clip
        val miniShape = RoundRectangle2D.Double(miniX, miniY, miniW, miniH, 22.0, 22.0)
        g.clip(miniShape)
        val miniPal =
            HorizonV3ScenePainter.paletteFor(
                if (dark) HorizonSkyPhase.TWILIGHT else HorizonSkyPhase.GOLDEN_HOUR
            )
        HorizonV3ScenePainter.drawSkyPlane(g, miniX, miniY, miniW, miniH, miniPal, 0.2f)
        HorizonV3ScenePainter.drawDistantSkylinePlane(
            g,
            miniX,
            miniY,
            miniW,
            miniH,
            miniY + miniH * 0.80,
            miniPal,
            0.2f,
        )
        HorizonV3StructuresPainter.drawStructure(
            g,
            HorizonStructureId.HOME,
            miniX + miniW * 0.28,
            miniY + miniH * 0.82,
            118.0,
            96.0,
            miniPal,
        )
        HorizonV3StructuresPainter.drawStructure(
            g,
            HorizonStructureId.CAFE_BAKERY,
            miniX + miniW * 0.68,
            miniY + miniH * 0.82,
            122.0,
            98.0,
            miniPal,
        )
        HorizonV3ScenePainter.drawCobblestonePromenade(
            g,
            miniX,
            miniY,
            miniW,
            miniH,
            miniY + miniH * 0.82,
            miniPal,
            0.0f,
            listOf(0.5),
            listOf(0.28, 0.68),
        )
        HorizonV3ScenePainter.drawStrollingFriend(
            g,
            PromenadeFriendArchetype.FOX,
            miniX + miniW * 0.49,
            miniY + miniH * 0.86,
            40.0,
            true,
            0.35f,
            null,
            miniPal,
            if (dark) "lantern" else "coffee",
        )
        g.clip = prev
        g.color = HorizonV3ScenePainter.alpha(ink, 0.14f)
        g.stroke = BasicStroke(1.1f)
        g.draw(miniShape)

        g.color = ink
        g.font = bodySerif(Font.PLAIN, 20)
        g.drawString(
            "Quiet hours follow the solar lamp · 22:30 – 07:00",
            (ix + 44).toInt(),
            (iy + 1066).toInt(),
        )

        // Quiet hairline composer + omnibar directly on parchment
        g.color = HorizonV3ScenePainter.alpha(ink, 0.14f)
        g.stroke = BasicStroke(1.0f)
        g.draw(Line2D.Double(ix + 38, iy + ih - 186, ix + iw - 38, iy + ih - 186))
        g.color = muted
        g.font = sans(Font.PLAIN, 16)
        g.drawString("Write a note…", (ix + 44).toInt(), (iy + ih - 140).toInt())
        g.color = accent
        g.font = sans(Font.BOLD, 15)
        g.drawString("Capture", (ix + iw - 102).toInt(), (iy + ih - 140).toInt())

        g.color = HorizonV3ScenePainter.alpha(ink, 0.14f)
        g.draw(Line2D.Double(ix + 38, iy + ih - 102, ix + iw - 38, iy + ih - 102))
        g.color = ink
        g.font = serif(Font.BOLD, 18)
        g.drawString("Me", (ix + 44).toInt(), (iy + ih - 56).toInt())
        drawSearchIcon(g, ix + 98.0, iy + ih - 72.0, 17.0, muted)
        g.color = muted
        g.font = sans(Font.PLAIN, 16)
        g.drawString("Search or jump…", (ix + 124).toInt(), (iy + ih - 56).toInt())
        drawAtlasGridIcon(g, ix + iw - 66.0, iy + ih - 72.0, 19.0, ink)
    }

    private fun drawAtlasEditorialScreen(
        g: Graphics2D,
        ix: Double,
        iy: Double,
        iw: Double,
        ih: Double,
    ) {
        val ink = Color(0xFF281A1C.toInt())
        val muted = Color(0xFF7A6660.toInt())
        val accent = Color(0xFFBC484C.toInt())
        drawBotanicalBranch(
            g,
            ix + iw - 102,
            iy + 112,
            96.0,
            Color(0xFF6B8A68.toInt()),
            accent,
            false,
        )

        g.color = ink
        g.font = serif(Font.BOLD, 46)
        g.drawString("Capability Atlas", (ix + 48).toInt(), (iy + 122).toInt())
        drawOrnamentalRule(g, ix + 48, iy + 162, iw - 96, ink)

        val entries =
            listOf(
                Triple("01", "Me", "Private offline journal & braindump"),
                Triple("02", "Mirror", "Pronunciation & quiet reflection"),
                Triple("03", "Alone Time", "Restorative sanctuary mode"),
                Triple("04", "App Themes", "Four watercolor sky palettes"),
                Triple("05", "Grammar Lab", "0× → 2× intuitive language craft"),
                Triple("06", "Custom Sounds", "Gentle acoustic chimes"),
                Triple("07", "Etiquette", "push_wakes & quiet hours"),
                Triple("08", "Share Target", "Capture thoughts from anywhere"),
            )
        entries.forEachIndexed { i, (num, title, desc) ->
            val ry = iy + 258 + i * 96
            g.color = accent
            g.font = serif(Font.ITALIC, 24)
            g.drawString(num, (ix + 48).toInt(), ry.toInt())
            g.color = ink
            g.font = serif(Font.BOLD, 28)
            g.drawString(title, (ix + 106).toInt(), ry.toInt())
            g.color = muted
            g.font = sans(Font.PLAIN, 15)
            g.drawString(desc, (ix + 106).toInt(), (ry + 24).toInt())
            g.color = accent
            g.font = sans(Font.BOLD, 22)
            g.drawString("→", (ix + iw - 74).toInt(), (ry + 6).toInt())
            g.color = HorizonV3ScenePainter.alpha(ink, 0.12f)
            g.stroke = BasicStroke(0.9f)
            g.draw(Line2D.Double(ix + 48, ry + 42, ix + iw - 48, ry + 42))
        }

        g.color = ink
        g.font = serif(Font.BOLD, 22)
        g.drawString("Archived parcels", (ix + 48).toInt(), (iy + 1084).toInt())
        val parcels =
            listOf(
                "Parcel #1 · Walkie PTT & Ripples" to "Oct",
                "Parcel #2 · +1 Broadcasts & Rituals" to "Nov",
                "Parcel #3 · VipiTown Promenade" to "Dec",
            )
        parcels.forEachIndexed { i, (label, mon) ->
            val py = iy + 1126 + i * 62
            g.color = ink
            g.font = bodySerif(Font.PLAIN, 21)
            g.drawString(label, (ix + 48).toInt(), py.toInt())
            g.color = accent
            g.font = serif(Font.ITALIC, 18)
            g.drawString(mon, (ix + iw - 86).toInt(), py.toInt())
            g.color = HorizonV3ScenePainter.alpha(ink, 0.10f)
            g.draw(Line2D.Double(ix + 48, py + 20, ix + iw - 48, py + 20))
        }
    }

    private fun drawAloneTimeEditorialScreen(
        g: Graphics2D,
        ix: Double,
        iy: Double,
        iw: Double,
        ih: Double,
        dark: Boolean,
    ) {
        val ink = if (dark) Color(0xFFF6EBE0.toInt()) else Color(0xFF281A1C.toInt())
        val muted = if (dark) Color(0xFFB9A6A2.toInt()) else Color(0xFF725F5B.toInt())
        val accent = if (dark) Color(0xFFE09F72.toInt()) else Color(0xFF8C4E52.toInt())
        val haloCol = if (dark) Color(0xFF6B4B5C.toInt()) else Color(0xFFD5A9A2.toInt())

        g.paint =
            LinearGradientPaint(
                ix.toFloat(),
                iy.toFloat(),
                ix.toFloat(),
                (iy + 520).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(
                    HorizonV3ScenePainter.alpha(haloCol, if (dark) 0.55f else 0.36f),
                    HorizonV3ScenePainter.alpha(haloCol, 0f),
                ),
            )
        g.fillRect(ix.toInt(), iy.toInt(), iw.toInt(), 520)

        drawBotanicalBranch(g, ix + 86, iy + 250, 92.0, Color(0xFF6D8968.toInt()), accent, true)
        drawBotanicalBranch(
            g,
            ix + iw - 92,
            iy + 265,
            92.0,
            Color(0xFF7D6E8A.toInt()),
            haloCol,
            false,
        )

        g.color = HorizonV3ScenePainter.alpha(Color.WHITE, 0.72f)
        g.fill(RoundRectangle2D.Double(ix + 28, iy + 32, 152.0, 42.0, 42.0, 42.0))
        g.color = ink
        g.font = sans(Font.BOLD, 14)
        g.drawString("← Back to Me", (ix + 54).toInt(), (iy + 58).toInt())
        drawMiniMoonIcon(g, ix + iw - 190.0, iy + 50.0, 10.0, accent)
        g.font = serif(Font.BOLD, 24)
        g.drawString("Alone Time", (ix + iw - 170).toInt(), (iy + 58).toInt())

        val mCx = ix + iw * 0.5
        val mCy = iy + 280.0
        val outerR = 132.0
        g.paint =
            RadialGradientPaint(
                mCx.toFloat(),
                mCy.toFloat(),
                (outerR * 1.45).toFloat(),
                floatArrayOf(0f, 0.55f, 1f),
                arrayOf(
                    HorizonV3ScenePainter.alpha(accent, 0.24f),
                    HorizonV3ScenePainter.alpha(haloCol, 0.14f),
                    HorizonV3ScenePainter.alpha(haloCol, 0f),
                ),
            )
        g.fill(
            Ellipse2D.Double(mCx - outerR * 1.45, mCy - outerR * 1.45, outerR * 2.9, outerR * 2.9)
        )
        for ((r, a) in listOf(outerR to 0.28f, outerR * 0.78 to 0.40f, outerR * 0.56 to 0.54f)) {
            g.color = HorizonV3ScenePainter.alpha(accent, a)
            g.stroke = BasicStroke(1.1f)
            g.draw(Ellipse2D.Double(mCx - r, mCy - r, r * 2, r * 2))
        }
        for (i in 0 until 24) {
            val ang = i * (PI / 12.0)
            val r0 = outerR * (if (i % 6 == 0) 0.90 else 0.95)
            val r1 = outerR * 1.04
            g.color = HorizonV3ScenePainter.alpha(accent, if (i % 6 == 0) 0.55f else 0.25f)
            g.stroke = BasicStroke(if (i % 6 == 0) 1.5f else 0.9f)
            g.draw(
                Line2D.Double(
                    mCx + cos(ang) * r0,
                    mCy + sin(ang) * r0,
                    mCx + cos(ang) * r1,
                    mCy + sin(ang) * r1,
                )
            )
        }
        for ((fx, fy, sr) in
            listOf(
                Triple(-86.0, -74.0, 2.8),
                Triple(94.0, -52.0, 2.4),
                Triple(72.0, 88.0, 2.2),
                Triple(-78.0, 68.0, 1.8),
            )) {
            g.color = HorizonV3ScenePainter.alpha(accent, 0.70f)
            g.fill(Ellipse2D.Double(mCx + fx - sr, mCy + fy - sr, sr * 2, sr * 2))
        }
        drawMiniMoonIcon(g, mCx, mCy, 34.0, accent)

        g.color = ink
        g.font = serif(Font.BOLD, 34)
        val hdr = "Sanctuary active · 38 min"
        g.drawString(
            hdr,
            (ix + iw * 0.5 - g.fontMetrics.stringWidth(hdr) * 0.5).toInt(),
            (iy + 474).toInt(),
        )
        g.color = muted
        g.font = bodySerif(Font.ITALIC, 20)
        val br = "Breathe in 4s · exhale gently 6s"
        g.drawString(
            br,
            (ix + iw * 0.5 - g.fontMetrics.stringWidth(br) * 0.5).toInt(),
            (iy + 510).toInt(),
        )

        val durs = listOf("25m", "45m", "90m", "Until dawn")
        val pillWidths = listOf(88.0, 88.0, 88.0, 144.0)
        val pGap = 14.0
        val totalW = pillWidths.sum() + pGap * (durs.size - 1)
        var px = ix + (iw - totalW) * 0.5
        durs.forEachIndexed { idx, label ->
            val sel = idx == 1
            val pw = pillWidths[idx]
            g.color = if (sel) accent else HorizonV3ScenePainter.alpha(ink, 0.08f)
            g.fill(RoundRectangle2D.Double(px, iy + 546, pw, 44.0, 44.0, 44.0))
            g.color = if (sel) Color.WHITE else ink
            g.font = sans(Font.BOLD, 15)
            g.drawString(
                label,
                (px + pw * 0.5 - g.fontMetrics.stringWidth(label) * 0.5).toInt(),
                (iy + 574).toInt(),
            )
            px += pw + pGap
        }
        drawOrnamentalRule(g, ix + 52, iy + 634, iw - 104, ink)

        g.color = ink
        g.font = serif(Font.BOLD, 24)
        g.drawString("VIP Breakthrough", (ix + 52).toInt(), (iy + 696).toInt())
        listOf("Maya Chen", "Alex Rivera").forEachIndexed { idx, name ->
            val vx = ix + 52 + idx * 196
            g.color = accent
            g.fill(RoundRectangle2D.Double(vx, iy + 728, 178.0, 44.0, 44.0, 44.0))
            drawCheckIcon(g, vx + 22.0, iy + 743.0, 14.0, Color.WHITE)
            g.color = Color.WHITE
            g.font = sans(Font.BOLD, 15)
            g.drawString(name, (vx + 46).toInt(), (iy + 756).toInt())
        }
        drawOrnamentalRule(g, ix + 52, iy + 834, iw - 104, ink)

        g.color = ink
        g.font = serif(Font.BOLD, 24)
        g.drawString("Restorative Off-Ramps", (ix + 52).toInt(), (iy + 886).toInt())
        val ramps =
            listOf(
                "Queued acoustic music & rain" to "20m",
                "Offline book, tea, or quiet walk" to "25m",
                "3-min calm language bite" to "3m",
            )
        ramps.forEachIndexed { idx, (label, time) ->
            val ry = iy + 940 + idx * 66
            g.color = ink
            g.font = bodySerif(Font.PLAIN, 21)
            g.drawString(label, (ix + 52).toInt(), ry.toInt())
            g.color = accent
            g.font = serif(Font.ITALIC, 19)
            g.drawString(time, (ix + iw - 92).toInt(), ry.toInt())
            g.color = HorizonV3ScenePainter.alpha(ink, 0.12f)
            g.draw(Line2D.Double(ix + 52, ry + 20, ix + iw - 52, ry + 20))
        }

        g.color = ink
        g.font = serif(Font.BOLD, 22)
        g.drawString("Quiet windows kept", (ix + 52).toInt(), (iy + 1218).toInt())
        g.color = muted
        g.font = bodySerif(Font.PLAIN, 20)
        g.drawString(
            "3 quiet windows · 5 off-ramps · 2 notes",
            (ix + 52).toInt(),
            (iy + 1260).toInt(),
        )
    }

    private fun drawPanelLabel(g: Graphics2D, x: Double, y: Double, title: String, sub: String) {
        g.color = Color(0xFF281A1C.toInt())
        g.font = serif(Font.BOLD, 22)
        g.drawString(title, x.toInt(), y.toInt())
        g.color = Color(0xFF6E5B57.toInt())
        g.font = sans(Font.PLAIN, 14)
        g.drawString(sub, x.toInt(), (y + 24).toInt())
    }
}
