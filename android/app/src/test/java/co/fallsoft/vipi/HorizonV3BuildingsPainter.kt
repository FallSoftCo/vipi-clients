package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonStructureId
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.geom.Arc2D
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D

/**
 * Round 8 — LINELESS SHAPE-FIRST LAYERED POLYGONAL & GOUACHE CUT-PAPER STUDIO ART! Monument Valley
 * × Kurzgesagt × Studio Ghibli editorial aesthetic:
 * - ZERO dark stroked wireframe outlines on buildings, roofs, awnings, windows, or foliage!
 * - Every structure uses TWO-PLANE 3/4 lighting: sunlit front facade + cooler shaded return side
 *   wall + crisp diagonal cast eaves shadow polygon falling across the upper facade!
 * - Windows are recessed cutout polygons with glowing multi-stop interior light, filled silhouette
 *   layers (pendant lamp cones, book spines, bakery loaves), thin filled mullions & glass glints!
 */
internal object HorizonV3StructuresPainter {

    private data class DrawCtx(
        val g: Graphics2D,
        val cx: Double,
        val baseY: Double,
        val w: Double,
        val h: Double,
        val pal: HorizonV3ScenePainter.TimePalette,
    ) {
        val isNight: Boolean
            get() = pal.isNight
    }

    fun drawStructure(
        g: Graphics2D,
        id: HorizonStructureId,
        cx: Double,
        baseY: Double,
        w: Double,
        h: Double,
        pal: HorizonV3ScenePainter.TimePalette,
    ) {
        val ctx = DrawCtx(g, cx, baseY, w, h, pal)
        // Soft angled ground cast shadow plane (never harsh ink oval)
        val shCol = if (pal.isNight) Color(0xFF0E0B18.toInt()) else Color(0xFF5D4642.toInt())
        g.color = a(shCol, if (pal.isNight) 0.42f else 0.16f)
        g.fill(Ellipse2D.Double(cx - w * 0.46, baseY - h * 0.025, w * 0.98, h * 0.08))
        when (id) {
            HorizonStructureId.CAFE_BAKERY -> drawCafeMansard(ctx)
            HorizonStructureId.PARK -> drawParkGazebo(ctx)
            HorizonStructureId.HOME -> drawCatslideCottage(ctx)
            HorizonStructureId.SLEEPING -> drawThatchedRetreat(ctx)
            HorizonStructureId.LIBRARY -> drawRotundaLibrary(ctx)
            HorizonStructureId.OFFICE -> drawSawtoothLoft(ctx)
            HorizonStructureId.TRAIN_SUBWAY -> drawClocktowerStation(ctx)
            HorizonStructureId.MARKET_BAZAAR -> drawMarketAndNoren(ctx)
            HorizonStructureId.GYM_POOL -> drawTimberBathhouse(ctx)
            HorizonStructureId.AIRPORT -> drawGullwingTerminal(ctx)
        }
    }

    private fun a(c: Color, alpha: Float) = HorizonV3ScenePainter.alpha(c, alpha)

    private fun mix(c0: Color, c1: Color, t: Float) = HorizonV3ScenePainter.mix(c0, c1, t)

    /** Sunlit front wall tone (warmed toward golden daylight, cooled in twilight). */
    private fun lit(c: DrawCtx, base: Color): Color =
        if (c.isNight) mix(base, Color(0xFF3E3354.toInt()), 0.56f)
        else mix(base, Color(0xFFFFF8EC.toInt()), 0.18f)

    /** Shaded return/side wall tone (distinct value separation replaces wireframe outlines!). */
    private fun shade(c: DrawCtx, base: Color): Color =
        if (c.isNight) mix(base, Color(0xFF1F1930.toInt()), 0.68f)
        else mix(base, Color(0xFF6B5C6E.toInt()), 0.28f)

    /** Deep shadow tone for eaves overhangs, recesses, undersides & fascia strips. */
    private fun deep(c: DrawCtx, base: Color): Color =
        if (c.isNight) mix(base, Color(0xFF141022.toInt()), 0.78f)
        else mix(base, Color(0xFF473746.toInt()), 0.42f)

    private fun poly(vararg pts: Pair<Double, Double>): Path2D.Double =
        Path2D.Double().apply {
            moveTo(pts[0].first, pts[0].second)
            for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
            closePath()
        }

    /**
     * Crisp two-plane 3/4 architectural volume: sunlit front + cooler side return + eaves shadow!
     */
    private fun fillTwoPlaneVolume(
        c: DrawCtx,
        x: Double,
        y: Double,
        frontW: Double,
        sideW: Double,
        h: Double,
        base: Color,
        plinth: Boolean = true,
    ) {
        val g = c.g
        // Sunlit front facade gradient
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                y.toFloat(),
                (x + frontW).toFloat(),
                (y + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(lit(c, base), mix(lit(c, base), shade(c, base), 0.18f)),
            )
        g.fillRect(x.toInt(), y.toInt(), frontW.toInt() + 1, h.toInt() + 1)
        // Cooler shaded return wall plane (creates instant 3D Monument Valley volume!)
        if (sideW > 0.5) {
            g.color = shade(c, base)
            g.fillRect((x + frontW).toInt(), y.toInt(), sideW.toInt() + 1, h.toInt() + 1)
        }
        // Subtle stone foundation plinth across both planes
        if (plinth) {
            val ph = (h * 0.095).coerceAtLeast(3.0)
            g.color = mix(shade(c, base), Color(0xFF6B5852.toInt()), 0.25f)
            g.fillRect(x.toInt(), (y + h - ph).toInt(), frontW.toInt() + 1, ph.toInt() + 1)
            if (sideW > 0.5) {
                g.color = deep(c, base)
                g.fillRect(
                    (x + frontW).toInt(),
                    (y + h - ph).toInt(),
                    sideW.toInt() + 1,
                    ph.toInt() + 1,
                )
            }
        }
    }

    /** Crisp angled cast eaves shadow polygon (replaces flat line under roof!). */
    private fun drawCastEavesShadow(c: DrawCtx, x: Double, y: Double, w: Double, depth: Double) {
        val sh = if (c.isNight) Color(0xFF0E0A1A.toInt()) else Color(0xFF3E2C3E.toInt())
        c.g.color = a(sh, if (c.isNight) 0.44f else 0.20f)
        c.g.fill(poly(x to y, x + w to y, x + w to y + depth * 0.65, x to y + depth))
    }

