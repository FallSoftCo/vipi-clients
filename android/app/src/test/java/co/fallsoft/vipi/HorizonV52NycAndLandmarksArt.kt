package co.fallsoft.vipi

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import kotlin.math.cos
import kotlin.math.sin

/**
 * **Horizon v5.2 Pass 2** — Unmistakable 5-layer real-world landmark & neighborhood vector art.
 * Strictly lineless Monument Valley × Alto's Odyssey × Studio Ghibli gouache polygons & atmospheric
 * depth mist — zero wireframe boxes, zero floating props, zero brick-grid repetition!
 */
internal object HorizonV52NycAndLandmarksArt {
    // ==================== 1. NYC MANHATTAN MIDTOWN ====================
    fun drawMidtownManhattanBack(
        g: Graphics2D,
        x0: Double,
        x1: Double,
        gy: Double,
        isNight: Boolean,
    ) {
        val w = x1 - x0
        // Warm glowing urban horizon haze
        g.paint =
            LinearGradientPaint(
                x0.toFloat(),
                (gy - 210).toFloat(),
                x0.toFloat(),
                gy.toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(
                    Color(if (isNight) 0x0046325C else 0x00B8B0C8, true),
                    Color(if (isNight) 0xC4E89B74.toInt() else 0x66F8D8B4, true),
                ),
            )
        g.fill(Rectangle2D.Double(x0, gy - 210, w, 210.0))

        // Far dense muted skyline silhouette (varied heights, soft atmospheric perspective)
        val farColor = if (isNight) Color(0x3D3056) else Color(0x8E92AE)
        val farSpecs =
            listOf(
                0.00 to 0.055 to 118.0,
                0.05 to 0.048 to 156.0,
                0.09 to 0.058 to 132.0,
                0.15 to 0.044 to 176.0,
                0.19 to 0.052 to 144.0,
                0.24 to 0.046 to 164.0,
                0.42 to 0.048 to 154.0,
                0.47 to 0.056 to 184.0,
                0.53 to 0.045 to 146.0,
                0.58 to 0.054 to 198.0,
                0.64 to 0.046 to 132.0,
                0.78 to 0.052 to 178.0,
                0.84 to 0.050 to 152.0,
                0.89 to 0.052 to 186.0,
                0.94 to 0.065 to 136.0,
            )
        for ((xr, th) in farSpecs) {
            val tx = x0 + w * xr.first
            val tw = w * xr.second + 2.0
            g.color = farColor
            g.fill(Rectangle2D.Double(tx, gy - th, tw, th))
        }

        // Atmospheric mist separating far skyline from mid towers
        g.paint =
            LinearGradientPaint(
                x0.toFloat(),
                (gy - 125).toFloat(),
                x0.toFloat(),
                gy.toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(
                    Color(if (isNight) 0x002E2444 else 0x00DCE2EE, true),
                    Color(if (isNight) 0x6A82567A else 0x55F2E4D4, true),
                ),
            )
        g.fill(Rectangle2D.Double(x0, gy - 125, w, 125.0))

        // Mid-ground flanking towers (deliberately leaving clear sky windows around Empire State &
        // Chrysler!)
        val midSpecs =
            listOf(
                Triple(0.00, 0.090, 152.0) to Color(if (isNight) 0x26223C else 0x6E7894),
                Triple(0.09, 0.088, 174.0) to Color(if (isNight) 0x2E2642 else 0x7A7E96),
                Triple(0.18, 0.090, 134.0) to Color(if (isNight) 0x23203A else 0x867C8C),
                Triple(0.41, 0.092, 162.0) to Color(if (isNight) 0x25243E else 0x647892),
                Triple(0.50, 0.084, 138.0) to Color(if (isNight) 0x302642 else 0x8A7A86),
                Triple(0.58, 0.072, 176.0) to Color(if (isNight) 0x22223A else 0x5C7290),
                Triple(0.79, 0.078, 166.0) to Color(if (isNight) 0x27233E else 0x6C7A96),
                Triple(0.87, 0.074, 138.0) to Color(if (isNight) 0x312842 else 0x887C88),
                Triple(0.94, 0.068, 158.0) to Color(if (isNight) 0x25223B else 0x6E7A94),
            )
        midSpecs.forEachIndexed { idx, (spec, col) ->
            val tx = x0 + w * spec.first
            val tw = w * spec.second + 2.0
            val th = spec.third
            g.color = col
            g.fill(Rectangle2D.Double(tx, gy - th, tw, th))
            // Sunlit left edge highlight facet
            g.color = Color(255, 224, 194, if (isNight) 28 else 52)
            g.fill(Rectangle2D.Double(tx, gy - th, tw * 0.22, th))
            // Architectural horizontal glazing bands on even towers, sparse warm clusters on odd
            if (idx % 2 == 0) {
                drawGlassCurtainBands(g, tx + 8, gy - th + 16, tw - 16, th - 30, idx, isNight)
            } else {
                drawWarmWindowClusters(
                    g,
                    tx + 10,
                    gy - th + 18,
                    tw - 20,
                    th - 32,
                    idx * 17,
                    isNight,
                )
            }
        }

        // HERO LANDMARKS IN CLEAR SKYLINE POCKETS: Empire State (x=0.34) & Chrysler (x=0.72)
        drawEmpireState(g, x0 + w * 0.34, gy, scale = 1.06, isNight = isNight)
        drawChryslerBuilding(g, x0 + w * 0.72, gy, scale = 1.06, isNight = isNight)
    }

    /**
     * Draw AFTER `paintRainBoulevard` so taxi, subway globe, Broadway marquee & steam sit ON the
     * street!
     */
    fun drawMidtownStreetProps(
        g: Graphics2D,
        x0: Double,
        x1: Double,
        gy: Double,
        isNight: Boolean,
    ) {
        val w = x1 - x0
        drawBroadwayMarquee(g, x0 + w * 0.11, gy, w = 164.0, isNight = isNight)
        drawNycSubwayEntrance(g, x0 + w * 0.56, gy + 4.0, isNight = isNight)
        drawConEdSteam(g, x0 + w * 0.44, gy + 10.0)
        for (fx in listOf(0.05, 0.27, 0.49, 0.68, 0.90)) {
            drawManhattanDoubleLamp(g, x0 + w * fx, gy, isNight = isNight)
        }
        drawYellowTaxi(g, x0 + w * 0.76, gy + 24.0, isNight = isNight)
    }

