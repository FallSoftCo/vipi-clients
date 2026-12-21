package co.fallsoft.vipi

import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeStore
import co.fallsoft.vipi.chat.CallMeTimingPreset
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.CallTrustGateResult
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.PeerTimezoneStore
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.evaluatePeerVoiceCallGate
import co.fallsoft.vipi.chat.formatCallElapsedTime
import co.fallsoft.vipi.chat.isActionableGlobalNoticeError
import co.fallsoft.vipi.chat.isDuplicateProtocolMessageError
import co.fallsoft.vipi.chat.isPushRegistrationExplicitlyFalse
import co.fallsoft.vipi.chat.isTransientSqliteBusy
import co.fallsoft.vipi.chat.terminalSendState
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.BootstrapRosterPacket
import co.fallsoft.vipi.groups.BroadcastDecryptResult
import co.fallsoft.vipi.groups.CompactGroupControl
import co.fallsoft.vipi.groups.CompactGroupControlAction
import co.fallsoft.vipi.groups.CompactGroupControlDelta
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.GroupsV2Coordinator
import co.fallsoft.vipi.groups.GroupsV2CryptoBackend
import co.fallsoft.vipi.groups.GroupsV2Member
import co.fallsoft.vipi.groups.GroupsV2Role
import co.fallsoft.vipi.groups.GroupsV2RosterHash
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.groups.enqueuePendingV2ControlInTransaction
import co.fallsoft.vipi.groups.flushPendingV2Controls
import co.fallsoft.vipi.groups.listPendingV2Controls
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.HumanSpeechStitcher
import co.fallsoft.vipi.immersion.OggOpusDecoder
import co.fallsoft.vipi.immersion.OpusAudioDecoder
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallAudioRouter
import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.PcmFrameSnapshot
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.VoiceCallStatsSnapshot
import co.fallsoft.vipi.notifications.InboxWorker
import co.fallsoft.vipi.notifications.VipiMessagingService
import co.fallsoft.vipi.notifications.shouldRetryWhenSessionNotReady
import co.fallsoft.vipi.pronunciation.ByteArraySource
import co.fallsoft.vipi.pronunciation.PronunciationCapabilities
import co.fallsoft.vipi.pronunciation.PronunciationCycleDecision
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackCyclePolicy
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackMode
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.VpackBucketKey
import co.fallsoft.vipi.pronunciation.VpackClip
import co.fallsoft.vipi.pronunciation.VpackCrc32c
import co.fallsoft.vipi.pronunciation.VpackLicense
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.VpackReader
import co.fallsoft.vipi.pronunciation.VpackTerm
import co.fallsoft.vipi.speech.PcmSpeechPlayer
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.MissingCiphertextException
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.TurnCredentialsResult
import co.fallsoft.vipi.transport.VipiHttpClients
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.signal.libsignal.protocol.DuplicateMessageException

/**
 * Real-boundary JVM and loopback HTTP regression suite for RC4-A Android Core Reliability: Blocker
 * 2 `X-Vipi-Device-ID` push self-heal, identity-change matrix and payment request security gate,
 * Groups v2 atomic pending broadcast and compact-control idempotency, outbox ordering and duplicate
 * protocol ACK, voice call ICE restart and route restoration, protected attachment LRU quota, calm
 * chat footer filtering, and Wave B Arabic stitcher OOV abort and tail fade padding.
 */
class Rc4AndroidReliabilityRegressionTest {

    // ---------------------------------------------------------------------------------------------
    // 1. Blocker 2 — Real ServiceClient + Loopback HTTP X-Vipi-Device-ID + Push Self-Heal
    // ---------------------------------------------------------------------------------------------

    private class InMemoryKeyProvider : PrivateRecordKeyProvider {
        private val keys = HashMap<String, SecretKey>()

        override fun getKey(alias: String): SecretKey? = keys[alias]

        override fun generateKey(alias: String): SecretKey =
            KeyGenerator.getInstance("AES")
                .apply { init(256) }
                .generateKey()
                .also {
                    keys[alias] = it
                }
    }

    private class JvmAtomicStorage : PrivateRecordStorage {
        override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

        override fun writeAtomic(baseFile: File, bytes: ByteArray, syncDirectory: () -> Unit) {
            baseFile.parentFile?.mkdirs()
            baseFile.writeBytes(bytes)
            syncDirectory()
        }

        override fun syncDirectory(directory: File) = Unit
    }

