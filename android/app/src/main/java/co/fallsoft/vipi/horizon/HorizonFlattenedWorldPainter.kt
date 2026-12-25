package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/** Ground/terrain material archetype replacing uniform brick grids with organic biome grounds. */
enum class HorizonTerrainStyle {
    RAIN_BOULEVARD,
    IRREGULAR_COBBLES,
    FLAGSTONE_TREE_WALK,
    ALPINE_MEADOW_STREAM,
    DESERT_SAND_OASIS,
    TOBI_ISHI_GARDEN,
    TIMBER_PIER_WATER,
    COUNTRY_DIRT_MEDIAN,
    BAMBOO_LOTUS_TERRACE,
}

/**
 * Pure Compose `DrawScope` painter for the **Horizon v5.1 Seamless Flattened World**: blends `C¹`
 * horizontal timezone sky washes, overlapping cosine-feathered biome parallax backdrops, and
 * **organic biome-specific terrain planes** (zero repetitive brick grids!).
 */
object HorizonFlattenedWorldPainter {
    fun terrainStyleFor(surface: String): HorizonTerrainStyle =
        when (surface) {
            "granite_avenue" -> HorizonTerrainStyle.RAIN_BOULEVARD
            "brick_cobble",
            "cast_iron_cobble" -> HorizonTerrainStyle.IRREGULAR_COBBLES
            "brownstone_sidewalk",
            "neighborhood_sidewalk" -> HorizonTerrainStyle.FLAGSTONE_TREE_WALK
            "gravel_trail" -> HorizonTerrainStyle.ALPINE_MEADOW_STREAM
            "packed_earth_oasis" -> HorizonTerrainStyle.DESERT_SAND_OASIS
            "fan_cobble" -> HorizonTerrainStyle.TOBI_ISHI_GARDEN
            "timber_boardwalk" -> HorizonTerrainStyle.TIMBER_PIER_WATER
            "dirt_lane" -> HorizonTerrainStyle.COUNTRY_DIRT_MEDIAN
            "bamboo_boardwalk" -> HorizonTerrainStyle.BAMBOO_LOTUS_TERRACE
            else -> HorizonTerrainStyle.FLAGSTONE_TREE_WALK
        }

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
        // Subtle organic horizon lip highlight (never a rigid dark grid!)
        val lip =
            Path().apply {
                moveTo(0f, groundY)
                cubicTo(
                    size.width * 0.30f,
                    groundY - 2f,
                    size.width * 0.70f,
                    groundY + 2f,
                    size.width,
                    groundY,
                )
                lineTo(size.width, groundY + 4f)
                lineTo(0f, groundY + 4f)
                close()
            }
        drawPath(lip, Color(0xFFFFF6E4L).copy(alpha = 0.22f))
    }

    /** Cosine-feathered visibility envelope (`0 -> 1 -> 0`) for cross-biome parallax blending. */
    fun featheredZoneAlpha(xFrac: Float, zoneCenter: Float, halfSpan: Float): Float {
        val dist = abs(xFrac - zoneCenter)
        if (dist >= halfSpan) return 0f
        return ((1f + cos((dist / halfSpan.coerceAtLeast(0.001f)) * PI.toFloat())) * 0.5f).coerceIn(
            0f,
            1f,
        )
    }

    fun surfaceColor(surface: String): Color =
        when (surface) {
            "granite_avenue" -> Color(0xFF2B283BL)
            "brick_cobble",
            "cast_iron_cobble" -> Color(0xFF8C6B5EL)
            "brownstone_sidewalk" -> Color(0xFFBDA995L)
            "timber_boardwalk" -> Color(0xFF3E7892L)
            "packed_earth_oasis" -> Color(0xFFD6A070L)
            "gravel_trail" -> Color(0xFF6B845EL)
            "dirt_lane" -> Color(0xFF7D925AL)
            "bamboo_boardwalk" -> Color(0xFF24463AL)
            "fan_cobble" -> Color(0xFF9C988EL)
            else -> Color(0xFFC2B6A8L)
        }

    fun terrainWireName(style: HorizonTerrainStyle): String =
        when (style) {
            HorizonTerrainStyle.RAIN_BOULEVARD -> "rain_boulevard"
            HorizonTerrainStyle.IRREGULAR_COBBLES -> "irregular_cobbles"
            HorizonTerrainStyle.FLAGSTONE_TREE_WALK -> "flagstone_tree_walk"
            HorizonTerrainStyle.ALPINE_MEADOW_STREAM -> "alpine_meadow_stream"
            HorizonTerrainStyle.DESERT_SAND_OASIS -> "desert_sand_oasis"
            HorizonTerrainStyle.TOBI_ISHI_GARDEN -> "tobi_ishi_garden"
            HorizonTerrainStyle.TIMBER_PIER_WATER -> "timber_pier_water"
            HorizonTerrainStyle.COUNTRY_DIRT_MEDIAN -> "country_dirt_median"
            HorizonTerrainStyle.BAMBOO_LOTUS_TERRACE -> "bamboo_lotus_terrace"
        }

    /**
     * Mounts a crafted physical biome connector (`connectors-pack-v1.json.gz`) at `seamX`,
     * horizontally mirroring when `resolved.mirrored == true` and scaling `litPrimitives` by
     * `nightGlow` (`0f` midday -> `1f` night).
     */
    fun DrawScope.drawConnector(
        resolved: HorizonResolvedConnector,
        seamX: Float,
        groundY: Float,
        targetWidth: Float,
        nightGlow: Float = 0f,
        opacity: Float = 1f,
    ) {
        val conn = resolved.connector
        val vbW = conn.viewBoxW.coerceAtLeast(1f)
        val scale = targetWidth / vbW
        val alphaScale = opacity.coerceIn(0f, 1f)
        if (alphaScale <= 0.005f) return

        withTransform({
            translate(left = seamX, top = groundY - conn.groundY * scale)
            scale(
                scaleX = if (resolved.mirrored) -scale else scale,
                scaleY = scale,
                pivot = Offset.Zero,
            )
            translate(left = -vbW * 0.5f, top = 0f)
        }) {
            for (prim in conn.primitives) {
                drawPackPrimitive(prim, alphaScale)
            }
            val glow = nightGlow.coerceIn(0f, 1f)
            if (glow > 0.01f && conn.litPrimitives.isNotEmpty()) {
                val litAlpha = alphaScale * glow
                for (prim in conn.litPrimitives) {
                    drawPackPrimitive(prim, litAlpha)
                }
            }
        }
    }

    /**
     * Renders an individually hand-crafted multi-layer place scene (`place-scenes-v1.json.gz`),
     * scaling `lit_night` smoothly by `nightGlow` (`0f` midday -> `1f` night).
     */
    fun DrawScope.drawPlaceScene(
        scene: HorizonPlaceScene,
        layerOrder: List<String> = HorizonPlaceScenePackCodec.PLACE_SCENES_V1.layerOrder,
        nightGlow: Float = 0f,
        opacity: Float = 1f,
    ) {
        val alphaScale = opacity.coerceIn(0f, 1f)
        if (alphaScale <= 0.005f) return
        val scaleX = size.width / scene.viewBoxW.coerceAtLeast(1f)
        val scaleY = size.height / scene.viewBoxH.coerceAtLeast(1f)
        val glow = nightGlow.coerceIn(0f, 1f)
        withTransform({ scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero) }) {
            for (layer in layerOrder) {
                val isLit = layer == "lit_night"
                val la = if (isLit) alphaScale * glow else alphaScale
                if (la <= 0.005f) continue
                for (prim in scene.layerPrimitives(layer)) {
                    drawPackPrimitive(prim, la)
                }
            }
        }
    }
}
