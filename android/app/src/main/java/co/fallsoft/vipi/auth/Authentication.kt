package co.fallsoft.vipi.auth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.R
import co.fallsoft.vipi.backup.HistoryTransferFiles
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ContactAvatarCache
import co.fallsoft.vipi.chat.DrawerThumbnailCache
import co.fallsoft.vipi.chat.LinkThumbnailCache
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.Wave6BChatHooks
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.LocalPhotoVision
import co.fallsoft.vipi.immersion.PhotoVisionCache
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.NotePlayback
import co.fallsoft.vipi.media.VoiceCaptionOptInPrefs
import co.fallsoft.vipi.media.VoiceNotePlaybackController
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.CustomSoundChannelManager
import co.fallsoft.vipi.notifications.CustomSoundStore
import co.fallsoft.vipi.notifications.DeferredAlertScheduler
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.speech.PrivateSpeechCache
import co.fallsoft.vipi.transport.CellRoutingStore
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.VipiHttpClients
import com.workos.android.helpers.PublicClient
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject

/**
 * Owns WorkOS public PKCE sign-in, Keystore-encrypted session tokens, serialized token refresh, and
 * account-binding guards. Threading: mutable UI state and refresh serialization run on
 * `Dispatchers.Main.immediate`; network exchanges run on `Dispatchers.IO`. Failure guarantee:
 * consumes pending PKCE verifiers before suspension and fails closed on authority/subject mismatch.
 */