    /**
     * Lineless recessed window cutout with glowing warm light, filled silhouettes & diagonal glass
     * glint!
     */
    private fun drawCutoutWindow(
        c: DrawCtx,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        arched: Boolean = false,
        interior: String = "pendant",
        shutters: Color? = null,
        flowerbox: Boolean = false,
    ) {
        val g = c.g
        if (c.isNight) {
            val gr = (maxOf(w, h) * 1.35).toFloat()
            g.paint =
                RadialGradientPaint(
                    (x + w * 0.5).toFloat(),
                    (y + h * 0.5).toFloat(),
                    gr,
                    floatArrayOf(0f, 1f),
                    arrayOf(a(c.pal.windowGlow, 0.54f), a(c.pal.windowGlow, 0f)),
                )
            g.fill(Ellipse2D.Double(x + w * 0.5 - gr, y + h * 0.5 - gr, gr * 2.0, gr * 2.0))
        }
        // Filled shutter panels (zero stroke lines!)
        if (shutters != null) {
            val shW = w * 0.28
            for ((sx, col) in
                listOf((x - shW - 2.0) to lit(c, shutters), (x + w + 2.0) to shade(c, shutters))) {
                g.color = col
                g.fill(RoundRectangle2D.Double(sx, y, shW, h, 2.0, 2.0))
                g.color = a(deep(c, shutters), 0.36f)
                var ly = y + h * 0.16
                while (ly < y + h * 0.88) {
                    g.fillRect(
                        (sx + 1.5).toInt(),
                        ly.toInt(),
                        (shW - 3.0).toInt().coerceAtLeast(2),
                        (h * 0.05).toInt().coerceAtLeast(1),
                    )
                    ly += h * 0.16
                }
            }
        }
        // Recessed deep outer reveal frame
        val frame = makeWinShape(x - 2.0, y - 2.0, w + 4.0, h + 4.0, arched)
        g.color = a(if (c.isNight) Color(0xFF1A1424.toInt()) else Color(0xFF5D4648.toInt()), 0.56f)
        g.fill(frame)
        // Warm luminous glass fill
        val glass = makeWinShape(x, y, w, h, arched)
        val topG = if (c.isNight) Color(0xFFFFF2BC.toInt()) else Color(0xFFFFEDBA.toInt())
        val botG = if (c.isNight) Color(0xFFEE9F3A.toInt()) else Color(0xFFF0B85A.toInt())
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                y.toFloat(),
                x.toFloat(),
                (y + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(topG, botG),
            )
        g.fill(glass)

        val prev = g.clip
        g.clip(glass)
        when (interior) {
            "books" -> {
                val shelf = if (c.isNight) Color(0xFF5E392E.toInt()) else Color(0xFF8C5A46.toInt())
                for (sy in listOf(0.42, 0.64, 0.84)) {
                    g.color = a(shelf, 0.56f)
                    g.fillRect(
                        x.toInt(),
                        (y + h * sy).toInt(),
                        w.toInt() + 1,
                        (h * 0.045).toInt().coerceAtLeast(2),
                    )
                    for (bi in 0..4) {
                        val bx = x + 2 + bi * (w - 4) / 5.0
                        val bh = h * (0.12 + (bi % 2) * 0.05)
                        g.color =
                            a(
                                if (bi % 2 == 0) Color(0xFFB55D4C.toInt())
                                else Color(0xFF5B7D6C.toInt()),
                                0.45f,
                            )
                        g.fillRect(
                            bx.toInt(),
                            (y + h * sy - bh).toInt(),
                            ((w - 8) / 5.5).toInt().coerceAtLeast(2),
                            bh.toInt(),
                        )
                    }
                }
            }
            "bakery" -> {
                g.color = a(Color(0xFF8C5638.toInt()), 0.48f)
                g.fillRect(x.toInt(), (y + h * 0.72).toInt(), w.toInt() + 1, (h * 0.28).toInt() + 1)
                g.color = Color(0xFFD68D4A.toInt())
                for (i in 0..2) g.fill(
                    Ellipse2D.Double(x + w * (0.10 + i * 0.28), y + h * 0.60, w * 0.24, h * 0.14)
                )
            }
            else -> {
                // Warm pendant cone silhouette + draped curtain triangles
                val px = x + w * 0.50
                g.color = a(Color(0xFF6B4438.toInt()), 0.42f)
                g.fillRect((px - 0.8).toInt(), y.toInt(), 2, (h * 0.26).toInt())
                g.fill(
                    poly(
                        px - w * 0.16 to y + h * 0.34,
                        px to y + h * 0.22,
                        px + w * 0.16 to y + h * 0.34,
                    )
                )
                g.color = a(Color(0xFFF6C2AE.toInt()), 0.46f)
                g.fill(poly(x to y, x + w * 0.32 to y, x + w * 0.12 to y + h, x to y + h))
            }
        }
        // Crisp diagonal sunlit glass sheen polygon!
        g.color = a(Color.WHITE, if (c.isNight) 0.10f else 0.24f)
        g.fill(
            poly(x + w * 0.14 to y, x + w * 0.34 to y, x + w * 0.08 to y + h, x - w * 0.08 to y + h)
        )
        g.clip = prev

        // Thin FILLED mullion strips (zero dark wireframe stroke!)
        val mCol = a(if (c.isNight) Color(0xFF281F34.toInt()) else Color(0xFFFFF8EC.toInt()), 0.88f)
        g.color = mCol
        val mw = (w * 0.055).coerceIn(1.2, 2.8)
        g.fillRect(
            (x + w * 0.5 - mw * 0.5).toInt(),
            y.toInt(),
            mw.toInt().coerceAtLeast(1),
            h.toInt(),
        )
        g.fillRect(
            x.toInt(),
            (y + h * 0.54 - mw * 0.5).toInt(),
            w.toInt(),
            mw.toInt().coerceAtLeast(1),
        )
        // Projecting cream stone sill
        g.color = lit(c, Color(0xFFEDE0D2.toInt()))
        g.fill(
            RoundRectangle2D.Double(
                x - 3.0,
                y + h - 0.5,
                w + 6.0,
                (h * 0.11).coerceAtLeast(3.0),
                2.0,
                2.0,
            )
        )
        if (flowerbox) {
            val bh = (h * 0.22).coerceAtLeast(5.0)
            g.color = shade(c, Color(0xFFA8634E.toInt()))
            g.fill(RoundRectangle2D.Double(x - 2.0, y + h - bh * 0.1, w + 4.0, bh, 2.5, 2.5))
            val dots =
                listOf(
                    0.16 to Color(0xFFD65E58.toInt()),
                    0.40 to Color(0xFF5E8C54.toInt()),
                    0.64 to Color(0xFFF5A092.toInt()),
                    0.84 to Color(0xFFFFE598.toInt()),
                )
            for ((fx, fc) in dots) {
                g.color = if (c.isNight) mix(fc, Color(0xFF241E30.toInt()), 0.45f) else fc
                g.fill(
                    Ellipse2D.Double(
                        x + w * fx - bh * 0.36,
                        y + h - bh * 0.58,
                        bh * 0.72,
                        bh * 0.72,
                    )
                )
            }
        }
    }

    private fun makeWinShape(
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        arched: Boolean,
    ): Path2D.Double =
        if (arched) {
            Path2D.Double().apply {
                moveTo(x, y + h)
                lineTo(x, y + w * 0.5)
                append(Arc2D.Double(x, y, w, w, 180.0, -180.0, Arc2D.OPEN), true)
                lineTo(x + w, y + h)
                closePath()
            }
        } else {
            Path2D.Double(RoundRectangle2D.Double(x, y, w, h, 2.5, 2.5))
        }

    /** Multi-plane lineless gouache cut-paper foliage cluster! */
    private fun drawGouacheFoliage(
        c: DrawCtx,
        cx: Double,
        cy: Double,
        rx: Double,
        ry: Double,
        deepCol: Color,
        midCol: Color,
        litCol: Color,
        blossom: Color? = null,
    ) {
        val g = c.g
        val d = if (c.isNight) mix(deepCol, Color(0xFF17242A.toInt()), 0.56f) else deepCol
        val m = if (c.isNight) mix(midCol, Color(0xFF263B3D.toInt()), 0.56f) else midCol
        val l = if (c.isNight) mix(litCol, Color(0xFF3E5850.toInt()), 0.56f) else litCol
        val lobes =
            listOf(
                Triple(-0.46, 0.14, 0.46),
                Triple(-0.20, -0.34, 0.54),
                Triple(0.20, -0.40, 0.50),
                Triple(0.48, 0.00, 0.46),
                Triple(0.24, 0.24, 0.48),
                Triple(-0.10, 0.18, 0.56),
            )
        g.color = d
        for ((dx, dy, s) in lobes) g.fill(
            Ellipse2D.Double(
                cx + rx * dx - rx * s * 0.55,
                cy + ry * (dy + 0.16) - ry * s * 0.52,
                rx * s * 1.15,
                ry * s * 1.05,
            )
        )
        g.color = m
        for ((dx, dy, s) in lobes.take(5)) g.fill(
            Ellipse2D.Double(
                cx + rx * dx - rx * s * 0.48,
                cy + ry * dy - ry * s * 0.45,
                rx * s * 0.98,
                ry * s * 0.90,
            )
        )
        g.color = l
        for ((dx, dy, s) in
            listOf(
                Triple(-0.26, -0.38, 0.36),
                Triple(0.12, -0.44, 0.38),
                Triple(0.36, -0.18, 0.28),
            )) g.fill(
            Ellipse2D.Double(
                cx + rx * dx - rx * s * 0.5,
                cy + ry * dy - ry * s * 0.5,
                rx * s,
                ry * s * 0.85,
            )
        )
        if (blossom != null) {
            g.color = a(blossom, if (c.isNight) 0.55f else 0.92f)
            for ((dx, dy) in
                listOf(
                    -0.38 to -0.08,
                    -0.06 to -0.36,
                    0.28 to -0.24,
                    0.40 to 0.12,
                    -0.14 to 0.14,
                )) {
                g.fill(Ellipse2D.Double(cx + rx * dx - 2.6, cy + ry * dy - 2.6, 5.2, 5.2))
            }
        }
    }

