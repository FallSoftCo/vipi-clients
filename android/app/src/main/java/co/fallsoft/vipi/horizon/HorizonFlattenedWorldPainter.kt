package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.cos

/**
 * Pure Compose `DrawScope` painter for the **Horizon v5.0 Seamless Flattened World**: blends `C¹`
 * horizontal timezone sky washes, overlapping cosine-feathered biome parallax backdrops, and
 * smoothly transitioning foreground ground surfaces across arbitrary real-world contact zones
 * resolved from `HorizonGeoBiomeAtlas.WORLD_ATLAS_V1`.
 */
object HorizonFlattenedWorldPainter {
    fun DrawScope.drawBlendedSkyColumns(
        zones: List<HorizonBiomeBlendZone>,
        utcMinutes: Int,
        columnWidthPx: Float = 8f,
    ) {
        if (zones.isEmpty()) return
        val stops = zones.map { HorizonTimezoneStop(it.xFrac, it.utcOffsetMinutes, it.place.name) }
        var x = 0f
        while (x < size.width) {
            val frac = ((x + columnWidthPx * 0.5f) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val s = HorizonTimezonePanorama.sampleSkyColumn(frac, utcMinutes, stops)
            drawRect(
                Brush.verticalGradient(
                    0f to Color(s.zenithArgb),
                    0.5f to Color(s.midArgb),
                    1f to Color(s.horizonArgb),
                ),
                Offset(x, 0f),
                Size(columnWidthPx + 1f, size.height),
            )
            x += columnWidthPx
        }
    }

    fun DrawScope.drawBlendedGroundPlane(
        zones: List<HorizonBiomeBlendZone>,
        groundY: Float,
        columnWidthPx: Float = 10f,
    ) {
        if (zones.isEmpty()) return
        var x = 0f
        val h = (size.height - groundY).coerceAtLeast(1f)
        while (x < size.width) {
            val frac = ((x + columnWidthPx * 0.5f) / size.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val sample = HorizonBiomeBlender.sample(frac, zones)
            var r = 0f
            var g = 0f
            var b = 0f
            for (i in zones.indices) {
                val w = sample.weights[i]
                val c = surfaceColor(zones[i].place.foregroundSurface)
                r += c.red * w
                g += c.green * w
                b += c.blue * w
            }
            drawRect(Color(r, g, b, 1f), Offset(x, groundY), Size(columnWidthPx + 1f, h))
            x += columnWidthPx
        }
    }

    /** Cosine-feathered visibility envelope (`0 -> 1 -> 0`) for cross-biome parallax blending. */
    fun featheredZoneAlpha(xFrac: Float, zoneCenter: Float, halfSpan: Float): Float {
        val dist = kotlin.math.abs(xFrac - zoneCenter)
        if (dist >= halfSpan) return 0f
        return ((1f + cos((dist / halfSpan.coerceAtLeast(0.001f)) * PI.toFloat())) * 0.5f).coerceIn(
            0f,
            1f,
        )
    }

    fun surfaceColor(surface: String): Color =
        when (surface) {
            "granite_avenue" -> Color(0xFF3E3B4EL)
            "brick_cobble" -> Color(0xFF9C7868L)
            "brownstone_sidewalk" -> Color(0xFFBBA896L)
            "timber_boardwalk" -> Color(0xFF9B7652L)
            "packed_earth_oasis" -> Color(0xFFD2A074L)
            "gravel_trail" -> Color(0xFF968C7EL)
            "dirt_lane" -> Color(0xFFC6AE82L)
            "bamboo_boardwalk" -> Color(0xFF7D6242L)
            "fan_cobble" -> Color(0xFFB8A698L)
            else -> Color(0xFFC8BCB0L)
        }
}
