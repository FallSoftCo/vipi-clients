package co.fallsoft.vipi.mirror

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Bounded thread-safe LRU caches for `MirrorAvatarCanvas` geometry, colors, compiled scenes, and
 * rasterized promenade character `ImageBitmap` sprites — eliminating per-frame `Path` allocations
 * and full vector redraws during 60/90 FPS Horizon pans.
 */
object MirrorRenderCache {
    private const val MAX_PATH_ENTRIES = 512
    private const val MAX_COLOR_ENTRIES = 256
    private const val MAX_SCENE_ENTRIES = 64
    private const val MAX_SPRITE_ENTRIES = 64
    const val SMALL_AVATAR_SINGLE_SHADOW_PX = 144f
    const val PROMENADE_QUANTIZE_MS = 100L

    private data class PathKey(val commands: List<MirrorPathCommand>, val fillRule: MirrorFillRule)

    internal data class CompiledSceneKey(
        val identity: MirrorIdentityDescriptor,
        val appearance: MirrorAppearance,
        val activeClips: List<MirrorActiveClipInstance>,
        val quantizedMs: Long,
        val reduceMotion: Boolean,
        val framing: MirrorFraming,
        val viewAngle: MirrorViewAngle,
    )

    private data class SpriteKey(
        val sceneKey: CompiledSceneKey,
        val widthPx: Int,
        val heightPx: Int,
    )

    internal class CachedPromenadeSprite(
        val bitmap: ImageBitmap,
        val widthPx: Int,
        val heightPx: Int,
        val groundOffsetPx: Float,
    )

