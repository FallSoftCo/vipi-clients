package co.fallsoft.vipi.chat

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.LaunchFeedback
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.GuestOrigin
import co.fallsoft.vipi.auth.GuestProtocol
import co.fallsoft.vipi.auth.GuestSessionStore
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.crypto.DraftPersistenceDebouncer
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.SecurityNumber
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.crypto.VaultWorkRunner
import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslations
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.HoldEducation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.ImmersionQuotaController
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.notifications.DeferredAlertScheduler
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.speech.AudioQualificationHooks
import co.fallsoft.vipi.transport.CellRoutingStore
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.CiphertextTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.Closeable
import java.io.File
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal fun readSessionSnapshotFromStore(
    history: ConversationHistory?,
    store: VaultStore?,
    blocked: Set<UUID>,
    isGuest: Boolean,
): ChatSession.ReloadedSessionSnapshot {
    val loadedThreads = history?.threads() ?: emptyList()
    if (store == null) {
        return ChatSession.ReloadedSessionSnapshot(
            loadedThreads,
            emptyMap(),
            emptyMap(),
            emptySet(),
            emptySet(),
            emptyMap(),
        )
    }
    val guestLocalCount =
        if (!isGuest || history == null) 0
        else
            loadedThreads.sumOf { thread ->
                history.messages(thread.peer, limit = 32).count {
                    !it.features.isNonTimelineEvent &&
                        it.outgoing &&
                        it.state !in setOf("failed", "expired")
                }
            }
    return store.transaction {
        val names = mutableMapOf<UUID, String>()
        val usernames = mutableMapOf<UUID, String>()
        for (id in store.ids("imported-peer")) {
            val row =
                JSONObject(requireNotNull(store.get("imported-peer", id)).toString(Charsets.UTF_8))
            val peerId = UUID.fromString(id)
            val (displayName, username) = parseImportedPeerFields(row)
            if (displayName != null) names[peerId] = displayName
            if (username != null) usernames[peerId] = username
        }
        val classified = MessageRequests.classifyPeersInTransaction(store, loadedThreads, blocked)
        val listPrefs = ChatListPrefsStore.allDirectInTransaction(store)
        val routineConfig = LocalRoutineStore.readConfigInTransaction(store)
        val routineHints = LocalRoutineStore.allPeerRoutineHintsInTransaction(store)
        val tzHints = PeerTimezoneStore.allPeerTimezonesInTransaction(store)
        ChatSession.ReloadedSessionSnapshot(
            threads = loadedThreads,
            importedNames = names.toMap(),
            importedUsernames = usernames.toMap(),
            acceptedPeers = classified.first,
            pendingRequestPeers = classified.second,
            directListPrefs = listPrefs,
            localRoutineConfig = routineConfig,
            peerRoutineHints = routineHints,
            peerTimezoneHints = tzHints,
            localGuestOutgoingCount = guestLocalCount,
        )
    }
}

internal fun parseImportedPeerFields(row: JSONObject): Pair<String?, String?> {
    val displayName = if (row.isNull("display_name")) null else row.optString("display_name")
    val username =
        if (row.isNull("username")) null else row.optString("username").takeIf { it.isNotBlank() }
    return displayName to username
}

/*
 * ChatSession — root account-scoped messaging session and Compose state owner.
 *
 * Ownership: Opens and closes the encrypted MessageVault, MessagingCore, GroupsSession,
 * ConversationTranslations, and activity events for one authenticated user account.
 * Threading/persistence: Coordinates state transitions on Dispatchers.Main.immediate and
 * serializes backup I/O against inbox sync so SQLite/vault state stays linearizable.
 * Security/failure invariants: Revoked devices or auth expiry immediately drop readiness and
 * clear posted notifications; durable journal commits always precede remote receipts.
 */
