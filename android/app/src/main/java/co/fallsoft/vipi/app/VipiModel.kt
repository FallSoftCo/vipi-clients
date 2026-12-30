package co.fallsoft.vipi.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.AccountDeletionService
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.FriendInvitationLink
import co.fallsoft.vipi.auth.GuestProtocol
import co.fallsoft.vipi.auth.GuestSessionStore
import co.fallsoft.vipi.auth.PendingInvitation
import co.fallsoft.vipi.auth.SessionKeepAliveWorker
import co.fallsoft.vipi.backup.HistoryTransferFiles
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.refreshHomeCellAffinityBestEffort
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.DownloadPair
import co.fallsoft.vipi.immersion.HybridLocalTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageDownloadStore
import co.fallsoft.vipi.immersion.LanguageDownloads
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.NativeLanguageDownloadStore
import co.fallsoft.vipi.immersion.OnboardingDownloads
import co.fallsoft.vipi.immersion.PracticeLanguageSwitcherHost
import co.fallsoft.vipi.immersion.packNetworks
import co.fallsoft.vipi.immersion.restoredLanguagePair
import co.fallsoft.vipi.immersion.savedImmersionMode
import co.fallsoft.vipi.immersion.translationCode
import co.fallsoft.vipi.media.MediaComposerHost
import co.fallsoft.vipi.media.NotePlayback
import co.fallsoft.vipi.media.VoiceNotePlaybackController
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.notifications.isPushRegistrationAllowed
import co.fallsoft.vipi.quota.ImmersionInteractionEvent
import co.fallsoft.vipi.quota.QuotaErasureTrigger
import co.fallsoft.vipi.speech.LegacyUpgradeCleanup
import co.fallsoft.vipi.transport.DeliverySessions
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.ui.Appearance
import com.google.firebase.messaging.FirebaseMessaging
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val ONBOARDING_VERSION = 3

/**
 * Process-scoped AndroidViewModel owning authentication, preferences, active [ChatSession] handle,
 * navigation state, and onboarding downloads. Navigation transitions live in [AppNavigation.kt] and
 * invitation persistence/claim workflows live in [InvitationCoordinator.kt].
 */
