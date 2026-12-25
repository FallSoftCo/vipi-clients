package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.PromenadeFriendArchetype
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.geom.Area
import java.awt.geom.CubicCurve2D
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.QuadCurve2D
import java.awt.geom.RoundRectangle2D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared v3 painterly watercolor atmosphere (4 parallax depth planes), foreshortened cobblestone
 * promenade with damp amber reflections, cast-iron gooseneck lamps, swooping festoon string lights,
 * street props (benches, planters), and stylized strolling animal friends with props.
 */
internal object HorizonV3ScenePainter {

    data class TimePalette(
        val phase: HorizonSkyPhase,
        val skyStops: Array<Color>,
        val cloudLight: Color,
        val cloudShadow: Color,
        val bloomColors: List<Pair<Color, Float>>,
        val farHill: Color,
        val farSkyline: Color,
        val midHill: Color,
        val infillWall: Color,
        val infillRoof: Color,
        val sidewalkBase: Color,
        val sidewalkShade: Color,
        val curbHighlight: Color,
        val meadowTop: Color,
        val meadowBottom: Color,
        val ink: Color,
        val lampCore: Color,
        val lampHalo: Color,
        val windowGlow: Color,
        val isNight: Boolean,
        val showStars: Boolean,
    )

    fun paletteFor(phase: HorizonSkyPhase): TimePalette =
        when (phase) {
            HorizonSkyPhase.DAWN ->
                TimePalette(
                    phase = phase,
                    skyStops =
                        arrayOf(
                            Color(0xFF565884.toInt()),
                            Color(0xFFA27B9B.toInt()),
                            Color(0xFFE7A69E.toInt()),
                            Color(0xFFFCD6B2.toInt()),
                            Color(0xFFFFEED2.toInt()),
                        ),
                    cloudLight = Color(0xFFFFF5E8.toInt()),
                    cloudShadow = Color(0xFFD69CA8.toInt()),
                    bloomColors =
                        listOf(
                            Color(0xFF7D6CA2.toInt()) to 0.34f,
                            Color(0xFFFFD8A6.toInt()) to 0.44f,
                            Color(0xFFF09EA2.toInt()) to 0.32f,
                        ),
                    farHill = Color(0xFFA3889E.toInt()),
                    farSkyline = Color(0xFF876E89.toInt()),
                    midHill = Color(0xFF8F7684.toInt()),
                    infillWall = Color(0xFFDCC3BF.toInt()),
                    infillRoof = Color(0xFF946B7A.toInt()),
                    sidewalkBase = Color(0xFFD2C1B7.toInt()),
                    sidewalkShade = Color(0xFFA9938B.toInt()),
                    curbHighlight = Color(0xFFFFE8D0.toInt()),
                    meadowTop = Color(0xFF869570.toInt()),
                    meadowBottom = Color(0xFF607054.toInt()),
                    ink = Color(0xFF3E2936.toInt()),
                    lampCore = Color(0xFFFFF2CB.toInt()),
                    lampHalo = Color(0xFFFFC194.toInt()),
                    windowGlow = Color(0xFFFFD984.toInt()),
                    isNight = false,
                    showStars = true,
                )
            HorizonSkyPhase.GOLDEN_HOUR ->
                TimePalette(
                    phase = phase,
                    skyStops =
                        arrayOf(
                            Color(0xFF67709E.toInt()),
                            Color(0xFFC88782.toInt()),
                            Color(0xFFF0B086.toInt()),
                            Color(0xFFFCDDAA.toInt()),
                            Color(0xFFFFEFC4.toInt()),
                        ),
                    cloudLight = Color(0xFFFFF6E2.toInt()),
                    cloudShadow = Color(0xFFDE9B82.toInt()),
                    bloomColors =
                        listOf(
                            Color(0xFF6F6396.toInt()) to 0.30f,
                            Color(0xFFFFD478.toInt()) to 0.48f,
                            Color(0xFFEB8E7A.toInt()) to 0.34f,
                        ),
                    farHill = Color(0xFFA77E83.toInt()),
                    farSkyline = Color(0xFF88636D.toInt()),
                    midHill = Color(0xFF8A7062.toInt()),
                    infillWall = Color(0xFFE0C7B5.toInt()),
                    infillRoof = Color(0xFF9C6458.toInt()),
                    sidewalkBase = Color(0xFFCBB4A1.toInt()),
                    sidewalkShade = Color(0xFF9F8474.toInt()),
                    curbHighlight = Color(0xFFFFE8C2.toInt()),
                    meadowTop = Color(0xFF8B9362.toInt()),
                    meadowBottom = Color(0xFF5D6C46.toInt()),
                    ink = Color(0xFF3A2326.toInt()),
                    lampCore = Color(0xFFFFF4C2.toInt()),
                    lampHalo = Color(0xFFFFBA72.toInt()),
                    windowGlow = Color(0xFFFFD978.toInt()),
                    isNight = false,
                    showStars = false,
                )
            HorizonSkyPhase.DAYLIGHT ->
                TimePalette(
                    phase = phase,
                    skyStops =
                        arrayOf(
                            Color(0xFF86B2C4.toInt()),
                            Color(0xFFB2D0D4.toInt()),
                            Color(0xFFDFEBE2.toInt()),
                            Color(0xFFF6EED9.toInt()),
                            Color(0xFFFBF3E2.toInt()),
                        ),
                    cloudLight = Color(0xFFFFFCF6.toInt()),
                    cloudShadow = Color(0xFFC3D3D3.toInt()),
                    bloomColors =
                        listOf(
                            Color(0xFF97C0CC.toInt()) to 0.28f,
                            Color(0xFFFFF1CE.toInt()) to 0.36f,
                            Color(0xFFD6C2CE.toInt()) to 0.22f,
                        ),
                    farHill = Color(0xFF99B0A8.toInt()),
                    farSkyline = Color(0xFF849B96.toInt()),
                    midHill = Color(0xFF859B7E.toInt()),
                    infillWall = Color(0xFFEAE0D3.toInt()),
                    infillRoof = Color(0xFF9E796A.toInt()),
                    sidewalkBase = Color(0xFFDBD0C3.toInt()),
                    sidewalkShade = Color(0xFFB9AA9B.toInt()),
                    curbHighlight = Color(0xFFFFF8EC.toInt()),
                    meadowTop = Color(0xFF899D69.toInt()),
                    meadowBottom = Color(0xFF62784B.toInt()),
                    ink = Color(0xFF3A2B2B.toInt()),
                    lampCore = Color(0xFFFFF2C4.toInt()),
                    lampHalo = Color(0xFFFFD99B.toInt()),
                    windowGlow = Color(0xFFFFDF8A.toInt()),
                    isNight = false,
                    showStars = false,
                )
            HorizonSkyPhase.TWILIGHT ->
                TimePalette(
                    phase = phase,
                    skyStops =
                        arrayOf(
                            Color(0xFF12162A.toInt()),
                            Color(0xFF202344.toInt()),
                            Color(0xFF3B2F56.toInt()),
                            Color(0xFF664462.toInt()),
                            Color(0xFF825366.toInt()),
                        ),
                    cloudLight = Color(0xFF685072.toInt()),
                    cloudShadow = Color(0xFF241E3A.toInt()),
                    bloomColors =
                        listOf(
                            Color(0xFF2A315B.toInt()) to 0.44f,
                            Color(0xFF7B4E73.toInt()) to 0.34f,
                            Color(0xFFA06466.toInt()) to 0.24f,
                        ),
                    farHill = Color(0xFF292640.toInt()),
                    farSkyline = Color(0xFF1E1B30.toInt()),
                    midHill = Color(0xFF262235.toInt()),
                    infillWall = Color(0xFF3D324A.toInt()),
                    infillRoof = Color(0xFF261E31.toInt()),
                    sidewalkBase = Color(0xFF3E364B.toInt()),
                    sidewalkShade = Color(0xFF241E30.toInt()),
                    curbHighlight = Color(0xFF9A7C88.toInt()),
                    meadowTop = Color(0xFF223030.toInt()),
                    meadowBottom = Color(0xFF161E24.toInt()),
                    ink = Color(0xFF18121F.toInt()),
                    lampCore = Color(0xFFFFF2CE.toInt()),
                    lampHalo = Color(0xFFFFC178.toInt()),
                    windowGlow = Color(0xFFFFD67A.toInt()),
                    isNight = true,
                    showStars = true,
                )
        }

