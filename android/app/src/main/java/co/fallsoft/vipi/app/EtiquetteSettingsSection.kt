package co.fallsoft.vipi.app

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.LocalRoutineStore
import co.fallsoft.vipi.chat.formatEtiquetteTime
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.LocalRoutineException
import co.fallsoft.vipi.etiquette.LocalRoutineExceptionKind
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.etiquette.WeekdayMask
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private class EditableRoutineState {
    var loaded by mutableStateOf(false)
    var downtimeEnabled by mutableStateOf(false)
    var downtimeStartMin by mutableIntStateOf(23 * 60)
    var downtimeEndMin by mutableIntStateOf(7 * 60)
    var focusEnabled by mutableStateOf(false)
    var focusStartMin by mutableIntStateOf(9 * 60)
    var focusEndMin by mutableIntStateOf(12 * 60)
    var lunchEnabled by mutableStateOf(false)
    var lunchStartMin by mutableIntStateOf(12 * 60 + 30)
    var lunchEndMin by mutableIntStateOf(13 * 60 + 30)
    var afterWorkEnabled by mutableStateOf(false)
    var afterWorkStartMin by mutableIntStateOf(18 * 60)
    var afterWorkEndMin by mutableIntStateOf(19 * 60)
    var shareRoutine by mutableStateOf(true)
    var serverQuietWindow by mutableStateOf(false)
    var urgentKnockEnabled by mutableStateOf(false)
    var activeException by mutableStateOf<LocalRoutineException?>(null)
    var saveError by mutableStateOf(false)

    fun applyFromSchedule(schedule: LocalRoutineSchedule, urgentKnock: Boolean) {
        shareRoutine = schedule.shareRoutineHint
        serverQuietWindow = schedule.serverQuietWindowEnabled
        activeException = schedule.exception
        urgentKnockEnabled = urgentKnock
        val dt = schedule.blocks.firstOrNull { it.kind == RoutineWindowKind.DOWNTIME }
        downtimeEnabled = dt != null
        if (dt != null) {
            downtimeStartMin = dt.startMin
            downtimeEndMin = dt.endMin
        }
        val fc = schedule.blocks.firstOrNull { it.kind == RoutineWindowKind.FOCUS }
        focusEnabled = fc != null
        if (fc != null) {
            focusStartMin = fc.startMin
            focusEndMin = fc.endMin
        }
        val ln = schedule.blocks.firstOrNull { it.kind == RoutineWindowKind.LUNCH }
        lunchEnabled = ln != null
        if (ln != null) {
            lunchStartMin = ln.startMin
            lunchEndMin = ln.endMin
        }
        val aw = schedule.blocks.firstOrNull { it.kind == RoutineWindowKind.AFTER_WORK }
        afterWorkEnabled = aw != null
        if (aw != null) {
            afterWorkStartMin = aw.startMin
            afterWorkEndMin = aw.endMin
        }
        loaded = true
    }

    fun buildSchedule(tz: String = ZoneId.systemDefault().id): LocalRoutineSchedule {
        val blocks = buildList {
            if (downtimeEnabled && downtimeStartMin != downtimeEndMin) {
                add(
                    LocalRoutineBlock(
                        id = "downtime",
                        kind = RoutineWindowKind.DOWNTIME,
                        zone = VipiTownZone.SLEEPING,
                        vibe = VipiTownVibe.QUIET,
                        days = WeekdayMask.ALL_DAYS,
                        startMin = downtimeStartMin,
                        endMin = downtimeEndMin,
                    )
                )
            }
            if (focusEnabled && focusStartMin != focusEndMin) {
                add(
                    LocalRoutineBlock(
                        id = "focus",
                        kind = RoutineWindowKind.FOCUS,
                        zone = VipiTownZone.WORK,
                        vibe = VipiTownVibe.FOCUS,
                        days = WeekdayMask.WEEKDAYS,
                        startMin = focusStartMin,
                        endMin = focusEndMin,
                    )
                )
            }
            if (lunchEnabled && lunchStartMin != lunchEndMin) {
                add(
                    LocalRoutineBlock(
                        id = "lunch",
                        kind = RoutineWindowKind.LUNCH,
                        zone = VipiTownZone.CAFE,
                        vibe = VipiTownVibe.RELAXED,
                        days = WeekdayMask.WEEKDAYS,
                        startMin = lunchStartMin,
                        endMin = lunchEndMin,
                    )
                )
            }
            if (afterWorkEnabled && afterWorkStartMin != afterWorkEndMin) {
                add(
                    LocalRoutineBlock(
                        id = "after_work",
                        kind = RoutineWindowKind.AFTER_WORK,
                        zone = VipiTownZone.HOME,
                        vibe = VipiTownVibe.OPEN_DOOR,
                        days = WeekdayMask.WEEKDAYS,
                        startMin = afterWorkStartMin,
                        endMin = afterWorkEndMin,
                    )
                )
            }
        }
        return LocalRoutineSchedule(
            tz = tz,
            blocks = blocks,
            shareRoutineHint = shareRoutine,
            serverQuietWindowEnabled = serverQuietWindow,
            exception = activeException,
        )
    }
}

