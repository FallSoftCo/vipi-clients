package co.fallsoft.vipi.e2e

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.AudioAttributes
import android.net.Uri
import android.util.Base64
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsV2RosterHash
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.immersion.HumanPronunciationBridge
import co.fallsoft.vipi.immersion.OggOpusDecoder
import co.fallsoft.vipi.immersion.PronunciationCdnClient
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.pronunciation.ByteBufferSource
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackMode
import co.fallsoft.vipi.pronunciation.VpackBloomFilter
import co.fallsoft.vipi.pronunciation.VpackBucketKey
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.VpackReader
import co.fallsoft.vipi.speech.PcmSpeechPlayer
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.security.KeyStore
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.signal.libsignal.protocol.groups.GroupCipher
import org.signal.libsignal.protocol.groups.GroupSessionBuilder
import org.signal.libsignal.protocol.message.SenderKeyDistributionMessage

internal data class PronunciationE2EConfig(
    val cdnPort: Int,
    val cdnEndpointAndroid: String,
    val language: String,
    val phrase: String,
    val coreWords: List<String>,
    val longTailWord: String,
    val absentProbeWord: String,
    val bucketCount: Int,
    val longTailBucketHex: String,
    val corePackSha256: String,
    val bloomSha256: String,
    val bloomBitCount: Int,
    val bucketSha256: String,
)

/**
 * Scenario 6 — Live Cross-Platform Universal Groups v2 (`Sender Keys`):
 * 1. Creates fresh `protocolVersion == 2` group on PG16, invites iPhone SE, exercises `POST
 *    /v1/groups/{id}/keys/claim` + pairwise `GroupV2SKDMPayload` via `/skdm`.
 * 2. Broadcasts single-ciphertext `SenderKeyMessage` with `chat_features` reply AND encrypted
 *    attachment backed by a single `GroupMediaGrant`.
 * 3. Receives iPhone SE's bidirectional Sender Key broadcast reply + verifies `/broadcast/ack`.
 * 4. Renames group via compact control (`TITLE_ROTATED`) and verifies epoch-free
 *    `GroupsV2RosterHash` + `membership_revision` parity with iPhone SE before rendezvous.
 * 5. Snapshots pre-removal Sender Key, executes `REMOVE`, verifies key generation increment, and
 *    proves the post-removal ciphertext CANNOT be decrypted by the pre-removal key.
 */
