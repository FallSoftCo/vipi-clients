package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Pure Compose `DrawScope` painter for data-driven Horizon v4.0 lineless gouache buildings
 * (`data/horizon/buildings-pack-v1.json.gz`). Supports linear/radial gradients, rounded rects,
 * ellipses, and SVG paths (`M`/`L`/`H`/`V`/`Q`/`C`/`Z`) plus solar-reactive `litPrimitives` driven
 * by local `nightGlow` (`0f` midday -> `1f` night).
 *
 * All SVG paths, hex colors, and sorted gradient stops are parsed once and cached in bounded
 * thread-safe LRU maps to eliminate per-frame regex and allocation churn at 60/90 FPS.
 */
object HorizonPackRenderCache {
    private const val MAX_PATH_ENTRIES = 1024
    private const val MAX_COLOR_ENTRIES = 512
    private const val MAX_GRADIENT_ENTRIES = 512
    internal const val MAX_BUILDING_SPRITE_ENTRIES = 64
    internal const val MAX_BUILDING_SPRITE_BYTES = 24L * 1024L * 1024L
    internal const val WIDTH_BUCKET_STEP_PX = 4
    internal const val GLOW_BUCKET_STEPS = 10

    internal data class BuildingSpriteKey(
        val buildingId: String,
        val widthBucketPx: Int,
        val nightGlowBucket: Int,
        val opacityBucket: Int,
    )

    internal class CachedBuildingSprite(
        val bitmap: ImageBitmap,
        val widthPx: Int,
        val heightPx: Int,
        val groundOffsetPx: Float,
    ) {
        val byteSize: Long
            get() = widthPx.toLong() * heightPx.toLong() * 4L
    }

