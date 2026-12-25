package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonBuildingCategory
import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonPackBuilding
import co.fallsoft.vipi.horizon.HorizonPackGradient
import co.fallsoft.vipi.horizon.HorizonPackPrimitive
import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonStreetscapeDensity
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
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Renders all 5 Horizon v4.0 high-DPI studio proof PNGs directly from:
 * - REAL `HorizonBuildingPackCodec.BUILDINGS_PACK_V1` (36 buildings decoded from gzip)
 * - REAL `HorizonTimezonePanorama` (continuous C¹ cross-timezone sky & `nightGlow` math)
 * - REAL `MirrorV3CatalogCodec.CORE_PACK_V3` via `HorizonV3MirrorComposite`
 */
class HorizonV4StudioProofRenderer {
    private val outputDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")

    private val pack by lazy { HorizonBuildingPackCodec.BUILDINGS_PACK_V1 }

    @Test
    fun renderV4StudioProofs() {
        if (!outputDir.exists()) return
        val commonFile = File(outputDir, "horizon_v4_common_buildings_sheet.png")
        val regionalFile = File(outputDir, "horizon_v4_regional_buildings_sheet.png")
        val landmarksFile = File(outputDir, "horizon_v4_landmarks_sheet.png")
        val biomesFile = File(outputDir, "horizon_v4_rural_suburban_urban_proof.png")
        val worldFile = File(outputDir, "horizon_v4_flatten_the_world_timezones_proof.png")

        renderCategorySheet(
            commonFile,
            "Common Places",
            pack.byCategory(HorizonBuildingCategory.COMMON),
        )
        renderCategorySheet(
            regionalFile,
            "Regional Vernacular",
            pack.byCategory(HorizonBuildingCategory.REGIONAL),
        )
        renderCategorySheet(
            landmarksFile,
            "Major Landmarks",
            pack.byCategory(HorizonBuildingCategory.LANDMARK),
        )
        renderBiomesSheet(biomesFile)
        renderFlattenTheWorldPanorama(worldFile)

        for (f in listOf(commonFile, regionalFile, landmarksFile, biomesFile, worldFile)) {
            assertTrue("Missing or empty proof: ${f.name}", f.isFile && f.length() > 80_000L)
        }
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

    private fun renderCategorySheet(
        outFile: File,
        title: String,
        buildings: List<HorizonPackBuilding>,
    ) {
        val w = 1800
        val h = 1960
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)

        // Quiet editorial header (zero AI-isms, zero uppercase eyebrows)
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 46)
        g.drawString(title, 64, 78)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        val gzTotal = pack.buildings.size
        g.drawString(
            "${buildings.size} lineless gouache archetypes  ·  pack: $gzTotal total structures in 29.5 KiB gzip",
            64,
            108,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 128, w - 128, 1)

        val cols = 3
        val padX = 56.0
        val gapX = 32.0
        val gapY = 30.0
        val topY = 156.0
        val cellW = (w - padX * 2 - gapX * (cols - 1)) / cols
        val cellH = 412.0

        buildings.forEachIndexed { idx, b ->
            val col = idx % cols
            val row = idx / cols
            val cx0 = padX + col * (cellW + gapX)
            val cy0 = topY + row * (cellH + gapY)
            drawBuildingSpecimenCell(g, b, cx0, cy0, cellW, cellH)
        }

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawBuildingSpecimenCell(
        g: Graphics2D,
        b: HorizonPackBuilding,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
    ) {
        val artH = h - 54.0
        val cg = g.create() as Graphics2D
        try {
            val clip = RoundRectangle2D.Double(x, y, w, artH, 16.0, 16.0)
            cg.clip(clip)

            // Warm daytime watercolor sky wash
            cg.paint =
                LinearGradientPaint(
                    0f,
                    y.toFloat(),
                    0f,
                    (y + artH).toFloat(),
                    floatArrayOf(0f, 0.58f, 0.80f, 1f),
                    arrayOf(
                        Color(0x98BDD4),
                        Color(0xDCE8EA),
                        Color(0xF6EBD8),
                        Color(0xD8CBB6),
                    ),
                )
            cg.fillRect(x.toInt(), y.toInt(), w.toInt() + 1, artH.toInt() + 1)

            // Soft horizon wash band
            val groundY = y + artH * 0.86
            cg.color = Color(0xC9B9A2)
            cg.fillRect(x.toInt(), groundY.toInt(), w.toInt() + 1, (y + artH - groundY).toInt() + 2)
            cg.color = Color(0xECE0CE)
            cg.fillRect(x.toInt(), (groundY - 1).toInt(), w.toInt() + 1, 2)

            // Main sunlit daytime specimen
            drawPackBuildingJava2D(
                cg,
                b,
                centerX = x + w * 0.42,
                baselineY = groundY,
                targetWidth = w * 0.72,
                nightGlow = 0f,
            )

            // Twilight mini-inset on right edge showing litPrimitives at nightGlow = 1.0
            val iw = w * 0.34
            val ih = artH * 0.42
            val ix = x + w - iw - 12.0
            val iy = y + 12.0
            val ig = cg.create() as Graphics2D
            try {
                ig.clip(RoundRectangle2D.Double(ix, iy, iw, ih, 10.0, 10.0))
                ig.paint =
                    LinearGradientPaint(
                        0f,
                        iy.toFloat(),
                        0f,
                        (iy + ih).toFloat(),
                        floatArrayOf(0f, 0.7f, 1f),
                        arrayOf(Color(0x1E1A36), Color(0x3D3054), Color(0x6B526E)),
                    )
                ig.fillRect(ix.toInt(), iy.toInt(), iw.toInt() + 1, ih.toInt() + 1)
                // Tiny stars
                ig.color = Color(0xFFF6D6)
                for ((sx, sy) in listOf(0.16 to 0.18, 0.76 to 0.24, 0.42 to 0.12)) {
                    ig.fill(Ellipse2D.Double(ix + iw * sx, iy + ih * sy, 2.0, 2.0))
                }
                drawPackBuildingJava2D(
                    ig,
                    b,
                    centerX = ix + iw * 0.5,
                    baselineY = iy + ih * 0.90,
                    targetWidth = iw * 0.84,
                    nightGlow = 1.0f,
                )
            } finally {
                ig.dispose()
            }
            cg.color = Color(255, 248, 232, 95)
            cg.stroke = BasicStroke(1f)
            cg.draw(RoundRectangle2D.Double(ix, iy, iw, ih, 10.0, 10.0))
        } finally {
            cg.dispose()
        }

        // Direct-on-parchment editorial caption (no nested card borders!)
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 22)
        g.drawString(b.name, x.toInt() + 4, (y + artH + 26).toInt())

