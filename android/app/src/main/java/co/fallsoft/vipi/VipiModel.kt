package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import co.fallsoft.vipi.core.TranslationIntegrity
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject

private const val ONBOARDING_VERSION = 3

data class VipiLanguage(val code: String, val name: String, val localName: String)

val initialLanguages =
    listOf(
        VipiLanguage("en", "English", "English"),
        VipiLanguage("es", "Spanish", "Español"),
        VipiLanguage("fr", "French", "Français"),
        VipiLanguage("de", "German", "Deutsch"),
        VipiLanguage("it", "Italian", "Italiano"),
        VipiLanguage("pt", "Portuguese", "Português"),
        VipiLanguage("ja", "Japanese", "日本語"),
        VipiLanguage("ko", "Korean", "한국어"),
        VipiLanguage("zh", "Chinese", "中文"),
        VipiLanguage("ar", "Arabic", "العربية"),
        VipiLanguage("sw", "Swahili", "Kiswahili"),
    )

fun languageName(code: String): String =
    if (code in translationCodes)
        java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.getDefault())
    else code

enum class Appearance {
    SYSTEM,
    LIGHT,
    DARK,
}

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
}

enum class ReadingMode(val label: String) {
    IMMERSED("Immersed"),
    ORIGINAL("Original"),
    TRANSLATION("Translation"),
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

    fun translationClient(): LanguageTranslation = LocalTranslation()
}