    /** Lineless alternating striped scalloped awning with shaded underside valence! */
    private fun drawGouacheAwning(
        c: DrawCtx,
        left: Double,
        right: Double,
        topY: Double,
        botY: Double,
        primary: Color,
        cream: Color,
        stripes: Int = 7,
    ) {
        val g = c.g
        val seg = (right - left) / stripes.toDouble()
        val ah = botY - topY
        drawCastEavesShadow(c, left + 2, botY, right - left - 4, ah * 0.85)
        for (i in 0 until stripes) {
            val x0 = left + i * seg
            val x1 = x0 + seg
            val topCol = if (i % 2 == 0) lit(c, primary) else lit(c, cream)
            val valCol = if (i % 2 == 0) shade(c, primary) else shade(c, cream)
            g.color = topCol
            g.fill(poly(x0 + 2 to topY, x1 + 2 to topY, x1 to botY, x0 to botY))
            g.color = valCol
            g.fill(
                Path2D.Double().apply {
                    moveTo(x0, botY)
                    lineTo(x1, botY)
                    quadTo((x0 + x1) * 0.5, botY + ah * 0.62, x0, botY)
                    closePath()
                }
            )
        }
    }

    private fun drawSoftSteam(c: DrawCtx, x: Double, topY: Double) {
        for ((dx, dy, rF) in
            listOf(
                Triple(0.0, -0.05, 0.028),
                Triple(0.04, -0.12, 0.042),
                Triple(-0.01, -0.21, 0.054),
            )) {
            val r = c.w * rF
            c.g.color =
                a(
                    if (c.isNight) Color(0xFFD5CAE4.toInt()) else Color.WHITE,
                    if (c.isNight) 0.18f else 0.52f,
                )
            c.g.fill(
                Ellipse2D.Double(x + c.w * dx - r, topY + c.h * dy - r * 0.72, r * 2.0, r * 1.44)
            )
        }
    }

    // -------------------------------------------------------------------------
    // 01. PARISIAN CAFÉ — Two-plane limestone + concave zinc mansard + arched dormer
    // -------------------------------------------------------------------------
    private fun drawCafeMansard(c: DrawCtx) {
        val g = c.g
        val left = c.cx - c.w * 0.39
        val fW = c.w * 0.58
        val sW = c.w * 0.18
        val eavesY = c.baseY - c.h * 0.68
        // Chimney on shaded side plane
        val chX = left + fW + sW * 0.45
        g.color = shade(c, Color(0xFFA05B4B.toInt()))
        g.fillRect(
            (chX - c.w * 0.036).toInt(),
            (c.baseY - c.h * 0.96).toInt(),
            (c.w * 0.072).toInt(),
            (c.h * 0.24).toInt(),
        )
        drawSoftSteam(c, chX, c.baseY - c.h * 0.96)
        // Two-plane curved zinc mansard roof (sunlit front slope + cool shaded hip return!)
        g.color = lit(c, Color(0xFF5D6B7A.toInt()))
        g.fill(
            poly(
                left - c.w * 0.04 to eavesY,
                left + c.w * 0.06 to c.baseY - c.h * 0.90,
                left + fW to c.baseY - c.h * 0.90,
                left + fW + c.w * 0.02 to eavesY,
            )
        )
        g.color = shade(c, Color(0xFF475464.toInt()))
        g.fill(
            poly(
                left + fW to c.baseY - c.h * 0.90,
                left + fW + sW - c.w * 0.05 to c.baseY - c.h * 0.90,
                left + fW + sW + c.w * 0.04 to eavesY,
                left + fW to eavesY,
            )
        )
        // Subtle lighter zinc standing seam strips
        g.color = a(Color.WHITE, if (c.isNight) 0.06f else 0.16f)
        for (i in 1..4) {
            val sx = left + fW * (i / 5.0)
            g.fillRect(
                sx.toInt(),
                (c.baseY - c.h * 0.89).toInt(),
                2,
                (eavesY - (c.baseY - c.h * 0.89)).toInt(),
            )
        }
        // Arched dormer breaking roofline
        val dw = c.w * 0.22
        val dx = left + fW * 0.50 - dw * 0.5
        val dy = c.baseY - c.h * 0.94
        g.color = lit(c, Color(0xFFFAF0E0.toInt()))
        g.fill(makeWinShape(dx - 3, dy - 2, dw + 6, c.h * 0.26, arched = true))
        drawCutoutWindow(c, dx + 2, dy + 8, dw - 4, c.h * 0.15, arched = true)
        // Two-plane limestone body
        fillTwoPlaneVolume(c, left, eavesY, fW, sW, c.h * 0.68, Color(0xFFFBF0E0.toInt()))
        drawCastEavesShadow(c, left, eavesY, fW + sW, c.h * 0.06)
        // Gilded café fascia board
        g.color = deep(c, Color(0xFF4C332D.toInt()))
        g.fill(
            RoundRectangle2D.Double(
                left + fW * 0.12,
                c.baseY - c.h * 0.63,
                fW * 0.76,
                c.h * 0.095,
                4.0,
                4.0,
            )
        )
        g.color = Color(0xFFFFEAB5.toInt())
        g.font = Font("P052", Font.BOLD, (c.h * 0.056).toInt().coerceAtLeast(6))
        g.drawString(
            "CAFÉ",
            (left + fW * 0.5 - g.fontMetrics.stringWidth("CAFÉ") * 0.5).toInt(),
            (c.baseY - c.h * 0.564).toInt(),
        )
        // Arched bakery window + glass door + narrow shaded side window
        drawCutoutWindow(
            c,
            left + fW * 0.10,
            c.baseY - c.h * 0.31,
            fW * 0.44,
            c.h * 0.24,
            arched = true,
            interior = "bakery",
            flowerbox = true,
        )
        drawCutoutWindow(
            c,
            left + fW * 0.62,
            c.baseY - c.h * 0.31,
            fW * 0.30,
            c.h * 0.31,
            arched = true,
        )
        drawCutoutWindow(
            c,
            left + fW + sW * 0.25,
            c.baseY - c.h * 0.30,
            sW * 0.52,
            c.h * 0.18,
            arched = true,
        )
        // Striped scalloped awning spanning front facade
        drawGouacheAwning(
            c,
            left - c.w * 0.05,
            left + fW + c.w * 0.03,
            c.baseY - c.h * 0.46,
            c.baseY - c.h * 0.34,
            Color(0xFFC2524C.toInt()),
            Color(0xFFFFF6E8.toInt()),
            6,
        )
        // Cut-paper chalkboard easel & tiny bistro table
        val ezX = left - c.w * 0.09
        g.color = deep(c, Color(0xFF3E4C46.toInt()))
        g.fill(
            poly(
                ezX to c.baseY,
                ezX + c.w * 0.025 to c.baseY - c.h * 0.15,
                ezX + c.w * 0.08 to c.baseY - c.h * 0.15,
                ezX + c.w * 0.055 to c.baseY,
            )
        )
        g.color = a(Color(0xFFFFF4DC.toInt()), 0.7f)
        g.fillRect(
            (ezX + c.w * 0.028).toInt(),
            (c.baseY - c.h * 0.11).toInt(),
            (c.w * 0.035).toInt(),
            2,
        )
        drawGouacheFoliage(
            c,
            left + fW + sW + c.w * 0.04,
            c.baseY - c.h * 0.08,
            c.w * 0.10,
            c.h * 0.085,
            Color(0xFF476649.toInt()),
            Color(0xFF6B9162.toInt()),
            Color(0xFFA0BA84.toInt()),
            Color(0xFFF6ABA2.toInt()),
        )
    }

