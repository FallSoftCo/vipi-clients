package co.fallsoft.vipi.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.media.CustomSoundAudioEngine
import co.fallsoft.vipi.media.CustomSoundPreset
import co.fallsoft.vipi.media.CustomSoundRecorder
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.notifications.StoredSoundDescriptor
import co.fallsoft.vipi.sounds.CustomSoundGlobalPolicy
import co.fallsoft.vipi.sounds.CustomSoundPeerOverride
import co.fallsoft.vipi.sounds.CustomSoundSlot
import co.fallsoft.vipi.sounds.CustomSoundsPolicy
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed class CustomSoundSheetScope {
    data object Personal : CustomSoundSheetScope()

    data class DirectPeer(val peer: UUID, val peerName: String) : CustomSoundSheetScope()

    data class Group(val groupId: UUID, val groupTitle: String) : CustomSoundSheetScope()
}

@Composable
internal fun CustomSoundSettingsSection(chat: ChatSession, vault: MessageVault) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val scope = rememberCoroutineScope()
    var globalPolicy by remember(vault) { mutableStateOf(CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY) }
    var showPolicyDialog by rememberSaveable { mutableStateOf(false) }
    var showPersonalSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(vault, chat.revision) {
        globalPolicy =
            withContext(Dispatchers.IO) {
                suspendRunCatching { CustomSoundStore.readGlobalPolicy(vault) }
                    .getOrDefault(CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY)
            }
    }

    val trustedEnabled = globalPolicy != CustomSoundGlobalPolicy.ALWAYS_DEFAULT
    val policySwitchLabel = stringResource(R.string.custom_sound_settings_title)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.weight(1f)
                .testTag("settings-custom-sound-policy")
                .clickable(role = Role.Button) { showPolicyDialog = true }
                .heightIn(min = 48.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Text(
                policySwitchLabel,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                stringResource(globalPolicyLabelRes(globalPolicy)),
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
        }
        Switch(
            checked = trustedEnabled,
            onCheckedChange = { enabled ->
                val next =
                    if (enabled) CustomSoundGlobalPolicy.ALLOW_TRUSTED_FRIENDS
                    else CustomSoundGlobalPolicy.ALWAYS_DEFAULT
                globalPolicy = next
                scope.launch {
                    withContext(Dispatchers.IO) {
                        suspendRunCatching { CustomSoundStore.setGlobalPolicy(vault, next) }
                    }
                    chat.bumpRevision()
                }
            },
            modifier =
                Modifier.testTag("settings-custom-sound-policy-switch").semantics {
                    contentDescription = policySwitchLabel
                },
        )
    }
    Text(
        stringResource(R.string.custom_sound_settings_detail),
        style = MaterialTheme.typography.bodySmall,
        color = secondary,
    )

    Row(
        Modifier.fillMaxWidth()
            .testTag("settings-custom-sound-my-sounds")
            .clickable(role = Role.Button) { showPersonalSheet = true }
            .heightIn(min = 52.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.custom_sound_my_sounds_action),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            stringResource(R.string.custom_sound_manage_action),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }

    if (showPolicyDialog) {
        GlobalSoundPolicyDialog(
            current = globalPolicy,
            onSelect = { next ->
                globalPolicy = next
                showPolicyDialog = false
                scope.launch {
                    withContext(Dispatchers.IO) {
                        suspendRunCatching { CustomSoundStore.setGlobalPolicy(vault, next) }
                    }
                    chat.bumpRevision()
                }
            },
            onDismiss = { showPolicyDialog = false },
        )
    }

    if (showPersonalSheet) {
        CustomSoundPickerSheet(
            chat = chat,
            vault = vault,
            sheetScope = CustomSoundSheetScope.Personal,
            onDismiss = { showPersonalSheet = false },
        )
    }
}

