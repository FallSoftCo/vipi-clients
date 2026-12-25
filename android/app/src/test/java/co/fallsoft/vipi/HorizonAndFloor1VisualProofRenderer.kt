package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonArchitectureCatalog
import co.fallsoft.vipi.horizon.HorizonBroadcastBubbleItem
import co.fallsoft.vipi.horizon.HorizonParcelSummary
import co.fallsoft.vipi.horizon.HorizonPeerPresence
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSceneInput
import co.fallsoft.vipi.horizon.HorizonSceneLayout
import co.fallsoft.vipi.horizon.HorizonSkyWash
import co.fallsoft.vipi.horizon.HorizonStructureId
import co.fallsoft.vipi.horizon.PromenadeFriendArchetype
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Arc2D
import java.awt.geom.CubicCurve2D
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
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
 * High-resolution `2880×1920` programmatic visual proof renderer for Floor `+0.5` Continuous 2D
 * Watercolor Low Sight-Line Promenade AND Floor `-1` de-carded editorial `"Me"`, `[ ⊞ ]` Atlas, and
 * `Alone Time` Sanctuary. Consumes real production `HorizonSceneGeometry`,
 * `HorizonArchitectureCatalog`, and `MeSpaceAppTheme` palettes.
 */
class HorizonAndFloor1VisualProofRenderer {

    private val outputDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")

    @Test
    fun renderStudioVisualProofs() {
        if (!outputDir.exists()) return
        val horizonFile = File(outputDir, "horizon_v2_watercolor_live_proof.png")
        val floor1File = File(outputDir, "floor_minus1_v2_editorial_proof.png")
        renderHorizonProof(horizonFile)
        renderFloorMinus1Proof(floor1File)
        assertTrue(horizonFile.isFile && horizonFile.length() > 40_000L)
        assertTrue(floor1File.isFile && floor1File.length() > 40_000L)
    }

    private fun newCanvas(w: Int = 2880, h: Int = 1920): Pair<BufferedImage, Graphics2D> {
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

    private fun argb(v: Long, alphaOverride: Float = -1f): Color {
        val a =
            if (alphaOverride >= 0f) (alphaOverride.coerceIn(0f, 1f) * 255).toInt()
            else ((v ushr 24) and 0xFFL).toInt()
        val r = ((v ushr 16) and 0xFFL).toInt()
        val gr = ((v ushr 8) and 0xFFL).toInt()
        val b = (v and 0xFFL).toInt()
        return Color(r, gr, b, a)
    }

    private fun withAlpha(c: Color, a: Float): Color =
        Color(c.red, c.green, c.blue, (a.coerceIn(0f, 1f) * 255).toInt())

    private fun drawPaperGrain(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        ink: Color,
        alpha: Float,
    ) {
        val prevClip = g.clip
        g.clipRect(x.toInt(), y.toInt(), w.toInt(), h.toInt())
        val step = 12.0
        val cols = (w / step).toInt() + 1
        val rows = (h / step).toInt() + 1
        g.color = withAlpha(ink, alpha)
        for (row in 0..rows) {
            for (col in 0..cols) {
                val hash = Math.floorMod(row * 31 + col * 17, 17)
                val j = hash / 17.0
                g.fill(
                    Ellipse2D.Double(x + (col + j) * step, y + (row + (1.0 - j)) * step, 1.35, 1.35)
                )
            }
        }
        g.color = withAlpha(Color.WHITE, alpha * 0.9f)
        for (row in 0..rows step 2) {
            for (col in 0..cols step 2) {
                val hash = Math.floorMod(row * 19 + col * 29, 13)
                val j = hash / 13.0
                g.fill(
                    Ellipse2D.Double(x + (col + j) * step + 4, y + (row + j) * step + 3, 1.2, 1.2)
                )
            }
        }
        g.clip = prevClip
    }

    private fun renderHorizonProof(out: File) {
        val (img, g) = newCanvas()
        g.color = Color(0xFFFAF5ED.toInt())
        g.fillRect(0, 0, 2880, 1920)
        drawPaperGrain(g, 0.0, 0.0, 2880.0, 1920.0, Color(0xFF3D2A2E.toInt()), 0.025f)

        // Editorial header band
        g.color = Color(0xFFF3E2B8.toInt())
        g.fill(RoundRectangle2D.Double(72.0, 40.0, 748.0, 34.0, 34.0, 34.0))
        g.color = Color(0xFF472C3B.toInt())
        g.font = Font("SansSerif", Font.BOLD, 15)
        g.drawString(
            "FLOOR +0.5  ·  LOW SIGHT-LINE TOWN PROMENADE  ·  CAMERA UNFOLD 0.0 → 1.0 → +1",
            96,
            62,
        )
        g.font = Font("SansSerif", Font.BOLD, 46)
        g.color = Color(0xFF23181A.toInt())
        g.drawString("Watercolor Living Horizon & Strolling VipiTown Promenade", 72, 126)
        g.font = Font("SansSerif", Font.PLAIN, 21)
        g.color = Color(0xFF6A5854.toInt())
        g.drawString(
            "Ultra-dense ground-level streetscape at rest (zero wasted sky) · Unfolds continuously into luminous sky + +1 Broadcasts",
            72,
            162,
        )

        val livePeers =
            listOf(
                HorizonPeerPresence(
                    "maya",
                    "Maya Lin",
                    HorizonPresenceZone.CAFE,
                    isWalkieReady = true,
                    hasActiveChatter = true,
                    avatarSlot = 0,
                ),
                HorizonPeerPresence(
                    "kenji",
                    "Kenji Sato",
                    HorizonPresenceZone.WORK,
                    isWalkieReady = false,
                    avatarSlot = 2,
                ),
                HorizonPeerPresence(
                    "sofia",
                    "Sofia Alvarez",
                    HorizonPresenceZone.PARK,
                    isWalkieReady = true,
                    avatarSlot = 1,
                ),
                HorizonPeerPresence(
                    "amir",
                    "Amir Haddad",
                    HorizonPresenceZone.STUDY,
                    avatarSlot = 3,
                ),
            )
        val broadcasts =
            listOf(
                HorizonBroadcastBubbleItem("b1", "Layla Haddad", 0, true),
                HorizonBroadcastBubbleItem("b2", "Noor Rahman", 1, true),
                HorizonBroadcastBubbleItem("b3", "Omar Zayd", 2, false),
            )
        val parcel = HorizonParcelSummary("parcel-1", 1, "Parcel #1 · Voice & Cutouts", 3)

        val phoneW = 620.0
        val phoneH = 1230.0
        val topY = 200.0
        val gap = 58.0
        val startX = 112.0

        // Phone 1: Resting Band (expand = 0.0) — ULTRA-DENSE low sight-line strip cleanly
        // containing pebble
        drawPhoneFrame(g, startX, topY, phoneW, phoneH, Color(0xFFFAF7F2.toInt())) { ix, iy, iw, ih
            ->
            val restH = 236.0
            val restingLayout =
                HorizonSceneGeometry.resolveScene(
                    HorizonSceneInput(
                        viewportWidthPt = 390f,
                        viewportHeightPt = 760f,
                        expandFraction = 0.0f,
                        localMinuteOfDay = 10 * 60 + 15,
                        peers = livePeers,
                        heldAlertCount = 2,
                        commuteDelayMinutes = 8,
                    )
                )
            drawHorizonViewport(
                g,
                ix,
                iy,
                iw,
                restH,
                restingLayout,
                0.28f,
                showParcel = false,
                compactMode = true,
                isDarkPhase = false,
            )
            // Soft separation shadow beneath resting horizon band
            g.paint =
                LinearGradientPaint(
                    ix.toFloat(),
                    (iy + restH).toFloat(),
                    ix.toFloat(),
                    (iy + restH + 14).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(
                        withAlpha(Color(0xFF3E242D.toInt()), 0.10f),
                        withAlpha(Color(0xFFFAF7F2.toInt()), 0f),
                    ),
                )
            g.fillRect(ix.toInt(), (iy + restH).toInt(), iw.toInt(), 14)
            drawMockChatList(g, ix, iy + restH + 12.0, iw, ih - restH - 108.0)
            drawFloatingOmnibar(
                g,
                ix + 18.0,
                iy + ih - 84.0,
                iw - 36.0,
                MeSpaceAppTheme.GUAVA_CREAM,
            )
        }
        drawCaption(
            g,
            startX,
            topY + phoneH + 34,
            "1",
            "Resting Band (expand = 0.0)",
            "Dense town street · Strolling friends · Zero clipping",
        )

        // Phone 2: Unfolded Golden Hour (expand = 1.0) — luminous north-star lavender->peach->gold
        // sky!
        val p2x = startX + phoneW + gap
        drawPhoneFrame(g, p2x, topY, phoneW, phoneH, Color(0xFFFBE2BB.toInt())) { ix, iy, iw, ih ->
            val fullLayout =
                HorizonSceneGeometry.resolveScene(
                    HorizonSceneInput(
                        viewportWidthPt = 390f,
                        viewportHeightPt = 760f,
                        expandFraction = 1.0f,
                        localMinuteOfDay = 17 * 60 + 30,
                        peers = livePeers,
                        broadcastItems = broadcasts,
                        heldAlertCount = 2,
                        commuteDelayMinutes = 8,
                        activeParcel = parcel,
                    )
                )
            drawHorizonViewport(
                g,
                ix,
                iy,
                iw,
                ih,
                fullLayout,
                0.34f,
                showParcel = true,
                compactMode = false,
                isDarkPhase = false,
                useLuminousGoldenOverride = true,
            )
        }
        drawCaption(
            g,
            p2x,
            topY + phoneH + 34,
            "2",
            "Unfolded Golden Hour (expand = 1.0)",
            "Sky opens to +1 Broadcasts · Sun corona · Promenade + Parcel",
        )

        // Phone 3: Alone Time Sanctuary Twilight — enchanted starlit twilight with light parchment
        // labels!
        val p3x = p2x + phoneW + gap
        drawPhoneFrame(g, p3x, topY, phoneW, phoneH, Color(0xFF281F31.toInt())) { ix, iy, iw, ih ->
            val quietPeers =
                listOf(
                    HorizonPeerPresence(
                        "maya",
                        "Maya",
                        HorizonPresenceZone.SLEEPING,
                        avatarSlot = 0,
                    )
                )
            val twilightLayout =
                HorizonSceneGeometry.resolveScene(
                    HorizonSceneInput(
                        viewportWidthPt = 390f,
                        viewportHeightPt = 760f,
                        expandFraction = 1.0f,
                        localMinuteOfDay = 21 * 60 + 30,
                        aloneTimeActive = true,
                        darkTheme = true,
                        peers = quietPeers,
                        heldAlertCount = 3,
                    )
                )
            drawHorizonViewport(
                g,
                ix,
                iy,
                iw,
                ih,
                twilightLayout,
                0.42f,
                showParcel = false,
                compactMode = false,
                isDarkPhase = true,
            )
            g.color = withAlpha(Color(0xFF332638.toInt()), 0.78f)
            g.fill(RoundRectangle2D.Double(ix + iw * 0.13, iy + 32.0, iw * 0.74, 46.0, 46.0, 46.0))
            g.color = Color(0xFFF6EBE4.toInt())
            g.font = Font("SansSerif", Font.BOLD, 16)
            g.drawString(
                "Alone Time Sanctuary · Alerts held quietly",
                (ix + iw * 0.20).toInt(),
                (iy + 61).toInt(),
            )
        }
        drawCaption(
            g,
            p3x,
            topY + phoneH + 34,
            "3",
            "Alone Time Sanctuary Twilight",
            "Starlit nebula · Silver crescent · Dimmed cottage glow",
        )

        // Phone 4: De-Carded Parcel Unwrap (<= 3 cards) — icons + balanced quiet archive footer
        val p4x = p3x + phoneW + gap
        drawPhoneFrame(g, p4x, topY, phoneW, phoneH, Color(0xFFFAF7F2.toInt())) { ix, iy, iw, ih ->
            g.paint =
                LinearGradientPaint(
                    ix.toFloat(),
                    iy.toFloat(),
                    ix.toFloat(),
                    (iy + 240).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0xFFF3C6B8.toInt()), Color(0xFFFAF7F2.toInt())),
                )
            g.fillRect(ix.toInt(), iy.toInt(), iw.toInt(), ih.toInt())
            drawPaperGrain(g, ix, iy, iw, ih, Color(0xFF1C1917.toInt()), 0.025f)
            drawParcelUnwrapScreen(g, ix + 26.0, iy + 48.0, iw - 52.0, ih - 86.0)
        }
        drawCaption(
            g,
            p4x,
            topY + phoneH + 34,
            "4",
            "Transient Parcel Unwrap (≤ 3 Cards)",
            "Borderless floating paper · Wax seal medallion · 1-tap vanish",
        )

        // Bottom Illustrated Architecture Gallery Strip (6 hero vignettes — rich hand-inked craft!)
        val stripY = 1522.0
        g.color = Color(0xFFF4EDE2.toInt())
        g.fill(RoundRectangle2D.Double(72.0, stripY, 2736.0, 354.0, 30.0, 30.0))
        g.color = Color(0xFF23181A.toInt())
        g.font = Font("SansSerif", Font.BOLD, 20)
        g.drawString(
            "Hand-Illustrated VipiTown Architectural Vignettes  ·  Multi-Pass Watercolor & Ink Craft (6 of 10 Archetypes)",
            108,
            (stripY + 42).toInt(),
        )