    // -------------------------------------------------------------------------
    // 02. PARK GAZEBO — Faceted Verdigris Octagon, Wisteria & Cut-Paper Grove
    // -------------------------------------------------------------------------
    private fun drawParkGazebo(c: DrawCtx) {
        val g = c.g
        val trunk = if (c.isNight) Color(0xFF2D222B.toInt()) else Color(0xFF6E4E3E.toInt())
        // Sculpted tapered curving trunks (filled polygons, zero strokes!)
        g.color = trunk
        g.fill(
            poly(
                c.cx - c.w * 0.36 to c.baseY,
                c.cx - c.w * 0.31 to c.baseY,
                c.cx - c.w * 0.25 to c.baseY - c.h * 0.56,
                c.cx - c.w * 0.31 to c.baseY - c.h * 0.56,
            )
        )
        g.fill(
            poly(
                c.cx + c.w * 0.30 to c.baseY,
                c.cx + c.w * 0.35 to c.baseY,
                c.cx + c.w * 0.29 to c.baseY - c.h * 0.50,
                c.cx + c.w * 0.24 to c.baseY - c.h * 0.50,
            )
        )
        drawGouacheFoliage(
            c,
            c.cx - c.w * 0.28,
            c.baseY - c.h * 0.62,
            c.w * 0.28,
            c.h * 0.25,
            Color(0xFF3A5A46.toInt()),
            Color(0xFF628B60.toInt()),
            Color(0xFFA6C284.toInt()),
            Color(0xFFF6C2C0.toInt()),
        )
        drawGouacheFoliage(
            c,
            c.cx + c.w * 0.28,
            c.baseY - c.h * 0.56,
            c.w * 0.25,
            c.h * 0.21,
            Color(0xFF426652.toInt()),
            Color(0xFF739B6C.toInt()),
            Color(0xFFB5CC8C.toInt()),
            Color(0xFFE7CCF2.toInt()),
        )
        val gw = c.w * 0.44
        val gl = c.cx - gw * 0.5
        val roofY = c.baseY - c.h * 0.48
        // Stepped stone gazebo plinth
        g.color = lit(c, Color(0xFFD5C4B2.toInt()))
        g.fillRect(
            (gl - 4).toInt(),
            (c.baseY - c.h * 0.08).toInt(),
            (gw * 0.65).toInt(),
            (c.h * 0.08).toInt(),
        )
        g.color = shade(c, Color(0xFFD5C4B2.toInt()))
        g.fillRect(
            (gl + gw * 0.60).toInt(),
            (c.baseY - c.h * 0.08).toInt(),
            (gw * 0.40 + 4).toInt(),
            (c.h * 0.08).toInt(),
        )
        // Timber posts & wooden slatted bench
        for ((pf, col) in
            listOf(
                0.06 to lit(c, Color(0xFF7C5944.toInt())),
                0.34 to lit(c, Color(0xFF7C5944.toInt())),
                0.66 to shade(c, Color(0xFF7C5944.toInt())),
                0.94 to shade(c, Color(0xFF7C5944.toInt())),
            )) {
            g.color = col
            g.fillRect((gl + gw * pf).toInt(), roofY.toInt(), 4, (c.h * 0.42).toInt())
        }
        g.color = lit(c, Color(0xFF8C5D42.toInt()))
        g.fillRect(
            (c.cx - gw * 0.24).toInt(),
            (c.baseY - c.h * 0.20).toInt(),
            (gw * 0.48).toInt(),
            (c.h * 0.04).toInt(),
        )
        g.fillRect(
            (c.cx - gw * 0.24).toInt(),
            (c.baseY - c.h * 0.14).toInt(),
            (gw * 0.48).toInt(),
            (c.h * 0.04).toInt(),
        )
        // Three-facet Monument Valley octagonal verdigris roof!
        g.color = lit(c, Color(0xFF6B9888.toInt()))
        g.fill(
            poly(
                gl - c.w * 0.09 to roofY + c.h * 0.03,
                c.cx to roofY - c.h * 0.28,
                c.cx - gw * 0.14 to roofY + c.h * 0.03,
            )
        )
        g.color = mix(lit(c, Color(0xFF567D70.toInt())), shade(c, Color(0xFF567D70.toInt())), 0.4f)
        g.fill(
            poly(
                c.cx - gw * 0.14 to roofY + c.h * 0.03,
                c.cx to roofY - c.h * 0.28,
                c.cx + gw * 0.18 to roofY + c.h * 0.03,
            )
        )
        g.color = shade(c, Color(0xFF476B5E.toInt()))
        g.fill(
            poly(
                c.cx + gw * 0.18 to roofY + c.h * 0.03,
                c.cx to roofY - c.h * 0.28,
                gl + gw + c.w * 0.09 to roofY + c.h * 0.03,
            )
        )
        g.color = Color(0xFFD9B266.toInt())
        g.fill(Ellipse2D.Double(c.cx - 4.0, roofY - c.h * 0.34, 8.0, 8.0))
        // Cascading wisteria petal drapes
        val wisteria = if (c.isNight) Color(0xFF8C76A8.toInt()) else Color(0xFFB592C8.toInt())
        for (i in 0..4) {
            val wx = gl + gw * (0.06 + i * 0.10)
            val len = c.h * (0.14 + (i % 3) * 0.045)
            for (d in 0..3) {
                g.color = a(wisteria, 0.90f - d * 0.14f)
                g.fill(Ellipse2D.Double(wx - 3.6, roofY + d * len * 0.24, 7.2, len * 0.34))
            }
        }
        val ly = roofY + c.h * 0.13
        val lr = (c.w * 0.16).toFloat()
        g.paint =
            RadialGradientPaint(
                c.cx.toFloat(),
                ly.toFloat(),
                lr,
                floatArrayOf(0f, 1f),
                arrayOf(
                    a(c.pal.windowGlow, if (c.isNight) 0.85f else 0.50f),
                    a(c.pal.windowGlow, 0f),
                ),
            )
        g.fill(Ellipse2D.Double(c.cx - lr, ly - lr, lr * 2.0, lr * 2.0))
        g.color = c.pal.windowGlow
        g.fill(Ellipse2D.Double(c.cx - c.w * 0.025, ly - c.w * 0.03, c.w * 0.05, c.w * 0.065))
    }

    // -------------------------------------------------------------------------
    // 03. CAT-SLIDE COTTAGE — Sweeping Two-Plane Roof, Shaded Porch Nook & Garden Wall
    // -------------------------------------------------------------------------
    private fun drawCatslideCottage(c: DrawCtx) {
        val g = c.g
        val left = c.cx - c.w * 0.38
        val fW = c.w * 0.48
        val sW = c.w * 0.20
        val wallTop = c.baseY - c.h * 0.50
        // Tapered stone chimney + dual terracotta pots
        val chX = left + fW * 0.24
        g.color = shade(c, Color(0xFF8C736E.toInt()))
        g.fill(
            poly(
                chX - c.w * 0.055 to wallTop,
                chX - c.w * 0.042 to c.baseY - c.h * 0.94,
                chX + c.w * 0.042 to c.baseY - c.h * 0.94,
                chX + c.w * 0.055 to wallTop,
            )
        )
        g.color = lit(c, Color(0xFFB56A50.toInt()))
        g.fillRect(
            (chX - c.w * 0.034).toInt(),
            (c.baseY - c.h * 0.99).toInt(),
            (c.w * 0.026).toInt(),
            (c.h * 0.055).toInt(),
        )
        g.fillRect(
            (chX + c.w * 0.008).toInt(),
            (c.baseY - c.h * 0.98).toInt(),
            (c.w * 0.026).toInt(),
            (c.h * 0.045).toInt(),
        )
        drawSoftSteam(c, chX, c.baseY - c.h * 0.99)
        // Two-plane plaster volume + shaded cat-slide porch
        fillTwoPlaneVolume(c, left, wallTop, fW, sW, c.h * 0.50, Color(0xFFFCF2E2.toInt()))
        // Gable triangle sunlit plane
        val peakX = left + fW * 0.50
        g.color = lit(c, Color(0xFFFCF2E2.toInt()))
        g.fill(poly(left to wallTop, peakX to c.baseY - c.h * 0.86, left + fW to wallTop))
        drawCastEavesShadow(c, left, wallTop, fW + sW, c.h * 0.08)
        // Sweeping two-plane cat-slide terracotta-slate roof!
        g.color = lit(c, Color(0xFFA2645A.toInt()))
        g.fill(
            poly(
                left - c.w * 0.08 to wallTop + c.h * 0.06,
                peakX to c.baseY - c.h * 0.90,
                peakX to c.baseY - c.h * 0.78,
                left - c.w * 0.02 to wallTop + c.h * 0.10,
            )
        )
        g.color = shade(c, Color(0xFF7D4B4B.toInt()))
        g.fill(
            poly(
                peakX to c.baseY - c.h * 0.90,
                left + fW + sW + c.w * 0.08 to c.baseY - c.h * 0.28,
                left + fW + sW + c.w * 0.02 to c.baseY - c.h * 0.24,
                left + fW to wallTop + c.h * 0.08,
            )
        )
        // Dormer attic cutout + shuttered flowerbox window + wooden door
        drawCutoutWindow(
            c,
            peakX - c.w * 0.075,
            c.baseY - c.h * 0.68,
            c.w * 0.15,
            c.h * 0.15,
            arched = true,
        )
        drawCutoutWindow(
            c,
            left + fW * 0.16,
            c.baseY - c.h * 0.35,
            fW * 0.38,
            c.h * 0.21,
            shutters = Color(0xFF5D7A68.toInt()),
            flowerbox = true,
        )
        g.color = deep(c, Color(0xFF9F5E4A.toInt()))
        g.fill(
            makeWinShape(
                left + fW * 0.68,
                c.baseY - c.h * 0.30,
                fW * 0.24,
                c.h * 0.30,
                arched = true,
            )
        )
        drawCutoutWindow(c, left + fW + sW * 0.22, c.baseY - c.h * 0.26, sW * 0.56, c.h * 0.14)
        // Low two-tone stone garden wall
        g.color = lit(c, Color(0xFFD5C4B2.toInt()))
        g.fillRect(
            (left + fW + sW - 2).toInt(),
            (c.baseY - c.h * 0.11).toInt(),
            (c.w * 0.12).toInt(),
            (c.h * 0.11).toInt(),
        )
        drawGouacheFoliage(
            c,
            left - c.w * 0.04,
            c.baseY - c.h * 0.08,
            c.w * 0.11,
            c.h * 0.09,
            Color(0xFF476649.toInt()),
            Color(0xFF6B9162.toInt()),
            Color(0xFFA0BA84.toInt()),
            Color(0xFFF6ABA2.toInt()),
        )
    }

