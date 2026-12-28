package co.fallsoft.vipi.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.BluetoothAudio
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headset
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.R
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale
import java.util.UUID

internal fun explainCallGateFailure(context: Context, result: CallTrustGateResult): String? =
    when (result) {
        CallTrustGateResult.ALLOWED,
        CallTrustGateResult.SELF_CALL -> null
        CallTrustGateResult.BLOCKED_PEER -> context.getString(R.string.call_gate_blocked)
        CallTrustGateResult.UNTRUSTED_MESSAGE_REQUEST ->
            context.getString(R.string.call_gate_untrusted)
        CallTrustGateResult.IDENTITY_CHANGED_UNVERIFIED ->
            context.getString(R.string.call_gate_identity_changed)
    }

/**
 * Clean 1:1 conversation header phone button for trusted peers:
 * - **Tap** places a real 1:1 E2EE WebRTC voice call (requesting `RECORD_AUDIO` if needed).
 * - **Long-press** opens `"Ask for a call back"` (`CallMeSheet`).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DirectCallHeaderButton(
    chat: ChatSession,
    peer: UUID,
    onOpenCallMe: (() -> Unit)?,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val context = LocalContext.current
    val controller = remember(context) { VoiceCallController.ensureInitialized(context) }
    val callLabel = stringResource(R.string.call_header_action)
    val callMeLabel = stringResource(R.string.call_header_long_press_action)

    fun placeCallNow() {
        val gate = controller.startOutgoingCall(chat, peer)
        explainCallGateFailure(context, gate)?.let(onError)
    }

    var showMicSettingsDialog by remember { mutableStateOf(false) }
    val micLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) placeCallNow()
            else if (co.fallsoft.vipi.media.isMicPermissionPermanentlyDenied(context))
                showMicSettingsDialog = true
            else onError(context.getString(R.string.call_mic_permission_required))
        }
    if (showMicSettingsDialog) {
        co.fallsoft.vipi.media.MicPermissionSettingsDialog(
            messageRes = R.string.call_mic_permission_required,
            onOpenSettings = { co.fallsoft.vipi.media.openAppDetailsSettings(context) },
            onDismiss = { showMicSettingsDialog = false },
        )
    }

    fun requestAndStartCall() {
        if (chat.isGuest) {
            chat.onGuestClaimRequested?.invoke()
            return
        }
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) placeCallNow() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    Box(
        modifier =
            modifier
                .size(if (compact) 32.dp else 48.dp)
                .clip(CircleShape)
                .testTag("conversation-call-button")
                .semantics {
                    role = Role.Button
                    contentDescription = callLabel
                    if (onOpenCallMe != null) {
                        customActions =
                            listOf(
                                CustomAccessibilityAction(callMeLabel) {
                                    onOpenCallMe()
                                    true
                                }
                            )
                    }
                }
                .combinedClickable(
                    enabled = chat.ready,
                    onClickLabel = callLabel,
                    onLongClickLabel = callMeLabel,
                    onClick = ::requestAndStartCall,
                    onLongClick = { onOpenCallMe?.invoke() },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.Call,
            contentDescription = null,
            tint =
                if (chat.ready) {
                    if (compact) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant
                } else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
            modifier = if (compact) Modifier.size(18.dp) else Modifier,
        )
    }
}

@Composable
internal fun CallHealthBannerSlot(
    call: ActiveVoiceCallState,
    onUsePhoneMic: () -> Unit,
    onSwitchInstantClips: () -> Unit,
) {
    if (call.healthState == CallHealthState.CALM || call.sessionState == CallSessionState.ENDED) {
        return
    }
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.outgoing.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, palette.action.copy(alpha = 0.30f)),
        modifier =
            Modifier.fillMaxWidth()
                .widthIn(max = 420.dp)
                .testTag("call-health-pill-${call.healthState.name.lowercase()}"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (call.healthState) {
                CallHealthState.MIC_ROUTE_FAULT -> {
                    val label =
                        call.bluetoothDeviceName?.let {
                            stringResource(R.string.call_health_mic_fault, it)
                        } ?: stringResource(R.string.call_health_mic_fault_generic)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = palette.action,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = palette.ink,
                        )
                    }
                    Button(
                        onClick = onUsePhoneMic,
                        modifier = Modifier.testTag("call-use-phone-mic"),
                    ) {
                        Text(stringResource(R.string.call_health_use_phone_mic))
                    }
                }
                CallHealthState.HANDOFF_RECONNECTING ->
                    Text(
                        stringResource(R.string.call_health_handoff),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.ink,
                        textAlign = TextAlign.Center,
                    )
                CallHealthState.UPLINK_DEGRADED ->
                    Text(
                        stringResource(R.string.call_health_uplink, call.peerName),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = palette.ink,
                        textAlign = TextAlign.Center,
                    )
                CallHealthState.DOWNLINK_DEGRADED ->
                    Text(
                        stringResource(R.string.call_health_downlink, call.peerName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.ink,
                        textAlign = TextAlign.Center,
                    )
                CallHealthState.OFFER_INSTANT_CLIPS -> {
                    Text(
                        stringResource(R.string.call_health_offer_clips),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = palette.ink,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = onSwitchInstantClips,
                        modifier = Modifier.testTag("call-switch-instant-clips"),
                    ) {
                        Text(stringResource(R.string.call_health_switch_clips))
                    }
                }
                CallHealthState.RECOVERED -> {
                    val missedSec = ((call.missedSpeechDurationMs + 500L) / 1000L).toInt()
                    val text =
                        if (missedSec >= 1) {
                            stringResource(R.string.call_health_missed_speech, missedSec)
                        } else stringResource(R.string.call_health_back_online)
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.secondary,
                        textAlign = TextAlign.Center,
                    )
                }
                CallHealthState.CALM -> Unit
            }
        }
    }
}

@Composable
internal fun InstantClipsSection(call: ActiveVoiceCallState, controller: VoiceCallController) {
    val palette = vipiPalette()
    Column(
        modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.call_clips_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = palette.secondary,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = controller::toggleClipSlowSpeed,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.testTag("call-clip-speed"),
            ) {
                Text(
                    stringResource(
                        if (call.clipSlowSpeed) R.string.call_clips_speed_slow
                        else R.string.call_clips_speed_normal
                    ),
                    fontSize = 13.sp,
                )
            }
        }

        if (call.signalRecoveredInClipsMode) {
            Button(
                onClick = controller::resumeLiveCall,
                modifier = Modifier.fillMaxWidth().testTag("call-resume-live"),
            ) {
                Text(stringResource(R.string.call_clips_resume_ready))
            }
        } else {
            TextButton(
                onClick = controller::resumeLiveCall,
                modifier = Modifier.testTag("call-resume-live-manual"),
            ) {
                Text(stringResource(R.string.call_clips_resume_now))
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (call.instantClips.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.call_clips_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    )
                }
            }
            items(call.instantClips, key = { it.id }) { clip ->
                val playing = call.playingClipId == clip.id
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        if (clip.outgoing) Arrangement.End else Arrangement.Start,
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (clip.outgoing) palette.outgoing else palette.surface,
                        border = BorderStroke(1.dp, palette.separator),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IconButton(
                                onClick = { controller.playInstantClip(clip.id) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                    contentDescription =
                                        stringResource(
                                            if (playing) R.string.media_pause
                                            else R.string.media_play
                                        ),
                                    tint = palette.action,
                                )
                            }
                            Icon(
                                Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                tint = palette.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                String.format(
                                    Locale.ROOT,
                                    "%.1fs",
                                    (clip.durationMs / 1000.0).coerceAtLeast(0.5),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.ink,
                            )
                        }
                    }
                }
            }
        }

        val holdClipLabel =
            stringResource(
                if (call.recordingInstantClip) R.string.call_clips_recording
                else R.string.call_clips_hold_to_speak
            )
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = if (call.recordingInstantClip) palette.action else palette.outgoing,
            border = BorderStroke(1.5.dp, palette.action),
            modifier =
                Modifier.fillMaxWidth()
                    .height(58.dp)
                    .testTag("call-instant-clip-hold")
                    .semantics {
                        role = Role.Button
                        contentDescription = holdClipLabel
                        onClick(label = holdClipLabel) {
                            if (call.recordingInstantClip) {
                                controller.finishRecordingInstantClip(send = true)
                            } else {
                                controller.startRecordingInstantClip()
                            }
                            true
                        }
                    }
                    .pointerInput(call.callId) {
                        detectTapGestures(
                            onPress = {
                                controller.startRecordingInstantClip()
                                val released = tryAwaitRelease()
                                controller.finishRecordingInstantClip(send = released)
                            }
                        )
                    },
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.Mic,
                    contentDescription = null,
                    tint = if (call.recordingInstantClip) palette.onAction else palette.ink,
                )
                Text(
                    holdClipLabel,
                    fontWeight = FontWeight.SemiBold,
                    color = if (call.recordingInstantClip) palette.onAction else palette.ink,
                )
            }
        }
    }
}

@Composable
internal fun MissedCallLeaveCardPrompt(onLeaveCard: () -> Unit, onDismiss: () -> Unit) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = palette.outgoing,
        border = BorderStroke(1.dp, palette.action.copy(alpha = 0.30f)),
        modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.call_leave_callme_prompt),
                style = MaterialTheme.typography.bodyMedium,
                color = palette.ink,
                textAlign = TextAlign.Center,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.call_action_close)) }
                Button(
                    onClick = onLeaveCard,
                    modifier = Modifier.testTag("call-leave-callme-button"),
                ) {
                    Text(stringResource(R.string.call_leave_callme_action))
                }
            }
        }
    }
}

/** High-contrast crimson red for Decline/End call actions (>= 6:1 contrast against white). */
internal val CallHangupCrimson = Color(0xFFC82834)

