package co.fallsoft.vipi.horizon

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import kotlin.math.ceil

/** Immutable UI state driving the Floor `+0.5` Continuous 2D Watercolor Living Horizon. */
data class LivingHorizonUiState(
    val expandFraction: Float = 0f,
    val fullFillHeightDp: Float = 540f,
    val localMinuteOfDay: Int = 540,
    val aloneTimeActive: Boolean = false,
    val activeRitualWindow: Boolean = false,
    val compactedRiver: Boolean = false,
    val peers: List<HorizonPeerPresence> = emptyList(),
    val broadcastItems: List<HorizonBroadcastBubbleItem> = emptyList(),
    val heldAlertCount: Int = 0,
    val commuteDelayMinutes: Int = 0,
    val parcelSession: HorizonParcelSessionState = HorizonParcelSessionState(),
    val placeId: String = HorizonFlattenedWorldPainter.DEFAULT_PLACE_ID,
    val peerPlaceIds: List<String> = emptyList(),
    val timezoneStops: List<HorizonTimezoneStop> = emptyList(),
)

/** User interaction callbacks emitted by the Floor `+0.5` Living Horizon canvas. */
data class LivingHorizonActions(
    val onRoutineAdjusted: (HorizonRoutineDragAdjustment) -> Unit = {},
    val onPeerOrbTapped: (String) -> Unit = {},
    val onBroadcastClusterTapped: () -> Unit = {},
    val onHeldAlertsPebbleTapped: () -> Unit = {},
    val onWayfinderShimmerTapped: () -> Unit = {},
    val onToggleHorizonStage: () -> Unit = {},
    val parcelActions: HorizonParcelActions = HorizonParcelActions(),
)

/**
 * Floor `+0.5` Continuous 1:1 Scroll-to-Fill 2D Watercolor Living Horizon Canvas.
 *
 * Strictly visual-first: zero dashboard lists, zero empty ghost-town placeholders, AGSL wet-on-wet
 * sky blooms (API 33+ with lush Canvas fallback), hand-illustrated VipiTown vignettes, porcelain
 * friend orbs, stacked frosted Broadcast thought-bubbles, full TalkBack semantic tree, `120ms`
 * Reduce Motion cross-fade, and RTL mirroring.
 */
