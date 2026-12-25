package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonBiomeBlendZone
import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonGeoBiomeAtlas
import co.fallsoft.vipi.horizon.HorizonPackBuilding
import co.fallsoft.vipi.horizon.HorizonPackGradient
import co.fallsoft.vipi.horizon.HorizonPackPrimitive
import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonTimezonePanorama
import co.fallsoft.vipi.horizon.HorizonTimezoneStop
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.Paint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **Horizon v5.1 Studio Craft Proof Renderer** — Alto's Odyssey × Monument Valley × Studio Ghibli
 * lineless polygonal illustration:
 * - ZERO uniform rectangular brick grids!
 * - Faceted 2-plane sunlit-left / cool-plum-shaded-right mountains, dunes, mesas & skylines!
 * - Iconic real-world skyline & landscape details: Empire State/Chrysler Art-Deco crowns,
 *   Williamsburg Bridge & East River, Prospect Park multi-lobed trees, Lauterbrunnen alpine stream
 *   & timber footbridge, Marrakech shimmering turquoise oasis pool & amphorae, Kyoto raked gravel +
 *   tobi-ishi stepping stones + cherry petals, Sydney timber pier + rippled vertical reflections,
 *   Vermont split-rail dirt track + hay bales + autumn maples, Bali elevated bamboo boardwalk over
 *   dark lotus water terrace with lily pads, blossoms & lantern reflections!
 */
class HorizonV51CraftProofRenderer {
    private val outputDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
    private val atlas by lazy { HorizonGeoBiomeAtlas.WORLD_ATLAS_V1 }
    private val pack by lazy { HorizonBuildingPackCodec.BUILDINGS_PACK_V1 }

    @Test
    fun renderV51CraftProofs() {
        if (!outputDir.exists()) return
        val nycFile = File(outputDir, "horizon_v51_nyc_hierarchy_craft_proof.png")
        val worldFile = File(outputDir, "horizon_v51_blended_flattened_world_craft_proof.png")

        renderNycCraftSheet(nycFile)
        renderBlendedWorldCraftSheet(worldFile)

        assertTrue(nycFile.isFile && nycFile.length() > 140_000L)
        assertTrue(worldFile.isFile && worldFile.length() > 220_000L)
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

    // ==================== SHEET 1: NYC HIERARCHY CRAFT ====================

    private fun renderNycCraftSheet(outFile: File) {
        val w = 2280
        val h = 1580
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 46)
        g.drawString("New York City — Neighborhood Craft & Atmosphere", 64, 74)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "221 global places in 11.9 KiB gzip  ·  distinct skylines, bridges, canopies & organic streets (zero brick grids)",
            64,
            104,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 124, w - 128, 1)

        val stripH = 426.0
        val gap = 36.0
        val y0 = 152.0
        val sw = (w - 128).toDouble()
        drawMidtownStrip(g, 64.0, y0, sw, stripH)
        drawWilliamsburgStrip(g, 64.0, y0 + stripH + gap, sw, stripH)
        drawParkSlopeStrip(g, 64.0, y0 + (stripH + gap) * 2, sw, stripH)
        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawMidtownStrip(g: Graphics2D, x: Double, y: Double, w: Double, h: Double) {
        val artH = h - 42.0
        val gy = y + artH * 0.76
        val cg = g.create() as Graphics2D
        try {
            cg.clip(RoundRectangle2D.Double(x, y, w, artH, 18.0, 18.0))
            fillSky(cg, x, y, w, artH, Color(0x282144), Color(0x7A5476), Color(0xE89B7E))
            drawMoonCrescent(cg, x + w * 0.86, y + 66, 18.0)
            // 3-plane Art Deco Midtown skyline with Empire State & Chrysler stepped crowns!
            drawManhattanArtDecoSkyline(cg, x, x + w, gy, isNight = true, misty = true)
            // Rain-kissed charcoal avenue with vertical shimmering amber/teal reflections +
            // crosswalk + streetcar rails!
            paintRainBoulevard(cg, x, gy, w, y + artH - gy)
            // 2-layer dense Midtown buildings
            listOf(
                    "modern_office_tower" to 0.10,
                    "modern_office_tower" to 0.34,
                    "university_hall" to 0.65,
                    "modern_office_tower" to 0.88,
                )
                .forEach { (id, fx) ->
                    pack.byId(id)?.let { drawPack(cg, it, x + w * fx, gy - 16, 250.0, 0.92f) }
                }
            listOf(
                    "community_hospital" to 0.22,
                    "tech_research_lab" to 0.48,
                    "night_diner" to 0.74,
                    "cozy_cinema" to 0.92,
                )
                .forEach { (id, fx) ->
                    pack.byId(id)?.let { drawPack(cg, it, x + w * fx, gy + 2, 206.0, 0.95f) }
                }
            listOf(0.14, 0.38, 0.62, 0.84).forEach {
                drawGlobeLamp(cg, x + w * it, gy + 4, 78.0, true)
            }
            drawFriend(
                cg,
                "raven",
                "listening_music",
                x + w * 0.29,
                gy + 18,
                76.0,
                true,
                0,
                HorizonSkyPhase.TWILIGHT,
                true,
            )
            drawFriend(
                cg,
                "tuxedo_cat",
                "walking_stroll",
                x + w * 0.56,
                gy + 18,
                76.0,
                false,
                200,
                HorizonSkyPhase.TWILIGHT,
                true,
            )
            drawFriend(
                cg,
                "shiba_inu",
                "wave_hi",
                x + w * 0.80,
                gy + 18,
                74.0,
                true,
                120,
                HorizonSkyPhase.TWILIGHT,
                true,
            )
        } finally {
            cg.dispose()
        }
        drawStripCaption(
            g,
            x,
            y + artH,
            "New York City  ·  Manhattan  ·  Midtown",
            "Art-Deco spires  ·  rain-slick boulevard  ·  density 1.00",
        )
    }

