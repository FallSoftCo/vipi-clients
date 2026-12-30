package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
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

/** Curated 36×38 zero-stroke Mirror v3 character look for strolling Horizon promenade friends. */
data class PromenadeMirrorEnsemble(
    val speciesId: String,
    val parts: Map<String, String>,
)

/**
 * Aspect-preserving camera framing & promenade ground band (`y ~ 0.78..0.88`) for a studio place
 * scene.
 */
data class HorizonPlaceSceneViewport(
    val scalePtPerUnit: Float,
    val originXPt: Float,
    val originYPt: Float,
    val promenadeFootYPt: Float,
    val promenadeFootFraction: Float,
    val characterHeightPt: Float,
    val sceneBottomYPt: Float,
)

/**
 * Pure Compose `DrawScope` painter for the **Horizon v5.1 / v6.2 Seamless Flattened World**: blends
 * `C¹` horizontal timezone sky washes, individually hand-crafted 8-layer lineless gouache place
 * scenes (`place-scenes-v1.json.gz`), `54/54` studio building fallbacks
 * (`buildings-pack-v1.json.gz`), and organic biome-specific terrain planes.
 */
object HorizonFlattenedWorldPainter {
    const val DEFAULT_PLACE_ID: String = "us/ny/nyc/brooklyn/williamsburg"

    val PROMENADE_MIRROR_ENSEMBLES: List<PromenadeMirrorEnsemble> =
        listOf(
            PromenadeMirrorEnsemble(
                "red_fox",
                mapOf(
                    "glasses" to "glasses_round",
                    "outfit_outer" to "trench_editorial",
                    "scarf" to "scarf_knit",
                    "shoes" to "sneakers_canvas",
                ),
            ),
            PromenadeMirrorEnsemble(
                "triceratops",
                mapOf(
                    "headwear" to "bucket_hat",
                    "outfit_outer" to "quilted_vest",
                    "prop_hand" to "film_camera",
                ),
            ),
            PromenadeMirrorEnsemble(
                "tuxedo_cat",
                mapOf(
                    "headwear" to "beret_guava",
                    "glasses" to "cat_eye_glasses",
                    "outfit_base" to "breton_tee",
                    "bottoms" to "wide_trousers",
                ),
            ),
            PromenadeMirrorEnsemble(
                "barn_owl",
                mapOf(
                    "glasses" to "glasses_round",
                    "outfit_outer" to "turtleneck_blazer",
                    "prop_hand" to "open_book",
                ),
            ),
            PromenadeMirrorEnsemble(
                "shiba_inu",
                mapOf(
                    "outfit_base" to "cozy_cardigan",
                    "scarf" to "scarf_knit",
                    "bottoms" to "jeans_cuffed",
                    "prop_hand" to "coffee_cup",
                ),
            ),
            PromenadeMirrorEnsemble(
                "corgi",
                mapOf(
                    "headwear" to "beanie_knit",
                    "outfit_base" to "hoodie_cozy",
                    "shoes" to "chunky_sneakers",
                ),
            ),
            PromenadeMirrorEnsemble(
                "red_panda",
                mapOf("outfit_outer" to "kimono_haori", "prop_hand" to "boba_tea"),
            ),
            PromenadeMirrorEnsemble(
                "alpaca",
                mapOf(
                    "headwear" to "straw_sunhat",
                    "outfit_outer" to "serape_poncho",
                    "prop_hand" to "canvas_tote",
                ),
            ),
            PromenadeMirrorEnsemble(
                "capybara",
                mapOf(
                    "glasses" to "glasses_round",
                    "outfit_base" to "fisherman_cable_knit",
                    "bottoms" to "wide_trousers",
                ),
            ),
            PromenadeMirrorEnsemble(
                "fennec_fox",
                mapOf(
                    "outfit_base" to "linen_tunic",
                    "outfit_outer" to "crossbody_messenger",
                    "shoes" to "hiking_boots",
                ),
            ),
            PromenadeMirrorEnsemble(
                "axolotl",
                mapOf("outfit_outer" to "waxed_rain_slicker", "shoes" to "rubber_wellies"),
            ),
            PromenadeMirrorEnsemble(
                "octopus",
                mapOf(
                    "headwear" to "beret_guava",
                    "glasses" to "cat_eye_glasses",
                    "scarf" to "scarf_knit",
                ),
            ),
        )

