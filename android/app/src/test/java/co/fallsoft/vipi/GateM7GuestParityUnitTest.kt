package co.fallsoft.vipi

import co.fallsoft.vipi.app.applyGuestCollisionUseAnotherEmailState
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.GuestOrigin
import co.fallsoft.vipi.auth.GuestSessionRecord
import co.fallsoft.vipi.auth.GuestSessionStore
import co.fallsoft.vipi.auth.IdentityOnboardingPolicy
import co.fallsoft.vipi.auth.effectiveGuestOutboundCount
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.GUEST_PEER_REFRESH_TTL_MS
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.UnknownSenderBackfillRequest
import co.fallsoft.vipi.chat.drainUnknownSenderBatches
import co.fallsoft.vipi.chat.isPeerContactStaleForRefresh
import co.fallsoft.vipi.chat.readSessionSnapshotFromStore
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import java.io.File
import java.nio.file.Files
import java.util.Base64
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.signal.libsignal.metadata.certificate.ServerCertificate
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey

/**
 * Genuine JVM regressions for all three Gate `M7` Android hardware defects:
 * 1. Host -> Guest replies & receipts MUST bypass SealedSender (`cipher_type = 4`), while normal
 *    trusted peers keep SealedSender enabled.
 * 2. `"Use another email"` after a `409` claim collision clears collision + pending AuthKit state
 *    and reopens the native in-app email claim sheet (zero browser/Custom Tab redirect).
 * 3. Guest outbound meter never regresses on stale `/v1/me` and reflects local sends immediately;
 *    cached guest peer contacts refresh on the shorter guest TTL so post-claim `isGuest` flips
 *    clear the Guest badge and re-enable SealedSender.
 */
class GateM7GuestParityUnitTest {
    private fun establishPeer(
        hostVault: TestVaultStore,
        hostCore: MessagingCore,
        peerId: UUID,
        peerCore: MessagingCore,
        nowMs: Long,
    ) {
        val peerPub = peerCore.keys.publication(nowMs, count = 4, forceLastResortPublish = true)
        peerCore.keys.published(1)
        val reqId = UUID.randomUUID()
        val claimResponse =
            JSONObject()
                .put("request_id", reqId.toString())
                .put("user_id", peerId.toString())
                .put("device_id", peerCore.device.id.toString())
                .put("signal_device_id", 1)
                .put("registration_id", peerPub.getInt("registration_id"))
                .put("identity_key", peerPub.getString("identity_key"))
                .put("signed", peerPub.getJSONObject("signed"))
                .put("one_time", peerPub.getJSONArray("one_time").getJSONObject(0))
        hostVault.transaction {
            hostVault.put(
                "pending-claim",
                peerId.toString(),
                reqId.toString().toByteArray(Charsets.UTF_8),
            )
        }
        hostCore.keys.establish(peerId, reqId, claimResponse)
    }

    private fun realTempRecords(dir: File): PrivateRecords {
        val keys = ConcurrentHashMap<String, SecretKey>()
        val keyProvider =
            object : PrivateRecordKeyProvider {
                override fun getKey(alias: String): SecretKey? = keys[alias]

                override fun generateKey(alias: String): SecretKey =
                    keys.computeIfAbsent(alias) {
                        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
                    }

                override fun deleteKey(alias: String) {
                    keys.remove(alias)
                }
            }
        val storage =
            object : PrivateRecordStorage {
                override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

                override fun writeAtomic(
                    baseFile: File,
                    bytes: ByteArray,
                    syncDirectory: () -> Unit,
                ) {
                    baseFile.parentFile?.mkdirs()
                    val temp = File(baseFile.parentFile, "${baseFile.name}.tmp")
                    temp.writeBytes(bytes)
                    check(temp.renameTo(baseFile))
                    syncDirectory()
                }

                override fun syncDirectory(directory: File) = Unit
            }
        return PrivateRecords(
            directory = File(dir, "private-records"),
            keyProvider = keyProvider,
            storage = storage,
        )
    }

    @Test
    fun hostSkipsSealedSenderForGuestPeersAndKeepsSealedSenderForTrustedPeers() {
        val nowMs = 1_798_437_600_000L
        val expiresMs = nowMs + 86_400_000L
        val trustRoot = ECKeyPair.generate()
        val serverPair = ECKeyPair.generate()
        val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)

