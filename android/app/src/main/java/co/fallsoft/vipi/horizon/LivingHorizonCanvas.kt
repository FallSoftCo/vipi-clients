package co.fallsoft.vipi.horizon

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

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
    val onPanOffsetChanged: ((Float) -> Unit)? = null,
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
    /** Smooth post-gesture / floor-entry breathing window before pausing cleanly to `0 FPS`. */
    const val SETTLE_WINDOW_MS: Long = 2_800L

    fun shouldRunSettleWindow(
        isResumed: Boolean,
        reduceMotion: Boolean,
        forcePauseAmbient: Boolean,
    ): Boolean = isResumed && !reduceMotion && !forcePauseAmbient

    fun shouldPauseAmbientPhase(
        isResumed: Boolean,
        reduceMotion: Boolean,
        isInteracting: Boolean,
        inSettleWindow: Boolean,
    ): Boolean {
        if (!isResumed || reduceMotion) return true
        return !isInteracting && !inSettleWindow
    }
}

@Composable
private fun rememberHorizonInSettleWindow(
    isResumed: Boolean,
    reduceMotion: Boolean,
    forcePauseAmbient: Boolean,
    isInteracting: Boolean,
    wakeSeq: Int,
    state: LivingHorizonUiState,
    smoothExpand: Float,
): Boolean {
    var inSettleWindow by remember { mutableStateOf(true) }
    LaunchedEffect(
        isResumed,
        reduceMotion,
        forcePauseAmbient,
        isInteracting,
        wakeSeq,
        state.placeId,
        state.peerPlaceIds,
        state.peers,
        state.localMinuteOfDay / 2,
        state.aloneTimeActive,
        (smoothExpand * 20f).roundToInt(),
    ) {
        if (
            !LivingHorizonAnimationPolicy.shouldRunSettleWindow(
                isResumed = isResumed,
                reduceMotion = reduceMotion,
                forcePauseAmbient = forcePauseAmbient,
            )
        ) {
            inSettleWindow = false
            return@LaunchedEffect
        }
        inSettleWindow = true
        if (isInteracting) return@LaunchedEffect
        delay(LivingHorizonAnimationPolicy.SETTLE_WINDOW_MS)
        inSettleWindow = false
    }
    return inSettleWindow
}

private fun Modifier.horizonPassiveTouchWake(onWake: () -> Unit): Modifier =
    this.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.any { it.changedToDownIgnoreConsumed() }) onWake()
            }
        }
    }

@Composable
private fun rememberHorizonSceneLayout(
    state: LivingHorizonUiState,
    widthPt: Float,
    smoothExpand: Float,
    isRtl: Boolean,
    darkTheme: Boolean,
    reduceMotion: Boolean,
    boundedMaxHeightPt: Float?,
): HorizonSceneLayout {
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
    return remember(rawLayout, state.fixedHeightPt, boundedMaxHeightPt) {
        val fixed = state.fixedHeightPt
        val targetH =
            when {
                fixed != null -> fixed.coerceAtLeast(52f)
                boundedMaxHeightPt != null -> minOf(rawLayout.canvasHeightPt, boundedMaxHeightPt)
                else -> rawLayout.canvasHeightPt
            }
        if (targetH != rawLayout.canvasHeightPt) rawLayout.copy(canvasHeightPt = targetH)
        else rawLayout
    }
}

