package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.lifecycle.SavedStateHandle
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.app.navigateToScreen
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.chat.CallMeAction
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.CallMeWindow
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.chat.ReminderPreset
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.groups.BroadcastDecryptResult
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsCrypto
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.GroupsV2Coordinator
import co.fallsoft.vipi.groups.GroupsV2CryptoBackend
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.notifications.DeletionLoadState
import co.fallsoft.vipi.notifications.InboxWorker
import co.fallsoft.vipi.notifications.InboxWorkerDependencies
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.SyncInboxOutcome
import co.fallsoft.vipi.notifications.loadDeletionState
import co.fallsoft.vipi.notifications.resolveInboxWorkerResult
import co.fallsoft.vipi.notifications.resolvePostSyncOutcome
import co.fallsoft.vipi.notifications.shouldPostFallbackAlert
import co.fallsoft.vipi.notifications.workManagerIfInitialized
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.lang.reflect.Proxy
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class A9SilentSwallowsAndDIUnitTest {

    @Test
    fun workManagerIfInitializedHandlesUninitializedAndPropagatesUnexpectedRuntimeExceptions() {
        val ctx = bareContext()
        var providerCalled = false
        // Non-Provider context with uninitialized WorkManager returns null without calling
        // provider.
        assertNull(
            workManagerIfInitialized(
                context = ctx,
                isInitialized = { false },
                provider = {
                    providerCalled = true
                    error("should not invoke provider when uninitialized")
                },
            )
        )
        assertFalse(providerCalled)

        // Configuration.Provider context MUST invoke provider(app) even when isInitialized() is
        // false
        // so WorkManager's lazy Provider initialization still runs when WorkManagerInitializer is
        // disabled.
        val providerApp = providerApplication()
        var lazyProviderCalledWith: Context? = null
        val sentinelException = SecurityException("lazy init invoked")
        try {
            workManagerIfInitialized(
                context = providerApp,
                isInitialized = { false },
                provider = { target ->
                    lazyProviderCalledWith = target
                    throw sentinelException
                },
            )
            fail("Expected lazy provider call to execute and propagate SecurityException")
        } catch (thrown: SecurityException) {
            assertTrue(thrown === sentinelException)
            assertTrue(lazyProviderCalledWith === providerApp)
        }

        // TOCTOU race where WorkManager reports not initialized inside getInstance() returns null.
        assertNull(
            workManagerIfInitialized(
                context = ctx,
                isInitialized = { true },
                provider = {
                    throw IllegalStateException("WorkManager is not initialized properly.")
                },
            )
        )

        // Unrelated RuntimeExceptions MUST propagate loudly.
        for (unexpected in
            listOf(
                SecurityException("permission denied"),
                IllegalArgumentException("bad work spec"),
                IllegalStateException("database corrupted"),
            )) {
            try {
                workManagerIfInitialized(
                    context = ctx,
                    isInitialized = { true },
                    provider = { throw unexpected },
                )
                fail("Expected ${unexpected.javaClass.simpleName} to propagate")
            } catch (thrown: RuntimeException) {
                assertTrue(
                    "Expected exact exception instance to propagate",
                    thrown === unexpected,
                )
            }
        }
    }

    @Test
    fun reminderWorkersSkipSchedulingAndCancellationSafelyWhenWorkManagerUninitialized() {
        val ctx = bareContext()
        val peer = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val ref = ConversationRef.Direct(peer)

        CallMeReminderWorker.scheduleSnooze(ctx, "user_a", peer, "ping-1")
        CallMeReminderWorker.cancelPeer(ctx, peer)
        CallMeReminderWorker.cancelAll(ctx)

        val scheduledAt =
            MessageReminderWorker.schedule(
                context = ctx,
                accountUserId = "user_a",
                ref = ref,
                messageId = msgId,
                preset = ReminderPreset.IN_ONE_HOUR,
                nowMs = 1_765_670_400_000L,
            )
        assertTrue(scheduledAt > 1_765_670_400_000L)
        MessageReminderWorker.cancelMessage(ctx, ref, msgId)
        MessageReminderWorker.cancelConversation(ctx, ref)
        MessageReminderWorker.cancelAll(ctx)
    }

    @Test
    fun safeLinkRejectsNumericOnlyTldsAndAcceptsValidDomains() {
        for (rejected in
            listOf(
                "https://example.123",
                "https://sub.domain.999/path",
                "https://foo.000?a=1",
                "https://example.123.",
                "https://127.0.0.1/admin",
                "https://192.168.1.1/",
            )) {
            assertNull("Expected safeLink rejection for $rejected", ChatFeatures.safeLink(rejected))
        }
        for (accepted in
            listOf(
                "https://example.com/guide",
                "https://example.xn--p1ai/test",
                "https://api.example.v2/ok",
            )) {
            assertNotNull(
                "Expected safeLink acceptance for $accepted",
                ChatFeatures.safeLink(accepted),
            )
        }
    }

    @Test
    fun groupsOutgoingFeaturesStripCallMeWhilePreservingReply() {
        val callMe =
            CallMePayload(
                id = "ping-${UUID.randomUUID()}",
                action = CallMeAction.REQUEST,
                urgency = CallMeUrgency.URGENT,
                window = CallMeWindow.WHEN_FREE,
                delayMin = 0,
                expiresAtMs = 1_765_670_400_000L + 3_600_000L,
                topic = "Quick chat",
            )
        val quote =
            MessageQuote(
                message = UUID.randomUUID(),
                sender = UUID.randomUUID(),
                kind = "text",
                excerpt = "Hello",
            )
        val payload = JSONObject()
        GroupsCrypto.writeOutgoingGroupFeatures(
            ChatFeatures(reply = quote, callMe = callMe),
            payload,
        )
        assertFalse(
            "GV1 outgoing group payload must never carry call_me",
            payload.has(CallMePayload.FIELD_NAME),
        )
        assertTrue(payload.has("chat_features"))
        assertTrue(payload.getJSONObject("chat_features").has("reply"))
    }

    @Test
    fun shouldPostFallbackAlertSuppressesCallCancelAndSkdmSync() {
        val gen = UUID.randomUUID()
        fun eval(urgency: String?): Boolean =
            shouldPostFallbackAlert(
                outcome = SyncInboxOutcome.RETRY,
                runAttemptCount = InboxWorker.FALLBACK_ALERT_ATTEMPT,
                urgency = urgency,
                expectedUser = "user_a",
                startedGeneration = gen,
                currentGeneration = gen,
                notificationsAllowed = true,
                isCurrentAccount = { it == "user_a" },
                hasPendingDeletion = { false },
            )
        assertFalse(eval("call_cancel"))
        assertFalse(eval("skdm_sync"))
        assertTrue(eval("normal"))
        assertTrue(eval("call"))
        assertTrue(eval(null))
    }

    @Test
    fun loadDeletionStateSeparatesPendingAndUnavailableAndPropagatesRetry() = runBlocking {
        assertEquals(DeletionLoadState.ABSENT, loadDeletionState { null })
        assertEquals(
            DeletionLoadState.PENDING,
            loadDeletionState {
                DeletionRecord(
                    account = UUID.randomUUID(),
                    userID = "user_a",
                    secret = "s".repeat(43),
                    createdAt = 1_000L,
                )
            },
        )
        // Storage/Keystore failure returns UNAVAILABLE (distinct from PENDING so callers fail
        // closed AND retry).
        assertEquals(
            DeletionLoadState.UNAVAILABLE,
            loadDeletionState { throw IllegalStateException("keystore down") },
        )
        assertEquals(
            SyncInboxOutcome.RETRY,
            resolvePostSyncOutcome(SyncInboxOutcome.COMPLETE, DeletionLoadState.UNAVAILABLE),
        )
        assertEquals(
            ListenableWorker.Result.retry(),
            resolveInboxWorkerResult(
                resolvePostSyncOutcome(SyncInboxOutcome.COMPLETE, DeletionLoadState.UNAVAILABLE),
                runAttemptCount = 0,
            ),
        )
        assertEquals(
            ListenableWorker.Result.failure(),
            resolveInboxWorkerResult(
                resolvePostSyncOutcome(SyncInboxOutcome.COMPLETE, DeletionLoadState.UNAVAILABLE),
                runAttemptCount = InboxWorker.MAX_TRANSIENT_RETRY_ATTEMPTS,
            ),
        )
        assertEquals(
            SyncInboxOutcome.COMPLETE,
            resolvePostSyncOutcome(SyncInboxOutcome.RETRY, DeletionLoadState.PENDING),
        )
        assertEquals(
            SyncInboxOutcome.COMPLETE,
            resolvePostSyncOutcome(SyncInboxOutcome.COMPLETE, DeletionLoadState.ABSENT),
        )
        assertEquals(
            SyncInboxOutcome.RETRY,
            resolvePostSyncOutcome(SyncInboxOutcome.RETRY, DeletionLoadState.ABSENT),
        )
        try {
            loadDeletionState { throw CancellationException("cancelled") }
            fail("CancellationException must propagate")
        } catch (_: CancellationException) {
            // Expected.
        }
    }

    @Test
    fun navigateToScreenClearsPendingDeveloperChatOnHomeToSettingsAndNewChat() {
        val dir = createTempDirectory(prefix = "vipi-a9-nav-").toFile()
        try {
            val prefs = InMemoryPrefs()
            val app = fakeApp(dir, prefs)
            val model = makeModel(app)

            model.screen = Screen.HOME
            model.pendingDeveloperChat = true
            model.navigateToScreen(Screen.SETTINGS)
            assertEquals(Screen.SETTINGS, model.screen)
            assertFalse(
                "HOME -> SETTINGS must clear pendingDeveloperChat",
                model.pendingDeveloperChat,
            )

            model.screen = Screen.HOME
            model.pendingDeveloperChat = true
            model.navigateToScreen(Screen.NEW_CHAT)
            assertEquals(Screen.NEW_CHAT, model.screen)
            assertFalse(
                "HOME -> NEW_CHAT must clear pendingDeveloperChat",
                model.pendingDeveloperChat,
            )

            // Guest sign-in ACCOUNT -> HOME transition must keep pendingDeveloperChat intact.
            model.screen = Screen.ACCOUNT
            model.pendingDeveloperChat = true
            model.navigateToScreen(Screen.HOME)
            assertEquals(Screen.HOME, model.screen)
            assertTrue(
                "ACCOUNT -> HOME must preserve pendingDeveloperChat",
                model.pendingDeveloperChat,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun inboxWorkerDependenciesDetectsEveryOverrideField() {
        val defaults = InboxWorkerDependencies()
        assertFalse(defaults.hasTestOverrides)
        assertTrue(InboxWorkerDependencies(forceFirebaseConfigured = true).hasTestOverrides)
        assertTrue(
            InboxWorkerDependencies(authFactory = { ctx -> Authentication(ctx) }).hasTestOverrides
        )
        assertTrue(InboxWorkerDependencies(deletionLoader = { null }).hasTestOverrides)
        assertTrue(
            InboxWorkerDependencies(notificationsAllowedOverride = { true }).hasTestOverrides
        )
        assertTrue(InboxWorkerDependencies(syncExecutor = { _, _, _, _ -> true }).hasTestOverrides)
        assertTrue(InboxWorkerDependencies(registerExecutor = { _, _, _ -> }).hasTestOverrides)
    }

    @Test
    fun senderKeysParseStoredRecordAndQuarantineCleanupRespectFatalFaults() {
        assertNull(
            GroupsV2SenderKeys.parseStoredRecord("test_bad_json") {
                JSONObject("{not-json")
            }
        )
        assertNull(
            GroupsV2SenderKeys.parseStoredRecord("test_bad_uuid") {
                UUID.fromString("not-a-uuid")
            }
        )
        try {
            GroupsV2SenderKeys.parseStoredRecord("test_fatal") {
                throw IllegalStateException("vault corrupted")
            }
            fail("IllegalStateException must propagate from parseStoredRecord")
        } catch (_: IllegalStateException) {
            // Expected.
        }

        val vault = TestVaultStore()
        val senderKeys = GroupsV2SenderKeys(vault, noopBackend())
        val groupId = UUID.randomUUID()
        val prefix = "${groupId.toString().lowercase()}/"
        vault.seedRaw(
            GroupsV2SenderKeys.KIND_PENDING_BOOTSTRAP,
            "$prefix${UUID.randomUUID()}",
            "{bad".toByteArray(Charsets.UTF_8),
        )
        vault.seedRaw(
            GroupsV2SenderKeys.KIND_V2_QUARANTINE,
            "${prefix}0000000000000000001",
            "{bad".toByteArray(Charsets.UTF_8),
        )

        assertTrue(senderKeys.pendingBootstraps(groupId).isEmpty())
        assertTrue(senderKeys.allQuarantined(groupId).isEmpty())
        vault.transaction {
            assertTrue(vault.ids(GroupsV2SenderKeys.KIND_PENDING_BOOTSTRAP).isEmpty())
            assertNull(
                senderKeys.minUnresolvedControlSeqInTransaction(
                    groupId = groupId,
                    blockedPeers = emptySet(),
                    nowMs = 10_000L,
                )
            )
            assertTrue(vault.ids(GroupsV2SenderKeys.KIND_V2_QUARANTINE).isEmpty())
        }
    }

    @Test
    fun groupsV2CoordinatorPollSkdmRequestsSurvivesServiceFailureAndRethrowsCancellation() =
        runBlocking {
            val account = UUID.randomUUID()
            val vault = TestVaultStore(account)
            val store = GroupsStore(vault)
            val membership = GroupsMembership(vault)
            val senderKeys = GroupsV2SenderKeys(vault, noopBackend())
            val failingApi =
                GroupsAPI(
                    object : ChatTransport {
                        override suspend fun request(
                            method: String,
                            path: String,
                            body: JSONObject?,
                            device: DeviceCredential?,
                            query: Map<String, String>,
                        ): JSONObject {
                            throw ServiceFailure(503, "service_unavailable")
                        }
                    },
                    DeviceCredential(UUID.randomUUID(), "s".repeat(43)),
                )
            val coordinator =
                GroupsV2Coordinator(
                    account = account,
                    api = failingApi,
                    store = store,
                    membership = membership,
                    senderKeys = senderKeys,
                    workDispatcher = Dispatchers.Unconfined,
                )
            coordinator.pollAndRespondPendingSkdmRequests(emptyMap(), emptySet())

            val cancellingApi =
                GroupsAPI(
                    object : ChatTransport {
                        override suspend fun request(
                            method: String,
                            path: String,
                            body: JSONObject?,
                            device: DeviceCredential?,
                            query: Map<String, String>,
                        ): JSONObject {
                            throw CancellationException("cancelled poll")
                        }
                    },
                    DeviceCredential(UUID.randomUUID(), "s".repeat(43)),
                )
            val cancellingCoord =
                GroupsV2Coordinator(
                    account = account,
                    api = cancellingApi,
                    store = store,
                    membership = membership,
                    senderKeys = senderKeys,
                    workDispatcher = Dispatchers.Unconfined,
                )
            try {
                cancellingCoord.pollAndRespondPendingSkdmRequests(emptyMap(), emptySet())
                fail("CancellationException must propagate")
            } catch (_: CancellationException) {
                // Expected.
            }
        }

    private fun bareContext(): Context =
        object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this

            override fun getSystemService(name: String): Any? = null
        }

    private fun providerApplication(): Application =
        object : Application(), Configuration.Provider {
            override val workManagerConfiguration: Configuration
                get() =
                    Configuration.Builder()
                        .setWorkerFactory(
                            object : WorkerFactory() {
                                override fun createWorker(
                                    appContext: Context,
                                    workerClassName: String,
                                    workerParameters: WorkerParameters,
                                ): ListenableWorker? = null
                            }
                        )
                        .build()

            override fun getApplicationContext(): Context = this
        }

    private fun noopBackend(): GroupsV2CryptoBackend =
        object : GroupsV2CryptoBackend {
            override val localDeviceId: UUID = UUID.randomUUID()

            override fun hasLocalSenderKeyInTransaction(groupId: UUID) = false

            override fun deleteLocalSenderKeyInTransaction(groupId: UUID) = Unit

            override fun createLocalSenderKeySkdmInTransaction(groupId: UUID) = ByteArray(0)

            override fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray) =
                ByteArray(0)

            override fun decryptBroadcastInTransaction(
                groupId: UUID,
                senderUserId: UUID,
                ciphertext: ByteArray,
            ): BroadcastDecryptResult = BroadcastDecryptResult.MissingSenderKey(senderUserId)

            override fun processSenderKeyDistributionInTransaction(
                groupId: UUID,
                senderUserId: UUID,
                skdmBytes: ByteArray,
            ) = Unit

            override fun containsPeerSessionInTransaction(peerId: UUID) = false

            override fun hasPeerSession(peerId: UUID) = false

            override fun deletePeerSessionInTransaction(peerId: UUID) = Unit

            override fun establishGroupPeer(
                peer: UUID,
                requestID: UUID,
                response: JSONObject,
                autoAcceptUnverifiedChange: Boolean,
            ) = Unit

            override fun sealPairwiseInTransaction(peerId: UUID, plaintext: ByteArray) =
                1 to ByteArray(0)

            override fun openPairwiseInTransaction(
                peerId: UUID,
                cipherType: Int,
                ciphertext: ByteArray,
            ) = ByteArray(0)
        }

    private fun makeModel(app: Application): VipiModel {
        val dir = app.noBackupFilesDir
        val diskStore =
            object : PrivateRecordStorage {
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
        val keyProvider =
            object : PrivateRecordKeyProvider {
                private val keys = ConcurrentHashMap<String, SecretKey>()

                override fun getKey(alias: String): SecretKey? = keys[alias]

                override fun generateKey(alias: String): SecretKey =
                    KeyGenerator.getInstance("AES")
                        .apply { init(256) }
                        .generateKey()
                        .also { keys[alias] = it }
            }
        val records = PrivateRecords(File(dir, "auth"), keyProvider, diskStore)
        val invites = PrivateRecords(File(dir, "invites"), keyProvider, diskStore)
        val auth = Authentication(app, records, Dispatchers.IO)
        val workflow =
            object : VipiWorkflowBoundary {
                override fun transport(
                    authentication: Authentication,
                    userID: String,
                ): ChatTransport = error("Unused in A9 unit test")

                override fun requestPush(context: Context, registration: Boolean) = Unit

                override fun cancelPush(context: Context) = Unit

                override fun foregroundEvents(
                    scope: CoroutineScope,
                    authentication: Authentication,
                    chat: ChatSession,
                ): ForegroundInboxEvents = error("Unused in A9 unit test")

                override fun deletionTransport(authentication: Authentication): DeletionTransport? =
                    null

                override fun translationClient(): LanguageTranslation =
                    Proxy.newProxyInstance(
                        LanguageTranslation::class.java.classLoader,
                        arrayOf(LanguageTranslation::class.java),
                    ) { _, method, _ ->
                        when (method.name) {
                            "close" -> Unit
                            "toString" -> "NoopTranslator"
                            else -> null
                        }
                    } as LanguageTranslation
            }
        return VipiModel(
            application = app,
            savedStateHandle = SavedStateHandle(),
            translator = workflow.translationClient(),
            workflow = workflow,
            inviteRecords = invites,
            authentication = auth,
        )
    }

    private fun fakeApp(dir: File, prefs: InMemoryPrefs): Application =
        object : Application() {
            override fun getApplicationContext(): Context = this

            override fun getPackageName(): String = "co.fallsoft.vipi"

            override fun getNoBackupFilesDir(): File = dir

            override fun getFilesDir(): File = dir

            override fun getCacheDir(): File = dir

            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs

            override fun getSystemService(name: String): Any? = null
        }

    private class InMemoryPrefs : SharedPreferences {
        private val data = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? =
            data[key] as? String ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            data[key] as? Float ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            data[key] as? Boolean ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val updates = mutableMapOf<String, Any?>()
                private var clear = false

                override fun putString(k: String?, v: String?) = apply { updates[k!!] = v }

                override fun putStringSet(k: String?, v: MutableSet<String>?) = apply {
                    updates[k!!] = v?.toSet()
                }

                override fun putInt(k: String?, v: Int) = apply { updates[k!!] = v }

                override fun putLong(k: String?, v: Long) = apply { updates[k!!] = v }

                override fun putFloat(k: String?, v: Float) = apply { updates[k!!] = v }

                override fun putBoolean(k: String?, v: Boolean) = apply { updates[k!!] = v }

                override fun remove(k: String?) = apply { updates[k!!] = null }

                override fun clear() = apply { clear = true }

                override fun commit(): Boolean {
                    apply()
                    return true
                }

                override fun apply() {
                    if (clear) data.clear()
                    for ((k, v) in updates) {
                        if (v == null) data.remove(k) else data[k] = v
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
}
