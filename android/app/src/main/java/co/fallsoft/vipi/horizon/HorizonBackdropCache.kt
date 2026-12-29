package co.fallsoft.vipi.horizon

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.graphics.ShaderBrush
import kotlin.math.roundToInt

internal data class HorizonBackdropCacheInput(
    val widthPx: Float,
    val heightPx: Float,
    val localMinuteOfDay: Int,
    val placeIds: List<String>,
    val selfBuildingId: String?,
    val peerBuildingIds: Map<String, String>,
    val foregroundBuildingIds: List<String>,
    val expandFraction: Float,
    val darkTheme: Boolean,
    val aloneTimeActive: Boolean,
    val panOffsetPx: Float,
    val activeStudioScene: Boolean,
    val activeRitualWindow: Boolean,
    val hasTimezoneStops: Boolean,
    val worldCircumferencePx: Float = 0f,
    val timezoneStopsSignature: String = "",
)

/**
 * Immutable cache key invalidating the offscreen static Horizon world backdrop strictly when visual
 * inputs change — NEVER on ambient animation phase ticks. For multi-place cyclic worlds whose ring
 * fits within [MAX_PANORAMA_STRIP_PX] (or safe 4× downsample), the full cyclic panorama strip is
 * cached ONCE and `panBucketPx` is forced to `0` so horizontal drags translate/wrap on the GPU with
 * zero re-rasterizations. All float inputs are sanitized against `NaN`/`Infinity` before rounding
 * so `roundToInt()` can never throw.
 */
internal data class HorizonBackdropCacheKey(
    val widthPx: Int,
    val heightPx: Int,
    val minuteBucket: Int,
    val placeIds: List<String>,
    val buildingIds: List<String>,
    val expandBucket: Int,
    val darkTheme: Boolean,
    val aloneTimeActive: Boolean,
    val panBucketPx: Int,
    val activeStudioScene: Boolean,
    val activeRitualWindow: Boolean,
    val hasTimezoneStops: Boolean,
    val isPanoramicStrip: Boolean = false,
    val stripWidthPx: Int = 0,
    val stripHeightPx: Int = 0,
    val timezoneStopsSignature: String = "",
) {
    companion object {
        const val MAX_PANORAMA_STRIP_PX: Int = 4096
        const val MAX_PANORAMA_CIRCUMFERENCE_SCALE: Float = 4f
        const val MINUTE_BUCKET_SPAN: Int = 10

        private fun safeRoundToInt(value: Float, fallback: Int = 0): Int =
            if (value.isFinite()) value.roundToInt() else fallback

        fun timezoneSignature(stops: List<HorizonTimezoneStop>): String =
            if (stops.size < 2) ""
            else
                stops.joinToString(",") { stop ->
                    val xMilli = if (stop.xFrac.isFinite()) (stop.xFrac * 1000f).roundToInt() else 0
                    "$xMilli:${stop.utcOffsetMinutes}"
                }

        fun panoramaScaleX(worldCircumferencePx: Float, stripWidthPx: Int): Float {
            if (!worldCircumferencePx.isFinite() || worldCircumferencePx < 1f || stripWidthPx < 1) {
                return 1f
            }
            return (stripWidthPx.toFloat() / worldCircumferencePx).coerceIn(0.25f, 1f)
        }

        fun canCachePanoramaStrip(worldCircumferencePx: Float, heightPx: Float): Boolean {
            if (!worldCircumferencePx.isFinite() || !heightPx.isFinite()) return false
            if (worldCircumferencePx < 1f || heightPx < 1f) return false
            if (heightPx > MAX_PANORAMA_STRIP_PX.toFloat()) return false
            return worldCircumferencePx <=
                MAX_PANORAMA_STRIP_PX.toFloat() * MAX_PANORAMA_CIRCUMFERENCE_SCALE
        }

        fun resolvePanoramaStripWidthPx(worldCircumferencePx: Float, heightPx: Float): Int {
            if (!canCachePanoramaStrip(worldCircumferencePx, heightPx)) return 0
            return safeRoundToInt(worldCircumferencePx, fallback = 1)
                .coerceIn(1, MAX_PANORAMA_STRIP_PX)
        }

        fun from(input: HorizonBackdropCacheInput): HorizonBackdropCacheKey {
            val isMultiPlace = input.activeStudioScene && input.placeIds.size >= 2
            val stripW =
                if (isMultiPlace) {
                    resolvePanoramaStripWidthPx(input.worldCircumferencePx, input.heightPx)
                } else {
                    0
                }
            val usePanorama = stripW > 0
            val safeHeightPx =
                safeRoundToInt(input.heightPx, fallback = 1).coerceIn(1, MAX_PANORAMA_STRIP_PX)
            val bldIds =
                if (usePanorama) {
                    emptyList()
                } else {
                    ArrayList<String>(
                            input.foregroundBuildingIds.size + input.peerBuildingIds.size + 1
                        )
                        .apply {
                            input.selfBuildingId
                                ?.takeIf { it.isNotBlank() }
                                ?.let { add("self:$it") }
                            input.peerBuildingIds.entries
                                .sortedBy { it.key }
                                .forEach { (k, v) -> add("$k:$v") }
                            addAll(input.foregroundBuildingIds)
                        }
                }
            val safeExpand = if (input.expandFraction.isFinite()) input.expandFraction else 0f
            val panBucket =
                if (isMultiPlace && !usePanorama) safeRoundToInt(input.panOffsetPx, fallback = 0)
                else 0
            return HorizonBackdropCacheKey(
                widthPx = safeRoundToInt(input.widthPx, fallback = 1).coerceAtLeast(1),
                heightPx = safeHeightPx,
                minuteBucket = Math.floorMod(input.localMinuteOfDay, 1440) / MINUTE_BUCKET_SPAN,
                placeIds = input.placeIds,
                buildingIds = bldIds,
                expandBucket = (safeExpand.coerceIn(0f, 1f) * 4f).roundToInt(),
                darkTheme = input.darkTheme,
                aloneTimeActive = input.aloneTimeActive,
                panBucketPx = panBucket,
                activeStudioScene = input.activeStudioScene,
                activeRitualWindow = input.activeRitualWindow,
                hasTimezoneStops = input.hasTimezoneStops,
                isPanoramicStrip = usePanorama,
                stripWidthPx = stripW,
                stripHeightPx = if (usePanorama) safeHeightPx else 0,
                timezoneStopsSignature = input.timezoneStopsSignature,
            )
        }
    }
}