@Composable
private fun GlobalSoundPolicyDialog(
    current: CustomSoundGlobalPolicy,
    onSelect: (CustomSoundGlobalPolicy) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.custom_sound_settings_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CustomSoundGlobalPolicy.entries.forEach { policy ->
                    Row(
                        Modifier.fillMaxWidth()
                            .testTag("custom-sound-policy-${policy.wireName}")
                            .clickable(role = Role.RadioButton) { onSelect(policy) }
                            .semantics { selected = current == policy }
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = current == policy, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(globalPolicyLabelRes(policy)))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CustomSoundPickerSheet(
    chat: ChatSession,
    vault: MessageVault,
    sheetScope: CustomSoundSheetScope,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val uiScope = rememberCoroutineScope()
    val recorder = remember(context) { CustomSoundRecorder(context) }
    DisposableEffect(recorder) { onDispose { recorder.release() } }

    var activeSlot by
        remember(sheetScope) {
            mutableStateOf(
                when (sheetScope) {
                    is CustomSoundSheetScope.Group -> CustomSoundSlot.GROUP
                    else -> CustomSoundSlot.MESSAGE
                }
            )
        }
    val groupId = (sheetScope as? CustomSoundSheetScope.Group)?.groupId
    val overrideKey =
        when (sheetScope) {
            is CustomSoundSheetScope.DirectPeer ->
                CustomSoundStore.directOverrideKey(sheetScope.peer)
            is CustomSoundSheetScope.Group -> CustomSoundStore.groupOverrideKey(sheetScope.groupId)
            CustomSoundSheetScope.Personal -> null
        }

    var entityOverride by remember(overrideKey) { mutableStateOf(CustomSoundPeerOverride.INHERIT) }
    var ownDescriptor by
        remember(activeSlot, groupId) { mutableStateOf<StoredSoundDescriptor?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(vault, activeSlot, groupId, overrideKey, chat.revision) {
        val loaded =
            withContext(Dispatchers.IO) {
                val ov =
                    overrideKey?.let { key ->
                        suspendRunCatching { CustomSoundStore.readEntityOverride(vault, key) }
                            .getOrDefault(CustomSoundPeerOverride.INHERIT)
                    } ?: CustomSoundPeerOverride.INHERIT
                val own = suspendRunCatching {
                    CustomSoundStore.readOwnDescriptor(vault, activeSlot, groupId)
                }
                    .getOrNull()
                ov to own
            }
        entityOverride = loaded.first
        ownDescriptor = loaded.second
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = sheetTitle(sheetScope),
                style = MaterialTheme.typography.titleLarge,
            )
            if (overrideKey != null) {
                EntityOverrideSection(
                    current = entityOverride,
                    onSelect = { next ->
                        entityOverride = next
                        uiScope.launch {
                            withContext(Dispatchers.IO) {
                                suspendRunCatching {
                                    CustomSoundStore.setEntityOverride(vault, overrideKey, next)
                                }
                            }
                            chat.bumpRevision()
                        }
                    },
                )
                HorizontalDivider()
            }
            if (sheetScope !is CustomSoundSheetScope.Group) {
                SlotSelectorRow(activeSlot = activeSlot, onSelect = { activeSlot = it })
            }
            PresetToneGrid(
                selectedPresetId =
                    when {
                        ownDescriptor == null || ownDescriptor?.manifest?.removed == true ->
                            CustomSoundPreset.DEFAULT.id
                        else -> ownDescriptor?.presetId
                    },
                busy = busy,
                onPreviewPreset = { preset ->
                    val normalized = CustomSoundAudioEngine.renderNormalizedPreset(preset)
                    if (normalized.accepted) recorder.playNormalizedPreview(normalized)
                },
                onSelectPreset = { preset ->
                    busy = true
                    statusMessage = null
                    uiScope.launch {
                        val saved =
                            CustomSoundSyncCoordinator.saveOwnPreset(
                                context = context,
                                vault = vault,
                                slot = activeSlot,
                                preset = preset,
                                groupId = groupId,
                            )
                        ownDescriptor = saved
                        statusMessage =
                            context.getString(
                                if (preset == CustomSoundPreset.DEFAULT) {
                                    R.string.custom_sound_reverted_notice
                                } else {
                                    R.string.custom_sound_saved_notice
                                }
                            )
                        chat.bumpRevision()
                        busy = false
                    }
                },
            )
            HorizontalDivider()
            CustomSoundRecorderPanel(
                recorder = recorder,
                busy = busy,
                onSaveNormalized = { normalized ->
                    busy = true
                    statusMessage = null
                    uiScope.launch {
                        val saved =
                            CustomSoundSyncCoordinator.saveAndUploadOwnRecording(
                                chat = chat,
                                vault = vault,
                                slot = activeSlot,
                                normalized = normalized,
                                groupId = groupId,
                            )
                        ownDescriptor = saved ?: ownDescriptor
                        statusMessage =
                            context.getString(
                                if (saved != null) R.string.custom_sound_saved_notice
                                else R.string.custom_sound_save_failed
                            )
                        chat.bumpRevision()
                        busy = false
                    }
                },
                onStatusMessage = { statusMessage = it },
            )
            statusMessage?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    onClick = {
                        busy = true
                        uiScope.launch {
                            ownDescriptor =
                                CustomSoundSyncCoordinator.saveOwnPreset(
                                    context = context,
                                    vault = vault,
                                    slot = activeSlot,
                                    preset = CustomSoundPreset.DEFAULT,
                                    groupId = groupId,
                                )
                            statusMessage = context.getString(R.string.custom_sound_reverted_notice)
                            chat.bumpRevision()
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.testTag("custom-sound-revert-default"),
                ) {
                    Text(stringResource(R.string.custom_sound_revert_action))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.inbox_select_done))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntityOverrideSection(
    current: CustomSoundPeerOverride,
    onSelect: (CustomSoundPeerOverride) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.custom_sound_override_heading),
            style = MaterialTheme.typography.titleMedium,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CustomSoundPeerOverride.entries.forEach { option ->
                FilterChip(
                    selected = current == option,
                    onClick = { onSelect(option) },
                    label = { Text(stringResource(overrideLabelRes(option))) },
                    modifier = Modifier.testTag("custom-sound-override-${option.wireName}"),
                )
            }
        }
    }
}

@Composable
private fun SlotSelectorRow(
    activeSlot: CustomSoundSlot,
    onSelect: (CustomSoundSlot) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = activeSlot == CustomSoundSlot.MESSAGE,
            onClick = { onSelect(CustomSoundSlot.MESSAGE) },
            label = { Text(stringResource(R.string.custom_sound_slot_message)) },
            modifier = Modifier.testTag("custom-sound-slot-message"),
        )
        FilterChip(
            selected = activeSlot == CustomSoundSlot.CALL_ME,
            onClick = { onSelect(CustomSoundSlot.CALL_ME) },
            label = { Text(stringResource(R.string.custom_sound_slot_call_me)) },
            modifier = Modifier.testTag("custom-sound-slot-call-me"),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PresetToneGrid(
    selectedPresetId: String?,
    busy: Boolean,
    onPreviewPreset: (CustomSoundPreset) -> Unit,
    onSelectPreset: (CustomSoundPreset) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.custom_sound_presets_heading),
            style = MaterialTheme.typography.titleMedium,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CustomSoundPreset.entries.forEach { preset ->
                FilterChip(
                    selected = selectedPresetId == preset.id,
                    enabled = !busy,
                    onClick = {
                        if (preset != CustomSoundPreset.DEFAULT) onPreviewPreset(preset)
                        onSelectPreset(preset)
                    },
                    label = { Text(stringResource(presetLabelRes(preset))) },
                    modifier = Modifier.testTag("custom-sound-preset-${preset.id}"),
                )
            }
        }
    }
}

