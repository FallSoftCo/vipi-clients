package co.fallsoft.vipi.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.R
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale
import java.util.UUID

/**
 * Root-level call host.
 *
 * - Active non-ringing calls live **directly inside the peer's real `FriendConversationScreen`**
 *   (no duplicate fake chat mockup, no modal dialog obscuring the chat). Starting a call or
 *   answering an incoming call automatically routes straight into that peer's real chat once.
 * - Navigating away from the peer's chat during an active call surfaces a sleek tappable
 *   [ActiveCallReturnStrip] at the top to jump straight back in.
 * - Incoming ringing and ended/missed calls render a clean focused [CallScreen] dialog.
 */
@Composable
internal fun VoiceCallOverlayHost(
    chat: ChatSession?,
    isViewingPeerConversation: (UUID) -> Boolean = { false },
    onNavigateToPeerChat: (UUID) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val controller = remember(context) { VoiceCallController.ensureInitialized(context) }
    LaunchedEffect(chat, chat?.ready) { controller.attachSession(chat) }
    val call = controller.activeCall
    var autoRoutedCallId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(call?.callId, call?.sessionState) {
        if (call == null) {
            autoRoutedCallId = null
            return@LaunchedEffect
        }
        val targetPeer = InChatCallPolicy.shouldAutoRouteToPeerChat(autoRoutedCallId, call)
        if (targetPeer != null) {
            autoRoutedCallId = call.callId
            if (!isViewingPeerConversation(targetPeer)) {
                onNavigateToPeerChat(targetPeer)
            }
        }
    }

    if (call == null) return
    val surface =
        InChatCallPolicy.resolveHostSurface(
            call = call,
            isViewingPeerConversation = isViewingPeerConversation(call.peer),
        ) ?: return

    when (surface) {
        VoiceCallHostSurface.IN_CHAT_STAGE -> Unit
        VoiceCallHostSurface.RETURN_STRIP ->
            ActiveCallReturnStrip(
                call = call,
                onReturnToChat = { onNavigateToPeerChat(call.peer) },
                onEndCall = { controller.endCall() },
                modifier = modifier,
            )
        VoiceCallHostSurface.INCOMING_RINGING_OVERLAY,
        VoiceCallHostSurface.ENDED_OVERLAY -> {
            val motionEnabled = rememberVipiMotionEnabled()
            val scope = rememberCoroutineScope()
            var showCallMeAfterMiss by remember(call.callId) { mutableStateOf(false) }

            Dialog(
                onDismissRequest = {
                    if (call.sessionState == CallSessionState.ENDED) controller.dismissEndedCall()
                },
                properties =
                    DialogProperties(
                        usePlatformDefaultWidth = false,
                        dismissOnBackPress = false,
                        dismissOnClickOutside = false,
                        decorFitsSystemWindows = false,
                    ),
            ) {
                BackHandler(enabled = true) {
                    if (call.sessionState == CallSessionState.ENDED) controller.dismissEndedCall()
                }
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(VipiMotion.fadeSpec(motionEnabled)),
                    exit = fadeOut(VipiMotion.fadeSpec(motionEnabled)),
                ) {
                    CallScreen(
                        call = call,
                        controller = controller,
                        chat = chat,
                        onOpenLeaveCallMe = { showCallMeAfterMiss = true },
                    )
                }
                if (showCallMeAfterMiss && chat != null) {
                    CallMeSheet(
                        chat = chat,
                        peer = call.peer,
                        scope = scope,
                        onSent = {
                            showCallMeAfterMiss = false
                            controller.dismissEndedCall()
                        },
                        onError = { showCallMeAfterMiss = false },
                        onDismiss = { showCallMeAfterMiss = false },
                    )
                }
            }
        }
    }
}

/**
 * Focused incoming-ringing, ended/missed, and instant-clips call screen with zero duplicate chat
 * surface or composer mockup. Live calls run inside the peer's real `FriendConversationScreen`.
 */
