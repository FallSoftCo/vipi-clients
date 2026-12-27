package co.fallsoft.vipi.horizon

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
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
    val broadcastSnippetsBySender: Map<String, String> = emptyMap(),
    val focusedPeerId: String? = null,
    val showInSpaceBroadcastStrip: Boolean = true,
    val heldAlertCount: Int = 0,
    val commuteDelayMinutes: Int = 0,
    val parcelSession: HorizonParcelSessionState = HorizonParcelSessionState(),
    val placeId: String = HorizonFlattenedWorldPainter.DEFAULT_PLACE_ID,
    val peerPlaceIds: List<String> = emptyList(),
    val timezoneStops: List<HorizonTimezoneStop> = emptyList(),
    val forcePlaceScene: Boolean = false,
    val selfActiveBuildingId: String? = null,
    val selfMirrorIdentity: MirrorIdentityDescriptor? = null,
    val peerBuildingIds: Map<String, String> = emptyMap(),
    val peerPlaceByPeerId: Map<String, String> = emptyMap(),
    val forceStudioPlaceScene: Boolean = false,
    val panOffsetPt: Float = 0f,
    val sessionSeed: Long = 0L,
    val fixedHeightPt: Float? = null,
    val enableWrapAroundPan: Boolean = true,
)

/** User interaction callbacks emitted by the Floor `+0.5` Living Horizon canvas. */
data class LivingHorizonActions(
    val onRoutineAdjusted: (HorizonRoutineDragAdjustment) -> Unit = {},
    val onPeerOrbTapped: (String) -> Unit = {},
    val onBroadcastClusterTapped: () -> Unit = {},
    val onBroadcastSenderTapped: ((String) -> Unit)? = null,
    val onHeldAlertsPebbleTapped: () -> Unit = {},
    val onWayfinderShimmerTapped: () -> Unit = {},
    val onToggleHorizonStage: () -> Unit = {},
    val onCanvasTapped: (() -> Unit)? = null,
    val parcelActions: HorizonParcelActions = HorizonParcelActions(),
)

/**
 * Floor `+0.5` Continuous 1:1 Scroll-to-Fill 2D Watercolor Living Horizon Canvas (also mounted
 * full-screen behind Floor `+1` Broadcasts bottom-toolbar dock).
 */
@Composable
private fun rememberForegroundBuildingPlan(
    state: LivingHorizonUiState,
    layout: HorizonSceneLayout,
    placeViewport: HorizonPlaceSceneViewport,
    distinctPlaces: List<String>,
    activeStudioScene: Boolean,
    effectivePanPt: Float,
): HorizonForegroundBuildingPlan =
    remember(state, layout, placeViewport, distinctPlaces, activeStudioScene, effectivePanPt) {
        HorizonForegroundBuildingPainter.buildForegroundPlan(
            state = state,
            layout = layout,
            placeViewport = placeViewport,
            distinctPlaceIds = distinctPlaces,
            activeStudioScene = activeStudioScene,
            effectivePanOffsetPt = effectivePanPt,
        )
    }

