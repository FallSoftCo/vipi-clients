package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.horizon.HorizonArchitectureCatalog
import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonConnectorPackCodec
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonForegroundBuildingPainter
import co.fallsoft.vipi.horizon.HorizonPackPrimitive
import co.fallsoft.vipi.horizon.HorizonPlaceScene
import co.fallsoft.vipi.horizon.HorizonPlaceSceneStore
import co.fallsoft.vipi.horizon.HorizonPlaceSceneViewport
import co.fallsoft.vipi.horizon.HorizonResolvedPlaceBiome
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSceneInput
import co.fallsoft.vipi.horizon.HorizonSceneLayout
import co.fallsoft.vipi.horizon.HorizonTimezonePanorama
import co.fallsoft.vipi.horizon.HorizonTimezoneStop
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.RadialGradientPaint
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-JVM Java2D rasterizer driving the REAL `LivingHorizonCanvas` +
 * `HorizonFlattenedWorldPainter` pipeline (`place-scenes-v1.json.gz` 8-layer gouache + `54/54`
 * `buildings-pack-v1.json.gz` fallback + strolling `36×38` Mirror friends + Routine Lamp + in-space
 * Broadcast pills).
 */
internal object SpatialStudioProofHorizonRenderer {
    fun drawLiveHorizonViewport(
        g: Graphics2D,
        xPx: Int,
        yPx: Int,
        viewportWidthPt: Float,
        uiState: LivingHorizonUiState,
        pxPerPt: Float,
        cornerRadiusPx: Double = 28.0,
    ): Pair<HorizonSceneLayout, HorizonPlaceSceneViewport> {
        val activeSummary =
            if (uiState.parcelSession.isMountedInHorizon) uiState.parcelSession.parcel?.toSummary()
            else null
        val layout =
            HorizonSceneGeometry.resolveScene(
                HorizonSceneInput(
                    viewportWidthPt = viewportWidthPt,
                    viewportHeightPt = uiState.fullFillHeightDp,
                    expandFraction = uiState.expandFraction,
                    localMinuteOfDay = uiState.localMinuteOfDay,
                    darkTheme = false,
                    reduceMotion = false,
                    aloneTimeActive = uiState.aloneTimeActive,
                    activeRitualWindow = uiState.activeRitualWindow,
                    compactedRiver = uiState.compactedRiver,
                    peers = uiState.peers,
                    broadcastItems = uiState.broadcastItems,
                    heldAlertCount = uiState.heldAlertCount,
                    commuteDelayMinutes = uiState.commuteDelayMinutes,
                    activeParcel = activeSummary,
                )
            )
        val distinctPlaces =
            HorizonFlattenedWorldPainter.distinctNormalizedPlaceIds(
                uiState.placeId,
                uiState.peerPlaceIds,
            )
        val placeScene = HorizonFlattenedWorldPainter.resolvePlaceScene(uiState.placeId)
        val geoFallback =
            if (placeScene != null) null
            else HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(uiState.placeId)
        val hasSelfPresence =
            !uiState.selfActiveBuildingId.isNullOrBlank() ||
                uiState.selfMirrorIdentity != null ||
                uiState.forceStudioPlaceScene
        val activeStudio =
            (!layout.isCalmEmptyDaySky || hasSelfPresence) &&
                (distinctPlaces.size >= 2 || placeScene != null || geoFallback != null)
        val viewport =
            HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                canvasWidthPt = viewportWidthPt,
                canvasHeightPt = layout.canvasHeightPt,
                expandFraction = layout.expandFraction,
                viewBoxW = placeScene?.viewBoxW ?: 960f,
                viewBoxH = placeScene?.viewBoxH ?: 320f,
                sceneGroundY = placeScene?.groundY ?: 232f,
            )
        val fgPlan =
            HorizonForegroundBuildingPainter.buildForegroundPlan(
                state = uiState,
                layout = layout,
                placeViewport = viewport,
                distinctPlaceIds = distinctPlaces,
                activeStudioScene = activeStudio,
            )
        val alignedOrbs = HorizonForegroundBuildingPainter.alignPeerOrbs(layout.peerOrbs, fgPlan)