    private val lock = Any()
    private val pathCache =
        object : LinkedHashMap<PathKey, Path>(128, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<PathKey, Path>?
            ): Boolean = size > MAX_PATH_ENTRIES
        }
    private val colorCache =
        object : LinkedHashMap<String, Color?>(64, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, Color?>?
            ): Boolean = size > MAX_COLOR_ENTRIES
        }
    private val sceneCache =
        object : LinkedHashMap<CompiledSceneKey, MirrorCompiledScene>(32, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<CompiledSceneKey, MirrorCompiledScene>?
            ): Boolean = size > MAX_SCENE_ENTRIES
        }
    private val spriteCache =
        object : LinkedHashMap<SpriteKey, CachedPromenadeSprite>(32, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<SpriteKey, CachedPromenadeSprite>?
            ): Boolean = size > MAX_SPRITE_ENTRIES
        }

    @Volatile
    var pathCacheHits: Long = 0L
        private set

    @Volatile
    var pathCacheMisses: Long = 0L
        private set

    @Volatile
    var sceneCacheHits: Long = 0L
        private set

    @Volatile
    var sceneCacheMisses: Long = 0L
        private set

    @Volatile
    var spriteCacheHits: Long = 0L
        private set

    @Volatile
    var spriteCacheMisses: Long = 0L
        private set

    fun cachedPathCount(): Int = synchronized(lock) { pathCache.size }

    fun cachedSceneCount(): Int = synchronized(lock) { sceneCache.size }

    fun cachedSpriteCount(): Int = synchronized(lock) { spriteCache.size }

    fun clearForTests() {
        synchronized(lock) {
            pathCache.clear()
            colorCache.clear()
            sceneCache.clear()
            spriteCache.clear()
        }
        pathCacheHits = 0L
        pathCacheMisses = 0L
        sceneCacheHits = 0L
        sceneCacheMisses = 0L
        spriteCacheHits = 0L
        spriteCacheMisses = 0L
    }

    /**
     * Returns a cached read-only [Path]. Callers MUST NOT mutate the returned path.
     */
    internal fun getOrBuildPath(
        commands: List<MirrorPathCommand>,
        fillRule: MirrorFillRule = MirrorFillRule.NONZERO,
    ): Path {
        val key = PathKey(commands, fillRule)
        synchronized(lock) {
            val cached = pathCache[key]
            if (cached != null) {
                pathCacheHits++
                return cached
            }
        }
        val built = buildPathUncached(commands, fillRule)
        synchronized(lock) {
            val existing = pathCache[key]
            if (existing != null) {
                pathCacheHits++
                return existing
            }
            pathCacheMisses++
            pathCache[key] = built
            return built
        }
    }

    internal fun getOrParseBaseColor(rawHex: String): Color? {
        synchronized(lock) {
            if (colorCache.containsKey(rawHex)) return colorCache[rawHex]
        }
        val parsed = MirrorVectorGraphics.parseComposeColorUncached(rawHex, 1.0)
        synchronized(lock) { colorCache[rawHex] = parsed }
        return parsed
    }

    internal fun getOrCompileScene(
        identity: MirrorIdentityDescriptor,
        appearance: MirrorAppearance,
        activeClips: List<MirrorActiveClipInstance>,
        quantizedMs: Long,
        reduceMotion: Boolean,
        framing: MirrorFraming = MirrorFraming.FULL_BODY,
        viewAngle: MirrorViewAngle = MirrorViewAngle.THREE_QUARTER_RIGHT,
    ): MirrorCompiledScene {
        val key =
            CompiledSceneKey(
                identity = identity,
                appearance = appearance,
                activeClips = activeClips,
                quantizedMs = quantizedMs,
                reduceMotion = reduceMotion,
                framing = framing,
                viewAngle = viewAngle,
            )
        synchronized(lock) {
            sceneCache[key]?.let {
                sceneCacheHits++
                return it
            }
        }
        val compiled =
            MirrorLayerGraph.compileScene(
                identity = identity,
                catalog = MirrorV3CatalogCodec.CORE_PACK_V3,
                appearance = appearance,
                activeClips = activeClips,
                timeMs = quantizedMs,
                reduceMotion = reduceMotion,
                framing = framing,
                viewAngle = viewAngle,
            )
        synchronized(lock) {
            sceneCache[key]?.let {
                sceneCacheHits++
                return it
            }
            sceneCacheMisses++
            sceneCache[key] = compiled
            return compiled
        }
    }

    internal fun getOrRenderPromenadeSprite(
        identity: MirrorIdentityDescriptor,
        appearance: MirrorAppearance,
        activeClips: List<MirrorActiveClipInstance>,
        quantizedMs: Long,
        reduceMotion: Boolean,
        viewAngle: MirrorViewAngle,
        characterHeightPx: Float,
        density: Density,
    ): CachedPromenadeSprite? {
        if (!characterHeightPx.isFinite() || characterHeightPx <= 1f) return null
        val sceneKey =
            CompiledSceneKey(
                identity = identity,
                appearance = appearance,
                activeClips = activeClips,
                quantizedMs = quantizedMs,
                reduceMotion = reduceMotion,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = viewAngle,
            )
        val scene =
            getOrCompileScene(
                identity = identity,
                appearance = appearance,
                activeClips = activeClips,
                quantizedMs = quantizedMs,
                reduceMotion = reduceMotion,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = viewAngle,
            )
        if (!scene.valid) return null
        val vbW = scene.viewBoxWidth.toFloat().coerceAtLeast(1f)
        val vbH = scene.viewBoxHeight.toFloat().coerceAtLeast(1f)
        val visFrac = ((MirrorPolicy.FULL_BODY_GROUND_Y - 18.0) / vbH).toFloat()
        val sc = (characterHeightPx / visFrac) / vbH
        val targetW = ceil(vbW * sc).toInt().coerceIn(16, 384)
        val targetH = ceil(vbH * sc).toInt().coerceIn(16, 384)
        // Quantize to 2px buckets so tiny sub-pixel resizes stay cache-hot while staying razor sharp.
        val bucketW = ((targetW + 1) / 2) * 2
        val bucketH = ((targetH + 1) / 2) * 2
        val spriteKey = SpriteKey(sceneKey, bucketW, bucketH)
        synchronized(lock) {
            spriteCache[spriteKey]?.let {
                spriteCacheHits++
                return it
            }
        }
        val fitScale = minOf(bucketW / vbW, bucketH / vbH)
        val groundOff = (MirrorPolicy.FULL_BODY_GROUND_Y * fitScale).toFloat()
        val flipH = scene.mirrorHorizontal
        val bitmap = ImageBitmap(bucketW, bucketH)
        val canvas = Canvas(bitmap)
        val drawScope = CanvasDrawScope()
        drawScope.draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = canvas,
            size = Size(bucketW.toFloat(), bucketH.toFloat()),
        ) {
            withTransform({
                scale(scaleX = fitScale, scaleY = fitScale, pivot = Offset.Zero)
                if (flipH) scale(scaleX = -1f, scaleY = 1f, pivot = Offset(vbW * 0.5f, vbH * 0.5f))
            }) {
                for (layer in scene.layers) {
                    if (layer.slot == "bg_shape" || layer.slot == "shadow_ground") continue
                    drawMirrorLayer(layer)
                }
            }
        }
        val entry = CachedPromenadeSprite(bitmap, bucketW, bucketH, groundOff)
        synchronized(lock) {
            spriteCache[spriteKey]?.let {
                spriteCacheHits++
                return it
            }
            spriteCacheMisses++
            spriteCache[spriteKey] = entry
            return entry
        }
    }

    internal fun buildPathUncached(
        commands: List<MirrorPathCommand>,
        fillRule: MirrorFillRule,
    ): Path {
        val path = Path()
        path.fillType =
            when (fillRule) {
                MirrorFillRule.NONZERO -> PathFillType.NonZero
                MirrorFillRule.EVENODD -> PathFillType.EvenOdd
            }
        for (cmd in commands) {
            when (cmd) {
                is MirrorPathCommand.MoveTo -> path.moveTo(cmd.x.toFloat(), cmd.y.toFloat())
                is MirrorPathCommand.LineTo -> path.lineTo(cmd.x.toFloat(), cmd.y.toFloat())
                is MirrorPathCommand.QuadTo ->
                    path.quadraticTo(
                        cmd.x1.toFloat(),
                        cmd.y1.toFloat(),
                        cmd.x.toFloat(),
                        cmd.y.toFloat(),
                    )
                is MirrorPathCommand.CubicTo ->
                    path.cubicTo(
                        cmd.x1.toFloat(),
                        cmd.y1.toFloat(),
                        cmd.x2.toFloat(),
                        cmd.y2.toFloat(),
                        cmd.x.toFloat(),
                        cmd.y.toFloat(),
                    )
                MirrorPathCommand.Close -> path.close()
            }
        }
        return path
    }
}