    private fun jwtToken(subject: String, expEpochSeconds: Long): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val payload =
            enc.encodeToString("""{"sub":"$subject","exp":$expEpochSeconds}""".toByteArray())
        return "$header.$payload.sig"
    }

    @Test
    fun realServiceClientSendsLowercaseDeviceIdOnGetMeAndSelfHealsRetiredPushTokenOverLoopbackHttp() =
        runBlocking {
            val userId = "user_rc4_push_1"
            val accountId = UUID.randomUUID()
            val deviceId = UUID.fromString("A1B2C3D4-E5F6-4789-ABCD-0123456789AB")
            val expectedDeviceHeader = deviceId.toString().lowercase(Locale.ROOT)
            val deviceCred = DeviceCredential(deviceId, "secret-rc4-device")
            val nowMs = System.currentTimeMillis()

            val seenMeDeviceHeaders = CopyOnWriteArrayList<String?>()
            val seenPushPutTokens = CopyOnWriteArrayList<Pair<String?, String>>()
            val pushRegistered = AtomicBoolean(false)

            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/v1/me") { ex ->
                val devHdr = ex.requestHeaders.getFirst("X-Vipi-Device-ID")
                seenMeDeviceHeaders += devHdr
                val resp =
                    JSONObject()
                        .put("id", accountId.toString())
                        .put("username", "rc4_tester")
                        .put("display_name", "RC4 Tester")
                        .put("group_protocol_version", 2)
                        .apply {
                            if (devHdr == expectedDeviceHeader) {
                                put("push_registered", pushRegistered.get())
                            }
                        }
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, resp.size.toLong())
                ex.responseBody.use { it.write(resp) }
            }
            server.createContext("/v1/devices/push") { ex ->
                val devHdr = ex.requestHeaders.getFirst("X-Vipi-Device-ID")
                val body = JSONObject(ex.requestBody.bufferedReader().readText())
                seenPushPutTokens += devHdr to body.getString("token")
                if (devHdr == expectedDeviceHeader && body.getString("token").isNotBlank()) {
                    pushRegistered.set(true)
                }
                val resp = """{"ok":true}""".toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, resp.size.toLong())
                ex.responseBody.use { it.write(resp) }
            }
            server.start()

            val dir = Files.createTempDirectory("vipi-rc4-push-loopback").toFile()
            try {
                val records = PrivateRecords(dir, InMemoryKeyProvider(), JvmAtomicStorage())
                val jwt = jwtToken(userId, nowMs / 1000L + 3600L)
                records.write(
                    "session",
                    IdentityAuthority.VIPI_PRODUCTION.tag(
                        JSONObject()
                            .put("userID", userId)
                            .put("accessToken", jwt)
                            .put("refreshToken", "rt-rc4-1")
                    ),
                )
                val auth =
                    Authentication(
                        appContextOrNull = null,
                        records = records,
                        ioDispatcher = Dispatchers.IO,
                        clockMs = { nowMs },
                    )
                val endpoint = "http://127.0.0.1:${server.address.port}"
                val client = ServiceClient(auth, userId, endpoint = endpoint)

                // 1. Cold start GET /v1/me WITH device credential -> backend sees lowercase
                // X-Vipi-Device-ID and reports push_registered: false.
                val coldMe = client.request("GET", "/v1/me", device = deviceCred)
                assertEquals(listOf(expectedDeviceHeader), seenMeDeviceHeaders.toList())
                assertTrue(
                    "push_registered: false must trigger self-heal",
                    isPushRegistrationExplicitlyFalse(coldMe),
                )

                // 2. Self-heal immediately registers push token via real PUT /v1/devices/push.
                client.request(
                    method = "PUT",
                    path = "/v1/devices/push",
                    body = JSONObject().put("token", "fcm-live-token-rc4"),
                    device = deviceCred,
                )
                assertEquals(
                    listOf(expectedDeviceHeader to "fcm-live-token-rc4"),
                    seenPushPutTokens.toList(),
                )

                // 3. Warm-resume GET /v1/me WITH device credential -> backend now reports
                // push_registered: true (no redundant PUT needed).
                val warmMe = client.request("GET", "/v1/me", device = deviceCred)
                assertEquals(
                    listOf(expectedDeviceHeader, expectedDeviceHeader),
                    seenMeDeviceHeaders.toList(),
                )
                assertFalse(isPushRegistrationExplicitlyFalse(warmMe))
                assertTrue(warmMe.getBoolean("push_registered"))
            } finally {
                server.stop(0)
                dir.deleteRecursively()
            }
        }

    @Test
    fun fcmUrgencyBudgetAndInboxWorkerRetryPolicyPreventHeadOfLineAndEarlyDrop() {
        assertTrue(VipiMessagingService.isUrgentPush("call"))
        assertTrue(VipiMessagingService.isUrgentPush("call_cancel"))
        assertFalse(VipiMessagingService.isUrgentPush("normal"))
        assertFalse(VipiMessagingService.isUrgentPush(null))
        assertEquals(18_000L, VipiMessagingService.fastPathTimeoutForUrgency("call"))
        assertTrue(
            "Normal fast path timeout must stay shorter than urgent call fast path",
            VipiMessagingService.fastPathTimeoutForUrgency("normal") <
                VipiMessagingService.fastPathTimeoutForUrgency("call"),
        )
        assertTrue(
            "InboxWorker must keep retrying past 3 attempts for multi-hour offline recovery",
            InboxWorker.MAX_TRANSIENT_RETRY_ATTEMPTS >= 20,
        )
        assertTrue(
            shouldRetryWhenSessionNotReady(userUnlocked = false, cachedVaultLoadFailed = false)
        )
        assertTrue(
            shouldRetryWhenSessionNotReady(userUnlocked = true, cachedVaultLoadFailed = true)
        )
        assertFalse(
            shouldRetryWhenSessionNotReady(userUnlocked = true, cachedVaultLoadFailed = false)
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 2. Reinstall / Identity-Change Matrix + Incoming PaymentRequest Security Gate
    // ---------------------------------------------------------------------------------------------

    @Test
    fun identityChangeMatrixAllowsVoiceCollabCallMeTimezoneAfterRecoveryWhileBlockingPaymentRequests() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val otherPeer = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val now = 1_765_670_400_000L
        val vault = TestVaultStore(account)
        MessageRequests.accept(vault, peer)

        val bridge =
            object : CallSignalingBridge {
                override val accountId: UUID = account
                override val vault: VaultStore = vault
                override val blockedPeers: Set<UUID> = emptySet()
                override val peersNeedingRecovery: Set<UUID> = emptySet()

                override fun peerDisplayName(peer: UUID): String = "Peer"

                override suspend fun fetchTurnCredentials(): TurnCredentialsResult =
                    TurnCredentialsResult(emptyList(), 3600, false)

                override fun sendSignal(peer: UUID, signal: CallSignalPayload) = Unit

                override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
            }

        // Seed group-sk-skip for both peer and otherPeer before recovery.
        val peerSkipKey =
            "${groupId.toString().lowercase(Locale.ROOT)}/${peer.toString().lowercase(Locale.ROOT)}"
        val otherSkipKey =
            "${groupId.toString().lowercase(Locale.ROOT)}/${otherPeer.toString().lowercase(Locale.ROOT)}"
        vault.transaction {
            vault.put("peer-recovery-needed", peer.toString(), byteArrayOf(1))
            vault.put(GroupsV2SenderKeys.KIND_SK_SKIP, peerSkipKey, "1000".toByteArray())
            vault.put(GroupsV2SenderKeys.KIND_SK_SKIP, otherSkipKey, "1000".toByteArray())
        }

        // Unreviewed peer-recovery-needed blocks voice calls, collab, Call Me, and timezone.
        assertEquals(
            CallTrustGateResult.IDENTITY_CHANGED_UNVERIFIED,
            evaluatePeerVoiceCallGate(bridge, peer),
        )
        val actor8 = peer.toString().replace("-", "").lowercase(Locale.ROOT).take(8)
        val collabObj =
            CollabWireObject(
                id = "collab-1",
                kind = CollabKind.CHECKLIST,
                op = CollabOp.CREATE,
                hlc = CollabHlc(epochMs = now, seq = 1, actor8 = actor8),
                title = "Trip List",
            )
        val callMeReq =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.FREE_FOR_30M,
                urgency = CallMeUrgency.SOON,
                topic = "Sync",
                nowMs = now,
            )
        vault.transaction {
            assertNull(
                VipiCollabStore.receiveInTransaction(
                    vault,
                    ConversationRef.Direct(peer),
                    peer,
                    collabObj,
                    now,
                )
            )
            assertNull(CallMeStore.receiveInTransaction(vault, peer, callMeReq, now))
            PeerTimezoneStore.receivePeerInTransaction(
                vault,
                peer,
                JSONObject().put("version", 1).put("revision", 1L).put("tz", "Europe/Paris"),
                now,
            )
        }
        assertNull(PeerTimezoneStore.peerTimezone(vault, peer))

        // Confirm recovery -> clears peer-recovery-needed & peer's group-sk-skip, keeps
        // otherPeer's group-sk-skip, and sets payment-only KIND_IDENTITY_CHANGE.
        vault.transaction { SignalKeys.recordPeerIdentityRecoveredInTransaction(vault, peer) }
        assertNull(vault.rawValue("peer-recovery-needed", peer.toString()))
        assertNull(vault.rawValue(GroupsV2SenderKeys.KIND_SK_SKIP, peerSkipKey))
        assertNotNull(vault.rawValue(GroupsV2SenderKeys.KIND_SK_SKIP, otherSkipKey))
        assertTrue(PeerPaymentProfileStore.hasUnverifiedIdentityChange(vault, peer))

        // Post-recovery: Voice calls, Collab, Call Me, and Timezone are ALLOWED immediately!
        assertEquals(CallTrustGateResult.ALLOWED, evaluatePeerVoiceCallGate(bridge, peer))
        vault.transaction {
            assertNotNull(
                VipiCollabStore.receiveInTransaction(
                    vault,
                    ConversationRef.Direct(peer),
                    peer,
                    collabObj,
                    now + 100L,
                )
            )
            assertNotNull(CallMeStore.receiveInTransaction(vault, peer, callMeReq, now + 100L))
            PeerTimezoneStore.receivePeerInTransaction(
                vault,
                peer,
                JSONObject().put("version", 1).put("revision", 2L).put("tz", "Europe/Paris"),
                now + 100L,
            )
        }
        assertNotNull(CallMeStore.activeForPeer(vault, peer, now + 200L))
        assertEquals("Europe/Paris", PeerTimezoneStore.peerTimezone(vault, peer)?.tz)

        // Security fix (P1-1): MessageJournal MUST strip incoming paymentRequest while
        // KIND_IDENTITY_CHANGE is set OR when peer is blocked, and accept once verified!
        val journal = MessageJournal(vault)
        val splitId = UUID.randomUUID().toString()
        val paymentReq =
            PaymentRequestPayload(
                splitId = splitId,
                title = "Dinner",
                amountMinor = 2500L,
                currency = "USD",
                memo = "Tacos",
                creditorId = peer.toString(),
                creditorRails = listOf(PaymentRail(PaymentRailKind.VENMO, "peer-user")),
            )

        fun deliverPaymentMessage(msgId: UUID, createdAt: Long): ChatFeatures {
            val wire =
                JSONObject()
                    .put("version", 1)
                    .put("id", msgId.toString())
                    .put("sender", peer.toString())
                    .put("recipient", account.toString())
                    .put("createdAt", createdAt)
                    .put("text", paymentReq.plainTextFallback())
                    .put(
                        "payment_request",
                        PeerPaymentProfileStore.paymentRequestToJson(paymentReq),
                    )
            val clearBytes = wire.toString().toByteArray(Charsets.UTF_8)
            val env = ChatEnvelope(msgId, peer, account, createdAt, 2, clearBytes)
            val stored = vault.transaction {
                journal.receiveInTransaction(env, createdAt) { _, ct -> ct }
            }
            return stored.features
        }

        // Case A: Unverified identity-change -> paymentRequest MUST be stripped.
        val featuresUnderIdChange = deliverPaymentMessage(UUID.randomUUID(), now + 500L)
        assertNull(
            "Incoming paymentRequest must be stripped during unverified identity-change",
            featuresUnderIdChange.paymentRequest,
        )

        // Case B: Identity verified, peer unblocked -> paymentRequest ACCEPTED.
        vault.transaction { PeerPaymentProfileStore.clearIdentityChangeInTransaction(vault, peer) }
        val featuresVerified = deliverPaymentMessage(UUID.randomUUID(), now + 600L)
        assertEquals(splitId, featuresVerified.paymentRequest?.splitId)

        // Case C: Blocked peer -> paymentRequest MUST be stripped.
        journal.setBlocked(true, peer)
        val featuresBlocked = deliverPaymentMessage(UUID.randomUUID(), now + 700L)
        assertNull(
            "Incoming paymentRequest must be stripped for blocked peer",
            featuresBlocked.paymentRequest,
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 3. Groups v2 Pending Broadcast / Compact-Control Idempotency + PeerIdentityChanged Recovery
    // ---------------------------------------------------------------------------------------------

    private class CountingV2CryptoBackend(
        private val vault: TestVaultStore,
        override val localDeviceId: UUID = UUID.randomUUID(),
        var throwPeerIdentityChangedFor: UUID? = null,
    ) : GroupsV2CryptoBackend {
        val encryptCalls = AtomicInteger(0)
        private val localKeys = HashMap<UUID, ByteArray>()
        private val peerSessions = HashSet<UUID>()

        override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean =
            localKeys.containsKey(groupId)

        override fun deleteLocalSenderKeyInTransaction(groupId: UUID) {
            localKeys.remove(groupId)
        }

        override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray {
            val key =
                localKeys.getOrPut(groupId) { ByteArray(32).also { SecureRandom().nextBytes(it) } }
            return key
        }

        override fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray): ByteArray {
            val n = encryptCalls.incrementAndGet()
            return ByteBuffer.allocate(4 + plaintext.size).putInt(n).put(plaintext).array()
        }

        override fun decryptBroadcastInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            ciphertext: ByteArray,
        ): BroadcastDecryptResult = BroadcastDecryptResult.Duplicate

        override fun processSenderKeyDistributionInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            skdmBytes: ByteArray,
        ) = Unit

        override fun containsPeerSessionInTransaction(peerId: UUID): Boolean =
            peerId in peerSessions

        override fun hasPeerSession(peerId: UUID): Boolean = peerId in peerSessions

        override fun deletePeerSessionInTransaction(peerId: UUID) {
            peerSessions.remove(peerId)
        }

        override fun establishGroupPeer(
            peer: UUID,
            requestID: UUID,
            response: JSONObject,
            autoAcceptUnverifiedChange: Boolean,
        ) {
            if (throwPeerIdentityChangedFor == peer) throw PeerIdentityChanged(peer)
            peerSessions.add(peer)
            val deviceId = response.getString("device_id")
            vault.transaction { vault.put("peer-device", peer.toString(), deviceId.toByteArray()) }
        }

        override fun sealPairwiseInTransaction(
            peerId: UUID,
            plaintext: ByteArray,
        ): Pair<Int, ByteArray> = 2 to plaintext

        override fun openPairwiseInTransaction(
            peerId: UUID,
            cipherType: Int,
            ciphertext: ByteArray,
        ): ByteArray = ciphertext
    }

    @Test
    fun groupsV2BroadcastAndControlReplayExactStoredCiphertextHandle409AndRecordPeerRecovery() =
        runBlocking {
            val groupId = UUID.randomUUID()
            val aliceId = UUID.randomUUID()
            val bobId = UUID.randomUUID()
            val aliceDev = DeviceCredential(UUID.randomUUID(), "alice-secret")
            val bobDevId = UUID.randomUUID()
            val now = 1_765_670_400_000L

            val vault = TestVaultStore(aliceId)
            val backend = CountingV2CryptoBackend(vault, aliceDev.id)
            val store = GroupsStore(vault)
            val membership = GroupsMembership(vault)
            val senderKeys = GroupsV2SenderKeys(vault, backend)

            val snap =
                GroupSnapshot(
                    id = groupId,
                    title = "RC4 V2 Room",
                    epoch = 3,
                    state = "active",
                    members =
                        listOf(
                            GroupMember(aliceId, "Alice", "alice", GroupRole.OWNER, 1, aliceDev.id),
                            GroupMember(bobId, "Bob", "bob", GroupRole.MEMBER, 1, bobDevId),
                        ),
                    invitations = emptyList(),
                    protocolVersion = 2,
                    maxMembers = 250,
                    memberCount = 2,
                )
            store.save(snap)
            val v2Members =
                listOf(
                        GroupsV2Member(
                            aliceId.toString().lowercase(Locale.ROOT),
                            GroupsV2Role.OWNER,
                        ),
                        GroupsV2Member(
                            bobId.toString().lowercase(Locale.ROOT),
                            GroupsV2Role.MEMBER,
                        ),
                    )
                    .sortedBy { it.canonicalUserId }
            val gidLower = groupId.toString().lowercase(Locale.ROOT)
            val initPacket =
                BootstrapRosterPacket(
                    groupId = gidLower,
                    epoch = snap.epoch,
                    revision = 1,
                    keyGeneration = 1,
                    maxMembers = 250,
                    rosterHash = GroupsV2RosterHash.compute(gidLower, 1, v2Members),
                    members = v2Members,
                    titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 0x11 }),
                )
            vault.transaction {
                membership.bootstrapFromPacketInTransaction(initPacket, aliceId, snap)
            }

            val broadcastAttempts = CopyOnWriteArrayList<Pair<String, String>>()
            val broadcastAttemptCounter = AtomicInteger(0)
            var nextBroadcastError: Exception? = IOException("simulated timeout")

            val transport =
                object : ChatTransport {
                    override suspend fun request(
                        method: String,
                        path: String,
                        body: JSONObject?,
                        device: DeviceCredential?,
                        query: Map<String, String>,
                    ): JSONObject =
                        when {
                            method == "POST" && path == "/v1/groups/$groupId/keys/claim" -> {
                                JSONObject()
                                    .put("group_id", groupId.toString())
                                    .put(
                                        "bundles",
                                        JSONArray()
                                            .put(
                                                JSONObject()
                                                    .put("user_id", bobId.toString())
                                                    .put("device_id", bobDevId.toString())
                                            ),
                                    )
                            }
                            method == "POST" && path == "/v1/groups/$groupId/skdm" -> {
                                JSONObject()
                                    .put("group_id", groupId.toString())
                                    .put("epoch", snap.epoch)
                                    .put("delivered", JSONArray().put(bobId.toString()))
                            }
                            method == "POST" && path == "/v1/groups/$groupId/broadcast" -> {
                                val reqBody = requireNotNull(body)
                                broadcastAttempts +=
                                    reqBody.getString("message_id") to
                                        reqBody.getString("ciphertext")
                                broadcastAttemptCounter.incrementAndGet()
                                val err = nextBroadcastError
                                if (err != null) {
                                    nextBroadcastError = null
                                    throw err
                                }
                                JSONObject()
                                    .put("group_id", groupId.toString())
                                    .put("seq", 1L)
                                    .put("epoch", snap.epoch)
                                    .put("kind", reqBody.getString("kind"))
                                    .put("message_id", reqBody.getString("message_id"))
                                    .put("created_at", Instant.ofEpochMilli(now).toString())
                                    .put(
                                        "expires_at",
                                        Instant.ofEpochMilli(now + 7 * 86_400_000L).toString(),
                                    )
                                    .put("admitted", true)
                            }
                            method == "GET" && path == "/v1/groups/$groupId/broadcasts" -> {
                                JSONObject().put("broadcasts", JSONArray()).put("has_more", false)
                            }
                            else -> JSONObject()
                        }
                }

            val recoveryCallbacks = CopyOnWriteArrayList<UUID>()
            val coordinator =
                GroupsV2Coordinator(
                    account = aliceId,
                    api = GroupsAPI(transport, aliceDev),
                    store = store,
                    membership = membership,
                    senderKeys = senderKeys,
                    workDispatcher = Dispatchers.Unconfined,
                    onPeerRecoveryNeeded = { recoveryCallbacks += it },
                )

            // Part A: Broadcast retry replays exact stored ciphertext without burning ratchet
            // twice.
            val msgId = UUID.randomUUID()
            val message =
                GroupMessage(
                    id = msgId,
                    group = groupId,
                    sender = aliceId,
                    epoch = snap.epoch,
                    membershipRevision = 1,
                    createdAt = now,
                    text = "Hello idempotent v2",
                    delivery = GroupDelivery.QUEUED,
                )
            val firstFailure = runCatching {
                coordinator.sendBroadcastMessage(snap, message, nowMs = now)
            }
                .exceptionOrNull()
            assertTrue("First attempt must throw IOException", firstFailure is IOException)
            val pendingKey = "$gidLower/${msgId.toString().lowercase(Locale.ROOT)}"
            assertNotNull(
                "Pending broadcast must be persisted in vault on network failure",
                vault.rawValue(GroupsV2SenderKeys.KIND_V2_PENDING_BROADCAST, pendingKey),
            )
            assertEquals(1, backend.encryptCalls.get())
            assertEquals(1, senderKeys.meta(groupId)?.messagesSent)

            // Retry at same epoch succeeds -> reuses IDENTICAL ciphertext and does NOT re-encrypt!
            val receipt = coordinator.sendBroadcastMessage(snap, message, nowMs = now + 500L)
            assertEquals(1L, receipt.seq)
            assertEquals(2, broadcastAttempts.size)
            assertEquals(broadcastAttempts[0].first, broadcastAttempts[1].first)
            assertEquals(
                "Retry must replay exact stored ciphertext bytes",
                broadcastAttempts[0].second,
                broadcastAttempts[1].second,
            )
            assertEquals(
                "Retry must NOT burn Sender Key ratchet a second time",
                1,
                backend.encryptCalls.get(),
            )
            assertEquals(1, senderKeys.meta(groupId)?.messagesSent)
            assertNull(
                "Pending broadcast must be cleared after server admission",
                vault.rawValue(GroupsV2SenderKeys.KIND_V2_PENDING_BROADCAST, pendingKey),
            )

            // Part B: Compact-control outbox uses deterministic messageId, replays exact
            // ciphertext,
            // and terminates cleanly on 409 group_request_conflict without infinite looping.
            broadcastAttempts.clear()
            val control =
                CompactGroupControl(
                    groupId = gidLower,
                    action = CompactGroupControlAction.RESYNC,
                    epoch = snap.epoch,
                    fromRevision = 1,
                    toRevision = 2,
                    prevRosterHash = "a".repeat(64),
                    nextRosterHash = "b".repeat(64),
                    delta = CompactGroupControlDelta(resync = true),
                    actorId = aliceId.toString().lowercase(Locale.ROOT),
                )
            vault.transaction {
                enqueuePendingV2ControlInTransaction(vault, groupId, control, nowMs = now + 1_000L)
            }
            val queuedControls = listPendingV2Controls(vault, groupId)
            assertEquals(1, queuedControls.size)
            val deterministicControlId = queuedControls.single().messageId

            nextBroadcastError = IOException("control attempt 1 timeout")
            val sentOnTimeout =
                flushPendingV2Controls(store, coordinator, snap, emptySet(), now + 1_100L)
            assertEquals(0, sentOnTimeout)
            assertEquals(1, listPendingV2Controls(vault, groupId).size)

            nextBroadcastError = ServiceFailure(409, "group_request_conflict")
            flushPendingV2Controls(store, coordinator, snap, emptySet(), now + 1_200L)
            assertEquals(2, broadcastAttempts.size)
            assertEquals(
                deterministicControlId.toString().lowercase(Locale.ROOT),
                broadcastAttempts[0].first,
            )
            assertEquals(broadcastAttempts[0].first, broadcastAttempts[1].first)
            assertEquals(broadcastAttempts[0].second, broadcastAttempts[1].second)
            assertTrue(
                "409 group_request_conflict must clear control outbox terminally",
                listPendingV2Controls(vault, groupId).isEmpty(),
            )
            val ctrlPendingKey =
                "$gidLower/${deterministicControlId.toString().lowercase(Locale.ROOT)}"
            assertNull(vault.rawValue(GroupsV2SenderKeys.KIND_V2_PENDING_BROADCAST, ctrlPendingKey))

            // Part C: PeerIdentityChanged during establishGroupPeer records peer-recovery-needed
            // (and invokes callback) instead of silent 1-hour group-sk-skip drops.
            val groupId2 = UUID.randomUUID()
            val gid2Lower = groupId2.toString().lowercase(Locale.ROOT)
            val charlieId = UUID.randomUUID()
            val charlieDevId = UUID.randomUUID()
            backend.throwPeerIdentityChangedFor = charlieId
            val snapWithCharlie =
                GroupSnapshot(
                    id = groupId2,
                    title = "RC4 V2 Recovery Room",
                    epoch = 1,
                    state = "active",
                    members =
                        listOf(
                            GroupMember(aliceId, "Alice", "alice", GroupRole.OWNER, 1, aliceDev.id),
                            GroupMember(
                                charlieId,
                                "Charlie",
                                "charlie",
                                GroupRole.MEMBER,
                                1,
                                charlieDevId,
                            ),
                        ),
                    invitations = emptyList(),
                    protocolVersion = 2,
                    maxMembers = 250,
                    memberCount = 2,
                )
            val charlieV2Members =
                listOf(
                        GroupsV2Member(
                            aliceId.toString().lowercase(Locale.ROOT),
                            GroupsV2Role.OWNER,
                        ),
                        GroupsV2Member(
                            charlieId.toString().lowercase(Locale.ROOT),
                            GroupsV2Role.MEMBER,
                        ),
                    )
                    .sortedBy { it.canonicalUserId }
            val charliePacket =
                BootstrapRosterPacket(
                    groupId = gid2Lower,
                    epoch = snapWithCharlie.epoch,
                    revision = 1,
                    keyGeneration = 1,
                    maxMembers = 250,
                    rosterHash = GroupsV2RosterHash.compute(gid2Lower, 1, charlieV2Members),
                    members = charlieV2Members,
                    titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 0x11 }),
                )
            store.save(snapWithCharlie)
            vault.transaction {
                membership.bootstrapFromPacketInTransaction(charliePacket, aliceId, snapWithCharlie)
            }
            val charlieTransport =
                object : ChatTransport {
                    override suspend fun request(
                        method: String,
                        path: String,
                        body: JSONObject?,
                        device: DeviceCredential?,
                        query: Map<String, String>,
                    ): JSONObject =
                        JSONObject()
                            .put("group_id", groupId2.toString())
                            .put(
                                "bundles",
                                JSONArray()
                                    .put(
                                        JSONObject()
                                            .put("user_id", charlieId.toString())
                                            .put("device_id", charlieDevId.toString())
                                    ),
                            )
                }
            val charlieCoord =
                GroupsV2Coordinator(
                    account = aliceId,
                    api = GroupsAPI(charlieTransport, aliceDev),
                    store = store,
                    membership = membership,
                    senderKeys = senderKeys,
                    workDispatcher = Dispatchers.Unconfined,
                    onPeerRecoveryNeeded = { recoveryCallbacks += it },
                )
            charlieCoord.distributeMissingSkdms(
                snapWithCharlie,
                onlyTargets = setOf(charlieId),
                nowMs = now + 2_000L,
            )
            assertNotNull(
                "PeerIdentityChanged must record peer-recovery-needed",
                vault.rawValue("peer-recovery-needed", charlieId.toString()),
            )
            assertTrue(charlieId in recoveryCallbacks)
            val charlieSkipKey = "$gid2Lower/${charlieId.toString().lowercase(Locale.ROOT)}"
            val charlieSkipRaw = vault.rawValue(GroupsV2SenderKeys.KIND_SK_SKIP, charlieSkipKey)
            assertNotNull(
                "PeerIdentityChanged must persist group-sk-skip backoff to prevent PQXDH prekey exhaustion",
                charlieSkipRaw,
            )
            val charlieSkipJson = JSONObject(charlieSkipRaw!!.toString(Charsets.UTF_8))
            assertEquals("identity_changed", charlieSkipJson.getString("reason"))
        }

    // ---------------------------------------------------------------------------------------------
    // 4. Outbox Ordering, Duplicate Protocol Message ACK & Terminal Media Error Classification
    // ---------------------------------------------------------------------------------------------

    @Test
    fun outboxPendingSortsByCreatedAtAndIdBeforeSlicingLimitAndClassifiesDuplicatesAndMediaErrors() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val journal = MessageJournal(vault)
        val now = 1_765_670_400_000L

        val idT3000 = UUID.fromString("00000000-0000-4000-8000-000000000001")
        val idT1000B = UUID.fromString("00000000-0000-4000-8000-0000000000ff")
        val idT1000A = UUID.fromString("00000000-0000-4000-8000-00000000000a")
        val idT2000 = UUID.fromString("00000000-0000-4000-8000-000000000002")

        // Insert deliberately out of timestamp and UUID order.
        journal.queue(idT3000, peer, "third", now - 100L, now) { 2 to it }
        journal.queue(idT1000B, peer, "first-b", now - 300L, now) { 2 to it }
        journal.queue(idT2000, peer, "second", now - 200L, now) { 2 to it }
        journal.queue(idT1000A, peer, "first-a", now - 300L, now) { 2 to it }

        // Slicing with limit = 2 must return the two EARLIEST items ordered by (createdAt, id)!
        val firstTwo = journal.pending(now, limit = 2)
        assertEquals(listOf(idT1000A, idT1000B), firstTwo.map { it.id })

        val allFour = journal.pending(now, limit = 10)
        assertEquals(listOf(idT1000A, idT1000B, idT2000, idT3000), allFour.map { it.id })

        // Duplicate protocol message detection (P1-3).
        assertTrue(isDuplicateProtocolMessageError(DuplicateMessageException("already processed")))
        assertTrue(
            isDuplicateProtocolMessageError(
                RuntimeException("wrapped", DuplicateMessageException("dup"))
            )
        )
        assertFalse(isDuplicateProtocolMessageError(IOException("network error")))

        // Terminal send state classification for media errors (P1-4).
        assertEquals("failed", terminalSendState(ServiceFailure(413, "media_too_large")))
        assertEquals("failed", terminalSendState(ServiceFailure(413, "payload_too_large")))
        assertEquals("failed", terminalSendState(ServiceFailure(409, "media_id_conflict")))
        assertNull(terminalSendState(ServiceFailure(503, "service_unavailable")))
        val missing: IOException = MissingCiphertextException("missing blob")
        assertEquals("missing blob", missing.message)
    }

    // ---------------------------------------------------------------------------------------------
    // 5. Voice Call ICE Restart, Audio Route Restoration, Protected Media Quota & Media Timeout
    // ---------------------------------------------------------------------------------------------

    private class IceRestartRecordingEngine : VoiceCallMediaEngine {
        override var isMicEnabled: Boolean = true
        override val isRemotePlayoutMuted: Boolean = false
        override val isRedEnabled: Boolean = false
        override var isClipsChannelOpen: Boolean = true
        var listener: VoiceCallEngineListener? = null
        val iceRestartCalls = AtomicInteger(0)
        val closedCalls = AtomicInteger(0)

        override fun startOutgoingCall(
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            this.listener = listener
        }

        override fun prepareIncomingOffer(
            remoteOfferSdp: String,
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) {
            this.listener = listener
        }

        override fun answerIncomingCall() = Unit

        override fun applyRemoteAnswer(remoteAnswerSdp: String) = Unit

        override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) = Unit

        override fun addRemoteIceCandidate(candidate: IceCandidatePayload) = Unit

        override fun setMicrophoneMuted(muted: Boolean) {
            isMicEnabled = !muted
        }

        override fun setRemotePlayoutMuted(muted: Boolean) = Unit

        override fun setRedEnabled(enabled: Boolean) = Unit

        override fun restartIce() {
            iceRestartCalls.incrementAndGet()
        }

        override fun sendHealthPacket(packet: CallHealthPacket): Boolean = true

        override fun sendInstantClip(
            clipId: String,
            bytes: ByteArray,
            durationMs: Int,
            mime: String,
        ): Boolean = true

        override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) = Unit

        override fun close() {
            closedCalls.incrementAndGet()
        }
    }

    private class RecordingAudioController : CallAudioController {
        override var routeState = CallAudioRouteState()
        override var pcmSnapshot = PcmFrameSnapshot()
        val selectedRoutes = CopyOnWriteArrayList<CallAudioRoute>()

        override fun activateForCall(
            onRouteChanged: (CallAudioRouteState) -> Unit,
            onAudioFocusLost: (transient: Boolean) -> Unit,
            onAudioFocusGained: () -> Unit,
        ) {
            onRouteChanged(routeState)
        }

        override fun startNetworkMonitor(onNetworkTransition: () -> Unit) = Unit

        override fun setSpeakerEnabled(enabled: Boolean) {
            val target =
                if (enabled) CallAudioRoute.SPEAKER
                else CallAudioRouter.preferredNonSpeakerRoute(routeState.availableRoutes)
            selectRoute(target)
        }

        override fun selectRoute(route: CallAudioRoute) {
            selectedRoutes += route
            routeState =
                routeState.copy(
                    activeRoute = route,
                    speakerEnabled = route == CallAudioRoute.SPEAKER,
                )
        }

        override fun switchToPhoneMic() = Unit

        override fun playEarcon(kind: CallEarconKind, haptic: Boolean) = Unit

        override fun onPreEncoderPcm(
            bytes: ByteArray,
            sampleRateHz: Int,
            channels: Int,
            muted: Boolean,
        ) = Unit

        override fun release() = Unit
    }

    @Test
    fun voiceCallIceRestartsBeforeFailingRestoresPreferredRouteAndFormatsOverOneHour() =
        runBlocking {
            val account = UUID.randomUUID()
            val peer = UUID.randomUUID()
            val vault = TestVaultStore(account)
            MessageRequests.accept(vault, peer)

            val engine = IceRestartRecordingEngine()
            val audio = RecordingAudioController()
            audio.routeState =
                CallAudioRouteState(
                    activeRoute = CallAudioRoute.SPEAKER,
                    availableRoutes =
                        setOf(
                            CallAudioRoute.EARPIECE,
                            CallAudioRoute.WIRED_HEADSET,
                            CallAudioRoute.BLUETOOTH,
                            CallAudioRoute.SPEAKER,
                        ),
                    speakerEnabled = true,
                )
            val sentSignals = CopyOnWriteArrayList<CallSignalPayload>()
            val turnFetches = AtomicInteger(0)
            val bridge =
                object : CallSignalingBridge {
                    override val accountId: UUID = account
                    override val vault: VaultStore = vault
                    override val blockedPeers: Set<UUID> = emptySet()
                    override val peersNeedingRecovery: Set<UUID> = emptySet()

                    override fun peerDisplayName(peer: UUID): String = "Peer"

                    override suspend fun fetchTurnCredentials(): TurnCredentialsResult {
                        turnFetches.incrementAndGet()
                        return TurnCredentialsResult(emptyList(), 3600, false)
                    }

                    override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
                        sentSignals += signal
                    }

                    override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
                }

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val controller =
                    VoiceCallController(
                        scope = scope,
                        audioFactory = { audio },
                        engineFactory = { engine },
                        monoClockMs = { 1_000_000L },
                        autoStartTimers = false,
                    )
                assertEquals(
                    CallTrustGateResult.ALLOWED,
                    controller.startOutgoingCall(bridge, peer),
                )
                val listener = requireNotNull(engine.listener)
                listener.onConnectionStateChanged(
                    connected = true,
                    disconnected = false,
                    failed = false,
                )
                assertEquals(CallSessionState.CONNECTED, controller.activeCall?.sessionState)

                // Toggle speaker OFF while Bluetooth + Wired Headset are connected -> restores
                // BLUETOOTH (NOT Earpiece!).
                controller.toggleSpeaker()
                assertEquals(CallAudioRoute.BLUETOOTH, audio.selectedRoutes.last())
                assertEquals(
                    CallAudioRoute.WIRED_HEADSET,
                    CallAudioRouter.preferredNonSpeakerRoute(
                        setOf(
                            CallAudioRoute.EARPIECE,
                            CallAudioRoute.WIRED_HEADSET,
                            CallAudioRoute.SPEAKER,
                        )
                    ),
                )
                assertEquals(
                    CallAudioRoute.WIRED_HEADSET,
                    CallAudioRouter.preferredNonSpeakerRoute(
                        setOf(
                            CallAudioRoute.EARPIECE,
                            CallAudioRoute.WIRED_HEADSET,
                            CallAudioRoute.BLUETOOTH,
                            CallAudioRoute.SPEAKER,
                        ),
                        forcedPhoneMic = true,
                    ),
                )

                // First 2 ICE FAILED callbacks attempt ICE restart + TURN refresh instead of
                // dropping the call immediately; 3rd failure terminates cleanly with
                // HANGUP(FAILED).
                listener.onConnectionStateChanged(
                    connected = false,
                    disconnected = false,
                    failed = true,
                )
                delay(50L)
                assertEquals(CallSessionState.RECONNECTING, controller.activeCall?.sessionState)
                assertEquals(1, engine.iceRestartCalls.get())

                listener.onConnectionStateChanged(
                    connected = false,
                    disconnected = false,
                    failed = true,
                )
                delay(50L)
                assertEquals(CallSessionState.RECONNECTING, controller.activeCall?.sessionState)
                assertEquals(2, engine.iceRestartCalls.get())

                listener.onConnectionStateChanged(
                    connected = false,
                    disconnected = false,
                    failed = true,
                )
                assertTrue(
                    "3rd ICE failure must emit HANGUP(FAILED)",
                    sentSignals.any {
                        it.type == CallSignalType.HANGUP && it.reason == CallEndReason.FAILED
                    },
                )
                assertEquals(CallSessionState.ENDED, controller.activeCall?.sessionState)
            } finally {
                scope.cancel()
            }

            // Elapsed time formatter handles >= 1 hour cleanly.
            assertEquals("00:00", formatCallElapsedTime(0L))
            assertEquals("01:05", formatCallElapsedTime(65L))
            assertEquals("1:00:00", formatCallElapsedTime(3600L))
            assertEquals("1:01:05", formatCallElapsedTime(3665L))
        }

    @Test
    fun attachmentQuotaPreservesProtectedDraftAndOutboxBlobsAndMediaClientHasNoCallTimeout() {
        val account = UUID.randomUUID()
        val tempDir = Files.createTempDirectory("vipi-rc4-quota").toFile()
        try {
            val oldestProtected =
                File(tempDir, "protected-draft.ciphertext").apply {
                    writeBytes(ByteArray(600))
                    setLastModified(1_000L)
                }
            val olderEvictable =
                File(tempDir, "old-cached.ciphertext").apply {
                    writeBytes(ByteArray(600))
                    setLastModified(2_000L)
                }
            val newestCached =
                File(tempDir, "new-cached.ciphertext").apply {
                    writeBytes(ByteArray(600))
                    setLastModified(3_000L)
                }
            AttachmentRepository.registerProtectedBlobsProvider(account) {
                setOf(oldestProtected.name)
            }
            AttachmentRepository.enforceDirectoryQuota(
                directory = tempDir,
                maxBytes = 1_200L,
                protectedFiles = AttachmentRepository.protectedFilesForAccount(account),
            )
            assertTrue(
                "Protected draft/outbox blob must survive LRU eviction",
                oldestProtected.exists(),
            )
            assertFalse(
                "Unprotected older blob must be evicted to meet quota",
                olderEvictable.exists(),
            )
            assertTrue("Newest cached blob within quota must remain", newestCached.exists())
        } finally {
            AttachmentRepository.unregisterProtectedBlobsProvider(account)
            tempDir.deleteRecursively()
        }

        assertEquals(0, VipiHttpClients.mediaClient.callTimeoutMillis)
        assertEquals(45_000, VipiHttpClients.mediaClient.readTimeoutMillis)
        assertEquals(45_000, VipiHttpClients.mediaClient.writeTimeoutMillis)
    }

    // ---------------------------------------------------------------------------------------------
    // 6. Calm Chat Footer, Localized GroupsSession Errors & Suggested Display Name
    // ---------------------------------------------------------------------------------------------

    @Test
    fun calmChatFooterFiltersTransientErrorsAndGroupsSessionSanitizesExceptions() = runBlocking {
        assertFalse(isActionableGlobalNoticeError(IOException("timeout")))
        assertFalse(isActionableGlobalNoticeError(ServiceFailure(503, "service_unavailable")))
        assertFalse(isActionableGlobalNoticeError(ServiceFailure(500, "internal_error")))
        assertTrue(isActionableGlobalNoticeError(Authentication.SignInRequired()))
        assertTrue(isActionableGlobalNoticeError(ServiceFailure(401, "sign_in_required")))
        assertTrue(isActionableGlobalNoticeError(ServiceFailure(403, "device_revoked")))
        assertTrue(isActionableGlobalNoticeError(ServiceFailure(403, "account_suspended")))

        assertTrue(isTransientSqliteBusy(RuntimeException("SQLITE_BUSY: database locked")))
        assertTrue(
            isTransientSqliteBusy(
                IllegalStateException("wrapper", RuntimeException("The database is locked"))
            )
        )
        assertFalse(isTransientSqliteBusy(IllegalStateException("schema corrupt")))

        // GroupsSession.explanation never leaks raw internal exception strings.
        val rawSecret = "internal_sql_constraint_stack_leak_42"
        val fromIae = GroupsSession.explanation(IllegalArgumentException(rawSecret))
        val fromIse = GroupsSession.explanation(IllegalStateException(rawSecret))
        assertFalse(fromIae.contains(rawSecret))
        assertFalse(fromIse.contains(rawSecret))

        // Authentication extracts suggested display name cleanly for ProfileSetupScreen.
        assertEquals(
            "Ada Lovelace",
            Authentication.extractSuggestedDisplayName(
                JSONObject()
                    .put("user", JSONObject().put("first_name", "Ada").put("last_name", "Lovelace"))
            ),
        )
        assertNull(
            Authentication.extractSuggestedDisplayName(
                JSONObject().put("user", JSONObject().put("first_name", "   ").put("last_name", ""))
            )
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 7. Wave B Arabic Stitcher — OOV-Without-TTS Abort, Hiss Rejection & Tail Fade / Drain Pad
    // ---------------------------------------------------------------------------------------------

    private class ToneOpusDecoder(private val durationMs: Int = 220) : OpusAudioDecoder {
        override fun decodeToPcm24k(oggOpusBytes: ByteArray): ShortArray {
            OggOpusDecoder.validateCompressedInput(oggOpusBytes, 0, oggOpusBytes.size)
            val count = HumanSpeechStitcher.msToSamples(durationMs)
            return ShortArray(count) { i ->
                val phase = 2.0 * PI * 260.0 * i.toDouble() / HumanSpeechStitcher.SAMPLE_RATE
                (sin(phase) * 14_000.0).roundToInt().toShort()
            }
        }
    }

    private fun sampleOggOpusBytes(): ByteArray {
        val candidates =
            listOf(
                File("../../qa/protocol/pronunciation-vectors-v1.json"),
                File("../qa/protocol/pronunciation-vectors-v1.json"),
                File("qa/protocol/pronunciation-vectors-v1.json"),
            )
        val file = candidates.first { it.isFile }
        val arr = JSONObject(file.readText(Charsets.UTF_8)).getJSONArray("vpack_valid_fixtures")
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            if (obj.getString("name") == "es_core_two_accents") {
                val hex = obj.getString("vpack_hex")
                val bytes =
                    ByteArray(hex.length / 2) { idx ->
                        hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
                    }
                val reader = VpackReader.parse(bytes)
                return reader.readClipAudio(reader.lookup("cafetería")!!.clips.first())
            }
        }
        error("Fixture missing")
    }

    private fun buildRealVpack(language: String, terms: List<String>): ByteArray {
        val audioBytes = sampleOggOpusBytes()
        val stringPool = ByteArrayOutputStream()
        val stringOffsets = HashMap<String, Pair<Int, Int>>()
        fun intern(s: String): Pair<Int, Int> =
            stringOffsets.getOrPut(s) {
                val raw = s.toByteArray(Charsets.UTF_8)
                val off = stringPool.size()
                stringPool.write(raw)
                off to raw.size
            }
        val (spkNameOff, spkNameLen) = intern("ArabicSpeaker")
        val (spkSrcOff, spkSrcLen) = intern("lingualibre")
        val (spkUrlOff, spkUrlLen) = intern("https://lingualibre.org")
        val (slugOff, slugLen) = intern("lingualibre")

        data class Entry(val key: String, val hash: ULong)
        val sorted =
            terms
                .map { PronunciationTextNormalizer.normalize(it, language) }
                .distinct()
                .map { Entry(it, VpackBucketKey.termKeyHash64(language, it)) }
                .sortedWith(compareBy<Entry> { it.hash }.thenBy { it.key })

        val termRecords = ByteArrayOutputStream()
        val clipRecords = ByteArrayOutputStream()
        val blobBytes = ByteArrayOutputStream()
        for ((idx, entry) in sorted.withIndex()) {
            val (keyOff, keyLen) = intern(entry.key)
            val audioRelOff = blobBytes.size()
            blobBytes.write(audioBytes)

            termRecords.write(
                ByteBuffer.allocate(32)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .putLong(entry.hash.toLong())
                    .putInt(keyOff)
                    .putShort(keyLen.toShort())
                    .putShort(1)
                    .putInt(idx)
                    .putInt(0)
                    .putShort(0)
                    .putShort(VpackTerm.TERM_FLAG_SURFACE.toShort())
                    .putInt(0)
                    .array()
            )
            val accentRaw = "$language-EG".toByteArray(Charsets.US_ASCII)
            val accentPadded =
                ByteArray(6).also { accentRaw.copyInto(it, 0, 0, minOf(6, accentRaw.size)) }
            clipRecords.write(
                ByteBuffer.allocate(32)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(audioRelOff)
                    .putInt(audioBytes.size)
                    .putInt(slugOff)
                    .putShort(0)
                    .putShort(320)
                    .putShort(10)
                    .putShort(310)
                    .putShort((-4096).toShort())
                    .putShort(160)
                    .put(slugLen.toByte())
                    .put(VpackClip.CLIP_FLAG_ANCHOR.toByte())
                    .put(accentPadded)
                    .array()
            )
        }
        val speakerBytes =
            ByteBuffer.allocate(24)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(spkNameOff)
                .putInt(spkSrcOff)
                .putInt(spkUrlOff)
                .putShort(spkNameLen.toShort())
                .putShort(spkSrcLen.toShort())
                .putShort(spkUrlLen.toShort())
                .putShort(160)
                .put(VpackLicense.CC_BY_4_0.id.toByte())
                .put(1)
                .putShort(0)
                .array()

        val termBytes = termRecords.toByteArray()
        val clipBytes = clipRecords.toByteArray()
        val strBytes = stringPool.toByteArray()
        val audioBlob = blobBytes.toByteArray()
        val termOff = VpackReader.HEADER_BYTES
        val clipOff = termOff + termBytes.size
        val speakerOff = clipOff + clipBytes.size
        val stringOff = speakerOff + speakerBytes.size
        val blobOff = stringOff + strBytes.size
        val totalBytes = blobOff + audioBlob.size
        val full = ByteArray(totalBytes)
        val header = ByteBuffer.wrap(full, 0, 64).order(ByteOrder.LITTLE_ENDIAN)
        header.put(byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A))
        header.putShort(1)
        header.putShort(VpackPackKind.CORE.wireValue.toShort())
        val langBytes = ByteArray(8)
        language.toByteArray(Charsets.US_ASCII).copyInto(langBytes, 0, 0, minOf(8, language.length))
        header.put(langBytes)
        header.putInt(1)
        header.putInt(sorted.size)
        header.putInt(sorted.size)
        header.putInt(1)
        header.putInt(termOff)
        header.putInt(clipOff)
        header.putInt(speakerOff)
        header.putInt(stringOff)
        header.putInt(blobOff)
        header.putInt(totalBytes)
        header.putInt(0)
        termBytes.copyInto(full, termOff)
        clipBytes.copyInto(full, clipOff)
        speakerBytes.copyInto(full, speakerOff)
        strBytes.copyInto(full, stringOff)
        audioBlob.copyInto(full, blobOff)
        val src = ByteArraySource(full)
        var crc = src.updateCrc32c(0xFFFFFFFF.toInt(), 0, 60)
        crc = src.updateCrc32c(crc, 64, full.size - 64)
        val finalCrc = VpackCrc32c.finalize(crc).toInt()
        ByteBuffer.wrap(full, 60, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(finalCrc)
        VpackReader.parse(full)
        return full
    }

    @Test
    fun arabicStitcherAbortsCleanlyOnOovWithoutTtsRejectsHissAndPadsFadedTail() = runBlocking {
        // 1. Policy requires 100% human word coverage when no neural TTS bridge voice is installed.
        assertFalse(
            "5/6 matched words with hasNeuralTts=false must NOT stitch with a dropped/hissed final word",
            PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(
                PronunciationCapabilities(
                    hasHumanPhrase = false,
                    matchedHumanWordCount = 5,
                    totalWordCount = 6,
                    hasNeuralTts = false,
                )
            ),
        )
        assertTrue(
            PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(
                PronunciationCapabilities(
                    hasHumanPhrase = false,
                    matchedHumanWordCount = 6,
                    totalWordCount = 6,
                    hasNeuralTts = false,
                )
            )
        )
        assertTrue(
            PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(
                PronunciationCapabilities(
                    hasHumanPhrase = false,
                    matchedHumanWordCount = 5,
                    totalWordCount = 6,
                    hasNeuralTts = true,
                )
            )
        )

        // 2. Neural bridge conditioner rejects tiny <45ms burst and low-amplitude hiss, accepts
        // speech.
        val tinyBurst = ShortArray(HumanSpeechStitcher.msToSamples(20)) { 10_000 }
        assertNull(HumanSpeechStitcher.conditionBoundedNeuralBridgeWord("الجديدة", tinyBurst))
        val quietHiss = ShortArray(HumanSpeechStitcher.msToSamples(180)) { 40 }
        assertNull(HumanSpeechStitcher.conditionBoundedNeuralBridgeWord("الجديدة", quietHiss))
        val validWord =
            ShortArray(HumanSpeechStitcher.msToSamples(180)) { i ->
                (sin(2.0 * PI * 240.0 * i.toDouble() / HumanSpeechStitcher.SAMPLE_RATE) * 12_000.0)
                    .roundToInt()
                    .toShort()
            }
        assertNotNull(HumanSpeechStitcher.conditionBoundedNeuralBridgeWord("الجديدة", validWord))

        // 3. Real CRC32C Arabic vpack: 4/5 words present, final word "الجديدة" OOV without TTS ->
        // stitcher MUST return null (no partial stitch / truncated final-word hiss).
        val dir = Files.createTempDirectory("vipi-rc4-ar-stitch").toFile()
        try {
            val coreDir = File(dir, PronunciationStoreInstance.CORE_DIR_NAME).apply { mkdirs() }
            val cacheDir = File(dir, "cache").apply { mkdirs() }
            File(coreDir, "ar-core-v1.vpack")
                .writeBytes(buildRealVpack("ar", listOf("أين", "تقع", "محطة", "القطار")))
            val store = PronunciationStoreInstance(noBackupFilesDir = dir, cacheDir = cacheDir)
            val stitcher = HumanSpeechStitcher(store, decoder = ToneOpusDecoder(durationMs = 320))
            val humanWordsDecision =
                PronunciationCycleDecision(
                    mode = PronunciationPlaybackMode.HUMAN_WORDS_NORMAL,
                    stepIndex = 0,
                    totalSteps = 1,
                    playbackRate = 1.0,
                    usesWholePhraseClip = false,
                    preferAlternateAccent = false,
                    badgeKey = "human_words",
                    accentLabel = null,
                    speakerLabel = null,
                )

            val oovPlan =
                stitcher.planUtterance(
                    text = "أين تقع محطة القطار الجديدة؟",
                    language = "ar",
                    hasNeuralTts = false,
                    allowNetwork = false,
                )
            assertEquals(4, oovPlan.capabilities.matchedHumanWordCount)
            assertEquals(5, oovPlan.capabilities.totalWordCount)
            val oovResult =
                stitcher.synthesize(
                    plan = oovPlan,
                    decision = humanWordsDecision,
                    neuralWordFallback = { _, _ -> null },
                )
            assertNull(
                "Missing final word without TTS bridge must abort stitching cleanly",
                oovResult,
            )

            // 4. Fully matched Arabic utterance includes >=160ms tail pad with smooth fade-out to
            // ~0
            // and PcmSpeechPlayer keeps >=240ms drain pad so final word is never truncated.
            val fullPlan =
                stitcher.planUtterance(
                    text = "أين تقع محطة القطار",
                    language = "ar",
                    hasNeuralTts = false,
                    allowNetwork = false,
                )
            val stitched =
                requireNotNull(
                    stitcher.synthesize(
                        plan = fullPlan,
                        decision = humanWordsDecision,
                    )
                )
            val samples =
                ShortArray(stitched.wave.samples.size / 2).also { out ->
                    ByteBuffer.wrap(stitched.wave.samples)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .asShortBuffer()
                        .get(out)
                }
            val lastWordEndFrame = stitched.timedWords.last().endFrame
            val trailingSamples = samples.size - lastWordEndFrame
            assertTrue(
                "Stitched wave must carry >= TAIL_PAD_MS (${HumanSpeechStitcher.TAIL_PAD_MS}ms) trailing buffer",
                trailingSamples >=
                    HumanSpeechStitcher.msToSamples(HumanSpeechStitcher.TAIL_PAD_MS) - 4,
            )
            val finalTailPeak =
                samples.takeLast(HumanSpeechStitcher.msToSamples(5)).maxOf { abs(it.toInt()) }
            assertTrue(
                "Final 5ms after smooth tail fade-out must be near-zero (got $finalTailPeak)",
                finalTailPeak <= 25,
            )
            assertTrue(PcmSpeechPlayer.DRAIN_PAD_MS >= 240L)
            assertTrue(PcmSpeechPlayer.DRAIN_WAIT_MS >= 200L)
        } finally {
            dir.deleteRecursively()
        }
    }
}