    private val lock = Any()
    private val pathCache =
        object : LinkedHashMap<String, Path>(256, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Path>?
            ): Boolean = size > MAX_PATH_ENTRIES
        }
    private val rgbCache =
        object : LinkedHashMap<String, Int>(128, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean =
                size > MAX_COLOR_ENTRIES
        }
    private val gradientStopsCache =
        object : LinkedHashMap<HorizonPackGradient, ParsedGradientStops?>(128, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<HorizonPackGradient, ParsedGradientStops?>?
            ): Boolean = size > MAX_GRADIENT_ENTRIES
        }
    private var buildingSpriteTotalBytes: Long = 0L
    private val buildingSpriteCache =
        object : LinkedHashMap<BuildingSpriteKey, CachedBuildingSprite>(64, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<BuildingSpriteKey, CachedBuildingSprite>?
            ): Boolean {
                val shouldEvict =
                    size > MAX_BUILDING_SPRITE_ENTRIES ||
                        buildingSpriteTotalBytes > MAX_BUILDING_SPRITE_BYTES
                if (shouldEvict && eldest != null) {
                    buildingSpriteTotalBytes =
                        (buildingSpriteTotalBytes - eldest.value.byteSize).coerceAtLeast(0L)
                }
                return shouldEvict
            }
        }

    internal data class ParsedStop(val offset: Float, val rgb: Int, val alpha: Float)

    internal class ParsedGradientStops(val stops: Array<ParsedStop>)

    @Volatile
    var pathCacheHits: Long = 0L
        private set

    @Volatile
    var pathCacheMisses: Long = 0L
        private set

    fun cachedPathCount(): Int = synchronized(lock) { pathCache.size }

    fun cachedRgbCount(): Int = synchronized(lock) { rgbCache.size }

    fun cachedGradientCount(): Int = synchronized(lock) { gradientStopsCache.size }

    fun cachedBuildingSpriteCount(): Int = synchronized(lock) { buildingSpriteCache.size }

    fun cachedBuildingSpriteBytes(): Long = synchronized(lock) { buildingSpriteTotalBytes }

    fun clearForTests() {
        synchronized(lock) {
            pathCache.clear()
            rgbCache.clear()
            gradientStopsCache.clear()
            buildingSpriteCache.clear()
            buildingSpriteTotalBytes = 0L
        }
        pathCacheHits = 0L
        pathCacheMisses = 0L
    }

    internal fun getOrRenderBuildingSprite(
        building: HorizonPackBuilding,
        targetWidthPx: Float,
        nightGlow: Float,
        opacity: Float,
        density: Density,
    ): CachedBuildingSprite? {
        if (!targetWidthPx.isFinite() || targetWidthPx <= 1f) return null
        val vbW = building.viewBoxW.coerceAtLeast(1f)
        val vbH = building.viewBoxH.coerceAtLeast(1f)
        val rawW = ceil(targetWidthPx).toInt().coerceIn(16, 512)
        val bucketW =
            ((rawW + WIDTH_BUCKET_STEP_PX - 1) / WIDTH_BUCKET_STEP_PX) * WIDTH_BUCKET_STEP_PX
        val safeGlow = if (nightGlow.isFinite()) nightGlow.coerceIn(0f, 1f) else 0f
        val safeAlpha = if (opacity.isFinite()) opacity.coerceIn(0f, 1f) else 1f
        val glowBucket = (safeGlow * GLOW_BUCKET_STEPS.toFloat()).roundToInt()
        val alphaBucket = (safeAlpha * 20f).roundToInt()
        if (alphaBucket < 1) return null
        val key = BuildingSpriteKey(building.id, bucketW, glowBucket, alphaBucket)
        synchronized(lock) {
            buildingSpriteCache[key]?.let {
                return it
            }
        }
        val scale = bucketW / vbW
        val groundY = HorizonBuildingPackCodec.BUILDINGS_PACK_V1.groundY
        val pad = ceil(8f * scale).toInt().coerceAtLeast(2)
        val spriteH = ceil(vbH * scale).toInt() + pad * 2
        val spriteW = bucketW + pad * 2
        if (spriteW !in 16..544 || spriteH !in 16..512) return null
        val bitmap = ImageBitmap(spriteW, spriteH)
        val canvas = Canvas(bitmap)
        val drawScope = CanvasDrawScope()
        val effectiveGlow = glowBucket / GLOW_BUCKET_STEPS.toFloat()
        val effectiveAlpha = alphaBucket / 20f
        val baselineInSprite = pad + groundY * scale
        drawScope.draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = canvas,
            size = Size(spriteW.toFloat(), spriteH.toFloat()),
        ) {
            drawPackBuildingDirect(
                building = building,
                centerX = spriteW * 0.5f,
                baselineY = baselineInSprite,
                targetWidth = bucketW.toFloat(),
                nightGlow = effectiveGlow,
                opacity = effectiveAlpha,
            )
        }
        val entry = CachedBuildingSprite(bitmap, spriteW, spriteH, baselineInSprite)
        synchronized(lock) {
            buildingSpriteCache[key]?.let {
                return it
            }
            buildingSpriteTotalBytes += entry.byteSize
            buildingSpriteCache[key] = entry
            evictSpriteBudgetLocked()
            return entry
        }
    }

    private fun evictSpriteBudgetLocked() {
        while (
            buildingSpriteCache.size > MAX_BUILDING_SPRITE_ENTRIES ||
                buildingSpriteTotalBytes > MAX_BUILDING_SPRITE_BYTES
        ) {
            val iter = buildingSpriteCache.entries.iterator()
            if (!iter.hasNext()) break
            val eldest = iter.next()
            buildingSpriteTotalBytes =
                (buildingSpriteTotalBytes - eldest.value.byteSize).coerceAtLeast(0L)
            iter.remove()
        }
    }

    internal fun getOrParsePath(d: String): Path {
        synchronized(lock) {
            val cached = pathCache[d]
            if (cached != null) {
                pathCacheHits++
                return cached
            }
        }
        val parsed = parseSvgPathUncached(d)
        synchronized(lock) {
            val existing = pathCache[d]
            if (existing != null) {
                pathCacheHits++
                return existing
            }
            pathCacheMisses++
            pathCache[d] = parsed
            return parsed
        }
    }

    internal fun getOrParseRgb(hex: String): Int? {
        synchronized(lock) {
            if (rgbCache.containsKey(hex)) return rgbCache[hex]
        }
        val s = hex.trim().removePrefix("#")
        if (s.length != 6) return null
        val rgb = s.toIntOrNull(16) ?: return null
        synchronized(lock) { rgbCache[hex] = rgb }
        return rgb
    }

    internal fun getOrParseGradientStops(g: HorizonPackGradient): ParsedGradientStops? {
        if (g.stops.size < 2) return null
        synchronized(lock) {
            if (gradientStopsCache.containsKey(g)) return gradientStopsCache[g]
        }
        val sorted = g.stops.sortedBy { it.offset }
        val parsed = ArrayList<ParsedStop>(sorted.size)
        for (st in sorted) {
            val rgb = getOrParseRgb(st.hex) ?: return null
            parsed.add(
                ParsedStop(
                    offset = st.offset.coerceIn(0f, 1f),
                    rgb = rgb,
                    alpha = st.alpha.coerceIn(0f, 1f),
                )
            )
        }
        val result = ParsedGradientStops(parsed.toTypedArray())
        synchronized(lock) { gradientStopsCache[g] = result }
        return result
    }
}

