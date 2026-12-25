package co.fallsoft.vipi

import co.fallsoft.vipi.mirror.MirrorActiveClipInstance
import co.fallsoft.vipi.mirror.MirrorAppearance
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
import co.fallsoft.vipi.mirror.MirrorResolvedShadow
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import co.fallsoft.vipi.mirror.MirrorViewAngle
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import kotlin.math.roundToInt

/**
 * Genuine Java2D composite renderer executing REAL
 * [MirrorV3CatalogCodec.CORE_PACK_V3] + [MirrorLayerGraph.compileScene] `FULL_BODY` `THREE_QUARTER`
 * scenes directly onto the Living Horizon v3.2 promenade — with grounded contact shadows, facing
 * flip, Dawn/Golden Hour/Starry Night atmospheric lighting harmony, and warm streetlamp amber
 * rim-glow.
 */
internal object HorizonV3MirrorComposite {
    private val catalog by lazy { MirrorV3CatalogCodec.CORE_PACK_V3 }

    fun drawMirrorPromenadeFriend(
        g: Graphics2D,
        speciesId: String,
        activityClipId: String?,
        cx: Double,
        footY: Double,
        charHeightPx: Double,
        facingRight: Boolean,
        timeMs: Long,
        label: String?,
        pal: HorizonV3ScenePainter.TimePalette,
        nightLantern: Boolean = false,
    ) {
        val clips = buildList {
            add(MirrorActiveClipInstance(clipId = "idle_alive"))
            add(MirrorActiveClipInstance(clipId = "walking_stroll"))
            if (!activityClipId.isNullOrBlank()) {
                add(MirrorActiveClipInstance(clipId = activityClipId))
            }
        }
        val viewAngle =
            if (facingRight) MirrorViewAngle.THREE_QUARTER_RIGHT
            else MirrorViewAngle.THREE_QUARTER_LEFT
        val scene =
            MirrorLayerGraph.compileScene(
                identity = MirrorIdentityDescriptor(revision = 1L, speciesId = speciesId),
                catalog = catalog,
                appearance = if (pal.isNight) MirrorAppearance.DARK else MirrorAppearance.LIGHT,
                activeClips = clips,
                timeMs = timeMs,
                reduceMotion = false,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = viewAngle,
            )
        if (!scene.valid) return

        val vbW = scene.viewBoxWidth.coerceAtLeast(1.0)
        val vbH = scene.viewBoxHeight.coerceAtLeast(1.0)
        // Ground character feet precisely on footY using canonical FULL_BODY_GROUND_Y (318 / 340).
        val visibleFraction = (MirrorPolicy.FULL_BODY_GROUND_Y - 18.0) / vbH
        val scale = (charHeightPx / visibleFraction) / vbH
        val drawW = vbW * scale
        val groundOffsetPx = MirrorPolicy.FULL_BODY_GROUND_Y * scale

        // Warm amber rim-light bloom behind character at dusk/golden hour/night
        val rimAlpha = if (pal.isNight) 0.28f else 0.16f
        val rimR = (charHeightPx * 0.56).toFloat()
        val rimCy = footY - charHeightPx * 0.48
        g.paint =
            RadialGradientPaint(
                cx.toFloat(),
                rimCy.toFloat(),
                rimR,
                floatArrayOf(0f, 1f),
                arrayOf(
                    HorizonV3ScenePainter.alpha(pal.windowGlow, rimAlpha),
                    HorizonV3ScenePainter.alpha(pal.windowGlow, 0f),
                ),
            )
        g.fill(Ellipse2D.Double(cx - rimR, rimCy - rimR, rimR * 2.0, rimR * 2.0))

        // Directional grounded contact shadow ellipse on cobblestone promenade
        val shCol = if (pal.isNight) Color(0xFF0E0B1A.toInt()) else Color(0xFF422C34.toInt())
        g.color = HorizonV3ScenePainter.alpha(shCol, if (pal.isNight) 0.48f else 0.26f)
        g.fill(
            Ellipse2D.Double(
                cx - drawW * 0.34,
                footY - charHeightPx * 0.045,
                drawW * 0.68,
                charHeightPx * 0.11,
            )
        )

        val cg = g.create() as Graphics2D
        try {
            cg.translate(cx - vbW * scale * 0.5, footY - groundOffsetPx)
            cg.scale(scale, scale)
            if (scene.mirrorHorizontal) {
                cg.translate(vbW, 0.0)
                cg.scale(-1.0, 1.0)
            }
            renderCompiledLayers(cg, scene)
        } finally {
            cg.dispose()
        }

        if (nightLantern && pal.isNight) {
            val lx = cx + (if (facingRight) 1 else -1) * drawW * 0.24
            val ly = footY - charHeightPx * 0.32
            val r = (charHeightPx * 0.26).toFloat()
            g.paint =
                RadialGradientPaint(
                    lx.toFloat(),
                    ly.toFloat(),
                    r,
                    floatArrayOf(0f, 1f),
                    arrayOf(
                        HorizonV3ScenePainter.alpha(pal.windowGlow, 0.72f),
                        HorizonV3ScenePainter.alpha(pal.windowGlow, 0f),
                    ),
                )
            g.fill(Ellipse2D.Double(lx - r, ly - r, r * 2.0, r * 2.0))
        }

        if (label != null) {
            g.font = Font("Lato", Font.BOLD, 12)
            val tw = g.fontMetrics.stringWidth(label)
            val pw = tw + 16.0
            val ph = 20.0
            val py = footY + 7.0
            g.color =
                HorizonV3ScenePainter.alpha(
                    if (pal.isNight) Color(0xFF282035.toInt()) else Color(0xFFFFFCF6.toInt()),
                    0.86f,
                )
            g.fill(RoundRectangle2D.Double(cx - pw * 0.5, py, pw, ph, ph, ph))
            g.color = if (pal.isNight) Color(0xFFF6EBE0.toInt()) else Color(0xFF3A272D.toInt())
            g.drawString(label, (cx - tw * 0.5).toInt(), (py + 14.5).toInt())
        }
    }