    fun alpha(c: Color, a: Float): Color =
        Color(c.red, c.green, c.blue, (a.coerceIn(0f, 1f) * 255).toInt())

    fun mix(a: Color, b: Color, t: Float): Color {
        val k = t.coerceIn(0f, 1f)
        return Color(
            (a.red + (b.red - a.red) * k).toInt().coerceIn(0, 255),
            (a.green + (b.green - a.green) * k).toInt().coerceIn(0, 255),
            (a.blue + (b.blue - a.blue) * k).toInt().coerceIn(0, 255),
            (a.alpha + (b.alpha - a.alpha) * k).toInt().coerceIn(0, 255),
        )
    }

    fun drawPaperGrain(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        ink: Color,
        strength: Float,
    ) {
        val prev = g.clip
        g.clipRect(x.toInt(), y.toInt(), w.toInt(), h.toInt())
        val step = 10.0
        val cols = (w / step).toInt() + 1
        val rows = (h / step).toInt() + 1
        g.color = alpha(ink, strength)
        for (r in 0..rows) {
            for (c in 0..cols) {
                val h1 = Math.floorMod(r * 37 + c * 19, 17) / 17.0
                val h2 = Math.floorMod(r * 13 + c * 29, 11) / 11.0
                g.fill(Ellipse2D.Double(x + (c + h1) * step, y + (r + h2) * step, 1.3, 1.3))
            }
        }
        g.color = alpha(Color.WHITE, strength * 0.85f)
        for (r in 0..rows step 2) {
            for (c in 0..cols step 2) {
                val h1 = Math.floorMod(r * 23 + c * 41, 13) / 13.0
                g.fill(
                    Ellipse2D.Double(x + (c + h1) * step + 3.0, y + (r + h1) * step + 2.0, 1.1, 1.1)
                )
            }
        }
        g.stroke = BasicStroke(0.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.color = alpha(ink, strength * 0.6f)
        for (i in 0..42) {
            val fx = x + Math.floorMod(i * 197 + 43, w.toInt().coerceAtLeast(10))
            val fy = y + Math.floorMod(i * 113 + 29, h.toInt().coerceAtLeast(10))
            val ang = (i * 47 % 180) * PI / 180.0
            val len = 6.0 + (i % 5) * 2.4
            g.draw(Line2D.Double(fx, fy, fx + cos(ang) * len, fy + sin(ang) * len))
        }
        g.clip = prev
    }

    /**
     * Returns normalized X coordinate of the solar lamp (used to keep Broadcast note clear of
     * sun!).
     */
    fun lampFracFor(phase: HorizonSkyPhase): Double =
        when (phase) {
            HorizonSkyPhase.DAWN -> 0.30
            HorizonSkyPhase.DAYLIGHT -> 0.52
            HorizonSkyPhase.GOLDEN_HOUR -> 0.72
            HorizonSkyPhase.TWILIGHT -> 0.78
        }

    /**
     * Plane 1: Sky wash, blooms, Milky Way nebula ribbon at night, stars, sunlit clouds, sun/moon.
     */
    fun drawSkyPlane(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        pal: TimePalette,
        expand: Float,
    ) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                y.toFloat(),
                x.toFloat(),
                (y + h).toFloat(),
                floatArrayOf(0f, 0.28f, 0.54f, 0.75f, 1f),
                pal.skyStops,
            )
        g.fillRect(x.toInt(), y.toInt(), w.toInt(), h.toInt())

