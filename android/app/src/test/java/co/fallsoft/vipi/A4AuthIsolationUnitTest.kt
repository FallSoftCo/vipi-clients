package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.ParcelFileDescriptor
import co.fallsoft.vipi.app.PendingGroupJoin
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.auth.DeviceRecovery
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.PendingInvitation
import co.fallsoft.vipi.chat.CallMeStore
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupInviteLinkPreview
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.media.NotePlayback
import co.fallsoft.vipi.media.PREF_VOICE_CAPTIONS_OPT_IN
import co.fallsoft.vipi.media.VoiceCaptionOptInPrefs
import co.fallsoft.vipi.media.VoiceNotePlayState
import co.fallsoft.vipi.media.VoiceNotePlaybackController
import co.fallsoft.vipi.media.VoiceNoteProximityAdapter
import co.fallsoft.vipi.media.VoiceNoteSpeedPolicy
import co.fallsoft.vipi.media.VoicePlaybackResumeStore
import co.fallsoft.vipi.notifications.InboxWorker
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.executeGuardedPushRegistration
import co.fallsoft.vipi.notifications.isPushRegistrationAllowed
import co.fallsoft.vipi.notifications.shouldPostFallbackAlert
import co.fallsoft.vipi.notifications.shouldPostInboxAlert
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Real-boundary JVM unit tests for Android Slice A4 (Auth, Sign-Out & A->B Account Isolation):
 * - Bounded `DELETE /v1/devices/push` on sign-out via real loopback HTTP (never hangs, zero
 *   `deleteToken()` calls, local credential wipe completes even when server hangs/fails)
 * - `InboxWorker` opt-in, generation, pending-deletion, and `isCurrentAccount` alert/fallback
 *   guards
 * - `executeGuardedPushRegistration` async race rejection across sign-out and A->B switch
 * - Full state wipe across `VoiceCaptionOptInPrefs`, `Wave6BChatHooks`,
 *   `VoiceNotePlaybackController`, `NotePlayback`, and `VipiModel.clearAccountUiState()`
 * - `PushDelivery.cancel(ctx)` epoch bump isolating pre-cancel work from fresh Account B requests
 * - `DeviceRecovery.commit` RC5 invariant preserving the 5 non-crypto UX prefs
 */
class A4AuthIsolationUnitTest {
    private val cancelledTags = CopyOnWriteArrayList<String>()

    @Before
    fun setUpWorkCanceller() {
        cancelledTags.clear()
        PushDelivery.debugWorkCanceller = { _, tag -> cancelledTags.add(tag) }
    }

    @After
    fun tearDownWorkCanceller() {
        PushDelivery.debugWorkCanceller = null
    }

    private class InMemoryKeyProvider : PrivateRecordKeyProvider {
        private val keys = ConcurrentHashMap<String, SecretKey>()

        override fun getKey(alias: String): SecretKey? = keys[alias]

        override fun generateKey(alias: String): SecretKey =
            KeyGenerator.getInstance("AES")
                .apply { init(256) }
                .generateKey()
                .also {
                    keys[alias] = it
                }
    }

    private class DiskRecordStorage : PrivateRecordStorage {
        override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

        override fun writeAtomic(
            baseFile: File,
            bytes: ByteArray,
            syncDirectory: () -> Unit,
        ) {
            baseFile.parentFile?.mkdirs()
            baseFile.writeBytes(bytes)
        }

        override fun syncDirectory(directory: File) = Unit
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        @Synchronized override fun getAll(): MutableMap<String, *> = data.toMutableMap()

        @Synchronized
        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        @Synchronized
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (data[key] as? MutableSet<String>) ?: defValues

        @Synchronized
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue

        @Synchronized
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue

        @Synchronized
        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        @Synchronized
        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        @Synchronized override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val pending = linkedMapOf<String, Any?>()
                private val removals = linkedSetOf<String>()
                private var clearAll = false

                override fun putString(key: String?, value: String?) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                    if (key != null) pending[key] = values
                }

                override fun putInt(key: String?, value: Int) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putLong(key: String?, value: Long) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putFloat(key: String?, value: Float) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putBoolean(key: String?, value: Boolean) = apply {
                    if (key != null) pending[key] = value
                }

                override fun remove(key: String?) = apply {
                    if (key != null) removals += key
                }

                override fun clear() = apply { clearAll = true }

                override fun commit(): Boolean {
                    apply()
                    return true
                }