@Composable
internal fun CallScreen(
    call: ActiveVoiceCallState,
    controller: VoiceCallController,
    chat: ChatSession? = null,
    onOpenLeaveCallMe: () -> Unit = {},
) {
    val context = LocalContext.current
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    CallStatusBarAppearanceEffect(isDarkHeader = true)

    val elapsedSec = rememberCallElapsedSeconds(call)
    var micPermissionNeededNotice by remember(call.callId) { mutableStateOf(false) }
    var stageFraction by remember(call.callId) { mutableFloatStateOf(0.54f) }

    val answerMicLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                micPermissionNeededNotice = false
                controller.answerIncomingCall()
            } else {
                micPermissionNeededNotice = true
            }
        }

    fun answerWithMicCheck() {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) {
            micPermissionNeededNotice = false
            controller.answerIncomingCall()
        } else {
            answerMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(call.callId, call.sessionState, controller.deferredNotificationAnswerCallId) {
        if (
            call.sessionState == CallSessionState.INCOMING_RINGING &&
                controller.consumeDeferredNotificationAnswer(call.callId)
        ) {
            answerWithMicCheck()
        }
    }

    val horizonProps = chat?.let {
        rememberDirectHorizonProps(it, call.peer, isMessageRequest = false, blocked = false)
    }
    val localDisplayName = horizonProps?.first?.second ?: "You"
    val localPlaceId = horizonProps?.first?.third
    val statusText = formatCallStatusLine(call, elapsedSec)

    Surface(
        modifier = Modifier.fillMaxSize().testTag("voice-call-screen"),
        color = palette.canvas,
        contentColor = palette.ink,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val totalHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
            val safeStageFrac = CallHorizonMath.clampStageFraction(stageFraction)

            Column(modifier = Modifier.fillMaxSize()) {
                CallHorizonStage(
                    call = call,
                    statusText = statusText,
                    localDisplayName = localDisplayName,
                    localPlaceId = localPlaceId,
                    motionEnabled = motionEnabled,
                    stageFraction = safeStageFrac,
                    onStageFractionDrag = { deltaPx ->
                        stageFraction =
                            CallHorizonMath.clampStageFraction(
                                stageFraction + deltaPx / totalHeightPx
                            )
                    },
                    modifier = Modifier.fillMaxWidth().weight(safeStageFrac),
                )

                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (
                        call.sessionState == CallSessionState.INCOMING_RINGING && call.isPreRingWarm
                    ) {
                        Text(
                            text = stringResource(R.string.call_pre_ring_warm),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.action,
                            modifier = Modifier.testTag("call-prering-warm-label"),
                        )
                    }
                    CallHealthBannerSlot(
                        call = call,
                        onUsePhoneMic = controller::usePhoneMic,
                        onSwitchInstantClips = controller::switchToInstantClips,
                    )
                }

                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .weight((1f - safeStageFrac).coerceAtLeast(0.24f))
                            .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        call.sessionState == CallSessionState.INSTANT_CLIPS ->
                            InstantClipsSection(call = call, controller = controller)
                        call.sessionState == CallSessionState.ENDED && call.showLeaveCallMeOffer ->
                            MissedCallLeaveCardPrompt(
                                onLeaveCard = onOpenLeaveCallMe,
                                onDismiss = controller::dismissEndedCall,
                            )
                        else -> Unit
                    }
                }

                CallBottomDockHost(
                    call = call,
                    controller = controller,
                    micPermissionNeededNotice = micPermissionNeededNotice,
                    onAnswer = ::answerWithMicCheck,
                )
            }
        }
    }
}

@Composable
private fun CallBottomDockHost(
    call: ActiveVoiceCallState,
    controller: VoiceCallController,
    micPermissionNeededNotice: Boolean,
    onAnswer: () -> Unit,
) {
    val context = LocalContext.current
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        color = palette.surface,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (call.sessionState) {
                CallSessionState.INCOMING_RINGING -> {
                    if (micPermissionNeededNotice) {
                        Text(
                            text = stringResource(R.string.call_mic_permission_required),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("call-mic-permission-notice"),
                        )
                        TextButton(
                            onClick = { co.fallsoft.vipi.media.openAppDetailsSettings(context) },
                            modifier = Modifier.testTag("call-mic-open-settings"),
                        ) {
                            Text(stringResource(R.string.notification_open_settings_button))
                        }
                    }
                    IncomingCallActions(
                        onDecline = controller::declineIncomingCall,
                        onAnswer = onAnswer,
                    )
                }
                CallSessionState.ENDED ->
                    OutlinedButton(
                        onClick = controller::dismissEndedCall,
                        modifier = Modifier.testTag("call-done-button"),
                    ) {
                        Text(stringResource(R.string.call_action_close))
                    }
                else -> ActiveCallControls(call = call, controller = controller)
            }
        }
    }
}

@Composable
private fun CallStatusBarAppearanceEffect(isDarkHeader: Boolean) {
    val view = LocalView.current
    val dialogWindow = remember(view) { (view.parent as? DialogWindowProvider)?.window }
    StatusBarHeaderAppearanceEffect(isDarkHeader = isDarkHeader)
    if (dialogWindow != null) {
        StatusBarHeaderAppearanceEffect(isDarkHeader = isDarkHeader, window = dialogWindow)
    }
}

internal fun formatCallElapsedTime(elapsedSec: Long): String {
    val safeSec = elapsedSec.coerceAtLeast(0L)
    val hours = safeSec / 3600L
    val minutes = (safeSec % 3600L) / 60L
    val seconds = safeSec % 60L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}

@StringRes
internal fun callEndReasonStringRes(reason: CallEndReason?): Int =
    when (reason) {
        CallEndReason.DECLINED -> R.string.call_status_declined
        CallEndReason.BUSY -> R.string.call_status_busy
        CallEndReason.MISSED -> R.string.call_status_no_answer
        CallEndReason.FAILED -> R.string.call_status_failed
        CallEndReason.COMPLETED,
        null -> R.string.call_status_ended
    }

@Composable
internal fun formatCallStatusLine(call: ActiveVoiceCallState, elapsedSec: Long): String =
    when (call.sessionState) {
        CallSessionState.OUTGOING_DIALING -> stringResource(R.string.call_status_dialing)
        CallSessionState.INCOMING_RINGING -> stringResource(R.string.call_status_ringing)
        CallSessionState.CONNECTING -> stringResource(R.string.call_status_connecting)
        CallSessionState.RECONNECTING -> stringResource(R.string.call_status_reconnecting)
        CallSessionState.INSTANT_CLIPS -> stringResource(R.string.call_clips_title)
        CallSessionState.ENDED -> stringResource(callEndReasonStringRes(call.endReason))
        CallSessionState.CONNECTED,
        CallSessionState.IDLE -> formatCallElapsedTime(elapsedSec)
    }