/**
 * Bounded LRU tracker recording cache hits/misses for static Horizon backdrop & panoramic strip
 * keys so multi-city pan caching is empirically verified by unit tests and runtime diagnostics.
 */
internal class HorizonBackdropStripCache(private val maxEntries: Int = 6) {
    private val entries = LinkedHashMap<HorizonBackdropCacheKey, Unit>(maxEntries + 1, 0.75f, true)
    var hits: Long = 0L
        private set

    var misses: Long = 0L
        private set

    fun resolve(key: HorizonBackdropCacheKey): Boolean {
        if (entries.containsKey(key)) {
            hits++
            return true
        }
        misses++
        entries[key] = Unit
        if (entries.size > maxEntries) {
            val eldest = entries.entries.iterator()
            if (eldest.hasNext()) {
                eldest.next()
                eldest.remove()
            }
        }
        return false
    }

    fun clear() {
        entries.clear()
        hits = 0L
        misses = 0L
    }
}

/**
 * Reusable AGSL watercolor sky shader handle allocated once per `(wash, widthPx, heightPx,
 * density)` and updated in-place via `setFloatUniform("uTimePhase", phase)` inside draw scope
 * without triggering composition invalidation or shader recompilation.
 */
class WatercolorSkyShaderHandle
internal constructor(
    private val shader: Any?,
    val brush: ShaderBrush,
) {
    private var lastPhase: Float = Float.NaN

    fun updatePhase(phase: Float): ShaderBrush {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader is RuntimeShader) {
            if (phase.isFinite() && phase != lastPhase) {
                shader.setFloatUniform("uTimePhase", phase)
                lastPhase = phase
            }
        }
        return brush
    }
}
