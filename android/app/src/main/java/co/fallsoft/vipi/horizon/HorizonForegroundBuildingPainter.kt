package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.mirror.MirrorActiveClipInstance
import co.fallsoft.vipi.mirror.MirrorAppearance
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorRenderCache
import kotlin.math.roundToInt

/**
 * Shared Compose `DrawScope` painter & 360° cyclic promenade adapter for foreground active routine
 * buildings (`HorizonForegroundBuildingPlanner`) seated flush on `placeViewport.promenadeFootYPt`
 * over the background `HorizonPlaceScene` biome across Floors `0`, `+0.5`, `+1`, `"Me"` Beat 3/4,
 * and the fixed `92pt` Participant-Filtered Chat Horizon.
 */
object HorizonForegroundBuildingPainter {
    val EMPTY_PLAN =
        HorizonForegroundBuildingPlan(
            placements = emptyList(),
            peerCharacterXOverrides = emptyMap(),
            visiblePeerIds = emptySet(),
            selfPlacement = null,
            worldCircumferencePt = 360f,
            wrappedPanOffsetPt = 0f,
            totalLotCount = 0,
            orderedPlaceIds = emptyList(),
        )

    fun buildForegroundPlan(
        state: LivingHorizonUiState,
        layout: HorizonSceneLayout,
        placeViewport: HorizonPlaceSceneViewport,
        distinctPlaceIds: List<String>,
        activeStudioScene: Boolean,
        effectivePanOffsetPt: Float = state.panOffsetPt,
    ): HorizonForegroundBuildingPlan {
        if (!activeStudioScene) return EMPTY_PLAN
        val slots = ArrayList<HorizonActiveBuildingSlot>()
        val selfBuildingId = state.selfActiveBuildingId?.trim()?.takeIf { it.isNotEmpty() }
        if (selfBuildingId != null) {
            val selfPreferredX =
                when {
                    state.peers.isEmpty() -> layout.canvasWidthPt * 0.56f
                    layout.isRtl -> layout.canvasWidthPt * 0.80f
                    else -> layout.canvasWidthPt * 0.20f
                }
            slots +=
                HorizonActiveBuildingSlot(
                    slotId = "self",
                    explicitBuildingId = selfBuildingId,
                    structureWire = "home",
                    placeId = state.placeId,
                    preferredXPt = selfPreferredX,
                    occupantPeerIds = emptyList(),
                    isSelf = true,
                )
        }

        val activePeers = state.peers.mapNotNull { p -> p.resolvedStructure(0L)?.let { p to it } }
        if (activePeers.isNotEmpty()) {
            val placeOffset = if (selfBuildingId != null && distinctPlaceIds.size >= 2) 1 else 0
            // Co-locate at most 2 peers sharing the exact same (placeId, structureWire,
            // explicitBuilding)
            val grouped =
                LinkedHashMap<String, MutableList<Pair<HorizonPeerPresence, HorizonStructureId>>>()
            activePeers.forEachIndexed { idx, (peer, structId) ->
                val explicitBldg = state.peerBuildingIds[peer.peerId]?.trim().orEmpty()
                val peerPlace =
                    state.peerPlaceByPeerId[peer.peerId]?.trim()?.takeIf { it.isNotEmpty() }
                        ?: if (distinctPlaceIds.isEmpty()) state.placeId
                        else {
                            distinctPlaceIds[(idx + placeOffset) % distinctPlaceIds.size]
                        }
                val normPlace = HorizonFlattenedWorldPainter.normalizePlaceId(peerPlace)
                val baseKey = "$normPlace|${structId.wire}|$explicitBldg"
                var bucketIdx = 0
                while ((grouped["$baseKey#$bucketIdx"]?.size ?: 0) >= 2) bucketIdx++
                grouped.getOrPut("$baseKey#$bucketIdx") { ArrayList() } += (peer to structId)
            }
            for ((bucketKey, members) in grouped) {
                val firstPeer = members.first().first
                val structId = members.first().second
                val explicitBldg = members.firstNotNullOfOrNull { (p, _) ->
                    state.peerBuildingIds[p.peerId]?.trim()?.takeIf { it.isNotEmpty() }
                }
                val slotPlace = bucketKey.substringBefore('|').ifEmpty { state.placeId }
                val matchingOrbX =
                    layout.peerOrbs.firstOrNull { it.peerId == firstPeer.peerId }?.centerXPt
                        ?: (layout.canvasWidthPt * 0.5f)
                slots +=
                    HorizonActiveBuildingSlot(
                        slotId = "lot_${firstPeer.peerId}_${structId.wire}",
                        explicitBuildingId = explicitBldg,
                        structureWire = structId.wire,
                        placeId = slotPlace,
                        preferredXPt = matchingOrbX,
                        occupantPeerIds = members.map { it.first.peerId },
                        isSelf = false,
                    )
            }
        }
        if (slots.isEmpty()) return EMPTY_PLAN
        return HorizonForegroundBuildingPlanner.plan(
            HorizonForegroundBuildingInput(
                canvasWidthPt = layout.canvasWidthPt,
                canvasHeightPt = layout.canvasHeightPt,
                promenadeFootYPt = placeViewport.promenadeFootYPt,
                characterHeightPt = placeViewport.characterHeightPt,
                expandFraction = layout.expandFraction,
                primaryLocalMinuteOfDay = state.localMinuteOfDay,
                primaryPlaceId = state.placeId,
                aloneTimeActive = state.aloneTimeActive,
                reservesTopBroadcastBand =
                    state.showInSpaceBroadcastStrip &&
                        state.broadcastItems.isNotEmpty() &&
                        layout.expandFraction >= 0.18f,
                distinctPlaceIds = distinctPlaceIds,
                timezoneStops = state.timezoneStops,
                panOffsetPt = effectivePanOffsetPt,
                sessionSeed = state.sessionSeed,
                slots = slots,
            )
        )
    }