    // -------------------------------------------------------------------------
    // 04. THATCHED RETREAT — Layered Reed Curves, Two-Plane Walls & Dusk Firefly Glow
    // -------------------------------------------------------------------------
    private fun drawThatchedRetreat(c: DrawCtx) {
        val g = c.g
        val left = c.cx - c.w * 0.36
        val fW = c.w * 0.52
        val sW = c.w * 0.18
        val wallTop = c.baseY - c.h * 0.44
        g.color = shade(c, Color(0xFF756878.toInt()))
        g.fillRect(
            (c.cx - c.w * 0.26).toInt(),
            (c.baseY - c.h * 0.90).toInt(),
            (c.w * 0.075).toInt(),
            (c.h * 0.24).toInt(),
        )
        drawSoftSteam(c, c.cx - c.w * 0.22, c.baseY - c.h * 0.90)
        fillTwoPlaneVolume(c, left, wallTop, fW, sW, c.h * 0.44, Color(0xFFEAE0DA.toInt()))
        drawCastEavesShadow(c, left, wallTop, fW + sW, c.h * 0.09)
        // Layered eyebrow thatched roof bands (pure tonal value stacking!)
        val thBase =
            Path2D.Double().apply {
                moveTo(left - c.w * 0.10, wallTop + c.h * 0.06)
                curveTo(
                    left - c.w * 0.04,
                    c.baseY - c.h * 0.72,
                    c.cx - c.w * 0.12,
                    c.baseY - c.h * 0.92,
                    c.cx,
                    c.baseY - c.h * 0.92,
                )
                curveTo(
                    c.cx + c.w * 0.12,
                    c.baseY - c.h * 0.92,
                    left + fW + sW + c.w * 0.04,
                    c.baseY - c.h * 0.72,
                    left + fW + sW + c.w * 0.10,
                    wallTop + c.h * 0.06,
                )
                quadTo(c.cx, wallTop - c.h * 0.04, left - c.w * 0.10, wallTop + c.h * 0.06)
                closePath()
            }
        g.color = lit(c, Color(0xFF6B5C7D.toInt()))
        g.fill(thBase)
        // Shaded right half plane of thatch dome
        val prev = g.clip
        g.clip(thBase)
        g.color = shade(c, Color(0xFF4F4362.toInt()))
        g.fillRect(
            (c.cx + c.w * 0.08).toInt(),
            (c.baseY - c.h * 0.95).toInt(),
            (c.w * 0.5).toInt(),
            (c.h * 0.6).toInt(),
        )
        g.color = a(Color.WHITE, if (c.isNight) 0.06f else 0.14f)
        for (r in 0..2) {
            val ry = c.baseY - c.h * (0.76 - r * 0.11)
            g.fill(Ellipse2D.Double(c.cx - c.w * 0.42, ry, c.w * 0.84, c.h * 0.055))
        }
        g.clip = prev
        drawCutoutWindow(
            c,
            c.cx - c.w * 0.09,
            c.baseY - c.h * 0.70,
            c.w * 0.17,
            c.h * 0.17,
            arched = true,
        )
        drawCutoutWindow(
            c,
            left + fW * 0.14,
            c.baseY - c.h * 0.30,
            fW * 0.34,
            c.h * 0.19,
            shutters = Color(0xFF4F4462.toInt()),
        )
        g.color = deep(c, Color(0xFF473C56.toInt()))
        g.fill(
            makeWinShape(
                left + fW * 0.64,
                c.baseY - c.h * 0.30,
                fW * 0.28,
                c.h * 0.30,
                arched = true,
            )
        )
        drawGouacheFoliage(
            c,
            left - c.w * 0.03,
            c.baseY - c.h * 0.09,
            c.w * 0.11,
            c.h * 0.09,
            Color(0xFF3E4D52.toInt()),
            Color(0xFF5A6D70.toInt()),
            Color(0xFF8C86A8.toInt()),
            Color(0xFFCBB6E8.toInt()),
        )
        drawGouacheFoliage(
            c,
            left + fW + sW + c.w * 0.03,
            c.baseY - c.h * 0.08,
            c.w * 0.09,
            c.h * 0.08,
            Color(0xFF3E4D52.toInt()),
            Color(0xFF5A6D70.toInt()),
            Color(0xFF8C86A8.toInt()),
        )
    }

    // -------------------------------------------------------------------------
    // 05. ROTUNDA LIBRARY — Multi-Facet Copper Dome, Drum, Classical Pilasters & Steps
    // -------------------------------------------------------------------------
    private fun drawRotundaLibrary(c: DrawCtx) {
        val g = c.g
        val left = c.cx - c.w * 0.42
        val bw = c.w * 0.84
        val wallTop = c.baseY - c.h * 0.48
        val drW = c.w * 0.48
        val drX = c.cx - drW * 0.5
        val drTop = c.baseY - c.h * 0.64
        // Two-tone clerestory drum
        g.color = lit(c, Color(0xFFEAD9C4.toInt()))
        g.fillRect(drX.toInt(), drTop.toInt(), (drW * 0.56).toInt(), (c.h * 0.16).toInt())
        g.color = shade(c, Color(0xFFEAD9C4.toInt()))
        g.fillRect(
            (drX + drW * 0.56).toInt(),
            drTop.toInt(),
            (drW * 0.44).toInt(),
            (c.h * 0.16).toInt(),
        )
        for (i in -2..2) drawCutoutWindow(
            c,
            c.cx + i * drW * 0.17 - drW * 0.048,
            drTop + c.h * 0.035,
            drW * 0.096,
            c.h * 0.095,
            arched = true,
        )
        // Multi-plane ribbed verdigris copper dome (lit left arc + cool deep right arc!)
        val dome =
            Arc2D.Double(
                drX - 2,
                c.baseY - c.h * 0.90,
                drW + 4,
                c.h * 0.54,
                0.0,
                180.0,
                Arc2D.CHORD,
            )
        g.color = lit(c, Color(0xFF6B998B.toInt()))
        g.fill(dome)
        val prev = g.clip
        g.clip(dome)
        g.color = shade(c, Color(0xFF476F64.toInt()))
        g.fillRect(
            (c.cx + drW * 0.04).toInt(),
            (c.baseY - c.h * 0.92).toInt(),
            (drW * 0.6).toInt(),
            (c.h * 0.4).toInt(),
        )
        g.color = a(Color(0xFFC2E8DA.toInt()), 0.34f)
        g.fill(Ellipse2D.Double(drX + drW * 0.14, c.baseY - c.h * 0.86, drW * 0.24, c.h * 0.28))
        g.clip = prev
        g.color = Color(0xFFD9B266.toInt())
        g.fillRect(
            (c.cx - c.w * 0.035).toInt(),
            (c.baseY - c.h * 0.96).toInt(),
            (c.w * 0.07).toInt(),
            (c.h * 0.06).toInt(),
        )
        g.fill(Ellipse2D.Double(c.cx - 4.0, c.baseY - c.h * 1.00, 8.0, 8.0))
        // Classical body (lit front + subtle side shadow wing)
        fillTwoPlaneVolume(
            c,
            left,
            wallTop,
            bw * 0.78,
            bw * 0.22,
            c.h * 0.48,
            Color(0xFFF3E6D3.toInt()),
        )
        g.color = lit(c, Color(0xFFDFCEB7.toInt()))
        g.fillRect(
            (left - 4).toInt(),
            (wallTop - 4).toInt(),
            (bw * 0.78 + 4).toInt(),
            (c.h * 0.065).toInt(),
        )
        g.color = shade(c, Color(0xFFDFCEB7.toInt()))
        g.fillRect(
            (left + bw * 0.78).toInt(),
            (wallTop - 4).toInt(),
            (bw * 0.22 + 4).toInt(),
            (c.h * 0.065).toInt(),
        )
        drawCastEavesShadow(c, left, wallTop + c.h * 0.055, bw, c.h * 0.045)
        // Stepped classical pediment portico
        g.color = lit(c, Color(0xFFF0DFC8.toInt()))
        g.fill(
            poly(
                c.cx - c.w * 0.20 to wallTop - 4,
                c.cx to wallTop - c.h * 0.14,
                c.cx + c.w * 0.20 to wallTop - 4,
            )
        )
        for (pf in listOf(0.05, 0.34, 0.62)) {
            g.color = lit(c, Color(0xFFFFF6EA.toInt()))
            g.fillRect(
                (left + bw * pf).toInt(),
                (wallTop + c.h * 0.06).toInt(),
                (bw * 0.042).toInt().coerceAtLeast(3),
                (c.h * 0.40).toInt(),
            )
        }
        for (i in -1..1) drawCutoutWindow(
            c,
            c.cx + i * c.w * 0.24 - c.w * 0.075,
            c.baseY - c.h * 0.38,
            c.w * 0.15,
            c.h * 0.28,
            arched = true,
            interior = "books",
        )
        for (st in 0..2) {
            val sw = c.w * (0.48 + st * 0.06)
            g.color =
                if (st % 2 == 0) lit(c, Color(0xFFD8C6AE.toInt()))
                else shade(c, Color(0xFFD8C6AE.toInt()))
            g.fillRect(
                (c.cx - sw * 0.5).toInt(),
                (c.baseY - c.h * (0.06 - st * 0.02)).toInt(),
                sw.toInt(),
                (c.h * 0.022).toInt().coerceAtLeast(2),
            )
        }
        for (tx in listOf(left - c.w * 0.04, left + bw + c.w * 0.04)) {
            drawGouacheFoliage(
                c,
                tx,
                c.baseY - c.h * 0.28,
                c.w * 0.068,
                c.h * 0.23,
                Color(0xFF3E5E49.toInt()),
                Color(0xFF5D8464.toInt()),
                Color(0xFF8EB084.toInt()),
            )
        }
    }

