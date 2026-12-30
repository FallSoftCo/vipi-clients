package co.fallsoft.vipi.auth

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.R
import co.fallsoft.vipi.alonetime.AloneTimeLocalStore
import co.fallsoft.vipi.backup.HistoryTransferFiles
import co.fallsoft.vipi.broadcasts.BroadcastsLocalStore
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ContactAvatarCache
import co.fallsoft.vipi.chat.DrawerThumbnailCache
import co.fallsoft.vipi.chat.LinkThumbnailCache
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.Wave6BChatHooks
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.LocalPhotoVision
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.PhotoVisionCache
import co.fallsoft.vipi.immersion.StudioPhrasesStore
import co.fallsoft.vipi.immersion.StudioVoiceStore
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.media.NotePlayback
import co.fallsoft.vipi.media.VoiceCaptionOptInPrefs
import co.fallsoft.vipi.media.VoiceNotePlaybackController
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.CustomSoundChannelManager
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.notifications.DeferredAlertScheduler
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.speech.LegacyUpgradeCleanup
import co.fallsoft.vipi.speech.PrivateSpeechCache
import co.fallsoft.vipi.transport.CellRoutingStore
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.VipiHttpClients
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal data class DeletionRecord(
    val account: UUID,
    val userID: String,
    val secret: String,
    val createdAt: Long,
    val phase: Phase = Phase.PREPARED,
    val localErased: Boolean = false,
    val cellOrigin: String? = null,
) {
    enum class Phase {
        PREPARED,
        REQUESTED,
        COMPLETED,
    }

    fun json() =
        JSONObject()
            .put("account", account)
            .put("userID", userID)
            .put("secret", secret)
            .put("createdAt", createdAt)
            .put("phase", phase.name)
            .put("localErased", localErased)
            .apply { cellOrigin?.let { put("cellOrigin", it) } }

    companion object {
        fun parse(value: JSONObject) =
            DeletionRecord(
                UUID.fromString(value.getString("account")),
                value.getString("userID"),
                value.getString("secret"),
                value.getLong("createdAt"),
                Phase.valueOf(value.getString("phase")),
                value.getBoolean("localErased"),
                cellOrigin =
                    (if (value.has("cellOrigin") && !value.isNull("cellOrigin")) {
                            value.opt("cellOrigin") as? String
                        } else null)
                        ?.let {
                            CellRoutingPolicy.resolvePinnedHomeCellUrl(
                                it,
                                CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
                            )
                        },
            )
    }
}

internal interface DeletionStore {
    fun load(): DeletionRecord?

    fun save(record: DeletionRecord)

    fun remove()
}

internal class PrivateDeletionStore(context: Context) : DeletionStore {
    private val records = PrivateRecords(context)

    override fun load() = records.read("account-deletion")?.let(DeletionRecord::parse)

    override fun save(record: DeletionRecord) = records.write("account-deletion", record.json())

    override fun remove() = records.remove("account-deletion")
}

internal enum class DeletionProbeResult {
    ACCOUNT_ACTIVE,
    ACCOUNT_GONE,
    NEEDS_SIGN_IN,
    UNKNOWN,
}

internal interface DeletionTransport {
    suspend fun submit(record: DeletionRecord): JSONObject

    suspend fun status(record: DeletionRecord): JSONObject

    suspend fun probeAccount(record: DeletionRecord): DeletionProbeResult =
        DeletionProbeResult.UNKNOWN
}

