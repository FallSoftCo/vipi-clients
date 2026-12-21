package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.ParcelFileDescriptor
import androidx.lifecycle.SavedStateHandle
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.app.acceptFriendInvitationUrl
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.auth.FriendInvitationLink
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabItem
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabLwwRegister
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.ParsedReceiptLineItem
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.TabSettlementState
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.Wave6BChatHooks
import co.fallsoft.vipi.chat.resolveCurrencySwitch
import co.fallsoft.vipi.chat.resolveLivePaymentRequestStatus
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.groups.GroupInviteLinkCrypto
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.media.AndroidOfflineVoiceTranscriber
import co.fallsoft.vipi.media.VoiceCaptionOptInStore
import co.fallsoft.vipi.media.VoiceNoteTranscriptController
import co.fallsoft.vipi.media.VoiceNoteTranscriptEngine
import co.fallsoft.vipi.media.VoiceTranscriptCache
import co.fallsoft.vipi.media.VoiceTranscriptCapability
import co.fallsoft.vipi.media.VoiceTranscriptEngineProbe
import co.fallsoft.vipi.media.VoiceTranscriptLocaleMatch
import co.fallsoft.vipi.media.VoiceTranscriptMetadata
import co.fallsoft.vipi.media.VoiceTranscriptSegment
import co.fallsoft.vipi.media.VoiceTranscriptUiState
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Focused non-tautological unit tests for `RC6-A11`:
 * - Offline voice transcription timeout derivation, truncation flag, stale task-token guard,
 *   active-call arbitration, and `VoiceTranscriptCache` purge-epoch bump on sign-out/erasure.
 * - `FriendInvitationLink` reserved names (`"join"`, `"group"`),
 *   `GroupsSession.joinGroupInviteLink` typed `ServiceFailure` propagation,
 *   `executePendingGroupJoin` clearing `pendingInvitation` on terminal
 *   `group_full`/`group_invite_link_unavailable`, and `Screen.LANGUAGE` invite routing.
 * - `VipiCollabStore` `KIND_IDENTITY_CHANGE` block, creditor `PATCH`/`SNAPSHOT` immutability,
 *   `isAuthorizedPaymentRequest`, and `resolveLivePaymentRequestStatus`.
 */
class A11VoiceInviteAndCollabUnitTest {
    private class OptInToggle(initial: Boolean = true) : VoiceCaptionOptInStore {
        private val flow = MutableStateFlow(initial)
        override val enabled: StateFlow<Boolean> = flow.asStateFlow()

        override fun setEnabled(enabled: Boolean) {
            flow.value = enabled
        }
    }

