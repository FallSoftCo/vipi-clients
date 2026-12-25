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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
        val skyShaderBrush = rememberWatercolorSkyShaderBrush(layout = layout, phase = ripplePhase)

        val skySummaryA11y =
            when {
                state.aloneTimeActive -> stringResource(R.string.horizon_sanctuary_a11y)
                layout.isCalmEmptyDaySky -> stringResource(R.string.horizon_canvas_calm_a11y)
                else -> stringResource(R.string.horizon_canvas_live_a11y, layout.peerOrbs.size)
            }

        Box(
            modifier =
                Modifier.fillMaxWidth().height(layout.canvasHeightPt.dp).clipToBounds().semantics {
                    contentDescription = skySummaryA11y
                }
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
                    grainBrush = grainBrush,
                    skyShaderBrush = skyShaderBrush,
                    ripplePhase = ripplePhase,
                )
                drawPainterlySolarArcAndLamp(layout = layout, ripplePhase = ripplePhase)
                drawMidgroundStreetInfillAndHedge(layout = layout)
                layout.wayfinderShimmer?.let { drawWayfinderShimmer(it, layout, ripplePhase) }
                // Seat every occupied structure flush along the dense ground-level promenade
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
                        ripplePhase,
                        layout.reduceMotion,
                    )
                }
                drawStreetLampsAndFestoonStrings(layout = layout)
                drawCobblestoneAndGardenApron(
                    layout = layout,
                    metrics = metrics,
                    atmo = atmo,
                    ripplePhase = ripplePhase,
                )
                // Strolling animal friends walking back and forth right ON the cobblestone horizon
                layout.peerOrbs.forEach { orb ->
                    drawPromenadeFriendCharacter(orb, layout, ripplePhase)
                }
            }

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
                                        (parcelBox.centerXPt - parcelBox.widthPt * 0.5f)
                                            .dp
                                            .roundToPx()
                                    },
                                    with(density) {
                                        (parcelBox.centerYPt - parcelBox.heightPt * 0.5f)
                                            .dp
                                            .roundToPx()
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
    val hitW = (metrics.characterHeightPt * 0.85f).coerceAtLeast(44f)
    val hitH = (metrics.characterHeightPt + 18f).coerceAtLeast(44f)
    val centerX = orb.centerXPt + pose.xOffsetPt
    val topY = metrics.groundYPt + pose.bobYPt - metrics.characterHeightPt - 4f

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
            Box(modifier = Modifier.padding(bottom = 14.dp).size(metrics.characterHeightPt.dp)) {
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
                    modifier =
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(palette.surface.copy(alpha = 0.78f))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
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

/** Stacked frosted-paper thought-bubble cluster kept for backward-compat visual primitives. */
@Composable
private fun HorizonBroadcastClusterNode(
    cluster: HorizonBroadcastClusterLayout,
    palette: VipiPalette,
    onTap: () -> Unit,
) {
    val density = LocalDensity.current
    val clusterA11y = stringResource(R.string.horizon_broadcast_cluster_a11y, cluster.totalCount)
    val badgeSize = (cluster.heightPt * 0.44f).coerceIn(18f, 24f).dp

    Box(
        modifier =
            Modifier.offset {
                    IntOffset(
                        with(density) {
                            (cluster.centerXPt - cluster.widthPt * 0.5f).dp.roundToPx()
                        },
                        with(density) {
                            (cluster.centerYPt - cluster.heightPt * 0.5f).dp.roundToPx()
                        },
                    )
                }
                .size(cluster.widthPt.dp, (cluster.heightPt + 12f).dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = clusterA11y
                    role = Role.Button
                }
                .clickable(onClick = onTap)
    ) {
        // Back tilted paper note
        Box(
            modifier =
                Modifier.padding(top = 4.dp, end = 10.dp)
                    .size((cluster.widthPt - 18f).dp, (cluster.heightPt - 8f).dp)
                    .rotate(-5f)
                    .shadow(
                        3.dp,
                        RoundedCornerShape(12.dp),
                        ambientColor = palette.ink.copy(alpha = 0.14f),
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.surface.copy(alpha = 0.78f))
        )
        // Front frosted-paper note with subtle whisper preview lines
        Box(
            modifier =
                Modifier.padding(start = 6.dp, top = 0.dp, end = 12.dp)
                    .size((cluster.widthPt - 18f).dp, (cluster.heightPt - 6f).dp)
                    .rotate(1.5f)
                    .shadow(
                        6.dp,
                        RoundedCornerShape(12.dp),
                        ambientColor = palette.ink.copy(alpha = 0.18f),
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFFFFFCF6L).copy(alpha = 0.96f),
                                palette.surface.copy(alpha = 0.92f),
                            )
                        )
                    )
                    .padding(horizontal = 10.dp, vertical = 9.dp)
        ) {
            Box(
                modifier =
                    Modifier.fillMaxWidth(0.72f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.ink.copy(alpha = 0.18f))
            )
            Box(
                modifier =
                    Modifier.padding(top = 10.dp)
                        .fillMaxWidth(0.56f)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.ink.copy(alpha = 0.11f))
            )
        }
        // Trailing thought-bubble dots beneath
        Box(
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .offset(x = (-10).dp, y = (-3).dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(palette.surface.copy(alpha = 0.92f))
        )
        Box(
            modifier =
                Modifier.align(Alignment.BottomCenter)
                    .offset(x = (-17).dp, y = 0.dp)
                    .size(4.dp)
                    .clip(CircleShape)
                    .background(palette.surface.copy(alpha = 0.80f))
        )
        // Overlapping mini avatar circles peeking along the trailing edge
        cluster.previewMonograms.take(3).forEachIndexed { idx, mono ->
            val slot = cluster.previewAvatarSlots.getOrElse(idx) { 0 }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .offset(x = (-2).dp, y = (idx * 14).dp)
                        .size(badgeSize)
                        .shadow(2.dp, CircleShape, ambientColor = palette.ink.copy(alpha = 0.16f))
                        .clip(CircleShape)
                        .background(palette.avatars[slot.mod(palette.avatars.size)])
                        .border(1.4.dp, palette.surface, CircleShape),
            ) {
                Text(
                    text = mono,
                    color = palette.avatarInk,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Tactile folded cream-paper envelope pebble with soft shadow and warm wax seal. */
@Composable
private fun HorizonHeldPebbleNode(
    pebble: HorizonEnvelopePebbleLayout,
    palette: VipiPalette,
    onTap: () -> Unit,
) {
    val density = LocalDensity.current
    val pebbleA11y = stringResource(R.string.horizon_held_pebble_a11y, pebble.heldCount)
    val hitW = pebble.widthPt.coerceAtLeast(48f)
    val hitH = pebble.heightPt.coerceAtLeast(44f)

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.offset {
                    IntOffset(
                        with(density) { (pebble.centerXPt - hitW * 0.5f).dp.roundToPx() },
                        with(density) { (pebble.centerYPt - hitH * 0.5f).dp.roundToPx() },
                    )
                }
                .size(hitW.dp, hitH.dp)
                .semantics {
                    contentDescription = pebbleA11y
                    role = Role.Button
                }
                .clickable(onClick = onTap),
    ) {
        Canvas(modifier = Modifier.size(pebble.widthPt.dp, pebble.heightPt.dp).rotate(-6f)) {
            val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            // Soft grounded shadow
            drawOval(
                color = palette.ink.copy(alpha = 0.14f),
                topLeft = Offset(size.width * 0.08f, size.height * 0.80f),
                size = Size(size.width * 0.84f, size.height * 0.28f),
            )
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFFFFFBF4L), palette.surface)),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = palette.ink.copy(alpha = 0.28f),
                cornerRadius = radius,
                style = Stroke(width = 1.1.dp.toPx()),
            )
            val flap =
                Path().apply {
                    moveTo(size.width * 0.12f, size.height * 0.20f)
                    lineTo(size.width * 0.50f, size.height * 0.56f)
                    lineTo(size.width * 0.88f, size.height * 0.20f)
                }
            drawPath(
                path = flap,
                color = palette.ink.copy(alpha = 0.36f),
                style =
                    Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            // Warm Guava/brass wax seal dot
            drawCircle(
                color = palette.action,
                radius = 4.2.dp.toPx(),
                center = Offset(size.width * 0.50f, size.height * 0.56f),
            )
            drawCircle(
                color = Color(0xFFFFE5A3L).copy(alpha = 0.72f),
                radius = 1.6.dp.toPx(),
                center = Offset(size.width * 0.48f, size.height * 0.53f),
            )
        }
    }
}