        val galleryItems =
            listOf(
                HorizonStructureId.CAFE_BAKERY to "Café & Bakery",
                HorizonStructureId.PARK to "Park Grove",
                HorizonStructureId.HOME to "Cozy Home",
                HorizonStructureId.LIBRARY to "Library Dome",
                HorizonStructureId.TRAIN_SUBWAY to "Train Station",
                HorizonStructureId.MARKET_BAZAAR to "Market Stalls",
            )
        val dayWash =
            HorizonSceneGeometry.resolveSkyWash(
                16 * 60 + 20,
                darkTheme = false,
                aloneTimeActive = false,
                activeRitualWindow = false,
            )
        galleryItems.forEachIndexed { idx, (stId, label) ->
            val cx = 318.0 + idx * 448.0
            val baseY = stripY + 280.0
            g.paint =
                RadialGradientPaint(
                    cx.toFloat(),
                    (baseY - 96).toFloat(),
                    145f,
                    floatArrayOf(0f, 1f),
                    arrayOf(
                        withAlpha(Color(0xFFFFE5B8.toInt()), 0.62f),
                        withAlpha(Color(0xFFF4EDE2.toInt()), 0f),
                    ),
                )
            g.fill(Ellipse2D.Double(cx - 145, baseY - 230, 290.0, 230.0))
            g.color = withAlpha(argb(dayWash.foregroundMeadowArgb), 0.85f)
            g.fill(RoundRectangle2D.Double(cx - 168.0, baseY - 4, 336.0, 14.0, 14.0, 14.0))
            drawAwtStructure(g, stId, cx, baseY, 224.0, 162.0, dayWash, 0.35f)
            g.color = Color(0xFF3E2D2F.toInt())
            g.font = Font("SansSerif", Font.BOLD, 17)
            g.drawString(
                label,
                (cx - g.fontMetrics.stringWidth(label) * 0.5).toInt(),
                (baseY + 42).toInt(),
            )
        }

