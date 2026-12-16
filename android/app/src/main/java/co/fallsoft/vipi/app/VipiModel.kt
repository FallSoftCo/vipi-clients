package co.fallsoft.vipi.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.AccountDeletionService
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.FriendInvitationLink
import co.fallsoft.vipi.auth.PendingInvitation
import co.fallsoft.vipi.auth.SessionKeepAliveWorker
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.DownloadPair
import co.fallsoft.vipi.immersion.HybridLocalTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageDownloadStore
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.NativeLanguageDownloadStore
import co.fallsoft.vipi.immersion.OnboardingDownloads
import co.fallsoft.vipi.immersion.packNetworks
import co.fallsoft.vipi.immersion.restoredLanguagePair
import co.fallsoft.vipi.immersion.savedImmersionMode
import co.fallsoft.vipi.immersion.translationCode
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.transport.DeliverySessions
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.ui.Appearance
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope

private const val ONBOARDING_VERSION = 3

/**
 * Process-scoped AndroidViewModel owning authentication, preferences, active [ChatSession] handle,
 * navigation state, and onboarding downloads. Navigation transitions live in [AppNavigation.kt] and
 * invitation persistence/claim workflows live in [InvitationCoordinator.kt].
 */
class VipiModel
internal constructor(
    application: Application,
    private val translator: LanguageTranslation,
    private val workflow: VipiWorkflowBoundary?,
    private val tourStore: () -> LanguageDownloadStore = {
        NativeLanguageDownloadStore(application.applicationContext)
    },
) : AndroidViewModel(application) {
    @JvmOverloads
    constructor(
        application: Application,
        translator: LanguageTranslation = HybridLocalTranslation(application.applicationContext),
    ) : this(application, translator, null)

    val authentication = Authentication(application)
    internal val deletion =
        AccountDeletion(
            application,
            authentication,
            workflow?.deletionTransport(authentication) ?: AccountDeletionService(authentication),
        )
    internal val prefs = application.getSharedPreferences("preferences", 0)
    internal val inviteRecords = PrivateRecords(application)
    internal var pendingInvitation by
        mutableStateOf(
            runCatching {
                inviteRecords.read("pending-invitation")?.let(PendingInvitation::from)
            }
                .getOrNull()
        )

    internal var invitationError by mutableStateOf<Int?>(null)
    internal var pendingGroupJoin by mutableStateOf<PendingGroupJoin?>(null)
    internal var joiningGroupByLink by mutableStateOf(false)
    internal var waitingForInviter by mutableStateOf(false)
    internal var invitationAttempt by mutableStateOf(0)
        private set

    internal fun retryInvitation() {
        invitationAttempt++
    }

    internal var claimingInvitation = false

    internal var invitationUsername by
        mutableStateOf(
            prefs.getString("invitationUsername", null)?.let {
                FriendInvitationLink.username("https://api.mambovipi.app/invite/$it")
            }
        )

    private val storedScreen = runCatching {
        Screen.valueOf(prefs.getString("onboardingStep", "WELCOME")!!)
    }
        .getOrDefault(Screen.WELCOME)
    private val firstRunScreens =
        setOf(Screen.WELCOME, Screen.LANGUAGE, Screen.TUTORIAL, Screen.ACCOUNT)
    var screen by
        mutableStateOf(
            when {
                authentication.userID != null && storedScreen in firstRunScreens -> Screen.HOME
                (pendingInvitation != null || invitationUsername != null) &&
                    storedScreen !in setOf(Screen.WELCOME, Screen.LANGUAGE, Screen.TUTORIAL) ->
                    Screen.HOME
                prefs.getInt("onboardingVersion", 0) < ONBOARDING_VERSION &&
                    storedScreen in firstRunScreens -> Screen.WELCOME
                else -> storedScreen
            }
        )
        internal set

    internal var guideReturnScreen: Screen? = null
    internal val replayingGuide: Boolean
        get() = guideReturnScreen != null

    private val firstLanguagePair =
        restoredLanguagePair(
            prefs.getString("knownLanguage", null),
            prefs.getString("targetLanguage", null),
            Locale.getDefault().toLanguageTag(),
        )
    var knownLanguage by mutableStateOf(firstLanguagePair.first)
        private set

    var targetLanguage by mutableStateOf(firstLanguagePair.second)
        private set

    var immersionMode by mutableStateOf(savedImmersionMode(prefs))
        private set

    internal val translationFactory: (() -> LanguageTranslation)? = workflow?.let {
        it::translationClient
    }

    init {
        if (prefs.getInt("onboardingVersion", 0) < ONBOARDING_VERSION) {
            prefs
                .edit()
                .putInt("onboardingVersion", ONBOARDING_VERSION)
                .putString("knownLanguage", knownLanguage)
                .putString("targetLanguage", targetLanguage)
                .apply()
            if (screen == Screen.WELCOME)
                prefs.edit().putString("onboardingStep", Screen.WELCOME.name).apply()
        }
        if (authentication.userID != null && storedScreen in firstRunScreens) {
            prefs.edit().putString("onboardingStep", Screen.HOME.name).apply()
        }
    }

    fun selectImmersionMode(value: ImmersionMode) {
        prefs.edit().putString("immersionMode", value.name).apply()
        if (immersionMode == value) return
        immersionMode = value
        chat?.configureTranslations(knownLanguage, targetLanguage, translationFactory, value)
    }

    internal val notificationPrompts by lazy { NotificationPromptCoordinator(getApplication()) }

    internal val replyNotificationEducation by lazy {
        ReplyNotificationEducation(getApplication(), notificationPrompts)
    }

    var pendingNotificationPreviews by
        mutableStateOf<Boolean?>(
            when (prefs.getString("pendingNotificationPreviews", null)) {
                "true" -> true
                "false" -> false
                else -> null
            }
        )
        private set

    internal fun selectOnboardingNotificationPreviews(show: Boolean) {
        val current = chat
        if (current != null && current.ready && current.userID == authentication.userID) {
            runCatching { current.changeNotificationPreviews(show) }
            clearPendingNotificationPreviews()
        } else {
            pendingNotificationPreviews = show
            prefs.edit { putString("pendingNotificationPreviews", show.toString()) }
        }
    }

    private fun clearPendingNotificationPreviews() {
        pendingNotificationPreviews = null
        prefs.edit { remove("pendingNotificationPreviews") }
    }

    private fun applyPendingNotificationPreviews(current: ChatSession) {
        val pending = pendingNotificationPreviews ?: return
        if (!current.ready || current.needsReauthentication || current.needsDeviceRecovery) return
        if (runCatching { current.changeNotificationPreviews(pending) }.isSuccess) {
            clearPendingNotificationPreviews()
        }
    }

    internal fun notificationPermissionChanged() {
        if (notificationPrompts.refreshAvailability()) requestPush(registration = true)
    }

    var appearance by
        mutableStateOf(
            runCatching { Appearance.valueOf(prefs.getString("appearance", "SYSTEM")!!) }
                .getOrDefault(Appearance.SYSTEM)
        )
        private set

    var animateConversationBackground by
        mutableStateOf(prefs.getBoolean("animateConversationBackground", true))
        private set

    fun changeConversationAnimation(value: Boolean) {
        animateConversationBackground = value
        prefs.edit().putBoolean("animateConversationBackground", value).apply()
    }

    internal var groupPickerState: Pair<ChatSession, String>? = null

    internal fun initialFriendQuery(session: ChatSession?): String =
        groupPickerState?.takeIf { it.first === session }?.second ?: invitationUsername.orEmpty()

    internal var createGroupOnEntry = false
    internal var inboxGroup: UUID? = null

    internal fun openInboxGroup(id: UUID) = openGroupFromInbox(id)

    internal fun openGroups(create: Boolean, query: String) = openGroupsFlow(create, query)

    internal var languageReturnScreen = Screen.SETTINGS
    internal var licensesReturnScreen = Screen.SETTINGS
    internal var openAudioNoticesOnEntry by mutableStateOf(false)
    internal var tutorialReturnScreen = Screen.ACCOUNT

    internal fun openAudioCredits() = openAudioCreditsScreen()

    fun openTutorial() {
        if (screen == Screen.LANGUAGE) confirmTourLanguages()
        tutorialReturnScreen =
            when (screen) {
                Screen.LANGUAGE -> Screen.ACCOUNT
                Screen.HELP -> Screen.HELP
                else -> Screen.SETTINGS
            }
        navigate(Screen.TUTORIAL)
    }

    fun finishTutorial() {
        navigate(tutorialReturnScreen)
    }

    internal var chat by mutableStateOf<ChatSession?>(null)
        private set

    var chatError by mutableStateOf<String?>(null)
        private set

    var selectedPeer by mutableStateOf<UUID?>(null)
        internal set

    internal var notificationPeer: UUID? = null
    internal var notificationGroup: UUID? = null
    internal var notificationMessageId: UUID? = null
    internal var notificationRequested = false
    internal var notificationAccount: String? = null
    internal var pendingJumpMessageId by mutableStateOf<UUID?>(null)
    private var pushRegisteredDevice: Pair<String, UUID>? = null

    internal suspend fun activateChats() {
        if (deletion.active) {
            chat?.let(DeliverySessions::delete)
            chat = null
            pushRegisteredDevice = null
            return
        }
        val userID = authentication.userID ?: return
        if (workflow == null) SessionKeepAliveWorker.ensureScheduled(getApplication())
        try {
            val openingAccount = chat?.userID != userID
            if (openingAccount) {
                chat?.let(DeliverySessions::release)
                pushRegisteredDevice = null
                chat =
                    DeliverySessions.acquire(
                        getApplication(),
                        authentication,
                        userID,
                        workflow?.transport(authentication, userID),
                    )
            }
            // The retained model is activated again after activity recreation
            // and reauthentication. Keep this account's current conversation.
            if (openingAccount) navigate(Screen.HOME)
            chat!!.configureTranslations(
                knownLanguage,
                targetLanguage,
                translationFactory,
                immersionMode,
            )
            chat!!.start()
            if (!deletion.active && chat?.needsProfile == true) navigate(Screen.PROFILE)
            else if (chat?.ready == true && screen == Screen.ACCOUNT) navigate(Screen.HOME)
            if (chat?.ready == true) {
                ensurePushRegistered()
                if (invitationUsername != null) navigate(Screen.NEW_CHAT)
                else if (pendingInvitation == null) openQueuedNotification()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            chatError = getApplication<Application>().getString(R.string.app_vault_open_failed)
        }
    }

    internal fun acceptInvitation(url: String): Boolean = acceptFriendInvitationUrl(url)

    internal suspend fun readInstallInvitation(read: suspend () -> String?) =
        consumeInstallReferrerInvitation(read)

    internal suspend fun continueInvitation() = drivePendingInvitation()

    internal suspend fun onboardingInvitationText(context: Context): String =
        mintOnboardingInvitationText(context)

    internal fun dismissInvitationError(discard: Boolean) {
        if (discard) persistPendingInvitation(null)
        invitationError = null
    }

    internal suspend fun confirmGroupInviteJoin() = executePendingGroupJoin()

    internal fun cancelGroupInviteJoin() {
        pendingGroupJoin = null
        persistPendingInvitation(null)
    }

    internal suspend fun personalInvitationText(context: Context): String =
        mintPersonalInvitationText(context)

    internal fun clearInvitationUsername() {
        invitationUsername = null
        prefs.edit().remove("invitationUsername").apply()
    }

    internal fun openConversation(peer: UUID) = openDirectConversation(peer)

    internal fun openNotification(peer: String?, account: String? = null) =
        queueNotificationNavigation(peer, account)

    internal fun openReminderNotification(
        conversationType: String?,
        targetId: String?,
        messageId: String?,
        account: String?,
    ) = queueReminderNotificationNavigation(conversationType, targetId, messageId, account)

    internal fun ensurePushRegistered() {
        if (deletion.active) return
        val current = chat ?: return
        if (current.userID != authentication.userID) return
        applyPendingNotificationPreviews(current)
        val device = current.eventDevice()?.id ?: return
        val key = current.userID to device
        if (pushRegisteredDevice == key) return
        pushRegisteredDevice = key
        requestPush(registration = true)
    }

    private fun requestPush(registration: Boolean) {
        if (workflow == null) PushDelivery.request(getApplication(), registration)
        else workflow.requestPush(getApplication(), registration)
    }

    internal fun foregroundEvents(
        scope: CoroutineScope,
        current: ChatSession,
    ): ForegroundInboxEvents =
        workflow?.foregroundEvents(scope, authentication, current)
            ?: ForegroundInboxEvents(
                scope,
                { rejected -> authentication.accessToken(current.userID, rejected) },
                current::eventDevice,
                {
                    current.synchronize()
                    if (!current.lastSyncComplete)
                        throw IOException("Inbox synchronization incomplete")
                },
                onDeviceRevoked = current::noteDeviceRevoked,
                verifyDeviceRevoked = current::verifyDeviceRevoked,
                onTyping = current::peerTypingEvent,
                onReceipts = current::receiptEvent,
                onConnected = current::eventConnected,
                onGroupChanged = current::groupChangedEvent,
                onSkdmRequested = current::skdmRequestedEvent,
            )

    internal fun beginDeletion() {
        val current = requireNotNull(chat)
        check(current.profile != null || current.needsProfile)
        val account = current.profile?.id ?: UUID.randomUUID()
        deletion.begin(account, current.userID) {
            if (workflow == null) PushDelivery.cancel(getApplication())
            else workflow.cancelPush(getApplication())
            VoiceCallController.onAccountSignedOutIfInitialized()
            clearInvitationUsername()
            persistPendingInvitation(null)
            invitationError = null
            DeliverySessions.delete(current)
            chat = null
            pushRegisteredDevice = null
            selectedPeer = null
        }
    }

    internal var feedbackSession = UUID.randomUUID().toString()
        private set

    internal fun newForegroundSession() {
        feedbackSession = UUID.randomUUID().toString()
    }

    fun navigate(requested: Screen) = navigateToScreen(requested)

    fun continueWithoutAccount() {
        guideReturnScreen = null
        prefs.edit().putString("onboardingStep", Screen.HOME.name).apply()
        screen = Screen.HOME
    }

    internal fun openGuide() {
        if (guideReturnScreen == null)
            guideReturnScreen = if (screen == Screen.WELCOME) Screen.HOME else screen
        if (tourSetup.isInitialized()) tourDownloads.revisit()
        screen = Screen.WELCOME
    }

    internal fun closeGuide() {
        screen = guideReturnScreen ?: Screen.HOME
        guideReturnScreen = null
    }

    internal fun finishGuide() {
        if (replayingGuide || authentication.userID != null) closeGuide()
        else continueWithoutAccount()
    }

    fun selectKnown(value: String) {
        val source = translationCode(value) ?: return
        val target =
            targetLanguage.takeUnless { it == source } ?: if (source == "es") "en" else "es"
        selectLanguagePair(source, target)
    }

    fun selectTarget(value: String) {
        val target = translationCode(value)?.takeUnless { it == knownLanguage } ?: return
        selectLanguagePair(knownLanguage, target)
    }

    private fun selectLanguagePair(source: String, target: String) {
        knownLanguage = source
        targetLanguage = target
        prefs.edit().putString("knownLanguage", source).putString("targetLanguage", target).apply()
        chat?.configureTranslations(
            knownLanguage,
            targetLanguage,
            translationFactory,
            immersionMode,
        )
    }

    internal fun selectConversationLanguage(ref: ConversationRef, value: String) {
        val target = translationCode(value)?.takeUnless { it == knownLanguage } ?: return
        chat?.setConversationLanguage(ref, target)
    }

    internal fun useDefaultConversationLanguage(ref: ConversationRef) {
        chat?.useDefaultConversationLanguage(ref)
    }

    private val tourSetup = lazy {
        OnboardingDownloads(
            tourStore(),
            viewModelScope,
            packNetworks(
                requireNotNull(
                    getApplication<Application>().getSystemService(ConnectivityManager::class.java)
                )
            ),
        )
    }
    internal val tourDownloads: OnboardingDownloads
        get() = tourSetup.value

    internal fun confirmTourLanguages(retry: Boolean = false) {
        tourDownloads.request(DownloadPair(knownLanguage, targetLanguage), retry)
    }

    fun changeAppearance(value: Appearance) {
        appearance = value
        prefs.edit().putString("appearance", value.name).apply()
    }

    fun back() = navigateBack()

    internal fun beginFallsoftLink(context: Context) {
        val current = chat ?: return
        val account = current.profile?.id ?: return
        val device = current.eventDevice() ?: return
        if (current.userID != authentication.userID || !authentication.canLinkFallsoft) return
        authentication.beginFallsoftLink(context, account, device)
    }

    override fun onCleared() {
        if (tourSetup.isInitialized()) tourDownloads.close()
        translator.close()
        chat?.let(DeliverySessions::release)
    }
}
