package co.fallsoft.vipi.alonetime

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mebot.MeSpaceAppTheme
import co.fallsoft.vipi.ui.LocalIsActiveSpatialFloor
import co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.util.Locale
import kotlinx.coroutines.delay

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

internal fun formatSanctuaryCountdown(totalSeconds: Int): String {
    val remSec = totalSeconds.coerceAtLeast(0)
    val hours = remSec / 3_600
    val mins = (remSec % 3_600) / 60
    val secs = remSec % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

/**
 * Full-screen serene Alone time room (Floor `-1` trailing):
 * - Full-bleed breathing twilight atmosphere shifting softly with the ambient sound.
 * - Single centered halo + resting character pose + quiet countdown ring + one begin/end toggle.
 * - Minimal top-right dismiss `×`, calm duration pills (`15m · 30m · 1h · 2h`), and subtle sound
 *   selector (`Rain · Hearth · Breeze · Silence`).
 * - Reachability exceptions live separately inside Routine & Sounds (Floor `-2`) / Etiquette.
 */
@Composable
fun AloneTimeSanctuarySheet(
    store: AloneTimeLocalStore,
    theme: MeSpaceAppTheme = MeSpaceAppTheme.GUAVA_CREAM,
    onBackToMe: () -> Unit = {},
    onForwardUnwindNoteToMe: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    restingCharacterContent: @Composable () -> Unit = {},
) {
    StatusBarHeaderAppearanceEffect(isDarkHeader = true)
    remember(theme) { theme.resolveColors(sanctuaryDesaturated = true) }
    val motionEnabled = rememberVipiMotionEnabled()
    val isFloorActive = LocalIsActiveSpatialFloor.current
    val view = LocalView.current
    val twilightInk = Color(0xFFFFF8EEL)

    var unwindDraft by rememberSaveable { mutableStateOf("") }
    var selectedDuration by rememberSaveable { mutableStateOf(SanctuaryQuickDuration.M15) }
    var selectedSoundscape by rememberSaveable {
        mutableStateOf(SanctuarySoundscape.STILL_SILENCE)
    }

    val isStarted =
        rememberSanctuaryAmbientAudioEffect(
            selectedSoundscape = selectedSoundscape,
            isFloorActive = isFloorActive,
        )

    val phase = store.sessionState.phase
    val isRunning = phase == AloneTimePhase.ACTIVE || phase == AloneTimePhase.QUICK_CHECK_PASS
    val isReflecting = phase == AloneTimePhase.RE_ENTRY_REFLECTION
    val isActive = phase.isSanctuaryActive

    var nowTickMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isRunning, isFloorActive, isStarted, store) {
        if (!isRunning || !isFloorActive || !isStarted) return@LaunchedEffect
        while (true) {
            val now = System.currentTimeMillis()
            nowTickMs = now
            store.advanceClock(nowMs = now)
            delay(1_000L)
        }
    }

    var breathElapsedMs by remember { mutableLongStateOf(0L) }
    var lastBreathPhase by remember { mutableStateOf(SanctuaryBreathPhase.INHALE) }
    val animateBreath = isRunning && motionEnabled && isFloorActive && isStarted
    LaunchedEffect(animateBreath) {
        if (!animateBreath) return@LaunchedEffect
        val startMs = System.currentTimeMillis() - breathElapsedMs
        while (true) {
            breathElapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            val nextPhase = SanctuaryBreathEngine.sample(breathElapsedMs).phase
            if (nextPhase != lastBreathPhase) {
                lastBreathPhase = nextPhase
                VipiHaptics.selectionTick(view)
            }
            delay(33L)
        }
    }

    val breathFrame =
        if (animateBreath) SanctuaryBreathEngine.sample(breathElapsedMs)
        else if (isRunning) SanctuaryBreathEngine.sample(2_000L)
        else SanctuaryBreathFrame(SanctuaryBreathPhase.INHALE, 0f, 0.94f, 0.04f, 0.24f, 4)

    val palette =
        remember(selectedSoundscape) {
            SanctuaryAtmospherePalettes.forSoundscape(selectedSoundscape)
        }
    val displayTimeLabel =
        formatSanctuaryCountdown(
            if (isRunning) store.remainingSessionSeconds(nowTickMs)
            else selectedDuration.minutes * 60
        )
    val statusWord =
        when {
            isReflecting -> "Welcome back"
            isRunning && animateBreath -> breathFrame.phase.label
            else -> "Quiet"
        }
    val progressFraction = if (isRunning) store.remainingSessionFraction(nowTickMs) else 1f

    Box(modifier = modifier.fillMaxSize().testTag("alone-time-sanctuary")) {
        SanctuaryFullBleedAtmosphereCanvas(
            soundscape = selectedSoundscape,
            breathFrame = breathFrame,
            motionEnabled = motionEnabled,
        )
        AloneTimeSanctuaryForeground(
            state =
                AloneTimeForegroundState(
                    twilightInk = twilightInk,
                    accentColor = palette.haloAccent,
                    breathFrame = breathFrame,
                    isRunning = isRunning,
                    isReflecting = isReflecting,
                    isActive = isActive,
                    progressFraction = progressFraction,
                    displayTimeLabel = displayTimeLabel,
                    statusWord = statusWord,
                    unwindDraft = unwindDraft,
                    selectedDuration = selectedDuration,
                    selectedSoundscape = selectedSoundscape,
                ),
            restingCharacterContent = restingCharacterContent,
            callbacks =
                AloneTimeForegroundCallbacks(
                    onDismiss = {
                        VipiHaptics.selectionTick(view)
                        onBackToMe()
                    },
                    onDraftChange = { unwindDraft = it },
                    onCompleteReflection = {
                        VipiHaptics.selectionTick(view)
                        store.completeReflectionAndSaveUnwindNote(
                            noteText = unwindDraft,
                            onForwardNoteToMe = onForwardUnwindNoteToMe,
                        )
                        unwindDraft = ""
                    },
                    onToggleRun = {
                        if (isRunning) {
                            VipiHaptics.selectionTick(view)
                            store.earlyExitOneTap()
                        } else {
                            VipiHaptics.voiceLockSnap(view)
                            val now = System.currentTimeMillis()
                            nowTickMs = now
                            breathElapsedMs = 0L
                            lastBreathPhase = SanctuaryBreathPhase.INHALE
                            store.startSessionWithDuration(
                                durationMs = selectedDuration.durationMs,
                                nowMs = now,
                            )
                        }
                    },
                    onSelectDuration = { selectedDuration = it },
                    onSelectSoundscape = { next ->
                        selectedSoundscape =
                            if (selectedSoundscape == next) SanctuarySoundscape.STILL_SILENCE
                            else next
                    },
                ),
        )
    }
}