private data class PendingTimeEdit(
    val titleRes: Int,
    val initialMinutes: Int,
    val onConfirm: (Int) -> Unit,
)

/**
 * Unified on-device routine, 1-tap tonight pause, privacy-rounded friend sharing, opt-in 60-min UTC
 * server quiet window, and VIP urgent-knock controls surfaced inside [PrivacySettingsSection].
 */
@Composable
internal fun EtiquetteSettingsSection(chat: ChatSession, vault: MessageVault) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(context)
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val scope = rememberCoroutineScope()
    val writeMutex = remember(vault) { Mutex() }
    val state = remember(vault) { EditableRoutineState() }
    var showServerQuietDisclosure by rememberSaveable { mutableStateOf(false) }
    var pendingTimeEdit by remember { mutableStateOf<PendingTimeEdit?>(null) }

    LaunchedEffect(vault, chat.revision) {
        val config =
            withContext(Dispatchers.IO) {
                suspendRunCatching { LocalRoutineStore.readConfig(vault) }.getOrNull()
            }
        if (config != null) {
            state.applyFromSchedule(config.schedule, config.globalUrgentKnockEnabled)
        } else {
            state.loaded = true
        }
    }

    fun persistCurrentSchedule() {
        val schedule = state.buildSchedule()
        state.saveError = false
        scope.launch {
            val ok = writeMutex.withLock { chat.saveLocalRoutineScheduleAsync(schedule) }
            if (!ok) state.saveError = true
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Text(
            stringResource(R.string.etiquette_settings_daily_routine),
            style = MaterialTheme.typography.labelLarge,
            color = secondary,
            modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
        )
        HorizontalDivider()

        EtiquetteQuickPauseRow(
            chat = chat,
            state = state,
            locale = locale,
            is24Hour = is24Hour,
            onPersist = ::persistCurrentSchedule,
        )

        EtiquetteRoutineBlocksGroup(
            state = state,
            locale = locale,
            is24Hour = is24Hour,
            onPersist = ::persistCurrentSchedule,
            onRequestTimeEdit = { pendingTimeEdit = it },
        )
        Text(
            stringResource(R.string.etiquette_settings_daily_routine_detail),
            style = MaterialTheme.typography.bodySmall,
            color = secondary,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        EtiquettePrivacyAndVipToggles(
            chat = chat,
            state = state,
            writeMutex = writeMutex,
            onShowServerQuietDisclosure = { showServerQuietDisclosure = true },
            onPersistSchedule = ::persistCurrentSchedule,
        )

        if (state.saveError) {
            Text(
                stringResource(R.string.settings_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }

    if (showServerQuietDisclosure) {
        EtiquetteServerQuietDisclosureDialog(
            onConfirm = {
                showServerQuietDisclosure = false
                val previous = state.serverQuietWindow
                state.serverQuietWindow = true
                state.saveError = false
                scope.launch {
                    val ok = writeMutex.withLock { chat.syncServerQuietWindow(true) }
                    if (!ok) {
                        state.serverQuietWindow = previous
                        state.saveError = true
                    }
                }
            },
            onDismiss = { showServerQuietDisclosure = false },
        )
    }

    pendingTimeEdit?.let { edit ->
        EtiquetteTimePickerDialog(
            title = stringResource(edit.titleRes),
            initialMinutes = edit.initialMinutes,
            is24Hour = is24Hour,
            onConfirm = { picked ->
                pendingTimeEdit = null
                edit.onConfirm(picked)
            },
            onDismiss = { pendingTimeEdit = null },
        )
    }
}

@Composable
private fun EtiquetteQuickPauseRow(
    chat: ChatSession,
    state: EditableRoutineState,
    locale: Locale,
    is24Hour: Boolean,
    onPersist: () -> Unit,
) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val nowMs = chat.effectiveServerNowMs
    val activePause = state.activeException?.takeIf { it.expiresAtMs > nowMs }

    if (activePause != null) {
        val endClock = formatEtiquetteTime(activePause.expiresAtMs, null, locale, is24Hour, nowMs)
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.etiquette_settings_routine_paused),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    stringResource(R.string.etiquette_settings_resumes_at, endClock),
                    style = MaterialTheme.typography.bodySmall,
                    color = secondary,
                )
            }
            TextButton(
                enabled = state.loaded,
                onClick = {
                    state.activeException = null
                    onPersist()
                },
                modifier = Modifier.testTag("etiquette-resume-routine"),
            ) {
                Text(stringResource(R.string.etiquette_settings_resume_action))
            }
        }
    } else {
        OutlinedButton(
            enabled = state.loaded,
            onClick = {
                state.activeException =
                    LocalRoutineException(
                        kind = LocalRoutineExceptionKind.PAUSE_ROUTINE,
                        zone = VipiTownZone.HOME,
                        vibe = VipiTownVibe.AROUND,
                        expiresAtMs = chat.effectiveServerNowMs + 6L * 3_600_000L,
                    )
                onPersist()
            },
            modifier =
                Modifier.fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp)
                    .testTag("etiquette-pause-tonight"),
        ) {
            Icon(Icons.Outlined.Bedtime, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.etiquette_settings_pause_tonight))
        }
    }
    Text(
        stringResource(R.string.etiquette_settings_pause_detail),
        style = MaterialTheme.typography.bodySmall,
        color = secondary,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

private data class BlockRowSpec(
    val title: String,
    val subtitle: String,
    val checked: Boolean,
    val enabled: Boolean,
    val startMin: Int,
    val endMin: Int,
    val tag: String,
)

@Composable
private fun EtiquetteRoutineBlocksGroup(
    state: EditableRoutineState,
    locale: Locale,
    is24Hour: Boolean,
    onPersist: () -> Unit,
    onRequestTimeEdit: (PendingTimeEdit) -> Unit,
) {
    EtiquetteBlockEditorRow(
        spec =
            BlockRowSpec(
                title = stringResource(R.string.etiquette_block_downtime),
                subtitle = stringResource(R.string.etiquette_block_downtime_sub),
                checked = state.downtimeEnabled,
                enabled = state.loaded,
                startMin = state.downtimeStartMin,
                endMin = state.downtimeEndMin,
                tag = "etiquette-block-downtime",
            ),
        locale = locale,
        is24Hour = is24Hour,
        onToggle = {
            state.downtimeEnabled = it
            onPersist()
        },
        onEditStart = {
            onRequestTimeEdit(
                PendingTimeEdit(R.string.etiquette_block_starts, state.downtimeStartMin) { mins ->
                    if (mins != state.downtimeEndMin) {
                        state.downtimeStartMin = mins
                        onPersist()
                    }
                }
            )
        },
        onEditEnd = {
            onRequestTimeEdit(
                PendingTimeEdit(R.string.etiquette_block_ends, state.downtimeEndMin) { mins ->
                    if (mins != state.downtimeStartMin) {
                        state.downtimeEndMin = mins
                        onPersist()
                    }
                }
            )
        },
    )
    EtiquetteBlockEditorRow(
        spec =
            BlockRowSpec(
                title = stringResource(R.string.etiquette_block_focus),
                subtitle = stringResource(R.string.etiquette_block_focus_sub),
                checked = state.focusEnabled,
                enabled = state.loaded,
                startMin = state.focusStartMin,
                endMin = state.focusEndMin,
                tag = "etiquette-block-focus",
            ),
        locale = locale,
        is24Hour = is24Hour,
        onToggle = {
            state.focusEnabled = it
            onPersist()
        },
        onEditStart = {
            onRequestTimeEdit(
                PendingTimeEdit(R.string.etiquette_block_starts, state.focusStartMin) { mins ->
                    if (mins != state.focusEndMin) {
                        state.focusStartMin = mins
                        onPersist()
                    }
                }
            )
        },
        onEditEnd = {
            onRequestTimeEdit(
                PendingTimeEdit(R.string.etiquette_block_ends, state.focusEndMin) { mins ->
                    if (mins != state.focusStartMin) {
                        state.focusEndMin = mins
                        onPersist()
                    }
                }
            )
        },
    )
    EtiquetteBlockEditorRow(
        spec =
            BlockRowSpec(
                title = stringResource(R.string.etiquette_row_lunch),
                subtitle = stringResource(R.string.etiquette_block_open_window_sub),
                checked = state.lunchEnabled,
                enabled = state.loaded,
                startMin = state.lunchStartMin,
                endMin = state.lunchEndMin,
                tag = "etiquette-block-lunch",
            ),
        locale = locale,
        is24Hour = is24Hour,
        onToggle = {
            state.lunchEnabled = it
            onPersist()
        },
        onEditStart = {
            onRequestTimeEdit(
                PendingTimeEdit(R.string.etiquette_block_starts, state.lunchStartMin) { mins ->
                    if (mins != state.lunchEndMin) {
                        state.lunchStartMin = mins
                        onPersist()
                    }
                }
            )
        },
        onEditEnd = {
            onRequestTimeEdit(
                PendingTimeEdit(R.string.etiquette_block_ends, state.lunchEndMin) { mins ->
                    if (mins != state.lunchStartMin) {
                        state.lunchEndMin = mins
                        onPersist()
                    }
                }
            )
        },
    )
    EtiquetteBlockEditorRow(
        spec =
            BlockRowSpec(
                title = stringResource(R.string.etiquette_row_after_work),
                subtitle = stringResource(R.string.etiquette_block_open_window_sub),
                checked = state.afterWorkEnabled,
                enabled = state.loaded,
                startMin = state.afterWorkStartMin,
                endMin = state.afterWorkEndMin,
                tag = "etiquette-block-after-work",
            ),
        locale = locale,
        is24Hour = is24Hour,
        onToggle = {
            state.afterWorkEnabled = it
            onPersist()
        },
        onEditStart = {
            onRequestTimeEdit(
                PendingTimeEdit(R.string.etiquette_block_starts, state.afterWorkStartMin) { mins ->
                    if (mins != state.afterWorkEndMin) {
                        state.afterWorkStartMin = mins
                        onPersist()
                    }
                }
            )
        },
        onEditEnd = {
            onRequestTimeEdit(
                PendingTimeEdit(R.string.etiquette_block_ends, state.afterWorkEndMin) { mins ->
                    if (mins != state.afterWorkStartMin) {
                        state.afterWorkEndMin = mins
                        onPersist()
                    }
                }
            )
        },
    )
}

@Composable
private fun EtiquetteBlockEditorRow(
    spec: BlockRowSpec,
    locale: Locale,
    is24Hour: Boolean,
    onToggle: (Boolean) -> Unit,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit,
) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .testTag(spec.tag)
                .toggleable(
                    spec.checked,
                    enabled = spec.enabled,
                    role = Role.Switch,
                    onValueChange = { if (spec.enabled) onToggle(it) },
                )
                .heightIn(min = 52.dp)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(spec.title, style = MaterialTheme.typography.bodyLarge)
                Text(spec.subtitle, style = MaterialTheme.typography.bodySmall, color = secondary)
            }
            Switch(spec.checked, onCheckedChange = null, enabled = spec.enabled)
        }
        if (spec.checked) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    enabled = spec.enabled,
                    onClick = onEditStart,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("${spec.tag}-start"),
                ) {
                    Text(formatMinuteOfDay(spec.startMin, locale, is24Hour))
                }
                Text(
                    stringResource(R.string.etiquette_block_time_to),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondary,
                )
                OutlinedButton(
                    enabled = spec.enabled,
                    onClick = onEditEnd,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("${spec.tag}-end"),
                ) {
                    Text(formatMinuteOfDay(spec.endMin, locale, is24Hour))
                }
            }
        }
    }
}