    private fun renderCompiledLayers(g: Graphics2D, scene: MirrorCompiledScene) {
        for (layer in scene.layers) {
            if (layer.slot == "bg_shape" || layer.slot == "shadow_ground") continue
            drawCompiledLayer(g, layer)
        }
    }

    private fun drawCompiledLayer(g: Graphics2D, layer: MirrorCompiledLayer) {
        val lg = g.create() as Graphics2D
        try {
            val t = layer.worldTransform
            lg.transform(AffineTransform(t.a, t.b, t.c, t.d, t.tx, t.ty))
            for (mask in layer.appliedClipMasks) {
                lg.clip(buildPath(mask.commands, MirrorFillRule.NONZERO))
            }
            for (p in layer.primitives) {
                if (p.opacity <= 0.0) continue
                val path = buildPath(p.commands, p.fillRule)
                p.shadow?.let { drawSoftShadow(lg, path, it) }
                val grad = p.fillGradient
                if (grad != null) {
                    buildPaint(grad, p.opacity)?.let { paint ->
                        lg.paint = paint
                        lg.fill(path)
                    }
                } else if (p.fillHex != null) {
                    parseColor(p.fillHex!!, p.opacity)?.let { col ->
                        lg.color = col
                        lg.fill(path)
                    }
                }
                if (p.strokeHex != null && p.strokeWidth > 0.0) {
                    parseColor(p.strokeHex!!, p.opacity)?.let { col ->
                        lg.color = col
                        val cap =
                            when (p.lineCap) {
                                MirrorLineCap.ROUND -> BasicStroke.CAP_ROUND
                                MirrorLineCap.BUTT -> BasicStroke.CAP_BUTT
                                MirrorLineCap.SQUARE -> BasicStroke.CAP_SQUARE
                            }
                        lg.stroke =
                            BasicStroke(
                                p.strokeWidth.toFloat(),
                                cap,
                                BasicStroke.JOIN_ROUND,
                            )
                        lg.draw(path)
                    }
                }
            }
        } finally {
            lg.dispose()
        }
    }

    private fun drawSoftShadow(g: Graphics2D, path: Path2D.Double, sh: MirrorResolvedShadow) {
        val base = parseColor(sh.hex, sh.opacity) ?: return
        val prevTx = g.transform
        for (i in 0 until 2) {
            val factor = 0.65 + i * 0.45
            val a = (base.alpha * (0.24 - i * 0.08)).roundToInt().coerceIn(0, 255)
            g.translate(sh.dx * factor, sh.dy * factor)
            g.color = Color(base.red, base.green, base.blue, a)
            g.fill(path)
            g.transform = prevTx
        }
    }

    private fun buildPath(cmds: List<MirrorPathCommand>, rule: MirrorFillRule): Path2D.Double =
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

    private fun buildPaint(grad: MirrorResolvedGradient, opacity: Double): java.awt.Paint? {
        if (grad.stops.size < 2) return null
        val sorted = grad.stops.sortedBy { it.offset }
        val fracs = sorted.map { it.offset.toFloat().coerceIn(0f, 1f) }.toFloatArray()
        for (i in 1 until fracs.size) {
            if (fracs[i] <= fracs[i - 1]) fracs[i] = (fracs[i - 1] + 0.001f).coerceAtMost(1f)
        }
        val cols =
            sorted
                .map {
                    parseColor(it.hex, (it.opacity * opacity).coerceIn(0.0, 1.0)) ?: return null
                }
                .toTypedArray()
        return when (grad.kind) {
            MirrorGradientKind.LINEAR ->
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

    private fun parseColor(hex: String, opacity: Double): Color? {
        val h = hex.trim().removePrefix("#")
        if (h.length != 6) return null
        val rgb = h.toIntOrNull(16) ?: return null
        val a = (opacity.coerceIn(0.0, 1.0) * 255.0).roundToInt().coerceIn(0, 255)
        return Color((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF, a)
    }
}
