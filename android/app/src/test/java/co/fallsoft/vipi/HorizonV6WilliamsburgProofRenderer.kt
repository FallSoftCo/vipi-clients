package co.fallsoft.vipi

import co.fallsoft.vipi.horizon.HorizonPackGradient
import co.fallsoft.vipi.horizon.HorizonPackPrimitive
import co.fallsoft.vipi.horizon.HorizonPlaceScene
import co.fallsoft.vipi.horizon.HorizonPlaceScenePackCodec
import co.fallsoft.vipi.horizon.HorizonSkyPhase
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dedicated full-bleed hero proof renderer for **#001 NYC · Brooklyn · Williamsburg** ALONE:
 * - Top panel: Golden Hour (`17:45`) full wide scene
 * - Middle panel: Twilight / Blue Hour (`20:15`) full wide scene
 * - Bottom row: THREE 2.5× zoomed detail crops (Bridge + 1WTC + Ferry | Domino Refinery + Fire
 *   Escapes + Water Tower | Waterfront Café/Vinyl + London Plane Trees + Mirror Characters)
 */
class HorizonV6WilliamsburgProofRenderer {
    private val outputDir =
        File("/home/ai/.gemini/antigravity-cli/brain/28031b9e-85e0-4e30-88df-d2c4d9891035")
    private val pack by lazy { HorizonPlaceScenePackCodec.PLACE_SCENES_V1 }

    @Test
    fun renderWilliamsburgHeroProof() {
        if (!outputDir.exists()) return
        val scene = pack.byId("us/nyc/brooklyn/williamsburg")
        assertNotNull(scene)
        val outFile = File(outputDir, "biome_001_williamsburg_hero_proof.png")
        renderSheet(scene!!, outFile)
        assertTrue(outFile.isFile && outFile.length() > 300_000L)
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

    private fun renderSheet(scene: HorizonPlaceScene, outFile: File) {
        val w = 2400
        val h = 2320
        val (img, g) = newCanvas(w, h)
        g.color = Color(0xF6F0E6)
        g.fillRect(0, 0, w, h)

        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 50)
        g.drawString("001 · New York City · Brooklyn · Williamsburg", 64, 78)
        g.color = Color(0x745E64)
        g.font = Font("Lato", Font.PLAIN, 18)
        g.drawString(
            "${scene.totalPrimitives()} lineless gouache primitives · 8 parallax layers · Golden Hour & Blue Hour + 2.5× detail inspection crops",
            64,
            110,
        )
        g.color = Color(0xD8CCB9)
        g.fillRect(64, 130, w - 128, 1)

        val panelW = 2272.0
        val panelH = (panelW * scene.viewBoxH / scene.viewBoxW) // ~757 px (exact 3:1!)
        // Panel 1: Golden Hour (17:45)
        drawWidePanel(g, scene, 64.0, 158.0, panelW, panelH, isTwilight = false)
        drawPanelLabel(
            g,
            64,
            158 + panelH.toInt() + 26,
            "Golden Hour · 17:45",
            "Warm sunset bounce over Lower Manhattan, East River & Domino Park",
        )

        // Panel 2: Twilight / Blue Hour (20:15)
        val p2Y = 158.0 + panelH + 48.0
        drawWidePanel(g, scene, 64.0, p2Y, panelW, panelH, isTwilight = true)
        drawPanelLabel(
            g,
            64,
            (p2Y + panelH).toInt() + 26,
            "Blue Hour · 20:15",
            "Lit loft windows, J/M/Z deck necklace, rooftop festoon lights & East River reflections",
        )

        // Bottom Row: 3 Zoomed 2.5× Detail Crops from the Twilight & Golden Hour master buffers!
        val cropY = p2Y + panelH + 56.0
        val cropW = (panelW - 48.0) / 3.0
        val cropH = 440.0
        val twiMaster = renderSceneImage(scene, 2400, 800, isTwilight = true)
        val ghMaster = renderSceneImage(scene, 2400, 800, isTwilight = false)

        drawZoomCrop(
            g,
            twiMaster,
            srcX = 560,
            srcY = 30,
            srcW = 920,
            srcH = 560,
            dx = 64.0,
            dy = cropY,
            dw = cropW,
            dh = cropH,
            title = "Crop A · Bridge, 1WTC & Ferry",
        )
        drawZoomCrop(
            g,
            twiMaster,
            srcX = 0,
            srcY = 90,
            srcW = 620,
            srcH = 540,
            dx = 64.0 + cropW + 24.0,
            dy = cropY,
            dw = cropW,
            dh = cropH,
            title = "Crop B · Domino Refinery & Water Tower",
        )
        drawZoomCrop(
            g,
            ghMaster,
            srcX = 160,
            srcY = 250,
            srcW = 900,
            srcH = 540,
            dx = 64.0 + (cropW + 24.0) * 2.0,
            dy = cropY,
            dw = cropW,
            dh = cropH,
            title = "Crop C · Promenade, Café & Mirror Friends",
        )

        g.dispose()
        ImageIO.write(img, "PNG", outFile)
    }

