package co.fallsoft.vipi.horizon

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.mirror.MirrorActiveClipInstance
import co.fallsoft.vipi.mirror.MirrorAppearance
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorLayerGraph
import co.fallsoft.vipi.mirror.MirrorPolicy
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import co.fallsoft.vipi.mirror.MirrorViewAngle
import co.fallsoft.vipi.mirror.drawMirrorLayer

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
    fun DrawScope.drawCyclicTimezoneSkyColumns(
        stops: List<HorizonTimezoneStop>,
        utcMinutes: Int,
        worldCircumferencePx: Float,
        panOffsetPx: Float,
        columnWidthPx: Float = 8f,
    ) {
        if (stops.isEmpty()) return
        val sorted = stops.sortedBy { it.xFrac }
        val first = sorted.first()
        val last = sorted.last()
        val cyclicStops =
            if (
                sorted.size >= 2 &&
                    (last.xFrac < 0.999f || last.utcOffsetMinutes != first.utcOffsetMinutes)
            ) {
                sorted.mapIndexed { idx, s ->
                    s.copy(xFrac = idx.toFloat() / sorted.size.toFloat())
                } + HorizonTimezoneStop(1f, first.utcOffsetMinutes, first.cityLabel)
            } else {
                sorted
            }
        val circ = worldCircumferencePx.coerceAtLeast(size.width.coerceAtLeast(1f))
        var x = 0f
        while (x < size.width) {
            val ringPx =
                HorizonForegroundBuildingPlanner.positiveMod(
                    x + columnWidthPx * 0.5f + panOffsetPx,
                    circ,
                )
            val frac = (ringPx / circ).coerceIn(0f, 1f)
            val s = HorizonTimezonePanorama.sampleSkyColumn(frac, utcMinutes, cyclicStops)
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
    ) {
        if (placeIds.isEmpty()) return
        val count = placeIds.size
        val circPx = (worldCircumferencePt * pxPerPt).coerceAtLeast(size.width.coerceAtLeast(1f))
        val wrappedPanPx =
            HorizonForegroundBuildingPlanner.positiveMod(panOffsetPt * pxPerPt, circPx)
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

        val featherPx = minOf(segW * 0.26f, 48f * pxPerPt).coerceAtLeast(16f * pxPerPt)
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
                if (segLeft + segW + featherPx < -8f || segLeft - featherPx > size.width + 8f) {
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
            if (seamIdx == 0 && wrappedPanPx < 1f && circPx <= size.width + 1f) continue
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
                if (sx < -connWidthPx || sx > size.width + connWidthPx) continue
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
    )

    private fun DrawScope.drawCyclicPlaceSlice(p: CyclicSliceParams) {
        val clipL = (p.segLeft - p.featherPx).coerceAtLeast(0f)
        val clipR = (p.segLeft + p.segW + p.featherPx).coerceAtMost(size.width)
        if (clipR <= clipL) return
        val safePx = p.pxPerPt.coerceAtLeast(0.5f)
        val segCenterOffsetPt = ((p.segLeft + p.segW * 0.5f) - size.width * 0.5f) / safePx
        val alignedBaseVp =
            if (p.scene != null) {
                HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                    canvasWidthPt = size.width / safePx,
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
            alignedBaseVp.copy(
                originXPt = alignedBaseVp.originXPt + segCenterOffsetPt * 0.18f,
                promenadeFootYPt = p.viewport.promenadeFootYPt,
            )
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
                        )
                    }
                }
                if (p.featherLeftEdge) {
                    val fadeStart = (p.segLeft - p.featherPx).coerceAtLeast(clipL)
                    val fadeEnd = (p.segLeft + p.featherPx).coerceAtMost(clipR)
                    val clipW = (clipR - clipL).coerceAtLeast(1f)
                    if (fadeEnd > fadeStart + 1f) {
                        val endStop = ((fadeEnd - clipL) / clipW).coerceIn(0.01f, 1f)
                        drawRect(
                            brush =
                                Brush.horizontalGradient(
                                    0f to Color.Transparent,
                                    (endStop * 0.5f) to Color.Black.copy(alpha = 0.5f),
                                    endStop to Color.Black,
                                    1f to Color.Black,
                                    startX = clipL,
                                    endX = clipR,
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
        val buildingOpacity = if (aloneTimeActive) 0.90f else 0.98f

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

    private data class SelfSceneCacheKey(
        val identity: MirrorIdentityDescriptor,
        val appearance: MirrorAppearance,
        val quantizedMs: Long,
        val reduceMotion: Boolean,
    )

    private val selfSceneCacheLock = Any()
    private val selfSceneCache =
        object :
            LinkedHashMap<SelfSceneCacheKey, co.fallsoft.vipi.mirror.MirrorCompiledScene>(
                32,
                0.75f,
                true,
            ) {
            override fun removeEldestEntry(
                eldest:
                    MutableMap.MutableEntry<
                        SelfSceneCacheKey,
                        co.fallsoft.vipi.mirror.MirrorCompiledScene,
                    >?
            ): Boolean = size > 32
        }

    private fun getOrCompileSelfScene(
        identity: MirrorIdentityDescriptor,
        appearance: MirrorAppearance,
        quantizedMs: Long,
        reduceMotion: Boolean,
    ): co.fallsoft.vipi.mirror.MirrorCompiledScene {
        val key = SelfSceneCacheKey(identity, appearance, quantizedMs, reduceMotion)
        synchronized(selfSceneCacheLock) {
            selfSceneCache[key]?.let {
                return it
            }
        }
        val compiled =
            MirrorLayerGraph.compileScene(
                identity = identity,
                catalog = MirrorV3CatalogCodec.CORE_PACK_V3,
                appearance = appearance,
                activeClips = listOf(MirrorActiveClipInstance(clipId = "idle_alive")),
                timeMs = quantizedMs,
                reduceMotion = reduceMotion,
                framing = MirrorFraming.FULL_BODY,
                viewAngle = MirrorViewAngle.THREE_QUARTER_RIGHT,
            )
        synchronized(selfSceneCacheLock) { selfSceneCache[key] = compiled }
        return compiled
    }

    fun DrawScope.drawSelfPromenadeCharacter(
        identity: MirrorIdentityDescriptor,
        plan: HorizonForegroundBuildingPlan,
        placeViewport: HorizonPlaceSceneViewport,
        layout: HorizonSceneLayout,
        ripplePhase: Float,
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
        val quantizedMs =
            if (layout.reduceMotion) 0L else (((ripplePhase * 1100f).toLong() / 80L) * 80L)
        val appearance = if (isNight) MirrorAppearance.DARK else MirrorAppearance.LIGHT
        val scene =
            getOrCompileSelfScene(
                identity = identity,
                appearance = appearance,
                quantizedMs = quantizedMs,
                reduceMotion = layout.reduceMotion,
            )
        if (!scene.valid) return
        val vbW = scene.viewBoxWidth.toFloat().coerceAtLeast(1f)
        val vbH = scene.viewBoxHeight.toFloat().coerceAtLeast(1f)
        val visFrac = ((MirrorPolicy.FULL_BODY_GROUND_Y - 18.0) / vbH).toFloat()
        val sc = (h / visFrac) / vbH
        val groundOff = (MirrorPolicy.FULL_BODY_GROUND_Y * sc).toFloat()
        val flipH = scene.mirrorHorizontal

        for (anchorXPt in anchorXs) {
            val cx = anchorXPt.dp.toPx()
            if (cx < -w || cx > size.width + w) continue
            val rimR = h * 0.64f
            val rimCy = footY - h * 0.48f
            drawCircle(
                brush =
                    Brush.radialGradient(
                        colors =
                            listOf(
                                Color(wash.windowWarmGlowArgb)
                                    .copy(alpha = if (isNight) 0.42f else 0.22f),
                                Color.Transparent,
                            ),
                        center = Offset(cx, rimCy),
                        radius = rimR,
                    ),
                radius = rimR,
                center = Offset(cx, rimCy),
            )
            drawOval(
                color = Color(wash.structureInkArgb).copy(alpha = if (isNight) 0.42f else 0.24f),
                topLeft = Offset(cx - w * 0.48f, footY - h * 0.05f),
                size = Size(w * 0.96f, h * 0.12f),
            )
            withTransform({
                translate(left = cx - vbW * sc * 0.5f, top = footY - groundOff)
                scale(scaleX = sc, scaleY = sc, pivot = Offset.Zero)
                if (flipH) scale(scaleX = -1f, scaleY = 1f, pivot = Offset(vbW * 0.5f, vbH * 0.5f))
            }) {
                for (layer in scene.layers) {
                    if (layer.slot == "bg_shape" || layer.slot == "shadow_ground") continue
                    drawMirrorLayer(layer)
                }
            }
        }
    }
}