        val hostId = UUID.randomUUID()
        val trustedPeerId = UUID.randomUUID()
        val guestPeerId = UUID.randomUUID()
        val bypassPeerId = UUID.randomUUID()

        val hostVault = TestVaultStore(hostId)
        val trustedVault = TestVaultStore(trustedPeerId)
        val guestVault = TestVaultStore(guestPeerId)
        val bypassVault = TestVaultStore(bypassPeerId)

        val hostCore = MessagingCore(hostVault, trustRoots = listOf(trustRoot.publicKey))
        val trustedCore = MessagingCore(trustedVault, trustRoots = listOf(trustRoot.publicKey))
        val guestCore = MessagingCore(guestVault, trustRoots = listOf(trustRoot.publicKey))
        val bypassCore = MessagingCore(bypassVault, trustRoots = listOf(trustRoot.publicKey))

        val hostPub = hostCore.keys.publication(nowMs, count = 4, forceLastResortPublish = true)
        val hostIdentityPub =
            ECPublicKey(Base64.getDecoder().decode(hostPub.getString("identity_key")))
        val hostCert =
            serverCert.issue(
                serverPair.privateKey,
                hostId.toString(),
                Optional.empty(),
                1,
                hostIdentityPub,
                expiresMs,
            )
        hostCore.keys.saveSenderCertificate(
            bytes = hostCert.serialized,
            expiresMs = expiresMs,
            serverNowMs = nowMs,
            fetchedAtWallMs = nowMs,
        )

        establishPeer(hostVault, hostCore, trustedPeerId, trustedCore, nowMs)
        establishPeer(hostVault, hostCore, guestPeerId, guestCore, nowMs)
        establishPeer(hostVault, hostCore, bypassPeerId, bypassCore, nowMs)

        val guestProfile = ChatProfile(guestPeerId, "g_123456", "Guest Friend", isGuest = true)
        val trustedProfile =
            ChatProfile(trustedPeerId, "trusted_pal", "Trusted Pal", isGuest = false)
        hostVault.transaction {
            hostVault.put(
                "contact",
                guestPeerId.toString(),
                guestProfile.json().toString().toByteArray(Charsets.UTF_8),
            )
            hostVault.put(
                "contact",
                trustedPeerId.toString(),
                trustedProfile.json().toString().toByteArray(Charsets.UTF_8),
            )
        }

        // 1. Trusted peer keeps SealedSender (cipher_type = 4) and decrypts cleanly.
        val toTrusted =
            hostCore.queue(
                id = UUID.randomUUID(),
                peer = trustedPeerId,
                text = "Hello trusted",
                createdAt = nowMs,
                now = nowMs,
                certNow = nowMs,
            )
        assertEquals(4, toTrusted.envelope.type)
        val trustedIncoming =
            trustedCore.receiveIncoming(
                JSONObject(toTrusted.sendJSON().toString()),
                trustedPeerId,
                nowMs,
                nowMs,
            )
        assertEquals("Hello trusted", trustedIncoming.chat?.text)

        // 2. Guest peer MUST bypass SealedSender (cipher_type = 3) and decrypt cleanly.
        val toGuest =
            hostCore.queue(
                id = UUID.randomUUID(),
                peer = guestPeerId,
                text = "Welcome guest",
                createdAt = nowMs,
                now = nowMs,
                certNow = nowMs,
            )
        assertEquals(3, toGuest.envelope.type)
        val guestWire =
            JSONObject(toGuest.sendJSON().toString())
                .put("sender_id", hostId.toString())
                .put("sender_device_id", hostCore.device.id.toString())
        val guestIncoming = guestCore.receiveIncoming(guestWire, guestPeerId, nowMs, nowMs)
        assertEquals("Welcome guest", guestIncoming.chat?.text)

        // 3. Explicit bypassSealedSender=true skips SealedSender even without contact metadata.
        val toBypass =
            hostCore.queueWithOptions(
                id = UUID.randomUUID(),
                peer = bypassPeerId,
                text = "Explicit bypass",
                createdAt = nowMs,
                now = nowMs,
                options =
                    co.fallsoft.vipi.crypto.DirectQueueOptions(
                        certNow = nowMs,
                        bypassSealedSender = true,
                    ),
            )
        assertEquals(3, toBypass.envelope.type)

