package co.fallsoft.vipi.chat

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.util.UUID
import kotlinx.coroutines.delay

/** Computes live cross-timezone display status (`>= 2h` delta) refreshing every 60 seconds. */
@Composable
internal fun rememberPeerLocalTimeStatus(
    chat: ChatSession,
    peer: UUID,
    peerName: String,
    enabled: Boolean,
): PeerLocalTimeStatus? {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24Hour = DateFormat.is24HourFormat(context)
    var nowMs by remember(peer) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(peer, enabled) {
        if (!enabled) return@LaunchedEffect
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(60_000L)
        }
    }
    val hint =
        remember(chat.revision, peer, enabled) {
            if (enabled) chat.peerTimezoneHint(peer) else null
        }
    return remember(hint, peerName, nowMs, locale, is24Hour) {
        PeerTimezoneCalculator.compute(
            peerHint = hint,
            peerDisplayName = peerName,
            nowMs = nowMs,
            locale = locale,
            is24Hour = is24Hour,
        )
    }
}

/** Calm local-time whisper row surfaced inside [LanguageBridgeSheet] when peer is >= 2h away. */
@Composable
internal fun LanguageBridgeLocalTimeRow(
    status: PeerLocalTimeStatus,
    peerName: String,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.7f)),
        modifier = modifier.fillMaxWidth().testTag("language-bridge-local-time"),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector =
                    if (status.isPeerQuietHours) Icons.Outlined.Bedtime
                    else Icons.Outlined.Schedule,
                contentDescription = null,
                tint = palette.action,
                modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text =
                        stringResource(
                            R.string.peer_local_time_for_name,
                            status.formattedTime,
                            peerName,
                        ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = palette.ink,
                )
                if (status.isPeerQuietHours) {
                    Text(
                        text = stringResource(R.string.peer_local_time_quiet_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondary,
                    )
                }
            }
        }
    }
}

/**
 * Subtle calm crescent composer pill surfaced during a trusted 1:1 peer's quiet hours
 * (`22:00–07:00`, >= 2h timezone offset) offering 1-tap `"Send quietly"`.
 */
@Composable
internal fun PeerQuietHoursWhisperPill(
    status: PeerLocalTimeStatus?,
    peerName: String,
    hasDraftText: Boolean,
    canSendNow: Boolean,
    quietArmed: Boolean,
    onSendQuietlyNow: () -> Unit,
    onToggleQuietArmed: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
) {
    val palette = vipiPalette()
    val visible = status?.isPeerQuietHours == true
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter =
            expandVertically(VipiMotion.smoothIntSize(motionEnabled)) +
                fadeIn(VipiMotion.fadeSpec(motionEnabled)),
        exit =
            shrinkVertically(VipiMotion.exitFastIntSize(motionEnabled)) +
                fadeOut(VipiMotion.fadeSpec(motionEnabled)),
    ) {
        val activeStatus = status ?: return@AnimatedVisibility
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (quietArmed) palette.practiceFill else palette.surface,
            border =
                BorderStroke(
                    1.dp,
                    if (quietArmed) palette.action.copy(alpha = 0.4f)
                    else palette.separator.copy(alpha = 0.75f),
                ),
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("quiet-hours-whisper"),
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Bedtime,
                    contentDescription = null,
                    tint = palette.action,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text =
                        stringResource(
                            R.string.peer_local_time_for_name,
                            activeStatus.formattedTime,
                            peerName,
                        ),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        if (hasDraftText && canSendNow) onSendQuietlyNow() else onToggleQuietArmed()
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("quiet-hours-send-quietly"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsOff,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text =
                            stringResource(
                                if (quietArmed && !hasDraftText) R.string.send_quietly_armed
                                else R.string.send_quietly_action
                            ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
    }
}

/**
 * 1:1 Send button supporting normal tap AND long-press `"Send quietly"` (`silent = true`),
 * preserving exact `"message-send"` testTag, `Role.Button`, and enablement semantics.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun QuietAwareSendButton(
    enabled: Boolean,
    quietArmed: Boolean,
    rotationZ: Float,
    onSend: (silent: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val sendLabel = stringResource(R.string.send_message)
    val sendQuietlyLabel = stringResource(R.string.send_quietly_action)
    var showQuietMenu by remember { mutableStateOf(false) }

    val containerColor =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
            quietArmed -> MaterialTheme.colorScheme.secondaryContainer
            else -> MaterialTheme.colorScheme.primary
        }
    val contentColor =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            quietArmed -> MaterialTheme.colorScheme.onSecondaryContainer
            else -> MaterialTheme.colorScheme.onPrimary
        }

    Box(modifier = modifier) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            modifier =
                Modifier.size(48.dp)
                    .graphicsLayer { this.rotationZ = rotationZ }
                    .clip(CircleShape)
                    .combinedClickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClickLabel = if (quietArmed) sendQuietlyLabel else sendLabel,
                        onLongClickLabel = sendQuietlyLabel,
                        onClick = {
                            VipiHaptics.sendCommit(view)
                            onSend(quietArmed)
                        },
                        onLongClick = {
                            VipiHaptics.reactionPick(view)
                            showQuietMenu = true
                        },
                    )
                    .semantics {
                        contentDescription = if (quietArmed) sendQuietlyLabel else sendLabel
                        if (enabled) {
                            customActions =
                                listOf(
                                    CustomAccessibilityAction(sendQuietlyLabel) {
                                        onSend(true)
                                        true
                                    }
                                )
                        }
                    }
                    .testTag("message-send"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector =
                        if (quietArmed) Icons.Outlined.NotificationsOff
                        else Icons.Outlined.ArrowUpward,
                    contentDescription = null,
                )
            }
        }
        DropdownMenu(
            expanded = showQuietMenu && enabled,
            onDismissRequest = { showQuietMenu = false },
        ) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(sendQuietlyLabel, fontWeight = FontWeight.Medium)
                        Text(
                            stringResource(R.string.send_quietly_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                leadingIcon = { Icon(Icons.Outlined.NotificationsOff, contentDescription = null) },
                modifier = Modifier.testTag("message-send-quietly-option"),
                onClick = {
                    showQuietMenu = false
                    VipiHaptics.sendCommit(view)
                    onSend(true)
                },
            )
        }
    }
}
