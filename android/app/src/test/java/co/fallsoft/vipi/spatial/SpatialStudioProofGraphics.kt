package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.mirror.MirrorActiveClipInstance
import co.fallsoft.vipi.mirror.MirrorAppearance
import co.fallsoft.vipi.mirror.MirrorCatalog
import co.fallsoft.vipi.mirror.MirrorCompiledLayer
import co.fallsoft.vipi.mirror.MirrorCompiledScene
import co.fallsoft.vipi.mirror.MirrorFillRule
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorGradientKind
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorLayerGraph
import co.fallsoft.vipi.mirror.MirrorLineCap
import co.fallsoft.vipi.mirror.MirrorPathCommand
import co.fallsoft.vipi.mirror.MirrorPolicy
import co.fallsoft.vipi.mirror.MirrorResolvedGradient
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import co.fallsoft.vipi.mirror.MirrorViewAngle
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.Paint
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import kotlin.math.roundToInt

/**
 * Pure-JVM Java2D rasterizer driving the REAL `:core` + `:app` Mirror v3 (`core-pack-v3.json.gz`)
 * scene graph and shared Guava & Ink editorial proof palette.
 */
internal object SpatialStudioProofGraphics {
    val PARCHMENT = Color(0xFF, 0xF8, 0xEF)
    val BOARD_BG = Color(0xF6, 0xF0, 0xE6)
    val SURFACE = Color(0xFF, 0xFD, 0xF8)
    val SUBDUED = Color(0xF4, 0xEA, 0xDF)
    val INK = Color(0x35, 0x22, 0x33)
    val SECONDARY = Color(0x6D, 0x52, 0x63)
    val ACTION = Color(0x87, 0x38, 0x52)
    val ON_ACTION = Color(0xFF, 0xF4, 0xE9)
    val SEPARATOR = Color(0xDD, 0xCE, 0xC5)
    val EDGE = Color(0xBC, 0xA6, 0x9C)
    val AVATARS =
        listOf(
            Color(0xFA, 0xD2, 0xAF),
            Color(0xE4, 0xD4, 0xE6),
            Color(0xD8, 0xDC, 0xB4),
            Color(0xF3, 0xC3, 0xC3),
        )

    fun newBoard(width: Int, height: Int): Pair<BufferedImage, Graphics2D> {
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(
            RenderingHints.KEY_TEXT_ANTIALIASING,
            RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB,
        )
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.color = BOARD_BG
        g.fillRect(0, 0, width, height)
        return img to g
    }

    fun argbColor(argb: Long, alphaOverride: Float? = null): Color {
        val r = ((argb ushr 16) and 0xFFL).toInt()
        val gr = ((argb ushr 8) and 0xFFL).toInt()
        val b = (argb and 0xFFL).toInt()
        val a =
            if (alphaOverride != null) (alphaOverride.coerceIn(0f, 1f) * 255f).roundToInt()
            else ((argb ushr 24) and 0xFFL).toInt()
        return Color(r, gr, b, a.coerceIn(0, 255))
    }

    fun parseHexColor(hex: String, alpha: Float = 1f): Color? {
        val clean = hex.trim().removePrefix("#")
        if (clean.length != 6) return null
        val rgb = clean.toIntOrNull(16) ?: return null
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255)
        return Color((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF, a)
    }