        // 4. Sealed receipts are blocked for guest peers and enabled for trusted peers.
        hostVault.transaction {
            assertNull(
                hostCore.queueSealedReceiptInTransaction(
                    ids = listOf(UUID.randomUUID()),
                    kind = "delivery",
                    peer = guestPeerId,
                    now = nowMs,
                    certNow = nowMs,
                )
            )
            val trustedReceipt =
                hostCore.queueSealedReceiptInTransaction(
                    ids = listOf(UUID.randomUUID()),
                    kind = "delivery",
                    peer = trustedPeerId,
                    now = nowMs,
                    certNow = nowMs,
                )
            assertNotNull(trustedReceipt)
            assertEquals(4, trustedReceipt?.routed?.envelope?.type)
        }

        // 5. Receiving a sealed packet from a guest peer never enqueues a sealed delivery receipt.
        val guestPub = guestCore.keys.publication(nowMs, count = 4, forceLastResortPublish = true)
        val guestIdentityPub =
            ECPublicKey(Base64.getDecoder().decode(guestPub.getString("identity_key")))
        val guestCert =
            serverCert.issue(
                serverPair.privateKey,
                guestPeerId.toString(),
                Optional.empty(),
                1,
                guestIdentityPub,
                expiresMs,
            )
        guestCore.keys.saveSenderCertificate(
            bytes = guestCert.serialized,
            expiresMs = expiresMs,
            serverNowMs = nowMs,
            fetchedAtWallMs = nowMs,
        )
        val fromGuestSealed =
            guestCore.queue(
                id = UUID.randomUUID(),
                peer = hostId,
                text = "Guest ping",
                createdAt = nowMs,
                now = nowMs,
                certNow = nowMs,
            )
        assertEquals(4, fromGuestSealed.envelope.type)
        hostCore.receiveIncoming(
            JSONObject(fromGuestSealed.sendJSON().toString()),
            hostId,
            nowMs,
            nowMs,
        )
        assertTrue(hostCore.journal.pendingSealedDeliveryReceipts()[guestPeerId].isNullOrEmpty())

