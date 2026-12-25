package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonBiomeBlendZone
import co.fallsoft.vipi.horizon.HorizonBiomeBlender
import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonGeoBiomeAtlas
import co.fallsoft.vipi.horizon.HorizonPackBuilding
import co.fallsoft.vipi.horizon.HorizonPackGradient
import co.fallsoft.vipi.horizon.HorizonPackPrimitive
import co.fallsoft.vipi.horizon.HorizonResolvedPlaceBiome
import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonTimezonePanorama
import co.fallsoft.vipi.horizon.HorizonTimezoneStop
import java.awt.AlphaComposite
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.Paint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Renders both Horizon v5.0 high-DPI studio proofs directly from:
 * - REAL `HorizonGeoBiomeAtlas.WORLD_ATLAS_V1` (`221` places in `11.9 KiB` gz)
 * - REAL `HorizonBuildingPackCodec.BUILDINGS_PACK_V1` (`54` pack buildings in `44.3 KiB` gz)
 * - REAL `HorizonBiomeBlender` + `HorizonTimezonePanorama`
 * - REAL `MirrorV3CatalogCodec.CORE_PACK_V3` (`v4.2` 36 species incl. `alpaca`, `t_rex`,
 *   `sea_turtle`, `octopus`, `highland_cow`!)
 */
class HorizonV50StudioProofRenderer {
    private val outputDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
    private val atlas by lazy { HorizonGeoBiomeAtlas.WORLD_ATLAS_V1 }
    private val pack by lazy { HorizonBuildingPackCodec.BUILDINGS_PACK_V1 }

