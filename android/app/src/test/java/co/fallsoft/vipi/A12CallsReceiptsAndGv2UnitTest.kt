package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.CallSessionHandle
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.EncryptedSealedReceipt
import co.fallsoft.vipi.chat.LinkSnapshot
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.PeerLearningContextStore
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.PeerTimezoneStore
import co.fallsoft.vipi.chat.ProfileAvatar
import co.fallsoft.vipi.chat.SealedReceiptOutbox
import co.fallsoft.vipi.chat.SealedReceiptSendResult
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.isActionableGlobalNoticeError
import co.fallsoft.vipi.chat.isActionableSessionError
import co.fallsoft.vipi.chat.storeAvatar
import co.fallsoft.vipi.crypto.GroupsVaultKinds
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.RoutedMessage
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.BroadcastDecryptResult
import co.fallsoft.vipi.groups.GroupIncoming
import co.fallsoft.vipi.groups.GroupV2SKDMPayload
import co.fallsoft.vipi.groups.GroupsV2CryptoBackend
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.groups.SkdmPeerSkipState
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallForegroundService
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.PcmFrameSnapshot
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.VoiceCallStatsSnapshot
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.shouldShowFullScreenCallGuidance
import co.fallsoft.vipi.transport.CallAudioArbitration
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.TurnCredentialsClient
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class A12CallsReceiptsAndGv2UnitTest {
    @Before
    fun setUp() {
        PushDelivery.debugWorkCanceller = { _, _ -> }
    }

    @After
    fun tearDown() {
        PushDelivery.debugWorkCanceller = null
        CallAudioArbitration.setVoiceCallActive(false)
    }

    private class InMemoryVault(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val data = linkedMapOf<Pair<String, String>, ByteArray>()

        override fun <T> transaction(block: () -> T): T {
            val snapshot = data.mapValues { it.value.copyOf() }
            return try {
                block()
            } catch (error: Throwable) {
                data.clear()
                data.putAll(snapshot)
                throw error
            }
        }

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

    private class InMemoryKeyProvider : PrivateRecordKeyProvider {
        private val keys = linkedMapOf<String, SecretKey>()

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

    private class TestApp(private val root: File) : Application() {
        private val prefsByName = linkedMapOf<String, SharedPreferences>()

        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = File(root, "files").apply { mkdirs() }

        override fun getNoBackupFilesDir(): File = File(root, "no_backup").apply { mkdirs() }

        override fun getCacheDir(): File = File(root, "cache").apply { mkdirs() }

        @Synchronized
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
            prefsByName.getOrPut(name ?: "default") { InMemorySharedPreferences() }

        override fun getSystemService(name: String): Any? = null
    }

    private class FakeAudio : CallAudioController {
        override val routeState: CallAudioRouteState = CallAudioRouteState()
        override val pcmSnapshot: PcmFrameSnapshot = PcmFrameSnapshot()

        override fun activateForCall(
            onRouteChanged: (CallAudioRouteState) -> Unit,
            onAudioFocusLost: (transient: Boolean) -> Unit,
            onAudioFocusGained: () -> Unit,
        ) = Unit

        override fun startNetworkMonitor(onNetworkTransition: () -> Unit) = Unit

        override fun setSpeakerEnabled(enabled: Boolean) = Unit

        override fun selectRoute(route: CallAudioRoute) = Unit

        override fun switchToPhoneMic() = Unit

        override fun onPreEncoderPcm(
            bytes: ByteArray,
            sampleRateHz: Int,
            channels: Int,
            muted: Boolean,
        ) = Unit

        override fun playEarcon(kind: CallEarconKind, haptic: Boolean) = Unit

        override fun release() = Unit
    }

    private class FakeEngine : VoiceCallMediaEngine {
        var preparedOfferCount = 0
        var iceRestartCount = 0
        var updatedIceServers: List<IceServerConfig>? = null
        var lastListener: VoiceCallEngineListener? = null
        var lastIceServers: List<IceServerConfig>? = null
        private var micEnabled = false
        private var remoteMuted = true

        override val isMicEnabled: Boolean
            get() = micEnabled

        override val isRemotePlayoutMuted: Boolean
            get() = remoteMuted

        override val isRedEnabled: Boolean = false
        override var isClipsChannelOpen: Boolean = false

        override fun startOutgoingCall(
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            lastIceServers = iceServers
            lastListener = listener
            micEnabled = true
            remoteMuted = false
        }

        override fun prepareIncomingOffer(
            remoteOfferSdp: String,
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            preparedOfferCount++
            lastIceServers = iceServers
            lastListener = listener
            micEnabled = false
            remoteMuted = true
        }

        override fun answerIncomingCall() {
            micEnabled = true
            remoteMuted = false
        }

        override fun applyRemoteAnswer(remoteAnswerSdp: String) = Unit

        override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) = Unit

        override fun addRemoteIceCandidate(candidate: IceCandidatePayload) = Unit

        override fun setMicrophoneMuted(muted: Boolean) {
            micEnabled = !muted
        }

        override fun setRemotePlayoutMuted(muted: Boolean) {
            remoteMuted = muted
        }

        override fun setRedEnabled(enabled: Boolean) = Unit

        override fun restartIce() {
            iceRestartCount++
        }

        override fun updateIceServersAndRestartIce(iceServers: List<IceServerConfig>) {
            iceRestartCount++
            updatedIceServers = iceServers
        }

        override fun sendHealthPacket(packet: CallHealthPacket): Boolean = false

        override fun sendInstantClip(
            clipId: String,
            bytes: ByteArray,
            durationMs: Int,
            mime: String,
        ): Boolean = false

        override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) = Unit

        override fun close() = Unit
    }

    private fun testOfferSignal(callId: String, nowMs: Long): CallSignalPayload =
        CallSignalPayload(
            callId = callId,
            type = CallSignalType.OFFER,
            sentAtMs = nowMs,
            sdp =
                "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n" +
                    "a=ice-ufrag:a12ufrag\r\n" +
                    "a=ice-pwd:a12password0123456789abcd\r\n" +
                    "a=fingerprint:sha-256 " +
                    "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:" +
                    "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99\r\n",
        )

    private fun trustPeer(vault: VaultStore, peer: UUID, device: UUID = UUID.randomUUID()) {
        vault.transaction {
            vault.put("accepted-peer", peer.toString(), byteArrayOf(1))
            vault.put("peer-device", peer.toString(), device.toString().toByteArray(Charsets.UTF_8))
        }
    }

    private fun testJwt(sub: String, expSec: Long): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val hdr = enc.encodeToString("""{"alg":"none","typ":"JWT"}""".toByteArray(Charsets.UTF_8))
        val body =
            enc.encodeToString("""{"sub":"$sub","exp":$expSec}""".toByteArray(Charsets.UTF_8))
        return "$hdr.$body.sig"
    }

    // --- 1. CallForegroundService eligibility & start-command gating ---

    @Test
    fun callForegroundServiceGatesStartAndPromotionWithoutUntypedFallback() {
        assertTrue(CallForegroundService.canAttemptStart(true, true))
        assertFalse(CallForegroundService.canAttemptStart(false, true))
        assertFalse(CallForegroundService.canAttemptStart(true, false))
        assertFalse(CallForegroundService.canAttemptStart(false, false))

        assertTrue(CallForegroundService.shouldPromoteOnStartCommand(false, true, true))
        assertFalse(CallForegroundService.shouldPromoteOnStartCommand(true, true, true))
        assertFalse(CallForegroundService.shouldPromoteOnStartCommand(false, false, true))
        assertFalse(CallForegroundService.shouldPromoteOnStartCommand(false, true, false))
    }

    // --- 2. Lock-screen call visibility & API 34+ full-screen intent guidance ---

    @Test
    fun lockScreenFlagsStrictlyFollowLiveCallStates() {
        assertFalse(MainActivity.shouldShowCallOverLockScreen(null))
        assertFalse(MainActivity.shouldShowCallOverLockScreen(CallSessionState.IDLE))
        assertFalse(MainActivity.shouldShowCallOverLockScreen(CallSessionState.ENDED))
        assertTrue(MainActivity.shouldShowCallOverLockScreen(CallSessionState.INCOMING_RINGING))
        assertTrue(MainActivity.shouldShowCallOverLockScreen(CallSessionState.OUTGOING_DIALING))
        assertTrue(MainActivity.shouldShowCallOverLockScreen(CallSessionState.CONNECTING))
        assertTrue(MainActivity.shouldShowCallOverLockScreen(CallSessionState.CONNECTED))
        assertTrue(MainActivity.shouldShowCallOverLockScreen(CallSessionState.RECONNECTING))
        assertTrue(MainActivity.shouldShowCallOverLockScreen(CallSessionState.INSTANT_CLIPS))
    }

    @Test
    fun fullScreenCallGuidanceOnlyShowsOnApi34PlusWhenNotificationsOnAndFullScreenDenied() {
        assertFalse(shouldShowFullScreenCallGuidance(33, true, false))
        assertFalse(shouldShowFullScreenCallGuidance(34, false, false))
        assertFalse(shouldShowFullScreenCallGuidance(34, true, true))
        assertTrue(shouldShowFullScreenCallGuidance(34, true, false))
        assertTrue(shouldShowFullScreenCallGuidance(36, true, false))
    }

    // --- 3. Incoming call TURN lease + RINGING await + fallback ICE restart + sign-out
    // invalidation ---

    @Test
    fun incomingWarmupLeaseWaitsForTurnAndRingingAndRestartsOnFallbackAttach() = runBlocking {
        val vault = InMemoryVault()
        val peer = UUID.randomUUID()
        trustPeer(vault, peer)
        val turnGate = CompletableDeferred<TurnCredentialsResult>()
        val ringingSent = AtomicBoolean(false)
        val ringingGate = CompletableDeferred<Unit>()
        val invalidated = AtomicBoolean(false)
        val turnServers =
            listOf(
                IceServerConfig(
                    urls = listOf("turns:turn.example.org:5349"),
                    username = "u1",
                    credential = "p1",
                )
            )
        val sessionHandle =
            object : CallSessionHandle {
                override val sessionAccountId: UUID = vault.account
                override val isSessionClosed: Boolean = false

                override fun createCallSignalingBridge(): CallSignalingBridge =
                    error("not used in direct bridge test")
            }
        val bgBridge =
            object : CallSignalingBridge {
                override val accountId: UUID = vault.account
                override val vault: VaultStore = vault
                override val blockedPeers: Set<UUID> = emptySet()
                override val peersNeedingRecovery: Set<UUID> = emptySet()
                override val sessionHandle: CallSessionHandle = sessionHandle

                override fun peerDisplayName(peer: UUID): String = "Peer"

                override suspend fun fetchTurnCredentials(): TurnCredentialsResult =
                    turnGate.await()

                override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
                    if (signal.type == CallSignalType.RINGING) ringingSent.set(true)
                }

                override suspend fun sendSignalAndAwait(
                    peer: UUID,
                    signal: CallSignalPayload,
                ): Boolean {
                    if (signal.type == CallSignalType.RINGING) {
                        ringingGate.await()
                        ringingSent.set(true)
                    }
                    return true
                }

                override fun invalidate() {
                    invalidated.set(true)
                }

                override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
            }
        val engine = FakeEngine()
        val nowMs = 1_760_000_000_000L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller =
            VoiceCallController(
                engineFactory = { engine },
                audioFactory = ::FakeAudio,
                scope = scope,
                wallClockMs = { nowMs },
                monoClockMs = { 10_000L },
                autoStartTimers = false,
            )

        assertTrue(controller.onIncomingSignal(bgBridge, peer, testOfferSignal("call-1", nowMs)))
        val leaseWaiter =
            async(Dispatchers.Unconfined) {
                controller.awaitIncomingWarmupForSession(sessionHandle, 3_000L)
            }
        assertFalse(leaseWaiter.isCompleted)
        assertFalse(ringingSent.get())

        // Simulate fallback STUN-only TURN fetch completing while RINGING upload is still in
        // flight.
        turnGate.complete(TurnCredentialsClient.fallbackResult())
        assertFalse(leaseWaiter.isCompleted)
        assertEquals(1, engine.preparedOfferCount)

        // Complete RINGING upload -> session lease waiter releases immediately.
        ringingGate.complete(Unit)
        leaseWaiter.await()
        assertTrue(ringingSent.get())
        assertTrue(controller.shouldRefreshTurnCredentials(10_000L))

        // Reattaching while INCOMING_RINGING must NOT send a premature ICE restart offer.
        val freshBridge =
            object : CallSignalingBridge {
                override val accountId: UUID = vault.account
                override val vault: VaultStore = vault
                override val blockedPeers: Set<UUID> = emptySet()
                override val peersNeedingRecovery: Set<UUID> = emptySet()

                override fun peerDisplayName(peer: UUID): String = "Peer"

                override suspend fun fetchTurnCredentials(): TurnCredentialsResult =
                    TurnCredentialsResult(turnServers, ttlSeconds = 3_600, fromFallback = false)

                override fun sendSignal(peer: UUID, signal: CallSignalPayload) = Unit

                override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
            }
        controller.reattachBridge(freshBridge)
        assertEquals(0, engine.iceRestartCount)

        // Once answered (CONNECTING), reattaching a usable bridge while turnFromFallback is true
        // triggers an immediate ICE restart with fresh TURN credentials.
        controller.answerIncomingCall()
        controller.reattachBridge(freshBridge)
        assertEquals(1, engine.iceRestartCount)
        assertEquals(turnServers, engine.updatedIceServers)
        assertFalse(controller.shouldRefreshTurnCredentials(10_000L))

        // Explicit account sign-out invalidates the active bridge cleanly.
        controller.onAccountSignedOut()
        assertTrue(controller.onIncomingSignal(bgBridge, peer, testOfferSignal("call-2", nowMs)))
        controller.onAccountSignedOut()
        assertTrue(invalidated.get())
    }

    // --- 4. SealedReceiptOutbox caching, terminal statuses, 409 recovery, auth & storage rethrow
    // ---

    @Test
    fun sealedReceiptReusesCachedCiphertextAcrossTransientRetriesAndHandlesSubsets() = runBlocking {
        val vault = InMemoryVault()
        val peer = UUID.randomUUID()
        val dev = UUID.randomUUID()
        trustPeer(vault, peer, dev)
        val id1 = UUID.randomUUID()
        val id2 = UUID.randomUUID()
        val encryptCalls = AtomicInteger(0)
        val postedPayloads = mutableListOf<String>()
        val acknowledged = mutableListOf<UUID>()

        val fakeEncrypt: (List<UUID>) -> EncryptedSealedReceipt = { batchIds ->
            val seq = encryptCalls.incrementAndGet()
            EncryptedSealedReceipt(
                sendJson =
                    JSONObject()
                        .put("id", UUID.randomUUID().toString())
                        .put("recipient_device_id", dev.toString())
                        .put("ciphertext", "ct-seq-$seq-${batchIds.size}"),
                certExpiresMs = 60_000L,
            )
        }

        // 1. Transient 503 keeps cached ciphertext untouched.
        val r1 =
            SealedReceiptOutbox.sendBatchWithEncryptor(
                vault = vault,
                kind = "delivery",
                peer = peer,
                ids = listOf(id1),
                nowMs = 1_000L,
                encryptInTransaction = fakeEncrypt,
                post = { body ->
                    postedPayloads += body.toString()
                    throw ServiceFailure(503, "unavailable")
                },
                onAcknowledge = { acknowledged += it },
                onMarkPeerRecoveryNeeded = {},
                onRecordStorageFault = { false },
            )
        assertEquals(SealedReceiptSendResult.TRANSIENT_FAILED, r1)
        assertEquals(1, encryptCalls.get())
        assertTrue(acknowledged.isEmpty())

        // 2. IOException retry with expanded batch [id1, id2] MUST reuse cached [id1] ciphertext
        //    without re-invoking Signal encryption (ratchet NOT advanced!).
        val r2 =
            SealedReceiptOutbox.sendBatchWithEncryptor(
                vault = vault,
                kind = "delivery",
                peer = peer,
                ids = listOf(id1, id2),
                nowMs = 2_000L,
                encryptInTransaction = fakeEncrypt,
                post = { body ->
                    postedPayloads += body.toString()
                    throw IOException("offline")
                },
                onAcknowledge = { acknowledged += it },
                onMarkPeerRecoveryNeeded = {},
                onRecordStorageFault = { false },
            )
        assertEquals(SealedReceiptSendResult.TRANSIENT_FAILED, r2)
        assertEquals(1, encryptCalls.get())
        assertEquals(postedPayloads[0], postedPayloads[1])

        // 3. 429 rate limit also preserves exact cached ciphertext.
        val r3 =
            SealedReceiptOutbox.sendBatchWithEncryptor(
                vault = vault,
                kind = "delivery",
                peer = peer,
                ids = listOf(id1, id2),
                nowMs = 3_000L,
                encryptInTransaction = fakeEncrypt,
                post = { body ->
                    postedPayloads += body.toString()
                    throw ServiceFailure(429, "rate_limited")
                },
                onAcknowledge = { acknowledged += it },
                onMarkPeerRecoveryNeeded = {},
                onRecordStorageFault = { false },
            )
        assertEquals(SealedReceiptSendResult.RATE_LIMITED, r3)
        assertEquals(1, encryptCalls.get())
        assertEquals(postedPayloads[0], postedPayloads[2])

        // 4. Success acknowledges cached [id1] and clears cache so [id2] encrypts fresh next.
        val r4 =
            SealedReceiptOutbox.sendBatchWithEncryptor(
                vault = vault,
                kind = "delivery",
                peer = peer,
                ids = listOf(id1, id2),
                nowMs = 4_000L,
                encryptInTransaction = fakeEncrypt,
                post = { body ->
                    postedPayloads += body.toString()
                    JSONObject()
                },
                onAcknowledge = { acknowledged += it },
                onMarkPeerRecoveryNeeded = {},
                onRecordStorageFault = { false },
            )
        assertEquals(SealedReceiptSendResult.SENT, r4)
        assertEquals(1, encryptCalls.get())
        assertEquals(postedPayloads[0], postedPayloads[3])
        assertEquals(listOf(id1), acknowledged)
        assertNull(
            vault.get(
                SealedReceiptOutbox.KIND_CACHE,
                SealedReceiptOutbox.cacheKey("delivery", peer),
            )
        )

        // 5. Remaining [id2] encrypts once cleanly.
        val r5 =
            SealedReceiptOutbox.sendBatchWithEncryptor(
                vault = vault,
                kind = "delivery",
                peer = peer,
                ids = listOf(id2),
                nowMs = 5_000L,
                encryptInTransaction = fakeEncrypt,
                post = { JSONObject() },
                onAcknowledge = { acknowledged += it },
                onMarkPeerRecoveryNeeded = {},
                onRecordStorageFault = { false },
            )
        assertEquals(SealedReceiptSendResult.SENT, r5)
        assertEquals(2, encryptCalls.get())
        assertEquals(listOf(id1, id2), acknowledged)
    }

    @Test
    fun sealedReceiptDropsTerminalStatusesMarksRecoveryOn409AndRethrowsAuthAndStorageFaults() =
        runBlocking {
            val peer = UUID.randomUUID()
            for ((status, code, expectRecovery) in
                listOf(
                    Triple(400, "invalid_request", false),
                    Triple(403, "forbidden", false),
                    Triple(404, "recipient_unavailable", false),
                    Triple(410, "message_expired", false),
                    Triple(409, "recipient_identity_changed", true),
                    Triple(409, "conflict", true),
                    Triple(409, "message_id_conflict", false),
                )) {
                val vault = InMemoryVault()
                trustPeer(vault, peer)
                val msgId = UUID.randomUUID()
                val dropped = mutableListOf<UUID>()
                val recovered = mutableListOf<UUID>()
                val result =
                    SealedReceiptOutbox.sendBatchWithEncryptor(
                        vault = vault,
                        kind = "read",
                        peer = peer,
                        ids = listOf(msgId),
                        nowMs = 1_000L,
                        encryptInTransaction = {
                            EncryptedSealedReceipt(
                                sendJson =
                                    JSONObject()
                                        .put("id", UUID.randomUUID().toString())
                                        .put(
                                            "recipient_device_id",
                                            vault
                                                .get("peer-device", peer.toString())!!
                                                .toString(Charsets.UTF_8),
                                        )
                                        .put("ciphertext", "ct"),
                                certExpiresMs = 60_000L,
                            )
                        },
                        post = { throw ServiceFailure(status, code) },
                        onAcknowledge = { dropped += it },
                        onMarkPeerRecoveryNeeded = { recovered += it },
                        onRecordStorageFault = { false },
                    )
                assertEquals(
                    "status=$status/$code",
                    SealedReceiptSendResult.TERMINAL_DROPPED,
                    result,
                )
                assertEquals("status=$status/$code", listOf(msgId), dropped)
                assertEquals(
                    "status=$status/$code",
                    if (expectRecovery) listOf(peer) else emptyList(),
                    recovered,
                )
                assertNull(
                    vault.get(
                        SealedReceiptOutbox.KIND_CACHE,
                        SealedReceiptOutbox.cacheKey("read", peer),
                    )
                )
            }

            // Auth 401, SignInRequired, CancellationException, and fatal storage faults MUST
            // rethrow
            // while preserving cached encrypted bytes.
            val vault = InMemoryVault()
            trustPeer(vault, peer)
            val id = UUID.randomUUID()
            val cacheKey = SealedReceiptOutbox.cacheKey("delivery", peer)
            val encryptor: (List<UUID>) -> EncryptedSealedReceipt = {
                EncryptedSealedReceipt(
                    sendJson =
                        JSONObject()
                            .put("id", UUID.randomUUID().toString())
                            .put(
                                "recipient_device_id",
                                vault
                                    .get("peer-device", peer.toString())!!
                                    .toString(Charsets.UTF_8),
                            )
                            .put("ciphertext", "ct-keep"),
                    certExpiresMs = 60_000L,
                )
            }
            try {
                SealedReceiptOutbox.sendBatchWithEncryptor(
                    vault,
                    "delivery",
                    peer,
                    listOf(id),
                    1_000L,
                    encryptInTransaction = encryptor,
                    post = { throw ServiceFailure(401, "sign_in_required") },
                    onAcknowledge = { fail("must not drop on 401") },
                    onMarkPeerRecoveryNeeded = {},
                    onRecordStorageFault = { false },
                )
                fail("expected ServiceFailure 401")
            } catch (expected: ServiceFailure) {
                assertEquals(401, expected.status)
            }
            assertNotNull(vault.get(SealedReceiptOutbox.KIND_CACHE, cacheKey))

            try {
                SealedReceiptOutbox.sendBatchWithEncryptor(
                    vault,
                    "delivery",
                    peer,
                    listOf(id),
                    1_000L,
                    encryptInTransaction = encryptor,
                    post = { throw Authentication.SignInRequired() },
                    onAcknowledge = { fail("must not drop on SignInRequired") },
                    onMarkPeerRecoveryNeeded = {},
                    onRecordStorageFault = { false },
                )
                fail("expected SignInRequired")
            } catch (_: Authentication.SignInRequired) {
                // expected
            }

            try {
                SealedReceiptOutbox.sendBatchWithEncryptor(
                    vault,
                    "delivery",
                    peer,
                    listOf(id),
                    1_000L,
                    encryptInTransaction = encryptor,
                    post = { throw CancellationException("cancelled") },
                    onAcknowledge = { fail("must not drop on cancellation") },
                    onMarkPeerRecoveryNeeded = {},
                    onRecordStorageFault = { false },
                )
                fail("expected CancellationException")
            } catch (_: CancellationException) {
                // expected
            }

            try {
                SealedReceiptOutbox.sendBatchWithEncryptor(
                    vault,
                    "delivery",
                    peer,
                    listOf(id),
                    1_000L,
                    encryptInTransaction = encryptor,
                    post = { throw IllegalStateException("disk full") },
                    onAcknowledge = { fail("must not drop on storage fault") },
                    onMarkPeerRecoveryNeeded = {},
                    onRecordStorageFault = { true },
                )
                fail("expected IllegalStateException storage fault")
            } catch (_: IllegalStateException) {
                // expected
            }
            assertNotNull(vault.get(SealedReceiptOutbox.KIND_CACHE, cacheKey))
        }

    // --- 5. Unblocking clears blocked group-sk-skip; blocking purges sealed receipt cache ---

    @Test
    fun sealedReceiptInvalidatesCacheOnSenderCertificateExpiryAndLegacyMissingExpiry() =
        runBlocking {
            val vault = InMemoryVault()
            val peer = UUID.randomUUID()
            val dev = UUID.randomUUID()
            trustPeer(vault, peer, dev)
            val id = UUID.randomUUID()
            val encryptCalls = AtomicInteger(0)
            val encryptor: (List<UUID>) -> EncryptedSealedReceipt = {
                val seq = encryptCalls.incrementAndGet()
                EncryptedSealedReceipt(
                    sendJson =
                        JSONObject()
                            .put("id", UUID.randomUUID().toString())
                            .put("recipient_device_id", dev.toString())
                            .put("ciphertext", "ct-cert-$seq"),
                    certExpiresMs = 10_000L,
                )
            }
            val first =
                SealedReceiptOutbox.prepareOrReuse(
                    vault = vault,
                    kind = "delivery",
                    peer = peer,
                    ids = listOf(id),
                    nowMs = 1_000L,
                    certNowMs = 5_000L,
                    encryptInTransaction = encryptor,
                )!!
            // Before cert expiry -> reuse cached ciphertext (ratchet NOT re-invoked).
            val reused =
                SealedReceiptOutbox.prepareOrReuse(
                    vault = vault,
                    kind = "delivery",
                    peer = peer,
                    ids = listOf(id),
                    nowMs = 2_000L,
                    certNowMs = 9_999L,
                    encryptInTransaction = encryptor,
                )!!
            assertEquals(1, encryptCalls.get())
            assertEquals(first.sendJson.toString(), reused.sendJson.toString())

            // At/after cert expiry -> invalidate & re-encrypt cleanly.
            val refreshed =
                SealedReceiptOutbox.prepareOrReuse(
                    vault = vault,
                    kind = "delivery",
                    peer = peer,
                    ids = listOf(id),
                    nowMs = 3_000L,
                    certNowMs = 10_000L,
                    encryptInTransaction = encryptor,
                )!!
            assertEquals(2, encryptCalls.get())
            assertFalse(first.sendJson.toString() == refreshed.sendJson.toString())

            // Legacy cache record missing cert_expires_ms decodes as 0L -> must re-encrypt.
            val key = SealedReceiptOutbox.cacheKey("delivery", peer)
            val legacy =
                JSONObject(
                    vault.get(SealedReceiptOutbox.KIND_CACHE, key)!!.toString(Charsets.UTF_8)
                )
            legacy.remove("cert_expires_ms")
            vault.put(
                SealedReceiptOutbox.KIND_CACHE,
                key,
                legacy.toString().toByteArray(Charsets.UTF_8),
            )
            SealedReceiptOutbox.prepareOrReuse(
                vault = vault,
                kind = "delivery",
                peer = peer,
                ids = listOf(id),
                nowMs = 4_000L,
                certNowMs = 5_000L,
                encryptInTransaction = encryptor,
            )!!
            assertEquals(3, encryptCalls.get())
        }

    @Test
    fun fallbackTurnRepeatReattachSkipsIceRestartAndRespectsCooldown() = runBlocking {
        val vault = InMemoryVault()
        val peer = UUID.randomUUID()
        trustPeer(vault, peer)
        var monoNow = 10_000L
        val turnServers =
            listOf(
                IceServerConfig(
                    urls = listOf("turns:turn.example.org:5349"),
                    username = "u2",
                    credential = "p2",
                )
            )
        var nextTurnResult = TurnCredentialsClient.fallbackResult()
        val fetchCount = AtomicInteger(0)
        val bridge =
            object : CallSignalingBridge {
                override val accountId: UUID = vault.account
                override val vault: VaultStore = vault
                override val blockedPeers: Set<UUID> = emptySet()
                override val peersNeedingRecovery: Set<UUID> = emptySet()

                override fun peerDisplayName(peer: UUID): String = "Peer"

                override suspend fun fetchTurnCredentials(): TurnCredentialsResult {
                    fetchCount.incrementAndGet()
                    return nextTurnResult
                }

                override fun sendSignal(peer: UUID, signal: CallSignalPayload) = Unit

                override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
            }
        val engine = FakeEngine()
        val nowMs = 1_760_000_000_000L
        val controller =
            VoiceCallController(
                engineFactory = { engine },
                audioFactory = ::FakeAudio,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                wallClockMs = { nowMs },
                monoClockMs = { monoNow },
                autoStartTimers = false,
            )

        assertTrue(controller.onIncomingSignal(bridge, peer, testOfferSignal("call-fb", nowMs)))
        controller.answerIncomingCall()
        assertEquals(1, fetchCount.get())
        assertEquals(0, engine.iceRestartCount)

        // Repeat reattach while still fallback STUN-only must NOT restart ICE.
        controller.reattachBridge(bridge)
        assertEquals(2, fetchCount.get())
        assertEquals(0, engine.iceRestartCount)

        // Inside cooldown (10s < 15s) -> skips redundant fetchTurnCredentials().
        monoNow += 10_000L
        controller.reattachBridge(bridge)
        assertEquals(2, fetchCount.get())
        assertEquals(0, engine.iceRestartCount)

        // After cooldown with TURN recovered -> fetches once and upgrades via ICE restart.
        monoNow += 10_000L
        nextTurnResult =
            TurnCredentialsResult(turnServers, ttlSeconds = 3_600, fromFallback = false)
        controller.reattachBridge(bridge)
        assertEquals(3, fetchCount.get())
        assertEquals(1, engine.iceRestartCount)
        assertEquals(turnServers, engine.updatedIceServers)
    }

    @Test
    fun drainPeerDeliveryReceiptsAbortsAfter409IdentityChangedWithoutEncryptingRemainingBatch() =
        runBlocking {
            val vault = InMemoryVault()
            val peer = UUID.randomUUID()
            val dev = UUID.randomUUID()
            trustPeer(vault, peer, dev)
            val id1 = UUID.randomUUID()
            val id2 = UUID.randomUUID()
            val pending = mutableSetOf(id1, id2)
            val recoveryNeeded = mutableSetOf<UUID>()
            val encryptCalls = AtomicInteger(0)

            // Pre-seed cached batch containing only [id1] so [id2] would trigger attempt 2 unless
            // drainPeerDeliveryReceipts re-checks peersNeedingRecovery after 409!
            SealedReceiptOutbox.prepareOrReuse(
                vault = vault,
                kind = "delivery",
                peer = peer,
                ids = listOf(id1),
                nowMs = 1_000L,
                certNowMs = 1_000L,
                encryptInTransaction = {
                    encryptCalls.incrementAndGet()
                    EncryptedSealedReceipt(
                        JSONObject()
                            .put("id", UUID.randomUUID().toString())
                            .put("recipient_device_id", dev.toString())
                            .put("ciphertext", "ct-first"),
                        certExpiresMs = 60_000L,
                    )
                },
            )
            assertEquals(1, encryptCalls.get())

            SealedReceiptOutbox.drainPeerDeliveryReceipts(
                vault = vault,
                peer = peer,
                ids = listOf(id1, id2),
                isPeerBlockedOrNeedsRecovery = { peer in recoveryNeeded },
                sendAttempt = { batchIds, onHandled ->
                    SealedReceiptOutbox.sendBatchWithEncryptor(
                        vault = vault,
                        kind = "delivery",
                        peer = peer,
                        ids = batchIds,
                        nowMs = 2_000L,
                        certNowMs = 2_000L,
                        encryptInTransaction = {
                            encryptCalls.incrementAndGet()
                            error("must never encrypt remaining [id2] after 409 identity change")
                        },
                        post = { throw ServiceFailure(409, "recipient_identity_changed") },
                        onAcknowledge = { ackIds ->
                            pending.removeAll(ackIds.toSet())
                            onHandled(ackIds)
                        },
                        onMarkPeerRecoveryNeeded = { recoveryNeeded += it },
                        onRecordStorageFault = { false },
                    )
                },
                removePendingIds = { staleIds -> pending.removeAll(staleIds.toSet()) },
            )
            assertEquals(1, encryptCalls.get())
            assertTrue(peer in recoveryNeeded)
            assertTrue(pending.isEmpty())
            assertNull(
                vault.get(
                    SealedReceiptOutbox.KIND_CACHE,
                    SealedReceiptOutbox.cacheKey("delivery", peer),
                )
            )
        }

    @Test
    fun unblockClearsBlockedGroupSenderKeySkipsAndBlockPurgesSealedReceiptCache() {
        val vault = InMemoryVault()
        val journal = MessageJournal(vault)
        val group1 = UUID.randomUUID()
        val group2 = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val otherPeer = UUID.randomUUID()
        val dev = UUID.randomUUID()

        val blockedKey =
            "${group1.toString().lowercase(Locale.ROOT)}/${peer.toString().lowercase(Locale.ROOT)}"
        val backoffKey =
            "${group2.toString().lowercase(Locale.ROOT)}/${peer.toString().lowercase(Locale.ROOT)}"
        val otherKey =
            "${group1.toString().lowercase(Locale.ROOT)}/${otherPeer.toString().lowercase(Locale.ROOT)}"
        val blockedSkip =
            SkdmPeerSkipState(dev, SkdmPeerSkipState.REASON_BLOCKED, 1, Long.MAX_VALUE)
        val transientSkip = SkdmPeerSkipState(dev, SkdmPeerSkipState.REASON_QUEUE_FULL, 1, 999_999L)
        vault.put(GroupsVaultKinds.SK_SKIP, blockedKey, blockedSkip.json().toString().toByteArray())
        vault.put(
            GroupsVaultKinds.SK_SKIP,
            backoffKey,
            transientSkip.json().toString().toByteArray(),
        )
        vault.put(GroupsVaultKinds.SK_SKIP, otherKey, blockedSkip.json().toString().toByteArray())
        vault.put(
            SealedReceiptOutbox.KIND_CACHE,
            SealedReceiptOutbox.cacheKey("delivery", peer),
            "{}".toByteArray(),
        )

        journal.setBlocked(true, peer)
        assertNull(
            vault.get(
                SealedReceiptOutbox.KIND_CACHE,
                SealedReceiptOutbox.cacheKey("delivery", peer),
            )
        )

        journal.setBlocked(false, peer)
        assertNull(vault.get(GroupsVaultKinds.SK_SKIP, blockedKey))
        assertNotNull(vault.get(GroupsVaultKinds.SK_SKIP, backoffKey))
        assertNotNull(vault.get(GroupsVaultKinds.SK_SKIP, otherKey))
    }

    // --- 6. Large-group SKDM device swap calls recordPeerIdentityRecoveredInTransaction ---

    @Test
    fun largeGroupSkdmDeviceSwapRecordsPeerIdentityRecovery() {
        val vault = InMemoryVault()
        val groupId = UUID.randomUUID()
        val sender = UUID.randomUUID()
        val oldDevice = UUID.randomUUID()
        val newDevice = UUID.randomUUID()
        val localDevice = UUID.randomUUID()
        val skipKey =
            "${groupId.toString().lowercase(Locale.ROOT)}/${sender.toString().lowercase(Locale.ROOT)}"
        val skdmPayload =
            GroupV2SKDMPayload(
                groupId = groupId.toString().lowercase(Locale.ROOT),
                distributionId = groupId.toString().lowercase(Locale.ROOT),
                keyGeneration = 2,
                senderId = sender.toString().lowercase(Locale.ROOT),
                senderDeviceId = newDevice.toString().lowercase(Locale.ROOT),
                skdmB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 7 }),
            )
        val encoded = skdmPayload.encode()
        vault.put(
            "peer-device",
            sender.toString(),
            oldDevice.toString().toByteArray(Charsets.UTF_8),
        )
        vault.put(
            GroupsVaultKinds.SK_SKIP,
            skipKey,
            SkdmPeerSkipState(oldDevice, SkdmPeerSkipState.REASON_LOCAL_ERROR, 2, 999_999L)
                .json()
                .toString()
                .toByteArray(Charsets.UTF_8),
        )
        val backend =
            object : GroupsV2CryptoBackend {
                override val localDeviceId: UUID = localDevice

                override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean = false

                override fun deleteLocalSenderKeyInTransaction(groupId: UUID) = Unit

                override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray =
                    ByteArray(32)

                override fun encryptBroadcastInTransaction(
                    groupId: UUID,
                    plaintext: ByteArray,
                ): ByteArray = plaintext

                override fun decryptBroadcastInTransaction(
                    groupId: UUID,
                    senderUserId: UUID,
                    ciphertext: ByteArray,
                ): BroadcastDecryptResult = error("unused")

                override fun processSenderKeyDistributionInTransaction(
                    groupId: UUID,
                    senderUserId: UUID,
                    skdmBytes: ByteArray,
                ) = Unit

                override fun containsPeerSessionInTransaction(peerId: UUID): Boolean = true

                override fun hasPeerSession(peerId: UUID): Boolean = true

                override fun deletePeerSessionInTransaction(peerId: UUID) = Unit

                override fun establishGroupPeer(
                    peer: UUID,
                    requestID: UUID,
                    response: JSONObject,
                    autoAcceptUnverifiedChange: Boolean,
                ) = Unit

                override fun sealPairwiseInTransaction(
                    peerId: UUID,
                    plaintext: ByteArray,
                ): Pair<Int, ByteArray> = 2 to plaintext

                override fun openPairwiseInTransaction(
                    peerId: UUID,
                    cipherType: Int,
                    ciphertext: ByteArray,
                ): ByteArray = encoded
            }
        val senderKeys = GroupsV2SenderKeys(vault, backend)
        val incoming =
            GroupIncoming(
                routed =
                    RoutedMessage(
                        envelope =
                            ChatEnvelope(
                                id = UUID.randomUUID(),
                                sender = sender,
                                recipient = vault.account,
                                createdAt = 1_760_000_000_000L,
                                type = 3,
                                ciphertext = ByteArray(48) { 3 },
                            ),
                        senderDevice = newDevice,
                        recipientDevice = localDevice,
                    ),
                group = groupId,
                epoch = 1,
                message = UUID.randomUUID(),
                kind = "skdm",
            )
        assertNotNull(
            senderKeys.openIncomingSkdmEnvelope(incoming, autoAcceptUnverifiedLargeGroup = true)
        )
        assertNull(vault.get(GroupsVaultKinds.SK_SKIP, skipKey))
        assertTrue(PeerPaymentProfileStore.hasUnverifiedIdentityChangeInTransaction(vault, sender))
        assertNotNull(vault.get("retired-peer-device", "$sender/$oldDevice"))
        assertEquals(
            newDevice.toString(),
            vault.get("peer-device", sender.toString())?.toString(Charsets.UTF_8),
        )
    }

    // --- 7. account_restricted actionable notice parity ---

    @Test
    fun accountRestrictedIsRecognizedAsActionableSessionAndGlobalError() {
        val restricted = ServiceFailure(403, "account_restricted")
        assertTrue(isActionableSessionError(restricted))
        assertTrue(isActionableGlobalNoticeError(restricted))
    }

    // --- 8. 58 KB piggyback cap enforced AFTER features.writeWire & omitted for call/reaction ---

    @Test
    fun piggybackCapEnforces58KbAfterFeaturesWriteWireAndOmitsOnCallSignals() {
        val vault = InMemoryVault()
        val peer = UUID.randomUUID()
        val dev = UUID.randomUUID()
        val senderDev = UUID.randomUUID()
        trustPeer(vault, peer, dev)
        val now = 1_760_000_000_000L

        // Seed avatar (~2 KB base64) + learning context + timezone hint.
        val jpegBytes = ByteArray(1_500) { 0x42 }
        vault.storeAvatar(vault.account, ProfileAvatar(1L, jpegBytes))
        PeerLearningContextStore.setGlobalSharingEnabled(vault, true, now)
        PeerTimezoneStore.setSharingEnabled(vault, true, now, "UTC")

        val journal = MessageJournal(vault)
        // Base text + preview thumbnail totals ~58.4 KB: fits under writeWire's 62 KB cap and
        // under 58 KiB (59,392 B), yet adding the 2 KB avatar would exceed 58 KiB.
        val largeThumb = Base64.getEncoder().encodeToString(ByteArray(21_000) { 1 })
        val bigText = "a".repeat(30_000)
        val features =
            ChatFeatures(
                preview =
                    LinkSnapshot(
                        url = "https://example.org",
                        title = "Title",
                        thumbnail = largeThumb,
                    )
            )
        var capturedPlaintext: ByteArray? = null
        journal.queue(
            id = UUID.randomUUID(),
            recipient = peer,
            text = bigText,
            createdAt = now,
            now = now,
            features = features,
            senderDevice = senderDev,
        ) { clear ->
            capturedPlaintext = clear
            2 to ByteArray(64) { 9 }
        }
        val rawBytes = requireNotNull(capturedPlaintext)
        val json = JSONObject(rawBytes.toString(Charsets.UTF_8))
        assertTrue("preview should remain attached", json.has("chat_features"))
        assertTrue(
            "serialized plaintext ${rawBytes.size} must be <= 58 KiB",
            rawBytes.size <= MessageJournal.MAX_PIGGYBACK_PAYLOAD_BYTES,
        )
        assertFalse(json.has("profile_avatar"))
        assertTrue(vault.ids("avatar-outgoing").isEmpty())

        // Call signals must never carry passive piggybacks even when tiny.
        val callId = UUID.randomUUID()
        var callPlaintext: ByteArray? = null
        journal.queue(
            id = callId,
            recipient = peer,
            text = "Call",
            createdAt = now,
            now = now,
            features = ChatFeatures(callSignal = testOfferSignal("call-sig-1", now)),
            senderDevice = senderDev,
        ) { clear ->
            callPlaintext = clear
            2 to ByteArray(64) { 5 }
        }
        val callJson = JSONObject(callPlaintext!!.toString(Charsets.UTF_8))
        assertFalse(callJson.has("profile_avatar"))
        assertFalse(callJson.has("learning_context"))
        assertFalse(callJson.has("timezone_hint"))
    }

    // --- 9. Sign-out refreshes expired access token before DELETE /v1/devices/push ---

    @Test
    fun signOutRefreshesExpiredTokenBeforePushDeregistration() = runBlocking {
        val dir = Files.createTempDirectory("vipi-a12-signout").toFile()
        try {
            val app = TestApp(dir)
            val records =
                PrivateRecords(
                    File(dir, "auth-records"),
                    InMemoryKeyProvider(),
                    DiskRecordStorage(),
                )
            val inviteRecords =
                PrivateRecords(File(dir, "invites"), InMemoryKeyProvider(), DiskRecordStorage())
            val user = "user_a12_signout"
            val expiredToken = testJwt(user, 1L)
            val freshToken = testJwt(user, System.currentTimeMillis() / 1000L + 3_600L)
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", user)
                        .put("accessToken", expiredToken)
                        .put("refreshToken", "refresh-1")
                        .put("refreshedAtMs", 1L)
                ),
            )
            val auth =
                Authentication(
                    appContextOrNull = app,
                    records = records,
                    ioDispatcher = Dispatchers.IO,
                )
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
                    translator =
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
                        },
                    workflow = workflow,
                    inviteRecords = inviteRecords,
                    authentication = auth,
                    tourStore = { error("unused") },
                )
            val observedToken = AtomicReference<String?>(null)
            model.executeSignOutWithBoundedPushDeregistration(
                deregisterPush = { _, _, token ->
                    observedToken.set(token)
                    true
                },
                overrideDevice = DeviceCredential(UUID.randomUUID(), "dev-secret"),
                resolveAccessToken = { requestedUser ->
                    assertEquals(user, requestedUser)
                    freshToken
                },
            )
            assertEquals(freshToken, observedToken.get())
            assertNull(auth.userID)
            assertNull(records.read("session"))
            assertEquals(Screen.ACCOUNT, model.screen)
        } finally {
            dir.deleteRecursively()
        }
    }
}
