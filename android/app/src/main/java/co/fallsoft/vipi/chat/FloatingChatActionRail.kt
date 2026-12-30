package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.FloatingNaturalVoicePill
import co.fallsoft.vipi.notifications.ConversationPromptTarget
import co.fallsoft.vipi.notifications.ConversationPromptTrigger
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import co.fallsoft.vipi.notifications.ObserveNotificationAvailability
import co.fallsoft.vipi.notifications.rememberNotificationEnableAction
import co.fallsoft.vipi.notifications.shouldOpenNotificationSettings
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled

/**
 * Compact trailing icon-first action surfaced unobtrusively above the chat composer when manual
 * user intervention is genuinely required (and the soft keyboard is closed). Replaces bulky
 * multi-line alert walls inside the 1:1 and Group chat footers.
 */
internal enum class FloatingChatActionBadge {
    DOWNLOAD,
    CAUTION,
}

@Immutable
internal data class FloatingChatAction(
    val id: String,
    val contentDescription: String,
    val dialogTitle: String,
    val dialogDetail: String,
    val primaryLabel: String? = null,
    val secondaryLabel: String? = null,
    val dismissLabel: String? = null,
    val isError: Boolean = false,
    val isProgress: Boolean = false,
    val icon: ImageVector = Icons.Outlined.ErrorOutline,
    val badge: FloatingChatActionBadge? = null,
    val onPrimary: (() -> Unit)? = null,
    val onSecondary: (() -> Unit)? = null,
    val onDismissAction: (() -> Unit)? = null,
    val onDirectTap: (() -> Unit)? = null,
)

internal enum class FloatingChatIssueKind {
    DEVICE_RECOVERY,
    SECURITY_CHANGED,
    GROUP_RESYNC,
    DOWNLOAD_LANGUAGES,
    VOICE_SETTINGS,
    NOTICE_ERROR,
    NOTIFICATIONS,
}

/**
 * Picks at most one highest-priority compact floating action so chat chrome never stacks alert
 * banners above the composer.
 */
internal fun selectPriorityFloatingIssue(
    needsDeviceRecovery: Boolean = false,
    securityChanged: Boolean = false,
    groupUnbootstrapped: Boolean = false,
    translationRetryNeeded: Boolean = false,
    voiceSettingsNeeded: Boolean = false,
    hasNoticeError: Boolean = false,
    notificationsPromptActive: Boolean = false,
): FloatingChatIssueKind? =
    when {
        needsDeviceRecovery -> FloatingChatIssueKind.DEVICE_RECOVERY
        securityChanged -> FloatingChatIssueKind.SECURITY_CHANGED
        groupUnbootstrapped -> FloatingChatIssueKind.GROUP_RESYNC
        translationRetryNeeded -> FloatingChatIssueKind.DOWNLOAD_LANGUAGES
        voiceSettingsNeeded -> FloatingChatIssueKind.VOICE_SETTINGS
        hasNoticeError -> FloatingChatIssueKind.NOTICE_ERROR
        notificationsPromptActive -> FloatingChatIssueKind.NOTIFICATIONS
        else -> null
    }

internal const val FLOATING_CHAT_RAIL_BOTTOM_OFFSET_DP = 10
internal const val FLOATING_CHAT_RAIL_BUTTON_SIZE_DP = 44
internal const val FLOATING_CHAT_RAIL_BUTTON_GAP_DP = 8
internal const val FLOATING_CHAT_RAIL_CLEARANCE_GAP_DP = 12
internal const val BASE_TIMELINE_BOTTOM_PADDING_DP = 18

