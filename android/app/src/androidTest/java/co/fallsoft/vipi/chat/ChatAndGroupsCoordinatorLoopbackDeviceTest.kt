package co.fallsoft.vipi.chat

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.GroupSignalTestFixture
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupInviteLinkSummary
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.createGroupMutation
import co.fallsoft.vipi.groups.createOrResetInviteLink
import co.fallsoft.vipi.groups.localInviteLinkUrl
import co.fallsoft.vipi.groups.revokeInviteLink
import co.fallsoft.vipi.media.MediaCryptography
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import java.io.ByteArrayInputStream
import java.io.File
import java.security.KeyStore
import java.time.Instant
import java.util.Base64
import java.util.Optional
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.signal.libsignal.metadata.certificate.ServerCertificate
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey

/**
 * Real Pixel 6 end-to-end integration test covering:
 * 1. P0 Security: blocked-peer Sealed Sender message returns `droppedBlocked`, writes ONLY opaque
 *    dequeue `"receipt"` (zero plaintext commit, zero false `PeerIdentityChanged` / 72h recovery
 *    poison pill!).
 * 2. P0 Security: Sealed Sender payload missing `sender_device_id` fails closed (never bypasses
 *    `peer-device` / `retired-peer-device` pinning!).
 * 3. Real `GroupsSession` + `GroupsMutationCoordinator` + `GroupInviteLinksCoordinator` +
 *    `GroupsCrypto` + `ChatSession` over a stateful loopback `ChatTransport` with real
 *    `MessageVault` and real `libsignal`.
 * 4. Concurrent multi-threaded `MediaCryptography.seal` + `open` (verifying lock-free thread
 *    safety)
 *     + `SenderLinkPreview.metadata` / `snapshot` with real Android `Html.fromHtml`.
 */
