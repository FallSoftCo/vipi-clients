package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonBuildingCategory
import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonPackBuilding
import co.fallsoft.vipi.horizon.HorizonPackGradient
import co.fallsoft.vipi.horizon.HorizonPackPrimitive
import co.fallsoft.vipi.horizon.HorizonSkyPhase
import co.fallsoft.vipi.horizon.HorizonWorldBiome
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.Paint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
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
 * Renders all 3 Horizon v4.5 high-DPI studio proof PNGs:
 * 1. `horizon_v45_civic_workplaces_sheet.png` — 18 new Civic, Sacred & Workplace buildings (3×6)
 * 2. `horizon_v45_biomes_nature_proof.png` — Alpine Mountain, Coastal Harbor, Desert Oasis, Rural
 *    Countryside
 * 3. `horizon_v45_biomes_settlements_proof.png` — Suburban, Historic Old Town, Dense Metropolis
 *    (2-layer!), Tropical Rainforest Village
 */
class HorizonV45StudioProofRenderer {
    private val outputDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")

    private val pack by lazy { HorizonBuildingPackCodec.BUILDINGS_PACK_V1 }

    @Test
    fun renderV45StudioProofs() {
        if (!outputDir.exists()) return
        val civicFile = File(outputDir, "horizon_v45_civic_workplaces_sheet.png")
        val natureFile = File(outputDir, "horizon_v45_biomes_nature_proof.png")
        val settlementsFile = File(outputDir, "horizon_v45_biomes_settlements_proof.png")

        renderCivicAndWorkplacesSheet(civicFile)
        renderNatureBiomesSheet(natureFile)
        renderSettlementBiomesSheet(settlementsFile)

        for (f in listOf(civicFile, natureFile, settlementsFile)) {
            assertTrue("Missing or empty proof: ${f.name}", f.isFile && f.length() > 100_000L)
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

    // ---------- Sheet 1: 18 New Civic, Sacred & Workplace Buildings ----------

    private fun renderCivicAndWorkplacesSheet(outFile: File) {
        val w = 1800
        val h = 2820
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)

        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 46)
        g.drawString("Civic, Sacred & Workplaces", 64, 78)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "18 new everyday structures  ·  54 pack buildings (64 total live) in 44.3 KiB gzip",
            64,
            108,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 128, w - 128, 1)