    fun alignPeerOrbs(
        peerOrbs: List<HorizonPeerOrbLayout>,
        plan: HorizonForegroundBuildingPlan,
    ): List<HorizonPeerOrbLayout> {
        if (plan.totalLotCount == 0 || plan.peerCharacterXOverrides.isEmpty()) return peerOrbs
        return peerOrbs.mapNotNull { orb ->
            if (orb.peerId !in plan.visiblePeerIds) return@mapNotNull null
            val overrideX = plan.peerCharacterXOverrides[orb.peerId] ?: return@mapNotNull orb
            orb.copy(centerXPt = overrideX)
        }
    }

    /**
     * 360° cyclic sky column wash across multi-timezone ring stops (`stop[P] == stop[0]` at `1.0`
     * so panning past the last place wraps smoothly back into the first place's sky with zero
     * seam!).
     */
    /**
     * Evaluates the linear feather alpha (`0 -> 0.5 -> 1`) across `[segLeft - feather, segLeft +
     * feather]` without clipping the gradient endpoints to the viewport edges, so panoramic wrap
     * seams match identically (`0.5` at both `x = 0` and `x = circPx`).
     */
    internal fun cyclicSliceFeatherAlpha(x: Float, segLeft: Float, feather: Float): Float {
        if (!feather.isFinite() || feather <= 0.001f) return 1f
        return ((x - (segLeft - feather)) / (2f * feather)).coerceIn(0f, 1f)
    }

    /**
     * Resolves 360° cyclic timezone stops aligned to the center `(idx + 0.5) / count` of each city
     * slice in [drawCyclicMultiPlacePanorama] so seams — including the `last -> first` wrap at `0.0
     * / 1.0` — sit at the exact 50/50 cosine midpoint between neighboring skies.
     */
    internal fun centeredCyclicTimezoneStops(
        explicitStops: List<HorizonTimezoneStop>,
        distinctPlaces: List<String>,
    ): List<HorizonTimezoneStop> {
        if (explicitStops.size >= 2) return explicitStops
        if (distinctPlaces.size < 2) return emptyList()
        val allPlaces =
            distinctPlaces.mapNotNull(HorizonFlattenedWorldPainter::resolveGeoBiomeFallback)
        if (allPlaces.size < 2) return emptyList()
        return allPlaces.mapIndexed { idx, p ->
            HorizonTimezoneStop(
                xFrac = (idx + 0.5f) / allPlaces.size.toFloat(),
                utcOffsetMinutes = p.utcOffsetMinutes,
                cityLabel = p.name,
            )
        }
    }