        // 6. Once the guest claims a full account and contact refreshes to isGuest=false,
        //    SealedSender (cipher_type = 4) resumes automatically.
        val claimedProfile =
            ChatProfile(guestPeerId, "claimed_friend", "Claimed Friend", isGuest = false)
        hostVault.transaction {
            hostVault.put(
                "contact",
                guestPeerId.toString(),
                claimedProfile.json().toString().toByteArray(Charsets.UTF_8),
            )
        }
        val toClaimedPeer =
            hostCore.queue(
                id = UUID.randomUUID(),
                peer = guestPeerId,
                text = "After claim",
                createdAt = nowMs + 1_000L,
                now = nowMs + 1_000L,
                certNow = nowMs + 1_000L,
            )
        assertEquals(4, toClaimedPeer.envelope.type)
    }

    @Test
    fun guestCollisionUseAnotherEmailClearsPendingAuthAndOpensNativeEmailSheet() {
        val dir = Files.createTempDirectory("vipi-m7-collision-${UUID.randomUUID()}").toFile()
        try {
            val records = realTempRecords(dir)
            val device = GuestSessionStore.generateDeviceCredential()
            val guestUid = UUID.randomUUID()
            val guest =
                GuestSessionRecord(
                    userId = guestUid,
                    subject = "${co.fallsoft.vipi.auth.GuestProtocol.SUBJECT_PREFIX}$guestUid",
                    username = "g_100001",
                    displayName = "Guest One",
                    origin = GuestOrigin.ORGANIC,
                    allowedPeerId = UUID.randomUUID(),
                    allowedPeerUsername = "developer",
                    allowedPeerDisplayName = "Developer",
                    deviceId = device.id,
                    deviceSecret = device.secret,
                    outboundCount = 0,
                    outboundCap = 4,
                    expiresAtIso = "2026-12-30T00:00:00+00:00",
                    accessToken = "guest-tok",
                    accessExpiresAtIso = "2026-12-30T00:00:00+00:00",
                )
            val auth =
                Authentication(
                    appContextOrNull = null,
                    records = records,
                    ioDispatcher = Dispatchers.IO,
                )
            auth.activateGuestSession(guest)
            records.write(
                "pending-sign-in",
                JSONObject().put("state", "stale-state").put("guestClaim", true),
            )
            auth.error = "Account already exists"
            auth.suggestedDisplayName = "Existing User"
            val browserLaunched = AtomicBoolean(false)
            auth.qualificationSignInLaunch = { browserLaunched.set(true) }

            var collisionCleared = false
            var openedNativeEmailSheet = false
            applyGuestCollisionUseAnotherEmailState(
                authentication = auth,
                clearCollision = { collisionCleared = true },
                openNativeEmailClaimSheet = { openedNativeEmailSheet = true },
            )

            assertTrue(collisionCleared)
            assertTrue(openedNativeEmailSheet)
            assertFalse("Must NOT redirect to AuthKit browser", browserLaunched.get())
            assertNull(records.read("pending-sign-in"))
            assertNull(auth.error)
            assertNull(auth.suggestedDisplayName)
            assertTrue(auth.isGuest)
            assertEquals(guest.subject, auth.userID)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun guestQuotaNeverRegressesAndGuestPeerContactRefreshesOnShortTtl() = runBlocking {
        val dir = Files.createTempDirectory("vipi-m7-quota-${UUID.randomUUID()}").toFile()
        try {
            val records = realTempRecords(dir)
            val device = GuestSessionStore.generateDeviceCredential()
            val guestUid = UUID.randomUUID()
            val guest =
                GuestSessionRecord(
                    userId = guestUid,
                    subject = "${co.fallsoft.vipi.auth.GuestProtocol.SUBJECT_PREFIX}$guestUid",
                    username = "g_100002",
                    displayName = "Guest Two",
                    origin = GuestOrigin.INVITE,
                    allowedPeerId = UUID.randomUUID(),
                    allowedPeerUsername = "host_friend",
                    allowedPeerDisplayName = "Host Friend",
                    deviceId = device.id,
                    deviceSecret = device.secret,
                    outboundCount = 1,
                    outboundCap = 4,
                    expiresAtIso = "2026-12-30T00:00:00+00:00",
                    accessToken = "guest-tok",
                    accessExpiresAtIso = "2026-12-30T00:00:00+00:00",
                )
            GuestSessionStore.save(records, guest)

            // Stale /v1/me returning 0 must NOT regress outboundCount from 1 back to 0.
            val staleMe =
                JSONObject()
                    .put("is_guest", true)
                    .put("guest_outbound_count", 0)
                    .put("guest_outbound_cap", 4)
            val afterStale = GuestSessionStore.applyMeFields(records, guest.subject, staleMe)
            assertEquals(1, afterStale?.outboundCount)

            // Newer /v1/me returning 2 advances cleanly.
            val newerMe =
                JSONObject()
                    .put("is_guest", true)
                    .put("guest_outbound_count", 2)
                    .put("guest_outbound_cap", 4)
            val afterNewer = GuestSessionStore.applyMeFields(records, guest.subject, newerMe)
            assertEquals(2, afterNewer?.outboundCount)

            // Floor 0 and DM composer both compute effective meter count identically.
            assertEquals(
                1,
                effectiveGuestOutboundCount(
                    serverCount = 0,
                    localNonFailedOutgoingCount = 1,
                    cap = 4,
                ),
            )
            assertEquals(
                4,
                effectiveGuestOutboundCount(
                    serverCount = 5,
                    localNonFailedOutgoingCount = 2,
                    cap = 4,
                ),
            )

            // Guest peer uses 60s TTL; normal peer keeps 24h TTL.
            val peerId = UUID.randomUUID()
            val nowMs = 1_798_437_600_000L
            val guestContact = ChatProfile(peerId, "g_peer1", "Guest Peer", isGuest = true)
            val fullContact = ChatProfile(peerId, "full_peer1", "Full Peer", isGuest = false)
            assertFalse(
                isPeerContactStaleForRefresh(
                    guestContact,
                    nowMs - GUEST_PEER_REFRESH_TTL_MS + 1L,
                    nowMs,
                )
            )
            assertTrue(
                isPeerContactStaleForRefresh(guestContact, nowMs - GUEST_PEER_REFRESH_TTL_MS, nowMs)
            )
            assertFalse(
                isPeerContactStaleForRefresh(fullContact, nowMs - GUEST_PEER_REFRESH_TTL_MS, nowMs)
            )
            assertTrue(
                isPeerContactStaleForRefresh(
                    fullContact,
                    nowMs - IdentityOnboardingPolicy.PEER_CONTACT_STALE_TTL_MS,
                    nowMs,
                )
            )

            // Incoming message from cached guest peer refreshes isGuest: true -> false even when
            // includeBackfill = false.
            var contacts = mapOf(peerId to guestContact)
            val fetchedAt = mutableMapOf(peerId to (nowMs - GUEST_PEER_REFRESH_TTL_MS))
            val lookupAfter = mutableMapOf<UUID, Long>()
            val fetchCount = AtomicInteger(0)
            drainUnknownSenderBatches(
                request =
                    UnknownSenderBackfillRequest(
                        directInboxSenders = setOf(peerId),
                        threadPeers = emptyList(),
                        knownGroupPeers = emptyList(),
                        ownAccountId = UUID.randomUUID(),
                        blockedPeers = emptySet(),
                        includeBackfill = false,
                    ),
                contactsProvider = { contacts },
                lookupAfterMs = lookupAfter,
                nowMsProvider = { 10_000L },
                shouldAbort = { false },
                fetchProfile = { id ->
                    fetchCount.incrementAndGet()
                    assertEquals(peerId, id)
                    fullContact
                },
                saveContact = { id, profile ->
                    contacts = contacts + (id to profile)
                    fetchedAt[id] = nowMs
                },
                contactFetchedAtProvider = { fetchedAt },
                wallClockNowMsProvider = { nowMs },
            )
            assertEquals(1, fetchCount.get())
            assertFalse(contacts[peerId]?.isGuest ?: true)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun readSessionSnapshotForGuestWithThreadsNeverNestsVaultTransactionsAndCountsOutgoing() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val nowMs = 1_798_437_600_000L
        val vault = TestVaultStore(account)
        val journal = MessageJournal(vault)
        val history = ConversationHistory(vault)

        val incomingId = UUID.randomUUID()
        val incomingEnv = ChatEnvelope(incomingId, peer, account, nowMs, 3, ByteArray(48) { 1 })
        journal.receive(
            incomingEnv,
            nowMs,
            serverAcceptedAtMs = nowMs,
            validateRoute = {},
        ) { _, _ ->
            JSONObject()
                .put("version", 1)
                .put("id", incomingId.toString())
                .put("sender", peer.toString())
                .put("recipient", account.toString())
                .put("createdAt", nowMs)
                .put("text", "Hello from host")
                .toString()
                .toByteArray(Charsets.UTF_8)
        }

        val acceptedOutId = UUID.randomUUID()
        journal.queue(
            id = acceptedOutId,
            recipient = peer,
            text = "Guest ping 1",
            createdAt = nowMs + 1_000L,
            now = nowMs + 1_000L,
        ) { _ ->
            3 to ByteArray(48) { 2 }
        }
        journal.applyStatus(acceptedOutId, "accepted", serverAcceptedAtMs = nowMs + 1_500L)

        val failedOutId = UUID.randomUUID()
        journal.queue(
            id = failedOutId,
            recipient = peer,
            text = "Guest failed ping",
            createdAt = nowMs + 2_000L,
            now = nowMs + 2_000L,
        ) { _ ->
            3 to ByteArray(48) { 3 }
        }
        journal.applyStatus(failedOutId, "failed")

        val guestSnapshot =
            readSessionSnapshotFromStore(
                history = history,
                store = vault,
                blocked = emptySet(),
                isGuest = true,
            )
        assertEquals(1, guestSnapshot.threads.size)
        assertEquals(1, guestSnapshot.localGuestOutgoingCount)
        assertTrue(peer in guestSnapshot.acceptedPeers)

        val fullAccountSnapshot =
            readSessionSnapshotFromStore(
                history = history,
                store = vault,
                blocked = emptySet(),
                isGuest = false,
            )
        assertEquals(0, fullAccountSnapshot.localGuestOutgoingCount)
    }
}