@Composable
fun LivingHorizonCanvas(
    state: LivingHorizonUiState,
    actions: LivingHorizonActions,
    modifier: Modifier = Modifier,
    reduceMotionOverride: Boolean? = null,
    avatarContent: (@Composable (HorizonPeerOrbLayout) -> Unit)? = null,
) {
    val palette = vipiPalette()
    val darkTheme = palette.canvas.luminance() < 0.5f
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val systemMotion = rememberVipiMotionEnabled()
    val reduceMotion = reduceMotionOverride ?: !systemMotion
    val density = LocalDensity.current

    val smoothExpand by
        animateFloatAsState(
            targetValue = state.expandFraction.coerceIn(0f, 1f),
            animationSpec =
                tween(
                    durationMillis =
                        if (reduceMotion) LivingHorizonPhysics.REDUCED_MOTION_FADE_MS else 16,
                    easing = LinearEasing,
                ),
            label = "HorizonExpandFraction",
        )
    val ripplePhase = rememberHorizonAmbientPhase(reduceMotion = reduceMotion)
    val grainBrush = rememberHorizonPaperGrain(density.density, palette.ink, darkTheme)

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val widthPt = maxWidth.value.coerceAtLeast(160f)
        val activeParcelSummary =
            if (state.parcelSession.isMountedInHorizon) state.parcelSession.parcel?.toSummary()
            else null
        val layout =
            remember(
                widthPt,
                state.fullFillHeightDp,
                smoothExpand,
                state.localMinuteOfDay,
                isRtl,
                darkTheme,
                reduceMotion,
                state.aloneTimeActive,
                state.activeRitualWindow,
                state.compactedRiver,
                state.peers,
                state.broadcastItems,
                state.heldAlertCount,
                state.commuteDelayMinutes,
                activeParcelSummary,
            ) {
                HorizonSceneGeometry.resolveScene(
                    HorizonSceneInput(
                        viewportWidthPt = widthPt,
                        viewportHeightPt = state.fullFillHeightDp,
                        expandFraction = smoothExpand,
                        localMinuteOfDay = state.localMinuteOfDay,
                        isRtl = isRtl,
                        darkTheme = darkTheme,
                        reduceMotion = reduceMotion,
                        aloneTimeActive = state.aloneTimeActive,
                        activeRitualWindow = state.activeRitualWindow,
                        compactedRiver = state.compactedRiver,
                        peers = state.peers,
                        broadcastItems = state.broadcastItems,
                        heldAlertCount = state.heldAlertCount,
                        commuteDelayMinutes = state.commuteDelayMinutes,
                        activeParcel = activeParcelSummary,
                    )
                )
            }
        val resolvedPlaceScene =
            remember(state.placeId) {
                HorizonFlattenedWorldPainter.resolvePlaceScene(state.placeId)
            }
        val resolvedGeoBiome =
            remember(state.placeId, resolvedPlaceScene) {
                if (resolvedPlaceScene != null) null
                else HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(state.placeId)
            }
        val activeStudioScene =
            !layout.isCalmEmptyDaySky && (resolvedPlaceScene != null || resolvedGeoBiome != null)
        val placeViewport =
            remember(widthPt, layout.canvasHeightPt, layout.expandFraction, resolvedPlaceScene) {
                HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                    canvasWidthPt = widthPt,
                    canvasHeightPt = layout.canvasHeightPt,
                    expandFraction = layout.expandFraction,
                    viewBoxW = resolvedPlaceScene?.viewBoxW ?: 960f,
                    viewBoxH = resolvedPlaceScene?.viewBoxH ?: 320f,
                    sceneGroundY = resolvedPlaceScene?.groundY ?: 232f,
                )
            }
        val effectiveTimezoneStops =
            remember(state.timezoneStops, state.placeId, state.peerPlaceIds) {
                resolveEffectiveTimezoneStops(state)
            }
        val skyShaderBrush =
            if (effectiveTimezoneStops.size >= 2) null
            else rememberWatercolorSkyShaderBrush(layout = layout, phase = ripplePhase)

        val skySummaryA11y =
            when {
                state.aloneTimeActive -> stringResource(R.string.horizon_sanctuary_a11y)
                layout.isCalmEmptyDaySky -> stringResource(R.string.horizon_canvas_calm_a11y)
                else -> stringResource(R.string.horizon_canvas_live_a11y, layout.peerOrbs.size)
            }
        val promenadeFootYPt = if (activeStudioScene) placeViewport.promenadeFootYPt else null
        val characterHeightPt = if (activeStudioScene) placeViewport.characterHeightPt else null

        Box(
            modifier =
                Modifier.fillMaxWidth().height(layout.canvasHeightPt.dp).clipToBounds().semantics {
                    contentDescription = skySummaryA11y
                }
        ) {
            HorizonBackdropCanvas(
                state = state,
                layout = layout,
                model =
                    HorizonBackdropRenderModel(
                        activeStudioScene = activeStudioScene,
                        resolvedPlaceScene = resolvedPlaceScene,
                        resolvedGeoBiome = resolvedGeoBiome,
                        placeViewport = placeViewport,
                        effectiveTimezoneStops = effectiveTimezoneStops,
                        grainBrush = grainBrush,
                        skyShaderBrush = skyShaderBrush,
                        ripplePhase = ripplePhase,
                        promenadeFootYPt = promenadeFootYPt,
                        characterHeightPt = characterHeightPt,
                    ),
            )
            HorizonInteractiveOverlayLayer(
                state = state,
                actions = actions,
                layout = layout,
                palette = palette,
                ripplePhase = ripplePhase,
                reduceMotion = reduceMotion,
                promenadeFootYPt = promenadeFootYPt,
                characterHeightPt = characterHeightPt,
                avatarContent = avatarContent,
            )
        }
    }
}