    // -------------------------------------------------------------------------
    // 06. SAWTOOTH LOFT — Layered Industrial Skylights, Brick Planes & Fire Escape
    // -------------------------------------------------------------------------
    private fun drawSawtoothLoft(c: DrawCtx) {
        val g = c.g
        val left = c.cx - c.w * 0.39
        val fW = c.w * 0.56
        val sW = c.w * 0.16
        val skyGlaze = if (c.isNight) Color(0xFFFFDA80.toInt()) else Color(0xFF9EC4D2.toInt())
        for (i in 0..2) {
            val bx = left + fW * (i / 3.0)
            val bayW = fW / 3.0
            g.color = lit(c, Color(0xFF7D5D6C.toInt()))
            g.fill(
                poly(
                    bx to c.baseY - c.h * 0.64,
                    bx + bayW to c.baseY - c.h * 0.90,
                    bx + bayW to c.baseY - c.h * 0.64,
                )
            )
            g.color = skyGlaze
            g.fill(
                poly(
                    bx + 4 to c.baseY - c.h * 0.64,
                    bx + bayW - 3 to c.baseY - c.h * 0.85,
                    bx + bayW - 3 to c.baseY - c.h * 0.64,
                )
            )
        }
        fillTwoPlaneVolume(
            c,
            left,
            c.baseY - c.h * 0.64,
            fW,
            sW,
            c.h * 0.64,
            Color(0xFFE7D6D2.toInt()),
        )
        g.color = deep(c, Color(0xFF7D5D6C.toInt()))
        g.fillRect(
            (left - 2).toInt(),
            (c.baseY - c.h * 0.64).toInt(),
            (fW + sW + 4).toInt(),
            (c.h * 0.05).toInt(),
        )
        drawCastEavesShadow(c, left, c.baseY - c.h * 0.59, fW + sW, c.h * 0.04)
        for (row in 0..1) {
            for (col in 0..2) {
                drawCutoutWindow(
                    c,
                    left + fW * (0.07 + col * 0.30),
                    c.baseY - c.h * (0.52 - row * 0.24),
                    fW * 0.23,
                    c.h * 0.19,
                    arched = row == 0,
                )
            }
        }
        // Cut-paper fire escape balconies & diagonal stringer bars (filled strips!)
        val fx = left + fW + sW - 2
        val fw = c.w * 0.12
        g.color = deep(c, Color(0xFF3E3540.toInt()))
        for (yf in listOf(0.52, 0.28)) {
            val ly = c.baseY - c.h * yf
            g.fillRect(fx.toInt(), ly.toInt(), fw.toInt(), 3)
            g.fillRect(fx.toInt(), (ly - c.h * 0.06).toInt(), fw.toInt(), 2)
            for (b in 1..3) g.fillRect(
                (fx + fw * (b / 3.5)).toInt(),
                (ly - c.h * 0.06).toInt(),
                2,
                (c.h * 0.06).toInt(),
            )
            g.fill(
                poly(
                    fx + 2 to ly,
                    fx + 5 to ly,
                    fx + fw - 2 to ly + c.h * 0.24,
                    fx + fw - 5 to ly + c.h * 0.24,
                )
            )
        }
        drawGouacheFoliage(
            c,
            left + fW + sW + c.w * 0.06,
            c.baseY - c.h * 0.07,
            c.w * 0.09,
            c.h * 0.075,
            Color(0xFF47664E.toInt()),
            Color(0xFF6B926A.toInt()),
            Color(0xFFA0BA90.toInt()),
        )
    }

    // -------------------------------------------------------------------------
    // 07. CLOCKTOWER STATION — Stepped Two-Plane Stone Tower + Swept Vault Shed
    // -------------------------------------------------------------------------
    private fun drawClocktowerStation(c: DrawCtx) {
        val g = c.g
        val twX = c.cx - c.w * 0.37
        val twF = c.w * 0.15
        val twS = c.w * 0.08
        fillTwoPlaneVolume(
            c,
            twX,
            c.baseY - c.h * 0.88,
            twF,
            twS,
            c.h * 0.78,
            Color(0xFFF0E1CC.toInt()),
        )
        // Two-plane pyramidal verdigris spire
        g.color = lit(c, Color(0xFF6B967E.toInt()))
        g.fill(
            poly(
                twX - 3 to c.baseY - c.h * 0.88,
                twX + twF * 0.75 to c.baseY - c.h * 1.00,
                twX + twF to c.baseY - c.h * 0.88,
            )
        )
        g.color = shade(c, Color(0xFF4D7260.toInt()))
        g.fill(
            poly(
                twX + twF * 0.75 to c.baseY - c.h * 1.00,
                twX + twF + twS + 3 to c.baseY - c.h * 0.88,
                twX + twF to c.baseY - c.h * 0.88,
            )
        )
        // Recessed clock medallion
        val clR = twF * 0.42
        val clCx = twX + twF * 0.50
        val clCy = c.baseY - c.h * 0.74
        g.color = Color(0xFFFFF8E8.toInt())
        g.fill(Ellipse2D.Double(clCx - clR, clCy - clR, clR * 2, clR * 2))
        g.color = Color(0xFF42322E.toInt())
        g.fillRect((clCx - 1).toInt(), (clCy - clR * 0.62).toInt(), 2, (clR * 0.62).toInt())
        g.fillRect(clCx.toInt(), (clCy - 1).toInt(), (clR * 0.48).toInt(), 2)
        drawCutoutWindow(
            c,
            clCx - twF * 0.24,
            c.baseY - c.h * 0.54,
            twF * 0.48,
            c.h * 0.22,
            arched = true,
        )
        // Platform + tactile safety edge
        g.color = lit(c, Color(0xFFE3D4BE.toInt()))
        g.fillRect(
            (c.cx - c.w * 0.46).toInt(),
            (c.baseY - c.h * 0.10).toInt(),
            (c.w * 0.92).toInt(),
            (c.h * 0.10).toInt(),
        )
        g.color = Color(0xFFE2B84E.toInt())
        g.fillRect(
            (c.cx - c.w * 0.45).toInt(),
            (c.baseY - c.h * 0.04).toInt(),
            (c.w * 0.90).toInt(),
            (c.h * 0.022).toInt(),
        )
        val left = c.cx - c.w * 0.14
        val cw = c.w * 0.60
        drawCutoutWindow(
            c,
            left + cw * 0.24,
            c.baseY - c.h * 0.46,
            cw * 0.52,
            c.h * 0.36,
            arched = true,
        )
        val vault =
            Path2D.Double().apply {
                moveTo(left - c.w * 0.03, c.baseY - c.h * 0.50)
                curveTo(
                    left + cw * 0.22,
                    c.baseY - c.h * 0.86,
                    left + cw * 0.78,
                    c.baseY - c.h * 0.86,
                    left + cw + c.w * 0.03,
                    c.baseY - c.h * 0.50,
                )
                closePath()
            }
        g.color = lit(c, Color(0xFF7B9E82.toInt()))
        g.fill(vault)
        val prev = g.clip
        g.clip(vault)
        g.color = shade(c, Color(0xFF55755E.toInt()))
        g.fillRect(
            (left + cw * 0.56).toInt(),
            (c.baseY - c.h * 0.88).toInt(),
            (cw * 0.6).toInt(),
            (c.h * 0.45).toInt(),
        )
        g.color = a(Color(0xFFDCEEE2.toInt()), 0.34f)
        for (rf in listOf(0.24, 0.42)) g.fillRect(
            (left + cw * rf).toInt(),
            (c.baseY - c.h * 0.80).toInt(),
            3,
            (c.h * 0.32).toInt(),
        )
        g.clip = prev
        g.color = deep(c, Color(0xFF424E46.toInt()))
        g.fillRect(
            (left + cw * 0.10).toInt(),
            (c.baseY - c.h * 0.50).toInt(),
            4,
            (c.h * 0.40).toInt(),
        )
        g.fillRect(
            (left + cw * 0.86).toInt(),
            (c.baseY - c.h * 0.50).toInt(),
            4,
            (c.h * 0.40).toInt(),
        )
    }