    fun promenadeEnsembleForSlot(slot: Int): PromenadeMirrorEnsemble =
        PROMENADE_MIRROR_ENSEMBLES[Math.floorMod(slot, PROMENADE_MIRROR_ENSEMBLES.size)]

    private val PLACE_ID_PREFIX_ALIASES: List<Pair<String, String>> =
        listOf(
            "us/ny/nyc" to "us/nyc",
            "us/ca/la" to "us/la",
            "us/ca/napa_valley" to "us/napa_valley",
            "us/fl/miami" to "us/miami",
            "us/or/portland" to "us/portland",
            "us/il/chicago" to "us/chicago",
            "us/ma/boston" to "us/boston",
            "us/tx/austin" to "us/austin",
            "us/co/denver" to "us/denver",
            "us/hi/honolulu" to "us/honolulu",
        )

    fun normalizePlaceId(rawPlaceId: String): String {
        val cleaned = rawPlaceId.trim().lowercase().trim('/')
        if (cleaned.isEmpty()) return ""
        for ((aliasPrefix, canonicalPrefix) in PLACE_ID_PREFIX_ALIASES) {
            if (cleaned == aliasPrefix) return canonicalPrefix
            if (cleaned.startsWith("$aliasPrefix/")) {
                return canonicalPrefix + cleaned.removePrefix(aliasPrefix)
            }
        }
        return cleaned
    }

    fun resolvePlaceScene(
        rawPlaceId: String,
        store: HorizonPlaceSceneStore = HorizonPlaceSceneStore.DEFAULT,
    ): HorizonPlaceScene? {
        val normalized = normalizePlaceId(rawPlaceId)
        if (normalized.isEmpty()) return null
        return store.byId(normalized)
    }

    fun resolvePlaceScene(
        rawPlaceId: String,
        pack: HorizonPlaceScenePack,
    ): HorizonPlaceScene? {
        val normalized = normalizePlaceId(rawPlaceId)
        if (normalized.isEmpty()) return null
        return pack.byId(normalized)
    }

    fun resolveGeoBiomeFallback(
        rawPlaceId: String,
        atlas: HorizonGeoBiomeAtlas = HorizonGeoBiomeAtlas.WORLD_ATLAS_V1,
    ): HorizonResolvedPlaceBiome? {
        val normalized = normalizePlaceId(rawPlaceId)
        if (normalized.isEmpty()) return null
        return atlas.resolveById(normalized)
    }

    fun skyHazeAlphaForNightGlow(nightGlow: Float): Float =
        (1f - nightGlow.coerceIn(0f, 1f) * 0.85f).coerceIn(0.14f, 1f)

    internal fun isFullWidthSkyHazeBackdrop(
        layerName: String,
        prim: HorizonPackPrimitive,
        viewBoxW: Float,
    ): Boolean =
        layerName == "sky_haze" &&
            prim is HorizonPackPrimitive.Rect &&
            prim.x <= viewBoxW * 0.05f &&
            prim.w >= viewBoxW * 0.9f

    internal fun isTopClippedSunbeam(
        layerName: String,
        prim: HorizonPackPrimitive,
        originYPt: Float,
    ): Boolean {
        if (layerName != "sky_haze" || originYPt <= 2f) return false
        return when (prim) {
            is HorizonPackPrimitive.Path -> prim.d.contains(",0.0L") || prim.d.contains(",0L")
            is HorizonPackPrimitive.Ellipse -> {
                val grad = prim.gradient
                grad != null && grad.isRadial && prim.ry < grad.radius * 0.55f
            }
            else -> false
        }
    }

