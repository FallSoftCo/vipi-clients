package co.fallsoft.vipi.app

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.LocalRoutineStore
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.etiquette.LocalRoutineException
import co.fallsoft.vipi.etiquette.LocalRoutineExceptionKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal fun CharacterEtiquetteWizard(
    chat: ChatSession,
    vault: MessageVault,
    meStore: MeSpaceStore? = null,
    expandForFullScreen: Boolean = false,
    onSaved: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val palette = vipiPalette()
    val scope = rememberCoroutineScope()
    val resolvedMeStore = meStore ?: remember { MeSpaceStore.activeInstanceOrNull() }
    val writeMutex = remember(vault) { Mutex() }
    val state = remember(vault) { EtiquetteWizardState() }
    var beatIndex by rememberSaveable { mutableIntStateOf(0) }
    val beat = EtiquetteStoryBeat.fromIndex(beatIndex)
    var showServerDisclosure by rememberSaveable { mutableStateOf(false) }
    var timePickerTarget by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(vault) {
        if (state.loaded) return@LaunchedEffect
        val config =
            withContext(Dispatchers.IO) {
                suspendRunCatching { LocalRoutineStore.readConfig(vault) }.getOrNull()
            }
        if (config != null) {
            state.hydrate(
                config.schedule,
                config.globalUrgentKnockEnabled,
                resolvedMeStore?.horizonRhythm,
            )
        } else {
            state.loaded = true
        }
    }

    fun persistAll(finishCallback: Boolean = false) {
        if (!state.loaded) return
        val schedule = state.toSchedule()
        state.saving = true
        state.saveError = false
        state.savedBanner = false
        resolvedMeStore?.let { store ->
            store.updateHorizonRhythm(
                CelestialRhythmMath.applyToHorizonRhythm(
                    base = store.horizonRhythm,
                    wakeMin = state.wakeMin,
                    sleepMin = state.sleepMin,
                    slowerWeekends = state.slowerWeekends,
                    gentleFriendChimes = state.gentleFriendChimes,
                )
            )
        }
        scope.launch {
            val ok = writeMutex.withLock {
                chat.saveLocalRoutineScheduleAsync(schedule, state.urgentKnockEnabled)
            }
            state.saving = false
            if (ok) {
                state.savedBanner = true
                VipiHaptics.selectionTick(view)
                if (finishCallback) onSaved?.invoke()
            } else {
                state.saveError = true
                VipiHaptics.actionReject(view)
            }
        }
    }

    fun syncServerQuiet(enabled: Boolean) {
        val prev = state.serverQuietWindow
        state.serverQuietWindow = enabled
        state.savedBanner = false
        state.saveError = false
        val scheduleSnapshot = state.toSchedule()
        scope.launch {
            val ok = writeMutex.withLock {
                if (enabled) {
                    val savedSchedule =
                        chat.saveLocalRoutineScheduleAsync(
                            scheduleSnapshot,
                            state.urgentKnockEnabled,
                        )
                    if (!savedSchedule) return@withLock false
                }
                chat.syncServerQuietWindow(enabled)
            }
            if (!ok) {
                state.serverQuietWindow = prev
                state.saveError = true
            }
        }
    }

    fun syncUrgentKnock(enabled: Boolean) {
        val prev = state.urgentKnockEnabled
        state.urgentKnockEnabled = enabled
        state.saveError = false
        scope.launch {
            val ok = writeMutex.withLock { chat.setGlobalUrgentKnockEnabledAsync(enabled) }
            if (!ok) {
                state.urgentKnockEnabled = prev
                state.saveError = true
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("character-etiquette-wizard"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        WizardStepHeader(beat) { next ->
            VipiHaptics.selectionTick(view)
            beatIndex = next.index
        }
        if (expandForFullScreen) {
            Spacer(Modifier.height(8.dp))
        }
        EtiquetteBeatStage(
            beat = beat,
            chat = chat,
            state = state,
            onOpenTimePicker = { timePickerTarget = it },
            onToggleShareRoutine = {
                state.shareRoutineHint = it
                state.savedBanner = false
                persistAll()
            },
            onToggleServerQuiet = {
                if (it) showServerDisclosure = true else syncServerQuiet(false)
            },
            onToggleUrgentKnock = ::syncUrgentKnock,
            onPersistAll = ::persistAll,
        )
        if (state.saveError) {
            Text(
                stringResource(R.string.settings_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = palette.failed,
            )
        }
        if (state.savedBanner && beat == EtiquetteStoryBeat.HORIZON_PREVIEW) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.practiceFill,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Outlined.Check,
                        null,
                        tint = palette.practiceInk,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        "Routine saved",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.practiceInk,
                    )
                }
            }
        }
        if (expandForFullScreen) {
            Spacer(Modifier.height(10.dp))
        }
        WizardNavFooter(beat) { target ->
            VipiHaptics.selectionTick(view)
            beatIndex = target.index
        }
    }

    if (showServerDisclosure) {
        AlertDialog(
            onDismissRequest = { showServerDisclosure = false },
            title = { Text(stringResource(R.string.etiquette_server_quiet_disclosure_title)) },
            text = {
                co.fallsoft.vipi.ui.VipiBrandText(
                    stringResource(R.string.etiquette_server_quiet_disclosure_body)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showServerDisclosure = false
                        syncServerQuiet(true)
                    },
                    modifier = Modifier.testTag("settings-server-quiet-confirm"),
                ) {
                    Text(stringResource(R.string.etiquette_server_quiet_disclosure_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showServerDisclosure = false }) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
        )
    }

    timePickerTarget?.let { which ->
        val isWake = which == "wake"
        EtiquetteWizardTimePickerDialog(
            title = if (isWake) "Morning Wake" else "Night Sleep",
            initialMinutes = if (isWake) state.wakeMin else state.sleepMin,
            is24Hour = DateFormat.is24HourFormat(context),
            onConfirm = { picked ->
                timePickerTarget = null
                val snapped = CelestialRhythmMath.snapMinute(picked, 15)
                if (isWake) state.wakeMin = snapped else state.sleepMin = snapped
                state.savedBanner = false
            },
            onDismiss = { timePickerTarget = null },
        )
    }
}

@Composable
private fun EtiquetteBeatStage(
    beat: EtiquetteStoryBeat,
    chat: ChatSession,
    state: EtiquetteWizardState,
    onOpenTimePicker: (String) -> Unit,
    onToggleShareRoutine: (Boolean) -> Unit,
    onToggleServerQuiet: (Boolean) -> Unit,
    onToggleUrgentKnock: (Boolean) -> Unit,
    onPersistAll: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(context)
    val motionEnabled = rememberVipiMotionEnabled()
    AnimatedContent(
        targetState = beat,
        transitionSpec = {
            if (!motionEnabled) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            else {
                val dir = if (targetState.index >= initialState.index) 1 else -1
                (fadeIn(tween(180)) + slideInHorizontally { dir * it / 8 }) togetherWith
                    (fadeOut(tween(140)) + slideOutHorizontally { -dir * it / 8 })
            }
        },
        label = "etiquette-story-beat",
    ) { activeBeat ->
        when (activeBeat) {
            EtiquetteStoryBeat.SUN_AND_MOON ->
                BeatSunAndMoonContent(
                    state,
                    locale,
                    is24Hour,
                    { onOpenTimePicker("wake") },
                    { onOpenTimePicker("sleep") },
                )
            EtiquetteStoryBeat.QUIET_HOLDS ->
                BeatQuietHoldsContent(
                    state,
                    locale,
                    is24Hour,
                    onToggleShareRoutine,
                    onToggleServerQuiet,
                )
            EtiquetteStoryBeat.WHO_CAN_KNOCK ->
                BeatWhoCanKnockContent(
                    state,
                    {
                        state.slowerWeekends = it
                        state.savedBanner = false
                    },
                    {
                        state.gentleFriendChimes = it
                        state.savedBanner = false
                    },
                    onToggleUrgentKnock,
                )
            EtiquetteStoryBeat.HORIZON_PREVIEW ->
                BeatHorizonPreviewContent(
                    chat = chat,
                    state = state,
                    locale = locale,
                    is24Hour = is24Hour,
                    onPauseTonight = {
                        state.activeException =
                            LocalRoutineException(
                                kind = LocalRoutineExceptionKind.PAUSE_ROUTINE,
                                zone = VipiTownZone.HOME,
                                vibe = VipiTownVibe.AROUND,
                                expiresAtMs = chat.effectiveServerNowMs + 6L * 3_600_000L,
                            )
                        onPersistAll(false)
                    },
                    onResumeRoutine = {
                        state.activeException = null
                        onPersistAll(false)
                    },
                    onSaveMyRhythm = { onPersistAll(true) },
                )
        }
    }
}

@Composable
private fun WizardStepHeader(
    currentBeat: EtiquetteStoryBeat,
    onJump: (EtiquetteStoryBeat) -> Unit,
) {
    val palette = vipiPalette()
    val p = EtiquetteArtworkPalette
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EtiquetteStoryBeat.entries.forEach { step ->
                val active = step == currentBeat
                Box(
                    modifier =
                        Modifier.weight(if (active) 1.7f else 1f)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    active -> p.SunGold
                                    step.index < currentBeat.index ->
                                        p.DuskCoral.copy(alpha = 0.72f)
                                    else -> palette.separator.copy(alpha = 0.6f)
                                }
                            )
                            .clickable(role = Role.Tab) { onJump(step) }
                            .semantics { contentDescription = "${step.index + 1}. ${step.label}" }
                            .testTag("etiquette-wizard-dot-${step.index}")
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                currentBeat.headline,
                fontFamily = FontFamily.Serif,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${currentBeat.index + 1} / ${EtiquetteStoryBeat.entries.size}",
                style = MaterialTheme.typography.labelMedium,
                color = palette.secondary,
            )
        }
    }
}

@Composable
private fun WizardNavFooter(beat: EtiquetteStoryBeat, onStep: (EtiquetteStoryBeat) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (beat.index > 0) {
            TextButton(
                onClick = { onStep(beat.previous()) },
                modifier = Modifier.testTag("etiquette-wizard-back"),
            ) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Back")
            }
        } else Spacer(Modifier.width(1.dp))
        if (beat != EtiquetteStoryBeat.HORIZON_PREVIEW) {
            Button(
                onClick = { onStep(beat.next()) },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("etiquette-wizard-next"),
            ) {
                Text("Next")
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    null,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EtiquetteWizardTimePickerDialog(
    title: String,
    initialMinutes: Int,
    is24Hour: Boolean,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val clamped = CelestialRhythmMath.clampMinuteOfDay(initialMinutes)
    val pickerState =
        rememberTimePickerState(
            initialHour = clamped / 60,
            initialMinute = clamped % 60,
            is24Hour = is24Hour,
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = pickerState) },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(pickerState.hour * 60 + pickerState.minute) },
                modifier = Modifier.testTag("etiquette-time-picker-confirm"),
            ) {
                Text(stringResource(R.string.etiquette_time_picker_done))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_action)) }
        },
    )
}