        val wPx = (viewportWidthPt * pxPerPt).roundToInt()
        val hPx = (layout.canvasHeightPt * pxPerPt).roundToInt()
        val cg = g.create() as Graphics2D
        try {
            cg.clip(
                RoundRectangle2D.Double(
                    xPx.toDouble(),
                    yPx.toDouble(),
                    wPx.toDouble(),
                    hPx.toDouble(),
                    cornerRadiusPx,
                    cornerRadiusPx,
                )
            )
            cg.translate(xPx, yPx)
            drawHorizonSkyAndLampAwt(cg, wPx, hPx, layout, pxPerPt, uiState, distinctPlaces)

            if (activeStudio) {
                when {
                    distinctPlaces.size >= 2 ->
                        drawMultiPlacePanoramaAwt(
                            cg,
                            wPx,
                            hPx,
                            distinctPlaces,
                            viewport,
                            pxPerPt,
                            uiState,
                            layout,
                        )
                    placeScene != null ->
                        drawResponsivePlaceSceneAwt(
                            cg,
                            wPx,
                            hPx,
                            placeScene,
                            viewport,
                            pxPerPt,
                            uiState.localMinuteOfDay,
                            uiState.aloneTimeActive,
                            layout,
                        )
                    geoFallback != null ->
                        drawGeoBiomeFallbackAwt(
                            cg,
                            wPx,
                            hPx,
                            geoFallback,
                            viewport,
                            pxPerPt,
                            uiState.localMinuteOfDay,
                            uiState.aloneTimeActive,
                            layout,
                        )
                }
                SpatialStudioForegroundBuildingAwtPainter.drawForegroundBuildingsAndSelfAwt(
                    g = cg,
                    fgPlan = fgPlan,
                    uiState = uiState,
                    viewport = viewport,
                    layout = layout,
                    pxPerPt = pxPerPt,
                )
            }

            val wash = layout.skyWash
            val isNight = ((wash.zenithArgb ushr 16) and 0xFFL) < 88L
            for (orb in alignedOrbs) {
                val isFocused = uiState.focusedPeerId == orb.peerId
                val pose =
                    HorizonArchitectureCatalog.computeWalkPose(
                        orb.peerId,
                        layout.expandFraction,
                        0.35f,
                        false,
                    )
                val ensemble = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(orb.avatarSlot)
                val footYPt =
                    (if (activeStudio) viewport.promenadeFootYPt else layout.horizonRidgeYPt) +
                        pose.bobYPt
                val charHPt = if (activeStudio) viewport.characterHeightPt else 36f
                SpatialStudioProofGraphics.drawGroundedPromenadeMirrorFriend(
                    g = cg,
                    identity =
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            speciesId = ensemble.speciesId,
                            parts = ensemble.parts,
                        ),
                    cxPx = ((orb.centerXPt + pose.xOffsetPt) * pxPerPt).toDouble(),
                    footYPx = (footYPt * pxPerPt).toDouble(),
                    charHeightPx = (charHPt * pxPerPt).toDouble(),
                    facingRight = pose.facingRight,
                    isNight = isNight,
                    glowArgb = wash.windowWarmGlowArgb,
                    inkArgb = wash.structureInkArgb,
                    label =
                        if (layout.expandFraction > 0.35f) orb.displayName.substringBefore(' ')
                        else null,
                    rippleRings = orb.audioRippleRings,
                    isFocused = isFocused,
                )
            }

            if (
                uiState.showInSpaceBroadcastStrip &&
                    uiState.broadcastItems.isNotEmpty() &&
                    layout.expandFraction >= 0.22f
            ) {
                drawSpatialBroadcastStripAwt(cg, wPx, hPx, uiState, pxPerPt)
            }