@Composable
private fun CustomSoundRecorderPanel(
    recorder: CustomSoundRecorder,
    busy: Boolean,
    onSaveNormalized: (co.fallsoft.vipi.sounds.CustomSoundNormalizedAudio) -> Unit,
    onStatusMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var recording by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var rawSamples by remember { mutableStateOf<FloatArray?>(null) }
    var trimRange by remember { mutableStateOf(0f..1f) }
    val micPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                onStatusMessage(context.getString(R.string.mic_permission_settings_title))
            }
        }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.custom_sound_record_heading),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            stringResource(R.string.custom_sound_record_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    if (recording) {
                        val captured = recorder.stopRecording()
                        recording = false
                        rawSamples = captured.takeIf { it.isNotEmpty() }
                        trimRange = 0f..1f
                    } else {
                        val granted =
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                        if (!granted) {
                            micPermission.launch(Manifest.permission.RECORD_AUDIO)
                            return@Button
                        }
                        elapsedMs = 0L
                        val started =
                            recorder.startRecording(
                                onProgress = { ms, _ -> elapsedMs = ms },
                                onAutoStopped = { samples ->
                                    recording = false
                                    rawSamples = samples.takeIf { it.isNotEmpty() }
                                    trimRange = 0f..1f
                                },
                                onError = {
                                    recording = false
                                    onStatusMessage(
                                        context.getString(R.string.custom_sound_record_failed)
                                    )
                                },
                            )
                        recording = started
                    }
                },
                enabled = !busy,
                modifier = Modifier.testTag("custom-sound-record-toggle"),
            ) {
                Text(
                    if (recording) {
                        stringResource(
                            R.string.custom_sound_stop_recording,
                            String.format(java.util.Locale.ROOT, "%.1f", elapsedMs / 1000.0),
                        )
                    } else {
                        stringResource(R.string.custom_sound_start_recording)
                    }
                )
            }
        }
        val samples = rawSamples
        if (samples != null && samples.isNotEmpty()) {
            val bars = remember(samples) { CustomSoundAudioEngine.buildWaveformBars(samples, 28) }
            WaveformPreviewRow(bars = bars, range = trimRange)
            RangeSlider(
                value = trimRange,
                onValueChange = { next ->
                    val start = next.start.coerceIn(0f, 0.9f)
                    val end = next.endInclusive.coerceIn(start + 0.1f, 1f)
                    trimRange = start..end
                },
                valueRange = 0f..1f,
                modifier = Modifier.fillMaxWidth().testTag("custom-sound-trim-slider"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        val normalized =
                            CustomSoundAudioEngine.trimAndNormalize(
                                rawSamples = samples,
                                startFraction = trimRange.start,
                                endFraction = trimRange.endInclusive,
                            )
                        if (normalized.accepted) {
                            recorder.playNormalizedPreview(normalized)
                        } else {
                            onStatusMessage(context.getString(R.string.custom_sound_too_quiet))
                        }
                    },
                    enabled = !busy && !recording,
                    modifier = Modifier.testTag("custom-sound-preview"),
                ) {
                    Text(stringResource(R.string.custom_sound_preview_action))
                }
                Button(
                    onClick = {
                        val normalized =
                            CustomSoundAudioEngine.trimAndNormalize(
                                rawSamples = samples,
                                startFraction = trimRange.start,
                                endFraction = trimRange.endInclusive,
                            )
                        if (normalized.accepted) {
                            onSaveNormalized(normalized)
                        } else {
                            onStatusMessage(context.getString(R.string.custom_sound_too_quiet))
                        }
                    },
                    enabled = !busy && !recording,
                    modifier = Modifier.testTag("custom-sound-save-recording"),
                ) {
                    Text(stringResource(R.string.custom_sound_save_action))
                }
            }
        }
    }
}

