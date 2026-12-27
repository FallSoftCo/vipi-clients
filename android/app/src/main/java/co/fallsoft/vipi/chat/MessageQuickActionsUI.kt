package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.vipiPalette
import java.text.DateFormat
import java.util.Date

/** Target message metadata for opening the local `"Remind me"` preset picker. */
internal data class MessageReminderTarget(
    val messageId: java.util.UUID,
    val senderId: java.util.UUID?,
    val excerpt: String,
    val messageTimestampMs: Long,
)

/**
 * Compact Guava quick-actions pill row (`Save` / `Unsave`, `Remind me`, and `Pin as Decision`)
 * mounted underneath the reaction emoji bar inside [MessageReactionOverlayHost].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MessageOverlayQuickActionsBar(
    saved: Boolean,
    onToggleSave: (() -> Unit)?,
    onRemindMe: (() -> Unit)?,
    onPinDecision: (() -> Unit)? = null,
    onOpenGrammar: (() -> Unit)? = null,
    moderationMenu: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (
        onToggleSave == null &&
            onRemindMe == null &&
            onPinDecision == null &&
            onOpenGrammar == null &&
            moderationMenu == null
    ) {
        return
    }
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
        modifier = modifier,
    ) {
        FlowRow(
            Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (onToggleSave != null) {
                OverlayQuickActionChip(
                    icon = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    label =
                        stringResource(
                            if (saved) R.string.message_unsave_action
                            else R.string.message_save_action
                        ),
                    tint = if (saved) palette.action else MaterialTheme.colorScheme.onSurface,
                    tag = "message-action-save",
                    onClick = onToggleSave,
                )
            }
            if (onRemindMe != null) {
                OverlayQuickActionChip(
                    icon = Icons.Outlined.Alarm,
                    label = stringResource(R.string.message_remind_me_action),
                    tint = MaterialTheme.colorScheme.onSurface,
                    tag = "message-action-remind",
                    onClick = onRemindMe,
                )
            }
            if (onPinDecision != null) {
                OverlayQuickActionChip(
                    icon = Icons.Outlined.PushPin,
                    label = stringResource(R.string.plans_pin_decision_action),
                    tint = MaterialTheme.colorScheme.onSurface,
                    tag = "message-action-pin-decision",
                    onClick = onPinDecision,
                )
            }
            if (onOpenGrammar != null) {
                OverlayQuickActionChip(
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    label = stringResource(R.string.grammar_menu_action),
                    tint = palette.action,
                    tag = "message-action-grammar",
                    onClick = onOpenGrammar,
                )
            }
            if (moderationMenu != null) {
                moderationMenu()
            }
        }
    }
}

@Composable
private fun OverlayQuickActionChip(
    icon: ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = tint,
        )
    }
}

/**
 * Calm local-only `"Remind me"` preset chooser (`In 1 hour`, `Tonight · 8:00 PM`, `Tomorrow · 9:00
 * AM`).
 */
@Composable
internal fun RemindMePresetDialog(
    onSelectPreset: (ReminderPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val nowMs = System.currentTimeMillis()
    val timeFormatter = DateFormat.getTimeInstance(DateFormat.SHORT, locale)
    val inOneHourTime =
        timeFormatter.format(
            Date(
                ReminderScheduleCalculator.computeTriggerEpochMs(ReminderPreset.IN_ONE_HOUR, nowMs)
            )
        )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remind_me_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RemindMeOptionRow(
                    icon = Icons.Outlined.Schedule,
                    title = stringResource(R.string.remind_me_in_1h),
                    detail = inOneHourTime,
                    tag = "remind-preset-1h",
                    onClick = { onSelectPreset(ReminderPreset.IN_ONE_HOUR) },
                )
                RemindMeOptionRow(
                    icon = Icons.Outlined.Bedtime,
                    title = stringResource(R.string.remind_me_tonight),
                    detail = null,
                    tag = "remind-preset-tonight",
                    onClick = { onSelectPreset(ReminderPreset.TONIGHT) },
                )
                RemindMeOptionRow(
                    icon = Icons.Outlined.WbSunny,
                    title = stringResource(R.string.remind_me_tomorrow),
                    detail = null,
                    tag = "remind-preset-tomorrow",
                    onClick = { onSelectPreset(ReminderPreset.TOMORROW_MORNING) },
                )
                Text(
                    text = stringResource(R.string.remind_me_privacy_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_action)) }
        },
    )
}

@Composable
private fun RemindMeOptionRow(
    icon: ImageVector,
    title: String,
    detail: String?,
    tag: String,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag(tag),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = palette.action,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.secondary,
                )
            }
        }
    }
}