class Authentication
internal constructor(
    internal val appContextOrNull: Context?,
    internal val records: PrivateRecords,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val authenticateUrl: String = WORKOS_AUTHENTICATE_URL,
    private val onKeepAliveChanged: (Boolean) -> Unit = {},
    deferInitialSessionRead: Boolean = false,
) {
    constructor(context: Context) : this(context = context, deferInitialSessionRead = false)

    internal constructor(
        context: Context,
        deferInitialSessionRead: Boolean,
    ) : this(
        appContextOrNull = context.applicationContext,
        records = PrivateRecords(context),
        ioDispatcher = Dispatchers.IO,
        clockMs = System::currentTimeMillis,
        authenticateUrl = WORKOS_AUTHENTICATE_URL,
        onKeepAliveChanged = { active ->
            val app = context.applicationContext
            if (active) SessionKeepAliveWorker.ensureScheduled(app)
            else SessionKeepAliveWorker.cancel(app)
        },
        deferInitialSessionRead = deferInitialSessionRead,
    )

    internal val appContext: Context
        get() = requireNotNull(appContextOrNull)

    internal val application: Context
        get() = requireNotNull(appContextOrNull)

    open class SignInRequired : Exception("Sign-in required")

    class GuestExpired : SignInRequired()

    private val callback = "co.fallsoft.vipi://auth/callback"
    private val coordinator: StoreCoordinator by
        lazy(LazyThreadSafetyMode.PUBLICATION) {
            storeCoordinators.getOrPut(records.storeKey) { StoreCoordinator() }
        }
    internal var generation: UUID
        get() = coordinator.generation.get()
        set(value) {
            coordinator.generation.set(value)
        }

    internal class ExchangeFailure(val status: Int) :
        IOException("Sign-in service unavailable (HTTP $status)")

    private data class CachedAccessToken(
        val generation: UUID,
        val tokenRevision: Long,
        val userID: String,
        val token: String,
    )

    private class StoreCoordinator {
        val generation = AtomicReference(UUID.randomUUID())
        val tokenRevision = AtomicLong(0L)
        val lastRefreshEpochMs = AtomicLong(0L)
        val lastSkewedRefresh = AtomicReference<Pair<String, Long>?>(null)
        val refreshFlightLock = Mutex()
        val sessionStateLock = Any()
    }

    private val cachedToken = AtomicReference<CachedAccessToken?>(null)
    internal val publicHTTP: OkHttpClient = VipiHttpClients.authClient
    internal val authRequestTag = Any()

    @Volatile private var deferredSessionReadActive: Boolean = deferInitialSessionRead
    @Volatile private var initialUserModified: Boolean = false
    private var _userID by
        mutableStateOf(if (deferInitialSessionRead) null else readPersistedSessionUserId(records))
    var userID: String?
        get() = _userID
        internal set(value) {
            initialUserModified = true
            _userID = value
        }

    var isGuest by
        mutableStateOf(
            if (deferInitialSessionRead) false
            else GuestSessionStore.isPersistedGuestSession(records)
        )
        internal set

    var guestExpired by mutableStateOf(false)
        internal set

    internal var guestSessionApi: GuestSessionApi = GuestSessionApi()
    internal var guestClaimHandler: (suspend (JSONObject, String, IdentityAuthority) -> Boolean)? =
        null

    init {
        if (!deferInitialSessionRead && _userID != null) {
            CellRoutingStore.hydrateFromRecords(records)
        }
    }

    internal fun readPersistedSessionUserIdOrNull(): String? = readPersistedSessionUserId(records)

    internal fun applyDeferredInitialUserId(
        persistedUserId: String?,
        persistedHomeCell: String? = null,
    ) {
        if (!deferredSessionReadActive) return
        deferredSessionReadActive = false
        if (!initialUserModified && _userID == null) {
            _userID = persistedUserId
            isGuest = GuestSessionStore.isPersistedGuestSession(records)
            if (_userID != null) {
                CellRoutingStore.setActivePinnedUrl(persistedHomeCell)
            }
        }
    }

    var busy by mutableStateOf(false)
        internal set

    var error by mutableStateOf<String?>(null)
        internal set

    var signInRevision by mutableStateOf(0)
        internal set

    var suggestedDisplayName by mutableStateOf<String?>(null)
        internal set

    internal fun activateLinkedSubject(nextUser: String) {
        generation = UUID.randomUUID()
        userID = nextUser
        signInRevision++
        onKeepAliveChanged(true)
    }

    internal val canLinkFallsoft: Boolean
        get() {
            // Observe successful same-user reauthentication/activation as well.
            signInRevision
            if (isGuest) return false
            return runCatching {
                    records.read("session")?.let {
                        !GuestSessionStore.isGuestSessionRecord(it) &&
                            IdentityAuthority.read(it) == IdentityAuthority.VIPI_PRODUCTION &&
                            it.getString("userID") == userID
                    } == true
                }
                .onFailure { failure ->
                    logAuthWarn("link_eligibility_read_failed:${failure.javaClass.simpleName}")
                }
                .getOrDefault(false)
        }

    internal var qualificationSignInLaunch: ((Uri) -> Unit)? = null
        set(value) {
            check(BuildConfig.DEBUG)
            field = value
        }

    private fun readSessionRecoveringKeyStore(): JSONObject? =
        try {
            records.read("session")
        } catch (failure: Exception) {
            if (
                PrivateRecords.isUnrecoverableKeyStoreFailure(failure) &&
                    records.recoverLostKeyStore()
            ) {
                userID = null
                cachedToken.set(null)
                null
            } else {
                throw failure
            }
        }

    private fun writeRecordRecoveringKeyStore(name: String, value: JSONObject) {
        try {
            records.write(name, value)
        } catch (failure: Exception) {
            if (
                PrivateRecords.isUnrecoverableKeyStoreFailure(failure) &&
                    records.recoverLostKeyStore()
            ) {
                if (name != "session") {
                    userID = null
                    cachedToken.set(null)
                }
                records.write(name, value)
            } else {
                throw failure
            }
        }
    }

    internal fun launchSignIn(
        context: Context,
        authority: IdentityAuthority,
        expectedUser: String?,
        provider: SignInProvider,
        link: IdentityLinkIntent? = null,
        sourceLink: IdentityLinkIntent? = null,
        forceFreshPrompt: Boolean = provider == SignInProvider.EMAIL,
        loginHint: String? = null,
        guestClaim: Boolean = false,
    ) {
        val start = PublicClient.create(authority.clientID).getAuthorizationUrlWithPkce(callback)
        val pending =
            authority.tag(
                JSONObject()
                    .put("state", start.state)
                    .put("verifier", start.codeVerifier)
                    .put("createdAt", System.currentTimeMillis())
                    .put("expectedUser", expectedUser)
            )
        if (guestClaim) pending.put("guestClaim", true)
        link?.let { pending.put("link", it.json()) }
        sourceLink?.let { pending.put("sourceLink", it.json()) }
        writeRecordRecoveringKeyStore("pending-sign-in", pending)
        val forceFresh = runCatching {
            records.read(RECORD_FORCE_FRESH_AUTH)?.optBoolean("required") == true
        }
            .onFailure { failure ->
                logAuthWarn("force_fresh_read_failed:${failure.javaClass.simpleName}")
            }
            .getOrDefault(false)
        val url =
            signInAuthorizationURL(
                start.url,
                provider,
                reauthenticate = expectedUser != null || link != null || forceFresh,
                forceFreshPrompt = forceFreshPrompt || provider == SignInProvider.EMAIL,
                loginHint = loginHint,
            )
        qualificationSignInLaunch?.let {
            check(BuildConfig.DEBUG)
            it(url)
            return
        }
        val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
        if (context !is Activity) tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        tab.launchUrl(context, url)
    }

    fun signIn(
        context: Context,
        expectedUser: String? = null,
        provider: SignInProvider = SignInProvider.EMAIL,
        loginHint: String? = null,
        forceFreshPrompt: Boolean = provider == SignInProvider.EMAIL,
    ) {
        if (busy) return
        error = null
        try {
            val saved = readSessionRecoveringKeyStore()
            val savedIsGuest = saved != null && GuestSessionStore.isGuestSessionRecord(saved)
            val claimGuest = savedIsGuest && expectedUser == null
            val authority =
                if (savedIsGuest) IdentityAuthority.configured(BuildConfig.WORKOS_CLIENT_ID)
                else
                    IdentityAuthority.forSignIn(
                        saved?.let { IdentityAuthority.read(it) },
                        expectedUser != null,
                        BuildConfig.WORKOS_CLIENT_ID,
                    )
            if (saved != null) require(saved.getString("userID") == userID)
            val boundUser = if (claimGuest) null else (expectedUser ?: userID)
            launchSignIn(
                context,
                authority,
                boundUser,
                provider,
                forceFreshPrompt = forceFreshPrompt || provider == SignInProvider.EMAIL,
                loginHint = loginHint,
                guestClaim = claimGuest,
            )
        } catch (failure: Exception) {
            logAuthWarn("sign_in_launch_failed:${failure.javaClass.simpleName}")
            runCatching { records.remove("pending-sign-in") }
                .onFailure { cleanupFailure ->
                    logAuthWarn(
                        "pending_sign_in_clear_failed:${cleanupFailure.javaClass.simpleName}"
                    )
                }
            error = appContext.getString(R.string.auth_open_browser_failed)
        }
    }

    internal fun clearPendingClaimAuthState() {
        error = null
        suggestedDisplayName = null
        runCatching { records.remove("pending-sign-in") }
            .onFailure { cleanupFailure ->
                logAuthWarn("pending_sign_in_clear_failed:${cleanupFailure.javaClass.simpleName}")
            }
    }

    /** Explicit migration only; ordinary sign-in never links or replaces accounts. */
    internal fun beginFallsoftLink(context: Context, accountID: UUID, device: DeviceCredential) =
        startFallsoftLinkFlow(context, accountID, device)

    suspend fun complete(uri: Uri) {
        val intent = consumeSignIn(uri) ?: return
        try {
            val current = requireNotNull(records.read("session"))
            require(
                IdentityAuthority.read(current) == IdentityAuthority.VIPI_PRODUCTION &&
                    current.getString("userID") == intent.oldUserID &&
                    userID == intent.oldUserID
            )
            launchSignIn(
                appContext,
                IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                null,
                SignInProvider.EMAIL,
                link = intent,
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            logAuthWarn("link_launch_failed:${failure.javaClass.simpleName}")
            records.remove("pending-sign-in")
            error = appContext.getString(R.string.auth_open_browser_failed)
        }
    }

    private suspend fun dispatchGuestClaimCallback(
        result: JSONObject,
        resultUser: String,
        authority: IdentityAuthority,
    ) {
        val handler = guestClaimHandler
        if (handler == null) {
            error = appContext.getString(R.string.auth_verify_failed)
        } else {
            handler(result, resultUser, authority)
        }
    }

    private fun isValidAuthCallbackUri(uri: Uri): Boolean =
        uri.scheme == "co.fallsoft.vipi" &&
            uri.host == "auth" &&
            uri.path == "/callback" &&
            uri.port == -1 &&
            uri.userInfo == null &&
            uri.fragment == null

    private suspend fun consumeSignIn(uri: Uri): IdentityLinkIntent? {
        if (!isValidAuthCallbackUri(uri) || busy) return null
        busy = true
        error = null
        var stage = "pending-state"
        try {
            val pending = records.read("pending-sign-in") ?: return null
            // Consume before any suspension; a second callback cannot exchange the same verifier.
            records.remove("pending-sign-in")
            val authority = IdentityAuthority.read(pending)
            val sourceLink = pending.optJSONObject("sourceLink")?.let(IdentityLinkIntent::parse)
            require(
                sourceLink == null ||
                    (!pending.has("link") &&
                        authority == IdentityAuthority.VIPI_PRODUCTION &&
                        pending.optString("expectedUser") == sourceLink.oldUserID)
            )
            stage = "callback-age"
            val ageMs = System.currentTimeMillis() - pending.getLong("createdAt")
            if (ageMs >= 600_000) {
                error = appContext.getString(R.string.sign_in_attempt_expired)
                return null
            }
            require(ageMs >= 0)
            stage = "callback-state"
            require(uri.getQueryParameters("state").singleOrNull() == pending.getString("state"))
            stage = "callback-code"
            val code =
                requireNotNull(
                    uri.getQueryParameters("code").singleOrNull()?.takeIf { it.isNotBlank() }
                )
            val started = generation
            stage = "public-pkce-exchange"
            // WorkOS Android 0.4.0's PublicClient serializes client_secret="".
            // Public PKCE must omit that field; the provider rejects it with 422.
            // Exchange once, using the original browser flow's saved verifier.
            val result =
                exchange(
                    JSONObject()
                        .put("client_id", authority.clientID)
                        .put("grant_type", "authorization_code")
                        .put("code", code)
                        .put("code_verifier", pending.getString("verifier"))
                )
            val resultUser = result.getJSONObject("user").getString("id")
            stage = "account-binding"
            if (started != generation) throw SignInRequired()
            pending.optJSONObject("link")?.let { link ->
                require(authority == IdentityAuthority.FALLSOFT_VIPI_PRODUCTION)
                val intent = IdentityLinkIntent.parse(link)
                require(
                    intent.expectedSharedUser == null || intent.expectedSharedUser == resultUser
                )
                val current = requireNotNull(records.read("session"))
                require(
                    IdentityAuthority.read(current) == IdentityAuthority.VIPI_PRODUCTION &&
                        current.getString("userID") == intent.oldUserID &&
                        userID == intent.oldUserID
                )
                val journal =
                    IdentityLinkJournal(intent, sessionRecord(result, resultUser, authority))
                records.write("pending-identity-link", journal.json())
                finishFallsoftLink(journal, started)
                return null
            }
            if (pending.optBoolean("guestClaim", false) || isGuest) {
                dispatchGuestClaimCallback(result, resultUser, authority)
                return null
            }
            if (pending.has("expectedUser") && pending.getString("expectedUser") != resultUser) {
                error = appContext.getString(R.string.auth_same_account_required)
                return null
            }
            val nextRecord = sessionRecord(result, resultUser, authority)
            stage = "private-session-save"
            if (!commitInteractiveSession(started, resultUser, authority, nextRecord)) {
                error = appContext.getString(R.string.auth_same_account_required)
                return null
            }
            if (sourceLink != null) return sourceLink
        } catch (error: CancellationException) {
            throw error
        } catch (failure: Exception) {
            // Debug qualification gets a bounded category, never exception text,
            // callback URLs, authorization codes, tokens or provider payloads.
            if (BuildConfig.DEBUG)
                Log.w(
                    "VipiAuth",
                    "Sign-in failed at $stage (${failure.javaClass.simpleName}, HTTP ${(failure as? ExchangeFailure)?.status ?: 0})",
                )
            error = appContext.getString(R.string.auth_verify_failed)
        } finally {
            busy = false
        }
        return null
    }

    internal suspend fun commitInteractiveSession(
        started: UUID,
        resultUser: String,
        authority: IdentityAuthority,
        nextRecord: JSONObject,
    ): Boolean {
        var mismatch = false
        var erasedSpeech = false
        withContext(NonCancellable) {
            while (true) {
                val needsSpeechErase =
                    synchronized(coordinator.sessionStateLock) {
                        if (started != generation) throw SignInRequired()
                        val existing = readSessionRecoveringKeyStore()
                        if (
                            existing != null &&
                                (IdentityAuthority.read(existing) != authority ||
                                    existing.getString("userID") != resultUser)
                        ) {
                            mismatch = true
                            return@synchronized false
                        }
                        if (!erasedSpeech && userID != resultUser) {
                            return@synchronized true
                        }
                        if (userID != resultUser) {
                            CellRoutingStore.clear(records)
                            ServerClock.shared.reset()
                        }
                        writeRecordRecoveringKeyStore("session", nextRecord)
                        suspendRunCatching { records.remove(RECORD_FORCE_FRESH_AUTH) }
                            .onFailure { failure ->
                                logAuthWarn(
                                    "force_fresh_clear_failed:${failure.javaClass.simpleName}"
                                )
                            }
                        val access = nextRecord.getString("accessToken")
                        recordRefreshTimestamp(access)
                        val nextGen = UUID.randomUUID()
                        generation = nextGen
                        val rev = coordinator.tokenRevision.incrementAndGet()
                        cachedToken.set(CachedAccessToken(nextGen, rev, resultUser, access))
                        userID = resultUser
                        signInRevision++
                        false
                    }
                if (mismatch || !needsSpeechErase) break
                // Erase private speech strictly outside sessionStateLock so UI/BroadcastReceiver
                // teardown can never deadlock or run while holding auth state locks.
                appContextOrNull?.let { ctx ->
                    PrivateSpeechCache.erase(ctx)
                    runCleanupStep("custom_sound_channels") {
                        CustomSoundChannelManager.wipeAllDynamicChannels(ctx)
                    }
                    runCleanupStep("custom_sound_files") { CustomSoundStore.wipeAllLocalFiles(ctx) }
                    runCleanupStep("studio_phrases_switch") {
                        co.fallsoft.vipi.immersion.StudioPhrasesStore.clearForAccountSwitch(ctx)
                    }
                    runCleanupStep("mirror_vault_switch") {
                        co.fallsoft.vipi.mirror.MirrorLocalVault.clearForAccountSwitch(ctx)
                    }
                }
                erasedSpeech = true
            }
        }
        if (mismatch) return false
        onKeepAliveChanged(true)
        return true
    }

    internal suspend fun resumeFallsoftLink() = resumePendingFallsoftLink()

    internal var qualificationLinkRequest:
        (suspend (String, String, JSONObject?, String, DeviceCredential) -> JSONObject)? =
        null
        set(value) {
            check(BuildConfig.DEBUG)
            field = value
        }

    suspend fun accessToken(expectedUser: String, rejected: String? = null): String {
        currentCoroutineContext().ensureActive()
        val cached = cachedToken.get()
        if (
            cached != null &&
                cached.generation == generation &&
                cached.tokenRevision == coordinator.tokenRevision.get() &&
                cached.userID == expectedUser &&
                (userID == null || userID == expectedUser) &&
                (rejected == null || cached.token != rejected)
        ) {
            val nowMs = clockMs()
            val needsRefresh =
                !isRecentSkewedRefresh(cached.token, nowMs) &&
                    isJwtExpiredOrExpiringSoon(cached.token, nowMs / 1000L)
            if (!needsRefresh) return cached.token
        }
        return authScope
            .async(ioDispatcher) {
                coordinator.refreshFlightLock.withLock {
                    val (started, current, authority, token) =
                        synchronized(coordinator.sessionStateLock) {
                            val gen = generation
                            val rev = coordinator.tokenRevision.get()
                            val saved = records.read("session") ?: throw SignInRequired()
                            val savedIsGuest = GuestSessionStore.isGuestSessionRecord(saved)
                            val auth = if (savedIsGuest) null else IdentityAuthority.read(saved)
                            if (
                                saved.getString("userID") != expectedUser ||
                                    (userID != null && userID != expectedUser)
                            )
                                throw SignInRequired()
                            val savedToken = saved.getString("accessToken")
                            cachedToken.set(CachedAccessToken(gen, rev, expectedUser, savedToken))
                            Snapshot(gen, saved, auth, savedToken)
                        }
                    val nowMs = clockMs()
                    val skipSkewLoop = isRecentSkewedRefresh(token, nowMs)
                    val shouldRefresh =
                        (rejected != null && token == rejected) ||
                            (rejected == null &&
                                !skipSkewLoop &&
                                isJwtExpiredOrExpiringSoon(token, nowMs / 1000L))
                    if (!shouldRefresh) return@withLock token
                    refreshSessionLocked(started, expectedUser, authority, current)
                        .getString("accessToken")
                }
            }
            .await()
    }

    private data class Snapshot(
        val started: UUID,
        val current: JSONObject,
        val authority: IdentityAuthority?,
        val token: String,
    )

    suspend fun refreshSessionIfNeeded(
        expectedUser: String,
        maxAgeMs: Long = DEFAULT_KEEP_ALIVE_AGE_MS,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        return authScope
            .async(ioDispatcher) {
                coordinator.refreshFlightLock.withLock {
                    val snapshot =
                        synchronized(coordinator.sessionStateLock) {
                            val gen = generation
                            val saved = records.read("session") ?: return@synchronized null
                            val auth =
                                if (GuestSessionStore.isGuestSessionRecord(saved)) {
                                    null
                                } else {
                                    suspendRunCatching { IdentityAuthority.read(saved) }
                                        .onFailure { failure ->
                                            logAuthWarn(
                                                "refresh_authority_invalid:${failure.javaClass.simpleName}"
                                            )
                                        }
                                        .getOrNull() ?: return@synchronized null
                                }
                            if (
                                saved.getString("userID") != expectedUser ||
                                    (userID != null && userID != expectedUser)
                            )
                                return@synchronized null
                            Snapshot(gen, saved, auth, saved.getString("accessToken"))
                        } ?: return@withLock false
                    val nowMs = clockMs()
                    val savedRefreshedAt = snapshot.current.optLong("refreshedAtMs", 0L)
                    val lastRefreshed =
                        if (savedRefreshedAt > 0L) savedRefreshedAt
                        else coordinator.lastRefreshEpochMs.get()
                    val ageExceeded = lastRefreshed <= 0L || (nowMs - lastRefreshed) >= maxAgeMs
                    val expiredOrExpiring =
                        !isRecentSkewedRefresh(snapshot.token, nowMs) &&
                            isJwtExpiredOrExpiringSoon(snapshot.token, nowMs / 1000L)
                    if (!ageExceeded && !expiredOrExpiring) return@withLock true
                    try {
                        refreshSessionLocked(
                            snapshot.started,
                            expectedUser,
                            snapshot.authority,
                            snapshot.current,
                        )
                        true
                    } catch (_: SignInRequired) {
                        false
                    }
                }
            }
            .await()
    }

    private fun isRecentSkewedRefresh(token: String, nowMs: Long): Boolean {
        val skewed = coordinator.lastSkewedRefresh.get() ?: return false
        return skewed.first == token && (nowMs - skewed.second) in 0L until 60_000L
    }

    private fun recordRefreshTimestamp(accessToken: String, nowMs: Long = clockMs()) {
        coordinator.lastRefreshEpochMs.set(nowMs)
        if (isJwtExpiredOrExpiringSoon(accessToken, nowMs / 1000L)) {
            coordinator.lastSkewedRefresh.set(accessToken to nowMs)
        } else {
            coordinator.lastSkewedRefresh.set(null)
        }
    }

    private suspend fun refreshGuestSessionLocked(
        started: UUID,
        expectedUser: String,
    ): JSONObject {
        val currentGuest = GuestSessionStore.load(records)
        if (currentGuest == null || currentGuest.subject != expectedUser) throw GuestExpired()
        val outcome =
            try {
                guestSessionApi.refreshSession(currentGuest)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (generation != started) throw SignInRequired()
                throw failure
            }
        return when (outcome) {
            is GuestRefreshOutcome.Refreshed ->
                synchronized(coordinator.sessionStateLock) {
                    if (
                        generation != started ||
                            records.read("session") == null ||
                            (userID != null && userID != expectedUser)
                    ) {
                        throw SignInRequired()
                    }
                    val updated =
                        currentGuest.copy(
                            accessToken = outcome.accessToken,
                            accessExpiresAtIso = outcome.expiresAtIso,
                            expiresAtIso = outcome.guestExpiresAtIso,
                        )
                    GuestSessionStore.save(records, updated)
                    val next = GuestSessionStore.buildSessionJson(updated, clockMs())
                    records.write("session", next)
                    recordRefreshTimestamp(outcome.accessToken)
                    val rev = coordinator.tokenRevision.incrementAndGet()
                    cachedToken.set(
                        CachedAccessToken(started, rev, expectedUser, outcome.accessToken)
                    )
                    next
                }
            GuestRefreshOutcome.Expired -> {
                guestExpired = true
                throw GuestExpired()
            }
            GuestRefreshOutcome.AccountDeleted -> throw SignInRequired()
            is GuestRefreshOutcome.Failed ->
                if (outcome.code == "device_revoked") throw SignInRequired()
                else throw ExchangeFailure(outcome.status)
        }
    }

    private suspend fun refreshSessionLocked(
        started: UUID,
        expectedUser: String,
        authority: IdentityAuthority?,
        current: JSONObject,
    ): JSONObject {
        if (authority == null) {
            return refreshGuestSessionLocked(started, expectedUser)
        }
        val refreshToken =
            current
                .takeIf { !it.isNull("refreshToken") }
                ?.optString("refreshToken", "")
                ?.takeIf { it.isNotBlank() } ?: throw SignInRequired()
        // The pinned Android SDK has no public-client refresh helper. Use
        // WorkOS's public refresh endpoint without any client secret.
        val result =
            try {
                exchange(
                    JSONObject()
                        .put("client_id", authority.clientID)
                        .put("grant_type", "refresh_token")
                        .put("refresh_token", refreshToken)
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (generation != started) throw SignInRequired()
                throw failure
            }
        return synchronized(coordinator.sessionStateLock) {
            if (
                generation != started ||
                    records.read("session") == null ||
                    (userID != null && userID != expectedUser) ||
                    result.getJSONObject("user").getString("id") != expectedUser
            )
                throw SignInRequired()
            val next = sessionRecord(result, expectedUser, authority)
            records.write("session", next)
            val nextToken = next.getString("accessToken")
            recordRefreshTimestamp(nextToken)
            val rev = coordinator.tokenRevision.incrementAndGet()
            cachedToken.set(CachedAccessToken(started, rev, expectedUser, nextToken))
            next
        }
    }

    internal suspend fun refreshCandidateRecord(candidate: JSONObject): JSONObject {
        val authority = IdentityAuthority.read(candidate)
        val subject = candidate.getString("userID")
        val refreshToken =
            candidate
                .takeIf { !it.isNull("refreshToken") }
                ?.optString("refreshToken", "")
                ?.takeIf { it.isNotBlank() } ?: throw SignInRequired()
        return authScope
            .async(ioDispatcher) {
                coordinator.refreshFlightLock.withLock {
                    val result =
                        exchange(
                            JSONObject()
                                .put("client_id", authority.clientID)
                                .put("grant_type", "refresh_token")
                                .put("refresh_token", refreshToken)
                        )
                    if (result.getJSONObject("user").getString("id") != subject)
                        throw SignInRequired()
                    sessionRecord(result, subject, authority)
                }
            }
            .await()
    }

    internal suspend fun commitLinkedSession(
        started: UUID,
        expectedOldUser: String,
        nextUser: String,
        candidate: JSONObject,
    ) {
        withContext(NonCancellable) {
            synchronized(coordinator.sessionStateLock) {
                if (generation != started || userID != expectedOldUser) throw SignInRequired()
                records.write("session", candidate)
                val saved = requireNotNull(records.read("session"))
                require(
                    IdentityAuthority.read(saved) == IdentityAuthority.FALLSOFT_VIPI_PRODUCTION &&
                        saved.getString("userID") == nextUser &&
                        saved.getString("accessToken") == candidate.getString("accessToken") &&
                        saved.getString("refreshToken") == candidate.getString("refreshToken")
                )
                val nextToken = saved.getString("accessToken")
                recordRefreshTimestamp(nextToken)
                activateLinkedSubject(nextUser)
                val rev = coordinator.tokenRevision.incrementAndGet()
                cachedToken.set(CachedAccessToken(generation, rev, nextUser, nextToken))
            }
        }
    }

    internal var qualificationExchange: (suspend (JSONObject) -> JSONObject)? = null
        set(value) {
            check(BuildConfig.DEBUG)
            field = value
        }

    private suspend fun exchange(fields: JSONObject): JSONObject =
        withContext(ioDispatcher) {
            qualificationExchange?.let {
                check(BuildConfig.DEBUG)
                return@withContext it(fields)
            }
            require(
                authenticateUrl == WORKOS_AUTHENTICATE_URL ||
                    (BuildConfig.DEBUG && authenticateUrl.startsWith("http://127.0.0.1:"))
            )
            val body = fields.toString().toRequestBody("application/json".toMediaType())
            publicHTTP
                .newCall(
                    Request.Builder()
                        .url(authenticateUrl)
                        .tag(authRequestTag)
                        .header("Accept", "application/json")
                        .header("User-Agent", "Vipi/${BuildConfig.VERSION_NAME} (Android)")
                        .post(body)
                        .build()
                )
                .execute()
                .use { response ->
                    val source = response.body?.source()
                    val rawBody =
                        if (source != null) {
                            source.request(65_537)
                            require(source.buffer.size <= 65_536)
                            source.readUtf8()
                        } else ""
                    parseWorkOsExchangeResponse(response.code, rawBody)
                }
        }

    internal fun sessionRecord(
        result: JSONObject,
        subject: String,
        authority: IdentityAuthority,
    ): JSONObject {
        require(subject.startsWith("user_") && subject.length <= 128)
        require(!result.isNull("access_token") && !result.isNull("refresh_token"))
        val access =
            result.getString("access_token").also {
                require(it.isNotBlank() && it.length <= 32_768)
            }
        val refresh =
            result.getString("refresh_token").also {
                require(it.isNotBlank() && it.length <= 16_384)
            }
        extractSuggestedDisplayName(result)?.let { suggestedDisplayName = it }
        return authority.tag(
            JSONObject()
                .put("userID", subject)
                .put("accessToken", access)
                .put("refreshToken", refresh)
                .put("refreshedAtMs", clockMs())
        )
    }

    internal fun runIfSessionUnchanged(
        expectedRevision: Int,
        expectedUser: String?,
        block: () -> Unit,
    ): Boolean =
        synchronized(coordinator.sessionStateLock) {
            if (signInRevision != expectedRevision || userID != expectedUser) {
                return@synchronized false
            }
            block()
            true
        }

    internal fun activateGuestSession(record: GuestSessionRecord) {
        ServerClock.shared.reset()
        synchronized(coordinator.sessionStateLock) {
            val nextGen = UUID.randomUUID()
            generation = nextGen
            val sessionJson = GuestSessionStore.buildSessionJson(record, clockMs())
            GuestSessionStore.save(records, record)
            records.write("session", sessionJson)
            CellRoutingStore.clear(records)
            recordRefreshTimestamp(record.accessToken)
            val rev = coordinator.tokenRevision.incrementAndGet()
            cachedToken.set(CachedAccessToken(nextGen, rev, record.subject, record.accessToken))
            userID = record.subject
            isGuest = true
            guestExpired = false
            signInRevision++
        }
        onKeepAliveChanged(false)
    }

    internal fun commitClaimedGuestSession(
        workOsUser: String,
        nextRecord: JSONObject,
        guestSubject: String,
    ) {
        ServerClock.shared.reset()
        synchronized(coordinator.sessionStateLock) {
            val nextGen = UUID.randomUUID()
            generation = nextGen
            records.write("session", nextRecord)
            GuestSessionStore.remove(records)
            val access = nextRecord.getString("accessToken")
            recordRefreshTimestamp(access)
            val rev = coordinator.tokenRevision.incrementAndGet()
            cachedToken.set(CachedAccessToken(nextGen, rev, workOsUser, access))
            userID = workOsUser
            isGuest = false
            guestExpired = false
            signInRevision++
            val oldHash = sha256Hex(guestSubject)
            runCatching { records.remove("profile-$oldHash") }
        }
        onKeepAliveChanged(true)
    }

    internal fun commitExistingAccountOverGuest(
        workOsUser: String,
        nextRecord: JSONObject,
        guestSubject: String,
    ) {
        ServerClock.shared.reset()
        synchronized(coordinator.sessionStateLock) {
            val nextGen = UUID.randomUUID()
            generation = nextGen
            records.write("session", nextRecord)
            GuestSessionStore.remove(records)
            records.remove("pending-sign-in")
            CellRoutingStore.clear(records)
            val access = nextRecord.getString("accessToken")
            recordRefreshTimestamp(access)
            val rev = coordinator.tokenRevision.incrementAndGet()
            cachedToken.set(CachedAccessToken(nextGen, rev, workOsUser, access))
            userID = workOsUser
            isGuest = false
            guestExpired = false
            signInRevision++
            val oldHash = sha256Hex(guestSubject)
            runCatching { records.remove("profile-$oldHash") }
        }
        onKeepAliveChanged(true)
    }

    private fun sha256Hex(value: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    internal fun isCurrentAccount(expected: String): Boolean = runCatching {
        records.read("session")?.let {
            if (!GuestSessionStore.isGuestSessionRecord(it)) IdentityAuthority.read(it)
            it.getString("userID") == expected
        } == true
    }
        .onFailure { failure ->
            logAuthWarn("current_account_check_failed:${failure.javaClass.simpleName}")
        }
        .getOrDefault(false)

    internal fun peekCurrentAccessToken(expectedUser: String): String? =
        synchronized(coordinator.sessionStateLock) {
            if (userID != null && userID != expectedUser) return@synchronized null
            val cached = cachedToken.get()
            if (
                cached != null &&
                    cached.generation == generation &&
                    cached.tokenRevision == coordinator.tokenRevision.get() &&
                    cached.userID == expectedUser
            ) {
                return@synchronized cached.token
            }
            runCatching {
                records
                    .read("session")
                    ?.takeIf {
                        if (!GuestSessionStore.isGuestSessionRecord(it)) IdentityAuthority.read(it)
                        it.optString("userID") == expectedUser
                    }
                    ?.optString("accessToken")
                    ?.takeIf { it.isNotBlank() }
            }
                .onFailure { failure ->
                    logAuthWarn("peek_token_failed:${failure.javaClass.simpleName}")
                }
                .getOrNull()
        }

    internal fun markForceFreshAuthNextSignIn() {
        runCatching {
            writeRecordRecoveringKeyStore(
                RECORD_FORCE_FRESH_AUTH,
                JSONObject().put("required", true),
            )
        }
            .onFailure { failure ->
                logAuthWarn("force_fresh_write_failed:${failure.javaClass.simpleName}")
            }
    }

    fun signOutLocally() {
        ServerClock.shared.reset()
        co.fallsoft.vipi.immersion.ImmersionQuotaStore.wipeAllLiveControllers(
            context = appContextOrNull,
            trigger = co.fallsoft.vipi.quota.QuotaErasureTrigger.SIGN_OUT,
        )
        // Bump generation immediately and cancel in-flight HTTP calls without blocking Main/UI on
        // network I/O; sessionStateLock is never held across network calls and guarantees zero
        // session resurrection against any concurrent refresh commit.
        generation = UUID.randomUUID()
        coordinator.tokenRevision.incrementAndGet()
        SessionKeepAliveWorker.invalidatePendingSchedule()
        cachedToken.set(null)
        VipiHttpClients.cancelByTag(publicHTTP, authRequestTag)
        synchronized(coordinator.sessionStateLock) {
            generation = UUID.randomUUID()
            coordinator.tokenRevision.incrementAndGet()
            cachedToken.set(null)
            coordinator.lastRefreshEpochMs.set(0L)
            coordinator.lastSkewedRefresh.set(null)
            records.remove("session")
            records.remove(GuestSessionStore.RECORD_NAME)
            records.remove("pending-sign-in")
            records.remove("pending-identity-link")
            CellRoutingStore.clear(records)
            userID = null
            isGuest = false
            guestExpired = false
            suggestedDisplayName = null
            signInRevision++
        }
        markForceFreshAuthNextSignIn()
        appContextOrNull?.let { ctx ->
            MessageReminderWorker.cancelAll(ctx)
            CallMeReminderWorker.cancelAll(ctx)
            DeferredAlertScheduler.cancelAll(ctx)
            PushDelivery.cancel(ctx)
            PushDelivery.clearPushRegistered(ctx)
            runCleanupStep("custom_sound_channels") {
                CustomSoundChannelManager.wipeAllDynamicChannels(ctx)
            }
            runCleanupStep("custom_sound_files") { CustomSoundStore.wipeAllLocalFiles(ctx) }
            HistoryTransferFiles.sweepStranded(ctx)
            PrivateSpeechCache.erase(ctx)
            co.fallsoft.vipi.immersion.NativePronunciationStore.clearTransientCache(ctx)
            runCleanupStep("studio_phrases") {
                co.fallsoft.vipi.immersion.StudioPhrasesStore.clearForAccountSwitch(ctx)
            }
            runCleanupStep("mirror_vault") {
                co.fallsoft.vipi.mirror.MirrorLocalVault.clearForAccountSwitch(ctx)
            }
            runCleanupStep("grammar_packs") {
                co.fallsoft.vipi.immersion.GrammarPackStore.deleteAll(ctx)
            }
            AttachmentRepository.cleanupAllTransientCaches(ctx)
            runCleanupStep("share_inbox_wipe") {
                co.fallsoft.vipi.media.ShareInboxStorage.wipeAll(ctx)
            }
            runCleanupStep("share_shortcuts_wipe") {
                co.fallsoft.vipi.app.ShareDirectShortcuts.clearAllShortcuts(ctx)
            }
            runCleanupStep("voice_caption_prefs") {
                VoiceCaptionOptInPrefs.clearForAccountErase(ctx)
            }
            runCleanupStep("wave6b_erase") { Wave6BChatHooks.onAccountEraseLocal(ctx) }
            clearWebViewLocalData(ctx)
        }
        Wave6BChatHooks.bumpGlobalPurgeEpochs()
        LocalPhotoVision.evictAsync()
        ChatMediaDrawerStore.bumpGlobalPurgeEpoch()
        PhotoVisionCache.bumpGlobalPurgeEpoch()
        runCleanupStep("drawer_thumbs") { DrawerThumbnailCache.clear() }
        runCleanupStep("link_thumbs") { LinkThumbnailCache.clear() }
        runCleanupStep("contact_avatars") { ContactAvatarCache.clear() }
        runCleanupStep("voice_note_playback") { VoiceNotePlaybackController.stopAndClearCurrent() }
        runCleanupStep("note_playback") { NotePlayback.stopAndClearCurrent() }
        VoiceCallController.onAccountSignedOutIfInitialized()
        onKeepAliveChanged(false)
    }

    companion object {
        internal const val RECORD_FORCE_FRESH_AUTH = "force-fresh-auth"
        internal const val PUSH_DEREGISTER_TIMEOUT_MS = 2_500L

        /**
         * Best-effort bounded `DELETE /v1/devices/push` on sign-out so offline logout never hangs
         * and never triggers deferred `FirebaseMessaging.deleteToken()`.
         */
        internal suspend fun deregisterDevicePushBounded(
            accessToken: String,
            device: DeviceCredential,
            endpoint: String = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
            timeoutMs: Long = PUSH_DEREGISTER_TIMEOUT_MS,
            client: OkHttpClient = VipiHttpClients.apiClient,
        ): Boolean {
            if (accessToken.isBlank()) return false
            return try {
                val resolvedEndpoint =
                    if (endpoint == CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL) {
                        CellRoutingStore.effectiveApiBaseUrl(endpoint)
                    } else {
                        endpoint
                    }
                val base = resolvedEndpoint.toHttpUrl()
                require(
                    base.encodedPath == "/" &&
                        base.query == null &&
                        base.fragment == null &&
                        base.username.isEmpty() &&
                        base.password.isEmpty()
                )
                require(
                    base.isHttps ||
                        (BuildConfig.DEBUG && base.scheme == "http" && base.host == "127.0.0.1")
                )
                val boundedMs = timeoutMs.coerceIn(500L, 3_000L)
                val url = base.newBuilder().encodedPath("/v1/devices/push").build()
                val request =
                    Request.Builder()
                        .url(url)
                        .delete()
                        .header("Accept", "application/json")
                        .header("Authorization", "Bearer $accessToken")
                        .header("X-Vipi-Device-ID", device.id.toString().lowercase(Locale.ROOT))
                        .header("X-Vipi-Device-Secret", device.secret)
                        .build()
                val boundedClient =
                    client
                        .newBuilder()
                        .followRedirects(false)
                        .followSslRedirects(false)
                        .connectTimeout(boundedMs, TimeUnit.MILLISECONDS)
                        .readTimeout(boundedMs, TimeUnit.MILLISECONDS)
                        .writeTimeout(boundedMs, TimeUnit.MILLISECONDS)
                        .callTimeout(boundedMs, TimeUnit.MILLISECONDS)
                        .build()
                withTimeoutOrNull(boundedMs) {
                    suspendCancellableCoroutine { continuation ->
                        val call = boundedClient.newCall(request)
                        continuation.invokeOnCancellation { call.cancel() }
                        call.enqueue(
                            object : Callback {
                                override fun onFailure(call: Call, e: IOException) {
                                    if (continuation.isActive) continuation.resume(false)
                                }

                                override fun onResponse(call: Call, response: Response) {
                                    val ok = response.use { it.isSuccessful }
                                    if (continuation.isActive) continuation.resume(ok)
                                }
                            }
                        )
                    }
                } ?: false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                logAuthWarn("push_deregister_failed:${failure.javaClass.simpleName}")
                false
            }
        }

        internal fun extractSuggestedDisplayName(result: JSONObject): String? {
            val userObj = result.optJSONObject("user")
            val first =
                (userObj?.optString("first_name", "")?.takeIf { it.isNotBlank() }
                        ?: result.optString("first_name", ""))
                    .trim()
            val last =
                (userObj?.optString("last_name", "")?.takeIf { it.isNotBlank() }
                        ?: result.optString("last_name", ""))
                    .trim()
            val combined = listOf(first, last).filter { it.isNotEmpty() }.joinToString(" ").trim()
            return combined.takeIf { it.isNotEmpty() }
        }

        internal fun hasPersistedSession(context: Context): Boolean =
            readPersistedSessionUserId(PrivateRecords(context)) != null

        internal fun readPersistedSessionUserId(records: PrivateRecords): String? = runCatching {
            records.read("session")?.let {
                if (!GuestSessionStore.isGuestSessionRecord(it)) IdentityAuthority.read(it)
                it.getString("userID")
            }
        }
            .onFailure { failure ->
                logAuthWarn("session_init_read_failed:${failure.javaClass.simpleName}")
            }
            .getOrNull()

        private fun logAuthWarn(detail: String) {
            runCatching { Log.w("VipiAuth", detail) }
        }

        private inline fun runCleanupStep(step: String, block: () -> Unit) {
            runCatching(block).onFailure { failure ->
                logAuthWarn("cleanup_${step}_failed:${failure.javaClass.simpleName}")
            }
        }

        internal fun markForceFreshAuthNextSignIn(context: Context) {
            runCatching {
                PrivateRecords(context)
                    .write(RECORD_FORCE_FRESH_AUTH, JSONObject().put("required", true))
            }
                .onFailure { failure ->
                    logAuthWarn("force_fresh_write_failed:${failure.javaClass.simpleName}")
                }
        }

        internal fun clearWebViewLocalData(context: Context) {
            runCleanupStep("webview_cookies") {
                android.webkit.CookieManager.getInstance().apply {
                    removeAllCookies(null)
                    flush()
                }
            }
            runCleanupStep("webview_storage") {
                android.webkit.WebStorage.getInstance().deleteAllData()
            }
            val clearCacheOnMain = {
                runCleanupStep("webview_instance") {
                    val wv = android.webkit.WebView(context.applicationContext)
                    wv.clearCache(true)
                    wv.clearHistory()
                    wv.clearFormData()
                    wv.destroy()
                }
            }
            val mainLooper = runCatching { android.os.Looper.getMainLooper() }.getOrNull()
            if (mainLooper != null && android.os.Looper.myLooper() == mainLooper) {
                clearCacheOnMain()
            } else if (mainLooper != null) {
                android.os.Handler(mainLooper).post { clearCacheOnMain() }
            }
            runCleanupStep("webview_cache_dir") {
                java.io.File(context.applicationContext.cacheDir, "WebView").deleteRecursively()
            }
        }

        private const val WORKOS_AUTHENTICATE_URL =
            "https://api.workos.com/user_management/authenticate"
        internal const val DEFAULT_KEEP_ALIVE_AGE_MS = 12L * 60L * 60L * 1000L
        private val authScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val storeCoordinators = ConcurrentHashMap<String, StoreCoordinator>()
    }
}
