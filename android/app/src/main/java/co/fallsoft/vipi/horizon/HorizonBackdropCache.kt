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
)

/**
 * Immutable cache key invalidating the offscreen static Horizon world backdrop strictly when visual
 * inputs change — NEVER on ambient animation phase ticks. All float inputs are sanitized against
 * `NaN`/`Infinity` before rounding so `roundToInt()` can never throw.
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
) {
    companion object {
        private fun safeRoundToInt(value: Float, fallback: Int = 0): Int =
            if (value.isFinite()) value.roundToInt() else fallback

        fun from(input: HorizonBackdropCacheInput): HorizonBackdropCacheKey {
            val bldIds =
                ArrayList<String>(input.foregroundBuildingIds.size + input.peerBuildingIds.size + 1)
                    .apply {
                        input.selfBuildingId?.takeIf { it.isNotBlank() }?.let { add("self:$it") }
                        input.peerBuildingIds.entries
                            .sortedBy { it.key }
                            .forEach { (k, v) -> add("$k:$v") }
                        addAll(input.foregroundBuildingIds)
                    }
            val safeExpand = if (input.expandFraction.isFinite()) input.expandFraction else 0f
            return HorizonBackdropCacheKey(
                widthPx = safeRoundToInt(input.widthPx, fallback = 1).coerceAtLeast(1),
                heightPx = safeRoundToInt(input.heightPx, fallback = 1).coerceAtLeast(1),
                minuteBucket = Math.floorMod(input.localMinuteOfDay, 1440) / 2,
                placeIds = input.placeIds,
                buildingIds = bldIds,
                expandBucket = (safeExpand.coerceIn(0f, 1f) * 100f).roundToInt(),
                darkTheme = input.darkTheme,
                aloneTimeActive = input.aloneTimeActive,
                panBucketPx = safeRoundToInt(input.panOffsetPx, fallback = 0),
                activeStudioScene = input.activeStudioScene,
                activeRitualWindow = input.activeRitualWindow,
                hasTimezoneStops = input.hasTimezoneStops,
            )
        }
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