@Composable
fun LivingHorizonCanvas(
    state: LivingHorizonUiState,
    actions: LivingHorizonActions,
    modifier: Modifier = Modifier,
    reduceMotionOverride: Boolean? = null,
    forcePauseAmbient: Boolean = false,
    avatarContent: (@Composable (HorizonPeerOrbLayout) -> Unit)? = null,
) {
    val palette = vipiPalette()
    val darkTheme = palette.canvas.luminance() < 0.5f
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val systemMotion = rememberVipiMotionEnabled()
    val reduceMotion = reduceMotionOverride ?: !systemMotion
    val density = LocalDensity.current

    // Drive drag-driven expandFraction directly without an extra 16ms tween wrapper.
    val smoothExpand = state.expandFraction.coerceIn(0f, 1f)
    val isResumed = rememberIsLifecycleResumed()
    val isActiveFloor = co.fallsoft.vipi.ui.LocalIsActiveSpatialFloor.current
    val effectiveForcePause = forcePauseAmbient || !isActiveFloor
    var interactivePanPt by remember { mutableFloatStateOf(0f) }
    var isActivelyPanning by remember { mutableStateOf(false) }
    var wakeSeq by remember { mutableIntStateOf(0) }
    val isInteracting = isActivelyPanning
    val inSettleWindow =
        rememberHorizonInSettleWindow(
            isResumed = isResumed,
            reduceMotion = reduceMotion,
            forcePauseAmbient = effectiveForcePause,
            isInteracting = isInteracting,
            wakeSeq = wakeSeq,
            state = state,
            smoothExpand = smoothExpand,
        )
    val pauseAmbient =
        effectiveForcePause ||
            LivingHorizonAnimationPolicy.shouldPauseAmbientPhase(
                isResumed = isResumed,
                reduceMotion = reduceMotion,
                isInteracting = isInteracting,
                inSettleWindow = inSettleWindow,
            )
    val ripplePhaseState = rememberHorizonAmbientPhaseState(paused = pauseAmbient)
    val ripplePhaseProvider = remember(ripplePhaseState) { { ripplePhaseState.value } }
    val grainBrush = rememberHorizonPaperGrain(density.density, palette.ink, darkTheme)
    val effectivePanPt = state.panOffsetPt + interactivePanPt

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val widthPt = maxWidth.value.coerceAtLeast(160f)
        val boundedMaxHeightPt =
            if (constraints.hasBoundedHeight && maxHeight.value.isFinite()) {
                maxHeight.value.coerceAtLeast(52f)
            } else {
                null
            }
        val layout =
            rememberHorizonSceneLayout(
                state = state,
                widthPt = widthPt,
                smoothExpand = smoothExpand,
                isRtl = isRtl,
                darkTheme = darkTheme,
                reduceMotion = reduceMotion,
                boundedMaxHeightPt = boundedMaxHeightPt,
            )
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
        val needsDynamicSkyShader =
            effectiveTimezoneStops.size < 2 && !(activeStudioScene && resolvedPlaceScene != null)
        val skyShaderHandle =
            if (needsDynamicSkyShader) rememberWatercolorSkyShaderHandle(layout = layout) else null

        val skySummaryA11y =
            when {
                state.aloneTimeActive -> stringResource(R.string.horizon_sanctuary_a11y)
                layout.isCalmEmptyDaySky && !hasSelfStudioPresence && !state.forcePlaceScene ->
                    stringResource(R.string.horizon_canvas_calm_a11y)
                else ->
                    pluralStringResource(
                        R.plurals.horizon_canvas_live_a11y,
                        layout.peerOrbs.size,
                        layout.peerOrbs.size,
                    )
            }
        val promenadeFootYPt = if (activeStudioScene) placeViewport.promenadeFootYPt else null
        val characterHeightPt = if (activeStudioScene) placeViewport.characterHeightPt else null
        LaunchedEffect(state.enableWrapAroundPan, activeStudioScene) {
            if (!state.enableWrapAroundPan || !activeStudioScene) isActivelyPanning = false
        }
        val panGestureMod =
            rememberHorizonPanGestureModifier(
                enabled = state.enableWrapAroundPan && activeStudioScene,
                worldCircumferencePt = foregroundPlan.worldCircumferencePt,
                density = density.density.coerceAtLeast(1f),
                panOffsetPt = state.panOffsetPt,
                interactivePanPtProvider = { interactivePanPt },
                onInteractivePanDelta = { deltaPt -> interactivePanPt -= deltaPt },
                onResetInteractivePan = { interactivePanPt = 0f },
                onPanActiveChanged = { isActivelyPanning = it },
                onWake = { wakeSeq++ },
                onPanOffsetChanged = actions.onPanOffsetChanged,
            )
        val tapGestureMod =
            if (actions.onCanvasTapped != null) {
                Modifier.pointerInput(actions.onCanvasTapped) {
                    detectTapGestures {
                        wakeSeq++
                        actions.onCanvasTapped.invoke()
                    }
                }
            } else {
                Modifier
            }
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .height(layout.canvasHeightPt.dp)
                    .clipToBounds()
                    .horizonPassiveTouchWake { wakeSeq++ }
                    .then(tapGestureMod)
                    .then(panGestureMod)
                    .semantics { contentDescription = skySummaryA11y }
        ) {
            HorizonBackdropCanvas(
                state = state,
                layout = layout,
                darkTheme = darkTheme,
                model =
                    HorizonBackdropRenderModel(
                        activeStudioScene = activeStudioScene,
                        distinctPlaceIds = orderedDistinctPlaces,
                        resolvedPlaceScene = resolvedPlaceScene,
                        resolvedGeoBiome = resolvedGeoBiome,
                        placeViewport = placeViewport,
                        effectiveTimezoneStops = effectiveTimezoneStops,
                        grainBrush = grainBrush,
                        skyShaderHandle = skyShaderHandle,
                        ripplePhaseProvider = ripplePhaseProvider,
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
                ripplePhaseProvider = ripplePhaseProvider,
                reduceMotion = reduceMotion,
                promenadeFootYPt = promenadeFootYPt,
                characterHeightPt = characterHeightPt,
                avatarContent = avatarContent,
            )
        }
    }
}

