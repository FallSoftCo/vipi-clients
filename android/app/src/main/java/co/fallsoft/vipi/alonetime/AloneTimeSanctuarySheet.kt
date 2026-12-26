package co.fallsoft.vipi.alonetime

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.NightlightRound
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.mebot.MeBotContact
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.ceil

/**
 * Floor `-1` trailing step (`→` in LTR, `←` in RTL) **Alone Time** Sanctuary Mode sheet.
 *
 * Editorial de-carded restorative space: warm desaturated paper canvas with soft atmospheric glow,
 * concentric breathing moon-halo focal ring (static when `Reduce Motion` is enabled), borderless
 * sections separated by delicate hairline ink rules, floating translucent exit control, and calm
 * typographic `Moments Kept` ledger.
 */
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
    val colors = remember(theme) { theme.resolveColors(sanctuaryDesaturated = true) }
    val motionEnabled = rememberVipiMotionEnabled()
    val view = LocalView.current
    val density = LocalDensity.current
    val grainBrush = rememberSanctuaryPaperGrain(density.density, colors.ink, colors.isDark)

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.canvas)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            colors.horizonSky.skyTop.copy(alpha = 0.42f),
                            colors.horizonSky.skyMid.copy(alpha = 0.16f),
                            colors.canvas,
                        )
                    )
                )
                .background(grainBrush)
    ) {
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            AloneTimeTopBar(
                colors = colors,
                onBackToMe = {
                    VipiHaptics.selectionTick(view)
                    onBackToMe()
                },
            )

            AloneTimeSanctuaryCenterpiece(
                store = store,
                colors = colors,
                motionEnabled = motionEnabled,
                onForwardUnwindNoteToMe = onForwardUnwindNoteToMe,
            )

            HorizontalDivider(thickness = 0.6.dp, color = colors.separator.copy(alpha = 0.60f))

            AloneTimeVipBreakthroughSection(
                store = store,
                trustedContacts = trustedContacts,
                colors = colors,
            )

            HorizontalDivider(thickness = 0.6.dp, color = colors.separator.copy(alpha = 0.60f))

            AloneTimeRestorativeShelfSection(
                store = store,
                colors = colors,
                onOpenShelfItem = { item ->
                    VipiHaptics.selectionTick(view)
                    store.recordShelfOffRampEnjoyed(item.kind)
                    onOpenShelfItem(item)
                },
            )

            HorizontalDivider(thickness = 0.6.dp, color = colors.separator.copy(alpha = 0.60f))

            AloneTimeMomentsKeptSection(
                ledger = store.momentsLedger,
                colors = colors,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun AloneTimeTopBar(
    colors: MeThemeResolvedColors,
    onBackToMe: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Surface(
            color = colors.surface.copy(alpha = 0.72f),
            shape = RoundedCornerShape(999.dp),
            shadowElevation = 2.dp,
            modifier =
                Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                    .clickable(onClick = onBackToMe),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.alone_time_back_to_me),
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.NightlightRound,
                contentDescription = null,
                tint = colors.accentSwatch,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.me_space_step_alone_time),
                color = colors.ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
            )
        }
    }
}

