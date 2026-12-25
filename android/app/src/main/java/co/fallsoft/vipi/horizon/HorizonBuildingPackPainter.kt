package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform

/**
 * Pure Compose `DrawScope` painter for data-driven Horizon v4.0 lineless gouache buildings
 * (`data/horizon/buildings-pack-v1.json.gz`). Supports linear/radial gradients, rounded rects,
 * ellipses, and SVG paths (`M`/`L`/`H`/`V`/`Q`/`C`/`Z`) plus solar-reactive `litPrimitives` driven
 * by local `nightGlow` (`0f` midday -> `1f` night).
 */
fun DrawScope.drawPackBuilding(
    building: HorizonPackBuilding,
    centerX: Float,
    baselineY: Float,
    targetWidth: Float,
    nightGlow: Float = 0f,
    opacity: Float = 1f,
) {
    val vbW = building.viewBoxW.coerceAtLeast(1f)
    val vbH = building.viewBoxH.coerceAtLeast(1f)
    val scale = targetWidth / vbW
    val groundY = HorizonBuildingPackCodec.BUILDINGS_PACK_V1.groundY
    val alphaScale = opacity.coerceIn(0f, 1f)
    if (alphaScale <= 0.005f) return

    withTransform({
        translate(
            left = centerX - (vbW * scale) * 0.5f,
            top = baselineY - groundY * scale,
        )
        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
    }) {
        for (prim in building.primitives) {
            drawPackPrimitive(prim, alphaScale)
        }
        val glow = nightGlow.coerceIn(0f, 1f)
        if (glow > 0.01f && building.litPrimitives.isNotEmpty()) {
            val litAlpha = alphaScale * glow
            for (prim in building.litPrimitives) {
                drawPackPrimitive(prim, litAlpha)
            }
        }
    }
}

internal fun DrawScope.drawPackPrimitive(prim: HorizonPackPrimitive, alphaScale: Float) {
    val a = (prim.alpha * alphaScale).coerceIn(0f, 1f)
    if (a <= 0.004f) return
    val brush = prim.gradient?.let { buildBrush(it, a) }
    val fill = if (brush == null) prim.fillHex?.let { parsePackHex(it, a) } else null
    if (brush == null && fill == null) return

    when (prim) {
        is HorizonPackPrimitive.Rect -> {
            val topLeft = Offset(prim.x, prim.y)
            val sz = Size(prim.w, prim.h)
            if (prim.rx > 0f) {
                val cr = CornerRadius(prim.rx, prim.rx)
                if (brush != null) drawRoundRect(brush, topLeft, sz, cr)
                else drawRoundRect(fill!!, topLeft, sz, cr)
            } else {
                if (brush != null) drawRect(brush, topLeft, sz) else drawRect(fill!!, topLeft, sz)
            }
        }
        is HorizonPackPrimitive.Ellipse -> {
            val topLeft = Offset(prim.cx - prim.rx, prim.cy - prim.ry)
            val sz = Size(prim.rx * 2f, prim.ry * 2f)
            if (brush != null) drawOval(brush, topLeft, sz) else drawOval(fill!!, topLeft, sz)
        }
        is HorizonPackPrimitive.Path -> {
            val path = parseSvgPath(prim.d)
            if (brush != null) drawPath(path, brush) else drawPath(path, fill!!)
        }
    }
}

private fun buildBrush(g: HorizonPackGradient, alphaScale: Float): Brush? {
    if (g.stops.size < 2) return null
    val stops =
        g.stops
            .sortedBy { it.offset }
            .map { st ->
                val c =
                    parsePackHex(st.hex, (st.alpha * alphaScale).coerceIn(0f, 1f)) ?: return null
                st.offset.coerceIn(0f, 1f) to c
            }
            .toTypedArray()
    return if (g.isRadial) {
        Brush.radialGradient(
            colorStops = stops,
            center = Offset(g.x0, g.y0),
            radius = g.radius.coerceAtLeast(0.5f),
        )
    } else {
        Brush.linearGradient(
            colorStops = stops,
            start = Offset(g.x0, g.y0),
            end = Offset(g.x1, g.y1),
        )
    }
}