@Composable
private fun rememberSanctuaryAmbientAudioEffect(
    selectedSoundscape: SanctuarySoundscape,
    isFloorActive: Boolean,
): Boolean {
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
    return isStarted
}

private data class AloneTimeForegroundState(
    val twilightInk: Color,
    val accentColor: Color,
    val breathFrame: SanctuaryBreathFrame,
    val isRunning: Boolean,
    val isReflecting: Boolean,
    val isActive: Boolean,
    val progressFraction: Float,
    val displayTimeLabel: String,
    val statusWord: String,
    val unwindDraft: String,
    val selectedDuration: SanctuaryQuickDuration,
    val selectedSoundscape: SanctuarySoundscape,
)

private data class AloneTimeForegroundCallbacks(
    val onDismiss: () -> Unit,
    val onDraftChange: (String) -> Unit,
    val onCompleteReflection: () -> Unit,
    val onToggleRun: () -> Unit,
    val onSelectDuration: (SanctuaryQuickDuration) -> Unit,
    val onSelectSoundscape: (SanctuarySoundscape) -> Unit,
)

@Composable
private fun AloneTimeSanctuaryForeground(
    state: AloneTimeForegroundState,
    restingCharacterContent: @Composable () -> Unit,
    callbacks: AloneTimeForegroundCallbacks,
) {
    Column(
        modifier =
            Modifier.fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AloneTimeMinimalTopBar(
            twilightInk = state.twilightInk,
            onDismiss = callbacks.onDismiss,
        )

        Spacer(Modifier.weight(1f))

        SanctuaryFocalHalo(
            breathFrame = state.breathFrame,
            isActive = state.isRunning,
            progressFraction = state.progressFraction,
            accentColor = state.accentColor,
            avatarContent = restingCharacterContent,
        )

        Spacer(Modifier.height(18.dp))

        if (!state.isReflecting) {
            Text(
                text = state.displayTimeLabel,
                color = state.twilightInk,
                fontFamily = FontFamily.Serif,
                fontSize = 46.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-1).sp,
                modifier = Modifier.testTag("alone-time-countdown"),
            )
            Spacer(Modifier.height(6.dp))
        }

        Text(
            text = state.statusWord,
            color = state.twilightInk.copy(alpha = 0.72f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Normal,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(26.dp))

        if (state.isReflecting) {
            AloneTimeReflectionBlock(
                unwindDraft = state.unwindDraft,
                accentColor = state.accentColor,
                twilightInk = state.twilightInk,
                onDraftChange = callbacks.onDraftChange,
                onDone = callbacks.onCompleteReflection,
            )
        } else {
            AloneTimePrimaryToggle(
                isRunning = state.isRunning,
                accentColor = state.accentColor,
                twilightInk = state.twilightInk,
                onToggle = callbacks.onToggleRun,
            )
        }

        Spacer(Modifier.weight(1.15f))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AnimatedVisibility(
                visible = !state.isActive,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                SanctuaryDurationPills(
                    selected = state.selectedDuration,
                    accentColor = state.accentColor,
                    onSelect = callbacks.onSelectDuration,
                )
            }
            SanctuarySoundSelector(
                selected = state.selectedSoundscape,
                accentColor = state.accentColor,
                onSelect = callbacks.onSelectSoundscape,
            )
        }
    }
}