private data class HorizonBackdropRenderModel(
    val activeStudioScene: Boolean,
    val resolvedPlaceScene: HorizonPlaceScene?,
    val resolvedGeoBiome: HorizonResolvedPlaceBiome?,
    val placeViewport: HorizonPlaceSceneViewport,
    val effectiveTimezoneStops: List<HorizonTimezoneStop>,
    val grainBrush: ShaderBrush,
    val skyShaderBrush: ShaderBrush?,
    val ripplePhase: Float,
    val promenadeFootYPt: Float?,
    val characterHeightPt: Float?,
)

private fun resolveEffectiveTimezoneStops(state: LivingHorizonUiState): List<HorizonTimezoneStop> {
    if (state.timezoneStops.size >= 2) return state.timezoneStops
    if (state.peerPlaceIds.isEmpty()) return emptyList()
    val allPlaces =
        (listOf(state.placeId) + state.peerPlaceIds).mapNotNull { pid ->
            HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(pid)
        }
    if (allPlaces.size < 2) return emptyList()
    return allPlaces.mapIndexed { idx, p ->
        HorizonTimezoneStop(
            xFrac = idx.toFloat() / (allPlaces.size - 1).toFloat(),
            utcOffsetMinutes = p.utcOffsetMinutes,
            cityLabel = p.name,
        )
    }
}

@Composable
private fun HorizonBackdropCanvas(
    state: LivingHorizonUiState,
    layout: HorizonSceneLayout,
    model: HorizonBackdropRenderModel,
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val metrics =
            HorizonArchitectureCatalog.promenadeMetrics(
                layout.canvasHeightPt,
                layout.expandFraction,
            )
        val atmo =
            HorizonArchitectureCatalog.atmosphereFor(
                layout.skyWash.phase,
                isNightWash(layout.skyWash),
                layout.skyWash.isSanctuaryDesaturated,
            )
        drawWatercolorAtmosphereAndHills(
            layout = layout,
            grainBrush = model.grainBrush,
            skyShaderBrush = model.skyShaderBrush,
            ripplePhase = model.ripplePhase,
            includeProceduralHills = !model.activeStudioScene,
            includePaperGrain = !model.activeStudioScene,
        )
        if (model.effectiveTimezoneStops.size >= 2) {
            val anchorUtc =
                model.effectiveTimezoneStops.first().let {
                    state.localMinuteOfDay - it.utcOffsetMinutes
                }
            with(HorizonFlattenedWorldPainter) {
                drawTimezoneStopsSkyColumns(
                    stops = model.effectiveTimezoneStops,
                    utcMinutes = anchorUtc,
                )
            }
        }
        drawPainterlySolarArcAndLamp(layout = layout, ripplePhase = model.ripplePhase)

        if (model.activeStudioScene) {
            val pxPerPt = 1.dp.toPx()
            with(HorizonFlattenedWorldPainter) {
                if (model.resolvedPlaceScene != null) {
                    drawResponsivePlaceScene(
                        scene = model.resolvedPlaceScene,
                        viewport = model.placeViewport,
                        pxPerPt = pxPerPt,
                        localMinuteOfDay = state.localMinuteOfDay,
                        expandFraction = layout.expandFraction,
                        skyWash = layout.skyWash,
                        aloneTimeActive = state.aloneTimeActive,
                    )
                } else if (model.resolvedGeoBiome != null) {
                    drawGeoBiomeFallbackScene(
                        place = model.resolvedGeoBiome,
                        viewport = model.placeViewport,
                        pxPerPt = pxPerPt,
                        localMinuteOfDay = state.localMinuteOfDay,
                        skyWash = layout.skyWash,
                        aloneTimeActive = state.aloneTimeActive,
                    )
                }
            }
            layout.wayfinderShimmer?.let {
                drawWayfinderShimmer(
                    it,
                    layout,
                    model.ripplePhase,
                    baseYPtOverride = model.placeViewport.promenadeFootYPt + 8f,
                )
            }
            drawRect(brush = model.grainBrush)
        } else {
            drawMidgroundStreetInfillAndHedge(layout = layout)
            layout.wayfinderShimmer?.let { drawWayfinderShimmer(it, layout, model.ripplePhase) }
            layout.structures.forEach { st ->
                val promenadeSt =
                    st.copy(
                        baselineYPt = metrics.groundYPt,
                        widthPt = st.widthPt * metrics.buildingScaleMultiplier,
                        heightPt = st.heightPt * metrics.buildingScaleMultiplier,
                    )
                drawIllustratedStructure(
                    promenadeSt,
                    layout.skyWash,
                    model.ripplePhase,
                    layout.reduceMotion,
                )
            }
            drawStreetLampsAndFestoonStrings(layout = layout)
            drawCobblestoneAndGardenApron(
                layout = layout,
                metrics = metrics,
                atmo = atmo,
                ripplePhase = model.ripplePhase,
            )
        }
        layout.peerOrbs.forEach { orb ->
            drawPromenadeFriendCharacter(
                orb = orb,
                layout = layout,
                ripplePhase = model.ripplePhase,
                footYPtOverride = model.promenadeFootYPt,
                characterHeightPtOverride = model.characterHeightPt,
            )
        }
    }
}

