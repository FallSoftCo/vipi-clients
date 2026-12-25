package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonConnectorPackCodec
import co.fallsoft.vipi.horizon.HorizonPackBuilding
import co.fallsoft.vipi.horizon.HorizonPackConnector
import co.fallsoft.vipi.horizon.HorizonPackGradient
import co.fallsoft.vipi.horizon.HorizonPackPrimitive
import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonTimezonePanorama
import co.fallsoft.vipi.horizon.HorizonTimezoneStop
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.Paint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * **Horizon v5.2 Studio Proof Renderer** — renders ALL THREE high-DPI proofs:
 * 1. `horizon_v52_connectors_catalog_sheet.png` — 18 flagship crafted physical connectors
 *    (`connectors-pack-v1.json.gz`, 3×6 grid, Day + Twilight glow!).
 * 2. `horizon_v52_nyc_unmistakable_proof.png` — 5-layer unmistakable NYC Midtown, Williamsburg, and
 *    Park Slope close-ups (Empire/Chrysler/subway/taxi, Williamsburg Bridge/1WTC/East River/water
 *    towers, Grand Army Plaza/Prospect Park/Brownstone stoops!).
 * 3. `horizon_v52_connected_flattened_world_proof.png` — Panorama A & B with REAL physical crafted
 *    connectors joining EVERY terrain seam + unmistakable landmark backdrops + real `Mirror v4.4`
 *    characters!
 */
class HorizonV52ConnectorProofRenderer {
    private val outputDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
    private val connPack by lazy { HorizonConnectorPackCodec.CONNECTORS_PACK_V1 }
    private val bldgPack by lazy { HorizonBuildingPackCodec.BUILDINGS_PACK_V1 }

    @Test
    fun renderV52Proofs() {
        if (!outputDir.exists()) return
        val catalogFile = File(outputDir, "horizon_v52_connectors_catalog_sheet.png")
        val nycFile = File(outputDir, "horizon_v52_nyc_unmistakable_proof.png")
        val worldFile = File(outputDir, "horizon_v52_connected_flattened_world_proof.png")

        renderConnectorCatalog(catalogFile)
        renderNycUnmistakableSheet(nycFile)
        renderConnectedWorldSheet(worldFile)

        assertTrue(catalogFile.isFile && catalogFile.length() > 140_000L)
        assertTrue(nycFile.isFile && nycFile.length() > 220_000L)
        assertTrue(worldFile.isFile && worldFile.length() > 260_000L)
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

    // ==================== 1. CONNECTORS CATALOG SHEET (3x6) ====================
    private fun renderConnectorCatalog(outFile: File) {
        val w = 2280
        val h = 1960
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 46)
        g.drawString("Physical Biome Connectors — Day & Twilight", 64, 72)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "36 crafted unordered pairs (72 / 72 directed transitions mirrored)  ·  5.4 KiB gzip total (151.6 B/connector)",
            64,
            102,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 122, w - 128, 1)

        val heroIds =
            listOf(
                "irregular_cobbles__alpine_meadow_stream",
                "alpine_meadow_stream__desert_sand_oasis",
                "desert_sand_oasis__tobi_ishi_garden",
                "tobi_ishi_garden__timber_pier_water",
                "country_dirt_median__irregular_cobbles",
                "irregular_cobbles__rain_boulevard",
                "rain_boulevard__bamboo_lotus_terrace",
            )
        val remaining = connPack.connectors.map { it.id }.filter { it !in heroIds }
        val shown = (heroIds + remaining).take(18)

