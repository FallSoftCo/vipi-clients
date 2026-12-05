package co.fallsoft.vipi.chat

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.LaunchFeedback
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeviceRecovery
import co.fallsoft.vipi.auth.FriendInvitationLink
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.RetiredPeerMessage
import co.fallsoft.vipi.crypto.SecurityNumber
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.debug.MessageAudioQualification
import co.fallsoft.vipi.groups.GroupIncoming
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsCrypto
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ConversationTranslations
import co.fallsoft.vipi.immersion.HoldEducation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.MediaActionFailure
import co.fallsoft.vipi.media.PhotoTooLarge
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.speech.PrivateSpeechCache
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.CiphertextTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.GroupInboxProtocol
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.Closeable
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.json.JSONObject

internal data class ChatProfile(val id: UUID, val username: String, val displayName: String) {
    fun json() =
        JSONObject().put("id", id).put("username", username).put("display_name", displayName)

    companion object {
        fun parse(value: JSONObject) =
            ChatProfile(
                UUID.fromString(value.getString("id")),
                value.getString("username"),
                value.getString("display_name"),
            )
    }
}

/** A displayed @ prefix is accepted for lookup only; the stored username stays canonical. */
internal fun normalizeLookupUsername(input: String): String {
    val normalized = input.trim().lowercase().removePrefix("@")
    if (!normalized.matches(Regex("[a-z][a-z0-9_]{2,23}")))
        throw ServiceFailure(0, "invalid_username")
    return normalized
}

/**
 * Main-thread coordinator; transport events, lifecycle and explicit refresh share one
 * synchronization. Durable journal commits always precede receipts.
 */