/** Pure animation cadence policy eliminating sustained idle CPU burn in [LivingHorizonCanvas]. */
internal object LivingHorizonAnimationPolicy {
    fun shouldPauseAmbientPhase(
        isResumed: Boolean,
        reduceMotion: Boolean,
        isInteracting: Boolean,
        expandFraction: Float,
    ): Boolean {
        if (!isResumed || reduceMotion) return true
        return !isInteracting && expandFraction < 0.35f
    }
}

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
    val isResumed = rememberIsLifecycleResumed()
    var interactivePanPt by remember { mutableFloatStateOf(0f) }
    val pauseAmbient =
        LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
            isResumed = isResumed,
            reduceMotion = reduceMotion,
            isInteracting = interactivePanPt != 0f,
            expandFraction = smoothExpand,
        )
    val ripplePhase = rememberHorizonAmbientPhase(paused = pauseAmbient)
    val grainBrush = rememberHorizonPaperGrain(density.density, palette.ink, darkTheme)
    val effectivePanPt = state.panOffsetPt + interactivePanPt

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val widthPt = maxWidth.value.coerceAtLeast(160f)
        val activeParcelSummary =
            if (state.parcelSession.isMountedInHorizon) state.parcelSession.parcel?.toSummary()
            else null
        val rawLayout =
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
        val layout =
            remember(rawLayout, state.fixedHeightPt) {
                val fixed = state.fixedHeightPt
                if (fixed != null) rawLayout.copy(canvasHeightPt = fixed.coerceAtLeast(52f))
                else rawLayout
            }
        val distinctPlaces =
            remember(state.placeId, state.peerPlaceIds, state.peerPlaceByPeerId) {
                HorizonFlattenedWorldPainter.distinctNormalizedPlaceIds(
                    state.placeId,
                    state.peerPlaceIds + state.peerPlaceByPeerId.values,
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
        val hasSelfStudioPresence =
            !state.selfActiveBuildingId.isNullOrBlank() ||
                state.selfMirrorIdentity != null ||
                state.forceStudioPlaceScene
        val activeStudioScene =
            (!layout.isCalmEmptyDaySky || state.forcePlaceScene || hasSelfStudioPresence) &&
                (distinctPlaces.size >= 2 || resolvedPlaceScene != null || resolvedGeoBiome != null)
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
        val foregroundPlan =
            rememberForegroundBuildingPlan(
                state,
                layout,
                placeViewport,
                distinctPlaces,
                activeStudioScene,
                effectivePanPt,
            )
        val orderedDistinctPlaces =
            if (foregroundPlan.orderedPlaceIds.size >= 2) foregroundPlan.orderedPlaceIds
            else distinctPlaces
        val alignedPeerOrbs =
            remember(layout.peerOrbs, foregroundPlan) {
                HorizonForegroundBuildingPainter.alignPeerOrbs(layout.peerOrbs, foregroundPlan)
            }
        val effectiveTimezoneStops =
            remember(state.timezoneStops, orderedDistinctPlaces) {
                resolveEffectiveTimezoneStops(state.timezoneStops, orderedDistinctPlaces)
            }
        val skyShaderBrush =
            if (effectiveTimezoneStops.size >= 2) null
            else rememberWatercolorSkyShaderBrush(layout = layout, phase = ripplePhase)

        val skySummaryA11y =
            when {
                state.aloneTimeActive -> stringResource(R.string.horizon_sanctuary_a11y)
                layout.isCalmEmptyDaySky && !hasSelfStudioPresence && !state.forcePlaceScene ->
                    stringResource(R.string.horizon_canvas_calm_a11y)
                else -> stringResource(R.string.horizon_canvas_live_a11y, layout.peerOrbs.size)
            }
        val promenadeFootYPt = if (activeStudioScene) placeViewport.promenadeFootYPt else null
        val characterHeightPt = if (activeStudioScene) placeViewport.characterHeightPt else null
        val panGestureMod =
            if (state.enableWrapAroundPan && activeStudioScene) {
                Modifier.pointerInput(foregroundPlan.worldCircumferencePt) {
                    detectHorizontalDragGestures { change, dragAmountPx ->
                        change.consume()
                        val deltaPt = dragAmountPx / density.density.coerceAtLeast(1f)
                        interactivePanPt -= deltaPt
                    }
                }
            } else {
                Modifier
            }
        val tapGestureMod =
            if (actions.onCanvasTapped != null) {
                Modifier.pointerInput(actions.onCanvasTapped) {
                    detectTapGestures { actions.onCanvasTapped.invoke() }
                }
            } else {
                Modifier
            }

        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(layout.canvasHeightPt.dp)
                    .clipToBounds()
                    .then(tapGestureMod)
                    .then(panGestureMod)
                    .semantics { contentDescription = skySummaryA11y }
        ) {
            HorizonBackdropCanvas(
                state = state,
                layout = layout,
                model =
                    HorizonBackdropRenderModel(
                        activeStudioScene = activeStudioScene,
                        distinctPlaceIds = orderedDistinctPlaces,
                        resolvedPlaceScene = resolvedPlaceScene,
                        resolvedGeoBiome = resolvedGeoBiome,
                        placeViewport = placeViewport,
                        effectiveTimezoneStops = effectiveTimezoneStops,
                        grainBrush = grainBrush,
                        skyShaderBrush = skyShaderBrush,
                        ripplePhase = ripplePhase,
                        promenadeFootYPt = promenadeFootYPt,
                        characterHeightPt = characterHeightPt,
                        foregroundPlan = foregroundPlan,
                        alignedPeerOrbs = alignedPeerOrbs,
                        effectivePanOffsetPt = effectivePanPt,
                    ),
            )
            HorizonInteractiveOverlayLayer(
                state = state,
                actions = actions,
                layout = layout,
                alignedPeerOrbs = alignedPeerOrbs,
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
    val distinctPlaceIds: List<String>,
    val resolvedPlaceScene: HorizonPlaceScene?,
    val resolvedGeoBiome: HorizonResolvedPlaceBiome?,
    val placeViewport: HorizonPlaceSceneViewport,
    val effectiveTimezoneStops: List<HorizonTimezoneStop>,
    val grainBrush: ShaderBrush,
    val skyShaderBrush: ShaderBrush?,
    val ripplePhase: Float,
    val promenadeFootYPt: Float?,
    val characterHeightPt: Float?,
    val foregroundPlan: HorizonForegroundBuildingPlan,
    val alignedPeerOrbs: List<HorizonPeerOrbLayout>,
    val effectivePanOffsetPt: Float,
)

private fun resolveEffectiveTimezoneStops(
    explicitStops: List<HorizonTimezoneStop>,
    distinctPlaces: List<String>,
): List<HorizonTimezoneStop> {
    if (explicitStops.size >= 2) return explicitStops
    if (distinctPlaces.size < 2) return emptyList()
    val allPlaces = distinctPlaces.mapNotNull(HorizonFlattenedWorldPainter::resolveGeoBiomeFallback)
    if (allPlaces.size < 2) return emptyList()
    val first = allPlaces.first()
    return allPlaces.mapIndexed { idx, p ->
        HorizonTimezoneStop(
            xFrac = idx.toFloat() / allPlaces.size.toFloat(),
            utcOffsetMinutes = p.utcOffsetMinutes,
            cityLabel = p.name,
        )
    } + HorizonTimezoneStop(1f, first.utcOffsetMinutes, first.name)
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
            val pxPerPt = 1.dp.toPx()
            with(HorizonForegroundBuildingPainter) {
                drawCyclicTimezoneSkyColumns(
                    stops = model.effectiveTimezoneStops,
                    utcMinutes = anchorUtc,
                    worldCircumferencePx = model.foregroundPlan.worldCircumferencePt * pxPerPt,
                    panOffsetPx = model.effectivePanOffsetPt * pxPerPt,
                )
            }
        }
        drawPainterlySolarArcAndLamp(layout = layout, ripplePhase = model.ripplePhase)

        if (model.activeStudioScene) {
            val pxPerPt = 1.dp.toPx()
            if (model.distinctPlaceIds.size >= 2) {
                with(HorizonForegroundBuildingPainter) {
                    drawCyclicMultiPlacePanorama(
                        placeIds = model.distinctPlaceIds,
                        viewport = model.placeViewport,
                        pxPerPt = pxPerPt,
                        localMinuteOfDay = state.localMinuteOfDay,
                        expandFraction = layout.expandFraction,
                        skyWash = layout.skyWash,
                        aloneTimeActive = state.aloneTimeActive,
                        worldCircumferencePt = model.foregroundPlan.worldCircumferencePt,
                        panOffsetPt = model.effectivePanOffsetPt,
                    )
                }
            } else {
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
            }
            layout.wayfinderShimmer?.let {
                drawWayfinderShimmer(
                    it,
                    layout,
                    model.ripplePhase,
                    baseYPtOverride = model.placeViewport.promenadeFootYPt + 8f,
                )
            }
            with(HorizonForegroundBuildingPainter) {
                drawForegroundActiveBuildings(
                    plan = model.foregroundPlan,
                    skyWash = layout.skyWash,
                    aloneTimeActive = state.aloneTimeActive,
                )
            }
            if (model.foregroundPlan.placements.isNotEmpty()) {
                with(HorizonFlattenedWorldPainter) {
                    drawSolarAndSanctuaryGlaze(
                        localMinuteOfDay = state.localMinuteOfDay,
                        aloneTimeActive = state.aloneTimeActive,
                        skyWash = layout.skyWash,
                        alphaScale = 0.42f,
                    )
                }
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
        if (model.activeStudioScene && state.selfMirrorIdentity != null) {
            with(HorizonForegroundBuildingPainter) {
                drawSelfPromenadeCharacter(
                    identity = state.selfMirrorIdentity,
                    plan = model.foregroundPlan,
                    placeViewport = model.placeViewport,
                    layout = layout,
                    ripplePhase = model.ripplePhase,
                )
            }
        }
        model.alignedPeerOrbs.forEach { orb ->
            drawPromenadeFriendCharacter(
                orb = orb,
                layout = layout,
                ripplePhase = model.ripplePhase,
                footYPtOverride = model.promenadeFootYPt,
                characterHeightPtOverride = model.characterHeightPt,
                isFocused = state.focusedPeerId == orb.peerId,
            )
        }
    }
}

@Composable
private fun HorizonInteractiveOverlayLayer(
    state: LivingHorizonUiState,
    actions: LivingHorizonActions,
    layout: HorizonSceneLayout,
    alignedPeerOrbs: List<HorizonPeerOrbLayout>,
    palette: VipiPalette,
    ripplePhase: Float,
    reduceMotion: Boolean,
    promenadeFootYPt: Float?,
    characterHeightPt: Float?,
    avatarContent: (@Composable (HorizonPeerOrbLayout) -> Unit)?,
) {
    val density = LocalDensity.current
    HorizonInteractiveLampNode(layout = layout, onRoutineAdjusted = actions.onRoutineAdjusted)

    alignedPeerOrbs.forEach { orb ->
        HorizonPromenadeFriendHitNode(
            orb = orb,
            layout = layout,
            palette = palette,
            ripplePhase = ripplePhase,
            footYPtOverride = promenadeFootYPt,
            characterHeightPtOverride = characterHeightPt,
            isFocused = state.focusedPeerId == orb.peerId,
            onTap = { actions.onPeerOrbTapped(orb.peerId) },
            avatarContent = avatarContent,
        )
    }

    if (
        state.showInSpaceBroadcastStrip &&
            state.broadcastItems.isNotEmpty() &&
            layout.expandFraction >= 0.18f
    ) {
        HorizonSpatialBroadcastStrip(
            items = state.broadcastItems,
            snippetsBySender = state.broadcastSnippetsBySender,
            layout = layout,
            palette = palette,
            onItemTap = { senderId ->
                val handler = actions.onBroadcastSenderTapped
                if (handler != null) handler(senderId) else actions.onBroadcastClusterTapped()
            },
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
private fun rememberIsLifecycleResumed(): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var isResumed by
        remember(lifecycle) {
            mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            isResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return isResumed
}

@Composable
private fun rememberHorizonAmbientPhase(paused: Boolean): Float {
    if (paused) return 0.35f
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