    internal fun isNightSuppressedSkyGlow(layerName: String, prim: HorizonPackPrimitive): Boolean {
        if (layerName != "sky_haze") return false
        return when (prim) {
            is HorizonPackPrimitive.Path ->
                prim.gradient != null && (prim.d.contains(",0.0L") || prim.d.contains(",0L"))
            is HorizonPackPrimitive.Ellipse -> prim.gradient?.isRadial == true
            else -> false
        }
    }

    fun computeSolarNightGlow(
        localMinuteOfDay: Int,
        aloneTimeActive: Boolean = false,
    ): Float {
        val base = HorizonTimezonePanorama.localNightGlowFactor(localMinuteOfDay).coerceIn(0f, 1f)
        return if (aloneTimeActive) (base * 0.64f).coerceIn(0f, 1f) else base
    }

    fun layerVerticalParallaxUnits(layerName: String, expandFraction: Float): Float {
        val collapse = 1f - expandFraction.coerceIn(0f, 1f)
        return when (layerName) {
            "sky_haze" -> collapse * 14f
            "far_horizon" -> collapse * 11f
            "mid_water" -> collapse * 6f
            "mid_landmark" -> collapse * 4.5f
            else -> 0f
        }
    }

    fun computePlaceSceneViewport(
        canvasWidthPt: Float,
        canvasHeightPt: Float,
        expandFraction: Float,
        viewBoxW: Float = 960f,
        viewBoxH: Float = 320f,
        sceneGroundY: Float = 232f,
    ): HorizonPlaceSceneViewport {
        val e = expandFraction.coerceIn(0f, 1f)
        val safeW = canvasWidthPt.coerceAtLeast(160f)
        val safeH = canvasHeightPt.coerceAtLeast(64f)
        val vbW = viewBoxW.coerceAtLeast(1f)
        val vbH = viewBoxH.coerceAtLeast(1f)
        val walkFrac = HorizonSceneGeometry.lerpFloat(0.81f, 0.85f, e)
        val footYPt = safeH * walkFrac
        val walkSceneY = (sceneGroundY + 11f).coerceAtMost(vbH - 12f)
        val widthFitScale = safeW / vbW
        val heightTargetScale = (safeH * HorizonSceneGeometry.lerpFloat(1.16f, 0.50f, e)) / vbH
        val scale = maxOf(widthFitScale, heightTargetScale)
        val originX = (safeW - vbW * scale) * 0.5f
        val originY = footYPt - walkSceneY * scale
        val charH = HorizonSceneGeometry.lerpFloat(40f, 68f, e)
        return HorizonPlaceSceneViewport(
            scalePtPerUnit = scale,
            originXPt = originX,
            originYPt = originY,
            promenadeFootYPt = footYPt,
            promenadeFootFraction = walkFrac,
            characterHeightPt = charH,
            sceneBottomYPt = originY + vbH * scale,
        )
    }

    fun resolveFocusedPeerAnchorXFrac(
        layout: HorizonSceneLayout,
        focusedPeerId: String?,
        peerCharacterXOverrides: Map<String, Float> = emptyMap(),
    ): Float {
        if (focusedPeerId.isNullOrBlank()) return 0.5f
        val orb = layout.peerOrbs.firstOrNull { it.peerId == focusedPeerId } ?: return 0.5f
        val cx = peerCharacterXOverrides[focusedPeerId] ?: orb.centerXPt
        return (cx / layout.canvasWidthPt.coerceAtLeast(160f)).coerceIn(0.14f, 0.86f)
    }

