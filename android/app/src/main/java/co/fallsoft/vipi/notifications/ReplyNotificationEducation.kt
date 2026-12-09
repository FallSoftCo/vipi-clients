package co.fallsoft.vipi.notifications

import android.content.Context
import androidx.compose.runtime.Composable

/**
 * Conversation-scoped notification prompt state backed by [NotificationPromptCoordinator]. Supports
 * both post-send and received-message triggers with cooldown-based dismissal and immediate clearing
 * once OS notifications are enabled.
 */
internal class ReplyNotificationEducation(internal val coordinator: NotificationPromptCoordinator) {
    constructor(
        context: Context,
        coordinator: NotificationPromptCoordinator = NotificationPromptCoordinator(context),
    ) : this(coordinator)

    val friend: String?
        get() = coordinator.activeConversationPrompt?.title

    val settingsUnavailable: Boolean
        get() = coordinator.settingsUnavailable

    fun failedSettings() {
        coordinator.markSettingsUnavailable()
    }

    val shownOrHandled: Boolean
        get() = coordinator.conversationShownOrHandled

    val permissionAsked: Boolean
        get() = coordinator.permissionAsked

    fun committedUserSend(name: String) {
        coordinator.offerAfterSend(name, isGroup = false)
    }

    fun receivedMessageOpened(name: String) {
        coordinator.offerForReceivedMessage(name, isGroup = false)
    }

    fun dismiss() {
        coordinator.dismissConversationPrompt(recordCooldown = true)
    }

    fun clearPresentation() {
        coordinator.clearTransientConversationPrompt()
    }

    fun markPermissionAsked() {
        coordinator.markPermissionAsked()
    }
}

@Composable
internal fun ReplyNotificationCard(
    education: ReplyNotificationEducation,
    showSenderAndMessage: Boolean,
    permissionChanged: () -> Unit,
) {
    ConversationNotificationPromptCard(
        coordinator = education.coordinator,
        showSenderAndMessage = showSenderAndMessage,
        onPermissionChanged = permissionChanged,
    )
}