@Composable
private fun AloneTimeMinimalTopBar(
    twilightInk: Color,
    onDismiss: () -> Unit,
) {
    val closeDesc = stringResource(R.string.alone_time_back_to_me)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Alone time",
            color = twilightInk.copy(alpha = 0.80f),
            fontFamily = FontFamily.Serif,
            fontSize = 18.sp,
            fontWeight = FontWeight.Normal,
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                    .semantics {
                        contentDescription = closeDesc
                        role = Role.Button
                    }
                    .testTag("alone-time-close")
                    .clickable(onClick = onDismiss),
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = null,
                tint = twilightInk,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun AloneTimePrimaryToggle(
    isRunning: Boolean,
    accentColor: Color,
    twilightInk: Color,
    onToggle: () -> Unit,
) {
    val actionLabel = if (isRunning) "End" else "Begin"
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.size(68.dp)
                .clip(CircleShape)
                .background(if (isRunning) Color.White.copy(alpha = 0.16f) else accentColor)
                .then(
                    if (isRunning) {
                        Modifier.border(1.dp, accentColor.copy(alpha = 0.45f), CircleShape)
                    } else {
                        Modifier
                    }
                )
                .semantics {
                    contentDescription = actionLabel
                    role = Role.Button
                }
                .testTag("alone-time-primary-toggle")
                .clickable(onClick = onToggle),
    ) {
        Icon(
            imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = null,
            tint = if (isRunning) twilightInk else Color(0xFF1E1729L),
            modifier = Modifier.size(32.dp),
        )
    }
}

@Composable
private fun AloneTimeReflectionBlock(
    unwindDraft: String,
    accentColor: Color,
    twilightInk: Color,
    onDraftChange: (String) -> Unit,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        TextField(
            value = unwindDraft,
            onValueChange = onDraftChange,
            singleLine = true,
            placeholder = {
                Text(
                    text = "A short note for later…",
                    color = twilightInk.copy(alpha = 0.48f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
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
                    cursorColor = accentColor,
                ),
            modifier = Modifier.fillMaxWidth(),
        )
        HorizontalDivider(thickness = 0.5.dp, color = accentColor.copy(alpha = 0.34f))
        Button(
            onClick = onDone,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color(0xFF1E1729L),
                ),
            shape = RoundedCornerShape(999.dp),
            modifier =
                Modifier.defaultMinSize(minWidth = 124.dp, minHeight = 48.dp)
                    .testTag("alone-time-reflection-done"),
        ) {
            Text(text = "Done", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
