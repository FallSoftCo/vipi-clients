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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * v3.1 — Lineless Monument Valley × Studio Ghibli × Risograph Tactile Architectural Gallery:
 * - Distinct harmonious material color identity across all 10 structures (limestone, cedar,
 *   butter-ochre plaster, terracotta-blush limewash, chalk travertine, aged red brick, honey
 *   sandstone, dark charred cedar, hinoki cypress, cool mist-concrete).
 * - Purely lineless abstract texture: mottled gouache washes, offset masonry brick/stone clusters,
 *   alternating timber plank bands, stepped roof tile/thatch courses, sage moss tufts.
 * - Sculpted micro-details: ribbed chochin paper lanterns with bamboo bands & silk tassels, brass
 *   gooseneck wall sconces with light cones, hanging hexagonal gazebo lantern, clock dial with 12
 *   hour ticks & hands, ivy chains, produce crates, and water ripples.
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
        val shCol = if (pal.isNight) Color(0xFF0E0B18.toInt()) else Color(0xFF5D4642.toInt())
        g.color = a(shCol, if (pal.isNight) 0.44f else 0.18f)
        g.fill(Ellipse2D.Double(cx - w * 0.47, baseY - h * 0.028, w * 0.99, h * 0.088))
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

    /** Sunlit front wall tone (preserves distinct material hue in both day & twilight!). */
    private fun lit(c: DrawCtx, base: Color): Color =
        if (c.isNight) mix(base, Color(0xFF2D2540.toInt()), 0.48f)
        else mix(base, Color(0xFFFFF8EC.toInt()), 0.12f)

    /** Shaded return/side wall tone (strong value & cool-temperature separation). */
    private fun shade(c: DrawCtx, base: Color): Color =
        if (c.isNight) mix(base, Color(0xFF181328.toInt()), 0.62f)
        else mix(base, Color(0xFF4F4358.toInt()), 0.28f)

    /** Deep shadow tone for recesses, overhangs, caps & fascia trims. */
    private fun deep(c: DrawCtx, base: Color): Color =
        if (c.isNight) mix(base, Color(0xFF0F0B1C.toInt()), 0.72f)
        else mix(base, Color(0xFF362A38.toInt()), 0.44f)

    private fun poly(vararg pts: Pair<Double, Double>): Path2D.Double =
        Path2D.Double().apply {
            moveTo(pts[0].first, pts[0].second)
            for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
            closePath()
        }

    // -------------------------------------------------------------------------
    // LINELESS ABSTRACT MATERIAL TEXTURE PRIMITIVES
    // -------------------------------------------------------------------------

    /** Soft mottled gouache / limewash pigment washes (organic, tactile, zero lines). */
    private fun drawPlasterMottle(
        c: DrawCtx,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        base: Color,
        seed: Int,
    ) {
        val g = c.g
        val light = mix(base, Color(0xFFFFFBF2.toInt()), 0.28f)
        val warm = mix(base, Color(0xFF9C7258.toInt()), 0.22f)
        val patches =
            listOf(
                Triple(0.18, 0.26, 0.34),
                Triple(0.66, 0.22, 0.28),
                Triple(0.42, 0.62, 0.38),
                Triple(0.82, 0.74, 0.26),
                Triple(0.14, 0.80, 0.24),
            )
        patches.forEachIndexed { idx, (fx, fy, rf) ->
            val shift = ((seed * 17 + idx * 31) % 10 - 5) * 0.025
            val px = x + w * (fx + shift).coerceIn(0.08, 0.92)
            val py = y + h * fy
            val rw = w * rf
            val rh = h * (rf * 0.56)
            g.color = a(if (idx % 2 == 0) light else warm, if (c.isNight) 0.08f else 0.20f)
            g.fill(Ellipse2D.Double(px - rw * 0.5, py - rh * 0.5, rw, rh))
        }
    }

    /** Suggestive offset tonal brick or stone masonry clusters (zero outlines!). */
    private fun drawMasonryClusters(
        c: DrawCtx,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        base: Color,
        brickW: Double,
        brickH: Double,
        seed: Int,
        density: Int = 14,
        includeQuoins: Boolean = false,
    ) {
        val g = c.g
        val lighter = mix(base, Color(0xFFFFF0D8.toInt()), 0.24f)
        val darker = mix(base, Color(0xFF4B302C.toInt()), 0.24f)
        val warmer = mix(base, Color(0xFFD67852.toInt()), 0.22f)
        val cols = (w / brickW).toInt().coerceAtLeast(3)
        val rows = (h / brickH).toInt().coerceAtLeast(3)
        for (i in 0 until density) {
            val row = (seed * 7 + i * 13) % rows
            val col = (seed * 11 + i * 19 + row * 3) % cols
            val offset = if (row % 2 == 1) brickW * 0.5 else 0.0
            val bx = x + col * brickW + offset
            val by = y + row * brickH
            if (bx + brickW > x + w - 1 || by + brickH > y + h - 2) continue
            val colTone =
                when (i % 3) {
                    0 -> darker
                    1 -> lighter
                    else -> warmer
                }
            g.color = a(colTone, if (c.isNight) 0.22f else 0.36f)
            g.fill(RoundRectangle2D.Double(bx, by, brickW * 0.88, brickH * 0.78, 1.4, 1.4))
        }
        if (includeQuoins) {
            val qh = (brickH * 1.45).coerceAtLeast(4.5)
            var qy = y + 3.0
            var qi = 0
            while (qy + qh < y + h - 4.0) {
                val qw = if (qi % 2 == 0) brickW * 1.15 else brickW * 0.72
                g.color = a(if (qi % 2 == 0) lighter else darker, if (c.isNight) 0.20f else 0.34f)
                g.fill(RoundRectangle2D.Double(x + 1.0, qy, qw, qh * 0.82, 1.4, 1.4))
                qy += qh * 1.15
                qi++
            }
        }
    }

    /** Alternating low-contrast vertical or horizontal wood plank bands (4–8% shift). */
    private fun drawWoodPlanks(
        c: DrawCtx,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        base: Color,
        vertical: Boolean = true,
        plankCount: Int = 10,
    ) {
        val g = c.g
        val hi = mix(base, Color(0xFFFFF2DC.toInt()), 0.16f)
        val lo = mix(base, Color(0xFF3E291F.toInt()), 0.16f)
        for (i in 0 until plankCount) {
            g.color = a(if (i % 2 == 0) hi else lo, if (c.isNight) 0.14f else 0.26f)
            if (vertical) {
                val pw = w / plankCount
                val px = x + i * pw
                g.fillRect(px.toInt(), y.toInt(), (pw - 0.8).toInt().coerceAtLeast(1), h.toInt())
                // Subtle organic knot/grain tick
                val ky = y + h * ((i * 37 + 19) % 78 + 10) / 100.0
                g.color = a(lo, if (c.isNight) 0.18f else 0.28f)
                g.fill(Ellipse2D.Double(px + pw * 0.3, ky, (pw * 0.36).coerceAtLeast(1.8), 3.0))
            } else {
                val ph = h / plankCount
                val py = y + i * ph
                g.fillRect(x.toInt(), py.toInt(), w.toInt(), (ph - 0.8).toInt().coerceAtLeast(1))
            }
        }
    }

    /** Overlapping stepped tile / shingle / reed courses + optional sage moss accents. */
    private fun drawClippedRoofTiles(
        c: DrawCtx,
        shape: Path2D.Double,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        base: Color,
        rows: Int = 5,
        cols: Int = 8,
        moss: Boolean = false,
    ) {
        val g = c.g
        val prev = g.clip
        g.clip(shape)
        val hi = mix(base, Color(0xFFFFF4DE.toInt()), 0.20f)
        val lo = mix(base, Color(0xFF2F2330.toInt()), 0.22f)
        val rh = h / rows
        val cw = w / cols
        for (r in 0 until rows) {
            val ry = y + r * rh
            g.color = a(if (r % 2 == 0) hi else lo, if (c.isNight) 0.12f else 0.20f)
            g.fillRect(x.toInt(), ry.toInt(), w.toInt() + 2, (rh * 0.45).toInt().coerceAtLeast(2))
            for (k in 0 until cols) {
                if ((r * 7 + k * 13) % 5 != 0) continue
                val ox = if (r % 2 == 1) cw * 0.5 else 0.0
                val tx = x + k * cw + ox
                g.color = a(if ((r + k) % 2 == 0) lo else hi, if (c.isNight) 0.16f else 0.32f)
                g.fill(RoundRectangle2D.Double(tx, ry + 1.0, cw * 0.86, rh * 0.72, 2.0, 2.0))
            }
        }
        if (moss) {
            val mossCol = if (c.isNight) Color(0xFF3E5848.toInt()) else Color(0xFF7B9B64.toInt())
            g.color = a(mossCol, if (c.isNight) 0.45f else 0.78f)
            for (m in 0..3) {
                val mx = x + w * (0.14 + m * 0.24)
                val my = y + h * (0.76 + (m % 2) * 0.12)
                g.fill(Ellipse2D.Double(mx, my, w * 0.09, h * 0.10))
                g.fill(Ellipse2D.Double(mx + w * 0.05, my - 2.0, w * 0.06, h * 0.08))
            }
        }
        g.clip = prev
    }

    /** Crisp two-plane 3/4 architectural volume with selectable tactile surface texture! */
    private fun fillTwoPlaneVolume(
        c: DrawCtx,
        x: Double,
        y: Double,
        frontW: Double,
        sideW: Double,
        h: Double,
        base: Color,
        plinth: Boolean = true,
        texture: String = "plaster",
        seed: Int = 3,
    ) {
        val g = c.g
        val fLit = lit(c, base)
        val fBot = mix(fLit, shade(c, base), 0.20f)
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                y.toFloat(),
                x.toFloat(),
                (y + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(fLit, fBot),
            )
        g.fillRect(x.toInt(), y.toInt(), frontW.toInt() + 1, h.toInt() + 1)
        when (texture) {
            "brick" ->
                drawMasonryClusters(
                    c,
                    x,
                    y,
                    frontW,
                    h,
                    fLit,
                    (frontW * 0.11).coerceAtLeast(8.0),
                    (h * 0.055).coerceAtLeast(4.5),
                    seed,
                    density = 22,
                    includeQuoins = true,
                )
            "stone" ->
                drawMasonryClusters(
                    c,
                    x,
                    y,
                    frontW,
                    h,
                    fLit,
                    (frontW * 0.16).coerceAtLeast(10.0),
                    (h * 0.075).coerceAtLeast(6.0),
                    seed,
                    density = 12,
                    includeQuoins = true,
                )
            "wood" -> drawWoodPlanks(c, x, y, frontW, h, fLit, vertical = true, plankCount = 9)
            else -> drawPlasterMottle(c, x, y, frontW, h, fLit, seed)
        }

        if (sideW > 0.5) {
            val sCol = shade(c, base)
            g.color = sCol
            g.fillRect((x + frontW).toInt(), y.toInt(), sideW.toInt() + 1, h.toInt() + 1)
            when (texture) {
                "brick",
                "stone" ->
                    drawMasonryClusters(
                        c,
                        x + frontW,
                        y,
                        sideW,
                        h,
                        sCol,
                        (sideW * 0.34).coerceAtLeast(7.0),
                        (h * 0.06).coerceAtLeast(4.5),
                        seed + 7,
                        density = 9,
                    )
                "wood" ->
                    drawWoodPlanks(
                        c,
                        x + frontW,
                        y,
                        sideW,
                        h,
                        sCol,
                        vertical = true,
                        plankCount = 4,
                    )
                else -> drawPlasterMottle(c, x + frontW, y, sideW, h, sCol, seed + 5)
            }
        }
        if (plinth) {
            val ph = (h * 0.105).coerceAtLeast(3.5)
            val pBase = mix(shade(c, base), Color(0xFF7B6B64.toInt()), 0.35f)
            g.color = pBase
            g.fillRect(x.toInt(), (y + h - ph).toInt(), frontW.toInt() + 1, ph.toInt() + 1)
            // Subtle ashlar stone cap line (filled strip, zero stroke!)
            g.color = a(lit(c, Color(0xFFEBE0D4.toInt())), 0.50f)
            g.fillRect(x.toInt(), (y + h - ph).toInt(), frontW.toInt() + 1, 2)
            drawMasonryClusters(
                c,
                x,
                y + h - ph,
                frontW,
                ph,
                pBase,
                (frontW * 0.18).coerceAtLeast(10.0),
                ph * 0.85,
                seed + 13,
                density = 4,
            )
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

    /** Crisp angled cast eaves shadow polygon. */
    private fun drawCastEavesShadow(c: DrawCtx, x: Double, y: Double, w: Double, depth: Double) {
        val sh = if (c.isNight) Color(0xFF0E0A1A.toInt()) else Color(0xFF362436.toInt())
        c.g.color = a(sh, if (c.isNight) 0.48f else 0.22f)
        c.g.fill(poly(x to y, x + w to y, x + w to y + depth * 0.65, x to y + depth))
    }

    // -------------------------------------------------------------------------
    // SCULPTED MICRO-DETAIL PROPS (NO FLAT CIRCLE LAMPS!)
    // -------------------------------------------------------------------------

    /**
     * Sculpted oval ribbed Japanese chochin paper lantern with top/bottom lacquered wood caps,
     * radial warm-core gradient, 3 curved bamboo rib bands, cream crest stripe & crimson tassel!
     */
    private fun drawChochinLantern(c: DrawCtx, cx: Double, cy: Double, lw: Double, lh: Double) {
        val g = c.g
        // Warm glow halo cast onto timber facade
        val hr = (maxOf(lw, lh) * 2.15).toFloat()
        g.paint =
            RadialGradientPaint(
                cx.toFloat(),
                cy.toFloat(),
                hr,
                floatArrayOf(0f, 0.45f, 1f),
                arrayOf(
                    a(Color(0xFFFFD484.toInt()), if (c.isNight) 0.72f else 0.36f),
                    a(Color(0xFFE87042.toInt()), if (c.isNight) 0.32f else 0.14f),
                    a(Color(0xFFE87042.toInt()), 0f),
                ),
            )
        g.fill(Ellipse2D.Double(cx - hr, cy - hr, hr * 2.0, hr * 2.0))

        // Hanging cord above
        g.color = deep(c, Color(0xFF2B1F1E.toInt()))
        g.fillRect((cx - 0.8).toInt(), (cy - lh * 0.78).toInt(), 2, (lh * 0.30).toInt())

        // Glowing oval paper body with warm incandescent interior core
        val body = Ellipse2D.Double(cx - lw * 0.5, cy - lh * 0.5, lw, lh)
        g.paint =
            RadialGradientPaint(
                (cx - lw * 0.06).toFloat(),
                (cy - lh * 0.08).toFloat(),
                (lh * 0.65).toFloat(),
                floatArrayOf(0f, 0.55f, 1f),
                arrayOf(
                    Color(0xFFFFECAA.toInt()),
                    Color(0xFFF07B4E.toInt()),
                    Color(0xFFC04236.toInt()),
                ),
            )
        g.fill(body)

        // Cream central belly band + subtle curved bamboo rib bands clipped to oval
        val prev = g.clip
        g.clip(body)
        g.color = a(Color(0xFFFFF4DA.toInt()), 0.36f)
        g.fillRect(
            (cx - lw * 0.6).toInt(),
            (cy - lh * 0.16).toInt(),
            (lw * 1.2).toInt(),
            (lh * 0.32).toInt(),
        )
        g.color = a(Color(0xFF5A221C.toInt()), 0.30f)
        for (rf in listOf(-0.26, 0.0, 0.26)) {
            val ry = cy + lh * rf
            g.fill(Ellipse2D.Double(cx - lw * 0.56, ry - 0.8, lw * 1.12, 1.8))
        }
        // Subtle vertical calligraphy mark on center band
        g.color = a(Color(0xFF3E1818.toInt()), 0.45f)
        g.fillRect((cx - 1.0).toInt(), (cy - lh * 0.10).toInt(), 2, (lh * 0.20).toInt())
        g.clip = prev

        // Top & bottom lacquered dark wood rim caps
        val capW = lw * 0.58
        val capH = (lh * 0.14).coerceAtLeast(2.2)
        g.color = Color(0xFF281D1E.toInt())
        g.fill(
            RoundRectangle2D.Double(
                cx - capW * 0.5,
                cy - lh * 0.5 - capH * 0.25,
                capW,
                capH,
                1.8,
                1.8,
            )
        )
        g.fill(
            RoundRectangle2D.Double(
                cx - capW * 0.5,
                cy + lh * 0.5 - capH * 0.75,
                capW,
                capH,
                1.8,
                1.8,
            )
        )

        // Hanging crimson silk tassel
        val ty = cy + lh * 0.5 + capH * 0.2
        g.color = Color(0xFFA83430.toInt())
        g.fill(
            poly(
                cx - 1.2 to ty,
                cx + 1.2 to ty,
                cx + 2.8 to ty + lh * 0.28,
                cx - 2.8 to ty + lh * 0.28,
            )
        )
    }

    /** Sculpted brass gooseneck wall sconce with flared shade & downward warm light cone! */
    private fun drawBrassWallSconce(c: DrawCtx, x: Double, y: Double, s: Double) {
        val g = c.g
        // Downward warm light cone spilled onto wall
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                y.toFloat(),
                x.toFloat(),
                (y + s * 4.2).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(
                    a(c.pal.windowGlow, if (c.isNight) 0.52f else 0.22f),
                    a(c.pal.windowGlow, 0f),
                ),
            )
        g.fill(
            poly(
                x - s * 0.45 to y + s * 0.25,
                x + s * 0.45 to y + s * 0.25,
                x + s * 1.9 to y + s * 4.2,
                x - s * 1.9 to y + s * 4.2,
            )
        )
        // Backplate + arm + flared brass hood + glowing amber bulb
        g.color = Color(0xFF8C663B.toInt())
        g.fill(RoundRectangle2D.Double(x - s * 0.22, y - s * 0.65, s * 0.44, s * 0.90, 2.0, 2.0))
        g.color = Color(0xFFD2A45E.toInt())
        g.fill(
            poly(
                x - s * 0.26 to y - s * 0.22,
                x + s * 0.26 to y - s * 0.22,
                x + s * 0.72 to y + s * 0.30,
                x - s * 0.72 to y + s * 0.30,
            )
        )
        g.color = Color(0xFFFFEEB0.toInt())
        g.fill(Ellipse2D.Double(x - s * 0.24, y + s * 0.22, s * 0.48, s * 0.36))
    }

    /** Sculpted hexagonal brass gazebo lantern (cap, tapered glass cage, glowing core, finial). */
    private fun drawHangingBrassLantern(c: DrawCtx, cx: Double, topY: Double, s: Double) {
        val g = c.g
        val cy = topY + s * 1.0
        val hr = (s * 4.4).toFloat()
        g.paint =
            RadialGradientPaint(
                cx.toFloat(),
                cy.toFloat(),
                hr,
                floatArrayOf(0f, 1f),
                arrayOf(
                    a(c.pal.windowGlow, if (c.isNight) 0.88f else 0.46f),
                    a(c.pal.windowGlow, 0f),
                ),
            )
        g.fill(Ellipse2D.Double(cx - hr, cy - hr, hr * 2.0, hr * 2.0))
        g.color = Color(0xFF3E302C.toInt())
        g.fillRect((cx - 0.8).toInt(), (topY - s * 0.5).toInt(), 2, (s * 0.7).toInt())
        // Flared cap + glowing tapered glass cage + base rim + finial drop
        g.color = Color(0xFF56423B.toInt())
        g.fill(poly(cx to topY, cx + s * 0.95 to topY + s * 0.45, cx - s * 0.95 to topY + s * 0.45))
        g.color = Color(0xFFFFEBA8.toInt())
        g.fill(
            poly(
                cx - s * 0.62 to topY + s * 0.45,
                cx + s * 0.62 to topY + s * 0.45,
                cx + s * 0.42 to topY + s * 1.38,
                cx - s * 0.42 to topY + s * 1.38,
            )
        )
        g.color = Color(0xFF56423B.toInt())
        g.fillRect((cx - 0.7).toInt(), (topY + s * 0.45).toInt(), 2, (s * 0.93).toInt())
        g.fillRect(
            (cx - s * 0.50).toInt(),
            (topY + s * 1.36).toInt(),
            (s * 1.0).toInt(),
            (s * 0.20).toInt().coerceAtLeast(2),
        )
        g.fill(
            poly(
                cx - s * 0.20 to topY + s * 1.56,
                cx + s * 0.20 to topY + s * 1.56,
                cx to topY + s * 1.92,
            )
        )
    }

    /** Climbing lineless gouache ivy vine along a chimney or stone corner. */
    private fun drawIvyChain(c: DrawCtx, x: Double, topY: Double, botY: Double, spread: Double) {
        val g = c.g
        val dCol = if (c.isNight) Color(0xFF284238.toInt()) else Color(0xFF476B4C.toInt())
        val lCol = if (c.isNight) Color(0xFF3F6452.toInt()) else Color(0xFF77A168.toInt())
        var y = topY
        var i = 0
        while (y < botY) {
            val dx = sin(i * 1.3) * spread * 0.55
            g.color = if (i % 2 == 0) dCol else lCol
            g.fill(
                Ellipse2D.Double(
                    x + dx - spread * 0.34,
                    y - spread * 0.22,
                    spread * 0.68,
                    spread * 0.46,
                )
            )
            y += spread * 0.62
            i++
        }
    }

    /** Recessed cutout window with warm interior silhouettes, mullions, sills & flowerboxes. */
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
                    arrayOf(a(c.pal.windowGlow, 0.56f), a(c.pal.windowGlow, 0f)),
                )
            g.fill(Ellipse2D.Double(x + w * 0.5 - gr, y + h * 0.5 - gr, gr * 2.0, gr * 2.0))
        }
        if (shutters != null) {
            val shW = w * 0.29
            for ((sx, col) in
                listOf((x - shW - 2.0) to lit(c, shutters), (x + w + 2.0) to shade(c, shutters))) {
                g.color = col
                g.fill(RoundRectangle2D.Double(sx, y, shW, h, 2.0, 2.0))
                g.color = a(deep(c, shutters), 0.38f)
                var ly = y + h * 0.14
                while (ly < y + h * 0.88) {
                    g.fillRect(
                        (sx + 1.5).toInt(),
                        ly.toInt(),
                        (shW - 3.0).toInt().coerceAtLeast(2),
                        (h * 0.055).toInt().coerceAtLeast(1),
                    )
                    ly += h * 0.15
                }
            }
        }
        val frame = makeWinShape(x - 2.2, y - 2.2, w + 4.4, h + 4.4, arched)
        g.color = a(if (c.isNight) Color(0xFF1A1424.toInt()) else Color(0xFF4F3A3C.toInt()), 0.58f)
        g.fill(frame)
        val glass = makeWinShape(x, y, w, h, arched)
        val topG = if (c.isNight) Color(0xFFFFF2BC.toInt()) else Color(0xFFFFEDBA.toInt())
        val botG = if (c.isNight) Color(0xFFEC9B38.toInt()) else Color(0xFFF0B85A.toInt())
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
                val shelf = if (c.isNight) Color(0xFF5A372B.toInt()) else Color(0xFF7D503C.toInt())
                val spinePalette =
                    listOf(
                        Color(0xFFB54E46.toInt()),
                        Color(0xFF4E7A6C.toInt()),
                        Color(0xFFC89B42.toInt()),
                        Color(0xFF5C6B8A.toInt()),
                        Color(0xFF7C5A76.toInt()),
                    )
                for ((rowIdx, sy) in listOf(0.42, 0.64, 0.85).withIndex()) {
                    g.color = a(shelf, 0.62f)
                    g.fillRect(
                        x.toInt(),
                        (y + h * sy).toInt(),
                        w.toInt() + 1,
                        (h * 0.045).toInt().coerceAtLeast(2),
                    )
                    for (bi in 0..5) {
                        val bx = x + 1.5 + bi * (w - 3) / 6.0
                        val bh = h * (0.11 + ((bi + rowIdx) % 3) * 0.032)
                        g.color = a(spinePalette[(bi + rowIdx * 2) % spinePalette.size], 0.62f)
                        g.fillRect(
                            bx.toInt(),
                            (y + h * sy - bh).toInt(),
                            ((w - 8) / 6.4).toInt().coerceAtLeast(2),
                            bh.toInt(),
                        )
                    }
                }
            }
            "bakery" -> {
                g.color = a(Color(0xFF7C4A30.toInt()), 0.56f)
                g.fillRect(x.toInt(), (y + h * 0.72).toInt(), w.toInt() + 1, (h * 0.28).toInt() + 1)
                // Sculpted golden croissants, tiered cake stand & warm pendant lamp
                g.color = Color(0xFFD68A46.toInt())
                for (i in 0..2) g.fill(
                    Ellipse2D.Double(x + w * (0.08 + i * 0.26), y + h * 0.60, w * 0.22, h * 0.14)
                )
                g.color = Color(0xFFF6EBE0.toInt())
                g.fillRect(
                    (x + w * 0.76).toInt(),
                    (y + h * 0.58).toInt(),
                    (w * 0.14).toInt(),
                    (h * 0.14).toInt(),
                )
                g.color = Color(0xFFE07478.toInt())
                g.fill(Ellipse2D.Double(x + w * 0.74, y + h * 0.50, w * 0.18, h * 0.10))
                val px = x + w * 0.42
                g.color = a(Color(0xFF5D3A2E.toInt()), 0.50f)
                g.fillRect((px - 0.8).toInt(), y.toInt(), 2, (h * 0.26).toInt())
                g.fill(
                    poly(
                        px - w * 0.12 to y + h * 0.34,
                        px to y + h * 0.22,
                        px + w * 0.12 to y + h * 0.34,
                    )
                )
            }
            else -> {
                val px = x + w * 0.50
                g.color = a(Color(0xFF6B4438.toInt()), 0.46f)
                g.fillRect((px - 0.8).toInt(), y.toInt(), 2, (h * 0.26).toInt())
                g.fill(
                    poly(
                        px - w * 0.16 to y + h * 0.34,
                        px to y + h * 0.22,
                        px + w * 0.16 to y + h * 0.34,
                    )
                )
                g.color = a(Color(0xFFF6C2AE.toInt()), 0.48f)
                g.fill(poly(x to y, x + w * 0.32 to y, x + w * 0.12 to y + h, x to y + h))
            }
        }
        g.color = a(Color.WHITE, if (c.isNight) 0.10f else 0.26f)
        g.fill(
            poly(x + w * 0.14 to y, x + w * 0.34 to y, x + w * 0.08 to y + h, x - w * 0.08 to y + h)
        )
        g.clip = prev

        val mCol = a(if (c.isNight) Color(0xFF281F34.toInt()) else Color(0xFFFFF8EC.toInt()), 0.90f)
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
        g.color = lit(c, Color(0xFFEBE0D2.toInt()))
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
            g.color = shade(c, Color(0xFF9F5B46.toInt()))
            g.fill(RoundRectangle2D.Double(x - 2.0, y + h - bh * 0.1, w + 4.0, bh, 2.5, 2.5))
            for ((fx, fc) in
                listOf(
                    0.16 to Color(0xFFD65E58.toInt()),
                    0.38 to Color(0xFF56844E.toInt()),
                    0.62 to Color(0xFFF5A092.toInt()),
                    0.84 to Color(0xFFFFE598.toInt()),
                )) {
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
            )) {
            g.fill(
                Ellipse2D.Double(
                    cx + rx * dx - rx * s * 0.5,
                    cy + ry * dy - ry * s * 0.5,
                    rx * s,
                    ry * s * 0.85,
                )
            )
        }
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
            g.color = if (i % 2 == 0) lit(c, primary) else lit(c, cream)
            g.fill(poly(x0 + 2 to topY, x1 + 2 to topY, x1 to botY, x0 to botY))
            g.color = if (i % 2 == 0) shade(c, primary) else shade(c, cream)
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
    // 01. PARISIAN CAFÉ — Warm Cream Limestone (#EFE4D2) + Slate-Indigo Mansard + Brass Sconces
    // -------------------------------------------------------------------------
    private fun drawCafeMansard(c: DrawCtx) {
        val g = c.g
        val left = c.cx - c.w * 0.39
        val fW = c.w * 0.58
        val sW = c.w * 0.18
        val eavesY = c.baseY - c.h * 0.68
        val chX = left + fW + sW * 0.45
        g.color = shade(c, Color(0xFFA05B4B.toInt()))
        g.fillRect(
            (chX - c.w * 0.036).toInt(),
            (c.baseY - c.h * 0.96).toInt(),
            (c.w * 0.072).toInt(),
            (c.h * 0.24).toInt(),
        )
        drawSoftSteam(c, chX, c.baseY - c.h * 0.96)
        val mFront =
            poly(
                left - c.w * 0.04 to eavesY,
                left + c.w * 0.06 to c.baseY - c.h * 0.90,
                left + fW to c.baseY - c.h * 0.90,
                left + fW + c.w * 0.02 to eavesY,
            )
        g.color = lit(c, Color(0xFF4B5B72.toInt()))
        g.fill(mFront)
        drawClippedRoofTiles(
            c,
            mFront,
            left - c.w * 0.04,
            c.baseY - c.h * 0.90,
            fW + c.w * 0.06,
            eavesY - (c.baseY - c.h * 0.90),
            Color(0xFF4B5B72.toInt()),
            rows = 4,
            cols = 7,
        )
        g.color = shade(c, Color(0xFF394658.toInt()))
        g.fill(
            poly(
                left + fW to c.baseY - c.h * 0.90,
                left + fW + sW - c.w * 0.05 to c.baseY - c.h * 0.90,
                left + fW + sW + c.w * 0.04 to eavesY,
                left + fW to eavesY,
            )
        )
        g.color = a(Color.WHITE, if (c.isNight) 0.06f else 0.16f)
        for (i in 1..4) g.fillRect(
            (left + fW * (i / 5.0)).toInt(),
            (c.baseY - c.h * 0.89).toInt(),
            2,
            (eavesY - (c.baseY - c.h * 0.89)).toInt(),
        )
        val dw = c.w * 0.22
        val dx = left + fW * 0.50 - dw * 0.5
        val dy = c.baseY - c.h * 0.94
        g.color = lit(c, Color(0xFFEFE4D2.toInt()))
        g.fill(makeWinShape(dx - 3, dy - 2, dw + 6, c.h * 0.26, arched = true))
        drawCutoutWindow(c, dx + 2, dy + 8, dw - 4, c.h * 0.15, arched = true)
        // Delicate wrought-iron balcony railing & flowerbox at arched dormer
        g.color = deep(c, Color(0xFF3A353E.toInt()))
        val balX = dx - 5.0
        val balW = dw + 10.0
        val balY = dy + c.h * 0.165
        g.fillRect(balX.toInt(), balY.toInt(), balW.toInt(), 2)
        g.fillRect(balX.toInt(), (balY + c.h * 0.055).toInt(), balW.toInt(), 2)
        for (bi in 0..4) g.fillRect(
            (balX + bi * (balW / 4.2)).toInt(),
            balY.toInt(),
            2,
            (c.h * 0.055).toInt(),
        )
        g.color = Color(0xFFD65E58.toInt())
        g.fill(Ellipse2D.Double(dx + dw * 0.12, balY - 3.5, 6.0, 5.5))
        g.color = Color(0xFF56844E.toInt())
        g.fill(Ellipse2D.Double(dx + dw * 0.42, balY - 4.0, 6.5, 5.5))
        g.color = Color(0xFFF5A092.toInt())
        g.fill(Ellipse2D.Double(dx + dw * 0.70, balY - 3.5, 6.0, 5.5))
        fillTwoPlaneVolume(
            c,
            left,
            eavesY,
            fW,
            sW,
            c.h * 0.68,
            Color(0xFFEFE4D2.toInt()),
            texture = "stone",
            seed = 1,
        )
        drawCastEavesShadow(c, left, eavesY, fW + sW, c.h * 0.06)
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
        g.color = Color(0xFFE6C275.toInt())
        g.fillRect(
            (left + fW * 0.14).toInt(),
            (c.baseY - c.h * 0.63).toInt(),
            (fW * 0.72).toInt(),
            2,
        )
        g.fillRect(
            (left + fW * 0.14).toInt(),
            (c.baseY - c.h * 0.538).toInt(),
            (fW * 0.72).toInt(),
            2,
        )
        g.color = Color(0xFFFFEAB5.toInt())
        g.font = Font("P052", Font.BOLD, (c.h * 0.056).toInt().coerceAtLeast(6))
        g.drawString(
            "CAFÉ",
            (left + fW * 0.5 - g.fontMetrics.stringWidth("CAFÉ") * 0.5).toInt(),
            (c.baseY - c.h * 0.564).toInt(),
        )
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
        drawGouacheAwning(
            c,
            left - c.w * 0.05,
            left + fW + c.w * 0.03,
            c.baseY - c.h * 0.46,
            c.baseY - c.h * 0.34,
            Color(0xFFBC4E4B.toInt()),
            Color(0xFFFBF2E4.toInt()),
            6,
        )
        // Thin brass awning support rods
        g.color = Color(0xFFD2A45E.toInt())
        for (rx in listOf(left + 2, left + fW - 4)) g.fill(
            poly(
                rx to c.baseY - c.h * 0.34,
                rx + 2 to c.baseY - c.h * 0.34,
                rx + 2 to c.baseY - c.h * 0.24,
                rx to c.baseY - c.h * 0.24,
            )
        )
        // Sculpted brass gooseneck wall sconces cleanly flanking ground-floor entrance & side wall
        // (zero sign overlap!)
        drawBrassWallSconce(c, left + fW * 0.575, c.baseY - c.h * 0.27, c.w * 0.024)
        drawBrassWallSconce(c, left + fW + sW * 0.52, c.baseY - c.h * 0.40, c.w * 0.022)
        // Chalkboard easel with steaming cup icon
        val ezX = left - c.w * 0.095
        g.color = deep(c, Color(0xFF3E4C46.toInt()))
        g.fill(
            poly(
                ezX to c.baseY,
                ezX + c.w * 0.025 to c.baseY - c.h * 0.16,
                ezX + c.w * 0.082 to c.baseY - c.h * 0.16,
                ezX + c.w * 0.057 to c.baseY,
            )
        )
        g.color = a(Color(0xFFFFF4DC.toInt()), 0.78f)
        g.fill(Ellipse2D.Double(ezX + c.w * 0.033, c.baseY - c.h * 0.125, c.w * 0.028, c.h * 0.032))
        g.fillRect(
            (ezX + c.w * 0.028).toInt(),
            (c.baseY - c.h * 0.075).toInt(),
            (c.w * 0.036).toInt(),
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
    // 02. PARK GAZEBO — Oiled Cedar + Moss Lattice + Verdigris Copper + Hexagonal Lantern
    // -------------------------------------------------------------------------
    private fun drawParkGazebo(c: DrawCtx) {
        val g = c.g
        val trunk = if (c.isNight) Color(0xFF2D222B.toInt()) else Color(0xFF6A4834.toInt())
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
        fillTwoPlaneVolume(
            c,
            gl - 4,
            c.baseY - c.h * 0.08,
            gw * 0.65,
            gw * 0.35 + 8,
            c.h * 0.08,
            Color(0xFFCBBBA4.toInt()),
            plinth = false,
            texture = "stone",
            seed = 2,
        )
        // Moss-sage lattice balustrade behind bench
        g.color = lit(c, Color(0xFF6E8A6E.toInt()))
        g.fillRect((gl + gw * 0.06).toInt(), (c.baseY - c.h * 0.20).toInt(), (gw * 0.88).toInt(), 3)
        g.color = a(shade(c, Color(0xFF567458.toInt())), 0.72f)
        for (i in 0..6) g.fillRect(
            (gl + gw * (0.10 + i * 0.13)).toInt(),
            (c.baseY - c.h * 0.20).toInt(),
            2,
            (c.h * 0.12).toInt(),
        )
        // Warm sunlit flagstone pool & carved oiled cedar diagonal knee-braces
        g.color =
            a(
                if (c.isNight) c.pal.windowGlow else Color(0xFFFFF0C4.toInt()),
                if (c.isNight) 0.28f else 0.34f,
            )
        g.fill(Ellipse2D.Double(c.cx - gw * 0.46, c.baseY - c.h * 0.035, gw * 0.92, c.h * 0.095))
        g.color = lit(c, Color(0xFF8C5A38.toInt()))
        g.fill(
            poly(
                gl + gw * 0.06 + 4 to roofY + 2,
                gl + gw * 0.06 + 4 to roofY + c.h * 0.11,
                gl + gw * 0.22 to roofY + 2,
            )
        )
        g.color = shade(c, Color(0xFF7D4E30.toInt()))
        g.fill(
            poly(
                gl + gw * 0.94 to roofY + 2,
                gl + gw * 0.94 to roofY + c.h * 0.11,
                gl + gw * 0.78 to roofY + 2,
            )
        )
        // Oiled warm cedar columns
        for ((pf, col) in
            listOf(
                0.06 to lit(c, Color(0xFF9C6640.toInt())),
                0.34 to lit(c, Color(0xFF9C6640.toInt())),
                0.66 to shade(c, Color(0xFF8C5838.toInt())),
                0.94 to shade(c, Color(0xFF8C5838.toInt())),
            )) {
            g.color = col
            g.fillRect((gl + gw * pf).toInt(), roofY.toInt(), 5, (c.h * 0.42).toInt())
        }
        // Wooden slatted bench
        g.color = lit(c, Color(0xFF9C6442.toInt()))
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
        // Three-facet verdigris copper octagonal eaves with shingle bands!
        val fL =
            poly(
                gl - c.w * 0.09 to roofY + c.h * 0.03,
                c.cx to roofY - c.h * 0.28,
                c.cx - gw * 0.14 to roofY + c.h * 0.03,
            )
        val fM =
            poly(
                c.cx - gw * 0.14 to roofY + c.h * 0.03,
                c.cx to roofY - c.h * 0.28,
                c.cx + gw * 0.18 to roofY + c.h * 0.03,
            )
        val fR =
            poly(
                c.cx + gw * 0.18 to roofY + c.h * 0.03,
                c.cx to roofY - c.h * 0.28,
                gl + gw + c.w * 0.09 to roofY + c.h * 0.03,
            )
        g.color = lit(c, Color(0xFF5D9688.toInt()))
        g.fill(fL)
        drawClippedRoofTiles(
            c,
            fL,
            gl - c.w * 0.09,
            roofY - c.h * 0.28,
            c.w * 0.30,
            c.h * 0.32,
            Color(0xFF5D9688.toInt()),
            rows = 4,
            cols = 4,
            moss = true,
        )
        g.color = mix(lit(c, Color(0xFF4A7E72.toInt())), shade(c, Color(0xFF4A7E72.toInt())), 0.4f)
        g.fill(fM)
        g.color = shade(c, Color(0xFF3A6258.toInt()))
        g.fill(fR)
        g.color = Color(0xFFD9B266.toInt())
        g.fill(Ellipse2D.Double(c.cx - 4.0, roofY - c.h * 0.34, 8.0, 8.0))
        // Cascading wisteria petal clusters
        val wisteria = if (c.isNight) Color(0xFF8C76A8.toInt()) else Color(0xFFB592C8.toInt())
        for (i in 0..4) {
            val wx = gl + gw * (0.06 + i * 0.10)
            val len = c.h * (0.14 + (i % 3) * 0.045)
            for (d in 0..3) {
                g.color = a(wisteria, 0.90f - d * 0.14f)
                g.fill(Ellipse2D.Double(wx - 3.6, roofY + d * len * 0.24, 7.2, len * 0.34))
            }
        }
        drawHangingBrassLantern(c, c.cx, roofY + c.h * 0.04, c.w * 0.036)
    }

    // -------------------------------------------------------------------------
    // 03. CAT-SLIDE COTTAGE — Butter-Ochre Plaster (#EEDBA8) + Terracotta Tiles + Mossy Chimney
    // -------------------------------------------------------------------------
    private fun drawCatslideCottage(c: DrawCtx) {
        val g = c.g
        val left = c.cx - c.w * 0.38
        val fW = c.w * 0.48
        val sW = c.w * 0.20
        val wallTop = c.baseY - c.h * 0.50
        val chX = left + fW * 0.24
        val chShape =
            poly(
                chX - c.w * 0.055 to wallTop,
                chX - c.w * 0.042 to c.baseY - c.h * 0.94,
                chX + c.w * 0.042 to c.baseY - c.h * 0.94,
                chX + c.w * 0.055 to wallTop,
            )
        g.color = shade(c, Color(0xFF9C8D7E.toInt()))
        g.fill(chShape)
        drawMasonryClusters(
            c,
            chX - c.w * 0.05,
            c.baseY - c.h * 0.92,
            c.w * 0.10,
            c.h * 0.40,
            Color(0xFF9C8D7E.toInt()),
            c.w * 0.045,
            c.h * 0.045,
            seed = 4,
            density = 8,
        )
        drawIvyChain(c, chX - c.w * 0.03, c.baseY - c.h * 0.88, c.baseY - c.h * 0.55, c.w * 0.04)
        g.color = lit(c, Color(0xFFB86344.toInt()))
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
        fillTwoPlaneVolume(
            c,
            left,
            wallTop,
            fW,
            sW,
            c.h * 0.50,
            Color(0xFFEEDBA8.toInt()),
            texture = "plaster",
            seed = 3,
        )
        val peakX = left + fW * 0.50
        g.color = lit(c, Color(0xFFEEDBA8.toInt()))
        g.fill(poly(left to wallTop, peakX to c.baseY - c.h * 0.86, left + fW to wallTop))
        drawPlasterMottle(
            c,
            left + fW * 0.12,
            c.baseY - c.h * 0.80,
            fW * 0.76,
            c.h * 0.30,
            Color(0xFFEEDBA8.toInt()),
            9,
        )
        drawCastEavesShadow(c, left, wallTop, fW + sW, c.h * 0.08)
        val rLit =
            poly(
                left - c.w * 0.08 to wallTop + c.h * 0.06,
                peakX to c.baseY - c.h * 0.90,
                peakX to c.baseY - c.h * 0.78,
                left - c.w * 0.02 to wallTop + c.h * 0.10,
            )
        val rShade =
            poly(
                peakX to c.baseY - c.h * 0.90,
                left + fW + sW + c.w * 0.08 to c.baseY - c.h * 0.28,
                left + fW + sW + c.w * 0.02 to c.baseY - c.h * 0.24,
                left + fW to wallTop + c.h * 0.08,
            )
        g.color = lit(c, Color(0xFFAE563F.toInt()))
        g.fill(rLit)
        g.color = shade(c, Color(0xFF884133.toInt()))
        g.fill(rShade)
        drawClippedRoofTiles(
            c,
            rShade,
            peakX,
            c.baseY - c.h * 0.90,
            c.w * 0.55,
            c.h * 0.66,
            Color(0xFF884133.toInt()),
            rows = 6,
            cols = 6,
            moss = true,
        )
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
            shutters = Color(0xFF47634C.toInt()),
            flowerbox = true,
        )
        g.color = deep(c, Color(0xFF8F523E.toInt()))
        g.fill(
            makeWinShape(
                left + fW * 0.68,
                c.baseY - c.h * 0.30,
                fW * 0.24,
                c.h * 0.30,
                arched = true,
            )
        )
        // Irregular river-stone plinth pebbles (lineless tactile base!)
        for ((rx, ry, rw) in
            listOf(
                Triple(0.06, 0.04, 0.10),
                Triple(0.20, 0.03, 0.12),
                Triple(0.36, 0.045, 0.09),
                Triple(0.52, 0.035, 0.11),
            )) {
            g.color =
                a(
                    if (rw > 0.105) lit(c, Color(0xFFD5C4B0.toInt()))
                    else shade(c, Color(0xFFA09082.toInt())),
                    0.72f,
                )
            g.fill(
                Ellipse2D.Double(
                    left + (fW + sW) * rx,
                    c.baseY - c.h * ry,
                    c.w * rw * 0.72,
                    c.h * 0.042,
                )
            )
        }
        drawBrassWallSconce(c, left + fW * 0.95, c.baseY - c.h * 0.32, c.w * 0.021)
        drawCutoutWindow(c, left + fW + sW * 0.22, c.baseY - c.h * 0.26, sW * 0.56, c.h * 0.14)
        fillTwoPlaneVolume(
            c,
            left + fW + sW - 2,
            c.baseY - c.h * 0.11,
            c.w * 0.12,
            0.0,
            c.h * 0.11,
            Color(0xFFCBBBA4.toInt()),
            plinth = false,
            texture = "stone",
            seed = 8,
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
    // 04. THATCHED RETREAT — Dusty Terracotta-Blush Limewash (#E6C4B6) + Golden-Straw Thatch
    // -------------------------------------------------------------------------
    private fun drawThatchedRetreat(c: DrawCtx) {
        val g = c.g
        val left = c.cx - c.w * 0.36
        val fW = c.w * 0.52
        val sW = c.w * 0.18
        val wallTop = c.baseY - c.h * 0.44
        g.color = shade(c, Color(0xFF7D6B68.toInt()))
        g.fillRect(
            (c.cx - c.w * 0.26).toInt(),
            (c.baseY - c.h * 0.90).toInt(),
            (c.w * 0.075).toInt(),
            (c.h * 0.24).toInt(),
        )
        drawMasonryClusters(
            c,
            c.cx - c.w * 0.26,
            c.baseY - c.h * 0.88,
            c.w * 0.075,
            c.h * 0.20,
            Color(0xFF7D6B68.toInt()),
            c.w * 0.036,
            c.h * 0.04,
            seed = 6,
            density = 5,
        )
        drawSoftSteam(c, c.cx - c.w * 0.22, c.baseY - c.h * 0.90)
        fillTwoPlaneVolume(
            c,
            left,
            wallTop,
            fW,
            sW,
            c.h * 0.44,
            Color(0xFFE6C4B6.toInt()),
            texture = "plaster",
            seed = 5,
        )
        drawCastEavesShadow(c, left, wallTop, fW + sW, c.h * 0.09)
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
        g.color = lit(c, Color(0xFFC4985A.toInt()))
        g.fill(thBase)
        val prev = g.clip
        g.clip(thBase)
        // Curved organic dome shadow crescent (eliminates harsh vertical split!)
        val shCrescent =
            Path2D.Double().apply {
                moveTo(c.cx - c.w * 0.04, c.baseY - c.h * 0.94)
                curveTo(
                    c.cx + c.w * 0.18,
                    c.baseY - c.h * 0.78,
                    c.cx + c.w * 0.14,
                    c.baseY - c.h * 0.54,
                    c.cx + c.w * 0.08,
                    wallTop + c.h * 0.10,
                )
                lineTo(c.cx + c.w * 0.60, wallTop + c.h * 0.10)
                lineTo(c.cx + c.w * 0.60, c.baseY - c.h * 0.94)
                closePath()
            }
        g.color = a(shade(c, Color(0xFF7D5A52.toInt())), 0.78f)
        g.fill(shCrescent)
        // Overlapping golden reed courses + mossy eaves crest
        for (r in 0..4) {
            val ry = c.baseY - c.h * (0.84 - r * 0.088)
            g.color =
                a(
                    if (r % 2 == 0) Color(0xFFFFECB6.toInt()) else Color(0xFF5A3E30.toInt()),
                    if (c.isNight) 0.14f else 0.26f,
                )
            g.fill(Ellipse2D.Double(c.cx - c.w * 0.44, ry, c.w * 0.88, c.h * 0.056))
        }
        g.color = a(if (c.isNight) Color(0xFF3E5848.toInt()) else Color(0xFF789B62.toInt()), 0.74f)
        g.fill(Ellipse2D.Double(c.cx - c.w * 0.20, c.baseY - c.h * 0.93, c.w * 0.30, c.h * 0.08))
        // Weathered ridge cap binding strip along thatch crest
        g.color = a(Color(0xFF5A3E30.toInt()), 0.56f)
        g.fill(
            RoundRectangle2D.Double(
                c.cx - c.w * 0.12,
                c.baseY - c.h * 0.92,
                c.w * 0.24,
                c.h * 0.036,
                4.0,
                4.0,
            )
        )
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
            shutters = Color(0xFF564258.toInt()),
        )
        g.color = deep(c, Color(0xFF563E52.toInt()))
        g.fill(
            makeWinShape(
                left + fW * 0.64,
                c.baseY - c.h * 0.30,
                fW * 0.28,
                c.h * 0.30,
                arched = true,
            )
        )
        // Split Dutch half-door warm crack-of-light glow & garden fireflies
        g.color = a(c.pal.windowGlow, if (c.isNight) 0.78f else 0.42f)
        g.fillRect(
            (left + fW * 0.64 + 2).toInt(),
            (c.baseY - c.h * 0.155).toInt(),
            (fW * 0.28 - 4).toInt(),
            2,
        )
        g.color = Color(0xFFD9B266.toInt())
        g.fill(Ellipse2D.Double(left + fW * 0.83, c.baseY - c.h * 0.18, 4.2, 4.2))
        if (c.isNight) {
            for ((fx, fy) in listOf(-0.42 to 0.18, -0.36 to 0.26, 0.44 to 0.20)) {
                val fxPt = c.cx + c.w * fx
                val fyPt = c.baseY - c.h * fy
                g.color = a(Color(0xFFFFEA9E.toInt()), 0.55f)
                g.fill(Ellipse2D.Double(fxPt - 4.0, fyPt - 4.0, 8.0, 8.0))
                g.color = Color(0xFFFFF8DC.toInt())
                g.fill(Ellipse2D.Double(fxPt - 1.4, fyPt - 1.4, 2.8, 2.8))
            }
        }
        drawBrassWallSconce(c, left + fW * 0.59, c.baseY - c.h * 0.30, c.w * 0.020)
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
    // 05. ROTUNDA LIBRARY — Pale Chalk-Travertine (#E6E2D8) + Oxidized Verdigris-Teal Dome
    // -------------------------------------------------------------------------
    private fun drawRotundaLibrary(c: DrawCtx) {
        val g = c.g
        val left = c.cx - c.w * 0.42
        val bw = c.w * 0.84
        val wallTop = c.baseY - c.h * 0.48
        val drW = c.w * 0.48
        val drX = c.cx - drW * 0.5
        val drTop = c.baseY - c.h * 0.64
        fillTwoPlaneVolume(
            c,
            drX,
            drTop,
            drW * 0.56,
            drW * 0.44,
            c.h * 0.16,
            Color(0xFFE6E2D8.toInt()),
            plinth = false,
            texture = "stone",
            seed = 4,
        )
        for (i in -2..2) drawCutoutWindow(
            c,
            c.cx + i * drW * 0.17 - drW * 0.048,
            drTop + c.h * 0.035,
            drW * 0.096,
            c.h * 0.095,
            arched = true,
        )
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
        g.paint =
            LinearGradientPaint(
                drX.toFloat(),
                (c.baseY - c.h * 0.90).toFloat(),
                (drX + drW).toFloat(),
                (c.baseY - c.h * 0.62).toFloat(),
                floatArrayOf(0f, 0.55f, 1f),
                arrayOf(
                    lit(c, Color(0xFF68AAA0.toInt())),
                    lit(c, Color(0xFF47837C.toInt())),
                    shade(c, Color(0xFF2B5652.toInt())),
                ),
            )
        g.fill(dome)
        val prev = g.clip
        g.clip(dome)
        // Standing curved dome ribs + weathered verdigris patina band
        for (rf in listOf(-0.28, -0.10, 0.10, 0.28)) {
            g.color = a(if (rf < 0) Color(0xFFC8EDE4.toInt()) else Color(0xFF1F403D.toInt()), 0.36f)
            g.fill(Ellipse2D.Double(c.cx + drW * rf - 2.4, c.baseY - c.h * 0.90, 4.8, c.h * 0.30))
        }
        g.color = a(Color(0xFF9AD4C8.toInt()), if (c.isNight) 0.16f else 0.32f)
        g.fill(Ellipse2D.Double(drX + drW * 0.06, c.baseY - c.h * 0.72, drW * 0.88, c.h * 0.055))
        g.clip = prev
        // Sculpted cupola lantern drum with arched glowing window slit & brass spire finial
        g.color = lit(c, Color(0xFFE6E2D8.toInt()))
        g.fillRect(
            (c.cx - c.w * 0.044).toInt(),
            (c.baseY - c.h * 0.96).toInt(),
            (c.w * 0.088).toInt(),
            (c.h * 0.065).toInt(),
        )
        g.color = if (c.isNight) Color(0xFFFFE598.toInt()) else Color(0xFFF6D482.toInt())
        g.fill(
            makeWinShape(
                c.cx - c.w * 0.016,
                c.baseY - c.h * 0.95,
                c.w * 0.032,
                c.h * 0.044,
                arched = true,
            )
        )
        g.color = lit(c, Color(0xFF4F8C84.toInt()))
        g.fill(
            Arc2D.Double(
                c.cx - c.w * 0.052,
                c.baseY - c.h * 1.01,
                c.w * 0.104,
                c.h * 0.09,
                0.0,
                180.0,
                Arc2D.CHORD,
            )
        )
        g.color = Color(0xFFD9B266.toInt())
        g.fillRect((c.cx - 1).toInt(), (c.baseY - c.h * 1.035).toInt(), 2, (c.h * 0.032).toInt())
        g.fill(Ellipse2D.Double(c.cx - 3.2, c.baseY - c.h * 1.045, 6.4, 6.4))
        fillTwoPlaneVolume(
            c,
            left,
            wallTop,
            bw * 0.78,
            bw * 0.22,
            c.h * 0.48,
            Color(0xFFE6E2D8.toInt()),
            texture = "stone",
            seed = 7,
        )
        g.color = lit(c, Color(0xFFD4CEC2.toInt()))
        g.fillRect(
            (left - 4).toInt(),
            (wallTop - 4).toInt(),
            (bw * 0.78 + 4).toInt(),
            (c.h * 0.065).toInt(),
        )
        g.color = shade(c, Color(0xFFD4CEC2.toInt()))
        g.fillRect(
            (left + bw * 0.78).toInt(),
            (wallTop - 4).toInt(),
            (bw * 0.22 + 4).toInt(),
            (c.h * 0.065).toInt(),
        )
        drawCastEavesShadow(c, left, wallTop + c.h * 0.055, bw, c.h * 0.045)
        g.color = lit(c, Color(0xFFEDE8DE.toInt()))
        g.fill(
            poly(
                c.cx - c.w * 0.20 to wallTop - 4,
                c.cx to wallTop - c.h * 0.14,
                c.cx + c.w * 0.20 to wallTop - 4,
            )
        )
        // Fluted highlight/shadow pilaster strips
        for (pf in listOf(0.05, 0.34, 0.62)) {
            val px = left + bw * pf
            val pw = (bw * 0.046).coerceAtLeast(3.5)
            g.color = lit(c, Color(0xFFFAF6EE.toInt()))
            g.fillRect(px.toInt(), (wallTop + c.h * 0.06).toInt(), pw.toInt(), (c.h * 0.40).toInt())
            g.color = a(shade(c, Color(0xFFB5ADA0.toInt())), 0.45f)
            g.fillRect(
                (px + pw * 0.65).toInt(),
                (wallTop + c.h * 0.06).toInt(),
                (pw * 0.35).toInt().coerceAtLeast(1),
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
                if (st % 2 == 0) lit(c, Color(0xFFCBC4B6.toInt()))
                else shade(c, Color(0xFFCBC4B6.toInt()))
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
    // 06. SAWTOOTH LOFT — TRUE Aged Dusty Terracotta Red Brick (#C6725B / #A95A47)
    // -------------------------------------------------------------------------
    private fun drawSawtoothLoft(c: DrawCtx) {
        val g = c.g
        val left = c.cx - c.w * 0.39
        val fW = c.w * 0.56
        val sW = c.w * 0.16
        val skyGlaze = if (c.isNight) Color(0xFFFFDA80.toInt()) else Color(0xFF91B8C8.toInt())
        for (i in 0..2) {
            val bx = left + fW * (i / 3.0)
            val bayW = fW / 3.0
            g.color = lit(c, Color(0xFF4D515E.toInt()))
            g.fill(
                poly(
                    bx to c.baseY - c.h * 0.64,
                    bx + bayW to c.baseY - c.h * 0.90,
                    bx + bayW to c.baseY - c.h * 0.64,
                )
            )
            val gl =
                poly(
                    bx + 4 to c.baseY - c.h * 0.64,
                    bx + bayW - 3 to c.baseY - c.h * 0.85,
                    bx + bayW - 3 to c.baseY - c.h * 0.64,
                )
            g.color = skyGlaze
            g.fill(gl)
            g.color = a(Color.WHITE, if (c.isNight) 0.14f else 0.34f)
            g.fill(
                poly(
                    bx + bayW * 0.48 to c.baseY - c.h * 0.64,
                    bx + bayW * 0.68 to c.baseY - c.h * 0.80,
                    bx + bayW * 0.82 to c.baseY - c.h * 0.80,
                    bx + bayW * 0.62 to c.baseY - c.h * 0.64,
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
            Color(0xFFC6725B.toInt()),
            texture = "brick",
            seed = 11,
        )
        // Climbing ivy chain framing brick quoin corner
        drawIvyChain(c, left + 2.0, c.baseY - c.h * 0.56, c.baseY - c.h * 0.08, c.w * 0.036)
        g.color = lit(c, Color(0xFFD8D0C6.toInt()))
        g.fillRect(
            (left - 2).toInt(),
            (c.baseY - c.h * 0.65).toInt(),
            (fW + sW + 4).toInt(),
            (c.h * 0.048).toInt(),
        )
        drawCastEavesShadow(c, left, c.baseY - c.h * 0.60, fW + sW, c.h * 0.042)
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
        val fx = left + fW + sW - 2
        val fw = c.w * 0.12
        g.color = deep(c, Color(0xFF33303A.toInt()))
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
    // 07. CLOCKTOWER STATION — Honey-Sandstone (#DFC498) + Deep Forest-Teal Vault + Clock Ticks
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
            Color(0xFFDFC498.toInt()),
            texture = "stone",
            seed = 15,
        )
        g.color = lit(c, Color(0xFF3F6B66.toInt()))
        g.fill(
            poly(
                twX - 3 to c.baseY - c.h * 0.88,
                twX + twF * 0.75 to c.baseY - c.h * 1.00,
                twX + twF to c.baseY - c.h * 0.88,
            )
        )
        g.color = shade(c, Color(0xFF2B4D4A.toInt()))
        g.fill(
            poly(
                twX + twF * 0.75 to c.baseY - c.h * 1.00,
                twX + twF + twS + 3 to c.baseY - c.h * 0.88,
                twX + twF to c.baseY - c.h * 0.88,
            )
        )
        // Detailed enamel clock dial with brass rim, 12 hour ticks & angled hands (10:10!)
        val clR = twF * 0.44
        val clCx = twX + twF * 0.50
        val clCy = c.baseY - c.h * 0.74
        g.color = Color(0xFFC59B50.toInt())
        g.fill(Ellipse2D.Double(clCx - clR * 1.14, clCy - clR * 1.14, clR * 2.28, clR * 2.28))
        g.color = Color(0xFFFFF8E8.toInt())
        g.fill(Ellipse2D.Double(clCx - clR, clCy - clR, clR * 2, clR * 2))
        g.color = Color(0xFF42322E.toInt())
        for (t in 0 until 12) {
            val ang = t * (PI / 6.0)
            val tx = clCx + cos(ang) * clR * 0.78
            val ty = clCy + sin(ang) * clR * 0.78
            val tr = if (t % 3 == 0) 1.6 else 0.9
            g.fill(Ellipse2D.Double(tx - tr, ty - tr, tr * 2, tr * 2))
        }
        g.fill(
            poly(
                clCx - 1 to clCy + 1,
                clCx + 1 to clCy - 1,
                clCx - clR * 0.44 to clCy - clR * 0.30,
                clCx - clR * 0.48 to clCy - clR * 0.22,
            )
        )
        g.fill(
            poly(
                clCx - 1 to clCy - 1,
                clCx + 1 to clCy + 1,
                clCx + clR * 0.62 to clCy - clR * 0.34,
                clCx + clR * 0.58 to clCy - clR * 0.40,
            )
        )
        drawCutoutWindow(
            c,
            clCx - twF * 0.24,
            c.baseY - c.h * 0.54,
            twF * 0.48,
            c.h * 0.22,
            arched = true,
        )
        fillTwoPlaneVolume(
            c,
            c.cx - c.w * 0.46,
            c.baseY - c.h * 0.10,
            c.w * 0.92,
            0.0,
            c.h * 0.10,
            Color(0xFFCBBBA0.toInt()),
            plinth = false,
            texture = "stone",
            seed = 16,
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
        g.color = lit(c, Color(0xFF3F6B66.toInt()))
        g.fill(vault)
        drawClippedRoofTiles(
            c,
            vault,
            left - c.w * 0.03,
            c.baseY - c.h * 0.86,
            cw + c.w * 0.06,
            c.h * 0.38,
            Color(0xFF3F6B66.toInt()),
            rows = 4,
            cols = 7,
        )
        val prev = g.clip
        g.clip(vault)
        g.color = a(shade(c, Color(0xFF284644.toInt())), 0.62f)
        g.fillRect(
            (left + cw * 0.56).toInt(),
            (c.baseY - c.h * 0.88).toInt(),
            (cw * 0.6).toInt(),
            (c.h * 0.45).toInt(),
        )
        g.color = a(Color(0xFFCDE8E0.toInt()), 0.34f)
        for (rf in listOf(0.24, 0.42)) g.fillRect(
            (left + cw * rf).toInt(),
            (c.baseY - c.h * 0.80).toInt(),
            3,
            (c.h * 0.32).toInt(),
        )
        g.clip = prev
        // Subtle platform bench silhouette waiting beneath shed
        g.color = deep(c, Color(0xFF5A3F32.toInt()))
        g.fillRect(
            (left + cw * 0.06).toInt(),
            (c.baseY - c.h * 0.15).toInt(),
            (cw * 0.15).toInt(),
            3,
        )
        g.fillRect(
            (left + cw * 0.08).toInt(),
            (c.baseY - c.h * 0.15).toInt(),
            2,
            (c.h * 0.055).toInt(),
        )
        g.fillRect(
            (left + cw * 0.18).toInt(),
            (c.baseY - c.h * 0.15).toInt(),
            2,
            (c.h * 0.055).toInt(),
        )
        g.color = deep(c, Color(0xFF36423E.toInt()))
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
    // 08. MARKET & NOREN — Charred Cedar (#58433A) + Honey Beams + Sculpted Chochin Lanterns!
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
            Color(0xFFBA885E.toInt()),
            plinth = false,
            texture = "wood",
            seed = 19,
        )
        listOf(
                listOf(
                    Color(0xFFE57449.toInt()),
                    Color(0xFFF09652.toInt()),
                    Color(0xFFD6543E.toInt()),
                ),
                listOf(
                    Color(0xFFF2BC42.toInt()),
                    Color(0xFFE29D32.toInt()),
                    Color(0xFF9EB44E.toInt()),
                ),
                listOf(
                    Color(0xFF6B9C52.toInt()),
                    Color(0xFF4C7C46.toInt()),
                    Color(0xFF8C5D88.toInt()),
                ),
            )
            .forEachIndexed { idx, clusterCols ->
                val bx = sx + sw * (0.06 + idx * 0.30)
                g.color = shade(c, Color(0xFF7D5236.toInt()))
                g.fill(
                    RoundRectangle2D.Double(
                        bx,
                        c.baseY - c.h * 0.29,
                        sw * 0.25,
                        c.h * 0.075,
                        2.0,
                        2.0,
                    )
                )
                g.color = a(lit(c, Color(0xFFC29064.toInt())), 0.55f)
                g.fillRect((bx + 2).toInt(), (c.baseY - c.h * 0.26).toInt(), (sw * 0.22).toInt(), 2)
                for (d in 0..2) {
                    val fc = clusterCols[d]
                    val fx = bx + sw * (0.015 + d * 0.07)
                    val fy = c.baseY - c.h * (0.33 + (d % 2) * 0.025)
                    g.color = if (c.isNight) mix(fc, Color(0xFF241E30.toInt()), 0.35f) else fc
                    g.fill(Ellipse2D.Double(fx, fy, sw * 0.115, sw * 0.115))
                    // Painterly specular pop on stacked fruit
                    g.color = a(Color.WHITE, if (c.isNight) 0.22f else 0.46f)
                    g.fill(
                        Ellipse2D.Double(fx + sw * 0.022, fy + sw * 0.018, sw * 0.036, sw * 0.028)
                    )
                }
            }
        g.color = deep(c, Color(0xFF5A3B2A.toInt()))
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
        // Rich dark charred cedar ramen nook body (dramatic silhouette & color contrast!)
        fillTwoPlaneVolume(
            c,
            rx,
            c.baseY - c.h * 0.58,
            rw * 0.78,
            rw * 0.22,
            c.h * 0.58,
            Color(0xFF58433A.toInt()),
            plinth = false,
            texture = "wood",
            seed = 21,
        )
        // Warm natural honey-wood fascia beam & doorway posts
        g.color = lit(c, Color(0xFFBA885E.toInt()))
        g.fillRect(
            (rx - 2).toInt(),
            (c.baseY - c.h * 0.54).toInt(),
            (rw + 4).toInt(),
            (c.h * 0.042).toInt(),
        )
        g.fillRect(
            (rx + rw * 0.04).toInt(),
            (c.baseY - c.h * 0.50).toInt(),
            4,
            (c.h * 0.50).toInt(),
        )
        g.fillRect(
            (rx + rw * 0.74).toInt(),
            (c.baseY - c.h * 0.50).toInt(),
            4,
            (c.h * 0.50).toInt(),
        )
        drawCutoutWindow(c, rx + rw * 0.10, c.baseY - c.h * 0.36, rw * 0.62, c.h * 0.28)
        for (i in 0..2) {
            val nx = rx + rw * (0.06 + i * 0.24)
            g.color =
                if (i % 2 == 0) lit(c, Color(0xFF314462.toInt()))
                else shade(c, Color(0xFF283650.toInt()))
            g.fill(
                RoundRectangle2D.Double(nx, c.baseY - c.h * 0.50, rw * 0.20, c.h * 0.18, 2.0, 2.0)
            )
            g.color = a(Color(0xFFFFF5E6.toInt()), 0.62f)
            g.fill(Ellipse2D.Double(nx + rw * 0.065, c.baseY - c.h * 0.44, rw * 0.07, rw * 0.07))
        }
        val kLit =
            poly(
                rx - c.w * 0.04 to c.baseY - c.h * 0.54,
                rx + rw * 0.38 to c.baseY - c.h * 0.72,
                rx + rw * 0.78 to c.baseY - c.h * 0.54,
            )
        g.color = lit(c, Color(0xFF424B5A.toInt()))
        g.fill(kLit)
        drawClippedRoofTiles(
            c,
            kLit,
            rx - c.w * 0.04,
            c.baseY - c.h * 0.72,
            rw * 0.88,
            c.h * 0.18,
            Color(0xFF424B5A.toInt()),
            rows = 3,
            cols = 6,
        )
        g.color = shade(c, Color(0xFF2D3340.toInt()))
        g.fill(
            poly(
                rx + rw * 0.38 to c.baseY - c.h * 0.72,
                rx + rw + c.w * 0.06 to c.baseY - c.h * 0.54,
                rx + rw * 0.78 to c.baseY - c.h * 0.54,
            )
        )
        // Sculpted ribbed chochin paper lanterns with bamboo ribs, wood caps & silk tassels!
        drawChochinLantern(c, rx + rw * 0.07, c.baseY - c.h * 0.40, c.w * 0.062, c.h * 0.115)
        drawChochinLantern(c, rx + rw * 0.89, c.baseY - c.h * 0.40, c.w * 0.062, c.h * 0.115)
        drawSoftSteam(c, rx + rw * 0.58, c.baseY - c.h * 0.72)
    }

    // -------------------------------------------------------------------------
    // 09. TIMBER BATHHOUSE — Hinoki Honey-Cypress Planking (#D6A878) + Aqua-Sage Pool
    // -------------------------------------------------------------------------
    private fun drawTimberBathhouse(c: DrawCtx) {
        val g = c.g
        val poolCol = if (c.isNight) Color(0xFF2A6876.toInt()) else Color(0xFF56B0B8.toInt())
        g.color = a(poolCol, 0.94f)
        g.fill(Ellipse2D.Double(c.cx - c.w * 0.46, c.baseY - c.h * 0.02, c.w * 0.92, c.h * 0.12))
        // Layered light water ripple highlight ovals
        g.color = a(Color(0xFFDFF8FA.toInt()), 0.55f)
        g.fill(
            RoundRectangle2D.Double(
                c.cx - c.w * 0.30,
                c.baseY + c.h * 0.015,
                c.w * 0.28,
                2.5,
                2.0,
                2.0,
            )
        )
        g.fill(
            RoundRectangle2D.Double(
                c.cx + c.w * 0.06,
                c.baseY + c.h * 0.045,
                c.w * 0.22,
                2.2,
                2.0,
                2.0,
            )
        )
        // Translucent warm steam ribbons rising from turquoise lap pool
        drawSoftSteam(c, c.cx - c.w * 0.28, c.baseY - c.h * 0.02)
        drawSoftSteam(c, c.cx + c.w * 0.20, c.baseY - c.h * 0.04)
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
        g.color = lit(c, Color(0xFFD6A878.toInt()))
        g.fill(vault)
        val prev = g.clip
        g.clip(vault)
        drawWoodPlanks(
            c,
            c.cx - c.w * 0.40,
            c.baseY - c.h * 0.92,
            c.w * 0.80,
            c.h * 0.92,
            Color(0xFFD6A878.toInt()),
            vertical = true,
            plankCount = 14,
        )
        // Smooth horizontal sunlit-left to cool-shaded-right gradient across curved hinoki vault!
        g.paint =
            LinearGradientPaint(
                (c.cx - c.w * 0.40).toFloat(),
                0f,
                (c.cx + c.w * 0.40).toFloat(),
                0f,
                floatArrayOf(0f, 0.55f, 1f),
                arrayOf(
                    a(Color(0xFFFFF4DC.toInt()), 0.20f),
                    a(Color(0xFF8C5E3A.toInt()), 0.0f),
                    a(shade(c, Color(0xFF6E4E42.toInt())), 0.52f),
                ),
            )
        g.fillRect(
            (c.cx - c.w * 0.42).toInt(),
            (c.baseY - c.h * 0.95).toInt(),
            (c.w * 0.84).toInt(),
            (c.h * 1.0).toInt(),
        )
        g.color = lit(c, Color(0xFFAA7448.toInt()))
        g.fillRect(
            (c.cx - c.w * 0.40).toInt(),
            (c.baseY - c.h * 0.26).toInt(),
            (c.w * 0.54).toInt(),
            (c.h * 0.26).toInt(),
        )
        g.color = shade(c, Color(0xFF885836.toInt()))
        g.fillRect(
            (c.cx + c.w * 0.14).toInt(),
            (c.baseY - c.h * 0.26).toInt(),
            (c.w * 0.28).toInt(),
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
        g.color = if (c.isNight) Color(0xFFFFDA8A.toInt()) else Color(0xFF8EC2C8.toInt())
        g.fill(glass)
        g.color = a(Color.WHITE, if (c.isNight) 0.12f else 0.32f)
        g.fill(
            poly(
                c.cx - c.w * 0.18 to c.baseY - c.h * 0.48,
                c.cx - c.w * 0.04 to c.baseY - c.h * 0.74,
                c.cx + c.w * 0.04 to c.baseY - c.h * 0.74,
                c.cx - c.w * 0.10 to c.baseY - c.h * 0.48,
            )
        )
        g.color = deep(c, Color(0xFF6B4E3C.toInt()))
        for (rx in listOf(-0.16, 0.0, 0.16)) g.fillRect(
            (c.cx + c.w * rx - 1.5).toInt(),
            (c.baseY - c.h * 0.78).toInt(),
            3,
            (c.h * 0.30).toInt(),
        )
        // Horizontal shoji-grid lattice across arched bathhouse skylight
        g.fillRect(
            (c.cx - c.w * 0.25).toInt(),
            (c.baseY - c.h * 0.62).toInt(),
            (c.w * 0.50).toInt(),
            2,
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
        g.color = lit(c, Color(0xFFD96E56.toInt()))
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
    // 10. GULL-WING TERMINAL — Cool Mist-Concrete (#D3DADF) + Dusty Coral-Terracotta Wing
    // -------------------------------------------------------------------------
    private fun drawGullwingTerminal(c: DrawCtx) {
        val g = c.g
        g.color = lit(c, Color(0xFFD3DADF.toInt()))
        g.fill(
            poly(
                c.cx - c.w * 0.11 to c.baseY - c.h * 0.26,
                c.cx - c.w * 0.06 to c.baseY - c.h * 0.72,
                c.cx + c.w * 0.01 to c.baseY - c.h * 0.72,
                c.cx + c.w * 0.01 to c.baseY - c.h * 0.26,
            )
        )
        g.color = shade(c, Color(0xFFB3BEC6.toInt()))
        g.fill(
            poly(
                c.cx + c.w * 0.01 to c.baseY - c.h * 0.26,
                c.cx + c.w * 0.01 to c.baseY - c.h * 0.72,
                c.cx + c.w * 0.06 to c.baseY - c.h * 0.72,
                c.cx + c.w * 0.11 to c.baseY - c.h * 0.26,
            )
        )
        // Subtle architectural concrete panel bands on shaft
        g.color = a(shade(c, Color(0xFF8C9AA6.toInt())), 0.28f)
        for (yf in listOf(0.40, 0.52, 0.64)) g.fillRect(
            (c.cx - c.w * 0.09).toInt(),
            (c.baseY - c.h * yf).toInt(),
            (c.w * 0.18).toInt(),
            2,
        )
        // Diagonal catwalk struts
        g.color = deep(c, Color(0xFF566675.toInt()))
        g.fill(
            poly(
                c.cx - c.w * 0.10 to c.baseY - c.h * 0.64,
                c.cx - c.w * 0.08 to c.baseY - c.h * 0.64,
                c.cx - c.w * 0.14 to c.baseY - c.h * 0.73,
                c.cx - c.w * 0.16 to c.baseY - c.h * 0.73,
            )
        )
        g.fill(
            poly(
                c.cx + c.w * 0.08 to c.baseY - c.h * 0.64,
                c.cx + c.w * 0.10 to c.baseY - c.h * 0.64,
                c.cx + c.w * 0.16 to c.baseY - c.h * 0.73,
                c.cx + c.w * 0.14 to c.baseY - c.h * 0.73,
            )
        )
        val cabL =
            poly(
                c.cx - c.w * 0.11 to c.baseY - c.h * 0.72,
                c.cx - c.w * 0.18 to c.baseY - c.h * 0.87,
                c.cx + c.w * 0.02 to c.baseY - c.h * 0.87,
                c.cx + c.w * 0.02 to c.baseY - c.h * 0.72,
            )
        g.color = if (c.isNight) Color(0xFFFFE598.toInt()) else Color(0xFF8ABCC4.toInt())
        g.fill(cabL)
        g.color = if (c.isNight) Color(0xFFE6B650.toInt()) else Color(0xFF63949C.toInt())
        g.fill(
            poly(
                c.cx + c.w * 0.02 to c.baseY - c.h * 0.72,
                c.cx + c.w * 0.02 to c.baseY - c.h * 0.87,
                c.cx + c.w * 0.18 to c.baseY - c.h * 0.87,
                c.cx + c.w * 0.11 to c.baseY - c.h * 0.72,
            )
        )
        g.color = a(Color.WHITE, if (c.isNight) 0.18f else 0.36f)
        g.fill(
            poly(
                c.cx - c.w * 0.10 to c.baseY - c.h * 0.72,
                c.cx - c.w * 0.12 to c.baseY - c.h * 0.87,
                c.cx - c.w * 0.06 to c.baseY - c.h * 0.87,
                c.cx - c.w * 0.04 to c.baseY - c.h * 0.72,
            )
        )
        g.color = deep(c, Color(0xFF4F5D6B.toInt()))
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
        val br = (c.w * 0.068).toFloat()
        g.paint =
            RadialGradientPaint(
                c.cx.toFloat(),
                (c.baseY - c.h * 0.99).toFloat(),
                br,
                floatArrayOf(0f, 1f),
                arrayOf(a(Color(0xFFE26658.toInt()), 0.88f), a(Color(0xFFE26658.toInt()), 0f)),
            )
        g.fill(Ellipse2D.Double(c.cx - br, c.baseY - c.h * 0.99 - br, br * 2.0, br * 2.0))
        g.color = Color(0xFFE26658.toInt())
        g.fill(Ellipse2D.Double(c.cx - 3.5, c.baseY - c.h * 1.00, 7.0, 7.0))
        // Cool mist-concrete departure hall with subtle concrete panel mottle
        fillTwoPlaneVolume(
            c,
            c.cx - c.w * 0.40,
            c.baseY - c.h * 0.25,
            c.w * 0.56,
            c.w * 0.24,
            c.h * 0.25,
            Color(0xFFD3DADF.toInt()),
            texture = "plaster",
            seed = 23,
        )
        // Dusty coral-terracotta swept gull-wing canopy fascia!
        g.color = lit(c, Color(0xFFC67460.toInt()))
        g.fill(
            poly(
                c.cx - c.w * 0.46 to c.baseY - c.h * 0.30,
                c.cx to c.baseY - c.h * 0.44,
                c.cx to c.baseY - c.h * 0.34,
                c.cx - c.w * 0.44 to c.baseY - c.h * 0.24,
            )
        )
        g.color = shade(c, Color(0xFF9C5444.toInt()))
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