    fun distinctNormalizedPlaceIds(
        primaryPlaceId: String,
        peerPlaceIds: List<String>,
    ): List<String> {
        val result = ArrayList<String>(1 + peerPlaceIds.size)
        for (raw in listOf(primaryPlaceId) + peerPlaceIds) {
            val norm = normalizePlaceId(raw)
            if (norm.isNotEmpty() && norm !in result) result += norm
            if (result.size == 4) break
        }
        return result
    }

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
        drawTimezoneStopsSkyColumns(stops, utcMinutes, columnWidthPx)
    }

    fun DrawScope.drawTimezoneStopsSkyColumns(
        stops: List<HorizonTimezoneStop>,
        utcMinutes: Int,
        columnWidthPx: Float = 8f,
    ) {
        if (stops.isEmpty()) return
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
        logicalWidthPx: Float = size.width,
    ) {
        if (zones.isEmpty()) return
        val targetW = logicalWidthPx.coerceAtLeast(1f)
        var x = 0f
        val h = (size.height - groundY).coerceAtLeast(1f)
        while (x < targetW) {
            val frac = ((x + columnWidthPx * 0.5f) / targetW).coerceIn(0f, 1f)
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
                    targetW * 0.30f,
                    groundY - 2f,
                    targetW * 0.70f,
                    groundY + 2f,
                    targetW,
                    groundY,
                )
                lineTo(targetW, groundY + 4f)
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
        val vbH = conn.viewBoxH.coerceAtLeast(1f)
        val scale = targetWidth / vbW
        val alphaScale = opacity.coerceIn(0f, 1f)
        if (alphaScale <= 0.005f) return

        val topY = groundY - conn.groundY * scale
        val halfW = targetWidth * 0.5f
        val layerBounds = Rect(seamX - halfW, topY, seamX + halfW, topY + vbH * scale)
        drawIntoCanvas { canvas ->
            canvas.saveLayer(layerBounds, Paint())
            withTransform({
                translate(left = seamX, top = topY)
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
            // Feather connector left/right edges so side ground aprons melt cleanly into adjacent
            // biomes.
            drawRect(
                brush =
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.14f to Color.Black.copy(alpha = 0.6f),
                        0.28f to Color.Black,
                        0.72f to Color.Black,
                        0.86f to Color.Black.copy(alpha = 0.6f),
                        1f to Color.Transparent,
                        startX = seamX - halfW,
                        endX = seamX + halfW,
                    ),
                topLeft = Offset(seamX - halfW, topY),
                size = Size(targetWidth, vbH * scale),
                blendMode = BlendMode.DstIn,
            )
            canvas.restore()
        }
    }

    /**
     * Renders an individually hand-crafted multi-layer place scene (`place-scenes-v1.json.gz`),
     * scaling `lit_night` smoothly by `nightGlow` (`0f` midday -> `1f` night).
     */
    fun DrawScope.drawPlaceScene(
        scene: HorizonPlaceScene,
        layerOrder: List<String> = HorizonPlaceSceneStore.DEFAULT.layerOrder,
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

    /**
     * Aspect-preserving Floor `+0.5` live viewport renderer for `place-scenes-v1.json.gz` with
     * 8-layer `expandFraction` vertical parallax, continuous `localMinuteOfDay` solar atmosphere,
     * `aloneTimeActive` sanctuary desaturation, and luminous `lit_night` interior/lantern pools.
     */
    fun DrawScope.drawResponsivePlaceScene(
        scene: HorizonPlaceScene,
        viewport: HorizonPlaceSceneViewport,
        pxPerPt: Float,
        localMinuteOfDay: Int,
        expandFraction: Float,
        skyWash: HorizonSkyWash,
        aloneTimeActive: Boolean = false,
        layerOrder: List<String> = HorizonPlaceSceneStore.DEFAULT.layerOrder,
        includeSolarGlaze: Boolean = true,
        logicalWidthPx: Float = size.width,
        skipSkyHazeBackdrop: Boolean = false,
    ) {
        val targetW = logicalWidthPx.coerceAtLeast(1f)
        val scalePx = viewport.scalePtPerUnit * pxPerPt
        val oxPx = viewport.originXPt * pxPerPt
        val oyPx = viewport.originYPt * pxPerPt
        val sceneBottomPx = viewport.sceneBottomYPt * pxPerPt
        if (sceneBottomPx < size.height + 1f) {
            val baseCol = extractBottomGroundColor(scene)
            val topY = (sceneBottomPx - 2f * pxPerPt).coerceAtLeast(0f)
            drawRect(
                Brush.verticalGradient(
                    listOf(
                        baseCol,
                        baseCol.copy(
                            red = baseCol.red * 0.82f,
                            green = baseCol.green * 0.82f,
                            blue = baseCol.blue * 0.84f,
                        ),
                    ),
                    topY,
                    size.height.coerceAtLeast(topY + 1f),
                ),
                Offset(0f, topY),
                Size(targetW, (size.height - topY).coerceAtLeast(1f)),
            )
        }

        val rawNightGlow =
            HorizonTimezonePanorama.localNightGlowFactor(localMinuteOfDay).coerceIn(0f, 1f)
        val skyHazeAlpha = skyHazeAlphaForNightGlow(rawNightGlow)
        for (layer in layerOrder) {
            if (layer == "lit_night") continue
            val prims = scene.layerPrimitives(layer)
            if (prims.isEmpty()) continue
            val layerAlpha = if (layer == "sky_haze") skyHazeAlpha else 1f
            val parallaxY = layerVerticalParallaxUnits(layer, expandFraction)
            withTransform({
                translate(left = oxPx, top = oyPx + parallaxY * scalePx)
                scale(scaleX = scalePx, scaleY = scalePx, pivot = Offset.Zero)
            }) {
                for (prim in prims) {
                    if (
                        skipSkyHazeBackdrop &&
                            isFullWidthSkyHazeBackdrop(layer, prim, scene.viewBoxW)
                    ) {
                        continue
                    }
                    if (
                        skipSkyHazeBackdrop &&
                            rawNightGlow >= 0.45f &&
                            isNightSuppressedSkyGlow(layer, prim)
                    ) {
                        continue
                    }
                    if (isTopClippedSunbeam(layer, prim, viewport.originYPt)) continue
                    drawPackPrimitive(prim, layerAlpha)
                }
            }
        }

        if (includeSolarGlaze) {
            drawSolarAndSanctuaryGlaze(
                localMinuteOfDay = localMinuteOfDay,
                aloneTimeActive = aloneTimeActive,
                skyWash = skyWash,
            )
        }

        val glow = computeSolarNightGlow(localMinuteOfDay, aloneTimeActive)
        val litPrims = scene.layerPrimitives("lit_night")
        if (glow > 0.005f && litPrims.isNotEmpty()) {
            withTransform({
                translate(left = oxPx, top = oyPx)
                scale(scaleX = scalePx, scaleY = scalePx, pivot = Offset.Zero)
            }) {
                for (prim in litPrims) {
                    drawPackPrimitive(prim, glow)
                }
            }
        }
    }

    /**
     * Studio `54/54` `HorizonBuildingPackPainter` fallback vignette for any of the `221` geo-atlas
     * places that does not yet have a dedicated `place-scenes-v1.json.gz` entry.
     */
    fun DrawScope.drawGeoBiomeFallbackScene(
        place: HorizonResolvedPlaceBiome,
        viewport: HorizonPlaceSceneViewport,
        pxPerPt: Float,
        localMinuteOfDay: Int,
        skyWash: HorizonSkyWash,
        aloneTimeActive: Boolean = false,
        buildingPack: HorizonBuildingPack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1,
        includeSolarGlaze: Boolean = true,
        segmentLeftPx: Float = 0f,
        segmentWidthPx: Float = size.width,
        logicalWidthPx: Float = size.width,
    ) {
        val groundTopPx = (viewport.promenadeFootYPt - 10f) * pxPerPt
        drawBlendedGroundPlane(
            zones = listOf(HorizonBiomeBlendZone(0.5f, place)),
            groundY = groundTopPx,
            logicalWidthPx = logicalWidthPx,
        )
        val profile = place.baseBiome.profile
        val signature = place.signatureBuildings.mapNotNull { buildingPack.byId(it) }
        val pool =
            if (signature.isNotEmpty()) signature else buildingPack.forBiome(profile.defaultDensity)
        if (pool.isEmpty()) return

        val count =
            pool.size.coerceIn(
                profile.minStructures.coerceAtLeast(2),
                profile.maxStructures.coerceAtMost(6),
            )
        val selected = List(count) { idx -> pool[idx % pool.size] }
        val glow = computeSolarNightGlow(localMinuteOfDay, aloneTimeActive)
        val safeSegW = segmentWidthPx.coerceAtLeast(1f)
        val targetWidthPx = (safeSegW / (count + 0.4f)).coerceIn(72f * pxPerPt, 168f * pxPerPt)

        selected.forEachIndexed { idx, bld ->
            val frac = (idx + 0.5f) / count.toFloat()
            val cx = segmentLeftPx + safeSegW * (0.08f + frac * 0.84f)
            drawPackBuilding(
                building = bld,
                centerX = cx,
                baselineY = groundTopPx + 2f * pxPerPt,
                targetWidth = targetWidthPx,
                nightGlow = glow,
                opacity = 1f,
            )
        }

        if (includeSolarGlaze) {
            drawSolarAndSanctuaryGlaze(
                localMinuteOfDay = localMinuteOfDay,
                aloneTimeActive = aloneTimeActive,
                skyWash = skyWash,
            )
        }
    }

    /**
     * Horizontal slice bounds and Porter-Duff cross-fade ramp for seamless multi-biome stitching.
     */
    data class MultiBiomeSliceWindow(
        val leftPx: Float,
        val rightPx: Float,
        val fadeInStartPx: Float,
        val fadeInEndPx: Float,
    ) {
        val hasLeftFeather: Boolean
            get() = fadeInEndPx > fadeInStartPx
    }

    /**
     * Computes overlapping cross-fade slice geometry (`totalBlendWidth = overlapFraction * segW`)
     * so adjacent biome sky, midground, and ground layers blend seamlessly without vertical cut
     * lines.
     */
    fun computeMultiBiomeSliceWindow(
        index: Int,
        count: Int,
        totalWidthPx: Float,
        overlapFraction: Float = 0.36f,
    ): MultiBiomeSliceWindow {
        val safeCount = count.coerceAtLeast(1)
        val segW = totalWidthPx / safeCount.toFloat()
        val halfBlend = (segW * (overlapFraction.coerceIn(0f, 0.45f) * 0.5f)).coerceAtLeast(0f)
        val leftPx = (index * segW - if (index > 0) halfBlend else 0f).coerceAtLeast(0f)
        val rightPx =
            ((index + 1) * segW + if (index < safeCount - 1) halfBlend else 0f).coerceAtMost(
                totalWidthPx
            )
        val fadeStart = if (index > 0) leftPx else 0f
        val fadeEnd = if (index > 0) (index * segW + halfBlend).coerceAtMost(rightPx) else 0f
        return MultiBiomeSliceWindow(
            leftPx = leftPx,
            rightPx = rightPx,
            fadeInStartPx = fadeStart,
            fadeInEndPx = fadeEnd,
        )
    }

    /**
     * Multi-timezone flattened panorama renderer: blends `2..4` friend neighborhood biomes across
     * horizontal slices with per-stop local solar lighting, alpha-feathered sky/midground/ground
     * transitions, and physical biome seam connectors.
     */
    fun DrawScope.drawMultiPlacePanorama(
        placeIds: List<String>,
        viewport: HorizonPlaceSceneViewport,
        pxPerPt: Float,
        localMinuteOfDay: Int,
        expandFraction: Float,
        skyWash: HorizonSkyWash,
        aloneTimeActive: Boolean = false,
        store: HorizonPlaceSceneStore = HorizonPlaceSceneStore.DEFAULT,
    ) {
        if (placeIds.isEmpty()) return
        val primaryOffset = resolveGeoBiomeFallback(placeIds.first())?.utcOffsetMinutes ?: 0
        val anchorUtc = localMinuteOfDay - primaryOffset
        val segW = size.width / placeIds.size.toFloat()
        val terrains = ArrayList<String>(placeIds.size)
        val layerPaint = Paint()

        placeIds.forEachIndexed { idx, pid ->
            val geo = resolveGeoBiomeFallback(pid)
            val stopMinute =
                Math.floorMod(anchorUtc + (geo?.utcOffsetMinutes ?: primaryOffset), 1440)
            val scene = resolvePlaceScene(pid, store)
            val surface = geo?.foregroundSurface ?: "brownstone_sidewalk"
            terrains += terrainWireName(terrainStyleFor(surface))
            val slice =
                computeMultiBiomeSliceWindow(
                    index = idx,
                    count = placeIds.size,
                    totalWidthPx = size.width,
                )
            val drawSliceContent: DrawScope.() -> Unit = {
                if (scene != null) {
                    drawResponsivePlaceScene(
                        scene = scene,
                        viewport = viewport,
                        pxPerPt = pxPerPt,
                        localMinuteOfDay = stopMinute,
                        expandFraction = expandFraction,
                        skyWash = skyWash,
                        aloneTimeActive = aloneTimeActive,
                        layerOrder = store.layerOrder,
                        skipSkyHazeBackdrop = placeIds.size >= 2,
                    )
                } else if (geo != null) {
                    drawGeoBiomeFallbackScene(
                        place = geo,
                        viewport = viewport,
                        pxPerPt = pxPerPt,
                        localMinuteOfDay = stopMinute,
                        skyWash = skyWash,
                        aloneTimeActive = aloneTimeActive,
                    )
                }
            }
            drawFeatheredMultiBiomeSlice(
                slice = slice,
                layerPaint = layerPaint,
                drawSliceContent = drawSliceContent,
            )
        }

        val groundYPx = viewport.promenadeFootYPt * pxPerPt
        val connWidthPx = (88f * pxPerPt).coerceAtMost(segW * 0.55f)
        for (seamIdx in 1 until placeIds.size) {
            val resolvedConn =
                HorizonConnectorPackCodec.CONNECTORS_PACK_V1.resolveConnector(
                    terrains[seamIdx - 1],
                    terrains[seamIdx],
                ) ?: continue
            val rightGeo = resolveGeoBiomeFallback(placeIds[seamIdx])
            val seamMinute =
                Math.floorMod(anchorUtc + (rightGeo?.utcOffsetMinutes ?: primaryOffset), 1440)
            drawConnector(
                resolved = resolvedConn,
                seamX = seamIdx * segW,
                groundY = groundYPx,
                targetWidth = connWidthPx,
                nightGlow = computeSolarNightGlow(seamMinute, aloneTimeActive),
                opacity = 0.94f,
            )
        }
    }

    private fun DrawScope.drawFeatheredMultiBiomeSlice(
        slice: MultiBiomeSliceWindow,
        layerPaint: Paint,
        drawSliceContent: DrawScope.() -> Unit,
    ) {
        if (!slice.hasLeftFeather) {
            withTransform({
                clipRect(
                    left = slice.leftPx,
                    top = 0f,
                    right = slice.rightPx,
                    bottom = size.height,
                )
            }) {
                drawSliceContent()
            }
            return
        }
        val layerBounds = Rect(slice.leftPx, 0f, slice.rightPx, size.height)
        drawIntoCanvas { canvas ->
            canvas.saveLayer(layerBounds, layerPaint)
            withTransform({
                clipRect(
                    left = slice.leftPx,
                    top = 0f,
                    right = slice.rightPx,
                    bottom = size.height,
                )
            }) {
                drawSliceContent()
            }
            val fadeSpan = (slice.fadeInEndPx - slice.fadeInStartPx).coerceAtLeast(1f)
            val sliceW = (slice.rightPx - slice.leftPx).coerceAtLeast(1f)
            val endStop = ((slice.fadeInEndPx - slice.leftPx) / sliceW).coerceIn(0.01f, 1f)
            drawRect(
                brush =
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        (endStop * 0.25f) to Color.White.copy(alpha = 0.146f),
                        (endStop * 0.5f) to Color.White.copy(alpha = 0.5f),
                        (endStop * 0.75f) to Color.White.copy(alpha = 0.854f),
                        endStop to Color.White,
                        1f to Color.White,
                        startX = slice.leftPx,
                        endX = slice.leftPx + maxOf(sliceW, fadeSpan),
                    ),
                topLeft = Offset(slice.leftPx, 0f),
                size = Size(sliceW, size.height),
                blendMode = BlendMode.DstIn,
            )
            canvas.restore()
        }
    }

    internal fun DrawScope.drawSolarAndSanctuaryGlaze(
        localMinuteOfDay: Int,
        aloneTimeActive: Boolean,
        skyWash: HorizonSkyWash,
        alphaScale: Float = 1f,
    ) {
        val h = Math.floorMod(localMinuteOfDay, 1440) / 60f
        val (glazeColor, rawGlazeAlpha) =
            when {
                h < 5.0f || h >= 20.75f -> Color(0xFF14112BL) to 0.40f
                h < 7.75f -> {
                    val u = 1f - ((h - 5.0f) / 2.75f).coerceIn(0f, 1f)
                    Color(0xFF3E3058L) to (0.26f * u)
                }
                h < 16.0f -> Color(0xFFEAF4FAL) to 0.04f
                h < 19.0f -> {
                    val peak = 1f - abs(((h - 17.5f) / 1.5f)).coerceIn(0f, 1f)
                    Color(0xFFFFB46EL) to (0.11f * peak)
                }
                else -> {
                    val u = ((h - 19.0f) / 1.75f).coerceIn(0f, 1f)
                    Color(0xFF1D173BL) to (0.14f + 0.26f * u)
                }
            }
        val glazeAlpha = rawGlazeAlpha * alphaScale.coerceIn(0f, 1f)
        if (glazeAlpha > 0.005f) {
            drawRect(
                Brush.verticalGradient(
                    0f to glazeColor.copy(alpha = 0f),
                    0.32f to glazeColor.copy(alpha = 0f),
                    0.64f to glazeColor.copy(alpha = glazeAlpha * 0.56f),
                    1f to glazeColor.copy(alpha = glazeAlpha),
                ),
                Offset.Zero,
                size,
            )
        }
        if (aloneTimeActive) {
            val scale = alphaScale.coerceIn(0f, 1f)
            val veil = Color(skyWash.lowerMidArgb)
            drawRect(
                Brush.verticalGradient(
                    0f to veil.copy(alpha = 0f),
                    0.30f to veil.copy(alpha = 0.06f * scale),
                    0.65f to veil.copy(alpha = 0.20f * scale),
                    1f to veil.copy(alpha = 0.28f * scale),
                ),
                Offset.Zero,
                size,
            )
        }
    }

    private fun extractBottomGroundColor(scene: HorizonPlaceScene): Color {
        val gs = scene.layerPrimitives("ground_surface")
        for (prim in gs.asReversed()) {
            if (
                prim is HorizonPackPrimitive.Rect &&
                    prim.w >= scene.viewBoxW * 0.8f &&
                    prim.y + prim.h >= scene.viewBoxH - 4f
            ) {
                val hex = prim.gradient?.stops?.maxByOrNull { it.offset }?.hex ?: prim.fillHex
                val parsed = hex?.let { parsePackHex(it, 1f) }
                if (parsed != null) return parsed
            }
        }
        val first = gs.firstOrNull()
        val fallbackHex = first?.gradient?.stops?.lastOrNull()?.hex ?: first?.fillHex
        return fallbackHex?.let { parsePackHex(it, 1f) } ?: Color(0xFF4E423EL)
    }
}