internal class AccountDeletionService(
    private val authentication: Authentication,
    private val endpoint: String = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
    private val http: OkHttpClient = VipiHttpClients.apiClient,
    private val requestMe: (suspend (String) -> JSONObject)? = null,
) : DeletionTransport {
    private val normalizedEndpoint = endpoint.trimEnd('/')

    private fun effectiveEndpoint(record: DeletionRecord? = null): String =
        if (normalizedEndpoint == CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL) {
            CellRoutingPolicy.resolvePinnedHomeCellUrl(record?.cellOrigin, normalizedEndpoint)
                ?: CellRoutingStore.effectiveApiBaseUrl(normalizedEndpoint)
        } else {
            normalizedEndpoint
        }

    override suspend fun submit(record: DeletionRecord): JSONObject {
        val guestDevice =
            if (GuestSessionStore.isGuestUserId(record.userID)) {
                GuestSessionStore.loadDeviceCredential(authentication.records, record.userID)
            } else null
        return ServiceClient(
                authentication,
                record.userID,
                endpoint = effectiveEndpoint(record),
                http = http,
            )
            .request(
                "DELETE",
                "/v1/me",
                JSONObject().put("account_id", record.account).put("receipt_secret", record.secret),
                device = guestDevice,
            )
    }

    override suspend fun probeAccount(record: DeletionRecord): DeletionProbeResult =
        try {
            val response =
                requestMe?.invoke(record.userID)
                    ?: ServiceClient(
                            authentication,
                            record.userID,
                            endpoint = effectiveEndpoint(record),
                            http = http,
                        )
                        .request("GET", "/v1/me")
            val id = suspendRunCatching { UUID.fromString(response.getString("id")) }.getOrNull()
            if (id == record.account) DeletionProbeResult.ACCOUNT_ACTIVE
            else DeletionProbeResult.ACCOUNT_GONE
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Authentication.GuestExpired) {
            if (GuestSessionStore.isGuestUserId(record.userID)) DeletionProbeResult.ACCOUNT_GONE
            else DeletionProbeResult.NEEDS_SIGN_IN
        } catch (_: Authentication.SignInRequired) {
            DeletionProbeResult.NEEDS_SIGN_IN
        } catch (failure: ServiceFailure) {
            when {
                failure.status in setOf(404, 410) ||
                    (failure.status == 403 && failure.code == "account_deleted") ||
                    (GuestSessionStore.isGuestUserId(record.userID) &&
                        failure.status == 401 &&
                        failure.code == "guest_expired") -> DeletionProbeResult.ACCOUNT_GONE
                failure.status == 401 ||
                    failure.code in setOf("sign_in_required", "recent_sign_in_required") ->
                    DeletionProbeResult.NEEDS_SIGN_IN
                else -> DeletionProbeResult.UNKNOWN
            }
        } catch (_: Exception) {
            DeletionProbeResult.UNKNOWN
        }

    override suspend fun status(record: DeletionRecord): JSONObject =
        withContext(Dispatchers.IO) {
            val request =
                Request.Builder()
                    .url("${effectiveEndpoint(record)}/v1/account-deletions/${record.account}")
                    .header("Authorization", "Deletion ${record.secret}")
                    .header("Accept", "application/json")
                    .build()
            http.newCall(request).execute().use { response ->
                val source = requireNotNull(response.body).source()
                source.request(4097)
                check(source.buffer.size <= 4096)
                if (response.code != 200)
                    throw ServiceFailure(response.code, "deletion_status_unavailable")
                JSONObject(source.readUtf8())
            }
        }
}

/**
 * A persisted capability recovers a lost response without a usable sign-in. Invoke on Main; close
 * the chat before beginning and before any local erasure.
 */
