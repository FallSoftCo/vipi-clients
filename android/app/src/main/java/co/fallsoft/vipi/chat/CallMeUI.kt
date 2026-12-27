package co.fallsoft.vipi.chat

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PhoneCallback
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.NotificationsPaused
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.R
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Composer sheet for sending a polite, zero-ring `"Call Me"` ping (`call_me`) in a 1:1 chat.
 *
 * Triggered from the 1:1 `⋯` overflow menu (`"Ask for a call back"`).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CallMeSheet(
    chat: ChatSession,
    peer: UUID,
    scope: CoroutineScope,
    onSent: () -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val peerName = chat.name(peer)
    var urgency by remember { mutableStateOf(CallMeUrgency.CASUAL) }
    var preset by remember { mutableStateOf(CallMeTimingPreset.WHEN_FREE) }
    var topic by remember { mutableStateOf("") }
    val urgentAllowed =
        remember(chat.revision, peer) {
            chat.streakVault?.let { CallMeStore.canSendUrgent(it, peer) } ?: true
        }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .testTag("callme-sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.PhoneCallback,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column {
                    Text(
                        stringResource(R.string.callme_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(R.string.callme_sheet_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.callme_urgency_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CallMeUrgency.entries.forEach { option ->
                        val enabled = option != CallMeUrgency.URGENT || urgentAllowed
                        FilterChip(
                            selected = urgency == option,
                            enabled = enabled,
                            onClick = { urgency = option },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("callme-urgency-${option.wire}"),
                        )
                    }
                }
                if (urgency == CallMeUrgency.CASUAL) {
                    Text(
                        stringResource(R.string.callme_urgency_casual_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (!urgentAllowed) {
                    Text(
                        stringResource(R.string.callme_urgency_urgent_cooldown),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.callme_timing_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CallMeTimingPreset.entries.forEach { option ->
                        FilterChip(
                            selected = preset == option,
                            onClick = { preset = option },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("callme-timing-${option.name.lowercase()}"),
                        )
                    }
                }
            }

            OutlinedTextField(
                value = topic,
                onValueChange = { candidate ->
                    val cleaned = candidate.replace("\n", " ").take(CallMePayload.MAX_TOPIC_LENGTH)
                    topic = cleaned
                },
                label = { Text(stringResource(R.string.callme_topic_hint)) },
                singleLine = true,
                supportingText = { Text("${topic.length}/${CallMePayload.MAX_TOPIC_LENGTH}") },
                modifier = Modifier.fillMaxWidth().testTag("callme-topic-input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel_action))
                }
                Button(
                    onClick = {
                        val effectiveUrgency =
                            if (urgency == CallMeUrgency.URGENT && !urgentAllowed)
                                CallMeUrgency.SOON
                            else urgency
                        val payload =
                            CallMePayload.createRequest(
                                preset = preset,
                                urgency = effectiveUrgency,
                                topic = topic,
                                nowMs = System.currentTimeMillis(),
                            )
                        try {
                            chat.sendWithFeatures(
                                text = payload.plainTextFallback(),
                                peer = peer,
                                features = ChatFeatures(callMe = payload),
                                silent = payload.isSilentOnWire,
                            )
                            onDismiss()
                            onSent()
                            scope.launch { chat.synchronize() }
                        } catch (failure: Exception) {
                            onError(ChatSession.explanation(context, failure))
                        }
                    },
                    enabled = chat.ready && peer !in chat.peersNeedingRecovery,
                    modifier = Modifier.testTag("callme-send-button"),
                ) {
                    Icon(Icons.Outlined.Call, null, Modifier.size(18.dp))
                    Text(
                        " ${stringResource(R.string.callme_send_to_peer, peerName)}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * Calm dismissible sticky top banner rendered below the 1:1 conversation header when an active,
 * un-expired `"Call Me"` ping exists for a trusted peer.
 */
@Composable
private fun CallMeCallbackButton(
    chat: ChatSession,
    peer: UUID,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val callController = remember(context) { VoiceCallController.ensureInitialized(context) }
    fun startRealCallback() {
        val gate = callController.startOutgoingCall(chat, peer)
        explainCallGateFailure(context, gate)?.let(onError)
    }
    var showCallbackMicSettings by remember { mutableStateOf(false) }
    val callbackMicLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startRealCallback()
            else if (co.fallsoft.vipi.media.isMicPermissionPermanentlyDenied(context))
                showCallbackMicSettings = true
            else onError(context.getString(R.string.call_mic_permission_required))
        }
    if (showCallbackMicSettings) {
        co.fallsoft.vipi.media.MicPermissionSettingsDialog(
            messageRes = R.string.call_mic_permission_required,
            onOpenSettings = { co.fallsoft.vipi.media.openAppDetailsSettings(context) },
            onDismiss = { showCallbackMicSettings = false },
        )
    }
    Button(
        onClick = {
            val granted =
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            if (granted) startRealCallback()
            else callbackMicLauncher.launch(Manifest.permission.RECORD_AUDIO)
        },
        modifier = Modifier.testTag("callme-callback-button"),
    ) {
        Icon(Icons.Outlined.Call, null, Modifier.size(16.dp))
        Text(" ${stringResource(R.string.callme_call_back_action)}", fontSize = 13.sp)
    }
}

@Composable
internal fun CallMeBanner(
    chat: ChatSession,
    peer: UUID,
    blocked: Boolean,
    isMessageRequest: Boolean,
    scope: CoroutineScope,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val motionEnabled = rememberVipiMotionEnabled()
    var nowMs by remember(peer) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(peer) {
        while (true) {
            delay(30_000L)
            nowMs = System.currentTimeMillis()
        }
    }
    val record =
        remember(chat.revision, peer, nowMs, blocked, isMessageRequest) {
            if (blocked || isMessageRequest) null
            else chat.streakVault?.let { CallMeStore.activeForPeer(it, peer, nowMs) }
        }
    val visible = CallMeStateMachine.isBannerVisible(record, nowMs)
    val peerName = chat.name(peer)

    AnimatedVisibility(
        visible = visible && record != null,
        enter =
            expandVertically(VipiMotion.smoothIntSize(motionEnabled)) +
                fadeIn(VipiMotion.fadeSpec(motionEnabled)),
        exit =
            shrinkVertically(VipiMotion.exitFastIntSize(motionEnabled)) +
                fadeOut(VipiMotion.fadeSpec(motionEnabled)),
        modifier = modifier,
    ) {
        val active = record ?: return@AnimatedVisibility
        val payload = active.payload
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("callme-active-banner"),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.PhoneCallback,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        val urgencyLabel = callMeUrgencyLabel(payload.urgency)
                        val headline =
                            stringResource(
                                if (active.outgoing) R.string.callme_banner_outgoing
                                else R.string.callme_banner_incoming,
                                peerName,
                                urgencyLabel,
                            )
                        Text(
                            headline,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val detail = buildCallMeDetailLine(payload, nowMs)
                        Text(
                            detail,
                            style = MaterialTheme.typography.bodySmall,
                            color =
                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val bannerOutline =
                        BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.42f),
                        )
                    val bannerOutlinedColors =
                        ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    if (active.outgoing) {
                        OutlinedButton(
                            onClick = {
                                val cancel =
                                    CallMePayload.createFollowUp(payload, CallMeAction.CANCEL)
                                try {
                                    chat.sendWithFeatures(
                                        text = cancel.plainTextFallback(),
                                        peer = peer,
                                        features = ChatFeatures(callMe = cancel),
                                        silent = true,
                                    )
                                    scope.launch { chat.synchronize() }
                                } catch (failure: Exception) {
                                    onError(ChatSession.explanation(context, failure))
                                }
                            },
                            border = bannerOutline,
                            colors = bannerOutlinedColors,
                            modifier = Modifier.testTag("callme-cancel-button"),
                        ) {
                            Text(stringResource(R.string.callme_cancel_action), fontSize = 13.sp)
                        }
                    } else {
                        CallMeCallbackButton(chat = chat, peer = peer, onError = onError)
                        OutlinedButton(
                            onClick = {
                                val vault = chat.streakVault ?: return@OutlinedButton
                                CallMeStore.snooze(vault, peer)
                                CallMeReminderWorker.scheduleSnooze(
                                    context = context,
                                    accountUserId = chat.userID,
                                    peer = peer,
                                    pingId = payload.id,
                                )
                                chat.bumpRevision()
                                Toast.makeText(
                                        context,
                                        R.string.callme_snoozed_toast,
                                        Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            },
                            border = bannerOutline,
                            colors = bannerOutlinedColors,
                            modifier = Modifier.testTag("callme-snooze-button"),
                        ) {
                            Icon(Icons.Outlined.NotificationsPaused, null, Modifier.size(15.dp))
                            Text(
                                " ${stringResource(R.string.callme_snooze_action)}",
                                fontSize = 12.sp,
                            )
                        }
                        TextButton(
                            onClick = {
                                CallMeReminderWorker.cancelPeer(context, peer)
                                val ack = CallMePayload.createFollowUp(payload, CallMeAction.ACK)
                                try {
                                    chat.sendWithFeatures(
                                        text = ack.plainTextFallback(),
                                        peer = peer,
                                        features = ChatFeatures(callMe = ack),
                                        silent = true,
                                    )
                                    scope.launch { chat.synchronize() }
                                } catch (failure: Exception) {
                                    onError(ChatSession.explanation(context, failure))
                                }
                            },
                            modifier = Modifier.testTag("callme-ack-button"),
                        ) {
                            Text(
                                stringResource(R.string.callme_cant_today_action),
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Actionable missed-call-style indicator badge shown on an Inbox row (`"Wants a call · Soon"`). */
@Composable
internal fun CallMeInboxBadge(record: CallMeRecord, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier.testTag("inbox-callme-badge-${record.peerId}"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.PhoneCallback,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = CallMeStateMachine.inboxBadgeText(record),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Compact timeline ledger pill rendered inside a 1:1 message bubble carrying a `call_me` payload.
 */
@Composable
private fun callMeUrgencyLabel(urgency: CallMeUrgency): String =
    when (urgency) {
        CallMeUrgency.CASUAL -> stringResource(R.string.callme_urgency_casual)
        CallMeUrgency.SOON -> stringResource(R.string.callme_urgency_soon)
        CallMeUrgency.URGENT -> stringResource(R.string.callme_urgency_urgent)
    }

@Composable
internal fun CallMeInlinePill(payload: CallMePayload, modifier: Modifier = Modifier) {
    val label =
        when (payload.action) {
            CallMeAction.REQUEST -> {
                val base =
                    stringResource(
                        R.string.callme_inline_request,
                        callMeUrgencyLabel(payload.urgency),
                    )
                val topic = payload.topic?.takeIf { it.isNotBlank() }
                if (topic != null) "$base · $topic" else base
            }
            CallMeAction.ACK -> stringResource(R.string.callme_inline_cant_today)
            CallMeAction.CANCEL -> stringResource(R.string.callme_inline_cancelled)
            CallMeAction.RESOLVED -> stringResource(R.string.callme_inline_resolved)
        }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        modifier =
            modifier.padding(horizontal = 8.dp, vertical = 4.dp).testTag("callme-inline-pill"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.PhoneCallback,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Pure guard ensuring `call_me` system bubbles never run through Immersion partial-word translation
 * (which previously rendered mixed Spanglish like `"Call me · Cuando free"`).
 */
internal fun shouldBypassImmersionForCallMe(features: ChatFeatures?): Boolean =
    features?.callMe != null

internal fun resolveCallMeBubbleText(
    payload: CallMePayload,
    baseCallMeLabel: String,
    windowLabel: String,
): String {
    val line = "📞 ${baseCallMeLabel.replace("%1\$s", windowLabel)}"
    val topic = payload.topic?.trim()?.takeIf { it.isNotEmpty() }
    return if (topic != null) "$line — $topic" else line
}

@Composable
internal fun callMeWindowLabel(payload: CallMePayload, nowMs: Long): String {
    val remainingMin = ((payload.expiresAtMs - nowMs).coerceAtLeast(0L) / 60_000L).toInt()
    return when (payload.window) {
        CallMeWindow.WHEN_FREE -> stringResource(R.string.callme_window_when_free)
        CallMeWindow.AFTER_DELAY ->
            if (payload.delayMin >= 60 && payload.delayMin % 60 == 0)
                stringResource(R.string.callme_window_after_hours, payload.delayMin / 60)
            else stringResource(R.string.callme_window_in_minutes, payload.delayMin)
        CallMeWindow.AVAILABLE_FOR ->
            if (remainingMin > 0) stringResource(R.string.callme_window_available_for, remainingMin)
            else stringResource(R.string.callme_window_free_now)
    }
}

@Composable
private fun buildCallMeDetailLine(payload: CallMePayload, nowMs: Long): String {
    val windowText = callMeWindowLabel(payload, nowMs)
    val topic = payload.topic?.takeIf { it.isNotBlank() }
    return if (topic != null) "$windowText · “$topic”" else windowText
}