                override fun apply() {
                    synchronized(this@InMemorySharedPreferences) {
                        if (clearAll) data.clear()
                        removals.forEach { data.remove(it) }
                        data.putAll(pending)
                    }
                }
            }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }

    private class TestAppContext(private val rootDir: File) : ContextWrapper(null) {
        private val prefsByName = ConcurrentHashMap<String, InMemorySharedPreferences>()

        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = File(rootDir, "files").apply { mkdirs() }

        override fun getNoBackupFilesDir(): File = File(rootDir, "no_backup").apply { mkdirs() }

        override fun getCacheDir(): File = File(rootDir, "cache").apply { mkdirs() }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            prefsByName.getOrPut(name) { InMemorySharedPreferences() }

        override fun getSystemService(name: String): Any? = null
    }

    private class TestApplication(private val rootDir: File) : Application() {
        private val prefsByName = ConcurrentHashMap<String, InMemorySharedPreferences>()

        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = File(rootDir, "files").apply { mkdirs() }

        override fun getNoBackupFilesDir(): File = File(rootDir, "no_backup").apply { mkdirs() }

        override fun getCacheDir(): File = File(rootDir, "cache").apply { mkdirs() }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            prefsByName.getOrPut(name) { InMemorySharedPreferences() }

        override fun getSystemService(name: String): Any? = null
    }

    private class InMemoryVaultStore(override val account: UUID) : VaultStore {
        private val data = linkedMapOf<Pair<String, String>, ByteArray>()

        override fun <T> transaction(block: () -> T): T = block()

        override fun get(kind: String, id: String): ByteArray? = data[kind to id]?.copyOf()

        override fun put(kind: String, id: String, value: ByteArray) {
            data[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            data.remove(kind to id)
        }

        override fun ids(kind: String): List<String> =
            data.keys.filter { it.first == kind }.map { it.second }.sorted()

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> =
            ids(kind)
                .filter { it.startsWith(prefix) && (before == null || it < before) }
                .sortedDescending()
                .take(limit)
    }

    private fun testJwt(userId: String, expSec: Long): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"RS256"}""".toByteArray())
        val payload = enc.encodeToString("""{"sub":"$userId","exp":$expSec}""".toByteArray())
        return "$header.$payload.sig"
    }

    private fun seedSession(records: PrivateRecords, userId: String, token: String) {
        records.write(
            "session",
            IdentityAuthority.VIPI_PRODUCTION.tag(
                JSONObject()
                    .put("userID", userId)
                    .put("accessToken", token)
                    .put("refreshToken", "rt-$userId")
                    .put("refreshedAtMs", System.currentTimeMillis())
            ),
        )
    }

    private fun createTempAuth(
        rootDir: File,
        userId: String? = null,
        token: String? = null,
        appContext: Context? = TestAppContext(rootDir),
    ): Triple<Authentication, PrivateRecords, Context?> {
        val records =
            PrivateRecords(File(rootDir, "records"), InMemoryKeyProvider(), DiskRecordStorage())
        if (userId != null && token != null) {
            seedSession(records, userId, token)
        }
        val auth =
            Authentication(
                appContextOrNull = appContext,
                records = records,
                ioDispatcher = Dispatchers.IO,
            )
        return Triple(auth, records, appContext)
    }

    @Test
    fun boundedDeletePushSucceedsOn204AndNeverHangsOnOfflineServer() = runBlocking {
        val dir = Files.createTempDirectory("vipi-a4-push-delete").toFile()
        val executor = Executors.newCachedThreadPool()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = executor
        val observedMethod = AtomicReference<String?>(null)
        val observedPath = AtomicReference<String?>(null)
        val observedAuth = AtomicReference<String?>(null)
        val observedDeviceId = AtomicReference<String?>(null)
        val observedDeviceSecret = AtomicReference<String?>(null)
        val hangMode = AtomicBoolean(false)
        val hitCount = AtomicInteger(0)

        server.createContext("/v1/devices/push") { ex ->
            hitCount.incrementAndGet()
            observedMethod.set(ex.requestMethod)
            observedPath.set(ex.requestURI.path)
            observedAuth.set(ex.requestHeaders.getFirst("Authorization"))
            observedDeviceId.set(ex.requestHeaders.getFirst("X-Vipi-Device-ID"))
            observedDeviceSecret.set(ex.requestHeaders.getFirst("X-Vipi-Device-Secret"))
            if (hangMode.get()) {
                try {
                    Thread.sleep(10_000L)
                } catch (_: InterruptedException) {
                    // Server stopped or aborted.
                }
            } else {
                ex.sendResponseHeaders(204, -1)
                ex.close()
            }
        }
        server.start()
        try {
            val port = server.address.port
            val endpoint = "http://127.0.0.1:$port"
            val userA = "user_a4_account_a"
            val tokenA = testJwt(userA, System.currentTimeMillis() / 1000L + 3600L)
            val device = DeviceCredential(UUID.randomUUID(), "dev-secret-a4")
            val (auth, records, _) = createTempAuth(dir, userA, tokenA)

            assertEquals(tokenA, auth.peekCurrentAccessToken(userA))
            assertNull(auth.peekCurrentAccessToken("user_other"))

            // 1. Live DELETE /v1/devices/push sends exact headers and returns true on 204.
            val ok =
                Authentication.deregisterDevicePushBounded(
                    accessToken = tokenA,
                    device = device,
                    endpoint = endpoint,
                )
            assertTrue("Expected bounded DELETE 204 to succeed", ok)
            assertEquals("DELETE", observedMethod.get())
            assertEquals("/v1/devices/push", observedPath.get())
            assertEquals("Bearer $tokenA", observedAuth.get())
            assertEquals(device.id.toString().lowercase(), observedDeviceId.get())
            assertEquals(device.secret, observedDeviceSecret.get())

            // 2. Hanging server times out within bounded 2.5s window (never hangs!), and local
            // sign-out clears credentials immediately afterwards.
            hangMode.set(true)
            val startMs = System.nanoTime() / 1_000_000L
            val hungResult =
                Authentication.deregisterDevicePushBounded(
                    accessToken = tokenA,
                    device = device,
                    endpoint = endpoint,
                    timeoutMs = Authentication.PUSH_DEREGISTER_TIMEOUT_MS,
                )
            val elapsedMs = (System.nanoTime() / 1_000_000L) - startMs
            assertFalse("Hanging DELETE must return false on timeout", hungResult)
            assertTrue(
                "DELETE must abort within bounded 2-3s timeout (took ${elapsedMs}ms)",
                elapsedMs < 3_800L,
            )
            // Credentials remain intact until signOutLocally() runs after bounded DELETE.
            assertEquals(userA, auth.userID)
            assertNotNull(records.read("session"))

            auth.signOutLocally()
            assertNull(auth.userID)
            assertNull(records.read("session"))
            assertNull(auth.peekCurrentAccessToken(userA))
            assertEquals(2, hitCount.get())
        } finally {
            server.stop(0)
            executor.shutdownNow()
            dir.deleteRecursively()
        }
    }

    @Test
    fun inboxWorkerOptInAndCurrentAccountGuardsBlockStaleAlertAndFallback() = runBlocking {
        val dir = Files.createTempDirectory("vipi-a4-inbox-guards").toFile()
        try {
            val userA = "user_a4_guard_a"
            val userB = "user_a4_guard_b"
            val tokenA = testJwt(userA, System.currentTimeMillis() / 1000L + 3600L)
            val tokenB = testJwt(userB, System.currentTimeMillis() / 1000L + 3600L)
            val (auth, records, _) = createTempAuth(dir, userA, tokenA)
            val genA = auth.generation

            // Active Account A, opted in, no deletion -> allowed.
            assertTrue(
                shouldPostInboxAlert(
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    urgency = "normal",
                    notificationsAllowed = true,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            )
            assertTrue(
                shouldPostFallbackAlert(
                    synced = false,
                    runAttemptCount = InboxWorker.FALLBACK_ALERT_ATTEMPT,
                    urgency = "normal",
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    notificationsAllowed = true,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            )

            // Opted out -> blocked for both alert and fallback.
            assertFalse(
                shouldPostInboxAlert(
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    urgency = "normal",
                    notificationsAllowed = false,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            )
            assertFalse(
                shouldPostFallbackAlert(
                    synced = false,
                    runAttemptCount = InboxWorker.FALLBACK_ALERT_ATTEMPT,
                    urgency = "normal",
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    notificationsAllowed = false,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            )

            // skdm_sync and pending deletion -> blocked.
            assertFalse(
                shouldPostInboxAlert(
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    urgency = "skdm_sync",
                    notificationsAllowed = true,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            )
            assertFalse(
                shouldPostFallbackAlert(
                    synced = false,
                    runAttemptCount = InboxWorker.FALLBACK_ALERT_ATTEMPT,
                    urgency = "normal",
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    notificationsAllowed = true,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { true },
                )
            )

            // Sign out Account A -> late worker cannot post alert or fallback.
            auth.signOutLocally()
            assertFalse(
                shouldPostInboxAlert(
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    urgency = "normal",
                    notificationsAllowed = true,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            )
            assertFalse(
                shouldPostFallbackAlert(
                    synced = false,
                    runAttemptCount = InboxWorker.FALLBACK_ALERT_ATTEMPT,
                    urgency = "normal",
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    notificationsAllowed = true,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            )

            // Account B signs in -> late Account A worker still blocked.
            val startedB = auth.generation
            assertTrue(
                auth.commitInteractiveSession(
                    started = startedB,
                    resultUser = userB,
                    authority = IdentityAuthority.VIPI_PRODUCTION,
                    nextRecord =
                        IdentityAuthority.VIPI_PRODUCTION.tag(
                            JSONObject()
                                .put("userID", userB)
                                .put("accessToken", tokenB)
                                .put("refreshToken", "rt-b")
                                .put("refreshedAtMs", System.currentTimeMillis())
                        ),
                )
            )
            assertFalse(
                shouldPostInboxAlert(
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    urgency = "normal",
                    notificationsAllowed = true,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            )
            assertFalse(
                shouldPostFallbackAlert(
                    synced = false,
                    runAttemptCount = InboxWorker.FALLBACK_ALERT_ATTEMPT,
                    urgency = "normal",
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    notificationsAllowed = true,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            )

            // Even if Account A signs out and back in as Account A, old generation is rejected.
            auth.signOutLocally()
            val startedA2 = auth.generation
            assertTrue(
                auth.commitInteractiveSession(
                    started = startedA2,
                    resultUser = userA,
                    authority = IdentityAuthority.VIPI_PRODUCTION,
                    nextRecord =
                        IdentityAuthority.VIPI_PRODUCTION.tag(
                            JSONObject()
                                .put("userID", userA)
                                .put("accessToken", tokenA)
                                .put("refreshToken", "rt-a2")
                                .put("refreshedAtMs", System.currentTimeMillis())
                        ),
                )
            )
            assertNotNull(records.read("session"))
            assertFalse(
                shouldPostInboxAlert(
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = auth.generation,
                    urgency = "normal",
                    notificationsAllowed = true,
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                )
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun registrationWorkRefusesStaleSessionAcrossOptOutSignOutAndABSwitch() = runBlocking {
        val dir = Files.createTempDirectory("vipi-a4-reg-guards").toFile()
        try {
            val userA = "user_a4_reg_a"
            val userB = "user_a4_reg_b"
            val tokenA = testJwt(userA, System.currentTimeMillis() / 1000L + 3600L)
            val tokenB = testJwt(userB, System.currentTimeMillis() / 1000L + 3600L)
            val (auth, _, _) = createTempAuth(dir, userA, tokenA)
            val genA = auth.generation

            // 1. Notifications opted out -> skips acquire/fetch/register cleanly (returns true).
            val acquiredOptOut = AtomicBoolean(false)
            val registeredOptOut = AtomicBoolean(false)
            assertTrue(
                executeGuardedPushRegistration(
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = { auth.generation },
                    notificationsAllowed = { false },
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                    acquireAndCheckReady = {
                        acquiredOptOut.set(true)
                        true
                    },
                    fetchToken = { "tok-a" },
                    registerToken = { registeredOptOut.set(true) },
                    release = {},
                )
            )
            assertFalse(acquiredOptOut.get())
            assertFalse(registeredOptOut.get())

            // 2. Fast A -> B switch WHILE fetchToken() is suspended -> refuses to register Account
            // A's
            // stale token, releases session handle, returns true (no retry loop).
            val enteredFetch = CompletableDeferred<Unit>()
            val resumeFetch = CompletableDeferred<String>()
            val registeredAfterSwitch = AtomicBoolean(false)
            val releasedAfterSwitch = AtomicBoolean(false)

            val job = async {
                executeGuardedPushRegistration(
                    expectedUser = userA,
                    startedGeneration = genA,
                    currentGeneration = { auth.generation },
                    notificationsAllowed = { true },
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                    acquireAndCheckReady = { true },
                    fetchToken = {
                        enteredFetch.complete(Unit)
                        resumeFetch.await()
                    },
                    registerToken = { registeredAfterSwitch.set(true) },
                    release = { releasedAfterSwitch.set(true) },
                )
            }

            enteredFetch.await()
            auth.signOutLocally()
            val startedB = auth.generation
            assertTrue(
                auth.commitInteractiveSession(
                    started = startedB,
                    resultUser = userB,
                    authority = IdentityAuthority.VIPI_PRODUCTION,
                    nextRecord =
                        IdentityAuthority.VIPI_PRODUCTION.tag(
                            JSONObject()
                                .put("userID", userB)
                                .put("accessToken", tokenB)
                                .put("refreshToken", "rt-b")
                                .put("refreshedAtMs", System.currentTimeMillis())
                        ),
                )
            )
            resumeFetch.complete("stale-fcm-token-a")

            assertTrue("Stale registration must terminate cleanly without retry", job.await())
            assertFalse(
                "Stale Account A token must never be registered after A->B switch",
                registeredAfterSwitch.get(),
            )
            assertTrue("Leased session must always be released", releasedAfterSwitch.get())

            // 3. Active Account B happy path -> acquires, fetches, registers exact token, releases.
            val genB = auth.generation
            val registeredToken = AtomicReference<String?>(null)
            val releasedB = AtomicBoolean(false)
            assertTrue(
                executeGuardedPushRegistration(
                    expectedUser = userB,
                    startedGeneration = genB,
                    currentGeneration = { auth.generation },
                    notificationsAllowed = { true },
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                    acquireAndCheckReady = { true },
                    fetchToken = { "fresh-fcm-token-b" },
                    registerToken = { registeredToken.set(it) },
                    release = { releasedB.set(true) },
                )
            )
            assertEquals("fresh-fcm-token-b", registeredToken.get())
            assertTrue(releasedB.get())

            // 4. Not ready (retryable) -> returns false and releases handle.
            val releasedRetry = AtomicBoolean(false)
            assertFalse(
                executeGuardedPushRegistration(
                    expectedUser = userB,
                    startedGeneration = genB,
                    currentGeneration = { auth.generation },
                    notificationsAllowed = { true },
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                    acquireAndCheckReady = { null },
                    fetchToken = { error("must not fetch token when not ready") },
                    registerToken = { error("must not register when not ready") },
                    release = { releasedRetry.set(true) },
                )
            )
            assertTrue(releasedRetry.get())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun signOutClearsVoicePrefsWave6BPlaybackAndVipiModelUiState() {
        val dir = Files.createTempDirectory("vipi-a4-wipe").toFile()
        val playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val ctx = TestAppContext(dir)
            val userA = "user_a4_wipe_a"
            val tokenA = testJwt(userA, System.currentTimeMillis() / 1000L + 3600L)
            val (auth, _, _) = createTempAuth(dir, userA, tokenA, appContext = ctx)

            // Seed VoiceCaptionOptInPrefs for Account A.
            val optInStore = VoiceCaptionOptInPrefs.shared(ctx)
            optInStore.setEnabled(true)
            assertTrue(optInStore.isEnabled())
            assertTrue(
                ctx.getSharedPreferences("preferences", Context.MODE_PRIVATE)
                    .getBoolean(PREF_VOICE_CAPTIONS_OPT_IN, false)
            )
            ctx.getSharedPreferences("vipi_voice_captions", Context.MODE_PRIVATE)
                .edit()
                .putString("last_locale", "es-ES")
                .apply()

            // Snapshot Wave6B + VoicePlaybackResumeStore purge epochs before sign-out.
            val collabBefore = VipiCollabStore.currentPurgeEpoch()
            val callMeBefore = CallMeStore.currentPurgeEpoch()
            val paymentBefore = PeerPaymentProfileStore.currentPurgeEpoch()
            val resumeBefore = VoicePlaybackResumeStore.currentPurgeEpoch()

            // Start an in-flight VoiceNotePlaybackController open and alter NotePlayback speed.
            val adapter =
                object : VoiceNoteProximityAdapter {
                    override val hasProximitySensor: Boolean = false

                    override fun hasExternalAudioOutput(): Boolean = false

                    override fun startMonitoring(onNearChanged: (Boolean) -> Unit) = Unit

                    override fun stopMonitoring() = Unit

                    override fun applyRoute(earpiece: Boolean) = Unit
                }
            val controller = VoiceNotePlaybackController(ctx, playbackScope, adapter)
            val openCancelled = AtomicBoolean(false)
            val persistCalled = AtomicBoolean(false)
            val gate = CompletableDeferred<ParcelFileDescriptor>()
            controller.toggle(
                attachmentId = "att-account-a",
                senderName = "Alice",
                initialPositionMs = 4_200L,
                durationHintMs = 12_000L,
                onPersistPosition = { _, _ -> persistCalled.set(true) },
                onFinished = {},
                open = {
                    try {
                        gate.await()
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        openCancelled.set(true)
                        throw cancelled
                    }
                },
            )
            assertEquals("att-account-a", controller.activeAttachmentId)
            assertEquals("Alice", controller.activeSenderName)
            assertEquals(VoiceNotePlayState.LOADING, controller.state)
            NotePlayback.sharedAutoAdvanceSpeed = 2.0f

            // Execute real Authentication.signOutLocally().
            auth.signOutLocally()

            // 1. VoiceCaptionOptInPrefs wiped in-memory AND on SharedPreferences.
            assertFalse(optInStore.enabled.value)
            assertFalse(
                ctx.getSharedPreferences("preferences", Context.MODE_PRIVATE)
                    .contains(PREF_VOICE_CAPTIONS_OPT_IN)
            )
            assertTrue(
                ctx.getSharedPreferences("vipi_voice_captions", Context.MODE_PRIVATE).all.isEmpty()
            )
            assertFalse(VoiceCaptionOptInPrefs.shared(ctx).isEnabled())

            // 2. Wave6B + VoicePlaybackResumeStore purge epochs bumped.
            assertTrue(VipiCollabStore.currentPurgeEpoch() > collabBefore)
            assertTrue(CallMeStore.currentPurgeEpoch() > callMeBefore)
            assertTrue(PeerPaymentProfileStore.currentPurgeEpoch() > paymentBefore)
            assertTrue(VoicePlaybackResumeStore.currentPurgeEpoch() > resumeBefore)

            // 3. VoiceNotePlaybackController stopped, cleared, cancelled, and never persisted into
            // closing vault; NotePlayback speed reset.
            assertNull(controller.activeAttachmentId)
            assertNull(controller.activeSenderName)
            assertEquals(0L, controller.positionMs)
            assertEquals(0L, controller.actualDurationMs)
            assertEquals(0L, controller.expectedDurationMs)
            assertEquals(VoiceNoteSpeedPolicy.SPEED_NORMAL, controller.speed)
            assertEquals(VoiceNotePlayState.IDLE, controller.state)
            assertFalse(persistCalled.get())
            assertTrue(openCancelled.get())
            assertEquals(VoiceNoteSpeedPolicy.SPEED_NORMAL, NotePlayback.sharedAutoAdvanceSpeed)

            // 4. VipiModel.clearAccountUiState() wipes invitation/picker/notification/selected-chat
            // state and rotates feedbackSession.
            val app = TestApplication(dir)
            val noopTranslator =
                object : LanguageTranslation {
                    override suspend fun prepare(
                        source: String,
                        target: String,
                        cellularAllowed: Boolean,
                    ) = Unit

                    override suspend fun translate(
                        text: String,
                        source: String,
                        target: String,
                    ): String = text

                    override fun close() = Unit
                }
            val workflow =
                object : VipiWorkflowBoundary {
                    override fun transport(
                        authentication: Authentication,
                        userID: String,
                    ): ChatTransport =
                        object : ChatTransport {
                            override suspend fun request(
                                method: String,
                                path: String,
                                body: JSONObject?,
                                device: DeviceCredential?,
                                query: Map<String, String>,
                            ): JSONObject = JSONObject()
                        }

                    override fun requestPush(context: Context, registration: Boolean) = Unit

                    override fun cancelPush(context: Context) = Unit

                    override fun foregroundEvents(
                        scope: CoroutineScope,
                        authentication: Authentication,
                        chat: ChatSession,
                    ): ForegroundInboxEvents = error("unused")

                    override fun deletionTransport(
                        authentication: Authentication
                    ): DeletionTransport? = null
                }
            val inviteRecords =
                PrivateRecords(File(dir, "invites"), InMemoryKeyProvider(), DiskRecordStorage())
            val pendingInvite = PendingInvitation("tok123", userA, isGroup = true)
            inviteRecords.write("pending-invitation", pendingInvite.json())
            val accountADraft =
                JSONObject()
                    .put("url", "https://api.mambovipi.app/invite/join/a-draft")
                    .put("owner_secret", "sec-a")
                    .put("expires_at", "2027-01-01T00:00:00Z")
                    .put("account", userA)
            val preSignupDraft =
                JSONObject()
                    .put("url", "https://api.mambovipi.app/invite/join/pre-signup")
                    .put("owner_secret", "sec-pre")
                    .put("expires_at", "2027-01-01T00:00:00Z")
            inviteRecords.write(
                "outgoing-invitations",
                JSONObject().put("items", JSONArray().put(accountADraft).put(preSignupDraft)),
            )
            val model =
                VipiModel(
                    application = app,
                    translator = noopTranslator,
                    workflow = workflow,
                    inviteRecords = inviteRecords,
                    authentication = auth,
                    tourStore = { error("unused") },
                )
            val peerId = UUID.randomUUID()
            val groupId = UUID.randomUUID()
            val msgId = UUID.randomUUID()
            val prevFeedbackSession = model.feedbackSession
            model.selectOnboardingNotificationPreviews(true)
            assertEquals(true, model.pendingNotificationPreviews)
            model.invitationUsername = "alice"
            // Intentionally leave model.pendingInvitation null to verify unconditional disk wipe.
            model.pendingInvitation = null
            model.invitationError = 123
            model.invitationStatus = 456
            model.pendingGroupJoin =
                PendingGroupJoin(
                    "tok123",
                    GroupInviteLinkPreview(
                        groupId = groupId,
                        title = "Secret Group",
                        memberCount = 3,
                        maxMembers = 50,
                        alreadyMember = false,
                        expiresAt = "2027-01-01T00:00:00Z",
                        inviter = ChatProfile(peerId, "alice", "Alice"),
                        instantJoin = true,
                    ),
                )
            model.joiningGroupByLink = true
            model.waitingForInviter = true
            model.claimingInvitation = true
            model.createGroupOnEntry = true
            model.selectedPeer = peerId
            model.inboxGroup = groupId
            model.pendingJumpMessageId = msgId
            model.notificationPeer = peerId
            model.notificationGroup = groupId
            model.notificationMessageId = msgId
            model.notificationRequested = true
            model.notificationAccount = userA
            model.languageReturnScreen = Screen.CONVERSATION
            model.licensesReturnScreen = Screen.LANGUAGE_DOWNLOAD
            model.tutorialReturnScreen = Screen.HELP
            model.guideReturnScreen = Screen.SETTINGS
            model.openAudioNoticesOnEntry = true

            model.clearAccountUiState(signedOutUser = userA)

            assertNull(model.invitationUsername)
            assertNull(model.pendingInvitation)
            assertNull(inviteRecords.read("pending-invitation"))
            val remainingOutgoing =
                inviteRecords.read("outgoing-invitations")?.optJSONArray("items")
            assertNotNull(remainingOutgoing)
            assertEquals(1, remainingOutgoing?.length())
            assertEquals(
                "https://api.mambovipi.app/invite/join/pre-signup",
                remainingOutgoing?.getJSONObject(0)?.getString("url"),
            )
            assertNull(model.invitationError)
            assertNull(model.invitationStatus)
            assertNull(model.pendingGroupJoin)
            assertFalse(model.joiningGroupByLink)
            assertFalse(model.waitingForInviter)
            assertFalse(model.claimingInvitation)
            assertFalse(model.createGroupOnEntry)
            assertNull(model.selectedPeer)
            assertNull(model.inboxGroup)
            assertNull(model.pendingJumpMessageId)
            assertNull(model.notificationPeer)
            assertNull(model.notificationGroup)
            assertNull(model.notificationMessageId)
            assertFalse(model.notificationRequested)
            assertNull(model.notificationAccount)
            assertEquals(Screen.SETTINGS, model.languageReturnScreen)
            assertEquals(Screen.SETTINGS, model.licensesReturnScreen)
            assertEquals(Screen.ACCOUNT, model.tutorialReturnScreen)
            assertNull(model.guideReturnScreen)
            assertFalse(model.openAudioNoticesOnEntry)
            assertNull(model.pendingNotificationPreviews)
            assertNotEquals(prevFeedbackSession, model.feedbackSession)
        } finally {
            playbackScope.cancel()
            dir.deleteRecursively()
        }
    }

    @Test
    fun pushDeliveryCancelBumpsEpochIsolatingAccountBWithoutCrashing() {
        val dir = Files.createTempDirectory("vipi-a4-push-cancel").toFile()
        try {
            val ctx = TestAppContext(dir)
            val epochA = PushDelivery.currentCancelEpoch()
            assertTrue(
                PushDelivery.shouldProceedWithEnqueue(epochA, PushDelivery.currentCancelEpoch())
            )

            // Uses debugWorkCanceller (no swallowed IllegalStateException in production cancel()).
            PushDelivery.cancel(ctx)
            assertEquals(listOf("vipi-delivery"), cancelledTags.toList())

            val epochB = PushDelivery.currentCancelEpoch()
            assertTrue("cancel() must advance cancelEpoch", epochB > epochA)
            assertFalse(
                "Pre-cancel Account A request must be dropped after cancel()",
                PushDelivery.shouldProceedWithEnqueue(epochA, epochB),
            )
            assertTrue(
                "Fresh Account B request captured after cancel() must proceed",
                PushDelivery.shouldProceedWithEnqueue(epochB, PushDelivery.currentCancelEpoch()),
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun deviceRecoveryCommitPreservesAllFiveRc5UxPrefsAndWipesUnknownKeys() {
        val account = UUID.randomUUID()
        val vault = InMemoryVaultStore(account)
        val initialDevice = DeviceCredential(UUID.randomUUID(), "old-secret")
        val preserved =
            linkedMapOf(
                "notification-previews" to "1".toByteArray(),
                "auto-link-preview" to "enabled".toByteArray(),
                "timezone-hint-global" to "UTC".toByteArray(),
                "routine-local" to """{"version":1,"share_routine_hint":false}""".toByteArray(),
                "chat-usage-complete" to "true".toByteArray(),
                "group-protocol-version" to "2".toByteArray(),
            )
        assertEquals(DeviceRecovery.PRESERVED_LOCAL_PREF_KEYS.toSet(), preserved.keys)

        vault.transaction {
            vault.put(
                "local",
                "service-device",
                JSONObject()
                    .put("id", initialDevice.id)
                    .put("secret", initialDevice.secret)
                    .toString()
                    .toByteArray(),
            )
            vault.put("local", "registered-device", initialDevice.id.toString().toByteArray())
            vault.put("local", "unknown-secret-cache", "should-be-wiped".toByteArray())
            for ((k, v) in preserved) {
                vault.put("local", k, v)
            }
        }

        val replacement = DeviceRecovery.candidate(vault, initialDevice)
        DeviceRecovery.commit(vault, initialDevice, replacement)

        vault.transaction {
            for ((k, expected) in preserved) {
                assertTrue(
                    "DeviceRecovery.commit must preserve RC5 key '$k'",
                    expected.contentEquals(vault.get("local", k)),
                )
            }
            assertNull(vault.get("local", "unknown-secret-cache"))
            assertNull(vault.get("local", "replacement-device"))
            assertEquals(
                replacement.id.toString(),
                vault.get("local", "registered-device")?.toString(Charsets.UTF_8),
            )
        }
    }

    @Test
    fun boundedDeletePushRejectsBadUrlsRedirects401AndCancelsCleanly() = runBlocking {
        val executor = Executors.newCachedThreadPool()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = executor
        val redirectTargetHits = AtomicInteger(0)
        val unauthorizedHits = AtomicInteger(0)
        val mode = AtomicReference("redirect")
        val hangStarted = CompletableDeferred<Unit>()
        server.createContext("/redirect-target") { ex ->
            redirectTargetHits.incrementAndGet()
            ex.sendResponseHeaders(204, -1)
            ex.close()
        }
        server.createContext("/v1/devices/push") { ex ->
            when (mode.get()) {
                "redirect" -> {
                    ex.responseHeaders.add("Location", "/redirect-target")
                    ex.sendResponseHeaders(302, -1)
                    ex.close()
                }
                "401" -> {
                    unauthorizedHits.incrementAndGet()
                    ex.sendResponseHeaders(401, -1)
                    ex.close()
                }
                "hang" -> {
                    hangStarted.complete(Unit)
                    try {
                        Thread.sleep(10_000L)
                    } catch (_: InterruptedException) {
                        // Server closed or request aborted.
                    }
                }
            }
        }
        server.start()
        try {
            val port = server.address.port
            val endpoint = "http://127.0.0.1:$port"
            val device = DeviceCredential(UUID.randomUUID(), "sec-a4")
            val token = testJwt("user_a4_url", System.currentTimeMillis() / 1000L + 3600L)

            // Non-HTTPS external URL and malformed/path URLs return false without throwing.
            assertFalse(
                Authentication.deregisterDevicePushBounded(token, device, "http://example.com")
            )
            assertFalse(
                Authentication.deregisterDevicePushBounded(
                    token,
                    device,
                    "https://api.mambovipi.app/extra",
                )
            )
            assertFalse(
                Authentication.deregisterDevicePushBounded(token, device, "not a valid url")
            )

            // 302 redirect is NOT followed.
            mode.set("redirect")
            assertFalse(Authentication.deregisterDevicePushBounded(token, device, endpoint))
            assertEquals(0, redirectTargetHits.get())

            // 401 returns false cleanly.
            mode.set("401")
            assertFalse(Authentication.deregisterDevicePushBounded(token, device, endpoint))
            assertEquals(1, unauthorizedHits.get())

            // Coroutine cancellation cancels in-flight OkHttp call and propagates
            // CancellationException promptly.
            mode.set("hang")
            val startMs = System.nanoTime() / 1_000_000L
            val job = launch {
                Authentication.deregisterDevicePushBounded(
                    token,
                    device,
                    endpoint,
                    timeoutMs = 3_000L,
                )
            }
            hangStarted.await()
            job.cancel()
            job.join()
            val elapsedMs = (System.nanoTime() / 1_000_000L) - startMs
            assertTrue("Cancelled DELETE must unwind promptly (${elapsedMs}ms)", elapsedMs < 1_500L)
            assertTrue(job.isCancelled)
        } finally {
            server.stop(0)
            executor.shutdownNow()
        }
    }

    @Test
    fun voiceNoteTrackSwitchPreservesVisibleIdsAndSuppressesMiniPlayer() {
        val dir = Files.createTempDirectory("vipi-a4-voice-switch").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val ctx = TestAppContext(dir)
            val adapter =
                object : VoiceNoteProximityAdapter {
                    override val hasProximitySensor: Boolean = false

                    override fun hasExternalAudioOutput(): Boolean = false

                    override fun startMonitoring(onNearChanged: (Boolean) -> Unit) = Unit

                    override fun stopMonitoring() = Unit

                    override fun applyRoute(earpiece: Boolean) = Unit
                }
            val controller = VoiceNotePlaybackController(ctx, scope, adapter)
            controller.setVisible("note-a", true)
            controller.setVisible("note-b", true)
            val gateA = CompletableDeferred<ParcelFileDescriptor>()
            val gateB = CompletableDeferred<ParcelFileDescriptor>()

            controller.toggle("note-a", "Alice", 0L, 5_000L, null, null) { gateA.await() }
            assertEquals("note-a", controller.activeAttachmentId)
            assertFalse(controller.shouldShowMiniPlayer)

            // Switch A -> B while B is visibly on-screen: visibleIds must survive track switch.
            controller.toggle("note-b", "Bob", 0L, 8_000L, null, null) { gateB.await() }
            assertEquals("note-b", controller.activeAttachmentId)
            assertFalse(
                "Mini-player must stay hidden when switching to a visible note",
                controller.shouldShowMiniPlayer,
            )

            // Full sign-out wipe clears visibleIds as well.
            VoiceNotePlaybackController.stopAndClearCurrent()
            assertNull(controller.activeAttachmentId)
            assertEquals(VoiceNotePlayState.IDLE, controller.state)
            controller.toggle("note-b", "Bob", 0L, 8_000L, null, null) { gateB.await() }
            assertTrue(
                "After explicit sign-out clear, visibleIds must have been wiped",
                controller.shouldShowMiniPlayer,
            )
            VoiceNotePlaybackController.stopAndClearCurrent()
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }

    @Test
    fun pushDeliveryCancelAndEnqueueSerializeAtomicallyAcrossThreads() {
        val log = CopyOnWriteArrayList<String>()
        val epochA = PushDelivery.currentCancelEpoch()
        val aEntered = CountDownLatch(1)
        val releaseCancel = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val cancelFuture = pool.submit {
                PushDelivery.executeCancelWork {
                    log.add("cancel-start")
                    aEntered.countDown()
                    releaseCancel.await(2L, TimeUnit.SECONDS)
                    log.add("cancel-end")
                }
            }
            assertTrue(aEntered.await(2L, TimeUnit.SECONDS))

            // Account A trying to enqueue while cancel holds workQueueLock must block until cancel
            // completes and then refuse to enqueue because epochA is stale.
            val enqueueAFuture =
                pool.submit<Boolean> {
                    PushDelivery.executeGuardedWorkEnqueue(epochA) { log.add("enqueue-A") }
                }
            Thread.sleep(50L)
            assertFalse("Enqueue A must wait for cancel lock", enqueueAFuture.isDone)
            releaseCancel.countDown()

            cancelFuture.get(2L, TimeUnit.SECONDS)
            assertFalse(
                "Account A must never resurrect after serialized cancel",
                enqueueAFuture.get(2L, TimeUnit.SECONDS),
            )
            assertEquals(listOf("cancel-start", "cancel-end"), log.toList())

            // Fresh Account B capturing epoch after cancel completes enqueues cleanly.
            val epochB = PushDelivery.currentCancelEpoch()
            assertTrue(PushDelivery.executeGuardedWorkEnqueue(epochB) { log.add("enqueue-B") })
            assertEquals(listOf("cancel-start", "cancel-end", "enqueue-B"), log.toList())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun pushRegistrationAllowedWhenCallsEnabledEvenIfMessagesMuted() = runBlocking {
        assertTrue(isPushRegistrationAllowed(messagesAllowed = true, incomingCallsAllowed = false))
        assertTrue(isPushRegistrationAllowed(messagesAllowed = false, incomingCallsAllowed = true))
        assertTrue(isPushRegistrationAllowed(messagesAllowed = true, incomingCallsAllowed = true))
        assertFalse(
            isPushRegistrationAllowed(messagesAllowed = false, incomingCallsAllowed = false)
        )

        val dir = Files.createTempDirectory("vipi-a4-calls-only").toFile()
        try {
            val user = "user_a4_calls_only"
            val token = testJwt(user, System.currentTimeMillis() / 1000L + 3600L)
            val (auth, _, _) = createTempAuth(dir, user, token)
            val registered = AtomicReference<String?>(null)
            assertTrue(
                executeGuardedPushRegistration(
                    expectedUser = user,
                    startedGeneration = auth.generation,
                    currentGeneration = { auth.generation },
                    notificationsAllowed = {
                        isPushRegistrationAllowed(
                            messagesAllowed = false,
                            incomingCallsAllowed = true,
                        )
                    },
                    isCurrentAccount = auth::isCurrentAccount,
                    hasPendingDeletion = { false },
                    acquireAndCheckReady = { true },
                    fetchToken = { "fcm-calls-only" },
                    registerToken = { registered.set(it) },
                    release = {},
                )
            )
            assertEquals("fcm-calls-only", registered.get())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun vipiModelSignOutExposesSigningOutAndPreservesSwitchedAccountB() = runBlocking {
        val dir = Files.createTempDirectory("vipi-a4-model-signout").toFile()
        try {
            val app = TestApplication(dir)
            val records =
                PrivateRecords(
                    File(dir, "auth-records"),
                    InMemoryKeyProvider(),
                    DiskRecordStorage(),
                )
            val inviteRecords =
                PrivateRecords(File(dir, "invites"), InMemoryKeyProvider(), DiskRecordStorage())
            val userA = "user_a4_model_a"
            val userB = "user_a4_model_b"
            val tokenA = testJwt(userA, System.currentTimeMillis() / 1000L + 3600L)
            val tokenB = testJwt(userB, System.currentTimeMillis() / 1000L + 3600L)
            seedSession(records, userA, tokenA)
            val auth =
                Authentication(
                    appContextOrNull = app,
                    records = records,
                    ioDispatcher = Dispatchers.IO,
                )
            val noopTranslator =
                object : LanguageTranslation {
                    override suspend fun prepare(
                        source: String,
                        target: String,
                        cellularAllowed: Boolean,
                    ) = Unit

                    override suspend fun translate(
                        text: String,
                        source: String,
                        target: String,
                    ): String = text

                    override fun close() = Unit
                }
            val workflow =
                object : VipiWorkflowBoundary {
                    override fun transport(
                        authentication: Authentication,
                        userID: String,
                    ): ChatTransport =
                        object : ChatTransport {
                            override suspend fun request(
                                method: String,
                                path: String,
                                body: JSONObject?,
                                device: DeviceCredential?,
                                query: Map<String, String>,
                            ): JSONObject = JSONObject()
                        }

                    override fun requestPush(context: Context, registration: Boolean) = Unit

                    override fun cancelPush(context: Context) = Unit

                    override fun foregroundEvents(
                        scope: CoroutineScope,
                        authentication: Authentication,
                        chat: ChatSession,
                    ): ForegroundInboxEvents = error("unused")

                    override fun deletionTransport(
                        authentication: Authentication
                    ): DeletionTransport? = null
                }
            val model =
                VipiModel(
                    application = app,
                    translator = noopTranslator,
                    workflow = workflow,
                    inviteRecords = inviteRecords,
                    authentication = auth,
                    tourStore = { error("unused") },
                )
            val device = DeviceCredential(UUID.randomUUID(), "dev-secret-model")
            val observedSigningOutDuringDelete = AtomicBoolean(false)
            val userPresentDuringDelete = AtomicReference<String?>(null)
            assertFalse(model.signingOut)

            // 1. Normal sign-out: signingOut is true and credentials stay intact during DELETE,
            // then wiped afterward and navigated to ACCOUNT.
            model.executeSignOutWithBoundedPushDeregistration(
                deregisterPush = { _, _, tok ->
                    observedSigningOutDuringDelete.set(model.signingOut)
                    userPresentDuringDelete.set(auth.userID)
                    assertEquals(tokenA, tok)
                    true
                },
                overrideDevice = device,
            )
            assertTrue(observedSigningOutDuringDelete.get())
            assertEquals(userA, userPresentDuringDelete.get())
            assertFalse(model.signingOut)
            assertNull(auth.userID)
            assertNull(records.read("session"))
            assertEquals(Screen.ACCOUNT, model.screen)

            // 2. Account switches A -> B while DELETE is in flight: B's session & UI state must
            // survive untouched.
            seedSession(records, userA, tokenA)
            auth.userID = userA
            val peerB = UUID.randomUUID()
            model.selectedPeer = peerB
            model.executeSignOutWithBoundedPushDeregistration(
                deregisterPush = { _, _, _ ->
                    assertTrue(model.signingOut)
                    auth.signOutLocally()
                    assertTrue(
                        auth.commitInteractiveSession(
                            started = auth.generation,
                            resultUser = userB,
                            authority = IdentityAuthority.VIPI_PRODUCTION,
                            nextRecord =
                                IdentityAuthority.VIPI_PRODUCTION.tag(
                                    JSONObject()
                                        .put("userID", userB)
                                        .put("accessToken", tokenB)
                                        .put("refreshToken", "rt-b")
                                        .put("refreshedAtMs", System.currentTimeMillis())
                                ),
                        )
                    )
                    false
                },
                overrideDevice = device,
            )
            assertFalse(model.signingOut)
            assertEquals(userB, auth.userID)
            assertEquals(userB, records.read("session")?.getString("userID"))
            assertEquals(peerB, model.selectedPeer)
        } finally {
            dir.deleteRecursively()
        }
    }
}
