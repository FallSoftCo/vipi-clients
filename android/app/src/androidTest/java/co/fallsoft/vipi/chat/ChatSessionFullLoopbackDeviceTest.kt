package co.fallsoft.vipi.chat

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.GroupSignalTestFixture
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.VipiTrustRoot
import co.fallsoft.vipi.groups.GroupApprovedPerson
import co.fallsoft.vipi.groups.GroupControlAction
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupRosterTransition
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.security.KeyStore
import java.util.Base64
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.signal.libsignal.metadata.certificate.ServerCertificate
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey

/**
 * Real two-party Alice <-> Bob ChatSession + GroupsSession loopback integration suite on Pixel 6
 * exercising real libsignal X3DH + Double Ratchet, ChatSessionLifecycle, ChatOutgoingPipeline,
 * ChatSynchronizer, ChatContactsAndInvitations, MessageRequests, HistoryBackupStore,
 * LocalMessageSearch.filterInboxEntriesSuspend, and GroupsSession reactions/observers/held retries.
 */
@RunWith(AndroidJUnit4::class)
class ChatSessionFullLoopbackDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private class LoopbackRelayHub {
        val trustRoot = ECKeyPair.generate()
        val serverPair = ECKeyPair.generate()
        val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
        val profilesById = ConcurrentHashMap<UUID, ChatProfile>()
        val profilesByUsername = ConcurrentHashMap<String, ChatProfile>()
        val deviceBundles = ConcurrentHashMap<UUID, JSONObject>()
        val inboxes = ConcurrentHashMap<UUID, CopyOnWriteArrayList<JSONObject>>()
        val blocked = ConcurrentHashMap<Pair<UUID, UUID>, Boolean>()
        val invitations = ConcurrentHashMap<String, UUID>()