internal fun floatingChatRailBottomClearanceDp(
    actionVisible: Boolean,
    voicePillVisible: Boolean,
    baseBottomPaddingDp: Int = BASE_TIMELINE_BOTTOM_PADDING_DP,
): Int {
    val buttonCount = (if (actionVisible) 1 else 0) + (if (voicePillVisible) 1 else 0)
    if (buttonCount == 0) return baseBottomPaddingDp
    val railHeight =
        buttonCount * FLOATING_CHAT_RAIL_BUTTON_SIZE_DP +
            (buttonCount - 1) * FLOATING_CHAT_RAIL_BUTTON_GAP_DP
    return FLOATING_CHAT_RAIL_BOTTOM_OFFSET_DP + railHeight + FLOATING_CHAT_RAIL_CLEARANCE_GAP_DP
}

internal fun shouldShowFloatingChatAction(
    actionPresent: Boolean,
    suppressed: Boolean,
    imeVisible: Boolean,
): Boolean = actionPresent && !suppressed && !imeVisible

internal fun floatingChatActionIcon(kind: FloatingChatIssueKind): ImageVector =
    when (kind) {
        FloatingChatIssueKind.DEVICE_RECOVERY -> Icons.Outlined.Devices
        FloatingChatIssueKind.SECURITY_CHANGED -> Icons.Outlined.GppMaybe
        FloatingChatIssueKind.GROUP_RESYNC -> Icons.Outlined.Sync
        FloatingChatIssueKind.DOWNLOAD_LANGUAGES -> Icons.Outlined.Translate
        FloatingChatIssueKind.VOICE_SETTINGS -> Icons.AutoMirrored.Outlined.VolumeUp
        FloatingChatIssueKind.NOTICE_ERROR -> Icons.Outlined.ErrorOutline
        FloatingChatIssueKind.NOTIFICATIONS -> Icons.Outlined.NotificationsActive
    }

internal data class NotificationPromptActionSpec(
    val titleRes: Int,
    val titleArg: String?,
    val detailRes: Int,
    val detailArg: String?,
    val primaryRes: Int,
    val dismissRes: Int,
    val directTap: Boolean,
)

internal fun resolveNotificationPromptActionSpec(
    prompt: ConversationPromptTarget,
    showSenderAndMessage: Boolean,
    useSettings: Boolean,
): NotificationPromptActionSpec {
    val hasTitle = prompt.title.isNotBlank()
    val (titleRes, titleArg, detailRes, detailArg) =
        when {
            prompt.isGroup ->
                NotificationPromptSpecText(
                    titleRes =
                        if (hasTitle) R.string.notification_prompt_group_title
                        else R.string.notification_prompt_group_title_fallback,
                    titleArg = prompt.title.takeIf { hasTitle },
                    detailRes =
                        when {
                            !showSenderAndMessage ->
                                R.string.notification_prompt_received_body_private
                            hasTitle -> R.string.notification_prompt_group_body
                            else -> R.string.notification_prompt_group_body_fallback
                        },
                    detailArg = prompt.title.takeIf { showSenderAndMessage && hasTitle },
                )
            prompt.trigger == ConversationPromptTrigger.RECEIVED_MESSAGE ->
                NotificationPromptSpecText(
                    titleRes =
                        if (hasTitle) R.string.notification_prompt_received_title
                        else R.string.notification_prompt_received_title_fallback,
                    titleArg = prompt.title.takeIf { hasTitle },
                    detailRes =
                        when {
                            !showSenderAndMessage ->
                                R.string.notification_prompt_received_body_private
                            hasTitle -> R.string.notification_prompt_received_body
                            else -> R.string.notification_prompt_received_body_fallback
                        },
                    detailArg = prompt.title.takeIf { showSenderAndMessage && hasTitle },
                )
            else ->
                NotificationPromptSpecText(
                    titleRes = R.string.notification_prompt_inbox_title,
                    titleArg = null,
                    detailRes =
                        if (showSenderAndMessage) R.string.notification_reply_prompt
                        else R.string.notification_reply_prompt_private,
                    detailArg = prompt.title,
                )
        }
    return NotificationPromptActionSpec(
        titleRes = titleRes,
        titleArg = titleArg,
        detailRes = detailRes,
        detailArg = detailArg,
        primaryRes =
            if (useSettings) R.string.notification_open_settings_button
            else R.string.notification_turn_on_short,
        dismissRes = R.string.notification_reply_later,
        directTap = !useSettings,
    )
}