        g.color = Color(0x7B666B)
        g.font = Font("Lato", Font.PLAIN, 13)
        val biomeStr = b.biomes.sortedBy { it.ordinal }.joinToString(" · ") { it.wireName }
        val regStr = if (b.region == "global") "global" else b.region
        g.drawString("$regStr  ·  $biomeStr", x.toInt() + 4, (y + artH + 46).toInt())
    }

    private fun renderBiomesSheet(outFile: File) {
        val w = 2160
        val h = 1380
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)

        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 44)
        g.drawString("Streetscape Density — Rural, Suburban, Urban", 64, 74)
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 96, w - 128, 1)

        val stripH = 382.0
        val startY = 122.0
        val gap = 36.0
        val stripW = (w - 128).toDouble()

        drawBiomeStrip(
            g,
            HorizonStreetscapeDensity.RURAL,
            "Rural  ·  meadows, dry-stone wall, gravel lane, sparse lantern posts",
            64.0,
            startY,
            stripW,
            stripH,
            listOf(
                "swiss_alpine_chalet" to 0.14,
                "artisan_pottery_studio" to 0.36,
                "nordic_fjord_boathouse" to 0.62,
                "vermilion_torii_gate" to 0.85,
            ),
            listOf(
                Triple("red_fox", 0.25, "idle_alive"),
                Triple("cottontail_rabbit", 0.50, "walking_stroll"),
                Triple("grizzly_bear", 0.74, "sip_coffee"),
            ),
            isGolden = false,
            isNight = false,
        )

        drawBiomeStrip(
            g,
            HorizonStreetscapeDensity.SUBURBAN,
            "Suburban  ·  flagstone promenade, clipped hedges, vintage streetlamps, festoon lights",
            64.0,
            startY + stripH + gap,
            stripW,
            stripH,
            listOf(
                "neighborhood_bakery" to 0.13,
                "corner_bookshop" to 0.32,
                "flower_florist" to 0.51,
                "greenhouse_conservatory" to 0.70,
                "london_mews_house" to 0.88,
            ),
            listOf(
                Triple("corgi", 0.22, "walking_stroll"),
                Triple("tuxedo_cat", 0.42, "reading_book"),
                Triple("shiba_inu", 0.61, "wave_hi"),
                Triple("red_panda", 0.80, "sip_coffee"),
            ),
            isGolden = true,
            isNight = false,
        )

        drawBiomeStrip(
            g,
            HorizonStreetscapeDensity.URBAN,
            "Urban  ·  granite cobbles, streetcar rails, cast-iron globe lamps, dense row skyline",
            64.0,
            startY + (stripH + gap) * 2,
            stripW,
            stripH,
            listOf(
                "brooklyn_brownstone_stoop" to 0.09,
                "vinyl_record_store" to 0.23,
                "cozy_cinema" to 0.38,
                "corner_bodega" to 0.53,
                "night_diner" to 0.68,
                "lisbon_azulejo_townhouse" to 0.82,
                "marina_skyline_sail" to 0.94,
            ),
            listOf(
                Triple("barn_owl", 0.17, "walking_stroll"),
                Triple("raven", 0.31, "listening_music"),
                Triple("sea_otter", 0.46, "sip_coffee"),
                Triple("snow_leopard", 0.62, "walking_stroll"),
                Triple("tanuki", 0.76, "wave_hi"),
            ),
            isGolden = false,
            isNight = true,
        )

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawBiomeStrip(
        g: Graphics2D,
        density: HorizonStreetscapeDensity,
        caption: String,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        buildingPlacements: List<Pair<String, Double>>,
        friends: List<Triple<String, Double, String>>,
        isGolden: Boolean,
        isNight: Boolean,
    ) {
        val artH = h - 32.0
        val cg = g.create() as Graphics2D
        try {
            cg.clip(RoundRectangle2D.Double(x, y, w, artH, 16.0, 16.0))
            val skyColors =
                when {
                    isNight -> arrayOf(Color(0x1D1936), Color(0x372B52), Color(0x6D5270))
                    isGolden -> arrayOf(Color(0x8892B4), Color(0xE8A782), Color(0xFCE0B6))
                    else -> arrayOf(Color(0x7CAEC8), Color(0xC2DEE8), Color(0xF6F0E0))
                }
            cg.paint =
                LinearGradientPaint(
                    0f,
                    y.toFloat(),
                    0f,
                    (y + artH).toFloat(),
                    floatArrayOf(0f, 0.54f, 1f),
                    skyColors,
                )
            cg.fillRect(x.toInt(), y.toInt(), w.toInt() + 1, artH.toInt() + 1)

            val groundY = y + artH * 0.80
            val curbY = y + artH * 0.94

            // Stars at night / soft clouds in day & golden hour
            if (isNight) {
                cg.color = Color(0xFFF6D4)
                for (i in 0 until 26) {
                    val sx = x + ((i * 197 + 41) % 1000) / 1000.0 * w
                    val sy = y + ((i * 131 + 19) % 420) / 1000.0 * artH
                    val sr = if (i % 4 == 0) 2.6 else 1.5
                    cg.fill(Ellipse2D.Double(sx, sy, sr, sr))
                }
                cg.color = Color(0xFFF0C6)
                val uMoon = Area(Ellipse2D.Double(x + w * 0.82, y + artH * 0.14, 34.0, 34.0))
                uMoon.subtract(
                    Area(Ellipse2D.Double(x + w * 0.82 + 12.0, y + artH * 0.14 - 4.0, 30.0, 30.0))
                )
                cg.fill(uMoon)
            } else {
                val sunX = x + (if (isGolden) w * 0.74 else w * 0.24)
                val sunY = y + (if (isGolden) artH * 0.34 else artH * 0.20)
                cg.paint =
                    RadialGradientPaint(
                        sunX.toFloat(),
                        sunY.toFloat(),
                        120f,
                        floatArrayOf(0f, 1f),
                        arrayOf(Color(255, 240, 196, 150), Color(255, 240, 196, 0)),
                    )
                cg.fill(Ellipse2D.Double(sunX - 120, sunY - 120, 240.0, 240.0))
                cg.color = Color(0xFFF6DC)
                cg.fill(Ellipse2D.Double(sunX - 20, sunY - 20, 40.0, 40.0))
                cg.color = Color(255, 250, 240, 145)
                for ((cxF, cyF, cw) in
                    listOf(
                        Triple(0.18, 0.22, 160.0),
                        Triple(0.56, 0.18, 210.0),
                        Triple(0.84, 0.28, 130.0),
                    )) {
                    cg.fill(Ellipse2D.Double(x + w * cxF, y + artH * cyF, cw, 26.0))
                    cg.fill(
                        Ellipse2D.Double(x + w * cxF + 28, y + artH * cyF - 12, cw * 0.56, 28.0)
                    )
                }
            }

            // Distant hills
            val farHill =
                Path2D.Double().apply {
                    moveTo(x, groundY - 20)
                    curveTo(
                        x + w * 0.25,
                        groundY - 96,
                        x + w * 0.55,
                        groundY - 12,
                        x + w * 0.80,
                        groundY - 76,
                    )
                    lineTo(x + w, groundY - 40)
                    lineTo(x + w, y + artH)
                    lineTo(x, y + artH)
                    closePath()
                }
            cg.color =
                when {
                    isNight -> Color(76, 62, 102, 140)
                    isGolden -> Color(168, 136, 148, 92)
                    else -> Color(138, 168, 152, 88)
                }
            cg.fill(farHill)

            // Density-specific midground (urban skyline / suburban infill / rural stone wall & rail
            // fence)
            drawDensityMidground(cg, density, x, w, groundY, isNight, isGolden)

            // Buildings from REAL pack
            val glow =
                when {
                    isNight -> 1.0f
                    isGolden -> 0.42f
                    else -> 0.0f
                }
            val bWidth =
                when (density) {
                    HorizonStreetscapeDensity.RURAL -> 250.0
                    HorizonStreetscapeDensity.SUBURBAN -> 236.0
                    HorizonStreetscapeDensity.URBAN -> 228.0
                }
            for ((bid, fx) in buildingPlacements) {
                val b = pack.byId(bid) ?: continue
                drawPackBuildingJava2D(cg, b, x + w * fx, groundY, bWidth, nightGlow = glow)
            }

            // Ground / promenade surface per density
            drawDensityPromenade(cg, density, x, y, w, artH, groundY, curbY, isNight, isGolden)

            // Streetlamps / festoon strings
            val lampFracs =
                when (density) {
                    HorizonStreetscapeDensity.RURAL -> listOf(0.28, 0.72)
                    HorizonStreetscapeDensity.SUBURBAN -> listOf(0.18, 0.48, 0.79)
                    HorizonStreetscapeDensity.URBAN -> listOf(0.12, 0.30, 0.50, 0.70, 0.88)
                }
            drawDensityLamps(cg, density, x, w, groundY, lampFracs, isNight, isGolden)

            // Real Mirror v3 full-body characters strolling on the ground plane!
            val pal =
                when {
                    isNight -> HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.TWILIGHT)
                    isGolden -> HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.GOLDEN_HOUR)
                    else -> HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.DAWN)
                }
            friends.forEachIndexed { idx, (sp, fx, clip) ->
                HorizonV3MirrorComposite.drawMirrorPromenadeFriend(
                    cg,
                    speciesId = sp,
                    activityClipId = clip,
                    cx = x + w * fx,
                    footY = groundY + 12.0,
                    charHeightPx = 76.0,
                    facingRight = idx % 2 == 0,
                    timeMs = (idx * 320L) % 1200L,
                    label = null,
                    pal = pal,
                    nightLantern = isNight && idx == 0,
                )
            }
        } finally {
            cg.dispose()
        }

        g.color = Color(0x46343B)
        g.font = Font("Lato", Font.BOLD, 16)
        g.drawString(caption, x.toInt() + 4, (y + artH + 22).toInt())
    }

    private fun drawDensityMidground(
        g: Graphics2D,
        density: HorizonStreetscapeDensity,
        x: Double,
        w: Double,
        groundY: Double,
        isNight: Boolean,
        isGolden: Boolean,
    ) {
        when (density) {
            HorizonStreetscapeDensity.RURAL -> {
                val wallLit = if (isNight) Color(0x4B4250) else Color(0xCFC0A8)
                val wallSh = if (isNight) Color(0x362E3E) else Color(0xA4937D)
                val rail = if (isNight) Color(0x3E3034) else Color(0x8C6B4E)
                var sx = x
                var i = 0
                while (sx < x + w) {
                    val sw = 24.0 + (i % 3) * 8.0
                    val sh = 10.0 + (i % 2) * 5.0
                    g.color = if (i % 2 == 0) wallLit else wallSh
                    g.fill(RoundRectangle2D.Double(sx, groundY - sh, sw, sh + 3, 6.0, 6.0))
                    if (i % 3 == 0) {
                        g.color = rail
                        g.fillRect(sx.toInt() + 4, (groundY - 30).toInt(), 5, 30)
                    }
                    sx += sw * 0.92
                    i++
                }
                g.color = Color(rail.red, rail.green, rail.blue, 215)
                g.fillRect(x.toInt(), (groundY - 24).toInt(), w.toInt(), 4)
                g.fillRect(x.toInt(), (groundY - 14).toInt(), w.toInt(), 3)
            }
            HorizonStreetscapeDensity.SUBURBAN -> {
                val deep = if (isNight) Color(0x263A34) else Color(0x637E58)
                val lit = if (isNight) Color(0x3B544A) else Color(0x8BA972)
                var hx = x - 12
                var i = 0
                while (hx < x + w + 24) {
                    val r = 18.0 + (i % 3) * 5.0
                    g.color = deep
                    g.fill(Ellipse2D.Double(hx, groundY - r * 1.1, r * 2.1, r * 1.5))
                    g.color = lit
                    g.fill(Ellipse2D.Double(hx + r * 0.25, groundY - r * 1.25, r * 1.3, r * 0.9))
                    hx += 32.0
                    i++
                }
            }
            HorizonStreetscapeDensity.URBAN -> {
                val sil =
                    if (isNight) Color(0x241D38)
                    else if (isGolden) Color(0x785D72) else Color(0x7E96AA)
                val win = Color(0xFFD688)
                val count = 20
                val bw = w / count
                for (i in 0 until count) {
                    val bh = 110.0 + ((i * 53) % 105)
                    val bx = x + i * bw
                    g.color = sil
                    g.fillRect(bx.toInt(), (groundY - bh).toInt(), bw.toInt() + 2, bh.toInt())
                    if (isNight || isGolden) {
                        g.color = Color(win.red, win.green, win.blue, if (isNight) 130 else 80)
                        for (r in 0..4) {
                            for (c in 0..2) {
                                if ((i + r * 3 + c) % 3 == 0) {
                                    g.fillRect(
                                        (bx + 12 + c * 24).toInt(),
                                        (groundY - bh + 18 + r * 20).toInt(),
                                        9,
                                        12,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun drawDensityPromenade(
        g: Graphics2D,
        density: HorizonStreetscapeDensity,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
        groundY: Double,
        curbY: Double,
        isNight: Boolean,
        isGolden: Boolean,
    ) {
        val baseTop =
            when (density) {
                HorizonStreetscapeDensity.RURAL -> if (isNight) Color(0x3B3438) else Color(0xD8C7A8)
                HorizonStreetscapeDensity.SUBURBAN ->
                    if (isGolden) Color(0xCCA894) else Color(0xD6C8B8)
                HorizonStreetscapeDensity.URBAN -> if (isNight) Color(0x2E283C) else Color(0x9FA2AE)
            }
        val baseBot =
            when (density) {
                HorizonStreetscapeDensity.RURAL -> if (isNight) Color(0x2A252C) else Color(0xBEAB88)
                HorizonStreetscapeDensity.SUBURBAN ->
                    if (isGolden) Color(0xA88476) else Color(0xBAA99A)
                HorizonStreetscapeDensity.URBAN -> if (isNight) Color(0x1E1A2A) else Color(0x7B7F8E)
            }
        g.paint =
            LinearGradientPaint(
                0f,
                groundY.toFloat(),
                0f,
                curbY.toFloat(),
                floatArrayOf(0f, 1f),
                arrayOf(baseTop, baseBot),
            )
        g.fillRect(x.toInt(), groundY.toInt(), w.toInt() + 1, (curbY - groundY).toInt() + 2)

        // Tactile stones / gravel / granite cobbles
        when (density) {
            HorizonStreetscapeDensity.RURAL -> {
                val pebble = if (isNight) Color(255, 232, 200, 35) else Color(255, 248, 232, 110)
                g.color = pebble
                for (i in 0 until 90) {
                    val px = x + ((i * 157 + 13) % 1000) / 1000.0 * w
                    val py = groundY + 6 + ((i * 73) % 34)
                    g.fill(Ellipse2D.Double(px, py, 6.0 + (i % 3) * 3.0, 3.2))
                }
            }
            HorizonStreetscapeDensity.SUBURBAN -> {
                val stone = Color(255, 246, 230, 58)
                for (row in 0..2) {
                    val ry = groundY + 3 + row * 15
                    var sx = x + if (row % 2 == 0) 0.0 else -24.0
                    while (sx < x + w) {
                        g.color = stone
                        g.fill(RoundRectangle2D.Double(sx + 2, ry, 48.0, 12.0, 4.0, 4.0))
                        sx += 52.0
                    }
                }
            }
            HorizonStreetscapeDensity.URBAN -> {
                val cob = Color(255, 248, 240, if (isNight) 28 else 42)
                for (row in 0..3) {
                    val ry = groundY + 2 + row * 11
                    var sx = x + if (row % 2 == 0) 0.0 else -14.0
                    while (sx < x + w) {
                        g.color = cob
                        g.fill(RoundRectangle2D.Double(sx + 1, ry, 24.0, 8.5, 3.0, 3.0))
                        sx += 27.0
                    }
                }
                // Gleaming streetcar rails
                val railY = groundY + (curbY - groundY) * 0.62
                g.color = if (isNight) Color(196, 210, 232, 110) else Color(90, 102, 118, 120)
                g.fillRect(x.toInt(), railY.toInt(), w.toInt(), 2)
                g.fillRect(x.toInt(), (railY + 8).toInt(), w.toInt(), 2)
            }
        }

        // Foreground meadow / apron strip
        g.color =
            when (density) {
                HorizonStreetscapeDensity.RURAL -> Color(0x6E8A58)
                HorizonStreetscapeDensity.SUBURBAN ->
                    if (isGolden) Color(0x7B785A) else Color(0x6F8860)
                HorizonStreetscapeDensity.URBAN -> if (isNight) Color(0x181422) else Color(0x5A5E6A)
            }
        g.fillRect(x.toInt(), curbY.toInt(), w.toInt() + 1, (y + artH - curbY).toInt() + 2)
        if (density == HorizonStreetscapeDensity.RURAL) {
            for (i in 0 until 28) {
                val fx = x + ((i * 193 + 23) % 1000) / 1000.0 * w
                val fy = curbY + 6 + (i % 3) * 4
                g.color = if (i % 2 == 0) Color(0xF8D6C8) else Color(0xF8E496)
                g.fill(Ellipse2D.Double(fx, fy, 4.5, 4.5))
            }
        }
    }

    private fun drawDensityLamps(
        g: Graphics2D,
        density: HorizonStreetscapeDensity,
        x: Double,
        w: Double,
        groundY: Double,
        lampFracs: List<Double>,
        isNight: Boolean,
        isGolden: Boolean,
    ) {
        val postCol = if (isNight) Color(0x1A1526) else Color(0x4A3A3D)
        val lampH = if (density == HorizonStreetscapeDensity.URBAN) 82.0 else 72.0
        val tops = mutableListOf<Pair<Double, Double>>()
        for (f in lampFracs) {
            val lx = x + w * f
            val ly = groundY - lampH
            tops += lx to (ly + 4)
            g.color = postCol
            g.stroke = BasicStroke(if (density == HorizonStreetscapeDensity.URBAN) 3.2f else 2.5f)
            g.draw(Line2D.Double(lx, groundY, lx, ly))
            val glowA = if (isNight) 185 else if (isGolden) 130 else 65
            val hr = if (density == HorizonStreetscapeDensity.URBAN) 38f else 32f
            g.paint =
                RadialGradientPaint(
                    lx.toFloat(),
                    ly.toFloat(),
                    hr,
                    floatArrayOf(0f, 1f),
                    arrayOf(Color(255, 224, 152, glowA), Color(255, 224, 152, 0)),
                )
            g.fill(Ellipse2D.Double(lx - hr, ly - hr, hr * 2.0, hr * 2.0))
            g.color = Color(0xFFF4CE)
            val br = if (density == HorizonStreetscapeDensity.URBAN) 7.0 else 5.5
            g.fill(Ellipse2D.Double(lx - br, ly - br, br * 2, br * 2))
        }
        // Festoon strings in suburban mode
        if (density == HorizonStreetscapeDensity.SUBURBAN) {
            for (i in 0 until tops.lastIndex) {
                val (x0, y0) = tops[i]
                val (x1, y1) = tops[i + 1]
                val mx = (x0 + x1) * 0.5
                val my = (y0 + y1) * 0.5 + 26.0
                val wire =
                    Path2D.Double().apply {
                        moveTo(x0, y0)
                        quadTo(mx, my, x1, y1)
                    }
                g.color = Color(74, 58, 61, 115)
                g.stroke = BasicStroke(1.2f)
                g.draw(wire)
                for (b in 1..7) {
                    val t = b / 8.0
                    val inv = 1.0 - t
                    val bx = inv * inv * x0 + 2 * inv * t * mx + t * t * x1
                    val by = inv * inv * y0 + 2 * inv * t * my + t * t * y1
                    g.color = Color(255, 220, 140, 140)
                    g.fill(Ellipse2D.Double(bx - 5, by - 5, 10.0, 10.0))
                    g.color = Color(0xFFF8DF)
                    g.fill(Ellipse2D.Double(bx - 2.3, by - 2.3, 4.6, 4.6))
                }
            }
        }
    }

    private fun renderFlattenTheWorldPanorama(outFile: File) {
        val w = 2400
        val h = 840
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)

        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 44)
        g.drawString("Flatten the World — Live Cross-Timezone Horizon", 64, 72)

        val px = 56
        val py = 102
        val pw = w - 112
        val ph = 640
        val utcMinutes =
            100 // 01:40 UTC -> SF 18:40, NYC 21:40, London 01:40, Tokyo 10:40, Sydney 11:40

        val stops =
            listOf(
                HorizonTimezoneStop(0.06f, -420, "San Francisco"),
                HorizonTimezoneStop(0.28f, -240, "New York"),
                HorizonTimezoneStop(0.50f, 0, "London"),
                HorizonTimezoneStop(0.73f, 540, "Tokyo"),
                HorizonTimezoneStop(0.94f, 600, "Sydney"),
            )

        val cg = g.create() as Graphics2D
        try {
            cg.clip(
                RoundRectangle2D.Double(
                    px.toDouble(),
                    py.toDouble(),
                    pw.toDouble(),
                    ph.toDouble(),
                    22.0,
                    22.0,
                )
            )
            // Smooth C¹ horizontal + vertical sky wash (zero seam lines!)
            val step = 4
            var sx = 0
            while (sx < pw) {
                val frac = (sx + step * 0.5f) / pw.toFloat()
                val sample = HorizonTimezonePanorama.sampleSkyColumn(frac, utcMinutes, stops)
                cg.paint =
                    LinearGradientPaint(
                        0f,
                        py.toFloat(),
                        0f,
                        (py + ph).toFloat(),
                        floatArrayOf(0f, 0.48f, 0.80f, 1f),
                        arrayOf(
                            argbToColor(sample.zenithArgb),
                            argbToColor(sample.midArgb),
                            argbToColor(sample.horizonArgb),
                            argbToColor(sample.horizonArgb),
                        ),
                    )
                cg.fillRect(px + sx, py, step + 1, ph)
                sx += step
            }

            // Continuous stars fading naturally according to local nightGlow!
            for (i in 0 until 75) {
                val fx = ((i * 197 + 31) % 1000) / 1000.0
                val fy = ((i * 139 + 17) % 440) / 1000.0
                val col = HorizonTimezonePanorama.sampleSkyColumn(fx.toFloat(), utcMinutes, stops)
                if (col.nightGlow > 0.25f) {
                    val a = ((col.nightGlow - 0.25f) / 0.75f * 230f).roundToInt().coerceIn(0, 255)
                    cg.color = Color(255, 246, 214, a)
                    val r = if (i % 5 == 0) 3.0 else 1.7
                    cg.fill(Ellipse2D.Double(px + fx * pw, py + fy * ph, r, r))
                }
            }

            // Local celestial bodies: sinking sun in SF, crescent moon over London, bright sun over
            // Sydney
            val sfSunX = px + pw * 0.09
            val sfSunY = py + ph * 0.36
            cg.paint =
                RadialGradientPaint(
                    sfSunX.toFloat(),
                    sfSunY.toFloat(),
                    150f,
                    floatArrayOf(0f, 0.45f, 1f),
                    arrayOf(
                        Color(255, 224, 152, 165),
                        Color(255, 206, 134, 48),
                        Color(255, 206, 134, 0),
                    ),
                )
            cg.fill(Ellipse2D.Double(sfSunX - 150, sfSunY - 150, 300.0, 300.0))
            cg.color = Color(0xFFF0C6)
            cg.fill(Ellipse2D.Double(sfSunX - 24, sfSunY - 24, 48.0, 48.0))

            val moonX = px + pw * 0.50
            val moonY = py + ph * 0.16
            cg.paint =
                RadialGradientPaint(
                    moonX.toFloat(),
                    moonY.toFloat(),
                    94f,
                    floatArrayOf(0f, 0.5f, 1f),
                    arrayOf(
                        Color(255, 244, 212, 120),
                        Color(255, 244, 212, 34),
                        Color(255, 244, 212, 0),
                    ),
                )
            cg.fill(Ellipse2D.Double(moonX - 94, moonY - 94, 188.0, 188.0))
            // True vector crescent cutout (zero dark eclipse circle!)
            val crescent = Area(Ellipse2D.Double(moonX - 22, moonY - 22, 44.0, 44.0))
            crescent.subtract(Area(Ellipse2D.Double(moonX - 8, moonY - 28, 38.0, 38.0)))
            cg.color = Color(0xFFF6DC)
            cg.fill(crescent)

            val sydSunX = px + pw * 0.88
            val sydSunY = py + ph * 0.18
            cg.paint =
                RadialGradientPaint(
                    sydSunX.toFloat(),
                    sydSunY.toFloat(),
                    155f,
                    floatArrayOf(0f, 0.45f, 1f),
                    arrayOf(
                        Color(255, 248, 216, 165),
                        Color(255, 244, 204, 46),
                        Color(255, 244, 204, 0),
                    ),
                )
            cg.fill(Ellipse2D.Double(sydSunX - 155, sydSunY - 155, 310.0, 310.0))
            cg.color = Color(0xFFF9E4)
            cg.fill(Ellipse2D.Double(sydSunX - 24, sydSunY - 24, 48.0, 48.0))

            // Continuous atmospheric hill silhouette tinted horizontally by column!
            val groundY = py + ph * 0.80
            val hillPath =
                Path2D.Double().apply {
                    moveTo(px.toDouble(), groundY - 12)
                    curveTo(
                        px + pw * 0.22,
                        groundY - 94,
                        px + pw * 0.44,
                        groundY - 18,
                        px + pw * 0.68,
                        groundY - 86,
                    )
                    curveTo(
                        px + pw * 0.82,
                        groundY - 118,
                        px + pw * 0.94,
                        groundY - 40,
                        px + pw.toDouble(),
                        groundY - 32,
                    )
                    lineTo(px + pw.toDouble(), py + ph.toDouble())
                    lineTo(px.toDouble(), py + ph.toDouble())
                    closePath()
                }
            cg.paint =
                LinearGradientPaint(
                    px.toFloat(),
                    0f,
                    (px + pw).toFloat(),
                    0f,
                    floatArrayOf(0f, 0.28f, 0.50f, 0.74f, 1f),
                    arrayOf(
                        Color(156, 114, 126, 115),
                        Color(78, 60, 96, 130),
                        Color(44, 38, 68, 148),
                        Color(126, 152, 166, 108),
                        Color(128, 166, 156, 98),
                    ),
                )
            cg.fill(hillPath)

            // Horizontal continuous ground promenade blended warm dusk -> midnight slate -> sunlit
            // limestone
            cg.paint =
                LinearGradientPaint(
                    px.toFloat(),
                    0f,
                    (px + pw).toFloat(),
                    0f,
                    floatArrayOf(0f, 0.28f, 0.50f, 0.75f, 1f),
                    arrayOf(
                        Color(0xC69A86),
                        Color(0x52425A),
                        Color(0x342D46),
                        Color(0xBEB4A4),
                        Color(0xD8CCB8),
                    ),
                )
            cg.fillRect(px, groundY.toInt(), pw, (py + ph - groundY).toInt() + 2)

            // Subtle tactile flagstones along the world promenade
            cg.color = Color(255, 248, 232, 34)
            for (row in 0..3) {
                val ry = groundY + 4 + row * 24
                var fx = px.toDouble() - (if (row % 2 == 0) 0.0 else 32.0)
                while (fx < px + pw) {
                    cg.fill(RoundRectangle2D.Double(fx + 2, ry, 62.0, 18.0, 5.0, 5.0))
                    fx += 66.0
                }
            }

            // Soft twilight mist ribbon uniting the continuous world skyline
            cg.paint =
                LinearGradientPaint(
                    0f,
                    (groundY - 56).toFloat(),
                    0f,
                    (groundY + 6).toFloat(),
                    floatArrayOf(0f, 0.6f, 1f),
                    arrayOf(
                        Color(255, 242, 226, 0),
                        Color(255, 242, 226, 36),
                        Color(255, 242, 226, 0),
                    ),
                )
            cg.fillRect(px, (groundY - 56).toInt(), pw, 62)

            // World landmarks & regional neighbors — each lit by its EXACT local solar column!
            val worldBuildings =
                listOf(
                    Triple("golden_gate_arch", 0.06, 250.0),
                    Triple("night_diner", 0.16, 198.0),
                    Triple("brooklyn_brownstone_stoop", 0.27, 212.0),
                    Triple("cozy_cinema", 0.36, 198.0),
                    Triple("big_ben_clock_spire", 0.50, 246.0),
                    Triple("london_mews_house", 0.58, 206.0),
                    Triple("mount_fuji_pagoda", 0.71, 254.0),
                    Triple("kyoto_machiya_teahouse", 0.81, 208.0),
                    Triple("sydney_sail_opera", 0.92, 260.0),
                )
            for ((bid, frac, bw) in worldBuildings) {
                val b = pack.byId(bid) ?: continue
                val sample =
                    HorizonTimezonePanorama.sampleSkyColumn(frac.toFloat(), utcMinutes, stops)
                // Warm amber ground spill beneath glowing buildings
                if (sample.nightGlow > 0.15f) {
                    val gx = px + pw * frac
                    val gr = (bw * 0.46).toFloat()
                    cg.paint =
                        RadialGradientPaint(
                            gx.toFloat(),
                            (groundY + 26).toFloat(),
                            gr,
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
                    cg.fill(Ellipse2D.Double(gx - gr, groundY, gr * 2.0, 60.0))
                }
                drawPackBuildingJava2D(
                    cg,
                    b,
                    centerX = px + pw * frac,
                    baselineY = groundY,
                    targetWidth = bw,
                    nightGlow = sample.nightGlow,
                )
            }

            // Real Mirror v3 characters positioned in their friends' home cities!
            val worldFriends =
                listOf(
                    Triple("red_fox", 0.11, "sip_coffee"),
                    Triple("tuxedo_cat", 0.31, "listening_music"),
                    Triple("barn_owl", 0.53, "stargaze"),
                    Triple("shiba_inu", 0.76, "wave_hi"),
                    Triple("koala", 0.90, "walking_stroll"),
                )
            worldFriends.forEachIndexed { idx, (sp, frac, clip) ->
                val sample =
                    HorizonTimezonePanorama.sampleSkyColumn(frac.toFloat(), utcMinutes, stops)
                val pal =
                    when {
                        sample.nightGlow > 0.75f ->
                            HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.TWILIGHT)
                        sample.nightGlow > 0.25f ->
                            HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.GOLDEN_HOUR)
                        else -> HorizonV3ScenePainter.paletteFor(HorizonSkyPhase.DAWN)
                    }
                HorizonV3MirrorComposite.drawMirrorPromenadeFriend(
                    cg,
                    speciesId = sp,
                    activityClipId = clip,
                    cx = px + pw * frac,
                    footY = groundY + 18.0,
                    charHeightPx = 88.0,
                    facingRight = idx % 2 == 0,
                    timeMs = (idx * 260L) % 1000L,
                    label = null,
                    pal = pal,
                    nightLantern = sample.nightGlow > 0.8f,
                )
            }
        } finally {
            cg.dispose()
        }

        // Ultra-quiet hairline city/hour axis below panorama (zero card chrome!)
        for (st in stops) {
            val sx = px + pw * st.xFrac
            g.color = Color(0xC9BBAA)
            g.fillRect(sx.toInt(), py + ph + 8, 1, 14)
            val localMin = HorizonTimezonePanorama.localMinuteOfDay(utcMinutes, st.utcOffsetMinutes)
            val hh = localMin / 60
            val mm = localMin % 60
            val timeStr = String.format("%02d:%02d", hh, mm)
            g.color = Color(0x312329)
            g.font = Font("Noto Serif Display", Font.PLAIN, 22)
            val cw = g.fontMetrics.stringWidth(st.cityLabel)
            g.drawString(st.cityLabel, (sx - cw * 0.5).toInt(), py + ph + 46)
            g.color = Color(0x7B666B)
            g.font = Font("Lato", Font.PLAIN, 15)
            val tw = g.fontMetrics.stringWidth(timeStr)
            g.drawString(timeStr, (sx - tw * 0.5).toInt(), py + ph + 68)
        }

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawPackBuildingJava2D(
        g: Graphics2D,
        b: HorizonPackBuilding,
        centerX: Double,
        baselineY: Double,
        targetWidth: Double,
        nightGlow: Float,
    ) {
        val scale = targetWidth / b.viewBoxW.coerceAtLeast(1f)
        val groundY = pack.groundY.toDouble()
        val bg = g.create() as Graphics2D
        try {
            bg.translate(centerX - b.viewBoxW * scale * 0.5, baselineY - groundY * scale)
            bg.scale(scale, scale)
            for (p in b.primitives) drawPrim(bg, p, 1.0f)
            val glow = nightGlow.coerceIn(0f, 1f)
            if (glow > 0.01f) {
                for (p in b.litPrimitives) drawPrim(bg, p, glow)
            }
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
            is HorizonPackPrimitive.Rect -> {
                if (p.rx > 0f) {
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
                } else {
                    g.fill(
                        java.awt.geom.Rectangle2D.Double(
                            p.x.toDouble(),
                            p.y.toDouble(),
                            p.w.toDouble(),
                            p.h.toDouble(),
                        )
                    )
                }
            }
            is HorizonPackPrimitive.Ellipse -> {
                g.fill(
                    Ellipse2D.Double(
                        (p.cx - p.rx).toDouble(),
                        (p.cy - p.ry).toDouble(),
                        p.rx * 2.0,
                        p.ry * 2.0,
                    )
                )
            }
            is HorizonPackPrimitive.Path -> g.fill(toPath(p.d))
        }
    }

    private fun toPaint(gr: HorizonPackGradient, alphaScale: Float): Paint? {
        if (gr.stops.size < 2) return null
        val sorted = gr.stops.sortedBy { it.offset }
        val fracs = sorted.map { it.offset.coerceIn(0f, 1f) }.toFloatArray()
        for (i in 1 until fracs.size) {
            if (fracs[i] <= fracs[i - 1]) fracs[i] = (fracs[i - 1] + 0.001f).coerceAtMost(1f)
        }
        val cols =
            sorted
                .map { hexToColor(it.hex, (it.alpha * alphaScale).coerceIn(0f, 1f)) ?: return null }
                .toTypedArray()
        return if (gr.isRadial) {
            RadialGradientPaint(gr.x0, gr.y0, gr.radius.coerceAtLeast(0.5f), fracs, cols)
        } else {
            LinearGradientPaint(gr.x0, gr.y0, gr.x1, gr.y1, fracs, cols)
        }
    }

    private fun hexToColor(hex: String, alpha: Float): Color? {
        val s = hex.trim().removePrefix("#")
        if (s.length != 6) return null
        val rgb = s.toIntOrNull(16) ?: return null
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return Color((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF, a)
    }

    private fun argbToColor(argb: Long): Color =
        Color(
            ((argb ushr 16) and 0xFFL).toInt(),
            ((argb ushr 8) and 0xFFL).toInt(),
            (argb and 0xFFL).toInt(),
            ((argb ushr 24) and 0xFFL).toInt(),
        )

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
                'm' -> {
                    val x = cx + (next() ?: break)
                    val y = cy + (next() ?: break)
                    path.moveTo(x, y)
                    cx = x
                    cy = y
                    sx = x
                    sy = y
                    cmd = 'l'
                }
                'L' -> {
                    val x = next() ?: break
                    val y = next() ?: break
                    path.lineTo(x, y)
                    cx = x
                    cy = y
                }
                'l' -> {
                    val x = cx + (next() ?: break)
                    val y = cy + (next() ?: break)
                    path.lineTo(x, y)
                    cx = x
                    cy = y
                }
                'H' -> {
                    val x = next() ?: break
                    path.lineTo(x, cy)
                    cx = x
                }
                'h' -> {
                    val x = cx + (next() ?: break)
                    path.lineTo(x, cy)
                    cx = x
                }
                'V' -> {
                    val y = next() ?: break
                    path.lineTo(cx, y)
                    cy = y
                }
                'v' -> {
                    val y = cy + (next() ?: break)
                    path.lineTo(cx, y)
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
                'q' -> {
                    val x1 = cx + (next() ?: break)
                    val y1 = cy + (next() ?: break)
                    val x = cx + (next() ?: break)
                    val y = cy + (next() ?: break)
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
                'c' -> {
                    val x1 = cx + (next() ?: break)
                    val y1 = cy + (next() ?: break)
                    val x2 = cx + (next() ?: break)
                    val y2 = cy + (next() ?: break)
                    val x = cx + (next() ?: break)
                    val y = cy + (next() ?: break)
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