    // -------------------------------------------------------------------------
    // 08. MARKET & NOREN — Cut-Paper Produce Lane + Kawara Ramen Nook & Chochin Lanterns
    // -------------------------------------------------------------------------
    private fun drawMarketAndNoren(c: DrawCtx) {
        val g = c.g
        val sx = c.cx - c.w * 0.46
        val sw = c.w * 0.40
        fillTwoPlaneVolume(
            c,
            sx,
            c.baseY - c.h * 0.25,
            sw * 0.78,
            sw * 0.22,
            c.h * 0.25,
            Color(0xFFE5CAA8.toInt()),
            plinth = false,
        )
        listOf(Color(0xFFE57449.toInt()), Color(0xFFF2B63D.toInt()), Color(0xFF7CA456.toInt()))
            .forEachIndexed { idx, col ->
                val bx = sx + sw * (0.06 + idx * 0.30)
                g.color = shade(c, Color(0xFF8F6242.toInt()))
                g.fill(
                    RoundRectangle2D.Double(
                        bx,
                        c.baseY - c.h * 0.29,
                        sw * 0.25,
                        c.h * 0.07,
                        2.0,
                        2.0,
                    )
                )
                g.color = if (c.isNight) mix(col, Color(0xFF241E30.toInt()), 0.4f) else col
                for (d in 0..2) g.fill(
                    Ellipse2D.Double(
                        bx + sw * (0.02 + d * 0.07),
                        c.baseY - c.h * 0.33,
                        sw * 0.11,
                        sw * 0.11,
                    )
                )
            }
        g.color = deep(c, Color(0xFF6B4837.toInt()))
        g.fillRect((sx + 2).toInt(), (c.baseY - c.h * 0.56).toInt(), 3, (c.h * 0.32).toInt())
        g.fillRect((sx + sw - 5).toInt(), (c.baseY - c.h * 0.56).toInt(), 3, (c.h * 0.32).toInt())
        drawGouacheAwning(
            c,
            sx - c.w * 0.02,
            sx + sw + c.w * 0.02,
            c.baseY - c.h * 0.68,
            c.baseY - c.h * 0.50,
            Color(0xFFC85D4A.toInt()),
            Color(0xFFFFF5E6.toInt()),
            5,
        )

        val rx = c.cx + c.w * 0.02
        val rw = c.w * 0.44
        fillTwoPlaneVolume(
            c,
            rx,
            c.baseY - c.h * 0.58,
            rw * 0.78,
            rw * 0.22,
            c.h * 0.58,
            Color(0xFFF3E7D6.toInt()),
            plinth = false,
        )
        drawCutoutWindow(c, rx + rw * 0.10, c.baseY - c.h * 0.36, rw * 0.62, c.h * 0.28)
        // Draped indigo split noren panels
        for (i in 0..2) {
            val nx = rx + rw * (0.06 + i * 0.24)
            g.color =
                if (i % 2 == 0) lit(c, Color(0xFF3E4E68.toInt()))
                else shade(c, Color(0xFF3E4E68.toInt()))
            g.fill(
                RoundRectangle2D.Double(nx, c.baseY - c.h * 0.50, rw * 0.20, c.h * 0.18, 2.0, 2.0)
            )
            g.color = a(Color(0xFFFFF5E6.toInt()), 0.55f)
            g.fill(Ellipse2D.Double(nx + rw * 0.065, c.baseY - c.h * 0.44, rw * 0.07, rw * 0.07))
        }
        // Two-plane curved kawara tiled eaves!
        g.color = lit(c, Color(0xFF4A5362.toInt()))
        g.fill(
            poly(
                rx - c.w * 0.04 to c.baseY - c.h * 0.54,
                rx + rw * 0.38 to c.baseY - c.h * 0.72,
                rx + rw * 0.78 to c.baseY - c.h * 0.54,
            )
        )
        g.color = shade(c, Color(0xFF343B46.toInt()))
        g.fill(
            poly(
                rx + rw * 0.38 to c.baseY - c.h * 0.72,
                rx + rw + c.w * 0.06 to c.baseY - c.h * 0.54,
                rx + rw * 0.78 to c.baseY - c.h * 0.54,
            )
        )
        // Glowing red-amber chochin paper lanterns
        for (lx in listOf(rx + rw * 0.08, rx + rw * 0.88)) {
            val ly = c.baseY - c.h * 0.41
            val hr = (c.w * 0.065).toFloat()
            g.paint =
                RadialGradientPaint(
                    lx.toFloat(),
                    ly.toFloat(),
                    hr,
                    floatArrayOf(0f, 1f),
                    arrayOf(
                        a(c.pal.windowGlow, if (c.isNight) 0.88f else 0.48f),
                        a(c.pal.windowGlow, 0f),
                    ),
                )
            g.fill(Ellipse2D.Double(lx - hr, ly - hr, hr * 2.0, hr * 2.0))
            g.color = Color(0xFFE0624C.toInt())
            g.fill(Ellipse2D.Double(lx - c.w * 0.026, ly - c.h * 0.045, c.w * 0.052, c.h * 0.09))
        }
        drawSoftSteam(c, rx + rw * 0.58, c.baseY - c.h * 0.72)
    }