    private fun drawEmpireState(
        g: Graphics2D,
        cx: Double,
        gy: Double,
        scale: Double,
        isNight: Boolean,
    ) {
        val body = if (isNight) Color(0x322C4C) else Color(0xA69E98)
        val lit = if (isNight) Color(0x5E4A74) else Color(0xCFC4B6)
        val tiers =
            listOf(
                86.0 to 108.0,
                64.0 to 156.0,
                46.0 to 198.0,
                32.0 to 224.0,
                22.0 to 244.0,
                13.0 to 260.0,
            )
        for ((tw, th) in tiers) {
            val rw = tw * scale
            val rh = th * scale
            g.color = body
            g.fill(Rectangle2D.Double(cx - rw * 0.5, gy - rh, rw, rh))
            g.color = lit
            g.fill(Rectangle2D.Double(cx - rw * 0.5, gy - rh, rw * 0.38, rh))
        }
        // Subtle vertical limestone piers
        g.color = Color(255, 232, 200, if (isNight) 44 else 72)
        for (dx in listOf(-16.0, -6.0, 6.0, 16.0)) {
            g.fill(Rectangle2D.Double(cx + dx * scale - 1.2, gy - 196 * scale, 2.4, 180 * scale))
        }
        if (isNight) {
            g.paint =
                RadialGradientPaint(
                    cx.toFloat(),
                    (gy - 238 * scale).toFloat(),
                    (42 * scale).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0xD8FFE098.toInt(), true), Color(0x00FFAA44, true)),
                )
            g.fill(Ellipse2D.Double(cx - 42 * scale, gy - 280 * scale, 84 * scale, 84 * scale))
        }
        // Illuminated mooring mast + needle spire + ruby beacon
        val mastTop = gy - 304 * scale
        g.color = if (isNight) Color(0xFFE6A8) else Color(0xE0D4C4)
        g.fill(Rectangle2D.Double(cx - 2.6 * scale, mastTop, 5.2 * scale, 48 * scale))
        g.color = Color(0xFF564A)
        g.fill(Ellipse2D.Double(cx - 3.6, mastTop - 3.6, 7.2, 7.2))
        drawWarmWindowClusters(
            g,
            cx - 22 * scale,
            gy - 186 * scale,
            44 * scale,
            150 * scale,
            9,
            isNight,
        )
    }

    private fun drawChryslerBuilding(
        g: Graphics2D,
        cx: Double,
        gy: Double,
        scale: Double,
        isNight: Boolean,
    ) {
        val body = if (isNight) Color(0x362E52) else Color(0x9EA4B2)
        val steel = if (isNight) Color(0xE6DCD0) else Color(0xEAE6DE)
        g.color = body
        g.fill(Rectangle2D.Double(cx - 32 * scale, gy - 166 * scale, 64 * scale, 166 * scale))
        g.fill(Rectangle2D.Double(cx - 24 * scale, gy - 196 * scale, 48 * scale, 34 * scale))
        // Terraced gleaming Art-Deco sunburst arch crowns
        val archRadii = listOf(26.0, 20.5, 15.0, 10.0)
        archRadii.forEachIndexed { i, r ->
            val ay = gy - (196 + i * 13.0) * scale
            g.color = steel
            g.fill(
                Ellipse2D.Double(
                    cx - r * scale,
                    ay - r * scale * 0.88,
                    r * 2 * scale,
                    r * 1.76 * scale,
                )
            )
            g.color = if (isNight) Color(0xFFF0B4) else Color(0x46586C)
            val n = 5 - i
            for (k in 0 until n) {
                val frac = if (n == 1) 0.5 else k.toDouble() / (n - 1)
                val wx = cx - (r * 0.65) * scale + frac * (r * 1.3) * scale
                g.fill(
                    Ellipse2D.Double(wx - 2.0 * scale, ay - 6.4 * scale, 4.0 * scale, 5.6 * scale)
                )
            }
        }
        // Gleaming Chrysler needle spire
        val needleTop = gy - 284 * scale
        g.color = steel
        g.fill(
            poly(
                listOf(
                    cx - 4.0 * scale to gy - 238 * scale,
                    cx to needleTop,
                    cx + 4.0 * scale to gy - 238 * scale,
                )
            )
        )
        drawWarmWindowClusters(
            g,
            cx - 20 * scale,
            gy - 154 * scale,
            40 * scale,
            130 * scale,
            31,
            isNight,
        )
    }

    private fun drawGlassCurtainBands(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        seed: Int,
        isNight: Boolean,
    ) {
        val rows = (h / 16.0).toInt().coerceAtLeast(1)
        for (r in 0 until rows) {
            if ((r + seed) % 3 == 0) continue
            val wy = y + r * 16.0
            g.color =
                if (isNight) {
                    if ((r + seed) % 4 == 1) Color(255, 224, 162, 128) else Color(138, 198, 232, 92)
                } else {
                    Color(235, 244, 250, 120)
                }
            g.fill(RoundRectangle2D.Double(x, wy, w, 5.5, 2.0, 2.0))
        }
    }

    private fun drawWarmWindowClusters(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        seed: Int,
        isNight: Boolean,
    ) {
        val cols = (w / 14.0).toInt().coerceAtLeast(1)
        val rows = (h / 16.0).toInt().coerceAtLeast(1)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val hash = (r * 31 + c * 17 + seed) % 13
                if (isNight && hash < 7) continue
                val wx = x + c * 14.0
                val wy = y + r * 16.0
                g.color =
                    if (isNight) {
                        when (hash % 3) {
                            0 -> Color(255, 224, 148, 210)
                            1 -> Color(255, 240, 196, 185)
                            else -> Color(246, 178, 122, 165)
                        }
                    } else {
                        Color(235, 244, 250, 110)
                    }
                g.fill(RoundRectangle2D.Double(wx, wy, 7.2, 6.8, 1.5, 1.5))
            }
        }
    }

    private fun drawBroadwayMarquee(
        g: Graphics2D,
        x: Double,
        gy: Double,
        w: Double,
        isNight: Boolean,
    ) {
        // Theater canopy + warm underglow
        g.color = Color(0x4E2832)
        g.fill(RoundRectangle2D.Double(x, gy - 46, w, 20.0, 4.0, 4.0))
        g.color = if (isNight) Color(0xFFF0BE) else Color(0xF6E6C6)
        g.fill(Rectangle2D.Double(x + 8, gy - 42, w - 16, 12.0))
        g.color = if (isNight) Color(0xFFE078) else Color(0xE8B256)
        var bx = x + 6
        while (bx < x + w - 4) {
            g.fill(Ellipse2D.Double(bx - 1.8, gy - 28.0, 3.6, 3.6))
            g.fill(Ellipse2D.Double(bx - 1.8, gy - 48.0, 3.6, 3.6))
            bx += 9.0
        }
        if (isNight) {
            g.paint =
                LinearGradientPaint(
                    x.toFloat(),
                    (gy - 26).toFloat(),
                    x.toFloat(),
                    (gy + 16).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0x66FFCE78, true), Color(0x00FFCE78, true)),
                )
            g.fill(Rectangle2D.Double(x, gy - 26, w, 42.0))
        }
    }

    private fun drawNycSubwayEntrance(g: Graphics2D, cx: Double, gy: Double, isNight: Boolean) {
        g.color = Color(0x1E543E)
        g.fill(Rectangle2D.Double(cx - 34, gy - 14, 68.0, 18.0))
        g.color = Color(0x153B2C)
        g.fill(Rectangle2D.Double(cx - 29, gy - 10, 58.0, 12.0))
        for (px in listOf(cx - 33, cx + 29)) {
            g.color = Color(0x1A4834)
            g.fill(Rectangle2D.Double(px, gy - 42, 4.5, 42.0))
            if (isNight) {
                g.paint =
                    RadialGradientPaint(
                        (px + 2).toFloat(),
                        (gy - 46).toFloat(),
                        22f,
                        floatArrayOf(0f, 1f),
                        arrayOf(Color(0xD85BE098.toInt(), true), Color(0x005BE098, true)),
                    )
                g.fill(Ellipse2D.Double(px - 20, gy - 68, 44.0, 44.0))
            }
            g.color = Color(0x5CE094)
            g.fill(Ellipse2D.Double(px - 4.5, gy - 52, 13.5, 13.5))
        }
    }

    private fun drawYellowTaxi(g: Graphics2D, x: Double, y: Double, isNight: Boolean) {
        // Headlight cone ON the rain-slick boulevard
        if (isNight) {
            g.paint =
                LinearGradientPaint(
                    (x + 86).toFloat(),
                    (y + 12).toFloat(),
                    (x + 178).toFloat(),
                    (y + 12).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0xA8FFEFA8.toInt(), true), Color(0x00FFEFA8, true)),
                )
            g.fill(
                poly(
                    listOf(
                        x + 84 to y + 8,
                        x + 180 to y - 6,
                        x + 180 to y + 28,
                        x + 84 to y + 18,
                    )
                )
            )
        }
        // Soft shadow underneath
        g.color = Color(0, 0, 0, 125)
        g.fill(Ellipse2D.Double(x - 4, y + 18, 96.0, 11.0))
        // Body + cabin + illuminated roof medallion
        g.color = Color(0xF6C428)
        g.fill(RoundRectangle2D.Double(x, y + 2, 86.0, 20.0, 7.0, 7.0))
        g.fill(
            poly(
                listOf(
                    x + 14 to y + 5,
                    x + 25 to y - 12,
                    x + 60 to y - 12,
                    x + 70 to y + 5,
                )
            )
        )
        g.color = Color(0x3E4658)
        g.fill(Rectangle2D.Double(x + 25, y - 9, 15.0, 9.5))
        g.fill(Rectangle2D.Double(x + 44, y - 9, 15.0, 9.5))
        g.color = Color(0xFFF0BE)
        g.fill(RoundRectangle2D.Double(x + 36, y - 17, 13.0, 5.5, 2.0, 2.0))
        // Subtle checkerboard strip
        g.color = Color(0x282430)
        for (k in 0..5) g.fill(Rectangle2D.Double(x + 16 + k * 9.0, y + 10.0, 4.5, 3.2))
        // Taillight & headlight + wheels
        g.color = Color(0xFF564A)
        g.fill(RoundRectangle2D.Double(x - 1, y + 7, 4.5, 7.0, 2.0, 2.0))
        g.color = Color(0xFFF8D0)
        g.fill(Ellipse2D.Double(x + 81, y + 7, 6.0, 6.0))
        g.color = Color(0x1E1C26)
        g.fill(Ellipse2D.Double(x + 12, y + 15, 15.0, 15.0))
        g.fill(Ellipse2D.Double(x + 60, y + 15, 15.0, 15.0))
        g.color = Color(0x9C98A8)
        g.fill(Ellipse2D.Double(x + 16, y + 19, 7.0, 7.0))
        g.fill(Ellipse2D.Double(x + 64, y + 19, 7.0, 7.0))
    }

    private fun drawConEdSteam(g: Graphics2D, cx: Double, y: Double) {
        val puffs =
            listOf(
                Triple(0.0, 0.0, 16.0),
                Triple(8.0, -16.0, 20.0),
                Triple(-6.0, -34.0, 24.0),
                Triple(10.0, -56.0, 26.0),
            )
        puffs.forEachIndexed { idx, (dx, dy, r) ->
            g.color = Color(255, 248, 240, 82 - idx * 16)
            g.fill(Ellipse2D.Double(cx + dx - r, y + dy - r * 0.7, r * 2, r * 1.4))
        }
    }

    private fun drawManhattanDoubleLamp(g: Graphics2D, lx: Double, gy: Double, isNight: Boolean) {
        g.color = Color(0x282430)
        g.fill(Rectangle2D.Double(lx - 2.4, gy - 82, 4.8, 82.0))
        g.fill(Rectangle2D.Double(lx - 15, gy - 78, 30.0, 3.2))
        for (gx in listOf(lx - 14, lx + 14)) {
            if (isNight) {
                g.paint =
                    RadialGradientPaint(
                        gx.toFloat(),
                        (gy - 82).toFloat(),
                        24f,
                        floatArrayOf(0f, 1f),
                        arrayOf(Color(0xA8FFE296.toInt(), true), Color(0x00FFE296, true)),
                    )
                g.fill(Ellipse2D.Double(gx - 24, gy - 106, 48.0, 48.0))
            }
            g.color = Color(0xFFF6D6)
            g.fill(Ellipse2D.Double(gx - 4.5, gy - 86, 9.0, 9.0))
        }
    }

    // ==================== 2. NYC BROOKLYN WILLIAMSBURG ====================
    fun drawWilliamsburgBrooklyn5Layer(
        g: Graphics2D,
        x0: Double,
        x1: Double,
        gy: Double,
        isNight: Boolean,
    ) {
        val w = x1 - x0
        val riverTop = gy - 46.0
        // Distant Lower Manhattan skyline across East River
        val farColor = if (isNight) Color(0x3A2E52) else Color(0x8894B0)
        val dtTowers =
            listOf(
                0.02 to 0.04 to 98.0,
                0.07 to 0.036 to 132.0,
                0.11 to 0.045 to 112.0,
                0.17 to 0.038 to 150.0,
                0.22 to 0.042 to 124.0,
                0.35 to 0.048 to 116.0,
                0.41 to 0.040 to 164.0,
                0.46 to 0.052 to 128.0,
                0.52 to 0.040 to 144.0,
                0.58 to 0.045 to 110.0,
                0.64 to 0.042 to 156.0,
                0.70 to 0.048 to 122.0,
                0.76 to 0.040 to 138.0,
                0.82 to 0.045 to 116.0,
                0.88 to 0.052 to 146.0,
                0.94 to 0.055 to 108.0,
            )
        for ((xr, th) in dtTowers) {
            val tx = x0 + w * xr.first
            val tw = w * xr.second + 1.5
            g.color = farColor
            g.fill(Rectangle2D.Double(tx, riverTop - th, tw, th))
            drawWarmWindowClusters(
                g,
                tx + 4,
                riverTop - th + 12,
                tw - 8,
                th - 18,
                (xr.first * 100).toInt(),
                isNight,
            )
        }
        // ONE WORLD TRADE CENTER tapered glass prism + spire!
        val wtcX = x0 + w * 0.24
        g.color = if (isNight) Color(0x52648C) else Color(0xA4C0DA)
        g.fill(
            poly(
                listOf(
                    wtcX - 18 to riverTop,
                    wtcX - 11 to riverTop - 196,
                    wtcX + 11 to riverTop - 196,
                    wtcX + 18 to riverTop,
                )
            )
        )
        g.color = if (isNight) Color(0x9AC4EC) else Color(0xD8ECF8)
        g.fill(
            poly(
                listOf(
                    wtcX - 18 to riverTop,
                    wtcX - 11 to riverTop - 196,
                    wtcX to riverTop - 196,
                    wtcX + 3 to riverTop,
                )
            )
        )
        g.color = Color(0xF6ECE0)
        g.fill(Rectangle2D.Double(wtcX - 1.5, riverTop - 242, 3.0, 48.0))
        g.color = Color(0xFF5A4E)
        g.fill(Ellipse2D.Double(wtcX - 2.6, riverTop - 245, 5.2, 5.2))

        // Sparkling East River strip + soft rippled reflections
        g.paint =
            LinearGradientPaint(
                x0.toFloat(),
                riverTop.toFloat(),
                x0.toFloat(),
                gy.toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(
                    Color(if (isNight) 0x3A466C else 0x5C98B8),
                    Color(if (isNight) 0x242C4A else 0x3C7498),
                ),
            )
        g.fill(Rectangle2D.Double(x0, riverTop, w, 48.0))
        for (i in 0..24) {
            val rx = x0 + (i * 0.041) * w
            val rw = 14.0 + (i % 4) * 12.0
            val ry = riverTop + 6.0 + (i % 5) * 7.0
            g.color = Color(255, 224, 180, if (isNight) 96 else 110)
            g.fill(RoundRectangle2D.Double(rx, ry, rw, 2.2, 2.0, 2.0))
        }

        // FULL STRUCTURAL WILLIAMSBURG BRIDGE framed cleanly across the open center river span!
        drawWilliamsburgBridgeFull(g, x0 + w * 0.14, x0 + w * 0.86, riverTop + 8.0, isNight)

        // Flanking varied red-brick industrial lofts + water towers (leaving the central bridge
        // span clear!)
        drawBrickWaterTower(g, x0 + w * 0.08, gy - 144, 1.04)
        drawBrickWaterTower(g, x0 + w * 0.90, gy - 134, 0.96)
        drawIndustrialLoftBlock(
            g,
            x0,
            gy,
            w * 0.14,
            144.0,
            Color(0x9E4F40),
            isNight,
            archedTop = true,
        )
        drawIndustrialLoftBlock(
            g,
            x0 + w * 0.84,
            gy,
            w * 0.16,
            134.0,
            Color(0x8E483C),
            isNight,
            archedTop = false,
        )
        // Waterfront festoon string lights + iron railing
        g.color = Color(0x2E2A36)
        g.fill(Rectangle2D.Double(x0, gy - 16, w, 2.6))
        var rx = x0 + 6
        while (rx < x1) {
            g.fill(Rectangle2D.Double(rx, gy - 16, 2.0, 16.0))
            rx += 18.0
        }
    }

    private fun drawWilliamsburgBridgeFull(
        g: Graphics2D,
        x0: Double,
        x1: Double,
        deckY: Double,
        isNight: Boolean,
    ) {
        val w = x1 - x0
        val steel = if (isNight) Color(0x464862) else Color(0x566072)
        val hi = if (isNight) Color(0x9A9CBA) else Color(0x8C96A8)
        val t1 = x0 + w * 0.25
        val t2 = x0 + w * 0.75
        val towerH = 132.0
        val topY = deckY - towerH

        for (tx in listOf(t1, t2)) {
            g.color = steel
            g.fill(Rectangle2D.Double(tx - 16, topY, 6.5, towerH + 34))
            g.fill(Rectangle2D.Double(tx + 9.5, topY, 6.5, towerH + 34))
            g.fill(Rectangle2D.Double(tx - 20, topY - 4, 40.0, 7.0))
            val sg = g.create() as Graphics2D
            sg.color = hi
            sg.stroke = BasicStroke(1.8f)
            var y = topY + 6
            while (y < deckY - 6) {
                sg.draw(Line2D.Double(tx - 12, y, tx + 12, y + 20))
                sg.draw(Line2D.Double(tx + 12, y, tx - 12, y + 20))
                sg.draw(Line2D.Double(tx - 12, y, tx + 12, y))
                y += 20.0
            }
            sg.dispose()
        }
        g.color = steel
        g.fill(Rectangle2D.Double(x0, deckY - 8, w, 10.0))
        if (isNight) {
            var lx = x0 + 18
            while (lx < x1 - 12) {
                g.color = Color(255, 224, 152, 185)
                g.fill(Ellipse2D.Double(lx, deckY - 5.0, 4.2, 3.2))
                lx += 16.0
            }
        }
        val cg = g.create() as Graphics2D
        cg.color = if (isNight) Color(0xA6A8C4) else Color(0x646E80)
        cg.stroke = BasicStroke(2.4f)
        cg.draw(
            Path2D.Double().apply {
                moveTo(x0, deckY - 8)
                quadTo(x0 + (t1 - x0) * 0.55, deckY - 22, t1, topY)
                quadTo((t1 + t2) * 0.5, deckY - 20, t2, topY)
                quadTo(t2 + (x1 - t2) * 0.45, deckY - 22, x1, deckY - 8)
            }
        )
        cg.stroke = BasicStroke(1.0f)
        cg.color = Color(190, 194, 218, if (isNight) 135 else 160)
        for (i in 1..22) {
            val u = i / 23.0
            val hx = t1 + (t2 - t1) * u
            val sagY = (1 - u) * (1 - u) * topY + 2 * (1 - u) * u * (deckY - 20) + u * u * topY
            cg.draw(Line2D.Double(hx, sagY, hx, deckY - 7))
        }
        cg.dispose()
    }

    private fun drawBrickWaterTower(g: Graphics2D, cx: Double, baseY: Double, s: Double) {
        val sg = g.create() as Graphics2D
        sg.color = Color(0x3A3036)
        sg.stroke = BasicStroke((1.8 * s).toFloat())
        sg.draw(Line2D.Double(cx - 10 * s, baseY, cx - 7 * s, baseY - 18 * s))
        sg.draw(Line2D.Double(cx + 10 * s, baseY, cx + 7 * s, baseY - 18 * s))
        sg.draw(Line2D.Double(cx - 8 * s, baseY - 8 * s, cx + 8 * s, baseY - 8 * s))
        sg.dispose()
        g.color = Color(0x9E7654)
        g.fill(Rectangle2D.Double(cx - 10 * s, baseY - 38 * s, 20 * s, 21 * s))
        g.color = Color(0x524242)
        g.fill(Rectangle2D.Double(cx - 10 * s, baseY - 32 * s, 20 * s, 2.0 * s))
        g.fill(Rectangle2D.Double(cx - 10 * s, baseY - 23 * s, 20 * s, 2.0 * s))
        g.color = Color(0x4C444E)
        g.fill(
            poly(
                listOf(
                    cx - 12 * s to baseY - 38 * s,
                    cx to baseY - 50 * s,
                    cx + 12 * s to baseY - 38 * s,
                )
            )
        )
    }

    private fun drawIndustrialLoftBlock(
        g: Graphics2D,
        x: Double,
        gy: Double,
        w: Double,
        h: Double,
        brick: Color,
        isNight: Boolean,
        archedTop: Boolean,
    ) {
        g.color = brick
        g.fill(Rectangle2D.Double(x, gy - h, w, h))
        g.color = Color(0x6E342C)
        g.fill(Rectangle2D.Double(x - 2, gy - h - 6, w + 4, 8.0))
        if (archedTop) {
            g.color = brick.darker()
            g.fill(RoundRectangle2D.Double(x + 18, gy - h - 18, w * 0.48, 20.0, 6.0, 6.0))
        }
        // Tall industrial steel-muntin loft windows (varied glow, zero stamped grid look)
        val cols = (w / 46.0).toInt().coerceAtLeast(2)
        for (r in 0..2) {
            for (c in 0 until cols) {
                val wx = x + 16 + c * (w - 32) / cols
                val wy = gy - h + 18 + r * 36
                val lit = (r + c) % 3 != 1
                g.color = if (isNight && lit) Color(0xFFD98E) else Color(0x363A4C)
                g.fill(RoundRectangle2D.Double(wx, wy, 24.0, 26.0, 10.0, 10.0))
            }
        }
        // Zig-zag iron fire escape
        val sg = g.create() as Graphics2D
        sg.color = Color(0x282430)
        sg.stroke = BasicStroke(2.2f)
        val fx = x + w * 0.36
        for (r in 0..2) {
            val fy = gy - h + 42 + r * 36
            sg.draw(Line2D.Double(fx, fy, fx + 44, fy))
            if (r < 2) sg.draw(Line2D.Double(fx + 38, fy, fx + 6, fy + 36))
        }
        sg.dispose()
    }

    // ==================== 3. NYC BROOKLYN PARK SLOPE ====================
    fun drawParkSlopeBrooklyn5Layer(
        g: Graphics2D,
        x0: Double,
        x1: Double,
        gy: Double,
        isNight: Boolean,
    ) {
        val w = x1 - x0
        // Grand Army Plaza Triumphal Arch — firmly GROUNDED at gy behind Prospect Park!
        val ax = x0 + w * 0.84
        g.color = if (isNight) Color(0x706678) else Color(0xDCD0BE)
        g.fill(Rectangle2D.Double(ax - 52, gy - 164, 104.0, 164.0))
        g.color = if (isNight) Color(0x524A5C) else Color(0xC2B4A2)
        g.fill(Rectangle2D.Double(ax + 12, gy - 164, 40.0, 164.0))
        g.color = Color(0x463E4E)
        g.fill(RoundRectangle2D.Double(ax - 19, gy - 92, 38.0, 94.0, 38.0, 38.0))
        g.color = if (isNight) Color(0x887C88) else Color(0xEAE0CE)
        g.fill(Rectangle2D.Double(ax - 58, gy - 172, 116.0, 10.0))
        g.fill(Rectangle2D.Double(ax - 22, gy - 190, 44.0, 18.0)) // quadriga crest

        // Lush 3-depth-layer Prospect Park autumn oak/maple canopy (height 130..165px!)
        val farTrees = listOf(0.06, 0.16, 0.28, 0.42, 0.56, 0.68, 0.74, 0.94)
        for ((i, fx) in farTrees.withIndex()) {
            val cols =
                when (i % 3) {
                    0 -> Triple(Color(0x6E3B28), Color(0xC86B32), Color(0xF2AE54))
                    1 -> Triple(Color(0x2F4E38), Color(0x4F7A48), Color(0x8CB064))
                    else -> Triple(Color(0x66302E), Color(0xA64B38), Color(0xDC8458))
                }
            drawMultiLobedCanopy(
                g,
                x0 + w * fx,
                gy - 118 - (i % 2) * 20,
                76.0,
                56.0,
                cols.first,
                cols.second,
                cols.third,
            )
        }

        // Continuous terraced row of 11 NARROW, STATELY Brooklyn Brownstones (~118px wide × 168px
        // tall!)
        val palette =
            listOf(
                Color(0x7C4E3E) to Color(0x5E382C),
                Color(0x9A6650) to Color(0x764A3A),
                Color(0x6E483E) to Color(0x4E322C),
                Color(0xA87A5C) to Color(0x825A44),
                Color(0x865644) to Color(0x643E32),
            )
        val count = 11
        val rowW = w * 0.68
        val bw = rowW / count
        val bxStart = x0 + w * 0.02
        for (idx in 0 until count) {
            val (wall, shade) = palette[idx % palette.size]
            val bx = bxStart + idx * bw
            val bh = 166.0 + (idx % 3) * 10.0
            g.color = wall
            g.fill(Rectangle2D.Double(bx, gy - bh, bw + 1, bh))
            g.color = shade
            g.fill(Rectangle2D.Double(bx + bw * 0.72, gy - bh, bw * 0.28 + 1, bh))
            // Ornate bracketed cornice
            g.color = Color(0x3F2B28)
            g.fill(Rectangle2D.Double(bx - 2, gy - bh - 9, bw + 4, 10.0))
            // Tall stately multi-pane parlor & upper-floor windows
            for (r in 0..2) {
                val wy = gy - bh + 22 + r * 38
                val wh = if (r == 2) 30.0 else 24.0
                g.color = if (isNight) Color(0xFFE09E) else Color(0x344658)
                g.fill(RoundRectangle2D.Double(bx + 12, wy, bw * 0.34, wh, 3.0, 3.0))
                g.fill(RoundRectangle2D.Double(bx + bw * 0.54, wy, bw * 0.28, wh, 3.0, 3.0))
                // Sunlit window lintel cap
                g.color = Color(255, 240, 214, 80)
                g.fill(Rectangle2D.Double(bx + 10, wy - 3, bw * 0.38, 3.0))
            }
            // Carved sandstone entrance stoop + dark iron balustrade
            g.color = shade
            g.fill(Rectangle2D.Double(bx + bw * 0.48, gy - 26, bw * 0.36, 26.0))
            g.color = Color(0xD2AE90)
            for (st in 0..4) g.fill(
                Rectangle2D.Double(bx + bw * 0.48, gy - 24 + st * 5, bw * 0.36, 2.8)
            )
            g.color = Color(0x282430)
            g.fill(Rectangle2D.Double(bx + bw * 0.47, gy - 32, 2.4, 32.0))
        }

        // Lush park shrubs framing Grand Army Plaza arch
        drawMultiLobedCanopy(
            g,
            ax - 68,
            gy - 18,
            42.0,
            24.0,
            Color(0x2F4E38),
            Color(0x4F7A48),
            Color(0x88AE62),
        )
        drawMultiLobedCanopy(
            g,
            ax + 68,
            gy - 16,
            40.0,
            22.0,
            Color(0x6E3B28),
            Color(0xC26832),
            Color(0xEDA850),
        )

        // Foreground London Plane / Autumn Maples with tapered organic trunks & iron tree guards
        for (fx in listOf(0.14, 0.44, 0.72, 0.90)) {
            val tx = x0 + w * fx
            g.color = Color(0x46322C)
            g.fill(
                poly(
                    listOf(
                        tx - 8 to gy + 2,
                        tx - 4.5 to gy - 90,
                        tx + 4.5 to gy - 90,
                        tx + 8 to gy + 2,
                    )
                )
            )
            g.color = Color(0x2A2430)
            g.fill(RoundRectangle2D.Double(tx - 16, gy - 4, 32.0, 3.0, 2.0, 2.0))
            drawMultiLobedCanopy(
                g,
                tx,
                gy - 104,
                58.0,
                40.0,
                Color(0x6E3C26),
                Color(0xCE7E3A),
                Color(0xF6C468),
            )
        }
    }

    // ==================== 4. PANORAMA LANDMARK BACKDROPS ====================
    fun drawLauterbrunnen5Layer(
        g: Graphics2D,
        x0: Double,
        x1: Double,
        gy: Double,
        isNight: Boolean,
    ) {
        val w = x1 - x0
        drawPeak(g, x0 + w * 0.20, gy - 24, 172.0, 184.0, isNight)
        drawPeak(g, x0 + w * 0.62, gy - 18, 206.0, 214.0, isNight)
        drawPeak(g, x0 + w * 0.88, gy - 22, 152.0, 166.0, isNight)
        // Faceted glacial cliff + feathery white Staubbach Waterfall
        val cx = x0 + w * 0.40
        g.color = if (isNight) Color(0x3D425E) else Color(0x6C7286)
        g.fill(poly(listOf(cx - 56 to gy, cx - 44 to gy - 168, cx + 36 to gy - 172, cx + 62 to gy)))
        g.color = if (isNight) Color(0x2A2E46) else Color(0x52586E)
        g.fill(poly(listOf(cx + 8 to gy - 170, cx + 36 to gy - 172, cx + 62 to gy, cx + 16 to gy)))
        g.paint =
            LinearGradientPaint(
                cx.toFloat(),
                (gy - 166).toFloat(),
                cx.toFloat(),
                gy.toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0xF6FCFF), Color(0x7EC4E0)),
            )
        g.fill(poly(listOf(cx - 5 to gy - 164, cx + 5 to gy - 164, cx + 10 to gy, cx - 12 to gy)))
        g.color = Color(240, 250, 255, 175)
        g.fill(Ellipse2D.Double(cx - 32, gy - 18, 64.0, 22.0))
        // Dense tiered spruce forest
        var sx = x0 + 6
        while (sx < x1 - 6) {
            val sh = 42.0 + ((sx.toInt() * 7) % 28)
            g.color = if (isNight) Color(0x203838) else Color(0x2E5846)
            g.fill(poly(listOf(sx - 13 to gy, sx to gy - sh, sx + 13 to gy)))
            g.fill(
                poly(
                    listOf(sx - 9 to gy - sh * 0.42, sx to gy - sh * 1.18, sx + 9 to gy - sh * 0.42)
                )
            )
            sx += 18.0
        }
    }

    fun drawMarrakech5Layer(g: Graphics2D, x0: Double, x1: Double, gy: Double, isNight: Boolean) {
        val w = x1 - x0
        g.color = if (isNight) Color(0x463250) else Color(0xC2867C)
        g.fill(
            poly(
                listOf(
                    x0 to gy,
                    x0 + w * 0.18 to gy - 92,
                    x0 + w * 0.42 to gy - 68,
                    x0 + w * 0.68 to gy - 104,
                    x1 to gy - 54,
                    x1 to gy,
                )
            )
        )
        g.color = if (isNight) Color(0x6E3E48) else Color(0xE09C68)
        g.fill(
            Path2D.Double().apply {
                moveTo(x0, gy)
                quadTo(x0 + w * 0.30, gy - 84, x0 + w * 0.65, gy - 40)
                quadTo(x0 + w * 0.85, gy - 68, x1, gy - 26)
                lineTo(x1, gy)
                closePath()
            }
        )
        // Koutoubia Minaret Tower
        val mx = x0 + w * 0.42
        g.color = if (isNight) Color(0x8C5248) else Color(0xD27A54)
        g.fill(Rectangle2D.Double(mx - 15, gy - 152, 30.0, 152.0))
        g.color = if (isNight) Color(0x623836) else Color(0xA45A3E)
        g.fill(Rectangle2D.Double(mx + 4, gy - 152, 11.0, 152.0))
        g.color = Color(0xEED0A2)
        g.fill(Rectangle2D.Double(mx - 10, gy - 174, 20.0, 24.0))
        g.fill(Ellipse2D.Double(mx - 9, gy - 184, 18.0, 14.0))
        g.color = Color(0xF6C658)
        g.fill(Ellipse2D.Double(mx - 3.5, gy - 193, 7.0, 7.0))
        g.fill(Ellipse2D.Double(mx - 2.5, gy - 199, 5.0, 5.0))
        for (i in 0..8) {
            val rx = x0 + i * (w / 8.5)
            val rh = 24.0 + (i % 3) * 14.0
            g.color = if (i % 2 == 0) Color(0xC67856) else Color(0xB46648)
            g.fill(Rectangle2D.Double(rx, gy - rh, w / 8.0 + 2, rh))
        }
        drawDatePalm(g, x0 + w * 0.14, gy, 96.0)
        drawDatePalm(g, x0 + w * 0.84, gy, 102.0)
    }

    fun drawKyotoGion5Layer(g: Graphics2D, x0: Double, x1: Double, gy: Double) {
        val w = x1 - x0
        val fx = x0 + w * 0.72
        g.color = Color(0x7082A8)
        g.fill(
            poly(listOf(fx - 115 to gy, fx - 24 to gy - 128, fx + 24 to gy - 128, fx + 115 to gy))
        )
        g.color = Color(0xFBF6F0)
        g.fill(
            poly(
                listOf(
                    fx - 38 to gy - 96,
                    fx - 24 to gy - 128,
                    fx + 24 to gy - 128,
                    fx + 38 to gy - 96,
                    fx + 14 to gy - 88,
                    fx to gy - 102,
                    fx - 16 to gy - 86,
                )
            )
        )
        val px = x0 + w * 0.28
        g.color = Color(0x523E38)
        g.fill(Rectangle2D.Double(px - 18, gy - 144, 36.0, 144.0))
        for (tier in 0..4) {
            val ty = gy - 32 - tier * 24.0
            val tw = 74.0 - tier * 8.0
            g.color = Color(0x3A3644)
            g.fill(poly(listOf(px - tw * 0.5 to ty, px to ty - 14, px + tw * 0.5 to ty)))
            g.color = Color(0xFFE4A2)
            g.fill(Rectangle2D.Double(px - 8, ty + 2, 16.0, 6.0))
        }
        g.color = Color(0xD8A852)
        g.fill(Rectangle2D.Double(px - 1.5, gy - 178, 3.0, 32.0))
        drawMultiLobedCanopy(
            g,
            x0 + w * 0.14,
            gy - 62,
            54.0,
            34.0,
            Color(0xCE7E92),
            Color(0xF4B4C6),
            Color(0xFFE4EC),
        )
        drawMultiLobedCanopy(
            g,
            x0 + w * 0.86,
            gy - 54,
            48.0,
            30.0,
            Color(0xCE7E92),
            Color(0xF4B4C6),
            Color(0xFFE4EC),
        )
    }

    fun drawSydneyHarbor5Layer(g: Graphics2D, x0: Double, x1: Double, gy: Double) {
        val w = x1 - x0
        val bx = x0 + w * 0.34
        val sg = g.create() as Graphics2D
        sg.color = Color(0x50667A)
        sg.stroke = BasicStroke(5.5f)
        sg.draw(
            Path2D.Double().apply {
                moveTo(bx - 108, gy - 6)
                quadTo(bx, gy - 118, bx + 108, gy - 6)
            }
        )
        sg.stroke = BasicStroke(3.2f)
        sg.draw(Line2D.Double(bx - 118, gy - 26, bx + 118, gy - 26))
        sg.stroke = BasicStroke(1.1f)
        for (i in 1..11) {
            val u = i / 12.0
            val hx = (bx - 108) + 216 * u
            val hy = (1 - u) * (1 - u) * (gy - 6) + 2 * (1 - u) * u * (gy - 118) + u * u * (gy - 6)
            sg.draw(Line2D.Double(hx, hy, hx, gy - 26))
        }
        sg.dispose()
        val ox = x0 + w * 0.70
        for ((dx, sh, sw) in
            listOf(
                Triple(-42.0, 52.0, 38.0),
                Triple(-16.0, 72.0, 44.0),
                Triple(18.0, 58.0, 38.0),
                Triple(44.0, 40.0, 28.0),
            )) {
            g.color = Color(0xFAF4EA)
            g.fill(
                Path2D.Double().apply {
                    moveTo(ox + dx - sw * 0.5, gy)
                    quadTo(ox + dx - sw * 0.1, gy - sh, ox + dx + sw * 0.55, gy - sh * 0.85)
                    quadTo(ox + dx + sw * 0.28, gy - sh * 0.25, ox + dx + sw * 0.45, gy)
                    closePath()
                }
            )
            g.color = Color(0xDCD4CA)
            g.fill(
                Path2D.Double().apply {
                    moveTo(ox + dx + sw * 0.08, gy)
                    quadTo(ox + dx + sw * 0.28, gy - sh * 0.45, ox + dx + sw * 0.55, gy - sh * 0.85)
                    quadTo(ox + dx + sw * 0.28, gy - sh * 0.25, ox + dx + sw * 0.45, gy)
                    closePath()
                }
            )
        }
    }

    fun drawVermontAutumn5Layer(g: Graphics2D, x0: Double, x1: Double, gy: Double) {
        val w = x1 - x0
        // Layered rolling autumn hills
        g.color = Color(0xB8623A)
        g.fill(
            Path2D.Double().apply {
                moveTo(x0, gy)
                quadTo(x0 + w * 0.35, gy - 96, x0 + w * 0.75, gy - 46)
                lineTo(x1, gy - 68)
                lineTo(x1, gy)
                closePath()
            }
        )
        g.color = Color(0x6D8C50)
        g.fill(
            Path2D.Double().apply {
                moveTo(x0, gy)
                quadTo(x0 + w * 0.42, gy - 54, x1, gy - 24)
                lineTo(x1, gy)
                closePath()
            }
        )
        // Distant sugar maples & split-rail fence
        drawMultiLobedCanopy(
            g,
            x0 + w * 0.18,
            gy - 46,
            44.0,
            28.0,
            Color(0x6E3224),
            Color(0xCE6830),
            Color(0xF6BE58),
        )
        drawMultiLobedCanopy(
            g,
            x0 + w * 0.80,
            gy - 44,
            48.0,
            30.0,
            Color(0x523426),
            Color(0xB64A2E),
            Color(0xE89242),
        )
        // Rolled hay bales
        for (fx in listOf(0.24, 0.74)) {
            val hx = x0 + w * fx
            g.color = Color(0xDFB664)
            g.fill(Ellipse2D.Double(hx - 14, gy - 18, 28.0, 20.0))
            g.color = Color(0xB88C42)
            g.fill(Ellipse2D.Double(hx - 8, gy - 13, 16.0, 10.0))
        }
    }

    fun drawLisbonAlfama5Layer(g: Graphics2D, x0: Double, x1: Double, gy: Double) {
        val w = x1 - x0
        // Cascading terracotta hillside roofs & twin-tower church belltower!
        val hillColors = listOf(Color(0xC26646), Color(0xD47852), Color(0xB45A3E))
        for (i in 0..8) {
            val rx = x0 + i * (w / 8.5)
            val rh = 44.0 + (i % 4) * 20.0
            g.color = Color(0xE8DAC8)
            g.fill(Rectangle2D.Double(rx, gy - rh, w / 8.2 + 2, rh))
            g.color = hillColors[i % hillColors.size]
            g.fill(
                poly(
                    listOf(
                        rx - 3 to gy - rh,
                        rx + w / 16.0 to gy - rh - 14,
                        rx + w / 8.2 + 3 to gy - rh,
                    )
                )
            )
            g.color = Color(0xFFE09E)
            g.fill(Rectangle2D.Double(rx + 10, gy - rh + 12, 8.0, 10.0))
        }
        // Iconic yellow Tram 28 silhouette!
        val tx = x0 + w * 0.72
        g.color = Color(0xF6C428)
        g.fill(RoundRectangle2D.Double(tx, gy - 26, 48.0, 24.0, 4.0, 4.0))
        g.color = Color(0xF8F0DC)
        g.fill(Rectangle2D.Double(tx, gy - 26, 48.0, 8.0))
        g.color = Color(0x3B3E4E)
        g.fill(Rectangle2D.Double(tx + 6, gy - 22, 9.0, 7.0))
        g.fill(Rectangle2D.Double(tx + 20, gy - 22, 9.0, 7.0))
        g.fill(Rectangle2D.Double(tx + 34, gy - 22, 9.0, 7.0))
    }

    fun drawTokyoShibuya5Layer(g: Graphics2D, x0: Double, x1: Double, gy: Double) {
        val w = x1 - x0
        for (i in 0..10) {
            val tx = x0 + i * (w / 10.2)
            val th = 90.0 + ((i * 37) % 105)
            g.color = if (i % 2 == 0) Color(0x465278) else Color(0x58628A)
            g.fill(Rectangle2D.Double(tx, gy - th, w / 9.2, th))
            drawWarmWindowClusters(g, tx + 6, gy - th + 12, w / 9.2 - 12, th - 18, i * 11, true)
        }
        val cx = x0 + w * 0.62
        g.color = Color(0xE04E3E)
        g.fill(poly(listOf(cx - 32 to gy, cx - 5 to gy - 178, cx + 5 to gy - 178, cx + 32 to gy)))
        g.color = Color(0xF8F2EC)
        g.fill(Rectangle2D.Double(cx - 18, gy - 96, 36.0, 22.0))
        g.fill(Rectangle2D.Double(cx - 11, gy - 146, 22.0, 14.0))
        g.color = Color(0xE04E3E)
        g.fill(Rectangle2D.Double(cx - 2.0, gy - 208, 4.0, 32.0))
    }

    fun drawBaliUbud5Layer(g: Graphics2D, x0: Double, x1: Double, gy: Double) {
        val w = x1 - x0
        g.color = Color(0x3D6E62)
        g.fill(poly(listOf(x0 to gy, x0 + w * 0.42 to gy - 166, x0 + w * 0.88 to gy)))
        g.color = Color(0x284E48)
        g.fill(poly(listOf(x0 + w * 0.42 to gy - 166, x0 + w * 0.88 to gy, x0 + w * 0.42 to gy)))
        val terraceCols = listOf(Color(0x5A9E5A), Color(0x46884E), Color(0x366E44))
        terraceCols.forEachIndexed { idx, c ->
            val ty = gy - 72 + idx * 24.0
            g.color = c
            g.fill(
                Path2D.Double().apply {
                    moveTo(x0, gy)
                    lineTo(x0, ty)
                    quadTo(x0 + w * 0.45, ty - 18, x1, ty + 6)
                    lineTo(x1, gy)
                    closePath()
                }
            )
        }
        val bg = g.create() as Graphics2D
        bg.color = Color(0x2D5C38)
        bg.stroke = BasicStroke(4.0f)
        for (fx in listOf(0.10, 0.14, 0.84, 0.88)) {
            val bx = x0 + w * fx
            bg.draw(Line2D.Double(bx, gy, bx + (if (fx < 0.5) 14 else -14), gy - 122))
        }
        bg.dispose()
    }

    private fun drawPeak(
        g: Graphics2D,
        cx: Double,
        by: Double,
        w: Double,
        h: Double,
        isNight: Boolean,
    ) {
        g.color = if (isNight) Color(0x4E5674) else Color(0x9BA6BE)
        g.fill(poly(listOf(cx - w * 0.5 to by, cx to by - h, cx + w * 0.5 to by)))
        g.color = if (isNight) Color(0x2C324A) else Color(0x5C6A86)
        g.fill(poly(listOf(cx to by - h, cx + w * 0.5 to by, cx + w * 0.04 to by)))
        g.color = if (isNight) Color(0xD8E0F0) else Color(0xF8FAFC)
        g.fill(
            poly(
                listOf(
                    cx - w * 0.19 to by - h * 0.62,
                    cx to by - h,
                    cx + w * 0.19 to by - h * 0.62,
                    cx + w * 0.05 to by - h * 0.54,
                    cx - w * 0.04 to by - h * 0.64,
                )
            )
        )
    }

    private fun drawMultiLobedCanopy(
        g: Graphics2D,
        cx: Double,
        cy: Double,
        rx: Double,
        ry: Double,
        deep: Color,
        mid: Color,
        hi: Color,
    ) {
        g.color = deep
        g.fill(Ellipse2D.Double(cx - rx, cy - ry * 0.6, rx * 2.0, ry * 1.35))
        g.color = mid
        g.fill(Ellipse2D.Double(cx - rx * 0.85, cy - ry * 0.9, rx * 1.45, ry * 1.25))
        g.fill(Ellipse2D.Double(cx - rx * 0.15, cy - ry * 0.8, rx * 1.0, ry * 1.15))
        g.color = hi
        g.fill(Ellipse2D.Double(cx - rx * 0.65, cy - ry, rx * 1.0, ry * 0.72))
    }

    private fun drawDatePalm(g: Graphics2D, bx: Double, by: Double, h: Double) {
        val topX = bx + 12.0
        val topY = by - h
        val sg = g.create() as Graphics2D
        sg.color = Color(0x6E4C34)
        sg.stroke = BasicStroke(5.5f)
        sg.draw(
            Path2D.Double().apply {
                moveTo(bx, by)
                quadTo(bx - 10, by - h * 0.55, topX, topY)
            }
        )
        sg.dispose()
        g.color = Color(0x467248)
        for (i in 0..5) {
            val ang = Math.toRadians((-155 + i * 38).toDouble())
            val ex = topX + cos(ang) * 34.0
            val ey = topY + sin(ang) * 20.0 + 10.0
            g.fill(
                Path2D.Double().apply {
                    moveTo(topX, topY)
                    quadTo((topX + ex) * 0.5, topY - 12.0, ex, ey)
                    quadTo((topX + ex) * 0.5, topY + 2.0, topX, topY)
                    closePath()
                }
            )
        }
    }

    private fun poly(pts: List<Pair<Double, Double>>): Path2D.Double =
        Path2D.Double().apply {
            moveTo(pts.first().first, pts.first().second)
            for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
            closePath()
        }
}
