package co.fallsoft.vipi.alonetime

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.NightlightRound
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.mebot.MeBotContact
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled

/**
 * Floor `-1` trailing step (`→` in LTR, `←` in RTL) **Alone Time** Sanctuary Mode card & sheet.
 *
 * Zero-permission Tier 1 restorative downtime guardian featuring duration presets (`25m`, `45m`,
 * `90m`, `Until morning`), `<= 2` VIP bypass shelf, guilt-free 1-tap early exit with 30m anti-nag
 * cooldown, restorative off-ramps, and private non-punitive `Moments Kept` ledger.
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

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.canvas)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AloneTimeTopBar(
            colors = colors,
            onBackToMe = {
                VipiHaptics.selectionTick(view)
                onBackToMe()
            },
        )

        AloneTimeSessionHeroCard(
            store = store,
            colors = colors,
            motionEnabled = motionEnabled,
            onForwardUnwindNoteToMe = onForwardUnwindNoteToMe,
        )

        AloneTimeVipBreakthroughCard(
            store = store,
            trustedContacts = trustedContacts,
            colors = colors,
        )

        AloneTimeRestorativeShelfCard(
            store = store,
            colors = colors,
            onOpenShelfItem = { item ->
                VipiHaptics.selectionTick(view)
                store.recordShelfOffRampEnjoyed(item.kind)
                onOpenShelfItem(item)
            },
        )

        AloneTimeMomentsKeptCard(
            ledger = store.momentsLedger,
            colors = colors,
        )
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
        OutlinedButton(
            onClick = onBackToMe,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.separator),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = null,
                tint = colors.ink,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.alone_time_back_to_me),
                color = colors.ink,
                fontWeight = FontWeight.Medium,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.NightlightRound,
                contentDescription = null,
                tint = colors.accentSwatch,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.me_space_step_alone_time),
                color = colors.ink,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AloneTimeSessionHeroCard(
    store: AloneTimeLocalStore,
    colors: MeThemeResolvedColors,
    motionEnabled: Boolean,
    onForwardUnwindNoteToMe: (String) -> Unit,
) {
    val view = LocalView.current
    val phase = store.sessionState.phase
    var unwindDraft by rememberSaveable { mutableStateOf("") }

    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.alone_time_sanctuary_subtitle),
                color = colors.secondaryInk,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )

            if (phase == AloneTimePhase.COOLDOWN) {
                Surface(
                    color = colors.botCardFill,
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(
                        text =
                            stringResource(
                                R.string.alone_time_cooldown_badge,
                                store.remainingCooldownMinutes(),
                            ),
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }

            if (!phase.isSanctuaryActive) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (preset in AloneTimeDurationPreset.entries) {
                        FilterChip(
                            selected = store.selectedPreset == preset,
                            onClick = {
                                VipiHaptics.selectionTick(view)
                                store.selectPreset(preset)
                            },
                            label = { Text(stringResource(preset.labelRes)) },
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                        )
                    }
                }
                Button(
                    onClick = {
                        VipiHaptics.sendCommit(view)
                        store.startSession()
                    },
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = colors.actionFill,
                            contentColor = colors.onAction,
                        ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp),
                ) {
                    Text(
                        text = stringResource(R.string.alone_time_begin_cta),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                AloneTimeActiveSanctuaryControls(
                    store = store,
                    colors = colors,
                    motionEnabled = motionEnabled,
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AloneTimeActiveSanctuaryControls(
    store: AloneTimeLocalStore,
    colors: MeThemeResolvedColors,
    motionEnabled: Boolean,
    unwindDraft: String,
    onUnwindDraftChange: (String) -> Unit,
    onCompleteUnwind: () -> Unit,
) {
    val view = LocalView.current
    val breathScale =
        if (motionEnabled) {
            val infinite = rememberInfiniteTransition(label = "alone-time-breath")
            val animated by
                infinite.animateFloat(
                    initialValue = 0.94f,
                    targetValue = 1.06f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 5_000),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "breath-scale",
                )
            animated
        } else {
            1.0f
        }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier =
                Modifier.size(36.dp)
                    .scale(breathScale)
                    .clip(CircleShape)
                    .background(colors.horizonSky.sunOrb.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Spa,
                contentDescription = null,
                tint = colors.accentSwatch,
                modifier = Modifier.size(18.dp),
            )
        }
        Column {
            Text(
                text =
                    stringResource(
                        R.string.alone_time_sanctuary_active_badge,
                        store.remainingSessionMinutes(),
                    ),
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.alone_time_breath_guide),
                color = colors.secondaryInk,
                fontSize = 13.sp,
            )
        }
    }

    if (store.sessionState.phase == AloneTimePhase.RE_ENTRY_REFLECTION) {
        OutlinedTextField(
            value = unwindDraft,
            onValueChange = onUnwindDraftChange,
            placeholder = {
                Text(
                    stringResource(R.string.alone_time_unwind_placeholder),
                    color = colors.secondaryInk,
                )
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = onCompleteUnwind,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = colors.actionFill,
                    contentColor = colors.onAction,
                ),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        ) {
            Text(stringResource(R.string.alone_time_unwind_done_cta))
        }
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (store.sessionState.phase == AloneTimePhase.ACTIVE) {
            OutlinedButton(
                onClick = {
                    VipiHaptics.selectionTick(view)
                    store.requestQuickCheckPass()
                },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.separator),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.alone_time_quick_check_cta), color = colors.ink)
            }
        }
        OutlinedButton(
            onClick = {
                VipiHaptics.selectionTick(view)
                store.earlyExitOneTap()
            },
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.accentSwatch),
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Text(
                text = stringResource(R.string.alone_time_leave_cta),
                color = colors.accentSwatch,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AloneTimeVipBreakthroughCard(
    store: AloneTimeLocalStore,
    trustedContacts: List<MeBotContact>,
    colors: MeThemeResolvedColors,
) {
    val view = LocalView.current
    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                        FilterChip(
                            selected = selected,
                            onClick = {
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
                            },
                            label = { Text(contact.displayName) },
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AloneTimeRestorativeShelfCard(
    store: AloneTimeLocalStore,
    colors: MeThemeResolvedColors,
    onOpenShelfItem: (AloneTimeShelfItem) -> Unit,
) {
    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.alone_time_shelf_title),
                color = colors.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            for (item in store.shelf.items) {
                val labelRes =
                    when (item.kind) {
                        AloneTimeShelfKind.MEDIA_QUEUE -> R.string.alone_time_shelf_media
                        AloneTimeShelfKind.OFFLINE_HOBBY -> R.string.alone_time_shelf_hobby
                        AloneTimeShelfKind.IMMERSION_BITE -> R.string.alone_time_shelf_immersion
                    }
                Surface(
                    color = colors.botCardFill,
                    shape = RoundedCornerShape(14.dp),
                    modifier =
                        Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).clickable {
                            onOpenShelfItem(item)
                        },
                ) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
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
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AloneTimeMomentsKeptCard(
    ledger: MomentsKeptLedger,
    colors: MeThemeResolvedColors,
) {
    val totalOffRamps =
        ledger.mediaOffRampsEnjoyed + ledger.offlineHobbiesEnjoyed + ledger.immersionBitesEnjoyed
    Surface(
        color = colors.botCardFill,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.alone_time_moments_kept_title),
                color = colors.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text =
                        stringResource(
                            R.string.alone_time_moments_windows_count,
                            ledger.quietWindowsKept,
                        ),
                    color = colors.secondaryInk,
                    fontSize = 14.sp,
                )
                Text(
                    text =
                        stringResource(
                            R.string.alone_time_moments_offramps_count,
                            totalOffRamps,
                        ),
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
    }
}