@Composable
private fun HorizonWayfinderTouchTarget(
    shimmer: HorizonWayfinderShimmerLayout,
    onTap: () -> Unit,
) {
    val density = LocalDensity.current
    val leftPt = minOf(shimmer.startXPt, shimmer.endXPt)
    val widthPt = kotlin.math.abs(shimmer.endXPt - shimmer.startXPt).coerceAtLeast(56f)
    val a11y = stringResource(R.string.horizon_wayfinder_shimmer_a11y, shimmer.delayMinutes)

    Box(
        modifier =
            Modifier.offset {
                    IntOffset(
                        with(density) { leftPt.dp.roundToPx() },
                        with(density) { (shimmer.baselineYPt - 22f).dp.roundToPx() },
                    )
                }
                .size(widthPt.dp, 44.dp)
                .semantics {
                    contentDescription = a11y
                    role = Role.Button
                }
                .clickable(onClick = onTap)
    )
}

@Composable
private fun localizedStructureName(id: HorizonStructureId): String =
    when (id) {
        HorizonStructureId.HOME -> stringResource(R.string.horizon_place_home)
        HorizonStructureId.OFFICE -> stringResource(R.string.horizon_place_office)
        HorizonStructureId.CAFE_BAKERY -> stringResource(R.string.horizon_place_cafe)
        HorizonStructureId.PARK -> stringResource(R.string.horizon_place_park)
        HorizonStructureId.LIBRARY -> stringResource(R.string.horizon_place_library)
        HorizonStructureId.GYM_POOL -> stringResource(R.string.horizon_place_gym)
        HorizonStructureId.TRAIN_SUBWAY -> stringResource(R.string.horizon_place_transit)
        HorizonStructureId.MARKET_BAZAAR -> stringResource(R.string.horizon_place_market)
        HorizonStructureId.AIRPORT -> stringResource(R.string.horizon_place_airport)
        HorizonStructureId.SLEEPING -> stringResource(R.string.horizon_place_sleeping)
    }

