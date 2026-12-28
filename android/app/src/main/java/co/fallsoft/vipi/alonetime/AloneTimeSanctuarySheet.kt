package co.fallsoft.vipi.alonetime

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.mebot.MeBotContact
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private enum class AloneTimeAuxSheet {
    ALLOW_THROUGH,
    QUIET_IDEAS,
}

internal object AloneTimeDialGeometry {
    fun dialSweepDegrees(preset: AloneTimeDurationPreset): Float =
        when (preset) {
            AloneTimeDurationPreset.MINUTES_25 -> 95f
            AloneTimeDurationPreset.MINUTES_45 -> 165f
            AloneTimeDurationPreset.MINUTES_90 -> 255f
            AloneTimeDurationPreset.UNTIL_MORNING -> 330f
        }

    fun dialDisplayNumerals(preset: AloneTimeDurationPreset): String =
        when (preset) {
            AloneTimeDurationPreset.MINUTES_25 -> "25:00"
            AloneTimeDurationPreset.MINUTES_45 -> "45:00"
            AloneTimeDurationPreset.MINUTES_90 -> "90:00"
            AloneTimeDurationPreset.UNTIL_MORNING -> "07:00"
        }

    fun stepNextPreset(current: AloneTimeDurationPreset): AloneTimeDurationPreset {
        val entries = AloneTimeDurationPreset.entries
        return entries[(entries.indexOf(current) + 1) % entries.size]
    }

    /** Maps clockwise angle `[0..360)` from 12 o'clock directly across the 4 duration presets. */
    fun presetForClockwiseDegrees(deg: Float): AloneTimeDurationPreset {
        val norm = ((deg % 360f) + 360f) % 360f
        return when {
            norm < 115f -> AloneTimeDurationPreset.MINUTES_25
            norm < 210f -> AloneTimeDurationPreset.MINUTES_45
            norm < 295f -> AloneTimeDurationPreset.MINUTES_90
            else -> AloneTimeDurationPreset.UNTIL_MORNING
        }
    }
}