@Composable
private fun rememberSanctuaryPaperGrain(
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
        val paint = Paint().apply { color = ink.copy(alpha = if (darkTheme) 0.030f else 0.034f) }
        val r = (0.32f * densityScale).coerceAtLeast(0.6f)
        for (row in -1..17) {
            for (col in -1..17) {
                val j = Math.floorMod(row * 31 + col * 17, 17) / 17f
                canvas.drawCircle(Offset((col + j) * cell, (row + 1f - j) * cell), r, paint)
            }
        }
        ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AloneTimeSanctuaryCenterpiece(
    store: AloneTimeLocalStore,
    colors: MeThemeResolvedColors,
    motionEnabled: Boolean,
    onForwardUnwindNoteToMe: (String) -> Unit,
) {
    val view = LocalView.current
    val phase = store.sessionState.phase
    var unwindDraft by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AloneTimeBreathHalo(
            colors = colors,
            isActive = phase.isSanctuaryActive,
            motionEnabled = motionEnabled,
        )

        Text(
            text = stringResource(R.string.alone_time_sanctuary_subtitle),
            color = colors.secondaryInk,
            fontSize = 15.sp,
            lineHeight = 23.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        if (phase == AloneTimePhase.COOLDOWN) {
            Box(
                modifier =
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(colors.botCardFill.copy(alpha = 0.78f))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text =
                        stringResource(
                            R.string.alone_time_cooldown_badge,
                            store.remainingCooldownMinutes(),
                        ),
                    color = colors.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        if (!phase.isSanctuaryActive) {
            AloneTimeIdlePresetControls(
                store = store,
                colors = colors,
                onStart = {
                    VipiHaptics.sendCommit(view)
                    store.startSession()
                },
            )
        } else {
            AloneTimeActiveControls(
                store = store,
                colors = colors,
                unwindDraft = unwindDraft,
                onUnwindDraftChange = { unwindDraft = it },
                onCompleteUnwind = {
                    store.completeReflectionAndSaveUnwindNote(
                        noteText = unwindDraft,
                        onForwardNoteToMe = onForwardUnwindNoteToMe,
                    )
                    unwindDraft = ""
                },
            )
        }
    }
}

@Composable
private fun AloneTimeBreathHalo(
    colors: MeThemeResolvedColors,
    isActive: Boolean,
    motionEnabled: Boolean,
) {
    val breathScale =
        if (motionEnabled) {
            val infinite = rememberInfiniteTransition(label = "alone-time-halo-breath")
            val animated by
                infinite.animateFloat(
                    initialValue = 0.90f,
                    targetValue = 1.08f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 5_000),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "breath-halo-scale",
                )
            animated
        } else {
            1.0f
        }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(144.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            val maxR = size.minDimension * 0.5f * breathScale
            drawCircle(
                brush =
                    Brush.radialGradient(
                        colors =
                            listOf(
                                colors.horizonSky.sunOrb.copy(alpha = 0.28f),
                                colors.horizonSky.sunOrb.copy(alpha = 0.08f),
                                Color.Transparent,
                            ),
                        center = center,
                        radius = maxR,
                    ),
                radius = maxR,
                center = center,
            )
            drawCircle(
                color = colors.accentSwatch.copy(alpha = 0.24f),
                radius = size.minDimension * 0.34f * breathScale,
                center = center,
                style = Stroke(width = 1.2.dp.toPx()),
            )
            drawCircle(
                color = colors.accentSwatch.copy(alpha = 0.42f),
                radius = size.minDimension * 0.22f,
                center = center,
                style = Stroke(width = 1.4.dp.toPx()),
            )
        }
        Icon(
            imageVector = if (isActive) Icons.Outlined.Spa else Icons.Outlined.NightlightRound,
            contentDescription = null,
            tint = colors.accentSwatch,
            modifier = Modifier.size(28.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AloneTimeIdlePresetControls(
    store: AloneTimeLocalStore,
    colors: MeThemeResolvedColors,
    onStart: () -> Unit,
) {
    val view = LocalView.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (preset in AloneTimeDurationPreset.entries) {
            val selected = store.selectedPreset == preset
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (selected) colors.actionFill else colors.surface.copy(alpha = 0.72f)
                        )
                        .clickable {
                            VipiHaptics.selectionTick(view)
                            store.selectPreset(preset)
                        }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
            ) {
                Text(
                    text = stringResource(preset.labelRes),
                    color = if (selected) colors.onAction else colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
    Button(
        onClick = onStart,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = colors.actionFill,
                contentColor = colors.onAction,
            ),
        shape = RoundedCornerShape(999.dp),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 4.dp),
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp),
    ) {
        Text(
            text = stringResource(R.string.alone_time_begin_cta),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AloneTimeActiveControls(
    store: AloneTimeLocalStore,
    colors: MeThemeResolvedColors,
    unwindDraft: String,
    onUnwindDraftChange: (String) -> Unit,
    onCompleteUnwind: () -> Unit,
) {
    val view = LocalView.current
    val phase = store.sessionState.phase
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text =
                stringResource(
                    R.string.alone_time_sanctuary_active_badge,
                    store.remainingSessionMinutes(),
                ),
            color = colors.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.alone_time_breath_guide),
            color = colors.secondaryInk,
            fontSize = 13.sp,
        )
    }

    if (phase == AloneTimePhase.RE_ENTRY_REFLECTION) {
        Surface(
            color = colors.surface.copy(alpha = 0.85f),
            shape = RoundedCornerShape(18.dp),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextField(
                value = unwindDraft,
                onValueChange = onUnwindDraftChange,
                placeholder = {
                    Text(
                        stringResource(R.string.alone_time_unwind_placeholder),
                        color = colors.secondaryInk,
                    )
                },
                colors =
                    TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        focusedTextColor = colors.ink,
                        unfocusedTextColor = colors.ink,
                    ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Button(
            onClick = onCompleteUnwind,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = colors.actionFill,
                    contentColor = colors.onAction,
                ),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        ) {
            Text(stringResource(R.string.alone_time_unwind_done_cta))
        }
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (phase == AloneTimePhase.ACTIVE) {
            Surface(
                color = colors.surface.copy(alpha = 0.72f),
                shape = RoundedCornerShape(999.dp),
                shadowElevation = 2.dp,
                modifier =
                    Modifier.defaultMinSize(minHeight = 44.dp).clickable {
                        VipiHaptics.selectionTick(view)
                        store.requestQuickCheckPass()
                    },
            ) {
                Text(
                    text = stringResource(R.string.alone_time_quick_check_cta),
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
        Surface(
            color = colors.botCardFill.copy(alpha = 0.78f),
            shape = RoundedCornerShape(999.dp),
            shadowElevation = 3.dp,
            modifier =
                Modifier.defaultMinSize(minHeight = 44.dp).clickable {
                    VipiHaptics.selectionTick(view)
                    store.earlyExitOneTap()
                },
        ) {
            Text(
                text = stringResource(R.string.alone_time_leave_cta),
                color = colors.accentSwatch,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AloneTimeVipBreakthroughSection(
    store: AloneTimeLocalStore,
    trustedContacts: List<MeBotContact>,
    colors: MeThemeResolvedColors,
) {
    val view = LocalView.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.alone_time_vip_title),
            color = colors.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.alone_time_vip_subtitle),
            color = colors.secondaryInk,
            fontSize = 14.sp,
        )
        if (trustedContacts.isNotEmpty()) {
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
                                .background(
                                    if (selected) colors.actionFill
                                    else colors.surface.copy(alpha = 0.76f)
                                )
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
                                    if (res.rejected.isNotEmpty()) {
                                        VipiHaptics.actionReject(view)
                                    } else {
                                        VipiHaptics.selectionTick(view)
                                    }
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
        }
    }
}

@Composable
private fun AloneTimeRestorativeShelfSection(
    store: AloneTimeLocalStore,
    colors: MeThemeResolvedColors,
    onOpenShelfItem: (AloneTimeShelfItem) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.alone_time_shelf_title),
            color = colors.ink,
            fontSize = 16.sp,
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
                        .padding(vertical = 12.dp),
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
    }
}

@Composable
private fun AloneTimeMomentsKeptSection(
    ledger: MomentsKeptLedger,
    colors: MeThemeResolvedColors,
) {
    val totalOffRamps =
        ledger.mediaOffRampsEnjoyed + ledger.offlineHobbiesEnjoyed + ledger.immersionBitesEnjoyed
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.alone_time_moments_kept_title),
            color = colors.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text =
                stringResource(R.string.alone_time_moments_windows_count, ledger.quietWindowsKept),
            color = colors.secondaryInk,
            fontSize = 14.sp,
        )
        Text(
            text = stringResource(R.string.alone_time_moments_offramps_count, totalOffRamps),
            color = colors.secondaryInk,
            fontSize = 14.sp,
        )
        Text(
            text =
                stringResource(
                    R.string.alone_time_moments_notes_count,
                    ledger.unwindJournalNotesSaved,
                ),
            color = colors.secondaryInk,
            fontSize = 14.sp,
        )
    }
}