internal fun parsePackHex(hex: String, alpha: Float): Color? {
    val s = hex.trim().removePrefix("#")
    if (s.length != 6) return null
    val rgb = s.toIntOrNull(16) ?: return null
    val r = ((rgb shr 16) and 0xFF) / 255f
    val g = ((rgb shr 8) and 0xFF) / 255f
    val b = (rgb and 0xFF) / 255f
    return Color(r, g, b, alpha.coerceIn(0f, 1f))
}

internal fun parseSvgPath(d: String): Path {
    val cursor = SvgPathCursor(tokenizeSvgPath(d))
    cursor.run()
    return cursor.path
}

private class SvgPathCursor(private val tokens: List<String>) {
    val path = Path()
    private var i = 0
    private var cmd = ' '
    private var cx = 0f
    private var cy = 0f
    private var sx = 0f
    private var sy = 0f

    private fun next(): Float? = if (i < tokens.size) tokens[i++].toFloatOrNull() else null

    fun run() {
        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                i++
            }
            val rel = cmd.isLowerCase()
            val ok =
                when (cmd.uppercaseChar()) {
                    'M' -> stepMove(rel)
                    'L' -> stepLine(rel)
                    'H' -> stepHoriz(rel)
                    'V' -> stepVert(rel)
                    'Q' -> stepQuad(rel)
                    'C' -> stepCubic(rel)
                    'Z' -> stepClose()
                    else -> {
                        i++
                        true
                    }
                }
            if (!ok) break
        }
    }

    private fun stepMove(rel: Boolean): Boolean {
        val x = (next() ?: return false) + if (rel) cx else 0f
        val y = (next() ?: return false) + if (rel) cy else 0f
        path.moveTo(x, y)
        cx = x
        cy = y
        sx = x
        sy = y
        cmd = if (rel) 'l' else 'L'
        return true
    }

    private fun stepLine(rel: Boolean): Boolean {
        val x = (next() ?: return false) + if (rel) cx else 0f
        val y = (next() ?: return false) + if (rel) cy else 0f
        path.lineTo(x, y)
        cx = x
        cy = y
        return true
    }

    private fun stepHoriz(rel: Boolean): Boolean {
        val x = (next() ?: return false) + if (rel) cx else 0f
        path.lineTo(x, cy)
        cx = x
        return true
    }

    private fun stepVert(rel: Boolean): Boolean {
        val y = (next() ?: return false) + if (rel) cy else 0f
        path.lineTo(cx, y)
        cy = y
        return true
    }

    private fun stepQuad(rel: Boolean): Boolean {
        val ox = if (rel) cx else 0f
        val oy = if (rel) cy else 0f
        val x1 = (next() ?: return false) + ox
        val y1 = (next() ?: return false) + oy
        val x = (next() ?: return false) + ox
        val y = (next() ?: return false) + oy
        path.quadraticTo(x1, y1, x, y)
        cx = x
        cy = y
        return true
    }

    private fun stepCubic(rel: Boolean): Boolean {
        val ox = if (rel) cx else 0f
        val oy = if (rel) cy else 0f
        val x1 = (next() ?: return false) + ox
        val y1 = (next() ?: return false) + oy
        val x2 = (next() ?: return false) + ox
        val y2 = (next() ?: return false) + oy
        val x = (next() ?: return false) + ox
        val y = (next() ?: return false) + oy
        path.cubicTo(x1, y1, x2, y2, x, y)
        cx = x
        cy = y
        return true
    }

    private fun stepClose(): Boolean {
        path.close()
        cx = sx
        cy = sy
        return true
    }
}

private val SVG_TOKEN_REGEX = Regex("[A-Za-z]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

private fun tokenizeSvgPath(d: String): List<String> =
    SVG_TOKEN_REGEX.findAll(d).map { it.value }.toList()