@Composable
private fun WaveformPreviewRow(bars: List<Float>, range: ClosedFloatingPointRange<Float>) {
    Row(
        Modifier.fillMaxWidth().height(36.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val total = bars.size.coerceAtLeast(1)
        bars.forEachIndexed { idx, amp ->
            val frac = idx.toFloat() / total.toFloat()
            val active = frac in range.start..range.endInclusive
            Box(
                Modifier.weight(1f)
                    .height((amp * 32f).dp.coerceAtLeast(4.dp))
                    .background(
                        color =
                            if (active) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(2.dp),
                    )
            )
        }
    }
}

@Composable
private fun sheetTitle(scope: CustomSoundSheetScope): String =
    when (scope) {
        CustomSoundSheetScope.Personal -> stringResource(R.string.custom_sound_my_sounds_action)
        is CustomSoundSheetScope.DirectPeer ->
            stringResource(R.string.custom_sound_peer_title, scope.peerName)
        is CustomSoundSheetScope.Group ->
            stringResource(R.string.custom_sound_group_title, scope.groupTitle)
    }

private fun globalPolicyLabelRes(policy: CustomSoundGlobalPolicy): Int =
    when (policy) {
        CustomSoundGlobalPolicy.ALLOW_TRUSTED_FRIENDS -> R.string.custom_sound_policy_allow_trusted
        CustomSoundGlobalPolicy.ASK_PER_FRIEND -> R.string.custom_sound_policy_ask_per_friend
        CustomSoundGlobalPolicy.ALWAYS_DEFAULT -> R.string.custom_sound_policy_always_default
    }

private fun overrideLabelRes(override: CustomSoundPeerOverride): Int =
    when (override) {
        CustomSoundPeerOverride.INHERIT -> R.string.custom_sound_override_inherit
        CustomSoundPeerOverride.ALLOW -> R.string.custom_sound_override_allow
        CustomSoundPeerOverride.MUTE_CUSTOM_USE_DEFAULT -> R.string.custom_sound_override_default
        CustomSoundPeerOverride.SILENT -> R.string.custom_sound_override_silent
    }

private fun presetLabelRes(preset: CustomSoundPreset): Int =
    when (preset) {
        CustomSoundPreset.DEFAULT -> R.string.custom_sound_preset_default
        CustomSoundPreset.CHIME -> R.string.custom_sound_preset_chime
        CustomSoundPreset.DROP -> R.string.custom_sound_preset_drop
        CustomSoundPreset.PEBBLE -> R.string.custom_sound_preset_pebble
        CustomSoundPreset.WOOD -> R.string.custom_sound_preset_wood
    }