    // -------------------------------------------------------------------------
    // 09. TIMBER BATHHOUSE — Sculpted Cedar Vault, Glass Ribs, Turquoise Pool & Umbrella
    // -------------------------------------------------------------------------
    private fun drawTimberBathhouse(c: DrawCtx) {
        val g = c.g
        val poolCol = if (c.isNight) Color(0xFF2B6878.toInt()) else Color(0xFF5CB2BA.toInt())
        g.color = a(poolCol, 0.92f)
        g.fill(Ellipse2D.Double(c.cx - c.w * 0.46, c.baseY - c.h * 0.02, c.w * 0.92, c.h * 0.12))
        g.color = a(Color(0xFFDFF8FA.toInt()), 0.60f)
        g.fill(
            RoundRectangle2D.Double(
                c.cx - c.w * 0.28,
                c.baseY + c.h * 0.02,
                c.w * 0.36,
                2.5,
                2.0,
                2.0,
            )
        )
        val vault =
            Path2D.Double().apply {
                moveTo(c.cx - c.w * 0.40, c.baseY)
                lineTo(c.cx - c.w * 0.40, c.baseY - c.h * 0.42)
                curveTo(
                    c.cx - c.w * 0.22,
                    c.baseY - c.h * 0.92,
                    c.cx + c.w * 0.22,
                    c.baseY - c.h * 0.92,
                    c.cx + c.w * 0.40,
                    c.baseY - c.h * 0.42,
                )
                lineTo(c.cx + c.w * 0.40, c.baseY)
                closePath()
            }
        g.color = lit(c, Color(0xFFF3ECE4.toInt()))
        g.fill(vault)
        val prev = g.clip
        g.clip(vault)
        g.color = shade(c, Color(0xFFE6D9CC.toInt()))
        g.fillRect(
            (c.cx + c.w * 0.12).toInt(),
            (c.baseY - c.h * 0.95).toInt(),
            (c.w * 0.4).toInt(),
            (c.h * 1.0).toInt(),
        )
        g.color = lit(c, Color(0xFFB88B68.toInt()))
        g.fillRect(
            (c.cx - c.w * 0.40).toInt(),
            (c.baseY - c.h * 0.26).toInt(),
            (c.w * 0.52).toInt(),
            (c.h * 0.26).toInt(),
        )
        g.color = shade(c, Color(0xFF9C7050.toInt()))
        g.fillRect(
            (c.cx + c.w * 0.12).toInt(),
            (c.baseY - c.h * 0.26).toInt(),
            (c.w * 0.30).toInt(),
            (c.h * 0.26).toInt(),
        )
        g.clip = prev
        val glass =
            Path2D.Double().apply {
                moveTo(c.cx - c.w * 0.29, c.baseY - c.h * 0.48)
                curveTo(
                    c.cx - c.w * 0.14,
                    c.baseY - c.h * 0.82,
                    c.cx + c.w * 0.14,
                    c.baseY - c.h * 0.82,
                    c.cx + c.w * 0.29,
                    c.baseY - c.h * 0.48,
                )
                closePath()
            }
        g.color = if (c.isNight) Color(0xFFFFDA8A.toInt()) else Color(0xFF95C4CC.toInt())
        g.fill(glass)
        g.color = deep(c, Color(0xFF6B4E3C.toInt()))
        for (rx in listOf(-0.16, 0.0, 0.16)) g.fillRect(
            (c.cx + c.w * rx - 1.5).toInt(),
            (c.baseY - c.h * 0.78).toInt(),
            3,
            (c.h * 0.30).toInt(),
        )
        drawCutoutWindow(
            c,
            c.cx - c.w * 0.13,
            c.baseY - c.h * 0.34,
            c.w * 0.26,
            c.h * 0.34,
            arched = true,
        )
        drawCutoutWindow(
            c,
            c.cx - c.w * 0.34,
            c.baseY - c.h * 0.38,
            c.w * 0.12,
            c.h * 0.16,
            arched = true,
        )
        drawCutoutWindow(
            c,
            c.cx + c.w * 0.22,
            c.baseY - c.h * 0.38,
            c.w * 0.12,
            c.h * 0.16,
            arched = true,
        )
        val umX = c.cx + c.w * 0.36
        val umY = c.baseY - c.h * 0.17
        g.color = deep(c, Color(0xFF6B4F3E.toInt()))
        g.fillRect((umX - 1.2).toInt(), umY.toInt(), 2, (c.h * 0.16).toInt())
        g.color = lit(c, Color(0xFFD9725B.toInt()))
        g.fill(
            Arc2D.Double(
                umX - c.w * 0.10,
                umY - c.h * 0.05,
                c.w * 0.20,
                c.h * 0.11,
                0.0,
                180.0,
                Arc2D.CHORD,
            )
        )
        g.color = Color(0xFFFFF5E6.toInt())
        g.fill(
            Arc2D.Double(
                umX - c.w * 0.04,
                umY - c.h * 0.05,
                c.w * 0.08,
                c.h * 0.11,
                0.0,
                180.0,
                Arc2D.CHORD,
            )
        )
        drawGouacheFoliage(
            c,
            c.cx - c.w * 0.43,
            c.baseY - c.h * 0.08,
            c.w * 0.09,
            c.h * 0.08,
            Color(0xFF476656.toInt()),
            Color(0xFF6B917A.toInt()),
            Color(0xFFA0C2A8.toInt()),
        )
    }

    // -------------------------------------------------------------------------
    // 10. GULL-WING TERMINAL — Faceted Art Deco Tower + Sculpted Gull-Wing Canopy
    // -------------------------------------------------------------------------
    private fun drawGullwingTerminal(c: DrawCtx) {
        val g = c.g
        // Two-plane tapered control tower shaft
        g.color = lit(c, Color(0xFFF3ECE4.toInt()))
        g.fill(
            poly(
                c.cx - c.w * 0.11 to c.baseY - c.h * 0.26,
                c.cx - c.w * 0.06 to c.baseY - c.h * 0.72,
                c.cx + c.w * 0.01 to c.baseY - c.h * 0.72,
                c.cx + c.w * 0.01 to c.baseY - c.h * 0.26,
            )
        )
        g.color = shade(c, Color(0xFFF3ECE4.toInt()))
        g.fill(
            poly(
                c.cx + c.w * 0.01 to c.baseY - c.h * 0.26,
                c.cx + c.w * 0.01 to c.baseY - c.h * 0.72,
                c.cx + c.w * 0.06 to c.baseY - c.h * 0.72,
                c.cx + c.w * 0.11 to c.baseY - c.h * 0.26,
            )
        )
        // Tinted wrap-around cab (lit left facet + shaded right facet!)
        g.color = if (c.isNight) Color(0xFFFFE598.toInt()) else Color(0xFFAAD2D6.toInt())
        g.fill(
            poly(
                c.cx - c.w * 0.11 to c.baseY - c.h * 0.72,
                c.cx - c.w * 0.18 to c.baseY - c.h * 0.87,
                c.cx + c.w * 0.02 to c.baseY - c.h * 0.87,
                c.cx + c.w * 0.02 to c.baseY - c.h * 0.72,
            )
        )
        g.color = if (c.isNight) Color(0xFFE6B650.toInt()) else Color(0xFF7CA7AC.toInt())
        g.fill(
            poly(
                c.cx + c.w * 0.02 to c.baseY - c.h * 0.72,
                c.cx + c.w * 0.02 to c.baseY - c.h * 0.87,
                c.cx + c.w * 0.18 to c.baseY - c.h * 0.87,
                c.cx + c.w * 0.11 to c.baseY - c.h * 0.72,
            )
        )
        g.color = deep(c, Color(0xFF5D6D7E.toInt()))
        g.fill(
            RoundRectangle2D.Double(
                c.cx - c.w * 0.20,
                c.baseY - c.h * 0.91,
                c.w * 0.40,
                c.h * 0.048,
                4.0,
                4.0,
            )
        )
        g.fillRect((c.cx - 1).toInt(), (c.baseY - c.h * 0.99).toInt(), 2, (c.h * 0.08).toInt())
        val br = (c.w * 0.06).toFloat()
        g.paint =
            RadialGradientPaint(
                c.cx.toFloat(),
                (c.baseY - c.h * 0.99).toFloat(),
                br,
                floatArrayOf(0f, 1f),
                arrayOf(a(Color(0xFFE26658.toInt()), 0.85f), a(Color(0xFFE26658.toInt()), 0f)),
            )
        g.fill(Ellipse2D.Double(c.cx - br, c.baseY - c.h * 0.99 - br, br * 2.0, br * 2.0))
        g.color = Color(0xFFE26658.toInt())
        g.fill(Ellipse2D.Double(c.cx - 3.5, c.baseY - c.h * 1.00, 7.0, 7.0))
        // Swept sculpted gull-wing terminal canopy + two-plane departure hall
        fillTwoPlaneVolume(
            c,
            c.cx - c.w * 0.40,
            c.baseY - c.h * 0.25,
            c.w * 0.56,
            c.w * 0.24,
            c.h * 0.25,
            Color(0xFFF6EFE6.toInt()),
        )
        g.color = lit(c, Color(0xFFB88864.toInt()))
        g.fill(
            poly(
                c.cx - c.w * 0.46 to c.baseY - c.h * 0.30,
                c.cx to c.baseY - c.h * 0.44,
                c.cx to c.baseY - c.h * 0.34,
                c.cx - c.w * 0.44 to c.baseY - c.h * 0.24,
            )
        )
        g.color = shade(c, Color(0xFF8C6244.toInt()))
        g.fill(
            poly(
                c.cx to c.baseY - c.h * 0.44,
                c.cx + c.w * 0.46 to c.baseY - c.h * 0.30,
                c.cx + c.w * 0.44 to c.baseY - c.h * 0.24,
                c.cx to c.baseY - c.h * 0.34,
            )
        )
        drawCastEavesShadow(c, c.cx - c.w * 0.40, c.baseY - c.h * 0.25, c.w * 0.80, c.h * 0.045)
        for (i in -1..1) drawCutoutWindow(
            c,
            c.cx + i * c.w * 0.24 - c.w * 0.08,
            c.baseY - c.h * 0.21,
            c.w * 0.16,
            c.h * 0.15,
        )
        // Minimal lineless paper-plane silhouette soaring above
        g.color = a(if (c.isNight) Color(0xFFF4E4DC.toInt()) else Color(0xFF5A6D7E.toInt()), 0.65f)
        g.fill(
            poly(
                c.cx + c.w * 0.30 to c.baseY - c.h * 0.76,
                c.cx + c.w * 0.44 to c.baseY - c.h * 0.84,
                c.cx + c.w * 0.34 to c.baseY - c.h * 0.81,
            )
        )
    }
}