internal suspend fun CrossPlatformLiveE2EDeviceTest.runScenario6GroupsV2(
    app: Context,
    chat: ChatSession,
    groups: GroupsSession,
    vault: MessageVault,
    me: UUID,
    iosId: UUID,
    scaleConfig: GroupsV2ScaleE2EConfig,
): JSONObject {
    log("Scenario 6: Creating dedicated Groups v2 group on PG16 and inviting iPhone SE")
    val created =
        requireNotNull(groups.create("Vipi Groups v2 Live E2E", setOf(iosId))) {
            "Scenario 6 group creation failed: ${groups.notice.orEmpty()}"
        }
    val groupId = created.id
    assertEquals("Groups v2 group must negotiate protocolVersion == 2", 2, created.protocolVersion)
    assertTrue("Groups v2 group must report isV2 == true", created.isV2)

    check(groups.invite(requireNotNull(groups.group(groupId)), iosId)) {
        "Scenario 6 group invite failed: ${groups.notice.orEmpty()}"
    }

    // Wait for iPhone SE to accept invitation (expanding compact v2 summary via ensureFullRoster)
    withTimeout(60_000L) {
        while (groups.group(groupId)?.members?.none { it.id == iosId } != false) {
            delay(400L)
            groups.refresh()
            val cur = groups.group(groupId)
            if (cur != null && (cur.isCompactSummary || cur.members.none { it.id == iosId })) {
                runCatching { groups.v2.ensureFullRoster(cur) }.getOrNull()?.let(groups::put)
            }
        }
    }

    // Exercise live POST /v1/groups/{id}/keys/claim on PG16 explicitly (PQXDH one_time /
    // last_resort_kem)
    val claimed = groups.api.v2.claimGroupKeys(groupId, listOf(iosId to UUID.randomUUID()))
    assertEquals("Expected 1 claimed bundle for iPhone SE", 1, claimed.bundles.size)
    assertTrue("Expected zero skipped claims", claimed.skipped.isEmpty())
    val claimedBundle = claimed.bundles.single()
    val claimHasPqxdhKem =
        claimedBundle.optJSONObject("one_time") != null ||
            claimedBundle.optJSONObject("last_resort_kem") != null
    assertTrue("Claimed bundle must include PQXDH one_time or last_resort_kem", claimHasPqxdhKem)

    val fullAfterJoin =
        groups.v2.ensureFullRoster(requireNotNull(groups.group(groupId))).also(groups::put)
    groups.approveJoin(fullAfterJoin, iosId)
    check(groups.approved(groupId, iosId)) {
        "Scenario 6 approveJoin failed: ${groups.notice.orEmpty()}"
    }
    log("Scenario 6: Approved iPhone SE join in v2 group $groupId. Waiting for SKDM bootstrap")

    // Wait for iPhone SE to receive Pixel 6 SKDM + BootstrapRosterPacket
    withTimeout(60_000L) {
        while (
            chat.messages(iosId).none { !it.outgoing && it.text == "E2E_S6_BOOTSTRAPPED:$groupId" }
        ) {
            delay(350L)
            chat.synchronize()
        }
    }

    // Send anchor broadcast so broadcast #2 carries real chat_features.reply + GroupMediaGrant
    // photo
    val fullBeforeSend =
        groups.v2.ensureFullRoster(requireNotNull(groups.group(groupId))).also(groups::put)
    var anchorMsgId: UUID? = null
    check(
        groups.send(
            group = fullBeforeSend,
            text = "E2E_S6_PIXEL_ANCHOR",
            onCommitted = { anchorMsgId = it.id },
        )
    ) {
        "Scenario 6 anchor broadcast failed: ${groups.notice.orEmpty()}"
    }
    val replyTargetId = requireNotNull(anchorMsgId)

    val photoFile = File(app.cacheDir, "e2e-s6-group-photo.png")
    val bitmap = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(Color.rgb(24, 118, 92))
    val paint = Paint().apply { color = Color.rgb(245, 200, 72) }
    canvas.drawCircle(40f, 30f, 18f, paint)
    FileOutputStream(photoFile).use { out ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
    }
    bitmap.recycle()
    val repo = AttachmentRepository(app, me)
    val photoManifest = repo.prepare(Uri.fromFile(photoFile), AttachmentKind.PHOTO)
    val preparedPhotoFile = repo.openLocal(photoManifest)
    val photoSha =
        try {
            sha256Hex(preparedPhotoFile.readBytes())
        } finally {
            preparedPhotoFile.delete()
        }

    val replyFeatures =
        ChatFeatures(
            reply =
                MessageQuote(
                    message = replyTargetId,
                    sender = me,
                    kind = "text",
                    excerpt = "E2E_S6_PIXEL_ANCHOR",
                )
        )
    check(
        groups.send(
            group = requireNotNull(groups.group(groupId)),
            text = "E2E_S6_PIXEL_BCAST:$photoSha",
            features = replyFeatures,
            attachments = listOf(photoManifest),
        )
    ) {
        "Scenario 6 broadcast with attachment failed: ${groups.notice.orEmpty()}"
    }

    val skMetaAfterSend = requireNotNull(groups.v2.senderKeys.meta(groupId))
    assertTrue(
        "Pixel 6 Sender Key must be distributed to iPhone SE",
        skMetaAfterSend.distributedToDevices.containsKey(iosId),
    )
    log(
        "Scenario 6: Sent Groups v2 broadcast + GroupMediaGrant photo (sha256=$photoSha). " +
            "Waiting for iPhone SE bidirectional Sender Key reply"
    )

    // Wait for iPhone SE's bidirectional Sender Key reply
    var iosReplyMsg: co.fallsoft.vipi.groups.GroupMessage? = null
    withTimeout(60_000L) {
        while (iosReplyMsg == null) {
            delay(400L)
            chat.synchronize()
            groups.group(groupId)?.let { cur ->
                runCatching { groups.v2.syncGroupBroadcasts(cur) }
            }
            iosReplyMsg =
                groups.messages(groupId).firstOrNull {
                    it.sender == iosId &&
                        it.delivery == GroupDelivery.RECEIVED &&
                        it.text == "E2E_S6_IOS_REPLY:$photoSha"
                }
        }
    }
    val verifiedIosReply = requireNotNull(iosReplyMsg)
    val wirePageAfterReply = groups.api.v2.fetchBroadcast(groupId, afterSeq = 0L, limit = 100)
    val iosReplyWire =
        requireNotNull(
            wirePageAfterReply.messages.firstOrNull { it.messageId == verifiedIosReply.id }
        ) {
            "Expected wire broadcast entry for iPhone SE reply ${verifiedIosReply.id}"
        }
    assertEquals(iosId, iosReplyWire.senderId)
    assertTrue(
        "Broadcast ACK cursor must advance to cover iPhone SE reply seq",
        groups.v2.senderKeys.broadcastCursor(groupId) >= iosReplyWire.seq,
    )
    log(
        "Scenario 6: Received iPhone SE Sender Key reply seq=${iosReplyWire.seq} " +
            "senderDevice=${iosReplyWire.senderDeviceId}. Performing compact control rename"
    )

    // Compact Control: Admin rename -> TITLE_ROTATED + epoch-free GroupsV2RosterHash parity
    val renamedTitle = "Vipi Groups v2 Renamed E2E"
    val fullBeforeRename =
        groups.v2.ensureFullRoster(requireNotNull(groups.group(groupId))).also(groups::put)
    check(groups.rename(fullBeforeRename, renamedTitle)) {
        "Scenario 6 group rename failed: ${groups.notice.orEmpty()}"
    }
    val renamedSnap = requireNotNull(groups.group(groupId))
    assertEquals(renamedTitle, renamedSnap.title)

    val approvedAfterRename = requireNotNull(groups.membership.current(groupId))
    val pixelRev = approvedAfterRename.revision
    assertTrue("Expected membership_revision >= 3 after rename, got $pixelRev", pixelRev >= 3)
    val pixelRosterHash =
        GroupsV2RosterHash.compute(
            approvedAfterRename.toV2Roster(
                epoch = renamedSnap.epoch,
                maxMembers = renamedSnap.maxMembers,
            )
        )
    log(
        "Scenario 6: Renamed v2 group (rev=$pixelRev, roster_hash=$pixelRosterHash). " +
            "Waiting for iPhone SE roster echo rendezvous before REMOVE"
    )

    // Rendezvous: Wait for iPhone SE to sync rename and echo its computed revision + roster_hash
    var iosEchoText: String? = null
    withTimeout(60_000L) {
        while (iosEchoText == null) {
            delay(400L)
            chat.synchronize()
            groups.group(groupId)?.let { cur ->
                runCatching { groups.v2.syncGroupBroadcasts(cur) }
            }
            iosEchoText =
                groups
                    .messages(groupId)
                    .firstOrNull {
                        it.sender == iosId &&
                            it.delivery == GroupDelivery.RECEIVED &&
                            it.text.startsWith("E2E_S6_ROSTER_ECHO:")
                    }
                    ?.text
        }
    }
    assertEquals(
        "iPhone SE must echo exact identical revision and GroupsV2RosterHash",
        "E2E_S6_ROSTER_ECHO:$pixelRev:$pixelRosterHash",
        iosEchoText,
    )

    // Part A: 55-Member Live PG16 Group Fan-Out (>50 /keys/claim chunking + last_resort_kem +
    // MENTIONS)
    val scale55Proof = runScenario6PartAScale55(chat, groups, iosId, groupId, scaleConfig)

    // Part B (first half): Live Forward-Secrecy REMOVE Rotation Proof across 55 -> 54 members
    val preMeta = requireNotNull(groups.v2.senderKeys.meta(groupId))
    val oldKeyGeneration = preMeta.keyGeneration
    val prePrepared = groups.v2.senderKeys.ensureLocalSenderKey(groupId, System.currentTimeMillis())
    assertFalse("Pre-removal Sender Key must already exist without rotating", prePrepared.rotated)

    val snapshotAccountId = UUID.randomUUID()
    val preRemovalSnapshotDecrypted: Boolean
    val postRemovalRejectedByOldKey: Boolean
    val preRemovalSeq: Long
    val postRemovalSeq: Long
    val newKeyGeneration: Int
    val removedPeerExcluded: Boolean
    val postRemovalDistributedCount: Int
    val postRemovalCiphertextB64: String

    try {
        MessageVault(app, snapshotAccountId).use { snapVault ->
            val snapCore = MessagingCore(snapVault)
            val pixelSenderAddr = GroupsV2SenderKeys.senderAddress(me)
            snapVault.transaction {
                GroupSessionBuilder(snapCore.store)
                    .process(pixelSenderAddr, SenderKeyDistributionMessage(prePrepared.skdmBytes))
            }

            // Prove snapshot decrypts a REAL live pre-removal wire SenderKeyMessage!
            val beforeProbeSeq =
                groups.api.v2.fetchBroadcast(groupId, afterSeq = 0L, limit = 100).latestSeq
            val fullBeforeProbe = syncFullV2Snapshot(groups, groupId)
            check(groups.send(fullBeforeProbe, "E2E_S6_PRE_REMOVAL_PROBE", silent = true)) {
                "Pre-removal probe broadcast failed: ${groups.notice.orEmpty()}"
            }
            val preProbePage =
                groups.api.v2.fetchBroadcast(groupId, afterSeq = beforeProbeSeq, limit = 50)
            val preProbeItem =
                requireNotNull(
                    preProbePage.messages.lastOrNull { it.senderId == me && it.kind == "message" }
                ) {
                    "Pre-removal probe wire broadcast missing"
                }
            preRemovalSeq = preProbeItem.seq
            val preClearBytes = snapVault.transaction {
                GroupCipher(snapCore.store, pixelSenderAddr).decrypt(preProbeItem.ciphertextBytes())
            }
            val preClearText = String(preClearBytes, Charsets.UTF_8)
            assertTrue(
                "Pre-removal snapshot must decrypt pre-removal probe ciphertext",
                preClearText.contains("E2E_S6_PRE_REMOVAL_PROBE"),
            )
            preRemovalSnapshotDecrypted = true

            // Execute REMOVE -> rotates local Sender Key and excludes iPhone SE
            val fullBeforeRemove = syncFullV2Snapshot(groups, groupId)
            check(groups.change(fullBeforeRemove, "DELETE", "/members/$iosId")) {
                "Scenario 6 REMOVE mutation failed: ${groups.notice.orEmpty()}"
            }

            // Send post-removal secret broadcast under the newly rotated Sender Key
            val fullAfterRemove = syncFullV2Snapshot(groups, groupId)
            check(groups.send(fullAfterRemove, "E2E_S6_POST_REMOVAL_SECRET", silent = true)) {
                "Post-removal broadcast failed: ${groups.notice.orEmpty()}"
            }

            val postMeta = requireNotNull(groups.v2.senderKeys.meta(groupId))
            newKeyGeneration = postMeta.keyGeneration
            removedPeerExcluded = iosId !in postMeta.distributedToDevices
            postRemovalDistributedCount = postMeta.distributedToDevices.size
            assertTrue(
                "Sender Key generation must increment on REMOVE ($newKeyGeneration > $oldKeyGeneration)",
                newKeyGeneration > oldKeyGeneration,
            )
            assertTrue(
                "Removed iPhone SE must NOT be in post-removal distributedToDevices",
                removedPeerExcluded,
            )
            assertEquals(
                "Post-removal rotated SKDM must distribute to all 53 remaining peers",
                scaleConfig.seededPeerCount,
                postRemovalDistributedCount,
            )

            val postPage =
                groups.api.v2.fetchBroadcast(groupId, afterSeq = preRemovalSeq, limit = 50)
            val postItem =
                requireNotNull(
                    postPage.messages.lastOrNull { it.senderId == me && it.kind == "message" }
                ) {
                    "Post-removal wire broadcast missing"
                }
            postRemovalSeq = postItem.seq
            assertTrue(
                "post_removal_seq ($postRemovalSeq) must be > pre_removal_seq ($preRemovalSeq)",
                postRemovalSeq > preRemovalSeq,
            )

            // Prove genuine cryptographic forward secrecy: pre-removal snapshot CANNOT decrypt!
            val postCtBytes = postItem.ciphertextBytes()
            val oldKeyResult = runCatching {
                snapVault.transaction {
                    GroupCipher(snapCore.store, pixelSenderAddr).decrypt(postCtBytes)
                }
            }
            assertTrue(
                "Pre-removal Sender Key snapshot MUST fail to decrypt post-removal ciphertext!",
                oldKeyResult.isFailure,
            )
            postRemovalRejectedByOldKey = true
            postRemovalCiphertextB64 = Base64.encodeToString(postCtBytes, Base64.NO_WRAP)
        }
    } finally {
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$snapshotAccountId")
            }
        }
        runCatching {
            File(app.noBackupFilesDir, "messages/$snapshotAccountId").deleteRecursively()
        }
    }

    // Deliver the rotated post-removal wire ciphertext via 1:1 DM so physical iPhone SE ITSELF
    // attempts LibSignal groupDecrypt with its real pre-kick Sender Key and proves rejection!
    chat.sendWithFeatures(
        "E2E_S6_POST_KICK_CT:${groupId.toString().lowercase(Locale.ROOT)}:$postRemovalCiphertextB64",
        iosId,
        ChatFeatures.EMPTY,
        silent = true,
    )
    chat.synchronize()

    // Parts B (Re-Invite), C (Voluntary leaveV2 -> Re-Invite), and D (3rd Admin DELETE /v1/me)
    val reinviteAndAdminDeleteProof =
        runScenario6PartsBCDReinviteAndAdminDelete(
            chat = chat,
            groups = groups,
            vault = vault,
            iosId = iosId,
            groupId = groupId,
            scale = scaleConfig,
        )

    log(
        "Scenario 6 PASSED: v2 group=$groupId rev=$pixelRev roster_hash=$pixelRosterHash " +
            "key_gen=$oldKeyGeneration->$newKeyGeneration post_seq=$postRemovalSeq " +
            "scale55_ms=${scale55Proof.getLong("pixel_chunked_skdm_and_broadcast_ms")}"
    )

    return JSONObject()
        .put("group_id", groupId.toString().lowercase(Locale.ROOT))
        .put("protocol_version", 2)
        .put("keys_claim_bundles", claimed.bundles.size)
        .put("keys_claim_has_pqxdh_kem", claimHasPqxdhKem)
        .put("skdm_exchanged", true)
        .put("broadcast_reply_target_id", replyTargetId.toString().lowercase(Locale.ROOT))
        .put("broadcast_attachment_sha256", photoSha)
        .put("ios_reply_received", true)
        .put("ios_reply_sender_id", iosReplyWire.senderId.toString().lowercase(Locale.ROOT))
        .put(
            "ios_reply_sender_device_id",
            iosReplyWire.senderDeviceId.toString().lowercase(Locale.ROOT),
        )
        .put("ios_reply_text", verifiedIosReply.text)
        .put("renamed_title", renamedTitle)
        .put("membership_revision", pixelRev)
        .put("roster_hash", pixelRosterHash)
        .put("pre_removal_key_generation", oldKeyGeneration)
        .put("post_removal_key_generation", newKeyGeneration)
        .put("pre_removal_seq", preRemovalSeq)
        .put("post_removal_seq", postRemovalSeq)
        .put("pre_removal_snapshot_decrypted_pre_probe", preRemovalSnapshotDecrypted)
        .put("post_removal_ciphertext_rejected_by_old_key", postRemovalRejectedByOldKey)
        .put("removed_peer_excluded_from_distribution", removedPeerExcluded)
        .put("post_removal_distributed_peer_count", postRemovalDistributedCount)
        .put("scale55", scale55Proof)
        .put("reinvite_and_admin_delete", reinviteAndAdminDeleteProof)
}