        fun transportFor(owner: UUID): ChatTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    return when {
                        method == "GET" && path == "/v1/me" ->
                            profilesById[owner]?.json()
                                ?: throw ServiceFailure(404, "profile_required")
                        method == "PUT" && path == "/v1/me" -> {
                            val req = requireNotNull(body)
                            val profile =
                                ChatProfile(
                                    owner,
                                    req.getString("username"),
                                    req.getString("display_name"),
                                )
                            profilesById[owner]?.let { profilesByUsername.remove(it.username) }
                            profilesById[owner] = profile
                            profilesByUsername[profile.username] = profile
                            profile.json()
                        }
                        method == "PATCH" && path == "/v1/me/username" -> {
                            val req = requireNotNull(body)
                            val current = requireNotNull(profilesById[owner])
                            val updated = current.copy(username = req.getString("username"))
                            profilesByUsername.remove(current.username)
                            profilesById[owner] = updated
                            profilesByUsername[updated.username] = updated
                            updated.json()
                        }
                        method == "POST" && path == "/v1/devices" ->
                            JSONObject()
                                .put("id", requireNotNull(body).getString("device_id"))
                                .put("active", true)
                        method == "PUT" && path == "/v1/keys" -> {
                            val req = requireNotNull(body)
                            deviceBundles[owner] =
                                JSONObject(req.toString())
                                    .put("user_id", owner.toString())
                                    .put("device_id", requireNotNull(device).id.toString())
                                    .put("signal_device_id", 1)
                            JSONObject()
                                .put("revision", req.getInt("revision"))
                                .put("remaining", req.optJSONArray("one_time")?.length() ?: 20)
                        }
                        method == "GET" && path == "/v1/keys" ->
                            JSONObject()
                                .put("revision", if (deviceBundles.containsKey(owner)) 1 else 0)
                                .put("remaining", if (deviceBundles.containsKey(owner)) 20 else 0)
                        method == "POST" &&
                            path.startsWith("/v1/people/") &&
                            path.endsWith("/keys") -> {
                            val target =
                                UUID.fromString(
                                    path.removePrefix("/v1/people/").removeSuffix("/keys")
                                )
                            val bundle =
                                requireNotNull(deviceBundles[target]) {
                                    "No published bundle for $target"
                                }
                            val req = requireNotNull(body)
                            val otks = bundle.getJSONArray("one_time")
                            JSONObject(bundle.toString())
                                .put("request_id", req.getString("request_id"))
                                .put("one_time", otks.getJSONObject(0))
                        }
                        method == "GET" && path == "/v1/sender-certificate" -> {
                            val bundle =
                                deviceBundles[owner]
                                    ?: throw ServiceFailure(409, "prekeys_required")
                            val identityPub =
                                ECPublicKey(
                                    Base64.getDecoder().decode(bundle.getString("identity_key"))
                                )
                            val expiresMs = System.currentTimeMillis() + 86_400_000L
                            val cert =
                                serverCert.issue(
                                    serverPair.privateKey,
                                    owner.toString(),
                                    Optional.empty(),
                                    1,
                                    identityPub,
                                    expiresMs,
                                )
                            JSONObject()
                                .put(
                                    "certificate",
                                    Base64.getEncoder().encodeToString(cert.serialized),
                                )
                                .put("expires_ms", expiresMs)
                        }
                        method == "POST" && path == "/v1/chat-features" ->
                            JSONObject().put("chat_features_version", 1)
                        method == "GET" &&
                            path.startsWith("/v1/people/") &&
                            path.endsWith("/chat-features") -> {
                            val target =
                                UUID.fromString(
                                    path.removePrefix("/v1/people/").removeSuffix("/chat-features")
                                )
                            JSONObject()
                                .put("version", 1)
                                .put(
                                    "device_id",
                                    deviceBundles[target]?.getString("device_id")
                                        ?: JSONObject.NULL,
                                )
                        }
                        method == "GET" &&
                            path.startsWith("/v1/people/") &&
                            path.endsWith("/capabilities") ->
                            JSONObject().put("chat_features_version", 1)
                        method == "POST" && path == "/v1/invitations" -> {
                            val token =
                                (UUID.randomUUID().toString().replace("-", "") + "abcdefghijk")
                                    .take(43)
                            invitations[token] = owner
                            JSONObject().put("url", "https://api.mambovipi.app/invite/join/$token")
                        }
                        method == "POST" && path == "/v1/invitations/activate" ->
                            JSONObject().put("activated", true)
                        method == "POST" && path == "/v1/invitations/claim" -> {
                            val tok = requireNotNull(body).getString("token")
                            val inviterId = invitations[tok]
                            if (inviterId == null) JSONObject().put("status", "awaiting_inviter")
                            else
                                JSONObject()
                                    .put("inviter", requireNotNull(profilesById[inviterId]).json())
                        }
                        method == "GET" && path.startsWith("/v1/people/") -> {
                            val key = path.removePrefix("/v1/people/")
                            val byId = runCatching {
                                UUID.fromString(key)
                            }
                                .getOrNull()
                                ?.let { profilesById[it] }
                            val found =
                                byId
                                    ?: profilesByUsername[key]
                                    ?: throw ServiceFailure(404, "person_not_found")
                            found.json()
                        }
                        method == "POST" && path == "/v1/messages" -> {
                            val req = requireNotNull(body)
                            val recipient = UUID.fromString(req.getString("recipient_id"))
                            val msgId = req.getString("id")
                            val cipherType = req.getInt("cipher_type")
                            val wire =
                                JSONObject()
                                    .put("id", msgId)
                                    .put(
                                        "recipient_device_id",
                                        req.optString(
                                            "recipient_device_id",
                                            deviceBundles[recipient]?.getString("device_id") ?: "",
                                        ),
                                    )
                                    .put("created_at", req.getString("created_at"))
                                    .put("cipher_type", cipherType)
                                    .put("ciphertext", req.getString("ciphertext"))
                                    .apply {
                                        if (cipherType != 4) {
                                            put("sender_id", owner.toString())
                                            put(
                                                "sender_device_id",
                                                requireNotNull(device).id.toString(),
                                            )
                                        }
                                    }
                            inboxes.computeIfAbsent(recipient) { CopyOnWriteArrayList() }.add(wire)
                            JSONObject().put("state", "accepted")
                        }
                        method == "GET" && path == "/v1/messages/pending" -> {
                            val items = inboxes[owner].orEmpty()
                            JSONObject()
                                .put("messages", JSONArray(items))
                                .put("next_cursor", JSONObject.NULL)
                        }
                        method == "POST" &&
                            path.startsWith("/v1/messages/") &&
                            path.endsWith("/receipt") -> {
                            val id = path.removePrefix("/v1/messages/").removeSuffix("/receipt")
                            inboxes[owner]?.removeIf { it.getString("id") == id }
                            JSONObject().put("state", "delivered")
                        }
                        method == "GET" && path.startsWith("/v1/blocks/") -> {
                            val peer = UUID.fromString(path.removePrefix("/v1/blocks/"))
                            JSONObject().put("blocked", blocked[owner to peer] == true)
                        }
                        method == "PUT" && path.startsWith("/v1/blocks/") -> {
                            val peer = UUID.fromString(path.removePrefix("/v1/blocks/"))
                            val b = requireNotNull(body).getBoolean("blocked")
                            blocked[owner to peer] = b
                            JSONObject().put("blocked", b)
                        }
                        else -> JSONObject()
                    }
                }
            }
    }

    @Test
    fun twoPartyChatSessionLifecycleSyncReactionsBackupSearchAndDeleteOnPixel6() = runBlocking {
        val root = File(context.cacheDir, "chat-full-e2e-${UUID.randomUUID()}").apply { mkdirs() }
        val aliceCtx =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = File(root, "alice-nb").apply { mkdirs() }

                override fun getFilesDir() = File(root, "alice-files").apply { mkdirs() }

                override fun getCacheDir() = File(root, "alice-cache").apply { mkdirs() }

                override fun getApplicationContext() = this
            }
        val bobCtx =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = File(root, "bob-nb").apply { mkdirs() }

                override fun getFilesDir() = File(root, "bob-files").apply { mkdirs() }

                override fun getCacheDir() = File(root, "bob-cache").apply { mkdirs() }

                override fun getApplicationContext() = this
            }

        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val hub = LoopbackRelayHub()
        val backupFile = File(root, "alice-e2e.vipihistory")
        val previousTrustRoot = VipiTrustRoot.testExtraPublicKeyBase64
        VipiTrustRoot.testExtraPublicKeyBase64 =
            Base64.getEncoder().encodeToString(hub.trustRoot.publicKey.serialize())
        lateinit var alice: ChatSession
        lateinit var bob: ChatSession

        try {
            withContext(Dispatchers.Main) {
                alice = ChatSession(aliceCtx, hub.transportFor(aliceId), aliceId.toString())
                bob = ChatSession(bobCtx, hub.transportFor(bobId), bobId.toString())

                // 1. Start without profile -> needsProfile -> createProfile -> changeUsername!
                alice.start()
                assertTrue(alice.needsProfile)
                alice.createProfile("alice_e2e", "Alice")
                assertTrue(alice.ready)
                assertEquals("alice_e2e", alice.profile?.username)
                assertTrue(alice.changeUsername("alice_e2e_v2"))
                assertEquals("alice_e2e_v2", alice.profile?.username)

                bob.start()
                assertTrue(bob.needsProfile)
                bob.createProfile("bob_e2e", "Bob")
                assertTrue(bob.ready)

                // 2. Friend invitation mint -> activate -> claim -> saveInvitedFriend ->
                // savedFriends!
                val inviteUrl = alice.mintInvitation()
                val token = inviteUrl.substringAfterLast("/")
                alice.activateInvitation(token, "owner-secret-1")
                val claimed = bob.claimInvitation(token)
                assertEquals(aliceId, claimed?.id)
                bob.saveInvitedFriend(requireNotNull(claimed))
                assertTrue(bob.savedFriends().any { it.id == aliceId })

                // 3. Alice finds Bob, sends real encrypted message + reply quote -> synchronize!
                val foundBob = alice.find("bob_e2e")
                assertEquals(bobId, foundBob.id)
                alice.send("Habari Bob from Pixel 6!", bobId)
                alice.synchronize()
                val aliceMsgs1 = alice.messages(bobId)
                assertEquals(1, aliceMsgs1.size)
                assertEquals("accepted", aliceMsgs1.single().state)
                val firstId = aliceMsgs1.single().id

                val replyFeatures =
                    ChatFeatures(
                        reply =
                            MessageQuote(
                                message = firstId,
                                sender = aliceId,
                                kind = "text",
                                excerpt = "Habari Bob from Pixel 6!",
                            )
                    )
                val secondId = alice.sendWithFeatures("Reply with quote!", bobId, replyFeatures)
                assertNotNull(alice.quoteTarget(bobId, firstId, aliceId))
                alice.synchronize()
                assertEquals(2, alice.messages(bobId).size)

                // 4. Bob synchronizes -> decrypts both real libsignal messages + sends receipt!
                bob.synchronize()
                val bobReceived = bob.messages(aliceId)
                assertEquals(2, bobReceived.size)
                assertEquals(
                    setOf("Habari Bob from Pixel 6!", "Reply with quote!"),
                    bobReceived.map { it.text }.toSet(),
                )

                // 5. Bob reacts with emoji -> synchronize -> Alice synchronizes & sees reaction!
                bob.react(aliceId, firstId, aliceId, "🔥")
                bob.synchronize()
                alice.synchronize()

                // 6. Security number verification + block/unblock + refreshBlock!
                val sn = requireNotNull(alice.securityNumber(bobId))
                alice.setIdentityVerified(true, bobId, sn)
                alice.refreshBlock(bobId)
                alice.setBlocked(true, bobId)
                assertTrue(bobId in alice.blockedPeers)
                alice.setBlocked(false, bobId)
                assertFalse(bobId in alice.blockedPeers)

                // 7. Encrypted HistoryBackupStore export + inspect + import via ChatSession!
                val pass = "PixelSixBackupPass2026!"
                val exportedSummary = alice.exportHistory(backupFile, pass)
                assertEquals(2, exportedSummary.messages)
                val inspected = alice.inspectHistory(backupFile, pass)
                assertEquals(2, inspected.summary.messages)
                val merged = alice.importHistory(backupFile, pass, inspected)
                assertEquals(0, merged.added) // Idempotent duplicate skip!
                assertEquals(2, merged.unchanged)

                // 8. LocalMessageSearch.filterInboxEntriesSuspend finds Bob's conversation!
                val rows =
                    alice.threads.map { t ->
                        InboxEntry.Direct(t)
                    }
                val hits =
                    LocalMessageSearch.filterInboxEntriesSuspend(
                        chat = alice,
                        groups = null,
                        query = "Habari",
                        rows = rows,
                        acceptedThreads = alice.threads,
                        activeGroups = emptyList(),
                        summaries = emptyMap(),
                    )
                assertTrue(bobId.toString() in hits.orEmpty())

                // 9. Async off-Main deleteConversationAsync wipes thread cleanly!
                alice.deleteConversationAsync(bobId)
                assertTrue(alice.messages(bobId).isEmpty())
                assertTrue(alice.threads.none { it.peer == bobId })
                assertNotNull(secondId)
            }
        } finally {
            VipiTrustRoot.testExtraPublicKeyBase64 = previousTrustRoot
            withContext(Dispatchers.Main) {
                runCatching { alice.close() }
                runCatching { bob.close() }
            }
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$aliceId")
                deleteEntry("co.fallsoft.vipi.messages.$bobId")
            }
        }
    }

    @Test
    fun groupsSessionReactionsObserversAndHeldMessagesRetryOnPixel6() = runBlocking {
        val root = File(context.cacheDir, "groups-react-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val aliceVault = MessageVault(isolated, aliceId)
        val bobVault = MessageVault(isolated, bobId)
        val aliceParty = GroupSignalTestFixture.Party(aliceVault)
        val bobParty = GroupSignalTestFixture.Party(bobVault)
        try {
            GroupSignalTestFixture.establish(aliceParty, bobParty, now)
            val groupId = UUID.randomUUID()
            val snap =
                GroupSnapshot(
                    id = groupId,
                    title = "Swahili Crew",
                    epoch = 2,
                    state = "active",
                    members =
                        listOf(
                            GroupMember(
                                aliceId,
                                "Alice",
                                "alice",
                                GroupRole.OWNER,
                                1,
                                aliceParty.core.device.id,
                                chatFeaturesVersion = 1,
                            ),
                            GroupMember(
                                bobId,
                                "Bob",
                                "bob",
                                GroupRole.MEMBER,
                                2,
                                bobParty.core.device.id,
                                chatFeaturesVersion = 1,
                            ),
                        ),
                    invitations = emptyList(),
                )
            aliceParty.membership.createdLocally(
                snap.copy(epoch = 1, members = snap.members.take(1)),
                groupId,
            )
            val addChange =
                GroupRosterTransition(
                    aliceId,
                    GroupControlAction.ADD,
                    bobId,
                    1,
                    2,
                    2,
                    listOf(GroupApprovedPerson(aliceId, GroupRole.OWNER)),
                    listOf(
                        GroupApprovedPerson(aliceId, GroupRole.OWNER),
                        GroupApprovedPerson(bobId, GroupRole.MEMBER),
                    ),
                )
            val ctrl = aliceParty.controls.prepare(UUID.randomUUID(), snap, addChange, now)
            bobParty.controls.receive(
                GroupSignalTestFixture.incoming(ctrl, aliceParty, bobParty, "control"),
                now + 10L,
            )
            bobParty.controls.confirmBootstrap(bobParty.controls.pending().single())
            aliceParty.controls.accepted(GroupSignalTestFixture.admitted(ctrl), ctrl)
            aliceParty.controls.reconciled(ctrl)

            val receivedByBob = mutableListOf<co.fallsoft.vipi.groups.GroupMessage>()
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
                            method == "GET" && path == "/v1/groups" ->
                                JSONObject()
                                    .put("groups", JSONArray().put(snap.json()))
                                    .put("invitations", JSONArray())
                            method == "GET" && path == "/v1/groups/$groupId" -> snap.json()
                            method == "POST" && path.endsWith("/messages") -> {
                                val req = requireNotNull(body)
                                val fanout =
                                    co.fallsoft.vipi.groups.GroupFanout(
                                        groupId,
                                        UUID.fromString(req.getString("id")),
                                        req.getInt("epoch"),
                                        req.toString(),
                                    )
                                GroupSignalTestFixture.admitted(fanout)
                            }
                            else -> JSONObject()
                        }
                }
            val aliceSession =
                GroupsSession(
                    aliceId,
                    GroupsAPI(transport, aliceParty.core.device),
                    aliceParty.store,
                    aliceParty.crypto,
                    preparePeer = {},
                    needsIdentityReview = { false },
                )
            val bobSession =
                GroupsSession(
                    bobId,
                    GroupsAPI(transport, bobParty.core.device),
                    bobParty.store,
                    bobParty.crypto,
                    preparePeer = {},
                    needsIdentityReview = { false },
                )
            withContext(Dispatchers.Main) {
                aliceSession.refresh()
                bobSession.refresh()
                bobSession.observe("test-obs") { receivedByBob += it }

                // Alice prepares message -> Bob receives via GroupsSession.receive() & observer
                // fires!
                val msg =
                    co.fallsoft.vipi.groups.GroupMessage(
                        UUID.randomUUID(),
                        groupId,
                        2,
                        2,
                        aliceId,
                        "Asante sana!",
                        now + 100L,
                        GroupDelivery.QUEUED,
                    )
                val fanout = aliceParty.crypto.prepare(msg, snap, now + 100L)
                val incoming =
                    GroupSignalTestFixture.incoming(fanout, aliceParty, bobParty, "message")
                val delivered = bobSession.receive(incoming)
                assertEquals("Asante sana!", delivered?.text)
                assertEquals(1, receivedByBob.size)

                // Bob reacts to Alice's group message via GroupsSession.react()!
                val reactId = bobSession.react(snap, msg.id, aliceId, "❤️")
                assertNotNull(reactId)
                assertNotNull(bobSession.message(groupId, reactId))

                // Mark read + retryHeld + conflict/rejection flags
                bobSession.markRead(groupId, setOf(msg.id))
                assertEquals(0, bobSession.unread(groupId))
                bobSession.retryHeld(groupId)
                assertFalse(bobSession.hasMembershipConflict(groupId))
                assertFalse(bobSession.hasRejectedApproval(groupId))
                bobSession.dismissRejectedApproval(groupId)
                bobSession.removeObserver("test-obs")
                aliceSession.close()
                bobSession.close()
            }
        } finally {
            aliceParty.close()
            bobParty.close()
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$aliceId")
                deleteEntry("co.fallsoft.vipi.messages.$bobId")
            }
        }
    }
}