/**
 * Floor `-1` trailing sanctuary room **Alone Time** (modeled on Waking Up, TIDE, and Forest):
 * - Full-bleed atmospheric twilight Horizon sky wash with soft paper grain.
 * - Single floating translucent circular `←` top-left.
 * - Large centered interactive lunar ring dial (`256dp`) showing crisp light display numerals
 *   (`45:00`) — tap or drag around the lunar ring to step across `25m / 45m / 90m / Until morning`.
 * - Single serene pill CTA (`Begin` / `Leave`) directly beneath the dial.
 * - Single quiet bottom bar (`Allow through · N` and `Quiet ideas`) opening clean modal bottom
 *   sheets only on demand.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AloneTimeSanctuarySheet(
    store: AloneTimeLocalStore,
    theme: MeSpaceAppTheme = MeSpaceAppTheme.GUAVA_CREAM,
    trustedContacts: List<MeBotContact> = emptyList(),
    onBackToMe: () -> Unit = {},
    onForwardUnwindNoteToMe: (String) -> Unit = {},
    onOpenShelfItem: (AloneTimeShelfItem) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val sheetColors = remember(theme) { theme.resolveColors(sanctuaryDesaturated = true) }
    val motionEnabled = rememberVipiMotionEnabled()
    val view = LocalView.current
    val density = LocalDensity.current
    val twilightInk = Color(0xFFFFF6EC)
    val twilightSecondary = Color(0xFFD9CBD8)
    val lunarGold = Color(0xFFF5D1A2)
    val grainBrush =
        co.fallsoft.vipi.horizon.rememberHorizonPaperGrain(
            densityScale = density.density,
            ink = twilightInk,
            darkTheme = true,
        )

    var activeSheet by rememberSaveable { mutableStateOf<AloneTimeAuxSheet?>(null) }
    var unwindDraft by rememberSaveable { mutableStateOf("") }
    val phase = store.sessionState.phase

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xFF1D182C),
                        0.46f to Color(0xFF302646),
                        0.82f to Color(0xFF4E3755),
                        1.0f to Color(0xFF6B485D),
                    )
                )
                .background(grainBrush)
    ) {
        AloneTimeTwilightStarfield(lunarGold = lunarGold, modifier = Modifier.fillMaxSize())

        Column(
            modifier =
                Modifier.fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                val backDesc = stringResource(R.string.alone_time_back_to_me)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f), CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                            .semantics {
                                contentDescription = backDesc
                                role = Role.Button
                            }
                            .clickable {
                                VipiHaptics.selectionTick(view)
                                onBackToMe()
                            },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = null,
                        tint = twilightInk,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                AloneTimeInteractiveLunarDial(
                    store = store,
                    motionEnabled = motionEnabled,
                    twilightInk = twilightInk,
                    twilightSecondary = twilightSecondary,
                    lunarGold = lunarGold,
                    onSelectPreset = { next ->
                        if (store.selectedPreset != next) {
                            store.selectPreset(next)
                            VipiHaptics.selectionTick(view)
                        }
                    },
                )

                AloneTimePrimaryActionBlock(
                    store = store,
                    phase = phase,
                    twilightInk = twilightInk,
                    twilightSecondary = twilightSecondary,
                    lunarGold = lunarGold,
                    unwindDraft = unwindDraft,
                    onUnwindDraftChange = { unwindDraft = it },
                    onStart = {
                        VipiHaptics.sendCommit(view)
                        store.startSession()
                    },
                    onLeave = {
                        VipiHaptics.selectionTick(view)
                        store.earlyExitOneTap()
                    },
                    onCompleteUnwind = {
                        store.completeReflectionAndSaveUnwindNote(
                            noteText = unwindDraft,
                            onForwardNoteToMe = onForwardUnwindNoteToMe,
                        )
                        unwindDraft = ""
                    },
                )
            }

            AloneTimeQuietBottomBar(
                vipCount = store.vipPeerIds.size,
                twilightSecondary = twilightSecondary,
                onOpenAllowThrough = {
                    VipiHaptics.selectionTick(view)
                    activeSheet = AloneTimeAuxSheet.ALLOW_THROUGH
                },
                onOpenQuietIdeas = {
                    VipiHaptics.selectionTick(view)
                    activeSheet = AloneTimeAuxSheet.QUIET_IDEAS
                },
            )
        }
    }

    when (activeSheet) {
        AloneTimeAuxSheet.ALLOW_THROUGH -> {
            ModalBottomSheet(
                onDismissRequest = { activeSheet = null },
                containerColor = sheetColors.surface,
                contentColor = sheetColors.ink,
            ) {
                AloneTimeAllowThroughSheetContent(
                    store = store,
                    trustedContacts = trustedContacts,
                    colors = sheetColors,
                )
            }
        }
        AloneTimeAuxSheet.QUIET_IDEAS -> {
            ModalBottomSheet(
                onDismissRequest = { activeSheet = null },
                containerColor = sheetColors.surface,
                contentColor = sheetColors.ink,
            ) {
                AloneTimeQuietIdeasSheetContent(
                    store = store,
                    colors = sheetColors,
                    onOpenShelfItem = { item ->
                        VipiHaptics.selectionTick(view)
                        store.recordShelfOffRampEnjoyed(item.kind)
                        activeSheet = null
                        onOpenShelfItem(item)
                    },
                )
            }
        }
        null -> Unit
    }
}

@Composable
private fun AloneTimeInteractiveLunarDial(
    store: AloneTimeLocalStore,
    motionEnabled: Boolean,
    twilightInk: Color,
    twilightSecondary: Color,
    lunarGold: Color,
    onSelectPreset: (AloneTimeDurationPreset) -> Unit,
) {
    val isActive = store.sessionState.phase.isSanctuaryActive
    val preset = store.selectedPreset
    val presetLabel = stringResource(preset.labelRes)
    val dialA11y = stringResource(R.string.alone_time_dial_a11y, presetLabel)

    val isActiveFloor = co.fallsoft.vipi.ui.LocalIsActiveSpatialFloor.current
    val breathAlpha =
        if (isActiveFloor && motionEnabled && isActive) {
            val infinite = rememberInfiniteTransition(label = "lunar-dial-breath")
            val animated by
                infinite.animateFloat(
                    initialValue = 0.22f,
                    targetValue = 0.48f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 4_800),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "lunar-glow-alpha",
                )
            animated
        } else {
            0.26f
        }

    val sweepDeg = if (isActive) 300f else AloneTimeDialGeometry.dialSweepDegrees(preset)
    val numeralText =
        if (isActive) {
            val mins = store.remainingSessionMinutes().coerceAtLeast(1)
            String.format("%02d:00", mins)
        } else {
            AloneTimeDialGeometry.dialDisplayNumerals(preset)
        }

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(256.dp)
                .semantics {
                    contentDescription = dialA11y
                    role = Role.Button
                }
                .pointerInput(isActive, preset) {
                    if (!isActive) {
                        detectTapGestures {
                            onSelectPreset(AloneTimeDialGeometry.stepNextPreset(preset))
                        }
                    }
                }
                .pointerInput(isActive) {
                    if (!isActive) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val dx = change.position.x - cx
                            val dy = change.position.y - cy
                            val deg =
                                Math.toDegrees(atan2(dx.toDouble(), (-dy).toDouble())).toFloat()
                            onSelectPreset(AloneTimeDialGeometry.presetForClockwiseDegrees(deg))
                        }
                    }
                },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val radius = size.minDimension * 0.43f
            drawCircle(
                brush =
                    Brush.radialGradient(
                        listOf(lunarGold.copy(alpha = breathAlpha), Color.Transparent),
                        center = center,
                        radius = radius * 1.18f,
                    ),
                radius = radius * 1.18f,
                center = center,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.16f),
                radius = radius,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )
            drawArc(
                color = lunarGold,
                startAngle = -90f,
                sweepAngle = sweepDeg,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )
            val rad = Math.toRadians((sweepDeg - 90f).toDouble())
            val knobPos =
                Offset(
                    x = center.x + (cos(rad) * radius).toFloat(),
                    y = center.y + (sin(rad) * radius).toFloat(),
                )
            drawCircle(
                color = lunarGold.copy(alpha = 0.34f),
                radius = 13.dp.toPx(),
                center = knobPos,
            )
            drawCircle(color = twilightInk, radius = 6.5.dp.toPx(), center = knobPos)
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = numeralText,
                color = twilightInk,
                fontSize = 50.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-1.2).sp,
            )
            Text(
                text =
                    if (isActive) stringResource(R.string.alone_time_breath_guide) else presetLabel,
                color = twilightSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AloneTimePrimaryActionBlock(
    store: AloneTimeLocalStore,
    phase: AloneTimePhase,
    twilightInk: Color,
    twilightSecondary: Color,
    lunarGold: Color,
    unwindDraft: String,
    onUnwindDraftChange: (String) -> Unit,
    onStart: () -> Unit,
    onLeave: () -> Unit,
    onCompleteUnwind: () -> Unit,
) {
    val view = LocalView.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!phase.isSanctuaryActive) {
            Button(
                onClick = onStart,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = lunarGold,
                        contentColor = Color(0xFF221A30),
                    ),
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 36.dp, vertical = 14.dp),
                modifier = Modifier.defaultMinSize(minWidth = 156.dp, minHeight = 50.dp),
            ) {
                Text(
                    text = stringResource(R.string.alone_time_begin_short),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (phase == AloneTimePhase.COOLDOWN) {
                Text(
                    text =
                        stringResource(
                            R.string.alone_time_cooldown_badge,
                            store.remainingCooldownMinutes(),
                        ),
                    color = twilightSecondary.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                )
            }
        } else if (phase == AloneTimePhase.RE_ENTRY_REFLECTION) {
            Surface(
                color = Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextField(
                    value = unwindDraft,
                    onValueChange = onUnwindDraftChange,
                    placeholder = {
                        Text(
                            stringResource(R.string.alone_time_unwind_placeholder),
                            color = twilightSecondary,
                        )
                    },
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = twilightInk,
                            unfocusedTextColor = twilightInk,
                        ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Button(
                onClick = onCompleteUnwind,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = lunarGold,
                        contentColor = Color(0xFF221A30),
                    ),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.defaultMinSize(minWidth = 156.dp, minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.alone_time_unwind_done_cta))
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.defaultMinSize(minWidth = 128.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(
                                1.dp,
                                Color.White.copy(alpha = 0.28f),
                                RoundedCornerShape(999.dp),
                            )
                            .clickable(role = Role.Button, onClick = onLeave)
                            .padding(horizontal = 24.dp),
                ) {
                    Text(
                        text = stringResource(R.string.alone_time_leave_short),
                        color = twilightInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(role = Role.Button) {
                                VipiHaptics.selectionTick(view)
                                store.requestQuickCheckPass()
                            }
                            .padding(horizontal = 14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.alone_time_quick_check_cta),
                        color = twilightSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun AloneTimeQuietBottomBar(
    vipCount: Int,
    twilightSecondary: Color,
    onOpenAllowThrough: () -> Unit,
    onOpenQuietIdeas: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier =
                Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = onOpenAllowThrough)
                    .padding(horizontal = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.alone_time_allow_through_count, vipCount),
                color = twilightSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Box(
            contentAlignment = Alignment.CenterEnd,
            modifier =
                Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = onOpenQuietIdeas)
                    .padding(horizontal = 12.dp),
        ) {
            Text(
                text = stringResource(R.string.alone_time_quiet_ideas),
                color = twilightSecondary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun AloneTimeTwilightStarfield(lunarGold: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stars =
            listOf(
                0.18f to 0.14f,
                0.76f to 0.12f,
                0.84f to 0.24f,
                0.12f to 0.32f,
                0.64f to 0.20f,
                0.32f to 0.22f,
            )
        for ((fx, fy) in stars) {
            drawCircle(
                color = lunarGold.copy(alpha = 0.32f),
                radius = 1.4.dp.toPx(),
                center = Offset(size.width * fx, size.height * fy),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AloneTimeAllowThroughSheetContent(
    store: AloneTimeLocalStore,
    trustedContacts: List<MeBotContact>,
    colors: co.fallsoft.vipi.mebot.MeThemeResolvedColors,
) {
    val view = LocalView.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.alone_time_vip_title),
            color = colors.ink,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.alone_time_vip_subtitle),
            color = colors.secondaryInk,
            fontSize = 14.sp,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (contact in trustedContacts.filter { it.trusted }) {
                val selected = contact.id in store.vipPeerIds
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) colors.actionFill else colors.botCardFill)
                            .clickable {
                                val desiredIds =
                                    if (selected) store.vipPeerIds - contact.id
                                    else store.vipPeerIds + contact.id
                                val candidates = desiredIds.map { id ->
                                    AloneTimeVipCandidate(
                                        peerId = id,
                                        trust = EtiquetteTrustContext(isTrusted = true),
                                    )
                                }
                                val res = store.configureVipPeers(candidates)
                                if (res.rejected.isNotEmpty()) VipiHaptics.actionReject(view)
                                else VipiHaptics.selectionTick(view)
                            }
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                ) {
                    Text(
                        text = contact.displayName,
                        color = if (selected) colors.onAction else colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun AloneTimeQuietIdeasSheetContent(
    store: AloneTimeLocalStore,
    colors: co.fallsoft.vipi.mebot.MeThemeResolvedColors,
    onOpenShelfItem: (AloneTimeShelfItem) -> Unit,
) {
    val ledger = store.momentsLedger
    val totalOffRamps =
        ledger.mediaOffRampsEnjoyed + ledger.offlineHobbiesEnjoyed + ledger.immersionBitesEnjoyed
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.alone_time_quiet_ideas),
            color = colors.ink,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        store.shelf.items.forEachIndexed { idx, item ->
            val labelRes =
                when (item.kind) {
                    AloneTimeShelfKind.MEDIA_QUEUE -> R.string.alone_time_shelf_media
                    AloneTimeShelfKind.OFFLINE_HOBBY -> R.string.alone_time_shelf_hobby
                    AloneTimeShelfKind.IMMERSION_BITE -> R.string.alone_time_shelf_immersion
                }
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { onOpenShelfItem(item) }
                        .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(labelRes),
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "${item.durationMinutes}m",
                    color = colors.secondaryInk,
                    fontSize = 13.sp,
                )
            }
            if (idx < store.shelf.items.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = colors.separator.copy(alpha = 0.45f))
            }
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = colors.separator.copy(alpha = 0.55f),
            modifier = Modifier.padding(vertical = 6.dp),
        )
        Text(
            text =
                "${stringResource(R.string.alone_time_moments_windows_count, ledger.quietWindowsKept)} · " +
                    stringResource(R.string.alone_time_moments_offramps_count, totalOffRamps),
            color = colors.secondaryInk,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(14.dp))
    }
}