            layout.heldEnvelopePebble?.let { pebble ->
                SpatialStudioBroadcastsProofChrome.drawEnvelopePebbleAwt(
                    cg,
                    pebble.centerXPt * pxPerPt,
                    pebble.centerYPt * pxPerPt,
                    pxPerPt,
                )
            }
        } finally {
            cg.dispose()
        }
        val ink = SpatialStudioProofGraphics.INK
        g.color = Color(ink.red, ink.green, ink.blue, 38)
        g.stroke = BasicStroke(1.5f)
        g.draw(
            RoundRectangle2D.Double(
                xPx.toDouble(),
                yPx.toDouble(),
                wPx.toDouble(),
                hPx.toDouble(),
                cornerRadiusPx,
                cornerRadiusPx,
            )
        )
        return layout to viewport
    }

    private fun drawHorizonSkyAndLampAwt(
        g: Graphics2D,
        wPx: Int,
        hPx: Int,
        layout: HorizonSceneLayout,
        pxPerPt: Float,
        uiState: LivingHorizonUiState,
        distinctPlaces: List<String>,
    ) {
        val wash = layout.skyWash
        val stops =
            if (uiState.timezoneStops.size >= 2) uiState.timezoneStops
            else if (distinctPlaces.size >= 2) {
                distinctPlaces.mapIndexed { idx, pid ->
                    val geo = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(pid)
                    HorizonTimezoneStop(
                        xFrac = idx.toFloat() / (distinctPlaces.size - 1).coerceAtLeast(1),
                        utcOffsetMinutes = geo?.utcOffsetMinutes ?: 0,
                        cityLabel = geo?.name ?: pid,
                    )
                }
            } else emptyList()

        if (stops.size >= 2) {
            val primaryOffset = stops.first().utcOffsetMinutes
            val anchorUtc = uiState.localMinuteOfDay - primaryOffset
            val stopSkies = stops.map { st ->
                HorizonTimezonePanorama.sampleSkyColumn(
                    st.xFrac.coerceIn(0f, 1f),
                    anchorUtc,
                    stops,
                )
            }
            for (px in 0 until wPx) {
                val xf = (px + 0.5f) / wPx.toFloat().coerceAtLeast(1f)
                var seg = 0
                while (seg < stops.size - 2 && xf > stops[seg + 1].xFrac) seg++
                val x0 = stops[seg].xFrac
                val x1 = stops[seg + 1].xFrac.coerceAtLeast(x0 + 0.001f)
                val u = ((xf - x0) / (x1 - x0)).coerceIn(0f, 1f)
                val t = u * u * (3f - 2f * u)
                val s0 = stopSkies[seg]
                val s1 = stopSkies[seg + 1]
                g.paint =
                    LinearGradientPaint(
                        0f,
                        0f,
                        0f,
                        hPx.toFloat().coerceAtLeast(2f),
                        floatArrayOf(0f, 0.5f, 1f),
                        arrayOf(
                            lerpArgbAwt(s0.zenithArgb, s1.zenithArgb, t),
                            lerpArgbAwt(s0.midArgb, s1.midArgb, t),
                            lerpArgbAwt(s0.horizonArgb, s1.horizonArgb, t),
                        ),
                    )
                g.fillRect(px, 0, 2, hPx)
            }
        } else {
            g.paint =
                LinearGradientPaint(
                    0f,
                    0f,
                    0f,
                    hPx.toFloat().coerceAtLeast(2f),
                    floatArrayOf(0f, 0.34f, 0.68f, 1f),
                    arrayOf(
                        SpatialStudioProofGraphics.argbColor(wash.zenithArgb),
                        SpatialStudioProofGraphics.argbColor(wash.upperMidArgb),
                        SpatialStudioProofGraphics.argbColor(wash.lowerMidArgb),
                        SpatialStudioProofGraphics.argbColor(wash.horizonGlowArgb),
                    ),
                )
            g.fillRect(0, 0, wPx, hPx)
        }

        val isNight = ((wash.zenithArgb ushr 16) and 0xFFL) < 88L
        val atmo =
            HorizonArchitectureCatalog.atmosphereFor(
                wash.phase,
                isNight,
                wash.isSanctuaryDesaturated,
            )
        for (b in atmo.blooms) {
            val cx = wPx * b.centerXFrac
            val cy = hPx * b.centerYFrac
            val r = (wPx * b.radiusFrac).coerceAtLeast(2f)
            g.paint =
                RadialGradientPaint(
                    cx,
                    cy,
                    r,
                    floatArrayOf(0f, 1f),
                    arrayOf(
                        SpatialStudioProofGraphics.argbColor(b.colorArgb, b.alpha),
                        SpatialStudioProofGraphics.argbColor(b.colorArgb, 0f),
                    ),
                )
            g.fill(Ellipse2D.Float(cx - r, cy - r, r * 2f, r * 2f))
        }
        for (star in atmo.stars) {
            val sx = (wPx * star.xFrac).toDouble()
            val sy = (hPx * star.yFrac).toDouble()
            val r = (star.radiusPt * pxPerPt).toDouble()
            g.color = SpatialStudioProofGraphics.argbColor(wash.lampCoreArgb, 0.86f)
            g.fill(Ellipse2D.Double(sx - r, sy - r, r * 2.0, r * 2.0))
        }

        val arc = Path2D.Float()
        for (step in 0..32) {
            val (ax, ay) =
                HorizonSceneGeometry.solarArcPoint(
                    ((step / 32f) * 1439f).toInt(),
                    layout.canvasWidthPt,
                    layout.canvasHeightPt,
                    layout.expandFraction,
                    false,
                )
            if (step == 0) arc.moveTo(ax * pxPerPt, ay * pxPerPt)
            else arc.lineTo(ax * pxPerPt, ay * pxPerPt)
        }
        g.color = SpatialStudioProofGraphics.argbColor(wash.structureInkArgb, 0.16f)
        g.stroke =
            BasicStroke(
                1.1f * pxPerPt,
                BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND,
                1f,
                floatArrayOf(4f * pxPerPt, 7f * pxPerPt),
                0f,
            )
        g.draw(arc)

        val lx = layout.lamp.centerXPt * pxPerPt
        val ly = layout.lamp.centerYPt * pxPerPt
        val haloR = (layout.lamp.haloRadiusPt * 1.18f * pxPerPt).coerceAtLeast(4f)
        val coreR = layout.lamp.radiusPt * pxPerPt
        g.paint =
            RadialGradientPaint(
                lx,
                ly,
                haloR,
                floatArrayOf(0f, 1f),
                arrayOf(
                    SpatialStudioProofGraphics.argbColor(wash.lampHaloArgb, 0.58f),
                    SpatialStudioProofGraphics.argbColor(wash.lampHaloArgb, 0f),
                ),
            )
        g.fill(Ellipse2D.Float(lx - haloR, ly - haloR, haloR * 2f, haloR * 2f))
        g.color = SpatialStudioProofGraphics.argbColor(wash.lampCoreArgb)
        g.fill(Ellipse2D.Float(lx - coreR, ly - coreR, coreR * 2f, coreR * 2f))
        if (layout.lamp.isMoonLamp) {
            val cutR = coreR * 0.78f
            g.color = SpatialStudioProofGraphics.argbColor(wash.upperMidArgb)
            g.fill(
                Ellipse2D.Float(
                    lx + coreR * 0.34f - cutR,
                    ly - coreR * 0.20f - cutR,
                    cutR * 2f,
                    cutR * 2f,
                )
            )
        }
    }

    private fun drawMultiPlacePanoramaAwt(
        g: Graphics2D,
        wPx: Int,
        hPx: Int,
        placeIds: List<String>,
        viewport: HorizonPlaceSceneViewport,
        pxPerPt: Float,
        uiState: LivingHorizonUiState,
        layout: HorizonSceneLayout,
    ) {
        val primaryOffset =
            HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(placeIds.first())?.utcOffsetMinutes
                ?: 0
        val anchorUtc = uiState.localMinuteOfDay - primaryOffset
        val segW = wPx.toFloat() / placeIds.size.toFloat()
        val terrains = ArrayList<String>(placeIds.size)
        placeIds.forEachIndexed { idx, pid ->
            val geo = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(pid)
            val stopMin = Math.floorMod(anchorUtc + (geo?.utcOffsetMinutes ?: primaryOffset), 1440)
            val scene = HorizonFlattenedWorldPainter.resolvePlaceScene(pid)
            val surf = geo?.foregroundSurface ?: "brownstone_sidewalk"
            terrains +=
                HorizonFlattenedWorldPainter.terrainWireName(
                    HorizonFlattenedWorldPainter.terrainStyleFor(surf)
                )
            val leftPx = (idx * segW - if (idx > 0) 6f * pxPerPt else 0f).coerceAtLeast(0f)
            val rightPx =
                ((idx + 1) * segW + if (idx < placeIds.lastIndex) 6f * pxPerPt else 0f)
                    .coerceAtMost(wPx.toFloat())
            val sg = g.create() as Graphics2D
            try {
                sg.clip(
                    Rectangle2D.Float(
                        leftPx,
                        0f,
                        (rightPx - leftPx).coerceAtLeast(1f),
                        hPx.toFloat(),
                    )
                )
                if (scene != null) {
                    drawResponsivePlaceSceneAwt(
                        sg,
                        wPx,
                        hPx,
                        scene,
                        viewport,
                        pxPerPt,
                        stopMin,
                        uiState.aloneTimeActive,
                        layout,
                    )
                } else if (geo != null) {
                    drawGeoBiomeFallbackAwt(
                        sg,
                        wPx,
                        hPx,
                        geo,
                        viewport,
                        pxPerPt,
                        stopMin,
                        uiState.aloneTimeActive,
                        layout,
                    )
                }
            } finally {
                sg.dispose()
            }
        }
        val groundYPx = viewport.promenadeFootYPt * pxPerPt
        val connWidthPx = (88f * pxPerPt).coerceAtMost(segW * 0.55f)
        for (seamIdx in 1 until placeIds.size) {
            val resolved =
                HorizonConnectorPackCodec.CONNECTORS_PACK_V1.resolveConnector(
                    terrains[seamIdx - 1],
                    terrains[seamIdx],
                ) ?: continue
            val rightGeo = HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(placeIds[seamIdx])
            val seamMin =
                Math.floorMod(anchorUtc + (rightGeo?.utcOffsetMinutes ?: primaryOffset), 1440)
            val glow =
                HorizonFlattenedWorldPainter.computeSolarNightGlow(seamMin, uiState.aloneTimeActive)
            val conn = resolved.connector
            val sc = (connWidthPx / conn.viewBoxW.coerceAtLeast(1f)).toDouble()
            val cg = g.create() as Graphics2D
            try {
                cg.translate((seamIdx * segW).toDouble(), groundYPx - conn.groundY * sc)
                cg.scale(if (resolved.mirrored) -sc else sc, sc)
                cg.translate(-conn.viewBoxW * 0.5, 0.0)
                for (p in conn.primitives) SpatialStudioProofGraphics.drawPackPrimAwt(cg, p, 0.94f)
                if (glow > 0.01f) {
                    for (p in conn.litPrimitives) {
                        SpatialStudioProofGraphics.drawPackPrimAwt(cg, p, 0.94f * glow)
                    }
                }
            } finally {
                cg.dispose()
            }
        }
    }

    private fun drawResponsivePlaceSceneAwt(
        g: Graphics2D,
        wPx: Int,
        hPx: Int,
        scene: HorizonPlaceScene,
        viewport: HorizonPlaceSceneViewport,
        pxPerPt: Float,
        localMinuteOfDay: Int,
        aloneTimeActive: Boolean,
        layout: HorizonSceneLayout,
    ) {
        val scalePx = (viewport.scalePtPerUnit * pxPerPt).toDouble()
        val oxPx = (viewport.originXPt * pxPerPt).toDouble()
        val oyPx = (viewport.originYPt * pxPerPt).toDouble()
        val sceneBottomPx = viewport.sceneBottomYPt * pxPerPt
        if (sceneBottomPx < hPx + 1f) {
            val gs = scene.layerPrimitives("ground_surface")
            val hex =
                gs.asReversed()
                    .filterIsInstance<HorizonPackPrimitive.Rect>()
                    .firstOrNull {
                        it.w >= scene.viewBoxW * 0.8f && it.y + it.h >= scene.viewBoxH - 4f
                    }
                    ?.let {
                        it.gradient?.stops?.maxByOrNull { s -> s.offset }?.hex ?: it.fillHex
                    } ?: "#4E423E"
            val c0 = SpatialStudioProofGraphics.parseHexColor(hex, 1f) ?: Color(0x4E, 0x42, 0x3E)
            val c1 =
                Color(
                    (c0.red * 0.82f).roundToInt(),
                    (c0.green * 0.82f).roundToInt(),
                    (c0.blue * 0.84f).roundToInt(),
                )
            val topY = (sceneBottomPx - 2f * pxPerPt).coerceAtLeast(0f)
            g.paint = GradientPaint(0f, topY, c0, 0f, hPx.toFloat(), c1)
            g.fillRect(0, topY.toInt(), wPx, (hPx - topY.toInt()).coerceAtLeast(1))
        }

        val rawGlow =
            HorizonTimezonePanorama.localNightGlowFactor(localMinuteOfDay).coerceIn(0f, 1f)
        val skyHazeAlpha = HorizonFlattenedWorldPainter.skyHazeAlphaForNightGlow(rawGlow)
        val order = HorizonPlaceSceneStore.DEFAULT.layerOrder
        for (layer in order) {
            if (layer == "lit_night") continue
            val prims = scene.layerPrimitives(layer)
            if (prims.isEmpty()) continue
            val layerAlpha = if (layer == "sky_haze") skyHazeAlpha else 1f
            val parallaxY =
                HorizonFlattenedWorldPainter.layerVerticalParallaxUnits(
                    layer,
                    layout.expandFraction,
                )
            val lg = g.create() as Graphics2D
            try {
                lg.translate(oxPx, oyPx + parallaxY * scalePx)
                lg.scale(scalePx, scalePx)
                for (prim in prims) {
                    if (
                        HorizonFlattenedWorldPainter.isTopClippedSunbeam(
                            layer,
                            prim,
                            viewport.originYPt,
                        )
                    ) {
                        continue
                    }
                    SpatialStudioProofGraphics.drawPackPrimAwt(lg, prim, layerAlpha)
                }
            } finally {
                lg.dispose()
            }
        }

        drawSolarGlazeAwt(
            g,
            wPx,
            hPx,
            localMinuteOfDay,
            aloneTimeActive,
            layout.skyWash.lowerMidArgb,
        )

        val glow =
            HorizonFlattenedWorldPainter.computeSolarNightGlow(
                localMinuteOfDay,
                aloneTimeActive,
            )
        val litPrims = scene.layerPrimitives("lit_night")
        if (glow > 0.005f && litPrims.isNotEmpty()) {
            val lg = g.create() as Graphics2D
            try {
                lg.translate(oxPx, oyPx)
                lg.scale(scalePx, scalePx)
                for (prim in litPrims) SpatialStudioProofGraphics.drawPackPrimAwt(lg, prim, glow)
            } finally {
                lg.dispose()
            }
        }
    }

    private fun drawGeoBiomeFallbackAwt(
        g: Graphics2D,
        wPx: Int,
        hPx: Int,
        place: HorizonResolvedPlaceBiome,
        viewport: HorizonPlaceSceneViewport,
        pxPerPt: Float,
        localMinuteOfDay: Int,
        aloneTimeActive: Boolean,
        layout: HorizonSceneLayout,
    ) {
        val groundTopPx = ((viewport.promenadeFootYPt - 10f) * pxPerPt).roundToInt()
        val surf = HorizonFlattenedWorldPainter.surfaceColor(place.foregroundSurface)
        g.color =
            Color(
                (surf.red * 255).roundToInt(),
                (surf.green * 255).roundToInt(),
                (surf.blue * 255).roundToInt(),
            )
        g.fillRect(0, groundTopPx, wPx, (hPx - groundTopPx).coerceAtLeast(1))

        val pack = HorizonBuildingPackCodec.BUILDINGS_PACK_V1
        val pool =
            place.signatureBuildings
                .mapNotNull { pack.byId(it) }
                .ifEmpty {
                    pack.forBiome(place.baseBiome.profile.defaultDensity)
                }
        val count = pool.size.coerceIn(2, place.baseBiome.profile.maxStructures.coerceAtMost(6))
        val glow =
            HorizonFlattenedWorldPainter.computeSolarNightGlow(
                localMinuteOfDay,
                aloneTimeActive,
            )
        val targetW = (wPx / (count + 0.4f)).coerceIn(72f * pxPerPt, 168f * pxPerPt)
        for (idx in 0 until count) {
            val bld = pool[idx % pool.size]
            val cx = wPx * (0.08f + ((idx + 0.5f) / count.toFloat()) * 0.84f)
            val sc = (targetW / bld.viewBoxW.coerceAtLeast(1f)).toDouble()
            val bg = g.create() as Graphics2D
            try {
                bg.translate(
                    cx - bld.viewBoxW * sc * 0.5,
                    groundTopPx + 2.0 * pxPerPt - pack.groundY * sc,
                )
                bg.scale(sc, sc)
                for (p in bld.primitives) SpatialStudioProofGraphics.drawPackPrimAwt(bg, p, 1f)
                if (glow > 0.01f) {
                    for (p in bld.litPrimitives) {
                        SpatialStudioProofGraphics.drawPackPrimAwt(bg, p, glow)
                    }
                }
            } finally {
                bg.dispose()
            }
        }
        drawSolarGlazeAwt(
            g,
            wPx,
            hPx,
            localMinuteOfDay,
            aloneTimeActive,
            layout.skyWash.lowerMidArgb,
        )
    }

    private fun drawSolarGlazeAwt(
        g: Graphics2D,
        wPx: Int,
        hPx: Int,
        localMinuteOfDay: Int,
        aloneTimeActive: Boolean,
        sanctuaryVeilArgb: Long,
    ) {
        val h = Math.floorMod(localMinuteOfDay, 1440) / 60f
        val (hex, alpha) =
            when {
                h < 5.0f || h >= 20.75f -> 0xFF14112BL to 0.40f
                h < 7.75f -> 0xFF3E3058L to (0.26f * (1f - ((h - 5.0f) / 2.75f).coerceIn(0f, 1f)))
                h < 16.0f -> 0xFFEAF4FAL to 0.04f
                h < 19.0f ->
                    0xFFFFB46EL to (0.11f * (1f - abs((h - 17.5f) / 1.5f).coerceIn(0f, 1f)))
                else -> 0xFF1D173BL to (0.14f + 0.26f * ((h - 19.0f) / 1.75f).coerceIn(0f, 1f))
            }
        if (alpha > 0.005f) {
            g.paint =
                LinearGradientPaint(
                    0f,
                    0f,
                    0f,
                    hPx.toFloat().coerceAtLeast(2f),
                    floatArrayOf(0f, 0.32f, 0.64f, 1f),
                    arrayOf(
                        SpatialStudioProofGraphics.argbColor(hex, 0f),
                        SpatialStudioProofGraphics.argbColor(hex, 0f),
                        SpatialStudioProofGraphics.argbColor(hex, alpha * 0.56f),
                        SpatialStudioProofGraphics.argbColor(hex, alpha),
                    ),
                )
            g.fillRect(0, 0, wPx, hPx)
        }
        if (aloneTimeActive) {
            g.paint =
                LinearGradientPaint(
                    0f,
                    0f,
                    0f,
                    hPx.toFloat().coerceAtLeast(2f),
                    floatArrayOf(0f, 0.30f, 0.65f, 1f),
                    arrayOf(
                        SpatialStudioProofGraphics.argbColor(sanctuaryVeilArgb, 0f),
                        SpatialStudioProofGraphics.argbColor(sanctuaryVeilArgb, 0.06f),
                        SpatialStudioProofGraphics.argbColor(sanctuaryVeilArgb, 0.20f),
                        SpatialStudioProofGraphics.argbColor(sanctuaryVeilArgb, 0.28f),
                    ),
                )
            g.fillRect(0, 0, wPx, hPx)
        }
    }

    private fun drawSpatialBroadcastStripAwt(
        g: Graphics2D,
        wPx: Int,
        hPx: Int,
        uiState: LivingHorizonUiState,
        pxPerPt: Float,
    ) {
        val topBase = (hPx * 0.16f).roundToInt().coerceAtLeast((18f * pxPerPt).roundToInt())
        var curX = (16f * pxPerPt).roundToInt()
        uiState.broadcastItems.forEachIndexed { idx, item ->
            val stagger = if (idx % 2 == 1) (12f * pxPerPt).roundToInt() else 0
            val py = topBase + stagger
            val first = item.senderName.substringBefore(' ')
            val snippet = uiState.broadcastSnippetsBySender[item.senderId]
            g.font = Font("SansSerif", Font.BOLD, (12.5f * pxPerPt).roundToInt())
            val nameW = g.fontMetrics.stringWidth(first)
            g.font = Font("Serif", Font.ITALIC, (11.5f * pxPerPt).roundToInt())
            val snipW = if (snippet != null) g.fontMetrics.stringWidth(snippet) else 0
            val pillH = ((if (snippet != null) 48f else 44f) * pxPerPt).roundToInt()
            val pillW = ((10f + 32f + 10f + 16f) * pxPerPt).roundToInt() + maxOf(nameW, snipW)
            if (curX < wPx - 12) {
                g.color = Color(28, 18, 24, 34)
                g.fillRoundRect(curX + 2, py + 5, pillW, pillH, 36, 36)
                g.color = Color(0xFF, 0xFD, 0xF9, 242)
                g.fillRoundRect(curX, py, pillW, pillH, 36, 36)
                g.color = if (item.isFresh) Color(0xC2, 0x4D, 0x3C, 136) else Color(53, 34, 51, 42)
                g.stroke = BasicStroke(if (item.isFresh) 1.8f else 1.1f)
                g.drawRoundRect(curX, py, pillW, pillH, 36, 36)

                val avD = (32f * pxPerPt).roundToInt()
                val avX = curX + (9f * pxPerPt).roundToInt()
                val avY = py + (pillH - avD) / 2
                val ens = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(item.avatarSlot)
                SpatialStudioProofGraphics.drawMirrorScene(
                    g = g,
                    identity =
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            speciesId = ens.speciesId,
                            parts = ens.parts,
                        ),
                    x = avX.toDouble(),
                    y = avY.toDouble(),
                    width = avD.toDouble(),
                    height = avD.toDouble(),
                    framing = MirrorFraming.PORTRAIT,
                    includeBackdrop = true,
                )
                val tx = avX + avD + (9f * pxPerPt).roundToInt()
                g.color = Color(0x22, 0x15, 0x1E)
                g.font = Font("SansSerif", Font.BOLD, (12.5f * pxPerPt).roundToInt())
                if (snippet != null) {
                    g.drawString(first, tx, py + (pillH * 0.43f).roundToInt())
                    g.color = Color(0x5B, 0x43, 0x50)
                    g.font = Font("Serif", Font.ITALIC, (11.5f * pxPerPt).roundToInt())
                    g.drawString(snippet, tx, py + (pillH * 0.78f).roundToInt())
                } else {
                    g.drawString(first, tx, py + (pillH * 0.62f).roundToInt())
                }

                val d1 = (7f * pxPerPt).roundToInt()
                val d2 = (4.5f * pxPerPt).roundToInt()
                g.color = Color(0xFF, 0xFD, 0xF9, 224)
                g.fillOval(curX + (20f * pxPerPt).roundToInt(), py + pillH + 5, d1, d1)
                g.fillOval(curX + (25f * pxPerPt).roundToInt(), py + pillH + 5 + d1 + 3, d2, d2)
            }
            curX += pillW + (12f * pxPerPt).roundToInt()
        }
    }

    private fun lerpArgbAwt(a: Long, b: Long, t: Float): Color {
        val ca = SpatialStudioProofGraphics.argbColor(a)
        val cb = SpatialStudioProofGraphics.argbColor(b)
        return Color(
            (ca.red + (cb.red - ca.red) * t).roundToInt().coerceIn(0, 255),
            (ca.green + (cb.green - ca.green) * t).roundToInt().coerceIn(0, 255),
            (ca.blue + (cb.blue - ca.blue) * t).roundToInt().coerceIn(0, 255),
        )
    }
}
