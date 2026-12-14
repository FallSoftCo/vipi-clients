package co.fallsoft.vipi

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.GroupSignalTestFixture.Party
import co.fallsoft.vipi.GroupSignalTestFixture.admitted
import co.fallsoft.vipi.GroupSignalTestFixture.establish
import co.fallsoft.vipi.GroupSignalTestFixture.incoming
import co.fallsoft.vipi.GroupSignalTestFixture.person
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PeerPaymentProfile
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.TabSettlementState
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.Wave6BChatHooks
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.groups.GroupApprovedPerson
import co.fallsoft.vipi.groups.GroupControlAction
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupRosterTransition
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.MediaCryptography
import java.io.ByteArrayInputStream
import java.io.File
import java.security.KeyStore
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real SQLCipher `MessageVault` + real `libsignal` integration verification on Pixel 6:
 * - `Wave6BChatHooks` + `VipiCollabStore` + `MessageJournal` + `GroupsCrypto` +
 *   `GroupsControlCrypto`:
 *     - Real pairwise Signal + `GroupsControlCrypto` ADD bootstrap + `GroupsCrypto` roundtrip
 *       carrying `collab_obj` (`tab_split`).
 *     - Omitted-`group_id` DM fallback mirror resolves against existing active group split.
 *     - `group-membership-conflict` blocks DM->group tab_split mirror.
 *     - Removed-group (`group-active` absent) blocks DM->group tab_split mirror.
 *     - Blocked peer & unverified identity-change peer rejection in `PeerPaymentProfileStore` and
 *       `Wave6BChatHooks`.
 * - Real `MediaCryptography.seal` / `open` + wrong-AAD / ciphertext tamper rejection.
 * - Real `HistoryBackupCodec` + `HistoryBackupStore` encrypted export/inspect roundtrip.
 */
class RealVaultCollabAndCryptoDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun wave6BCollabGroupConflictRemovedGroupOmittedGroupIdAndPeerGuardsOnRealSqlCipher() {
        val root = File(context.cacheDir, "collab-real-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            }
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val carolId = UUID.randomUUID()
        val now = System.currentTimeMillis()

        try {
            Party(MessageVault(isolated, aliceId)).use { alice ->
                Party(MessageVault(isolated, bobId)).use { bob ->
                    Party(MessageVault(isolated, carolId)).use { carol ->
                        // Establish real pairwise Signal sessions between Alice, Bob, and Carol.
                        establish(alice, bob, now)
                        establish(alice, carol, now)
                        establish(bob, carol, now)

                        val groupId = UUID.randomUUID()
                        val aliceOnly =
                            GroupSnapshot(
                                id = groupId,
                                title = "Weekend Crew",
                                epoch = 1,
                                state = "active",
                                members = listOf(person(alice, owner = true)),
                                invitations = emptyList(),
                            )
                        val aliceBobRoster =
                            GroupSnapshot(
                                id = groupId,
                                title = "Weekend Crew",
                                epoch = 3,
                                state = "active",
                                members =
                                    listOf(
                                        person(alice, owner = true),
                                        person(bob, owner = false),
                                    ),
                                invitations = emptyList(),
                            )

                        // 1. Real GroupsControlCrypto: Alice creates group & adds Bob, Bob
                        //    receives and confirms bootstrap!
                        alice.membership.createdLocally(aliceOnly, groupId)
                        val addBob =
                            GroupRosterTransition(
                                actor = aliceId,
                                action = GroupControlAction.ADD,
                                target = bobId,
                                fromRevision = 1,
                                toRevision = 2,
                                serverEpoch = 3,
                                previousMembers =
                                    listOf(GroupApprovedPerson(aliceId, GroupRole.OWNER)),
                                members =
                                    listOf(
                                        GroupApprovedPerson(aliceId, GroupRole.OWNER),
                                        GroupApprovedPerson(bobId, GroupRole.MEMBER),
                                    ),
                            )
                        val addBobFanout =
                            alice.controls.prepare(UUID.randomUUID(), aliceBobRoster, addBob, now)
                        bob.controls.receive(incoming(addBobFanout, alice, bob, "control"), now)
                        val pendingBob = bob.controls.pending().single()
                        bob.controls.confirmBootstrap(pendingBob)
                        alice.controls.accepted(admitted(addBobFanout), addBobFanout)
                        alice.controls.reconciled(addBobFanout)
                        assertEquals(2, bob.membership.current(groupId)?.revision)
                        // Mark group active in both vaults using exact GroupsSession JSONArray
                        // schema (`kind = "group-active", id = "ids"`).
                        val activeIdsBytes =
                            JSONArray()
                                .put(groupId.toString())
                                .toString()
                                .toByteArray(Charsets.UTF_8)
                        alice.vault.transaction {
                            alice.vault.put("group-active", "ids", activeIdsBytes)
                        }
                        bob.vault.transaction {
                            bob.vault.put("group-active", "ids", activeIdsBytes)
                        }

                        // 2. Real GroupsCrypto: Alice sends group message with tab_split
                        //    collab_obj, Bob decrypts & stores it via GroupsCrypto +
                        // Wave6BChatHooks!
                        val splitId = UUID.randomUUID().toString()
                        val groupSplit =
                            TabSplitCollabCodec.createSplitObject(
                                splitId = splitId,
                                title = "Cabin Groceries",
                                currency = "USD",
                                totalMinor = 6_000L,
                                creditorId = aliceId.toString(),
                                sharesMinor = mapOf(bobId.toString() to 3_000L),
                                groupId = groupId.toString(),
                                nowMs = now,
                            )
                        val groupMsg =
                            GroupMessage(
                                id = UUID.randomUUID(),
                                group = groupId,
                                epoch = 3,
                                membershipRevision = 2,
                                sender = aliceId,
                                text = "Cabin Groceries split",
                                createdAt = now,
                                delivery = GroupDelivery.QUEUED,
                                features = ChatFeatures(collabObj = groupSplit),
                            )
                        val fanout = alice.crypto.prepare(groupMsg, aliceBobRoster, now)
                        val decrypted =
                            bob.crypto.receive(
                                incoming(fanout, alice, bob, "message"),
                                now + 10,
                            )
                        assertNotNull(decrypted)
                        assertEquals("Cabin Groceries split", decrypted!!.text)
                        val bobGroupSplit =
                            VipiCollabStore.findTabSplit(
                                vault = bob.vault,
                                splitId = splitId,
                                preferredRef = ConversationRef.Group(groupId),
                                groupId = groupId,
                            )
                        assertNotNull(
                            "Bob must store group tab_split from GroupsCrypto",
                            bobGroupSplit,
                        )
                        assertEquals(
                            TabSettlementState.OPEN,
                            TabSplitCollabCodec.settlementState(bobGroupSplit!!, bobId.toString()),
                        )

                        // 3. Omitted-`group_id` DM fallback mirror!
                        //    Bob sends a DM mark-sent patch WITHOUT group_id -> Alice receives it
                        //    via real MessageJournal + Wave6BChatHooks and mirrors it to the
                        //    existing active group split!
                        val baseWithoutGroupId =
                            TabSplitCollabCodec.createSplitObject(
                                splitId = splitId,
                                title = "Cabin Groceries",
                                currency = "USD",
                                totalMinor = 6_000L,
                                creditorId = aliceId.toString(),
                                sharesMinor = mapOf(bobId.toString() to 3_000L),
                                groupId = null,
                                nowMs = now,
                            )
                        val dmMarkSent =
                            TabSplitCollabCodec.buildMarkSentPatch(
                                existing = baseWithoutGroupId,
                                debtorId = bobId.toString(),
                                railKindWire = PaymentRailKind.VENMO.wire,
                                nowMs = now + 20,
                            )
                        val dmQueued =
                            bob.core.queue(
                                UUID.randomUUID(),
                                aliceId,
                                "Marked sent",
                                now + 20,
                                now + 20,
                                features = ChatFeatures(collabObj = dmMarkSent),
                            )
                        alice.core.receive(dmQueued, now + 25)
                        val aliceMirrored =
                            VipiCollabStore.findTabSplit(
                                vault = alice.vault,
                                splitId = splitId,
                                preferredRef = ConversationRef.Group(groupId),
                                groupId = groupId,
                            )
                        assertEquals(
                            "Omitted-group_id DM patch must mirror into existing active group split",
                            TabSettlementState.CLAIMED_PAID,
                            TabSplitCollabCodec.settlementState(aliceMirrored!!, bobId.toString()),
                        )

                        // 4. `group-membership-conflict` MUST block further DM->group mirroring!
                        val conflictSplitId = UUID.randomUUID().toString()
                        val conflictSplit =
                            TabSplitCollabCodec.createSplitObject(
                                splitId = conflictSplitId,
                                title = "Conflict Split",
                                currency = "USD",
                                totalMinor = 2_000L,
                                creditorId = aliceId.toString(),
                                sharesMinor = mapOf(bobId.toString() to 1_000L),
                                groupId = groupId.toString(),
                                nowMs = now + 30,
                            )
                        alice.vault.transaction {
                            VipiCollabStore.applyLocalInTransaction(
                                alice.vault,
                                ConversationRef.Group(groupId),
                                conflictSplit,
                            )
                            alice.vault.put(
                                "group-membership-conflict",
                                groupId.toString(),
                                "conflict".toByteArray(),
                            )
                        }
                        val conflictPatch =
                            TabSplitCollabCodec.buildMarkSentPatch(
                                existing = conflictSplit,
                                debtorId = bobId.toString(),
                                railKindWire = PaymentRailKind.ZELLE.wire,
                                nowMs = now + 40,
                            )
                        alice.vault.transaction {
                            VipiCollabStore.receiveInTransaction(
                                vault = alice.vault,
                                ref = ConversationRef.Direct(bobId),
                                sender = bobId,
                                incoming = conflictPatch,
                            )
                        }
                        val afterConflict =
                            VipiCollabStore.get(
                                alice.vault,
                                ConversationRef.Group(groupId),
                                conflictSplitId,
                            )
                        assertEquals(
                            "group-membership-conflict must block cross-scope group mirror",
                            TabSettlementState.OPEN,
                            TabSplitCollabCodec.settlementState(afterConflict!!, bobId.toString()),
                        )

                        // 5. Removed group (absent from `group-active/ids`) MUST block cross-scope
                        //    mirror!
                        alice.vault.transaction {
                            alice.vault.remove("group-membership-conflict", groupId.toString())
                            alice.vault.put(
                                "group-active",
                                "ids",
                                JSONArray().toString().toByteArray(Charsets.UTF_8),
                            )
                        }
                        val removedPatch =
                            TabSplitCollabCodec.buildMarkSentPatch(
                                existing = conflictSplit,
                                debtorId = bobId.toString(),
                                railKindWire = PaymentRailKind.PAYPAL.wire,
                                nowMs = now + 50,
                            )
                        alice.vault.transaction {
                            VipiCollabStore.receiveInTransaction(
                                vault = alice.vault,
                                ref = ConversationRef.Direct(bobId),
                                sender = bobId,
                                incoming = removedPatch,
                            )
                        }
                        val afterRemoved =
                            VipiCollabStore.get(
                                alice.vault,
                                ConversationRef.Group(groupId),
                                conflictSplitId,
                            )
                        assertEquals(
                            "Removed group without group-active must block cross-scope mirror",
                            TabSettlementState.OPEN,
                            TabSplitCollabCodec.settlementState(afterRemoved!!, bobId.toString()),
                        )

                        // 6. Real GroupsControlCrypto: Alice adds Carol -> Bob receives and
                        //    advances membership revision to 3!
                        val threeRoster =
                            GroupSnapshot(
                                id = groupId,
                                title = "Weekend Crew",
                                epoch = 5,
                                state = "active",
                                members =
                                    listOf(
                                        person(alice, owner = true),
                                        person(bob, owner = false),
                                        person(carol, owner = false),
                                    ),
                                invitations = emptyList(),
                            )
                        val addCarol =
                            GroupRosterTransition(
                                actor = aliceId,
                                action = GroupControlAction.ADD,
                                target = carolId,
                                fromRevision = 2,
                                toRevision = 3,
                                serverEpoch = 5,
                                previousMembers =
                                    listOf(
                                        GroupApprovedPerson(aliceId, GroupRole.OWNER),
                                        GroupApprovedPerson(bobId, GroupRole.MEMBER),
                                    ),
                                members =
                                    listOf(
                                        GroupApprovedPerson(aliceId, GroupRole.OWNER),
                                        GroupApprovedPerson(bobId, GroupRole.MEMBER),
                                        GroupApprovedPerson(carolId, GroupRole.MEMBER),
                                    ),
                            )
                        val addCarolFanout =
                            alice.controls.prepare(
                                UUID.randomUUID(),
                                threeRoster,
                                addCarol,
                                now + 60,
                            )
                        bob.controls.receive(
                            incoming(addCarolFanout, alice, bob, "control"),
                            now + 65,
                        )
                        assertEquals(3, bob.membership.current(groupId)?.revision)

                        // 7. Blocked & identity-changed peer rejection in PeerPaymentProfileStore
                        //    + Wave6BChatHooks on real SQLCipher vault!
                        val bobProfile =
                            PeerPaymentProfile(
                                version = 1,
                                revision = 1L,
                                defaultCurrency = "USD",
                                rails = listOf(PaymentRail(PaymentRailKind.VENMO, "bob", "USD")),
                            )
                        val rawProfile = PeerPaymentProfileStore.toJson(bobProfile)
                        alice.vault.transaction {
                            PeerPaymentProfileStore.markIdentityChangeInTransaction(
                                alice.vault,
                                bobId,
                            )
                            Wave6BChatHooks.onDirectReceiveInTransaction(
                                vault = alice.vault,
                                sender = bobId,
                                payload =
                                    JSONObject().put(PeerPaymentProfile.FIELD_NAME, rawProfile),
                                features = ChatFeatures(),
                                nowMs = now + 71,
                            )
                        }
                        assertNull(
                            "Unverified identity-changed peer payment profile must be rejected",
                            PeerPaymentProfileStore.peerProfile(alice.vault, bobId),
                        )

                        // Clearing identity change + trust allows caching; blocking wipes it!
                        alice.vault.transaction {
                            PeerPaymentProfileStore.clearIdentityChangeInTransaction(
                                alice.vault,
                                bobId,
                            )
                            Wave6BChatHooks.onDirectReceiveInTransaction(
                                vault = alice.vault,
                                sender = bobId,
                                payload =
                                    JSONObject().put(PeerPaymentProfile.FIELD_NAME, rawProfile),
                                features = ChatFeatures(),
                                nowMs = now + 72,
                            )
                        }
                        assertNotNull(PeerPaymentProfileStore.peerProfile(alice.vault, bobId))

                        alice.vault.transaction {
                            alice.vault.put("blocked", bobId.toString(), "1".toByteArray())
                            Wave6BChatHooks.onPeerBlockedInTransaction(alice.vault, bobId)
                        }
                        assertNull(
                            "Blocking peer must immediately wipe peer payment profile",
                            PeerPaymentProfileStore.peerProfile(alice.vault, bobId),
                        )
                        alice.vault.transaction {
                            Wave6BChatHooks.onDirectReceiveInTransaction(
                                vault = alice.vault,
                                sender = bobId,
                                payload =
                                    JSONObject().put(PeerPaymentProfile.FIELD_NAME, rawProfile),
                                features = ChatFeatures(),
                                nowMs = now + 73,
                            )
                        }
                        assertNull(
                            "Blocked peer payment profile must remain rejected",
                            PeerPaymentProfileStore.peerProfile(alice.vault, bobId),
                        )
                    }
                }
            }
        } finally {
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                listOf(aliceId, bobId, carolId).forEach {
                    deleteEntry("co.fallsoft.vipi.messages.$it")
                }
            }
        }
    }

    @Test
    fun realMediaCryptographySealOpenTamperDetectionAndHistoryBackupRoundtrip() {
        val root = File(context.cacheDir, "media-backup-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            }
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        try {
            // 1. Real AES-256-GCM MediaCryptography.seal & open + tamper rejection.
            val key = MediaCryptography.freshKey()
            val attachmentId = UUID.randomUUID()
            val plaintext = "Vipi real hardware AES-256-GCM media payload!".repeat(25).toByteArray()
            val mediaDir = File(root, "media").apply { mkdirs() }
            val (part, cipherFile) =
                MediaCryptography.seal(
                    input = ByteArrayInputStream(plaintext),
                    directory = mediaDir,
                    key = key,
                    attachment = attachmentId,
                    role = "original",
                )
            val decryptedFile = File(mediaDir, "plain.bin")
            MediaCryptography.open(cipherFile, decryptedFile, key, attachmentId, part)
            assertArrayEquals(plaintext, decryptedFile.readBytes())

            // Wrong AAD role must fail authentication.
            val wrongRoleFail = runCatching {
                MediaCryptography.open(
                    cipherFile,
                    File(mediaDir, "bad-role.bin"),
                    key,
                    attachmentId,
                    part.copy(role = "thumbnail"),
                )
            }
            assertTrue("Wrong AAD role must fail GCM verification", wrongRoleFail.isFailure)

            // Flipping 1 ciphertext byte must fail SHA-256 / GCM authentication.
            val tampered =
                cipherFile.readBytes().apply {
                    this[size - 1] = (this[size - 1].toInt() xor 1).toByte()
                }
            cipherFile.writeBytes(tampered)
            val tamperFail = runCatching {
                MediaCryptography.open(
                    cipherFile,
                    File(mediaDir, "bad-tamper.bin"),
                    key,
                    attachmentId,
                    part,
                )
            }
            assertTrue("Tampered ciphertext must fail verification", tamperFail.isFailure)

            // 2. Real encrypted HistoryBackupCodec + HistoryBackupStore roundtrip on SQLCipher!
            val backupFile = File(root, "export.vipihistory")
            val password = "pixel6-real-hardware-backup-passphrase"
            MessageVault(isolated, account).use { vault ->
                val core = co.fallsoft.vipi.crypto.MessagingCore(vault)
                val nowMs = System.currentTimeMillis()
                val msgId = UUID.randomUUID()
                core.journal.queue(msgId, peer, "Backup message body", nowMs, nowMs) {
                    3 to ByteArray(32) { 9 }
                }
                core.journal.applyStatus(msgId, "delivered")
                HistoryBackupStore(vault).export(backupFile, password)
                val inspection = HistoryBackupCodec.inspect(backupFile, password, account)
                assertEquals(
                    HistoryBackupCodec.Summary(peers = 1, messages = 1),
                    inspection.summary,
                )
                assertTrue(
                    "Wrong backup password must fail inspection",
                    runCatching {
                        HistoryBackupCodec.inspect(backupFile, "wrong-password", account)
                    }
                        .isFailure,
                )
                assertTrue(
                    "Wrong account UUID must fail backup inspection",
                    runCatching {
                        HistoryBackupCodec.inspect(backupFile, password, UUID.randomUUID())
                    }
                        .isFailure,
                )
            }
        } finally {
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }
}
