package co.fallsoft.vipi.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.BluetoothAudio
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.Headset
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.util.UUID
import kotlinx.coroutines.delay

/** Surface where an active/ringing/ended 1:1 voice call should currently be presented. */
internal enum class VoiceCallHostSurface {
    INCOMING_RINGING_OVERLAY,
    ENDED_OVERLAY,
    IN_CHAT_STAGE,
    RETURN_STRIP,
}

/**
 * Pure policy governing in-chat voice call hosting so calls live inside the peer's real
 * `FriendConversationScreen` with zero duplicate fake chat surfaces and zero redundant `"Chat"`
 * button.
 */
internal object InChatCallPolicy {
    const val ACTIVE_CALL_CONTROL_SIZE_DP: Int = 64
    const val ACTIVE_CALL_HAS_CHAT_BUTTON: Boolean = false
    const val SPEAKING_AUDIO_THRESHOLD: Float = 0.08f

    fun resolveHostSurface(
        call: ActiveVoiceCallState?,
        isViewingPeerConversation: Boolean,
    ): VoiceCallHostSurface? {
        if (call == null) return null
        return when {
            call.sessionState == CallSessionState.INCOMING_RINGING ->
                VoiceCallHostSurface.INCOMING_RINGING_OVERLAY
            call.sessionState == CallSessionState.ENDED -> VoiceCallHostSurface.ENDED_OVERLAY
            call.sessionState.isActiveSession && isViewingPeerConversation ->
                VoiceCallHostSurface.IN_CHAT_STAGE
            call.sessionState.isActiveSession -> VoiceCallHostSurface.RETURN_STRIP
            else -> null
        }
    }

    /**
     * Returns the peer UUID to route into once per call when a call enters an active non-ringing
     * state (outgoing call placed, or incoming call answered). Navigating away afterward does NOT
     * force-snap back because [autoRoutedCallId] already matches [ActiveVoiceCallState.callId].
     */
    fun shouldAutoRouteToPeerChat(
        autoRoutedCallId: String?,
        call: ActiveVoiceCallState?,
    ): UUID? {
        if (call == null) return null
        if (!call.sessionState.isActiveSession) return null
        if (call.sessionState == CallSessionState.INCOMING_RINGING) return null
        return if (call.callId != autoRoutedCallId) call.peer else null
    }

    fun shouldShowInChatCallControls(call: ActiveVoiceCallState?, peer: UUID): Boolean =
        call != null &&
            call.peer == peer &&
            call.sessionState.isActiveSession &&
            call.sessionState != CallSessionState.INCOMING_RINGING

    fun isLocalSpeaking(call: ActiveVoiceCallState): Boolean =
        call.sessionState == CallSessionState.CONNECTED &&
            !call.muted &&
            call.localAudioLevel > SPEAKING_AUDIO_THRESHOLD

    fun isRemoteSpeaking(call: ActiveVoiceCallState): Boolean =
        call.sessionState == CallSessionState.CONNECTED &&
            call.remoteAudioLevel > SPEAKING_AUDIO_THRESHOLD

    fun isAnySpeaking(call: ActiveVoiceCallState): Boolean =
        isLocalSpeaking(call) || isRemoteSpeaking(call)
}

internal data class InChatCallHorizonState(
    val call: ActiveVoiceCallState,
    val elapsedSec: Long,
    val onOpenSecurityNumber: () -> Unit,
)

@Composable
internal fun rememberInChatCallState(
    chat: ChatSession,
    peer: UUID,
): Pair<VoiceCallController, InChatCallHorizonState?> {
    val context = LocalContext.current
    val controller = remember(context) { VoiceCallController.ensureInitialized(context) }
    LaunchedEffect(chat, chat.ready) { controller.attachSession(chat) }
    val matchingCall =
        controller.activeCall?.takeIf { InChatCallPolicy.shouldShowInChatCallControls(it, peer) }
    val elapsedSec = rememberCallElapsedSeconds(matchingCall)
    val horizonState = matchingCall?.let {
        InChatCallHorizonState(
            call = it,
            elapsedSec = elapsedSec,
            onOpenSecurityNumber = {},
        )
    }
    return controller to horizonState
}

