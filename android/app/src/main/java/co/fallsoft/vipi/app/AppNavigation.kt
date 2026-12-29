package co.fallsoft.vipi.app

import android.content.Context
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.HybridLocalTranslation
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import java.util.UUID
import kotlinx.coroutines.CoroutineScope

/** Top-level UI destinations navigated by [VipiModel]. */
enum class Screen {
    WELCOME,
    LANGUAGE,
    TUTORIAL,
    ACCOUNT,
    HOME,
    SETTINGS,
    NEW_CHAT,
    GROUPS,
    LANGUAGE_DOWNLOAD,
    CONVERSATION,
    PROFILE,
    DELETE_ACCOUNT,
    BACKUP,
    LICENSES,
    HELP,
    MY_PHONE,
}

internal val guestSafeScreens: Set<Screen> =
    setOf(
        Screen.WELCOME,
        Screen.LANGUAGE,
        Screen.TUTORIAL,
        Screen.ACCOUNT,
        Screen.HOME,
        Screen.SETTINGS,
        Screen.LANGUAGE_DOWNLOAD,
        Screen.LICENSES,
        Screen.HELP,
        Screen.MY_PHONE,
    )

internal fun resolveGuestSafeScreen(
    candidate: Screen,
    activeUserId: String?,
    hasInvite: Boolean,
): Screen =
    if (activeUserId != null || candidate in guestSafeScreens) candidate
    else if (hasInvite) Screen.WELCOME else Screen.HOME

internal fun resolveInitialScreenForState(
    restoredNavScreen: Screen?,
    restoredUserId: String?,
    storedScreen: Screen,
    firstRunScreens: Set<Screen>,
    onboardingNeedsWelcomeStep: Boolean,
    activeUserId: String?,
    hasInvite: Boolean,
): Screen {
    val restoredNavMatchesAccount = restoredUserId != null && restoredUserId == activeUserId
    val allowedRestored = restoredNavScreen?.takeIf {
        if (activeUserId != null) restoredNavMatchesAccount else it in guestSafeScreens
    }
    val chosen =
        allowedRestored
            ?: when {
                activeUserId != null && storedScreen in firstRunScreens -> Screen.HOME
                activeUserId == null && hasInvite -> Screen.WELCOME
                hasInvite &&
                    storedScreen !in setOf(Screen.WELCOME, Screen.LANGUAGE, Screen.TUTORIAL) ->
                    Screen.HOME
                onboardingNeedsWelcomeStep && storedScreen in firstRunScreens -> Screen.WELCOME
                else -> storedScreen
            }
    return resolveGuestSafeScreen(chosen, activeUserId, hasInvite)
}

internal fun vipiScreenDepth(
    screen: Screen,
    replayingGuide: Boolean = false,
    tutorialFromApp: Boolean = false,
    audioCreditsFromDownloads: Boolean = false,
): Int =
    when (screen) {
        Screen.WELCOME -> if (replayingGuide) 8 else 0
        Screen.LANGUAGE -> 1
        Screen.TUTORIAL -> if (tutorialFromApp) 8 else 2
        Screen.ACCOUNT -> 3
        Screen.PROFILE -> 4
        Screen.HOME -> 5
        Screen.NEW_CHAT,
        Screen.SETTINGS -> 6
        Screen.CONVERSATION,
        Screen.GROUPS,
        Screen.BACKUP,
        Screen.HELP,
        Screen.MY_PHONE -> 7
        Screen.LICENSES -> if (audioCreditsFromDownloads) 9 else 7
        Screen.LANGUAGE_DOWNLOAD,
        Screen.DELETE_ACCOUNT -> 8
    }

/** Constructor-only external boundaries for native workflow qualification. */
internal interface VipiWorkflowBoundary {
    fun transport(authentication: Authentication, userID: String): ChatTransport

    fun requestPush(context: Context, registration: Boolean)

    fun cancelPush(context: Context)

    fun foregroundEvents(
        scope: CoroutineScope,
        authentication: Authentication,
        chat: ChatSession,
    ): ForegroundInboxEvents

    fun deletionTransport(authentication: Authentication): DeletionTransport? = null

    fun translationClient(): LanguageTranslation = HybridLocalTranslation()
}

internal fun VipiModel.openAudioCreditsScreen() {
    licensesReturnScreen = screen
    openAudioNoticesOnEntry = true
    navigateToScreen(Screen.LICENSES)
}

private fun clearTransientNavigationState(model: VipiModel, value: Screen) {
    if (model.screen == Screen.HOME && (value == Screen.NEW_CHAT || value == Screen.SETTINGS)) {
        model.pendingDeveloperChat = false
    }
    if (value != Screen.GROUPS) model.inboxGroup = null
    if (value != Screen.WELCOME) model.guideReturnScreen = null
    if (value != Screen.GROUPS && !(model.screen == Screen.GROUPS && value == Screen.NEW_CHAT)) {
        model.groupPickerState = null
    }
}