    private fun renderSceneImage(
        scene: HorizonPlaceScene,
        w: Int,
        h: Int,
        isTwilight: Boolean,
    ): BufferedImage {
        val (img, g) = newCanvas(w, h)
        drawSceneCore(g, scene, 0.0, 0.0, w.toDouble(), h.toDouble(), isTwilight)
        g.dispose()
        return img
    }

    private fun drawWidePanel(
        g: Graphics2D,
        scene: HorizonPlaceScene,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        isTwilight: Boolean,
    ) {
        val cg = g.create() as Graphics2D
        cg.clip(RoundRectangle2D.Double(x, y, w, h, 20.0, 20.0))
        drawSceneCore(cg, scene, x, y, w, h, isTwilight)
        cg.dispose()
    }

    private fun drawSceneCore(
        g: Graphics2D,
        scene: HorizonPlaceScene,
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        isTwilight: Boolean,
    ) {
        // Sky gradient matching Golden Hour vs Blue Hour / Twilight
        if (isTwilight) {
            fillSky(g, x, y, w, h, Color(0x1E1A3C), Color(0x523F6A), Color(0xCE7E72))
            drawStars(g, x, y, w, h * 0.44)
        } else {
            fillSky(g, x, y, w, h, Color(0x5C78A4), Color(0xC9908A), Color(0xFCE0B4))
        }
        val nightGlow = if (isTwilight) 1.0f else 0.24f
        val scX = w / scene.viewBoxW.coerceAtLeast(1f)
        val scY = h / scene.viewBoxH.coerceAtLeast(1f)
        val sg = g.create() as Graphics2D
        try {
            sg.translate(x, y)
            sg.scale(scX, scY)
            for (layer in pack.layerOrder) {
                val la = if (layer == "lit_night") nightGlow else 1.0f
                if (la <= 0.005f) continue
                for (prim in scene.layerPrimitives(layer)) {
                    drawPrim(sg, prim, la)
                }
            }
            // Subtle cool blue-hour atmospheric veil unifying architecture with twilight sky
            if (isTwilight) {
                sg.color = Color(0x1B1738).let { Color(it.red, it.green, it.blue, 34) }
                sg.fill(
                    Rectangle2D.Double(
                        0.0,
                        0.0,
                        scene.viewBoxW.toDouble(),
                        scene.viewBoxH.toDouble(),
                    )
                )
            }
        } finally {
            sg.dispose()
        }

        // Live Mirror v4.5 characters naturally strolling along Domino Park waterfront!
        val phase = if (isTwilight) HorizonSkyPhase.TWILIGHT else HorizonSkyPhase.GOLDEN_HOUR
        val groundPxY = y + scene.groundY * scY
        drawFriend(
            g,
            "red_fox",
            "walk",
            x + w * 0.22,
            groundPxY + 46 * scY,
            64.0 * scY,
            true,
            160,
            phase,
        )
        drawFriend(
            g,
            "alpaca",
            "walk",
            x + w * 0.50,
            groundPxY + 48 * scY,
            68.0 * scY,
            true,
            320,
            phase,
        )
        drawFriend(
            g,
            "capybara",
            "walk",
            x + w * 0.87,
            groundPxY + 44 * scY,
            60.0 * scY,
            false,
            480,
            phase,
        )
    }

    private fun drawZoomCrop(
        g: Graphics2D,
        src: BufferedImage,
        srcX: Int,
        srcY: Int,
        srcW: Int,
        srcH: Int,
        dx: Double,
        dy: Double,
        dw: Double,
        dh: Double,
        title: String,
    ) {
        val cg = g.create() as Graphics2D
        cg.clip(RoundRectangle2D.Double(dx, dy, dw, dh, 16.0, 16.0))
        cg.drawImage(
            src,
            dx.toInt(),
            dy.toInt(),
            (dx + dw).toInt(),
            (dy + dh).toInt(),
            srcX,
            srcY,
            srcX + srcW,
            srcY + srcH,
            null,
        )
        cg.dispose()
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 22)
        g.drawString(title, dx.toInt() + 4, (dy + dh + 28).toInt())
    }

    private fun drawPanelLabel(g: Graphics2D, x: Int, y: Int, title: String, sub: String) {
        g.color = Color(0x312329)
        g.font = Font("Noto Serif Display", Font.PLAIN, 24)
        g.drawString(title, x + 4, y)
        val tw = g.fontMetrics.stringWidth(title)
        g.color = Color(0x7B666B)
        g.font = Font("Lato", Font.PLAIN, 15)
        g.drawString(sub, x + tw + 26, y - 2)
    }

    private fun drawStars(g: Graphics2D, x: Double, y: Double, w: Double, h: Double) {
        for (i in 0..64) {
            val sx = x + ((i * 211 + 47) % w.toInt())
            val sy = y + 8 + ((i * 97 + 19) % h.toInt())
            val r = if (i % 7 == 0) 2.4 else 1.4
            g.color = Color(255, 248, 228, if (i % 7 == 0) 215 else 120)
            g.fill(Ellipse2D.Double(sx, sy, r, r))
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
                floatArrayOf(0f, 0.45f, 1f),
                arrayOf(top, mid, bot),
            )
        g.fill(Rectangle2D.Double(x, y, w, h))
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
            RadialGradientPaint(gr.x0, gr.y0, gr.radius.coerceAtLeast(0.5f), fracs, cols)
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