    fun drawMirrorScene(
        g: Graphics2D,
        identity: MirrorIdentityDescriptor,
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        framing: MirrorFraming = MirrorFraming.FULL_BODY,
        viewAngle: MirrorViewAngle = MirrorViewAngle.FRONT,
        appearance: MirrorAppearance = MirrorAppearance.LIGHT,
        clipIds: List<String> = listOf("idle_alive"),
        timeMs: Long = 240L,
        includeBackdrop: Boolean = false,
        catalog: MirrorCatalog = MirrorV3CatalogCodec.CORE_PACK_V3,
    ): MirrorCompiledScene {
        val scene =
            MirrorLayerGraph.compileScene(
                identity = MirrorV3CatalogCodec.upgradeLegacyIdentity(identity, catalog),
                catalog = catalog,
                appearance = appearance,
                activeClips = clipIds.map { MirrorActiveClipInstance(clipId = it) },
                timeMs = timeMs,
                reduceMotion = false,
                framing = framing,
                viewAngle = viewAngle,
            )
        if (!scene.valid) return scene

        val cg = g.create() as Graphics2D
        try {
            if (framing == MirrorFraming.PORTRAIT) {
                val diameter = minOf(width, height)
                val ox = x + (width - diameter) * 0.5
                val oy = y + (height - diameter) * 0.5
                cg.clip(Ellipse2D.Double(ox, oy, diameter, diameter))
                val crop = scene.portraitCrop
                if (crop != null && crop.size > 1.0) {
                    val sc = diameter / crop.size
                    cg.translate(
                        ox + diameter * 0.5 - crop.centerX * sc,
                        oy + diameter * 0.5 - crop.centerY * sc,
                    )
                    cg.scale(sc, sc)
                } else {
                    val sc = diameter / MirrorPolicy.VIEWBOX_SIZE
                    cg.translate(ox, oy)
                    cg.scale(sc, sc)
                }
                if (scene.mirrorHorizontal) {
                    cg.translate(scene.viewBoxWidth, 0.0)
                    cg.scale(-1.0, 1.0)
                }
            } else {
                val vbW = scene.viewBoxWidth.coerceAtLeast(1.0)
                val vbH = scene.viewBoxHeight.coerceAtLeast(1.0)
                val sc = minOf(width / vbW, height / vbH)
                val ox = x + (width - vbW * sc) * 0.5
                val oy = y + (height - vbH * sc) * 0.5
                cg.translate(ox, oy)
                cg.scale(sc, sc)
                if (scene.mirrorHorizontal) {
                    cg.translate(vbW, 0.0)
                    cg.scale(-1.0, 1.0)
                }
            }
            for (layer in scene.layers) {
                if (
                    !includeBackdrop && (layer.slot == "bg_shape" || layer.slot == "shadow_ground")
                ) {
                    continue
                }
                drawMirrorLayerAwt(cg, layer)
            }
        } finally {
            cg.dispose()
        }
        return scene
    }

    fun drawGroundedPromenadeMirrorFriend(
        g: Graphics2D,
        identity: MirrorIdentityDescriptor,
        cxPx: Double,
        footYPx: Double,
        charHeightPx: Double,
        facingRight: Boolean,
        isNight: Boolean,
        glowArgb: Long,
        inkArgb: Long,
        label: String? = null,
        rippleRings: Int = 0,
    ) {
        val w = charHeightPx * 0.62
        for (ring in 0 until rippleRings) {
            val lp = (0.35 + ring * 0.45) % 1.0
            val rx = w * (0.65 + 0.85 * lp)
            val ry = rx * 0.28
            g.color = argbColor(glowArgb, ((1.0 - lp) * 0.36).toFloat())
            g.stroke = BasicStroke(1.8f)
            g.draw(Ellipse2D.Double(cxPx - rx, footYPx - ry, rx * 2.0, ry * 2.0))
        }
        val rimR = (charHeightPx * 0.60).toFloat()
        val rimCy = footYPx - charHeightPx * 0.48
        g.paint =
            RadialGradientPaint(
                cxPx.toFloat(),
                rimCy.toFloat(),
                rimR.coerceAtLeast(2f),
                floatArrayOf(0f, 1f),
                arrayOf(
                    argbColor(glowArgb, if (isNight) 0.40f else 0.18f),
                    argbColor(glowArgb, 0f),
                ),
            )
        g.fill(Ellipse2D.Double(cxPx - rimR, rimCy - rimR, rimR * 2.0, rimR * 2.0))
        g.color = argbColor(inkArgb, if (isNight) 0.42f else 0.24f)
        g.fill(
            Ellipse2D.Double(
                cxPx - w * 0.46,
                footYPx - charHeightPx * 0.05,
                w * 0.92,
                charHeightPx * 0.11,
            )
        )

        val angle =
            if (facingRight) MirrorViewAngle.THREE_QUARTER_RIGHT
            else MirrorViewAngle.THREE_QUARTER_LEFT
        val scene =
            MirrorLayerGraph.compileScene(
                identity = identity,
                catalog = MirrorV3CatalogCodec.CORE_PACK_V3,
                appearance = if (isNight) MirrorAppearance.DARK else MirrorAppearance.LIGHT,
                activeClips =
                    listOf(
                        MirrorActiveClipInstance(clipId = "idle_alive"),
                        MirrorActiveClipInstance(clipId = "walking_stroll"),
                    ),
                timeMs = 240L,
                reduceMotion = false,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = angle,
            )
        if (scene.valid) {
            val vbW = scene.viewBoxWidth.coerceAtLeast(1.0)
            val vbH = scene.viewBoxHeight.coerceAtLeast(1.0)
            val visFrac = (MirrorPolicy.FULL_BODY_GROUND_Y - 18.0) / vbH
            val sc = (charHeightPx / visFrac) / vbH
            val groundOff = MirrorPolicy.FULL_BODY_GROUND_Y * sc
            val cg = g.create() as Graphics2D
            try {
                cg.translate(cxPx - vbW * sc * 0.5, footYPx - groundOff)
                cg.scale(sc, sc)
                if (scene.mirrorHorizontal) {
                    cg.translate(vbW, 0.0)
                    cg.scale(-1.0, 1.0)
                }
                for (layer in scene.layers) {
                    if (layer.slot == "bg_shape" || layer.slot == "shadow_ground") continue
                    drawMirrorLayerAwt(cg, layer)
                }
            } finally {
                cg.dispose()
            }
        }
        if (!label.isNullOrBlank()) {
            g.font = Font("SansSerif", Font.BOLD, 14)
            val tw = g.fontMetrics.stringWidth(label)
            val pw = tw + 16
            val ph = 20
            val px = (cxPx - pw * 0.5).roundToInt()
            val py = (footYPx + 2).roundToInt()
            g.color = Color(SURFACE.red, SURFACE.green, SURFACE.blue, 218)
            g.fillRoundRect(px, py, pw, ph, 20, 20)
            g.color = INK
            g.drawString(label, px + 8, py + 15)
        }
    }