@Composable
private fun HorizonInteractiveOverlayLayer(
    state: LivingHorizonUiState,
    actions: LivingHorizonActions,
    layout: HorizonSceneLayout,
    palette: VipiPalette,
    ripplePhase: Float,
    reduceMotion: Boolean,
    promenadeFootYPt: Float?,
    characterHeightPt: Float?,
    avatarContent: (@Composable (HorizonPeerOrbLayout) -> Unit)?,
) {
    val density = LocalDensity.current
    HorizonInteractiveLampNode(
        layout = layout,
        onRoutineAdjusted = actions.onRoutineAdjusted,
    )

    layout.peerOrbs.forEach { orb ->
        HorizonPromenadeFriendHitNode(
            orb = orb,
            layout = layout,
            palette = palette,
            ripplePhase = ripplePhase,
            footYPtOverride = promenadeFootYPt,
            characterHeightPtOverride = characterHeightPt,
            onTap = { actions.onPeerOrbTapped(orb.peerId) },
            avatarContent = avatarContent,
        )
    }

    if (state.broadcastItems.isNotEmpty() && layout.expandFraction >= 0.18f) {
        HorizonSpatialBroadcastStrip(
            items = state.broadcastItems,
            layout = layout,
            palette = palette,
            onTap = actions.onBroadcastClusterTapped,
        )
    }

    layout.heldEnvelopePebble?.let { pebble ->
        HorizonHeldPebbleNode(
            pebble = pebble,
            palette = palette,
            onTap = actions.onHeldAlertsPebbleTapped,
        )
    }

    layout.wayfinderShimmer?.let { shimmer ->
        HorizonWayfinderTouchTarget(
            shimmer = shimmer,
            onTap = actions.onWayfinderShimmerTapped,
        )
    }

    layout.wrappedParcel?.let { parcelBox ->
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.offset {
                        IntOffset(
                            with(density) {
                                (parcelBox.centerXPt - parcelBox.widthPt * 0.5f).dp.roundToPx()
                            },
                            with(density) {
                                (parcelBox.centerYPt - parcelBox.heightPt * 0.5f).dp.roundToPx()
                            },
                        )
                    }
                    .size(parcelBox.widthPt.dp, parcelBox.heightPt.dp),
        ) {
            HorizonWrappedParcelBadge(
                session = state.parcelSession,
                expandFraction = layout.expandFraction,
                actions = actions.parcelActions,
                reduceMotionOverride = reduceMotion,
            )
        }
    }
}

@Composable
private fun rememberHorizonAmbientPhase(reduceMotion: Boolean): Float {
    if (reduceMotion) return 0.35f
    val infinite = rememberInfiniteTransition(label = "HorizonAmbientWave")
    val phase by
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 3600, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "HorizonRipplePhase",
        )
    return phase
}