        g.dispose()
        ImageIO.write(img, "png", out)
    }

    private fun drawHorizonViewport(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        layout: HorizonSceneLayout,
        phase: Float,
        showParcel: Boolean,
        compactMode: Boolean,
        isDarkPhase: Boolean,
        useLuminousGoldenOverride: Boolean = false,
    ) {
        val prevClip = g.clip
        g.clip(RoundRectangle2D.Double(x, y, w, h, 38.0, 38.0))
        val wash = layout.skyWash
        val metrics =
            HorizonArchitectureCatalog.promenadeMetrics(h.toFloat(), layout.expandFraction)
        val groundY = y + metrics.groundYPt.toDouble()
        val sidewalkTop = y + metrics.sidewalkTopYPt.toDouble()
        val curbBottom = y + metrics.curbBottomYPt.toDouble()
        val atmo =
            HorizonArchitectureCatalog.atmosphereFor(
                wash.phase,
                isDarkPhase,
                wash.isSanctuaryDesaturated,
            )

        // Luminous multi-stop north-star watercolor sky (lavender -> rose -> warm golden honey!)
        val skyColors =
            if (useLuminousGoldenOverride) {
                arrayOf(
                    Color(0xFF8C7E9E.toInt()),
                    Color(0xFFCE9E9B.toInt()),
                    Color(0xFFF3C3A8.toInt()),
                    Color(0xFFFCE2BE.toInt()),
                    Color(0xFFEED9C7.toInt()),
                )
            } else if (isDarkPhase) {
                arrayOf(
                    Color(0xFF1F1A2C.toInt()),
                    Color(0xFF332642.toInt()),
                    Color(0xFF533952.toInt()),
                    Color(0xFF775262.toInt()),
                    Color(0xFF281F2C.toInt()),
                )
            } else {
                arrayOf(
                    argb(wash.zenithArgb),
                    argb(wash.upperMidArgb),
                    argb(wash.lowerMidArgb),
                    argb(wash.horizonGlowArgb),
                    argb(wash.foregroundMeadowArgb),
                )
            }
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                y.toFloat(),
                x.toFloat(),
                (y + h).toFloat(),
                floatArrayOf(0f, 0.30f, 0.56f, 0.76f, 1f),
                skyColors,
            )
        g.fillRect(x.toInt(), y.toInt(), w.toInt(), h.toInt())

        // Rich wet-on-wet watercolor pigment blooms
        val blooms =
            if (useLuminousGoldenOverride) {
                listOf(
                    Triple(0.16, 0.14, 0xFF7A6D9AL to 0.40f),
                    Triple(0.58, 0.16, 0xFFFFDF9BL to 0.50f),
                    Triple(0.86, 0.36, 0xFFF2A496L to 0.34f),
                    Triple(0.32, 0.50, 0xFFFFEAD3L to 0.30f),
                )
            } else {
                atmo.blooms.map {
                    Triple(
                        it.centerXFrac.toDouble(),
                        it.centerYFrac.toDouble(),
                        it.colorArgb to it.alpha,
                    )
                }
            }
        for ((bfx, bfy, colA) in blooms) {
            val bx = (x + w * bfx).toFloat()
            val by = (y + h * bfy).toFloat()
            val br = (w * 0.52).toFloat()
            val col = argb(colA.first)
            g.paint =
                RadialGradientPaint(
                    bx,
                    by,
                    br,
                    floatArrayOf(0f, 0.52f, 1f),
                    arrayOf(
                        withAlpha(col, colA.second),
                        withAlpha(col, colA.second * 0.25f),
                        withAlpha(col, 0f),
                    ),
                )
            g.fill(
                Ellipse2D.Double(
                    (bx - br).toDouble(),
                    (by - br).toDouble(),
                    (br * 2).toDouble(),
                    (br * 2).toDouble(),
                )
            )
        }

        // Enchanted twilight starfield (+ extra gentle dust stars in twilight)
        val extraTwilightStars =
            if (isDarkPhase) {
                listOf(
                    Triple(0.08, 0.22, 1.3),
                    Triple(0.42, 0.26, 1.0),
                    Triple(0.56, 0.08, 1.5),
                    Triple(0.88, 0.18, 1.1),
                    Triple(0.30, 0.34, 0.9),
                    Triple(0.76, 0.34, 1.0),
                    Triple(0.18, 0.40, 1.1),
                )
            } else emptyList()
        for (star in atmo.stars) {
            val sx = x + w * star.xFrac
            val sy = y + h * star.yFrac
            val r = star.radiusPt * 1.55
            g.color =
                withAlpha(
                    Color(0xFFFFF2D4.toInt()),
                    if (wash.isSanctuaryDesaturated) 0.78f else 0.94f,
                )
            if (star.isFourPointSparkle) {
                g.stroke = BasicStroke(1.35f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.drawLine((sx - r * 2.4).toInt(), sy.toInt(), (sx + r * 2.4).toInt(), sy.toInt())
                g.drawLine(sx.toInt(), (sy - r * 2.4).toInt(), sx.toInt(), (sy + r * 2.4).toInt())
                g.color = withAlpha(Color.WHITE, 0.95f)
                g.fill(Ellipse2D.Double(sx - r * 0.5, sy - r * 0.5, r, r))
            } else {
                g.fill(Ellipse2D.Double(sx - r, sy - r, r * 2, r * 2))
            }
        }
        for ((sxF, syF, r) in extraTwilightStars) {
            g.color = withAlpha(Color(0xFFFFF0CF.toInt()), 0.56f)
            g.fill(Ellipse2D.Double(x + w * sxF - r, y + h * syF - r, r * 2, r * 2))
        }

        // Drifting clouds (soft peach-cream tinted at golden hour)
        for (cloud in atmo.clouds) {
            val cx = x + w * cloud.centerXFrac
            val cy = y + h * cloud.centerYFrac
            val cw = w * cloud.widthFrac
            val ch = cloud.heightPt * (if (compactMode) 1.0 else 2.1)
            val cc =
                if (useLuminousGoldenOverride) Color(0xFFFFF4E4.toInt())
                else argb(wash.horizonGlowArgb)
            g.color = withAlpha(cc, cloud.alpha * 0.65f)
            g.fill(Ellipse2D.Double(cx - cw * 0.5, cy - ch * 0.4, cw, ch))
            g.color = withAlpha(cc, cloud.alpha * 0.80f)
            g.fill(Ellipse2D.Double(cx - cw * 0.30, cy - ch * 0.72, cw * 0.52, ch * 0.88))
        }

        // Solar arc & draggable sun/moon lamp
        val arcPath = Path2D.Double()
        for (i in 0..32) {
            val m = ((i / 32.0) * 1439).toInt()
            val (pxPt, pyPt) =
                HorizonSceneGeometry.solarArcPoint(
                    m,
                    layout.canvasWidthPt,
                    layout.canvasHeightPt,
                    layout.expandFraction,
                    false,
                )
            val px = x + (pxPt / layout.canvasWidthPt) * w
            val py = y + (pyPt / layout.canvasHeightPt) * h
            if (i == 0) arcPath.moveTo(px, py) else arcPath.lineTo(px, py)
        }
        g.color =
            withAlpha(
                if (isDarkPhase) Color(0xFFEAD9D0.toInt()) else argb(wash.structureInkArgb),
                0.16f,
            )
        g.stroke =
            BasicStroke(
                1.4f,
                BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND,
                0f,
                floatArrayOf(6f, 9f),
                0f,
            )
        g.draw(arcPath)

        val lampX = x + (layout.lamp.centerXPt / layout.canvasWidthPt) * w
        val lampY = y + (layout.lamp.centerYPt / layout.canvasHeightPt) * h
        val lampR = if (compactMode) 17.0 else 42.0
        val haloR = lampR * 3.2
        val haloC =
            if (useLuminousGoldenOverride) Color(0xFFFFCF86.toInt()) else argb(wash.lampHaloArgb)
        g.paint =
            RadialGradientPaint(
                lampX.toFloat(),
                lampY.toFloat(),
                haloR.toFloat(),
                floatArrayOf(0f, 0.42f, 1f),
                arrayOf(withAlpha(haloC, 0.65f), withAlpha(haloC, 0.18f), withAlpha(haloC, 0f)),
            )
        g.fill(Ellipse2D.Double(lampX - haloR, lampY - haloR, haloR * 2, haloR * 2))

        if (!layout.lamp.isMoonLamp && atmo.showSunRays && !compactMode) {
            g.color = withAlpha(Color(0xFFFFEAA6.toInt()), 0.72f)
            for (i in 0 until atmo.rayCount) {
                val rad = i * (2.0 * PI / atmo.rayCount) + 0.14
                g.stroke =
                    BasicStroke(
                        if (i % 2 == 0) 3.8f else 2.3f,
                        BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND,
                    )
                val r0 = lampR * 1.24
                val r1 = lampR * (if (i % 2 == 0) 1.72 else 1.50)
                g.drawLine(
                    (lampX + cos(rad) * r0).toInt(),
                    (lampY + sin(rad) * r0).toInt(),
                    (lampX + cos(rad) * r1).toInt(),
                    (lampY + sin(rad) * r1).toInt(),
                )
            }
        }
        g.paint =
            RadialGradientPaint(
                (lampX - lampR * 0.24).toFloat(),
                (lampY - lampR * 0.24).toFloat(),
                (lampR * 1.3).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(withAlpha(Color.WHITE, 0.90f), argb(wash.lampCoreArgb)),
            )
        g.fill(Ellipse2D.Double(lampX - lampR, lampY - lampR, lampR * 2, lampR * 2))
        if (layout.lamp.isMoonLamp) {
            val cutR = lampR * 0.78
            g.color = Color(0xFF43314B.toInt())
            g.fill(
                Ellipse2D.Double(
                    lampX + lampR * 0.34 - cutR,
                    lampY - lampR * 0.20 - cutR,
                    cutR * 2,
                    cutR * 2,
                )
            )
        }
        if (!compactMode) {
            val clockW = 90.0
            drawShadowRoundRect(
                g,
                lampX - clockW * 0.5,
                lampY + lampR + 12.0,
                clockW,
                28.0,
                28.0,
                Color(0xFFFFFCF6.toInt()),
                0.92f,
            )
            g.color = Color(0xFF3D2232.toInt())
            g.font = Font("SansSerif", Font.BOLD, 14)
            val txt = layout.lamp.formattedClock
            g.drawString(
                txt,
                (lampX - g.fontMetrics.stringWidth(txt) * 0.5).toInt(),
                (lampY + lampR + 31).toInt(),
            )
        }

        // Stacked frosted Broadcast thought-bubble cluster cleanly separated from sun corona!
        layout.broadcastCluster?.let { cl ->
            if (!compactMode) {
                drawStackedBroadcastBubble(
                    g,
                    x + w * 0.08,
                    y + h * 0.10,
                    174.0,
                    96.0,
                    cl.previewMonograms,
                )
            }
        }

        // 3-layer misty atmospheric hills behind promenade
        val farHill =
            Path2D.Double().apply {
                moveTo(x, groundY - (if (compactMode) 18 else 64))
                curveTo(
                    x + w * 0.24,
                    groundY - (if (compactMode) 56 else 156),
                    x + w * 0.56,
                    groundY - (if (compactMode) 14 else 48),
                    x + w * 0.80,
                    groundY - (if (compactMode) 46 else 128),
                )
                lineTo(x + w, groundY - (if (compactMode) 28 else 84))
                lineTo(x + w, y + h)
                lineTo(x, y + h)
                closePath()
            }
        g.color =
            withAlpha(
                if (isDarkPhase) Color(0xFF42314A.toInt()) else argb(wash.distantHillArgb),
                0.48f,
            )
        g.fill(farHill)
        val midHill =
            Path2D.Double().apply {
                moveTo(x, groundY - (if (compactMode) 10 else 38))
                curveTo(
                    x + w * 0.30,
                    groundY - (if (compactMode) 34 else 96),
                    x + w * 0.66,
                    groundY - 6.0,
                    x + w,
                    groundY - (if (compactMode) 22 else 66),
                )
                lineTo(x + w, y + h)
                lineTo(x, y + h)
                closePath()
            }
        g.color =
            withAlpha(
                if (isDarkPhase) Color(0xFF332638.toInt()) else argb(wash.distantHillArgb),
                0.72f,
            )
        g.fill(midHill)

        // Foreground meadow + cobblestone promenade sidewalk
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                sidewalkTop.toFloat(),
                x.toFloat(),
                (y + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(
                    if (useLuminousGoldenOverride) Color(0xFFEAD6C1.toInt())
                    else argb(wash.foregroundMeadowArgb),
                    if (useLuminousGoldenOverride) Color(0xFFF3E4D3.toInt())
                    else
                        argb(
                            HorizonSceneGeometry.lerpArgb(
                                wash.foregroundMeadowArgb,
                                wash.structureFillArgb,
                                0.25f,
                            )
                        ),
                ),
            )
        g.fillRect(
            x.toInt(),
            sidewalkTop.toInt(),
            w.toInt(),
            (y + h - sidewalkTop).toInt().coerceAtLeast(1),
        )

        // Winding sunlit garden path in foreground meadow (expanded view)
        if (!compactMode && !isDarkPhase) {
            val meadowPath =
                Path2D.Double().apply {
                    moveTo(x + w * 0.22, curbBottom)
                    curveTo(
                        x + w * 0.38,
                        curbBottom + 80,
                        x + w * 0.60,
                        curbBottom + 130,
                        x + w * 0.76,
                        y + h - 80,
                    )
                }
            g.color = withAlpha(Color(0xFFFFF8EC.toInt()), 0.45f)
            g.stroke = BasicStroke(54f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.draw(meadowPath)
            // Botanical grass tufts & blossoms
            for (tuft in atmo.grassTufts) {
                val tx = x + w * tuft.xFrac
                val ty = (curbBottom + 28 + tuft.yOffsetFromRidgePt * 3.8).coerceAtMost(y + h - 125)
                val s = tuft.scale * 7.5
                g.color = withAlpha(argb(wash.structureInkArgb), 0.24f)
                g.stroke = BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.drawLine(tx.toInt(), ty.toInt(), (tx - s * 0.6).toInt(), (ty - s).toInt())
                g.drawLine(tx.toInt(), ty.toInt(), (tx + s * 0.1).toInt(), (ty - s * 1.15).toInt())
                g.drawLine(tx.toInt(), ty.toInt(), (tx + s * 0.7).toInt(), (ty - s * 0.85).toInt())
                if (tuft.hasBlossom) {
                    g.color = argb(tuft.blossomArgb, 0.85f)
                    g.fill(Ellipse2D.Double(tx - 3, ty - s - 4, 6.0, 6.0))
                }
            }
        }

        // Cobblestone promenade street band
        val streetCol =
            if (isDarkPhase) Color(0xFF392B3D.toInt())
            else
                argb(
                    HorizonSceneGeometry.lerpArgb(
                        wash.structureFillArgb,
                        wash.distantHillArgb,
                        0.30f,
                    )
                )
        g.color = withAlpha(streetCol, 0.92f)
        g.fillRect(
            x.toInt(),
            sidewalkTop.toInt(),
            w.toInt(),
            (curbBottom - sidewalkTop).toInt().coerceAtLeast(12),
        )
        g.color =
            withAlpha(
                if (isDarkPhase) Color(0xFFCBB8BE.toInt()) else Color(0xFFFFF8EB.toInt()),
                0.65f,
            )
        g.stroke = BasicStroke(2.0f)
        g.drawLine(x.toInt(), sidewalkTop.toInt(), (x + w).toInt(), sidewalkTop.toInt())
        g.color = withAlpha(argb(wash.structureInkArgb), 0.24f)
        g.stroke = BasicStroke(1.8f)
        g.drawLine(x.toInt(), curbBottom.toInt(), (x + w).toInt(), curbBottom.toInt())
        for (i in 0..14) {
            val fx = x + i * (w / 14.0)
            g.color = withAlpha(argb(wash.structureInkArgb), 0.14f)
            g.stroke = BasicStroke(1.2f)
            g.drawLine(
                fx.toInt(),
                sidewalkTop.toInt(),
                (fx + (fx - (x + w * 0.5)) * 0.08).toInt(),
                curbBottom.toInt(),
            )
        }

        // Low garden hedge line connecting storefronts into ONE continuous town streetscape!
        if (!compactMode && !isDarkPhase) {
            for (hx in listOf(0.28, 0.52, 0.72)) {
                val px = x + w * hx
                g.color = Color(0xFF5D765B.toInt())
                g.fill(Ellipse2D.Double(px - 28, groundY - 24, 34.0, 26.0))
                g.color = Color(0xFF7E9870.toInt())
                g.fill(Ellipse2D.Double(px - 6, groundY - 22, 32.0, 24.0))
                g.color = Color(0xFFAEC08C.toInt())
                g.fill(Ellipse2D.Double(px - 14, groundY - 30, 26.0, 22.0))
            }
        }

        // Vintage glowing streetlamps
        val lampH = if (compactMode) 48.0 else 124.0
        for (frac in metrics.streetLampFracs) {
            val lx = x + w * frac
            val ly = groundY - lampH
            g.color = withAlpha(argb(wash.structureInkArgb), 0.62f)
            g.stroke =
                BasicStroke(
                    if (compactMode) 2.2f else 3.2f,
                    BasicStroke.CAP_ROUND,
                    BasicStroke.JOIN_ROUND,
                )
            g.drawLine(lx.toInt(), groundY.toInt(), lx.toInt(), ly.toInt())
            g.drawLine((lx - 6).toInt(), (ly + 4).toInt(), (lx + 6).toInt(), (ly + 4).toInt())
            val gr = if (compactMode) 22f else 56f
            val gc = argb(wash.windowWarmGlowArgb)
            g.paint =
                RadialGradientPaint(
                    lx.toFloat(),
                    ly.toFloat(),
                    gr,
                    floatArrayOf(0f, 0.45f, 1f),
                    arrayOf(withAlpha(gc, 0.65f), withAlpha(gc, 0.16f), withAlpha(gc, 0f)),
                )
            g.fill(Ellipse2D.Double(lx - gr, ly - gr, (gr * 2).toDouble(), (gr * 2).toDouble()))
            g.color = gc
            g.fill(Ellipse2D.Double(lx - 5.5, ly - 5.5, 11.0, 11.0))
        }

        // Taller, richly detailed storefronts seated flush on promenade curb!
        val scale = if (compactMode) 0.64 else 1.44
        layout.structures.forEach { st ->
            val sx = x + (st.centerXPt / layout.canvasWidthPt) * w
            val sw = st.widthPt * scale * 1.42
            val sh = st.heightPt * scale * 1.42
            drawAwtStructure(g, st.structureId, sx, groundY, sw, sh, wash, phase)
        }

        // Wayfinder street-curb shimmer (+8m)
        layout.wayfinderShimmer?.let { sh ->
            val x0 = x + w * 0.68
            val x1 = x + w * 0.96
            g.color = withAlpha(argb(wash.lampCoreArgb), 0.85f)
            g.stroke =
                BasicStroke(
                    if (compactMode) 4f else 6f,
                    BasicStroke.CAP_ROUND,
                    BasicStroke.JOIN_ROUND,
                )
            g.drawLine(x0.toInt(), (curbBottom + 4).toInt(), x1.toInt(), (curbBottom + 4).toInt())
            if (!compactMode) {
                drawShadowRoundRect(
                    g,
                    x1 - 74,
                    curbBottom + 18,
                    68.0,
                    26.0,
                    26.0,
                    Color(0xFFFFFCF6.toInt()),
                    0.96f,
                )
                g.color = Color(0xFF8C3E3E.toInt())
                g.font = Font("SansSerif", Font.BOLD, 13)
                g.drawString("+${sh.delayMinutes}m →", (x1 - 62).toInt(), (curbBottom + 36).toInt())
            }
        }

        // Authentic-scale strolling animal friends walking along the cobblestone curb!
        layout.peerOrbs.forEach { orb ->
            val pose =
                HorizonArchitectureCatalog.computeWalkPose(
                    orb.peerId,
                    layout.expandFraction,
                    phase,
                    layout.reduceMotion,
                )
            val cx = x + ((orb.centerXPt + pose.xOffsetPt) / layout.canvasWidthPt) * w
            val ch = if (compactMode) 40.0 else 78.0
            val footY = groundY + (if (compactMode) 8.0 else 28.0) + pose.bobYPt * 1.4
            drawAwtFriendCharacter(g, cx, footY, ch, orb, wash, phase, !compactMode)
        }

        // Held envelope pebble — cleanly tucked inside resting curb corner & crisp light label on
        // dark twilight!
        layout.heldEnvelopePebble?.let { peb ->
            val px = x + (if (compactMode) 22.0 else 54.0)
            val py = if (compactMode) y + h - 32.0 else curbBottom + 84.0
            val pw = if (compactMode) 30.0 else 66.0
            val ph = if (compactMode) 20.0 else 44.0
            drawEnvelopePebble(g, px, py, pw, ph, peb.heldCount, isDarkPhase)
        }

        // Foreground stitched wax-sealed Parcel card (unfolded view)
        if (showParcel) {
            val pw = w - 64.0
            val ph = 84.0
            val px = x + 32.0
            val py = y + h - ph - 32.0
            drawShadowRoundRect(g, px, py, pw, ph, 26.0, Color(0xFFFFFCF6.toInt()), 0.96f)
            g.color = Color(0xFFF6C69E.toInt())
            g.fill(Ellipse2D.Double(px + 20, py + 17, 50.0, 50.0))
            g.color = Color(0xFF472C3B.toInt())
            g.font = Font("SansSerif", Font.BOLD, 24)
            g.drawString("V", (px + 37).toInt(), (py + 51).toInt())
            g.color = Color(0xFF23181A.toInt())
            g.font = Font("SansSerif", Font.BOLD, 20)
            g.drawString("Parcel #1 · Voice & Cutouts", (px + 86).toInt(), (py + 39).toInt())
            g.color = Color(0xFF6A5854.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 15)
            g.drawString(
                "3 quick things to try · under 60 sec",
                (px + 86).toInt(),
                (py + 62).toInt(),
            )
            g.color = Color(0xFFC24141.toInt())
            g.fill(RoundRectangle2D.Double(px + pw - 122, py + 21, 102.0, 42.0, 42.0, 42.0))
            g.color = Color(0xFFFAF7F2.toInt())
            g.font = Font("SansSerif", Font.BOLD, 16)
            g.drawString("Unwrap", (px + pw - 99).toInt(), (py + 48).toInt())
        }

        drawPaperGrain(
            g,
            x,
            y,
            w,
            h,
            if (isDarkPhase) Color(0xFFF2E2D9.toInt()) else argb(wash.structureInkArgb),
            if (isDarkPhase) 0.022f else 0.032f,
        )
        g.clip = prevClip
    }

    private fun drawAwtFriendCharacter(
        g: Graphics2D,
        cx: Double,
        footY: Double,
        h: Double,
        orb: co.fallsoft.vipi.horizon.HorizonPeerOrbLayout,
        wash: HorizonSkyWash,
        phase: Float,
        showLabel: Boolean,
    ) {
        val w = h * 0.56
        val ink = withAlpha(argb(wash.structureInkArgb), 0.78f)
        val arch = PromenadeFriendArchetype.fromSlot(orb.avatarSlot)

        if (orb.audioRippleRings > 0) {
            for (r in 0 until orb.audioRippleRings) {
                val lp = (phase + r * 0.45f) % 1f
                val rx = w * (0.65 + 0.85 * lp)
                val ry = rx * 0.28
                g.color = withAlpha(argb(wash.lampHaloArgb), (1f - lp) * 0.36f)
                g.fill(Ellipse2D.Double(cx - rx, footY - ry, rx * 2, ry * 2))
                g.color = withAlpha(ink, (1f - lp) * 0.48f)
                g.stroke = BasicStroke(1.4f)
                g.draw(Ellipse2D.Double(cx - rx, footY - ry, rx * 2, ry * 2))
            }
        }
        g.color = withAlpha(argb(wash.structureInkArgb), 0.20f)
        g.fill(Ellipse2D.Double(cx - w * 0.48, footY - h * 0.06, w * 0.96, h * 0.14))

        val (fur, sweater) =
            when (arch) {
                PromenadeFriendArchetype.FOX ->
                    Color(0xFFD98756.toInt()) to Color(0xFFE7D3B8.toInt())
                PromenadeFriendArchetype.BEAR ->
                    Color(0xFF9F7A61.toInt()) to Color(0xFFD98C82.toInt())
                PromenadeFriendArchetype.CAT ->
                    Color(0xFFEAE3E1.toInt()) to Color(0xFFE3C677.toInt())
                PromenadeFriendArchetype.OWL ->
                    Color(0xFFB39986.toInt()) to Color(0xFF8AA08D.toInt())
            }
        val cream = Color(0xFFFFF6EB.toInt())
        val st =
            BasicStroke(
                (h * 0.024).toFloat().coerceIn(1.1f, 2.0f),
                BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND,
            )

        if (arch == PromenadeFriendArchetype.FOX) {
            val tail =
                Path2D.Double().apply {
                    moveTo(cx - w * 0.10, footY - h * 0.26)
                    curveTo(
                        cx - w * 0.62,
                        footY - h * 0.22,
                        cx - w * 0.66,
                        footY - h * 0.48,
                        cx - w * 0.44,
                        footY - h * 0.52,
                    )
                    curveTo(
                        cx - w * 0.28,
                        footY - h * 0.42,
                        cx - w * 0.20,
                        footY - h * 0.36,
                        cx - w * 0.08,
                        footY - h * 0.30,
                    )
                    closePath()
                }
            g.color = fur
            g.fill(tail)
            g.color = ink
            g.stroke = st
            g.draw(tail)
            g.color = cream
            g.fill(Ellipse2D.Double(cx - w * 0.56, footY - h * 0.52, w * 0.18, w * 0.16))
        }
        g.color = ink
        g.stroke =
            BasicStroke(
                (w * 0.13).toFloat().coerceAtLeast(2.0f),
                BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND,
            )
        g.drawLine(
            (cx - w * 0.10).toInt(),
            (footY - h * 0.20).toInt(),
            (cx - w * 0.14).toInt(),
            (footY - h * 0.02).toInt(),
        )
        g.drawLine(
            (cx + w * 0.10).toInt(),
            (footY - h * 0.20).toInt(),
            (cx + w * 0.14).toInt(),
            (footY - h * 0.02).toInt(),
        )

        val body =
            RoundRectangle2D.Double(
                cx - w * 0.28,
                footY - h * 0.56,
                w * 0.56,
                h * 0.38,
                w * 0.24,
                w * 0.24,
            )
        g.color = sweater
        g.fill(body)
        g.color = ink
        g.stroke = st
        g.draw(body)

        val hy = footY - h * 0.72
        val hr = w * 0.34
        when (arch) {
            PromenadeFriendArchetype.FOX,
            PromenadeFriendArchetype.CAT,
            PromenadeFriendArchetype.OWL -> {
                for (sign in listOf(-1.0, 1.0)) {
                    val ear =
                        Path2D.Double().apply {
                            moveTo(cx + sign * hr * 0.12, hy - hr * 0.72)
                            lineTo(cx + sign * hr * 0.62, hy - hr * 1.24)
                            lineTo(cx + sign * hr * 0.78, hy - hr * 0.28)
                            closePath()
                        }
                    g.color = fur
                    g.fill(ear)
                    g.color = ink
                    g.stroke = st
                    g.draw(ear)
                }
            }
            PromenadeFriendArchetype.BEAR -> {
                for (sign in listOf(-1.0, 1.0)) {
                    g.color = fur
                    g.fill(
                        Ellipse2D.Double(
                            cx + sign * hr * 0.66 - hr * 0.36,
                            hy - hr * 0.72 - hr * 0.36,
                            hr * 0.72,
                            hr * 0.72,
                        )
                    )
                    g.color = ink
                    g.stroke = st
                    g.draw(
                        Ellipse2D.Double(
                            cx + sign * hr * 0.66 - hr * 0.36,
                            hy - hr * 0.72 - hr * 0.36,
                            hr * 0.72,
                            hr * 0.72,
                        )
                    )
                }
            }
        }
        val head = Ellipse2D.Double(cx - hr, hy - hr * 0.88, hr * 2, hr * 1.76)
        g.color = fur
        g.fill(head)
        g.color = ink
        g.stroke = st
        g.draw(head)
        if (arch == PromenadeFriendArchetype.OWL) {
            g.color = cream
            g.fill(Ellipse2D.Double(cx - hr * 0.56, hy - hr * 0.34, hr * 0.52, hr * 0.52))
            g.fill(Ellipse2D.Double(cx + hr * 0.04, hy - hr * 0.34, hr * 0.52, hr * 0.52))
            g.color = Color(0xFF9E7B4F.toInt())
            g.stroke = BasicStroke(1.3f)
            g.draw(Ellipse2D.Double(cx - hr * 0.56, hy - hr * 0.34, hr * 0.52, hr * 0.52))
            g.draw(Ellipse2D.Double(cx + hr * 0.04, hy - hr * 0.34, hr * 0.52, hr * 0.52))
        } else {
            g.color = cream
            g.fill(Ellipse2D.Double(cx - hr * 0.44, hy - hr * 0.04, hr * 1.06, hr * 0.66))
        }
        g.color = ink
        val er = (h * 0.026).coerceAtLeast(1.6)
        g.fill(Ellipse2D.Double(cx - hr * 0.24, hy - hr * 0.16, er * 2, er * 2))
        g.fill(Ellipse2D.Double(cx + hr * 0.20, hy - hr * 0.16, er * 2, er * 2))

        if (showLabel) {
            val tag = orb.displayName.substringBefore(' ')
            g.font = Font("SansSerif", Font.BOLD, 12)
            val tw = g.fontMetrics.stringWidth(tag) + 16.0
            drawShadowRoundRect(
                g,
                cx - tw * 0.5,
                footY + 6.0,
                tw,
                22.0,
                22.0,
                Color(0xFFFFFCF6.toInt()),
                0.92f,
            )
            g.color = Color(0xFF23181A.toInt())
            g.drawString(
                tag,
                (cx - g.fontMetrics.stringWidth(tag) * 0.5).toInt(),
                (footY + 21).toInt(),
            )
        }
    }

    private fun drawAwtStructure(
        g: Graphics2D,
        id: HorizonStructureId,
        cx: Double,
        baseY: Double,
        w: Double,
        h: Double,
        wash: HorizonSkyWash,
        phase: Float,
    ) {
        val recipe = HorizonArchitectureCatalog.recipeFor(id)
        val ink = withAlpha(argb(wash.structureInkArgb), 0.72f)
        val wall =
            argb(
                HorizonSceneGeometry.lerpArgb(
                    recipe.wallTintArgb,
                    wash.structureFillArgb,
                    if (wash.isSanctuaryDesaturated) 0.52f else 0.12f,
                )
            )
        val roof =
            argb(
                HorizonSceneGeometry.lerpArgb(
                    recipe.roofTintArgb,
                    wash.distantHillArgb,
                    if (wash.isSanctuaryDesaturated) 0.48f else 0.08f,
                )
            )
        val glowAlpha = HorizonArchitectureCatalog.resolvedWindowGlowAlpha(1.0f, recipe, wash)
        val glow = withAlpha(argb(wash.windowWarmGlowArgb), glowAlpha)
        val st =
            BasicStroke(
                (w * 0.011).toFloat().coerceIn(1.1f, 2.0f),
                BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND,
            )
        val deepLeaf = argb(recipe.foliageDeepArgb)
        val midLeaf = argb(recipe.foliageMidArgb)
        val lightLeaf = argb(recipe.foliageLightArgb)

        g.color = withAlpha(argb(wash.structureInkArgb), 0.18f)
        g.fill(Ellipse2D.Double(cx - w * 0.48, baseY - h * 0.05, w * 0.96, h * 0.11))

        when (id) {
            HorizonStructureId.CAFE_BAKERY -> {
                val left = cx - w * 0.38
                val bw = w * 0.76
                val wallTop = baseY - h * 0.62
                g.paint =
                    GradientPaint(
                        cx.toFloat(),
                        baseY.toFloat(),
                        withAlpha(glow, glowAlpha * 0.38f),
                        cx.toFloat(),
                        (baseY + h * 0.16).toFloat(),
                        withAlpha(glow, 0f),
                    )
                g.fill(
                    Path2D.Double().apply {
                        moveTo(cx - w * 0.28, baseY)
                        lineTo(cx + w * 0.24, baseY)
                        lineTo(cx + w * 0.36, baseY + h * 0.16)
                        lineTo(cx - w * 0.40, baseY + h * 0.16)
                        closePath()
                    }
                )
                val chimX = cx + w * 0.19
                val chim =
                    RoundRectangle2D.Double(
                        chimX - w * 0.04,
                        baseY - h * 0.92,
                        w * 0.08,
                        h * 0.22,
                        4.0,
                        4.0,
                    )
                g.color = roof
                g.fill(chim)
                g.color = ink
                g.stroke = st
                g.draw(chim)
                g.color = withAlpha(Color.WHITE, 0.56f)
                g.stroke = BasicStroke(3.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.draw(
                    CubicCurve2D.Double(
                        chimX,
                        baseY - h * 0.95,
                        chimX - 10,
                        baseY - h * 1.05,
                        chimX + 12,
                        baseY - h * 1.14,
                        chimX + 4,
                        baseY - h * 1.24,
                    )
                )
                val box = RoundRectangle2D.Double(left, wallTop, bw, h * 0.62, 6.0, 6.0)
                g.color = wall
                g.fill(box)
                g.color = ink
                g.stroke = st
                g.draw(box)
                val rf =
                    Path2D.Double().apply {
                        moveTo(left - w * 0.07, wallTop + 4)
                        lineTo(left + w * 0.05, baseY - h * 0.82)
                        lineTo(left + bw - w * 0.05, baseY - h * 0.82)
                        lineTo(left + bw + w * 0.07, wallTop + 4)
                        closePath()
                    }
                g.color = roof
                g.fill(rf)
                g.color = ink
                g.stroke = st
                g.draw(rf)
                for (t in 1..4) {
                    val rx = left + bw * (t / 5.0)
                    g.color = withAlpha(ink, 0.35f)
                    g.drawLine(
                        rx.toInt(),
                        (baseY - h * 0.80).toInt(),
                        (rx + (rx - cx) * 0.1).toInt(),
                        (wallTop + 2).toInt(),
                    )
                }
                val win =
                    RoundRectangle2D.Double(
                        left + w * 0.08,
                        baseY - h * 0.34,
                        w * 0.36,
                        h * 0.24,
                        12.0,
                        12.0,
                    )
                g.color = glow
                g.fill(win)
                g.color = withAlpha(Color.WHITE, 0.45f)
                g.fill(
                    RoundRectangle2D.Double(
                        left + w * 0.11,
                        baseY - h * 0.31,
                        w * 0.09,
                        h * 0.16,
                        4.0,
                        4.0,
                    )
                )
                g.color = ink
                g.stroke = st
                g.draw(win)
                g.drawLine(
                    (left + w * 0.26).toInt(),
                    (baseY - h * 0.34).toInt(),
                    (left + w * 0.26).toInt(),
                    (baseY - h * 0.10).toInt(),
                )
                g.drawLine(
                    (left + w * 0.08).toInt(),
                    (baseY - h * 0.22).toInt(),
                    (left + w * 0.44).toInt(),
                    (baseY - h * 0.22).toInt(),
                )
                val door =
                    RoundRectangle2D.Double(
                        left + w * 0.50,
                        baseY - h * 0.34,
                        w * 0.17,
                        h * 0.34,
                        10.0,
                        10.0,
                    )
                g.color = argb(recipe.trimAccentArgb)
                g.fill(door)
                g.color = glow
                g.fill(
                    RoundRectangle2D.Double(
                        left + w * 0.53,
                        baseY - h * 0.29,
                        w * 0.11,
                        h * 0.12,
                        4.0,
                        4.0,
                    )
                )
                g.color = Color(0xFFFFD87D.toInt())
                g.fill(Ellipse2D.Double(left + w * 0.62, baseY - h * 0.15, 4.0, 4.0))
                val segs =
                    HorizonArchitectureCatalog.awningScallopCenters(
                        (left - w * 0.06).toFloat(),
                        (left + bw + w * 0.06).toFloat(),
                        5,
                    )
                segs.forEachIndexed { idx, (s0, s1) ->
                    val band =
                        Path2D.Double().apply {
                            moveTo(s0.toDouble(), wallTop + h * 0.03)
                            lineTo(s1.toDouble(), wallTop + h * 0.03)
                            lineTo(s1.toDouble(), wallTop + h * 0.22)
                            quadTo(
                                ((s0 + s1) * 0.5).toDouble(),
                                wallTop + h * 0.30,
                                s0.toDouble(),
                                wallTop + h * 0.22,
                            )
                            closePath()
                        }
                    g.color = if (idx % 2 == 0) argb(recipe.awningPrimaryArgb) else wall
                    g.fill(band)
                    g.color = ink
                    g.stroke = st
                    g.draw(band)
                }
                // Potted olive tree + bistro table!
                g.color = deepLeaf
                g.fill(Ellipse2D.Double(left - w * 0.14, baseY - h * 0.24, w * 0.13, w * 0.13))
                g.color = lightLeaf
                g.fill(Ellipse2D.Double(left - w * 0.12, baseY - h * 0.28, w * 0.09, w * 0.09))
                g.color = roof
                g.fill(
                    RoundRectangle2D.Double(
                        left - w * 0.12,
                        baseY - h * 0.12,
                        w * 0.09,
                        h * 0.12,
                        3.0,
                        3.0,
                    )
                )
                g.color = ink
                g.stroke = st
                g.drawLine(
                    (cx + w * 0.45).toInt(),
                    baseY.toInt(),
                    (cx + w * 0.45).toInt(),
                    (baseY - h * 0.14).toInt(),
                )
                g.drawLine(
                    (cx + w * 0.39).toInt(),
                    (baseY - h * 0.14).toInt(),
                    (cx + w * 0.51).toInt(),
                    (baseY - h * 0.14).toInt(),
                )
            }
            HorizonStructureId.PARK -> {
                // Curved stone footpath
                val walk =
                    Path2D.Double().apply {
                        moveTo(cx - w * 0.46, baseY + 2)
                        curveTo(
                            cx - w * 0.12,
                            baseY - 10,
                            cx + w * 0.18,
                            baseY + 8,
                            cx + w * 0.48,
                            baseY - 2,
                        )
                    }
                g.color = withAlpha(wall, 0.72f)
                g.stroke =
                    BasicStroke((h * 0.07).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.draw(walk)
                // Branching bark trunks
                g.color = argb(recipe.roofTintArgb)
                g.stroke =
                    BasicStroke(
                        (w * 0.044).toFloat().coerceAtLeast(3f),
                        BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND,
                    )
                g.draw(
                    Path2D.Double().apply {
                        moveTo(cx - w * 0.22, baseY)
                        quadTo(cx - w * 0.18, baseY - h * 0.26, cx - w * 0.19, baseY - h * 0.52)
                        moveTo(cx - w * 0.19, baseY - h * 0.30)
                        lineTo(cx - w * 0.30, baseY - h * 0.46)
                        moveTo(cx - w * 0.19, baseY - h * 0.34)
                        lineTo(cx - w * 0.10, baseY - h * 0.46)
                    }
                )
                g.draw(
                    Path2D.Double().apply {
                        moveTo(cx + w * 0.21, baseY)
                        quadTo(cx + w * 0.19, baseY - h * 0.22, cx + w * 0.20, baseY - h * 0.46)
                        moveTo(cx + w * 0.20, baseY - h * 0.28)
                        lineTo(cx + w * 0.29, baseY - h * 0.42)
                    }
                )
                for (puff in HorizonArchitectureCatalog.parkCanopyPuffs()) {
                    val r = h * puff.radiusFrac
                    val px = cx + w * puff.dxFrac
                    val py = baseY + h * puff.dyFrac
                    g.color =
                        when (puff.tier) {
                            0 -> deepLeaf
                            1 -> midLeaf
                            else -> lightLeaf
                        }
                    g.fill(Ellipse2D.Double(px - r, py - r, r * 2, r * 2))
                    if (puff.tier == 1) {
                        g.color = withAlpha(ink, 0.36f)
                        g.stroke = st
                        g.draw(Arc2D.Double(px - r, py - r, r * 2, r * 2, 100.0, 120.0, Arc2D.OPEN))
                    }
                }
                // Vintage park lantern + slatted wooden bench
                g.color = ink
                g.stroke = BasicStroke(2.2f)
                g.drawLine(cx.toInt(), baseY.toInt(), cx.toInt(), (baseY - h * 0.42).toInt())
                g.paint =
                    RadialGradientPaint(
                        cx.toFloat(),
                        (baseY - h * 0.42).toFloat(),
                        24f,
                        floatArrayOf(0f, 1f),
                        arrayOf(withAlpha(glow, 0.72f), withAlpha(glow, 0f)),
                    )
                g.fill(Ellipse2D.Double(cx - 24, baseY - h * 0.42 - 24, 48.0, 48.0))
                g.color = glow
                g.fill(Ellipse2D.Double(cx - 5.5, baseY - h * 0.42 - 5.5, 11.0, 11.0))
                g.color = argb(recipe.roofTintArgb)
                g.stroke = BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.drawLine(
                    (cx - w * 0.14).toInt(),
                    (baseY - h * 0.09).toInt(),
                    (cx + w * 0.10).toInt(),
                    (baseY - h * 0.09).toInt(),
                )
                g.drawLine(
                    (cx - w * 0.14).toInt(),
                    (baseY - h * 0.15).toInt(),
                    (cx + w * 0.10).toInt(),
                    (baseY - h * 0.15).toInt(),
                )
                g.color = ink
                g.stroke = BasicStroke(1.8f)
                g.drawLine(
                    (cx - w * 0.11).toInt(),
                    (baseY - h * 0.09).toInt(),
                    (cx - w * 0.11).toInt(),
                    baseY.toInt(),
                )
                g.drawLine(
                    (cx + w * 0.07).toInt(),
                    (baseY - h * 0.09).toInt(),
                    (cx + w * 0.07).toInt(),
                    baseY.toInt(),
                )
                // Drifting blossom petals
                g.color = Color(0xFFF3C6C1.toInt())
                g.fill(Ellipse2D.Double(cx - w * 0.10, baseY - h * 0.56 + phase * 18, 5.0, 5.0))
                g.color = Color(0xFFFFEAB5.toInt())
                g.fill(Ellipse2D.Double(cx + w * 0.14, baseY - h * 0.48 + phase * 12, 4.5, 4.5))
            }
            HorizonStructureId.LIBRARY -> {
                val left = cx - w * 0.38
                val bw = w * 0.76
                val wallTop = baseY - h * 0.56
                g.color = roof
                g.fill(
                    Arc2D.Double(
                        cx - w * 0.22,
                        baseY - h * 0.88,
                        w * 0.44,
                        h * 0.64,
                        0.0,
                        180.0,
                        Arc2D.CHORD,
                    )
                )
                g.color = ink
                g.stroke = st
                g.draw(
                    Arc2D.Double(
                        cx - w * 0.22,
                        baseY - h * 0.88,
                        w * 0.44,
                        h * 0.64,
                        0.0,
                        180.0,
                        Arc2D.OPEN,
                    )
                )
                g.drawLine(
                    cx.toInt(),
                    (baseY - h * 0.88).toInt(),
                    cx.toInt(),
                    (baseY - h * 0.99).toInt(),
                )
                val body = RoundRectangle2D.Double(left, wallTop, bw, h * 0.56, 6.0, 6.0)
                g.color = wall
                g.fill(body)
                g.color = ink
                g.stroke = st
                g.draw(body)
                val cornice =
                    RoundRectangle2D.Double(
                        left - w * 0.05,
                        wallTop - h * 0.05,
                        bw + w * 0.10,
                        h * 0.08,
                        3.0,
                        3.0,
                    )
                g.color = roof
                g.fill(cornice)
                g.color = ink
                g.stroke = st
                g.draw(cornice)
                for (i in -1..1) {
                    val wx = cx + i * w * 0.21 - w * 0.065
                    val win =
                        RoundRectangle2D.Double(
                            wx,
                            baseY - h * 0.40,
                            w * 0.13,
                            h * 0.28,
                            w * 0.12,
                            w * 0.12,
                        )
                    g.color = glow
                    g.fill(win)
                    g.color = ink
                    g.stroke = st
                    g.draw(win)
                    g.drawLine(
                        (wx + w * 0.065).toInt(),
                        (baseY - h * 0.40).toInt(),
                        (wx + w * 0.065).toInt(),
                        (baseY - h * 0.12).toInt(),
                    )
                }
                g.color = wall
                g.fill(
                    RoundRectangle2D.Double(
                        cx - w * 0.26,
                        baseY - h * 0.05,
                        w * 0.52,
                        h * 0.07,
                        3.0,
                        3.0,
                    )
                )
                g.color = midLeaf
                g.fill(Ellipse2D.Double(left - w * 0.09, baseY - h * 0.18, w * 0.12, w * 0.12))
                g.fill(Ellipse2D.Double(left + bw - w * 0.03, baseY - h * 0.18, w * 0.12, w * 0.12))
            }
            HorizonStructureId.TRAIN_SUBWAY -> {
                // Perspective iron rails + wooden sleepers
                g.color = withAlpha(argb(recipe.trimAccentArgb), 0.55f)
                g.stroke = BasicStroke(3.2f)
                for (s in -4..4) {
                    val sx = cx + s * w * 0.10
                    g.drawLine(
                        sx.toInt(),
                        (baseY + 2).toInt(),
                        (sx + 6).toInt(),
                        (baseY + 12).toInt(),
                    )
                }
                g.color = withAlpha(ink, 0.65f)
                g.stroke = BasicStroke(2.2f)
                g.drawLine(
                    (cx - w * 0.48).toInt(),
                    (baseY + 5).toInt(),
                    (cx + w * 0.48).toInt(),
                    (baseY + 5).toInt(),
                )
                g.color = wall
                g.fill(
                    RoundRectangle2D.Double(
                        cx - w * 0.44,
                        baseY - h * 0.10,
                        w * 0.88,
                        h * 0.10,
                        4.0,
                        4.0,
                    )
                )
                g.color = argb(recipe.trimAccentArgb)
                g.stroke = BasicStroke(3.6f)
                g.drawLine(
                    (cx - w * 0.28).toInt(),
                    (baseY - h * 0.10).toInt(),
                    (cx - w * 0.28).toInt(),
                    (baseY - h * 0.60).toInt(),
                )
                g.drawLine(
                    (cx + w * 0.28).toInt(),
                    (baseY - h * 0.10).toInt(),
                    (cx + w * 0.28).toInt(),
                    (baseY - h * 0.60).toInt(),
                )
                val canopy =
                    Path2D.Double().apply {
                        moveTo(cx - w * 0.42, baseY - h * 0.56)
                        curveTo(
                            cx - w * 0.22,
                            baseY - h * 0.90,
                            cx + w * 0.22,
                            baseY - h * 0.90,
                            cx + w * 0.42,
                            baseY - h * 0.56,
                        )
                        closePath()
                    }
                g.color = roof
                g.fill(canopy)
                g.color = ink
                g.stroke = st
                g.draw(canopy)
                for (r in -2..2) {
                    val rx = cx + r * w * 0.13
                    g.color = withAlpha(ink, 0.30f)
                    g.drawLine(
                        rx.toInt(),
                        (baseY - h * 0.80).toInt(),
                        rx.toInt(),
                        (baseY - h * 0.56).toInt(),
                    )
                }
                val sign =
                    RoundRectangle2D.Double(
                        cx - w * 0.14,
                        baseY - h * 0.49,
                        w * 0.28,
                        h * 0.10,
                        4.0,
                        4.0,
                    )
                g.color = wall
                g.fill(sign)
                g.color = ink
                g.stroke = st
                g.draw(sign)
                g.color = glow
                g.fill(Ellipse2D.Double(cx - 6, baseY - h * 0.59, 12.0, 12.0))
                g.color = argb(recipe.trimAccentArgb)
                g.stroke = BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.drawLine(
                    (cx - w * 0.15).toInt(),
                    (baseY - h * 0.21).toInt(),
                    (cx + w * 0.15).toInt(),
                    (baseY - h * 0.21).toInt(),
                )
            }
            HorizonStructureId.MARKET_BAZAAR -> {
                g.color = argb(recipe.trimAccentArgb)
                g.stroke = BasicStroke(2.8f)
                for (p in listOf(-0.38, -0.05, 0.05, 0.38)) g.drawLine(
                    (cx + w * p).toInt(),
                    baseY.toInt(),
                    (cx + w * p).toInt(),
                    (baseY - h * 0.56).toInt(),
                )
                // Fairy-light festoon garland!
                g.color = withAlpha(ink, 0.45f)
                g.stroke = BasicStroke(1.3f)
                g.draw(
                    CubicCurve2D.Double(
                        cx - w * 0.38,
                        baseY - h * 0.46,
                        cx - w * 0.12,
                        baseY - h * 0.32,
                        cx + w * 0.12,
                        baseY - h * 0.32,
                        cx + w * 0.38,
                        baseY - h * 0.46,
                    )
                )
                for (i in 1..5) {
                    val t = i / 6.0
                    g.color = glow
                    g.fill(
                        Ellipse2D.Double(
                            cx - w * 0.38 + w * 0.76 * t - 4,
                            baseY - h * 0.46 + sin(t * PI) * h * 0.09 - 4,
                            8.0,
                            8.0,
                        )
                    )
                }
                g.color = wall
                g.fill(
                    RoundRectangle2D.Double(
                        cx - w * 0.38,
                        baseY - h * 0.22,
                        w * 0.32,
                        h * 0.22,
                        4.0,
                        4.0,
                    )
                )
                g.fill(
                    RoundRectangle2D.Double(
                        cx + w * 0.06,
                        baseY - h * 0.22,
                        w * 0.32,
                        h * 0.22,
                        4.0,
                        4.0,
                    )
                )
                g.color = ink
                g.stroke = st
                g.draw(
                    RoundRectangle2D.Double(
                        cx - w * 0.38,
                        baseY - h * 0.22,
                        w * 0.32,
                        h * 0.22,
                        4.0,
                        4.0,
                    )
                )
                g.draw(
                    RoundRectangle2D.Double(
                        cx + w * 0.06,
                        baseY - h * 0.22,
                        w * 0.32,
                        h * 0.22,
                        4.0,
                        4.0,
                    )
                )
                g.color = Color(0xFFD9695F.toInt())
                g.fill(Ellipse2D.Double(cx - w * 0.31, baseY - h * 0.28, w * 0.09, w * 0.09))
                g.color = Color(0xFFE7AD54.toInt())
                g.fill(Ellipse2D.Double(cx - w * 0.21, baseY - h * 0.28, w * 0.08, w * 0.08))
                g.color = Color(0xFF88A66F.toInt())
                g.fill(Ellipse2D.Double(cx + w * 0.16, baseY - h * 0.28, w * 0.09, w * 0.09))
                for ((a0, a1, col) in
                    listOf(
                        Triple(-0.44, -0.01, roof),
                        Triple(0.01, 0.44, argb(recipe.awningPrimaryArgb)),
                    )) {
                    val segs =
                        HorizonArchitectureCatalog.awningScallopCenters(
                            (cx + w * a0).toFloat(),
                            (cx + w * a1).toFloat(),
                            4,
                        )
                    segs.forEachIndexed { idx, (s0, s1) ->
                        val band =
                            Path2D.Double().apply {
                                moveTo(s0.toDouble(), baseY - h * 0.72)
                                lineTo(s1.toDouble(), baseY - h * 0.72)
                                lineTo(s1.toDouble(), baseY - h * 0.50)
                                quadTo(
                                    ((s0 + s1) * 0.5).toDouble(),
                                    baseY - h * 0.42,
                                    s0.toDouble(),
                                    baseY - h * 0.50,
                                )
                                closePath()
                            }
                        g.color = if (idx % 2 == 0) col else wall
                        g.fill(band)
                        g.color = ink
                        g.stroke = st
                        g.draw(band)
                    }
                }
            }
            else -> {
                val left = cx - w * 0.32
                val bw = w * 0.64
                val wallTop = baseY - h * 0.52
                // Stone chimney + curl
                val chimX = cx + w * 0.17
                val chim =
                    RoundRectangle2D.Double(
                        chimX - w * 0.045,
                        baseY - h * 0.90,
                        w * 0.09,
                        h * 0.26,
                        3.0,
                        3.0,
                    )
                g.color = roof
                g.fill(chim)
                g.color = ink
                g.stroke = st
                g.draw(chim)
                if (id == HorizonStructureId.HOME) {
                    g.color = withAlpha(Color.WHITE, 0.55f)
                    g.stroke = BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                    g.draw(
                        CubicCurve2D.Double(
                            chimX,
                            baseY - h * 0.92,
                            chimX - 8,
                            baseY - h * 1.02,
                            chimX + 10,
                            baseY - h * 1.10,
                            chimX + 3,
                            baseY - h * 1.18,
                        )
                    )
                }
                val body =
                    Path2D.Double().apply {
                        moveTo(left, baseY)
                        lineTo(left, wallTop)
                        lineTo(cx, baseY - h * 0.84)
                        lineTo(left + bw, wallTop)
                        lineTo(left + bw, baseY)
                        closePath()
                    }
                g.color = wall
                g.fill(body)
                g.color = ink
                g.stroke = st
                g.draw(body)
                val rf =
                    Path2D.Double().apply {
                        moveTo(left - w * 0.08, wallTop + 6)
                        lineTo(cx, baseY - h * 0.89)
                        lineTo(left + bw + w * 0.08, wallTop + 6)
                        lineTo(left + bw + 4, wallTop + 14)
                        lineTo(cx, baseY - h * 0.78)
                        lineTo(left - 4, wallTop + 14)
                        closePath()
                    }
                g.color = roof
                g.fill(rf)
                g.color = ink
                g.stroke = st
                g.draw(rf)
                val win =
                    RoundRectangle2D.Double(
                        cx - w * 0.21,
                        baseY - h * 0.35,
                        w * 0.20,
                        h * 0.20,
                        6.0,
                        6.0,
                    )
                g.color = glow
                g.fill(win)
                g.color = ink
                g.stroke = st
                g.draw(win)
                g.drawLine(
                    (cx - w * 0.11).toInt(),
                    (baseY - h * 0.35).toInt(),
                    (cx - w * 0.11).toInt(),
                    (baseY - h * 0.15).toInt(),
                )
                // Flower box beneath window
                g.color = roof
                g.fill(
                    RoundRectangle2D.Double(
                        cx - w * 0.23,
                        baseY - h * 0.15,
                        w * 0.24,
                        h * 0.045,
                        3.0,
                        3.0,
                    )
                )
                g.color = Color(0xFFF3C6C1.toInt())
                g.fill(Ellipse2D.Double(cx - w * 0.19, baseY - h * 0.18, 6.0, 6.0))
                g.color = Color(0xFFFFEAB5.toInt())
                g.fill(Ellipse2D.Double(cx - w * 0.09, baseY - h * 0.18, 6.0, 6.0))
                // Attic round window
                g.color = withAlpha(glow, glowAlpha * 0.75f)
                g.fill(Ellipse2D.Double(cx - w * 0.06, baseY - h * 0.67, w * 0.12, w * 0.12))
                g.color = ink
                g.stroke = st
                g.draw(Ellipse2D.Double(cx - w * 0.06, baseY - h * 0.67, w * 0.12, w * 0.12))
                val door =
                    RoundRectangle2D.Double(
                        cx + w * 0.05,
                        baseY - h * 0.30,
                        w * 0.16,
                        h * 0.30,
                        12.0,
                        12.0,
                    )
                g.color = argb(recipe.trimAccentArgb)
                g.fill(door)
                g.color = Color(0xFFFFD87D.toInt())
                g.fill(Ellipse2D.Double(cx + w * 0.16, baseY - h * 0.15, 4.0, 4.0))
                // Flanking garden bush clusters
                g.color = deepLeaf
                g.fill(Ellipse2D.Double(left - w * 0.12, baseY - h * 0.14, w * 0.14, w * 0.12))
                g.color = lightLeaf
                g.fill(Ellipse2D.Double(left + bw - w * 0.02, baseY - h * 0.12, w * 0.12, w * 0.10))
            }
        }
    }

    private fun drawStackedBroadcastBubble(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        monos: List<String>,
    ) {
        g.color = withAlpha(Color(0xFF3D2232.toInt()), 0.10f)
        g.fill(RoundRectangle2D.Double(x + 4, y + 10, w, h, 26.0, 26.0))
        val tr = g.transform
        g.rotate(Math.toRadians(-5.0), x + w * 0.5, y + h * 0.5)
        g.color = withAlpha(Color(0xFFF6EFE6.toInt()), 0.84f)
        g.fill(RoundRectangle2D.Double(x - 10, y + 6, w, h, 24.0, 24.0))
        g.transform = tr
        g.color = withAlpha(Color(0xFFFFFCF6.toInt()), 0.96f)
        g.fill(RoundRectangle2D.Double(x, y, w, h, 24.0, 24.0))
        // Crisp intentional preview lines inside the frosted Broadcast thought-bubble
        g.color = Color(0xFF472C3B.toInt())
        g.font = Font("SansSerif", Font.BOLD, 12)
        g.drawString("Broadcasts · ↑ +1", (x + 16).toInt(), (y + 30).toInt())
        g.color = Color(0xFF6A5854.toInt())
        g.font = Font("SansSerif", Font.PLAIN, 11)
        g.drawString("Coffee walk by the river", (x + 16).toInt(), (y + 52).toInt())
        g.color = withAlpha(Color(0xFFE2D5CA.toInt()), 0.85f)
        g.fill(RoundRectangle2D.Double(x + 16, y + 66, w - 58, 7.0, 7.0, 7.0))
        g.fill(Ellipse2D.Double(x + w * 0.44, y + h + 8, 12.0, 12.0))
        g.fill(Ellipse2D.Double(x + w * 0.39, y + h + 24, 7.0, 7.0))
        monos.take(3).forEachIndexed { idx, mono ->
            val bx = x + w - 22.0
            val by = y + 8.0 + idx * 30.0
            g.color =
                listOf(
                    Color(0xFFF4CEC6.toInt()),
                    Color(0xFFDDE5DC.toInt()),
                    Color(0xFFE7D3E3.toInt()),
                )[idx % 3]
            g.fill(Ellipse2D.Double(bx, by, 32.0, 32.0))
            g.color = Color.WHITE
            g.stroke = BasicStroke(2.2f)
            g.draw(Ellipse2D.Double(bx, by, 32.0, 32.0))
            g.color = Color(0xFF2B1C1E.toInt())
            g.font = Font("SansSerif", Font.BOLD, 11)
            g.drawString(mono, (bx + 8).toInt(), (by + 20).toInt())
        }
    }

    private fun drawEnvelopePebble(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        count: Int,
        isDarkBg: Boolean,
    ) {
        drawShadowRoundRect(g, x, y, w, h, 9.0, Color(0xFFFFFCF4.toInt()), 0.96f)
        g.color = Color(0xFF6A483E.toInt())
        g.stroke = BasicStroke(1.5f)
        g.drawLine((x + 5).toInt(), (y + 5).toInt(), (x + w * 0.5).toInt(), (y + h * 0.58).toInt())
        g.drawLine(
            (x + w - 5).toInt(),
            (y + 5).toInt(),
            (x + w * 0.5).toInt(),
            (y + h * 0.58).toInt(),
        )
        g.color = Color(0xFFC24141.toInt())
        g.fill(Ellipse2D.Double(x + w * 0.5 - 5, y + h * 0.58 - 5, 10.0, 10.0))
        g.color = if (isDarkBg) Color(0xFFF6EBE4.toInt()) else Color(0xFF23181A.toInt())
        g.font = Font("SansSerif", Font.BOLD, if (w < 44) 11 else 14)
        g.drawString("×$count", (x + w + 7).toInt(), (y + h * 0.68).toInt())
    }

    private fun drawMockChatList(g: Graphics2D, x: Double, y: Double, w: Double, h: Double) {
        val rows =
            listOf(
                Triple("Maya Lin", "Bonjour ! Morning coffee at 9?", "07:24"),
                Triple("Family Kitchen", "Weekend market checklist ready", "Yesterday"),
                Triple("Kenji Sato", "Voice note · 0:14 · Offline caption", "Yesterday"),
                Triple("Sofia Alvarez", "¡Nos vemos en el parque esta tarde!", "Thu"),
                Triple("Noor Rahman", "Trip Planner · Autumn Kyoto dates", "Wed"),
                Triple("Layla Haddad", "Shared a photo · Instant immersion", "Tue"),
                Triple("Amir Haddad", "Reading chapter 3 at the library", "Mon"),
            )
        var cy = y + 20.0
        rows.forEachIndexed { idx, (name, msg, time) ->
            if (cy > y + h - 40) return@forEachIndexed
            val pal = listOf(0xFFE7D3E3, 0xFFDDE5DC, 0xFFD5DFCF, 0xFFF3CFCC)[idx % 4].toInt()
            g.color = Color(pal)
            g.fill(Ellipse2D.Double(x + 26, cy, 54.0, 54.0))
            g.color = Color(0xFF23181A.toInt())
            g.font = Font("SansSerif", Font.BOLD, 17)
            g.drawString(
                name.split(" ").map { it.first() }.joinToString(""),
                (x + 40).toInt(),
                (cy + 33).toInt(),
            )
            g.font = Font("SansSerif", Font.BOLD, 19)
            g.drawString(name, (x + 98).toInt(), (cy + 23).toInt())
            g.color = Color(0xFF6A5854.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 16)
            g.drawString(msg, (x + 98).toInt(), (cy + 47).toInt())
            g.font = Font("SansSerif", Font.PLAIN, 14)
            g.drawString(time, (x + w - 92).toInt(), (cy + 23).toInt())
            g.color = withAlpha(Color(0xFFE2D9CE.toInt()), 0.55f)
            g.fillRect((x + 98).toInt(), (cy + 76).toInt(), (w - 124).toInt(), 1)
            cy += 108.0
        }
    }

    private fun drawParcelUnwrapScreen(g: Graphics2D, x: Double, y: Double, w: Double, h: Double) {
        drawShadowRoundRect(g, x, y, w, h, 30.0, Color(0xFFFFFDF9.toInt()), 0.98f)
        g.color = Color(0xFFF6C69E.toInt())
        g.fill(Ellipse2D.Double(x + 26, y + 26, 48.0, 48.0))
        g.color = Color(0xFF2B1C1E.toInt())
        g.font = Font("SansSerif", Font.BOLD, 22)
        g.drawString("V", (x + 42).toInt(), (y + 57).toInt())
        g.font = Font("SansSerif", Font.BOLD, 21)
        g.drawString("Parcel #1 · Voice & Cutouts", (x + 88).toInt(), (y + 46).toInt())
        g.color = Color(0xFF6A5854.toInt())
        g.font = Font("SansSerif", Font.PLAIN, 15)
        g.drawString("3 quick things to try · under 60 sec", (x + 88).toInt(), (y + 68).toInt())
        g.color = Color(0xFFC24141.toInt())
        g.fill(RoundRectangle2D.Double(x + 26, y + 98, (w - 110) * 0.34, 8.0, 8.0, 8.0))
        g.color = Color(0xFFE9DED2.toInt())
        g.fill(
            RoundRectangle2D.Double(
                x + 26 + (w - 110) * 0.36,
                y + 98,
                (w - 110) * 0.64,
                8.0,
                8.0,
                8.0,
            )
        )
        val items =
            listOf(
                Triple(
                    "1 · Walkie-Talkie PTT",
                    "Hold the tactile puck; slide up to translate.",
                    true,
                ),
                Triple(
                    "2 · 15s Instant Video Circle",
                    "Extend leading swipe to frame a quiet loop.",
                    false,
                ),
                Triple(
                    "3 · On-Device Cutout Sticker",
                    "Long-press any photo subject offline.",
                    false,
                ),
            )
        var cy = y + 132.0
        items.forEachIndexed { idx, (title, desc, done) ->
            g.color = Color(0xFFF3ECE3.toInt())
            g.fill(RoundRectangle2D.Double(x + 26, cy, w - 52, 240.0, 24.0, 24.0))
            // Minimalist icon badge
            g.color =
                if (idx == 0) Color(0xFFF4CEC6.toInt())
                else if (idx == 1) Color(0xFFE7D3E3.toInt()) else Color(0xFFF3E2B8.toInt())
            g.fill(Ellipse2D.Double(x + 48, cy + 114, 48.0, 48.0))
            g.color = Color(0xFF472C3B.toInt())
            g.font = Font("SansSerif", Font.BOLD, 18)
            g.drawString(listOf("ılı", "◉", "✦")[idx], (x + 62).toInt(), (cy + 145).toInt())
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.BOLD, 19)
            g.drawString(title, (x + 48).toInt(), (cy + 46).toInt())
            g.color = Color(0xFF57534E.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 16)
            g.drawString(desc, (x + 48).toInt(), (cy + 78).toInt())
            g.color = if (done) Color(0xFFF3D89A.toInt()) else Color(0xFFC24141.toInt())
            g.fill(RoundRectangle2D.Double(x + w - 216, cy + 114, 164.0, 48.0, 48.0, 48.0))
            g.color = if (done) Color(0xFF3E2D1A.toInt()) else Color(0xFFFAF7F2.toInt())
            g.font = Font("SansSerif", Font.BOLD, 15)
            g.drawString(
                if (done) "✓  Tried" else "Try it here",
                (x + w - 172).toInt(),
                (cy + 144).toInt(),
            )
            cy += 268.0
        }
        // Calm archive footer
        g.color = Color(0xFF6A5854.toInt())
        g.font = Font("SansSerif", Font.PLAIN, 14)
        g.drawString(
            "Archived quietly in Me & Atlas · 0 badge delta",
            (x + 28).toInt(),
            (y + h - 42).toInt(),
        )
        g.color = Color(0xFF5F3543.toInt())
        g.fill(RoundRectangle2D.Double(x + w - 134, y + h - 68, 108.0, 42.0, 42.0, 42.0))
        g.color = Color(0xFFFAF7F2.toInt())
        g.font = Font("SansSerif", Font.BOLD, 15)
        g.drawString("Done", (x + w - 99).toInt(), (y + h - 41).toInt())
    }

    private fun renderFloorMinus1Proof(out: File) {
        val (img, g) = newCanvas()
        g.color = Color(0xFFFAF5ED.toInt())
        g.fillRect(0, 0, 2880, 1920)
        drawPaperGrain(g, 0.0, 0.0, 2880.0, 1920.0, Color(0xFF3D2A2E.toInt()), 0.025f)

        g.color = Color(0xFF23181A.toInt())
        g.font = Font("SansSerif", Font.BOLD, 42)
        g.drawString(
            "Floor -1 Editorial De-Carded Proof  ·  \"Me\", [ ⊞ ] Atlas & Alone Time Sanctuary",
            82,
            82,
        )
        g.color = Color(0xFF6A5854.toInt())
        g.font = Font("SansSerif", Font.PLAIN, 22)
        g.drawString(
            "Zero repetitive 1px boxes · Warm cotton-paper grain · Soft ambient elevation · Hairline ink rules · Concentric breathing moon-halo",
            82,
            118,
        )

        val themes =
            listOf(
                MeSpaceAppTheme.GUAVA_CREAM to "Guava Cream",
                MeSpaceAppTheme.WARM_ESPRESSO to "Warm Espresso",
                MeSpaceAppTheme.CEDAR_DUSK to "Cedar Dusk",
                MeSpaceAppTheme.MIST_PAPER to "Mist Paper",
            )
        themes.forEachIndexed { idx, (th, name) ->
            val sx = 82.0 + idx * 684.0
            val sy = 152.0
            val sw = 656.0
            val sh = 112.0
            drawShadowRoundRect(g, sx, sy, sw, sh, 22.0, argb(th.canvasArgb), 1f)
            g.color = argb(th.inkArgb)
            g.font = Font("SansSerif", Font.BOLD, 22)
            g.drawString(name, (sx + 28).toInt(), (sy + 48).toInt())
            g.color = argb(th.secondaryInkArgb)
            g.font = Font("SansSerif", Font.PLAIN, 16)
            g.drawString(
                "Free for everyone · Horizon Sky paired",
                (sx + 28).toInt(),
                (sy + 78).toInt(),
            )
            g.paint =
                LinearGradientPaint(
                    (sx + sw - 210).toFloat(),
                    (sy + 26).toFloat(),
                    (sx + sw - 68).toFloat(),
                    (sy + 86).toFloat(),
                    floatArrayOf(0f, 0.5f, 1f),
                    arrayOf(
                        argb(th.horizonSky.skyTopArgb),
                        argb(th.horizonSky.skyMidArgb),
                        argb(th.horizonSky.skyHorizonArgb),
                    ),
                )
            g.fill(RoundRectangle2D.Double(sx + sw - 210, sy + 26, 140.0, 60.0, 20.0, 20.0))
            g.color = argb(th.accentSwatchArgb)
            g.fill(Ellipse2D.Double(sx + sw - 52, sy + 42, 28.0, 28.0))
        }

        val pw = 856.0
        val ph = 1540.0
        val py = 304.0

        // Phone 1: De-Carded "Me" Endless Scroll
        drawPhoneFrame(g, 82.0, py, pw, ph, Color(0xFFFAF7F2.toInt())) { ix, iy, iw, ih ->
            g.paint =
                LinearGradientPaint(
                    ix.toFloat(),
                    iy.toFloat(),
                    ix.toFloat(),
                    (iy + 260).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0xFFF5C6B8.toInt()), Color(0xFFFAF7F2.toInt())),
                )
            g.fillRect(ix.toInt(), iy.toInt(), iw.toInt(), ih.toInt())
            drawPaperGrain(g, ix, iy, iw, ih, Color(0xFF1C1917.toInt()), 0.025f)
            drawShadowRoundRect(
                g,
                ix + 24,
                iy + 26,
                138.0,
                48.0,
                48.0,
                Color(0xFFFFFDF9.toInt()),
                0.78f,
            )
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.BOLD, 17)
            g.drawString("← Mirror", (ix + 54).toInt(), (iy + 56).toInt())
            g.font = Font("SansSerif", Font.BOLD, 28)
            g.drawString("Me", (ix + iw * 0.5 - 22).toInt(), (iy + 54).toInt())
            g.color = Color(0xFF57534E.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 14)
            g.drawString("Guava Cream", (ix + iw * 0.5 - 46).toInt(), (iy + 76).toInt())
            drawShadowRoundRect(
                g,
                ix + iw - 236,
                iy + 26,
                166.0,
                48.0,
                48.0,
                Color(0xFFFFFDF9.toInt()),
                0.78f,
            )
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.BOLD, 16)
            g.drawString("Alone Time →", (ix + iw - 206).toInt(), (iy + 56).toInt())
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.BOLD, 24)
            g.drawString("⋯", (ix + iw - 54).toInt(), (iy + 56).toInt())
            // Subheader + Hold-to-reveal pill
            g.color = Color(0xFF57534E.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 15)
            g.drawString(
                "Private offline journal, rhythm & settings",
                (ix + 26).toInt(),
                (iy + 114).toInt(),
            )
            drawShadowRoundRect(
                g,
                ix + iw - 154,
                iy + 94,
                128.0,
                32.0,
                32.0,
                Color(0xFFFFFDF9.toInt()),
                0.78f,
            )
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.BOLD, 13)
            g.drawString("Hold to reveal", (ix + iw - 134).toInt(), (iy + 115).toInt())
            g.color = withAlpha(Color(0xFFE2D9CE.toInt()), 0.65f)
            g.fillRect((ix + 24).toInt(), (iy + 140).toInt(), (iw - 48).toInt(), 1)
            // Hairline Undo strip
            g.color = Color(0xFF57534E.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 16)
            g.drawString("3 changes saved locally", (ix + 28).toInt(), (iy + 178).toInt())
            g.color = Color(0xFFD95B5B.toInt())
            g.font = Font("SansSerif", Font.BOLD, 16)
            g.drawString("↩ Undo (3)", (ix + iw - 124).toInt(), (iy + 178).toInt())
            g.color = withAlpha(Color(0xFFE2D9CE.toInt()), 0.55f)
            g.fillRect((ix + 24).toInt(), (iy + 196).toInt(), (iw - 48).toInt(), 1)
            // Shadow-elevated organic journal bubble (ZERO 1px border!)
            drawShadowRoundRect(
                g,
                ix + 150,
                iy + 236,
                iw - 178,
                128.0,
                26.0,
                Color(0xFFF9E2DC.toInt()),
                0.98f,
            )
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 22)
            g.drawString(
                "couldn't sleep 11 to 7 last night after a warm",
                (ix + 184).toInt(),
                (iy + 288).toInt(),
            )
            g.drawString(
                "espresso — narrative guard kept #tokyo @maya_c",
                (ix + 184).toInt(),
                (iy + 322).toInt(),
            )
            // Open hairline-ruled Checklist section
            g.color = withAlpha(Color(0xFFE2D9CE.toInt()), 0.6f)
            g.fillRect((ix + 28).toInt(), (iy + 428).toInt(), (iw - 56).toInt(), 1)
            g.color = Color(0xFFD95B5B.toInt())
            g.font = Font("SansSerif", Font.BOLD, 14)
            g.drawString("CHECKLIST  ·  OFFLINE VAULT", (ix + 28).toInt(), (iy + 466).toInt())
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 22)
            g.drawString("☑   Pack passport & rail pass", (ix + 28).toInt(), (iy + 512).toInt())
            g.drawString(
                "☐   Charge noise-canceling headphones",
                (ix + 28).toInt(),
                (iy + 560).toInt(),
            )
            g.color = withAlpha(Color(0xFFE2D9CE.toInt()), 0.6f)
            g.fillRect((ix + 28).toInt(), (iy + 592).toInt(), (iw - 56).toInt(), 1)
            // Soft floating prompt surface
            drawShadowRoundRect(
                g,
                ix + 28,
                iy + 634,
                iw - 56,
                152.0,
                26.0,
                Color(0xFFF1EBE3.toInt()),
                0.85f,
            )
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.BOLD, 20)
            g.drawString(
                "“quiet maya tonight” — Apply contact etiquette?",
                (ix + 54).toInt(),
                (iy + 686).toInt(),
            )
            g.color = Color(0xFFC24141.toInt())
            g.fill(RoundRectangle2D.Double(ix + 54, iy + 710, 134.0, 50.0, 50.0, 50.0))
            g.color = Color(0xFFFAF7F2.toInt())
            g.font = Font("SansSerif", Font.BOLD, 17)
            g.drawString("Confirm", (ix + 88).toInt(), (iy + 742).toInt())
            g.color = Color(0xFFFFFDF9.toInt())
            g.fill(RoundRectangle2D.Double(ix + 202, iy + 710, 156.0, 50.0, 50.0, 50.0))
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 17)
            g.drawString("Keep as note", (ix + 228).toInt(), (iy + 742).toInt())
            // Floating pill composer & Omnibar
            drawShadowRoundRect(
                g,
                ix + 22,
                iy + ih - 196,
                iw - 44,
                72.0,
                72.0,
                Color(0xFFFFFDF9.toInt()),
                0.96f,
            )
            g.color = Color(0xFF57534E.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 19)
            g.drawString("Write a note or adjust Vipi…", (ix + 54).toInt(), (iy + ih - 152).toInt())
            g.color = Color(0xFFC24141.toInt())
            g.fill(RoundRectangle2D.Double(ix + iw - 158, iy + ih - 184, 126.0, 48.0, 48.0, 48.0))
            g.color = Color(0xFFFAF7F2.toInt())
            g.font = Font("SansSerif", Font.BOLD, 17)
            g.drawString("Capture", (ix + iw - 127).toInt(), (iy + ih - 154).toInt())
            drawFloatingOmnibar(g, ix + 22, iy + ih - 98, iw - 44, MeSpaceAppTheme.GUAVA_CREAM)
        }

        // Phone 2: De-Carded [ ⊞ ] Live Capability Atlas
        val m2x = 1012.0
        drawPhoneFrame(g, m2x, py, pw, ph, Color(0xFFDED9D3.toInt())) { ix, iy, iw, ih ->
            g.color = Color(0xFF8C857E.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 18)
            g.drawString(
                "Floor 0 Chat List (softly dimmed behind [ ⊞ ] Atlas)",
                (ix + 28).toInt(),
                (iy + 46).toInt(),
            )
            drawShadowRoundRect(
                g,
                ix + 18,
                iy + 180,
                iw - 36,
                ih - 294,
                38.0,
                Color(0xFFFFFDF9.toInt()),
                0.98f,
            )
            g.color = Color(0xFFD9CFC5.toInt())
            g.fill(RoundRectangle2D.Double(ix + iw * 0.5 - 32, iy + 198, 64.0, 6.0, 6.0, 6.0))
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.BOLD, 34)
            g.drawString("Capability Atlas", (ix + 54).toInt(), (iy + 266).toInt())
            g.color = Color(0xFF57534E.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 19)
            g.drawString(
                "Jump anywhere in one tap — every feature free for everyone.",
                (ix + 54).toInt(),
                (iy + 298).toInt(),
            )
            drawShadowRoundRect(
                g,
                ix + 50,
                iy + 328,
                iw - 100,
                64.0,
                64.0,
                Color(0xFFFAF7F2.toInt()),
                1f,
            )
            g.color = Color(0xFF57534E.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 18)
            g.drawString(
                "⌕  Filter capabilities or type @handle…",
                (ix + 82).toInt(),
                (iy + 367).toInt(),
            )
            val tiles =
                listOf(
                    "Me",
                    "Mirror",
                    "Alone Time",
                    "App Themes",
                    "Grammar",
                    "Custom Sounds",
                    "Etiquette",
                    "Share Target",
                )
            tiles.forEachIndexed { idx, label ->
                val col = idx % 2
                val row = idx / 2
                val tx = ix + 50 + col * 384.0
                val ty = iy + 422 + row * 102.0
                drawShadowRoundRect(g, tx, ty, 364.0, 82.0, 22.0, Color(0xFFF3ECE3.toInt()), 0.85f)
                g.color = Color(0xFF1C1917.toInt())
                g.font = Font("SansSerif", Font.BOLD, 21)
                g.drawString(label, (tx + 24).toInt(), (ty + 49).toInt())
                g.color = Color(0xFFD95B5B.toInt())
                g.font = Font("SansSerif", Font.BOLD, 21)
                g.drawString("→", (tx + 318).toInt(), (ty + 49).toInt())
            }
            g.color = withAlpha(Color(0xFFE2D9CE.toInt()), 0.65f)
            g.fillRect((ix + 50).toInt(), (iy + 858).toInt(), (iw - 100).toInt(), 1)
            g.color = Color(0xFF1C1917.toInt())
            g.font = Font("SansSerif", Font.BOLD, 23)
            g.drawString("Archived Parcels", (ix + 50).toInt(), (iy + 902).toInt())
            val parcels =
                listOf(
                    "Parcel #1 · Walkie PTT & Ripples" to "First Friday · Oct",
                    "Parcel #2 · +1 Broadcasts & Rituals" to "First Friday · Nov",
                    "Parcel #3 · VipiTown Promenade" to "First Friday · Dec",
                )
            parcels.forEachIndexed { i, (t, tag) ->
                val ry = iy + 952 + i * 74.0
                g.color = Color(0xFF1C1917.toInt())
                g.font = Font("SansSerif", Font.PLAIN, 19)
                g.drawString(t, (ix + 50).toInt(), ry.toInt())
                g.color = Color(0xFF57534E.toInt())
                g.font = Font("SansSerif", Font.PLAIN, 16)
                g.drawString(tag, (ix + iw - 210).toInt(), ry.toInt())
                if (i < 2) {
                    g.color = withAlpha(Color(0xFFE2D9CE.toInt()), 0.55f)
                    g.fillRect((ix + 50).toInt(), (ry + 24).toInt(), (iw - 100).toInt(), 1)
                }
            }
            drawFloatingOmnibar(g, ix + 22, iy + ih - 98, iw - 44, MeSpaceAppTheme.GUAVA_CREAM)
        }

        // Phone 3: Restorative De-Carded Alone Time Sanctuary (centered preset pills!)
        val m3x = 1942.0
        drawPhoneFrame(g, m3x, py, pw, ph, Color(0xFFF3EFEA.toInt())) { ix, iy, iw, ih ->
            g.paint =
                LinearGradientPaint(
                    ix.toFloat(),
                    iy.toFloat(),
                    ix.toFloat(),
                    (iy + 420).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0xFFE6D5CE.toInt()), Color(0xFFF3EFEA.toInt())),
                )
            g.fillRect(ix.toInt(), iy.toInt(), iw.toInt(), ih.toInt())
            drawPaperGrain(g, ix, iy, iw, ih, Color(0xFF1C1917.toInt()), 0.025f)
            drawShadowRoundRect(
                g,
                ix + 28,
                iy + 26,
                174.0,
                48.0,
                48.0,
                Color(0xFFFFFDF9.toInt()),
                0.78f,
            )
            g.color = Color(0xFF2B2424.toInt())
            g.font = Font("SansSerif", Font.BOLD, 17)
            g.drawString("← Back to Me", (ix + 56).toInt(), (iy + 56).toInt())
            g.font = Font("SansSerif", Font.BOLD, 24)
            g.drawString("☾  Alone Time", (ix + iw - 208).toInt(), (iy + 58).toInt())

            val mx = ix + iw * 0.5
            val my = iy + 248.0
            g.paint =
                RadialGradientPaint(
                    mx.toFloat(),
                    my.toFloat(),
                    150f,
                    floatArrayOf(0f, 0.55f, 1f),
                    arrayOf(
                        withAlpha(Color(0xFFD9908A.toInt()), 0.30f),
                        withAlpha(Color(0xFFD9908A.toInt()), 0.10f),
                        withAlpha(Color(0xFFD9908A.toInt()), 0f),
                    ),
                )
            g.fill(Ellipse2D.Double(mx - 150, my - 150, 300.0, 300.0))
            g.color = withAlpha(Color(0xFFA86A6A.toInt()), 0.32f)
            g.stroke = BasicStroke(1.8f)
            g.draw(Ellipse2D.Double(mx - 92, my - 92, 184.0, 184.0))
            g.color = withAlpha(Color(0xFFA86A6A.toInt()), 0.54f)
            g.stroke = BasicStroke(2.2f)
            g.draw(Ellipse2D.Double(mx - 58, my - 58, 116.0, 116.0))
            g.color = Color(0xFF9C5E5E.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 46)
            g.drawString("☾", (mx - 18).toInt(), (my + 16).toInt())

            g.color = Color(0xFF2B2424.toInt())
            g.font = Font("SansSerif", Font.BOLD, 24)
            val sTitle = "Sanctuary active · 38 min remaining"
            g.drawString(
                sTitle,
                (mx - g.fontMetrics.stringWidth(sTitle) * 0.5).toInt(),
                (iy + 422).toInt(),
            )
            g.color = Color(0xFF6B605D.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 18)
            val sSub = "Breathe in 4s · exhale gently 6s · Reduce Motion safe"
            g.drawString(
                sSub,
                (mx - g.fontMetrics.stringWidth(sSub) * 0.5).toInt(),
                (iy + 456).toInt(),
            )

            // Mathematically centered preset pills!
            val presets =
                listOf("25m" to 108.0, "45m" to 108.0, "90m" to 108.0, "Until morning" to 156.0)
            val pillGap = 14.0
            val totalPW = presets.sumOf { it.second } + pillGap * (presets.size - 1)
            var bx = mx - totalPW * 0.5
            presets.forEachIndexed { idx, (label, width) ->
                val active = idx == 1
                g.color =
                    if (active) Color(0xFF9C5E5E.toInt())
                    else withAlpha(Color(0xFFFFFDF9.toInt()), 0.80f)
                g.fill(RoundRectangle2D.Double(bx, iy + 492, width, 48.0, 48.0, 48.0))
                g.color = if (active) Color(0xFFFAF7F2.toInt()) else Color(0xFF2B2424.toInt())
                g.font = Font("SansSerif", Font.BOLD, 16)
                g.drawString(
                    label,
                    (bx + (width - g.fontMetrics.stringWidth(label)) * 0.5).toInt(),
                    (iy + 522).toInt(),
                )
                bx += width + pillGap
            }
            drawShadowRoundRect(
                g,
                mx - 132,
                iy + 568,
                264.0,
                56.0,
                56.0,
                Color(0xFFEBE4DC.toInt()),
                0.90f,
            )
            g.color = Color(0xFF9C5E5E.toInt())
            g.font = Font("SansSerif", Font.BOLD, 18)
            g.drawString("Leave Alone Time", (mx - 80).toInt(), (iy + 603).toInt())

            g.color = withAlpha(Color(0xFFD5CBC2.toInt()), 0.7f)
            g.fillRect((ix + 48).toInt(), (iy + 676).toInt(), (iw - 96).toInt(), 1)
            g.color = Color(0xFF2B2424.toInt())
            g.font = Font("SansSerif", Font.BOLD, 22)
            g.drawString("VIP Breakthrough (up to 2)", (ix + 48).toInt(), (iy + 728).toInt())
            g.color = Color(0xFF6B605D.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 17)
            g.drawString(
                "Trusted friends selected here still ring right through.",
                (ix + 48).toInt(),
                (iy + 760).toInt(),
            )
            g.color = Color(0xFF9C5E5E.toInt())
            g.fill(RoundRectangle2D.Double(ix + 48, iy + 786, 176.0, 46.0, 46.0, 46.0))
            g.fill(RoundRectangle2D.Double(ix + 240, iy + 786, 176.0, 46.0, 46.0, 46.0))
            g.color = Color(0xFFFAF7F2.toInt())
            g.font = Font("SansSerif", Font.BOLD, 16)
            g.drawString("✓  Maya Chen", (ix + 78).toInt(), (iy + 815).toInt())
            g.drawString("✓  Alex Rivera", (ix + 270).toInt(), (iy + 815).toInt())

            g.color = withAlpha(Color(0xFFD5CBC2.toInt()), 0.7f)
            g.fillRect((ix + 48).toInt(), (iy + 882).toInt(), (iw - 96).toInt(), 1)
            g.color = Color(0xFF2B2424.toInt())
            g.font = Font("SansSerif", Font.BOLD, 22)
            g.drawString("Restorative Off-Ramps", (ix + 48).toInt(), (iy + 932).toInt())
            listOf(
                    "Queued music & audio" to "20m",
                    "Offline book, tea, or walk" to "25m",
                    "3-min calm language bite" to "3m",
                )
                .forEachIndexed { idx, (label, min) ->
                    val ry = iy + 986 + idx * 66.0
                    g.color = Color(0xFF2B2424.toInt())
                    g.font = Font("SansSerif", Font.PLAIN, 19)
                    g.drawString(label, (ix + 48).toInt(), ry.toInt())
                    g.color = Color(0xFF6B605D.toInt())
                    g.font = Font("SansSerif", Font.PLAIN, 17)
                    g.drawString(min, (ix + iw - 92).toInt(), ry.toInt())
                    if (idx < 2) {
                        g.color = withAlpha(Color(0xFFD5CBC2.toInt()), 0.55f)
                        g.fillRect((ix + 48).toInt(), (ry + 22).toInt(), (iw - 96).toInt(), 1)
                    }
                }

            g.color = withAlpha(Color(0xFFD5CBC2.toInt()), 0.7f)
            g.fillRect((ix + 48).toInt(), (iy + 1218).toInt(), (iw - 96).toInt(), 1)
            g.color = Color(0xFF2B2424.toInt())
            g.font = Font("SansSerif", Font.BOLD, 22)
            g.drawString("Moments Kept", (ix + 48).toInt(), (iy + 1270).toInt())
            g.color = Color(0xFF6B605D.toInt())
            g.font = Font("SansSerif", Font.PLAIN, 19)
            g.drawString(
                "3 quiet windows kept   ·   5 off-ramps enjoyed   ·   2 unwind notes",
                (ix + 48).toInt(),
                (iy + 1312).toInt(),
            )
            g.drawString(
                "Zero punitive streaks · 100% wiped on Account Deletion",
                (ix + 48).toInt(),
                (iy + 1348).toInt(),
            )
        }

        g.dispose()
        ImageIO.write(img, "png", out)
    }

    private fun drawPhoneFrame(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        innerBg: Color,
        content: (Double, Double, Double, Double) -> Unit,
    ) {
        g.color = withAlpha(Color(0xFF2B1C1E.toInt()), 0.14f)
        g.fill(RoundRectangle2D.Double(x + 4, y + 14, w, h, 56.0, 56.0))
        g.color = Color(0xFF3E242D.toInt())
        g.fill(RoundRectangle2D.Double(x, y, w, h, 54.0, 54.0))
        val ix = x + 12.0
        val iy = y + 12.0
        val iw = w - 24.0
        val ih = h - 24.0
        g.color = innerBg
        g.fill(RoundRectangle2D.Double(ix, iy, iw, ih, 44.0, 44.0))
        content(ix, iy, iw, ih)
    }

    private fun drawShadowRoundRect(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        r: Double,
        fill: Color,
        alpha: Float,
    ) {
        g.color = withAlpha(Color(0xFF23181A.toInt()), 0.08f)
        g.fill(RoundRectangle2D.Double(x, y + 5, w, h, r, r))
        g.color = withAlpha(fill, alpha)
        g.fill(RoundRectangle2D.Double(x, y, w, h, r, r))
    }

    private fun drawFloatingOmnibar(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        theme: MeSpaceAppTheme,
    ) {
        drawShadowRoundRect(g, x, y, w, 66.0, 66.0, argb(theme.surfaceArgb), 0.96f)
        g.color = argb(theme.botCardArgb)
        g.fill(RoundRectangle2D.Double(x + 8, y + 8, 76.0, 50.0, 50.0, 50.0))
        g.color = argb(theme.inkArgb)
        g.font = Font("SansSerif", Font.BOLD, 17)
        g.drawString("Me", (x + 33).toInt(), (y + 39).toInt())
        g.color = argb(theme.secondaryInkArgb)
        g.font = Font("SansSerif", Font.PLAIN, 17)
        g.drawString("⌕  Search or jump to Me…", (x + 104).toInt(), (y + 39).toInt())
        g.color = argb(theme.botCardArgb)
        g.fill(Ellipse2D.Double(x + w - 58, y + 8, 50.0, 50.0))
        g.color = argb(theme.accentSwatchArgb)
        g.font = Font("SansSerif", Font.BOLD, 20)
        g.drawString("⊞", (x + w - 42).toInt(), (y + 40).toInt())
    }

    private fun drawCaption(
        g: Graphics2D,
        x: Double,
        y: Double,
        num: String,
        title: String,
        sub: String,
    ) {
        g.color = Color(0xFFF3E2B8.toInt())
        g.fill(Ellipse2D.Double(x, y - 20, 30.0, 30.0))
        g.color = Color(0xFF2B1C1E.toInt())
        g.font = Font("SansSerif", Font.BOLD, 16)
        g.drawString(num, (x + 10).toInt(), y.toInt())
        g.font = Font("SansSerif", Font.BOLD, 19)
        g.drawString(title, (x + 42).toInt(), y.toInt())
        g.color = Color(0xFF6A5854.toInt())
        g.font = Font("SansSerif", Font.PLAIN, 15)
        g.drawString(sub, (x + 42).toInt(), (y + 24).toInt())
    }
}