    internal fun drawMirrorLayerAwt(g: Graphics2D, layer: MirrorCompiledLayer) {
        val lg = g.create() as Graphics2D
        try {
            val t = layer.worldTransform
            lg.transform(AffineTransform(t.a, t.b, t.c, t.d, t.tx, t.ty))
            for (mask in layer.appliedClipMasks) {
                lg.clip(buildMirrorPath(mask.commands, MirrorFillRule.NONZERO))
            }
            for (p in layer.primitives) {
                if (p.opacity <= 0.0) continue
                val path = buildMirrorPath(p.commands, p.fillRule)
                val grad = p.fillGradient
                if (grad != null) {
                    buildMirrorPaint(grad, p.opacity)?.let { paint ->
                        lg.paint = paint
                        lg.fill(path)
                    }
                } else if (p.fillHex != null) {
                    parseHexColor(p.fillHex!!, p.opacity.toFloat())?.let { col ->
                        lg.color = col
                        lg.fill(path)
                    }
                }
                if (p.strokeHex != null && p.strokeWidth > 0.0) {
                    parseHexColor(p.strokeHex!!, p.opacity.toFloat())?.let { col ->
                        lg.color = col
                        val cap =
                            when (p.lineCap) {
                                MirrorLineCap.ROUND -> BasicStroke.CAP_ROUND
                                MirrorLineCap.BUTT -> BasicStroke.CAP_BUTT
                                MirrorLineCap.SQUARE -> BasicStroke.CAP_SQUARE
                            }
                        lg.stroke =
                            BasicStroke(p.strokeWidth.toFloat(), cap, BasicStroke.JOIN_ROUND)
                        lg.draw(path)
                    }
                }
            }
        } finally {
            lg.dispose()
        }
    }

    private fun buildMirrorPath(
        cmds: List<MirrorPathCommand>,
        rule: MirrorFillRule,
    ): Path2D.Double =
        Path2D.Double(
                if (rule == MirrorFillRule.EVENODD) Path2D.WIND_EVEN_ODD else Path2D.WIND_NON_ZERO
            )
            .apply {
                for (c in cmds) {
                    when (c) {
                        is MirrorPathCommand.MoveTo -> moveTo(c.x, c.y)
                        is MirrorPathCommand.LineTo -> lineTo(c.x, c.y)
                        is MirrorPathCommand.QuadTo -> quadTo(c.x1, c.y1, c.x, c.y)
                        is MirrorPathCommand.CubicTo -> curveTo(c.x1, c.y1, c.x2, c.y2, c.x, c.y)
                        MirrorPathCommand.Close -> closePath()
                    }
                }
            }

