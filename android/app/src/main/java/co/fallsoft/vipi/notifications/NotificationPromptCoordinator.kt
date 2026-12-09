package co.fallsoft.vipi.notifications

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class NotificationPromptSurface(val preferenceKey: String, val cooldownMs: Long) {
    EMPTY_INBOX("notificationPromptEmptyInboxDismissedAt", INBOX_PROMPT_COOLDOWN_MS),
    POPULATED_INBOX("notificationPromptPopulatedInboxDismissedAt", INBOX_PROMPT_COOLDOWN_MS),
    CONVERSATION("notificationPromptConversationHandledAt", CONVERSATION_PROMPT_COOLDOWN_MS),
}

internal enum class NotificationEnableAction {
    REQUEST_PERMISSION,
    OPEN_SETTINGS,
}

internal enum class ConversationPromptTrigger {
    POST_SEND,
    RECEIVED_MESSAGE,
}

internal data class ConversationPromptTarget(
    val title: String,
    val trigger: ConversationPromptTrigger,
    val isGroup: Boolean = false,
)

internal const val INBOX_PROMPT_COOLDOWN_MS: Long = 72L * 60 * 60 * 1000
internal const val CONVERSATION_PROMPT_COOLDOWN_MS: Long = 48L * 60 * 60 * 1000
private const val PERMISSION_ASKED_KEY = "notificationAsked"

internal interface NotificationPromptStore {
    fun getLong(key: String, defaultValue: Long): Long

    fun putLong(key: String, value: Long): Boolean

    fun getBoolean(key: String, defaultValue: Boolean): Boolean

    fun putBoolean(key: String, value: Boolean): Boolean
}

internal class SharedPreferencesPromptStore(private val preferences: SharedPreferences) :
    NotificationPromptStore {
    override fun getLong(key: String, defaultValue: Long): Long =
        preferences.getLong(key, defaultValue)

    override fun putLong(key: String, value: Long): Boolean =
        preferences.edit().putLong(key, value).commit()

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        preferences.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean): Boolean =
        preferences.edit().putBoolean(key, value).commit()
}

internal fun resolveAndroidEnableAction(
    sdkInt: Int,
    permissionGranted: Boolean,
    askedBefore: Boolean,
    shouldShowRationale: Boolean,
): NotificationEnableAction =
    if (sdkInt >= 33 && !permissionGranted && (!askedBefore || shouldShowRationale)) {
        NotificationEnableAction.REQUEST_PERMISSION
    } else {
        NotificationEnableAction.OPEN_SETTINGS
    }

/**
 * Coordinates contextual notification enablement prompts across the empty inbox, populated inbox,
 * and direct/group conversations with per-surface cooldowns and immediate clearing once OS
 * notifications become enabled.
 */
internal class NotificationPromptCoordinator(
    private val store: NotificationPromptStore,
    private val isAllowed: () -> Boolean,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    constructor(
        context: Context,
        nowMs: () -> Long = System::currentTimeMillis,
    ) : this(
        store =
            SharedPreferencesPromptStore(
                context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
            ),
        isAllowed = { PushDelivery.allowed(context) },
        nowMs = nowMs,
    )

    var notificationsAllowed by mutableStateOf(isAllowed())
        private set

    var activeConversationPrompt by mutableStateOf<ConversationPromptTarget?>(null)
        private set

    var settingsUnavailable by mutableStateOf(false)
        private set

    var stateRevision by mutableIntStateOf(0)
        private set

    var permissionAsked: Boolean
        get() = store.getBoolean(PERMISSION_ASKED_KEY, false)
        private set(value) {
            store.putBoolean(PERMISSION_ASKED_KEY, value)
            stateRevision++
        }

    val conversationShownOrHandled: Boolean
        get() =
            notificationsAllowed ||
                isAllowed() ||
                isInCooldown(NotificationPromptSurface.CONVERSATION)

    fun markPermissionAsked() {
        permissionAsked = true
    }

    fun markSettingsUnavailable() {
        settingsUnavailable = true
    }

    fun clearSettingsUnavailable() {
        settingsUnavailable = false
    }

    fun refreshAvailability(): Boolean {
        val allowedNow = isAllowed()
        val changed = allowedNow != notificationsAllowed
        notificationsAllowed = allowedNow
        if (allowedNow) {
            if (activeConversationPrompt != null) activeConversationPrompt = null
            if (settingsUnavailable) settingsUnavailable = false
        }
        if (changed) stateRevision++
        return allowedNow
    }

    fun onPermissionResult(): Boolean {
        val allowedNow = refreshAvailability()
        stateRevision++
        return allowedNow
    }

    fun isInCooldown(surface: NotificationPromptSurface): Boolean {
        val lastHandledAt = store.getLong(surface.preferenceKey, 0L)
        if (lastHandledAt <= 0L) return false
        val elapsed = nowMs() - lastHandledAt
        return elapsed in 0 until surface.cooldownMs
    }

    fun shouldShowEmptyInboxPrompt(signedInReady: Boolean, isEmpty: Boolean): Boolean {
        stateRevision
        if (!signedInReady || !isEmpty) return false
        if (notificationsAllowed || isAllowed()) return false
        return !isInCooldown(NotificationPromptSurface.EMPTY_INBOX)
    }

    fun shouldShowPopulatedInboxPrompt(signedInReady: Boolean, hasConversations: Boolean): Boolean {
        stateRevision
        if (!signedInReady || !hasConversations) return false
        if (notificationsAllowed || isAllowed()) return false
        return !isInCooldown(NotificationPromptSurface.POPULATED_INBOX)
    }

    fun dismissInboxPrompt(surface: NotificationPromptSurface) {
        require(surface != NotificationPromptSurface.CONVERSATION) {
            "Use dismissConversationPrompt for conversation prompts"
        }
        store.putLong(surface.preferenceKey, nowMs())
        settingsUnavailable = false
        stateRevision++
    }

    fun offerAfterSend(title: String, isGroup: Boolean = false) {
        if (refreshAvailability()) return
        if (isInCooldown(NotificationPromptSurface.CONVERSATION)) return
        if (activeConversationPrompt != null) return
        activeConversationPrompt =
            ConversationPromptTarget(
                title = title,
                trigger = ConversationPromptTrigger.POST_SEND,
                isGroup = isGroup,
            )
    }

    fun offerForReceivedMessage(title: String, isGroup: Boolean = false) {
        if (refreshAvailability()) return
        if (isInCooldown(NotificationPromptSurface.CONVERSATION)) return
        if (activeConversationPrompt != null) return
        activeConversationPrompt =
            ConversationPromptTarget(
                title = title,
                trigger = ConversationPromptTrigger.RECEIVED_MESSAGE,
                isGroup = isGroup,
            )
    }

    fun dismissConversationPrompt(recordCooldown: Boolean = true) {
        activeConversationPrompt = null
        settingsUnavailable = false
        if (recordCooldown) {
            store.putLong(NotificationPromptSurface.CONVERSATION.preferenceKey, nowMs())
            stateRevision++
        }
    }

    fun clearTransientConversationPrompt() {
        activeConversationPrompt = null
        settingsUnavailable = false
    }
}