private data class NotificationPromptSpecText(
    val titleRes: Int,
    val titleArg: String?,
    val detailRes: Int,
    val detailArg: String?,
)

internal fun buildNotificationPromptFloatingAction(
    context: android.content.Context,
    prompt: ConversationPromptTarget,
    showSenderAndMessage: Boolean,
    useSettings: Boolean,
    onEnable: () -> Unit,
    onDismiss: () -> Unit,
): FloatingChatAction {
    val spec = resolveNotificationPromptActionSpec(prompt, showSenderAndMessage, useSettings)
    val title =
        if (spec.titleArg != null) context.getString(spec.titleRes, spec.titleArg)
        else context.getString(spec.titleRes)
    val detail =
        if (spec.detailArg != null) context.getString(spec.detailRes, spec.detailArg)
        else context.getString(spec.detailRes)
    return FloatingChatAction(
        id = "chat-notifications-prompt-${prompt.isGroup}-${prompt.trigger}-${useSettings}",
        contentDescription = context.getString(R.string.notification_prompt_inbox_title),
        dialogTitle = title,
        dialogDetail = detail,
        primaryLabel = context.getString(spec.primaryRes),
        dismissLabel = context.getString(spec.dismissRes),
        icon = floatingChatActionIcon(FloatingChatIssueKind.NOTIFICATIONS),
        onPrimary = onEnable,
        onDismissAction = onDismiss,
        onDirectTap = if (spec.directTap) onEnable else null,
    )
}

@Composable
internal fun rememberNotificationPromptFloatingAction(
    coordinator: NotificationPromptCoordinator?,
    showSenderAndMessage: Boolean,
    eligible: Boolean,
    onPermissionChanged: () -> Unit,
): FloatingChatAction? {
    if (coordinator == null) return null
    val context = LocalContext.current
    coordinator.stateRevision
    ObserveNotificationAvailability(coordinator, onPermissionChanged)
    val enableNotifications = rememberNotificationEnableAction(coordinator, onPermissionChanged)
    if (!eligible || coordinator.notificationsAllowed) return null
    val prompt = coordinator.activeConversationPrompt
    if (prompt == null && coordinator.settingsUnavailable) {
        return FloatingChatAction(
            id = "chat-notifications-settings-unavailable",
            contentDescription = context.getString(R.string.notification_open_settings_button),
            dialogTitle = context.getString(R.string.notification_open_settings_button),
            dialogDetail = context.getString(R.string.notification_open_android_settings_hint),
            primaryLabel = context.getString(android.R.string.ok),
            isError = true,
            icon = floatingChatActionIcon(FloatingChatIssueKind.NOTIFICATIONS),
            onPrimary = { coordinator.clearSettingsUnavailable() },
        )
    }
    val activePrompt = prompt ?: return null
    val useSettings = shouldOpenNotificationSettings(context, coordinator.permissionAsked)
    return buildNotificationPromptFloatingAction(
        context = context,
        prompt = activePrompt,
        showSenderAndMessage = showSenderAndMessage,
        useSettings = useSettings,
        onEnable = {
            coordinator.dismissConversationPrompt(recordCooldown = true)
            enableNotifications()
        },
        onDismiss = { coordinator.dismissConversationPrompt(recordCooldown = true) },
    )
}

/**
 * Trailing-edge frosted `44dp` icon-circle rail anchored above the 1:1 / Group chat composer.
 * Auto-hides completely while the soft keyboard is open, while voice recording is active, or when
 * off the Chat page.
 */