        val buildings =
            pack.byCategory(HorizonBuildingCategory.CIVIC) +
                pack.byCategory(HorizonBuildingCategory.SACRED) +
                pack.byCategory(HorizonBuildingCategory.WORKPLACE)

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
            drawBuildingSpecimenCell(
                g,
                b,
                padX + col * (cellW + gapX),
                topY + row * (cellH + gapY),
                cellW,
                cellH,
            )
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
            cg.clip(RoundRectangle2D.Double(x, y, w, artH, 16.0, 16.0))
            cg.paint =
                LinearGradientPaint(
                    0f,
                    y.toFloat(),
                    0f,
                    (y + artH).toFloat(),
                    floatArrayOf(0f, 0.58f, 0.82f, 1f),
                    arrayOf(Color(0x98BDD4), Color(0xDCE8EA), Color(0xF6EBD8), Color(0xD8CBB6)),
                )
            cg.fillRect(x.toInt(), y.toInt(), w.toInt() + 1, artH.toInt() + 1)
            val groundY = y + artH * 0.86
            cg.color = Color(0xC9B9A2)
            cg.fillRect(x.toInt(), groundY.toInt(), w.toInt() + 1, (y + artH - groundY).toInt() + 2)
            cg.color = Color(0xECE0CE)
            cg.fillRect(x.toInt(), (groundY - 1).toInt(), w.toInt() + 1, 2)
            drawPack(cg, b, x + w * 0.42, groundY, w * 0.72, 0f)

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
                ig.color = Color(0xFFF6D6)
                for ((sx, sy) in listOf(0.16 to 0.18, 0.76 to 0.24, 0.42 to 0.12)) {
                    ig.fill(Ellipse2D.Double(ix + iw * sx, iy + ih * sy, 2.0, 2.0))
                }
                drawPack(ig, b, ix + iw * 0.5, iy + ih * 0.90, iw * 0.84, 1.0f)
            } finally {
                ig.dispose()
            }
            cg.color = Color(255, 248, 232, 95)
            cg.stroke = BasicStroke(1f)
            cg.draw(RoundRectangle2D.Double(ix, iy, iw, ih, 10.0, 10.0))
        } finally {
            cg.dispose()
        }
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 22)
        g.drawString(b.name, x.toInt() + 4, (y + artH + 26).toInt())
        g.color = Color(0x7B666B)
        g.font = Font("Lato", Font.PLAIN, 13)
        g.drawString(
            "${b.category.wireName}  ·  ${b.biomes.sortedBy { it.ordinal }.joinToString(" · ") { it.wireName }}",
            x.toInt() + 4,
            (y + artH + 46).toInt(),
        )
    }

    // ---------- Sheet 2: 4 Nature & Low-Density World Biomes ----------

    private fun renderNatureBiomesSheet(outFile: File) {
        val w = 2240
        val h = 1920
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 46)
        g.drawString("World Biomes — Nature & Pastoral", 64, 74)
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 96, w - 128, 1)

        val stripH = 420.0
        val gap = 32.0
        val y0 = 122.0
        val sw = (w - 128).toDouble()
        drawBiomePanorama(
            g,
            HorizonWorldBiome.ALPINE_MOUNTAIN,
            "Alpine Mountain  ·  sparse elevated chalets, jagged snow peaks, spruce ridge, rocky trail & stream bridge",
            64.0,
            y0,
            sw,
            stripH,
        )
        drawBiomePanorama(
            g,
            HorizonWorldBiome.COASTAL_HARBOR,
            "Coastal Harbor  ·  open ocean horizon, headland lighthouse, sailboats, timber boardwalk & pilings",
            64.0,
            y0 + (stripH + gap),
            sw,
            stripH,
        )
        drawBiomePanorama(
            g,
            HorizonWorldBiome.DESERT_OASIS,
            "Desert Oasis  ·  terracotta dunes, sandstone mesas, date palms, packed-earth plaza & turquoise oasis pool",
            64.0,
            y0 + (stripH + gap) * 2,
            sw,
            stripH,
        )
        drawBiomePanorama(
            g,
            HorizonWorldBiome.RURAL_COUNTRYSIDE,
            "Rural Countryside  ·  wide open rolling farmland, distant windmill, split-rail fence, hay bales & dirt lane",
            64.0,
            y0 + (stripH + gap) * 3,
            sw,
            stripH,
        )
        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    // ---------- Sheet 3: 4 Settlement & High-Density World Biomes ----------

    private fun renderSettlementBiomesSheet(outFile: File) {
        val w = 2240
        val h = 1920
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 46)
        g.drawString("World Biomes — Settlements & Metropolis", 64, 74)
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 96, w - 128, 1)

        val stripH = 420.0
        val gap = 32.0
        val y0 = 122.0
        val sw = (w - 128).toDouble()
        drawBiomePanorama(
            g,
            HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD,
            "Suburban Neighborhood  ·  tree-lined sidewalk, front lawn yards, trimmed hedges, picket walls & benches",
            64.0,
            y0,
            sw,
            stripH,
        )
        drawBiomePanorama(
            g,
            HorizonWorldBiome.HISTORIC_OLD_TOWN,
            "Historic Old Town  ·  shoulder-to-shoulder lanes, steep rooftops, overhead pennants, fan cobbles & fountain",
            64.0,
            y0 + (stripH + gap),
            sw,
            stripH,
        )
        drawBiomePanorama(
            g,
            HorizonWorldBiome.DENSE_METROPOLIS,
            "Dense Metropolis  ·  2-layer vertical towers behind storefronts, 3-plane lit skyline, viaduct, crosswalk & rails",
            64.0,
            y0 + (stripH + gap) * 2,
            sw,
            stripH,
        )
        drawBiomePanorama(
            g,
            HorizonWorldBiome.TROPICAL_RAINFOREST_VILLAGE,
            "Tropical Rainforest Village  ·  misty volcanic peaks, palms, elevated bamboo boardwalk, ferns & lotus pond",
            64.0,
            y0 + (stripH + gap) * 3,
            sw,
            stripH,
        )
        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun drawBiomePanorama(
        g: Graphics2D,
        biome: HorizonWorldBiome,
        caption: String,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
    ) {
        val artH = h - 32.0
        val cg = g.create() as Graphics2D
        try {
            cg.clip(RoundRectangle2D.Double(x, y, w, artH, 18.0, 18.0))
            val groundY = y + artH * 0.78
            when (biome) {
                HorizonWorldBiome.ALPINE_MOUNTAIN -> paintAlpine(cg, x, y, w, artH, groundY)
                HorizonWorldBiome.COASTAL_HARBOR -> paintCoastal(cg, x, y, w, artH, groundY)
                HorizonWorldBiome.DESERT_OASIS -> paintDesert(cg, x, y, w, artH, groundY)
                HorizonWorldBiome.RURAL_COUNTRYSIDE -> paintRural(cg, x, y, w, artH, groundY)
                HorizonWorldBiome.SUBURBAN_NEIGHBORHOOD -> paintSuburban(cg, x, y, w, artH, groundY)
                HorizonWorldBiome.HISTORIC_OLD_TOWN -> paintOldTown(cg, x, y, w, artH, groundY)
                HorizonWorldBiome.DENSE_METROPOLIS -> paintMetropolis(cg, x, y, w, artH, groundY)
                HorizonWorldBiome.TROPICAL_RAINFOREST_VILLAGE ->
                    paintRainforest(cg, x, y, w, artH, groundY)
            }
        } finally {
            cg.dispose()
        }
        g.color = Color(0x46343B)
        g.font = Font("Lato", Font.BOLD, 16)
        g.drawString(caption, x.toInt() + 4, (y + artH + 22).toInt())
    }

    // ---- 1. Alpine Mountain ----
    private fun paintAlpine(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
        gy: Double,
    ) {
        fillSky(g, x, y, w, artH, Color(0x6D9EC4), Color(0xB8D8E6), Color(0xF0EEE6))
        drawSun(g, x + w * 0.78, y + artH * 0.22, 22.0, Color(0xFFF6D6))
        // 3 parallax jagged snow-capped peak layers
        val pFar =
            polyPath(
                listOf(
                    x to gy,
                    x + w * 0.14 to gy - 205,
                    x + w * 0.29 to gy - 82,
                    x + w * 0.45 to gy - 246,
                    x + w * 0.62 to gy - 90,
                    x + w * 0.78 to gy - 218,
                    x + w * 0.92 to gy - 110,
                    x + w to gy - 165,
                    x + w to gy,
                )
            )
        g.color = Color(0x7C94B4)
        g.fill(pFar)
        for ((px, py) in listOf(0.14 to 205.0, 0.45 to 246.0, 0.78 to 218.0)) {
            g.color = Color(0xF6F8FC)
            g.fill(
                polyPath(
                    listOf(
                        x + w * px to gy - py,
                        x + w * (px - 0.055) to gy - py + 74,
                        x + w * (px - 0.015) to gy - py + 52,
                        x + w * (px + 0.01) to gy - py + 72,
                        x + w * (px + 0.055) to gy - py + 70,
                    )
                )
            )
        }
        // Drifting valley mist band
        g.paint =
            LinearGradientPaint(
                0f,
                (gy - 110).toFloat(),
                0f,
                (gy - 20).toFloat(),
                floatArrayOf(0f, 0.5f, 1f),
                arrayOf(
                    Color(246, 248, 252, 0),
                    Color(246, 248, 252, 130),
                    Color(246, 248, 252, 0),
                ),
            )
        g.fillRect(x.toInt(), (gy - 110).toInt(), w.toInt(), 90)
        // Dense jagged evergreen spruce ridge
        drawSpruceLine(g, x, w, gy - 8, 42, Color(0x36584C), 52.0)
        drawSpruceLine(g, x + 22, w, gy + 4, 34, Color(0x28463C), 38.0)
        // Elevated grassy alpine terrace shelves firmly grounding buildings
        g.color = Color(0x527658)
        g.fill(Ellipse2D.Double(x + w * 0.14, gy - 26, w * 0.16, 26.0))
        g.fill(Ellipse2D.Double(x + w * 0.66, gy - 36, w * 0.17, 30.0))
        pack.byId("swiss_alpine_chalet")?.let {
            drawPack(g, it, x + w * 0.22, gy - 16, 238.0, 0.1f)
        }
        pack.byId("village_church")?.let { drawPack(g, it, x + w * 0.74, gy - 26, 244.0, 0.1f) }
        // Rocky mountain trail + wooden bridge over alpine stream
        g.color = Color(0x9C9282)
        g.fillRect(x.toInt(), gy.toInt(), w.toInt(), (y + artH - gy).toInt() + 2)
        g.color = Color(0x64A6BC)
        g.fill(
            polyPath(
                listOf(
                    x + w * 0.44 to gy - 2,
                    x + w * 0.56 to gy - 2,
                    x + w * 0.62 to y + artH,
                    x + w * 0.39 to y + artH,
                )
            )
        )
        g.color = Color(0xC2ECFA)
        for (i in 0..4) g.fillRect(
            (x + w * 0.47 + (i % 2) * 32).toInt(),
            (gy + 12 + i * 14).toInt(),
            42,
            3,
        )
        // Wooden rail footbridge
        g.color = Color(0x8E6440)
        g.fillRect((x + w * 0.41).toInt(), (gy - 4).toInt(), (w * 0.19).toInt(), 20)
        g.color = Color(0x64442C)
        g.fillRect((x + w * 0.41).toInt(), (gy - 18).toInt(), (w * 0.19).toInt(), 4)
        for (i in 0..5) g.fillRect(
            (x + w * 0.415 + i * w * 0.035).toInt(),
            (gy - 18).toInt(),
            4,
            22,
        )
        // Ground boulders
        for ((bx, br) in listOf(0.08 to 14.0, 0.34 to 11.0, 0.88 to 16.0)) {
            g.color = Color(0x7B7878)
            g.fill(Ellipse2D.Double(x + w * bx, gy + 18, br * 2.2, br * 1.1))
        }
        drawFriend(
            g,
            "snow_leopard",
            "walking_stroll",
            x + w * 0.49,
            gy + 8,
            76.0,
            true,
            0,
            HorizonSkyPhase.DAWN,
        )
        drawFriend(
            g,
            "grizzly_bear",
            "sip_coffee",
            x + w * 0.30,
            gy + 16,
            78.0,
            false,
            240,
            HorizonSkyPhase.DAWN,
        )
    }

    // ---- 2. Coastal Harbor ----
    private fun paintCoastal(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
        gy: Double,
    ) {
        fillSky(g, x, y, w, artH, Color(0x6EAAC8), Color(0xBCE0EA), Color(0xF6EFE2))
        drawSun(g, x + w * 0.18, y + artH * 0.24, 24.0, Color(0xFFF6D2))
        // Open ocean horizon band + shimmer lines
        val seaY = gy - 72
        g.paint =
            LinearGradientPaint(
                0f,
                seaY.toFloat(),
                0f,
                (y + artH).toFloat(),
                floatArrayOf(0f, 0.5f, 1f),
                arrayOf(Color(0x5296B6), Color(0x3D7E9E), Color(0x2B5E78)),
            )
        g.fillRect(x.toInt(), seaY.toInt(), w.toInt(), (y + artH - seaY).toInt() + 2)
        g.color = Color(255, 250, 232, 95)
        for (i in 0..16) g.fillRect(
            (x + ((i * 157 + 20) % 980) / 1000.0 * w).toInt(),
            (seaY + 8 + (i % 5) * 14).toInt(),
            56 + (i % 3) * 28,
            3,
        )
        // Rocky headland cliff + striped lighthouse
        g.color = Color(0x6F8476)
        g.fill(
            Path2D.Double().apply {
                moveTo(x + w * 0.80, seaY + 12)
                quadTo(x + w * 0.90, seaY - 98, x + w, seaY - 56)
                lineTo(x + w, seaY + 34)
                lineTo(x + w * 0.80, seaY + 34)
                closePath()
            }
        )
        val lx = x + w * 0.90
        val ly = seaY - 72
        g.color = Color(0xFAF4E8)
        g.fill(polyPath(listOf(lx - 10 to ly, lx + 10 to ly, lx + 6 to ly - 58, lx - 6 to ly - 58)))
        g.color = Color(0xC84E42)
        g.fillRect((lx - 8).toInt(), (ly - 34).toInt(), 16, 12)
        g.fillRect((lx - 7).toInt(), (ly - 62).toInt(), 14, 6)
        g.color = Color(0xFFEFA8)
        g.fill(Ellipse2D.Double(lx - 5, ly - 56, 10.0, 6.0))
        g.color = Color(255, 244, 190, 42)
        g.fill(polyPath(listOf(lx - 5 to ly - 54, lx - 160 to ly - 76, lx - 160 to ly - 32)))
        // Tiny distant sailboats & gulls
        for ((sx, sy) in listOf(0.12 to seaY + 6, 0.36 to seaY + 14, 0.68 to seaY + 8)) {
            g.color = Color(0xFAF6EE)
            g.fill(
                polyPath(listOf(x + w * sx to sy, x + w * sx + 14 to sy, x + w * sx + 4 to sy - 24))
            )
            g.color = Color(0x6A4E42)
            g.fillRect((x + w * sx - 4).toInt(), sy.toInt(), 20, 4)
        }
        g.color = Color(0x3B4A58)
        g.stroke = BasicStroke(1.8f)
        for ((gx, gy0) in listOf(0.28 to y + 72, 0.33 to y + 86, 0.64 to y + 66)) {
            g.draw(
                Path2D.Double().apply {
                    moveTo(x + w * gx - 8, gy0)
                    quadTo(x + w * gx - 3, gy0 - 5, x + w * gx, gy0)
                    quadTo(x + w * gx + 3, gy0 - 5, x + w * gx + 8, gy0)
                }
            )
        }
        // Weathered timber boardwalk pier & pilings above ocean water
        for (px in 0..16) {
            g.color = Color(0x4E382C)
            g.fillRect((x + 36 + px * w * 0.06).toInt(), (gy + 16).toInt(), 14, 58)
        }
        g.color = Color(0xAD865E)
        g.fillRect(x.toInt(), gy.toInt(), w.toInt(), 22)
        g.color = Color(0x886444)
        for (i in 0..46) g.fillRect((x + i * 48).toInt(), gy.toInt(), 2, 22)
        pack.byId("nordic_fjord_boathouse")?.let {
            drawPack(g, it, x + w * 0.16, gy + 2, 232.0, 0.15f)
        }
        pack.byId("harbor_warehouse")?.let { drawPack(g, it, x + w * 0.44, gy + 2, 238.0, 0.15f) }
        pack.byId("santorini_cycladic_dome")?.let {
            drawPack(g, it, x + w * 0.72, gy + 2, 224.0, 0.0f)
        }
        drawFriend(
            g,
            "sea_otter",
            "sip_coffee",
            x + w * 0.30,
            gy + 14,
            76.0,
            true,
            120,
            HorizonSkyPhase.DAWN,
        )
        drawFriend(
            g,
            "emperor_penguin",
            "wave_hi",
            x + w * 0.58,
            gy + 14,
            72.0,
            false,
            380,
            HorizonSkyPhase.DAWN,
        )
    }

    // ---- 3. Desert Oasis ----
    private fun paintDesert(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
        gy: Double,
    ) {
        fillSky(g, x, y, w, artH, Color(0x829EC0), Color(0xE8B892), Color(0xFCE2BC))
        drawSun(g, x + w * 0.64, y + artH * 0.25, 30.0, Color(0xFFF2BE))
        // Flat-topped sandstone mesas
        g.color = Color(0xC27854)
        g.fill(
            polyPath(
                listOf(
                    x + w * 0.04 to gy,
                    x + w * 0.10 to gy - 118,
                    x + w * 0.26 to gy - 118,
                    x + w * 0.33 to gy,
                )
            )
        )
        g.color = Color(0xAE6446)
        g.fill(
            polyPath(
                listOf(
                    x + w * 0.72 to gy,
                    x + w * 0.78 to gy - 98,
                    x + w * 0.94 to gy - 98,
                    x + w * 0.99 to gy,
                )
            )
        )
        // Layered sweeping terracotta dunes
        g.color = Color(0xDF9C6C)
        g.fill(
            Path2D.Double().apply {
                moveTo(x, gy - 32)
                curveTo(x + w * 0.28, gy - 102, x + w * 0.56, gy - 18, x + w, gy - 72)
                lineTo(x + w, gy)
                lineTo(x, gy)
                closePath()
            }
        )
        g.color = Color(0xECBA84)
        g.fill(
            Path2D.Double().apply {
                moveTo(x, gy - 8)
                curveTo(x + w * 0.34, gy - 54, x + w * 0.68, gy - 6, x + w, gy - 34)
                lineTo(x + w, gy)
                lineTo(x, gy)
                closePath()
            }
        )
        // Warm packed-earth plaza + shimmering turquoise oasis pool
        g.color = Color(0xCE9B6E)
        g.fillRect(x.toInt(), gy.toInt(), w.toInt(), (y + artH - gy).toInt() + 2)
        g.color = Color(0x4AA4A8)
        g.fill(Ellipse2D.Double(x + w * 0.36, gy + 16, w * 0.28, 42.0))
        g.color = Color(0xA4EAE6)
        g.fillRect((x + w * 0.42).toInt(), (gy + 32).toInt(), 96, 3)
        g.fillRect((x + w * 0.49).toInt(), (gy + 44).toInt(), 64, 2)
        // Tall curving date palms rooted on sandy hummocks + clay amphora urns
        for (px in listOf(0.35, 0.64)) {
            g.color = Color(0xBC8A60)
            g.fill(Ellipse2D.Double(x + w * px - 22, gy + 8, 44.0, 14.0))
            drawDatePalm(g, x + w * px, gy + 14, 134.0)
        }
        for (ux in listOf(0.24, 0.77)) {
            g.color = Color(0xB86244)
            g.fill(Ellipse2D.Double(x + w * ux - 6, gy + 8, 12.0, 15.0))
            g.color = Color(0xD47C5A)
            g.fillRect((x + w * ux - 4).toInt(), (gy + 4).toInt(), 8, 4)
        }
        pack.byId("moroccan_courtyard_riad")?.let {
            drawPack(g, it, x + w * 0.16, gy + 4, 232.0, 0.25f)
        }
        pack.byId("neighborhood_mosque")?.let {
            drawPack(g, it, x + w * 0.50, gy - 2, 238.0, 0.25f)
        }
        pack.byId("marrakech_souk_arch")?.let {
            drawPack(g, it, x + w * 0.84, gy + 4, 232.0, 0.25f)
        }
        drawFriend(
            g,
            "fennec_fox",
            "walking_stroll",
            x + w * 0.29,
            gy + 18,
            74.0,
            true,
            0,
            HorizonSkyPhase.GOLDEN_HOUR,
        )
        drawFriend(
            g,
            "red_fox",
            "sip_coffee",
            x + w * 0.72,
            gy + 18,
            76.0,
            false,
            300,
            HorizonSkyPhase.GOLDEN_HOUR,
        )
    }

    // ---- 4. Rural Countryside ----
    private fun paintRural(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
        gy: Double,
    ) {
        fillSky(g, x, y, w, artH, Color(0x78B0CE), Color(0xC6E2EA), Color(0xF6F2E4))
        drawSun(g, x + w * 0.28, y + artH * 0.22, 24.0, Color(0xFFF6DC))
        // Wide rolling patchwork farmland hills
        g.color = Color(0x98B87C)
        g.fill(
            Path2D.Double().apply {
                moveTo(x, gy - 54)
                curveTo(x + w * 0.28, gy - 146, x + w * 0.60, gy - 22, x + w, gy - 88)
                lineTo(x + w, gy)
                lineTo(x, gy)
                closePath()
            }
        )
        g.color = Color(0xD8BE74)
        g.fill(
            Path2D.Double().apply {
                moveTo(x, gy - 22)
                curveTo(x + w * 0.34, gy - 90, x + w * 0.66, gy - 8, x + w, gy - 44)
                lineTo(x + w, gy)
                lineTo(x, gy)
                closePath()
            }
        )
        g.color = Color(0x7CA066)
        g.fill(
            Path2D.Double().apply {
                moveTo(x, gy - 8)
                curveTo(x + w * 0.24, gy - 32, x + w * 0.76, gy - 4, x + w, gy - 24)
                lineTo(x + w, gy)
                lineTo(x, gy)
                closePath()
            }
        )
        // Distant wooden windmill & cypress silhouettes
        val wx = x + w * 0.50
        val wy = gy - 68
        g.color = Color(0xB89878)
        g.fill(polyPath(listOf(wx - 10 to wy + 44, wx + 10 to wy + 44, wx + 5 to wy, wx - 5 to wy)))
        // Tapered wooden windmill sails
        g.color = Color(0xF6ECD6)
        for (a in listOf(0.5, 2.07, 3.64, 5.21)) {
            val ex = wx + cos(a) * 34
            val ey = wy + 2 + sin(a) * 34
            val px1 = -sin(a) * 4.5
            val py1 = cos(a) * 4.5
            g.fill(polyPath(listOf(wx to wy + 2, ex + px1 to ey + py1, ex - px1 to ey - py1)))
        }
        // Winding warm dirt country lane + grass verge + wildflowers + split-rail fence
        g.color = Color(0x6E8E58)
        g.fillRect(x.toInt(), gy.toInt(), w.toInt(), (y + artH - gy).toInt() + 2)
        g.color = Color(0xCBB286)
        g.fillRect(x.toInt(), (gy + 6).toInt(), w.toInt(), 38)
        g.color = Color(0x886444)
        g.fillRect(x.toInt(), (gy - 18).toInt(), w.toInt(), 4)
        g.fillRect(x.toInt(), (gy - 8).toInt(), w.toInt(), 4)
        var fx = x + 16
        while (fx < x + w) {
            g.fillRect(fx.toInt(), (gy - 24).toInt(), 6, 30)
            fx += 92
        }
        // Golden hay bales
        for (hx in listOf(0.39, 0.42, 0.62)) {
            g.color = Color(0xDFB652)
            g.fill(Ellipse2D.Double(x + w * hx, gy - 8, 28.0, 20.0))
        }
        for (i in 0..42) {
            val fx = x + ((i * 211 + 37) % 980) / 1000.0 * w
            val fy = gy + 48 + ((i * 73) % 24)
            g.color =
                if (i % 3 == 0) Color(0xF8D4C2)
                else if (i % 3 == 1) Color(0xF8E68C) else Color(0xFFF6F2)
            g.fill(Ellipse2D.Double(fx, fy, 5.5, 5.5))
        }
        // Very sparse hero structures (HUGE breathing room!)
        pack.byId("farmhouse_barn")?.let { drawPack(g, it, x + w * 0.22, gy + 4, 258.0, 0.0f) }
        pack.byId("artisan_woodshop")?.let { drawPack(g, it, x + w * 0.78, gy + 4, 240.0, 0.0f) }
        drawFriend(
            g,
            "cottontail_rabbit",
            "walking_stroll",
            x + w * 0.46,
            gy + 24,
            76.0,
            true,
            0,
            HorizonSkyPhase.DAWN,
        )
        drawFriend(
            g,
            "corgi",
            "wave_hi",
            x + w * 0.60,
            gy + 24,
            74.0,
            false,
            300,
            HorizonSkyPhase.DAWN,
        )
    }

    // ---- 5. Suburban Neighborhood ----
    private fun paintSuburban(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
        gy: Double,
    ) {
        fillSky(g, x, y, w, artH, Color(0x7E96B8), Color(0xE6AE90), Color(0xFCE4BE))
        drawSun(g, x + w * 0.76, y + artH * 0.24, 22.0, Color(0xFFF4CE))
        // Soft hills with distant pitched rooftops
        g.color = Color(0x98B094)
        g.fill(
            Path2D.Double().apply {
                moveTo(x, gy - 26)
                curveTo(x + w * 0.30, gy - 84, x + w * 0.66, gy - 12, x + w, gy - 54)
                lineTo(x + w, gy)
                lineTo(x, gy)
                closePath()
            }
        )
        // Lush front lawn grass strips behind sidewalk + trimmed cedar hedges
        g.color = Color(0x6E905C)
        g.fillRect(x.toInt(), (gy - 14).toInt(), w.toInt(), 20)
        var hx = x
        var idx = 0
        while (hx < x + w) {
            g.color = if (idx % 2 == 0) Color(0x52764C) else Color(0x6A905C)
            g.fill(Ellipse2D.Double(hx, gy - 22, 42.0, 26.0))
            hx += 30
            idx++
        }
        // Even neighborhood sidewalk + front garden picket fences
        g.color = Color(0xD8D0C2)
        g.fillRect(x.toInt(), (gy + 6).toInt(), w.toInt(), 42)
        g.color = Color(0xC2B8A8)
        for (i in 0..32) g.fillRect((x + i * 70).toInt(), (gy + 6).toInt(), 2, 42)
        g.color = Color(0x6A8C58)
        g.fillRect(x.toInt(), (gy + 48).toInt(), w.toInt(), (y + artH - gy - 48).toInt() + 2)
        // Warm flowering neighborhood trees framing the yards
        for (tx in listOf(0.05, 0.27, 0.50, 0.74, 0.95)) {
            g.color = Color(0x6C4A36)
            g.fillRect((x + w * tx - 4).toInt(), (gy - 48).toInt(), 8, 42)
            g.color = Color(0x4E724C)
            g.fill(Ellipse2D.Double(x + w * tx - 30, gy - 84, 60.0, 48.0))
            g.color = Color(0x789C66)
            g.fill(Ellipse2D.Double(x + w * tx - 20, gy - 90, 38.0, 30.0))
        }
        for ((bid, fx) in
            listOf(
                "neighborhood_school" to 0.14,
                "post_office" to 0.38,
                "neighborhood_bakery" to 0.62,
                "town_hall" to 0.86,
            )) {
            pack.byId(bid)?.let { drawPack(g, it, x + w * fx, gy - 4, 232.0, 0.38f) }
        }
        // Vintage warm streetlamps & wooden park benches
        for (lx in listOf(0.26, 0.50, 0.74)) drawLamp(g, x + w * lx, gy + 8, 76.0, false)
        drawFriend(
            g,
            "shiba_inu",
            "walking_stroll",
            x + w * 0.30,
            gy + 24,
            76.0,
            true,
            0,
            HorizonSkyPhase.GOLDEN_HOUR,
        )
        drawFriend(
            g,
            "tuxedo_cat",
            "reading_book",
            x + w * 0.54,
            gy + 24,
            76.0,
            false,
            200,
            HorizonSkyPhase.GOLDEN_HOUR,
        )
    }

    // ---- 6. Historic Old Town ----
    private fun paintOldTown(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
        gy: Double,
    ) {
        fillSky(g, x, y, w, artH, Color(0x70688E), Color(0xD48A82), Color(0xF8D2AC))
        // Steep medieval terracotta roofline backdrop
        var rx = x
        var i = 0
        while (rx < x + w) {
            val rw = 82.0 + (i % 3) * 24
            val rh = 110.0 + (i % 4) * 28
            g.color = Color(if (i % 2 == 0) 0x8F5652 else 0x6D4E5E)
            g.fill(
                polyPath(
                    listOf(
                        rx to gy,
                        rx to gy - rh,
                        rx + rw * 0.5 to gy - rh - 36,
                        rx + rw to gy - rh,
                        rx + rw to gy,
                    )
                )
            )
            g.color = Color(255, 224, 146, 130)
            g.fillRect((rx + rw * 0.42).toInt(), (gy - rh - 8).toInt(), 10, 12)
            rx += rw * 0.82
            i++
        }
        // Fan-pattern cobblestone pedestrian square
        g.color = Color(0xB8A69A)
        g.fillRect(x.toInt(), gy.toInt(), w.toInt(), (y + artH - gy).toInt() + 2)
        g.color = Color(255, 246, 234, 48)
        for (row in 0..3) {
            var cx = x - (row % 2) * 18
            while (cx < x + w) {
                g.fill(RoundRectangle2D.Double(cx, gy + 4 + row * 16, 30.0, 12.0, 6.0, 6.0))
                cx += 34
            }
        }
        // Shoulder-to-shoulder tight overlapping historic row!
        val row =
            listOf(
                "lisbon_azulejo_townhouse" to 0.09,
                "kyoto_machiya_teahouse" to 0.25,
                "corner_bookshop" to 0.41,
                "heritage_synagogue" to 0.58,
                "london_mews_house" to 0.74,
                "cozy_cinema" to 0.90,
            )
        for ((bid, fx) in row) pack.byId(bid)?.let {
            drawPack(g, it, x + w * fx, gy + 2, 242.0, 0.62f)
        }
        // Swooping festoon lanterns overhead
        val wire =
            Path2D.Double().apply {
                moveTo(x + w * 0.08, gy - 148)
                quadTo(x + w * 0.50, gy - 102, x + w * 0.92, gy - 148)
            }
        g.color = Color(68, 48, 52, 130)
        g.stroke = BasicStroke(1.6f)
        g.draw(wire)
        for (b in 1..15) {
            val t = b / 16.0
            val inv = 1.0 - t
            val bx =
                inv * inv * (x + w * 0.08) + 2 * inv * t * (x + w * 0.50) + t * t * (x + w * 0.92)
            val by = inv * inv * (gy - 148) + 2 * inv * t * (gy - 102) + t * t * (gy - 148)
            g.color = Color(255, 224, 146, 175)
            g.fill(Ellipse2D.Double(bx - 6, by - 6, 12.0, 12.0))
            g.color = Color(0xFFF6DC)
            g.fill(Ellipse2D.Double(bx - 2.6, by - 2.6, 5.2, 5.2))
        }
        drawFriend(
            g,
            "barn_owl",
            "walking_stroll",
            x + w * 0.34,
            gy + 20,
            76.0,
            true,
            0,
            HorizonSkyPhase.GOLDEN_HOUR,
        )
        drawFriend(
            g,
            "red_panda",
            "sip_coffee",
            x + w * 0.66,
            gy + 20,
            76.0,
            false,
            360,
            HorizonSkyPhase.GOLDEN_HOUR,
        )
    }

    // ---- 7. Dense Metropolis (TRUE 2-LAYER STACKED VERTICAL CITY!) ----
    private fun paintMetropolis(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
        gy: Double,
    ) {
        fillSky(g, x, y, w, artH, Color(0x18152E), Color(0x2E2448), Color(0x6C4E6E))
        // 3-plane lit skyscraper skyline backdrop
        for ((alpha, baseCol, step) in
            listOf(Triple(150, 0x262040, 18), Triple(215, 0x1D1936, 14))) {
            val bw = w / step
            for (i in 0 until step) {
                val bh = 110 + ((i * 67 + alpha) % 145)
                g.color = Color(baseCol)
                g.fillRect((x + i * bw).toInt(), (gy - bh).toInt(), bw.toInt() + 2, bh)
                g.color = Color(255, 218, 142, 110)
                for (wy in 0..6) for (wx in 0..2) {
                    if ((i + wy * 3 + wx) % 3 == 0)
                        g.fillRect(
                            (x + i * bw + 12 + wx * 28).toInt(),
                            (gy - bh + 18 + wy * 20).toInt(),
                            10,
                            12,
                        )
                }
            }
        }
        // Back layer: VARIED tall vertical workplaces, civic icons & skyline sail!
        val backRow =
            listOf(
                Triple("modern_office_tower", 0.08, 250.0),
                Triple("university_hall", 0.25, 258.0),
                Triple("sagrada_spires", 0.42, 238.0),
                Triple("community_hospital", 0.59, 252.0),
                Triple("modern_office_tower", 0.77, 294.0),
                Triple("marina_skyline_sail", 0.93, 256.0),
            )
        for ((bid, fx, bw) in backRow) pack.byId(bid)?.let {
            drawPack(g, it, x + w * fx, gy - 20, bw, 1.0f)
        }
        // Front layer: TIGHT street-level storefronts & civic services!
        val frontRow =
            listOf(
                "fire_station" to 0.14,
                "creative_tech_studio" to 0.31,
                "medical_pharmacy" to 0.49,
                "tech_research_lab" to 0.68,
                "night_diner" to 0.85,
            )
        for ((bid, fx) in frontRow) pack.byId(bid)?.let {
            drawPack(g, it, x + w * fx, gy + 4, 214.0, 1.0f)
        }
        // Wide granite avenue + crosswalk bands + gleaming dual streetcar rails
        g.color = Color(0x232032)
        g.fillRect(x.toInt(), gy.toInt(), w.toInt(), (y + artH - gy).toInt() + 2)
        g.color = Color(240, 236, 224, 150)
        for (s in 0..4) g.fillRect((x + w * 0.44).toInt(), (gy + 10 + s * 11).toInt(), 58, 6)
        g.color = Color(196, 214, 236, 125)
        g.fillRect(x.toInt(), (gy + 34).toInt(), w.toInt(), 2)
        g.fillRect(x.toInt(), (gy + 44).toInt(), w.toInt(), 2)
        for (lx in listOf(0.10, 0.28, 0.52, 0.72, 0.92)) drawLamp(g, x + w * lx, gy + 4, 82.0, true)
        drawFriend(
            g,
            "raven",
            "listening_music",
            x + w * 0.22,
            gy + 18,
            76.0,
            true,
            0,
            HorizonSkyPhase.TWILIGHT,
            true,
        )
        drawFriend(
            g,
            "tuxedo_cat",
            "walking_stroll",
            x + w * 0.46,
            gy + 18,
            76.0,
            true,
            240,
            HorizonSkyPhase.TWILIGHT,
            true,
        )
        drawFriend(
            g,
            "shiba_inu",
            "wave_hi",
            x + w * 0.74,
            gy + 18,
            74.0,
            false,
            120,
            HorizonSkyPhase.TWILIGHT,
            true,
        )
    }

    // ---- 8. Tropical Rainforest Village ----
    private fun paintRainforest(
        g: Graphics2D,
        x: Double,
        y: Double,
        w: Double,
        artH: Double,
        gy: Double,
    ) {
        fillSky(g, x, y, w, artH, Color(0x4E8E88), Color(0x8CC4B4), Color(0xDFECE0))
        // Dramatic misty emerald volcanic peaks
        g.color = Color(0x3B7662)
        g.fill(
            Path2D.Double().apply {
                moveTo(x, gy)
                quadTo(x + w * 0.22, gy - 230, x + w * 0.44, gy - 62)
                quadTo(x + w * 0.68, gy - 246, x + w, gy - 44)
                lineTo(x + w, gy)
                closePath()
            }
        )
        g.paint =
            LinearGradientPaint(
                0f,
                (gy - 110).toFloat(),
                0f,
                (gy - 18).toFloat(),
                floatArrayOf(0f, 0.5f, 1f),
                arrayOf(
                    Color(224, 242, 232, 0),
                    Color(224, 242, 232, 128),
                    Color(224, 242, 232, 0),
                ),
            )
        g.fillRect(x.toInt(), (gy - 110).toInt(), w.toInt(), 92)
        // Dense layered emerald jungle canopy
        var cx = x - 20
        var i = 0
        while (cx < x + w + 40) {
            g.color = Color(if (i % 2 == 0) 0x26543E else 0x356A4C)
            g.fill(Ellipse2D.Double(cx, gy - 72 - (i % 3) * 18, 92.0, 92.0))
            cx += 62
            i++
        }
        for (px in listOf(0.06, 0.36, 0.66, 0.94)) drawDatePalm(
            g,
            x + w * px,
            gy + 10,
            148.0,
            "#386842",
        )
        // Elevated woven timber boardwalk above dark-emerald ferns & lotus pond
        g.color = Color(0x1C3A32)
        g.fillRect(x.toInt(), gy.toInt(), w.toInt(), (y + artH - gy).toInt() + 2)
        g.color = Color(0x3B786C)
        g.fill(Ellipse2D.Double(x + w * 0.26, gy + 24, w * 0.48, 42.0))
        for (lx in listOf(0.36, 0.52, 0.66)) {
            g.color = Color(0x3A7448)
            g.fill(Ellipse2D.Double(x + w * lx - 10, gy + 39, 32.0, 12.0))
            g.color = Color(0xF6B6CA)
            g.fill(Ellipse2D.Double(x + w * lx, gy + 38, 12.0, 8.0))
            g.color = Color(0xFFE696)
            g.fill(Ellipse2D.Double(x + w * lx + 4, gy + 40, 4.0, 3.0))
        }
        g.color = Color(0x8C6442)
        g.fillRect(x.toInt(), gy.toInt(), w.toInt(), 20)
        g.color = Color(0x64462E)
        for (s in 0..42) g.fillRect((x + s * 52).toInt(), gy.toInt(), 2, 20)
        pack.byId("eastern_temple")?.let { drawPack(g, it, x + w * 0.18, gy + 2, 240.0, 0.35f) }
        pack.byId("hindu_mandir")?.let { drawPack(g, it, x + w * 0.50, gy + 2, 232.0, 0.35f) }
        pack.byId("greenhouse_conservatory")?.let {
            drawPack(g, it, x + w * 0.82, gy + 2, 224.0, 0.35f)
        }
        // Warm tropical fireflies
        for (i in 0..14) {
            val fx = x + ((i * 193 + 41) % 980) / 1000.0 * w
            val fy = gy - 12 - (i % 4) * 34
            g.color = Color(255, 238, 152, 180)
            g.fill(Ellipse2D.Double(fx, fy, 5.5, 5.5))
        }
        drawFriend(
            g,
            "tree_frog",
            "wave_hi",
            x + w * 0.35,
            gy + 14,
            72.0,
            true,
            0,
            HorizonSkyPhase.DAWN,
        )
        drawFriend(
            g,
            "koala",
            "idle_alive",
            x + w * 0.64,
            gy + 14,
            76.0,
            false,
            240,
            HorizonSkyPhase.DAWN,
        )
    }

    // ---- Shared miniature art helpers ----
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

    private fun drawSun(g: Graphics2D, cx: Double, cy: Double, r: Double, core: Color) {
        val hr = (r * 4.8).toFloat()
        g.paint =
            RadialGradientPaint(
                cx.toFloat(),
                cy.toFloat(),
                hr,
                floatArrayOf(0f, 0.45f, 1f),
                arrayOf(
                    Color(core.red, core.green, core.blue, 165),
                    Color(core.red, core.green, core.blue, 44),
                    Color(core.red, core.green, core.blue, 0),
                ),
            )
        g.fill(Ellipse2D.Double(cx - hr, cy - hr, hr * 2.0, hr * 2.0))
        g.color = core
        g.fill(Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2))
    }

    private fun drawSpruceLine(
        g: Graphics2D,
        x: Double,
        w: Double,
        gy: Double,
        count: Int,
        col: Color,
        maxH: Double,
    ) {
        val step = w / count
        for (i in 0..count) {
            val tx = x + i * step
            val th = maxH * (0.72 + (i % 4) * 0.14)
            g.color = Color(0x4E3C34)
            g.fillRect((tx - 3).toInt(), (gy - 12).toInt(), 6, 14)
            g.color = col
            g.fill(polyPath(listOf(tx - 19 to gy - 6, tx to gy - th * 0.68, tx + 19 to gy - 6)))
            g.fill(
                polyPath(
                    listOf(tx - 14 to gy - th * 0.36, tx to gy - th, tx + 14 to gy - th * 0.36)
                )
            )
        }
    }

    private fun drawDatePalm(
        g: Graphics2D,
        bx: Double,
        by: Double,
        h: Double,
        leafHex: String = "#4E7848",
    ) {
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

    private fun drawLamp(g: Graphics2D, lx: Double, gy: Double, h: Double, isNight: Boolean) {
        val ly = gy - h
        g.color = if (isNight) Color(0x161224) else Color(0x463638)
        g.stroke = BasicStroke(3f)
        g.draw(Line2D.Double(lx, gy, lx, ly))
        val hr = 36f
        g.paint =
            RadialGradientPaint(
                lx.toFloat(),
                ly.toFloat(),
                hr,
                floatArrayOf(0f, 1f),
                arrayOf(Color(255, 224, 152, if (isNight) 195 else 115), Color(255, 224, 152, 0)),
            )
        g.fill(Ellipse2D.Double(lx - hr, ly - hr, hr * 2.0, hr * 2.0))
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

    private fun polyPath(pts: List<Pair<Double, Double>>): Path2D.Double =
        Path2D.Double().apply {
            moveTo(pts[0].first, pts[0].second)
            for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
            closePath()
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