    private class MemoryPrefs : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = map.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? =
            (map[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (map[key] as? MutableSet<String>) ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = (map[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long = (map[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (map[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (map[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = map.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val writes = LinkedHashMap<String, Any?>()
                private val removals = LinkedHashSet<String>()
                private var clearAll = false

                override fun putString(key: String?, value: String?) = apply {
                    if (key != null) writes[key] = value
                }

                override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                    if (key != null) writes[key] = values
                }

                override fun putInt(key: String?, value: Int) = apply {
                    if (key != null) writes[key] = value
                }

                override fun putLong(key: String?, value: Long) = apply {
                    if (key != null) writes[key] = value
                }

                override fun putFloat(key: String?, value: Float) = apply {
                    if (key != null) writes[key] = value
                }

                override fun putBoolean(key: String?, value: Boolean) = apply {
                    if (key != null) writes[key] = value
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
                    if (clearAll) map.clear()
                    removals.forEach { map.remove(it) }
                    map.putAll(writes)
                }
            }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }

    private fun transcript(lang: String, text: String): VoiceTranscriptMetadata =
        VoiceTranscriptMetadata(
            engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
            languageCode = lang,
            localeIdentifier = "$lang-XX",
            audioDurationMs = 5_000L,
            segments = listOf(VoiceTranscriptSegment(0, text, 0L, 400L)),
            fullText = text,
            generatedAtEpochMs = 1_765_670_400_000L,
        )

    private fun testApp(dir: File, prefs: SharedPreferences): Application =
        object : Application() {
            override fun getApplicationContext(): Context = this

            override fun getPackageName(): String = "co.fallsoft.vipi"

            override fun getNoBackupFilesDir(): File = dir

            override fun getFilesDir(): File = dir

            override fun getCacheDir(): File = File(dir, "cache").apply { mkdirs() }

            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
        }

    private fun makeModel(
        dir: File,
        prefs: SharedPreferences,
        persistedUser: String? = null,
    ): VipiModel {
        val app = testApp(dir, prefs)
        val disk =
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
        val keys =
            object : PrivateRecordKeyProvider {
                private val store = ConcurrentHashMap<String, SecretKey>()

                override fun getKey(alias: String): SecretKey? = store[alias]

                override fun generateKey(alias: String): SecretKey =
                    KeyGenerator.getInstance("AES")
                        .apply { init(256) }
                        .generateKey()
                        .also { store[alias] = it }
            }
        val authRecords = PrivateRecords(File(dir, "auth"), keys, disk)
        val inviteRecords = PrivateRecords(File(dir, "invites"), keys, disk)
        val auth = Authentication(app, authRecords, Dispatchers.IO)
        if (persistedUser != null) auth.applyDeferredInitialUserId(persistedUser)
        val translator =
            Proxy.newProxyInstance(
                LanguageTranslation::class.java.classLoader,
                arrayOf(LanguageTranslation::class.java),
            ) { _, method, _ ->
                if (method.name == "close") Unit else null
            } as LanguageTranslation
        val workflow =
            object : VipiWorkflowBoundary {
                override fun transport(
                    authentication: Authentication,
                    userID: String,
                ): ChatTransport = error("unused")

                override fun requestPush(context: Context, registration: Boolean) = Unit

                override fun cancelPush(context: Context) = Unit

                override fun foregroundEvents(
                    scope: CoroutineScope,
                    authentication: Authentication,
                    chat: ChatSession,
                ): ForegroundInboxEvents = error("unused")

                override fun deletionTransport(authentication: Authentication): DeletionTransport? =
                    null

                override fun translationClient(): LanguageTranslation = translator
            }
        return VipiModel(
            application = app,
            savedStateHandle = SavedStateHandle(),
            translator = translator,
            workflow = workflow,
            inviteRecords = inviteRecords,
            authentication = auth,
        )
    }

    @Test
    fun transcriberTimeoutAndTruncationHelpersDeriveFromDecodedPcm() {
        val bytesPerSec = AndroidOfflineVoiceTranscriber.PCM_SAMPLE_RATE_HZ * 2
        assertEquals(45_000L, AndroidOfflineVoiceTranscriber.deriveSttTimeoutMs(0))
        assertEquals(45_000L, AndroidOfflineVoiceTranscriber.deriveSttTimeoutMs(10 * bytesPerSec))
        assertEquals(75_000L, AndroidOfflineVoiceTranscriber.deriveSttTimeoutMs(45 * bytesPerSec))
        assertEquals(120_000L, AndroidOfflineVoiceTranscriber.deriveSttTimeoutMs(200 * bytesPerSec))

        // 1. DURATION_CAP: even when container lies with audioDurationMs = 10_000, cap truncation
        // reports truncatedAtMs = 120_000L and effective duration >= 121_000L.
        val capResolved =
            AndroidOfflineVoiceTranscriber.resolveDurationAndTruncation(
                reportedDurationMs = 10_000L,
                decodedPcmBytes = 120 * bytesPerSec,
                truncationReason = AndroidOfflineVoiceTranscriber.TruncationReason.DURATION_CAP,
            )
        val capMeta =
            VoiceTranscriptMetadata(
                engine = VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                languageCode = "en",
                localeIdentifier = "en-US",
                audioDurationMs = capResolved.audioDurationMs,
                truncatedAtMs = capResolved.truncatedAtMs,
                segments = listOf(VoiceTranscriptSegment(0, "Hello", 0L, 400L)),
                fullText = "Hello",
                generatedAtEpochMs = 1_765_670_400_000L,
            )
        assertTrue(capMeta.isTruncated)
        assertEquals(120_000L, capMeta.truncatedAtMs)
        assertEquals(121_000L, capMeta.audioDurationMs)

        // 2. EARLY_ABORT (wall-clock/iteration limit on short clip): preserves short clip duration
        // instead of inflating to 121_000ms while still marking isTruncated == true.
        val earlyWithHeader =
            AndroidOfflineVoiceTranscriber.resolveDurationAndTruncation(
                reportedDurationMs = 10_000L,
                decodedPcmBytes = 2 * bytesPerSec,
                truncationReason = AndroidOfflineVoiceTranscriber.TruncationReason.EARLY_ABORT,
            )
        assertEquals(2_000L, earlyWithHeader.truncatedAtMs)
        assertEquals(10_000L, earlyWithHeader.audioDurationMs)
        val earlyMeta =
            capMeta.copy(
                audioDurationMs = earlyWithHeader.audioDurationMs,
                truncatedAtMs = earlyWithHeader.truncatedAtMs,
            )
        assertTrue(earlyMeta.isTruncated)

        val earlyLyingHeader =
            AndroidOfflineVoiceTranscriber.resolveDurationAndTruncation(
                reportedDurationMs = 0L,
                decodedPcmBytes = 2 * bytesPerSec,
                truncationReason = AndroidOfflineVoiceTranscriber.TruncationReason.EARLY_ABORT,
            )
        assertEquals(2_000L, earlyLyingHeader.truncatedAtMs)
        assertEquals(3_000L, earlyLyingHeader.audioDurationMs)
        assertTrue(
            capMeta
                .copy(
                    audioDurationMs = earlyLyingHeader.audioDurationMs,
                    truncatedAtMs = earlyLyingHeader.truncatedAtMs,
                )
                .isTruncated
        )

        // 3. EARLY_ABORT with 2..31 PCM bytes (decodedDurationMs = 0L) clamps truncatedAtMs to 1L
        // so VoiceTranscriptMetadata.init (`truncatedAtMs > 0L`) never crashes.
        val earlyTiny =
            AndroidOfflineVoiceTranscriber.resolveDurationAndTruncation(
                reportedDurationMs = 0L,
                decodedPcmBytes = 16,
                truncationReason = AndroidOfflineVoiceTranscriber.TruncationReason.EARLY_ABORT,
            )
        assertEquals(1L, earlyTiny.truncatedAtMs)
        assertEquals(1_001L, earlyTiny.audioDurationMs)
        val tinyMeta =
            capMeta.copy(
                audioDurationMs = earlyTiny.audioDurationMs,
                truncatedAtMs = earlyTiny.truncatedAtMs,
            )
        assertTrue(tinyMeta.isTruncated)
    }

    @Test
    fun sameExponentCurrencySwitchClearsTaxTipAndServiceWhenReceiptItemsCleared() {
        val usdItems = listOf(ParsedReceiptLineItem("r1", "Pasta", 1_500L, "USD"))
        val usdToEur =
            resolveCurrencySwitch(
                currentCurrency = "USD",
                nextCurrency = "EUR",
                receiptItems = usdItems,
            )
        assertFalse(usdToEur.exponentChanged)
        assertTrue(usdToEur.clearReceiptItems)
        assertTrue(usdToEur.clearTaxAndTipInputs)
        assertTrue(usdToEur.clearServiceInput)

        val usdToJpy =
            resolveCurrencySwitch(
                currentCurrency = "USD",
                nextCurrency = "JPY",
                receiptItems = emptyList(),
            )
        assertTrue(usdToJpy.exponentChanged)
        assertFalse(usdToJpy.clearReceiptItems)
        assertTrue(usdToJpy.clearTaxAndTipInputs)
        assertTrue(usdToJpy.clearServiceInput)

        val sameExpNoItems =
            resolveCurrencySwitch(
                currentCurrency = "USD",
                nextCurrency = "EUR",
                receiptItems = emptyList(),
            )
        assertFalse(sameExpNoItems.exponentChanged)
        assertFalse(sameExpNoItems.clearReceiptItems)
        assertFalse(sameExpNoItems.clearTaxAndTipInputs)
        assertFalse(sameExpNoItems.clearServiceInput)
    }

    @Test
    fun transcriptControllerRejectsStaleTaskTokenAndArbitratesActiveCalls() = runBlocking {
        val vault = TestVaultStore()
        val optIn = OptInToggle(true)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            // 1. Stale task-token guard: job 1 hangs in transcribe, gets cancelled & replaced by
            // job 2, then job 1 resolves late with stale text/error — job 2 MUST remain intact.
            val firstStarted = CompletableDeferred<Unit>()
            val releaseFirst = CompletableDeferred<Unit>()
            var callIndex = 0
            val engine =
                object : VoiceNoteTranscriptEngine {
                    override fun isDeviceSupported(): Boolean = true

                    override suspend fun probeCandidateLanguages(
                        candidateLanguageCodes: List<String>
                    ): VoiceTranscriptEngineProbe =
                        VoiceTranscriptEngineProbe(
                            capability =
                                VoiceTranscriptCapability.AvailableOffline(
                                    VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                                    "es-ES",
                                    180_000L,
                                ),
                            installedMatches =
                                listOf(
                                    VoiceTranscriptLocaleMatch("es", "es-ES"),
                                    VoiceTranscriptLocaleMatch("en", "en-US"),
                                ),
                        )

                    override suspend fun transcribe(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata {
                        val idx = ++callIndex
                        if (idx == 1) {
                            firstStarted.complete(Unit)
                            releaseFirst.await()
                            return transcript("es", "STALE_RESULT")
                        }
                        return transcript(languageCode, "FRESH_RESULT")
                    }
                }
            val openAudio: suspend () -> ParcelFileDescriptor = { error("never opened") }
            val controller =
                VoiceNoteTranscriptController(
                    attachmentId = UUID.randomUUID().toString(),
                    candidateLanguages = listOf("es", "en"),
                    durationMs = 5_000L,
                    vault = vault,
                    engine = engine,
                    optInStore = optIn,
                    scope = scope,
                    canRunTranscription = { true },
                )
            controller.onCaptionTriggerClick(openAudio)
            firstStarted.await()
            controller.switchSpokenLanguage("en", openAudio)
            delay(20)
            releaseFirst.complete(Unit)
            delay(20)
            val stateAfter = controller.uiState as? VoiceTranscriptUiState.Ready
            assertNotNull(stateAfter)
            assertEquals("FRESH_RESULT", stateAfter!!.metadata.fullText)
            assertEquals("en", stateAfter.metadata.languageCode)

            // 2. Active-call arbitration: blocks start when call active, and drops late result if
            // a call starts mid-transcription.
            var callAllowed = false
            var probes = 0
            val callEngine =
                object : VoiceNoteTranscriptEngine {
                    override fun isDeviceSupported(): Boolean = true

                    override suspend fun probeCandidateLanguages(
                        candidateLanguageCodes: List<String>
                    ): VoiceTranscriptEngineProbe {
                        probes++
                        return VoiceTranscriptEngineProbe(
                            VoiceTranscriptCapability.AvailableOffline(
                                VoiceTranscriptMetadata.ENGINE_ANDROID_ON_DEVICE,
                                "es-ES",
                                180_000L,
                            ),
                            installedMatches = listOf(VoiceTranscriptLocaleMatch("es", "es-ES")),
                        )
                    }

                    override suspend fun transcribe(
                        openAudio: suspend () -> ParcelFileDescriptor,
                        languageCode: String,
                        audioDurationMs: Long,
                    ): VoiceTranscriptMetadata {
                        callAllowed = false
                        return transcript("es", "MUST_NOT_CACHE_DURING_CALL")
                    }
                }
            val attId = UUID.randomUUID().toString()
            val callController =
                VoiceNoteTranscriptController(
                    attachmentId = attId,
                    candidateLanguages = listOf("es"),
                    durationMs = 5_000L,
                    vault = vault,
                    engine = callEngine,
                    optInStore = optIn,
                    scope = scope,
                    canRunTranscription = { callAllowed },
                )
            callController.onCaptionTriggerClick(openAudio)
            delay(15)
            assertEquals(0, probes)
            assertFalse(callController.expanded)
            assertEquals(VoiceTranscriptUiState.Idle, callController.uiState)

            callAllowed = true
            callController.onCaptionTriggerClick(openAudio)
            delay(20)
            assertEquals(1, probes)
            assertFalse(callController.expanded)
            assertEquals(VoiceTranscriptUiState.Idle, callController.uiState)
            assertNull(VoiceTranscriptCache.read(vault, attId))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun wave6bGlobalPurgeEpochBlocksInFlightTranscriptWriteOnSignOutOrErasure() {
        val vault = TestVaultStore()
        val attId = UUID.randomUUID().toString()
        val startedToken = VoiceTranscriptCache.currentDeletionToken()
        val epochBefore = VoiceTranscriptCache.currentGlobalPurgeEpoch()

        Wave6BChatHooks.bumpGlobalPurgeEpochs()

        assertTrue(VoiceTranscriptCache.currentGlobalPurgeEpoch() > epochBefore)
        assertFalse(
            VoiceTranscriptCache.writeIfNotDeleted(
                vault = vault,
                attachmentId = attId,
                metadata = transcript("ja", "こんにちは"),
                startedAtToken = startedToken,
            )
        )
        assertNull(VoiceTranscriptCache.read(vault, attId))
    }

    @Test
    fun inviteLinksReserveJoinAndGroupRouteFromLanguageScreenAndPropagateTypedFailures() =
        runBlocking {
            assertNull(FriendInvitationLink.username("https://api.mambovipi.app/invite/join"))
            assertNull(FriendInvitationLink.username("https://api.mambovipi.app/invite/group"))
            assertNull(FriendInvitationLink.username("co.fallsoft.vipi://invite/Join"))
            assertNull(FriendInvitationLink.username("co.fallsoft.vipi://invite/Group"))

            // Guest on Screen.LANGUAGE receiving friend or group invite routes to Screen.WELCOME.
            val tmpDir = Files.createTempDirectory("vipi-a11-invite").toFile()
            try {
                val prefs = MemoryPrefs()
                prefs
                    .edit()
                    .putInt("onboardingVersion", 3)
                    .putString("onboardingStep", Screen.LANGUAGE.name)
                    .commit()
                val model = makeModel(tmpDir, prefs, persistedUser = null)
                assertEquals(Screen.LANGUAGE, model.screen)
                val token = "Aa_-" + "k".repeat(39)
                assertTrue(model.acceptFriendInvitationUrl(FriendInvitationLink.groupUrl(token)))
                assertEquals(Screen.WELCOME, model.screen)
                assertEquals(token, model.pendingInvitation?.token)
                assertTrue(model.pendingInvitation?.isGroup == true)

                // Cold start with stored Screen.LANGUAGE and pending invite lands on
                // Screen.WELCOME.
                val coldModel = makeModel(tmpDir, prefs, persistedUser = null)
                assertEquals(Screen.WELCOME, coldModel.screen)

                // Typed ServiceFailure propagation on GroupsAPI.joinInviteLinkV2.
                for (code in listOf("group_full", "group_invite_link_unavailable")) {
                    val status = if (code == "group_full") 409 else 404
                    val transport =
                        object : ChatTransport {
                            override suspend fun request(
                                method: String,
                                path: String,
                                body: JSONObject?,
                                device: DeviceCredential?,
                                query: Map<String, String>,
                            ): JSONObject {
                                throw ServiceFailure(status, code)
                            }
                        }
                    val api = GroupsAPI(transport, DeviceCredential(UUID.randomUUID(), "tok"))
                    val thrown =
                        try {
                            val claim =
                                GroupInviteLinkCrypto.claimToken(
                                    GroupInviteLinkCrypto.generateToken()
                                )
                            api.joinInviteLinkV2(claim, UUID.randomUUID())
                            null
                        } catch (failure: ServiceFailure) {
                            failure
                        }
                    assertNotNull("Expected ServiceFailure($code)", thrown)
                    assertEquals(code, thrown!!.code)
                    assertEquals(status, thrown.status)
                }
            } finally {
                tmpDir.deleteRecursively()
            }
        }

    @Test
    fun collabStoreBlocksIdentityChangeFreezesCreditorTermsAndGuardsPaymentRequests() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val other = UUID.randomUUID()
        val splitId = UUID.randomUUID().toString()
        val vault = TestVaultStore(account = account)
        val ref = ConversationRef.Direct(peer)

        vault.transaction {
            MessageRequests.markAcceptedInTransaction(vault, peer)
            PeerPaymentProfileStore.markIdentityChangeInTransaction(vault, peer)
        }
        val createObj =
            TabSplitCollabCodec.createSplitObject(
                splitId = splitId,
                title = "Sushi Dinner",
                currency = "USD",
                totalMinor = 10_000L,
                creditorId = peer.toString(),
                sharesMinor = mapOf(peer.toString() to 5_000L, account.toString() to 5_000L),
                groupId = null,
                nowMs = 1_765_670_400_000L,
            )
        val blockedByIdentityChange = vault.transaction {
            VipiCollabStore.receiveInTransaction(
                vault = vault,
                ref = ref,
                sender = peer,
                incoming = createObj,
                nowMs = 1_765_670_400_000L,
            )
        }
        assertNull(
            "KIND_IDENTITY_CHANGE must fail closed in VipiCollabStore.receiveInTransaction",
            blockedByIdentityChange,
        )

        // Clear identity change lock: initial CREATE succeeds, then creditor PATCH & SNAPSHOT
        // MUST NOT mutate financial terms or add non-"share:" participant_id items.
        vault.transaction {
            PeerPaymentProfileStore.clearIdentityChangeInTransaction(vault, peer)
            assertNotNull(
                VipiCollabStore.receiveInTransaction(
                    vault = vault,
                    ref = ref,
                    sender = peer,
                    incoming = createObj,
                    nowMs = 1_765_670_400_000L,
                )
            )
        }
        val laterHlc = CollabHlc.tick(1_765_670_405_000L, createObj.hlc, peer.toString())
        val tamperedSnapshot =
            createObj.copy(
                op = CollabOp.SNAPSHOT,
                hlc = laterHlc,
                title = "Altered Dinner",
                fields =
                    createObj.fields +
                        mapOf(
                            "total_minor" to
                                CollabLwwRegister(CollabJsonValue.IntNum(999_999L), laterHlc),
                            "currency" to CollabLwwRegister(CollabJsonValue.Str("JPY"), laterHlc),
                        ),
                items =
                    createObj.items +
                        mapOf(
                            "SneakyRow" to
                                CollabItem(
                                    rank = "a9",
                                    deleted = false,
                                    hlc = laterHlc,
                                    data =
                                        mapOf(
                                            "participant_id" to
                                                CollabJsonValue.Str(account.toString()),
                                            "amount_minor" to CollabJsonValue.IntNum(999_999L),
                                        ),
                                )
                        ),
                actorState =
                    mapOf(
                        peer.toString().lowercase() to
                            mapOf(
                                "confirmed_${account.toString().lowercase()}" to
                                    CollabLwwRegister(CollabJsonValue.Str("confirmed"), laterHlc)
                            )
                    ),
            )
        val merged = vault.transaction {
            VipiCollabStore.receiveInTransaction(
                vault = vault,
                ref = ref,
                sender = peer,
                incoming = tamperedSnapshot,
                nowMs = 1_765_670_405_000L,
            )
        }
        assertNotNull(merged)
        assertEquals("Sushi Dinner", merged!!.title)
        assertEquals("USD", TabSplitCollabCodec.currency(merged))
        assertEquals(10_000L, TabSplitCollabCodec.totalMinor(merged))
        assertFalse(merged.items.containsKey("SneakyRow"))
        assertEquals(
            5_000L,
            TabSplitCollabCodec.sharesMinor(merged)[account.toString().lowercase()],
        )
        assertEquals(
            TabSettlementState.CONFIRMED,
            TabSplitCollabCodec.settlementState(merged, account.toString()),
        )

        // isAuthorizedPaymentRequest + resolveLivePaymentRequestStatus checks.
        val validReq =
            PaymentRequestPayload(
                splitId = splitId,
                title = "Sushi Dinner",
                amountMinor = 5_000L,
                currency = "USD",
                memo = "Sushi Dinner",
                creditorId = peer.toString(),
                creditorRails = emptyList(),
            )
        assertTrue(
            PeerPaymentProfileStore.isAuthorizedPaymentRequest(validReq, false, peer, account)
        )
        assertFalse(
            PeerPaymentProfileStore.isAuthorizedPaymentRequest(validReq, true, peer, account)
        )
        assertFalse(
            PeerPaymentProfileStore.isAuthorizedPaymentRequest(
                validReq.copy(creditorId = other.toString()),
                false,
                peer,
                account,
            )
        )
        assertFalse(
            PeerPaymentProfileStore.isAuthorizedPaymentRequest(
                validReq.copy(creditorId = "1-1-4001-8001-1"),
                false,
                peer,
                account,
            )
        )
        assertEquals(
            TabSettlementState.CONFIRMED,
            resolveLivePaymentRequestStatus(validReq, false, peer, account, merged),
        )
        assertEquals(
            TabSettlementState.OPEN,
            resolveLivePaymentRequestStatus(
                validReq.copy(currency = "EUR"),
                false,
                peer,
                account,
                merged,
            ),
        )
        assertEquals(
            TabSettlementState.OPEN,
            resolveLivePaymentRequestStatus(
                validReq.copy(amountMinor = 1_000L),
                false,
                peer,
                account,
                merged,
            ),
        )
        assertEquals(
            TabSettlementState.OPEN,
            resolveLivePaymentRequestStatus(
                validReq.copy(creditorId = other.toString()),
                false,
                peer,
                account,
                merged,
            ),
        )
    }
}
