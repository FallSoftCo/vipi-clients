package co.fallsoft.vipi

import android.app.Application
import co.fallsoft.vipi.chat.CallSessionHandle
import co.fallsoft.vipi.chat.CallSignalingBridge
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.EncryptedSealedReceipt
import co.fallsoft.vipi.chat.HeadlessCallHangupFlush
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.PendingTerminalHangup
import co.fallsoft.vipi.chat.SealedReceiptOutbox
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.crypto.DurableSignalStore
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.RoutedMessage
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.groups.BootstrapRosterPacket
import co.fallsoft.vipi.groups.BroadcastDecryptResult
import co.fallsoft.vipi.groups.GroupIncoming
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupV2SKDMPayload
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.GroupsV2Coordinator
import co.fallsoft.vipi.groups.GroupsV2CryptoBackend
import co.fallsoft.vipi.groups.GroupsV2Member
import co.fallsoft.vipi.groups.GroupsV2Role
import co.fallsoft.vipi.groups.GroupsV2RosterHash
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.groups.SkdmPeerSkipState
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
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
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.notifications.isPushRegistrationAllowed
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType

/**
 * Host-side regression suite for Android Slice RC6-A15 (Board #30 findings) exercising real
 * libsignal PQXDH key claims, Groups v2 SKDM coordinator/skip state, `VoiceCallController` headless
 * hangup queue & `HeadlessCallHangupFlush`, push recovery gating, and `SealedReceiptOutbox`
 * partial-cache read-receipt draining.
 */
class A15CarbonAuditFixesUnitTest {

    // ---------------------------------------------------------------------------------------------
    // 1A. Groups v2: 2nd-reinstall acceptedUnverifiedMarker (byteArrayOf(2)) + payment lock armed
    // ---------------------------------------------------------------------------------------------

    @Test
    fun largeGroupAutoAcceptWritesMarker2AllowingSecondReinstallWhileKeepingPaymentLockArmed() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val vault = TestVaultStore(alice)
        val keys = SignalKeys(DurableSignalStore(vault))

        val req1 = UUID.randomUUID()
        val dev1 = UUID.randomUUID()
        keys.establishGroupPeer(
            peer = bob,
            requestID = req1,
            response =
                realPreKeyBundleJson(
                    bob,
                    dev1,
                    req1,
                    registrationId = 1001,
                    signedId = 1,
                    oneTimeId = 10,
                ),
            autoAcceptUnverifiedChange = false,
        )

        // First reinstall for a group-only member in a >25 room auto-accepts and writes marker [2].
        val req2 = UUID.randomUUID()
        val dev2 = UUID.randomUUID()
        keys.establishGroupPeer(
            peer = bob,
            requestID = req2,
            response =
                realPreKeyBundleJson(
                    bob,
                    dev2,
                    req2,
                    registrationId = 1002,
                    signedId = 2,
                    oneTimeId = 20,
                ),
            autoAcceptUnverifiedChange = true,
        )
        assertArrayEquals(
            SignalKeys.ACCEPTED_UNVERIFIED_MARKER,
            vault.rawValue(PeerPaymentProfileStore.KIND_IDENTITY_CHANGE, bob.toString()),
        )
        assertNotNull(vault.rawValue("retired-peer-device", "$bob/$dev1"))
        assertTrue(PeerPaymentProfileStore.hasUnverifiedIdentityChange(vault, bob))
        assertFalse(
            vault.transaction {
                SignalKeys.isProtectedFromLargeGroupAutoAcceptInTransaction(vault, bob)
            }
        )

        // Financial tab_split mutations stay hard-locked by marker [2].
        val actor8 = bob.toString().replace("-", "").lowercase(Locale.ROOT).take(8)
        val split =
            CollabWireObject(
                id = "split-locked",
                kind = CollabKind.TAB_SPLIT,
                op = CollabOp.CREATE,
                hlc = CollabHlc(epochMs = 1_765_000_000_000L, seq = 1, actor8 = actor8),
                title = "Dinner",
            )
        assertNull(
            vault.transaction {
                VipiCollabStore.receiveInTransaction(
                    vault,
                    ConversationRef.Direct(bob),
                    bob,
                    split,
                    1_765_000_000_000L,
                )
            }
        )

        // Second reinstall for the SAME group-only member must ALSO auto-accept (parity with iOS).
        val req3 = UUID.randomUUID()
        val dev3 = UUID.randomUUID()
        keys.establishGroupPeer(
            peer = bob,
            requestID = req3,
            response =
                realPreKeyBundleJson(
                    bob,
                    dev3,
                    req3,
                    registrationId = 1003,
                    signedId = 3,
                    oneTimeId = 30,
                ),
            autoAcceptUnverifiedChange = true,
        )
        assertNotNull(vault.rawValue("retired-peer-device", "$bob/$dev2"))
        assertEquals(
            dev3.toString(),
            vault.rawValue("peer-device", bob.toString())?.toString(Charsets.UTF_8),
        )
        assertArrayEquals(
            SignalKeys.ACCEPTED_UNVERIFIED_MARKER,
            vault.rawValue(PeerPaymentProfileStore.KIND_IDENTITY_CHANGE, bob.toString()),
        )
        assertTrue(PeerPaymentProfileStore.hasUnverifiedIdentityChange(vault, bob))