    private fun buildMirrorPaint(grad: MirrorResolvedGradient, opacity: Double): Paint? {
        if (grad.stops.size < 2) return null
        val sorted = grad.stops.sortedBy { it.offset }
        val fracs = sorted.map { it.offset.toFloat().coerceIn(0f, 1f) }.toFloatArray()
        for (i in 1 until fracs.size) {
            if (fracs[i] <= fracs[i - 1]) fracs[i] = (fracs[i - 1] + 0.001f).coerceAtMost(1f)
        }
        val cols =
            sorted
                .map {
                    parseHexColor(it.hex, (it.opacity * opacity).toFloat().coerceIn(0f, 1f))
                        ?: return null
                }
                .toTypedArray()
        return when (grad.kind) {
            MirrorGradientKind.LINEAR ->
                if (grad.x0 == grad.x1 && grad.y0 == grad.y1) cols.first()
                else
                    LinearGradientPaint(
                        grad.x0.toFloat(),
                        grad.y0.toFloat(),
                        grad.x1.toFloat(),
                        grad.y1.toFloat(),
                        fracs,
                        cols,
                    )
            MirrorGradientKind.RADIAL ->
                RadialGradientPaint(
                    grad.x0.toFloat(),
                    grad.y0.toFloat(),
                    grad.radius.toFloat().coerceAtLeast(0.5f),
                    fracs,
                    cols,
                )
        }
    }

    fun drawBoardTitle(g: Graphics2D, title: String, subtitle: String, width: Int) {
        g.color = INK
        g.font = Font("Serif", Font.BOLD, 40)
        g.drawString(title, 68, 66)
        g.color = SECONDARY
        g.font = Font("SansSerif", Font.PLAIN, 19)
        g.drawString(subtitle, 68, 102)
        g.color = SEPARATOR
        g.fillRect(68, 122, width - 136, 2)
    }

    fun drawPhoneCardShell(g: Graphics2D, x: Int, y: Int, w: Int, h: Int, bg: Color) {
        g.color = Color(40, 24, 34, 20)
        g.fillRoundRect(x + 3, y + 8, w, h, 38, 38)
        g.color = bg
        g.fillRoundRect(x, y, w, h, 38, 38)
        g.color = EDGE
        g.stroke = BasicStroke(1.8f)
        g.drawRoundRect(x, y, w, h, 38, 38)
    }

    fun drawCompactPill(
        g: Graphics2D,
        x: Int,
        y: Int,
        h: Int,
        label: String,
        active: Boolean,
    ): Int {
        g.font = Font("SansSerif", if (active) Font.BOLD else Font.PLAIN, 13)
        val tw = g.fontMetrics.stringWidth(label)
        val w = maxOf(tw + 18, 44)
        g.color = if (active) ACTION else SUBDUED
        g.fillRoundRect(x, y, w, h, h, h)
        g.color = if (active) ON_ACTION else INK
        g.drawString(label, x + (w - tw) / 2, y + (h + 9) / 2)
        return w
    }

    fun drawPill(
        g: Graphics2D,
        x: Int,
        y: Int,
        minW: Int,
        h: Int,
        label: String,
        active: Boolean,
    ): Int {
        g.font = Font("SansSerif", if (active) Font.BOLD else Font.PLAIN, 16)
        val tw = g.fontMetrics.stringWidth(label)
        val w = maxOf(minW, tw + 28, 46)
        g.color = if (active) ACTION else SUBDUED
        g.fillRoundRect(x, y, w, h, h, h)
        g.color = if (active) ON_ACTION else INK
        g.drawString(label, x + (w - tw) / 2, y + (h + 11) / 2)
        return w
    }

    fun drawWrapped(g: Graphics2D, text: String, x: Int, startY: Int, maxW: Int, lineH: Int) {
        var line = ""
        var cy = startY
        for (word in text.split(" ")) {
            val cand = if (line.isEmpty()) word else "$line $word"
            if (g.fontMetrics.stringWidth(cand) > maxW && line.isNotEmpty()) {
                g.drawString(line, x, cy)
                line = word
                cy += lineH
            } else {
                line = cand
            }
        }
        if (line.isNotEmpty()) g.drawString(line, x, cy)
    }
}