class VipiModel
internal constructor(
    application: Application,
    private val savedStateHandle: SavedStateHandle,
    private val translator: LanguageTranslation,
    private val workflow: VipiWorkflowBoundary?,
    internal val inviteRecords: PrivateRecords = PrivateRecords(application),
    val authentication: Authentication = Authentication(application),
    private val tourStore: () -> LanguageDownloadStore = {
        NativeLanguageDownloadStore(application.applicationContext)
    },
    private val deferInitialDiskRead: Boolean = false,
) : AndroidViewModel(application) {
    internal val myPhoneTranslator: LanguageTranslation
        get() = translator

    private val myPhoneAiLazy = lazy {
        co.fallsoft.vipi.mebot.MyPhoneAiStore.fromContext(application)
    }

    internal val myPhoneAi: co.fallsoft.vipi.mebot.MyPhoneAiStore by myPhoneAiLazy

    constructor(
        application: Application,
        savedStateHandle: SavedStateHandle,
    ) : this(
        application,
        savedStateHandle,
        HybridLocalTranslation(application.applicationContext),
        null,
    )

    constructor(
        application: Application
    ) : this(
        application,
        SavedStateHandle(),
        HybridLocalTranslation(application.applicationContext),
        null,
    )

    constructor(
        application: Application,
        translator: LanguageTranslation,
    ) : this(application, SavedStateHandle(), translator, null)

    internal constructor(
        application: Application,
        translator: LanguageTranslation,
        workflow: VipiWorkflowBoundary?,
        inviteRecords: PrivateRecords = PrivateRecords(application),
        authentication: Authentication = Authentication(application),
        tourStore: () -> LanguageDownloadStore = {
            NativeLanguageDownloadStore(application.applicationContext)
        },
    ) : this(
        application,
        SavedStateHandle(),
        translator,
        workflow,
        inviteRecords,
        authentication,
        tourStore,
    )

    internal val deletion =
        AccountDeletion(
            application,
            authentication,
            workflow?.deletionTransport(authentication) ?: AccountDeletionService(authentication),
            deferInitialLoad = deferInitialDiskRead,
        )
    internal val prefs = application.getSharedPreferences("preferences", 0)
    private var pendingInvitationModified = false
    private var _pendingInvitation by
        mutableStateOf(
            if (deferInitialDiskRead) null
            else
                runCatching {
                    inviteRecords.read("pending-invitation")?.let(PendingInvitation::from)
                }
                    .getOrNull()
        )
    internal var pendingInvitation: PendingInvitation?
        get() = _pendingInvitation
        set(value) {
            pendingInvitationModified = true
            _pendingInvitation = value
        }

    private val _initialStateReadyFlow = MutableStateFlow(!deferInitialDiskRead)
    internal val initialStateReadyFlow: StateFlow<Boolean> = _initialStateReadyFlow.asStateFlow()

    internal var initialStateReady by mutableStateOf(!deferInitialDiskRead)
        private set

    private val pendingStartupIntents = ArrayDeque<Intent>()

    internal fun enqueueStartupIntent(intent: Intent) {
        pendingStartupIntents.addLast(intent)
    }

    internal fun drainStartupIntents(): List<Intent> {
        if (pendingStartupIntents.isEmpty()) return emptyList()
        val drained = pendingStartupIntents.toList()
        pendingStartupIntents.clear()
        return drained
    }

    internal var invitationError by mutableStateOf<Int?>(null)
    internal var invitationStatus by mutableStateOf<Int?>(null)
    internal var pendingGroupJoin by mutableStateOf<PendingGroupJoin?>(null)
    internal var joiningGroupByLink by mutableStateOf(false)
    internal var waitingForInviter by mutableStateOf(false)
    internal var invitationDeferred by mutableStateOf(false)
    internal var invitationAttempt by mutableStateOf(0)
        private set

    internal fun retryInvitation() {
        invitationDeferred = false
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
    private val restoredUserId: String? = savedStateHandle.get<String>(KEY_NAV_USER_ID)
    private var screenExplicitlySet = false

    private fun resolveInitialScreen(
        activeUserId: String?,
        activeInvite: PendingInvitation?,
    ): Screen =
        resolveInitialScreenForState(
            restoredNavScreen =
                savedStateHandle.get<String>(KEY_NAV_SCREEN)?.let {
                    runCatching { Screen.valueOf(it) }.getOrNull()
                },
            restoredUserId = restoredUserId,
            storedScreen = storedScreen,
            firstRunScreens = firstRunScreens,
            onboardingNeedsWelcomeStep = onboardingNeedsWelcomeStep,
            activeUserId = activeUserId,
            hasInvite = activeInvite != null || invitationUsername != null,
        )

    private val restoredNavMatchesAccount: Boolean
        get() = restoredUserId != null && restoredUserId == authentication.userID

    private val restoredScreen: Screen?
        get() =
            if (restoredNavMatchesAccount || authentication.userID == null) {
                savedStateHandle
                    .get<String>(KEY_NAV_SCREEN)
                    ?.let { runCatching { Screen.valueOf(it) }.getOrNull() }
                    ?.takeIf { authentication.userID != null || it in guestSafeScreens }
            } else null

    private var _screen by
        mutableStateOf(resolveInitialScreen(authentication.userID, _pendingInvitation))
    var screen: Screen
        get() = _screen
        internal set(value) {
            screenExplicitlySet = true
            _screen = value
            savedStateHandle[KEY_NAV_SCREEN] = value.name
            savedStateHandle[KEY_NAV_USER_ID] = authentication.userID
        }

    internal val downloadScope: CoroutineScope
        get() = viewModelScope

    internal val mediaComposerHost = MediaComposerHost(viewModelScope)
    internal val shareHost = ShareHostCoordinator(application.applicationContext, viewModelScope)
    internal val practiceLanguageSwitcherHost =
        PracticeLanguageSwitcherHost(application.applicationContext, viewModelScope)
    private val languageDownloadsSetup = lazy {
        LanguageDownloads(NativeLanguageDownloadStore(application.applicationContext))
    }
    internal val languageDownloads: LanguageDownloads
        get() = languageDownloadsSetup.value

    private var spatialShellInstance: SpatialShellCoordinator? = null
    internal val spatialShell: SpatialShellCoordinator
        get() =
            spatialShellInstance
                ?: SpatialShellCoordinator.fromContext(
                        context = getApplication<Application>().applicationContext,
                        knownLanguage = knownLanguage,
                        targetLanguage = targetLanguage,
                        selfUserId = authentication.userID ?: "self",
                        initialAuthTier =
                            when {
                                authentication.userID.isNullOrBlank() -> SpatialAuthTier.SIGNED_OUT
                                authentication.isGuest -> SpatialAuthTier.GUEST_STARTER
                                else -> SpatialAuthTier.FULL_ACCOUNT
                            },
                    )
                    .also { spatialShellInstance = it }

    internal var pendingDeveloperChat by mutableStateOf(false)
    internal var showGuestClaimSheet by mutableStateOf(false)
    internal var guestClaimInitialStep by mutableStateOf(MagicAuthStep.CHOOSER)
    internal var guestStarting by mutableStateOf(false)
    internal var guestAwaitingInviter by mutableStateOf(false)
    internal var guestInviteUnavailableCode by mutableStateOf<String?>(null)
    internal var guestNotice by mutableStateOf<String?>(null)
    internal var pendingClaimCollision by
        mutableStateOf<co.fallsoft.vipi.auth.GuestClaimCollision?>(null)
    internal var promptAddDeveloperAfterClaim by mutableStateOf(false)
    internal var pendingGuestInitialPeer: UUID? = null
    internal var pendingClaimPreservePeer: UUID? = null
    private var hasSeenUpgradeCharacterIntro by
        mutableStateOf(prefs.getBoolean(PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO, false))
    private var completedFreshV113Onboarding by
        mutableStateOf(prefs.getBoolean(PREF_COMPLETED_FRESH_V113_ONBOARDING, false))
    private var isPreV113Upgrade by
        mutableStateOf(prefs.getBoolean(PREF_HAD_PRE_V113_INSTALL, false))

    internal fun markFreshV113OnboardingSeen() {
        completedFreshV113Onboarding = true
        hasSeenUpgradeCharacterIntro = true
        isPreV113Upgrade = false
        if (
            !prefs.getBoolean(PREF_COMPLETED_FRESH_V113_ONBOARDING, false) ||
                !prefs.getBoolean(PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO, false)
        ) {
            markFreshV113OnboardingCompleted(prefs)
        }
    }

    internal fun upgradeCharacterIntroState(): Triple<Boolean, Boolean, Boolean> =
        Triple(
            hasSeenUpgradeCharacterIntro,
            completedFreshV113Onboarding,
            isPreV113Upgrade,
        )

    internal fun dismissUpgradeCharacterIntro() {
        if (hasSeenUpgradeCharacterIntro) return
        hasSeenUpgradeCharacterIntro = true
        persistUpgradeCharacterIntroSeen(prefs)
    }

    internal fun shouldShowUpgradeCharacterIntroNow(isHomeVisible: Boolean): Boolean =
        shouldShowUpgradeCharacterIntro(
            isAuthenticated = authentication.userID != null,
            isGuest = authentication.isGuest || chat?.isGuest == true,
            isHomeVisible = isHomeVisible,
            isDeletionActive = deletion.active,
            hasCompletedProfile =
                chat?.let { it.ready && !it.needsProfile && !it.needsIdentitySetup } == true,
            hasSeenIntro = hasSeenUpgradeCharacterIntro,
            completedFreshV113Onboarding = completedFreshV113Onboarding,
            isPreV113Upgrade = isPreV113Upgrade,
        )

    internal val accountTier: co.fallsoft.vipi.auth.AccountTier
        get() =
            co.fallsoft.vipi.auth.resolveAccountTier(
                userId = authentication.userID,
                guestRecord = co.fallsoft.vipi.auth.GuestSessionStore.load(authentication.records),
            )

    internal fun setChatForGuestTransition(next: ChatSession?) {
        chat = next
    }

    private fun clearChatCallbacks(target: ChatSession?) {
        target?.onPushRegistrationRetired = null
        target?.onDeviceReady = null
        target?.onVaultOpened = null
        target?.onGuestExpired = null
        target?.onGuestCapReached = null
        target?.onGuestClaimRequested = null
    }

    private fun requestGuestClaimIfCurrent(callbackUserId: String) {
        if (authentication.isGuest && authentication.userID == callbackUserId) {
            showGuestClaimSheet = true
        }
    }

    internal fun finishIdentityOnboarding() {
        val preservePeer = pendingClaimPreservePeer
        if (preservePeer != null && !authentication.isGuest) {
            pendingClaimPreservePeer = null
            selectedPeer = preservePeer
            inboxGroup = null
            pendingJumpMessageId = null
            chat?.activateConversation(ConversationRef.Direct(preservePeer))
            navigate(Screen.CONVERSATION)
        } else {
            navigate(Screen.HOME)
        }
    }

    private fun routeOpenedAccount(openingAccount: Boolean, preserveRestored: Boolean) {
        val guestInitialPeer = pendingGuestInitialPeer
        val claimPreservePeer = pendingClaimPreservePeer
        when {
            guestInitialPeer != null && authentication.isGuest -> {
                pendingGuestInitialPeer = null
                selectedPeer = guestInitialPeer
                inboxGroup = null
                pendingJumpMessageId = null
                chat?.activateConversation(ConversationRef.Direct(guestInitialPeer))
                navigate(Screen.CONVERSATION)
            }
            claimPreservePeer != null && openingAccount && !authentication.isGuest -> {
                // Defer opening the preserved thread until after start() resolves onboarding_state.
                Unit
            }
            openingAccount && !preserveRestored -> {
                selectedPeer = null
                inboxGroup = null
                pendingJumpMessageId = null
                navigate(Screen.HOME)
            }
            preserveRestored && screen == Screen.CONVERSATION -> {
                selectedPeer?.let { chat?.activateConversation(ConversationRef.Direct(it)) }
            }
        }
    }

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

    internal fun completeDeferredHydration(
        deletionResult: Pair<co.fallsoft.vipi.auth.DeletionRecord?, Boolean>,
        persistedUser: String?,
        persistedInvite: PendingInvitation?,
        persistedHomeCell: String? = null,
    ) {
        try {
            deletion.applyDeferredInitialLoad(deletionResult)
            authentication.applyDeferredInitialUserId(persistedUser, persistedHomeCell)
            if (!pendingInvitationModified) {
                _pendingInvitation = persistedInvite
            }
            val effectiveUser = authentication.userID
            val effectiveInvite = _pendingInvitation
            if (restoredUserId != null && restoredUserId == effectiveUser) {
                if (!inboxGroupModified) {
                    _inboxGroup = parseSavedUuid(KEY_INBOX_GROUP)
                }
                if (!selectedPeerModified) {
                    _selectedPeer = parseSavedUuid(KEY_SELECTED_PEER)
                }
                if (!pendingJumpMessageIdModified) {
                    _pendingJumpMessageId = parseSavedUuid(KEY_PENDING_JUMP_MESSAGE_ID)
                }
            }
            if (!screenExplicitlySet) {
                val resolved = resolveInitialScreen(effectiveUser, effectiveInvite)
                _screen = resolved
                savedStateHandle[KEY_NAV_SCREEN] = resolved.name
                savedStateHandle[KEY_NAV_USER_ID] = effectiveUser
            }
            val stepToPersist =
                when {
                    effectiveUser != null && storedScreen in firstRunScreens -> Screen.HOME.name
                    onboardingNeedsWelcomeStep && _screen == Screen.WELCOME -> Screen.WELCOME.name
                    else -> null
                }
            if (stepToPersist != null) {
                prefs.edit().putString("onboardingStep", stepToPersist).apply()
            }
            isPreV113Upgrade =
                detectAndPersistPreV113Upgrade(
                    prefs = prefs,
                    isAuthenticated = effectiveUser != null,
                    isGuest = authentication.isGuest,
                    storedScreenIsFirstRun = storedScreen in firstRunScreens,
                )
        } finally {
            initialStateReady = true
            _initialStateReadyFlow.value = true
        }
    }

    private fun parseSavedUuid(key: String): UUID? =
        savedStateHandle.get<String>(key)?.let { runCatching { UUID.fromString(it) }.getOrNull() }

    private val onboardingNeedsWelcomeStep =
        prefs.getInt("onboardingVersion", 0) < ONBOARDING_VERSION

    init {
        wireGuestClaimHandler(this)
        if (onboardingNeedsWelcomeStep) {
            prefs
                .edit()
                .putInt("onboardingVersion", ONBOARDING_VERSION)
                .putString("knownLanguage", knownLanguage)
                .putString("targetLanguage", targetLanguage)
                .apply()
            if (!deferInitialDiskRead && _screen == Screen.WELCOME) {
                prefs.edit().putString("onboardingStep", Screen.WELCOME.name).apply()
            }
        }
        if (deferInitialDiskRead) {
            viewModelScope.launch(Dispatchers.IO) {
                var deletionResult: Pair<co.fallsoft.vipi.auth.DeletionRecord?, Boolean> =
                    null to false
                var persistedUser: String? = null
                var persistedHomeCell: String? = null
                var persistedInvite: PendingInvitation? = null
                try {
                    deletionResult = deletion.loadInitialRecordOffMain()
                    persistedUser = authentication.readPersistedSessionUserIdOrNull()
                    if (persistedUser != null) {
                        persistedHomeCell =
                            co.fallsoft.vipi.transport.CellRoutingStore.load(authentication.records)
                    }
                    persistedInvite =
                        runCatching {
                            inviteRecords.read("pending-invitation")?.let(PendingInvitation::from)
                        }
                            .getOrNull()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    deletionResult = null to true
                }
                withContext(Dispatchers.Main.immediate) {
                    completeDeferredHydration(
                        deletionResult,
                        persistedUser,
                        persistedInvite,
                        persistedHomeCell,
                    )
                }
            }
        } else if (authentication.userID != null && storedScreen in firstRunScreens) {
            prefs.edit().putString("onboardingStep", Screen.HOME.name).apply()
        }
        if (!deferInitialDiskRead) {
            isPreV113Upgrade =
                detectAndPersistPreV113Upgrade(
                    prefs = prefs,
                    isAuthenticated = authentication.userID != null,
                    isGuest = authentication.isGuest,
                    storedScreenIsFirstRun = storedScreen in firstRunScreens,
                )
        }
        viewModelScope.launch(Dispatchers.IO) {
            HistoryTransferFiles.sweepStranded(application.applicationContext)
            LegacyUpgradeCleanup.sweepOrphanedEspeakData(application.applicationContext)
            if (workflow == null) {
                runCatching {
                    co.fallsoft.vipi.mirror.MirrorLocalVault.instance(
                            application.applicationContext
                        )
                        .loadOrDefaultIdentity()
                }
            }
        }
    }

    fun selectImmersionMode(value: ImmersionMode) {
        prefs.edit().putString("immersionMode", value.name).apply()
        if (immersionMode == value) return
        immersionMode = value
        chat
            ?.immersionQuota
            ?.recordExemptInteraction(ImmersionInteractionEvent.SHALLOW_DEEP_TOGGLE_EXISTING)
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
        if (current.isSessionClosed || !current.hasVault) return
        if (runCatching { current.changeNotificationPreviews(pending) }.isSuccess) {
            clearPendingNotificationPreviews()
        }
    }

    internal fun notificationPermissionChanged() {
        if (notificationPrompts.refreshAvailability()) {
            ensurePushRegistered(force = true)
        }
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
    private var inboxGroupModified = false
    private var _inboxGroup: UUID? =
        if (restoredNavMatchesAccount) parseSavedUuid(KEY_INBOX_GROUP) else null
    internal var inboxGroup: UUID?
        get() = _inboxGroup
        set(value) {
            inboxGroupModified = true
            _inboxGroup = value
            savedStateHandle[KEY_INBOX_GROUP] = value?.toString()
        }

    internal fun openInboxGroup(id: UUID) = openGroupFromInbox(id)

    internal fun openGroupFromBanner(id: UUID) {
        val active = chat ?: return
        val groups = active.groups ?: return
        if (
            !active.ready ||
                active.needsReauthentication ||
                active.userID != authentication.userID ||
                !groups.isActive(id) ||
                groups.group(id)?.role(groups.account) == null
        ) {
            return
        }
        inboxGroup = id
        createGroupOnEntry = false
        navigateToScreen(Screen.GROUPS)
    }

    internal fun dismissInvitationStatus() {
        invitationStatus = null
    }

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

    private var selectedPeerModified = false
    private var _selectedPeer by
        mutableStateOf(if (restoredNavMatchesAccount) parseSavedUuid(KEY_SELECTED_PEER) else null)
    var selectedPeer: UUID?
        get() = _selectedPeer
        internal set(value) {
            selectedPeerModified = true
            _selectedPeer = value
            savedStateHandle[KEY_SELECTED_PEER] = value?.toString()
        }

    internal var notificationPeer: UUID? = null
    internal var notificationGroup: UUID? = null
    internal var notificationMessageId: UUID? = null
    internal var notificationRequested = false
    internal var notificationAccount: String? = null
    private var pendingJumpMessageIdModified = false
    private var _pendingJumpMessageId by
        mutableStateOf(
            if (restoredNavMatchesAccount) parseSavedUuid(KEY_PENDING_JUMP_MESSAGE_ID) else null
        )
    internal var pendingJumpMessageId: UUID?
        get() = _pendingJumpMessageId
        set(value) {
            pendingJumpMessageIdModified = true
            _pendingJumpMessageId = value
            savedStateHandle[KEY_PENDING_JUMP_MESSAGE_ID] = value?.toString()
        }

    private var lastPushAttemptKey: Pair<String, UUID>? = null
    private var lastPushAttemptMonoMs: Long = 0L
    private val pushRegistrationGate =
        co.fallsoft.vipi.chat.PushRegistrationScheduleGate<Pair<String, UUID>>()
    private var restoredNavConsumed = false

    internal suspend fun activateChats() {
        if (deletion.active) {
            clearChatCallbacks(chat)
            chat?.let(DeliverySessions::delete)
            chat = null
            cancelInFlightPushRegistration()
            lastPushAttemptKey = null
            lastPushAttemptMonoMs = 0L
            return
        }
        val userID = authentication.userID ?: return
        chatError = null
        if (workflow == null) SessionKeepAliveWorker.ensureScheduled(getApplication())
        try {
            val previousUser = chat?.userID
            val openingAccount = previousUser != userID
            if (openingAccount) {
                if (shouldClearPendingDeveloperChatOnOpen(previousUser, userID)) {
                    pendingDeveloperChat = false
                }
                if (previousUser != null) {
                    chat?.immersionQuota?.wipeForErasure(QuotaErasureTrigger.SIGN_OUT)
                }
                clearChatCallbacks(chat)
                chat?.let(DeliverySessions::release)
                cancelInFlightPushRegistration()
                lastPushAttemptKey = null
                lastPushAttemptMonoMs = 0L
                chat =
                    DeliverySessions.acquire(
                        getApplication(),
                        authentication,
                        userID,
                        workflow?.transport(authentication, userID),
                        deferVaultOpen = true,
                    )
            }
            chat?.onVaultOpened = { opened -> applyPendingNotificationPreviews(opened) }
            chat?.openCachedVaultAsync()
            chat?.let(::applyPendingNotificationPreviews)
            chat?.onPushRegistrationRetired = {
                lastPushAttemptKey = null
                lastPushAttemptMonoMs = 0L
                ensurePushRegistered()
            }
            chat?.onDeviceReady = { ensurePushRegistered(force = true) }
            chat?.onGuestExpired = { applyGuestExpiredIfCurrent(authentication, userID) }
            chat?.onGuestClaimRequested = { requestGuestClaimIfCurrent(userID) }
            // Preserve SavedStateHandle destination across cold process death for the same account;
            // navigate fresh account openings to HOME, guest opens straight to their allowed peer,
            // and in-place guest claims seamlessly preserve the open thread.
            val preserveRestored = shouldPreserveRestoredNav(openingAccount)
            restoredNavConsumed = true
            routeOpenedAccount(openingAccount, preserveRestored)
            chat!!.configureTranslations(
                knownLanguage,
                targetLanguage,
                translationFactory,
                immersionMode,
            )
            chat!!.start()
            if (
                !deletion.active && (chat?.needsProfile == true || chat?.needsIdentitySetup == true)
            ) {
                navigate(Screen.PROFILE)
            } else if (pendingClaimPreservePeer != null && !authentication.isGuest) {
                finishIdentityOnboarding()
            } else if (chat?.ready == true && screen == Screen.ACCOUNT) {
                navigate(Screen.HOME)
            }
            if (chat?.ready == true) {
                ensurePushRegistered()
                if (invitationUsername != null) navigate(Screen.NEW_CHAT)
                else if (pendingInvitation == null) openQueuedNotification()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            chatError = resolveVaultOpenError(getApplication(), error)
        }
    }

    private fun shouldPreserveRestoredNav(openingAccount: Boolean): Boolean {
        val target = restoredScreen ?: return false
        if (!openingAccount || restoredNavConsumed || !restoredNavMatchesAccount) return false
        if (target in firstRunScreens) return false
        return when (target) {
            Screen.CONVERSATION -> selectedPeer != null
            Screen.GROUPS -> inboxGroup != null
            else -> true
        }
    }

    private fun resolveVaultOpenError(app: Application, error: Exception): String =
        when (co.fallsoft.vipi.crypto.VaultSqliteDurability.classifyStorageFailure(error)) {
            is co.fallsoft.vipi.crypto.VaultFullException ->
                app.getString(R.string.vault_storage_full_banner)
            is co.fallsoft.vipi.crypto.VaultCorruptException ->
                app.getString(R.string.vault_storage_corrupt_banner)
            else -> app.getString(R.string.app_vault_open_failed)
        }

    internal fun acceptInvitation(url: String): Boolean = acceptFriendInvitationUrl(url)

    internal suspend fun readInstallInvitation(read: suspend () -> String?) =
        consumeInstallReferrerInvitation(read)

    internal suspend fun continueInvitation() = drivePendingInvitation()

    internal suspend fun onboardingInvitationText(context: Context): String =
        mintOnboardingInvitationText(context)

    internal fun dismissInvitationError(discard: Boolean, deferRetry: Boolean = false) {
        if (discard) {
            invitationDeferred = false
            persistPendingInvitation(null)
        } else {
            invitationDeferred = deferRetry
        }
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

    internal fun openMyPhoneConversation() {
        pendingDeveloperChat = false
        myPhoneAi.refreshAvailability()
        navigateToScreen(Screen.MY_PHONE)
    }

    internal fun openNotification(
        peer: String?,
        account: String? = null,
        group: String? = null,
    ) = queueNotificationNavigation(peer, account, group)

    internal fun openReminderNotification(
        conversationType: String?,
        targetId: String?,
        messageId: String?,
        account: String?,
    ) = queueReminderNotificationNavigation(conversationType, targetId, messageId, account)

    internal fun ensurePushRegistered(force: Boolean = false) {
        if (deletion.active || authentication.isGuest) return
        val current = chat ?: return
        if (current.userID != authentication.userID || current.isGuest) return
        applyPendingNotificationPreviews(current)
        if (force) {
            lastPushAttemptKey = null
            lastPushAttemptMonoMs = 0L
        }
        val device = current.eventDevice()?.id ?: return
        if (
            !canAttemptPushRegistration(
                ready = current.ready,
                isSessionClosed = current.isSessionClosed,
                needsProfile = current.needsProfile,
                needsIdentitySetup = current.needsIdentitySetup,
                hasProfile = current.profile != null,
                needsReauthentication = current.needsReauthentication,
                needsDeviceRecovery = current.needsDeviceRecovery,
            )
        ) {
            return
        }
        val appContext: Context = getApplication()
        if (workflow != null) {
            if (PushDelivery.isPushRegistered(appContext, current.userID, device)) return
            requestPushIfUnthrottled(current.userID, device)
            return
        }
        if (!BuildConfig.FIREBASE_CONFIGURED) return
        if (!isPushRegistrationAllowed(appContext)) return
        runCatching { FirebaseMessaging.getInstance().isAutoInitEnabled = true }
        val user = current.userID
        val key = user to device
        val startedGeneration = authentication.generation
        pushRegistrationGate.launchOrScheduleRerun(key) {
            viewModelScope.launch(
                Dispatchers.IO,
                start = kotlinx.coroutines.CoroutineStart.LAZY,
            ) {
                val job = requireNotNull(coroutineContext[Job])
                try {
                    do {
                        val activeNow = chat
                        if (
                            deletion.active ||
                                authentication.generation != startedGeneration ||
                                authentication.userID != user ||
                                activeNow?.userID != user ||
                                activeNow.eventDevice()?.id != device
                        ) {
                            break
                        }
                        val liveToken = suspendRunCatching {
                            FirebaseMessaging.getInstance().token.await()
                        }
                            .getOrNull()
                        val stillCurrent =
                            liveToken != null &&
                                PushDelivery.isPushRegistrationCurrent(
                                    appContext,
                                    user,
                                    device,
                                    liveToken,
                                )
                        if (!stillCurrent) {
                            withContext(Dispatchers.Main.immediate) {
                                completeDirectOrQueuedPushRegistration(
                                    user = user,
                                    device = device,
                                    startedGeneration = startedGeneration,
                                    liveToken = liveToken,
                                )
                            }
                        }
                    } while (pushRegistrationGate.consumeRerun(key, job))
                } finally {
                    pushRegistrationGate.finish(key, job)
                }
            }
        }
    }

    private fun cancelInFlightPushRegistration() {
        pushRegistrationGate.cancelAll()
    }

    private suspend fun completeDirectOrQueuedPushRegistration(
        user: String,
        device: UUID,
        startedGeneration: UUID,
        liveToken: String?,
    ) {
        val active = chat ?: return
        if (
            deletion.active ||
                authentication.generation != startedGeneration ||
                authentication.userID != user ||
                active.userID != user ||
                active.eventDevice()?.id != device
        ) {
            return
        }
        val registeredDirectly = tryRegisterLivePushToken(active, liveToken)
        if (!registeredDirectly) {
            requestPushIfUnthrottled(user, device)
        }
    }

    private suspend fun tryRegisterLivePushToken(active: ChatSession, liveToken: String?): Boolean {
        if (liveToken.isNullOrBlank()) return false
        val allowed =
            canAttemptPushRegistration(
                ready = active.ready,
                isSessionClosed = active.isSessionClosed,
                needsProfile = active.needsProfile,
                needsIdentitySetup = active.needsIdentitySetup,
                hasProfile = active.profile != null,
                needsReauthentication = active.needsReauthentication,
                needsDeviceRecovery = active.needsDeviceRecovery,
            )
        if (!allowed) return false
        return suspendRunCatching { active.registerPush(liveToken) }
            .onFailure { failure ->
                val code =
                    (failure as? co.fallsoft.vipi.transport.ServiceFailure)?.let {
                        "${it.status}:${it.code}"
                    } ?: failure.javaClass.simpleName
                android.util.Log.w(
                    "VipiPush",
                    "Direct push registration failed ($code); queuing retry",
                )
            }
            .isSuccess
    }

    private fun requestPushIfUnthrottled(user: String, device: UUID) {
        val key = user to device
        val nowMono = SystemClock.elapsedRealtime()
        if (lastPushAttemptKey == key && nowMono - lastPushAttemptMonoMs < PUSH_RETRY_THROTTLE_MS) {
            return
        }
        lastPushAttemptKey = key
        lastPushAttemptMonoMs = nowMono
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
                    val appContext: Context = getApplication()
                    if (
                        !PushDelivery.isUiActivelyVisible(appContext) &&
                            authentication.userID == current.userID &&
                            !deletion.active
                    ) {
                        PushDelivery.notifyAsync(appContext, current)
                    }
                    if (!current.lastSyncComplete)
                        throw IOException("Inbox synchronization incomplete")
                },
                onDeviceRevoked = current::noteDeviceRevoked,
                verifyDeviceRevoked = current::verifyDeviceRevoked,
                onTyping = current::peerTypingEvent,
                onReceipts = current::receiptEvent,
                onConnected = {
                    current.eventConnected()
                    ensurePushRegistered()
                },
                onGroupChanged = current::groupChangedEvent,
                onSkdmRequested = current::skdmRequestedEvent,
                onGroupInvitationsChanged = current::groupInvitationsChangedEvent,
                onHello = current::wsHelloEvent,
                onDeliveryStatus = current::deliveryStatusEvent,
                onRefreshHomeCell = {
                    refreshHomeCellAffinityBestEffort(current, ignoreCooldown = false)
                },
            )

    var signingOut by mutableStateOf(false)
        internal set

    private fun clearOutgoingInvitationsForAccount(account: String?) {
        if (account.isNullOrBlank()) return
        val items = inviteRecords.read("outgoing-invitations")?.optJSONArray("items") ?: return
        val kept =
            (0 until items.length()).map(items::getJSONObject).filter {
                it.optString("account") != account
            }
        if (kept.isEmpty()) inviteRecords.remove("outgoing-invitations")
        else if (kept.size != items.length()) {
            inviteRecords.write(
                "outgoing-invitations",
                org.json.JSONObject().put("items", org.json.JSONArray(kept)),
            )
        }
    }

    internal fun clearAccountUiState(signedOutUser: String? = authentication.userID) {
        clearPendingNotificationPreviews()
        pendingDeveloperChat = false
        showGuestClaimSheet = false
        guestClaimInitialStep = MagicAuthStep.CHOOSER
        guestStarting = false
        guestAwaitingInviter = false
        guestInviteUnavailableCode = null
        guestNotice = null
        pendingClaimCollision = null
        promptAddDeveloperAfterClaim = false
        pendingGuestInitialPeer = null
        pendingClaimPreservePeer = null
        hasSeenUpgradeCharacterIntro = false
        completedFreshV113Onboarding = false
        isPreV113Upgrade = false
        clearUpgradeCharacterIntroPrefs(prefs)
        cancelInFlightPushRegistration()
        lastPushAttemptKey = null
        lastPushAttemptMonoMs = 0L
        chatError = null
        clearInvitationUsername()
        waitingForInviter = false
        invitationDeferred = false
        inviteRecords.remove("pending-invitation")
        pendingInvitation = null
        clearOutgoingInvitationsForAccount(signedOutUser)
        invitationError = null
        invitationStatus = null
        pendingGroupJoin = null
        joiningGroupByLink = false
        claimingInvitation = false
        groupPickerState = null
        createGroupOnEntry = false
        selectedPeer = null
        inboxGroup = null
        pendingJumpMessageId = null
        notificationPeer = null
        notificationGroup = null
        notificationMessageId = null
        notificationRequested = false
        notificationAccount = null
        languageReturnScreen = Screen.SETTINGS
        licensesReturnScreen = Screen.SETTINGS
        tutorialReturnScreen = Screen.ACCOUNT
        guideReturnScreen = null
        openAudioNoticesOnEntry = false
        feedbackSession = UUID.randomUUID().toString()
        mediaComposerHost.discardAndClose()
        shareHost.clearOnAccountSignOut()
        val appCtx = getApplication<Application>().applicationContext
        co.fallsoft.vipi.chat.WalkieVideoCirclePipeline.cleanupTempFiles(appCtx)
        val activeShell = spatialShellInstance
        if (activeShell != null) {
            activeShell.resetForSignOutOrErasure(context = appCtx)
        } else {
            SpatialShellCoordinator.wipeAllStoresForSignOut(appCtx)
        }
        spatialShellInstance = null
    }

    internal fun resolveDeletionTarget(): Pair<UUID, String>? =
        resolveAccountDeletionTarget(
            chatUserId = chat?.userID,
            chatProfileId = chat?.profile?.id,
            chatNeedsProfile = chat?.needsProfile == true || chat?.needsIdentitySetup == true,
            chatIsGuest = chat?.isGuest == true,
            authIsGuest = authentication.isGuest,
            authUserId = authentication.userID,
            records = authentication.records,
        )

    internal fun beginDeletion() {
        val current = chat
        val (account, deletedUser) = checkNotNull(resolveDeletionTarget())
        deletion.begin(account, deletedUser) {
            if (workflow == null) PushDelivery.cancel(getApplication())
            else workflow.cancelPush(getApplication())
            VoiceNotePlaybackController.stopAndClearCurrent()
            NotePlayback.stopAndClearCurrent()
            VoiceCallController.onAccountSignedOutIfInitialized()
            current?.let(::clearChatCallbacks)
            current?.immersionQuota?.wipeForErasure(QuotaErasureTrigger.ACCOUNT_DELETION)
            current?.let(DeliverySessions::delete)
            chat = null
            clearAccountUiState(deletedUser)
        }
    }

    internal suspend fun executeSignOutWithBoundedPushDeregistration(
        deregisterPush: suspend (String, DeviceCredential, String) -> Boolean =
            { _, device, token ->
                Authentication.deregisterDevicePushBounded(token, device)
            },
        timeoutMs: Long = Authentication.PUSH_DEREGISTER_TIMEOUT_MS,
        overrideDevice: DeviceCredential? = null,
        resolveAccessToken: suspend (String) -> String? = { user ->
            suspendRunCatching { authentication.accessToken(user) }.getOrNull()
                ?: authentication.peekCurrentAccessToken(user)
        },
    ) {
        if (signingOut) return
        signingOut = true
        val activeChat = chat
        val activeUser = activeChat?.userID ?: authentication.userID
        val activeDevice = overrideDevice ?: activeChat?.eventDevice()
        val startedGeneration = authentication.generation
        activeChat?.onPushRegistrationRetired = null
        activeChat?.onDeviceReady = null
        activeChat?.onVaultOpened = null
        if (workflow == null) PushDelivery.cancel(getApplication())
        else workflow.cancelPush(getApplication())
        VoiceNotePlaybackController.stopAndClearCurrent()
        NotePlayback.stopAndClearCurrent()
        VoiceCallController.onAccountSignedOutIfInitialized()
        try {
            // Best-effort bounded token refresh + DELETE /v1/devices/push before clearing local
            // credentials so expired access tokens never skip deregistration; never enqueues
            // deferred FirebaseMessaging.deleteToken() (protects Account B token).
            if (activeUser != null && activeDevice != null) {
                withTimeoutOrNull(timeoutMs.coerceIn(500L, 3_000L)) {
                    val token = resolveAccessToken(activeUser)?.takeIf { it.isNotBlank() }
                    if (token != null) deregisterPush(activeUser, activeDevice, token)
                }
            }
        } finally {
            if (authentication.generation == startedGeneration) {
                clearChatCallbacks(chat)
                chat?.immersionQuota?.wipeForErasure(QuotaErasureTrigger.SIGN_OUT)
                chat?.let(DeliverySessions::release)
                chat = null
                clearAccountUiState(activeUser)
                authentication.signOutLocally()
                navigate(Screen.ACCOUNT)
            } else if (activeChat != null && chat === activeChat) {
                // Account switched while DELETE was in flight: release only Account A's stale chat
                // without touching Account B's live authentication session or UI state.
                activeChat.onPushRegistrationRetired = null
                activeChat.onDeviceReady = null
                activeChat.onVaultOpened = null
                activeChat.immersionQuota.wipeForErasure(QuotaErasureTrigger.SIGN_OUT)
                DeliverySessions.release(activeChat)
                chat = null
            }
            signingOut = false
        }
    }

    internal fun signOutFromOnboarding() {
        if (signingOut) return
        val activeChat = chat
        val activeUser = activeChat?.userID ?: authentication.userID
        val activeDevice = activeChat?.eventDevice()
        val guestRecord =
            if (authentication.isGuest || activeChat?.isGuest == true) {
                co.fallsoft.vipi.auth.GuestSessionStore.load(authentication.records)
            } else null
        if (guestRecord != null) {
            clearChatCallbacks(activeChat)
            if (workflow == null) PushDelivery.cancel(getApplication())
            else workflow.cancelPush(getApplication())
            VoiceNotePlaybackController.stopAndClearCurrent()
            NotePlayback.stopAndClearCurrent()
            VoiceCallController.onAccountSignedOutIfInitialized()
            activeChat?.immersionQuota?.wipeForErasure(QuotaErasureTrigger.SIGN_OUT)
            activeChat?.let(DeliverySessions::delete)
            chat = null
            clearAccountUiState(activeUser)
            val app = getApplication<Application>().applicationContext
            eraseLocalGuestVault(app, guestRecord.userId, guestRecord.subject)
            authentication.signOutLocally()
            navigate(Screen.WELCOME)
            return
        }
        val capturedToken = activeUser?.let { authentication.peekCurrentAccessToken(it) }
        if (
            workflow == null && activeUser != null && activeDevice != null && capturedToken != null
        ) {
            viewModelScope.launch { executeSignOutWithBoundedPushDeregistration() }
            return
        }
        activeChat?.onPushRegistrationRetired = null
        activeChat?.onDeviceReady = null
        activeChat?.onVaultOpened = null
        if (workflow == null) PushDelivery.cancel(getApplication())
        else workflow.cancelPush(getApplication())
        VoiceNotePlaybackController.stopAndClearCurrent()
        NotePlayback.stopAndClearCurrent()
        VoiceCallController.onAccountSignedOutIfInitialized()
        activeChat?.immersionQuota?.wipeForErasure(QuotaErasureTrigger.SIGN_OUT)
        activeChat?.let(DeliverySessions::release)
        chat = null
        clearAccountUiState(activeUser)
        authentication.signOutLocally()
        navigate(Screen.ACCOUNT)
    }

    internal var feedbackSession = UUID.randomUUID().toString()
        private set

    internal fun newForegroundSession() {
        feedbackSession = UUID.randomUUID().toString()
        lastPushAttemptKey = null
        lastPushAttemptMonoMs = 0L
        chat?.resetPushVerifyThrottle()
    }

    fun navigate(requested: Screen) = navigateToScreen(requested)

    fun continueWithoutAccount() {
        pendingDeveloperChat = false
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

    internal val allowCellularDownloads: Boolean
        get() = if (tourSetup.isInitialized()) tourDownloads.cellular else true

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
        mediaComposerHost.discardAndClose()
        shareHost.clearTransientState()
        if (languageDownloadsSetup.isInitialized()) languageDownloads.close()
        if (tourSetup.isInitialized()) tourDownloads.close()
        if (myPhoneAiLazy.isInitialized()) myPhoneAi.close()
        translator.close()
        chat?.onPushRegistrationRetired = null
        chat?.onDeviceReady = null
        chat?.onVaultOpened = null
        chat?.let(DeliverySessions::release)
    }

    companion object {
        private const val KEY_NAV_SCREEN = "nav_screen"
        private const val KEY_NAV_USER_ID = "nav_user_id"
        private const val KEY_SELECTED_PEER = "nav_selected_peer"
        private const val KEY_INBOX_GROUP = "nav_inbox_group"
        private const val KEY_PENDING_JUMP_MESSAGE_ID = "nav_pending_jump_message_id"
        private const val PUSH_RETRY_THROTTLE_MS = 60_000L

        internal fun canAttemptPushRegistration(
            ready: Boolean,
            isSessionClosed: Boolean,
            needsProfile: Boolean,
            needsIdentitySetup: Boolean,
            hasProfile: Boolean,
            needsReauthentication: Boolean,
            needsDeviceRecovery: Boolean,
        ): Boolean =
            ready &&
                !isSessionClosed &&
                !needsProfile &&
                !needsIdentitySetup &&
                hasProfile &&
                !needsReauthentication &&
                !needsDeviceRecovery

        fun deferredStartupFactory(application: Application): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(
                    modelClass: Class<T>,
                    extras: CreationExtras,
                ): T {
                    require(modelClass.isAssignableFrom(VipiModel::class.java))
                    return VipiModel(
                        application = application,
                        savedStateHandle = extras.createSavedStateHandle(),
                        translator = HybridLocalTranslation(application.applicationContext),
                        workflow = null,
                        inviteRecords = PrivateRecords(application),
                        authentication =
                            Authentication(application, deferInitialSessionRead = true),
                        deferInitialDiskRead = true,
                    )
                        as T
                }
            }
    }
}

internal fun shouldClearPendingDeveloperChatOnOpen(
    previousUser: String?,
    nextUser: String,
): Boolean = previousUser != null && previousUser != nextUser

internal fun applyGuestExpiredIfCurrent(
    authentication: Authentication,
    callbackUserId: String,
): Boolean {
    if (authentication.isGuest && authentication.userID == callbackUserId) {
        authentication.guestExpired = true
        return true
    }
    return false
}

internal fun resolveAccountDeletionTarget(
    chatUserId: String?,
    chatProfileId: UUID?,
    chatNeedsProfile: Boolean,
    chatIsGuest: Boolean,
    authIsGuest: Boolean,
    authUserId: String?,
    records: PrivateRecords,
): Pair<UUID, String>? {
    if (chatUserId != null && (chatProfileId != null || chatNeedsProfile)) {
        return (chatProfileId ?: UUID.randomUUID()) to chatUserId
    }
    if (!authIsGuest && !chatIsGuest) return null
    val storedGuest = GuestSessionStore.load(records)
    val subject = chatUserId ?: storedGuest?.subject ?: authUserId ?: return null
    val accountId =
        chatProfileId
            ?: storedGuest?.userId
            ?: subject
                .takeIf(GuestSessionStore::isGuestUserId)
                ?.removePrefix(GuestProtocol.SUBJECT_PREFIX)
                ?.let { raw ->
                    try {
                        UUID.fromString(raw)
                    } catch (_: IllegalArgumentException) {
                        null
                    }
                }
            ?: return null
    return accountId to subject
}