internal class AccountDeletion(
    private val store: DeletionStore,
    private val service: DeletionTransport,
    private val erase: (DeletionRecord) -> Unit,
    private val signOut: (String) -> Unit,
    deferInitialLoad: Boolean = false,
    private val signOutCurrentSession: () -> Unit = {},
) {
    private var initialLoadModified = false

    var pending by mutableStateOf<DeletionRecord?>(null)
        private set

    var busy by mutableStateOf(false)
        private set

    var loadFailed by mutableStateOf(false)
        private set

    var needsSignIn by mutableStateOf(false)
        private set

    var terminalRecoveryAvailable by mutableStateOf(false)
        private set

    var notice by mutableStateOf<Int?>(null)
        private set

    val active
        get() = pending != null || loadFailed

    init {
        if (!deferInitialLoad) {
            applyDeferredInitialLoad(loadInitialRecordOffMain())
        }
    }

    internal fun loadInitialRecordOffMain(): Pair<DeletionRecord?, Boolean> =
        try {
            store.load() to false
        } catch (_: Exception) {
            null to true
        }

    internal fun applyDeferredInitialLoad(result: Pair<DeletionRecord?, Boolean>) {
        if (initialLoadModified) return
        val (record, failed) = result
        if (failed) {
            loadFailed = true
            terminalRecoveryAvailable = true
            notice = R.string.deletion_receipt_open_failed
        } else {
            pending = record
        }
    }

    constructor(
        context: Context,
        authentication: Authentication,
        service: DeletionTransport = AccountDeletionService(authentication),
        deferInitialLoad: Boolean = false,
    ) : this(
        PrivateDeletionStore(context),
        service,
        { eraseLocal(context, it) },
        { targetUserID ->
            if (
                shouldSignOutDeletedAccount(
                    authentication.userID,
                    PrivateRecords(context),
                    targetUserID,
                )
            ) {
                authentication.signOutLocally()
                authentication.markForceFreshAuthNextSignIn()
            }
        },
        deferInitialLoad = deferInitialLoad,
        signOutCurrentSession = {
            authentication.signOutLocally()
            authentication.markForceFreshAuthNextSignIn()
        },
    )

    fun begin(account: UUID, userID: String, closeChat: () -> Unit) {
        check(!active && !busy)
        initialLoadModified = true
        val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val secret = Base64.getUrlEncoder().withoutPadding().encodeToString(random)
        closeChat()
        val cellOrigin = CellRoutingStore.getActivePinnedUrl()
        val record =
            DeletionRecord(
                account,
                userID,
                secret,
                System.currentTimeMillis(),
                cellOrigin = cellOrigin,
            )
        store.save(record)
        pending = record
        notice = null
    }

    private fun accept(reply: JSONObject, record: DeletionRecord) {
        require(UUID.fromString(reply.getString("account_id")) == record.account)
        val phase =
            when (reply.getString("status")) {
                "deletion_requested" -> DeletionRecord.Phase.REQUESTED
                "deleted" -> DeletionRecord.Phase.COMPLETED
                else -> throw ServiceFailure(0, "invalid_deletion_response")
            }
        val next = record.copy(phase = phase)
        store.save(next)
        pending = next
    }

    private fun eraseIfConfirmed() {
        var record = pending ?: return
        if (record.phase == DeletionRecord.Phase.PREPARED) return
        if (!record.localErased) {
            erase(record)
            signOut(record.userID)
            record = record.copy(localErased = true)
            store.save(record)
            pending = record
        } else signOut(record.userID)
    }

    private fun isExpiredGuestFailure(record: DeletionRecord, error: Throwable): Boolean =
        GuestSessionStore.isGuestUserId(record.userID) &&
            (error is Authentication.GuestExpired ||
                (error is ServiceFailure && error.status == 401 && error.code == "guest_expired"))

    private fun completeConfirmedDeletion(record: DeletionRecord) {
        val completed = record.copy(phase = DeletionRecord.Phase.COMPLETED)
        store.save(completed)
        pending = completed
        terminalRecoveryAvailable = false
        eraseIfConfirmed()
    }

    private suspend fun recoverViaAccountProbe(
        record: DeletionRecord,
        originalError: ServiceFailure,
    ) {
        when (service.probeAccount(record)) {
            DeletionProbeResult.ACCOUNT_GONE -> completeConfirmedDeletion(record)
            DeletionProbeResult.ACCOUNT_ACTIVE -> {
                if (
                    record.phase == DeletionRecord.Phase.PREPARED &&
                        originalError.status == 404 &&
                        System.currentTimeMillis() - record.createdAt >= 7 * 86_400_000L
                ) {
                    try {
                        accept(service.submit(record), record)
                        terminalRecoveryAvailable = false
                        eraseIfConfirmed()
                        return
                    } catch (submitError: ServiceFailure) {
                        if (submitError.status in setOf(404, 409)) {
                            terminalRecoveryAvailable = true
                        }
                        throw submitError
                    }
                }
                terminalRecoveryAvailable = true
                throw originalError
            }
            DeletionProbeResult.NEEDS_SIGN_IN -> {
                terminalRecoveryAvailable = true
                throw Authentication.SignInRequired()
            }
            DeletionProbeResult.UNKNOWN -> {
                terminalRecoveryAvailable = true
                throw originalError
            }
        }
    }

    suspend fun resume() {
        if (busy || pending == null) return
        busy = true
        notice = null
        needsSignIn = false
        try {
            eraseIfConfirmed()
            val record = requireNotNull(pending)
            if (record.phase == DeletionRecord.Phase.COMPLETED) return
            try {
                accept(service.status(record), record)
                terminalRecoveryAvailable = false
            } catch (error: ServiceFailure) {
                if (error.status == 404) {
                    val canSubmitDirectly =
                        record.phase == DeletionRecord.Phase.PREPARED &&
                            System.currentTimeMillis() - record.createdAt < 7 * 86_400_000L
                    if (canSubmitDirectly) {
                        try {
                            accept(service.submit(record), record)
                            terminalRecoveryAvailable = false
                        } catch (submitError: ServiceFailure) {
                            if (submitError.status in setOf(404, 409)) {
                                recoverViaAccountProbe(record, submitError)
                                return
                            }
                            throw submitError
                        }
                    } else {
                        recoverViaAccountProbe(record, error)
                        return
                    }
                } else {
                    if (error.status == 409) {
                        recoverViaAccountProbe(record, error)
                        return
                    }
                    throw error
                }
            }
            eraseIfConfirmed()
        } catch (error: CancellationException) {
            notice = R.string.deletion_interrupted
            throw error
        } catch (error: Exception) {
            val current = pending
            if (current != null && isExpiredGuestFailure(current, error)) {
                completeConfirmedDeletion(current)
                return
            }
            if (
                error is Authentication.SignInRequired ||
                    (error is ServiceFailure &&
                        error.code in setOf("recent_sign_in_required", "sign_in_required"))
            ) {
                needsSignIn = true
                notice = R.string.deletion_sign_in_again
            } else
                notice =
                    if (pending?.phase == DeletionRecord.Phase.PREPARED)
                        R.string.deletion_request_unconfirmed
                    else R.string.deletion_check_failed
        } finally {
            busy = false
        }
    }

    /**
     * Explicit user escape hatch when the server deletion receipt expired (>7d offline) or raced
     * with web/second-device deletion (`404`/`409`): clears local Vipi data on this device, signs
     * out locally, and removes the stranded deletion receipt.
     */
    /** Cancels an unsubmitted local `PREPARED` deletion attempt without erasing device data. */
    fun cancelPrepared(): Boolean {
        if (busy) return false
        val record = pending ?: return false
        if (record.phase != DeletionRecord.Phase.PREPARED) return false
        initialLoadModified = true
        runCatching { store.remove() }
        pending = null
        loadFailed = false
        terminalRecoveryAvailable = false
        needsSignIn = false
        notice = null
        return true
    }

    fun forceClearDeviceAndSignOut() {
        if (busy) return
        initialLoadModified = true
        val record = pending
        val wasLoadFailed = loadFailed
        if (record != null) {
            if (!record.localErased) {
                runCatching { erase(record) }
            }
            runCatching { signOut(record.userID) }
        }
        if (wasLoadFailed || record == null) {
            runCatching { signOutCurrentSession() }
        }
        runCatching { store.remove() }
        pending = null
        loadFailed = false
        terminalRecoveryAvailable = false
        needsSignIn = false
        notice = null
    }

    fun finish() {
        val record = pending ?: return
        if (busy || record.phase != DeletionRecord.Phase.COMPLETED || !record.localErased) return
        try {
            store.remove()
            pending = null
            notice = null
        } catch (_: Exception) {
            notice = R.string.deletion_receipt_clear_failed
        }
    }

    companion object {
        internal fun shouldSignOutDeletedAccount(
            inMemoryUserID: String?,
            records: PrivateRecords,
            targetUserID: String,
        ): Boolean {
            if (inMemoryUserID == targetUserID) return true
            if (inMemoryUserID != null) return false
            val persistedUserID = runCatching {
                records.read("session")?.optString("userID")
            }
                .getOrNull()
            return persistedUserID == targetUserID
        }

        internal fun deleteLocalMediaDirectories(
            noBackupFilesDir: File,
            cacheDir: File,
            account: UUID,
        ) {
            listOf(
                    File(noBackupFilesDir, "attachments/$account"),
                    File(cacheDir, "attachments/$account"),
                    File(cacheDir, "attachment-previews/$account"),
                    File(cacheDir, "media-capture/$account"),
                    File(cacheDir, "call-instant-clips"),
                )
                .forEach {
                    check(!it.exists() || it.deleteRecursively()) { "Media cleanup incomplete" }
                }
        }

        fun eraseLocal(context: Context, record: DeletionRecord) {
            ServerClock.shared.reset()
            runCatching {
                co.fallsoft.vipi.immersion.ImmersionQuotaStore.clearForAccountErasure(
                    context,
                    record.account,
                    co.fallsoft.vipi.quota.QuotaErasureTrigger.ACCOUNT_DELETION,
                )
            }
            VoiceCallController.onAccountSignedOutSynchronously()
            runCatching { VoiceNotePlaybackController.stopAndClearCurrent() }
            runCatching { NotePlayback.stopAndClearCurrent() }
            ChatMediaDrawerStore.bumpGlobalPurgeEpoch()
            PhotoVisionCache.bumpGlobalPurgeEpoch()
            DrawerThumbnailCache.clear()
            runCatching { LinkThumbnailCache.clear() }
            ContactAvatarCache.clear()
            Wave6BChatHooks.onAccountEraseLocal(context)
            VoiceCaptionOptInPrefs.clearForAccountErase(context)
            context
                .getSharedPreferences("preferences", Context.MODE_PRIVATE)
                .edit()
                .remove("photo_vision_labels_enabled")
                .remove(NativePronunciationStore.PREF_OFFLINE_ONLY)
                .remove("pendingNotificationPreviews")
                .remove("invitationUsername")
                .remove(co.fallsoft.vipi.app.PREF_HAS_SEEN_UPGRADE_CHARACTER_INTRO)
                .remove(co.fallsoft.vipi.app.PREF_COMPLETED_FRESH_V113_ONBOARDING)
                .remove(co.fallsoft.vipi.app.PREF_HAD_PRE_V113_INSTALL)
                .remove(co.fallsoft.vipi.chat.PREF_DEVELOPER_ROW_DISMISSED)
                .remove(co.fallsoft.vipi.chat.PREF_PROFILE_ROW_DISMISSED)
                .apply()
            co.fallsoft.vipi.chat.DeepImmersionTooltipStore.clear(context)
            co.fallsoft.vipi.chat.ChatGestureDiscoveryStore.resetAll(context)
            NativePronunciationStore.notifyOfflineOnlyReset()
            SessionKeepAliveWorker.cancel(context)
            MessageReminderWorker.cancelAll(context)
            CallMeReminderWorker.cancelAll(context)
            DeferredAlertScheduler.cancelAll(context)
            PushDelivery.cancel(context)
            PushDelivery.clearPushRegistered(context)
            CustomSoundChannelManager.wipeAllDynamicChannels(context)
            check(CustomSoundStore.wipeAllLocalFiles(context)) {
                "Custom notification sounds cleanup incomplete"
            }
            LocalPhotoVision.evictAsync()
            PrivateSpeechCache.erase(context)
            co.fallsoft.vipi.immersion.ViewportVoiceMirrorController.dismissAll()
            co.fallsoft.vipi.speech.PronunciationPackStore.clearForAccountDeletion(context)
            co.fallsoft.vipi.speech.PronunciationDualHeadOnnx.clearForAccountDeletion(context)
            LegacyUpgradeCleanup.sweepOrphanedEspeakData(context)
            NativePronunciationStore.clearForAccountDeletion(context)
            StudioVoiceStore.clearForAccountDeletion(context)
            StudioPhrasesStore.clearForAccountDeletion(context)
            co.fallsoft.vipi.mirror.MirrorLocalVault.clearForAccountDeletion(context)
            MeSpaceStore.clearForAccountDeletion(context)
            co.fallsoft.vipi.mebot.MyPhoneAiStore.clearForAccountDeletion(context)
            AloneTimeLocalStore.clearForAccountDeletion(context)
            BroadcastsLocalStore.clearForAccountDeletion(context)
            runCatching { co.fallsoft.vipi.immersion.GrammarPackStore.deleteAll(context) }
            runCatching { co.fallsoft.vipi.immersion.SlangPackStore.deleteAll(context) }
            HistoryTransferFiles.erase(context, record.account)
            co.fallsoft.vipi.media.AttachmentRepository.cleanupAllTransientCaches(context)
            co.fallsoft.vipi.media.ShareInboxStorage.wipeAll(context)
            co.fallsoft.vipi.app.ShareDirectShortcuts.clearAllShortcuts(context)
            deleteLocalMediaDirectories(context.noBackupFilesDir, context.cacheDir, record.account)
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.${record.account}")
            }
            val folder = File(context.noBackupFilesDir, "messages/${record.account}")
            check(!folder.exists() || folder.deleteRecursively()) { "Local cleanup incomplete" }
            val digest =
                MessageDigest.getInstance("SHA-256")
                    .digest(record.userID.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
            val records = PrivateRecords(context)
            records.remove("profile-$digest")
            records.remove("outgoing-invitations")
            records.remove("pending-invitation")
            records.remove(GuestSessionStore.RECORD_NAME)
            co.fallsoft.vipi.transport.CellRoutingStore.clear(records)
            Authentication.markForceFreshAuthNextSignIn(context)
            Authentication.clearWebViewLocalData(context)
        }
    }
}
