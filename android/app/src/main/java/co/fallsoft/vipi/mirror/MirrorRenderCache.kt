package co.fallsoft.vipi.mirror

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType

/**
 * Bounded thread-safe LRU caches for `MirrorAvatarCanvas` geometry & colors, eliminating per-frame
 * `Path` allocations and keeping resting chat/inbox avatars at zero idle CPU.
 */
object MirrorRenderCache {
    private const val MAX_PATH_ENTRIES = 512
    private const val MAX_COLOR_ENTRIES = 256
    const val SMALL_AVATAR_SINGLE_SHADOW_PX = 144f

    private data class PathKey(val commands: List<MirrorPathCommand>, val fillRule: MirrorFillRule)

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

    @Volatile
    var pathCacheHits: Long = 0L
        private set

    @Volatile
    var pathCacheMisses: Long = 0L
        private set

    fun cachedPathCount(): Int = synchronized(lock) { pathCache.size }

    fun clearForTests() {
        synchronized(lock) {
            pathCache.clear()
            colorCache.clear()
        }
        pathCacheHits = 0L
        pathCacheMisses = 0L
    }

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