    fun DrawScope.drawCyclicTimezoneSkyColumns(
        stops: List<HorizonTimezoneStop>,
        utcMinutes: Int,
        worldCircumferencePx: Float,
        panOffsetPx: Float,
        columnWidthPx: Float = 8f,
        logicalWidthPx: Float = size.width,
    ) {
        if (stops.isEmpty()) return
        val targetW = logicalWidthPx.coerceAtLeast(1f)
        val circ = worldCircumferencePx.coerceAtLeast(targetW)
        var x = 0f
        while (x < targetW) {
            val ringPx =
                HorizonForegroundBuildingPlanner.positiveMod(
                    x + columnWidthPx * 0.5f + panOffsetPx,
                    circ,
                )
            val frac = ringPx / circ
            val s = HorizonTimezonePanorama.sampleCyclicSkyColumn(frac, utcMinutes, stops)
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

    /**
     * 360° cyclic multi-place panorama renderer: wraps `2..N` neighborhood biomes seamlessly around
     * `worldCircumferencePx` as `panOffsetPx` scrolls, and mounts physical
     * `connectors-pack-v1.json.gz` terrain connectors across EVERY seam — including the `last →
     * first` wrap-around biome seam!
     */
    fun DrawScope.drawCyclicMultiPlacePanorama(
        placeIds: List<String>,
        viewport: HorizonPlaceSceneViewport,
        pxPerPt: Float,
        localMinuteOfDay: Int,
        expandFraction: Float,
        skyWash: HorizonSkyWash,
        aloneTimeActive: Boolean,
        worldCircumferencePt: Float,
        panOffsetPt: Float,
        store: HorizonPlaceSceneStore = HorizonPlaceSceneStore.DEFAULT,
        isPanoramicStrip: Boolean = false,
    ) {
        if (placeIds.isEmpty()) return
        val count = placeIds.size
        val skipSkyHaze =
            count >= 2 &&
                placeIds.count {
                    HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(it) != null
                } >= 2
        val worldW =
            if (isPanoramicStrip) {
                (worldCircumferencePt * pxPerPt).coerceAtLeast(size.width.coerceAtLeast(1f))
            } else {
                size.width.coerceAtLeast(1f)
            }
        val circPx =
            if (isPanoramicStrip) worldW else (worldCircumferencePt * pxPerPt).coerceAtLeast(worldW)
        val wrappedPanPx =
            if (isPanoramicStrip) 0f
            else HorizonForegroundBuildingPlanner.positiveMod(panOffsetPt * pxPerPt, circPx)
        val segW = circPx / count.toFloat()
        val primaryOffset =
            HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(placeIds.first())?.utcOffsetMinutes
                ?: 0
        val anchorUtc = localMinuteOfDay - primaryOffset
        val terrains = placeIds.map { pid ->
            val surface =
                HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(pid)?.foregroundSurface
                    ?: "brownstone_sidewalk"
            HorizonFlattenedWorldPainter.terrainWireName(
                HorizonFlattenedWorldPainter.terrainStyleFor(surface)
            )
        }

        val featherPx = minOf(segW * 0.36f, 92f * pxPerPt).coerceAtLeast(24f * pxPerPt)
        val visibleSlices = ArrayList<CyclicSliceParams>()
        for (idx in 0 until count) {
            val pid = placeIds[idx]
            val geo = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(pid)
            val stopMinute =
                Math.floorMod(anchorUtc + (geo?.utcOffsetMinutes ?: primaryOffset), 1440)
            val scene = HorizonFlattenedWorldPainter.resolvePlaceScene(pid, store)
            val baseStart = idx * segW - wrappedPanPx
            for (shift in listOf(-circPx, 0f, circPx)) {
                val segLeft = baseStart + shift
                if (segLeft + segW + featherPx < -8f || segLeft - featherPx > worldW + 8f) {
                    continue
                }
                visibleSlices.add(
                    CyclicSliceParams(
                        scene = scene,
                        geo = geo,
                        viewport = viewport,
                        segLeft = segLeft,
                        segW = segW,
                        featherPx = featherPx,
                        pxPerPt = pxPerPt,
                        stopMinute = stopMinute,
                        expandFraction = expandFraction,
                        skyWash = skyWash,
                        aloneTimeActive = aloneTimeActive,
                        layerOrder = store.layerOrder,
                        featherLeftEdge = false,
                        isPanoramicStrip = isPanoramicStrip,
                        worldWidthPx = worldW,
                        skipSkyHazeBackdrop = skipSkyHaze,
                    )
                )
            }
        }
        visibleSlices.sortBy { it.segLeft }
        visibleSlices.forEachIndexed { orderIdx, slice ->
            drawCyclicPlaceSlice(slice.copy(featherLeftEdge = orderIdx > 0))
        }

        // Physical terrain connectors across ALL seams, including seam 0 (last -> first
        // wrap-around!)
        val groundYPx = viewport.promenadeFootYPt * pxPerPt
        val connWidthPx = (88f * pxPerPt).coerceAtMost(segW * 0.55f)
        for (seamIdx in 0 until count) {
            if (!isPanoramicStrip && seamIdx == 0 && wrappedPanPx < 1f && circPx <= worldW + 1f) {
                continue
            }
            val prevIdx = (seamIdx - 1 + count) % count
            val resolvedConn =
                HorizonConnectorPackCodec.CONNECTORS_PACK_V1.resolveConnector(
                    terrains[prevIdx],
                    terrains[seamIdx],
                ) ?: continue
            val rightGeo = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(placeIds[seamIdx])
            val seamMinute =
                Math.floorMod(anchorUtc + (rightGeo?.utcOffsetMinutes ?: primaryOffset), 1440)
            val baseSeamX = seamIdx * segW - wrappedPanPx
            for (shift in listOf(-circPx, 0f, circPx)) {
                val sx = baseSeamX + shift
                if (sx < -connWidthPx || sx > worldW + connWidthPx) continue
                with(HorizonFlattenedWorldPainter) {
                    drawConnector(
                        resolved = resolvedConn,
                        seamX = sx,
                        groundY = groundYPx,
                        targetWidth = connWidthPx,
                        nightGlow = computeSolarNightGlow(seamMinute, aloneTimeActive),
                        opacity = 0.94f,
                    )
                }
            }
        }
    }

    private data class CyclicSliceParams(
        val scene: HorizonPlaceScene?,
        val geo: HorizonResolvedPlaceBiome?,
        val viewport: HorizonPlaceSceneViewport,
        val segLeft: Float,
        val segW: Float,
        val featherPx: Float,
        val pxPerPt: Float,
        val stopMinute: Int,
        val expandFraction: Float,
        val skyWash: HorizonSkyWash,
        val aloneTimeActive: Boolean,
        val layerOrder: List<String>,
        val featherLeftEdge: Boolean = false,
        val isPanoramicStrip: Boolean = false,
        val worldWidthPx: Float = 0f,
        val skipSkyHazeBackdrop: Boolean = false,
    )

    private fun DrawScope.drawCyclicPlaceSlice(p: CyclicSliceParams) {
        val worldW = if (p.worldWidthPx > 0f) p.worldWidthPx else size.width
        val clipL = (p.segLeft - p.featherPx).coerceAtLeast(0f)
        val clipR = (p.segLeft + p.segW + p.featherPx).coerceAtMost(worldW)
        if (clipR <= clipL) return
        val safePx = p.pxPerPt.coerceAtLeast(0.5f)
        val segCenterPt = (p.segLeft + p.segW * 0.5f) / safePx
        val segCenterOffsetPt = (p.segLeft + p.segW * 0.5f - worldW * 0.5f) / safePx
        val alignedBaseVp =
            if (p.scene != null) {
                HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                    canvasWidthPt = if (p.isPanoramicStrip) p.segW / safePx else worldW / safePx,
                    canvasHeightPt = size.height / safePx,
                    expandFraction = p.expandFraction,
                    viewBoxW = p.scene.viewBoxW,
                    viewBoxH = p.scene.viewBoxH,
                    sceneGroundY = p.scene.groundY,
                )
            } else {
                p.viewport
            }
        val shiftedViewport =
            if (p.isPanoramicStrip && p.scene != null) {
                alignedBaseVp.copy(
                    originXPt =
                        segCenterPt - p.scene.viewBoxW * alignedBaseVp.scalePtPerUnit * 0.5f,
                    promenadeFootYPt = p.viewport.promenadeFootYPt,
                )
            } else {
                alignedBaseVp.copy(
                    originXPt = alignedBaseVp.originXPt + segCenterOffsetPt * 0.18f,
                    promenadeFootYPt = p.viewport.promenadeFootYPt,
                )
            }
        val layerCanvas = drawContext.canvas.nativeCanvas
        val saveCount = layerCanvas.saveLayer(clipL, 0f, clipR, size.height, null)
        try {
            withTransform({
                clipRect(left = clipL, top = 0f, right = clipR, bottom = size.height)
            }) {
                with(HorizonFlattenedWorldPainter) {
                    if (p.scene != null) {
                        drawResponsivePlaceScene(
                            scene = p.scene,
                            viewport = shiftedViewport,
                            pxPerPt = p.pxPerPt,
                            localMinuteOfDay = p.stopMinute,
                            expandFraction = p.expandFraction,
                            skyWash = p.skyWash,
                            aloneTimeActive = p.aloneTimeActive,
                            layerOrder = p.layerOrder,
                            includeSolarGlaze = false,
                            logicalWidthPx = worldW,
                            skipSkyHazeBackdrop = p.skipSkyHazeBackdrop,
                        )
                    } else if (p.geo != null) {
                        drawGeoBiomeFallbackScene(
                            place = p.geo,
                            viewport = shiftedViewport,
                            pxPerPt = p.pxPerPt,
                            localMinuteOfDay = p.stopMinute,
                            skyWash = p.skyWash,
                            aloneTimeActive = p.aloneTimeActive,
                            includeSolarGlaze = false,
                            segmentLeftPx = p.segLeft,
                            segmentWidthPx = p.segW,
                            logicalWidthPx = worldW,
                        )
                    }
                }
                if (p.featherLeftEdge) {
                    // Use unclipped [segLeft - feather, segLeft + feather] gradient endpoints so
                    // wrapped slices meet at exact alpha=0.5 on both x=0 and x=circPx.
                    val fadeStart = p.segLeft - p.featherPx
                    val fadeEnd = p.segLeft + p.featherPx
                    val clipW = (clipR - clipL).coerceAtLeast(1f)
                    if (fadeEnd > fadeStart + 1f) {
                        drawRect(
                            brush =
                                Brush.horizontalGradient(
                                    0f to Color.Transparent,
                                    0.25f to Color.Black.copy(alpha = 0.146f),
                                    0.5f to Color.Black.copy(alpha = 0.5f),
                                    0.75f to Color.Black.copy(alpha = 0.854f),
                                    1f to Color.Black,
                                    startX = fadeStart,
                                    endX = fadeEnd,
                                ),
                            topLeft = Offset(clipL, 0f),
                            size = Size(clipW, size.height),
                            blendMode = BlendMode.DstIn,
                        )
                    }
                }
            }
        } finally {
            layerCanvas.restoreToCount(saveCount)
        }
    }

    fun DrawScope.drawForegroundActiveBuildings(
        plan: HorizonForegroundBuildingPlan,
        skyWash: HorizonSkyWash,
        aloneTimeActive: Boolean,
        pack: HorizonBuildingPack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1,
    ) {
        if (plan.placements.isEmpty()) return
        val isNight = isNightWash(skyWash)
        val shadowBase = Color(skyWash.structureInkArgb)
        val warmSpillCol = Color(skyWash.windowWarmGlowArgb)
        val buildingOpacity = if (aloneTimeActive) 0.85f else 0.91f

        for (placement in plan.placements) {
            val building = pack.byId(placement.buildingId) ?: continue
            val cxPx = placement.centerXPt.dp.toPx()
            val baseYPx = placement.baselineYPt.dp.toPx()
            val widthPx = placement.targetWidthPt.dp.toPx()

            val shadowW = widthPx * 0.78f
            val shadowH = (widthPx * 0.088f).coerceIn(5.dp.toPx(), 15.dp.toPx())
            drawOval(
                color = shadowBase.copy(alpha = if (isNight) 0.36f else 0.21f),
                topLeft = Offset(cxPx - shadowW * 0.5f, baseYPx - shadowH * 0.45f),
                size = Size(shadowW, shadowH),
            )

            if (placement.nightGlow > 0.06f) {
                val spillRx = widthPx * 0.52f
                val spillRy = (widthPx * 0.14f).coerceAtLeast(8.dp.toPx())
                drawOval(
                    brush =
                        Brush.radialGradient(
                            colors =
                                listOf(
                                    warmSpillCol.copy(alpha = 0.32f * placement.nightGlow),
                                    Color.Transparent,
                                ),
                            center = Offset(cxPx, baseYPx + spillRy * 0.22f),
                            radius = spillRx.coerceAtLeast(4f),
                        ),
                    topLeft = Offset(cxPx - spillRx, baseYPx - spillRy * 0.35f),
                    size = Size(spillRx * 2f, spillRy * 1.6f),
                )
            }

            drawPackBuilding(
                building = building,
                centerX = cxPx,
                baselineY = baseYPx,
                targetWidth = widthPx,
                nightGlow = placement.nightGlow,
                opacity = buildingOpacity,
            )
        }
    }

    private val SELF_IDLE_CLIPS = listOf(MirrorActiveClipInstance(clipId = "idle_alive"))

    /**
     * Single-rect vertical linear-gradient atmospheric depth veil behind the promenade character
     * plane so characters separate crisply from detailed architectural facades across Dawn, Day,
     * Golden Hour / Dusk, and Night with zero extra offscreen passes.
     */
    internal fun DrawScope.drawPromenadeAtmosphericVeil(
        placeViewport: HorizonPlaceSceneViewport,
        skyWash: HorizonSkyWash,
    ) {
        val topY =
            (placeViewport.promenadeFootYPt - placeViewport.characterHeightPt * 1.45f)
                .dp
                .toPx()
                .coerceAtLeast(0f)
        val bottomY = (placeViewport.promenadeFootYPt + 6f).dp.toPx().coerceAtMost(size.height)
        if (bottomY <= topY + 1f) return
        val isNight = isNightWash(skyWash) || skyWash.phase == HorizonSkyPhase.TWILIGHT
        val (veilColor, peakAlpha, midAlpha) =
            if (isNight) {
                Triple(Color(0xFF151228L), 0.30f, 0.22f)
            } else {
                when (skyWash.phase) {
                    HorizonSkyPhase.DAWN -> Triple(Color(0xFFFDF0E6L), 0.24f, 0.16f)
                    HorizonSkyPhase.DAYLIGHT -> Triple(Color(0xFFFBF7F0L), 0.28f, 0.18f)
                    HorizonSkyPhase.GOLDEN_HOUR -> Triple(Color(0xFFFFEBD4L), 0.24f, 0.16f)
                    HorizonSkyPhase.TWILIGHT -> Triple(Color(0xFF151228L), 0.30f, 0.22f)
                }
            }
        drawRect(
            brush =
                Brush.verticalGradient(
                    0.00f to veilColor.copy(alpha = 0f),
                    0.42f to veilColor.copy(alpha = peakAlpha),
                    0.78f to veilColor.copy(alpha = midAlpha),
                    1.00f to veilColor.copy(alpha = 0f),
                    startY = topY,
                    endY = bottomY,
                ),
            topLeft = Offset(0f, topY),
            size = Size(size.width, bottomY - topY),
        )
    }

    /** Contrast-tuned radial rim halo behind self & peer promenade characters. */
    internal fun DrawScope.drawPromenadeRimHalo(
        cx: Float,
        footY: Float,
        h: Float,
        wash: HorizonSkyWash,
        isNight: Boolean,
        isSelf: Boolean,
        isFocused: Boolean,
    ) {
        val rimR =
            h *
                when {
                    isFocused -> 0.78f
                    isSelf -> 0.64f
                    else -> 0.60f
                }
        val rimCy = footY - h * 0.48f
        val haloColor = if (isNight) Color(wash.windowWarmGlowArgb) else Color(0xFFFFFDF7L)
        val haloAlpha =
            when {
                isFocused -> if (isNight) 0.62f else 0.50f
                isSelf -> if (isNight) 0.46f else 0.32f
                else -> if (isNight) 0.42f else 0.26f
            }
        drawCircle(
            brush =
                Brush.radialGradient(
                    colors = listOf(haloColor.copy(alpha = haloAlpha), Color.Transparent),
                    center = Offset(cx, rimCy),
                    radius = rimR,
                ),
            radius = rimR,
            center = Offset(cx, rimCy),
        )
    }

    /** Two-stage grounded ambient occlusion contact shadow (soft penumbra + tight shoe umbra). */
    internal fun DrawScope.drawPromenadeContactShadow(
        cx: Float,
        footY: Float,
        w: Float,
        h: Float,
        wash: HorizonSkyWash,
        isNight: Boolean,
    ) {
        drawOval(
            color = Color(wash.structureInkArgb).copy(alpha = if (isNight) 0.30f else 0.18f),
            topLeft = Offset(cx - w * 0.53f, footY - h * 0.06f),
            size = Size(w * 1.06f, h * 0.14f),
        )
        drawOval(
            color = Color(0xFF261824L).copy(alpha = if (isNight) 0.60f else 0.44f),
            topLeft = Offset(cx - w * 0.33f, footY - h * 0.035f),
            size = Size(w * 0.66f, h * 0.08f),
        )
    }

    fun DrawScope.drawSelfPromenadeCharacter(
        identity: MirrorIdentityDescriptor,
        plan: HorizonForegroundBuildingPlan,
        placeViewport: HorizonPlaceSceneViewport,
        layout: HorizonSceneLayout,
        ripplePhase: Float,
        visiblePeerXsPt: List<Float> = layout.peerOrbs.map { it.centerXPt },
    ) {
        val selfPlacements = plan.placements.filter { it.isSelf }
        val anchorXs =
            if (selfPlacements.isNotEmpty()) selfPlacements.map { it.selfCharacterCenterXPt }
            else if (plan.totalLotCount == 0) listOf(layout.canvasWidthPt * 0.48f) else emptyList()
        if (anchorXs.isEmpty()) return

        val wash = layout.skyWash
        val isNight = isNightWash(wash)
        val footY = placeViewport.promenadeFootYPt.dp.toPx()
        val h = placeViewport.characterHeightPt.dp.toPx()
        val w = h * 0.62f
        val qMs = MirrorRenderCache.PROMENADE_QUANTIZE_MS
        val quantizedMs =
            if (layout.reduceMotion) 0L else (((ripplePhase * 1100f).toLong() / qMs) * qMs)
        val appearance = if (isNight) MirrorAppearance.DARK else MirrorAppearance.LIGHT

        for (anchorXPt in anchorXs) {
            val cx = anchorXPt.dp.toPx()
            if (cx < -w || cx > size.width + w) continue
            val viewAngle =
                HorizonForegroundBuildingPlanner.resolveSelfFacingAngle(
                    selfXPt = anchorXPt,
                    visiblePeerXsPt = visiblePeerXsPt,
                    canvasWidthPt = layout.canvasWidthPt,
                )
            val sprite =
                MirrorRenderCache.getOrRenderPromenadeSprite(
                    identity = identity,
                    appearance = appearance,
                    activeClips = SELF_IDLE_CLIPS,
                    quantizedMs = quantizedMs,
                    reduceMotion = layout.reduceMotion,
                    viewAngle = viewAngle,
                    characterHeightPx = h,
                    density = this,
                ) ?: continue
            drawPromenadeRimHalo(
                cx = cx,
                footY = footY,
                h = h,
                wash = wash,
                isNight = isNight,
                isSelf = true,
                isFocused = false,
            )
            drawPromenadeContactShadow(
                cx = cx,
                footY = footY,
                w = w,
                h = h,
                wash = wash,
                isNight = isNight,
            )
            drawImage(
                image = sprite.bitmap,
                dstOffset =
                    IntOffset(
                        (cx - sprite.widthPx * 0.5f).roundToInt(),
                        (footY - sprite.groundOffsetPx).roundToInt(),
                    ),
                dstSize = IntSize(sprite.widthPx, sprite.heightPx),
            )
        }
    }
}
