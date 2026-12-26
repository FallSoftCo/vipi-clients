package co.fallsoft.vipi.spatial

import co.fallsoft.vipi.horizon.HorizonArchitectureCatalog
import co.fallsoft.vipi.horizon.HorizonBuildingPackCodec
import co.fallsoft.vipi.horizon.HorizonFlattenedWorldPainter
import co.fallsoft.vipi.horizon.HorizonPackGradient
import co.fallsoft.vipi.horizon.HorizonPackPrimitive
import co.fallsoft.vipi.horizon.HorizonPlaceScene
import co.fallsoft.vipi.horizon.HorizonPlaceScenePackCodec
import co.fallsoft.vipi.horizon.HorizonPlaceSceneViewport
import co.fallsoft.vipi.horizon.HorizonResolvedPlaceBiome
import co.fallsoft.vipi.horizon.HorizonSceneGeometry
import co.fallsoft.vipi.horizon.HorizonSceneInput
import co.fallsoft.vipi.horizon.HorizonSceneLayout
import co.fallsoft.vipi.horizon.HorizonTimezonePanorama
import co.fallsoft.vipi.horizon.LivingHorizonUiState
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.LinearGradientPaint
import java.awt.Paint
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
        val placeScene = HorizonFlattenedWorldPainter.resolvePlaceScene(uiState.placeId)
        val geoFallback =
            if (placeScene != null) null
            else HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(uiState.placeId)
        val activeStudio = !layout.isCalmEmptyDaySky && (placeScene != null || geoFallback != null)
        val viewport =
            HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                canvasWidthPt = viewportWidthPt,
                canvasHeightPt = layout.canvasHeightPt,
                expandFraction = layout.expandFraction,
                viewBoxW = placeScene?.viewBoxW ?: 960f,
                viewBoxH = placeScene?.viewBoxH ?: 320f,
                sceneGroundY = placeScene?.groundY ?: 232f,
            )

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
            drawHorizonSkyAndLampAwt(cg, wPx, hPx, layout, pxPerPt)

            if (activeStudio) {
                if (placeScene != null) {
                    drawResponsivePlaceSceneAwt(
                        cg,
                        wPx,
                        hPx,
                        placeScene,
                        viewport,
                        pxPerPt,
                        uiState,
                        layout,
                    )
                } else if (geoFallback != null) {
                    drawGeoBiomeFallbackAwt(
                        cg,
                        wPx,
                        hPx,
                        geoFallback,
                        viewport,
                        pxPerPt,
                        uiState,
                        layout,
                    )
                }
            }

            val wash = layout.skyWash
            val isNight = ((wash.zenithArgb ushr 16) and 0xFFL) < 88L
            for (orb in layout.peerOrbs) {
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
                )
            }

            if (uiState.broadcastItems.isNotEmpty() && layout.expandFraction >= 0.18f) {
                drawSpatialBroadcastStripAwt(cg, wPx, uiState, layout, pxPerPt)
            }

            layout.heldEnvelopePebble?.let { pebble ->
                drawEnvelopePebbleAwt(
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
    ) {
        val wash = layout.skyWash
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

    private fun drawResponsivePlaceSceneAwt(
        g: Graphics2D,
        wPx: Int,
        hPx: Int,
        scene: HorizonPlaceScene,
        viewport: HorizonPlaceSceneViewport,
        pxPerPt: Float,
        uiState: LivingHorizonUiState,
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
            HorizonTimezonePanorama.localNightGlowFactor(uiState.localMinuteOfDay).coerceIn(0f, 1f)
        val skyHazeAlpha = HorizonFlattenedWorldPainter.skyHazeAlphaForNightGlow(rawGlow)
        val order = HorizonPlaceScenePackCodec.PLACE_SCENES_V1.layerOrder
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
                    drawPackPrimAwt(lg, prim, layerAlpha)
                }
            } finally {
                lg.dispose()
            }
        }

        drawSolarGlazeAwt(
            g,
            wPx,
            hPx,
            uiState.localMinuteOfDay,
            uiState.aloneTimeActive,
            layout.skyWash.lowerMidArgb,
        )

        val glow =
            HorizonFlattenedWorldPainter.computeSolarNightGlow(
                uiState.localMinuteOfDay,
                uiState.aloneTimeActive,
            )
        val litPrims = scene.layerPrimitives("lit_night")
        if (glow > 0.005f && litPrims.isNotEmpty()) {
            val lg = g.create() as Graphics2D
            try {
                lg.translate(oxPx, oyPx)
                lg.scale(scalePx, scalePx)
                for (prim in litPrims) drawPackPrimAwt(lg, prim, glow)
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
        uiState: LivingHorizonUiState,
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
                uiState.localMinuteOfDay,
                uiState.aloneTimeActive,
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
                for (p in bld.primitives) drawPackPrimAwt(bg, p, 1f)
                if (glow > 0.01f) {
                    for (p in bld.litPrimitives) drawPackPrimAwt(bg, p, glow)
                }
            } finally {
                bg.dispose()
            }
        }
        drawSolarGlazeAwt(
            g,
            wPx,
            hPx,
            uiState.localMinuteOfDay,
            uiState.aloneTimeActive,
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
        uiState: LivingHorizonUiState,
        layout: HorizonSceneLayout,
        pxPerPt: Float,
    ) {
        val surface = SpatialStudioProofGraphics.SURFACE
        val avatars = SpatialStudioProofGraphics.AVATARS
        val topBase = ((if (layout.expandFraction < 0.6f) 8f else 14f) * pxPerPt).roundToInt()
        var curX = (16f * pxPerPt).roundToInt()
        uiState.broadcastItems.forEachIndexed { idx, item ->
            val stagger = if (idx % 2 == 1) (10f * pxPerPt).roundToInt() else 0
            val py = topBase + stagger
            val first = item.senderName.substringBefore(' ')
            g.font = Font("SansSerif", Font.BOLD, (12f * pxPerPt).roundToInt())
            val tw = g.fontMetrics.stringWidth(first)
            val pillH = (44f * pxPerPt).roundToInt()
            val pillW = ((14f + 24f + 8f + 14f) * pxPerPt).roundToInt() + tw
            if (curX < wPx) {
                g.color = Color(surface.red, surface.green, surface.blue, 214)
                g.fillRoundRect(curX, py, pillW, pillH, pillH, pillH)
                val avD = (24f * pxPerPt).roundToInt()
                val avX = curX + (14f * pxPerPt).roundToInt()
                val avY = py + (pillH - avD) / 2
                g.color = avatars[Math.floorMod(item.avatarSlot, avatars.size)]
                g.fillOval(avX, avY, avD, avD)
                g.color = SpatialStudioProofGraphics.INK
                g.font = Font("SansSerif", Font.BOLD, (9.5f * pxPerPt).roundToInt())
                val mono = HorizonSceneGeometry.monogramFor(item.senderName)
                val mw = g.fontMetrics.stringWidth(mono)
                g.drawString(mono, avX + (avD - mw) / 2, avY + (avD * 0.68f).roundToInt())
                g.font = Font("SansSerif", Font.BOLD, (12f * pxPerPt).roundToInt())
                g.drawString(
                    first,
                    avX + avD + (8f * pxPerPt).roundToInt(),
                    py + (pillH * 0.62f).roundToInt(),
                )
                val dotD = (5f * pxPerPt).roundToInt()
                g.color = Color(surface.red, surface.green, surface.blue, 204)
                g.fillOval(
                    curX + (18f * pxPerPt).roundToInt(),
                    py + pillH + (4f * pxPerPt).roundToInt(),
                    dotD,
                    dotD,
                )
            }
            curX += pillW + (12f * pxPerPt).roundToInt()
        }
    }

    private fun drawEnvelopePebbleAwt(g: Graphics2D, cx: Float, cy: Float, pxPerPt: Float) {
        val ink = SpatialStudioProofGraphics.INK
        val w = (40f * pxPerPt).roundToInt()
        val h = (27f * pxPerPt).roundToInt()
        val eg = g.create() as Graphics2D
        try {
            eg.translate(cx.toDouble(), cy.toDouble())
            eg.rotate(Math.toRadians(-6.0))
            eg.color = Color(24, 16, 24, 48)
            eg.fillOval(-w / 2 + 4, h / 2 - 4, w - 8, 9)
            eg.color = Color(0xFF, 0xFB, 0xF3)
            eg.fillRoundRect(-w / 2, -h / 2, w, h, 14, 14)
            eg.color = Color(ink.red, ink.green, ink.blue, 86)
            eg.stroke = BasicStroke(1.6f * pxPerPt, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            eg.drawRoundRect(-w / 2, -h / 2, w, h, 14, 14)
            val flap =
                Path2D.Float().apply {
                    moveTo(-w * 0.38f, -h * 0.30f)
                    lineTo(0f, h * 0.08f)
                    lineTo(w * 0.38f, -h * 0.30f)
                }
            eg.draw(flap)
            val sr = (4.2f * pxPerPt).roundToInt()
            eg.color = SpatialStudioProofGraphics.ACTION
            eg.fillOval(-sr, (h * 0.08f).roundToInt() - sr, sr * 2, sr * 2)
            eg.color = Color(0xFF, 0xE5, 0xA3, 190)
            eg.fillOval(-sr / 2, (h * 0.08f).roundToInt() - sr / 2, sr, sr)
        } finally {
            eg.dispose()
        }
    }

    private fun drawPackPrimAwt(g: Graphics2D, p: HorizonPackPrimitive, alphaScale: Float) {
        val a = (p.alpha * alphaScale).coerceIn(0f, 1f)
        if (a <= 0.004f) return
        val paint = p.gradient?.let { buildPackPaint(it, a) }
        val col =
            if (paint == null) p.fillHex?.let { SpatialStudioProofGraphics.parseHexColor(it, a) }
            else null
        if (paint == null && col == null) return
        if (paint != null) g.paint = paint else g.color = col
        when (p) {
            is HorizonPackPrimitive.Rect ->
                if (p.rx > 0f) {
                    g.fill(
                        RoundRectangle2D.Double(
                            p.x.toDouble(),
                            p.y.toDouble(),
                            p.w.toDouble(),
                            p.h.toDouble(),
                            (p.rx * 2f).toDouble(),
                            (p.rx * 2f).toDouble(),
                        )
                    )
                } else {
                    g.fill(
                        Rectangle2D.Double(
                            p.x.toDouble(),
                            p.y.toDouble(),
                            p.w.toDouble(),
                            p.h.toDouble(),
                        )
                    )
                }
            is HorizonPackPrimitive.Ellipse ->
                g.fill(
                    Ellipse2D.Double(
                        (p.cx - p.rx).toDouble(),
                        (p.cy - p.ry).toDouble(),
                        (p.rx * 2f).toDouble(),
                        (p.ry * 2f).toDouble(),
                    )
                )
            is HorizonPackPrimitive.Path -> g.fill(parseSvgPathAwt(p.d))
        }
    }

    private fun buildPackPaint(grad: HorizonPackGradient, alphaScale: Float): Paint? {
        if (grad.stops.size < 2) return null
        val sorted = grad.stops.sortedBy { it.offset }
        val fracs = sorted.map { it.offset.coerceIn(0f, 1f) }.toFloatArray()
        for (i in 1 until fracs.size) {
            if (fracs[i] <= fracs[i - 1]) fracs[i] = (fracs[i - 1] + 0.0005f).coerceAtMost(1f)
        }
        val cols =
            sorted
                .map {
                    SpatialStudioProofGraphics.parseHexColor(
                        it.hex,
                        (it.alpha * alphaScale).coerceIn(0f, 1f),
                    ) ?: return null
                }
                .toTypedArray()
        return if (grad.isRadial) {
            RadialGradientPaint(grad.x0, grad.y0, grad.radius.coerceAtLeast(0.5f), fracs, cols)
        } else {
            if (grad.x0 == grad.x1 && grad.y0 == grad.y1) cols.first()
            else LinearGradientPaint(grad.x0, grad.y0, grad.x1, grad.y1, fracs, cols)
        }
    }

    private val SVG_TOKENS = Regex("[A-Za-z]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

    private fun parseSvgPathAwt(d: String): Path2D.Double {
        val tokens = SVG_TOKENS.findAll(d).map { it.value }.toList()
        val path = Path2D.Double()
        var i = 0
        var cmd = ' '
        var cx = 0.0
        var cy = 0.0
        var sx = 0.0
        var sy = 0.0
        fun next(): Double? = if (i < tokens.size) tokens[i++].toDoubleOrNull() else null
        while (i < tokens.size) {
            val tok = tokens[i]
            if (tok.length == 1 && tok[0].isLetter()) {
                cmd = tok[0]
                i++
            }
            val rel = cmd.isLowerCase()
            when (cmd.uppercaseChar()) {
                'M' -> {
                    val x = (next() ?: break) + if (rel) cx else 0.0
                    val y = (next() ?: break) + if (rel) cy else 0.0
                    path.moveTo(x, y)
                    cx = x
                    cy = y
                    sx = x
                    sy = y
                    cmd = if (rel) 'l' else 'L'
                }
                'L' -> {
                    val x = (next() ?: break) + if (rel) cx else 0.0
                    val y = (next() ?: break) + if (rel) cy else 0.0
                    path.lineTo(x, y)
                    cx = x
                    cy = y
                }
                'H' -> {
                    cx = (next() ?: break) + if (rel) cx else 0.0
                    path.lineTo(cx, cy)
                }
                'V' -> {
                    cy = (next() ?: break) + if (rel) cy else 0.0
                    path.lineTo(cx, cy)
                }
                'Q' -> {
                    val ox = if (rel) cx else 0.0
                    val oy = if (rel) cy else 0.0
                    val x1 = (next() ?: break) + ox
                    val y1 = (next() ?: break) + oy
                    val x = (next() ?: break) + ox
                    val y = (next() ?: break) + oy
                    path.quadTo(x1, y1, x, y)
                    cx = x
                    cy = y
                }
                'C' -> {
                    val ox = if (rel) cx else 0.0
                    val oy = if (rel) cy else 0.0
                    val x1 = (next() ?: break) + ox
                    val y1 = (next() ?: break) + oy
                    val x2 = (next() ?: break) + ox
                    val y2 = (next() ?: break) + oy
                    val x = (next() ?: break) + ox
                    val y = (next() ?: break) + oy
                    path.curveTo(x1, y1, x2, y2, x, y)
                    cx = x
                    cy = y
                }
                'Z' -> {
                    path.closePath()
                    cx = sx
                    cy = sy
                }
                else -> i++
            }
        }
        return path
    }
}