        // Soft wet-on-wet watercolor blooms
        val bloomCoords = listOf(0.18 to 0.20, 0.62 to 0.24, 0.85 to 0.42)
        pal.bloomColors.forEachIndexed { idx, (col, a) ->
            val (fx, fy) = bloomCoords[idx % bloomCoords.size]
            val bx = (x + w * fx).toFloat()
            val by = (y + h * fy).toFloat()
            val br = (w * 0.58).toFloat()
            g.paint =
                RadialGradientPaint(
                    bx,
                    by,
                    br,
                    floatArrayOf(0f, 0.5f, 1f),
                    arrayOf(alpha(col, a), alpha(col, a * 0.28f), alpha(col, 0f)),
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

        // Subtle diagonal Milky Way stardust veil in twilight sky!
        if (pal.isNight && expand >= 0.45f) {
            val prevTx = g.transform
            g.rotate(-0.34, x + w * 0.5, y + h * 0.28)
            g.paint =
                RadialGradientPaint(
                    (x + w * 0.46).toFloat(),
                    (y + h * 0.24).toFloat(),
                    (w * 0.44).toFloat(),
                    floatArrayOf(0f, 0.6f, 1f),
                    arrayOf(
                        alpha(Color(0xFF9F88C2.toInt()), 0.16f),
                        alpha(Color(0xFF7D6CA8.toInt()), 0.08f),
                        alpha(Color(0xFF7D6CA8.toInt()), 0f),
                    ),
                )
            g.fill(Ellipse2D.Double(x + w * 0.02, y + h * 0.14, w * 0.88, h * 0.22))
            g.transform = prevTx
        }

        // Twinkling stars + delicate shooting star streak at night
        if (pal.showStars) {
            val count = if (pal.isNight) 54 else 14
            val maxY = if (pal.isNight) 0.58 else 0.36
            for (i in 0 until count) {
                val sx = x + w * (0.04 + (Math.floorMod(i * 73 + 19, 92) / 100.0))
                val sy = y + h * (0.04 + (Math.floorMod(i * 41 + 11, (maxY * 100).toInt()) / 100.0))
                val isSparkle = (pal.isNight && i % 7 == 0) || (!pal.isNight && i % 5 == 0)
                val r = if (isSparkle) 3.2 + (i % 3) * 0.7 else 1.0 + (i % 3) * 0.5
                val starAlpha = (if (pal.isNight) 0.92f else 0.52f) - (i % 4) * 0.10f
                if (isSparkle) {
                    val glowR = (r * 3.4).toFloat()
                    g.paint =
                        RadialGradientPaint(
                            sx.toFloat(),
                            sy.toFloat(),
                            glowR,
                            floatArrayOf(0f, 1f),
                            arrayOf(
                                alpha(Color(0xFFFFF3D4.toInt()), starAlpha * 0.55f),
                                alpha(Color(0xFFFFF3D4.toInt()), 0f),
                            ),
                        )
                    g.fill(Ellipse2D.Double(sx - glowR, sy - glowR, glowR * 2.0, glowR * 2.0))
                    g.color = alpha(Color(0xFFFFF8E8.toInt()), starAlpha)
                    val p =
                        Path2D.Double().apply {
                            moveTo(sx, sy - r * 2.2)
                            quadTo(sx, sy, sx + r * 2.0, sy)
                            quadTo(sx, sy, sx, sy + r * 2.2)
                            quadTo(sx, sy, sx - r * 2.0, sy)
                            quadTo(sx, sy, sx, sy - r * 2.2)
                        }
                    g.fill(p)
                } else {
                    g.color = alpha(Color(0xFFFFF3DA.toInt()), starAlpha)
                    g.fill(Ellipse2D.Double(sx - r, sy - r, r * 2, r * 2))
                }
            }
            if (pal.isNight && expand >= 0.9f) {
                // Delicate shooting star
                g.paint =
                    LinearGradientPaint(
                        (x + w * 0.24).toFloat(),
                        (y + h * 0.14).toFloat(),
                        (x + w * 0.36).toFloat(),
                        (y + h * 0.08).toFloat(),
                        floatArrayOf(0f, 1f),
                        arrayOf(
                            alpha(Color(0xFFFFF8E6.toInt()), 0f),
                            alpha(Color(0xFFFFF8E6.toInt()), 0.72f),
                        ),
                    )
                g.stroke = BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.draw(Line2D.Double(x + w * 0.24, y + h * 0.14, x + w * 0.36, y + h * 0.08))
            }
        }

        // Layered painterly billowing clouds
        val cloudSpecs =
            if (expand < 0.25f) {
                listOf(Triple(0.24, 0.24, 0.28), Triple(0.76, 0.20, 0.24))
            } else {
                listOf(
                    Triple(0.18, 0.19, 0.32),
                    Triple(0.78, 0.15, 0.28),
                    Triple(0.50, 0.31, 0.25),
                    Triple(0.12, 0.37, 0.20),
                )
            }
        val cloudAlpha = if (pal.isNight) 0.24f else 0.74f
        for ((cfx, cfy, cwf) in cloudSpecs) {
            drawPainterlyCloud(
                g,
                x + w * cfx,
                y + h * cfy,
                w * cwf,
                (14.0 + 26.0 * expand) * (w / 560.0),
                pal.cloudLight,
                pal.cloudShadow,
                cloudAlpha,
            )
        }

        // Solar arc & celestial lamp
        val solarFrac = lampFracFor(pal.phase)
        val arcPath = Path2D.Double()
        for (s in 0..32) {
            val t = s / 32.0
            val ax = x + w * (0.08 + 0.84 * t)
            val lift = sin(t * PI) * h * (0.28 + 0.12 * expand)
            val ay = y + h * (0.50 - 0.04 * expand) - lift
            if (s == 0) arcPath.moveTo(ax, ay) else arcPath.lineTo(ax, ay)
        }
        g.color = alpha(if (pal.isNight) Color(0xFFEAD9D0.toInt()) else pal.ink, 0.15f)
        g.stroke =
            BasicStroke(
                1.2f,
                BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND,
                0f,
                floatArrayOf(5f, 8f),
                0f,
            )
        g.draw(arcPath)

        val lx = x + w * (0.08 + 0.84 * solarFrac)
        val ly = y + h * (0.50 - 0.04 * expand) - sin(solarFrac * PI) * h * (0.28 + 0.12 * expand)
        val lr = (16.0 + 25.0 * expand) * (w / 560.0)
        val hr = lr * 4.0
        g.paint =
            RadialGradientPaint(
                lx.toFloat(),
                ly.toFloat(),
                hr.toFloat(),
                floatArrayOf(0f, 0.28f, 0.65f, 1f),
                arrayOf(
                    alpha(pal.lampHalo, if (pal.isNight) 0.44f else 0.72f),
                    alpha(pal.lampHalo, if (pal.isNight) 0.18f else 0.30f),
                    alpha(pal.lampHalo, 0.06f),
                    alpha(pal.lampHalo, 0f),
                ),
            )
        g.fill(Ellipse2D.Double(lx - hr, ly - hr, hr * 2, hr * 2))

        if (!pal.isNight) {
            g.color = alpha(Color(0xFFFFF0C0.toInt()), 0.30f)
            g.stroke = BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.draw(Ellipse2D.Double(lx - lr * 1.48, ly - lr * 1.48, lr * 2.96, lr * 2.96))
            if (expand > 0.2f) {
                g.color = alpha(Color(0xFFFFEBB0.toInt()), 0.56f * expand)
                for (i in 0 until 12) {
                    val ang = i * (PI / 6.0) + 0.18
                    val r0 = lr * 1.24
                    val r1 = lr * (if (i % 2 == 0) 1.80 else 1.54)
                    g.stroke =
                        BasicStroke(
                            if (i % 2 == 0) 2.9f else 1.8f,
                            BasicStroke.CAP_ROUND,
                            BasicStroke.JOIN_ROUND,
                        )
                    g.draw(
                        Line2D.Double(
                            lx + cos(ang) * r0,
                            ly + sin(ang) * r0,
                            lx + cos(ang) * r1,
                            ly + sin(ang) * r1,
                        )
                    )
                }
            }
            g.paint =
                RadialGradientPaint(
                    (lx - lr * 0.22).toFloat(),
                    (ly - lr * 0.22).toFloat(),
                    (lr * 1.25).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0xFFFFFDF5.toInt()), pal.lampCore),
                )
            g.fill(Ellipse2D.Double(lx - lr, ly - lr, lr * 2, lr * 2))
        } else {
            // Soft luminous crescent moon blended gently into night sky
            g.paint =
                RadialGradientPaint(
                    lx.toFloat(),
                    ly.toFloat(),
                    (lr * 1.15).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(
                        alpha(Color(0xFF9E9BB8.toInt()), 0.16f),
                        alpha(Color(0xFF9E9BB8.toInt()), 0f),
                    ),
                )
            g.fill(Ellipse2D.Double(lx - lr * 1.15, ly - lr * 1.15, lr * 2.3, lr * 2.3))
            val moonArea = Area(Ellipse2D.Double(lx - lr, ly - lr, lr * 2, lr * 2))
            val cutR = lr * 0.84
            moonArea.subtract(
                Area(
                    Ellipse2D.Double(
                        lx + lr * 0.36 - cutR,
                        ly - lr * 0.24 - cutR,
                        cutR * 2,
                        cutR * 2,
                    )
                )
            )
            g.color = Color(0xFFFFF4DC.toInt())
            g.fill(moonArea)
        }