    private fun drawWilliamsburgStrip(g: Graphics2D, x: Double, y: Double, w: Double, h: Double) {
        val artH = h - 42.0
        val gy = y + artH * 0.76
        val cg = g.create() as Graphics2D
        try {
            cg.clip(RoundRectangle2D.Double(x, y, w, artH, 18.0, 18.0))
            fillSky(cg, x, y, w, artH, Color(0x463960), Color(0xAE6F7A), Color(0xF6BE8E))
            drawSun(cg, x + w * 0.08, y + 66, 22.0, Color(0xFFEFC2))
            // Distant glowing Manhattan spires across the shimmering East River!
            drawManhattanArtDecoSkyline(
                cg,
                x + w * 0.06,
                x + w * 0.62,
                gy - 36,
                isNight = false,
                misty = true,
            )
            // East River shimmering horizon strip + Williamsburg Suspension Bridge!
            val riverY = gy - 42
            cg.paint =
                LinearGradientPaint(
                    0f,
                    riverY.toFloat(),
                    0f,
                    gy.toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0x526D8A), Color(0x364A66)),
                )
            cg.fillRect(x.toInt(), riverY.toInt(), w.toInt(), 44)
            cg.color = Color(255, 224, 168, 120)
            for (i in 0..14) cg.fillRect(
                (x + ((i * 157 + 22) % 940) / 1000.0 * w).toInt(),
                (riverY + 6 + (i % 4) * 8).toInt(),
                42 + (i % 3) * 20,
                2,
            )
            drawWilliamsburgBridge(cg, x + w * 0.10, x + w * 0.72, gy - 6)
            // Subtle distant brick loft anchoring the iconic rooftop wooden water tower!
            cg.color = Color(0x4E3F54)
            cg.fillRect((x + w * 0.785).toInt(), (gy - 102).toInt(), (w * 0.052).toInt(), 102)
            drawWaterTower(cg, x + w * 0.81, gy - 156)
            // Organic irregular cobblestone lane + dappled shadows + lush sidewalk trees
            paintIrregularCobbles(
                cg,
                x,
                gy,
                w,
                y + artH - gy,
                Color(0x987466),
                Color(0x74564C),
                warmReflection = true,
            )
            drawOrganicTree(
                cg,
                x + w * 0.04,
                gy + 4,
                86.0,
                Color(0x3E5C48),
                Color(0x648E5E),
                Color(0x9EC284),
            )
            drawOrganicTree(
                cg,
                x + w * 0.96,
                gy + 4,
                84.0,
                Color(0x3E5C48),
                Color(0x648E5E),
                Color(0x9EC284),
            )
            listOf(
                    "creative_tech_studio" to 0.16,
                    "vinyl_record_store" to 0.36,
                    "artisan_pottery_studio" to 0.54,
                    "bicycle_workshop" to 0.72,
                    "night_diner" to 0.88,
                )
                .forEach { (id, fx) ->
                    pack.byId(id)?.let { drawPack(cg, it, x + w * fx, gy + 2, 222.0, 0.72f) }
                }
            drawFriend(
                cg,
                "red_fox",
                "sip_coffee",
                x + w * 0.26,
                gy + 18,
                76.0,
                true,
                0,
                HorizonSkyPhase.GOLDEN_HOUR,
            )
            drawFriend(
                cg,
                "alpaca",
                "idle_alive",
                x + w * 0.46,
                gy + 18,
                78.0,
                false,
                160,
                HorizonSkyPhase.GOLDEN_HOUR,
            )
            drawFriend(
                cg,
                "corgi",
                "walking_stroll",
                x + w * 0.65,
                gy + 18,
                72.0,
                true,
                300,
                HorizonSkyPhase.GOLDEN_HOUR,
            )
        } finally {
            cg.dispose()
        }
        drawStripCaption(
            g,
            x,
            y + artH,
            "New York City  ·  Brooklyn  ·  Williamsburg",
            "Williamsburg Bridge  ·  East River  ·  water tower  ·  irregular cobbles",
        )
    }

    private fun drawParkSlopeStrip(g: Graphics2D, x: Double, y: Double, w: Double, h: Double) {
        val artH = h - 42.0
        val gy = y + artH * 0.76
        val cg = g.create() as Graphics2D
        try {
            cg.clip(RoundRectangle2D.Double(x, y, w, artH, 18.0, 18.0))
            fillSky(cg, x, y, w, artH, Color(0x64688E), Color(0xD49480), Color(0xFAD6A8))
            // Lush Prospect Park rolling autumn canopy layers!
            cg.color = Color(0x5B7658)
            cg.fill(
                Path2D.Double().apply {
                    moveTo(x, gy)
                    curveTo(x + w * 0.28, gy - 96, x + w * 0.66, gy - 26, x + w, gy - 82)
                    lineTo(x + w, gy)
                    closePath()
                }
            )
            listOf(
                    Triple(0.06, 134.0, Triple(Color(0x6B4834), Color(0xC27846), Color(0xEBB262))),
                    Triple(0.28, 126.0, Triple(Color(0x3D5840), Color(0x648E58), Color(0x9EC07C))),
                    Triple(0.50, 142.0, Triple(Color(0x7C403A), Color(0xC8684A), Color(0xF0A464))),
                    Triple(0.72, 124.0, Triple(Color(0x3D5840), Color(0x608A58), Color(0xA4C482))),
                    Triple(0.94, 132.0, Triple(Color(0x6C4E32), Color(0xD29248), Color(0xF4CA74))),
                )
                .forEach { (fx, th, cols) ->
                    drawOrganicTree(cg, x + w * fx, gy + 2, th, cols.first, cols.second, cols.third)
                }
            // Limestone flagstone sidewalk + dappled cast leaf shadows + green lawn strip
            paintFlagstoneWalk(cg, x, gy, w, y + artH - gy)
            listOf(
                    "brooklyn_brownstone_stoop" to 0.16,
                    "neighborhood_school" to 0.39,
                    "corner_bookshop" to 0.62,
                    "flower_florist" to 0.84,
                )
                .forEach { (id, fx) ->
                    pack.byId(id)?.let { drawPack(cg, it, x + w * fx, gy + 2, 232.0, 0.44f) }
                }
            listOf(0.27, 0.51, 0.74).forEach { drawGlobeLamp(cg, x + w * it, gy + 4, 72.0, false) }
            drawFriend(
                cg,
                "barn_owl",
                "reading_book",
                x + w * 0.28,
                gy + 18,
                76.0,
                true,
                0,
                HorizonSkyPhase.GOLDEN_HOUR,
            )
            drawFriend(
                cg,
                "red_panda",
                "sip_coffee",
                x + w * 0.53,
                gy + 18,
                76.0,
                false,
                200,
                HorizonSkyPhase.GOLDEN_HOUR,
            )
            drawFriend(
                cg,
                "cottontail_rabbit",
                "walking_stroll",
                x + w * 0.76,
                gy + 18,
                74.0,
                true,
                300,
                HorizonSkyPhase.GOLDEN_HOUR,
            )
        } finally {
            cg.dispose()
        }
        drawStripCaption(
            g,
            x,
            y + artH,
            "New York City  ·  Brooklyn  ·  Park Slope",
            "Prospect Park autumn canopy  ·  limestone flagstones  ·  leaf shadows",
        )
    }

    // ==================== SHEET 2: BLENDED FLATTENED WORLD CRAFT ====================

    private fun renderBlendedWorldCraftSheet(outFile: File) {
        val w = 2560
        val h = 1560
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 46)
        g.drawString("Flattened World — Organic Biomes, Reflections & Light", 64, 72)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "64 buildings + 221 global places (56.2 KiB gzip)  ·  zero brick grids  ·  faceted peaks, dunes, bridges & water reflections",
            64,
            102,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 122, w - 128, 1)

        // Panorama A: Williamsburg (20:40) -> Lauterbrunnen (02:40) -> Marrakech (01:40) -> Kyoto
        // Gion (09:40) -> Sydney Manly (10:40)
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
                Triple("red_fox", 0.12, "sip_coffee"),
                Triple("alpaca", 0.30, "idle_alive"),
                Triple("fennec_fox", 0.50, "walking_stroll"),
                Triple("t_rex", 0.70, "wave_hi"),
                Triple("sea_turtle", 0.89, "walking_stroll"),
            )
        drawCraftPanoramaA(g, zonesA, friendsA, 40, 56.0, 150.0, (w - 112).toDouble(), 590.0)

        // Panorama B: Vermont Stowe (17:30) -> Lisbon Alfama (22:30) -> Tokyo Shibuya (06:30) ->
        // Bali Ubud (05:30)
        val zonesB =
            listOf(
                HorizonBiomeBlendZone(0.13f, atlas.resolveById("us/vermont/stowe")!!),
                HorizonBiomeBlendZone(0.38f, atlas.resolveById("pt/lisbon/alfama")!!),
                HorizonBiomeBlendZone(0.63f, atlas.resolveById("jp/tokyo/shibuya")!!),
                HorizonBiomeBlendZone(0.87f, atlas.resolveById("id/bali/ubud")!!),
            )
        val friendsB =
            listOf(
                Triple("highland_cow", 0.14, "idle_alive"),
                Triple("barn_owl", 0.39, "stargaze"),
                Triple("octopus", 0.63, "listening_music"),
                Triple("koala", 0.86, "wave_hi"),
            )
        drawCraftPanoramaB(g, zonesB, friendsB, 1290, 56.0, 840.0, (w - 112).toDouble(), 590.0)
        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawCraftPanoramaA(
        g: Graphics2D,
        zones: List<HorizonBiomeBlendZone>,
        friends: List<Triple<String, Double, String>>,
        utc: Int,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
    ) {
        val stops = zones.map { HorizonTimezoneStop(it.xFrac, it.utcOffsetMinutes, it.place.name) }
        val gy = y + artH * 0.76
        val cg = g.create() as Graphics2D
        try {
            cg.clip(RoundRectangle2D.Double(x, y, w, artH, 22.0, 22.0))
            paintContinuousSkyAndStars(
                cg,
                x,
                y,
                w,
                artH,
                utc,
                stops,
                moonFrac = 0.31,
                sunFrac = 0.80,
            )
            // --- DISTINCT LAYERED BACKGROUNDS WITH 2-PLANE FACETING & MIST ---
            // Williamsburg: East River + Williamsburg Bridge + distant spires
            drawManhattanArtDecoSkyline(cg, x, x + w * 0.22, gy - 26, isNight = true, misty = true)
            drawWilliamsburgBridge(cg, x + w * 0.01, x + w * 0.20, gy - 4)
            // Lauterbrunnen: Faceted 2-plane snow-capped Alps + misty spruce ridge
            drawFacetedPeak(
                cg,
                x + w * 0.26,
                gy,
                240.0,
                220.0,
                Color(0x6D82A8),
                Color(0x364062),
                snowCap = true,
            )
            drawFacetedPeak(
                cg,
                x + w * 0.35,
                gy,
                220.0,
                185.0,
                Color(0x5E7298),
                Color(0x2D3554),
                snowCap = true,
            )
            drawSpruceRidge(cg, x + w * 0.19, x + w * 0.41, gy + 2, 16, Color(0x22363A))
            // Marrakech: Faceted terracotta sand dunes & sandstone mesa
            drawFacetedMesa(cg, x + w * 0.47, gy, 180.0, 126.0, Color(0x8E5654), Color(0x563242))
            drawDuneWave(cg, x + w * 0.38, x + w * 0.63, gy, 92.0, Color(0xB8745E), Color(0x78444A))
            // Kyoto Gion: Mt. Fuji faceted snow cone + soft cedar ridge + cherry blossom clouds!
            drawFacetedPeak(
                cg,
                x + w * 0.70,
                gy,
                320.0,
                210.0,
                Color(0x7892BC),
                Color(0x485886),
                snowCap = true,
                flatTop = true,
            )
            drawOrganicTree(
                cg,
                x + w * 0.62,
                gy + 4,
                114.0,
                Color(0xB26E84),
                Color(0xE8A6BA),
                Color(0xFDE0E8),
            )
            drawOrganicTree(
                cg,
                x + w * 0.78,
                gy + 4,
                102.0,
                Color(0xB26E84),
                Color(0xE8A6BA),
                Color(0xFDE0E8),
            )
            // Sydney Manly: Open ocean horizon + distant sailboat + headland!
            cg.paint =
                LinearGradientPaint(
                    0f,
                    (gy - 66).toFloat(),
                    0f,
                    gy.toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(0x5AA0BE), Color(0x367290)),
                )
            cg.fillRect((x + w * 0.78).toInt(), (gy - 66).toInt(), (w * 0.24).toInt(), 68)
            cg.color = Color(0xFAF6EC)
            cg.fill(
                polyPath(
                    listOf(
                        x + w * 0.85 to gy - 26,
                        x + w * 0.85 + 16 to gy - 26,
                        x + w * 0.85 + 4 to gy - 58,
                    )
                )
            )
            // Soft atmospheric mist ribbon uniting all 5 worlds!
            paintMistBand(cg, x, w, gy - 72, 82.0, 48)
            // Soft overlapping S-curve biome terrain ramps (ZERO hard vertical 90-degree cuts!)
            val gh = y + artH - gy
            paintIrregularCobbles(
                cg,
                x,
                gy,
                w * 0.25,
                gh,
                Color(0x6E5456),
                Color(0x483640),
                warmReflection = true,
            )
            paintAlpineMeadowStream(cg, x + w * 0.18, gy, w * 0.25, gh)
            paintDesertOasisGround(cg, x + w * 0.37, gy, w * 0.26, gh)
            paintTobiIshiGarden(cg, x + w * 0.57, gy, w * 0.25, gh)
            paintTimberPierWithWater(cg, x + w * 0.78, gy, w * 0.24, gh)
            // Organic cosine-feathered edge transitions blending neighboring terrain planes
            // smoothly
            paintFeatheredSeam(cg, x + w * 0.20, gy, gh, Color(0x6E5456), Color(0x5E7E58))
            paintFeatheredSeam(cg, x + w * 0.40, gy, gh, Color(0x5E7E58), Color(0xDCAA78))
            paintFeatheredSeam(cg, x + w * 0.60, gy, gh, Color(0xDCAA78), Color(0xA6A096))
            paintFeatheredSeam(cg, x + w * 0.80, gy, gh, Color(0xA6A096), Color(0x3D809E))
            // Biome environmental props (palms, amphorae, cherry petals, fireflies)
            drawDatePalm(cg, x + w * 0.43, gy + 16, 126.0, "#467048")
            drawDatePalm(cg, x + w * 0.57, gy + 16, 118.0, "#467048")
            // Buildings lit by EXACT local solar glow!
            val placements =
                listOf(
                    Triple("creative_tech_studio", 0.06, 188.0),
                    Triple("vinyl_record_store", 0.14, 184.0),
                    Triple("swiss_alpine_chalet", 0.26, 194.0),
                    Triple("village_church", 0.35, 188.0),
                    Triple("marrakech_souk_arch", 0.46, 188.0),
                    Triple("neighborhood_mosque", 0.55, 194.0),
                    Triple("kyoto_machiya_teahouse", 0.66, 194.0),
                    Triple("eastern_temple", 0.75, 196.0),
                    Triple("nordic_fjord_boathouse", 0.85, 190.0),
                    Triple("harbor_warehouse", 0.94, 194.0),
                )
            for ((bid, fx, bw) in placements) {
                val sample = HorizonTimezonePanorama.sampleSkyColumn(fx.toFloat(), utc, stops)
                pack.byId(bid)?.let { drawPack(cg, it, x + w * fx, gy + 2, bw, sample.nightGlow) }
            }
            friends.forEachIndexed { i, (sp, fx, clip) ->
                val sample = HorizonTimezonePanorama.sampleSkyColumn(fx.toFloat(), utc, stops)
                val pal =
                    if (sample.nightGlow > 0.65f)
                        HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.TWILIGHT)
                    else HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.DAWN)
                HorizonV3MirrorComposite.drawMirrorPromenadeFriend(
                    cg,
                    sp,
                    clip,
                    x + w * fx,
                    gy + 18,
                    86.0,
                    i % 2 == 0,
                    i * 240L,
                    null,
                    pal,
                    sample.nightGlow > 0.75f,
                )
            }
        } finally {
            cg.dispose()
        }
        drawPanoramaAxis(g, zones, utc, x, y + artH, w)
    }

    private fun drawCraftPanoramaB(
        g: Graphics2D,
        zones: List<HorizonBiomeBlendZone>,
        friends: List<Triple<String, Double, String>>,
        utc: Int,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
    ) {
        val stops = zones.map { HorizonTimezoneStop(it.xFrac, it.utcOffsetMinutes, it.place.name) }
        val gy = y + artH * 0.76
        val cg = g.create() as Graphics2D
        try {
            cg.clip(RoundRectangle2D.Double(x, y, w, artH, 22.0, 22.0))
            paintContinuousSkyAndStars(
                cg,
                x,
                y,
                w,
                artH,
                utc,
                stops,
                moonFrac = 0.39,
                sunFrac = 0.13,
            )
            // Vermont: Rolling patchwork autumn hills + faceted Green Mountains + autumn maples
            drawFacetedPeak(
                cg,
                x + w * 0.12,
                gy,
                340.0,
                170.0,
                Color(0x9CB2C0),
                Color(0x6C8298),
                snowCap = true,
            )
            drawOrganicTree(
                cg,
                x + w * 0.04,
                gy + 2,
                118.0,
                Color(0x7A3A28),
                Color(0xC85E38),
                Color(0xF0A652),
            )
            drawOrganicTree(
                cg,
                x + w * 0.22,
                gy + 2,
                108.0,
                Color(0x7C4C28),
                Color(0xD28A38),
                Color(0xF6C868),
            )
            // Lisbon Alfama: Terracotta tiled medieval hillside + glowing warm attic windows!
            for (i in 0..5) {
                val bx = x + w * (0.27 + i * 0.036)
                val bh = 74.0 + (i % 3) * 28
                cg.color = Color(if (i % 2 == 0) 0x6A4656 else 0x503648)
                cg.fill(
                    polyPath(
                        listOf(
                            bx to gy,
                            bx to gy - bh,
                            bx + 44 to gy - bh - 26,
                            bx + 88 to gy - bh,
                            bx + 88 to gy,
                        )
                    )
                )
                cg.color = Color(255, 224, 148, 145)
                cg.fillRect((bx + 36).toInt(), (gy - bh - 6).toInt(), 10, 12)
            }
            // Tokyo Shibuya: Art Deco twilight skyline towers!
            drawManhattanArtDecoSkyline(
                cg,
                x + w * 0.49,
                x + w * 0.77,
                gy,
                isNight = true,
                misty = true,
            )
            // Bali Ubud: Multi-ridge emerald volcanic peaks + lush tropical canopy & palms
            drawFacetedPeak(
                cg,
                x + w * 0.80,
                gy,
                320.0,
                170.0,
                Color(0x5E9A80),
                Color(0x366654),
                snowCap = false,
            )
            drawFacetedPeak(
                cg,
                x + w * 0.90,
                gy,
                390.0,
                232.0,
                Color(0x46886C),
                Color(0x234A3E),
                snowCap = false,
            )
            drawOrganicTree(
                cg,
                x + w * 0.79,
                gy + 4,
                124.0,
                Color(0x1C4236),
                Color(0x366C4E),
                Color(0x6CA46E),
            )
            drawDatePalm(cg, x + w * 0.94, gy + 10, 148.0, "#386844")
            paintMistBand(cg, x, w, gy - 68, 78.0, 44)
            // --- DISTINCT ORGANIC BIOME GROUND PLANES WITH FEATHERED SEAMS (ZERO BRICK GRID!) ---
            val gh = y + artH - gy
            paintCountryDirtMedian(cg, x, gy, w * 0.28, gh)
            paintIrregularCobbles(
                cg,
                x + w * 0.23,
                gy,
                w * 0.29,
                gh,
                Color(0x886E66),
                Color(0x5E4A4A),
                warmReflection = true,
            )
            paintRainBoulevard(cg, x + w * 0.48, gy, w * 0.29, gh)
            paintBambooLotusTerrace(cg, x + w * 0.74, gy, w * 0.28, gh)
            paintFeatheredSeam(cg, x + w * 0.25, gy, gh, Color(0x6E8E58), Color(0x886E66))
            paintFeatheredSeam(cg, x + w * 0.50, gy, gh, Color(0x886E66), Color(0x2E2A40))
            paintFeatheredSeam(cg, x + w * 0.75, gy, gh, Color(0x2E2A40), Color(0x1E4036))
            val placements =
                listOf(
                    Triple("farmhouse_barn", 0.08, 214.0),
                    Triple("village_church", 0.19, 194.0),
                    Triple("lisbon_azulejo_townhouse", 0.32, 196.0),
                    Triple("neighborhood_bakery", 0.44, 192.0),
                    Triple("modern_office_tower", 0.57, 210.0),
                    Triple("creative_tech_studio", 0.69, 196.0),
                    Triple("hindu_mandir", 0.82, 198.0),
                    Triple("community_dojo", 0.92, 198.0),
                )
            for ((bid, fx, bw) in placements) {
                val sample = HorizonTimezonePanorama.sampleSkyColumn(fx.toFloat(), utc, stops)
                pack.byId(bid)?.let { drawPack(cg, it, x + w * fx, gy + 2, bw, sample.nightGlow) }
            }
            friends.forEachIndexed { i, (sp, fx, clip) ->
                val sample = HorizonTimezonePanorama.sampleSkyColumn(fx.toFloat(), utc, stops)
                val pal =
                    if (sample.nightGlow > 0.65f)
                        HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.TWILIGHT)
                    else HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.GOLDEN_HOUR)
                HorizonV3MirrorComposite.drawMirrorPromenadeFriend(
                    cg,
                    sp,
                    clip,
                    x + w * fx,
                    gy + 18,
                    86.0,
                    i % 2 == 0,
                    i * 240L,
                    null,
                    pal,
                    sample.nightGlow > 0.7f,
                )
            }
        } finally {
            cg.dispose()
        }
        drawPanoramaAxis(g, zones, utc, x, y + artH, w)
    }

    // ==================== MODERN VECTOR TERRAIN PAINTERS (ZERO BRICK GRIDS!) ====================

    private fun paintRainBoulevard(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                0f,
                gy.toFloat(),
                0f,
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0x2E2A40), Color(0x1B1828)),
            )
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, h.toInt() + 2)
        // Soft vertical rain-slick amber/teal reflections!
        for (i in 0..16) {
            val rx = x + ((i * 157 + 29) % 960) / 1000.0 * w
            val rw = 14.0 + (i % 4) * 10
            val col = if (i % 3 == 0) Color(120, 212, 224, 34) else Color(255, 206, 128, 42)
            g.paint =
                LinearGradientPaint(
                    0f,
                    gy.toFloat(),
                    0f,
                    (gy + h * 0.78).toFloat(),
                    floatArrayOf(0f, 1f),
                    arrayOf(col, Color(col.red, col.green, col.blue, 0)),
                )
            g.fillRect(rx.toInt(), (gy + 2).toInt(), rw.toInt(), (h * 0.78).toInt())
        }
        // Gleaming dual streetcar rails + perspective crosswalk bars
        g.color = Color(210, 226, 246, 130)
        g.fillRect(x.toInt(), (gy + h * 0.56).toInt(), w.toInt(), 2)
        g.fillRect(x.toInt(), (gy + h * 0.66).toInt(), w.toInt(), 2)
        g.color = Color(242, 238, 226, 128)
        for (s in 0..4) g.fillRect((x + w * 0.50 - 24).toInt(), (gy + 12 + s * 12).toInt(), 56, 6)
    }

    private fun paintIrregularCobbles(
        g: Graphics2D,
        x: Double,
        gy: Double,
        w: Double,
        h: Double,
        base: Color,
        shade: Color,
        warmReflection: Boolean,
    ) {
        g.paint =
            LinearGradientPaint(
                0f,
                gy.toFloat(),
                0f,
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(base, shade),
            )
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, h.toInt() + 2)
        // Subtle muted hand-laid irregular gouache flagstones (zero loud polka dots!)
        var row = 0
        var ry = gy + 4
        while (ry < gy + h - 4 && row < 5) {
            val rh = 9.0 + row * 4.5
            var cx = x + (row % 2) * 16.0
            var col = 0
            while (cx < x + w) {
                val sw = 24.0 + ((row * 17 + col * 31) % 30)
                val v = ((row * 13 + col * 7) % 5 - 2)
                g.color = if (v >= 0) Color(255, 246, 232, 16 + v * 7) else Color(48, 32, 36, 22)
                g.fill(RoundRectangle2D.Double(cx + 1.5, ry, sw - 3, rh - 1.5, 6.0, 6.0))
                cx += sw
                col++
            }
            ry += rh + 2
            row++
        }
        if (warmReflection) {
            for (fx in listOf(0.22, 0.54, 0.80)) {
                val rx = x + w * fx
                g.paint =
                    RadialGradientPaint(
                        rx.toFloat(),
                        (gy + 20).toFloat(),
                        66f,
                        floatArrayOf(0f, 1f),
                        arrayOf(Color(255, 212, 132, 68), Color(255, 212, 132, 0)),
                    )
                g.fill(Ellipse2D.Double(rx - 66, gy, 132.0, 56.0))
            }
        }
    }

    private fun paintFlagstoneWalk(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                0f,
                gy.toFloat(),
                0f,
                (gy + h).toFloat(),
                floatArrayOf(0f, 0.55f, 1f),
                arrayOf(Color(0xCFC2B0), Color(0xB8AA98), Color(0x5E7A4E)),
            )
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, h.toInt() + 2)
        // Soft dappled leaf shadows across the limestone sidewalk
        g.color = Color(62, 48, 52, 36)
        for (i in 0..8) g.fill(
            Ellipse2D.Double(x + w * (0.06 + i * 0.11), gy + 8 + (i % 3) * 10, 68.0, 18.0)
        )
    }

    private fun paintAlpineMeadowStream(
        g: Graphics2D,
        x: Double,
        gy: Double,
        w: Double,
        h: Double,
    ) {
        g.paint =
            LinearGradientPaint(
                0f,
                gy.toFloat(),
                0f,
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0x5E7E58), Color(0x405E44)),
            )
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, h.toInt() + 2)
        // Sparkling curved glacial-blue rushing stream + white-water foam curves
        g.color = Color(0x4FA0BC)
        g.fill(
            Path2D.Double().apply {
                moveTo(x + w * 0.36, gy)
                quadTo(x + w * 0.44, gy + h * 0.5, x + w * 0.24, gy + h)
                lineTo(x + w * 0.72, gy + h)
                quadTo(x + w * 0.62, gy + h * 0.45, x + w * 0.62, gy)
                closePath()
            }
        )
        g.color = Color(236, 248, 255, 165)
        for (i in 0..5) g.fill(
            Ellipse2D.Double(x + w * (0.40 + (i % 2) * 0.10), gy + 14 + i * 16, 36.0, 4.0)
        )
        // Timber footbridge spanning the stream
        g.color = Color(0x7D5636)
        g.fillRect((x + w * 0.30).toInt(), (gy - 2).toInt(), (w * 0.38).toInt(), 18)
        g.color = Color(0x543822)
        g.fillRect((x + w * 0.30).toInt(), (gy - 14).toInt(), (w * 0.38).toInt(), 3)
        // Irregular granite stepping boulders + edelweiss dots
        for ((bx, by, br) in listOf(Triple(0.14, 0.35, 14.0), Triple(0.82, 0.42, 16.0))) {
            g.color = Color(0x88847E)
            g.fill(Ellipse2D.Double(x + w * bx, gy + h * by, br * 2.1, br * 1.1))
        }
        g.color = Color(0xFAF6EC)
        for (i in 0..10) g.fill(
            Ellipse2D.Double(x + w * (0.06 + i * 0.085), gy + 44 + (i % 3) * 16, 4.5, 4.5)
        )
    }

    private fun paintDesertOasisGround(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                0f,
                gy.toFloat(),
                0f,
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0xDCAA78), Color(0xB87E56)),
            )
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, h.toInt() + 2)
        // Organic wind-rippled sand curves (zero bricks!)
        g.color = Color(255, 232, 196, 62)
        for (r in 0..3) {
            g.fill(
                Path2D.Double().apply {
                    moveTo(x, gy + 14 + r * 26)
                    quadTo(x + w * 0.5, gy + 2 + r * 26, x + w, gy + 18 + r * 26)
                    lineTo(x + w, gy + 22 + r * 26)
                    quadTo(x + w * 0.5, gy + 6 + r * 26, x, gy + 18 + r * 26)
                    closePath()
                }
            )
        }
        // Stone-rimmed shimmering turquoise oasis pool with minaret reflection!
        g.color = Color(0x46A0A6)
        g.fill(Ellipse2D.Double(x + w * 0.16, gy + 24, w * 0.68, h * 0.56))
        g.color = Color(255, 240, 200, 90)
        g.fill(Ellipse2D.Double(x + w * 0.34, gy + 44, 64.0, 5.0))
        g.fill(Ellipse2D.Double(x + w * 0.52, gy + 62, 42.0, 4.0))
        // Terracotta amphorae jars
        for (ux in listOf(0.10, 0.88)) {
            g.color = Color(0xB85E42)
            g.fill(Ellipse2D.Double(x + w * ux, gy + 26, 12.0, 16.0))
        }
    }

    private fun paintTobiIshiGarden(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                0f,
                gy.toFloat(),
                0f,
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0xA6A096), Color(0x7E786E)),
            )
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, h.toInt() + 2)
        // Mossy emerald verges + dark raked zen gravel lines
        g.color = Color(0x526E48)
        g.fill(Ellipse2D.Double(x + 8, gy + 8, w * 0.28, 32.0))
        g.fill(Ellipse2D.Double(x + w * 0.72, gy + 16, w * 0.26, 36.0))
        g.color = Color(255, 248, 236, 34)
        for (r in 0..5) g.fillRect(x.toInt(), (gy + 12 + r * 16).toInt(), w.toInt(), 2)
        // Organic curved stepping-stone tobi-ishi path
        for (i in 0..6) {
            val sx = x + w * (0.12 + i * 0.125)
            val sy = gy + 24 + sin(i * 1.1) * 14
            g.color = Color(0x6E6C68)
            g.fill(Ellipse2D.Double(sx, sy, 34.0 + (i % 2) * 8, 18.0))
            g.color = Color(0x9E9B92)
            g.fill(Ellipse2D.Double(sx + 3, sy + 2, 26.0, 11.0))
        }
        // Warm stone toro garden lantern at the mossy bank edge!
        val lx = x + w * 0.16
        val ly = gy + 2
        g.color = Color(0x88847C)
        g.fillRect((lx - 4).toInt(), (ly - 18).toInt(), 8, 18)
        g.color = Color(0xFFE89E)
        g.fillRect((lx - 3).toInt(), (ly - 24).toInt(), 6, 7)
        g.color = Color(0x6E6C64)
        g.fill(polyPath(listOf(lx - 9 to ly - 24, lx to ly - 32, lx + 9 to ly - 24)))
        // Fallen pink sakura cherry petals scattered naturally
        g.color = Color(0xF8C2D2)
        for (i in 0..22) g.fill(
            Ellipse2D.Double(
                x + ((i * 137 + 19) % 950) / 1000.0 * w,
                gy + 6 + ((i * 71) % 88),
                5.0,
                3.0,
            )
        )
    }

    private fun paintFeatheredSeam(
        g: Graphics2D,
        cx: Double,
        gy: Double,
        gh: Double,
        leftCol: Color,
        rightCol: Color,
    ) {
        val hw = 54.0
        g.paint =
            LinearGradientPaint(
                (cx - hw).toFloat(),
                0f,
                (cx + hw).toFloat(),
                0f,
                floatArrayOf(0f, 0.5f, 1f),
                arrayOf(
                    Color(leftCol.red, leftCol.green, leftCol.blue, 0),
                    Color(
                        (leftCol.red + rightCol.red) / 2,
                        (leftCol.green + rightCol.green) / 2,
                        (leftCol.blue + rightCol.blue) / 2,
                        175,
                    ),
                    Color(rightCol.red, rightCol.green, rightCol.blue, 0),
                ),
            )
        g.fillRect((cx - hw).toInt(), gy.toInt(), (hw * 2).toInt(), gh.toInt() + 2)
    }

    private fun paintTimberPierWithWater(
        g: Graphics2D,
        x: Double,
        gy: Double,
        w: Double,
        h: Double,
    ) {
        // Shimmering ocean water beneath pier with vivid upside-down vertical reflections!
        g.paint =
            LinearGradientPaint(
                0f,
                (gy + 18).toFloat(),
                0f,
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0x3D809E), Color(0x214C66)),
            )
        g.fillRect(x.toInt(), (gy + 18).toInt(), w.toInt() + 1, h.toInt() - 16)
        for ((fx, col) in
            listOf(0.28 to Color(214, 82, 66, 98), 0.68 to Color(118, 152, 180, 88))) {
            val rx = x + w * fx
            g.color = col
            for (r in 0..6) g.fillRect(
                (rx - 24 + (r % 2) * 8).toInt(),
                (gy + 26 + r * 12).toInt(),
                52,
                6,
            )
        }
        g.color = Color(255, 250, 232, 92)
        for (i in 0..10) g.fillRect(
            (x + ((i * 131 + 14) % 950) / 1000.0 * w).toInt(),
            (gy + 28 + (i % 5) * 14).toInt(),
            38,
            2,
        )
        // Timber pilings + weathered wood boardwalk planks
        for (i in 0..8) {
            g.color = Color(0x4C3426)
            g.fillRect((x + 18 + i * w * 0.11).toInt(), (gy + 18).toInt(), 10, 62)
        }
        g.color = Color(0xAC845B)
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, 20)
        g.color = Color(0x825E3C)
        for (i in 0..18) g.fillRect((x + i * 32).toInt(), gy.toInt(), 2, 20)
    }

    private fun paintCountryDirtMedian(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                0f,
                gy.toFloat(),
                0f,
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0x6E8E58), Color(0x526E44)),
            )
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, h.toInt() + 2)
        // Winding warm dirt wheel ruts with lush wildflower grass median
        g.color = Color(0xC9B084)
        g.fillRect(x.toInt(), (gy + 14).toInt(), w.toInt(), 18)
        g.fillRect(x.toInt(), (gy + 46).toInt(), w.toInt(), 20)
        // Golden rolled hay bales + split-rail fence posts
        for (hx in listOf(0.18, 0.72)) {
            g.color = Color(0xDFB44E)
            g.fill(Ellipse2D.Double(x + w * hx, gy - 6, 30.0, 22.0))
        }
        g.color = Color(0x846042)
        g.fillRect(x.toInt(), (gy - 14).toInt(), w.toInt(), 4)
        for (i in 0..6) g.fillRect((x + 18 + i * w * 0.15).toInt(), (gy - 22).toInt(), 6, 28)
        for (i in 0..16) {
            g.color = if (i % 2 == 0) Color(0xF8D4C2) else Color(0xF8E892)
            g.fill(
                Ellipse2D.Double(
                    x + ((i * 151 + 19) % 950) / 1000.0 * w,
                    gy + 36 + (i % 2) * 4,
                    5.5,
                    5.5,
                )
            )
        }
    }

    private fun paintBambooLotusTerrace(
        g: Graphics2D,
        x: Double,
        gy: Double,
        w: Double,
        h: Double,
    ) {
        g.paint =
            LinearGradientPaint(
                0f,
                gy.toFloat(),
                0f,
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0x1E4036), Color(0x122A24)),
            )
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, h.toInt() + 2)
        // Shimmering dark mirror lotus pond + emerald pads + pink blossoms + warm lantern
        // reflection!
        g.color = Color(0x2F665E)
        g.fill(Ellipse2D.Double(x + w * 0.08, gy + 26, w * 0.84, h * 0.60))
        for (lx in listOf(0.24, 0.50, 0.74)) {
            g.color = Color(0x3E7C50)
            g.fill(Ellipse2D.Double(x + w * lx - 14, gy + 44, 34.0, 14.0))
            g.color = Color(0xF6B8CC)
            g.fill(Ellipse2D.Double(x + w * lx - 2, gy + 40, 12.0, 8.0))
            g.color = Color(0xFFE898)
            g.fill(Ellipse2D.Double(x + w * lx + 2, gy + 42, 4.0, 3.0))
        }
        // Elevated woven bamboo/timber boardwalk edge + warm golden lantern reflections!
        g.color = Color(0x8C6640)
        g.fillRect(x.toInt(), gy.toInt(), w.toInt() + 1, 20)
        g.color = Color(0x64462A)
        for (i in 0..20) g.fillRect((x + i * 30).toInt(), gy.toInt(), 2, 20)
        for (rx in listOf(0.28, 0.72)) {
            val lx = x + w * rx
            g.paint =
                RadialGradientPaint(
                    lx.toFloat(),
                    (gy + 44).toFloat(),
                    44f,
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(255, 224, 138, 86), Color(255, 224, 138, 0)),
                )
            g.fill(Ellipse2D.Double(lx - 44, gy + 24, 88.0, 42.0))
        }
    }

    // ==================== FACETED ALTO/MONUMENT-VALLEY BACKDROP HELPERS ====================

    private fun drawManhattanArtDecoSkyline(
        g: Graphics2D,
        x0: Double,
        x1: Double,
        gy: Double,
        isNight: Boolean,
        misty: Boolean,
    ) {
        val w = (x1 - x0).coerceAtLeast(40.0)
        val farCol = if (isNight) Color(0x30284C) else Color(0x8A7898)
        val nearCol = if (isNight) Color(0x1E1A36) else Color(0x685C7E)
        // Far stepped towers
        val specs =
            listOf(
                0.08 to 140.0,
                0.22 to 188.0,
                0.36 to 232.0,
                0.52 to 198.0,
                0.68 to 248.0,
                0.84 to 176.0,
                0.94 to 148.0,
            )
        for ((idx, pair) in specs.withIndex()) {
            val (fx, th) = pair
            val cx = x0 + w * fx
            val bw = w * 0.08
            g.color = if (idx % 2 == 0) farCol else nearCol
            g.fillRect((cx - bw * 0.5).toInt(), (gy - th).toInt(), bw.toInt(), th.toInt())
            // Stepped Empire State / Chrysler Art Deco crown spire!
            if (idx == 2 || idx == 4) {
                g.fillRect(
                    (cx - bw * 0.30).toInt(),
                    (gy - th - 26).toInt(),
                    (bw * 0.60).toInt(),
                    26,
                )
                g.fillRect(
                    (cx - bw * 0.14).toInt(),
                    (gy - th - 46).toInt(),
                    (bw * 0.28).toInt(),
                    20,
                )
                g.fillRect((cx - 1.5).toInt(), (gy - th - 72).toInt(), 3, 26)
            }
            if (isNight) {
                g.color = Color(255, 224, 152, 130)
                for (wy in 0..6) for (wx in 0..2) {
                    if ((idx + wy * 3 + wx) % 3 == 0)
                        g.fillRect(
                            (cx - bw * 0.34 + wx * bw * 0.28).toInt(),
                            (gy - th + 16 + wy * 18).toInt(),
                            7,
                            9,
                        )
                }
            }
        }
        if (misty) paintMistBand(g, x0, w, gy - 68, 68.0, 42)
    }

    private fun drawWilliamsburgBridge(g: Graphics2D, x0: Double, x1: Double, gy: Double) {
        val t1 = x0 + (x1 - x0) * 0.24
        val t2 = x0 + (x1 - x0) * 0.76
        val th = 128.0
        g.color = Color(0x4C5266)
        for (tx in listOf(t1, t2)) {
            g.fillRect((tx - 6).toInt(), (gy - th).toInt(), 12, th.toInt())
            g.fillRect((tx - 10).toInt(), (gy - th + 12).toInt(), 20, 6)
            g.fillRect((tx - 10).toInt(), (gy - th + 48).toInt(), 20, 6)
        }
        g.stroke = BasicStroke(2.4f)
        g.color = Color(0x5E6478)
        g.draw(
            Path2D.Double().apply {
                moveTo(x0, gy - 40)
                quadTo((x0 + t1) * 0.5, gy - 72, t1, gy - th + 8)
                quadTo((t1 + t2) * 0.5, gy - 48, t2, gy - th + 8)
                quadTo((t2 + x1) * 0.5, gy - 72, x1, gy - 40)
            }
        )
        g.fillRect(x0.toInt(), (gy - 42).toInt(), (x1 - x0).toInt(), 5)
    }

    private fun drawWaterTower(g: Graphics2D, cx: Double, topY: Double) {
        g.color = Color(0x523E3E)
        g.fillRect((cx - 12).toInt(), (topY + 14).toInt(), 24, 22)
        g.fill(polyPath(listOf(cx - 14 to topY + 14, cx to topY, cx + 14 to topY + 14)))
        g.stroke = BasicStroke(2.0f)
        g.draw(Line2D.Double(cx - 10, topY + 36, cx - 14, topY + 58))
        g.draw(Line2D.Double(cx + 10, topY + 36, cx + 14, topY + 58))
    }

    private fun drawFacetedPeak(
        g: Graphics2D,
        cx: Double,
        gy: Double,
        baseW: Double,
        h: Double,
        litCol: Color,
        shCol: Color,
        snowCap: Boolean,
        flatTop: Boolean = false,
    ) {
        val topY = gy - h
        val topOff = if (flatTop) 18.0 else 0.0
        g.color = litCol
        g.fill(polyPath(listOf(cx - baseW * 0.5 to gy, cx - topOff to topY, cx to gy)))
        g.color = shCol
        g.fill(
            polyPath(
                listOf(cx - topOff to topY, cx + topOff to topY, cx + baseW * 0.5 to gy, cx to gy)
            )
        )
        if (snowCap) {
            g.color = Color(0xF8FAFC)
            g.fill(
                polyPath(
                    listOf(
                        cx - topOff to topY,
                        cx - baseW * 0.16 to topY + h * 0.30,
                        cx to topY + h * 0.22,
                    )
                )
            )
            g.color = Color(0xCDD8EA)
            g.fill(
                polyPath(
                    listOf(
                        cx - topOff to topY,
                        cx + topOff to topY,
                        cx + baseW * 0.16 to topY + h * 0.30,
                        cx to topY + h * 0.22,
                    )
                )
            )
        }
    }

    private fun drawFacetedMesa(
        g: Graphics2D,
        cx: Double,
        gy: Double,
        w: Double,
        h: Double,
        litCol: Color,
        shCol: Color,
    ) {
        g.color = litCol
        g.fill(
            polyPath(
                listOf(
                    cx - w * 0.5 to gy,
                    cx - w * 0.34 to gy - h,
                    cx + w * 0.10 to gy - h,
                    cx + w * 0.06 to gy,
                )
            )
        )
        g.color = shCol
        g.fill(
            polyPath(
                listOf(
                    cx + w * 0.10 to gy - h,
                    cx + w * 0.34 to gy - h,
                    cx + w * 0.5 to gy,
                    cx + w * 0.06 to gy,
                )
            )
        )
    }

    private fun drawDuneWave(
        g: Graphics2D,
        x0: Double,
        x1: Double,
        gy: Double,
        h: Double,
        litCol: Color,
        shCol: Color,
    ) {
        val mid = (x0 + x1) * 0.5
        g.color = litCol
        g.fill(
            Path2D.Double().apply {
                moveTo(x0, gy)
                quadTo(mid - 30, gy - h, mid + 20, gy - h * 0.82)
                lineTo(mid - 10, gy)
                closePath()
            }
        )
        g.color = shCol
        g.fill(
            Path2D.Double().apply {
                moveTo(mid + 20, gy - h * 0.82)
                quadTo(x1 - 40, gy - h * 0.32, x1, gy)
                lineTo(mid - 10, gy)
                closePath()
            }
        )
    }

    private fun drawSpruceRidge(
        g: Graphics2D,
        x0: Double,
        x1: Double,
        gy: Double,
        count: Int,
        col: Color,
    ) {
        val step = (x1 - x0) / count
        g.color = col
        for (i in 0..count) {
            val tx = x0 + i * step
            val th = 36.0 + (i % 4) * 14
            g.fill(polyPath(listOf(tx - 15 to gy, tx to gy - th * 0.65, tx + 15 to gy)))
            g.fill(
                polyPath(
                    listOf(tx - 11 to gy - th * 0.34, tx to gy - th, tx + 11 to gy - th * 0.34)
                )
            )
        }
    }

    private fun drawOrganicTree(
        g: Graphics2D,
        cx: Double,
        gy: Double,
        h: Double,
        deep: Color,
        mid: Color,
        lit: Color,
    ) {
        g.color = Color(0x5B4236)
        g.fillRect((cx - 4).toInt(), (gy - h * 0.45).toInt(), 8, (h * 0.45).toInt())
        val cy = gy - h * 0.62
        for ((dx, dy, r) in
            listOf(Triple(-22.0, 8.0, 24.0), Triple(20.0, 6.0, 22.0), Triple(0.0, -4.0, 28.0))) {
            g.color = deep
            g.fill(Ellipse2D.Double(cx + dx - r, cy + dy - r * 0.72 + 8, r * 2, r * 1.4))
            g.color = mid
            g.fill(Ellipse2D.Double(cx + dx - r * 0.92, cy + dy - r * 0.76, r * 1.84, r * 1.32))
        }
        g.color = lit
        g.fill(Ellipse2D.Double(cx - 24, cy - 26, 36.0, 24.0))
    }

    private fun drawDatePalm(g: Graphics2D, bx: Double, by: Double, h: Double, leafHex: String) {
        g.color = Color(0x886246)
        g.stroke = BasicStroke(6.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val topX = bx + 14
        val topY = by - h
        g.draw(
            Path2D.Double().apply {
                moveTo(bx, by)
                quadTo(bx - 10, by - h * 0.55, topX, topY)
            }
        )
        g.color = Color.decode(leafHex)
        for (ang in listOf(-2.5, -1.9, -1.2, -0.5, 0.15, 0.7)) {
            g.fill(
                Path2D.Double().apply {
                    moveTo(topX, topY)
                    quadTo(
                        topX + cos(ang) * 28,
                        topY + sin(ang) * 20 - 12,
                        topX + cos(ang) * 52,
                        topY + sin(ang) * 28 + 14,
                    )
                    quadTo(topX + cos(ang) * 22, topY + sin(ang) * 14 - 2, topX, topY)
                    closePath()
                }
            )
        }
    }

    private fun paintMistBand(
        g: Graphics2D,
        x: Double,
        w: Double,
        topY: Double,
        h: Double,
        alpha: Int,
    ) {
        g.paint =
            LinearGradientPaint(
                0f,
                topY.toFloat(),
                0f,
                (topY + h).toFloat(),
                floatArrayOf(0f, 0.5f, 1f),
                arrayOf(
                    Color(246, 238, 232, 0),
                    Color(246, 238, 232, alpha),
                    Color(246, 238, 232, 0),
                ),
            )
        g.fillRect(x.toInt(), topY.toInt(), w.toInt(), h.toInt())
    }

    private fun paintContinuousSkyAndStars(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
        utc: Int,
        stops: List<HorizonTimezoneStop>,
        moonFrac: Double,
        sunFrac: Double,
    ) {
        var sx = 0
        while (sx < w.toInt()) {
            val s = HorizonTimezonePanorama.sampleSkyColumn((sx + 2f) / w.toFloat(), utc, stops)
            g.paint =
                LinearGradientPaint(
                    0f,
                    y.toFloat(),
                    0f,
                    (y + artH).toFloat(),
                    floatArrayOf(0f, 0.52f, 0.84f, 1f),
                    arrayOf(
                        argb(s.zenithArgb),
                        argb(s.midArgb),
                        argb(s.horizonArgb),
                        argb(s.horizonArgb),
                    ),
                )
            g.fillRect((x + sx).toInt(), y.toInt(), 5, artH.toInt() + 1)
            sx += 4
        }
        for (i in 0 until 68) {
            val fx = ((i * 197 + 31) % 1000) / 1000.0
            val fy = ((i * 139 + 17) % 420) / 1000.0
            val col = HorizonTimezonePanorama.sampleSkyColumn(fx.toFloat(), utc, stops)
            if (col.nightGlow > 0.25f) {
                val a = ((col.nightGlow - 0.25f) / 0.75f * 225f).roundToInt().coerceIn(0, 255)
                g.color = Color(255, 246, 214, a)
                val r = if (i % 5 == 0) 3.0 else 1.7
                g.fill(Ellipse2D.Double(x + fx * w, y + fy * artH, r, r))
            }
        }
        drawMoonCrescent(g, x + w * moonFrac, y + artH * 0.16, 20.0)
        drawSun(g, x + w * sunFrac, y + artH * 0.19, 22.0, Color(0xFFF6D4))
    }

    private fun drawSun(g: Graphics2D, cx: Double, cy: Double, r: Double, core: Color) {
        val hr = (r * 5.2).toFloat()
        g.paint =
            RadialGradientPaint(
                cx.toFloat(),
                cy.toFloat(),
                hr,
                floatArrayOf(0f, 0.45f, 1f),
                arrayOf(
                    Color(core.red, core.green, core.blue, 165),
                    Color(core.red, core.green, core.blue, 42),
                    Color(core.red, core.green, core.blue, 0),
                ),
            )
        g.fill(Ellipse2D.Double(cx - hr, cy - hr, hr * 2.0, hr * 2.0))
        g.color = core
        g.fill(Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2))
    }

    private fun drawMoonCrescent(g: Graphics2D, cx: Double, cy: Double, r: Double) {
        val hr = (r * 4.2).toFloat()
        g.paint =
            RadialGradientPaint(
                cx.toFloat(),
                cy.toFloat(),
                hr,
                floatArrayOf(0f, 0.48f, 1f),
                arrayOf(
                    Color(255, 246, 214, 120),
                    Color(255, 246, 214, 30),
                    Color(255, 246, 214, 0),
                ),
            )
        g.fill(Ellipse2D.Double(cx - hr, cy - hr, hr * 2.0, hr * 2.0))
        val c = Area(Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2))
        c.subtract(Area(Ellipse2D.Double(cx - r * 0.35, cy - r * 1.25, r * 1.8, r * 1.8)))
        g.color = Color(0xFFF6DC)
        g.fill(c)
    }

    private fun drawGlobeLamp(g: Graphics2D, lx: Double, gy: Double, h: Double, isNight: Boolean) {
        val ly = gy - h
        g.color = if (isNight) Color(0x161224) else Color(0x463638)
        g.stroke = BasicStroke(3f)
        g.draw(Line2D.Double(lx, gy, lx, ly))
        g.paint =
            RadialGradientPaint(
                lx.toFloat(),
                ly.toFloat(),
                36f,
                floatArrayOf(0f, 1f),
                arrayOf(Color(255, 224, 152, if (isNight) 195 else 115), Color(255, 224, 152, 0)),
            )
        g.fill(Ellipse2D.Double(lx - 36, ly - 36, 72.0, 72.0))
        g.color = Color(0xFFF6D6)
        g.fill(Ellipse2D.Double(lx - 6, ly - 6, 12.0, 12.0))
    }

    private fun drawFriend(
        g: Graphics2D,
        sp: String,
        clip: String,
        cx: Double,
        fy: Double,
        h: Double,
        right: Boolean,
        tMs: Long,
        phase: HorizonSkyPhase,
        lantern: Boolean = false,
    ) {
        HorizonV3MirrorComposite.drawMirrorPromenadeFriend(
            g,
            sp,
            clip,
            cx,
            fy,
            h,
            right,
            tMs,
            null,
            HorizonV3ScenePainter.paletteFor(phase),
            lantern,
        )
    }

    private fun drawStripCaption(g: Graphics2D, x: Double, y: Double, crumb: String, meta: String) {
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 24)
        g.drawString(crumb, x.toInt() + 4, (y + 28).toInt())
        val cw = g.fontMetrics.stringWidth(crumb)
        g.color = Color(0x7B666B)
        g.font = Font("Lato", Font.PLAIN, 14)
        g.drawString(meta, x.toInt() + cw + 30, (y + 26).toInt())
    }

    private fun drawPanoramaAxis(
        g: Graphics2D,
        zones: List<HorizonBiomeBlendZone>,
        utc: Int,
        x: Double,
        y: Double,
        w: Double,
    ) {
        for (z in zones) {
            val sx = x + w * z.xFrac
            g.color = Color(0xC9BBAA)
            g.fillRect(sx.toInt(), (y + 6).toInt(), 1, 12)
            val lm = HorizonTimezonePanorama.localMinuteOfDay(utc, z.utcOffsetMinutes)
            val tStr = String.format("%02d:%02d", lm / 60, lm % 60)
            g.color = Color(0x312329)
            g.font = Font("Noto Serif Display", Font.PLAIN, 20)
            val label = z.place.breadcrumb.joinToString(" · ")
            val lw = g.fontMetrics.stringWidth(label)
            g.drawString(label, (sx - lw * 0.5).coerceIn(x, x + w - lw).toInt(), (y + 40).toInt())
            g.color = Color(0x7B666B)
            g.font = Font("Lato", Font.PLAIN, 14)
            val tw = g.fontMetrics.stringWidth(tStr)
            g.drawString(tStr, (sx - tw * 0.5).toInt(), (y + 60).toInt())
        }
    }

    private fun fillSky(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        c0: Color,
        c1: Color,
        c2: Color,
    ) {
        g.paint =
            LinearGradientPaint(
                0f,
                y.toFloat(),
                0f,
                (y + h).toFloat(),
                floatArrayOf(0f, 0.52f, 1f),
                arrayOf(c0, c1, c2),
            )
        g.fillRect(x.toInt(), y.toInt(), w.toInt() + 1, h.toInt() + 1)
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