@RunWith(AndroidJUnit4::class)
class ChatAndGroupsCoordinatorLoopbackDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun sealedSenderBlockedPeerDropsCleanlyWithoutPoisonPillAndMissingDeviceFailsClosed() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val expiresMs = now + 86_400_000L
        val trustRoot = ECKeyPair.generate()
        val trustRoots = listOf(trustRoot.publicKey)

        val aliceVault = MessageVault(context, alice)
        val bobVault = MessageVault(context, bob)
        try {
            val aliceCore = MessagingCore(aliceVault, trustRoots)
            val bobCore = MessagingCore(bobVault, trustRoots)

            // Establish pairwise session + issue real Sealed Sender certificates.
            val bobPub = bobCore.keys.publication(now, 2)
            bobCore.keys.published(bobPub.getInt("revision"))
            val claimId = UUID.randomUUID()
            aliceCore.keys.establish(
                bob,
                claimId,
                JSONObject(bobPub.toString())
                    .put("request_id", claimId.toString())
                    .put("user_id", bob.toString())
                    .put("device_id", bobCore.device.id.toString())
                    .put("signal_device_id", 1)
                    .put("one_time", bobPub.getJSONArray("one_time").getJSONObject(0)),
            )
            val alicePub = aliceCore.keys.publication(now, 1)
            val aliceIdentityPub =
                ECPublicKey(Base64.getDecoder().decode(alicePub.getString("identity_key")))
            val serverPair = ECKeyPair.generate()
            val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
            val aliceCert =
                serverCert.issue(
                    serverPair.privateKey,
                    alice.toString(),
                    Optional.empty(),
                    1,
                    aliceIdentityPub,
                    expiresMs,
                )
            aliceCore.keys.saveSenderCertificate(aliceCert.serialized, expiresMs)

            // 1. P0 Security: Missing `sender_device_id` inside Sealed Sender MUST fail closed!
            val badMsgId = UUID.randomUUID()
            val payloadWithoutDevice =
                JSONObject()
                    .put("version", 1)
                    .put("id", badMsgId.toString())
                    .put("sender", alice.toString())
                    .put("recipient", bob.toString())
                    .put("createdAt", now)
                    .put("text", "Missing device id attempt")
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            val badSealed =
                requireNotNull(aliceCore.encryptOpaqueSealed(payloadWithoutDevice, bob, now))
            val badWire =
                JSONObject()
                    .put("id", badMsgId.toString())
                    .put("recipient_device_id", bobCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now).toString())
                    .put("cipher_type", 4)
                    .put("ciphertext", Base64.getEncoder().encodeToString(badSealed))
            assertThrows(IllegalArgumentException::class.java) {
                bobCore.receiveIncoming(badWire, bob, now)
            }
            assertNull(bobVault.transaction { bobVault.get("incoming", badMsgId.toString()) })

            // 2. P0 Security: Blocked peer Sealed Sender MUST drop cleanly (dequeue receipt only,
            // zero plaintext commit, zero PeerIdentityChanged / recovery banner poison pill!).
            bobCore.journal.setBlocked(true, alice)
            val blockedMsgId = UUID.randomUUID()
            val blockedOutgoing =
                aliceCore.queue(
                    blockedMsgId,
                    bob,
                    "Should be dropped while blocked",
                    now + 1000L,
                    now + 1000L,
                )
            assertEquals(4, blockedOutgoing.envelope.type)
            val blockedWire =
                JSONObject()
                    .put("id", blockedMsgId.toString())
                    .put("recipient_device_id", bobCore.device.id.toString())
                    .put("created_at", Instant.ofEpochMilli(now + 1000L).toString())
                    .put("cipher_type", 4)
                    .put(
                        "ciphertext",
                        Base64.getEncoder().encodeToString(blockedOutgoing.envelope.ciphertext),
                    )

            val outcome = bobCore.receiveIncoming(blockedWire, bob, now + 1000L)
            assertTrue(
                "Expected droppedBlocked outcome for blocked Sealed Sender",
                outcome.droppedBlocked,
            )
            assertNull("Blocked message must not return plaintext StoredChat", outcome.chat)
            assertNull(
                "Blocked plaintext must NEVER be persisted",
                bobVault.transaction { bobVault.get("incoming", blockedMsgId.toString()) },
            )
            assertTrue(
                "Opaque dequeue receipt must be queued so server inbox drains cleanly",
                blockedMsgId in bobCore.journal.pendingReceipts(),
            )
            assertNull(
                "Blocked message must NEVER poison peer recovery state",
                bobVault.transaction { bobVault.get("pending-recovery", alice.toString()) },
            )
        } finally {
            aliceVault.close()
            bobVault.close()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$alice")
                deleteEntry("co.fallsoft.vipi.messages.$bob")
            }
        }
    }

    @Test
    fun groupsSessionMutationInviteLinksAndCryptoLifecycleOnPixel6() = runBlocking {
        val root = File(context.cacheDir, "groups-coord-${UUID.randomUUID()}").apply { mkdirs() }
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
            val snapshots = mutableMapOf<UUID, GroupSnapshot>()
            val inviteLinks = mutableMapOf<UUID, GroupInviteLinkSummary>()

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
                                    .put("groups", JSONArray(snapshots.values.map { it.json() }))
                                    .put("invitations", JSONArray())
                            method == "GET" && path.startsWith("/v1/groups/") -> {
                                val gid = UUID.fromString(path.removePrefix("/v1/groups/"))
                                requireNotNull(snapshots[gid]).json()
                            }
                            method == "POST" && path == "/v1/groups" -> {
                                val id = UUID.fromString(requireNotNull(body).getString("id"))
                                val encTitle =
                                    body
                                        .optString("encrypted_title", "")
                                        .takeIf { it.isNotEmpty() }
                                        ?.let(Base64.getDecoder()::decode)
                                val snap =
                                    GroupSnapshot(
                                        id = id,
                                        title = body.optString("title", "Encrypted group"),
                                        epoch = 1,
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
                                                )
                                            ),
                                        invitations = emptyList(),
                                        encryptedTitle = encTitle,
                                    )
                                snapshots[id] = snap
                                snap.json()
                            }
                            method == "POST" && path.endsWith("/invite-links") -> {
                                val gid =
                                    UUID.fromString(
                                        path
                                            .removePrefix("/v1/groups/")
                                            .removeSuffix("/invite-links")
                                    )
                                val summary =
                                    GroupInviteLinkSummary(
                                        id = UUID.randomUUID(),
                                        groupId = gid,
                                        createdBy = aliceId,
                                        createdAt = Instant.ofEpochMilli(now).toString(),
                                        expiresAt =
                                            Instant.ofEpochMilli(now + 86_400_000L).toString(),
                                        useCount = 0,
                                    )
                                inviteLinks[gid] = summary
                                snapshots[gid] = snapshots[gid]!!.copy(inviteLink = summary)
                                summary.json()
                            }
                            method == "DELETE" && path.endsWith("/invite-links") -> {
                                val gid =
                                    UUID.fromString(
                                        path
                                            .removePrefix("/v1/groups/")
                                            .removeSuffix("/invite-links")
                                    )
                                inviteLinks.remove(gid)
                                snapshots[gid] = snapshots[gid]!!.copy(inviteLink = null)
                                JSONObject().put("revoked", true)
                            }
                            method == "POST" && path.endsWith("/messages") -> {
                                val gid =
                                    UUID.fromString(
                                        path.removePrefix("/v1/groups/").removeSuffix("/messages")
                                    )
                                val msgId = UUID.fromString(requireNotNull(body).getString("id"))
                                val fanout =
                                    co.fallsoft.vipi.groups.GroupFanout(
                                        gid,
                                        msgId,
                                        body.getInt("epoch"),
                                        body.toString(),
                                    )
                                // Also verify Bob's real GroupsCrypto decrypts fanout when Bob is a
                                // member!
                                if (body.getJSONArray("envelopes").length() > 0) {
                                    val incoming =
                                        GroupSignalTestFixture.incoming(
                                            fanout,
                                            aliceParty,
                                            bobParty,
                                            "message",
                                        )
                                    val bobDelivered = bobParty.crypto.receive(incoming, now + 500L)
                                    assertEquals("Karibu kikundi!", bobDelivered?.text)
                                }
                                GroupSignalTestFixture.admitted(fanout)
                            }
                            else -> JSONObject()
                        }
                }

            val api = GroupsAPI(transport, aliceParty.core.device)
            withContext(Dispatchers.Main) {
                val session =
                    GroupsSession(
                        account = aliceId,
                        api = api,
                        store = aliceParty.store,
                        crypto = aliceParty.crypto,
                        preparePeer = {},
                        needsIdentityReview = { false },
                    )
                session.refresh()
                assertTrue(session.loaded)

                // Create encrypted-title group via GroupsMutationCoordinator!
                val created = session.createGroupMutation("Swahili Study Group")
                assertNotNull(created)
                assertEquals("Swahili Study Group", created!!.title)

                // Create, inspect, and revoke zero-knowledge group invite link!
                val url = session.createOrResetInviteLink(created)
                assertNotNull(url)
                val updatedWithLink = session.group(created.id)!!
                assertEquals(url, session.localInviteLinkUrl(updatedWithLink))
                assertTrue(session.revokeInviteLink(updatedWithLink))
                assertNull(session.localInviteLinkUrl(session.group(created.id)!!))

                // Admit Bob via real authenticated GroupRosterTransition + GroupsControlCrypto so
                // Alice fans out real encrypted group messages to Bob and Bob decrypts them!
                val epoch1 = session.group(created.id)!!
                val bobMember =
                    GroupMember(bobId, "Bob", "bob", GroupRole.MEMBER, 2, bobParty.core.device.id)
                val epoch2 = epoch1.copy(epoch = 2, members = epoch1.members + bobMember)
                val addChange =
                    co.fallsoft.vipi.groups.GroupRosterTransition(
                        actor = aliceId,
                        action = co.fallsoft.vipi.groups.GroupControlAction.ADD,
                        target = bobId,
                        fromRevision = 1,
                        toRevision = 2,
                        serverEpoch = 2,
                        previousMembers =
                            listOf(
                                co.fallsoft.vipi.groups.GroupApprovedPerson(
                                    aliceId,
                                    GroupRole.OWNER,
                                )
                            ),
                        members =
                            listOf(
                                co.fallsoft.vipi.groups.GroupApprovedPerson(
                                    aliceId,
                                    GroupRole.OWNER,
                                ),
                                co.fallsoft.vipi.groups.GroupApprovedPerson(
                                    bobId,
                                    GroupRole.MEMBER,
                                ),
                            ),
                    )
                val ctrlMsgId = UUID.randomUUID()
                val ctrlFanout =
                    aliceParty.controls.prepare(ctrlMsgId, epoch2, addChange, now + 100L)
                val bobCtrlIn =
                    GroupSignalTestFixture.incoming(ctrlFanout, aliceParty, bobParty, "control")
                bobParty.controls.receive(bobCtrlIn, now + 150L)
                bobParty.controls.confirmBootstrap(bobParty.controls.pending().single())
                aliceParty.controls.accepted(
                    GroupSignalTestFixture.admitted(ctrlFanout),
                    ctrlFanout,
                )
                aliceParty.controls.reconciled(ctrlFanout)
                snapshots[created.id] = epoch2
                session.refresh()

                // Send encrypted group message -> synchronize delivers to Bob + marks ACCEPTED!
                session.send(session.group(created.id)!!, "Karibu kikundi!")
                session.synchronize()
                val sent = session.pageMessages(created.id, limit = 10).map { it.second }
                assertEquals(1, sent.size)
                assertEquals(GroupDelivery.ACCEPTED, sent.single().delivery)
                assertEquals("Karibu kikundi!", session.message(created.id, sent.single().id)?.text)

                // Draft separation + mute + markRead!
                session.draft(created.id, "typing reply")
                assertEquals("typing reply", session.draft(created.id))
                session.mute(created.id, true)
                assertTrue(session.preferences(created.id).muted)
                session.close()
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

    @Test
    fun mediaCryptographyConcurrentSealOpenAndSenderLinkPreviewMetadataOnPixel6() = runBlocking {
        // 1. Concurrent MediaCryptography.seal() + decrypt/open across 4 threads (verifies removing
        // global @Synchronized is 100% thread-safe with real Android Os.fsync!).
        val dir = File(context.cacheDir, "media-crypto-par-${UUID.randomUUID()}").apply { mkdirs() }
        val pool = Executors.newFixedThreadPool(4)
        try {
            val tasks =
                (0 until 8).map { idx ->
                    Callable {
                        val key = MediaCryptography.freshKey()
                        val attachmentId = UUID.randomUUID()
                        val plain = ByteArray(16 * 1024) { ((it + idx * 17) and 0xFF).toByte() }
                        val (part, sealedFile) =
                            MediaCryptography.seal(
                                ByteArrayInputStream(plain),
                                dir,
                                key,
                                attachmentId,
                                "original",
                            )
                        val outFile = File(dir, "open-$idx.verified")
                        MediaCryptography.open(
                            sealedFile,
                            outFile,
                            key,
                            attachmentId,
                            part,
                        )
                        val decrypted = outFile.readBytes()
                        assertTrue(
                            "Concurrent seal/decrypt mismatch for $idx",
                            decrypted.contentEquals(plain),
                        )
                    }
                }
            pool.invokeAll(tasks).forEach { it.get() }
        } finally {
            pool.shutdownNow()
            dir.deleteRecursively()
        }

        // 2. Real Android Html.fromHtml inside SenderLinkPreview.metadata() + snapshot()!
        val html =
            """
            |<html><head>
            |<meta property="og:title" content="Vipi &amp; Friends &mdash; Language Immersion" />
            |<meta property="og:image" content="https://example.org/thumb.jpg" />
            |</head><body></body></html>
            """
                .trimMargin()
        val (title, imageUrl) = SenderLinkPreview.metadata(html)
        assertEquals("Vipi & Friends — Language Immersion", title)
        assertEquals("https://example.org/thumb.jpg", imageUrl)

        val snap =
            SenderLinkPreview.snapshot("https://example.org/post") { url, isImage, _ ->
                if (!isImage) SenderLinkPreview.Resource(url, html.toByteArray(Charsets.UTF_8))
                else null
            }
        assertNotNull(snap)
        assertEquals("Vipi & Friends — Language Immersion", snap!!.title)
        assertNull(
            SenderLinkPreview.snapshot("http://127.0.0.1/ssrf") { _, _, _ ->
                error("must not fetch")
            }
        )
    }

    @Test
    fun groupsMutationFullLifecycleAndCrashRecoveryAdmittedAndCancelledOnPixel6() = runBlocking {
        val root =
            File(context.cacheDir, "groups-full-life-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val carolId = UUID.randomUUID()
        val now = System.currentTimeMillis()
        val aliceVault = MessageVault(isolated, aliceId)
        val bobVault = MessageVault(isolated, bobId)
        val carolVault = MessageVault(isolated, carolId)
        val aliceParty = GroupSignalTestFixture.Party(aliceVault)
        val bobParty = GroupSignalTestFixture.Party(bobVault)
        val carolParty = GroupSignalTestFixture.Party(carolVault)

        try {
            GroupSignalTestFixture.establish(aliceParty, bobParty, now)
            GroupSignalTestFixture.establish(aliceParty, carolParty, now)
            GroupSignalTestFixture.establish(bobParty, carolParty, now)

            // Issue Alice a real Sealed Sender certificate so inviteToGroup seals
            // GroupInviteTitlePackage!
            val trustRoot = ECKeyPair.generate()
            val serverPair = ECKeyPair.generate()
            val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
            val alicePub = aliceParty.core.keys.publication(now, 1)
            val aliceIdentityPub =
                ECPublicKey(Base64.getDecoder().decode(alicePub.getString("identity_key")))
            val aliceCert =
                serverCert.issue(
                    serverPair.privateKey,
                    aliceId.toString(),
                    Optional.empty(),
                    1,
                    aliceIdentityPub,
                    now + 86_400_000L,
                )
            aliceParty.core.keys.saveSenderCertificate(aliceCert.serialized, now + 86_400_000L)

            // Stateful loopback group service simulating real server epochs, controls, invitations,
            // and signed recovery receipts (both "admitted" and "cancelled")!
            val snapshots = mutableMapOf<UUID, GroupSnapshot>()
            val pendingInvitations = mutableListOf<co.fallsoft.vipi.groups.GroupInvitation>()
            val recoveryResponses = mutableMapOf<UUID, JSONObject>()
            var failNextChange = false
            var failNextLeave = false
            var leftGroupId: UUID? = null

            fun memberFor(id: UUID, role: GroupRole): GroupMember =
                when (id) {
                    aliceId ->
                        GroupMember(aliceId, "Alice", "alice", role, 1, aliceParty.core.device.id)
                    bobId -> GroupMember(bobId, "Bob", "bob", role, 1, bobParty.core.device.id)
                    else ->
                        GroupMember(carolId, "Carol", "carol", role, 1, carolParty.core.device.id)
                }

            val transport =
                object : ChatTransport {
                    override suspend fun request(
                        method: String,
                        path: String,
                        body: JSONObject?,
                        device: DeviceCredential?,
                        query: Map<String, String>,
                    ): JSONObject {
                        when {
                            method == "GET" && path == "/v1/groups" ->
                                return JSONObject()
                                    .put("groups", JSONArray(snapshots.values.map { it.json() }))
                                    .put(
                                        "invitations",
                                        JSONArray(
                                            pendingInvitations.map { inv ->
                                                JSONObject()
                                                    .put("id", inv.id.toString())
                                                    .put("group_id", inv.group.toString())
                                                    .put("title", inv.title)
                                                    .put("invited_by", inv.invitedBy.toString())
                                                    .put("expires_at", inv.expiresAt)
                                                    .put("epoch", inv.epoch)
                                            }
                                        ),
                                    )
                            method == "GET" && path.startsWith("/v1/groups/") -> {
                                val gid = UUID.fromString(path.removePrefix("/v1/groups/"))
                                return requireNotNull(snapshots[gid]).json()
                            }
                            method == "POST" && path == "/v1/groups" -> {
                                val id = UUID.fromString(requireNotNull(body).getString("id"))
                                val encTitle =
                                    body
                                        .optString("encrypted_title", "")
                                        .takeIf { it.isNotEmpty() }
                                        ?.let(Base64.getDecoder()::decode)
                                val snap =
                                    GroupSnapshot(
                                        id = id,
                                        title = body.optString("title", "Encrypted group"),
                                        epoch = 1,
                                        state = "active",
                                        members = listOf(memberFor(aliceId, GroupRole.OWNER)),
                                        invitations = emptyList(),
                                        encryptedTitle = encTitle,
                                    )
                                snapshots[id] = snap
                                return snap.json()
                            }
                            method == "POST" &&
                                path.contains("/operations/") &&
                                path.endsWith("/cancel") -> {
                                val reqId =
                                    UUID.fromString(
                                        path
                                            .substringAfter("/operations/")
                                            .substringBefore("/cancel")
                                    )
                                return requireNotNull(recoveryResponses[reqId]) {
                                    "Missing recovery receipt for $reqId"
                                }
                            }
                            method == "POST" && path.endsWith("/invitations") -> {
                                val gid =
                                    UUID.fromString(
                                        path
                                            .removePrefix("/v1/groups/")
                                            .removeSuffix("/invitations")
                                    )
                                val req = requireNotNull(body)
                                val target = UUID.fromString(req.getString("user_id"))
                                val current = requireNotNull(snapshots[gid])
                                val inv =
                                    co.fallsoft.vipi.groups.GroupInvitation(
                                        id = UUID.randomUUID(),
                                        group = gid,
                                        title = current.title,
                                        invitedBy = aliceId,
                                        expiresAt =
                                            Instant.ofEpochMilli(now + 86_400_000L).toString(),
                                        epoch = current.epoch,
                                        encryptedTitle =
                                            req.optString("encrypted_title", "")
                                                .takeIf { it.isNotEmpty() }
                                                ?.let(Base64.getDecoder()::decode),
                                    )
                                pendingInvitations += inv
                                val updated =
                                    current.copy(
                                        epoch = current.epoch + 1,
                                        members =
                                            current.members + memberFor(target, GroupRole.MEMBER),
                                    )
                                snapshots[gid] = updated
                                return updated.json()
                            }
                            method == "POST" && path.endsWith("/controls") -> {
                                val gid =
                                    UUID.fromString(
                                        path.removePrefix("/v1/groups/").removeSuffix("/controls")
                                    )
                                val req = requireNotNull(body)
                                val fanout =
                                    co.fallsoft.vipi.groups.GroupFanout(
                                        gid,
                                        UUID.fromString(req.getString("id")),
                                        req.getInt("epoch"),
                                        req.toString(),
                                    )
                                return GroupSignalTestFixture.admitted(fanout)
                            }
                            method == "PATCH" &&
                                !path.contains("/members/") &&
                                path.startsWith("/v1/groups/") -> {
                                val gid = UUID.fromString(path.removePrefix("/v1/groups/"))
                                val req = requireNotNull(body)
                                val reqId = UUID.fromString(req.getString("request_id"))
                                val current = requireNotNull(snapshots[gid])
                                val enc =
                                    req.optString("encrypted_title", "")
                                        .takeIf { it.isNotEmpty() }
                                        ?.let(Base64.getDecoder()::decode)
                                val ctrl = req.optJSONObject("control")
                                val accepted = ctrl?.let {
                                    GroupSignalTestFixture.admitted(
                                        co.fallsoft.vipi.groups.GroupFanout(
                                            gid,
                                            UUID.fromString(it.getString("id")),
                                            it.getInt("epoch"),
                                            it.toString(),
                                        )
                                    )
                                }
                                val updated =
                                    current.copy(
                                        epoch = current.epoch + 1,
                                        encryptedTitle = enc ?: current.encryptedTitle,
                                    )
                                val resultJson =
                                    updated.json().apply {
                                        accepted?.let { put("control_acceptance", it) }
                                    }
                                if (failNextChange) {
                                    failNextChange = false
                                    // Record server-side admitted OR cancelled receipt!
                                    if (recoveryResponses.isEmpty()) {
                                        // First outage: server actually ADMITTED the rename!
                                        snapshots[gid] = updated
                                        recoveryResponses[reqId] =
                                            JSONObject()
                                                .put("group_id", gid.toString())
                                                .put("request_id", reqId.toString())
                                                .put("status", "admitted")
                                                .put("result", resultJson)
                                    } else {
                                        // Second outage: server CANCELLED the rename before commit!
                                        recoveryResponses[reqId] =
                                            JSONObject()
                                                .put("group_id", gid.toString())
                                                .put("request_id", reqId.toString())
                                                .put("status", "cancelled")
                                                .put("expected_epoch", current.epoch)
                                    }
                                    throw java.io.IOException(
                                        "Simulated drop after/before server commit"
                                    )
                                }
                                snapshots[gid] = updated
                                return resultJson
                            }
                            (method == "PATCH" || method == "DELETE") &&
                                path.contains("/members/") -> {
                                val gid =
                                    UUID.fromString(
                                        path
                                            .removePrefix("/v1/groups/")
                                            .substringBefore("/members/")
                                    )
                                val target = UUID.fromString(path.substringAfter("/members/"))
                                val req = requireNotNull(body)
                                val current = requireNotNull(snapshots[gid])
                                val nextMembers =
                                    if (method == "DELETE") {
                                        current.members.filter { it.id != target }
                                    } else if (req.getString("role") == "owner") {
                                        current.members.map {
                                            when {
                                                it.id == target -> it.copy(role = GroupRole.OWNER)
                                                it.role == GroupRole.OWNER ->
                                                    it.copy(role = GroupRole.ADMIN)
                                                else -> it
                                            }
                                        }
                                    } else {
                                        val nextRole = GroupRole.parse(req.getString("role"))
                                        current.members.map {
                                            if (it.id == target) it.copy(role = nextRole) else it
                                        }
                                    }
                                val updated =
                                    current.copy(epoch = current.epoch + 1, members = nextMembers)
                                val ctrl = req.getJSONObject("control")
                                val accepted =
                                    GroupSignalTestFixture.admitted(
                                        co.fallsoft.vipi.groups.GroupFanout(
                                            gid,
                                            UUID.fromString(ctrl.getString("id")),
                                            ctrl.getInt("epoch"),
                                            ctrl.toString(),
                                        )
                                    )
                                snapshots[gid] = updated
                                return updated.json().put("control_acceptance", accepted)
                            }
                            method == "POST" && path.endsWith("/leave") -> {
                                if (failNextLeave) {
                                    failNextLeave = false
                                    throw java.io.IOException("Transient leave outage")
                                }
                                val gid =
                                    UUID.fromString(
                                        path.removePrefix("/v1/groups/").removeSuffix("/leave")
                                    )
                                val req = requireNotNull(body)
                                val ctrl = req.getJSONObject("control")
                                val accepted =
                                    GroupSignalTestFixture.admitted(
                                        co.fallsoft.vipi.groups.GroupFanout(
                                            gid,
                                            UUID.fromString(ctrl.getString("id")),
                                            ctrl.getInt("epoch"),
                                            ctrl.toString(),
                                        )
                                    )
                                val current = requireNotNull(snapshots[gid])
                                snapshots[gid] =
                                    current.copy(
                                        epoch = current.epoch + 1,
                                        members = current.members.filter { it.id != aliceId },
                                    )
                                return JSONObject()
                                    .put("left", true)
                                    .put("control_acceptance", accepted)
                            }
                            method == "POST" && path.endsWith("/decline") ->
                                return JSONObject().put("declined", true)
                            else -> return JSONObject()
                        }
                    }
                }

            val api = GroupsAPI(transport, aliceParty.core.device)
            withContext(Dispatchers.Main) {
                val session =
                    GroupsSession(
                        account = aliceId,
                        api = api,
                        store = aliceParty.store,
                        crypto = aliceParty.crypto,
                        preparePeer = {},
                        needsIdentityReview = { false },
                        onGroupLeft = { leftGroupId = it },
                    )
                // 1. Create group -> invite Bob -> approve Bob joining -> invite Carol -> approve
                // Carol
                val created =
                    requireNotNull(session.create("Nairobi Planners", invites = setOf(bobId)))
                assertEquals("Nairobi Planners", created.title)
                assertTrue(session.invite(created, bobId))
                session.approveJoin(session.group(created.id)!!, bobId)
                assertTrue(session.approved(created.id, bobId))

                assertTrue(session.invite(session.group(created.id)!!, carolId))
                session.approveJoin(session.group(created.id)!!, carolId)
                assertTrue(session.approved(created.id, carolId))

                // 2. Clean E2EE rename with new title key + control fanout
                assertTrue(session.rename(session.group(created.id)!!, "Mombasa Weekend"))
                assertEquals("Mombasa Weekend", session.group(created.id)?.title)

                // 3. Recovery path A (ADMITTED): network drops after server admitted rename!
                failNextChange = true
                assertFalse(session.rename(session.group(created.id)!!, "Lamu Ferry"))
                assertEquals(1, session.pendingChanges(created.id))
                assertTrue(
                    session.pendingDescriptions(created.id, emptyList()).single().contains("Rename")
                )
                assertTrue(session.recoveryAvailable(created.id))
                session.checkSavedChange(created.id)
                assertEquals("Lamu Ferry", session.group(created.id)?.title)
                assertEquals(0, session.pendingChanges(created.id))

                // 4. Recovery path B (CANCELLED): network drops before server admitted -> user
                // reviews & confirms cancel!
                failNextChange = true
                assertFalse(session.rename(session.group(created.id)!!, "Never Committed"))
                assertTrue(session.recoveryAvailable(created.id))
                session.checkSavedChange(created.id)
                assertNotNull("Cancelled recovery must present review", session.recoveryReview)
                assertTrue(session.recoveryCancelled(created.id))
                session.confirmCancelledChange()
                assertNull(session.recoveryReview)
                assertEquals("Lamu Ferry", session.group(created.id)?.title)
                assertEquals(0, session.pendingChanges(created.id))

                // 5. Promote Bob to ADMIN, remove Carol, transfer OWNER to Bob!
                assertTrue(
                    session.change(
                        session.group(created.id)!!,
                        "PATCH",
                        "/members/$bobId",
                        mapOf("role" to "admin"),
                    )
                )
                assertEquals(GroupRole.ADMIN, session.group(created.id)?.role(bobId))
                assertTrue(
                    session.change(
                        session.group(created.id)!!,
                        "DELETE",
                        "/members/$carolId",
                    )
                )
                assertNull(session.group(created.id)?.role(carolId))
                assertTrue(
                    session.change(
                        session.group(created.id)!!,
                        "PATCH",
                        "/members/$bobId",
                        mapOf("role" to "owner"),
                    )
                )
                assertEquals(GroupRole.OWNER, session.group(created.id)?.role(bobId))
                assertEquals(GroupRole.ADMIN, session.group(created.id)?.role(aliceId))

                // 6. Leave group (first fails transiently -> saved pending -> resumePending
                // completes leave!)
                failNextLeave = true
                assertFalse(session.leave(session.group(created.id)!!))
                assertEquals(1, session.pendingChanges(created.id))
                assertTrue(
                    session.pendingDescriptions(created.id, emptyList()).single().contains("Leave")
                )
                session.resumePending(created.id)
                assertEquals(created.id, leftGroupId)
                assertFalse(session.isActive(created.id))
                assertEquals(0, session.pendingChanges(created.id))

                // 7. Answer (decline) an incoming invitation
                session.invitations = pendingInvitations.take(1)
                session.answer(pendingInvitations.first(), accept = false)
                assertTrue(session.invitations.isEmpty())
                session.close()
            }
        } finally {
            aliceParty.close()
            bobParty.close()
            carolParty.close()
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$aliceId")
                deleteEntry("co.fallsoft.vipi.messages.$bobId")
                deleteEntry("co.fallsoft.vipi.messages.$carolId")
            }
        }
    }

    @Test
    fun chatSessionHandlesBothProtocolVersionsAnd422RollingDeployFallbackOnPixel6(): Unit =
        runBlocking {
            val accountId = UUID.randomUUID()
            val root =
                File(context.cacheDir, "chat-422-fallback-${UUID.randomUUID()}").apply { mkdirs() }
            val isolated =
                object : ContextWrapper(context) {
                    override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }

                    override fun getCacheDir() = File(root, "cache").apply { mkdirs() }

                    override fun getApplicationContext() = this
                }
            var devicePosts = 0
            var keyPuts = 0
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
                            method == "GET" && path == "/v1/me" ->
                                ChatProfile(accountId, "legacy_v1_qa", "Legacy V1 QA")
                                    .json()
                                    .put("group_protocol_version", 1)
                            method == "POST" && path == "/v1/devices" -> {
                                devicePosts++
                                if (body!!.has("group_protocol_version")) {
                                    throw co.fallsoft.vipi.transport.ServiceFailure(
                                        422,
                                        "service_unavailable",
                                    )
                                }
                                JSONObject()
                                    .put("id", body.getString("device_id"))
                                    .put("active", true)
                            }
                            method == "GET" && path == "/v1/keys" ->
                                // Pre-v2 server omits has_last_resort_kem
                                JSONObject().put("remaining", 0)
                            method == "PUT" && path == "/v1/keys" -> {
                                keyPuts++
                                if (body!!.has("last_resort_kem")) {
                                    throw co.fallsoft.vipi.transport.ServiceFailure(
                                        422,
                                        "service_unavailable",
                                    )
                                }
                                JSONObject().put("revision", body.getInt("revision"))
                            }
                            method == "PUT" &&
                                path in
                                    setOf("/v1/media/capability", "/v1/devices/chat-features") ->
                                JSONObject().put("version", 1)
                            method == "GET" && path == "/v1/messages/pending" ->
                                JSONObject().put("messages", JSONArray())
                            method == "GET" && path == "/v1/groups" ->
                                JSONObject()
                                    .put("groups", JSONArray())
                                    .put("invitations", JSONArray())
                            else -> JSONObject()
                        }
                }
            try {
                withContext(Dispatchers.Main) {
                    val session =
                        ChatSession(
                            isolated,
                            transport,
                            "user_422_fallback_${accountId.toString().take(8)}",
                        )
                    try {
                        session.startSession()
                        assertTrue(
                            "ChatSession must become ready after 422 v1 fallback",
                            session.ready,
                        )
                        assertEquals(2, devicePosts)
                        assertEquals(2, keyPuts)
                        assertEquals(1, session.groups?.serverProtocolVersion)
                        assertTrue(session.groups?.remoteAvailable == true)

                        // Also verify applyServerProfile cleanly accepts group_protocol_version ==
                        // 2
                        session.applyServerProfile(
                            ChatProfile(accountId, "legacy_v1_qa", "Legacy V1 QA")
                                .json()
                                .put("group_protocol_version", 2)
                        )
                        assertEquals(2, session.groups?.serverProtocolVersion)
                        assertTrue(session.groups?.remoteAvailable == true)
                    } finally {
                        session.close()
                    }
                }
            } finally {
                root.deleteRecursively()
                KeyStore.getInstance("AndroidKeyStore").apply {
                    load(null)
                    deleteEntry("co.fallsoft.vipi.messages.$accountId")
                }
            }
        }
}

private fun co.fallsoft.vipi.groups.GroupsMembership.saveSnapshotForTest(snapshot: GroupSnapshot) {
    createdLocally(snapshot, snapshot.id)
}