@Composable
private fun EtiquettePrivacyAndVipToggles(
    chat: ChatSession,
    state: EditableRoutineState,
    writeMutex: Mutex,
    onShowServerQuietDisclosure: () -> Unit,
    onPersistSchedule: () -> Unit,
) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val scope = rememberCoroutineScope()

    EtiquetteToggleRow(
        title = stringResource(R.string.etiquette_settings_share_routine),
        checked = state.shareRoutine,
        enabled = state.loaded,
        tag = "settings-share-routine",
    ) { value ->
        if (!state.loaded) return@EtiquetteToggleRow
        state.shareRoutine = value
        onPersistSchedule()
    }
    Text(
        stringResource(R.string.etiquette_settings_share_routine_detail),
        style = MaterialTheme.typography.bodySmall,
        color = secondary,
    )

    EtiquetteToggleRow(
        title = stringResource(R.string.etiquette_settings_server_quiet),
        checked = state.serverQuietWindow,
        enabled = state.loaded,
        tag = "settings-server-quiet-window",
    ) { value ->
        if (!state.loaded) return@EtiquetteToggleRow
        if (value) {
            onShowServerQuietDisclosure()
        } else {
            val previous = state.serverQuietWindow
            state.serverQuietWindow = false
            state.saveError = false
            scope.launch {
                val ok = writeMutex.withLock { chat.syncServerQuietWindow(false) }
                if (!ok) {
                    state.serverQuietWindow = previous
                    state.saveError = true
                }
            }
        }
    }
    Text(
        stringResource(R.string.etiquette_settings_server_quiet_detail),
        style = MaterialTheme.typography.bodySmall,
        color = secondary,
    )

    EtiquetteToggleRow(
        title = stringResource(R.string.etiquette_settings_urgent_knock),
        checked = state.urgentKnockEnabled,
        enabled = state.loaded,
        tag = "etiquette-urgent-knock-toggle",
    ) { value ->
        if (!state.loaded) return@EtiquetteToggleRow
        val previous = state.urgentKnockEnabled
        state.urgentKnockEnabled = value
        state.saveError = false
        scope.launch {
            val ok = writeMutex.withLock { chat.setGlobalUrgentKnockEnabledAsync(value) }
            if (!ok) {
                state.urgentKnockEnabled = previous
                state.saveError = true
            }
        }
    }
    Text(
        stringResource(R.string.etiquette_settings_urgent_knock_detail),
        style = MaterialTheme.typography.bodySmall,
        color = secondary,
    )
}

@Composable
private fun EtiquetteServerQuietDisclosureDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.etiquette_server_quiet_disclosure_title)) },
        text = { Text(stringResource(R.string.etiquette_server_quiet_disclosure_body)) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("settings-server-quiet-confirm"),
            ) {
                Text(stringResource(R.string.etiquette_server_quiet_disclosure_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_action)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EtiquetteTimePickerDialog(
    title: String,
    initialMinutes: Int,
    is24Hour: Boolean,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val clamped = initialMinutes.coerceIn(0, 1439)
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

@Composable
private fun EtiquetteToggleRow(
    title: String,
    checked: Boolean,
    tag: String,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .testTag(tag)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 52.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

private fun formatMinuteOfDay(minuteOfDay: Int, locale: Locale, is24Hour: Boolean): String {
    val clamped = if (minuteOfDay == 1440) 0 else minuteOfDay.coerceIn(0, 1439)
    val time = LocalTime.of(clamped / 60, clamped % 60)
    val pattern = if (is24Hour) "HH:mm" else "h:mm a"
    return DateTimeFormatter.ofPattern(pattern, locale).format(time)
}