fun DrawScope.drawPackBuilding(
    building: HorizonPackBuilding,
    centerX: Float,
    baselineY: Float,
    targetWidth: Float,
    nightGlow: Float = 0f,
    opacity: Float = 1f,
) {
    if (!targetWidth.isFinite() || targetWidth <= 0f) return
    val alphaScale = opacity.coerceIn(0f, 1f)
    if (alphaScale <= 0.005f) return
    val sprite =
        if (targetWidth <= 512f) {
            HorizonPackRenderCache.getOrRenderBuildingSprite(
                building = building,
                targetWidthPx = targetWidth,
                nightGlow = nightGlow,
                opacity = alphaScale,
                density = this,
            )
        } else {
            null
        }
    if (sprite != null) {
        val left = (centerX - sprite.widthPx * 0.5f).roundToInt()
        val top = (baselineY - sprite.groundOffsetPx).roundToInt()
        drawImage(
            image = sprite.bitmap,
            dstOffset = IntOffset(left, top),
            dstSize = IntSize(sprite.widthPx, sprite.heightPx),
        )
        return
    }
    drawPackBuildingDirect(building, centerX, baselineY, targetWidth, nightGlow, alphaScale)
}

private fun DrawScope.drawPackBuildingDirect(
    building: HorizonPackBuilding,
    centerX: Float,
    baselineY: Float,
    targetWidth: Float,
    nightGlow: Float = 0f,
    opacity: Float = 1f,
) {
    if (!targetWidth.isFinite() || targetWidth <= 0f) return
    val vbW = building.viewBoxW.coerceAtLeast(1f)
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
    val parsed = HorizonPackRenderCache.getOrParseGradientStops(g) ?: return null
    val rawStops = parsed.stops
    val colorStops =
        Array(rawStops.size) { idx ->
            val st = rawStops[idx]
            val rgb = st.rgb
            val r = ((rgb shr 16) and 0xFF) / 255f
            val gr = ((rgb shr 8) and 0xFF) / 255f
            val b = (rgb and 0xFF) / 255f
            st.offset to Color(r, gr, b, (st.alpha * alphaScale).coerceIn(0f, 1f))
        }
    return if (g.isRadial) {
        Brush.radialGradient(
            colorStops = colorStops,
            center = Offset(g.x0, g.y0),
            radius = g.radius.coerceAtLeast(0.5f),
        )
    } else {
        Brush.linearGradient(
            colorStops = colorStops,
            start = Offset(g.x0, g.y0),
            end = Offset(g.x1, g.y1),
        )
    }
}

internal fun parsePackHex(hex: String, alpha: Float): Color? {
    val rgb = HorizonPackRenderCache.getOrParseRgb(hex) ?: return null
    val r = ((rgb shr 16) and 0xFF) / 255f
    val g = ((rgb shr 8) and 0xFF) / 255f
    val b = (rgb and 0xFF) / 255f
    return Color(r, g, b, alpha.coerceIn(0f, 1f))
}