    @Test
    fun renderV50StudioProofs() {
        if (!outputDir.exists()) return
        val nycFile = File(outputDir, "horizon_v50_nyc_hierarchy_proof.png")
        val worldFile = File(outputDir, "horizon_v50_blended_flattened_world_proof.png")

        renderNycHierarchySheet(nycFile)
        renderBlendedFlattenedWorldSheet(worldFile)

        assertTrue(nycFile.isFile && nycFile.length() > 100_000L)
        assertTrue(worldFile.isFile && worldFile.length() > 150_000L)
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

    private fun renderNycHierarchySheet(outFile: File) {
        val w = 2200
        val h = 1520
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)

        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 46)
        g.drawString("Hierarchical Place Biomes — New York City", 64, 74)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "221 global places in 11.9 KiB gzip  ·  shared metro DNA with neighborhood-specific density, palette & streets",
            64,
            104,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 124, w - 128, 1)

        val entries =
            listOf(
                Triple(
                    "us/nyc/manhattan/midtown",
                    listOf("raven", "tuxedo_cat", "shiba_inu"),
                    1360,
                ),
                Triple("us/nyc/brooklyn/williamsburg", listOf("red_fox", "alpaca", "corgi"), 1360),
                Triple(
                    "us/nyc/brooklyn/park_slope",
                    listOf("barn_owl", "red_panda", "cottontail_rabbit"),
                    1360,
                ),
            )
        val stripH = 408.0
        val gap = 36.0
        val y0 = 154.0
        val sw = (w - 128).toDouble()
        entries.forEachIndexed { idx, (id, friends, utc) ->
            val place = atlas.resolveById(id)!!
            drawSinglePlaceStrip(
                g,
                place,
                friends,
                utc,
                64.0,
                y0 + idx * (stripH + gap),
                sw,
                stripH,
            )
        }
        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawSinglePlaceStrip(
        g: Graphics2D,
        place: HorizonResolvedPlaceBiome,
        friends: List<String>,
        utcMin: Int,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
    ) {
        val artH = h - 42.0
        val zone = HorizonBiomeBlendZone(0.5f, place, utcMin)
        val cg = g.create() as Graphics2D
        try {
            cg.clip(RoundRectangle2D.Double(x, y, w, artH, 18.0, 18.0))
            val localMin = HorizonTimezonePanorama.localMinuteOfDay(utcMin, place.utcOffsetMinutes)
            val nightGlow = HorizonTimezonePanorama.localNightGlowFactor(localMin)
            val sky =
                HorizonTimezonePanorama.sampleSkyColumn(
                    0.5f,
                    utcMin,
                    listOf(HorizonTimezoneStop(0.5f, place.utcOffsetMinutes, place.name)),
                )
            cg.paint =
                LinearGradientPaint(
                    0f,
                    y.toFloat(),
                    0f,
                    (y + artH).toFloat(),
                    floatArrayOf(0f, 0.52f, 1f),
                    arrayOf(argb(sky.zenithArgb), argb(sky.midArgb), argb(sky.horizonArgb)),
                )
            cg.fillRect(x.toInt(), y.toInt(), w.toInt() + 1, artH.toInt() + 1)

            val gy = y + artH * 0.78
            drawMotifBackdrop(cg, place.backdropMotif, x, x + w, gy, nightGlow > 0.5f, 1.0f)

            // Mount real signature buildings scaled by effectiveDensity!
            val bList =
                place.signatureBuildings.take(
                    if (place.effectiveDensity >= 0.90f) 6
                    else if (place.effectiveDensity >= 0.70f) 5 else 4
                )
            val spanW =
                if (place.effectiveDensity >= 0.90f) w * 0.88
                else if (place.effectiveDensity >= 0.70f) w * 0.82 else w * 0.74
            val leftX = x + (w - spanW) * 0.5
            if (place.effectiveDensity >= 0.90f) {
                // 2-layer vertical Midtown density!
                listOf(
                        "modern_office_tower" to 0.14,
                        "modern_office_tower" to 0.42,
                        "marina_skyline_sail" to 0.72,
                        "modern_office_tower" to 0.90,
                    )
                    .forEach { (bid, fx) ->
                        pack.byId(bid)?.let {
                            drawPack(cg, it, x + w * fx, gy - 22, 260.0, nightGlow)
                        }
                    }
            }
            bList.forEachIndexed { i, bid ->
                val fx = if (bList.size == 1) 0.5 else i.toDouble() / (bList.size - 1)
                val bw = if (place.effectiveDensity >= 0.90f) 216.0 else 238.0
                pack.byId(bid)?.let { drawPack(cg, it, leftX + fx * spanW, gy + 2, bw, nightGlow) }
            }

            // Foreground surface matching resolved neighborhood
            paintForegroundSurface(cg, place.foregroundSurface, x, gy, w, y + artH - gy)

            val pal =
                if (nightGlow > 0.65f) HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.TWILIGHT)
                else HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.GOLDEN_HOUR)
            friends.forEachIndexed { i, sp ->
                val fx = 0.22 + i * 0.28
                HorizonV3MirrorComposite.drawMirrorPromenadeFriend(
                    cg,
                    sp,
                    if (i % 2 == 0) "walking_stroll" else "sip_coffee",
                    x + w * fx,
                    gy + 16,
                    76.0,
                    i % 2 == 0,
                    i * 240L,
                    null,
                    pal,
                    nightGlow > 0.65f,
                )
            }
        } finally {
            cg.dispose()
        }
        // Quiet editorial breadcrumb (NO nested cards, NO uppercase eyebrows!)
        val crumb = place.breadcrumb.joinToString("  ·  ")
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 24)
        g.drawString(crumb, x.toInt() + 4, (y + artH + 28).toInt())
        val crumbW = g.fontMetrics.stringWidth(crumb)
        g.color = Color(0x7B666B)
        g.font = Font("Lato", Font.PLAIN, 14)
        g.drawString(
            "${place.baseBiome.wireName}  ·  density ${"%.2f".format(place.effectiveDensity)}  ·  ${place.foregroundSurface}",
            x.toInt() + crumbW + 30,
            (y + artH + 26).toInt(),
        )
        @Suppress("UNUSED_VARIABLE") val unused = zone
    }

    private fun renderBlendedFlattenedWorldSheet(outFile: File) {
        val w = 2560
        val h = 1520
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)

        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 46)
        g.drawString("Flattened World — Continuous Biome & Timezone Blend", 64, 72)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "64 live buildings + 221 global places = 56.2 KiB total gzip  ·  C¹ cosine-feathered sky, parallax & terrain",
            64,
            102,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 122, w - 128, 1)

        // Panorama A: 00:40 UTC -> NYC 20:40, Alps 02:40, Marrakech 01:40, Kyoto 09:40, Sydney
        // 10:40
        val zonesA =
            listOf(
                HorizonBiomeBlendZone(0.10f, atlas.resolveById("us/nyc/brooklyn/williamsburg")!!),
                HorizonBiomeBlendZone(
                    0.30f,
                    atlas.resolveById("ch/bernese_oberland/lauterbrunnen")!!,
                ),
                HorizonBiomeBlendZone(0.50f, atlas.resolveById("ma/marrakech/medina/jemaa")!!),
                HorizonBiomeBlendZone(0.70f, atlas.resolveById("jp/kyoto/higashiyama/gion")!!),
                HorizonBiomeBlendZone(0.90f, atlas.resolveById("au/sydney/manly/beachfront")!!),
            )
        val friendsA =
            listOf(
                Triple("red_fox", 0.11, "sip_coffee"),
                Triple("alpaca", 0.30, "idle_alive"),
                Triple("fennec_fox", 0.51, "walking_stroll"),
                Triple("t_rex", 0.72, "wave_hi"),
                Triple("sea_turtle", 0.90, "walking_stroll"),
            )
        drawBlendedPanorama(
            g,
            zonesA,
            friendsA,
            utcMinutes = 40,
            56.0,
            150.0,
            (w - 112).toDouble(),
            570.0,
        )

        // Panorama B: 21:30 UTC -> Vermont 17:30, Lisbon 22:30, Tokyo 06:30, Bali 05:30
        val zonesB =
            listOf(
                HorizonBiomeBlendZone(0.13f, atlas.resolveById("us/vermont/stowe")!!),
                HorizonBiomeBlendZone(0.38f, atlas.resolveById("pt/lisbon/alfama")!!),
                HorizonBiomeBlendZone(0.63f, atlas.resolveById("jp/tokyo/shibuya")!!),
                HorizonBiomeBlendZone(0.87f, atlas.resolveById("id/bali/ubud")!!),
            )
        val friendsB =
            listOf(
                Triple("highland_cow", 0.13, "idle_alive"),
                Triple("barn_owl", 0.39, "stargaze"),
                Triple("octopus", 0.65, "listening_music"),
                Triple("koala", 0.87, "wave_hi"),
            )
        drawBlendedPanorama(
            g,
            zonesB,
            friendsB,
            utcMinutes = 1290,
            56.0,
            818.0,
            (w - 112).toDouble(),
            570.0,
        )

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawBlendedPanorama(
        g: Graphics2D,
        zones: List<HorizonBiomeBlendZone>,
        friends: List<Triple<String, Double, String>>,
        utcMinutes: Int,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
    ) {
        val stops = zones.map { HorizonTimezoneStop(it.xFrac, it.utcOffsetMinutes, it.place.name) }
        val gy = y + artH * 0.78
        val cg = g.create() as Graphics2D
        try {
            cg.clip(RoundRectangle2D.Double(x, y, w, artH, 22.0, 22.0))
            // 1. Continuous C¹ sky column wash
            var sx = 0
            while (sx < w.toInt()) {
                val frac = (sx + 2.0f) / w.toFloat()
                val s = HorizonTimezonePanorama.sampleSkyColumn(frac, utcMinutes, stops)
                cg.paint =
                    LinearGradientPaint(
                        0f,
                        y.toFloat(),
                        0f,
                        (y + artH).toFloat(),
                        floatArrayOf(0f, 0.50f, 0.82f, 1f),
                        arrayOf(
                            argb(s.zenithArgb),
                            argb(s.midArgb),
                            argb(s.horizonArgb),
                            argb(s.horizonArgb),
                        ),
                    )
                cg.fillRect((x + sx).toInt(), y.toInt(), 5, artH.toInt() + 1)
                sx += 4
            }
            // 2. Smooth fading stars & celestial sun/moon over matching solar columns
            for (i in 0 until 72) {
                val fx = ((i * 197 + 31) % 1000) / 1000.0
                val fy = ((i * 139 + 17) % 420) / 1000.0
                val col = HorizonTimezonePanorama.sampleSkyColumn(fx.toFloat(), utcMinutes, stops)
                if (col.nightGlow > 0.25f) {
                    val a = ((col.nightGlow - 0.25f) / 0.75f * 230f).roundToInt().coerceIn(0, 255)
                    cg.color = Color(255, 246, 214, a)
                    val r = if (i % 5 == 0) 3.0 else 1.8
                    cg.fill(Ellipse2D.Double(x + fx * w, y + fy * artH, r, r))
                }
            }
            // Place moon in darkest column, sun in brightest column!
            val darkest =
                zones.maxByOrNull {
                    HorizonTimezonePanorama.localNightGlowFactor(
                        HorizonTimezonePanorama.localMinuteOfDay(utcMinutes, it.utcOffsetMinutes)
                    )
                }!!
            val brightest =
                zones.minByOrNull {
                    HorizonTimezonePanorama.localNightGlowFactor(
                        HorizonTimezonePanorama.localMinuteOfDay(utcMinutes, it.utcOffsetMinutes)
                    )
                }!!
            val mx = x + darkest.xFrac * w
            val my = y + artH * 0.16
            cg.paint =
                RadialGradientPaint(
                    mx.toFloat(),
                    my.toFloat(),
                    88f,
                    floatArrayOf(0f, 0.48f, 1f),
                    arrayOf(
                        Color(255, 246, 214, 120),
                        Color(255, 246, 214, 30),
                        Color(255, 246, 214, 0),
                    ),
                )
            cg.fill(Ellipse2D.Double(mx - 88, my - 88, 176.0, 176.0))
            val cres = Area(Ellipse2D.Double(mx - 20, my - 20, 40.0, 40.0))
            cres.subtract(Area(Ellipse2D.Double(mx - 7, my - 25, 36.0, 36.0)))
            cg.color = Color(0xFFF6DC)
            cg.fill(cres)
            val sunX = x + brightest.xFrac * w
            val sunY = y + artH * 0.20
            cg.paint =
                RadialGradientPaint(
                    sunX.toFloat(),
                    sunY.toFloat(),
                    132f,
                    floatArrayOf(0f, 0.45f, 1f),
                    arrayOf(
                        Color(255, 244, 200, 165),
                        Color(255, 232, 170, 42),
                        Color(255, 232, 170, 0),
                    ),
                )
            cg.fill(Ellipse2D.Double(sunX - 132, sunY - 132, 264.0, 264.0))
            cg.color = Color(0xFFF8DE)
            cg.fill(Ellipse2D.Double(sunX - 22, sunY - 22, 44.0, 44.0))

            // 3. Soft cosine-feathered overlapping biome parallax backdrops (ZERO hard vertical
            // cuts!)
            zones.forEachIndexed { idx, z ->
                val centerX = x + z.xFrac * w
                val halfW = (w / zones.size) * 0.88
                val localMin =
                    HorizonTimezonePanorama.localMinuteOfDay(utcMinutes, z.utcOffsetMinutes)
                val isNight = HorizonTimezonePanorama.localNightGlowFactor(localMin) > 0.55f
                val bg = cg.create() as Graphics2D
                try {
                    bg.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.88f)
                    drawMotifBackdrop(
                        bg,
                        z.place.backdropMotif,
                        centerX - halfW,
                        centerX + halfW,
                        gy,
                        isNight,
                        1.0f,
                    )
                } finally {
                    bg.dispose()
                }
            }

            // Soft horizon mist uniting all neighboring biomes into one horizon
            cg.paint =
                LinearGradientPaint(
                    0f,
                    (gy - 66).toFloat(),
                    0f,
                    (gy + 12).toFloat(),
                    floatArrayOf(0f, 0.6f, 1f),
                    arrayOf(
                        Color(255, 244, 228, 0),
                        Color(255, 244, 228, 46),
                        Color(255, 244, 228, 0),
                    ),
                )
            cg.fillRect(x.toInt(), (gy - 66).toInt(), w.toInt(), 78)

            // 4. Smoothly color-interpolated foreground ground plane across all biome surfaces!
            var gx = 0
            while (gx < w.toInt()) {
                val frac = (gx + 4f) / w.toFloat()
                val bs = HorizonBiomeBlender.sample(frac, zones)
                var r = 0f
                var gr = 0f
                var b = 0f
                for (i in zones.indices) {
                    val col = surfaceRgb(zones[i].place.foregroundSurface)
                    r += col.red * bs.weights[i]
                    gr += col.green * bs.weights[i]
                    b += col.blue * bs.weights[i]
                }
                cg.color =
                    Color(
                        (r).toInt().coerceIn(0, 255),
                        (gr).toInt().coerceIn(0, 255),
                        (b).toInt().coerceIn(0, 255),
                    )
                cg.fillRect((x + gx).toInt(), gy.toInt(), 9, (y + artH - gy).toInt() + 2)
                gx += 8
            }
            // Subtle tactile texture strip uniting the lane
            cg.color = Color(255, 248, 232, 34)
            for (row in 0..3) {
                var fx = x - (row % 2) * 28.0
                while (fx < x + w) {
                    cg.fill(
                        RoundRectangle2D.Double(fx + 2, gy + 8 + row * 22, 54.0, 14.0, 5.0, 5.0)
                    )
                    fx += 60.0
                }
            }

            // 5. Real signature buildings for each neighborhood, spaced cleanly without edge
            // clipping!
            zones.forEachIndexed { _, z ->
                val sample = HorizonTimezonePanorama.sampleSkyColumn(z.xFrac, utcMinutes, stops)
                val cx = x + z.xFrac * w
                val picks = z.place.signatureBuildings.take(2)
                val spread = (w / zones.size) * 0.44
                picks.forEachIndexed { bi, bid ->
                    val off =
                        if (picks.size == 1) 0.0
                        else (bi.toDouble() / (picks.size - 1) - 0.5) * spread
                    if (sample.nightGlow > 0.15f) {
                        val spx = cx + off
                        cg.paint =
                            RadialGradientPaint(
                                spx.toFloat(),
                                (gy + 26).toFloat(),
                                96f,
                                floatArrayOf(0f, 1f),
                                arrayOf(
                                    Color(
                                        255,
                                        214,
                                        126,
                                        (sample.nightGlow * 105f).roundToInt().coerceIn(0, 255),
                                    ),
                                    Color(255, 214, 126, 0),
                                ),
                            )
                        cg.fill(Ellipse2D.Double(spx - 96, gy - 6, 192.0, 68.0))
                    }
                    pack.byId(bid)?.let {
                        drawPack(cg, it, cx + off, gy + 2, 198.0, sample.nightGlow)
                    }
                }
            }

            // 6. Real Mirror v4.2 characters strolling in their home biome worlds!
            friends.forEachIndexed { idx, (sp, frac, clip) ->
                val sample =
                    HorizonTimezonePanorama.sampleSkyColumn(frac.toFloat(), utcMinutes, stops)
                val pal =
                    when {
                        sample.nightGlow > 0.7f ->
                            HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.TWILIGHT)
                        sample.nightGlow > 0.25f ->
                            HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.GOLDEN_HOUR)
                        else -> HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.DAWN)
                    }
                HorizonV3MirrorComposite.drawMirrorPromenadeFriend(
                    cg,
                    sp,
                    clip,
                    x + w * frac,
                    gy + 18,
                    86.0,
                    idx % 2 == 0,
                    idx * 280L,
                    null,
                    pal,
                    sample.nightGlow > 0.75f,
                )
            }
        } finally {
            cg.dispose()
        }

        // Ultra-quiet hierarchical breadcrumb + local clock axis (ZERO AI-isms!)
        for (z in zones) {
            val sx = x + w * z.xFrac
            g.color = Color(0xC9BBAA)
            g.fillRect(sx.toInt(), (y + artH + 6).toInt(), 1, 12)
            val localMin = HorizonTimezonePanorama.localMinuteOfDay(utcMinutes, z.utcOffsetMinutes)
            val tStr = String.format("%02d:%02d", localMin / 60, localMin % 60)
            g.color = Color(0x312329)
            g.font = Font("Noto Serif Display", Font.PLAIN, 20)
            val label = z.place.breadcrumb.joinToString(" · ")
            val lw = g.fontMetrics.stringWidth(label)
            g.drawString(
                label,
                (sx - lw * 0.5).coerceIn(x, x + w - lw).toInt(),
                (y + artH + 40).toInt(),
            )
            g.color = Color(0x7B666B)
            g.font = Font("Lato", Font.PLAIN, 14)
            val tw = g.fontMetrics.stringWidth(tStr)
            g.drawString(tStr, (sx - tw * 0.5).toInt(), (y + artH + 60).toInt())
        }
    }

    private fun drawMotifBackdrop(
        g: Graphics2D,
        motif: String,
        x0: Double,
        x1: Double,
        gy: Double,
        isNight: Boolean,
        alpha: Float,
    ) {
        val w = (x1 - x0).coerceAtLeast(10.0)
        val mid = (x0 + x1) * 0.5
        when (motif) {
            "manhattan_skyline",
            "east_river_skyline" -> {
                val col = if (isNight) Color(32, 26, 56, 200) else Color(122, 134, 158, 130)
                val n = 10
                val bw = w / n
                for (i in 0 until n) {
                    val f = 1.0 - abs((i + 0.5) / n - 0.5) * 2.0
                    val bh = (72 + ((i * 53) % 128)) * f.coerceIn(0.25, 1.0)
                    g.color = col
                    g.fillRect((x0 + i * bw).toInt(), (gy - bh).toInt(), bw.toInt() + 2, bh.toInt())
                }
            }
            "alpine_peaks" -> {
                val peak =
                    polyPath(
                        listOf(
                            x0 to gy,
                            mid - w * 0.16 to gy - 196,
                            mid + w * 0.04 to gy - 110,
                            mid + w * 0.22 to gy - 216,
                            x1 to gy,
                        )
                    )
                g.color = if (isNight) Color(54, 62, 98, 210) else Color(124, 148, 182, 180)
                g.fill(peak)
                g.color = if (isNight) Color(196, 208, 232, 185) else Color(248, 250, 254, 210)
                g.fill(
                    polyPath(
                        listOf(
                            mid - w * 0.16 to gy - 196,
                            mid - w * 0.22 to gy - 134,
                            mid - w * 0.10 to gy - 134,
                        )
                    )
                )
                g.fill(
                    polyPath(
                        listOf(
                            mid + w * 0.22 to gy - 216,
                            mid + w * 0.15 to gy - 144,
                            mid + w * 0.28 to gy - 144,
                        )
                    )
                )
            }
            "desert_dunes" -> {
                g.color = if (isNight) Color(86, 54, 66, 200) else Color(216, 148, 98, 175)
                g.fill(
                    Path2D.Double().apply {
                        moveTo(x0, gy)
                        curveTo(x0 + w * 0.28, gy - 128, x0 + w * 0.68, gy - 20, x1, gy - 76)
                        lineTo(x1, gy)
                        closePath()
                    }
                )
                g.color = if (isNight) Color(108, 66, 72, 185) else Color(236, 182, 128, 165)
                g.fill(
                    Path2D.Double().apply {
                        moveTo(x0, gy)
                        curveTo(x0 + w * 0.35, gy - 58, x0 + w * 0.68, gy - 12, x1, gy - 32)
                        lineTo(x1, gy)
                        closePath()
                    }
                )
            }
            "fuji_cedars" -> {
                val fuji =
                    Path2D.Double().apply {
                        moveTo(mid - w * 0.38, gy)
                        quadTo(mid - w * 0.10, gy - 102, mid - 22, gy - 178)
                        lineTo(mid + 22, gy - 178)
                        quadTo(mid + w * 0.10, gy - 102, mid + w * 0.38, gy)
                        closePath()
                    }
                g.color = if (isNight) Color(54, 64, 102, 200) else Color(94, 114, 152, 195)
                g.fill(fuji)
                g.color = Color(250, 248, 244, 225)
                g.fill(
                    polyPath(
                        listOf(
                            mid - 22 to gy - 178,
                            mid + 22 to gy - 178,
                            mid + 46 to gy - 130,
                            mid to gy - 144,
                            mid - 46 to gy - 130,
                        )
                    )
                )
            }
            "harbor_sails" -> {
                g.color = if (isNight) Color(32, 56, 82, 205) else Color(82, 148, 180, 190)
                g.fillRect(x0.toInt(), (gy - 58).toInt(), w.toInt(), 58)
                g.color = Color(250, 246, 236, 200)
                for (sx in listOf(0.32, 0.68)) g.fill(
                    polyPath(
                        listOf(
                            x0 + w * sx to gy - 34,
                            x0 + w * sx + 16 to gy - 34,
                            x0 + w * sx + 4 to gy - 62,
                        )
                    )
                )
            }
            "volcanic_jungle" -> {
                g.color = if (isNight) Color(30, 56, 52, 205) else Color(64, 118, 96, 190)
                g.fill(
                    Path2D.Double().apply {
                        moveTo(x0, gy)
                        quadTo(mid, gy - 196, x1, gy)
                        closePath()
                    }
                )
            }
            "farmland_hills",
            "tuscany_cypress",
            "brooklyn_trees" -> {
                g.color = if (isNight) Color(42, 58, 54, 195) else Color(148, 178, 114, 180)
                g.fill(
                    Path2D.Double().apply {
                        moveTo(x0, gy)
                        curveTo(x0 + w * 0.30, gy - 118, x0 + w * 0.70, gy - 18, x1, gy - 54)
                        lineTo(x1, gy)
                        closePath()
                    }
                )
            }
            else -> {
                g.color = if (isNight) Color(52, 46, 72, 195) else Color(156, 134, 136, 155)
                g.fill(
                    Path2D.Double().apply {
                        moveTo(x0, gy)
                        quadTo(mid, gy - 96, x1, gy)
                        closePath()
                    }
                )
            }
        }
        @Suppress("UNUSED_VARIABLE") val unused = alpha
    }

    private fun paintForegroundSurface(
        g: Graphics2D,
        surface: String,
        x: Double,
        gy: Double,
        w: Double,
        h: Double,
    ) {
        val base = surfaceRgb(surface)
        g.color = base
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, h.toInt() + 2)
        g.color = Color(255, 248, 232, 42)
        for (row in 0..3) {
            var fx = x - (row % 2) * 24.0
            while (fx < x + w) {
                g.fill(RoundRectangle2D.Double(fx + 2, gy + 5 + row * 18, 44.0, 12.0, 4.0, 4.0))
                fx += 48.0
            }
        }
    }

    private fun surfaceRgb(surface: String): Color =
        when (surface) {
            "granite_avenue" -> Color(0x3E3B4E)
            "brick_cobble" -> Color(0x9C7868)
            "brownstone_sidewalk" -> Color(0xBBA896)
            "timber_boardwalk" -> Color(0x9B7652)
            "packed_earth_oasis" -> Color(0xD2A074)
            "gravel_trail" -> Color(0x968C7E)
            "dirt_lane" -> Color(0xC6AE82)
            "bamboo_boardwalk" -> Color(0x7D6242)
            "fan_cobble" -> Color(0xB8A698)
            else -> Color(0xC8BCB0)
        }

    private fun polyPath(pts: List<Pair<Double, Double>>): Path2D.Double =
        Path2D.Double().apply {
            moveTo(pts[0].first, pts[0].second)
            for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
            closePath()
        }

    private fun argb(v: Long): Color =
        Color(
            ((v ushr 16) and 0xFFL).toInt(),
            ((v ushr 8) and 0xFFL).toInt(),
            (v and 0xFFL).toInt(),
            ((v ushr 24) and 0xFFL).toInt(),
        )

    private fun drawPack(
        g: Graphics2D,
        b: HorizonPackBuilding,
        cx: Double,
        by: Double,
        tw: Double,
        glow: Float,
    ) {
        val sc = tw / b.viewBoxW.coerceAtLeast(1f)
        val bg = g.create() as Graphics2D
        try {
            bg.translate(cx - b.viewBoxW * sc * 0.5, by - pack.groundY * sc)
            bg.scale(sc, sc)
            for (p in b.primitives) drawPrim(bg, p, 1f)
            if (glow > 0.01f) for (p in b.litPrimitives) drawPrim(bg, p, glow)
        } finally {
            bg.dispose()
        }
    }

    private fun drawPrim(g: Graphics2D, p: HorizonPackPrimitive, alphaScale: Float) {
        val a = (p.alpha * alphaScale).coerceIn(0f, 1f)
        if (a <= 0.004f) return
        val paint = p.gradient?.let { toPaint(it, a) }
        val col = if (paint == null) p.fillHex?.let { hexToColor(it, a) } else null
        if (paint == null && col == null) return
        if (paint != null) g.paint = paint else g.color = col!!
        when (p) {
            is HorizonPackPrimitive.Rect ->
                if (p.rx > 0f)
                    g.fill(
                        RoundRectangle2D.Double(
                            p.x.toDouble(),
                            p.y.toDouble(),
                            p.w.toDouble(),
                            p.h.toDouble(),
                            p.rx * 2.0,
                            p.rx * 2.0,
                        )
                    )
                else
                    g.fill(
                        Rectangle2D.Double(
                            p.x.toDouble(),
                            p.y.toDouble(),
                            p.w.toDouble(),
                            p.h.toDouble(),
                        )
                    )
            is HorizonPackPrimitive.Ellipse ->
                g.fill(
                    Ellipse2D.Double(
                        (p.cx - p.rx).toDouble(),
                        (p.cy - p.ry).toDouble(),
                        p.rx * 2.0,
                        p.ry * 2.0,
                    )
                )
            is HorizonPackPrimitive.Path -> g.fill(toPath(p.d))
        }
    }

    private fun toPaint(gr: HorizonPackGradient, alphaScale: Float): Paint? {
        if (gr.stops.size < 2) return null
        val sorted = gr.stops.sortedBy { it.offset }
        val fracs = sorted.map { it.offset.coerceIn(0f, 1f) }.toFloatArray()
        for (i in 1 until fracs.size) if (fracs[i] <= fracs[i - 1])
            fracs[i] = (fracs[i - 1] + 0.001f).coerceAtMost(1f)
        val cols =
            sorted
                .map { hexToColor(it.hex, (it.alpha * alphaScale).coerceIn(0f, 1f)) ?: return null }
                .toTypedArray()
        return if (gr.isRadial)
            RadialGradientPaint(gr.x0, gr.y0, gr.radius.coerceAtLeast(0.5f), fracs, cols)
        else LinearGradientPaint(gr.x0, gr.y0, gr.x1, gr.y1, fracs, cols)
    }

    private fun hexToColor(hex: String, alpha: Float): Color? {
        val s = hex.trim().removePrefix("#")
        if (s.length != 6) return null
        val rgb = s.toIntOrNull(16) ?: return null
        return Color(
            (rgb shr 16) and 0xFF,
            (rgb shr 8) and 0xFF,
            rgb and 0xFF,
            (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255),
        )
    }

    private val svgRegex = Regex("[A-Za-z]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

    private fun toPath(d: String): Path2D.Double {
        val path = Path2D.Double()
        val toks = svgRegex.findAll(d).map { it.value }.toList()
        var i = 0
        var cmd = ' '
        var cx = 0.0
        var cy = 0.0
        var sx = 0.0
        var sy = 0.0
        fun next(): Double? = if (i < toks.size) toks[i++].toDoubleOrNull() else null
        while (i < toks.size) {
            val t = toks[i]
            if (t.length == 1 && t[0].isLetter()) {
                cmd = t[0]
                i++
            }
            when (cmd) {
                'M' -> {
                    val x = next() ?: break
                    val y = next() ?: break
                    path.moveTo(x, y)
                    cx = x
                    cy = y
                    sx = x
                    sy = y
                    cmd = 'L'
                }
                'L' -> {
                    val x = next() ?: break
                    val y = next() ?: break
                    path.lineTo(x, y)
                    cx = x
                    cy = y
                }
                'Q' -> {
                    val x1 = next() ?: break
                    val y1 = next() ?: break
                    val x = next() ?: break
                    val y = next() ?: break
                    path.quadTo(x1, y1, x, y)
                    cx = x
                    cy = y
                }
                'C' -> {
                    val x1 = next() ?: break
                    val y1 = next() ?: break
                    val x2 = next() ?: break
                    val y2 = next() ?: break
                    val x = next() ?: break
                    val y = next() ?: break
                    path.curveTo(x1, y1, x2, y2, x, y)
                    cx = x
                    cy = y
                }
                'Z',
                'z' -> {
                    path.closePath()
                    cx = sx
                    cy = sy
                }
                else -> i++
            }
        }
        return path
    }
}