@Composable
internal fun FloatingChatActionRail(
    action: FloatingChatAction?,
    targetLanguage: String,
    speech: SpeechPlayback?,
    downloadsEnabled: Boolean,
    suppressed: Boolean,
    imeVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    var showDetailDialog by remember(action?.id) { mutableStateOf(false) }
    val visibleAction = action?.takeIf {
        shouldShowFloatingChatAction(true, suppressed, imeVisible)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(FLOATING_CHAT_RAIL_BUTTON_GAP_DP.dp),
    ) {
        AnimatedVisibility(
            visible = visibleAction != null,
            enter = VipiMotion.bannerEnter(motionEnabled),
            exit = VipiMotion.bannerExit(motionEnabled),
        ) {
            val current = action ?: return@AnimatedVisibility
            FloatingChatActionButton(
                action = current,
                onClick = {
                    val direct = current.onDirectTap
                    if (direct != null) direct() else showDetailDialog = true
                },
            )
        }
        if (speech != null) {
            FloatingNaturalVoicePill(
                target = targetLanguage,
                speech = speech,
                downloadsEnabled = downloadsEnabled,
                suppressed = suppressed || imeVisible,
            )
        }
    }

    if (showDetailDialog && action != null) {
        AlertDialog(
            onDismissRequest = { showDetailDialog = false },
            title = { Text(action.dialogTitle) },
            text = { Text(action.dialogDetail) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (action.secondaryLabel != null && action.onSecondary != null) {
                        TextButton(
                            onClick = {
                                showDetailDialog = false
                                action.onSecondary.invoke()
                            }
                        ) {
                            Text(action.secondaryLabel)
                        }
                    }
                    TextButton(
                        onClick = {
                            showDetailDialog = false
                            action.onPrimary?.invoke()
                        }
                    ) {
                        Text(action.primaryLabel ?: "OK")
                    }
                }
            },
            dismissButton = {
                val customDismiss = action.dismissLabel
                val onCustomDismiss = action.onDismissAction
                if (customDismiss != null && onCustomDismiss != null) {
                    TextButton(
                        onClick = {
                            showDetailDialog = false
                            onCustomDismiss.invoke()
                        }
                    ) {
                        Text(customDismiss)
                    }
                } else if (action.onPrimary != null) {
                    TextButton(onClick = { showDetailDialog = false }) { Text("Close") }
                }
            },
        )
    }
}

@Composable
private fun FloatingChatActionButton(
    action: FloatingChatAction,
    onClick: () -> Unit,
) {
    val resolvedBadge =
        action.badge
            ?: when {
                action.isError -> FloatingChatActionBadge.CAUTION
                action.icon == Icons.Outlined.Translate ||
                    action.icon == Icons.AutoMirrored.Outlined.VolumeUp ->
                    FloatingChatActionBadge.DOWNLOAD
                else -> FloatingChatActionBadge.CAUTION
            }
    val tint =
        if (action.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val badgeColor =
        when {
            resolvedBadge == FloatingChatActionBadge.DOWNLOAD -> MaterialTheme.colorScheme.primary
            action.isError -> MaterialTheme.colorScheme.error
            else -> Color(0xFFD97706)
        }
    Box(contentAlignment = Alignment.Center) {
        Surface(
            onClick = onClick,
            enabled = !action.isProgress,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            contentColor = tint,
            shadowElevation = 5.dp,
            border = BorderStroke(1.25.dp, badgeColor.copy(alpha = 0.65f)),
            modifier =
                Modifier.size(FLOATING_CHAT_RAIL_BUTTON_SIZE_DP.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = action.contentDescription
                    }
                    .testTag("floating-chat-action-button"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (action.isProgress) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = tint,
                    )
                } else {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        if (!action.isProgress) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .size(18.dp)
                        .background(badgeColor, CircleShape)
                        .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape)
                        .testTag("floating-chat-action-badge"),
            ) {
                Icon(
                    imageVector =
                        if (resolvedBadge == FloatingChatActionBadge.DOWNLOAD)
                            Icons.Rounded.ArrowDownward
                        else Icons.Rounded.PriorityHigh,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}
