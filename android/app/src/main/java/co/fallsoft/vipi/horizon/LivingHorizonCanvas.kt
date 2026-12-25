package co.fallsoft.vipi.horizon

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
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
import kotlin.math.roundToInt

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
 * Strictly visual-first: zero dashboard lists, zero metric tables, zero empty ghost-town
 * placeholders, full TalkBack semantic tree, `120ms` Reduce Motion cross-fade, and RTL mirroring.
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
                drawWatercolorSkyAndMeadow(layout = layout, grainBrush = grainBrush)
                drawSolarArcAndLampGlow(layout = layout)
                layout.wayfinderShimmer?.let { drawWayfinderShimmer(it, layout, ripplePhase) }
                layout.structures.forEach { drawOccupiedStructureSilhouette(it, layout.skyWash) }
                layout.peerOrbs.forEach { drawPeerAmbientRipples(it, layout.skyWash, ripplePhase) }
            }

            HorizonInteractiveLampNode(
                layout = layout,
                onRoutineAdjusted = actions.onRoutineAdjusted,
            )

            layout.peerOrbs.forEach { orb ->
                HorizonPeerOrbNode(
                    orb = orb,
                    palette = palette,
                    onTap = { actions.onPeerOrbTapped(orb.peerId) },
                    avatarContent = avatarContent,
                )
            }

            layout.broadcastCluster?.let { cluster ->
                HorizonBroadcastClusterNode(
                    cluster = cluster,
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
private fun rememberHorizonPaperGrain(
    densityScale: Float,
    ink: Color,
    darkTheme: Boolean,
): ShaderBrush =
    remember(densityScale, ink, darkTheme) {
        val stepPx = 9f * densityScale
        val side = ceil(13f * stepPx).toInt().coerceAtLeast(13)
        val cell = side / 13f
        val image = ImageBitmap(side, side)
        val canvas = androidx.compose.ui.graphics.Canvas(image)
        val paint =
            Paint().apply {
                color = ink.copy(alpha = if (darkTheme) 0.036f else 0.044f)
            }
        val dotRadius = (0.30f * densityScale).coerceAtLeast(0.6f)
        for (row in -1..13) {
            for (col in -1..13) {
                val jitter = Math.floorMod(row * 31 + col * 17, 13) / 13f
                canvas.drawCircle(
                    Offset((col + jitter) * cell, (row + 1f - jitter) * cell),
                    dotRadius,
                    paint,
                )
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
private fun HorizonPeerOrbNode(
    orb: HorizonPeerOrbLayout,
    palette: VipiPalette,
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
    val decodedBitmap =
        remember(orb.peerId, orb.avatarJpeg) {
            orb.avatarJpeg?.let { bytes ->
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        }
    val glyphSizeSp = (orb.diameterPt * 0.34f).coerceIn(13f, 32f).sp

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.offset {
                    IntOffset(
                        with(density) { (orb.centerXPt - orb.diameterPt * 0.5f).dp.roundToPx() },
                        with(density) { (orb.centerYPt - orb.diameterPt * 0.5f).dp.roundToPx() },
                    )
                }
                .size(orb.diameterPt.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = orbA11y
                    role = Role.Button
                }
                .clip(CircleShape)
                .background(palette.avatars[orb.avatarSlot.mod(palette.avatars.size)])
                .border(1.5.dp, palette.surface, CircleShape)
                .clickable(onClick = onTap),
    ) {
        when {
            avatarContent != null -> avatarContent(orb)
            decodedBitmap != null ->
                Image(
                    bitmap = decodedBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            else ->
                Text(
                    text = orb.monogram,
                    color = palette.avatarInk,
                    fontSize = glyphSizeSp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
        }
    }
}

@Composable
private fun HorizonBroadcastClusterNode(
    cluster: HorizonBroadcastClusterLayout,
    palette: VipiPalette,
    onTap: () -> Unit,
) {
    val density = LocalDensity.current
    val clusterA11y = stringResource(R.string.horizon_broadcast_cluster_a11y, cluster.totalCount)

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = palette.surface.copy(alpha = 0.92f),
        border =
            BorderStroke(
                1.dp,
                if (cluster.hasFreshBroadcast) palette.outgoingOutline else palette.separator,
            ),
        shadowElevation = 2.dp,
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
                .size(cluster.widthPt.dp, cluster.heightPt.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = clusterA11y
                    role = Role.Button
                }
                .clickable(onClick = onTap),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            cluster.previewMonograms.forEachIndexed { idx, mono ->
                val slot = cluster.previewAvatarSlots.getOrElse(idx) { 0 }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(22.dp)
                            .clip(CircleShape)
                            .background(palette.avatars[slot.mod(palette.avatars.size)])
                            .border(0.75.dp, palette.separator, CircleShape),
                ) {
                    Text(
                        text = mono,
                        color = palette.avatarInk,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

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
        Canvas(modifier = Modifier.size(pebble.widthPt.dp, pebble.heightPt.dp)) {
            val radius = CornerRadius(size.height * 0.36f, size.height * 0.36f)
            drawRoundRect(color = palette.surface, cornerRadius = radius)
            drawRoundRect(
                color = palette.outgoingOutline,
                cornerRadius = radius,
                style = Stroke(width = 1.2.dp.toPx()),
            )
            val flap =
                Path().apply {
                    moveTo(size.width * 0.18f, size.height * 0.32f)
                    lineTo(size.width * 0.50f, size.height * 0.58f)
                    lineTo(size.width * 0.82f, size.height * 0.32f)
                }
            drawPath(
                path = flap,
                color = palette.action,
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
            )
            drawCircle(
                color = palette.practiceFill,
                radius = 3.2.dp.toPx(),
                center = Offset(size.width * 0.50f, size.height * 0.58f),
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

private fun DrawScope.drawWatercolorSkyAndMeadow(
    layout: HorizonSceneLayout,
    grainBrush: ShaderBrush,
) {
    val wash = layout.skyWash
    drawRect(
        brush =
            Brush.verticalGradient(
                colorStops =
                    arrayOf(
                        0.00f to Color(wash.zenithArgb),
                        0.34f to Color(wash.upperMidArgb),
                        0.68f to Color(wash.lowerMidArgb),
                        1.00f to Color(wash.horizonGlowArgb),
                    )
            )
    )

    if (wash.ritualVignetteAlpha > 0f) {
        drawRect(
            brush =
                Brush.radialGradient(
                    colors =
                        listOf(
                            Color(wash.lampHaloArgb).copy(alpha = wash.ritualVignetteAlpha),
                            Color.Transparent,
                        ),
                    center = Offset(size.width * 0.5f, layout.horizonRidgeYPt.dp.toPx()),
                    radius = size.width * 0.72f,
                )
        )
    }

    val ridgePx = layout.horizonRidgeYPt.dp.toPx()
    val backHill =
        Path().apply {
            moveTo(0f, ridgePx + 8.dp.toPx())
            cubicTo(
                size.width * 0.28f,
                ridgePx - 18.dp.toPx(),
                size.width * 0.68f,
                ridgePx + 14.dp.toPx(),
                size.width,
                ridgePx - 6.dp.toPx(),
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
    drawPath(backHill, color = Color(wash.distantHillArgb).copy(alpha = 0.72f))

    val frontMeadow =
        Path().apply {
            moveTo(0f, ridgePx + 4.dp.toPx())
            cubicTo(
                size.width * 0.35f,
                ridgePx + 16.dp.toPx(),
                size.width * 0.72f,
                ridgePx - 8.dp.toPx(),
                size.width,
                ridgePx + 8.dp.toPx(),
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
    drawPath(frontMeadow, color = Color(wash.foregroundMeadowArgb))
    drawRect(brush = grainBrush)
}

private fun DrawScope.drawSolarArcAndLampGlow(layout: HorizonSceneLayout) {
    val wash = layout.skyWash
    val arcPath = Path()
    val steps = 28
    for (step in 0..steps) {
        val minute = ((step.toFloat() / steps.toFloat()) * 1439f).roundToInt()
        val (xPt, yPt) =
            HorizonSceneGeometry.solarArcPoint(
                localMinuteOfDay = minute,
                canvasWidthPt = layout.canvasWidthPt,
                canvasHeightPt = layout.canvasHeightPt,
                expandFraction = layout.expandFraction,
                isRtl = layout.isRtl,
            )
        val px = xPt.dp.toPx()
        val py = yPt.dp.toPx()
        if (step == 0) arcPath.moveTo(px, py) else arcPath.lineTo(px, py)
    }
    drawPath(
        path = arcPath,
        color = Color(wash.structureInkArgb).copy(alpha = 0.16f),
        style =
            Stroke(
                width = 1.1.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 6.dp.toPx())),
            ),
    )

    val lampCenter = Offset(layout.lamp.centerXPt.dp.toPx(), layout.lamp.centerYPt.dp.toPx())
    val haloPx = layout.lamp.haloRadiusPt.dp.toPx()
    val corePx = layout.lamp.radiusPt.dp.toPx()
    drawCircle(
        brush =
            Brush.radialGradient(
                colors =
                    listOf(
                        Color(wash.lampHaloArgb).copy(alpha = 0.52f),
                        Color(wash.lampHaloArgb).copy(alpha = 0.14f),
                        Color.Transparent,
                    ),
                center = lampCenter,
                radius = haloPx,
            ),
        radius = haloPx,
        center = lampCenter,
    )
    drawCircle(
        color = Color(wash.lampCoreArgb),
        radius = corePx,
        center = lampCenter,
    )
    if (layout.lamp.isMoonLamp) {
        val cutOffset =
            Offset(
                lampCenter.x + (if (layout.isRtl) -corePx * 0.36f else corePx * 0.36f),
                lampCenter.y - corePx * 0.22f,
            )
        drawCircle(
            color = Color(wash.upperMidArgb),
            radius = corePx * 0.80f,
            center = cutOffset,
        )
    }
}

private fun DrawScope.drawOccupiedStructureSilhouette(
    structure: HorizonStructureLayout,
    wash: HorizonSkyWash,
) {
    val cx = structure.centerXPt.dp.toPx()
    val baseY = structure.baselineYPt.dp.toPx()
    val w = structure.widthPt.dp.toPx()
    val h = structure.heightPt.dp.toPx()
    val fill = Color(wash.structureFillArgb).copy(alpha = structure.opacity)
    val ink = Color(wash.structureInkArgb).copy(alpha = 0.58f * structure.opacity)
    val glow = Color(wash.windowWarmGlowArgb).copy(alpha = 0.86f * structure.opacity)
    val stroke = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)

    when (structure.structureId.archetype) {
        HorizonSilhouetteArchetype.CAFE_AWNING ->
            drawCafeSilhouette(
                cx,
                baseY,
                w,
                h,
                fill,
                ink,
                glow,
                Color(wash.lampHaloArgb),
                structure.opacity,
                stroke,
            )
        HorizonSilhouetteArchetype.PARK_CANOPY ->
            drawParkSilhouette(cx, baseY, w, h, fill, ink, stroke)
        HorizonSilhouetteArchetype.STUDIO_OFFICE ->
            drawStudioSilhouette(cx, baseY, w, h, fill, ink, glow, stroke)
        HorizonSilhouetteArchetype.ARCHED_LIBRARY ->
            drawLibrarySilhouette(cx, baseY, w, h, fill, ink, glow, stroke)
        HorizonSilhouetteArchetype.TRANSIT_STATION,
        HorizonSilhouetteArchetype.PAVILION_GYM ->
            drawVaultedPavilionSilhouette(cx, baseY, w, h, fill, ink, glow, stroke)
        HorizonSilhouetteArchetype.MARKET_STALLS ->
            drawMarketStallsSilhouette(cx, baseY, w, h, fill, ink, glow, stroke)
        HorizonSilhouetteArchetype.TRAVEL_TOWER ->
            drawTravelTowerSilhouette(cx, baseY, w, h, fill, ink, glow, stroke)
        HorizonSilhouetteArchetype.GABLE_HOME,
        HorizonSilhouetteArchetype.QUIET_COTTAGE ->
            drawGableHomeSilhouette(cx, baseY, w, h, fill, ink, glow, stroke)
    }
}

private fun DrawScope.drawCafeSilhouette(
    cx: Float,
    baseY: Float,
    w: Float,
    h: Float,
    fill: Color,
    ink: Color,
    glow: Color,
    awningTone: Color,
    opacity: Float,
    stroke: Stroke,
) {
    val left = cx - w * 0.38f
    val top = baseY - h * 0.68f
    val bw = w * 0.76f
    val bh = h * 0.68f
    drawRoundRect(fill, Offset(left, top), Size(bw, bh), CornerRadius(6f))
    drawRoundRect(ink, Offset(left, top), Size(bw, bh), CornerRadius(6f), stroke)
    val awning =
        Path().apply {
            moveTo(left - w * 0.06f, top + h * 0.20f)
            lineTo(left + w * 0.04f, top)
            lineTo(left + bw - w * 0.04f, top)
            lineTo(left + bw + w * 0.06f, top + h * 0.20f)
            close()
        }
    drawPath(awning, awningTone.copy(alpha = 0.85f * opacity))
    drawPath(awning, ink, style = stroke)
    drawRoundRect(
        glow,
        Offset(cx - w * 0.18f, baseY - h * 0.38f),
        Size(w * 0.36f, h * 0.24f),
        CornerRadius(4f),
    )
}

private fun DrawScope.drawParkSilhouette(
    cx: Float,
    baseY: Float,
    w: Float,
    h: Float,
    fill: Color,
    ink: Color,
    stroke: Stroke,
) {
    drawLine(
        ink,
        Offset(cx - w * 0.22f, baseY),
        Offset(cx - w * 0.22f, baseY - h * 0.42f),
        2.4.dp.toPx(),
    )
    drawLine(
        ink,
        Offset(cx + w * 0.20f, baseY),
        Offset(cx + w * 0.20f, baseY - h * 0.36f),
        2.2.dp.toPx(),
    )
    drawCircle(fill, radius = h * 0.34f, center = Offset(cx - w * 0.22f, baseY - h * 0.58f))
    drawCircle(
        ink,
        radius = h * 0.34f,
        center = Offset(cx - w * 0.22f, baseY - h * 0.58f),
        style = stroke,
    )
    drawCircle(fill, radius = h * 0.28f, center = Offset(cx + w * 0.20f, baseY - h * 0.50f))
    drawCircle(
        ink,
        radius = h * 0.28f,
        center = Offset(cx + w * 0.20f, baseY - h * 0.50f),
        style = stroke,
    )
}

private fun DrawScope.drawStudioSilhouette(
    cx: Float,
    baseY: Float,
    w: Float,
    h: Float,
    fill: Color,
    ink: Color,
    glow: Color,
    stroke: Stroke,
) {
    val studio =
        Path().apply {
            moveTo(cx - w * 0.40f, baseY)
            lineTo(cx - w * 0.40f, baseY - h * 0.62f)
            lineTo(cx - w * 0.08f, baseY - h * 0.86f)
            lineTo(cx - w * 0.08f, baseY - h * 0.64f)
            lineTo(cx + w * 0.38f, baseY - h * 0.88f)
            lineTo(cx + w * 0.38f, baseY)
            close()
        }
    drawPath(studio, fill)
    drawPath(studio, ink, style = stroke)
    drawRoundRect(
        glow,
        Offset(cx - w * 0.24f, baseY - h * 0.44f),
        Size(w * 0.46f, h * 0.22f),
        CornerRadius(3f),
    )
}

private fun DrawScope.drawLibrarySilhouette(
    cx: Float,
    baseY: Float,
    w: Float,
    h: Float,
    fill: Color,
    ink: Color,
    glow: Color,
    stroke: Stroke,
) {
    val left = cx - w * 0.40f
    val top = baseY - h * 0.60f
    drawCircle(fill, radius = w * 0.22f, center = Offset(cx, top))
    drawCircle(ink, radius = w * 0.22f, center = Offset(cx, top), style = stroke)
    drawRoundRect(fill, Offset(left, top), Size(w * 0.80f, h * 0.60f), CornerRadius(4f))
    drawRoundRect(ink, Offset(left, top), Size(w * 0.80f, h * 0.60f), CornerRadius(4f), stroke)
    drawRoundRect(
        glow,
        Offset(cx - w * 0.16f, baseY - h * 0.40f),
        Size(w * 0.32f, h * 0.26f),
        CornerRadius(6f),
    )
}

private fun DrawScope.drawVaultedPavilionSilhouette(
    cx: Float,
    baseY: Float,
    w: Float,
    h: Float,
    fill: Color,
    ink: Color,
    glow: Color,
    stroke: Stroke,
) {
    val pavilion =
        Path().apply {
            moveTo(cx - w * 0.42f, baseY)
            lineTo(cx - w * 0.42f, baseY - h * 0.48f)
            cubicTo(
                cx - w * 0.20f,
                baseY - h * 0.92f,
                cx + w * 0.20f,
                baseY - h * 0.92f,
                cx + w * 0.42f,
                baseY - h * 0.48f,
            )
            lineTo(cx + w * 0.42f, baseY)
            close()
        }
    drawPath(pavilion, fill)
    drawPath(pavilion, ink, style = stroke)
    drawRoundRect(
        glow,
        Offset(cx - w * 0.20f, baseY - h * 0.36f),
        Size(w * 0.40f, h * 0.20f),
        CornerRadius(4f),
    )
}

private fun DrawScope.drawMarketStallsSilhouette(
    cx: Float,
    baseY: Float,
    w: Float,
    h: Float,
    fill: Color,
    ink: Color,
    glow: Color,
    stroke: Stroke,
) {
    val tents =
        Path().apply {
            moveTo(cx - w * 0.42f, baseY)
            lineTo(cx - w * 0.42f, baseY - h * 0.46f)
            lineTo(cx - w * 0.20f, baseY - h * 0.78f)
            lineTo(cx, baseY - h * 0.48f)
            lineTo(cx + w * 0.22f, baseY - h * 0.80f)
            lineTo(cx + w * 0.42f, baseY - h * 0.46f)
            lineTo(cx + w * 0.42f, baseY)
            close()
        }
    drawPath(tents, fill)
    drawPath(tents, ink, style = stroke)
    drawRoundRect(
        glow,
        Offset(cx - w * 0.14f, baseY - h * 0.32f),
        Size(w * 0.28f, h * 0.18f),
        CornerRadius(3f),
    )
}

private fun DrawScope.drawTravelTowerSilhouette(
    cx: Float,
    baseY: Float,
    w: Float,
    h: Float,
    fill: Color,
    ink: Color,
    glow: Color,
    stroke: Stroke,
) {
    drawRoundRect(
        fill,
        Offset(cx - w * 0.38f, baseY - h * 0.44f),
        Size(w * 0.76f, h * 0.44f),
        CornerRadius(4f),
    )
    drawRoundRect(
        ink,
        Offset(cx - w * 0.38f, baseY - h * 0.44f),
        Size(w * 0.76f, h * 0.44f),
        CornerRadius(4f),
        stroke,
    )
    drawRoundRect(
        fill,
        Offset(cx - w * 0.10f, baseY - h * 0.94f),
        Size(w * 0.20f, h * 0.54f),
        CornerRadius(3f),
    )
    drawRoundRect(
        ink,
        Offset(cx - w * 0.10f, baseY - h * 0.94f),
        Size(w * 0.20f, h * 0.54f),
        CornerRadius(3f),
        stroke,
    )
    drawRoundRect(
        glow,
        Offset(cx - w * 0.08f, baseY - h * 0.86f),
        Size(w * 0.16f, h * 0.14f),
        CornerRadius(2f),
    )
}

private fun DrawScope.drawGableHomeSilhouette(
    cx: Float,
    baseY: Float,
    w: Float,
    h: Float,
    fill: Color,
    ink: Color,
    glow: Color,
    stroke: Stroke,
) {
    val house =
        Path().apply {
            moveTo(cx - w * 0.34f, baseY)
            lineTo(cx - w * 0.34f, baseY - h * 0.56f)
            lineTo(cx, baseY - h * 0.90f)
            lineTo(cx + w * 0.34f, baseY - h * 0.56f)
            lineTo(cx + w * 0.34f, baseY)
            close()
        }
    drawPath(house, fill)
    drawPath(house, ink, style = stroke)
    drawRoundRect(
        glow,
        Offset(cx - w * 0.11f, baseY - h * 0.42f),
        Size(w * 0.22f, h * 0.22f),
        CornerRadius(3f),
    )
}

private fun DrawScope.drawPeerAmbientRipples(
    orb: HorizonPeerOrbLayout,
    wash: HorizonSkyWash,
    ripplePhase: Float,
) {
    val center = Offset(orb.centerXPt.dp.toPx(), orb.centerYPt.dp.toPx())
    val baseRadius = (orb.diameterPt * 0.5f).dp.toPx()
    val tone = Color(wash.structureInkArgb)

    for (ring in 0 until orb.audioRippleRings) {
        val localPhase = (ripplePhase + ring * 0.45f) % 1f
        val expansion = baseRadius * (1.14f + 0.34f * localPhase)
        val alpha = (1f - localPhase) * (if (wash.isSanctuaryDesaturated) 0.16f else 0.30f)
        drawCircle(
            color = tone.copy(alpha = alpha),
            radius = expansion,
            center = center,
            style = Stroke(width = 1.3.dp.toPx()),
        )
    }

    if (orb.showsChatterBubble) {
        val bubbleCenter = Offset(center.x + baseRadius * 0.78f, center.y - baseRadius * 0.74f)
        drawCircle(
            color = Color(wash.structureFillArgb),
            radius = 7.dp.toPx(),
            center = bubbleCenter,
        )
        drawCircle(
            color = tone.copy(alpha = 0.45f),
            radius = 7.dp.toPx(),
            center = bubbleCenter,
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}

private fun DrawScope.drawWayfinderShimmer(
    shimmer: HorizonWayfinderShimmerLayout,
    layout: HorizonSceneLayout,
    ripplePhase: Float,
) {
    val startX = shimmer.startXPt.dp.toPx()
    val endX = shimmer.endXPt.dp.toPx()
    val baseY = shimmer.baselineYPt.dp.toPx()
    val midX = (startX + endX) * 0.5f
    val road =
        Path().apply {
            moveTo(startX, baseY + 5.dp.toPx())
            cubicTo(
                (startX + midX) * 0.5f,
                baseY - 7.dp.toPx(),
                (midX + endX) * 0.5f,
                baseY + 8.dp.toPx(),
                endX,
                baseY - 3.dp.toPx(),
            )
        }
    val glowAlpha = if (layout.reduceMotion) 0.62f else 0.42f + 0.32f * ripplePhase
    drawPath(
        path = road,
        color = Color(layout.skyWash.lampCoreArgb).copy(alpha = glowAlpha),
        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
    )
    drawPath(
        path = road,
        color = Color(layout.skyWash.structureInkArgb).copy(alpha = 0.42f),
        style =
            Stroke(
                width = 1.1.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            ),
    )
}