@Composable
private fun rememberHorizonPanGestureModifier(
    enabled: Boolean,
    worldCircumferencePt: Float,
    density: Float,
    panOffsetPt: Float,
    interactivePanPtProvider: () -> Float,
    onInteractivePanDelta: (Float) -> Unit,
    onResetInteractivePan: () -> Unit,
    onPanActiveChanged: (Boolean) -> Unit,
    onWake: () -> Unit,
    onPanOffsetChanged: ((Float) -> Unit)?,
): Modifier {
    val currentPanOffsetPt by rememberUpdatedState(panOffsetPt)
    val currentOnPanOffsetChanged by rememberUpdatedState(onPanOffsetChanged)
    val currentReadInteractive by rememberUpdatedState(interactivePanPtProvider)
    val currentOnDelta by rememberUpdatedState(onInteractivePanDelta)
    val currentOnReset by rememberUpdatedState(onResetInteractivePan)
    val currentOnActive by rememberUpdatedState(onPanActiveChanged)
    val currentOnWake by rememberUpdatedState(onWake)
    if (!enabled) return Modifier
    return Modifier.pointerInput(worldCircumferencePt, density) {
        val commitPan = {
            val callback = currentOnPanOffsetChanged
            val delta = currentReadInteractive()
            if (callback != null && delta != 0f) {
                val nextPan = currentPanOffsetPt + delta
                currentOnReset()
                callback(nextPan)
            }
        }
        detectHorizontalDragGestures(
            onDragStart = {
                currentOnActive(true)
                currentOnWake()
            },
            onDragEnd = {
                currentOnActive(false)
                commitPan()
            },
            onDragCancel = {
                currentOnActive(false)
                commitPan()
            },
            onHorizontalDrag = { change, dragAmountPx ->
                change.consume()
                currentOnDelta(dragAmountPx / density)
            },
        )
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
    val skyShaderHandle: WatercolorSkyShaderHandle?,
    val ripplePhaseProvider: () -> Float,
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
    darkTheme: Boolean,
    model: HorizonBackdropRenderModel,
) {
    val staticLayer = rememberGraphicsLayer()
    val cachedKeyHolder = remember { arrayOfNulls<HorizonBackdropCacheKey>(1) }
    val pxPerPt = with(LocalDensity.current) { 1.dp.toPx() }
    val fgBuildingIds =
        remember(model.foregroundPlan.placements) {
            model.foregroundPlan.placements.map { it.buildingId }
        }
    val hasDynamicSkyShader =
        model.skyShaderHandle != null &&
            model.effectiveTimezoneStops.size < 2 &&
            !(model.activeStudioScene && model.resolvedPlaceScene != null)

    Box(
        modifier =
            Modifier.fillMaxSize().drawWithCache {
                val isMultiPlace = model.distinctPlaceIds.size >= 2
                val circPx =
                    (model.foregroundPlan.worldCircumferencePt * pxPerPt).coerceAtLeast(
                        size.width.coerceAtLeast(1f)
                    )
                val cacheKey =
                    HorizonBackdropCacheKey.from(
                        HorizonBackdropCacheInput(
                            widthPx = size.width,
                            heightPx = size.height,
                            localMinuteOfDay = state.localMinuteOfDay,
                            placeIds = model.distinctPlaceIds,
                            selfBuildingId = state.selfActiveBuildingId,
                            peerBuildingIds = state.peerBuildingIds,
                            foregroundBuildingIds =
                                if (isMultiPlace) fgBuildingIds else emptyList(),
                            expandFraction = layout.expandFraction,
                            darkTheme = darkTheme,
                            aloneTimeActive = state.aloneTimeActive,
                            panOffsetPx =
                                if (isMultiPlace) model.effectivePanOffsetPt * pxPerPt else 0f,
                            activeStudioScene = model.activeStudioScene,
                            activeRitualWindow = state.activeRitualWindow,
                            hasTimezoneStops = model.effectiveTimezoneStops.size >= 2,
                            worldCircumferencePx = if (isMultiPlace) circPx else 0f,
                            timezoneStopsSignature =
                                HorizonBackdropCacheKey.timezoneSignature(
                                    model.effectiveTimezoneStops
                                ),
                        )
                    )
                val usePanorama = cacheKey.isPanoramicStrip
                if (cachedKeyHolder[0] != cacheKey) {
                    val recordSize =
                        if (usePanorama) IntSize(cacheKey.stripWidthPx, cacheKey.stripHeightPx)
                        else
                            IntSize(
                                size.width.roundToInt().coerceAtLeast(1),
                                size.height.roundToInt().coerceAtLeast(1),
                            )
                    staticLayer.record(size = recordSize) {
                        drawHorizonStaticBackdrop(
                            state = state,
                            layout = layout,
                            model = model,
                            cacheKey = cacheKey,
                            isMultiPlace = isMultiPlace,
                            usePanorama = usePanorama,
                            hasDynamicSkyShader = hasDynamicSkyShader,
                            pxPerPt = pxPerPt,
                            circPx = circPx,
                        )
                    }
                    cachedKeyHolder[0] = cacheKey
                }
                onDrawBehind {
                    val ripplePhase = model.ripplePhaseProvider()
                    if (hasDynamicSkyShader) {
                        val updatedBrush = model.skyShaderHandle.updatePhase(ripplePhase)
                        drawRect(brush = updatedBrush)
                    }
                    if (usePanorama) {
                        drawWrappedPanoramaStrip(
                            layer = staticLayer,
                            cacheKey = cacheKey,
                            circPx = circPx,
                            panOffsetPx = model.effectivePanOffsetPt * pxPerPt,
                        )
                    } else {
                        drawLayer(staticLayer)
                    }
                    drawWatercolorStarsAndCloudsOverlay(
                        layout = layout,
                        ripplePhase = ripplePhase,
                    )
                    if (model.activeStudioScene && (!isMultiPlace || usePanorama)) {
                        drawForegroundBuildingsWithGlaze(state, layout, model)
                    }
                    drawPainterlySolarArcAndLamp(layout = layout, ripplePhase = ripplePhase)
                    layout.wayfinderShimmer?.let {
                        drawWayfinderShimmer(
                            it,
                            layout,
                            ripplePhase,
                            baseYPtOverride =
                                if (model.activeStudioScene) {
                                    model.placeViewport.promenadeFootYPt + 8f
                                } else {
                                    null
                                },
                        )
                    }
                    if (model.activeStudioScene && state.selfMirrorIdentity != null) {
                        with(HorizonForegroundBuildingPainter) {
                            drawSelfPromenadeCharacter(
                                identity = state.selfMirrorIdentity,
                                plan = model.foregroundPlan,
                                placeViewport = model.placeViewport,
                                layout = layout,
                                ripplePhase = ripplePhase,
                            )
                        }
                    }
                    model.alignedPeerOrbs.forEach { orb ->
                        drawPromenadeFriendCharacter(
                            orb = orb,
                            layout = layout,
                            ripplePhase = ripplePhase,
                            footYPtOverride = model.promenadeFootYPt,
                            characterHeightPtOverride = model.characterHeightPt,
                            isFocused = state.focusedPeerId == orb.peerId,
                        )
                    }
                }
            }
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWrappedPanoramaStrip(
    layer: androidx.compose.ui.graphics.layer.GraphicsLayer,
    cacheKey: HorizonBackdropCacheKey,
    circPx: Float,
    panOffsetPx: Float,
) {
    val wrappedPanPx = HorizonForegroundBuildingPlanner.positiveMod(panOffsetPx, circPx)
    val scaleX = circPx / cacheKey.stripWidthPx.toFloat()
    val scaleY = size.height / cacheKey.stripHeightPx.toFloat()
    var drawX = -wrappedPanPx
    while (drawX < size.width) {
        withTransform({
            translate(left = drawX, top = 0f)
            if (scaleX != 1f || scaleY != 1f) {
                scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
            }
        }) {
            drawLayer(layer)
        }
        drawX += circPx
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHorizonStaticBackdrop(
    state: LivingHorizonUiState,
    layout: HorizonSceneLayout,
    model: HorizonBackdropRenderModel,
    cacheKey: HorizonBackdropCacheKey,
    isMultiPlace: Boolean,
    usePanorama: Boolean,
    hasDynamicSkyShader: Boolean,
    pxPerPt: Float,
    circPx: Float,
) {
    val metrics =
        HorizonArchitectureCatalog.promenadeMetrics(layout.canvasHeightPt, layout.expandFraction)
    val atmo =
        HorizonArchitectureCatalog.atmosphereFor(
            layout.skyWash.phase,
            isNightWash(layout.skyWash),
            layout.skyWash.isSanctuaryDesaturated,
        )
    val stripScaleX =
        if (usePanorama) HorizonBackdropCacheKey.panoramaScaleX(circPx, cacheKey.stripWidthPx)
        else 1f
    val logicalWidthPx = if (usePanorama) circPx else size.width
    val drawWorldContent: DrawScope.() -> Unit = {
        if (model.effectiveTimezoneStops.size >= 2) {
            val anchorUtc =
                model.effectiveTimezoneStops.first().let {
                    state.localMinuteOfDay - it.utcOffsetMinutes
                }
            with(HorizonForegroundBuildingPainter) {
                drawCyclicTimezoneSkyColumns(
                    stops = model.effectiveTimezoneStops,
                    utcMinutes = anchorUtc,
                    worldCircumferencePx =
                        if (usePanorama) circPx
                        else model.foregroundPlan.worldCircumferencePt * pxPerPt,
                    panOffsetPx = if (usePanorama) 0f else model.effectivePanOffsetPt * pxPerPt,
                    logicalWidthPx = logicalWidthPx,
                )
            }
        } else if (!hasDynamicSkyShader) {
            drawWatercolorAtmosphereAndHillsStatic(
                layout = layout,
                grainBrush = model.grainBrush,
                skyShaderBrush = null,
                includeProceduralHills = !model.activeStudioScene,
                includePaperGrain = !model.activeStudioScene,
                logicalWidthPx = logicalWidthPx,
            )
        } else if (!model.activeStudioScene) {
            drawWatercolorAtmosphereAndHillsStatic(
                layout = layout,
                grainBrush = model.grainBrush,
                skyShaderBrush = null,
                includeProceduralHills = true,
                includePaperGrain = true,
                skipSkyBaseWash = true,
                logicalWidthPx = logicalWidthPx,
            )
        }
        if (model.activeStudioScene) {
            if (isMultiPlace) {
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
                        panOffsetPt = if (usePanorama) 0f else model.effectivePanOffsetPt,
                        isPanoramicStrip = usePanorama,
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
            if (isMultiPlace && !usePanorama) {
                drawForegroundBuildingsWithGlaze(state, layout, model)
            }
        } else {
            drawHorizonLegacyBackdrop(layout = layout, metrics = metrics, atmo = atmo)
        }
    }
    if (stripScaleX != 1f) {
        withTransform({ scale(scaleX = stripScaleX, scaleY = 1f, pivot = Offset.Zero) }) {
            drawWorldContent()
        }
    } else {
        drawWorldContent()
    }
    if (model.activeStudioScene) {
        drawRect(brush = model.grainBrush)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHorizonLegacyBackdrop(
    layout: HorizonSceneLayout,
    metrics: PromenadeHorizonMetrics,
    atmo: HorizonAtmosphereSpec,
) {
    drawMidgroundStreetInfillAndHedge(layout = layout)
    layout.structures.forEach { st ->
        val promenadeSt =
            st.copy(
                baselineYPt = metrics.groundYPt,
                widthPt = st.widthPt * metrics.buildingScaleMultiplier,
                heightPt = st.heightPt * metrics.buildingScaleMultiplier,
            )
        drawIllustratedStructure(promenadeSt, layout.skyWash, 0.35f, true)
    }
    drawStreetLampsAndFestoonStrings(layout = layout)
    drawCobblestoneAndGardenApron(
        layout = layout,
        metrics = metrics,
        atmo = atmo,
        ripplePhase = 0.35f,
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawForegroundBuildingsWithGlaze(
    state: LivingHorizonUiState,
    layout: HorizonSceneLayout,
    model: HorizonBackdropRenderModel,
) {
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
}

@Composable
private fun HorizonInteractiveOverlayLayer(
    state: LivingHorizonUiState,
    actions: LivingHorizonActions,
    layout: HorizonSceneLayout,
    alignedPeerOrbs: List<HorizonPeerOrbLayout>,
    palette: VipiPalette,
    ripplePhaseProvider: () -> Float,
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
            ripplePhaseProvider = ripplePhaseProvider,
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
                Modifier.absoluteOffset {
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
private fun rememberHorizonAmbientPhaseState(paused: Boolean): State<Float> {
    val phase = remember { Animatable(0.35f) }
    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        while (isActive) {
            val remainingMs =
                ((1f - phase.value).coerceIn(0f, 1f) * 3600f).roundToInt().coerceAtLeast(16)
            phase.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = remainingMs, easing = LinearEasing),
            )
            phase.snapTo(0f)
        }
    }
    return phase.asState()
}

private data class HorizonPaperGrainKey(
    val densityMilli: Int,
    val inkArgb: Int,
    val darkTheme: Boolean,
)

private object HorizonPaperGrainCache {
    private const val MAX_ENTRIES = 4
    private val entries =
        LinkedHashMap<HorizonPaperGrainKey, ShaderBrush>(MAX_ENTRIES + 1, 0.75f, true)

    @Synchronized
    fun getOrCreate(
        densityScale: Float,
        ink: Color,
        darkTheme: Boolean,
    ): ShaderBrush {
        val safeDensity = if (densityScale.isFinite() && densityScale > 0f) densityScale else 1f
        val key =
            HorizonPaperGrainKey(
                densityMilli = (safeDensity * 1000f).roundToInt(),
                inkArgb = ink.toArgb(),
                darkTheme = darkTheme,
            )
        entries[key]?.let {
            return it
        }
        val stepPx = 7f * safeDensity
        val side = ceil(17f * stepPx).toInt().coerceAtLeast(17)
        val cell = side / 17f
        val image = ImageBitmap(side, side)
        val canvas = androidx.compose.ui.graphics.Canvas(image)
        val warmPaint =
            Paint().apply { color = ink.copy(alpha = if (darkTheme) 0.032f else 0.038f) }
        val lightPaint =
            Paint().apply { color = Color.White.copy(alpha = if (darkTheme) 0.018f else 0.055f) }
        val dotRadius = (0.34f * safeDensity).coerceAtLeast(0.65f)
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
        val brush = ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
        entries[key] = brush
        if (entries.size > MAX_ENTRIES) {
            val eldest = entries.entries.iterator()
            if (eldest.hasNext()) {
                eldest.next()
                eldest.remove()
            }
        }
        return brush
    }
}

@Composable
fun rememberHorizonPaperGrain(
    densityScale: Float,
    ink: Color,
    darkTheme: Boolean,
): ShaderBrush =
    remember(densityScale, ink, darkTheme) {
        HorizonPaperGrainCache.getOrCreate(densityScale, ink, darkTheme)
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
            Modifier.absoluteOffset {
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