@Composable
fun rememberHorizonPaperGrain(
    densityScale: Float,
    ink: Color,
    darkTheme: Boolean,
): ShaderBrush =
    remember(densityScale, ink, darkTheme) {
        val stepPx = 7f * densityScale
        val side = ceil(17f * stepPx).toInt().coerceAtLeast(17)
        val cell = side / 17f
        val image = ImageBitmap(side, side)
        val canvas = androidx.compose.ui.graphics.Canvas(image)
        val warmPaint =
            Paint().apply { color = ink.copy(alpha = if (darkTheme) 0.032f else 0.038f) }
        val lightPaint =
            Paint().apply { color = Color.White.copy(alpha = if (darkTheme) 0.018f else 0.055f) }
        val dotRadius = (0.34f * densityScale).coerceAtLeast(0.65f)
        for (row in -1..17) {
            for (col in -1..17) {
                val jitter = Math.floorMod(row * 31 + col * 17, 17) / 17f
                val cx = (col + jitter) * cell
                val cy = (row + 1f - jitter) * cell
                canvas.drawCircle(Offset(cx, cy), dotRadius, warmPaint)
                if ((row + col) % 3 == 0) {
                    canvas.drawCircle(
                        Offset(cx + cell * 0.42f, cy + cell * 0.25f),
                        dotRadius * 0.9f,
                        lightPaint,
                    )
                }
            }
        }
        ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
    }

@Composable
private fun HorizonInteractiveLampNode(
    layout: HorizonSceneLayout,
    onRoutineAdjusted: (HorizonRoutineDragAdjustment) -> Unit,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val lamp = layout.lamp
    var lastHapticMinute by remember { mutableIntStateOf(lamp.quantizedMinuteOfDay) }

    val lampA11y =
        if (lamp.isMoonLamp) stringResource(R.string.horizon_moon_lamp_a11y, lamp.formattedClock)
        else stringResource(R.string.horizon_sun_lamp_a11y, lamp.formattedClock)
    val earlierLabel = stringResource(R.string.horizon_lamp_action_earlier)
    val laterLabel = stringResource(R.string.horizon_lamp_action_later)

    val hitDiameterDp = (lamp.haloRadiusPt * 2f).coerceAtLeast(48f)
    Box(
        modifier =
            Modifier.offset {
                    IntOffset(
                        with(density) { (lamp.centerXPt - hitDiameterDp * 0.5f).dp.roundToPx() },
                        with(density) { (lamp.centerYPt - hitDiameterDp * 0.5f).dp.roundToPx() },
                    )
                }
                .size(hitDiameterDp.dp)
                .semantics {
                    contentDescription = lampA11y
                    role = Role.Button
                    customActions =
                        listOf(
                            CustomAccessibilityAction(earlierLabel) {
                                onRoutineAdjusted(
                                    HorizonSceneGeometry.stepRoutineMinute(
                                        lamp.quantizedMinuteOfDay,
                                        -30,
                                    )
                                )
                                true
                            },
                            CustomAccessibilityAction(laterLabel) {
                                onRoutineAdjusted(
                                    HorizonSceneGeometry.stepRoutineMinute(
                                        lamp.quantizedMinuteOfDay,
                                        30,
                                    )
                                )
                                true
                            },
                        )
                }
                .pointerInput(layout.canvasWidthPt, layout.isRtl, lamp.centerXPt) {
                    detectTapGestures { localOffset ->
                        val touchXPt =
                            lamp.centerXPt - hitDiameterDp * 0.5f + localOffset.x.toDp().value
                        val adj =
                            HorizonSceneGeometry.mapDragXToRoutineAdjustment(
                                touchXPt = touchXPt,
                                canvasWidthPt = layout.canvasWidthPt,
                                isRtl = layout.isRtl,
                            )
                        VipiHaptics.selectionTick(view)
                        onRoutineAdjusted(adj)
                    }
                }
                .pointerInput(layout.canvasWidthPt, layout.isRtl, lamp.centerXPt) {
                    var cumulativeDxPx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { cumulativeDxPx = 0f },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            cumulativeDxPx += dragAmount
                            val targetXPt = lamp.centerXPt + cumulativeDxPx.toDp().value
                            val adj =
                                HorizonSceneGeometry.mapDragXToRoutineAdjustment(
                                    touchXPt = targetXPt,
                                    canvasWidthPt = layout.canvasWidthPt,
                                    isRtl = layout.isRtl,
                                )
                            if (adj.quantizedMinuteOfDay != lastHapticMinute) {
                                lastHapticMinute = adj.quantizedMinuteOfDay
                                VipiHaptics.selectionTick(view)
                            }
                            onRoutineAdjusted(adj)
                        },
                    )
                }
    )
}