/**
 * Scenario 7 — Live Cross-Platform Native Human Pronunciation:
 * 1. Downloads Stage 1 Core Pack + non-power-of-2 `VBF1` Bloom filter from live loopback CDN.
 * 2. Verifies zero-copy mmap `VpackReader.openVerified`, phrase/word hits, and long-tail absence.
 * 3. Verifies non-power-of-2 Bloom (`bit_count == 2040`) positive & negative queries.
 * 4. Performs live unauthenticated Stage 2 `k ~= 100` CDN bucket fetch + hardware `OggOpusDecoder`
 *    decoding to 24 kHz mono PCM.
 * 5. Exercises all 6 taps of the 1-tap degrading cycle on `"buenos días"` and plays real human
 *    normal (`1.0x`) + slow (`0.78x`, pitch-preserved `PlaybackParams`) through `PcmSpeechPlayer`.
 */
internal suspend fun CrossPlatformLiveE2EDeviceTest.runScenario7Pronunciation(
    app: Context,
    pron: PronunciationE2EConfig,
): JSONObject {
    log("Scenario 7: Starting live Pronunciation CDN E2E against ${pron.cdnEndpointAndroid}")
    val pronCoreRoot =
        File(app.noBackupFilesDir, "pron-e2e-${UUID.randomUUID()}").apply { mkdirs() }
    val pronCacheRoot = File(app.cacheDir, "pron-e2e-${UUID.randomUUID()}").apply { mkdirs() }

    try {
        val cdnClient =
            PronunciationCdnClient(
                baseUrl = pron.cdnEndpointAndroid,
                allowCleartextLoopback = true,
            )
        val store =
            PronunciationStoreInstance(
                noBackupFilesDir = pronCoreRoot,
                cacheDir = pronCacheRoot,
                cdnClient = cdnClient,
                isOfflineOnlyProvider = { false },
            )

        // 1. Download Stage 1 Core Pack + VBF1 Bloom filter from live loopback CDN
        store.downloadCorePackFromCdn(pron.language)
        val coreFile = store.corePackFile(pron.language)
        assertTrue("Stage 1 Core Pack file must exist on disk", coreFile.isFile)
        val actualCoreSha = sha256Hex(coreFile.readBytes())
        assertEquals(
            "Stage 1 Core Pack SHA-256 must match catalog",
            pron.corePackSha256,
            actualCoreSha,
        )

        // 2. Verify zero-copy mmap openVerified on installed Stage 1 pack
        val zeroCopyReader =
            FileChannel.open(coreFile.toPath(), StandardOpenOption.READ).use { ch ->
                val mapped = ch.map(FileChannel.MapMode.READ_ONLY, 0L, ch.size())
                VpackReader.openVerified(ByteBufferSource(mapped))
            }
        assertEquals(VpackPackKind.CORE, zeroCopyReader.header.packKind)
        val phraseFound = zeroCopyReader.lookup(pron.phrase) != null
        val coreWordsFound = pron.coreWords.all { zeroCopyReader.lookup(it) != null }
        val longTailAbsentInStage1 = zeroCopyReader.lookup(pron.longTailWord) == null
        assertTrue("Stage 1 Core Pack must contain phrase '${pron.phrase}'", phraseFound)
        assertTrue("Stage 1 Core Pack must contain all core words", coreWordsFound)
        assertTrue(
            "Long-tail word '${pron.longTailWord}' must NOT be in Stage 1 Core Pack",
            longTailAbsentInStage1,
        )

        // 3. Verify installed non-power-of-2 VBF1 Bloom filter
        val bloomFile = store.bloomFile(pron.language)
        assertTrue("VBF1 Bloom filter file must exist on disk", bloomFile.isFile)
        val bloomBytes = bloomFile.readBytes()
        assertEquals(pron.bloomSha256, sha256Hex(bloomBytes))
        val bloom = VpackBloomFilter.parse(bloomBytes)
        assertEquals(
            "Bloom bit_count must match non-power-of-2 fixture",
            pron.bloomBitCount,
            bloom.bitCount,
        )
        val bloomPositive = bloom.mightContain(pron.language, pron.longTailWord)
        val bloomNegative = !bloom.mightContain(pron.language, pron.absentProbeWord)
        assertTrue("Bloom must return true for '${pron.longTailWord}'", bloomPositive)
        assertTrue("Bloom must return false for '${pron.absentProbeWord}'", bloomNegative)

        // 4. Live Stage 2 k ~= 100 CDN bucket fetch + hardware Ogg Opus decode
        val computedBucketHex =
            VpackBucketKey.bucketHex(pron.language, pron.longTailWord, pron.bucketCount)
        assertEquals(pron.longTailBucketHex, computedBucketHex)
        val stage2Resolved =
            requireNotNull(
                store.lookupTerm(pron.language, pron.longTailWord, allowNetwork = true)
            ) {
                "Stage 2 lookup failed for '${pron.longTailWord}'"
            }
        assertEquals(VpackPackKind.BUCKET, stage2Resolved.packKind)
        val bucketFile = store.bucketFile(pron.language, computedBucketHex)
        assertTrue("Stage 2 cached bucket file must exist on disk", bucketFile.isFile)
        val actualBucketSha = sha256Hex(bucketFile.readBytes())
        assertEquals(pron.bucketSha256, actualBucketSha)

        val stage2OpusBytes = stage2Resolved.clips.first().audioBytes
        val stage2Pcm24k =
            withContext(Dispatchers.Default) { OggOpusDecoder.decodeToPcm24k(stage2OpusBytes) }
        val peak = stage2Pcm24k.maxOfOrNull { abs(it.toInt()) } ?: 0
        assertTrue(
            "Decoded Stage 2 PCM must have > 1000 frames, got ${stage2Pcm24k.size}",
            stage2Pcm24k.size > 1_000,
        )
        assertTrue("Decoded Stage 2 PCM must be non-silent (peak=$peak)", peak > 500)
        log(
            "Scenario 7: Stage 2 bucket $computedBucketHex fetched & decoded on Pixel 6 " +
                "(${stage2Pcm24k.size} frames @ ${OggOpusDecoder.TARGET_SAMPLE_RATE} Hz, peak=$peak)"
        )

        // 5. Full 6-tap 1-tap degrading human-first playback cycle + real AudioTrack playback!
        var nowMs = 50_000L
        val bridge =
            HumanPronunciationBridge(
                store = store,
                decoder = OggOpusDecoder,
                clockMs = { nowMs },
            )
        val targetId = "e2e-s7-cycle"
        val cycleModes = ArrayList<String>(6)
        val attrs =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

        var normalPlayedFrames = 0L
        var slowPlayedFrames = 0L
        var slowRateObserved = 0f
        var slowPlaybackParamsApplied = false

        repeat(6) { step ->
            val planned =
                requireNotNull(
                    bridge.planNextTap(
                        context = app,
                        targetId = targetId,
                        pieceTexts = listOf(pron.phrase),
                        language = pron.language,
                        hasNeuralTts = true,
                        allowNetwork = false,
                    )
                ) {
                    "Missing cycle decision at tap $step"
                }
            val mode = planned.decision.cycleDecision.mode
            cycleModes.add(mode.wire)

            if (mode == PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL && step == 0) {
                val rendered =
                    requireNotNull(
                        bridge.synthesizePiece(planned.piecePlans.single(), planned.decision)
                    )
                withContext(Dispatchers.IO) {
                    PcmSpeechPlayer(24_000, 1, attrs, playbackSpeed = 1.0f).use { player ->
                        var started = false
                        player.append(rendered.wave) { started = true }
                        assertTrue("Pixel 6 normal human playback must start", started)
                        player.finish()
                        normalPlayedFrames = player.playedFrames
                    }
                }
                assertTrue("Normal AudioTrack must advance frames", normalPlayedFrames > 0L)
            } else if (mode == PronunciationPlaybackMode.HUMAN_WORDS_NORMAL) {
                val stitched =
                    requireNotNull(
                        bridge.synthesizePiece(planned.piecePlans.single(), planned.decision)
                    )
                assertEquals(2, stitched.humanWordCount)
                assertTrue(stitched.wave.samples.isNotEmpty())
            } else if (mode == PronunciationPlaybackMode.HUMAN_SLOW) {
                val slowRendered =
                    requireNotNull(
                        bridge.synthesizePiece(planned.piecePlans.single(), planned.decision)
                    )
                slowRateObserved = planned.decision.playbackRate
                withContext(Dispatchers.IO) {
                    PcmSpeechPlayer(24_000, 1, attrs, playbackSpeed = slowRateObserved).use {
                        slowPlayer ->
                        slowPlaybackParamsApplied = slowPlayer.playbackParamsApplied
                        slowPlayer.append(slowRendered.wave) {}
                        slowPlayer.finish()
                        slowPlayedFrames = slowPlayer.playedFrames
                    }
                }
                assertTrue(
                    "Pixel 6 AudioTrack must apply 0.78x PlaybackParams",
                    slowPlaybackParamsApplied,
                )
                assertTrue("Slow AudioTrack must advance frames", slowPlayedFrames > 0L)
            }

            bridge.onPlaybackEnded(targetId)
            nowMs += 300L
        }

        val expectedCycle =
            listOf(
                "human_phrase_normal",
                "human_words_normal",
                "human_slow",
                "neural_tts_normal",
                "neural_tts_slow",
                "human_phrase_normal",
            )
        assertEquals("6-tap degrading cycle modes must match exactly", expectedCycle, cycleModes)
        log(
            "Scenario 7 PASSED: Stage 1 + Bloom(${bloom.bitCount}) + Stage 2($computedBucketHex) + " +
                "6-tap cycle + real AudioTrack playback (normalFrames=$normalPlayedFrames, " +
                "slowFrames=$slowPlayedFrames, slowRate=$slowRateObserved)"
        )

        return JSONObject()
            .put("stage1_open_verified", true)
            .put("core_pack_sha256", actualCoreSha)
            .put("stage1_phrase_found", phraseFound)
            .put("stage1_core_words_found", coreWordsFound)
            .put("stage1_long_tail_absent", longTailAbsentInStage1)
            .put("bloom_bit_count", bloom.bitCount)
            .put("bloom_positive_for_long_tail", bloomPositive)
            .put("bloom_negative_for_absent_probe", bloomNegative)
            .put("stage2_bucket_hex", computedBucketHex)
            .put("stage2_bucket_sha256", actualBucketSha)
            .put("stage2_decoded_frames", stage2Pcm24k.size)
            .put("stage2_sample_rate", OggOpusDecoder.TARGET_SAMPLE_RATE)
            .put("cycle_modes", JSONArray(cycleModes))
            .put("normal_playback_succeeded", normalPlayedFrames > 0L)
            .put("normal_played_frames", normalPlayedFrames)
            .put("slow_playback_succeeded", slowPlayedFrames > 0L)
            .put("slow_played_frames", slowPlayedFrames)
            .put("slow_playback_rate", slowRateObserved.toDouble())
            .put("slow_playback_params_applied", slowPlaybackParamsApplied)
    } finally {
        pronCoreRoot.deleteRecursively()
        pronCacheRoot.deleteRecursively()
    }
}