internal class ChatSession(
    internal val appContext: Context,
    internal val sessionApi: ChatTransport,
    val userID: String,
    internal val sessionMediaTransport: CiphertextTransport? =
        (sessionApi as? ServiceClient)?.media,
    internal val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    deferVaultOpen: Boolean = false,
) : Closeable, CallSessionHandle {
    constructor(
        context: Context,
        authentication: Authentication,
        userID: String,
        deferVaultOpen: Boolean = false,
    ) : this(
        context,
        ServiceClient(authentication, userID),
        userID,
        deferVaultOpen = deferVaultOpen,
    )

    internal val vaultWork = VaultWorkRunner(ioDispatcher)
    internal val openVaultMutex = Mutex()
    private val draftErrorListeners = ConcurrentHashMap<UUID, (Exception) -> Unit>()

    internal val sessionRecords = PrivateRecords(appContext)
    @Volatile internal var sessionVault: MessageVault? = null
    val streakVault
        get() = sessionVault

    internal val sessionMediaScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val composeDraftDebouncer =
        DraftPersistenceDebouncer(
            scope = sessionMediaScope,
            ioDispatcher = ioDispatcher,
            persist = { peer, text ->
                if (!isSessionClosed) {
                    sessionHistory?.saveComposeDraft(text, peer)
                }
            },
            clearOnDiscard = { peer ->
                if (!isSessionClosed) {
                    sessionHistory?.clearComposeDraft(peer)
                }
            },
            onError = { peer, error ->
                if (!isSessionClosed) {
                    draftErrorListeners[peer]?.invoke(error)
                }
            },
        )
    internal var registeredMediaDevice: UUID? = null
    internal var registeringMedia = false
    internal var keysProvisionedDevice: UUID? = null
    internal var nextKeyInventoryCheckMonoMs = 0L
    internal var keyInventoryCheckForced = false
    internal var chatFeatureDevice: UUID? = null
    internal var nextChatFeatureRefresh = 0L

    var voiceDrafts: VoiceDrafts? = null
        internal set

    var holdEducation: HoldEducation? = null
        internal set

    var feedback: LaunchFeedback? = null
        internal set

    var visitedConversation = false
        set(value) {
            field = value
            if (value) visitedConversationForTrend = true
        }

    private var visitedConversationForTrend = false
    internal var activeGroupId by mutableStateOf<UUID?>(null)
    internal var checkedSurveySession: String? = null

    internal val immersionQuota =
        ImmersionQuotaController(
            context = appContext,
            ioDispatcher = ioDispatcher,
        )

    internal var sessionCore: MessagingCore? = null
    @Volatile internal var sessionHistory: ConversationHistory? = null
    internal var sessionActivity: ChatActivityEvents? = null

    internal val sessionTranslations =
        ConversationTranslations(
            appContext,
            vault = { sessionVault },
            isClosed = { isSessionClosed },
            conversations = ::conversationRefs,
            savedMessages = ::savedMessagesSequence,
            onLearningContextChanged = ::bumpRevision,
            quota = immersionQuota,
        )
    val translations
        get() = sessionTranslations.current

    private val newMessageObservers = mutableMapOf<Any, Pair<UUID, (String, String) -> Unit>>()
    private val incomingWalkieObservers =
        mutableMapOf<Any, Pair<UUID, (UUID, String, List<AttachmentManifest>, Boolean) -> Unit>>()
    private val incomingBannerObservers = mutableMapOf<Any, (IncomingBannerMessage) -> Unit>()

    internal data class IncomingBannerMessage(
        val conversation: ConversationRef,
        val messageId: String,
        val title: String,
        val senderName: String?,
        val preview: String?,
    )

    var notificationPreviews by mutableStateOf(false)
        internal set

    data class NotificationDelivery(
        val id: String,
        val pending: Boolean,
        val preview: String?,
        internal val originalForImmersion: String? = null,
        val isMessageRequest: Boolean = false,
        val isCallMe: Boolean = false,
        val isReply: Boolean = false,
    )

    data class GroupNotificationDelivery(
        val groupId: UUID,
        val groupTitle: String,
        val messageId: String,
        val pending: Boolean,
        val preview: String?,
        val senderName: String?,
        internal val originalForImmersion: String? = null,
        val senderId: UUID? = null,
        val isReply: Boolean = false,
    )

    var groups by mutableStateOf<GroupsSession?>(null)
        internal set

    var profile by mutableStateOf<ChatProfile?>(null)
        internal set

    var nextUsernameChangeAt by mutableStateOf<java.time.Instant?>(null)
        internal set

    var needsProfile by mutableStateOf(false)
        internal set

    var onboardingState by mutableStateOf(co.fallsoft.vipi.auth.OnboardingState.ACTIVE)
        internal set

    var needsIdentitySetup by mutableStateOf(false)
        internal set

    var busy by mutableStateOf(false)
        internal set

    var syncing by mutableStateOf(false)
        internal set

    var ready by mutableStateOf(false)
        internal set

    var threads by mutableStateOf<List<ChatThread>>(emptyList())
        private set

    var contacts by mutableStateOf<Map<UUID, ChatProfile>>(emptyMap())
        internal set

    var blockedPeers by mutableStateOf<Set<UUID>>(emptySet())
        internal set

    var pendingRequestPeers by mutableStateOf<Set<UUID>>(emptySet())
        internal set

    internal var acceptedPeers by mutableStateOf<Set<UUID>>(emptySet())

    var directListPrefs by mutableStateOf<Map<UUID, ChatListPrefs>>(emptyMap())
        internal set

    internal var cachedLocalRoutineConfig by
        mutableStateOf(
            LocalRoutineConfig(schedule = LocalRoutineStore.defaultSchedule(), revision = 0L)
        )

    internal var peerRoutineHints by mutableStateOf<Map<UUID, PeerRoutineHint>>(emptyMap())

    internal var peerTimezoneHints by mutableStateOf<Map<UUID, PeerTimezoneHint>>(emptyMap())

    @Volatile internal var pendingQuietWindowResync = false

    internal fun isDirectMuted(peer: UUID): Boolean = directListPrefs[peer]?.muted == true

    var peersNeedingRecovery by mutableStateOf<Set<UUID>>(emptySet())
        internal set

    var revision by mutableStateOf(0)
        private set

    internal fun bumpRevision() {
        revision++
    }

    var notice by mutableStateOf<String?>(null)
    internal val storageFaultLatch = co.fallsoft.vipi.crypto.StorageFaultLatch()
    var storageFault by mutableStateOf<co.fallsoft.vipi.crypto.StorageFault?>(null)
        internal set

    internal fun recordStorageFault(error: Throwable): Boolean {
        val fault = storageFaultLatch.record(error) ?: return false
        storageFault = fault
        notice =
            appContext.getString(
                if (fault == co.fallsoft.vipi.crypto.StorageFault.CORRUPT) {
                    R.string.vault_storage_corrupt_banner
                } else {
                    R.string.vault_storage_full_banner
                }
            )
        pendingRetryJob?.cancel()
        pendingRetryJob = null
        return true
    }

    internal fun clearRecoverableStorageFault() {
        storageFaultLatch.clearIfRecoverable()
        storageFault = storageFaultLatch.current
    }

    var peerNotices by mutableStateOf<Map<UUID, String>>(emptyMap())
        internal set

    internal fun peerNotice(peer: UUID): String? = peerNotices[peer]

    internal fun setPeerNotice(peer: UUID, message: String?) {
        peerNotices = if (message == null) peerNotices - peer else peerNotices + (peer to message)
    }

    internal fun clearPeerNotice(peer: UUID) {
        if (peer in peerNotices) peerNotices = peerNotices - peer
    }

    internal val hasVault: Boolean
        get() = sessionVault != null

    var lastProfileErrorCode by mutableStateOf<String?>(null)
        internal set

    var needsReauthentication by mutableStateOf(false)
        internal set

    @Volatile internal var reauthRequiresInteractiveSignIn = false

    var needsDeviceRecovery by mutableStateOf(false)
        internal set

    var recoveryNeedsSignIn by mutableStateOf(false)
        internal set

    var isGuest by mutableStateOf(GuestSessionStore.isGuestUserId(userID))
        internal set

    var guestOrigin by mutableStateOf<GuestOrigin?>(null)
        internal set

    var guestAllowedPeerId by mutableStateOf<UUID?>(null)
        internal set

    var guestOutboundCount by mutableStateOf(0)
        internal set

    var localGuestOutgoingCount by mutableStateOf(0)
        internal set

    internal fun effectiveGuestMeterCount(): Int =
        if (!isGuest) 0
        else
            co.fallsoft.vipi.auth.effectiveGuestOutboundCount(
                serverCount = guestOutboundCount,
                localNonFailedOutgoingCount = localGuestOutgoingCount,
                cap = guestOutboundCap,
            )

    var guestOutboundCap by mutableStateOf(GuestProtocol.OUTBOUND_MESSAGE_CAP)
        internal set

    var guestExpiresAtIso by mutableStateOf<String?>(null)
        internal set

    var guestExpired by mutableStateOf(false)
        internal set

    var guestCapReached by mutableStateOf(false)
        internal set

    internal var onGuestExpired: (() -> Unit)? = null
    internal var onGuestCapReached: (() -> Unit)? = null
    internal var onGuestClaimRequested: (() -> Unit)? = null

    internal fun applyGuestRecordState(record: co.fallsoft.vipi.auth.GuestSessionRecord?) {
        if (record == null) {
            isGuest = false
            guestOrigin = null
            guestAllowedPeerId = null
            guestOutboundCount = 0
            localGuestOutgoingCount = 0
            guestOutboundCap = GuestProtocol.OUTBOUND_MESSAGE_CAP
            guestExpiresAtIso = null
            guestCapReached = false
            return
        }
        val sameGuest = isGuest && userID == record.subject
        isGuest = true
        guestOrigin = record.origin
        guestAllowedPeerId = record.allowedPeerId
        guestOutboundCount =
            if (sameGuest) maxOf(guestOutboundCount, record.outboundCount) else record.outboundCount
        guestOutboundCap = record.outboundCap
        guestExpiresAtIso = record.expiresAtIso
        guestCapReached = guestOutboundCount >= guestOutboundCap || record.capReached
    }

    internal fun recordGuestOutboundCount(count: Int, cap: Int = guestOutboundCap) {
        if (!isGuest) return
        val safeCap = if (cap > 0) cap else guestOutboundCap
        val safeCount = count.coerceAtLeast(0)
        guestOutboundCap = safeCap
        guestOutboundCount = maxOf(guestOutboundCount, safeCount)
        if (guestOutboundCount >= safeCap) {
            guestCapReached = true
            onGuestCapReached?.invoke()
        }
        GuestSessionStore.updateOutboundCount(sessionRecords, userID, guestOutboundCount, safeCap)
    }

    internal fun markGuestCapReachedFromServer() {
        if (!isGuest) return
        guestOutboundCount = guestOutboundCap
        guestCapReached = true
        GuestSessionStore.updateOutboundCount(
            sessionRecords,
            userID,
            guestOutboundCap,
            guestOutboundCap,
        )
        onGuestCapReached?.invoke()
    }

    internal fun markGuestExpiredFromServer() {
        if (isSessionClosed) return
        PushDelivery.clearPosted(appContext)
        guestExpired = true
        ready = false
        needsReauthentication = false
        reauthRequiresInteractiveSignIn = false
        onGuestExpired?.invoke()
    }

    internal fun countLocalGuestOutgoing(peer: UUID): Int =
        sessionHistory?.messages(peer, limit = 32)?.count {
            !it.features.isNonTimelineEvent &&
                it.outgoing &&
                it.state !in setOf("failed", "expired")
        } ?: 0

    internal var syncAgain = false
    internal var callCancelFastPathActive = false
    var lastSyncComplete = false
    @Volatile
    internal var lastSeenInvitationsRevision: Long = -1L
        internal set

    internal var syncDone: CompletableDeferred<Unit>? = null
    internal var pendingRetryJob: Job? = null
    internal var pendingRetryAttempts = 0
    @Volatile override var isSessionClosed = false

    override val sessionAccountId: UUID?
        get() = profile?.id

    override fun createCallSignalingBridge(): CallSignalingBridge = ChatSessionCallBridge(this)

    internal var historyBusy = false
    internal var historyDone: CompletableDeferred<Unit>? = null
    internal var groupProtocolChecked = false
    internal var hasCachedGroupProtocolVersion = false
    internal var cachedVaultLoadFailed = false
    internal var onPushRegistrationRetired: (() -> Unit)? = null
    internal var onDeviceReady: (() -> Unit)? = null
    internal var onVaultOpened: ((ChatSession) -> Unit)? = null
    internal val cellRefreshGate = CellAffinityRefreshGate(PUSH_VERIFY_THROTTLE_MS)
    internal val pushRegistrationCoalescer = PushRegistrationCoalescer()
    private var lastPushVerifyMonoMs: Long = 0L

    internal fun resetPushVerifyThrottle() {
        lastPushVerifyMonoMs = 0L
    }

    internal suspend fun verifyServerPushRegistration(
        force: Boolean = false,
        nowMonoMs: Long = System.nanoTime() / 1_000_000L,
    ): Boolean {
        if (isSessionClosed || !ready || busy || needsReauthentication || needsDeviceRecovery) {
            return false
        }
        val activeDevice = sessionCore?.device ?: return false
        if (
            !force &&
                lastPushVerifyMonoMs > 0L &&
                nowMonoMs >= lastPushVerifyMonoMs &&
                nowMonoMs - lastPushVerifyMonoMs < PUSH_VERIFY_THROTTLE_MS
        ) {
            return false
        }
        lastPushVerifyMonoMs = nowMonoMs
        if (CellRoutingStore.getActivePinnedUrl() == null) {
            refreshHomeCellAffinityBestEffort(this, nowMonoMs = nowMonoMs)
        }
        return try {
            applyServerProfile(sessionRequest("GET", "/v1/me", device = activeDevice))
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    private var importedNames = emptyMap<UUID, String>()
    internal var importedUsernames = emptyMap<UUID, String>()
    internal val blockVersions = mutableMapOf<UUID, Int>()
    internal val changingBlocks = mutableSetOf<UUID>()
    internal val nameLookupAfterMs = ConcurrentHashMap<UUID, Long>()
    internal val contactFetchedAtMs = ConcurrentHashMap<UUID, Long>()

    internal val profileCacheKey
        get() =
            "profile-" +
                MessageDigest.getInstance("SHA-256")
                    .digest(userID.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }

    init {
        if (isGuest) {
            applyGuestRecordState(GuestSessionStore.load(sessionRecords))
        }
        if (!deferVaultOpen) {
            try {
                sessionRecords.read(profileCacheKey)?.let {
                    openAccountVault(ChatProfile.parse(it))
                }
            } catch (_: Exception) {
                cachedVaultLoadFailed = true
            }
        }
    }

    internal suspend fun openCachedVaultAsync() {
        openVaultMutex.withLock {
            if (isSessionClosed || sessionVault != null) return
            try {
                val cachedProfile =
                    vaultWork.run {
                        sessionRecords.read(profileCacheKey)?.let(ChatProfile::parse)
                    } ?: return
                openAccountVaultOffMain(this, cachedProfile)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                cachedVaultLoadFailed = true
            }
        }
    }

    fun avatar(peer: UUID): ProfileAvatar? =
        if (!isTrustedLive(peer)) null else sessionVault?.let { it.transaction { it.avatar(peer) } }

    fun setOwnAvatar(jpeg: ByteArray?) {
        val store = requireNotNull(sessionVault)
        store.transaction {
            val previous = store.avatar(store.account)?.revision ?: 0
            store.storeAvatar(
                store.account,
                ProfileAvatar(maxOf(previous + 1, System.currentTimeMillis()), jpeg),
            )
        }
        revision++
    }

    fun takeFeedbackReturn(): Boolean = visitedConversation.also { visitedConversation = false }

    fun takeTrendAdvisorReturn(): Boolean = visitedConversationForTrend.also {
        visitedConversationForTrend = false
    }

    internal fun isDowntimeActiveNow(): Boolean =
        LocalRoutineEngine.evaluate(cachedLocalRoutineConfig.schedule, effectiveServerNowMs)
            .isAlertHolding

    suspend fun fundingSurveyAvailable(session: String): Boolean =
        checkFundingSurveyAvailable(session)

    suspend fun retryFundingChoice() = retryPendingFundingChoice()

    fun isPeerTyping(peer: UUID) = sessionActivity?.isTyping(peer) == true

    fun composerActivity(peer: UUID, active: Boolean) {
        sessionActivity?.composer(peer, active)
    }

    fun visibleMessages(peer: UUID, incoming: List<UUID>, outgoing: List<UUID>) {
        sessionActivity?.visible(peer, incoming, outgoing)
    }

    internal fun peerTypingEvent(peer: UUID, active: Boolean) {
        sessionActivity?.remoteTyping(peer, active)
    }

    internal fun receiptEvent(peer: UUID) {
        sessionActivity?.receiptsChanged(peer)
    }

    internal fun eventConnected() {
        sessionActivity?.reconnected()
        val controller = groups?.takeIf { it.remoteAvailable } ?: return
        sessionMediaScope.launch { controller.onReconnected() }
    }

    internal fun groupChangedEvent(groupId: UUID, seq: Long, epoch: Int) {
        val controller = groups?.takeIf { it.remoteAvailable } ?: return
        sessionMediaScope.launch {
            controller.handleGroupChangedEvent(groupId, seq, epoch)
            if (!isSessionClosed && ready && !PushDelivery.isUiActivelyVisible(appContext)) {
                PushDelivery.notifyAsync(appContext, this@ChatSession)
            }
        }
    }

    internal fun skdmRequestedEvent(groupId: UUID, requesterId: UUID, requesterDeviceId: UUID) {
        val controller = groups?.takeIf { it.remoteAvailable } ?: return
        sessionMediaScope.launch { controller.handleSkdmRequestedEvent(groupId, requesterId) }
    }

    internal fun pendingGroupInviteAlerts():
        List<co.fallsoft.vipi.notifications.GroupInviteAlertPayload> =
        groups?.invitations.orEmpty().map {
            co.fallsoft.vipi.notifications.GroupInviteAlertPayload(
                id = it.id,
                title = it.title,
                invitedBy = it.invitedBy,
            )
        }

    internal fun activeVaultForNotifications(): co.fallsoft.vipi.crypto.VaultStore? =
        groups?.store?.vault ?: sessionVault

    internal fun wsHelloEvent(invitationsRevision: Long?) {
        observeInvitationsRevision(invitationsRevision)
    }

    internal fun groupInvitationsChangedEvent(invitationsRevision: Long) {
        if (invitationsRevision > lastSeenInvitationsRevision) {
            lastSeenInvitationsRevision = invitationsRevision
        }
        val controller = groups?.takeIf { it.remoteAvailable } ?: return
        sessionMediaScope.launch {
            controller.refresh(silent = true)
            if (!isSessionClosed && ready && !PushDelivery.isUiActivelyVisible(appContext)) {
                PushDelivery.notifyAsync(appContext, this@ChatSession)
            }
        }
    }

    internal fun observeInvitationsRevision(invitationsRevision: Long?) {
        if (invitationsRevision == null || invitationsRevision < 0L) return
        if (invitationsRevision <= lastSeenInvitationsRevision) return
        lastSeenInvitationsRevision = invitationsRevision
        val controller = groups?.takeIf { it.remoteAvailable } ?: return
        sessionMediaScope.launch {
            controller.refresh(silent = true)
            if (!isSessionClosed && ready && !PushDelivery.isUiActivelyVisible(appContext)) {
                PushDelivery.notifyAsync(appContext, this@ChatSession)
            }
        }
    }

    internal fun deliveryStatusEvent(messageId: UUID, state: String, acceptedAtMs: Long?) {
        val activeCore = sessionCore ?: return
        if (state !in setOf("accepted", "delivered", "read", "expired", "unavailable", "failed")) {
            return
        }
        sessionMediaScope.launch(Dispatchers.IO) {
            runCatching {
                activeCore.journal.applyStatus(
                    messageId,
                    if (state == "unavailable") "failed" else state,
                    serverAcceptedAtMs = acceptedAtMs,
                )
            }
            withContext(Dispatchers.Main.immediate) {
                if (!isSessionClosed) reloadSession()
            }
        }
    }

    internal fun observeNewMessages(owner: Any, peer: UUID, action: (String, String) -> Unit) {
        newMessageObservers[owner] = peer to action
        AudioQualificationHooks.emit(
            "observer_attached",
            fields = arrayOf("observers" to newMessageObservers.size),
        )
    }

    internal fun removeNewMessageObserver(owner: Any) {
        newMessageObservers.remove(owner)
        AudioQualificationHooks.emit(
            "observer_detached",
            fields = arrayOf("observers" to newMessageObservers.size),
        )
    }

    internal fun observeIncomingWalkies(
        owner: Any,
        peer: UUID,
        action: (UUID, String, List<AttachmentManifest>, Boolean) -> Unit,
    ) {
        incomingWalkieObservers[owner] = peer to action
    }

    internal fun removeIncomingWalkieObserver(owner: Any) {
        incomingWalkieObservers.remove(owner)
    }

    internal fun observeIncomingBannerMessages(
        owner: Any,
        action: (IncomingBannerMessage) -> Unit,
    ) {
        incomingBannerObservers[owner] = action
    }

    internal fun removeIncomingBannerObserver(owner: Any) {
        incomingBannerObservers.remove(owner)
    }

    internal fun notifyIncomingGroupMessage(message: GroupMessage) {
        if (incomingBannerObservers.isEmpty()) return
        val held =
            sessionVault?.let { store ->
                store.transaction {
                    EtiquetteHoldStore.isMessageHeldInTransaction(
                        store,
                        message.group,
                        isGroup = true,
                        messageId = message.id,
                    )
                }
            } == true
        if (held) return
        if (
            !co.fallsoft.vipi.alonetime.AloneTimeSanctuaryGate.shouldAllowIncoming(
                appContext,
                message.sender.toString(),
                effectiveServerNowMs,
            )
        ) {
            return
        }
        val banner = buildIncomingGroupBanner(this, message) ?: return
        incomingBannerObservers.values.toList().forEach { observer ->
            runCatching { observer(banner) }
        }
    }

    internal fun notifyNewMessage(
        peer: UUID,
        id: String,
        text: String,
        incoming: Boolean = false,
        attachments: List<AttachmentManifest> = emptyList(),
        silent: Boolean = false,
    ) {
        val matches = newMessageObservers.values.toList().filter { it.first == peer }
        AudioQualificationHooks.emit("durable_message", id, "observer_matches" to matches.size)
        matches.forEach {
            runCatching { it.second(id, text) }
                .onFailure {
                    AudioQualificationHooks.emit(
                        "observer_failure",
                        id,
                        "failure" to it.javaClass.name,
                    )
                }
        }
        if (incoming && incomingWalkieObservers.isNotEmpty()) {
            val messageUuid = runCatching { UUID.fromString(id) }.getOrNull()
            if (messageUuid != null) {
                incomingWalkieObservers.values
                    .toList()
                    .filter { it.first == peer }
                    .forEach { (_, callback) ->
                        runCatching { callback(messageUuid, text, attachments, silent) }
                    }
            }
        }
        if (
            incoming &&
                incomingBannerObservers.isNotEmpty() &&
                co.fallsoft.vipi.alonetime.AloneTimeSanctuaryGate.shouldAllowIncoming(
                    appContext,
                    peer.toString(),
                    effectiveServerNowMs,
                )
        ) {
            buildIncomingDirectBanner(this, peer, id, text, attachments)?.let { banner ->
                incomingBannerObservers.values.toList().forEach { observer ->
                    runCatching { observer(banner) }
                }
            }
        }
    }

    fun changeNotificationPreviews(enabled: Boolean) = updateNotificationPreviews(enabled)

    fun notificationDelivery(
        peer: UUID,
        protectedStorageAvailable: Boolean,
    ): NotificationDelivery? = buildNotificationDelivery(peer, protectedStorageAvailable)

    fun notificationPosted(deliveries: Map<UUID, String>) {
        sessionHistory?.notificationPosted(deliveries)
    }

    fun groupNotificationDeliveries(
        protectedStorageAvailable: Boolean
    ): List<GroupNotificationDelivery> =
        buildGroupNotificationDeliveries(this, protectedStorageAvailable)

    fun groupNotificationPosted(deliveries: Map<UUID, String>) {
        groups?.markNotificationsPosted(deliveries)
    }

    fun clearGroupNotification(groupId: UUID) {
        PushDelivery.clearGroup(appContext, userID, groupId)
    }

    internal suspend fun checkInboxProtocol(): Boolean = checkRemoteInboxProtocol()

    internal data class ReloadedSessionSnapshot(
        val threads: List<ChatThread>,
        val importedNames: Map<UUID, String>,
        val importedUsernames: Map<UUID, String>,
        val acceptedPeers: Set<UUID>,
        val pendingRequestPeers: Set<UUID>,
        val directListPrefs: Map<UUID, ChatListPrefs> = emptyMap(),
        val localRoutineConfig: LocalRoutineConfig =
            LocalRoutineConfig(schedule = LocalRoutineStore.defaultSchedule(), revision = 0L),
        val peerRoutineHints: Map<UUID, PeerRoutineHint> = emptyMap(),
        val peerTimezoneHints: Map<UUID, PeerTimezoneHint> = emptyMap(),
        val localGuestOutgoingCount: Int = 0,
    )

    internal fun readSessionSnapshot(
        history: ConversationHistory?,
        store: MessageVault?,
        blocked: Set<UUID>,
    ): ReloadedSessionSnapshot =
        readSessionSnapshotFromStore(history, store, blocked, isGuest = isGuest)

    internal fun applySessionSnapshot(snapshot: ReloadedSessionSnapshot) {
        threads = snapshot.threads
        importedNames = snapshot.importedNames
        importedUsernames = snapshot.importedUsernames
        acceptedPeers = snapshot.acceptedPeers
        pendingRequestPeers = snapshot.pendingRequestPeers
        directListPrefs = snapshot.directListPrefs
        cachedLocalRoutineConfig = snapshot.localRoutineConfig
        peerRoutineHints = snapshot.peerRoutineHints
        peerTimezoneHints = snapshot.peerTimezoneHints
        localGuestOutgoingCount = snapshot.localGuestOutgoingCount
        revision++
    }

    internal fun reloadSession() {
        applySessionSnapshot(readSessionSnapshot(sessionHistory, sessionVault, blockedPeers))
    }

    internal suspend fun reloadSessionAsync() {
        val history = sessionHistory
        val store = sessionVault
        val blocked = blockedPeers
        val snapshot = vaultWork.run { readSessionSnapshot(history, store, blocked) }
        withContext(Dispatchers.Main.immediate) {
            if (!isSessionClosed && sessionVault === store) {
                applySessionSnapshot(snapshot)
            }
        }
    }

    suspend fun exportHistory(file: File, password: String) = runHistoryOperation { store, check ->
        store.export(file, password, check)
    }

    suspend fun inspectHistory(file: File, password: String) = runHistoryOperation { store, check ->
        store.validate(file, password, check)
    }

    suspend fun importHistory(
        file: File,
        password: String,
        confirmed: HistoryBackupCodec.Inspection,
    ): HistoryBackupStore.Imported {
        val imported = runHistoryOperation { store, check ->
            store.merge(file, password, confirmed, check)
        }
        sessionTranslations.historyImported()
        return imported
    }

    suspend fun start() = startSession()

    internal val effectiveServerNowMs: Long
        get() = ServerClock.shared.effectiveServerNowMs()

    internal val certValidationNowMs: Long
        get() = ServerClock.shared.sealedCertCheckNowMs()

    internal fun clearProfileNotice() {
        notice = null
        lastProfileErrorCode = null
    }

    suspend fun createProfile(username: String, name: String) = createProfileAccount(username, name)

    suspend fun completeIdentity(username: String, displayName: String): Boolean =
        completeProfileIdentity(this, username, displayName)

    suspend fun checkUsernameAvailability(
        username: String
    ): co.fallsoft.vipi.auth.UsernameAvailabilityResult? = fetchUsernameAvailability(this, username)

    suspend fun changeDisplayName(displayName: String): Boolean =
        changeProfileDisplayName(this, displayName)

    suspend fun changeUsername(username: String): Boolean = changeProfileUsername(username)

    suspend fun refreshPeerProfile(peer: UUID, force: Boolean = false): ChatProfile? =
        refreshPeerProfileById(this, peer, force)

    suspend fun confirmDeviceReplacement() {
        // Run on session-lived sessionMediaScope so removing DeviceRecoveryCard from composition
        // when needsDeviceRecovery clears never cancels prekey publication mid-flight.
        sessionMediaScope.launch { runDeviceReplacement() }.join()
    }

    suspend fun find(input: String): ChatProfile = lookupPerson(input)

    suspend fun mintInvitation(): String = mintFriendInvitation()

    suspend fun activateInvitation(token: String, ownerSecret: String) =
        activateFriendInvitation(token, ownerSecret)

    suspend fun claimInvitation(token: String): ChatProfile? = claimFriendInvitation(token)

    fun saveInvitedFriend(friend: ChatProfile) = persistInvitedFriend(friend)

    fun savedFriends(): List<SavedFriend> = listSavedFriends()

    fun name(peer: UUID): String =
        contacts[peer]?.displayName?.takeIf { it.isNotBlank() }
            ?: contacts[peer]?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
            ?: importedNames[peer]?.takeIf { it.isNotBlank() }
            ?: groups?.cachedMemberName(peer)?.takeIf { it.isNotBlank() }
            ?: appContext.getString(R.string.chat_person_fallback)

    fun blockedPeerName(peer: UUID): String =
        contacts[peer]?.displayName?.takeIf { it.isNotBlank() }
            ?: importedNames[peer]?.takeIf { it.isNotBlank() }
            ?: groups?.cachedMemberName(peer)?.takeIf { it.isNotBlank() }
            ?: appContext.getString(R.string.blocked_person_fallback)

    fun blockedPeerUsername(peer: UUID): String? =
        contacts[peer]?.username?.takeIf { it.isNotBlank() }
            ?: groups?.cachedMemberUsername(peer)?.takeIf { it.isNotBlank() }

    suspend fun refreshBlock(peer: UUID) = refreshPeerBlock(peer)

    suspend fun setBlocked(blocked: Boolean, peer: UUID) = updatePeerBlock(blocked, peer)

    internal fun targetLanguage(ref: ConversationRef) = sessionTranslations.targetLanguage(ref)

    internal fun usesDefaultLanguage(ref: ConversationRef) =
        sessionTranslations.usesDefaultLanguage(ref)

    internal fun defaultTargetLanguage() = sessionTranslations.defaultTargetLanguage()

    internal fun setConversationLanguage(ref: ConversationRef, target: String) =
        sessionTranslations.setConversationLanguage(ref, target)

    internal fun useDefaultConversationLanguage(ref: ConversationRef) =
        sessionTranslations.useDefaultConversationLanguage(ref)

    internal fun translationFor(ref: ConversationRef) = sessionTranslations.translationFor(ref)

    internal fun activateConversation(ref: ConversationRef) =
        sessionTranslations.activateConversation(ref)

    internal fun configureTranslations(
        source: String,
        target: String,
        factory: (() -> LanguageTranslation)? = null,
        mode: ImmersionMode = sessionTranslations.mode,
    ) = sessionTranslations.configure(source, target, factory, mode)

    internal fun messageOriginal(id: String): String? = lookupMessageOriginal(id)

    internal fun enqueueDurableTranslation(ref: ConversationRef, id: String) {
        val owner = WeakReference(this)
        translationFor(ref)?.enqueueStored(id) { owner.get()?.messageOriginal(id) }
    }

    fun messages(peer: UUID, before: String? = null) =
        sessionHistory?.messages(peer, before) ?: emptyList()

    private fun conversationRefs(): List<ConversationRef> =
        threads.map { ConversationRef.Direct(it.peer) } +
            groups?.groups.orEmpty().map { ConversationRef.Group(it.id) }

    fun securityNumber(peer: UUID): SecurityNumber? =
        (sessionCore ?: throw ServiceFailure(0, "device_not_ready")).securityNumber(peer)

    fun setIdentityVerified(verified: Boolean, peer: UUID, compared: SecurityNumber) {
        (sessionCore ?: throw ServiceFailure(0, "device_not_ready")).setIdentityVerified(
            verified,
            peer,
            compared,
        )
        revision++
    }

    suspend fun previewPeerRecovery(peer: UUID): SignalKeys.RecoveryPreview =
        fetchPeerRecoveryPreview(peer)

    suspend fun confirmPeerRecovery(compared: SignalKeys.RecoveryPreview) =
        commitPeerRecovery(compared)

    internal fun applyCachedRoutineConfig(config: LocalRoutineConfig, bump: Boolean = true) {
        cachedLocalRoutineConfig = config
        if (bump) revision++
    }

    fun localRoutineConfig(): LocalRoutineConfig {
        val observed = revision
        return if (sessionVault == null) {
            LocalRoutineConfig(schedule = LocalRoutineStore.defaultSchedule(), revision = 0L)
        } else cachedLocalRoutineConfig
    }

    fun updateLocalRoutineConfig(change: (LocalRoutineSchedule) -> LocalRoutineSchedule) {
        val store = sessionVault ?: return
        val nowMs = effectiveServerNowMs
        val saved =
            LocalRoutineStore.saveSchedule(
                store,
                change(cachedLocalRoutineConfig.schedule),
                nowMs = nowMs,
            )
        applyCachedRoutineConfig(saved)
        if (saved.schedule.serverQuietWindowEnabled) {
            val window = LocalRoutineEngine.deriveServerQuietWindow(saved.schedule, nowMs)
            sessionMediaScope.launch {
                LocalRoutineStore.pushQuietWindowToServer(this@ChatSession, window)
            }
        }
    }

    internal suspend fun saveLocalRoutineScheduleAsync(
        schedule: LocalRoutineSchedule,
        globalUrgentKnockEnabled: Boolean? = null,
    ): Boolean =
        LocalRoutineStore.saveSessionScheduleAsync(this, schedule, globalUrgentKnockEnabled)

    internal suspend fun setGlobalUrgentKnockEnabledAsync(enabled: Boolean): Boolean =
        LocalRoutineStore.setSessionGlobalUrgentKnockAsync(this, enabled)

    internal suspend fun reconcileTimezoneTravelAsync(
        newTz: String = java.time.ZoneId.systemDefault().id
    ): Boolean = LocalRoutineStore.reconcileSessionTimezoneTravelAsync(this, newTz)

    fun peerRoutineHint(peer: UUID): PeerRoutineHint? {
        val observed = revision
        if (
            sessionVault == null ||
                isGuest ||
                peer in blockedPeers ||
                peer in peersNeedingRecovery ||
                isMessageRequest(peer)
        ) {
            return null
        }
        return peerRoutineHints[peer]
    }

    suspend fun syncServerQuietWindow(enabled: Boolean): Boolean =
        LocalRoutineStore.syncSessionServerQuietWindow(this, enabled)

    suspend fun syncDeviceEtiquettePreference(
        preference: co.fallsoft.vipi.etiquette.GroupEtiquettePreference
    ): Boolean = LocalRoutineStore.syncSessionDeviceEtiquette(this, preference)

    internal suspend fun reconcileDueDeferredReleases(postNotifications: Boolean = false): Int {
        val store = sessionVault ?: return 0
        val accountId = profile?.id ?: return 0
        if (isSessionClosed) return 0
        val batch = vaultWork.run {
            DeferredAlertScheduler.reconcileAndPostDue(
                context = appContext,
                vault = store,
                accountUserId = userID,
                accountId = accountId,
                nowMs = effectiveServerNowMs,
                postNotifications = postNotifications,
            )
        }
        val alerts = batch.alerts
        if (alerts.isNotEmpty() && !isSessionClosed) {
            reloadSessionAsync()
            if (alerts.any { it.isGroup }) {
                withContext(Dispatchers.Main.immediate) {
                    if (!isSessionClosed) groups?.reloadSavedGroups()
                }
            }
        }
        return alerts.size
    }

    internal suspend fun syncDeferredAlertsFromVault() {
        val store = sessionVault ?: return
        val accountId = profile?.id ?: return
        if (isSessionClosed) return
        vaultWork.run {
            DeferredAlertScheduler.syncFromVault(
                context = appContext,
                vault = store,
                accountUserId = userID,
                accountId = accountId,
                nowMs = effectiveServerNowMs,
            )
        }
    }

    fun markRead(peer: UUID) {
        val hasManualUnread = directListPrefs[peer]?.manualUnread == true
        val hasHeldAlert =
            sessionVault?.let { store ->
                store.transaction {
                    EtiquetteHoldStore.conversationMetaInTransaction(
                        store,
                        peer,
                        isGroup = false,
                    ) != null
                }
            } == true
        val thread = threads.firstOrNull { it.peer == peer && (it.unread > 0 || hasManualUnread) }
        if (thread == null && !hasManualUnread && !hasHeldAlert) return
        DeferredAlertScheduler.cancelForConversation(
            appContext,
            peer,
            isGroup = false,
            accountUserId = userID,
        )
        if (
            sessionHistory?.markRead(
                peer,
                expectedLatestCursor =
                    if (thread != null && thread.unread > 0) thread.latest?.cursor else null,
                expectedUnread = thread?.unread ?: 0,
            ) == true || hasHeldAlert
        ) {
            PushDelivery.clearPeer(appContext, userID, peer)
            reloadSession()
        }
    }

    internal suspend fun markReadAsync(
        peer: UUID,
        mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
        clearNotifications: () -> Unit = { PushDelivery.clearPeer(appContext, userID, peer) },
    ): Boolean {
        val request =
            withContext(mainDispatcher) {
                if (isSessionClosed) return@withContext null
                val hasManualUnread = directListPrefs[peer]?.manualUnread == true
                val thread = threads.firstOrNull {
                    it.peer == peer && (it.unread > 0 || hasManualUnread)
                }
                val history = sessionHistory ?: return@withContext null
                val store = sessionVault
                Triple(thread, history, store to blockedPeers)
            } ?: return false
        val (thread, history, storeAndBlocked) = request
        val snapshot =
            vaultWork.run {
                val vault = storeAndBlocked.first
                val hasManualUnread =
                    vault?.transaction {
                        ChatListPrefsStore.getDirectInTransaction(vault, peer).manualUnread
                    } == true
                val hasHeldAlert =
                    vault?.transaction {
                        EtiquetteHoldStore.conversationMetaInTransaction(
                            vault,
                            peer,
                            isGroup = false,
                        ) != null
                    } == true
                if (thread == null && !hasManualUnread && !hasHeldAlert) return@run null
                val updated =
                    history.markRead(
                        peer = peer,
                        expectedLatestCursor =
                            if (thread != null && thread.unread > 0) thread.latest?.cursor
                            else null,
                        expectedUnread = thread?.unread ?: 0,
                    )
                if (updated || hasHeldAlert) {
                    DeferredAlertScheduler.cancelForConversation(
                        appContext,
                        peer,
                        isGroup = false,
                        accountUserId = userID,
                    )
                    readSessionSnapshot(history, storeAndBlocked.first, storeAndBlocked.second)
                } else {
                    null
                }
            } ?: return false
        return withContext(mainDispatcher) {
            if (isSessionClosed || sessionVault !== storeAndBlocked.first) {
                return@withContext false
            }
            clearNotifications()
            applySessionSnapshot(snapshot)
            true
        }
    }

    fun compose(peer: UUID): String =
        composeDraftDebouncer.pendingText(peer) ?: sessionHistory?.composeDraft(peer) ?: ""

    fun saveCompose(text: String, peer: UUID) {
        composeDraftDebouncer.writeSynchronously(peer) {
            sessionHistory?.saveComposeDraft(text, peer)
        }
    }

    internal fun registerDraftErrorListener(peer: UUID, listener: (Exception) -> Unit) {
        draftErrorListeners[peer] = listener
    }

    internal fun unregisterDraftErrorListener(peer: UUID, listener: (Exception) -> Unit) {
        draftErrorListeners.remove(peer, listener)
    }

    internal fun scheduleSaveCompose(text: String, peer: UUID) {
        if (isSessionClosed || sessionHistory == null) return
        composeDraftDebouncer.schedule(peer, text)
    }

    internal fun flushCompose(peer: UUID) {
        if (isSessionClosed || sessionHistory == null) return
        composeDraftDebouncer.flush(peer)
    }

    internal suspend fun sendWithFeaturesAsync(
        text: String,
        peer: UUID,
        features: ChatFeatures,
        preparedTranslation: FullMessageTranslation? = null,
        silent: Boolean = false,
    ): UUID {
        require(features.reaction == null)
        return enqueueOutgoingMessageAsync(
            session = this,
            text = text,
            peer = peer,
            attachments = emptyList(),
            features = features,
            preparedTranslation = preparedTranslation,
            silent = silent,
        )
    }

    fun reportReason(item: ChatItem): String? = savedReportReason(item)

    suspend fun report(item: ChatItem, reason: String) = submitMessageReport(item, reason)

    fun groupReportReason(message: GroupMessage): String? = savedGroupReportReason(message)

    suspend fun reportGroupMessage(peer: UUID, message: GroupMessage, reason: String) =
        submitGroupMessageReport(peer, message, reason)

    suspend fun reportPerson(peer: UUID, reason: String) = submitPersonReport(peer, reason)

    suspend fun react(peer: UUID, target: UUID, sender: UUID, emoji: String?): UUID =
        queuePeerReaction(peer, target, sender, emoji)

    fun quoteTarget(peer: UUID, id: UUID, sender: UUID): ChatItem? =
        sessionHistory?.find(peer, id)?.takeIf {
            (if (it.outgoing) profile?.id else peer) == sender
        }

    fun sendWithFeatures(
        text: String,
        peer: UUID,
        features: ChatFeatures,
        preparedTranslation: FullMessageTranslation? = null,
        silent: Boolean = false,
    ): UUID {
        require(features.reaction == null)
        return enqueueOutgoingMessage(
            text,
            peer,
            emptyList(),
            features = features,
            preparedTranslation = preparedTranslation,
            silent = silent,
        )
    }

    fun send(text: String, peer: UUID) {
        enqueueOutgoingMessage(text, peer, emptyList())
    }

    /**
     * Prepared originals are already private durable ciphertext. Persist their manifests before any
     * network operation; lifecycle sync owns all retries.
     */
    fun sendAttachments(
        text: String,
        peer: UUID,
        attachments: List<AttachmentManifest>,
        onCommitted: () -> Unit = {},
        silent: Boolean = false,
    ): UUID {
        require(attachments.isNotEmpty())
        if (sessionMediaTransport == null) throw ServiceFailure(0, "media_not_enabled")
        return enqueueOutgoingMessage(text, peer, attachments, onCommitted, silent = silent)
    }

    fun sendMediaWithFeatures(
        text: String,
        peer: UUID,
        manifest: AttachmentManifest,
        features: ChatFeatures,
        onCommitted: () -> Unit,
        silent: Boolean = false,
        consumeVoiceDraft: Boolean = manifest.kind == AttachmentKind.VOICE,
    ): UUID {
        require(sessionMediaTransport != null && features.reaction == null)
        return enqueueOutgoingMessage(
            text,
            peer,
            listOf(manifest),
            onCommitted,
            consumeVoiceDraft = consumeVoiceDraft,
            features = features,
            silent = silent,
        )
    }

    fun sendVoiceDraft(
        text: String,
        peer: UUID,
        manifest: AttachmentManifest,
        onCommitted: () -> Unit,
    ): UUID {
        require(manifest.kind == AttachmentKind.VOICE)
        if (sessionMediaTransport == null) throw ServiceFailure(0, "media_not_enabled")
        return enqueueOutgoingMessage(
            text,
            peer,
            listOf(manifest),
            onCommitted,
            consumeVoiceDraft = true,
        )
    }

    suspend fun requirePeerMedia(peer: UUID) = verifyPeerMediaCapability(peer)

    suspend fun openMedia(
        peer: UUID,
        attachment: AttachmentManifest,
        repository: AttachmentRepository,
    ): File = openPeerMedia(peer, attachment, repository)

    suspend fun openGroupMedia(
        groupId: UUID,
        senderId: UUID,
        attachment: AttachmentManifest,
        repository: AttachmentRepository,
    ): File {
        fun valid(): Boolean =
            !isSessionClosed &&
                profile?.id == repository.account &&
                senderId !in blockedPeers &&
                groups?.isActive(groupId) == true
        ensureSessionOpen()
        check(valid())
        val localCiphertext = repository.ciphertext(attachment.original)
        val file =
            if (
                localCiphertext.isFile &&
                    localCiphertext.length() == attachment.original.ciphertextBytes
            ) {
                repository.openLocal(attachment)
            } else {
                val device = eventDevice() ?: throw ServiceFailure(0, "device_not_ready")
                val transport =
                    sessionMediaTransport ?: throw ServiceFailure(0, "media_not_enabled")
                repository.open(attachment, false, transport, device)
            }
        if (!valid()) {
            file.delete()
            throw CancellationException("Group changed")
        }
        return file
    }

    suspend fun requireGroupMedia(groupId: UUID) {
        ensureSessionOpen()
        if (sessionMediaTransport == null) throw ServiceFailure(0, "media_not_enabled")
        if (groups?.isActive(groupId) != true) throw CancellationException("Group changed")
        eventDevice() ?: throw ServiceFailure(0, "device_not_ready")
    }

    suspend fun viewGroupPhoto(
        groupId: UUID,
        senderId: UUID,
        manifest: AttachmentManifest,
        repository: AttachmentRepository,
    ): Bitmap {
        fun currentDevice(): DeviceCredential {
            ensureSessionOpen()
            require(
                profile?.id == repository.account &&
                    senderId !in blockedPeers &&
                    groups?.isActive(groupId) == true
            )
            return eventDevice() ?: throw ServiceFailure(0, "device_not_ready")
        }
        val device = currentDevice()
        val image =
            repository.viewPhoto(
                manifest,
                sessionMediaTransport ?: throw ServiceFailure(0, "media_not_enabled"),
                device,
            )
        check(currentDevice() == device)
        return image
    }

    suspend fun loadGroupPhotoThumbnail(
        groupId: UUID,
        senderId: UUID,
        manifest: AttachmentManifest,
        repository: AttachmentRepository,
    ): Bitmap? {
        if (isSessionClosed || senderId in blockedPeers || groups?.isActive(groupId) != true) {
            return null
        }
        if (profile?.id != repository.account) return null
        val device = eventDevice() ?: return null
        val transport = sessionMediaTransport ?: return null
        val image = repository.fetchPhotoThumbnail(manifest, transport, device)
        if (
            isSessionClosed ||
                senderId in blockedPeers ||
                groups?.isActive(groupId) != true ||
                eventDevice() != device
        ) {
            return null
        }
        return image
    }

    suspend fun viewPhoto(
        peer: UUID,
        manifest: AttachmentManifest,
        repository: AttachmentRepository,
    ): Bitmap = openPeerPhoto(peer, manifest, repository)

    suspend fun loadPhotoThumbnail(
        peer: UUID,
        manifest: AttachmentManifest,
        repository: AttachmentRepository,
    ): Bitmap? = loadPeerPhotoThumbnail(peer, manifest, repository)

    suspend fun synchronize(backgroundPush: Boolean = false) = runSynchronize(backgroundPush)

    suspend fun synchronizeCallCancel(): Boolean = runCallCancelFastPath(this).drained

    internal suspend fun retryOutgoingMessage(peer: UUID, item: ChatItem) {
        if (isSessionClosed || !ready) return
        val activeCore = sessionCore ?: return
        clearPeerNotice(peer)
        pendingRetryAttempts = 0
        pendingRetryJob?.cancel()
        pendingRetryJob = null
        if (item.state in setOf("queued", "pending")) {
            synchronize()
            return
        }
        if (item.state != "failed" || item.features.reaction != null) return
        if (peer in blockedPeers || peer in peersNeedingRecovery) return
        if (item.attachments.isNotEmpty() && sessionMediaTransport == null) {
            setPeerNotice(
                peer,
                ChatSession.explanation(appContext, ServiceFailure(0, "media_not_enabled")),
            )
            return
        }
        val now = effectiveServerNowMs
        val requeued = vaultWork.run {
            activeCore.journal.retryFailedMessage(item.id, peer, now)
        }
        reloadSessionAsync()
        if (requeued != null) {
            synchronize()
        }
    }

    fun requestSynchronize() {
        if (isSessionClosed || !ready || needsReauthentication) return
        if (!storageFaultLatch.canRunSync()) return
        clearRecoverableStorageFault()
        pendingRetryAttempts = 0
        pendingRetryJob?.cancel()
        pendingRetryJob = null
        sessionMediaScope.launch { synchronize() }
    }

    suspend fun registerPush(token: String) = registerDevicePushToken(token)

    internal fun eventDevice(): DeviceCredential? =
        if (ready && !isSessionClosed && !needsReauthentication) sessionCore?.device else null

    internal fun markPeerRecoveryNeeded(peer: UUID) {
        sessionVault?.let { store ->
            store.transaction {
                store.put("peer-recovery-needed", peer.toString(), byteArrayOf(1))
                EtiquetteHoldStore.cancelConversationInTransaction(store, peer, isGroup = false)
                LocalRoutineStore.wipeDirectInTransaction(store, peer)
            }
        }
        DeferredAlertScheduler.cancelForConversation(
            appContext,
            peer,
            isGroup = false,
            accountUserId = userID,
        )
        PushDelivery.clearPeer(appContext, userID, peer)
        peersNeedingRecovery = peersNeedingRecovery + peer
    }

    internal fun noteDeviceRevoked() {
        if (isSessionClosed) return
        DeferredAlertScheduler.cancelAll(appContext)
        PushDelivery.clearPosted(appContext)
        ready = false
        keysProvisionedDevice = null
        nextKeyInventoryCheckMonoMs = 0L
        keyInventoryCheckForced = false
        needsDeviceRecovery = true
        needsReauthentication = false
        notice = appContext.getString(R.string.device_moved_elsewhere_notice)
    }

    /**
     * Verifies a WebSocket HTTP 403 / close 4403 against the authenticated JSON REST API before
     * triggering destructive device recovery (distinguishing real `device_revoked` from captive
     * portals, WAF blocks, and `recent_sign_in_required`).
     */
    internal suspend fun verifyDeviceRevoked(): Boolean {
        if (isSessionClosed) return false
        if (needsDeviceRecovery) return true
        val device = eventDevice() ?: return needsDeviceRecovery
        return try {
            sessionRequest("GET", "/v1/messages/pending", device = device)
            false
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: ServiceFailure) {
            if (failure.code == "device_revoked") {
                noteDeviceRevoked()
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    override fun close() {
        composeDraftDebouncer.close()
        draftErrorListeners.clear()
        runCatching { VoiceCallController.ensureInitialized(appContext).onSessionClosed(this) }
        pendingRetryJob?.cancel()
        pendingRetryJob = null
        pendingRetryAttempts = 0
        storageFaultLatch.reset()
        storageFault = null
        sessionMediaScope.cancel()
        keysProvisionedDevice = null
        nextKeyInventoryCheckMonoMs = 0L
        keyInventoryCheckForced = false
        sessionActivity?.close()
        sessionActivity = null
        newMessageObservers.clear()
        incomingWalkieObservers.clear()
        incomingBannerObservers.clear()
        onPushRegistrationRetired = null
        onDeviceReady = null
        onVaultOpened = null
        onGuestExpired = null
        onGuestCapReached = null
        onGuestClaimRequested = null
        peerNotices = emptyMap()
        sessionTranslations.close()
        immersionQuota.close()
        isSessionClosed = true
        ready = false
        needsProfile = false
        syncAgain = false
        syncDone?.cancel()
        syncDone = null
        historyDone?.cancel()
        historyDone = null
        groups?.close()
        groups = null
        ServerClock.shared.reset()
        feedback = null
        holdEducation = null
        visitedConversation = false
        visitedConversationForTrend = false
        voiceDrafts?.close()
        voiceDrafts = null
        profile?.id?.let { accountId ->
            AttachmentRepository.unregisterProtectedBlobsProvider(accountId)
            runCatching { AttachmentRepository(appContext, accountId).cleanupVerifiedTempFiles() }
        }
        sessionVault?.close()
        sessionVault = null
        sessionCore = null
        sessionHistory = null
        profile = null
        threads = emptyList()
        contacts = emptyMap()
        nameLookupAfterMs.clear()
        contactFetchedAtMs.clear()
        blockedPeers = emptySet()
        pendingRequestPeers = emptySet()
        acceptedPeers = emptySet()
        peersNeedingRecovery = emptySet()
        peerRoutineHints = emptyMap()
        peerTimezoneHints = emptyMap()
        pendingQuietWindowResync = false
    }

    internal fun ensureSessionOpen() {
        if (isSessionClosed) throw CancellationException("Chat session closed")
    }

    internal suspend fun sessionRequest(
        method: String,
        path: String,
        body: JSONObject? = null,
        device: DeviceCredential? = null,
        query: Map<String, String> = emptyMap(),
    ): JSONObject = performSessionRequest(method, path, body, device, query)

    companion object {
        internal const val PUSH_VERIFY_THROTTLE_MS = 30_000L

        fun explanation(context: Context, error: Exception): String =
            explainChatFailure(context, error)
    }
}