        // Hard lock marker [1] must NOT be downgraded to [2] and must block auto-accept.
        vault.transaction {
            PeerPaymentProfileStore.markIdentityChangeInTransaction(vault, bob, byteArrayOf(1))
            PeerPaymentProfileStore.markIdentityChangeInTransaction(
                vault,
                bob,
                SignalKeys.ACCEPTED_UNVERIFIED_MARKER,
            )
        }
        assertArrayEquals(
            byteArrayOf(1),
            vault.rawValue(PeerPaymentProfileStore.KIND_IDENTITY_CHANGE, bob.toString()),
        )
        assertTrue(
            vault.transaction {
                SignalKeys.isProtectedFromLargeGroupAutoAcceptInTransaction(vault, bob)
            }
        )
        val req4 = UUID.randomUUID()
        val dev4 = UUID.randomUUID()
        assertThrows(PeerIdentityChanged::class.java) {
            keys.establishGroupPeer(
                peer = bob,
                requestID = req4,
                response =
                    realPreKeyBundleJson(
                        bob,
                        dev4,
                        req4,
                        registrationId = 1004,
                        signedId = 4,
                        oneTimeId = 40,
                    ),
                autoAcceptUnverifiedChange = true,
            )
        }
    }

    @Test
    fun openIncomingSkdmDeviceSwapWritesMarker2AndAllowsSecondSwap() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val localDevice = UUID.randomUUID()
        val dev1 = UUID.randomUUID()
        val dev2 = UUID.randomUUID()
        val dev3 = UUID.randomUUID()
        val vault = TestVaultStore(alice)
        vault.seedRaw("peer-device", bob.toString(), dev1.toString().toByteArray(Charsets.UTF_8))

        fun makeSkdm(senderDevice: UUID, gen: Int): GroupIncoming {
            val payload =
                GroupV2SKDMPayload(
                    groupId = groupId.toString().lowercase(Locale.ROOT),
                    distributionId = groupId.toString().lowercase(Locale.ROOT),
                    keyGeneration = gen,
                    senderId = bob.toString().lowercase(Locale.ROOT),
                    senderDeviceId = senderDevice.toString().lowercase(Locale.ROOT),
                    skdmB64 = Base64.getEncoder().encodeToString(ByteArray(32) { gen.toByte() }),
                )
            return GroupIncoming(
                routed =
                    RoutedMessage(
                        envelope =
                            ChatEnvelope(
                                id = UUID.randomUUID(),
                                sender = bob,
                                recipient = alice,
                                createdAt = 1_765_000_000_000L + gen,
                                type = 3,
                                ciphertext =
                                    payload.encode().copyOf(maxOf(48, payload.encode().size)),
                            ),
                        senderDevice = senderDevice,
                        recipientDevice = localDevice,
                    ),
                group = groupId,
                epoch = 1,
                message = UUID.randomUUID(),
                kind = "skdm",
            )
        }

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
                ): ByteArray =
                    String(ciphertext, Charsets.UTF_8).trimEnd('\u0000').toByteArray(Charsets.UTF_8)
            }
        val senderKeys = GroupsV2SenderKeys(vault, backend)

        assertNotNull(
            senderKeys.openIncomingSkdmEnvelope(
                makeSkdm(dev2, 1),
                autoAcceptUnverifiedLargeGroup = true,
            )
        )
        assertArrayEquals(
            SignalKeys.ACCEPTED_UNVERIFIED_MARKER,
            vault.rawValue(PeerPaymentProfileStore.KIND_IDENTITY_CHANGE, bob.toString()),
        )
        assertTrue(PeerPaymentProfileStore.hasUnverifiedIdentityChange(vault, bob))

        // Second device swap auto-accepts cleanly instead of throwing PeerIdentityChanged.
        assertNotNull(
            senderKeys.openIncomingSkdmEnvelope(
                makeSkdm(dev3, 1),
                autoAcceptUnverifiedLargeGroup = true,
            )
        )
        assertNotNull(vault.rawValue("retired-peer-device", "$bob/$dev2"))
        assertEquals(
            dev3.toString(),
            vault.rawValue("peer-device", bob.toString())?.toString(Charsets.UTF_8),
        )
        assertArrayEquals(
            SignalKeys.ACCEPTED_UNVERIFIED_MARKER,
            vault.rawValue(PeerPaymentProfileStore.KIND_IDENTITY_CHANGE, bob.toString()),
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 1B. Groups v2: exclude "peer-recovery-needed" + persist KIND_SK_SKIP on PeerIdentityChanged
    // ---------------------------------------------------------------------------------------------

    @Test
    fun peerRecoveryNeededExcludedAndPeerIdentityChangedWritesBackoffStoppingPrekeyBurn() =
        runBlocking {
            val alice = UUID.randomUUID()
            val aliceDev = DeviceCredential(UUID.randomUUID(), "secret")
            val bob = UUID.randomUUID()
            val bobDev = UUID.randomUUID()
            val groupId = UUID.randomUUID()
            val gidLower = groupId.toString().lowercase(Locale.ROOT)
            val now = 1_765_000_000_000L

            val vault = TestVaultStore(alice)
            val store = GroupsStore(vault)
            val membership = GroupsMembership(vault)
            var claimCalls = 0
            var recoveryNotified = 0

            val backend =
                object : GroupsV2CryptoBackend {
                    var hasLocalKey = false
                    override val localDeviceId: UUID = aliceDev.id

                    override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean =
                        hasLocalKey

                    override fun deleteLocalSenderKeyInTransaction(groupId: UUID) {
                        hasLocalKey = false
                    }

                    override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray {
                        hasLocalKey = true
                        return ByteArray(32) { 5 }
                    }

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

                    override fun containsPeerSessionInTransaction(peerId: UUID): Boolean = false

                    override fun hasPeerSession(peerId: UUID): Boolean = false

                    override fun deletePeerSessionInTransaction(peerId: UUID) = Unit

                    override fun establishGroupPeer(
                        peer: UUID,
                        requestID: UUID,
                        response: JSONObject,
                        autoAcceptUnverifiedChange: Boolean,
                    ) {
                        throw PeerIdentityChanged(peer)
                    }

                    override fun sealPairwiseInTransaction(
                        peerId: UUID,
                        plaintext: ByteArray,
                    ): Pair<Int, ByteArray> = 2 to plaintext

                    override fun openPairwiseInTransaction(
                        peerId: UUID,
                        cipherType: Int,
                        ciphertext: ByteArray,
                    ): ByteArray = plaintextStub(ciphertext)
                }
            val senderKeys = GroupsV2SenderKeys(vault, backend)

            val snap =
                GroupSnapshot(
                    id = groupId,
                    title = "A15 Group",
                    epoch = 1,
                    state = "active",
                    members =
                        listOf(
                            GroupMember(alice, "Alice", "alice", GroupRole.OWNER, 1, aliceDev.id),
                            GroupMember(bob, "Bob", "bob", GroupRole.MEMBER, 1, bobDev),
                        ),
                    invitations = emptyList(),
                    protocolVersion = 2,
                    maxMembers = 250,
                    memberCount = 2,
                )
            val v2Members =
                listOf(
                        GroupsV2Member(alice.toString().lowercase(Locale.ROOT), GroupsV2Role.OWNER),
                        GroupsV2Member(bob.toString().lowercase(Locale.ROOT), GroupsV2Role.MEMBER),
                    )
                    .sortedBy { it.canonicalUserId }
            val packet =
                BootstrapRosterPacket(
                    groupId = gidLower,
                    epoch = 1,
                    revision = 1,
                    keyGeneration = 1,
                    maxMembers = 250,
                    rosterHash = GroupsV2RosterHash.compute(gidLower, 1, v2Members),
                    members = v2Members,
                    titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 9 }),
                )
            store.save(snap)
            vault.transaction { membership.bootstrapFromPacketInTransaction(packet, alice, snap) }

            val transport =
                object : ChatTransport {
                    override suspend fun request(
                        method: String,
                        path: String,
                        body: JSONObject?,
                        device: DeviceCredential?,
                        query: Map<String, String>,
                    ): JSONObject {
                        claimCalls++
                        return JSONObject()
                            .put("group_id", groupId.toString())
                            .put(
                                "bundles",
                                JSONArray()
                                    .put(
                                        JSONObject()
                                            .put("user_id", bob.toString())
                                            .put("device_id", bobDev.toString())
                                    ),
                            )
                    }
                }
            val coord =
                GroupsV2Coordinator(
                    account = alice,
                    api = GroupsAPI(transport, aliceDev),
                    store = store,
                    membership = membership,
                    senderKeys = senderKeys,
                    workDispatcher = Dispatchers.Unconfined,
                    onPeerRecoveryNeeded = { recoveryNotified++ },
                )

            // First call hits claim-group-keys once, catches PeerIdentityChanged, persists both
            // "peer-recovery-needed" AND KIND_SK_SKIP exponential backoff.
            coord.distributeMissingSkdms(snap, onlyTargets = setOf(bob), nowMs = now)
            assertEquals(1, claimCalls)
            assertEquals(1, recoveryNotified)
            assertNotNull(vault.rawValue("peer-recovery-needed", bob.toString()))
            val skipState = senderKeys.peerSkipState(groupId, bob)
            assertNotNull(skipState)
            assertEquals(SkdmPeerSkipState.REASON_IDENTITY_CHANGED, skipState!!.reason)
            assertEquals(bobDev, skipState.deviceId)
            assertTrue(skipState.nextRetryAtMs > now)

            // Even after backoff expires, "peer-recovery-needed" alone excludes bob from targets.
            assertTrue(
                senderKeys
                    .missingDistributionTargets(
                        groupId = groupId,
                        rosterMembers = snap.members,
                        blockedPeers = emptySet(),
                        onlyTargets = setOf(bob),
                        nowMs = skipState.nextRetryAtMs + 60_000L,
                    )
                    .isEmpty()
            )

            // Second immediate distributeMissingSkdms burns ZERO additional one-time prekeys.
            coord.distributeMissingSkdms(snap, onlyTargets = setOf(bob), nowMs = now + 1_000L)
            assertEquals(1, claimCalls)

            // Confirming recovery clears BOTH "peer-recovery-needed" and KIND_SK_SKIP.
            vault.transaction { SignalKeys.recordPeerIdentityRecoveredInTransaction(vault, bob) }
            assertNull(vault.rawValue("peer-recovery-needed", bob.toString()))
            assertNull(senderKeys.peerSkipState(groupId, bob))
            assertEquals(
                listOf(bob),
                senderKeys
                    .missingDistributionTargets(
                        groupId = groupId,
                        rosterMembers = snap.members,
                        blockedPeers = emptySet(),
                        onlyTargets = setOf(bob),
                        nowMs = now + 2_000L,
                    )
                    .map { it.id },
            )
        }

    // ---------------------------------------------------------------------------------------------
    // 2. Headless incoming call Decline & Ring-Timeout HANGUP preserved across tearDownResources()
    // ---------------------------------------------------------------------------------------------

    @Test
    fun headlessDeclinePreservesHangupAcrossTearDownAndFlushesOnce() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val callId = "call-decline-headless"
        val nowWall = 1_765_000_000_000L
        val session1 = FakeSession(account)
        val bridge1 = FakeBridge(account, session1, trustedPeer = peer)
        val bridge2 = FakeBridge(account, FakeSession(account), trustedPeer = peer)
        val flushRequests = mutableListOf<PendingTerminalHangup>()
        val controller =
            VoiceCallController(
                engineFactory = ::FakeEngine,
                audioFactory = ::FakeAudio,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                wallClockMs = { nowWall },
                monoClockMs = { 10_000L },
                autoStartTimers = false,
                onHeadlessHangupFlush = { flushRequests += it },
            )

        assertTrue(
            controller.onIncomingSignal(bridge1, peer, offerSignal(callId, nowWall), nowWall)
        )
        controller.onSessionClosed(session1)
        assertNull(controller.activeBridge)

        // Tap Decline on notification while activeBridge == null.
        controller.declineIncomingCallIfMatching(callId)
        assertEquals(CallSessionState.ENDED, controller.activeCall?.sessionState)
        assertEquals(CallEndReason.DECLINED, controller.activeCall?.endReason)
        assertEquals(1, flushRequests.size)
        assertEquals(CallSignalType.HANGUP, flushRequests[0].signal.type)
        assertEquals(CallEndReason.DECLINED, flushRequests[0].signal.reason)
        assertEquals(1, controller.pendingTerminalHangups.size)

        // Reattaching a live bridge later flushes HANGUP(DECLINED) exactly once.
        controller.reattachBridge(bridge2)
        assertEquals(1, bridge2.sent.size)
        assertEquals(CallSignalType.HANGUP, bridge2.sent[0].second.type)
        assertEquals(CallEndReason.DECLINED, bridge2.sent[0].second.reason)
        assertEquals(0, controller.pendingTerminalHangups.size)

        controller.reattachBridge(bridge2)
        assertEquals(1, bridge2.sent.size)
    }

    @Test
    fun headlessDeclineAndFlushClaimsPreventsDoubleSendRequeuesOnFailureAndRespectsSignOut() =
        runBlocking {
            val account = UUID.randomUUID()
            val otherAccount = UUID.randomUUID()
            val peer = UUID.randomUUID()
            val callId = "call-decline-atomic"
            val nowWall = 1_765_000_000_000L
            val session1 = FakeSession(account)
            val bridge1 = FakeBridge(account, session1, trustedPeer = peer)
            val bridge2 = FakeBridge(account, FakeSession(account), trustedPeer = peer)
            val otherBridge = FakeBridge(otherAccount, FakeSession(otherAccount))
            val controller =
                VoiceCallController(
                    engineFactory = ::FakeEngine,
                    audioFactory = ::FakeAudio,
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                    wallClockMs = { nowWall },
                    monoClockMs = { 20_000L },
                    autoStartTimers = false,
                )

            assertTrue(
                controller.onIncomingSignal(bridge1, peer, offerSignal(callId, nowWall), nowWall)
            )
            controller.onSessionClosed(session1)

            // Failed headless flush requeues pending HANGUP(DECLINED) safely for later retry.
            val fakeApp = Application()
            val flushedFail =
                HeadlessCallHangupFlush.declineAndFlush(
                    context = fakeApp,
                    instance = controller,
                    callId = callId,
                    expectedAccount = "user-a",
                    peerHint = peer,
                    mainDispatcher = Dispatchers.Unconfined,
                    flushBlock = { _, _, _, _, _, _ -> false },
                )
            assertFalse(flushedFail)
            assertEquals(1, controller.pendingTerminalHangups.size)

            // Reattaching a bridge for a DIFFERENT account drops the hangup instead of leaking it.
            controller.reattachBridge(otherBridge)
            assertEquals(0, otherBridge.sent.size)
            assertEquals(0, controller.pendingTerminalHangups.size)

            // Second call: sign-out cancels requeue and clears pending terminal hangups without
            // flush.
            val callId2 = "call-decline-signout"
            val flushAfterSignOut = mutableListOf<PendingTerminalHangup>()
            val controller2 =
                VoiceCallController(
                    engineFactory = ::FakeEngine,
                    audioFactory = ::FakeAudio,
                    scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                    wallClockMs = { nowWall },
                    monoClockMs = { 30_000L },
                    autoStartTimers = false,
                    onHeadlessHangupFlush = { flushAfterSignOut += it },
                )
            assertTrue(
                controller2.onIncomingSignal(bridge1, peer, offerSignal(callId2, nowWall), nowWall)
            )
            controller2.onSessionClosed(session1)
            controller2.onAccountSignedOut()
            assertTrue(flushAfterSignOut.isEmpty())
            assertEquals(0, controller2.pendingTerminalHangups.size)

            // Cold-start decline with instance == null synthesizes HANGUP(DECLINED) from peerHint.
            val coldSent = mutableListOf<CallSignalPayload>()
            val coldOk =
                HeadlessCallHangupFlush.declineAndFlush(
                    context = fakeApp,
                    instance = null,
                    callId = "call-cold",
                    expectedAccount = "user-a",
                    peerHint = peer,
                    mainDispatcher = Dispatchers.Unconfined,
                    flushBlock = { _, sentPeer, sig, _, expectedUser, _ ->
                        assertEquals(peer, sentPeer)
                        assertEquals("user-a", expectedUser)
                        coldSent += sig
                        true
                    },
                )
            assertTrue(coldOk)
            assertEquals(1, coldSent.size)
            assertEquals(CallSignalType.HANGUP, coldSent[0].type)
            assertEquals(CallEndReason.DECLINED, coldSent[0].reason)

            // Verify successful declineAndFlush claims entry so reattachBridge never double-sends.
            val callId3 = "call-decline-once"
            assertTrue(
                controller2.onIncomingSignal(bridge1, peer, offerSignal(callId3, nowWall), nowWall)
            )
            controller2.onSessionClosed(session1)
            val sentCalls = mutableListOf<CallSignalPayload>()
            val ok =
                HeadlessCallHangupFlush.declineAndFlush(
                    context = fakeApp,
                    instance = controller2,
                    callId = callId3,
                    expectedAccount = "user-a",
                    peerHint = peer,
                    mainDispatcher = Dispatchers.Unconfined,
                    flushBlock = { _, _, sig, _, _, _ ->
                        sentCalls += sig
                        true
                    },
                )
            assertTrue(ok)
            assertEquals(1, sentCalls.size)
            controller2.reattachBridge(bridge2)
            assertEquals(0, bridge2.sent.size)
        }

    @Test
    fun ringTimeoutPreservesMissedHangupWhenActiveBridgeDetached() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val callId = "call-missed-timeout"
        val nowWall = 1_765_000_000_000L
        val session1 = FakeSession(account)
        val bridge1 = FakeBridge(account, session1, trustedPeer = peer)
        val bridge2 = FakeBridge(account, FakeSession(account), trustedPeer = peer)
        val flushRequests = mutableListOf<PendingTerminalHangup>()
        val controller =
            VoiceCallController(
                engineFactory = ::FakeEngine,
                audioFactory = ::FakeAudio,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
                wallClockMs = { nowWall },
                monoClockMs = { 40_000L },
                autoStartTimers = false,
                onHeadlessHangupFlush = { flushRequests += it },
            )

        assertTrue(
            controller.onIncomingSignal(bridge1, peer, offerSignal(callId, nowWall), nowWall)
        )
        controller.onSessionClosed(session1)
        assertNull(controller.activeBridge)

        // Simulate ring-timeout firing while activeBridge == null (exact code path in
        // scheduleRingTimeout).
        controller.sendOrBufferTerminalHangup(
            peer,
            CallSignalPayload(
                callId = callId,
                type = CallSignalType.HANGUP,
                sentAtMs = nowWall + CallSignalPayload.MAX_OFFER_AGE_MS,
                reason = CallEndReason.MISSED,
            ),
            triggerHeadlessFlush = true,
        )
        controller.finishLocally(CallEndReason.MISSED, offerLeaveCallMe = false)

        assertEquals(CallSessionState.ENDED, controller.activeCall?.sessionState)
        assertEquals(CallEndReason.MISSED, controller.activeCall?.endReason)
        assertEquals(1, flushRequests.size)
        assertEquals(CallEndReason.MISSED, flushRequests[0].signal.reason)
        assertEquals(1, controller.pendingTerminalHangups.size)

        controller.reattachBridge(bridge2)
        assertEquals(1, bridge2.sent.size)
        assertEquals(CallSignalType.HANGUP, bridge2.sent[0].second.type)
        assertEquals(CallEndReason.MISSED, bridge2.sent[0].second.reason)
    }

    // ---------------------------------------------------------------------------------------------
    // 3. Push permission/channel opt-out & calls-only recovery
    // ---------------------------------------------------------------------------------------------

    @Test
    fun pushRegistrationAndRecoveryAllowCallsOnlyAndBlockFullOptOut() {
        assertFalse(
            isPushRegistrationAllowed(messagesAllowed = false, incomingCallsAllowed = false)
        )
        assertTrue(isPushRegistrationAllowed(messagesAllowed = false, incomingCallsAllowed = true))
        assertTrue(isPushRegistrationAllowed(messagesAllowed = true, incomingCallsAllowed = false))
        assertTrue(isPushRegistrationAllowed(messagesAllowed = true, incomingCallsAllowed = true))

        PushDelivery.resetPushRecoveryThrottleForTests()
        var cleared = 0
        var enqueued = 0

        // Opted-out (messages=false, calls=false): clear stale state, do NOT enqueue registration.
        val blocked =
            PushDelivery.recoverRetiredRegistrationInternal(
                nowMs = 1_000L,
                notificationsAllowed = isPushRegistrationAllowed(false, false),
                clearRegistered = { cleared++ },
                enqueueRegistration = { enqueued++ },
            )
        assertFalse(blocked)
        assertEquals(1, cleared)
        assertEquals(0, enqueued)

        // Calls-only (messages=false, calls=true): MUST re-enqueue push registration!
        val callsOnly =
            PushDelivery.recoverRetiredRegistrationInternal(
                nowMs = 2_000L,
                notificationsAllowed = isPushRegistrationAllowed(false, true),
                clearRegistered = { cleared++ },
                enqueueRegistration = { enqueued++ },
            )
        assertTrue(callsOnly)
        assertEquals(2, cleared)
        assertEquals(1, enqueued)
    }

    // ---------------------------------------------------------------------------------------------
    // 4. Sealed read-receipt partial-cache stranding ([M1] cached, [M1, M2] pending)
    // ---------------------------------------------------------------------------------------------

    @Test
    fun sealedReadReceiptDrainFlushesCachedM1ThenFreshM2WithoutStranding() = runBlocking {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val device = UUID.randomUUID()
        val m1 = UUID.randomUUID()
        val m2 = UUID.randomUUID()
        val now = 1_765_000_000_000L
        val vault = TestVaultStore(account)
        vault.seedRaw("peer-device", peer.toString(), device.toString().toByteArray(Charsets.UTF_8))

        // Pre-seed cached [M1] sealed read receipt envelope from an earlier failed attempt.
        var encryptCalls = 0
        val cachedM1 =
            SealedReceiptOutbox.prepareOrReuse(
                vault = vault,
                kind = "read",
                peer = peer,
                ids = listOf(m1),
                nowMs = now,
                certNowMs = now,
                encryptInTransaction = { ids ->
                    encryptCalls++
                    EncryptedSealedReceipt(
                        sendJson =
                            JSONObject()
                                .put("recipient_device_id", device.toString())
                                .put("ciphertext", "cached-m1-${ids.size}"),
                        certExpiresMs = now + 60_000L,
                    )
                },
            )
        assertNotNull(cachedM1)
        assertEquals(1, encryptCalls)

        val postedCiphertexts = mutableListOf<String>()
        val seenIds = listOf(m1, m2)
        val seenSet = seenIds.toSet()
        val ackedIds = mutableListOf<UUID>()

        SealedReceiptOutbox.drainPeerDeliveryReceipts(
            vault = vault,
            peer = peer,
            ids = seenIds,
            isPeerBlockedOrNeedsRecovery = { false },
            sendAttempt = { batchIds, onHandled ->
                SealedReceiptOutbox.sendBatchWithEncryptor(
                    vault = vault,
                    kind = "read",
                    peer = peer,
                    ids = batchIds,
                    nowMs = now + 1_000L,
                    certNowMs = now + 1_000L,
                    encryptInTransaction = { freshIds ->
                        encryptCalls++
                        EncryptedSealedReceipt(
                            sendJson =
                                JSONObject()
                                    .put("recipient_device_id", device.toString())
                                    .put("ciphertext", "fresh-${freshIds.joinToString(",")}"),
                            certExpiresMs = now + 60_000L,
                        )
                    },
                    post = { body ->
                        postedCiphertexts += body.getString("ciphertext")
                        JSONObject()
                    },
                    onAcknowledge = { ids ->
                        ackedIds.addAll(ids.filter { it in seenSet })
                        onHandled(ids)
                    },
                    onMarkPeerRecoveryNeeded = { error("unexpected recovery") },
                    onRecordStorageFault = { false },
                )
            },
            removePendingIds = { stale -> ackedIds.addAll(stale.filter { it in seenSet }) },
        )

        assertEquals(listOf("cached-m1-1", "fresh-$m2"), postedCiphertexts)
        assertEquals(2, encryptCalls)
        assertEquals(setOf(m1, m2), ackedIds.toSet())
        assertNull(
            vault.rawValue(
                SealedReceiptOutbox.KIND_CACHE,
                SealedReceiptOutbox.cacheKey("read", peer),
            )
        )
    }

    @Test
    fun sealedReadReceiptDrainKeepsM2CachedAfterM1SucceedsAndM2Hits503() = runBlocking {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val device = UUID.randomUUID()
        val m1 = UUID.randomUUID()
        val m2 = UUID.randomUUID()
        val now = 1_765_000_000_000L
        val vault = TestVaultStore(account)
        vault.seedRaw("peer-device", peer.toString(), device.toString().toByteArray(Charsets.UTF_8))

        SealedReceiptOutbox.prepareOrReuse(
            vault = vault,
            kind = "read",
            peer = peer,
            ids = listOf(m1),
            nowMs = now,
            certNowMs = now,
            encryptInTransaction = {
                EncryptedSealedReceipt(
                    JSONObject()
                        .put("recipient_device_id", device.toString())
                        .put("ciphertext", "m1"),
                    now + 60_000L,
                )
            },
        )

        val ackedIds = mutableListOf<UUID>()
        var posts = 0
        SealedReceiptOutbox.drainPeerDeliveryReceipts(
            vault = vault,
            peer = peer,
            ids = listOf(m1, m2),
            isPeerBlockedOrNeedsRecovery = { false },
            sendAttempt = { batchIds, onHandled ->
                SealedReceiptOutbox.sendBatchWithEncryptor(
                    vault = vault,
                    kind = "read",
                    peer = peer,
                    ids = batchIds,
                    nowMs = now + 1_000L,
                    certNowMs = now + 1_000L,
                    encryptInTransaction = { fresh ->
                        EncryptedSealedReceipt(
                            JSONObject()
                                .put("recipient_device_id", device.toString())
                                .put("ciphertext", "fresh-${fresh.joinToString(",")}"),
                            now + 60_000L,
                        )
                    },
                    post = {
                        posts++
                        if (posts == 1) JSONObject() else throw ServiceFailure(503, "unavailable")
                    },
                    onAcknowledge = { ids ->
                        ackedIds.addAll(ids)
                        onHandled(ids)
                    },
                    onMarkPeerRecoveryNeeded = { error("unexpected recovery") },
                    onRecordStorageFault = { false },
                )
            },
            removePendingIds = { ackedIds.addAll(it) },
        )

        assertEquals(2, posts)
        assertEquals(listOf(m1), ackedIds)
        val cachedRaw =
            vault.rawValue(
                SealedReceiptOutbox.KIND_CACHE,
                SealedReceiptOutbox.cacheKey("read", peer),
            )
        assertNotNull(cachedRaw)
        val cachedJson = JSONObject(cachedRaw!!.toString(Charsets.UTF_8))
        assertEquals("fresh-$m2", cachedJson.getJSONObject("send_json").getString("ciphertext"))
    }

    // ---------------------------------------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------------------------------------

    private fun plaintextStub(bytes: ByteArray): ByteArray = bytes

    private fun realPreKeyBundleJson(
        userId: UUID,
        deviceId: UUID,
        requestId: UUID,
        registrationId: Int,
        signedId: Int,
        oneTimeId: Int,
    ): JSONObject {
        val enc = Base64.getEncoder()
        val identity = IdentityKeyPair.generate()
        val signedPair = ECKeyPair.generate()
        val signedBytes = signedPair.publicKey.serialize()
        val signedSig = identity.privateKey.calculateSignature(signedBytes)
        val oneTimeEc = ECKeyPair.generate()
        val kemPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
        val kemBytes = kemPair.publicKey.serialize()
        val kemSig = identity.privateKey.calculateSignature(kemBytes)
        return JSONObject()
            .put("user_id", userId.toString())
            .put("device_id", deviceId.toString())
            .put("request_id", requestId.toString())
            .put("signal_device_id", 1)
            .put("registration_id", registrationId)
            .put("identity_key", enc.encodeToString(identity.publicKey.serialize()))
            .put(
                "signed",
                JSONObject()
                    .put("id", signedId)
                    .put("key", enc.encodeToString(signedBytes))
                    .put("signature", enc.encodeToString(signedSig)),
            )
            .put(
                "one_time",
                JSONObject()
                    .put("id", oneTimeId)
                    .put("ec_key", enc.encodeToString(oneTimeEc.publicKey.serialize()))
                    .put("key", enc.encodeToString(kemBytes))
                    .put("signature", enc.encodeToString(kemSig)),
            )
    }

    private fun offerSignal(callId: String, nowWall: Long): CallSignalPayload {
        val validSdp =
            "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n" +
                "a=ice-ufrag:vipi42\r\na=ice-pwd:vipiSecretIcePassword123456\r\n" +
                "a=fingerprint:sha-256 " +
                (0 until 32).joinToString(":") { "%02X".format(it) } +
                "\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n"
        return CallSignalPayload(
            callId = callId,
            type = CallSignalType.OFFER,
            sentAtMs = nowWall,
            sdp = validSdp,
        )
    }

    private class FakeSession(override val sessionAccountId: UUID?) : CallSessionHandle {
        override val isSessionClosed: Boolean = false

        override fun createCallSignalingBridge(): CallSignalingBridge = error("unused")
    }

    private class FakeBridge(
        override val accountId: UUID?,
        override val sessionHandle: CallSessionHandle?,
        trustedPeer: UUID? = null,
    ) : CallSignalingBridge {
        override val vault = accountId?.let { acc ->
            TestVaultStore(acc).apply {
                if (trustedPeer != null) {
                    seedRaw("accepted-peer", trustedPeer.toString(), byteArrayOf(1))
                }
            }
        }
        override val blockedPeers: Set<UUID> = emptySet()
        override val peersNeedingRecovery: Set<UUID> = emptySet()
        val sent = mutableListOf<Pair<UUID, CallSignalPayload>>()

        override fun peerDisplayName(peer: UUID): String = "Peer"

        override suspend fun fetchTurnCredentials(): TurnCredentialsResult =
            TurnCredentialsResult(
                listOf(IceServerConfig(listOf("stun:stun.example:3478"))),
                60,
                true,
            )

        override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
            sent += peer to signal
        }

        override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) = Unit
    }

    private class FakeEngine : VoiceCallMediaEngine {
        override var isMicEnabled: Boolean = false
        override val isRemotePlayoutMuted: Boolean = false
        override val isRedEnabled: Boolean = false
        override var isClipsChannelOpen: Boolean = false

        override fun startOutgoingCall(
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) = Unit

        override fun prepareIncomingOffer(
            remoteOfferSdp: String,
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) = Unit

        override fun answerIncomingCall() = Unit

        override fun applyRemoteAnswer(remoteAnswerSdp: String) = Unit

        override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) = Unit

        override fun addRemoteIceCandidate(candidate: IceCandidatePayload) = Unit

        override fun setMicrophoneMuted(muted: Boolean) {
            isMicEnabled = !muted
        }

        override fun setRemotePlayoutMuted(muted: Boolean) = Unit

        override fun setRedEnabled(enabled: Boolean) = Unit

        override fun restartIce() = Unit

        override fun sendHealthPacket(packet: CallHealthPacket): Boolean = true

        override fun sendInstantClip(
            clipId: String,
            bytes: ByteArray,
            durationMs: Int,
            mime: String,
        ): Boolean = false

        override fun pollHealthStats(onStats: (VoiceCallStatsSnapshot) -> Unit) = Unit

        override fun close() = Unit
    }

    private class FakeAudio : CallAudioController {
        override var routeState = CallAudioRouteState()
        override var pcmSnapshot =
            PcmFrameSnapshot(localVad = false, rawAllZero = false, zeroPcmFault = false)

        override fun activateForCall(
            onRouteChanged: (CallAudioRouteState) -> Unit,
            onAudioFocusLost: (Boolean) -> Unit,
            onAudioFocusGained: () -> Unit,
        ) = Unit

        override fun startNetworkMonitor(onNetworkTransition: () -> Unit) = Unit

        override fun setSpeakerEnabled(enabled: Boolean) {
            routeState =
                routeState.copy(
                    activeRoute = if (enabled) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE,
                    speakerEnabled = enabled,
                )
        }

        override fun switchToPhoneMic() = Unit

        override fun selectRoute(route: CallAudioRoute) {
            routeState = routeState.copy(activeRoute = route)
        }

        override fun playEarcon(kind: CallEarconKind, haptic: Boolean) = Unit

        override fun onPreEncoderPcm(
            bytes: ByteArray,
            sampleRateHz: Int,
            channels: Int,
            muted: Boolean,
        ) = Unit

        override fun release() = Unit
    }
}