internal fun VipiModel.navigateToScreen(requested: Screen) {
    val value =
        if (
            requested == Screen.HOME &&
                screen in setOf(Screen.PROFILE, Screen.ACCOUNT) &&
                chat?.ready == true &&
                invitationUsername != null
        )
            Screen.NEW_CHAT
        else requested
    clearTransientNavigationState(this, value)
    if (value == Screen.LANGUAGE_DOWNLOAD && screen != value && screen != Screen.LICENSES) {
        languageReturnScreen = if (screen == Screen.CONVERSATION) screen else Screen.SETTINGS
    }
    if (value != Screen.LICENSES) {
        openAudioNoticesOnEntry = false
        if (screen == Screen.LICENSES) {
            licensesReturnScreen = Screen.SETTINGS
        }
    } else if (screen != Screen.LICENSES && !openAudioNoticesOnEntry) {
        licensesReturnScreen = if (screen == Screen.LANGUAGE_DOWNLOAD) screen else Screen.SETTINGS
    }
    screen = value
    val stepToPersist =
        when {
            value == Screen.HOME -> Screen.HOME.name
            authentication.userID != null &&
                value !in setOf(Screen.WELCOME, Screen.LANGUAGE, Screen.TUTORIAL, Screen.ACCOUNT) ->
                Screen.HOME.name
            value in setOf(Screen.WELCOME, Screen.LANGUAGE, Screen.ACCOUNT) -> value.name
            value == Screen.TUTORIAL && tutorialReturnScreen == Screen.ACCOUNT -> value.name
            else -> null
        }
    if (stepToPersist != null) prefs.edit().putString("onboardingStep", stepToPersist).apply()
}

internal fun VipiModel.navigateBack() {
    if (screen == Screen.NEW_CHAT) clearInvitationUsername()
    navigateToScreen(
        when (screen) {
            Screen.LANGUAGE -> Screen.WELCOME
            Screen.ACCOUNT -> Screen.TUTORIAL
            Screen.PROFILE -> Screen.PROFILE
            Screen.TUTORIAL ->
                if (tutorialReturnScreen == Screen.ACCOUNT) Screen.LANGUAGE
                else tutorialReturnScreen
            Screen.LANGUAGE_DOWNLOAD -> languageReturnScreen
            Screen.DELETE_ACCOUNT ->
                if (chat?.needsProfile == true || chat?.needsIdentitySetup == true) Screen.PROFILE
                else Screen.SETTINGS
            Screen.GROUPS -> if (inboxGroup != null) Screen.HOME else Screen.NEW_CHAT
            Screen.LICENSES -> licensesReturnScreen
            Screen.BACKUP,
            Screen.HELP -> Screen.SETTINGS
            else -> Screen.HOME
        }
    )
}

internal fun VipiModel.openDirectConversation(peer: UUID) {
    pendingDeveloperChat = false
    clearInvitationUsername()
    selectedPeer = peer
    chat?.activateConversation(ConversationRef.Direct(peer))
    navigateToScreen(Screen.CONVERSATION)
}

internal fun VipiModel.openGroupFromInbox(id: UUID) {
    val active = chat ?: return
    val groups = active.groups ?: return
    if (
        screen != Screen.HOME ||
            !active.ready ||
            active.needsReauthentication ||
            active.userID != authentication.userID ||
            !groups.isActive(id) ||
            groups.group(id)?.role(groups.account) == null
    )
        return
    pendingDeveloperChat = false
    inboxGroup = id
    createGroupOnEntry = false
    navigateToScreen(Screen.GROUPS)
}

internal fun VipiModel.openGroupsFlow(create: Boolean, query: String) {
    val active = chat ?: return
    if (
        active.groups == null ||
            !active.ready ||
            active.needsReauthentication ||
            active.userID != authentication.userID
    )
        return
    val canEnter = screen == Screen.NEW_CHAT || (create && screen == Screen.HOME)
    if (!canEnter || (!create && active.groups?.remoteAvailable != true)) return
    pendingDeveloperChat = false
    inboxGroup = null
    groupPickerState = active to query
    createGroupOnEntry = create
    navigateToScreen(Screen.GROUPS)
}

internal fun VipiModel.queueNotificationNavigation(
    peer: String?,
    account: String?,
    group: String? = null,
) {
    if (deletion.active || (account != null && account != authentication.userID)) return
    notificationRequested = true
    notificationAccount = account
    notificationPeer = peer?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    notificationGroup = group?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    notificationMessageId = null
    clearInvitationUsername()
    if (chat?.ready == true) openQueuedNotification()
}

internal fun VipiModel.queueReminderNotificationNavigation(
    conversationType: String?,
    targetId: String?,
    messageId: String?,
    account: String?,
) {
    if (deletion.active || (account != null && account != authentication.userID)) return
    val parsedTarget = targetId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    val parsedMessage = messageId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    notificationRequested = true
    notificationAccount = account
    notificationPeer = if (conversationType == "direct") parsedTarget else null
    notificationGroup = if (conversationType == "group") parsedTarget else null
    notificationMessageId = parsedMessage
    clearInvitationUsername()
    if (chat?.ready == true) openQueuedNotification()
}

internal fun VipiModel.openQueuedNotification() {
    if (!notificationRequested) return
    notificationRequested = false
    val peer = notificationPeer
    val group = notificationGroup
    val messageId = notificationMessageId
    notificationPeer = null
    notificationGroup = null
    notificationMessageId = null
    val session = chat ?: return
    if (notificationAccount != null && notificationAccount != session.userID) return
    if (group != null) {
        val groups = session.groups
        if (groups != null && groups.group(group) != null) {
            inboxGroup = group
            createGroupOnEntry = false
            pendingJumpMessageId = messageId
            navigateToScreen(Screen.GROUPS)
            return
        }
    }
    if (
        peer != null &&
            peer !in session.blockedPeers &&
            peer !in session.peersNeedingRecovery &&
            session.threads.any { it.peer == peer }
    ) {
        pendingJumpMessageId = messageId
        openDirectConversation(peer)
    } else navigateToScreen(Screen.HOME)
}