private fun DrawScope.drawWayfinderShimmer(
    shimmer: HorizonWayfinderShimmerLayout,
    layout: HorizonSceneLayout,
    ripplePhase: Float,
) {
    val metrics =
        HorizonArchitectureCatalog.promenadeMetrics(layout.canvasHeightPt, layout.expandFraction)
    val startX = shimmer.startXPt.dp.toPx()
    val endX = shimmer.endXPt.dp.toPx()
    val baseY = metrics.curbBottomYPt.dp.toPx()
    val midX = (startX + endX) * 0.5f
    val road =
        Path().apply {
            moveTo(startX, baseY + 2.dp.toPx())
            cubicTo(
                (startX + midX) * 0.5f,
                baseY - 4.dp.toPx(),
                (midX + endX) * 0.5f,
                baseY + 5.dp.toPx(),
                endX,
                baseY - 2.dp.toPx(),
            )
        }
    val glowAlpha = if (layout.reduceMotion) 0.62f else 0.42f + 0.32f * ripplePhase
    drawPath(
        path = road,
        color = Color(layout.skyWash.lampCoreArgb).copy(alpha = glowAlpha),
        style = Stroke(width = 3.8.dp.toPx(), cap = StrokeCap.Round),
    )
    drawPath(
        path = road,
        color = Color(layout.skyWash.structureInkArgb).copy(alpha = 0.38f),
        style =
            Stroke(
                width = 1.1.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            ),
    )
}