internal fun parseSvgPath(d: String): Path = HorizonPackRenderCache.getOrParsePath(d)

internal fun parseSvgPathUncached(d: String): Path {
    val cursor = SvgPathScanner(d)
    cursor.run()
    return cursor.path
}

/** Zero-Regex direct character scanner for SVG paths (`M`/`L`/`H`/`V`/`Q`/`C`/`Z`). */
private class SvgPathScanner(private val s: String) {
    val path = Path()
    private val len = s.length
    private var i = 0
    private var cmd = ' '
    private var cx = 0f
    private var cy = 0f
    private var sx = 0f
    private var sy = 0f

    private fun skipSeparators() {
        while (i < len) {
            val ch = s[i]
            if (ch == ' ' || ch == ',' || ch == '\n' || ch == '\r' || ch == '\t') i++ else break
        }
    }

    private fun nextFloat(): Float? {
        skipSeparators()
        if (i >= len) return null
        val start = i
        val first = s[i]
        if (first == '+' || first == '-') i++
        var hasDigit = false
        while (i < len && s[i] in '0'..'9') {
            hasDigit = true
            i++
        }
        if (i < len && s[i] == '.') {
            i++
            while (i < len && s[i] in '0'..'9') {
                hasDigit = true
                i++
            }
        }
        if (!hasDigit) {
            i = start
            return null
        }
        if (i < len && (s[i] == 'e' || s[i] == 'E')) {
            val expStart = i
            i++
            if (i < len && (s[i] == '+' || s[i] == '-')) i++
            var hasExpDigit = false
            while (i < len && s[i] in '0'..'9') {
                hasExpDigit = true
                i++
            }
            if (!hasExpDigit) i = expStart
        }
        return s.substring(start, i).toFloatOrNull()
    }

    fun run() {
        while (i < len) {
            skipSeparators()
            if (i >= len) break
            val ch = s[i]
            if (ch.isLetter()) {
                cmd = ch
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
        val x = (nextFloat() ?: return false) + if (rel) cx else 0f
        val y = (nextFloat() ?: return false) + if (rel) cy else 0f
        path.moveTo(x, y)
        cx = x
        cy = y
        sx = x
        sy = y
        cmd = if (rel) 'l' else 'L'
        return true
    }

    private fun stepLine(rel: Boolean): Boolean {
        val x = (nextFloat() ?: return false) + if (rel) cx else 0f
        val y = (nextFloat() ?: return false) + if (rel) cy else 0f
        path.lineTo(x, y)
        cx = x
        cy = y
        return true
    }

    private fun stepHoriz(rel: Boolean): Boolean {
        val x = (nextFloat() ?: return false) + if (rel) cx else 0f
        path.lineTo(x, cy)
        cx = x
        return true
    }

    private fun stepVert(rel: Boolean): Boolean {
        val y = (nextFloat() ?: return false) + if (rel) cy else 0f
        path.lineTo(cx, y)
        cy = y
        return true
    }

    private fun stepQuad(rel: Boolean): Boolean {
        val ox = if (rel) cx else 0f
        val oy = if (rel) cy else 0f
        val x1 = (nextFloat() ?: return false) + ox
        val y1 = (nextFloat() ?: return false) + oy
        val x = (nextFloat() ?: return false) + ox
        val y = (nextFloat() ?: return false) + oy
        path.quadraticTo(x1, y1, x, y)
        cx = x
        cy = y
        return true
    }

    private fun stepCubic(rel: Boolean): Boolean {
        val ox = if (rel) cx else 0f
        val oy = if (rel) cy else 0f
        val x1 = (nextFloat() ?: return false) + ox
        val y1 = (nextFloat() ?: return false) + oy
        val x2 = (nextFloat() ?: return false) + ox
        val y2 = (nextFloat() ?: return false) + oy
        val x = (nextFloat() ?: return false) + ox
        val y = (nextFloat() ?: return false) + oy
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