@Composable
internal fun IncomingCallActions(onDecline: () -> Unit, onAnswer: () -> Unit) {
    val palette = vipiPalette()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CallRoundControlButton(
            icon = Icons.Outlined.CallEnd,
            label = stringResource(R.string.call_action_decline),
            containerColor = CallHangupCrimson,
            contentColor = Color.White,
            tag = "call-decline-button",
            modifier = Modifier.weight(1f),
            onClick = onDecline,
        )
        CallRoundControlButton(
            icon = Icons.Outlined.PhoneInTalk,
            label = stringResource(R.string.call_action_answer),
            containerColor = palette.action,
            contentColor = palette.onAction,
            tag = "call-answer-button",
            modifier = Modifier.weight(1f),
            onClick = onAnswer,
        )
    }
}

@Composable
internal fun ActiveCallControls(
    call: ActiveVoiceCallState,
    controller: VoiceCallController,
    chatComposeOpen: Boolean = false,
    onToggleChatCompose: (() -> Unit)? = null,
) {
    val palette = vipiPalette()
    val neutralBorder = BorderStroke(1.dp, palette.outline.copy(alpha = 0.45f))
    var showRoutePicker by remember { mutableStateOf(false) }
    val hasRoutePicker = call.availableRoutes.size > 2
    val routeIcon =
        when (call.audioRoute) {
            CallAudioRoute.BLUETOOTH -> Icons.Outlined.BluetoothAudio
            CallAudioRoute.WIRED_HEADSET -> Icons.Outlined.Headset
            CallAudioRoute.SPEAKER,
            CallAudioRoute.EARPIECE -> Icons.AutoMirrored.Outlined.VolumeUp
        }
    val routeLabel =
        when (call.audioRoute) {
            CallAudioRoute.BLUETOOTH ->
                call.bluetoothDeviceName ?: stringResource(R.string.call_action_bluetooth)
            CallAudioRoute.SPEAKER -> stringResource(R.string.call_action_speaker)
            CallAudioRoute.WIRED_HEADSET -> stringResource(R.string.call_action_headset)
            CallAudioRoute.EARPIECE -> stringResource(R.string.call_action_earpiece)
        }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CallRoundControlButton(
            icon = if (call.muted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
            label =
                stringResource(
                    if (call.muted) R.string.call_action_unmute else R.string.call_action_mute
                ),
            containerColor = if (call.muted) palette.ink else palette.surface,
            contentColor = if (call.muted) palette.canvas else palette.ink,
            border = if (call.muted) null else neutralBorder,
            tag = "call-mute-button",
            modifier = Modifier.weight(1f),
            onClick = controller::toggleMute,
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            CallRoundControlButton(
                icon = routeIcon,
                label = routeLabel,
                containerColor =
                    if (call.speakerEnabled || call.audioRoute == CallAudioRoute.BLUETOOTH)
                        palette.outgoing
                    else palette.surface,
                contentColor = palette.ink,
                border =
                    if (call.speakerEnabled || call.audioRoute == CallAudioRoute.BLUETOOTH) null
                    else neutralBorder,
                tag = "call-speaker-button",
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (hasRoutePicker) showRoutePicker = true else controller.toggleSpeaker()
                },
            )
            DropdownMenu(
                expanded = showRoutePicker,
                onDismissRequest = { showRoutePicker = false },
                modifier = Modifier.testTag("call-route-picker-menu"),
            ) {
                for (route in call.availableRoutes) {
                    val itemLabel =
                        when (route) {
                            CallAudioRoute.BLUETOOTH ->
                                call.bluetoothDeviceName
                                    ?: stringResource(R.string.call_action_bluetooth)
                            CallAudioRoute.SPEAKER -> stringResource(R.string.call_action_speaker)
                            CallAudioRoute.WIRED_HEADSET ->
                                stringResource(R.string.call_action_headset)
                            CallAudioRoute.EARPIECE -> stringResource(R.string.call_action_earpiece)
                        }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = itemLabel,
                                fontWeight =
                                    if (route == call.audioRoute) FontWeight.SemiBold
                                    else FontWeight.Normal,
                            )
                        },
                        onClick = {
                            showRoutePicker = false
                            controller.selectAudioRoute(route)
                        },
                        modifier = Modifier.testTag("call-route-option-${route.name.lowercase()}"),
                    )
                }
            }
        }
        if (onToggleChatCompose != null) {
            CallRoundControlButton(
                icon = Icons.Outlined.ChatBubbleOutline,
                label = "Chat",
                containerColor = if (chatComposeOpen) palette.action else palette.surface,
                contentColor = if (chatComposeOpen) palette.onAction else palette.ink,
                border = if (chatComposeOpen) null else neutralBorder,
                tag = "call-quick-chat-toggle",
                modifier = Modifier.weight(1f),
                onClick = onToggleChatCompose,
            )
        }
        CallRoundControlButton(
            icon = Icons.Outlined.CallEnd,
            label = stringResource(R.string.call_action_end),
            containerColor = CallHangupCrimson,
            contentColor = Color.White,
            tag = "call-end-button",
            modifier = Modifier.weight(1f),
            onClick = { controller.endCall() },
        )
    }
}

@Composable
private fun CallRoundControlButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    tag: String,
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = onClick,
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            border = border,
            elevation =
                ButtonDefaults.buttonElevation(
                    defaultElevation = if (border != null) 1.dp else 0.dp
                ),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = containerColor,
                    contentColor = contentColor,
                ),
            modifier = Modifier.size(64.dp).testTag(tag),
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(26.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = palette.secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