class VipiModel
internal constructor(
    application: Application,
    private val translator: LanguageTranslation,
    private val workflow: VipiWorkflowBoundary?,
    private val tourStore: () -> LanguageDownloadStore = { NativeLanguageDownloadStore() },
) : AndroidViewModel(application) {
    @JvmOverloads
    constructor(
        application: Application,
        translator: LanguageTranslation = LocalTranslation(),
    ) : this(application, translator, null)

    val authentication = Authentication(application)
    internal val deletion =
        AccountDeletion(
            application,
            authentication,
            workflow?.deletionTransport(authentication) ?: AccountDeletionService(authentication),
        )
    private val prefs = application.getSharedPreferences("preferences", 0)
    private val inviteRecords = PrivateRecords(application)
    internal var pendingInvitation by
        mutableStateOf(inviteRecords.read("pending-invitation")?.let(PendingInvitation::from))
        private set

    internal var invitationError by mutableStateOf<Int?>(null)
        private set

    internal var waitingForInviter by mutableStateOf(false)
        private set

    internal var invitationAttempt by mutableStateOf(0)
        private set

    internal fun retryInvitation() {
        invitationAttempt++
    }

    private var claiming = false

    internal var invitationUsername by
        mutableStateOf(
            prefs.getString("invitationUsername", null)?.let {
                FriendInvitationLink.username("https://api.mambovipi.app/invite/$it")
            }
        )
        private set

    private val storedScreen = runCatching {
        Screen.valueOf(prefs.getString("onboardingStep", "WELCOME")!!)
    }
        .getOrDefault(Screen.WELCOME)
    private val firstRunScreens =
        setOf(Screen.WELCOME, Screen.LANGUAGE, Screen.TUTORIAL, Screen.ACCOUNT)
    var screen by
        mutableStateOf(
            when {
                pendingInvitation != null ||
                    invitationUsername != null ||
                    (authentication.userID != null && storedScreen in firstRunScreens) ->
                    Screen.HOME
                prefs.getInt("onboardingVersion", 0) < ONBOARDING_VERSION &&
                    storedScreen in firstRunScreens -> Screen.WELCOME
                else -> storedScreen
            }
        )
        private set

    private var guideReturnScreen: Screen? = null
    internal val replayingGuide: Boolean
        get() = guideReturnScreen != null

    private val firstLanguagePair =
        restoredLanguagePair(
            prefs.getString("knownLanguage", null),
            prefs.getString("targetLanguage", null),
            java.util.Locale.getDefault().toLanguageTag(),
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
    }

    fun selectImmersionMode(value: ImmersionMode) {
        prefs.edit().putString("immersionMode", value.name).apply()
        if (immersionMode == value) return
        immersionMode = value
        chat?.configureTranslations(knownLanguage, targetLanguage, translationFactory, value)
    }

    internal val replyNotificationEducation by lazy { ReplyNotificationEducation(getApplication()) }

    internal fun notificationPermissionChanged() {
        if (PushDelivery.allowed(getApplication())) requestPush(registration = true)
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

    var density by mutableDoubleStateOf(prefs.getFloat("density", .25f).toDouble())
        private set

    var modelBusy by mutableStateOf(false)
        private set

    var modelMessage by mutableStateOf<String?>(null)
        private set

    var translatedText by mutableStateOf<String?>(null)
        private set

    private var groupPickerState: Pair<ChatSession, String>? = null

    internal fun initialFriendQuery(session: ChatSession?): String =
        groupPickerState?.takeIf { it.first === session }?.second ?: invitationUsername.orEmpty()

    internal var createGroupOnEntry = false
        private set

    internal var inboxGroup: UUID? = null
        private set

    internal fun openInboxGroup(id: UUID) {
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
        inboxGroup = id
        createGroupOnEntry = false
        navigate(Screen.GROUPS)
    }

    internal fun openGroups(create: Boolean, query: String) {
        val active = chat ?: return
        if (
            active.groups == null ||
                !active.ready ||
                active.needsReauthentication ||
                active.userID != authentication.userID
        )
            return
        if (screen != Screen.NEW_CHAT || (!create && active.groups?.remoteAvailable != true)) return
        inboxGroup = null
        groupPickerState = active to query
        createGroupOnEntry = create
        navigate(Screen.GROUPS)
    }

    private var languageReturnScreen = Screen.SETTINGS
    private var tutorialReturnScreen = Screen.ACCOUNT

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

    private var selectionRevision = 0L
    private var translationRevision = 0L
    internal var chat by mutableStateOf<ChatSession?>(null)
        private set

    var chatError by mutableStateOf<String?>(null)
        private set

    var selectedPeer by mutableStateOf<UUID?>(null)
        private set

    private var notificationPeer: UUID? = null
    private var notificationRequested = false
    private var notificationAccount: String? = null

    internal suspend fun activateChats() {
        if (deletion.active) {
            chat?.let(DeliverySessions::delete)
            chat = null
            return
        }
        val userID = authentication.userID ?: return
        try {
            val openingAccount = chat?.userID != userID
            if (openingAccount) {
                chat?.let(DeliverySessions::release)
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
                requestPush(registration = true)
                if (invitationUsername != null) navigate(Screen.NEW_CHAT)
                else if (pendingInvitation == null) openPendingNotification()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            chatError = getApplication<Application>().getString(R.string.ui_8218810809d6)
        }
    }

    internal fun acceptInvitation(url: String): Boolean {
        val token = FriendInvitationLink.token(url)
        val username = FriendInvitationLink.username(url)
        if (token == null && username == null) return false
        if (deletion.active) return true
        notificationPeer = null
        notificationRequested = false
        updateInvitation(token?.let { PendingInvitation(it, authentication.userID) })
        invitationError = null
        invitationUsername = username
        prefs
            .edit()
            .putBoolean("inviteReferrerRead", true)
            .putString("invitationUsername", username)
            .commit()
        when {
            token != null ->
                navigate(
                    if (chat?.needsProfile == true && chat?.userID == authentication.userID)
                        Screen.PROFILE
                    else Screen.HOME
                )
            authentication.userID == null -> navigate(Screen.HOME)
            chat?.ready == true && chat?.userID == authentication.userID ->
                navigate(Screen.NEW_CHAT)
        }
        return true
    }

    internal suspend fun readInstallInvitation(read: suspend () -> String?) {
        if (prefs.getBoolean("inviteReferrerRead", false) || deletion.active) return
        val raw =
            try {
                read()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return
            } ?: return
        // A direct link can arrive while the Play Store connection is pending.
        if (prefs.getBoolean("inviteReferrerRead", false) || deletion.active) return
        val token = FriendInvitationLink.referrerToken(raw)
        if (token != null && pendingInvitation == null && invitationUsername == null)
            acceptInvitation("https://api.mambovipi.app/invite/join/$token")
        else prefs.edit().putBoolean("inviteReferrerRead", true).apply()
    }

    private fun updateInvitation(next: PendingInvitation?) {
        if (next == pendingInvitation) return
        if (next == null) {
            waitingForInviter = false
            inviteRecords.remove("pending-invitation")
        } else inviteRecords.write("pending-invitation", next.json())
        pendingInvitation = next
    }

    internal suspend fun continueInvitation() {
        val account = authentication.userID ?: return
        if (deletion.active) return
        chat
            ?.takeIf { it.userID == account && it.ready && !it.needsReauthentication }
            ?.let {
                activateInvitationDrafts(it)
            }
        val pending = pendingInvitation ?: return
        if (pending.owner != null && pending.owner != account) {
            updateInvitation(null)
            invitationError = null
            return
        }
        if (pending.owner == null) updateInvitation(pending.copy(owner = account))
        val active = chat ?: return
        if (
            active.userID != account ||
                !active.ready ||
                active.needsReauthentication ||
                active.needsDeviceRecovery ||
                active.needsProfile ||
                active.busy ||
                active.profile == null ||
                screen != Screen.HOME ||
                claiming ||
                invitationError != null
        )
            return

        fun current() =
            !deletion.active &&
                authentication.userID == account &&
                chat === active &&
                pendingInvitation?.token == pending.token &&
                pendingInvitation?.owner == account

        claiming = true
        try {
            val inviter =
                pending.inviter ?: waitForInviter(active, pending.token, ::current) ?: return
            if (!current()) return
            updateInvitation(PendingInvitation(pending.token, account, inviter))
            active.saveInvitedFriend(inviter)
            openConversation(inviter.id)
            updateInvitation(null)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (!current()) return
            when {
                failure is ServiceFailure &&
                    failure.status == 404 &&
                    failure.code == "invite_unavailable" -> {
                    updateInvitation(null)
                    invitationError = R.string.invitation_unavailable
                }
                active.needsReauthentication || active.needsDeviceRecovery -> Unit
                else -> invitationError = R.string.invitation_try_again
            }
        } finally {
            claiming = false
        }
    }

    private suspend fun waitForInviter(
        active: ChatSession,
        token: String,
        current: () -> Boolean,
    ): ChatProfile? {
        repeat(8) {
            if (!current()) return null
            active.claimInvitation(token)?.let {
                return it
            }
            waitingForInviter = true
            kotlinx.coroutines.delay(15_000)
        }
        return null
    }

    private fun outgoingInvitations(): List<JSONObject> {
        val items =
            inviteRecords.read("outgoing-invitations")?.optJSONArray("items") ?: return emptyList()
        val now = java.time.Instant.now()
        return (0 until items.length()).map(items::getJSONObject).filter {
            runCatching { java.time.Instant.parse(it.getString("expires_at")).isAfter(now) }
                .getOrDefault(false)
        }
    }

    private fun saveOutgoingInvitations(items: List<JSONObject>) {
        inviteRecords.write(
            "outgoing-invitations",
            JSONObject().put("items", org.json.JSONArray(items)),
        )
    }

    internal suspend fun onboardingInvitationText(context: Context): String {
        if (chat?.ready == true && chat?.profile != null && chat?.userID == authentication.userID)
            return personalInvitationText(context)
        check(outgoingInvitations().size < 4)
        val draft =
            try {
                ServiceClient(authentication, "").draftInvitation()
            } catch (failure: ServiceFailure) {
                if (failure.code in setOf("invitation_endpoint_missing", "invitations_unavailable"))
                    return mamboShareMessage(context)
                throw failure
            }
        val url = draft.getString("url")
        require(FriendInvitationLink.token(url) != null)
        require(
            java.time.Instant.parse(draft.getString("expires_at")).isAfter(java.time.Instant.now())
        )
        saveOutgoingInvitations(outgoingInvitations() + draft)
        return context.getString(R.string.onboarding_personal_invite, url)
    }

    private suspend fun activateInvitationDrafts(active: ChatSession) {
        val account = active.userID
        fun current() = !deletion.active && authentication.userID == account && chat === active
        val drafts = outgoingInvitations()
        if (drafts.isEmpty() || !current()) return
        drafts.filterNot { it.has("account") }.forEach { it.put("account", account) }
        saveOutgoingInvitations(drafts)
        for (draft in drafts.filter { it.optString("account") == account }) {
            if (!current()) return
            val url = draft.getString("url")
            val token = FriendInvitationLink.token(url) ?: continue
            try {
                active.activateInvitation(token, draft.getString("owner_secret"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (failure !is ServiceFailure || failure.code != "invite_unavailable") return
            }
            if (!current()) return
            saveOutgoingInvitations(outgoingInvitations().filter { it.getString("url") != url })
        }
    }

    internal fun dismissInvitationError(discard: Boolean) {
        if (discard) updateInvitation(null)
        invitationError = null
    }

    internal suspend fun personalInvitationText(context: Context): String {
        val active = requireNotNull(chat)
        val owner = requireNotNull(active.profile)
        check(active.userID == authentication.userID)
        val url = active.mintInvitation()
        check(
            active === chat &&
                active.userID == authentication.userID &&
                active.profile?.id == owner.id
        )
        return friendInviteText(context, owner.username, url)
    }

    private fun clearInvitation() {
        invitationUsername = null
        prefs.edit().remove("invitationUsername").apply()
    }

    internal fun openConversation(peer: UUID) {
        clearInvitation()
        selectedPeer = peer
        chat?.activateConversation(ConversationRef.Direct(peer))
        navigate(Screen.CONVERSATION)
    }

    internal fun openNotification(peer: String?, account: String? = null) {
        if (deletion.active || (account != null && account != authentication.userID)) return
        notificationRequested = true
        notificationAccount = account
        notificationPeer = peer?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        clearInvitation()
        if (chat?.ready == true) openPendingNotification()
    }

    private fun openPendingNotification() {
        if (!notificationRequested) return
        notificationRequested = false
        val peer = notificationPeer
        notificationPeer = null
        val session = chat ?: return
        if (notificationAccount != null && notificationAccount != session.userID) return
        if (
            peer != null &&
                peer !in session.blockedPeers &&
                peer !in session.peersNeedingRecovery &&
                session.threads.any { it.peer == peer }
        )
            openConversation(peer)
        else navigate(Screen.HOME)
    }

    internal fun service(userID: String): ChatTransport =
        workflow?.transport(authentication, userID) ?: ServiceClient(authentication, userID)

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
                        throw java.io.IOException("Inbox synchronization incomplete")
                },
                onDeviceRevoked = current::noteDeviceRevoked,
                onTyping = current::peerTypingEvent,
                onReceipts = current::receiptEvent,
                onConnected = current::eventConnected,
            )

    internal fun beginDeletion() {
        val current = requireNotNull(chat)
        check(current.profile != null || current.needsProfile)
        val account = current.profile?.id ?: UUID.randomUUID()
        deletion.begin(account, current.userID) {
            if (workflow == null) PushDelivery.cancel(getApplication())
            else workflow.cancelPush(getApplication())
            clearInvitation()
            updateInvitation(null)
            invitationError = null
            DeliverySessions.delete(current)
            chat = null
            selectedPeer = null
        }
    }

    internal var feedbackSession = java.util.UUID.randomUUID().toString()
        private set

    internal fun newForegroundSession() {
        feedbackSession = java.util.UUID.randomUUID().toString()
    }

    fun navigate(requested: Screen) {
        val value =
            if (
                requested == Screen.HOME &&
                    screen in setOf(Screen.PROFILE, Screen.ACCOUNT) &&
                    chat?.ready == true &&
                    invitationUsername != null
            )
                Screen.NEW_CHAT
            else requested
        if (value != Screen.GROUPS) inboxGroup = null
        if (value != Screen.WELCOME) guideReturnScreen = null
        if (value != Screen.GROUPS && !(screen == Screen.GROUPS && value == Screen.NEW_CHAT))
            groupPickerState = null
        if (value == Screen.LANGUAGE_DOWNLOAD && screen != value) {
            languageReturnScreen = if (screen == Screen.CONVERSATION) screen else Screen.SETTINGS
        }
        if (
            value != screen &&
                (value == Screen.LANGUAGE_DOWNLOAD || screen == Screen.LANGUAGE_DOWNLOAD)
        )
            sentenceChanged()
        screen = value
        if (
            value in setOf(Screen.WELCOME, Screen.LANGUAGE, Screen.ACCOUNT) ||
                (value == Screen.TUTORIAL && tutorialReturnScreen == Screen.ACCOUNT)
        )
            prefs.edit().putString("onboardingStep", value.name).apply()
    }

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
        if (knownLanguage != source || targetLanguage != target) {
            selectionRevision++
            sentenceChanged()
        }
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
                    getApplication<Application>()
                        .getSystemService(android.net.ConnectivityManager::class.java)
                )
            ),
        )
    }
    internal val tourDownloads: OnboardingDownloads
        get() = tourSetup.value

    internal fun confirmTourLanguages(retry: Boolean = false) {
        tourDownloads.request(DownloadPair(knownLanguage, targetLanguage), retry)
    }

    fun sentenceChanged() {
        translationRevision++
        translatedText = null
        modelMessage = null
    }

    fun changeAppearance(value: Appearance) {
        appearance = value
        prefs.edit().putString("appearance", value.name).apply()
    }

    fun changeDensity(value: Double) {
        density = value
        prefs.edit().putFloat("density", value.toFloat()).apply()
    }

    fun back() {
        if (screen == Screen.NEW_CHAT) clearInvitation()
        navigate(
            when (screen) {
                Screen.LANGUAGE -> Screen.WELCOME
                Screen.ACCOUNT -> Screen.TUTORIAL
                Screen.TUTORIAL ->
                    if (tutorialReturnScreen == Screen.ACCOUNT) Screen.LANGUAGE
                    else tutorialReturnScreen
                Screen.LANGUAGE_DOWNLOAD -> languageReturnScreen
                Screen.DELETE_ACCOUNT ->
                    if (chat?.needsProfile == true) Screen.PROFILE else Screen.SETTINGS
                Screen.GROUPS -> if (inboxGroup != null) Screen.HOME else Screen.NEW_CHAT
                Screen.BACKUP,
                Screen.LICENSES,
                Screen.HELP -> Screen.SETTINGS
                else -> Screen.HOME
            }
        )
    }

    internal fun beginFallsoftLink(context: android.content.Context) {
        val current = chat ?: return
        val account = current.profile?.id ?: return
        val device = current.eventDevice() ?: return
        if (current.userID != authentication.userID || !authentication.canLinkFallsoft) return
        authentication.beginFallsoftLink(context, account, device)
    }

    fun downloadLanguage(cellularAllowed: Boolean) = viewModelScope.launch {
        if (modelBusy) return@launch
        modelBusy = true
        modelMessage = null
        val revision = selectionRevision
        val source = knownLanguage
        val target = targetLanguage
        try {
            translator.prepare(source, target, cellularAllowed)
            if (revision == selectionRevision)
                modelMessage = "${languageName(target)} is ready for offline translation."
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (revision == selectionRevision)
                modelMessage = getApplication<Application>().getString(R.string.ui_235ad6028cca)
        } finally {
            modelBusy = false
        }
    }

    fun translate(text: String) = viewModelScope.launch {
        if (modelBusy || text.isBlank()) return@launch
        modelBusy = true
        modelMessage = null
        translatedText = null
        val revision = ++translationRevision
        val source = knownLanguage
        val target = targetLanguage
        try {
            val result = translator.translate(text, source, target)
            if (revision == translationRevision) {
                if (TranslationIntegrity.preservesIdentifiers(text, result)) translatedText = result
                else
                    modelMessage = getApplication<Application>().getString(R.string.ui_a0c63ae7f860)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            if (revision == translationRevision)
                modelMessage = getApplication<Application>().getString(R.string.ui_3a4cae7c6a6e)
        } finally {
            modelBusy = false
        }
    }

    override fun onCleared() {
        if (tourSetup.isInitialized()) tourDownloads.close()
        translator.close()
        chat?.let(DeliverySessions::release)
    }
}
