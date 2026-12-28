package co.fallsoft.vipi.alonetime

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.mebot.MeBotContact
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.ui.LocalIsActiveSpatialFloor
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlinx.coroutines.delay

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

private fun formatSanctuaryCountdown(totalSeconds: Int): String {
    val remSec = totalSeconds.coerceAtLeast(0)
    val hours = remSec / 3_600
    val mins = (remSec % 3_600) / 60
    val secs = remSec % 60
    return if (hours > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", mins, secs)
    }
}

/**
 * Floor `-1` trailing sanctuary room **Alone Time** (Headspace / Calm / Opal grade):
 * - Full-bleed **Living Breathing Horizon Stage** synced to a real **4s-4s-6s** breathing cycle.
 * - Real synthesized ambient soundscapes (`AudioTrack` streaming, zero external assets/network).
 * - Tactile duration pills (`5m · 15m · 30m · 1h`) + Opal-style **Hold to Enter Sanctuary** orb.
 * - Real VIP breakthrough gating backed by [AloneTimeSanctuaryGate].
 * - Interactive Quiet Ideas cards (breathing guide, ambient soundscape, jump into `"Me"` journal).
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
    val isFloorActive = LocalIsActiveSpatialFloor.current
    val view = LocalView.current
    val twilightInk = Color(0xFFFFF6ECL)
    val twilightSecondary = Color(0xFFD9CBD8L)
    val lunarGold = Color(0xFFF5D1A2L)

    var activeSheet by rememberSaveable { mutableStateOf<AloneTimeAuxSheet?>(null) }
    var unwindDraft by rememberSaveable { mutableStateOf("") }
    var selectedDuration by rememberSaveable { mutableStateOf(SanctuaryQuickDuration.M15) }
    var breathingGuideOn by rememberSaveable { mutableStateOf(false) }
    var selectedSoundscape by rememberSaveable {
        mutableStateOf(SanctuarySoundscape.STILL_SILENCE)
    }

    val appContext = LocalContext.current.applicationContext
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioEngine = remember(appContext) { SanctuaryAmbientAudioEngine(appContext) }
    var isStarted by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner, audioEngine) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    isStarted = false
                    audioEngine.stop()
                }
                Lifecycle.Event.ON_START -> isStarted = true
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audioEngine.stop()
        }
    }
    LaunchedEffect(selectedSoundscape, isFloorActive, isStarted) {
        if (isStarted && isFloorActive && selectedSoundscape != SanctuarySoundscape.STILL_SILENCE) {
            audioEngine.select(selectedSoundscape)
        } else {
            audioEngine.stop()
        }
    }

    val phase = store.sessionState.phase
    val isActive = phase.isSanctuaryActive
    val isTickerActive =
        isFloorActive &&
            isStarted &&
            (phase == AloneTimePhase.ACTIVE || phase == AloneTimePhase.QUICK_CHECK_PASS)
    var nowTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isTickerActive, store) {
        if (!isTickerActive) return@LaunchedEffect
        while (true) {
            val now = System.currentTimeMillis()
            nowTickMs = now
            store.advanceClock(nowMs = now)
            delay(1_000L)
        }
    }
    val displayTimeLabel =
        if (isActive) {
            formatSanctuaryCountdown(store.remainingSessionSeconds(nowTickMs))
        } else {
            String.format(java.util.Locale.US, "%02d:00", selectedDuration.minutes)
        }
    val stageSubtitle =
        when {
            isActive && store.vipPeerIds.isNotEmpty() ->
                "Sanctuary on · ${store.vipPeerIds.size} VIP can break through"
            isActive -> "Sanctuary on · non-urgent calls silenced"
            breathingGuideOn -> "4s inhale · 4s hold · 6s exhale"
            else -> selectedSoundscape.subtitle
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xFF19152AL),
                        0.55f to Color(0xFF1F182DL),
                        1.0f to Color(0xFF151021L),
                    )
                )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxWidth().weight(0.46f)) {
                SanctuaryBreathingHorizonStage(
                    breathingActive = isActive || breathingGuideOn,
                    motionEnabled = motionEnabled,
                    isFloorActive = isFloorActive,
                    displayTimeLabel = displayTimeLabel,
                    subtitleLabel = stageSubtitle,
                    modifier = Modifier.fillMaxSize(),
                )
                AloneTimeStageTopBar(
                    breathingGuideOn = breathingGuideOn,
                    twilightInk = twilightInk,
                    lunarGold = lunarGold,
                    onBack = {
                        VipiHaptics.selectionTick(view)
                        onBackToMe()
                    },
                    onToggleBreathing = {
                        VipiHaptics.selectionTick(view)
                        breathingGuideOn = !breathingGuideOn
                    },
                )
            }

            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .weight(0.54f)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                SanctuarySoundscapeStrip(
                    selected = selectedSoundscape,
                    onSelect = { next ->
                        selectedSoundscape =
                            if (selectedSoundscape == next) SanctuarySoundscape.STILL_SILENCE
                            else next
                    },
                )

                AloneTimePrimaryActionBlock(
                    ui =
                        AloneTimeActionUiState(
                            store = store,
                            phase = phase,
                            selectedDuration = selectedDuration,
                            motionEnabled = motionEnabled,
                            twilightInk = twilightInk,
                            twilightSecondary = twilightSecondary,
                            lunarGold = lunarGold,
                            unwindDraft = unwindDraft,
                        ),
                    onSelectDuration = { selectedDuration = it },
                    onUnwindDraftChange = { unwindDraft = it },
                    onStart = {
                        breathingGuideOn = true
                        store.startSessionWithDuration(selectedDuration.durationMs)
                    },
                    onLeave = {
                        VipiHaptics.selectionTick(view)
                        breathingGuideOn = false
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
    }

    AloneTimeAuxSheetsHost(
        activeSheet = activeSheet,
        store = store,
        trustedContacts = trustedContacts,
        sheetColors = sheetColors,
        breathingGuideOn = breathingGuideOn,
        activeSoundscape = selectedSoundscape,
        onDismiss = { activeSheet = null },
        onToggleBreathing = {
            VipiHaptics.selectionTick(view)
            breathingGuideOn = !breathingGuideOn
            store.recordShelfOffRampEnjoyed(AloneTimeShelfKind.OFFLINE_HOBBY)
            activeSheet = null
        },
        onCycleSoundscape = {
            VipiHaptics.selectionTick(view)
            val entries = SanctuarySoundscape.entries
            selectedSoundscape = entries[(entries.indexOf(selectedSoundscape) + 1) % entries.size]
            store.recordShelfOffRampEnjoyed(AloneTimeShelfKind.MEDIA_QUEUE)
            activeSheet = null
        },
        onJumpToMeJournal = {
            VipiHaptics.selectionTick(view)
            store.recordShelfOffRampEnjoyed(AloneTimeShelfKind.IMMERSION_BITE)
            activeSheet = null
            store.shelf.items.firstOrNull()?.let(onOpenShelfItem)
            onBackToMe()
        },
    )
}

private data class AloneTimeActionUiState(
    val store: AloneTimeLocalStore,
    val phase: AloneTimePhase,
    val selectedDuration: SanctuaryQuickDuration,
    val motionEnabled: Boolean,
    val twilightInk: Color,
    val twilightSecondary: Color,
    val lunarGold: Color,
    val unwindDraft: String,
)

@Composable
private fun AloneTimeStageTopBar(
    breathingGuideOn: Boolean,
    twilightInk: Color,
    lunarGold: Color,
    onBack: () -> Unit,
    onToggleBreathing: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backDesc = stringResource(R.string.alone_time_back_to_me)
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f), CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                    .semantics {
                        contentDescription = backDesc
                        role = Role.Button
                    }
                    .clickable(onClick = onBack),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = null,
                tint = twilightInk,
                modifier = Modifier.size(20.dp),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (breathingGuideOn) lunarGold.copy(alpha = 0.26f)
                        else Color.White.copy(alpha = 0.12f)
                    )
                    .border(
                        1.dp,
                        if (breathingGuideOn) lunarGold.copy(alpha = 0.7f)
                        else Color.White.copy(alpha = 0.22f),
                        RoundedCornerShape(999.dp),
                    )
                    .clickable(role = Role.Button, onClick = onToggleBreathing)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text(
                text = if (breathingGuideOn) "Breathe · On" else "4-4-6 Breath",
                color = twilightInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AloneTimeAuxSheetsHost(
    activeSheet: AloneTimeAuxSheet?,
    store: AloneTimeLocalStore,
    trustedContacts: List<MeBotContact>,
    sheetColors: co.fallsoft.vipi.mebot.MeThemeResolvedColors,
    breathingGuideOn: Boolean,
    activeSoundscape: SanctuarySoundscape,
    onDismiss: () -> Unit,
    onToggleBreathing: () -> Unit,
    onCycleSoundscape: () -> Unit,
    onJumpToMeJournal: () -> Unit,
) {
    when (activeSheet) {
        AloneTimeAuxSheet.ALLOW_THROUGH -> {
            ModalBottomSheet(
                onDismissRequest = onDismiss,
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
                onDismissRequest = onDismiss,
                containerColor = sheetColors.surface,
                contentColor = sheetColors.ink,
            ) {
                AloneTimeQuietIdeasSheetContent(
                    store = store,
                    colors = sheetColors,
                    breathingGuideOn = breathingGuideOn,
                    activeSoundscape = activeSoundscape,
                    onToggleBreathing = onToggleBreathing,
                    onCycleSoundscape = onCycleSoundscape,
                    onJumpToMeJournal = onJumpToMeJournal,
                )
            }
        }
        null -> Unit
    }
}

@Composable
private fun AloneTimePrimaryActionBlock(
    ui: AloneTimeActionUiState,
    onSelectDuration: (SanctuaryQuickDuration) -> Unit,
    onUnwindDraftChange: (String) -> Unit,
    onStart: () -> Unit,
    onLeave: () -> Unit,
    onCompleteUnwind: () -> Unit,
) {
    val store = ui.store
    val phase = ui.phase
    val selectedDuration = ui.selectedDuration
    val motionEnabled = ui.motionEnabled
    val twilightInk = ui.twilightInk
    val twilightSecondary = ui.twilightSecondary
    val lunarGold = ui.lunarGold
    val unwindDraft = ui.unwindDraft
    val view = LocalView.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!phase.isSanctuaryActive) {
            SanctuaryDurationPillRow(
                selected = selectedDuration,
                onSelect = onSelectDuration,
            )
            SanctuaryHoldToEnterOrb(
                label = "Hold to enter",
                hint = "Silences non-VIP calls & pings for ${selectedDuration.label}",
                lunarGold = lunarGold,
                motionEnabled = motionEnabled,
                onCommit = onStart,
            )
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
                        contentColor = Color(0xFF221A30L),
                    ),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.defaultMinSize(minWidth = 156.dp, minHeight = 48.dp),
            ) {
                Text(stringResource(R.string.alone_time_unwind_done_cta))
            }
        } else {
            Text(
                text = "Non-VIP pings are gently held",
                color = twilightSecondary,
                fontSize = 13.sp,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.defaultMinSize(minWidth = 132.dp, minHeight = 48.dp)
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
    breathingGuideOn: Boolean,
    activeSoundscape: SanctuarySoundscape,
    onToggleBreathing: () -> Unit,
    onCycleSoundscape: () -> Unit,
    onJumpToMeJournal: () -> Unit,
) {
    val ledger = store.momentsLedger
    val totalOffRamps =
        ledger.mediaOffRampsEnjoyed + ledger.offlineHobbiesEnjoyed + ledger.immersionBitesEnjoyed
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.alone_time_quiet_ideas),
            color = colors.ink,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
        )
        SanctuaryInteractiveIdeaCard(
            glyph = "🌬",
            title =
                if (breathingGuideOn) "Pause 4-4-6 breathing guide"
                else "Start 4-4-6 breathing guide",
            subtitle = "Inhale 4s · Hold 4s · Exhale 6s with gentle haptics",
            accent = colors.ink,
            onClick = onToggleBreathing,
        )
        SanctuaryInteractiveIdeaCard(
            glyph = activeSoundscape.glyph,
            title = "Switch soundscape (${activeSoundscape.label})",
            subtitle = "Rain on paper roof · Warm hearth · Night breeze · Silence",
            accent = colors.ink,
            onClick = onCycleSoundscape,
        )
        SanctuaryInteractiveIdeaCard(
            glyph = "✎",
            title = "Write in your “Me” journal",
            subtitle = "Save a quiet thought privately before returning",
            accent = colors.ink,
            onClick = onJumpToMeJournal,
        )
        HorizontalDivider(
            thickness = 0.5.dp,
            color = colors.separator.copy(alpha = 0.55f),
            modifier = Modifier.padding(vertical = 4.dp),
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