        // Tiny flock of drifting storybook birds
        if (!pal.isNight && expand >= 0.45f) {
            g.stroke = BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.color = alpha(pal.ink, 0.30f * expand)
            val birdCoords =
                listOf(Triple(0.45, 0.24, 7.5), Triple(0.49, 0.22, 5.8), Triple(0.55, 0.30, 6.4))
            for ((bfx, bfy, span) in birdCoords) {
                val bx = x + w * bfx
                val by = y + h * bfy
                val b =
                    Path2D.Double().apply {
                        moveTo(bx - span, by + span * 0.25)
                        quadTo(bx - span * 0.4, by - span * 0.45, bx, by)
                        quadTo(bx + span * 0.4, by - span * 0.45, bx + span, by + span * 0.25)
                    }
                g.draw(b)
            }
        }
    }

    private fun drawPainterlyCloud(
        g: Graphics2D,
        cx: Double,
        cy: Double,
        cw: Double,
        ch: Double,
        light: Color,
        shadow: Color,
        a: Float,
    ) {
        val puffs =
            listOf(
                Triple(-0.34, 0.14, 0.56),
                Triple(-0.14, -0.18, 0.72),
                Triple(0.10, -0.26, 0.80),
                Triple(0.30, 0.02, 0.62),
                Triple(0.02, 0.16, 0.90),
            )
        g.color = alpha(shadow, a * 0.52f)
        for ((dx, dy, s) in puffs) {
            val pw = cw * s * 0.56
            val ph = ch * s * 0.72
            g.fill(
                Ellipse2D.Double(cx + cw * dx - pw * 0.5, cy + ch * (dy + 0.18) - ph * 0.5, pw, ph)
            )
        }
        g.color = alpha(light, a * 0.90f)
        for ((dx, dy, s) in puffs) {
            val pw = cw * s * 0.54
            val ph = ch * s * 0.68
            g.fill(Ellipse2D.Double(cx + cw * dx - pw * 0.5, cy + ch * dy - ph * 0.5, pw, ph))
        }
        g.color = alpha(light, a * 0.62f)
        g.fill(
            RoundRectangle2D.Double(
                cx - cw * 0.46,
                cy + ch * 0.02,
                cw * 0.92,
                ch * 0.34,
                ch * 0.32,
                ch * 0.32,
            )
        )
    }

    /** Plane 2: Softened rolling hills + distant atmospheric rooftop town skyline silhouette. */
    fun drawDistantSkylinePlane(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        groundY: Double,
        pal: TimePalette,
        expand: Float,
    ) {
        val hillAmp = (28.0 + 54.0 * expand) * (w / 560.0)
        val farHill =
            Path2D.Double().apply {
                moveTo(x, groundY - hillAmp * 0.45)
                curveTo(
                    x + w * 0.22,
                    groundY - hillAmp * 1.65,
                    x + w * 0.52,
                    groundY - hillAmp * 0.30,
                    x + w * 0.78,
                    groundY - hillAmp * 1.40,
                )
                lineTo(x + w, groundY - hillAmp * 0.75)
                lineTo(x + w, y + h)
                lineTo(x, y + h)
                closePath()
            }
        g.color = alpha(pal.farHill, if (pal.isNight) 0.55f else 0.32f)
        g.fill(farHill)

        val skyBase = groundY - (14.0 + 20.0 * expand) * (w / 560.0)
        val unitH = (34.0 + 38.0 * expand) * (w / 560.0)
        val skyline =
            Path2D.Double().apply {
                moveTo(x - 2, y + h)
                val segments =
                    listOf(
                        0.00 to 0.52,
                        0.06 to 0.52,
                        0.09 to 0.82,
                        0.12 to 0.54,
                        0.18 to 0.54,
                        0.20 to 0.74,
                        0.24 to 0.74,
                        0.26 to 0.48,
                        0.31 to 0.48,
                        0.34 to 0.96,
                        0.37 to 0.96,
                        0.39 to 0.62,
                        0.46 to 0.62,
                        0.49 to 0.80,
                        0.52 to 0.60,
                        0.58 to 0.60,
                        0.60 to 1.05,
                        0.63 to 1.05,
                        0.65 to 0.66,
                        0.71 to 0.66,
                        0.74 to 0.86,
                        0.78 to 0.52,
                        0.84 to 0.52,
                        0.87 to 0.78,
                        0.91 to 0.56,
                        0.96 to 0.56,
                        1.00 to 0.64,
                    )
                for ((fx, hy) in segments) lineTo(x + w * fx, skyBase - unitH * hy)
                lineTo(x + w + 2, y + h)
                closePath()
            }
        g.color = alpha(pal.farSkyline, if (pal.isNight) 0.52f else 0.27f)
        g.fill(skyline)

        if (pal.isNight) {
            g.color = alpha(pal.windowGlow, 0.42f)
            val dots =
                listOf(
                    0.08 to 0.44,
                    0.22 to 0.56,
                    0.355 to 0.78,
                    0.48 to 0.52,
                    0.615 to 0.84,
                    0.73 to 0.60,
                    0.88 to 0.58,
                )
            for ((dx, dy) in dots) g.fill(
                RoundRectangle2D.Double(x + w * dx, skyBase - unitH * dy, 3.0, 4.0, 1.0, 1.0)
            )
        }

        val midHill =
            Path2D.Double().apply {
                moveTo(x, groundY - hillAmp * 0.25)
                curveTo(
                    x + w * 0.28,
                    groundY - hillAmp * 0.72,
                    x + w * 0.64,
                    groundY - hillAmp * 0.14,
                    x + w,
                    groundY - hillAmp * 0.52,
                )
                lineTo(x + w, y + h)
                lineTo(x, y + h)
                closePath()
            }
        g.color = alpha(pal.midHill, if (pal.isNight) 0.64f else 0.34f)
        g.fill(midHill)
    }

    /** Plane 3a: Cozy low-alpha connective infill facades & continuous garden hedge. */
    fun drawMidgroundStreetInfill(
        g: Graphics2D,
        x: Double,
        w: Double,
        groundY: Double,
        pal: TimePalette,
        expand: Float,
    ) {
        val sc = w / 560.0
        val wallAlpha = if (pal.isNight) 0.74f else 0.64f
        val roofAlpha = if (pal.isNight) 0.82f else 0.70f
        val slots =
            listOf(
                0.04 to 68.0,
                0.26 to 56.0,
                0.44 to 58.0,
                0.62 to 64.0,
                0.80 to 58.0,
                0.95 to 70.0,
            )
        slots.forEachIndexed { idx, (fx, baseH) ->
            val bw = (54.0 + (idx % 2) * 14.0) * sc
            val bh = (baseH * (0.72 + 0.36 * expand)) * sc
            val bx = x + w * fx - bw * 0.5
            val by = groundY - bh
            g.color = alpha(pal.infillWall, wallAlpha)
            g.fillRect(bx.toInt(), by.toInt(), bw.toInt(), bh.toInt())
            val roof =
                Path2D.Double().apply {
                    if (idx % 2 == 0) {
                        moveTo(bx - 4 * sc, by + 2)
                        lineTo(bx + bw * 0.5, by - bh * 0.28)
                        lineTo(bx + bw + 4 * sc, by + 2)
                    } else {
                        moveTo(bx - 3 * sc, by + 2)
                        lineTo(bx + bw * 0.14, by - bh * 0.22)
                        lineTo(bx + bw * 0.86, by - bh * 0.22)
                        lineTo(bx + bw + 3 * sc, by + 2)
                    }
                    closePath()
                }
            g.color = alpha(pal.infillRoof, roofAlpha)
            g.fill(roof)
            val winCol = if (pal.isNight) alpha(pal.windowGlow, 0.58f) else alpha(pal.ink, 0.20f)
            g.color = winCol
            for (c in 0..1) {
                for (r in 0..1) {
                    g.fill(
                        RoundRectangle2D.Double(
                            bx + bw * (0.24 + c * 0.34),
                            by + bh * (0.20 + r * 0.30),
                            bw * 0.18,
                            bh * 0.18,
                            2.0,
                            2.0,
                        )
                    )
                }
            }
        }
        val hedgeH = (12.0 + 13.0 * expand) * sc
        val deepHedge = if (pal.isNight) Color(0xFF20302E.toInt()) else Color(0xFF607B56.toInt())
        val litHedge = if (pal.isNight) Color(0xFF334942.toInt()) else Color(0xFF8AA670.toInt())
        var hx = x - 6
        var idx = 0
        while (hx < x + w + 12) {
            val r = hedgeH * (0.85 + (idx % 3) * 0.14)
            g.color = alpha(deepHedge, 0.90f)
            g.fill(Ellipse2D.Double(hx - r * 0.6, groundY - r * 1.12, r * 1.4, r * 1.22))
            g.color = alpha(litHedge, 0.70f)
            g.fill(Ellipse2D.Double(hx - r * 0.42, groundY - r * 1.20, r * 0.95, r * 0.76))
            hx += 22.0 * sc
            idx++
        }
    }

    /**
     * Plane 4: True foreshortened cobblestone street (NOT a vertical brick wall!), light pools &
     * meadow!
     */
    fun drawCobblestonePromenade(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        groundY: Double,
        pal: TimePalette,
        expand: Float,
        lampFracs: List<Double>,
        buildingGlowFracs: List<Double>,
    ) {
        val sc = w / 560.0
        val apronDepth = (22.0 + 50.0 * expand) * sc
        val curbY = (groundY + apronDepth).coerceAtMost(y + h)
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                (groundY - 4).toFloat(),
                x.toFloat(),
                curbY.toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(pal.sidewalkBase, pal.sidewalkShade),
            )
        g.fillRect(
            x.toInt(),
            (groundY - 4).toInt(),
            w.toInt(),
            (curbY - groundY + 6).toInt().coerceAtLeast(1),
        )

        // True perspective-foreshortened flagstones (thin & tight near curb, gently wider closer!)
        val rows = (3 + (expand * 2).toInt()).coerceIn(3, 5)
        var curRowY = groundY + 1.0
        val totalSpan = (curbY - groundY).coerceAtLeast(12.0)
        for (row in 0 until rows) {
            val weight0 = (row + 1.0) / rows.toDouble()
            val rowH = totalSpan * (0.14 + 0.14 * weight0) / 0.72
            val stoneW = (28.0 + row * 12.0) * sc
            val offset = if (row % 2 == 0) 0.0 else stoneW * 0.48
            var sx = x - offset
            var col = 0
            while (sx < x + w + stoneW && curRowY < curbY - 1.0) {
                val drawH = rowH.coerceAtMost(curbY - curRowY)
                val v = (Math.floorMod(row * 17 + col * 31, 5) - 2) * 0.045f
                val stCol =
                    if (v >= 0) mix(pal.sidewalkBase, pal.curbHighlight, v * 2.2f)
                    else mix(pal.sidewalkBase, pal.sidewalkShade, -v * 2.6f)
                g.color = alpha(stCol, 0.72f)
                g.fill(
                    RoundRectangle2D.Double(
                        sx + 1.4,
                        curRowY + 1.0,
                        stoneW - 2.8,
                        (drawH - 2.0).coerceAtLeast(2.0),
                        3.0,
                        3.0,
                    )
                )
                sx += stoneW
                col++
            }
            curRowY += rowH
        }

        // Soft warm amber light pools reflecting across the damp street under windows & lamps
        val spillAlpha = if (pal.isNight) 0.36f else 0.16f
        for (fx in buildingGlowFracs + lampFracs) {
            val gx = (x + w * fx).toFloat()
            val gw = (52.0 * sc).toFloat()
            val gh = (apronDepth * 0.82).toFloat().coerceAtLeast(14f)
            g.paint =
                RadialGradientPaint(
                    gx,
                    (groundY + gh * 0.42).toFloat(),
                    gw,
                    floatArrayOf(0f, 1f),
                    arrayOf(alpha(pal.windowGlow, spillAlpha), alpha(pal.windowGlow, 0f)),
                )
            g.fill(
                Ellipse2D.Double(
                    (gx - gw).toDouble(),
                    groundY - 1.0,
                    (gw * 2).toDouble(),
                    gh.toDouble(),
                )
            )
        }

        // Subtle stone curb edge lip
        g.color = alpha(pal.curbHighlight, 0.58f)
        g.stroke = BasicStroke(1.5f)
        g.draw(Line2D.Double(x, groundY, x + w, groundY))
        g.color = alpha(pal.sidewalkShade, 0.90f)
        g.fillRect(x.toInt(), (curbY - 3.5).toInt(), w.toInt(), 5)
        g.color = alpha(pal.ink, 0.25f)
        g.stroke = BasicStroke(1.2f)
        g.draw(Line2D.Double(x, curbY + 1.5, x + w, curbY + 1.5))

        // Foreground terraced wildflower meadow & winding stepping-stone garden path!
        if (curbY < y + h - 2) {
            g.paint =
                LinearGradientPaint(
                    x.toFloat(),
                    curbY.toFloat(),
                    x.toFloat(),
                    (y + h).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(pal.meadowTop, pal.meadowBottom),
                )
            g.fillRect(
                x.toInt(),
                (curbY + 1).toInt(),
                w.toInt(),
                (y + h - curbY + 2).toInt().coerceAtLeast(1),
            )

            val remH = (y + h) - curbY
            if (remH > 26) {
                val pathShape =
                    Path2D.Double().apply {
                        moveTo(x + w * 0.42, curbY + 1)
                        curveTo(
                            x + w * 0.34,
                            curbY + remH * 0.42,
                            x + w * 0.60,
                            curbY + remH * 0.68,
                            x + w * 0.44,
                            y + h,
                        )
                        lineTo(x + w * 0.70, y + h)
                        curveTo(
                            x + w * 0.80,
                            curbY + remH * 0.64,
                            x + w * 0.56,
                            curbY + remH * 0.38,
                            x + w * 0.58,
                            curbY + 1,
                        )
                        closePath()
                    }
                g.color = alpha(pal.sidewalkBase, 0.78f)
                g.fill(pathShape)
                g.color = alpha(pal.curbHighlight, 0.28f)
                g.stroke = BasicStroke(1.3f)
                g.draw(pathShape)

                for (i in 0..4) {
                    val t = (i + 0.5) / 5.0
                    val sx = x + w * (0.51 + sin(t * PI * 1.4) * 0.05)
                    val sy = curbY + remH * t
                    val sw = (28.0 + t * 22.0) * sc
                    val sh = (6.0 + t * 5.0) * sc
                    g.color = alpha(pal.curbHighlight, if (pal.isNight) 0.14f else 0.40f)
                    g.fill(Ellipse2D.Double(sx - sw * 0.5, sy - sh * 0.5, sw, sh))
                }
            }

            // Lush wildflower beds + drifting night fireflies!
            val flowerPalette =
                if (pal.isNight)
                    listOf(
                        Color(0xFFB5A9D8.toInt()),
                        Color(0xFFE7C78C.toInt()),
                        Color(0xFFA8C5BA.toInt()),
                    )
                else
                    listOf(
                        Color(0xFFF6C2B8.toInt()),
                        Color(0xFFFFE59E.toInt()),
                        Color(0xFFDCC6E8.toInt()),
                        Color(0xFFFFF5E8.toInt()),
                    )
            val tuftCount = 24 + (expand * 24).toInt()
            for (i in 0 until tuftCount) {
                val tx = x + w * (0.04 + Math.floorMod(i * 61 + 17, 92) / 100.0)
                val ty =
                    curbY +
                        10.0 +
                        (Math.floorMod(i * 37 + 9, 86) / 100.0) *
                            ((y + h - curbY - 14.0).coerceAtLeast(10.0))
                val ts = (5.0 + (i % 3) * 2.2) * sc
                g.color =
                    alpha(
                        if (pal.isNight) Color(0xFF475C56.toInt()) else Color(0xFF4A623F.toInt()),
                        0.58f,
                    )
                g.stroke = BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g.draw(Line2D.Double(tx, ty, tx - ts * 0.5, ty - ts))
                g.draw(Line2D.Double(tx, ty, tx + ts * 0.1, ty - ts * 1.15))
                g.draw(Line2D.Double(tx, ty, tx + ts * 0.65, ty - ts * 0.8))
                if (i % 2 == 0) {
                    val fc = flowerPalette[i % flowerPalette.size]
                    g.color = alpha(fc, if (pal.isNight) 0.50f else 0.88f)
                    g.fill(Ellipse2D.Double(tx - 2.6 * sc, ty - ts * 1.25, 5.2 * sc, 5.2 * sc))
                }
            }
            if (pal.isNight && expand >= 0.45f) {
                // Gracefully scattered fireflies across park & wildflower lawn (never clumped!)
                val fireflyCoords =
                    listOf(
                        0.18 to 0.34,
                        0.29 to 0.68,
                        0.38 to 0.28,
                        0.51 to 0.56,
                        0.63 to 0.24,
                        0.72 to 0.72,
                        0.81 to 0.38,
                        0.89 to 0.62,
                    )
                for ((fxf, fyf) in fireflyCoords) {
                    val fx = x + w * fxf
                    val fy = curbY + (y + h - curbY) * fyf
                    val fr = (9.5 * sc).toFloat()
                    g.paint =
                        RadialGradientPaint(
                            fx.toFloat(),
                            fy.toFloat(),
                            fr,
                            floatArrayOf(0f, 1f),
                            arrayOf(
                                alpha(Color(0xFFFFEA9E.toInt()), 0.68f),
                                alpha(Color(0xFFFFEA9E.toInt()), 0f),
                            ),
                        )
                    g.fill(Ellipse2D.Double(fx - fr, fy - fr, fr * 2.0, fr * 2.0))
                    g.color = Color(0xFFFFF8DC.toInt())
                    g.fill(Ellipse2D.Double(fx - 1.5, fy - 1.5, 3.0, 3.0))
                }
            }
        }
    }

    /**
     * Vintage gooseneck lamp posts, street benches/planters, and swooping festoon string lights!
     */
    fun drawStreetLampsAndFestoonLights(
        g: Graphics2D,
        x: Double,
        w: Double,
        groundY: Double,
        pal: TimePalette,
        expand: Float,
        lampFracs: List<Double>,
    ) {
        val sc = w / 560.0
        val lampH = (44.0 + 48.0 * expand) * sc
        val postCol = if (pal.isNight) Color(0xFF171320.toInt()) else Color(0xFF423638.toInt())
        val tops = mutableListOf<Pair<Double, Double>>()

        for (frac in lampFracs) {
            val lx = x + w * frac
            val ly = groundY - lampH
            tops += lx to (ly + 4.0 * sc)
            g.color = postCol
            g.fill(
                RoundRectangle2D.Double(
                    lx - 3.6 * sc,
                    groundY - 12 * sc,
                    7.2 * sc,
                    12 * sc,
                    3.0,
                    3.0,
                )
            )
            g.stroke =
                BasicStroke(
                    (2.3 * sc).toFloat().coerceAtLeast(1.4f),
                    BasicStroke.CAP_ROUND,
                    BasicStroke.JOIN_ROUND,
                )
            g.draw(Line2D.Double(lx, groundY - 6 * sc, lx, ly + 8 * sc))
            g.draw(QuadCurve2D.Double(lx, ly + 8 * sc, lx, ly - 4 * sc, lx + 8 * sc, ly))
            val gx = lx + 8 * sc
            val gy = ly + 4 * sc
            val hr = ((24.0 + 30.0 * expand) * sc).toFloat()
            g.paint =
                RadialGradientPaint(
                    gx.toFloat(),
                    gy.toFloat(),
                    hr,
                    floatArrayOf(0f, 0.35f, 1f),
                    arrayOf(
                        alpha(pal.windowGlow, if (pal.isNight) 0.76f else 0.42f),
                        alpha(pal.lampHalo, if (pal.isNight) 0.26f else 0.12f),
                        alpha(pal.lampHalo, 0f),
                    ),
                )
            g.fill(Ellipse2D.Double(gx - hr, gy - hr, hr * 2.0, hr * 2.0))
            val lr = 4.6 * sc
            g.color = pal.windowGlow
            g.fill(RoundRectangle2D.Double(gx - lr, gy - lr, lr * 2, lr * 2.1, lr, lr))
            g.color = postCol
            g.fill(
                Path2D.Double().apply {
                    moveTo(gx - lr * 1.35, gy - lr * 0.7)
                    lineTo(gx, gy - lr * 1.65)
                    lineTo(gx + lr * 1.35, gy - lr * 0.7)
                    closePath()
                }
            )
        }

        // Swooping festoon string lights between lamps
        for (i in 0 until tops.lastIndex) {
            val (x0, y0) = tops[i]
            val (x1, y1) = tops[i + 1]
            val sag = (14.0 + 18.0 * expand) * sc
            val midX = (x0 + x1) * 0.5
            val midY = (y0 + y1) * 0.5 + sag
            g.color = alpha(postCol, 0.45f)
            g.stroke = BasicStroke(1.0f)
            g.draw(QuadCurve2D.Double(x0, y0, midX, midY, x1, y1))
            val bulbs = 9
            for (b in 1 until bulbs) {
                val t = b / bulbs.toDouble()
                val inv = 1.0 - t
                val bx = inv * inv * x0 + 2 * inv * t * midX + t * t * x1
                val by = inv * inv * y0 + 2 * inv * t * midY + t * t * y1
                val haloR = (7.2 * sc).toFloat()
                g.paint =
                    RadialGradientPaint(
                        bx.toFloat(),
                        by.toFloat(),
                        haloR,
                        floatArrayOf(0f, 1f),
                        arrayOf(
                            alpha(pal.windowGlow, if (pal.isNight) 0.78f else 0.36f),
                            alpha(pal.windowGlow, 0f),
                        ),
                    )
                g.fill(Ellipse2D.Double(bx - haloR, by - haloR, haloR * 2.0, haloR * 2.0))
                g.color = Color(0xFFFFF4D2.toInt())
                g.fill(Ellipse2D.Double(bx - 1.9 * sc, by - 1.9 * sc, 3.8 * sc, 3.8 * sc))
            }
        }
    }

    /** Stylized strolling animal friend with grounded shadow, scarf, stride & vector props! */
    fun drawStrollingFriend(
        g: Graphics2D,
        arch: PromenadeFriendArchetype,
        cx: Double,
        footY: Double,
        h: Double,
        facingRight: Boolean,
        stride: Float,
        label: String?,
        pal: TimePalette,
        prop: String,
    ) {
        val w = h * 0.60
        val bob = -abs(stride) * h * 0.042
        val fy = footY + bob
        g.color = alpha(if (pal.isNight) Color.BLACK else pal.ink, 0.24f)
        g.fill(Ellipse2D.Double(cx - w * 0.54, footY - h * 0.055, w * 1.08, h * 0.13))

        val prevTx = g.transform
        if (!facingRight) {
            g.translate(cx, footY)
            g.scale(-1.0, 1.0)
            g.translate(-cx, -footY)
        }
        val (fur, sweater, scarf) =
            when (arch) {
                PromenadeFriendArchetype.FOX ->
                    Triple(
                        Color(0xFFD9804D.toInt()),
                        Color(0xFFF0DFC6.toInt()),
                        Color(0xFFBC5A52.toInt()),
                    )
                PromenadeFriendArchetype.BEAR ->
                    Triple(
                        Color(0xFF9C7258.toInt()),
                        Color(0xFFD98A7C.toInt()),
                        Color(0xFF5D7A68.toInt()),
                    )
                PromenadeFriendArchetype.CAT ->
                    Triple(
                        Color(0xFFEAE2DC.toInt()),
                        Color(0xFFE4C573.toInt()),
                        Color(0xFF6B8494.toInt()),
                    )
                PromenadeFriendArchetype.OWL ->
                    Triple(
                        Color(0xFFAC8F7A.toInt()),
                        Color(0xFF7E987F.toInt()),
                        Color(0xFFE0B462.toInt()),
                    )
            }
        val inkCol = Color(0xFF342228.toInt())
        val sw = (h * 0.028).toFloat().coerceIn(0.85f, 1.9f)

        if (arch == PromenadeFriendArchetype.FOX || arch == PromenadeFriendArchetype.CAT) {
            val tail =
                Path2D.Double().apply {
                    moveTo(cx - w * 0.20, fy - h * 0.28)
                    curveTo(
                        cx - w * 0.62,
                        fy - h * 0.24,
                        cx - w * 0.68,
                        fy - h * 0.52,
                        cx - w * 0.44,
                        fy - h * 0.56,
                    )
                    curveTo(
                        cx - w * 0.36,
                        fy - h * 0.44,
                        cx - w * 0.26,
                        fy - h * 0.36,
                        cx - w * 0.16,
                        fy - h * 0.34,
                    )
                    closePath()
                }
            g.color = fur
            g.fill(tail)
        }

        // Pre-baked 4-phase perspective-reconciled lineless stride frames (toes forward!)
        val (backDx, backLift, frontDx, frontLift) =
            when {
                stride > 0.35f -> listOf(-0.19, 0.015, 0.21, 0.0)
                stride < -0.35f -> listOf(0.20, 0.0, -0.18, 0.015)
                stride >= 0f -> listOf(-0.07, 0.03, 0.05, 0.0)
                else -> listOf(0.06, 0.0, -0.06, 0.03)
            }
        val shoeW = (w * 0.21).coerceAtLeast(3.4)
        val shoeH = (h * 0.078).coerceAtLeast(2.0)
        val legW = (w * 0.13).toFloat().coerceAtLeast(1.9f)
        val bFx = cx + w * backDx
        val bFy = fy - h * backLift
        g.color = mix(inkCol, Color(0xFF6B565C.toInt()), 0.35f)
        g.stroke = BasicStroke(legW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(Line2D.Double(cx - w * 0.06, fy - h * 0.22, bFx, bFy - shoeH * 0.4))
        g.fill(Ellipse2D.Double(bFx - shoeW * 0.26, bFy - shoeH, shoeW, shoeH))
        val fFx = cx + w * frontDx
        val fFy = fy - h * frontLift
        g.color = inkCol
        g.draw(Line2D.Double(cx + w * 0.06, fy - h * 0.22, fFx, fFy - shoeH * 0.4))
        g.fill(Ellipse2D.Double(fFx - shoeW * 0.26, fFy - shoeH, shoeW, shoeH))

        val torsoW = w * 0.56
        val torso =
            Path2D.Double().apply {
                moveTo(cx - torsoW * 0.38, fy - h * 0.57)
                lineTo(cx + torsoW * 0.38, fy - h * 0.57)
                lineTo(cx + torsoW * 0.54, fy - h * 0.18)
                lineTo(cx - torsoW * 0.54, fy - h * 0.18)
                closePath()
            }
        // Monument Valley × Ghibli directional gradient coat (sunlit left → cool plum-shaded right)
        g.paint =
            LinearGradientPaint(
                (cx - torsoW * 0.5).toFloat(),
                (fy - h * 0.57).toFloat(),
                (cx + torsoW * 0.5).toFloat(),
                (fy - h * 0.18).toFloat(),
                floatArrayOf(0f, 0.58f, 1f),
                arrayOf(
                    mix(sweater, Color(0xFFFFF6E8.toInt()), 0.22f),
                    sweater,
                    mix(sweater, Color(0xFF47364E.toInt()), 0.28f),
                ),
            )
        g.fill(torso)
        // Subtle coat button placket
        g.color = alpha(inkCol, 0.30f)
        g.fillRect((cx + torsoW * 0.06).toInt(), (fy - h * 0.48).toInt(), 2, (h * 0.28).toInt())

        g.color = scarf
        g.fill(
            RoundRectangle2D.Double(
                cx - w * 0.32,
                fy - h * 0.59,
                w * 0.64,
                h * 0.10,
                w * 0.12,
                w * 0.12,
            )
        )
        val tailScarf =
            Path2D.Double().apply {
                moveTo(cx - w * 0.12, fy - h * 0.52)
                lineTo(cx - w * 0.36 - abs(stride) * w * 0.08, fy - h * 0.36)
                lineTo(cx - w * 0.24 - abs(stride) * w * 0.08, fy - h * 0.33)
                lineTo(cx - w * 0.04, fy - h * 0.50)
                closePath()
            }
        g.fill(tailScarf)

        val hy = fy - h * 0.74
        val hr = w * 0.38
        if (arch == PromenadeFriendArchetype.BEAR) {
            g.color = fur
            g.fill(Ellipse2D.Double(cx - hr * 0.88, hy - hr * 0.98, hr * 0.62, hr * 0.62))
            g.fill(Ellipse2D.Double(cx + hr * 0.26, hy - hr * 0.98, hr * 0.62, hr * 0.62))
        } else {
            val ears =
                Path2D.Double().apply {
                    moveTo(cx - hr * 0.76, hy - hr * 0.26)
                    lineTo(cx - hr * 0.60, hy - hr * 1.28)
                    lineTo(cx - hr * 0.12, hy - hr * 0.70)
                    closePath()
                    moveTo(cx + hr * 0.12, hy - hr * 0.70)
                    lineTo(cx + hr * 0.60, hy - hr * 1.28)
                    lineTo(cx + hr * 0.76, hy - hr * 0.26)
                    closePath()
                }
            g.color = fur
            g.fill(ears)
            g.color = alpha(Color(0xFFF2C2BC.toInt()), 0.65f)
            g.fill(
                Path2D.Double().apply {
                    moveTo(cx + hr * 0.26, hy - hr * 0.70)
                    lineTo(cx + hr * 0.54, hy - hr * 1.10)
                    lineTo(cx + hr * 0.64, hy - hr * 0.42)
                    closePath()
                }
            )
        }
        val head = Ellipse2D.Double(cx - hr * 0.92, hy - hr * 0.88, hr * 1.84, hr * 1.66)
        g.paint =
            LinearGradientPaint(
                (cx - hr * 0.92).toFloat(),
                (hy - hr * 0.88).toFloat(),
                (cx + hr * 0.92).toFloat(),
                (hy + hr * 0.78).toFloat(),
                floatArrayOf(0f, 0.62f, 1f),
                arrayOf(
                    mix(fur, Color(0xFFFFF8EC.toInt()), 0.16f),
                    fur,
                    mix(fur, Color(0xFF4D3A52.toInt()), 0.24f),
                ),
            )
        g.fill(head)
        g.color = Color(0xFFFFF5E8.toInt())
        g.fill(Ellipse2D.Double(cx - hr * 0.28, hy - hr * 0.02, hr * 0.90, hr * 0.56))
        g.color = alpha(Color(0xFFEB9086.toInt()), 0.42f)
        g.fill(Ellipse2D.Double(cx - hr * 0.38, hy + hr * 0.14, hr * 0.26, hr * 0.16))
        // Calm editorial small vertical oval eyes (NOT big sticker dots!)
        g.color = inkCol
        val eyeW = (h * 0.022).coerceAtLeast(1.1)
        val eyeH = (h * 0.036).coerceAtLeast(1.8)
        g.fill(
            Ellipse2D.Double(cx - hr * 0.02 - eyeW * 0.5, hy - hr * 0.14 - eyeH * 0.5, eyeW, eyeH)
        )
        g.fill(
            Ellipse2D.Double(cx + hr * 0.36 - eyeW * 0.5, hy - hr * 0.14 - eyeH * 0.5, eyeW, eyeH)
        )
        g.fill(Ellipse2D.Double(cx + hr * 0.20, hy + hr * 0.08, eyeW * 1.1, eyeW * 0.8))

        if (h >= 28.0) {
            when (prop) {
                "coffee" -> {
                    val cupX = cx + w * 0.34
                    val cupY = fy - h * 0.45
                    g.color = Color(0xFFFFFBF2.toInt())
                    g.fill(RoundRectangle2D.Double(cupX, cupY, w * 0.18, h * 0.12, 2.0, 2.0))
                    g.color = alpha(Color.WHITE, 0.72f)
                    g.stroke = BasicStroke(1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                    g.draw(
                        CubicCurve2D.Double(
                            cupX + w * 0.08,
                            cupY - 2,
                            cupX + w * 0.02,
                            cupY - 7,
                            cupX + w * 0.14,
                            cupY - 11,
                            cupX + w * 0.08,
                            cupY - 16,
                        )
                    )
                }
                "book" -> {
                    val bx = cx + w * 0.26
                    val by = fy - h * 0.44
                    g.color = Color(0xFF9F4C46.toInt())
                    g.fill(RoundRectangle2D.Double(bx, by, w * 0.26, h * 0.14, 2.0, 2.0))
                    g.color = Color(0xFFFFF6E4.toInt())
                    g.fillRect(
                        (bx + 2).toInt(),
                        (by + 2).toInt(),
                        (w * 0.20).toInt(),
                        (h * 0.10).toInt(),
                    )
                }
                "lantern" -> {
                    val lx = cx + w * 0.38
                    val ly = fy - h * 0.36
                    val r = (h * 0.22).toFloat()
                    g.paint =
                        RadialGradientPaint(
                            lx.toFloat(),
                            ly.toFloat(),
                            r,
                            floatArrayOf(0f, 1f),
                            arrayOf(alpha(pal.windowGlow, 0.85f), alpha(pal.windowGlow, 0f)),
                        )
                    g.fill(Ellipse2D.Double(lx - r, ly - r, r * 2.0, r * 2.0))
                    g.color = Color(0xFF3E2C2E.toInt())
                    g.fillRect(
                        (lx - w * 0.07).toInt(),
                        (ly - h * 0.065).toInt(),
                        (w * 0.14).toInt().coerceAtLeast(3),
                        2,
                    )
                    g.color = Color(0xFFFFEBA8.toInt())
                    g.fillRect(
                        (lx - w * 0.055).toInt(),
                        (ly - h * 0.045).toInt(),
                        (w * 0.11).toInt().coerceAtLeast(2),
                        (h * 0.095).toInt().coerceAtLeast(3),
                    )
                    g.color = Color(0xFF3E2C2E.toInt())
                    g.fillRect(
                        (lx - w * 0.07).toInt(),
                        (ly + h * 0.048).toInt(),
                        (w * 0.14).toInt().coerceAtLeast(3),
                        2,
                    )
                }
                "music" -> {
                    // Drawn vector eighth note (zero font tofu risk!)
                    val nx = cx + w * 0.44
                    val ny = fy - h * 0.86
                    g.color =
                        alpha(
                            if (pal.isNight) Color(0xFFFFF0C8.toInt())
                            else Color(0xFF5A3B3D.toInt()),
                            0.85f,
                        )
                    g.fill(Ellipse2D.Double(nx, ny, w * 0.12, h * 0.06))
                    g.stroke = BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                    g.draw(
                        Line2D.Double(nx + w * 0.11, ny + h * 0.03, nx + w * 0.11, ny - h * 0.11)
                    )
                    g.draw(
                        Line2D.Double(nx + w * 0.11, ny - h * 0.11, nx + w * 0.22, ny - h * 0.06)
                    )
                }
            }
        }
        g.transform = prevTx

        if (label != null) {
            g.font = Font("Lato", Font.BOLD, 12)
            val tw = g.fontMetrics.stringWidth(label)
            val pw = tw + 16.0
            val ph = 20.0
            val py = footY + 6.0
            g.color =
                alpha(
                    if (pal.isNight) Color(0xFF282035.toInt()) else Color(0xFFFFFCF6.toInt()),
                    0.90f,
                )
            g.fill(RoundRectangle2D.Double(cx - pw * 0.5, py, pw, ph, ph, ph))
            g.color = if (pal.isNight) Color(0xFFF6EBE0.toInt()) else Color(0xFF3A272D.toInt())
            g.drawString(label, (cx - tw * 0.5).toInt(), (py + 14.5).toInt())
        }
    }
}