@Composable
internal fun rememberCallElapsedSeconds(call: ActiveVoiceCallState?): Long {
    var elapsedSec by remember(call?.callId, call?.connectedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(call?.callId, call?.connectedAtMs, call?.sessionState) {
        val start = call?.connectedAtMs ?: return@LaunchedEffect
        while (call.sessionState.isActiveSession) {
            elapsedSec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
            delay(1_000L)
        }
    }
    return elapsedSec
}

/**
 * Live call status capsule rendered directly over the real Living Horizon header inside the peer's
 * `FriendConversationScreen`: pulsing speaking dot, elapsed timer, speaking/muted cue, and tappable
 * E2EE SAS verification code.
 */
@Composable
internal fun InChatCallHorizonOverlay(
    callState: InChatCallHorizonState,
    modifier: Modifier = Modifier,
) {
    val call = callState.call
    val statusText = formatCallStatusLine(call, callState.elapsedSec)
    val speaking = InChatCallPolicy.isAnySpeaking(call)
    val remoteSpeaking = InChatCallPolicy.isRemoteSpeaking(call)
    val motionEnabled = rememberVipiMotionEnabled()
    val pulseAlpha =
        if (motionEnabled && speaking) {
            rememberInfiniteTransition(label = "call-speaking-pulse")
                .animateFloat(
                    initialValue = 0.55f,
                    targetValue = 1f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(550),
                            repeatMode = RepeatMode.Reverse,
                        ),
                    label = "pulse",
                )
                .value
        } else {
            1f
        }
    val dotColor by
        animateColorAsState(
            targetValue =
                when {
                    call.sessionState == CallSessionState.RECONNECTING -> Color(0xFFF3B86BL)
                    speaking -> Color(0xFF7BE3A1L)
                    call.sessionState == CallSessionState.CONNECTED -> Color(0xFF8FD6A6L)
                    else -> Color(0xFFF5D6A8L)
                },
            label = "call-status-dot",
        )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier =
            modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFF191426L).copy(alpha = 0.68f))
                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 5.dp)
                .testTag("in-chat-call-horizon-pill"),
    ) {
        Box(Modifier.size(8.dp).alpha(pulseAlpha).clip(CircleShape).background(dotColor))
        Text(
            text = statusText,
            color = Color(0xFFFFF6ECL),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("call-status-line"),
        )
        if (remoteSpeaking || call.muted) {
            Text(
                text =
                    if (remoteSpeaking) "· ${call.peerName}"
                    else "· ${stringResource(R.string.call_action_mute)}",
                color = Color(0xFFFFF6ECL).copy(alpha = 0.80f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val sas = call.dtlsFingerprintPrefix
        if (sas != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier =
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = callState.onOpenSecurityNumber)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                        .testTag("call-dtls-sas-code"),
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = stringResource(R.string.security_verify_title),
                    tint = Color(0xFFF5D6A8L),
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = sas,
                    color = Color(0xFFF5D6A8L),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Prominent, first-class phone call dock hosted directly inside the peer's real
 * `FriendConversationScreen` with ONLY Mute, Speaker/Audio Route, and red End Call controls (ZERO
 * `"Chat"` button!). Collapses gracefully into a slim single row when the keyboard is open.
 */
@Composable
internal fun InChatCallControlsDock(
    call: ActiveVoiceCallState,
    controller: VoiceCallController,
    compactForIme: Boolean,
    modifier: Modifier = Modifier,
    applyNavigationBarsPadding: Boolean = true,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = palette.surface,
        shadowElevation = 8.dp,
        border = BorderStroke(0.75.dp, palette.separator.copy(alpha = 0.75f)),
        modifier = modifier.fillMaxWidth().testTag("in-chat-call-dock"),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .then(
                        if (compactForIme || !applyNavigationBarsPadding) Modifier
                        else Modifier.navigationBarsPadding()
                    )
                    .padding(
                        horizontal = 16.dp,
                        vertical = if (compactForIme) 6.dp else 14.dp,
                    ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compactForIme) 4.dp else 10.dp),
        ) {
            if (!compactForIme) {
                CallHealthBannerSlot(
                    call = call,
                    onUsePhoneMic = controller::usePhoneMic,
                    onSwitchInstantClips = controller::switchToInstantClips,
                )
                ActiveCallControls(call = call, controller = controller)
            } else {
                CompactInChatCallControls(call = call, controller = controller)
            }
        }
    }
}

/**
 * Tappable active-call return strip pinned to the top edge whenever the user navigates away from
 * the peer's real `FriendConversationScreen` while on an active call.
 */
@Composable
internal fun ActiveCallReturnStrip(
    call: ActiveVoiceCallState,
    onReturnToChat: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val elapsedSec = rememberCallElapsedSeconds(call)
    val statusText = formatCallStatusLine(call, elapsedSec)
    val speaking = InChatCallPolicy.isAnySpeaking(call)
    val returnLabel = "${call.peerName}, $statusText"
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color(0xFF1F3B2EL),
        contentColor = Color(0xFFF6FFF9L),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, Color(0xFF7BE3A1L).copy(alpha = 0.35f)),
        modifier =
            modifier
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .fillMaxWidth()
                .testTag("active-call-return-strip"),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onReturnToChat)
                    .semantics { contentDescription = returnLabel }
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(8.dp)
                    .clip(CircleShape)
                    .background(if (speaking) Color(0xFF7BE3A1L) else Color(0xFFB5E6C4L))
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Outlined.Call,
                contentDescription = null,
                tint = Color(0xFF7BE3A1L),
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${call.peerName} · $statusText",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFF6FFF9L),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (call.muted) {
                Icon(
                    imageVector = Icons.Outlined.MicOff,
                    contentDescription = stringResource(R.string.call_action_mute),
                    tint = Color(0xFFF6FFF9L).copy(alpha = 0.80f),
                    modifier = Modifier.padding(end = 8.dp).size(15.dp),
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(CallHangupCrimson)
                        .semantics { role = Role.Button }
                        .clickable(onClick = onEndCall)
                        .testTag("active-call-return-end"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.CallEnd,
                    contentDescription = stringResource(R.string.call_action_end),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

/**
 * Compact 3-button row used only while the soft keyboard is open inside `FriendConversationScreen`
 * so the user can keep typing while Mute, Audio Route, and End Call stay one tap away.
 */
@Composable
internal fun CompactInChatCallControls(
    call: ActiveVoiceCallState,
    controller: VoiceCallController,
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
        modifier = Modifier.fillMaxWidth().testTag("active-call-controls-compact-row"),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = controller::toggleMute,
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            border = if (call.muted) null else neutralBorder,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = if (call.muted) palette.ink else palette.surface,
                    contentColor = if (call.muted) palette.canvas else palette.ink,
                ),
            modifier = Modifier.size(48.dp).testTag("call-mute-button"),
        ) {
            Icon(
                if (call.muted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                contentDescription =
                    stringResource(
                        if (call.muted) R.string.call_action_unmute else R.string.call_action_mute
                    ),
                modifier = Modifier.size(20.dp),
            )
        }
        Box {
            Button(
                onClick = {
                    if (hasRoutePicker) showRoutePicker = true else controller.toggleSpeaker()
                },
                shape = CircleShape,
                contentPadding = PaddingValues(0.dp),
                border =
                    if (call.speakerEnabled || call.audioRoute == CallAudioRoute.BLUETOOTH) null
                    else neutralBorder,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor =
                            if (call.speakerEnabled || call.audioRoute == CallAudioRoute.BLUETOOTH)
                                palette.outgoing
                            else palette.surface,
                        contentColor = palette.ink,
                    ),
                modifier = Modifier.size(48.dp).testTag("call-speaker-button"),
            ) {
                Icon(routeIcon, contentDescription = routeLabel, modifier = Modifier.size(20.dp))
            }
            CallAudioRouteMenu(
                expanded = showRoutePicker,
                call = call,
                onDismiss = { showRoutePicker = false },
                onSelectRoute = { route ->
                    showRoutePicker = false
                    controller.selectAudioRoute(route)
                },
            )
        }
        Button(
            onClick = { controller.endCall() },
            shape = CircleShape,
            contentPadding = PaddingValues(0.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = CallHangupCrimson,
                    contentColor = Color.White,
                ),
            modifier = Modifier.size(48.dp).testTag("call-end-button"),
        ) {
            Icon(
                Icons.Outlined.CallEnd,
                contentDescription = stringResource(R.string.call_action_end),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun CallAudioRouteMenu(
    expanded: Boolean,
    call: ActiveVoiceCallState,
    onDismiss: () -> Unit,
    onSelectRoute: (CallAudioRoute) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("call-route-picker-menu"),
    ) {
        for (route in call.availableRoutes) {
            val itemLabel =
                when (route) {
                    CallAudioRoute.BLUETOOTH ->
                        call.bluetoothDeviceName ?: stringResource(R.string.call_action_bluetooth)
                    CallAudioRoute.SPEAKER -> stringResource(R.string.call_action_speaker)
                    CallAudioRoute.WIRED_HEADSET -> stringResource(R.string.call_action_headset)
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
                onClick = { onSelectRoute(route) },
                modifier = Modifier.testTag("call-route-option-${route.name.lowercase()}"),
            )
        }
    }
}