        val cols = 3
        val cellW = (w - 128 - 44) / 3.0
        val cellH = 278.0
        val gap = 22.0
        shown.forEachIndexed { idx, cid ->
            val col = idx % cols
            val row = idx / cols
            val cx = 64.0 + col * (cellW + gap)
            val cy = 148.0 + row * (cellH + gap)
            val conn = connPack.byId(cid)!!
            drawConnectorCell(g, cx, cy, cellW, cellH, conn)
        }
        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawConnectorCell(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        conn: HorizonPackConnector,
    ) {
        val artH = h - 46.0
        val halfW = w * 0.5
        // Left: Day sky | Right: Twilight sky
        val cg = g.create() as Graphics2D
        cg.clip(RoundRectangle2D.Double(x, y, w, artH, 14.0, 14.0))
        fillSky(cg, x, y, halfW, artH, Color(0x7CAEC8), Color(0xBFD8E4), Color(0xF6ECD8))
        fillSky(
            cg,
            x + halfW,
            y,
            halfW + 1,
            artH,
            Color(0x282144),
            Color(0x6D4E70),
            Color(0xE89B78),
        )
        // Draw connector full width across Day side & Twilight side scaled crisply
        drawConn(cg, conn, x + halfW * 0.5, y + artH * 0.62, halfW * 0.96, glow = 0.0f)
        drawConn(cg, conn, x + halfW * 1.5, y + artH * 0.62, halfW * 0.96, glow = 1.0f)
        cg.color = Color(255, 246, 228, 120)
        cg.fill(Rectangle2D.Double(x + halfW - 0.6, y, 1.2, artH))
        cg.dispose()

        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 19)
        g.drawString(conn.name, (x + 6).toInt(), (y + artH + 22).toInt())
        g.color = Color(0x7B666B)
        g.font = Font("Lato", Font.PLAIN, 12)
        g.drawString(
            "${conn.leftTerrain.replace('_', ' ')}  ↔  ${conn.rightTerrain.replace('_', ' ')}",
            (x + 6).toInt(),
            (y + artH + 39).toInt(),
        )
    }

    // ==================== 2. UNMISTAKABLE NYC 3-STRIP SHEET ====================
    private fun renderNycUnmistakableSheet(outFile: File) {
        val w = 2400
        val h = 1720
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 48)
        g.drawString("New York City — Midtown, Williamsburg & Park Slope", 64, 74)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "5-layer atmospheric parallax  ·  Empire State & Chrysler, Williamsburg Bridge & 1WTC, Grand Army Plaza & Brownstone stoops",
            64,
            106,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 126, w - 128, 1)

        val sw = (w - 128).toDouble()
        val sh = 468.0
        val gap = 36.0
        val y0 = 156.0
        // 1. Midtown
        drawNycHeroStrip(
            g,
            64.0,
            y0,
            sw,
            sh,
            "New York City · Manhattan · Midtown",
            "19:40  ·  Empire State, Chrysler, Broadway Marquee, Subway Green-Globe & Yellow Taxi",
            Color(0x261E42),
            Color(0x724C74),
            Color(0xE89B7E),
            isNight = true,
            mode = 0,
        )
        // 2. Williamsburg
        drawNycHeroStrip(
            g,
            64.0,
            y0 + sh + gap,
            sw,
            sh,
            "New York City · Brooklyn · Williamsburg",
            "18:35  ·  Williamsburg Bridge, 1WTC across the East River, Red-Brick Lofts & Water Towers",
            Color(0x383260),
            Color(0xBA727C),
            Color(0xF8BE8C),
            isNight = true,
            mode = 1,
        )
        // 3. Park Slope
        drawNycHeroStrip(
            g,
            64.0,
            y0 + (sh + gap) * 2,
            sw,
            sh,
            "New York City · Brooklyn · Park Slope",
            "16:20  ·  Grand Army Plaza Arch, Prospect Park Autumn Canopy & Terraced Brownstone Stoops",
            Color(0x6D94B8),
            Color(0xB8C6CE),
            Color(0xF6DEC0),
            isNight = false,
            mode = 2,
        )
        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawNycHeroStrip(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        title: String,
        meta: String,
        z: Color,
        m: Color,
        hz: Color,
        isNight: Boolean,
        mode: Int,
    ) {
        val artH = h - 46.0
        val gy = y + artH * 0.77
        val cg = g.create() as Graphics2D
        cg.clip(RoundRectangle2D.Double(x, y, w, artH, 18.0, 18.0))
        fillSky(cg, x, y, w, artH, z, m, hz)
        if (isNight) drawStars(cg, x, y, w, artH * 0.45, mode * 19 + 7)
        when (mode) {
            0 -> {
                HorizonV52NycAndLandmarksArt.drawMidtownManhattanBack(cg, x, x + w, gy, true)
                paintRainBoulevard(cg, x, gy, w, artH - (gy - y))
                HorizonV52NycAndLandmarksArt.drawMidtownStreetProps(cg, x, x + w, gy, true)
                drawFriend(
                    cg,
                    "red_fox",
                    "walk",
                    x + w * 0.36,
                    gy + 56,
                    118.0,
                    true,
                    180,
                    HorizonSkyPhase.TWILIGHT,
                )
                drawFriend(
                    cg,
                    "shiba_inu",
                    "walk",
                    x + w * 0.64,
                    gy + 58,
                    114.0,
                    false,
                    420,
                    HorizonSkyPhase.TWILIGHT,
                )
            }
            1 -> {
                HorizonV52NycAndLandmarksArt.drawWilliamsburgBrooklyn5Layer(cg, x, x + w, gy, true)
                paintOrganicCobbles(cg, x, gy, w, artH - (gy - y), Color(0x886458), Color(0x523C36))
                drawFriend(
                    cg,
                    "alpaca",
                    "walk",
                    x + w * 0.30,
                    gy + 52,
                    122.0,
                    true,
                    120,
                    HorizonSkyPhase.GOLDEN_HOUR,
                )
                drawFriend(
                    cg,
                    "tuxedo_cat",
                    "walk",
                    x + w * 0.72,
                    gy + 54,
                    110.0,
                    false,
                    360,
                    HorizonSkyPhase.GOLDEN_HOUR,
                )
            }
            else -> {
                HorizonV52NycAndLandmarksArt.drawParkSlopeBrooklyn5Layer(cg, x, x + w, gy, false)
                paintFlagstoneAutumnWalk(cg, x, gy, w, artH - (gy - y))
                drawFriend(
                    cg,
                    "corgi",
                    "walk",
                    x + w * 0.32,
                    gy + 52,
                    114.0,
                    true,
                    240,
                    HorizonSkyPhase.DAYLIGHT,
                )
                drawFriend(
                    cg,
                    "barn_owl",
                    "walk",
                    x + w * 0.62,
                    gy + 54,
                    118.0,
                    false,
                    520,
                    HorizonSkyPhase.DAYLIGHT,
                )
            }
        }
        cg.dispose()

        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 24)
        g.drawString(title, (x + 4).toInt(), (y + artH + 28).toInt())
        val tw = g.fontMetrics.stringWidth(title)
        g.color = Color(0x7B666B)
        g.font = Font("Lato", Font.PLAIN, 14)
        g.drawString(meta, (x + tw + 28).toInt(), (y + artH + 26).toInt())
    }

    // ==================== 3. CONNECTED FLATTENED WORLD (PANORAMA A & B) ====================
    private fun renderConnectedWorldSheet(outFile: File) {
        val w = 2480
        val h = 1520
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 48)
        g.drawString("Connected Flattened World — Crafted Physical Transitions", 64, 74)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "Every biome seam joined by a real physical structure (stone arch, canyon viaduct, mon gate, seawall ramp, transit gate, bamboo bridge)",
            64,
            106,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 126, w - 128, 1)

        val sw = (w - 128).toDouble()
        drawPanoramaA(g, 64.0, 158.0, sw, 560.0)
        drawPanoramaB(g, 64.0, 774.0, sw, 560.0)
        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawPanoramaA(g: Graphics2D, x: Double, y: Double, w: Double, h: Double) {
        val artH = h - 42.0
        val gy = y + artH * 0.72
        val zw = w / 5.0
        val cg = g.create() as Graphics2D
        cg.clip(RoundRectangle2D.Double(x, y, w, artH, 20.0, 20.0))

        val stops =
            listOf(
                HorizonTimezoneStop(0.10f, -240, "Williamsburg"),
                HorizonTimezoneStop(0.30f, 120, "Lauterbrunnen"),
                HorizonTimezoneStop(0.50f, 60, "Marrakech"),
                HorizonTimezoneStop(0.70f, 540, "Kyoto Gion"),
                HorizonTimezoneStop(0.90f, 660, "Sydney Manly"),
            )
        paintContinuousSky(cg, x, y, w, artH, 22 * 60 + 40, stops)

        // 5 unmistakable landmark zone backdrops
        HorizonV52NycAndLandmarksArt.drawWilliamsburgBrooklyn5Layer(cg, x, x + zw, gy, true)
        HorizonV52NycAndLandmarksArt.drawLauterbrunnen5Layer(cg, x + zw, x + zw * 2, gy, true)
        HorizonV52NycAndLandmarksArt.drawMarrakech5Layer(cg, x + zw * 2, x + zw * 3, gy, true)
        HorizonV52NycAndLandmarksArt.drawKyotoGion5Layer(cg, x + zw * 3, x + zw * 4, gy)
        HorizonV52NycAndLandmarksArt.drawSydneyHarbor5Layer(cg, x + zw * 4, x + w, gy)

        // Signature pack buildings placed per biome
        bldgPack.byId("brooklyn_brownstone_stoop")?.let {
            drawPack(cg, it, x + zw * 0.42, gy, 150.0, 0.7f)
        }
        bldgPack.byId("swiss_alpine_chalet")?.let {
            drawPack(cg, it, x + zw * 1.56, gy, 158.0, 0.9f)
        }
        bldgPack.byId("neighborhood_mosque")?.let {
            drawPack(cg, it, x + zw * 2.62, gy, 148.0, 0.85f)
        }
        bldgPack.byId("kyoto_machiya_teahouse")?.let {
            drawPack(cg, it, x + zw * 3.55, gy, 148.0, 0.35f)
        }
        bldgPack.byId("nordic_fjord_boathouse")?.let {
            drawPack(cg, it, x + zw * 4.55, gy, 148.0, 0.1f)
        }

        // 5 organic biome grounds (ZERO uniform brick grids!)
        paintOrganicCobbles(cg, x, gy, zw, artH - (gy - y), Color(0x886458), Color(0x523C36))
        paintAlpineMeadow(cg, x + zw, gy, zw, artH - (gy - y))
        paintDesertOasis(cg, x + zw * 2, gy, zw, artH - (gy - y))
        paintTobiIshi(cg, x + zw * 3, gy, zw, artH - (gy - y))
        paintTimberPierWater(cg, x + zw * 4, gy, zw, artH - (gy - y))

        // REAL CRAFTED PHYSICAL CONNECTORS FROM connectors-pack-v1.json.gz AT EVERY SEAM!
        val seamsA =
            listOf(
                Triple(x + zw, "irregular_cobbles" to "alpine_meadow_stream", 0.78f),
                Triple(x + zw * 2, "alpine_meadow_stream" to "desert_sand_oasis", 0.88f),
                Triple(x + zw * 3, "desert_sand_oasis" to "tobi_ishi_garden", 0.45f),
                Triple(x + zw * 4, "tobi_ishi_garden" to "timber_pier_water", 0.15f),
            )
        for ((sx, pair, glow) in seamsA) {
            connPack.resolveConnector(pair.first, pair.second)?.let { res ->
                drawConn(cg, res.connector, sx, gy + 24.0, 248.0, glow, res.mirrored)
            }
        }

        // Mirror v4.4 characters firmly grounded on DRY land / boardwalk / stepping stones!
        drawFriend(
            cg,
            "red_fox",
            "walk",
            x + zw * 0.48,
            gy + 54,
            108.0,
            true,
            120,
            HorizonSkyPhase.TWILIGHT,
        )
        drawFriend(
            cg,
            "alpaca",
            "walk",
            x + zw * 1.32,
            gy + 52,
            112.0,
            true,
            240,
            HorizonSkyPhase.TWILIGHT,
        )
        drawFriend(
            cg,
            "fennec_fox",
            "walk",
            x + zw * 2.26,
            gy + 38,
            102.0,
            false,
            360,
            HorizonSkyPhase.TWILIGHT,
        )
        drawFriend(
            cg,
            "tanuki",
            "walk",
            x + zw * 3.48,
            gy + 46,
            106.0,
            true,
            480,
            HorizonSkyPhase.DAYLIGHT,
        )
        drawFriend(
            cg,
            "koala",
            "walk",
            x + zw * 4.50,
            gy + 18,
            98.0,
            false,
            600,
            HorizonSkyPhase.DAYLIGHT,
        )
        cg.dispose()

        drawAxisLabels(
            g,
            x,
            y + artH + 26,
            w,
            listOf(
                "Williamsburg · 18:40",
                "Lauterbrunnen · 00:40",
                "Marrakech · 00:40",
                "Kyoto Gion · 08:40",
                "Sydney Manly · 10:40",
            ),
        )
    }

    private fun drawPanoramaB(g: Graphics2D, x: Double, y: Double, w: Double, h: Double) {
        val artH = h - 42.0
        val gy = y + artH * 0.72
        val zw = w / 4.0
        val cg = g.create() as Graphics2D
        cg.clip(RoundRectangle2D.Double(x, y, w, artH, 20.0, 20.0))

        val stops =
            listOf(
                HorizonTimezoneStop(0.125f, -240, "Vermont"),
                HorizonTimezoneStop(0.375f, 60, "Lisbon"),
                HorizonTimezoneStop(0.625f, 540, "Tokyo"),
                HorizonTimezoneStop(0.875f, 480, "Bali"),
            )
        paintContinuousSky(cg, x, y, w, artH, 21 * 60 + 30, stops)

        // Backdrops
        HorizonV52NycAndLandmarksArt.drawVermontAutumn5Layer(cg, x, x + zw, gy)
        bldgPack.byId("farmhouse_barn")?.let { drawPack(cg, it, x + zw * 0.45, gy, 180.0, 0.3f) }
        HorizonV52NycAndLandmarksArt.drawLisbonAlfama5Layer(cg, x + zw, x + zw * 2, gy)
        bldgPack.byId("lisbon_azulejo_townhouse")?.let {
            drawPack(cg, it, x + zw * 1.48, gy, 152.0, 0.85f)
        }
        HorizonV52NycAndLandmarksArt.drawTokyoShibuya5Layer(cg, x + zw * 2, x + zw * 3, gy)
        HorizonV52NycAndLandmarksArt.drawBaliUbud5Layer(cg, x + zw * 3, x + w, gy)
        bldgPack.byId("eastern_temple")?.let { drawPack(cg, it, x + zw * 3.50, gy, 154.0, 0.45f) }

        // 4 organic grounds
        paintCountryDirt(cg, x, gy, zw, artH - (gy - y))
        paintOrganicCobbles(cg, x + zw, gy, zw, artH - (gy - y), Color(0x9C8474), Color(0x665046))
        paintRainBoulevard(cg, x + zw * 2, gy, zw, artH - (gy - y))
        paintBambooLotus(cg, x + zw * 3, gy, zw, artH - (gy - y))

        // REAL CRAFTED PHYSICAL CONNECTORS FROM connectors-pack-v1.json.gz!
        val seamsB =
            listOf(
                Triple(x + zw, "country_dirt_median" to "irregular_cobbles", 0.55f),
                Triple(x + zw * 2, "irregular_cobbles" to "rain_boulevard", 0.85f),
                Triple(x + zw * 3, "rain_boulevard" to "bamboo_lotus_terrace", 0.50f),
            )
        for ((sx, pair, glow) in seamsB) {
            connPack.resolveConnector(pair.first, pair.second)?.let { res ->
                drawConn(cg, res.connector, sx, gy + 24.0, 248.0, glow, res.mirrored)
            }
        }

        drawFriend(
            cg,
            "highland_cow",
            "walk",
            x + zw * 0.50,
            gy + 50,
            112.0,
            true,
            140,
            HorizonSkyPhase.GOLDEN_HOUR,
        )
        drawFriend(
            cg,
            "t_rex",
            "walk",
            x + zw * 1.48,
            gy + 54,
            116.0,
            false,
            260,
            HorizonSkyPhase.TWILIGHT,
        )
        drawFriend(
            cg,
            "shiba_inu",
            "walk",
            x + zw * 2.50,
            gy + 54,
            108.0,
            true,
            380,
            HorizonSkyPhase.DAWN,
        )
        drawFriend(
            cg,
            "tree_frog",
            "walk",
            x + zw * 3.48,
            gy + 16,
            98.0,
            false,
            500,
            HorizonSkyPhase.DAWN,
        )
        cg.dispose()

        drawAxisLabels(
            g,
            x,
            y + artH + 26,
            w,
            listOf(
                "Vermont Stowe · 17:30",
                "Lisbon Alfama · 22:30",
                "Tokyo Shibuya · 07:30",
                "Bali Ubud · 06:30",
            ),
        )
    }

    // ==================== TERRAIN GROUNDS (ZERO BRICK GRIDS!) ====================
    private fun paintRainBoulevard(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                gy.toFloat(),
                x.toFloat(),
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0x322C46), Color(0x181524)),
            )
        g.fill(Rectangle2D.Double(x, gy, w, h))
        // Soft organic feathered puddle reflections of warm lights & blue dusk sky
        for (i in 0..8) {
            val rx = x + (i + 0.5) * (w / 9.0)
            val col =
                if (i % 3 == 0) Color(0x70FFE09E, true)
                else if (i % 3 == 1) Color(0x5288C8E8, true) else Color(0x48F6A87E, true)
            g.paint =
                RadialGradientPaint(
                    rx.toFloat(),
                    (gy + h * 0.44).toFloat(),
                    52f,
                    floatArrayOf(0f, 1f),
                    arrayOf(col, Color(0x00000000, true)),
                )
            g.fill(Ellipse2D.Double(rx - 52, gy + 8, 104.0, h * 0.72))
        }
        // Subtle horizon curb shadow lip + gleaming dual streetcar rails
        g.color = Color(255, 240, 212, 34)
        g.fill(Rectangle2D.Double(x, gy, w, 2.0))
        g.color = Color(195, 206, 224, 96)
        g.fill(Rectangle2D.Double(x, gy + h * 0.58, w, 1.8))
        g.fill(Rectangle2D.Double(x, gy + h * 0.68, w, 1.8))
    }

    private fun paintOrganicCobbles(
        g: Graphics2D,
        x: Double,
        gy: Double,
        w: Double,
        h: Double,
        base: Color,
        deep: Color,
    ) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                gy.toFloat(),
                x.toFloat(),
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(base, deep),
            )
        g.fill(Rectangle2D.Double(x, gy, w, h))
        // Curved organic gouache light wash ribbons + varied loose stone flecks (NO brick grid!)
        for (i in 0..5) {
            val cy = gy + h * (0.18 + i * 0.14)
            g.color = if (i % 2 == 0) Color(255, 238, 210, 22) else Color(36, 20, 26, 24)
            g.fill(
                Path2D.Double().apply {
                    moveTo(x, cy)
                    quadTo(x + w * 0.35, cy + (if (i % 2 == 0) -6 else 6), x + w, cy)
                    lineTo(x + w, cy + 12)
                    lineTo(x, cy + 12)
                    closePath()
                }
            )
        }
        for (i in 0..34) {
            val seed = i * 47 + 13
            val sx = x + ((seed * 19) % w.toInt().coerceAtLeast(10))
            val sy = gy + 10 + ((seed * 11) % (h - 18).toInt().coerceAtLeast(10))
            val rx = 7.0 + (seed % 11)
            val ry = 3.2 + (seed % 4)
            g.color = if (i % 3 == 0) Color(255, 242, 220, 28) else Color(40, 24, 28, 30)
            g.fill(Ellipse2D.Double(sx, sy, rx, ry))
        }
    }

    private fun paintFlagstoneAutumnWalk(
        g: Graphics2D,
        x: Double,
        gy: Double,
        w: Double,
        h: Double,
    ) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                gy.toFloat(),
                x.toFloat(),
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0xC2B29C), Color(0x8E7E6C)),
            )
        g.fill(Rectangle2D.Double(x, gy, w, h))
        // Scattered autumn maple leaves!
        for (i in 0..38) {
            val lx = x + ((i * 61) % w.toInt())
            val ly = gy + 8 + ((i * 23) % (h - 18).toInt())
            g.color =
                if (i % 3 == 0) Color(0xDE7E38)
                else if (i % 3 == 1) Color(0xF2BE58) else Color(0xB84A32)
            g.fill(Ellipse2D.Double(lx, ly, 7.0, 4.0))
        }
    }

    private fun paintAlpineMeadow(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                gy.toFloat(),
                x.toFloat(),
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0x5E825A), Color(0x365440)),
            )
        g.fill(Rectangle2D.Double(x, gy, w, h))
        // Foaming glacial blue stream ribbon
        g.color = Color(0x4EA2BC)
        g.fill(
            Path2D.Double().apply {
                moveTo(x + w * 0.28, gy + h)
                quadTo(x + w * 0.45, gy + h * 0.35, x + w * 0.62, gy)
                lineTo(x + w * 0.72, gy)
                quadTo(x + w * 0.56, gy + h * 0.4, x + w * 0.42, gy + h)
                closePath()
            }
        )
        g.color = Color(240, 250, 255, 145)
        g.fill(RoundRectangle2D.Double(x + w * 0.44, gy + h * 0.36, 36.0, 3.0, 2.0, 2.0))
    }

    private fun paintDesertOasis(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                gy.toFloat(),
                x.toFloat(),
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0xDDA874), Color(0xA66E48)),
            )
        g.fill(Rectangle2D.Double(x, gy, w, h))
        // Turquoise oasis pool
        g.color = Color(0x3C9CA4)
        g.fill(Ellipse2D.Double(x + w * 0.22, gy + 24, w * 0.56, h * 0.46))
        g.color = Color(210, 248, 250, 120)
        g.fill(RoundRectangle2D.Double(x + w * 0.32, gy + 44, 48.0, 3.0, 2.0, 2.0))
    }

    private fun paintTobiIshi(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                gy.toFloat(),
                x.toFloat(),
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0xAAA49A), Color(0x7E786E)),
            )
        g.fill(Rectangle2D.Double(x, gy, w, h))
        for (i in 0..5) {
            g.color = Color(0x5A5650)
            g.fill(
                Ellipse2D.Double(x + 24 + i * (w - 58) / 5.0, gy + 28 + (i % 2) * 20, 38.0, 16.0)
            )
        }
        // Fallen pink cherry petals
        for (i in 0..22) {
            g.color = Color(0xF8C2D2)
            g.fill(
                Ellipse2D.Double(
                    x + ((i * 39) % w.toInt()),
                    gy + 8 + ((i * 19) % (h - 14).toInt()),
                    5.0,
                    3.0,
                )
            )
        }
    }

    private fun paintTimberPierWater(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                gy.toFloat(),
                x.toFloat(),
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0x3D8CA8), Color(0x1E526E)),
            )
        g.fill(Rectangle2D.Double(x, gy, w, h))
        // Timber plank deck
        g.color = Color(0xA67E56)
        g.fill(Rectangle2D.Double(x, gy, w, 24.0))
        g.color = Color(0x4E3828)
        for (px in listOf(0.18, 0.50, 0.82)) g.fill(
            Rectangle2D.Double(x + w * px, gy + 22, 10.0, h)
        )
        // Shimmering water ripples
        for (i in 0..10) {
            g.color = Color(224, 248, 255, 110)
            g.fill(
                RoundRectangle2D.Double(
                    x + 18 + (i * 41) % (w - 40).toInt(),
                    gy + 38 + (i % 4) * 18,
                    34.0,
                    3.0,
                    2.0,
                    2.0,
                )
            )
        }
    }

    private fun paintCountryDirt(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                gy.toFloat(),
                x.toFloat(),
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0x6D8C52), Color(0x486238)),
            )
        g.fill(Rectangle2D.Double(x, gy, w, h))
        g.color = Color(0xC8A878)
        g.fill(
            Path2D.Double().apply {
                moveTo(x, gy + 18)
                quadTo(x + w * 0.5, gy + 36, x + w, gy + 14)
                lineTo(x + w, gy + 58)
                quadTo(x + w * 0.5, gy + 74, x, gy + 54)
                closePath()
            }
        )
    }

    private fun paintBambooLotus(g: Graphics2D, x: Double, gy: Double, w: Double, h: Double) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                gy.toFloat(),
                x.toFloat(),
                (gy + h).toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(Color(0x1E4238), Color(0x112822)),
            )
        g.fill(Rectangle2D.Double(x, gy, w, h))
        g.color = Color(0x8D6A42)
        g.fill(Rectangle2D.Double(x, gy, w, 20.0))
        for (i in 0..5) {
            val lx = x + 46 + i * (w - 92) / 5.0
            val ly = gy + 44 + (i % 2) * 28
            g.color = Color(0x3D8054)
            g.fill(Ellipse2D.Double(lx - 18, ly - 8, 36.0, 16.0))
            if (i % 2 == 0) {
                g.color = Color(0xF6B8CA)
                g.fill(Ellipse2D.Double(lx - 7, ly - 10, 14.0, 9.0))
            }
        }
    }

    // ==================== SHARED HELPERS ====================
    private fun paintContinuousSky(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        utcMin: Int,
        stops: List<HorizonTimezoneStop>,
    ) {
        val colW = 8.0
        var cx = 0.0
        while (cx < w) {
            val frac = ((cx + colW * 0.5) / w).toFloat().coerceIn(0f, 1f)
            val s = HorizonTimezonePanorama.sampleSkyColumn(frac, utcMin, stops)
            fillSky(
                g,
                x + cx,
                y,
                colW + 1,
                h,
                argb(s.zenithArgb),
                argb(s.midArgb),
                argb(s.horizonArgb),
            )
            cx += colW
        }
    }

    private fun drawStars(g: Graphics2D, x: Double, y: Double, w: Double, h: Double, seed: Int) {
        for (i in 0..52) {
            val sx = x + ((i * 197 + seed * 31) % w.toInt())
            val sy = y + 8 + ((i * 89 + seed * 17) % h.toInt())
            val r = if (i % 6 == 0) 2.2 else 1.3
            g.color = Color(255, 248, 224, if (i % 6 == 0) 210 else 120)
            g.fill(Ellipse2D.Double(sx, sy, r, r))
        }
    }

    private fun drawAxisLabels(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        labels: List<String>,
    ) {
        val zw = w / labels.size
        g.font = Font("Lato", Font.PLAIN, 14)
        g.color = Color(0x5B4A50)
        labels.forEachIndexed { idx, txt ->
            val tw = g.fontMetrics.stringWidth(txt)
            g.drawString(txt, (x + zw * (idx + 0.5) - tw * 0.5).toInt(), y.toInt())
        }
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
            false,
        )
    }

    private fun fillSky(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        top: Color,
        mid: Color,
        bot: Color,
    ) {
        g.paint =
            LinearGradientPaint(
                x.toFloat(),
                y.toFloat(),
                x.toFloat(),
                (y + h).toFloat(),
                floatArrayOf(0f, 0.52f, 1f),
                arrayOf(top, mid, bot),
            )
        g.fill(Rectangle2D.Double(x, y, w, h))
    }

    private fun argb(v: Long): Color =
        Color(
            ((v ushr 16) and 0xFFL).toInt(),
            ((v ushr 8) and 0xFFL).toInt(),
            (v and 0xFFL).toInt(),
            ((v ushr 24) and 0xFFL).toInt(),
        )

    private fun drawConn(
        g: Graphics2D,
        conn: HorizonPackConnector,
        seamX: Double,
        groundY: Double,
        targetWidth: Double,
        glow: Float,
        mirrored: Boolean = false,
    ) {
        val sc = targetWidth / conn.viewBoxW.coerceAtLeast(1f)
        val bg = g.create() as Graphics2D
        try {
            bg.translate(seamX, groundY - conn.groundY * sc)
            bg.scale(if (mirrored) -sc else sc, sc)
            bg.translate(-conn.viewBoxW * 0.5, 0.0)
            for (p in conn.primitives) drawPrim(bg, p, 1f)
            if (glow > 0.01f) for (p in conn.litPrimitives) drawPrim(bg, p, glow)
        } finally {
            bg.dispose()
        }
    }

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
            bg.translate(cx - b.viewBoxW * sc * 0.5, by - bldgPack.groundY * sc)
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
        val fracs = FloatArray(sorted.size) { sorted[it].offset.coerceIn(0f, 1f) }
        val cols =
            Array(sorted.size) {
                hexToColor(sorted[it].hex, (sorted[it].alpha * alphaScale).coerceIn(0f, 1f))
                    ?: Color(0, 0, 0, 0)
            }
        return if (gr.isRadial) {
            RadialGradientPaint(
                gr.x0,
                gr.y0,
                gr.radius.coerceAtLeast(0.5f),
                fracs,
                cols,
            )
        } else {
            val x1 = if (gr.x0 == gr.x1 && gr.y0 == gr.y1) gr.x0 + 1f else gr.x1
            LinearGradientPaint(gr.x0, gr.y0, x1, gr.y1, fracs, cols)
        }
    }

    private fun hexToColor(hex: String, alpha: Float): Color? {
        val s = hex.trim().removePrefix("#")
        if (s.length != 6) return null
        val rgb = s.toIntOrNull(16) ?: return null
        return Color(
            (rgb shr 16) and 0xFF,
            (rgb shr 8) and 0xFF,
            rgb and 0xFF,
            (alpha.coerceIn(0f, 1f) * 255).toInt(),
        )
    }

    private fun toPath(d: String): Path2D.Double {
        val toks =
            Regex("[A-Za-z]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")
                .findAll(d)
                .map { it.value }
                .toList()
        val path = Path2D.Double()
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
            val rel = cmd.isLowerCase()
            when (cmd.uppercaseChar()) {
                'M' -> {
                    val x = (next() ?: break) + if (rel) cx else 0.0
                    val y = (next() ?: break) + if (rel) cy else 0.0
                    path.moveTo(x, y)
                    cx = x
                    cy = y
                    sx = x
                    sy = y
                    cmd = if (rel) 'l' else 'L'
                }
                'L' -> {
                    val x = (next() ?: break) + if (rel) cx else 0.0
                    val y = (next() ?: break) + if (rel) cy else 0.0
                    path.lineTo(x, y)
                    cx = x
                    cy = y
                }
                'H' -> {
                    cx = (next() ?: break) + if (rel) cx else 0.0
                    path.lineTo(cx, cy)
                }
                'V' -> {
                    cy = (next() ?: break) + if (rel) cy else 0.0
                    path.lineTo(cx, cy)
                }
                'Q' -> {
                    val ox = if (rel) cx else 0.0
                    val oy = if (rel) cy else 0.0
                    val x1 = (next() ?: break) + ox
                    val y1 = (next() ?: break) + oy
                    val x = (next() ?: break) + ox
                    val y = (next() ?: break) + oy
                    path.quadTo(x1, y1, x, y)
                    cx = x
                    cy = y
                }
                'C' -> {
                    val ox = if (rel) cx else 0.0
                    val oy = if (rel) cy else 0.0
                    val x1 = (next() ?: break) + ox
                    val y1 = (next() ?: break) + oy
                    val x2 = (next() ?: break) + ox
                    val y2 = (next() ?: break) + oy
                    val x = (next() ?: break) + ox
                    val y = (next() ?: break) + oy
                    path.curveTo(x1, y1, x2, y2, x, y)
                    cx = x
                    cy = y
                }
                'Z' -> {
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
