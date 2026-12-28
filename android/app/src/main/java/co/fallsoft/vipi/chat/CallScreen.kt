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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import kotlinx.coroutines.delay

/** Root-level Compose overlay presenting any active/incoming/dialing 1:1 E2EE voice call. */
@Composable
internal fun VoiceCallOverlayHost(chat: ChatSession?) {
    val context = LocalContext.current
    val controller = remember(context) { VoiceCallController.ensureInitialized(context) }
    LaunchedEffect(chat, chat?.ready) { controller.attachSession(chat) }
    val call = controller.activeCall ?: return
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

/**
 * Calm full-screen Guava & ink 1:1 E2EE voice call overlay with zero visual clutter during healthy
 * calls, asymmetric anti-`"Can you hear me?"` pills strictly during active speech stalls, 1-tap
 * `[Use Phone Mic]` BT fault recovery, and in-call Instant Clips mode with `0.75×` learner replay.
 */
@Composable
internal fun CallScreen(
    call: ActiveVoiceCallState,
    controller: VoiceCallController,
    onOpenLeaveCallMe: () -> Unit = {},
) {
    val context = LocalContext.current
    val palette = vipiPalette()
    CallStatusBarAppearanceEffect(isDarkHeader = palette.canvas.luminance() < 0.5f)
    var elapsedSec by remember(call.callId, call.connectedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(call.callId, call.connectedAtMs, call.sessionState) {
        val start = call.connectedAtMs ?: return@LaunchedEffect
        while (call.sessionState.isActiveSession) {
            elapsedSec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
            delay(1_000L)
        }
    }

    var micPermissionNeededNotice by remember(call.callId) { mutableStateOf(false) }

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

    Surface(
        modifier = Modifier.fillMaxSize().testTag("voice-call-screen"),
        color = palette.canvas,
        contentColor = palette.ink,
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
        ) {
            val compactHeight = maxHeight < 560.dp
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .padding(
                            horizontal = 24.dp,
                            vertical = if (compactHeight) 8.dp else 20.dp,
                        ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = palette.secondary,
                        modifier = Modifier.size(15.dp),
                    )
                    val sasCode = call.dtlsFingerprintPrefix
                    Text(
                        text =
                            if (sasCode != null) {
                                "${stringResource(R.string.call_encrypted_subtitle)} · $sasCode"
                            } else {
                                stringResource(R.string.call_encrypted_subtitle)
                            },
                        style =
                            MaterialTheme.typography.labelMedium.copy(
                                fontFamily = if (sasCode != null) FontFamily.Monospace else null
                            ),
                        color = palette.secondary,
                        modifier = Modifier.testTag("call-dtls-sas-code"),
                    )
                }

                Spacer(Modifier.height(if (compactHeight) 6.dp else 24.dp))
                if (!compactHeight || call.sessionState != CallSessionState.INSTANT_CLIPS) {
                    ContactAvatar(call.peerName, call.peer, if (compactHeight) 44.dp else 84.dp)
                    Spacer(Modifier.height(if (compactHeight) 4.dp else 14.dp))
                }
                Text(
                    text = call.peerName,
                    style =
                        if (compactHeight) MaterialTheme.typography.titleLarge
                        else MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("call-peer-name"),
                )
                Spacer(Modifier.height(if (compactHeight) 2.dp else 6.dp))
                Text(
                    text = formatCallStatusLine(call, elapsedSec),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondary,
                    modifier = Modifier.testTag("call-status-line"),
                )
                if (call.sessionState == CallSessionState.INCOMING_RINGING && call.isPreRingWarm) {
                    Spacer(Modifier.height(if (compactHeight) 2.dp else 6.dp))
                    Text(
                        text = stringResource(R.string.call_pre_ring_warm),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.action,
                        modifier = Modifier.testTag("call-prering-warm-label"),
                    )
                }

                Spacer(Modifier.height(if (compactHeight) 6.dp else 18.dp))
                CallHealthBannerSlot(
                    call = call,
                    onUsePhoneMic = controller::usePhoneMic,
                    onSwitchInstantClips = controller::switchToInstantClips,
                )

                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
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
                    }
                }

                when (call.sessionState) {
                    CallSessionState.INCOMING_RINGING -> {
                        if (micPermissionNeededNotice) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(bottom = 12.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.call_mic_permission_required),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.testTag("call-mic-permission-notice"),
                                )
                                TextButton(
                                    onClick = {
                                        co.fallsoft.vipi.media.openAppDetailsSettings(context)
                                    },
                                    modifier = Modifier.testTag("call-mic-open-settings"),
                                ) {
                                    Text(stringResource(R.string.notification_open_settings_button))
                                }
                            }
                        }
                        IncomingCallActions(
                            onDecline = controller::declineIncomingCall,
                            onAnswer = ::answerWithMicCheck,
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
                Spacer(Modifier.height(if (compactHeight) 4.dp else 12.dp))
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
private fun formatCallStatusLine(call: ActiveVoiceCallState, elapsedSec: Long): String =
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
