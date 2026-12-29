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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.R
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.formatVoiceNotificationBody
import co.fallsoft.vipi.media.mediaLabel
import co.fallsoft.vipi.media.sanitizeTranscriptPreview
import co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.text.DateFormat
import java.util.Date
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

/**
 * Re-invented 3-zone smartphone voice call architecture:
 * - **Top (~38% default, resizable 24%–72%)**: Shared Living Horizon Call Stage with illustrated
 *   callers & live audio-level ribbons driven by real WebRTC `media-source` & `inbound-rtp` stats.
 * - **Middle (~48%)**: Live browsable conversation transcript (`chat.messages(call.peer)`) + inline
 *   quick-message composer (`chat.send(...)`) without ever leaving the call!
 * - **Bottom (~14%)**: Floating thumb-zone glass call dock (`Mute`, `Audio Route`, `Quick Chat`,
 *   `End Call`).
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

    var elapsedSec by remember(call.callId, call.connectedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(call.callId, call.connectedAtMs, call.sessionState) {
        val start = call.connectedAtMs ?: return@LaunchedEffect
        while (call.sessionState.isActiveSession) {
            elapsedSec = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0L)
            delay(1_000L)
        }
    }

    var micPermissionNeededNotice by remember(call.callId) { mutableStateOf(false) }
    var stageFraction by remember(call.callId) { mutableFloatStateOf(0.38f) }
    var showQuickComposer by remember(call.callId) { mutableStateOf(false) }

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
        BoxWithConstraints(modifier = Modifier.fillMaxSize().imePadding()) {
            val density = LocalDensity.current
            val totalHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
            val imeVisible = WindowInsets.ime.getBottom(density) > 0
            val safeStageFrac = CallHorizonMath.clampStageFraction(stageFraction)
            val effectiveStageFrac =
                if (imeVisible) safeStageFrac.coerceAtMost(0.22f) else safeStageFrac

            Column(modifier = Modifier.fillMaxSize()) {
                // Zone 1 — Shared Living Horizon Call Stage (~38%, smoothly draggable; capped when
                // IME open)
                CallHorizonStage(
                    call = call,
                    statusText = statusText,
                    localDisplayName = localDisplayName,
                    localPlaceId = localPlaceId,
                    motionEnabled = motionEnabled,
                    stageFraction = effectiveStageFrac,
                    onStageFractionDrag = { deltaPx ->
                        stageFraction =
                            CallHorizonMath.clampStageFraction(
                                stageFraction + deltaPx / totalHeightPx
                            )
                    },
                    modifier = Modifier.fillMaxWidth().weight(effectiveStageFrac),
                )

                // Health / Pre-ring warm banners
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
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

                // Zone 2 — Live Browsable In-Call Chat / Instant Clips / Missed Prompt
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .weight((1f - effectiveStageFrac).coerceAtLeast(0.28f))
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
                        else ->
                            CallLiveChatTranscriptPane(
                                chat = chat,
                                call = call,
                                showQuickComposer = showQuickComposer,
                                modifier = Modifier.fillMaxSize(),
                            )
                    }
                }

                // Zone 3 — Floating Thumb-Zone Glass Call Dock
                CallBottomDockHost(
                    call = call,
                    controller = controller,
                    micPermissionNeededNotice = micPermissionNeededNotice,
                    chatAvailable = chat != null,
                    showQuickComposer = showQuickComposer,
                    onToggleChatCompose = { showQuickComposer = !showQuickComposer },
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
    chatAvailable: Boolean,
    showQuickComposer: Boolean,
    onToggleChatCompose: () -> Unit,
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
                    .padding(horizontal = 16.dp, vertical = 12.dp),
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
                else ->
                    ActiveCallControls(
                        call = call,
                        controller = controller,
                        chatComposeOpen = showQuickComposer,
                        onToggleChatCompose = if (chatAvailable) onToggleChatCompose else null,
                    )
            }
        }
    }
}

@Composable
private fun CallLiveChatTranscriptPane(
    chat: ChatSession?,
    call: ActiveVoiceCallState,
    showQuickComposer: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    if (chat == null) {
        Text(
            text = "Messages appear here while you talk",
            color = palette.secondary,
            style = MaterialTheme.typography.bodySmall,
        )
        return
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    val imeInsets = WindowInsets.ime
    val imeVisible by
        remember(density, imeInsets) {
            derivedStateOf { imeInsets.getBottom(density) > 0 }
        }
    val revision = chat.revision
    val messages = remember(chat, call.peer, revision) { chat.messages(call.peer).asReversed() }
    val listState = rememberLazyListState()
    val isNearBottom by
        remember(listState) {
            derivedStateOf {
                val info = listState.layoutInfo
                val total = info.totalItemsCount
                if (total == 0) {
                    true
                } else {
                    val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                    !listState.canScrollForward || lastVisible >= total - 2
                }
            }
        }
    var draft by remember(call.callId) { mutableStateOf("") }
    var sendError by remember(call.callId) { mutableStateOf<String?>(null) }
    var localSendSeq by remember(call.callId) { mutableIntStateOf(0) }
    val timeFormat = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    LaunchedEffect(call.callId, localSendSeq) {
        if (messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex)
        }
    }
    LaunchedEffect(messages.lastOrNull()?.id, showQuickComposer, imeVisible) {
        if (messages.isNotEmpty() && isNearBottom) {
            listState.scrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (messages.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Browse or share a note with ${call.peerName} mid-call",
                    color = palette.secondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("call-live-chat-list"),
            ) {
                items(messages, key = { it.id }) { item ->
                    val align = if (item.outgoing) Alignment.End else Alignment.Start
                    val bubbleBg = if (item.outgoing) palette.outgoing else palette.surface
                    val bubbleText = formatCallLiveChatBubbleText(context, item)
                    if (bubbleText.isBlank()) return@items
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = align,
                    ) {
                        Box(
                            modifier =
                                Modifier.widthIn(max = 280.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(bubbleBg)
                                    .border(
                                        0.5.dp,
                                        palette.separator.copy(alpha = 0.6f),
                                        RoundedCornerShape(16.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = bubbleText,
                                color = palette.ink,
                                fontSize = 14.sp,
                                lineHeight = 19.sp,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = timeFormat.format(Date(item.displayTimeMs)),
                            color = palette.secondary.copy(alpha = 0.72f),
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }

        if (showQuickComposer) {
            sendError?.let { msg ->
                Text(
                    text = msg,
                    color = palette.failed,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surface)
                        .border(
                            1.dp,
                            palette.outline.copy(alpha = 0.35f),
                            RoundedCornerShape(999.dp),
                        )
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        if (sendError != null) sendError = null
                    },
                    textStyle = TextStyle(color = palette.ink, fontSize = 14.sp),
                    cursorBrush = SolidColor(palette.action),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("call-quick-compose-input"),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (draft.isEmpty()) {
                                Text(
                                    text = "Message ${call.peerName}…",
                                    color = palette.secondary,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        }
                    },
                )
                val canSend = draft.isNotBlank() && chat.ready
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) palette.action else palette.action.copy(alpha = 0.32f)
                            )
                            .semantics { role = Role.Button }
                            .clickable(enabled = canSend) {
                                val textToSend = draft.trim()
                                try {
                                    chat.send(textToSend, call.peer)
                                    chat.requestSynchronize()
                                    draft = ""
                                    sendError = null
                                    localSendSeq++
                                } catch (err: Exception) {
                                    sendError = ChatSession.explanation(context, err)
                                }
                            }
                            .testTag("call-quick-compose-send"),
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Send,
                        contentDescription = "Send",
                        tint = palette.onAction,
                        modifier = Modifier.size(16.dp),
                    )
                }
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

private fun formatCallLiveChatBubbleText(
    context: android.content.Context,
    item: ChatItem,
): String {
    if (item.hasVoiceOnlyPlaceholder) {
        val fallbackLabel = context.getString(AttachmentKind.VOICE.mediaLabel())
        val cleanTranscript =
            sanitizeTranscriptPreview(item.attachments.firstOrNull()?.transcriptPreview)
        return if (cleanTranscript != null) {
            formatVoiceNotificationBody(cleanTranscript, fallbackLabel)
        } else {
            "🎤 $fallbackLabel"
        }
    }
    if (item.hasMediaOnlyPlaceholder) {
        return item.attachments
            .firstOrNull()
            ?.kind
            ?.let { context.getString(it.mediaLabel()) }
            .orEmpty()
    }
    return item.text.ifBlank {
        item.attachments.firstOrNull()?.kind?.let { context.getString(it.mediaLabel()) }.orEmpty()
    }
}