internal class ChatSession(
    private val context: Context,
    private val api: ChatTransport,
    val userID: String,
    private val mediaTransport: CiphertextTransport? = (api as? ServiceClient)?.media,
) : Closeable {
    constructor(
        context: Context,
        authentication: Authentication,
        userID: String,
    ) : this(context, ServiceClient(authentication, userID), userID)

    private val records = PrivateRecords(context)
    private var vault: MessageVault? = null
    val streakVault
        get() = vault

    private val mediaScope =
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate
        )
    private var registeredMediaDevice: UUID? = null
    private var registeringMedia = false
    private var keysProvisionedDevice: UUID? = null

    fun avatar(peer: UUID): ProfileAvatar? = vault?.let { it.transaction { it.avatar(peer) } }

    fun setOwnAvatar(jpeg: ByteArray?) {
        val store = requireNotNull(vault)
        store.transaction {
            val previous = store.avatar(store.account)?.revision ?: 0
            store.storeAvatar(
                store.account,
                ProfileAvatar(maxOf(previous + 1, System.currentTimeMillis()), jpeg),
            )
        }
        revision++
    }

    private var chatFeatureDevice: UUID? = null
    private var nextChatFeatureRefresh = 0L

    private fun refreshChatFeatures() {
        val device = eventDevice() ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (chatFeatureDevice == device.id && now < nextChatFeatureRefresh) return
        chatFeatureDevice = device.id
        nextChatFeatureRefresh = now + 5 * 60_000L
        mediaScope.launch {
            try {
                val result =
                    request(
                        "PUT",
                        "/v1/devices/chat-features",
                        JSONObject().put("version", 1),
                        device,
                    )
                if (result.optInt("version") == 1 && eventDevice() == device)
                    nextChatFeatureRefresh =
                        android.os.SystemClock.elapsedRealtime() + 3L * 24 * 60 * 60_000
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                /* Retry on a later ordinary sync; text remains available on legacy servers. */
            }
        }
    }

    private fun registerMedia() {
        val device = eventDevice() ?: return
        if (mediaTransport == null || registeringMedia || registeredMediaDevice == device.id) return
        registeringMedia = true
        mediaScope.launch {
            try {
                val result =
                    request("PUT", "/v1/media/capability", JSONObject().put("version", 1), device)
                if (result.optInt("version") == 1 && eventDevice() == device)
                    registeredMediaDevice = device.id
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                /* Older services support text. Retry on the next session start. */
            } finally {
                registeringMedia = false
            }
        }
    }

    suspend fun requirePeerMedia(peer: UUID) {
        val device = eventDevice() ?: throw ServiceFailure(0, "device_not_ready")
        val store = requireNotNull(vault)
        val known = store.transaction {
            store.get("peer-device", peer.toString())?.toString(Charsets.UTF_8)
        }
        val result =
            try {
                request("GET", "/v1/media/capability/$peer", device = device)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: java.io.IOException) {
                if (failure is ServiceFailure && failure.status == 404) {
                    store.transaction { store.remove("peer-media-device", peer.toString()) }
                    throw ServiceFailure(0, "media_peer_unavailable")
                }
                // Only a previously observed capability for this exact Signal device can qualify an
                // offline draft.
                val transient = failure !is ServiceFailure || failure.status >= 500
                val cached = store.transaction {
                    store.get("peer-media-device", peer.toString())?.toString(Charsets.UTF_8)
                }
                if (
                    transient &&
                        known != null &&
                        known == cached &&
                        eventDevice() == device &&
                        peer !in peersNeedingRecovery &&
                        peer !in blockedPeers
                )
                    return
                throw failure
            }
        check(
            device == eventDevice() &&
                !closed &&
                peer !in blockedPeers &&
                peer !in peersNeedingRecovery
        )
        if (result.optInt("version") != 1 || result.isNull("device_id")) {
            store.transaction { store.remove("peer-media-device", peer.toString()) }
            throw ServiceFailure(0, "media_peer_unavailable")
        }
        val target = UUID.fromString(result.getString("device_id"))
        if (known != null && known != target.toString()) throw PeerIdentityChanged(peer)
        store.transaction {
            store.put("peer-media-device", peer.toString(), target.toString().toByteArray())
        }
    }

    suspend fun openMedia(
        peer: UUID,
        attachment: AttachmentManifest,
        repository: AttachmentRepository,
    ): java.io.File {
        val device = eventDevice() ?: throw ServiceFailure(0, "device_not_ready")
        fun valid() =
            profile?.id == repository.account &&
                device == eventDevice() &&
                peer !in blockedPeers &&
                peer !in peersNeedingRecovery
        check(valid())
        val file = repository.open(attachment, false, requireNotNull(mediaTransport), device)
        if (!valid()) {
            file.delete()
            throw CancellationException("Chat changed")
        }
        return file
    }

    var voiceDrafts: VoiceDrafts? = null
        private set

    var holdEducation: HoldEducation? = null
        private set

    var feedback: LaunchFeedback? = null
        private set

    var visitedConversation = false

    fun takeFeedbackReturn(): Boolean = visitedConversation.also { visitedConversation = false }

    private var checkedSurveySession: String? = null

    suspend fun fundingSurveyAvailable(session: String): Boolean {
        if (checkedSurveySession == session) return false
        checkedSurveySession = session
        return try {
            eventDevice()?.let {
                request("GET", LaunchFeedback.PATH, device = it).get("available") == true
            } ?: false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }

    suspend fun retryFundingChoice() {
        val ledger = feedback ?: return
        val choice = ledger.pending() ?: return
        val device = eventDevice() ?: return
        try {
            request("PUT", LaunchFeedback.PATH, JSONObject().put("choice", choice), device)
            ledger.submitted(choice)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            /* The encrypted pending answer survives offline and process death. */
        }
    }

    private var core: MessagingCore? = null
    private var history: ConversationHistory? = null
    private var activity: ChatActivityEvents? = null

    fun isPeerTyping(peer: UUID) = activity?.isTyping(peer) == true

    fun composerActivity(peer: UUID, active: Boolean) {
        activity?.composer(peer, active)
    }

    fun visibleMessages(peer: UUID, incoming: List<UUID>, outgoing: List<UUID>) {
        activity?.visible(peer, incoming, outgoing)
    }

    internal fun peerTypingEvent(peer: UUID, active: Boolean) {
        activity?.remoteTyping(peer, active)
    }

    internal fun receiptEvent(peer: UUID) {
        activity?.receiptsChanged(peer)
    }

    internal fun eventConnected() {
        activity?.reconnected()
    }

    private val conversationTranslations =
        ConversationTranslations(
            context,
            vault = { vault },
            isClosed = { closed },
            conversations = ::conversationRefs,
            savedMessages = ::savedMessages,
        )
    val translations
        get() = conversationTranslations.current

    private val newMessageObservers = mutableMapOf<Any, Pair<UUID, (String, String) -> Unit>>()

    internal fun observeNewMessages(owner: Any, peer: UUID, action: (String, String) -> Unit) {
        newMessageObservers[owner] = peer to action
        MessageAudioQualification.emit(
            "observer_attached",
            fields = arrayOf("observers" to newMessageObservers.size),
        )
    }

    internal fun removeNewMessageObserver(owner: Any) {
        newMessageObservers.remove(owner)
        MessageAudioQualification.emit(
            "observer_detached",
            fields = arrayOf("observers" to newMessageObservers.size),
        )
    }

    private fun newMessage(peer: UUID, id: String, text: String) {
        val matches = newMessageObservers.values.toList().filter { it.first == peer }
        MessageAudioQualification.emit("durable_message", id, "observer_matches" to matches.size)
        matches.forEach {
            runCatching { it.second(id, text) }
                .onFailure {
                    MessageAudioQualification.emit(
                        "observer_failure",
                        id,
                        "failure" to it.javaClass.name,
                    )
                }
        }
    }

    var notificationPreviews by mutableStateOf(false)
        private set

    fun changeNotificationPreviews(enabled: Boolean) {
        val store = vault ?: return
        store.transaction {
            if (enabled)
                store.put(
                    "local",
                    "notification-previews",
                    UUID.randomUUID().toString().toByteArray(),
                )
            else store.remove("local", "notification-previews")
        }
        notificationPreviews = enabled
        if (!enabled) PushDelivery.clearPosted(context)
    }

    data class NotificationDelivery(
        val id: String,
        val pending: Boolean,
        val preview: String?,
        internal val originalForImmersion: String? = null,
    )

    fun notificationDelivery(
        peer: UUID,
        protectedStorageAvailable: Boolean,
    ): NotificationDelivery? {
        if (
            !ready ||
                closed ||
                needsReauthentication ||
                needsDeviceRecovery ||
                peer in blockedPeers ||
                peer in peersNeedingRecovery
        )
            return null
        val store = vault ?: return null
        val delivery =
            store.transaction {
                val thread = store.get("thread", peer.toString()) ?: return@transaction null
                val summary = JSONObject(thread.toString(Charsets.UTF_8))
                // Old receipts predate dismissal tracking. Wait for a genuine new
                // arrival instead of reconstructing an alert on upgrade.
                if (
                    summary.optInt("unread") <= 0 ||
                        !summary.optBoolean("notificationDeliveryTracked")
                )
                    return@transaction null
                val id =
                    summary.optString("notificationMessage").takeIf { it.isNotEmpty() }
                        ?: return@transaction null
                val pending =
                    store.get("posted-notification", peer.toString())?.toString(Charsets.UTF_8) !=
                        id
                if (!protectedStorageAvailable)
                    return@transaction NotificationDelivery(id, pending, null)
                val message =
                    store.get("incoming", id)?.let(StoredChat::parse) ?: return@transaction null
                if (
                    message.seen ||
                        message.state != "delivered" ||
                        message.envelope.sender != peer ||
                        message.envelope.recipient != store.account ||
                        message.envelope.id.toString() != id
                )
                    return@transaction null
                val consent = store.get("local", "notification-previews")?.toString(Charsets.UTF_8)
                val preview =
                    if (
                        notificationPreviews &&
                            consent != null &&
                            consent == summary.optString("notificationConsent")
                    )
                        PushDelivery.previewLine(message.text)
                    else null
                NotificationDelivery(
                    id,
                    pending,
                    preview,
                    message.text.takeIf { preview != null && it.length <= 512 },
                )
            } ?: return null
        val original = delivery.originalForImmersion ?: return delivery
        val face = translationFor(ConversationRef.Direct(peer))?.state(delivery.id, original)?.value
        val practice = face?.let { PushDelivery.previewLine(it.practiceReading ?: it.practiceText) }
        return if (practice == null) delivery else delivery.copy(preview = practice)
    }

    fun notificationPosted(deliveries: Map<UUID, String>) {
        history?.notificationPosted(deliveries)
    }

    var groups by mutableStateOf<GroupsSession?>(null)
        private set

    var profile by mutableStateOf<ChatProfile?>(null)
        private set

    var needsProfile by mutableStateOf(false)
        private set

    var busy by mutableStateOf(false)
        private set

    var syncing by mutableStateOf(false)
        private set

    var ready by mutableStateOf(false)
        private set

    var threads by mutableStateOf<List<ChatThread>>(emptyList())
        private set

    var contacts by mutableStateOf<Map<UUID, ChatProfile>>(emptyMap())
        private set

    var blockedPeers by mutableStateOf<Set<UUID>>(emptySet())
        private set

    var peersNeedingRecovery by mutableStateOf<Set<UUID>>(emptySet())
        private set

    var revision by mutableStateOf(0)
        private set

    var notice by mutableStateOf<String?>(null)
    var lastProfileErrorCode by mutableStateOf<String?>(null)
        private set

    var needsReauthentication by mutableStateOf(false)
        private set

    var needsDeviceRecovery by mutableStateOf(false)
        private set

    var recoveryNeedsSignIn by mutableStateOf(false)
        private set

    private var syncAgain = false
    var lastSyncComplete = false
        private set

    private var syncDone: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    @Volatile private var closed = false
    private var historyBusy = false
    private var historyDone: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    private var importedNames = emptyMap<UUID, String>()
    private val blockVersions = mutableMapOf<UUID, Int>()
    private val changingBlocks = mutableSetOf<UUID>()
    private val cacheKey
        get() =
            "profile-" +
                MessageDigest.getInstance("SHA-256")
                    .digest(userID.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }

    init {
        records.read(cacheKey)?.let { open(ChatProfile.parse(it)) }
    }

    private fun open(value: ChatProfile) {
        ensureOpen()
        check(profile == null || profile!!.id == value.id) { "Account changed" }
        if (vault == null) {
            val store = MessageVault(context, value.id)
            vault = store
            voiceDrafts = VoiceDrafts(store, AttachmentRepository(context, value.id))
            feedback = LaunchFeedback(store)
            holdEducation = HoldEducation(store)
            core = MessagingCore(store)
            history = ConversationHistory(store)
            groups = groupSession(value.id, store, requireNotNull(core))
            notificationPreviews = store.transaction {
                store.get("local", "notification-previews") != null
            }
            conversationTranslations.restoreOverrides(store)
            activity =
                ChatActivityEvents(
                    store,
                    requireNotNull(core).journal,
                    { peer ->
                        ready &&
                            !closed &&
                            !needsReauthentication &&
                            peer !in blockedPeers &&
                            peer !in peersNeedingRecovery
                    },
                    { peer, action, value ->
                        if (action == "receipts") {
                            val seenArray = value.optJSONArray("seen")
                            if (seenArray != null && seenArray.length() > 0) {
                                val seenIds =
                                    (0 until seenArray.length()).map {
                                        UUID.fromString(seenArray.getString(it))
                                    }
                                try {
                                    val activeCore = core
                                    if (activeCore != null) {
                                        ensureSenderCertificate(activeCore)
                                        activeCore
                                            .queueSealedReceipt(
                                                seenIds,
                                                "read",
                                                peer,
                                                System.currentTimeMillis(),
                                            )
                                            ?.let {
                                                request(
                                                    "POST",
                                                    "/v1/messages",
                                                    it.sendJSON(),
                                                    activeCore.device,
                                                )
                                            }
                                    }
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (_: Exception) {}
                            }
                        }
                        request(
                            "POST",
                            "/v1/conversations/$peer/$action",
                            value,
                            requireNotNull(core).device,
                        )
                    },
                    ::reload,
                )
            ready = store.transaction {
                store.get("local", "registered-device")?.toString(Charsets.UTF_8) ==
                    core!!.device.id.toString()
            }
            contacts = store.transaction {
                store.ids("contact").associate { key ->
                    val contact =
                        ChatProfile.parse(
                            JSONObject(
                                requireNotNull(store.get("contact", key)).toString(Charsets.UTF_8)
                            )
                        )
                    contact.id to contact
                }
            }
            blockedPeers = store.transaction { store.ids("blocked").map(UUID::fromString).toSet() }
            peersNeedingRecovery = store.transaction {
                store.ids("peer-recovery-needed").map(UUID::fromString).toSet()
            }
        }
        profile = value
        needsProfile = false
        records.write(cacheKey, value.json())
        reload()
        conversationTranslations.refresh()
    }

    private var groupProtocolChecked = false

    private fun applyServerProfile(response: JSONObject) {
        val account = ChatProfile.parse(response)
        open(account)
        groupProtocolChecked = true
        // A cached contact/profile or a lenient JSON string conversion cannot negotiate the wire
        // protocol.
        val protocol = response.opt("group_protocol_version")
        requireNotNull(groups).remoteAvailable = protocol == 1 || protocol == 1L
    }

    private fun groupSession(
        account: UUID,
        store: MessageVault,
        currentCore: MessagingCore,
    ): GroupsSession {
        val local = GroupsStore(store)
        val transport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    check(groups?.remoteAvailable == true)
                    return this@ChatSession.request(method, path, body, device, query)
                }
            }
        return GroupsSession(
            account,
            GroupsAPI(transport, currentCore.device),
            local,
            GroupsCrypto(store, currentCore, local),
            preparePeer = { peer ->
                ensureOpen()
                check(ready && peer !in blockedPeers && peer !in peersNeedingRecovery)
                establish(peer)
                ensureSenderCertificate(currentCore)
            },
            needsIdentityReview = { it in peersNeedingRecovery },
            committed = { message ->
                translateDurable(ConversationRef.Group(message.group), message.renderID)
            },
        )
    }

    internal suspend fun checkInboxProtocol() {
        if (groupProtocolChecked || !ready || closed) return
        try {
            applyServerProfile(request("GET", "/v1/me"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: java.io.IOException) {
            if (needsReauthentication || needsDeviceRecovery) throw error
            // An unavailable capability read still permits a direct-only inbox fetch.
        }
    }

    private fun reload() {
        threads = history?.threads() ?: emptyList()
        importedNames =
            vault?.let { store ->
                store.transaction {
                    store
                        .ids("imported-peer")
                        .mapNotNull { id ->
                            val row =
                                JSONObject(
                                    requireNotNull(store.get("imported-peer", id))
                                        .toString(Charsets.UTF_8)
                                )
                            if (row.isNull("display_name")) null
                            else UUID.fromString(id) to row.getString("display_name")
                        }
                        .toMap()
                }
            } ?: emptyMap()
        revision++
    }

    private suspend fun <T> historyOperation(block: (HistoryBackupStore, () -> Unit) -> T): T =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
            ensureOpen()
            check(!historyBusy && !busy) {
                "Please wait for message delivery to finish and try again"
            }
            val store = requireNotNull(vault)
            historyBusy = true
            historyDone = kotlinx.coroutines.CompletableDeferred()
            val job = currentCoroutineContext()[kotlinx.coroutines.Job]
            try {
                // Returning from the system file picker also resumes foreground inbox sync.
                // Reserve this operation, then await that sync before opening the history.
                syncDone?.await()
                ensureOpen()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    block(HistoryBackupStore(store)) {
                        job?.ensureActive()
                        check(!closed)
                    }
                }
            } finally {
                historyBusy = false
                historyDone?.complete(Unit)
                historyDone = null
                if (!closed) reload()
            }
        }

    suspend fun exportHistory(file: java.io.File, password: String) =
        historyOperation { store, check ->
            store.export(file, password, check)
        }

    suspend fun inspectHistory(file: java.io.File, password: String) =
        historyOperation { store, check ->
            store.validate(file, password, check)
        }

    suspend fun importHistory(
        file: java.io.File,
        password: String,
        confirmed: HistoryBackupCodec.Inspection,
    ) = historyOperation { store, check ->
        store.merge(file, password, confirmed, check)
    }
        .also {
            conversationTranslations.historyImported()
        }

    suspend fun start() {
        if (busy || closed) return
        busy = true
        notice = null
        recoveryNeedsSignIn = false
        try {
            val currentProfile = request("GET", "/v1/me")
            needsReauthentication = false
            applyServerProfile(currentProfile)
            provision()
        } catch (error: CancellationException) {
            throw error
        } catch (error: ServiceFailure) {
            if (error.code == "profile_required") needsProfile = true
            else notice = explanation(context, error)
        } catch (error: Exception) {
            notice = explanation(context, error)
        } finally {
            busy = false
        }
        if (ready) synchronize()
    }

    internal fun clearProfileNotice() {
        notice = null
        lastProfileErrorCode = null
    }

    suspend fun createProfile(username: String, name: String) {
        if (busy || closed) return
        busy = true
        notice = null
        lastProfileErrorCode = null
        var profileSaved = false
        try {
            applyServerProfile(
                request(
                    "PUT",
                    "/v1/me",
                    JSONObject()
                        .put("username", username.trim().lowercase())
                        .put("display_name", name),
                )
            )
            profileSaved = true
            provision()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val normalizedFailure =
                if (!profileSaved && error is ServiceFailure) {
                    when {
                        error.code == "username_taken" ||
                            (error.status == 409 && error.code == "service_unavailable") ->
                            ServiceFailure(error.status, "username_unavailable")
                        error.status == 422 && error.code == "service_unavailable" ->
                            ServiceFailure(error.status, "invalid_username")
                        else -> error
                    }
                } else error
            lastProfileErrorCode = (normalizedFailure as? ServiceFailure)?.code
            notice = explanation(context, normalizedFailure)
        } finally {
            busy = false
        }
        if (ready) synchronize()
    }

    private suspend fun provision() {
        val core = core ?: return
        val vault = vault ?: return
        if (!ready) {
            val result =
                request(
                    "POST",
                    "/v1/devices",
                    JSONObject().put("device_id", core.device.id).put("secret", core.device.secret),
                )
            check(
                result.getBoolean("active") &&
                    UUID.fromString(result.getString("id")) == core.device.id
            )
            vault.transaction {
                vault.put(
                    "local",
                    "registered-device",
                    core.device.id.toString().toByteArray(Charsets.UTF_8),
                )
            }
            ready = true
        }
        registerMedia()
        refreshChatFeatures()
        val inventory = request("GET", "/v1/keys", device = core.device)
        val hasPending = vault.transaction { vault.get("key-directory", "pending") != null }
        if (hasPending || inventory.getInt("remaining") < 10) {
            val publication = core.keys.publication(System.currentTimeMillis())
            val result = request("PUT", "/v1/keys", publication, core.device)
            core.keys.published(result.getInt("revision"))
        }
        if (this.core === core && ready) keysProvisionedDevice = core.device.id
    }

    private suspend fun ensureKeysProvisioned() {
        if (!ready || closed) return
        val active = core ?: return
        if (keysProvisionedDevice != active.device.id) provision()
    }

    suspend fun confirmDeviceReplacement() {
        // Run on session-lived mediaScope so removing DeviceRecoveryCard from composition when
        // needsDeviceRecovery clears never cancels prekey publication mid-flight.
        mediaScope.launch { performDeviceReplacement() }.join()
    }

    private suspend fun performDeviceReplacement() {
        if (closed || busy || !needsDeviceRecovery) return
        busy = true
        ready = false
        keysProvisionedDevice = null
        notice = null
        recoveryNeedsSignIn = false
        try {
            syncDone?.await()
            while (historyBusy) {
                historyDone?.await()
                ensureOpen()
            }
            val old = requireNotNull(core)
            val store = requireNotNull(vault)
            PrivateSpeechCache.erase(context)
            val next = DeviceRecovery.candidate(store, old.device)
            val result =
                request(
                    "POST",
                    "/v1/devices",
                    JSONObject()
                        .put("device_id", next.id)
                        .put("secret", next.secret)
                        .put("replace_active", true),
                )
            check(result.getBoolean("active") && UUID.fromString(result.getString("id")) == next.id)
            DeviceRecovery.commit(store, old.device, next)
            groups?.close()
            groups = null
            groupProtocolChecked = false
            feedback = LaunchFeedback(store)
            holdEducation = HoldEducation(store)
            core = MessagingCore(store)
            groups = groupSession(store.account, store, requireNotNull(core))
            ready = true
            needsDeviceRecovery = false
            checkInboxProtocol()
            provision()
            reload()
            notice = context.getString(R.string.device_recovery_connected_notice)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (
                error is Authentication.SignInRequired ||
                    error is ServiceFailure &&
                        error.code in setOf("recent_sign_in_required", "sign_in_required")
            )
                recoveryNeedsSignIn = true
            if (error is ServiceFailure && error.code == "device_revoked") {
                // The pending candidate was displaced after an uncertain earlier success.
                // A further takeover needs another explicit user confirmation with a new candidate.
                vault?.transaction { vault?.remove("local", "replacement-device") }
            }
            notice = explanation(context, error)
        } finally {
            busy = false
        }
        if (ready) synchronize()
    }

    suspend fun find(input: String): ChatProfile {
        val core = core
        val vault = vault
        if (!ready || core == null || vault == null) throw ServiceFailure(0, "device_not_ready")
        val username = normalizeLookupUsername(input)
        val value = ChatProfile.parse(request("GET", "/v1/people/$username", device = core.device))
        if (value.id == profile?.id) throw ServiceFailure(0, "own_username")
        vault.transaction {
            vault.put(
                "contact",
                value.id.toString(),
                value.json().toString().toByteArray(Charsets.UTF_8),
            )
        }
        contacts = contacts + (value.id to value)
        return value
    }

    suspend fun mintInvitation(): String {
        check(ready && !needsReauthentication && profile != null)
        val url =
            try {
                request("POST", "/v1/invitations").getString("url")
            } catch (failure: ServiceFailure) {
                val unavailable =
                    (failure.status == 404 && failure.code == "invitation_endpoint_missing") ||
                        (failure.status == 503 && failure.code == "invitations_unavailable")
                if (!unavailable) throw failure
                val username = requireNotNull(profile).username
                val legacy = "https://api.mambovipi.app/invite/$username"
                require(FriendInvitationLink.username(legacy) == username)
                return legacy
            }
        require(FriendInvitationLink.token(url) != null)
        return url
    }

    suspend fun activateInvitation(token: String, ownerSecret: String) {
        check(ready && profile != null && !needsReauthentication)
        check(
            request(
                    "POST",
                    "/v1/invitations/activate",
                    JSONObject().put("token", token).put("owner_secret", ownerSecret),
                )
                .getBoolean("activated")
        )
    }

    suspend fun claimInvitation(token: String): ChatProfile? {
        check(eventDevice() != null)
        try {
            val response =
                request("POST", "/v1/invitations/claim", JSONObject().put("token", token))
            return if (response.optString("status") == "awaiting_inviter") null
            else ChatProfile.parse(response.getJSONObject("inviter"))
        } catch (failure: ServiceFailure) {
            if (failure.status == 401) needsReauthentication = true
            throw failure
        }
    }

    fun saveInvitedFriend(friend: ChatProfile) {
        val store = requireNotNull(vault)
        check(ready && !closed && !needsReauthentication && store.account == profile?.id)
        if (friend.id == store.account || friend.id in blockedPeers)
            throw ServiceFailure(404, "invite_unavailable")
        val id = friend.id.toString()
        store.transaction {
            store.put("contact", id, friend.json().toString().toByteArray(Charsets.UTF_8))
            if (store.get("thread", id) == null) store.put("invited-thread", id, byteArrayOf(1))
        }
        contacts = contacts + (friend.id to friend)
        reload()
    }

    fun savedFriends(): List<SavedFriend> {
        val own = profile?.id ?: return emptyList()
        val recents = threads.map { it.peer }
        val ids =
            recents +
                contacts.values
                    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
                    .map { it.id }
        return ids.distinct()
            .filter { it != own && it !in blockedPeers }
            .map { id ->
                val known = contacts[id]
                SavedFriend(
                    id,
                    known?.displayName?.ifBlank { known.username } ?: name(id),
                    known?.username,
                )
            }
    }

    fun name(peer: UUID) =
        contacts[peer]?.displayName
            ?: importedNames[peer]
            ?: context.getString(R.string.nav_new_chat)

    suspend fun refreshBlock(peer: UUID) {
        val core = core ?: throw ServiceFailure(0, "device_not_ready")
        if (peer in changingBlocks) return
        val version = blockVersions[peer] ?: 0
        val blocked = request("GET", "/v1/blocks/$peer", device = core.device).getBoolean("blocked")
        if (version == (blockVersions[peer] ?: 0) && peer !in changingBlocks)
            recordBlock(blocked, peer)
    }

    suspend fun setBlocked(blocked: Boolean, peer: UUID) {
        val core = core
        if (!ready || core == null) throw ServiceFailure(0, "device_not_ready")
        if (!changingBlocks.add(peer)) throw ServiceFailure(0, "block_in_progress")
        blockVersions[peer] = (blockVersions[peer] ?: 0) + 1
        try {
            val value =
                request(
                    "PUT",
                    "/v1/blocks/$peer",
                    JSONObject().put("blocked", blocked),
                    core.device,
                )
            check(value.getBoolean("blocked") == blocked)
            recordBlock(blocked, peer)
        } finally {
            changingBlocks.remove(peer)
        }
    }

    private fun recordBlock(blocked: Boolean, peer: UUID) {
        val core = core ?: return
        core.journal.setBlocked(blocked, peer)
        if (blocked) PushDelivery.clearPeer(context, userID, peer)
        blockedPeers = if (blocked) blockedPeers + peer else blockedPeers - peer
        reload()
    }

    internal fun targetLanguage(ref: ConversationRef) = conversationTranslations.targetLanguage(ref)

    internal fun usesDefaultLanguage(ref: ConversationRef) =
        conversationTranslations.usesDefaultLanguage(ref)

    internal fun defaultTargetLanguage() = conversationTranslations.defaultTargetLanguage()

    internal fun setConversationLanguage(ref: ConversationRef, target: String) =
        conversationTranslations.setConversationLanguage(ref, target)

    internal fun useDefaultConversationLanguage(ref: ConversationRef) =
        conversationTranslations.useDefaultConversationLanguage(ref)

    internal fun translationFor(ref: ConversationRef) = conversationTranslations.translationFor(ref)

    internal fun activateConversation(ref: ConversationRef) =
        conversationTranslations.activateConversation(ref)

    internal fun configureTranslations(
        source: String,
        target: String,
        factory: (() -> LanguageTranslation)? = null,
        mode: ImmersionMode = conversationTranslations.mode,
    ) = conversationTranslations.configure(source, target, factory, mode)

    internal fun messageOriginal(id: String): String? {
        if (closed) return null
        val store = vault ?: return null
        if (id.startsWith("group:")) {
            val parts = id.split(':')
            if (parts.size != 3) return null
            return runCatching {
                groups?.messageOriginal(UUID.fromString(parts[1]), UUID.fromString(parts[2]))
            }
                .getOrNull()
        }
        return store.transaction {
            store.get("incoming", id)?.let {
                StoredChat.parse(it).takeIf { value -> value.features.reaction == null }?.text
            }
                ?: store.get("outgoing", id)?.let {
                    StoredChat.parse(it).takeIf { value -> value.features.reaction == null }?.text
                }
                ?: store.get("draft", id)?.let {
                    DraftChat.parse(it).takeIf { value -> value.features.reaction == null }?.text
                }
        }
    }

    private fun translateDurable(ref: ConversationRef, id: String) {
        val owner = java.lang.ref.WeakReference(this)
        translationFor(ref)?.enqueueStored(id) { owner.get()?.messageOriginal(id) }
    }

    fun messages(peer: UUID, before: String? = null) =
        history?.messages(peer, before) ?: emptyList()

    private fun conversationRefs(): List<ConversationRef> =
        threads.map { ConversationRef.Direct(it.peer) } +
            groups?.groups.orEmpty().map { ConversationRef.Group(it.id) }

    private fun savedMessages(
        refs: List<ConversationRef>
    ): Sequence<ConversationTranslation.SavedMessage> = sequence {
        val index = history ?: return@sequence
        val direct = refs.filterIsInstance<ConversationRef.Direct>().map { it.peer }
        // Newest page of each selected thread first; only 16 decrypted records
        // are retained per page, and only one old model call runs at a time.
        val cursors = direct.associateWith { null as String? }.toMutableMap()
        while (cursors.isNotEmpty()) {
            for (peer in direct) {
                if (peer !in cursors) continue
                val page = index.messages(peer, cursors[peer], limit = 16)
                if (page.size < 16) cursors.remove(peer) else cursors[peer] = page.last().cursor
                for (message in page) yield(
                    ConversationTranslation.SavedMessage(message.id.toString(), message.text)
                )
            }
        }
        refs.filterIsInstance<ConversationRef.Group>().forEach { ref ->
            groups?.messages(ref.groupID).orEmpty().forEach { message ->
                yield(ConversationTranslation.SavedMessage(message.renderID, message.text))
            }
        }
    }

    fun securityNumber(peer: UUID): SecurityNumber? =
        (core ?: throw ServiceFailure(0, "device_not_ready")).securityNumber(peer)

    fun setIdentityVerified(verified: Boolean, peer: UUID, compared: SecurityNumber) {
        (core ?: throw ServiceFailure(0, "device_not_ready")).setIdentityVerified(
            verified,
            peer,
            compared,
        )
        revision++
    }

    suspend fun previewPeerRecovery(peer: UUID): SignalKeys.RecoveryPreview {
        val core = core ?: throw ServiceFailure(0, "device_not_ready")
        val store = requireNotNull(vault)
        check(ready && peer !in blockedPeers)
        while (historyBusy) {
            historyDone?.await()
            ensureOpen()
        }
        val id = store.transaction {
            store.get("pending-recovery", peer.toString())?.let {
                UUID.fromString(it.toString(Charsets.UTF_8))
            }
                ?: UUID.randomUUID().also {
                    store.put("pending-recovery", peer.toString(), it.toString().toByteArray())
                }
        }
        try {
            val response =
                request(
                    "POST",
                    "/v1/people/$peer/keys",
                    JSONObject().put("request_id", id),
                    core.device,
                )
            return core.keys.previewRecovery(peer, id, response)
        } catch (error: ServiceFailure) {
            if (error.status == 410 || error.code == "recipient_identity_changed")
                store.transaction { store.remove("pending-recovery", peer.toString()) }
            throw error
        }
    }

    suspend fun confirmPeerRecovery(compared: SignalKeys.RecoveryPreview) {
        val core = core ?: throw ServiceFailure(0, "device_not_ready")
        check(ready && compared.peer !in blockedPeers)
        // Same claim replay checks that this is still the active directory device.
        val response =
            request(
                "POST",
                "/v1/people/${compared.peer}/keys",
                JSONObject().put("request_id", compared.requestID),
                core.device,
            )
        while (historyBusy) {
            historyDone?.await()
            ensureOpen()
        }
        require(
            vault!!.transaction {
                vault!!.get("pending-recovery", compared.peer.toString())?.toString(Charsets.UTF_8)
            } == compared.requestID.toString()
        )
        core.keys.confirmRecovery(compared, response)
        peersNeedingRecovery = peersNeedingRecovery - compared.peer
        notice = context.getString(R.string.security_encryption_updated_notice)
        reload()
        synchronize()
    }

    fun markRead(peer: UUID) {
        if (threads.any { it.peer == peer && it.unread > 0 }) {
            history?.markRead(peer)
            PushDelivery.clearPeer(context, userID, peer)
            reload()
        }
    }

    fun compose(peer: UUID) = history?.composeDraft(peer) ?: ""

    fun saveCompose(text: String, peer: UUID) {
        history?.saveComposeDraft(text, peer)
    }

    fun reportReason(item: ChatItem): String? = vault?.transaction {
        vault!!.get("human-report", item.id.toString())?.let {
            JSONObject(it.toString(Charsets.UTF_8)).getJSONObject("request").getString("reason")
        }
    }

    suspend fun report(item: ChatItem, reason: String) {
        val store = requireNotNull(vault)
        val core = requireNotNull(core)
        require(
            !item.outgoing &&
                item.state != "imported" &&
                reason in setOf("spam", "harassment", "harmful", "other")
        )
        val report = store.transaction {
            val original =
                StoredChat.parse(requireNotNull(store.get("incoming", item.id.toString())))
            require(
                original.envelope.sender == item.peer &&
                    original.text == item.text &&
                    item.text.toByteArray(Charsets.UTF_8).size <= 32768
            )
            store.get("human-report", item.id.toString())?.let {
                JSONObject(it.toString(Charsets.UTF_8))
            }
                ?: JSONObject()
                    .put("state", "pending")
                    .put(
                        "request",
                        JSONObject()
                            .put("report_id", UUID.randomUUID().toString())
                            .put("reported_user_id", item.peer.toString())
                            .put("message_id", item.id.toString())
                            .put("reason", reason)
                            .put("selected_text", original.text)
                            .put("consent_version", "report-v1"),
                    )
                    .also {
                        store.put(
                            "human-report",
                            item.id.toString(),
                            it.toString().toByteArray(Charsets.UTF_8),
                        )
                    }
        }
        if (report.getString("state") == "reported") return
        val body = report.getJSONObject("request")
        require(body.getString("reason") == reason)
        val result = request("POST", "/v1/reports", body, core.device)
        check(
            result.getBoolean("reported") &&
                result.getString("report_id") == body.getString("report_id")
        )
        store.transaction {
            store.put(
                "human-report",
                item.id.toString(),
                report.put("state", "reported").toString().toByteArray(Charsets.UTF_8),
            )
        }
    }

    suspend fun react(peer: UUID, target: UUID, sender: UUID, emoji: String?): UUID {
        val device = requireNotNull(eventDevice())
        val store = requireNotNull(vault)
        val support = request("GET", "/v1/people/$peer/chat-features", device = device)
        check(
            eventDevice() == device &&
                support.optInt("version") >= 1 &&
                !support.isNull("device_id")
        )
        val targetMessage = requireNotNull(quoteTarget(peer, target, sender))
        require(targetMessage.state in setOf("accepted", "delivered", "read"))
        check(peer !in blockedPeers && peer !in peersNeedingRecovery)
        val event = UUID.randomUUID()
        val now = System.currentTimeMillis()
        store.transaction {
            check(
                store.get("peer-device", peer.toString())?.toString(Charsets.UTF_8) ==
                    support.getString("device_id")
            )
            val next =
                ConversationReactions(store)
                    .next(ConversationRef.Direct(peer), target, sender, device.id, emoji)
            requireNotNull(core)
                .journal
                .saveDraftInTransaction(
                    event,
                    peer,
                    ChatFeatures.EVENT_BODY,
                    now,
                    now,
                    features = ChatFeatures(reaction = next),
                )
            store.put(
                "action-recipient-device",
                event.toString(),
                support.getString("device_id").toByteArray(),
            )
            store.put("action-origin-device", event.toString(), device.id.toString().toByteArray())
        }
        return event
    }

    fun quoteTarget(peer: UUID, id: UUID, sender: UUID): ChatItem? =
        history?.find(peer, id)?.takeIf {
            (if (it.outgoing) profile?.id else peer) == sender
        }

    fun sendWithFeatures(text: String, peer: UUID, features: ChatFeatures): UUID {
        require(features.reaction == null)
        return enqueue(text, peer, emptyList(), features = features)
    }

    fun send(text: String, peer: UUID) {
        enqueue(text, peer, emptyList())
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
    ): UUID {
        require(attachments.isNotEmpty())
        if (mediaTransport == null) throw ServiceFailure(0, "media_not_enabled")
        return enqueue(text, peer, attachments, onCommitted)
    }

    fun sendMediaWithFeatures(
        text: String,
        peer: UUID,
        manifest: AttachmentManifest,
        features: ChatFeatures,
        onCommitted: () -> Unit,
    ): UUID {
        require(mediaTransport != null && features.reaction == null)
        return enqueue(
            text,
            peer,
            listOf(manifest),
            onCommitted,
            consumeVoiceDraft = manifest.kind == AttachmentKind.VOICE,
            features = features,
        )
    }

    fun sendVoiceDraft(
        text: String,
        peer: UUID,
        manifest: AttachmentManifest,
        onCommitted: () -> Unit,
    ): UUID {
        require(manifest.kind == AttachmentKind.VOICE)
        if (mediaTransport == null) throw ServiceFailure(0, "media_not_enabled")
        return enqueue(text, peer, listOf(manifest), onCommitted, consumeVoiceDraft = true)
    }

    private fun enqueue(
        text: String,
        peer: UUID,
        attachments: List<AttachmentManifest>,
        onCommitted: () -> Unit = {},
        consumeVoiceDraft: Boolean = false,
        features: ChatFeatures = ChatFeatures.EMPTY,
    ): UUID {
        ensureOpen()
        val core = core
        if (!ready || core == null) throw ServiceFailure(0, "device_not_ready")
        val now = System.currentTimeMillis()
        if (peer in blockedPeers) throw ServiceFailure(0, "contact_blocked")
        if (peer in peersNeedingRecovery) throw PeerIdentityChanged(peer)
        val id = UUID.randomUUID()
        core.journal.saveDraft(
            id,
            peer,
            text,
            now,
            now,
            consumeCompose = features.reaction == null,
            attachments = attachments,
            consumeVoiceDraft = consumeVoiceDraft,
            features = features,
        )
        onCommitted()
        if (features.reaction == null) {
            translateDurable(ConversationRef.Direct(peer), id.toString())
            newMessage(peer, id.toString(), text)
        }
        reload()
        return id
    }

    suspend fun viewPhoto(
        peer: UUID,
        manifest: AttachmentManifest,
        repository: AttachmentRepository,
    ): android.graphics.Bitmap {
        fun currentDevice(): DeviceCredential {
            ensureOpen()
            require(
                profile?.id == repository.account &&
                    peer !in blockedPeers &&
                    peer !in peersNeedingRecovery
            )
            return eventDevice() ?: throw ServiceFailure(0, "device_not_ready")
        }
        val device = currentDevice()
        val image =
            repository.viewPhoto(
                manifest,
                mediaTransport ?: throw ServiceFailure(0, "media_not_enabled"),
                device,
            )
        check(currentDevice() == device)
        return image
    }

    private suspend fun uploadAttachments(
        core: MessagingCore,
        attachments: List<AttachmentManifest>,
    ) {
        if (attachments.isEmpty()) return
        ensureOpen()
        val bytes = mediaTransport ?: throw ServiceFailure(0, "media_not_enabled")
        val repository = AttachmentRepository(context, requireNotNull(profile).id)
        for (manifest in attachments) {
            repository.ensureUploaded(manifest, api, bytes, core.device)
            ensureOpen()
            if (this.core !== core) throw CancellationException("Account changed")
        }
    }

    private suspend fun ensureSenderCertificate(core: MessagingCore) {
        if (core.keys.cachedSenderCertificate(System.currentTimeMillis()) != null) return
        ensureKeysProvisioned()
        val response =
            try {
                request("GET", "/v1/sender-certificate", device = core.device)
            } catch (error: ServiceFailure) {
                if (error.code == "prekeys_required") {
                    keysProvisionedDevice = null
                    provision()
                    request("GET", "/v1/sender-certificate", device = core.device)
                } else {
                    throw error
                }
            }
        val certBytes = java.util.Base64.getDecoder().decode(response.getString("certificate"))
        val expiresMs = response.getLong("expires_ms")
        core.keys.saveSenderCertificate(certBytes, expiresMs)
    }

    private suspend fun establish(peer: UUID) {
        val core = core ?: return
        val vault = vault ?: return
        if (core.hasSession(peer)) return
        val requestID = vault.transaction {
            vault.get("pending-claim", peer.toString())?.let {
                UUID.fromString(it.toString(Charsets.UTF_8))
            }
                ?: UUID.randomUUID().also {
                    vault.put(
                        "pending-claim",
                        peer.toString(),
                        it.toString().toByteArray(Charsets.UTF_8),
                    )
                }
        }
        try {
            val response =
                request(
                    "POST",
                    "/v1/people/$peer/keys",
                    JSONObject().put("request_id", requestID),
                    core.device,
                )
            core.keys.establish(peer, requestID, response)
            vault.transaction { vault.remove("pending-claim", peer.toString()) }
        } catch (error: ServiceFailure) {
            if (error.status == 410)
                vault.transaction { vault.remove("pending-claim", peer.toString()) }
            throw error
        }
    }

    suspend fun synchronize() {
        val core = core ?: return
        if (!ready || needsReauthentication) return
        refreshChatFeatures()
        while (historyBusy) {
            historyDone?.await()
            ensureOpen()
        }
        if (syncing) {
            syncAgain = true
            syncDone?.await()
            return
        }
        syncing = true
        lastSyncComplete = false
        var completed = true
        syncDone = kotlinx.coroutines.CompletableDeferred()
        try {
            ensureKeysProvisioned()
            do {
                syncAgain = false
                currentCoroutineContext().ensureActive()
                var cursor: String? = null
                val seenCursors = mutableSetOf<String>()
                val unknownSenders = linkedSetOf<UUID>()
                // Queue capacity is 10,000; restart at its beginning next sync
                // so transient decryption failures can recover.
                for (page in 0 until 100) {
                    currentCoroutineContext().ensureActive()
                    val result =
                        request(
                            "GET",
                            "/v1/messages/pending",
                            device = core.device,
                            query = cursor?.let { mapOf("after" to it) } ?: emptyMap(),
                        )
                    val inbox = result.getJSONArray("messages")
                    repeat(inbox.length()) { index ->
                        try {
                            val raw = inbox.getJSONObject(index)
                            if (GroupIncoming.hasContext(raw)) {
                                // A group packet never falls through to the direct journal.
                                groups
                                    ?.takeIf { it.remoteAvailable }
                                    ?.let { controller ->
                                        val incoming = GroupIncoming.parse(raw, profile!!.id)
                                        require(incoming.kind in setOf("message", "control"))
                                        val sender = incoming.routed.envelope.sender
                                        val changedRoute =
                                            requireNotNull(vault).transaction {
                                                val savedDevice =
                                                    requireNotNull(vault)
                                                        .get("peer-device", sender.toString())
                                                        ?.toString(Charsets.UTF_8)
                                                requireNotNull(vault)
                                                    .get("identity", "$sender/1") != null &&
                                                    savedDevice != null &&
                                                    savedDevice !=
                                                        incoming.routed.senderDevice.toString()
                                            }
                                        if (changedRoute) markPeerRecovery(sender)
                                        if (incoming.kind == "control")
                                            controller.receiveControl(incoming)
                                        else controller.receive(incoming)
                                        if (sender !in contacts && unknownSenders.size < 20)
                                            unknownSenders.add(sender)
                                    }
                                return@repeat
                            }
                            if (raw.has("sender_id") && !raw.isNull("sender_id")) {
                                val rawSender = UUID.fromString(raw.getString("sender_id"))
                                if (rawSender in blockedPeers) return@repeat
                            }
                            val msgId = UUID.fromString(raw.getString("id"))
                            val duplicate =
                                vault!!.transaction {
                                    vault!!.get("incoming", msgId.toString()) != null ||
                                        vault!!.get("sealed-receipt-handled", msgId.toString()) !=
                                            null
                                }
                            val outcome =
                                core.receiveIncoming(
                                    raw,
                                    profile!!.id,
                                    System.currentTimeMillis(),
                                ) { sender ->
                                    if (sender in blockedPeers) throw PeerIdentityChanged(sender)
                                }
                            if (outcome.isReceipt) return@repeat
                            val received = requireNotNull(outcome.chat)
                            if (received.features.reaction != null) return@repeat
                            if (!duplicate) activity?.remoteTyping(outcome.sender, false)
                            if (!duplicate)
                                translateDurable(
                                    ConversationRef.Direct(outcome.sender),
                                    received.envelope.id.toString(),
                                )
                            if (!duplicate)
                                newMessage(
                                    outcome.sender,
                                    received.envelope.id.toString(),
                                    received.text,
                                )
                            if (outcome.sender !in contacts && unknownSenders.size < 20)
                                unknownSenders.add(outcome.sender)
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            if (error is RetiredPeerMessage)
                                return@repeat // Never acknowledge unread ciphertext from an
                            // explicitly retired device.
                            if (error is PeerIdentityChanged) markPeerRecovery(error.peer)
                            completed = false
                            notice =
                                if (error is PeerIdentityChanged) explanation(context, error)
                                else context.getString(R.string.message_secure_open_failed)
                        }
                    }
                    if (!result.has("next_cursor") || result.isNull("next_cursor")) break
                    val next = result.getString("next_cursor")
                    if (!seenCursors.add(next)) throw ServiceFailure(0, "invalid_inbox_cursor")
                    cursor = next
                }
                // Names are presentation metadata, never evidence of Signal identity trust.
                for (peer in unknownSenders) {
                    try {
                        val value =
                            ChatProfile.parse(
                                request("GET", "/v1/people/by-id/$peer", device = core.device)
                            )
                        require(value.id == peer)
                        vault!!.transaction {
                            vault!!.put(
                                "contact",
                                peer.toString(),
                                value.json().toString().toByteArray(Charsets.UTF_8),
                            )
                        }
                        contacts = contacts + (peer to value)
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        /* Keep the securely received message even when its profile is unavailable. */
                    }
                }
                for (id in core.journal.pendingReceipts()) {
                    try {
                        val state =
                            request("POST", "/v1/messages/$id/receipt", device = core.device)
                                .getString("state")
                        if (
                            state in
                                setOf("delivered", "expired", "unavailable", "identity_changed")
                        )
                            core.journal.receiptAccepted(id)
                    } catch (error: ServiceFailure) {
                        if (error.status == 404 && error.code == "message_not_found")
                            core.journal.receiptAccepted(id)
                        else if (error.status == 429) {
                            completed = false
                            break
                        } else throw error
                    }
                }
                val pendingSealedReceipts = core.journal.pendingSealedDeliveryReceipts()
                if (pendingSealedReceipts.isNotEmpty()) {
                    try {
                        ensureSenderCertificate(core)
                        for ((peer, ids) in pendingSealedReceipts) {
                            if (peer in blockedPeers || peer in peersNeedingRecovery) {
                                core.journal.removeSealedDeliveryReceipts(ids)
                                continue
                            }
                            try {
                                val routed =
                                    core.queueSealedReceipt(
                                        ids,
                                        "delivery",
                                        peer,
                                        System.currentTimeMillis(),
                                    )
                                if (routed != null) {
                                    request("POST", "/v1/messages", routed.sendJSON(), core.device)
                                    core.journal.removeSealedDeliveryReceipts(ids)
                                }
                            } catch (error: ServiceFailure) {
                                if (error.status == 429) break
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {}
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {}
                }
                val pendingDraftList =
                    core.journal.pendingDrafts(System.currentTimeMillis()).sortedBy {
                        it.createdAt
                    }
                for (draft in pendingDraftList) {
                    try {
                        if (
                            draft.recipient in blockedPeers ||
                                draft.recipient in peersNeedingRecovery
                        )
                            continue
                        uploadAttachments(core, draft.attachments)
                        if (
                            draft.recipient in blockedPeers ||
                                draft.recipient in peersNeedingRecovery
                        )
                            continue
                        establish(draft.recipient)
                        ensureSenderCertificate(core)
                        if (draft.recipient in blockedPeers) continue
                        if (draft.features.reaction != null) {
                            val matches =
                                vault!!.transaction {
                                    val expected =
                                        vault!!.get("action-recipient-device", draft.id.toString())
                                    val pinned =
                                        vault!!.get("peer-device", draft.recipient.toString())
                                    expected != null &&
                                        pinned != null &&
                                        expected.contentEquals(pinned)
                                }
                            if (!matches) {
                                vault!!.transaction {
                                    vault!!.put(
                                        "draft",
                                        draft.id.toString(),
                                        draft.copy(state = "cancelled").encode(),
                                    )
                                }
                                continue
                            }
                        }
                        core.queue(
                            draft.id,
                            draft.recipient,
                            draft.text,
                            draft.createdAt,
                            System.currentTimeMillis(),
                            draft.attachments,
                            draft.features,
                        )
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        if (error is PeerIdentityChanged) markPeerRecovery(error.peer)
                        completed = false
                        notice = explanation(context, error)
                    }
                }
                for (envelope in core.journal.pending(System.currentTimeMillis())) {
                    if (envelope.recipient in blockedPeers) continue
                    try {
                        val saved = requireNotNull(core.journal.outgoing(envelope.id))
                        if (saved.state == "queued") uploadAttachments(core, saved.attachments)
                        if (
                            envelope.recipient in blockedPeers ||
                                envelope.recipient in peersNeedingRecovery
                        )
                            continue
                        if (saved.features.reaction != null) {
                            val bound =
                                vault!!.transaction {
                                    vault!!.get("action-recipient-device", envelope.id.toString())
                                }
                            val pinned =
                                vault!!.transaction {
                                    vault!!.get("peer-device", envelope.recipient.toString())
                                }
                            if (bound == null || pinned == null || !bound.contentEquals(pinned)) {
                                core.journal.applyStatus(envelope.id, "failed")
                                continue
                            }
                        }
                        val routed =
                            core.queue(
                                envelope.id,
                                envelope.recipient,
                                saved.text,
                                envelope.createdAt,
                                System.currentTimeMillis(),
                                saved.attachments,
                                saved.features,
                            )
                        val state =
                            request("POST", "/v1/messages", routed.sendJSON(), core.device)
                                .getString("state")
                        if (state == "identity_changed") markPeerRecovery(envelope.recipient)
                        core.journal.applyStatus(
                            envelope.id,
                            if (state in setOf("unavailable", "identity_changed")) "failed"
                            else state,
                        )
                        if (
                            saved.features.reaction == null &&
                                saved.state !in setOf("accepted", "delivered", "read") &&
                                state in setOf("accepted", "delivered")
                        ) {
                            activity?.outgoingAccepted(envelope.id, envelope.recipient)
                        }
                    } catch (error: ServiceFailure) {
                        if (error.code == "recipient_identity_changed")
                            markPeerRecovery(envelope.recipient)
                        val state = terminalSendState(error)
                        if (state != null) core.journal.applyStatus(envelope.id, state)
                        else if (
                            error.code !in
                                setOf("recipient_queue_full", "chat_features_backlog_full")
                        )
                            throw error
                        else completed = false
                        notice = explanation(context, error)
                    }
                }
                groups
                    ?.takeIf { it.remoteAvailable }
                    ?.let { controller ->
                        controller.synchronize()
                        for (id in controller.pendingReceipts()) {
                            try {
                                val state =
                                    request(
                                            "POST",
                                            "/v1/messages/$id/receipt",
                                            device = core.device,
                                        )
                                        .getString("state")
                                if (
                                    state in
                                        setOf(
                                            "delivered",
                                            "expired",
                                            "unavailable",
                                            "identity_changed",
                                        )
                                )
                                    controller.receiptAccepted(id)
                            } catch (failure: ServiceFailure) {
                                if (failure.status == 404 && failure.code == "message_not_found")
                                    controller.receiptAccepted(id)
                                else if (failure.status == 429) break else throw failure
                            }
                        }
                    }
            } while (syncAgain)
            lastSyncComplete = completed
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            notice = explanation(context, error)
        } finally {
            syncing = false
            try {
                reload()
            } catch (_: Exception) {
                lastSyncComplete = false
                notice = context.getString(R.string.chat_conversations_open_failed)
            }
            syncDone?.complete(Unit)
            syncDone = null
        }
    }

    suspend fun registerPush(token: String) {
        require(token.length in 1..4096 && token.none(Char::isISOControl))
        val core = core ?: return
        if (!ready) return
        request(
            "PUT",
            "/v1/devices/push",
            JSONObject()
                .put("provider", "fcm")
                .put("token", token)
                .put("environment", "production"),
            core.device,
        )
    }

    internal fun eventDevice(): DeviceCredential? =
        if (ready && !closed && !needsReauthentication) core?.device else null

    private fun markPeerRecovery(peer: UUID) {
        vault?.transaction { vault?.put("peer-recovery-needed", peer.toString(), byteArrayOf(1)) }
        PushDelivery.clearPeer(context, userID, peer)
        peersNeedingRecovery = peersNeedingRecovery + peer
    }

    internal fun noteDeviceRevoked() {
        if (closed) return
        PushDelivery.clearPosted(context)
        ready = false
        keysProvisionedDevice = null
        needsDeviceRecovery = true
        needsReauthentication = false
        notice = context.getString(R.string.device_moved_elsewhere_notice)
    }

    override fun close() {
        mediaScope.cancel()
        keysProvisionedDevice = null
        activity?.close()
        activity = null
        newMessageObservers.clear()
        conversationTranslations.close()
        closed = true
        ready = false
        needsProfile = false
        syncAgain = false
        syncDone?.cancel()
        syncDone = null
        historyDone?.cancel()
        historyDone = null
        groups?.close()
        groups = null
        feedback = null
        holdEducation = null
        visitedConversation = false
        voiceDrafts?.finishPending()
        voiceDrafts = null
        vault?.close()
        vault = null
        core = null
        history = null
        profile = null
        threads = emptyList()
        contacts = emptyMap()
        blockedPeers = emptySet()
        peersNeedingRecovery = emptySet()
    }

    private fun ensureOpen() {
        if (closed) throw CancellationException("Chat session closed")
    }

    private suspend fun request(
        method: String,
        path: String,
        body: JSONObject? = null,
        device: DeviceCredential? = null,
        query: Map<String, String> = emptyMap(),
    ): JSONObject {
        ensureOpen()
        currentCoroutineContext().ensureActive()
        return try {
            val result =
                if (
                    groups?.remoteAvailable == true &&
                        device != null &&
                        GroupInboxProtocol.supports(method, path)
                ) {
                    api.groupInboxRequest(method, path, body, device, query)
                } else api.request(method, path, body, device, query)
            if (method == "POST" && path == "/v1/messages") notice = null
            ensureOpen()
            currentCoroutineContext().ensureActive()
            result
        } catch (error: Exception) {
            if (
                error is ServiceFailure &&
                    error.code in
                        setOf("device_revoked", "device_replacement_confirmation_required")
            ) {
                PushDelivery.clearPosted(context)
                needsDeviceRecovery = true
                needsReauthentication = false
                ready = false
            }
            if (
                error is Authentication.SignInRequired ||
                    error is ServiceFailure &&
                        error.code in setOf("sign_in_required", "recent_sign_in_required")
            ) {
                PushDelivery.clearPosted(context)
                groupProtocolChecked = false
                groups?.remoteAvailable = false
                if (needsDeviceRecovery) recoveryNeedsSignIn = true
                else needsReauthentication = true
            }
            ensureOpen()
            throw error
        }
    }

    companion object {
        private fun terminalSendState(error: ServiceFailure): String? =
            when {
                error.status == 410 && error.code == "message_expired" -> "expired"
                error.status == 404 && error.code == "recipient_unavailable" -> "failed"
                error.status == 409 &&
                    error.code in
                        setOf(
                            "recipient_identity_changed",
                            "message_id_conflict",
                            "recipient_media_unsupported",
                            "chat_features_unavailable",
                        ) -> "failed"
                error.status == 400 &&
                    error.code in
                        setOf(
                            "invalid_ciphertext",
                            "invalid_ciphertext_size",
                            "invalid_cipher_type",
                        ) -> "failed"
                else -> null
            }

        fun explanation(context: Context, error: Exception): String {
            if (error is ServiceFailure && error.code == "chat_features_unavailable")
                return context.getString(R.string.message_react_unavailable)
            if (
                error is ServiceFailure &&
                    error.code in
                        setOf(
                            "media_peer_unavailable",
                            "media_not_enabled",
                            "recipient_media_unsupported",
                        )
            )
                return context.getString(R.string.media_peer_unavailable)
            if (error is MediaActionFailure) return context.getString(error.label)
            if (error is PhotoTooLarge) return context.getString(R.string.photo_too_large)
            if (error is PeerIdentityChanged)
                return context.getString(R.string.security_peer_identity_changed_notice)
            if (error is ServiceFailure) {
                when (error.code) {
                    "username_unavailable",
                    "username_taken" -> return context.getString(R.string.profile_username_taken)
                    "person_not_found" -> return context.getString(R.string.chat_username_not_found)
                    "invalid_username" ->
                        return context.getString(R.string.profile_username_invalid_short)
                    "invalid_display_name",
                    "display_name_too_long" ->
                        return context.getString(R.string.profile_invalid_display_name)
                    "own_username" -> return context.getString(R.string.chat_self_username_error)
                    "service_not_available" ->
                        return context.getString(R.string.auth_preview_not_enabled)
                    "device_replacement_confirmation_required" ->
                        return context.getString(R.string.device_recovery_active_elsewhere)
                    "recent_sign_in_required",
                    "sign_in_required",
                    "device_revoked" -> return context.getString(R.string.auth_reconnect_required)
                    "recipient_keys_unavailable" ->
                        return context.getString(R.string.chat_friend_needs_open_vipi)
                    "device_not_ready" ->
                        return context.getString(R.string.chat_connect_finish_setup)
                    "contact_blocked" -> return context.getString(R.string.chat_unblock_to_send)
                    "message_expired" ->
                        return context.getString(R.string.chat_message_expired_notice)
                    "recipient_unavailable",
                    "recipient_identity_changed",
                    "message_id_conflict",
                    "invalid_ciphertext",
                    "invalid_ciphertext_size",
                    "invalid_cipher_type" ->
                        return context.getString(R.string.chat_message_delivery_failed)
                }
                if (error.status == 429) return context.getString(R.string.chat_rate_limited_notice)
            }
            return context.getString(R.string.chat_offline_saved_notice)
        }
    }
}