@Composable
private fun HorizonPromenadeFriendHitNode(
    orb: HorizonPeerOrbLayout,
    layout: HorizonSceneLayout,
    palette: VipiPalette,
    ripplePhase: Float,
    footYPtOverride: Float?,
    characterHeightPtOverride: Float?,
    onTap: () -> Unit,
    avatarContent: (@Composable (HorizonPeerOrbLayout) -> Unit)?,
) {
    val density = LocalDensity.current
    val placeLabel = localizedStructureName(orb.structureId)
    val orbA11y =
        if (orb.isWalkieReady) {
            stringResource(R.string.horizon_peer_walkie_ready_a11y, orb.displayName, placeLabel)
        } else {
            stringResource(R.string.horizon_peer_orb_a11y, orb.displayName, placeLabel)
        }
    val metrics =
        HorizonArchitectureCatalog.promenadeMetrics(layout.canvasHeightPt, layout.expandFraction)
    val pose =
        HorizonArchitectureCatalog.computeWalkPose(
            orb.peerId,
            layout.expandFraction,
            ripplePhase,
            layout.reduceMotion,
        )
    val charHeightPt = characterHeightPtOverride ?: metrics.characterHeightPt
    val groundYPt = footYPtOverride ?: metrics.groundYPt
    val hitW = (charHeightPt * 0.85f).coerceAtLeast(44f)
    val hitH = (charHeightPt + 18f).coerceAtLeast(44f)
    val centerX = orb.centerXPt + pose.xOffsetPt
    val topY = groundYPt + pose.bobYPt - charHeightPt - 4f

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier =
            Modifier.offset {
                    IntOffset(
                        with(density) { (centerX - hitW * 0.5f).dp.roundToPx() },
                        with(density) { topY.dp.roundToPx() },
                    )
                }
                .size(hitW.dp, hitH.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = orbA11y
                    role = Role.Button
                }
                .clickable(onClick = onTap),
    ) {
        if (avatarContent != null) {
            Box(modifier = Modifier.padding(bottom = 14.dp).size(charHeightPt.dp)) {
                avatarContent(orb)
            }
        }
        if (layout.expandFraction > 0.35f) {
            Box(
                modifier =
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(palette.surface.copy(alpha = 0.86f))
                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
            ) {
                Text(
                    text = orb.displayName.substringBefore(' '),
                    color = palette.ink,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Horizontally scrollable spatial strip distributing active `+1 Broadcasts` across the living
 * Horizon sky as breathing frosted postcard vignettes (never collated in a desktop corner pile).
 */
@Composable
private fun HorizonSpatialBroadcastStrip(
    items: List<HorizonBroadcastBubbleItem>,
    layout: HorizonSceneLayout,
    palette: VipiPalette,
    onTap: () -> Unit,
) {
    val clusterA11y = stringResource(R.string.horizon_broadcast_cluster_a11y, items.size)
    val topPadding = if (layout.expandFraction < 0.6f) 8.dp else 14.dp
    androidx.compose.foundation.lazy.LazyRow(
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        modifier =
            Modifier.fillMaxWidth().padding(top = topPadding).semantics(mergeDescendants = false) {
                contentDescription = clusterA11y
            },
    ) {
        items(items.size) { idx ->
            val item = items[idx]
            val mono = HorizonSceneGeometry.monogramFor(item.senderName)
            val staggerDp = if (idx % 2 == 1) 10.dp else 0.dp
            androidx.compose.foundation.layout.Column(
                modifier =
                    Modifier.padding(top = staggerDp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = item.senderName
                            role = Role.Button
                        }
                        .clickable(onClick = onTap)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.surface.copy(alpha = 0.82f))
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement =
                            androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier.size(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        palette.avatars[item.avatarSlot.mod(palette.avatars.size)]
                                    ),
                        ) {
                            Text(
                                text = mono,
                                color = palette.avatarInk,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        Text(
                            text = item.senderName.substringBefore(' '),
                            color = palette.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
                Box(
                    modifier =
                        Modifier.padding(start = 18.dp, top = 4.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(palette.surface.copy(alpha = 0.78f))
                )
            }
        }
    }
}
