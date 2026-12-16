package co.fallsoft.vipi

import android.view.View
import co.fallsoft.vipi.app.resolveCatalogNoticeLinks
import co.fallsoft.vipi.chat.filterCancelledCallSignals
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.groups.BroadcastDecryptResult
import co.fallsoft.vipi.groups.CompactGroupControl
import co.fallsoft.vipi.groups.CompactGroupControlAction
import co.fallsoft.vipi.groups.CompactGroupControlDelta
import co.fallsoft.vipi.groups.GroupsV2CryptoBackend
import co.fallsoft.vipi.groups.GroupsV2Member
import co.fallsoft.vipi.groups.GroupsV2Role
import co.fallsoft.vipi.groups.GroupsV2RosterHash
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.groups.QuarantinedBroadcast
import co.fallsoft.vipi.groups.enqueuePendingV2ControlInTransaction
import co.fallsoft.vipi.groups.listPendingV2Controls
import co.fallsoft.vipi.immersion.BrowserBridgeInbound
import co.fallsoft.vipi.immersion.HumanSpeechDsp
import co.fallsoft.vipi.immersion.ImmersionBidiText
import co.fallsoft.vipi.immersion.ImmersionBrowserBridge
import co.fallsoft.vipi.immersion.PronunciationCdnClient
import co.fallsoft.vipi.immersion.PronunciationStoreInstance
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.MediaMetadataStripper
import co.fallsoft.vipi.media.VoiceCallAudioMuteState
import co.fallsoft.vipi.notifications.VipiMessagingService
import co.fallsoft.vipi.pronunciation.ByteArraySource
import co.fallsoft.vipi.pronunciation.PronunciationCatalogParser
import co.fallsoft.vipi.pronunciation.VpackBloomFilter
import co.fallsoft.vipi.pronunciation.VpackBucketKey
import co.fallsoft.vipi.pronunciation.VpackCrc32c
import co.fallsoft.vipi.pronunciation.VpackLicense
import co.fallsoft.vipi.pronunciation.VpackPackKind
import co.fallsoft.vipi.pronunciation.VpackReader
import co.fallsoft.vipi.transport.CallAudioArbitration
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM unit tests covering Round-3 Audit app-layer security, crash, privacy & parity fixes:
 * - A-P1-1: Large-group TOFU auto-accept protection for 1:1 contacts & alerts
 * - A-P1-5: Groups v2 quarantine control preservation & durable control outbox
 * - B-P0-1 / B-P1-2 / B-P1-4 / B-P1-6: Mute state preservation, call signal batch cancellation,
 *   audio arbitration hooks, FCM call-urgency push handling
 * - C-P0-1 / C-P0-2 / C-P1-5: Bridge size/block/requestId/rate guards, temp-file hygiene, sanitized
 *   filenames
 * - E-P1-4: Shallow-immersion Bidi isolates & dominant-language base direction
 * - F-P1-2 / F-P2-2 / F-P2-4: Live loopback catalog reconciliation (`pack_rev`/`sha256`/
 *   `bloom.sha256`/`num_buckets`), cold-start Audio Credits fallback, `-18.5 dBFS` active RMS
 */
class Audit3AppFixesUnitTest {
    private fun quarantineOnlyBackend(): GroupsV2CryptoBackend =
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

    @Test
    fun aP1_1_largeGroupAutoAcceptNeverOverridesProtected1to1ContactsOrAlerts() {
        val peer = UUID.randomUUID()
        val peerKey = peer.toString()
        val protectedMarkers =
            listOf(
                "identity-verification" to peerKey,
                "thread" to peerKey,
                "history" to "$peerKey/000001",
                "accepted-peer" to peerKey,
                "peer-has-outgoing" to peerKey,
                "invited-thread" to peerKey,
                "identity-change" to peerKey,
                "pending-recovery" to peerKey,
                "peer-recovery-needed" to peerKey,
            )

        val emptyVault = TestVaultStore()
        assertFalse(
            "Unknown brand-new group peer should not be marked protected",
            emptyVault.transaction {
                SignalKeys.isProtectedFromLargeGroupAutoAcceptInTransaction(emptyVault, peer)
            },
        )

        for ((kind, id) in protectedMarkers) {
            val vault = TestVaultStore()
            vault.seedRaw(kind, id, byteArrayOf(1))
            assertTrue(
                "Expected peer with ($kind, $id) to be protected from large-group auto-accept",
                vault.transaction {
                    SignalKeys.isProtectedFromLargeGroupAutoAcceptInTransaction(vault, peer)
                },
            )
        }
    }

    @Test
    fun aP1_5_quarantineNeverEvictsControlEntriesAndControlOutboxPersistsInOrder() {
        val vault = TestVaultStore()
        val senderKeys = GroupsV2SenderKeys(vault, quarantineOnlyBackend())
        val groupId = UUID.randomUUID()
        val senderId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()

        // Seed 1 critical control at seq=1, then fill remaining slots with regular messages.
        val controlItem =
            QuarantinedBroadcast(
                groupId = groupId,
                seq = 1L,
                messageId = UUID.randomUUID(),
                senderId = senderId,
                senderDeviceId = deviceId,
                epoch = 1,
                kind = "control",
                cipherType = 1,
                ciphertextB64 = "Y29udHJvbA==",
                attachmentIds = emptyList(),
                silent = true,
                createdAtMs = 1_000L,
                quarantinedAtMs = 1_000L,
            )
        senderKeys.quarantineBroadcast(controlItem)

        val totalToAdd = GroupsV2SenderKeys.MAX_QUARANTINED_PER_GROUP + 10
        for (i in 2..totalToAdd) {
            senderKeys.quarantineBroadcast(
                QuarantinedBroadcast(
                    groupId = groupId,
                    seq = i.toLong(),
                    messageId = UUID.randomUUID(),
                    senderId = senderId,
                    senderDeviceId = deviceId,
                    epoch = 1,
                    kind = "message",
                    cipherType = 1,
                    ciphertextB64 = "bXNn",
                    attachmentIds = emptyList(),
                    silent = false,
                    createdAtMs = 1_000L + i,
                    quarantinedAtMs = 1_000L + i,
                )
            )
        }

        val remaining = senderKeys.allQuarantined(groupId)
        assertEquals(GroupsV2SenderKeys.MAX_QUARANTINED_PER_GROUP, remaining.size)
        assertTrue(
            "Oldest kind == control entry MUST never be evicted by message flood",
            remaining.any { it.seq == 1L && it.kind == "control" },
        )

        // Durable control outbox preserves revision ordering atomically inside vault transaction.
        val targetA = UUID.randomUUID()
        val targetB = UUID.randomUUID()
        val gid = groupId.toString()
        val owner = GroupsV2Member(senderId.toString(), GroupsV2Role.OWNER)
        val addedMember = GroupsV2Member(targetA.toString(), GroupsV2Role.MEMBER)
        val h1 = GroupsV2RosterHash.compute(gid, 1, listOf(owner))
        val h2 = GroupsV2RosterHash.compute(gid, 2, listOf(owner, addedMember))
        val h3 = GroupsV2RosterHash.compute(gid, 3, listOf(owner, addedMember))
        val c3 =
            CompactGroupControl(
                groupId = gid,
                action = CompactGroupControlAction.TITLE_ROTATED,
                epoch = 2,
                fromRevision = 2,
                toRevision = 3,
                prevRosterHash = h2,
                nextRosterHash = h3,
                delta = CompactGroupControlDelta(titleRotated = true),
                actorId = senderId.toString(),
            )
        val c2 =
            CompactGroupControl(
                groupId = gid,
                action = CompactGroupControlAction.ADD,
                epoch = 2,
                fromRevision = 1,
                toRevision = 2,
                prevRosterHash = h1,
                nextRosterHash = h2,
                delta = CompactGroupControlDelta(added = listOf(addedMember)),
                actorId = senderId.toString(),
            )
        vault.transaction {
            enqueuePendingV2ControlInTransaction(vault, groupId, c3, setOf(targetB), 2_000L)
            enqueuePendingV2ControlInTransaction(vault, groupId, c2, setOf(targetA), 1_500L)
        }
        val pending = listPendingV2Controls(vault, groupId)
        assertEquals(listOf(2, 3), pending.map { it.control.toRevision })
        assertEquals(setOf(targetA), pending[0].bootstrapTargets)
        assertEquals(setOf(targetB), pending[1].bootstrapTargets)
    }

    @Test
    fun bP0_1_and_bP1_2_and_bP1_4_and_bP1_6_callingMuteGlareCancellationAndPushHandling() {
        // B-P0-1: Mute state preserves initialMuted across startOutgoingCall reset.
        val muteState = VoiceCallAudioMuteState()
        muteState.reset(answeredOrOutgoing = true, initialMuted = true)
        assertTrue(muteState.userMuted)
        assertFalse(muteState.isMicEnabled)
        assertFalse(muteState.isRemotePlayoutMuted)

        muteState.reset(answeredOrOutgoing = true, initialMuted = false)
        assertFalse(muteState.userMuted)
        assertTrue(muteState.isMicEnabled)

        // B-P1-2: Same-batch OFFER + HANGUP cancels ringing for that (peer, callId), keeping
        // others.
        val peer = UUID.randomUUID()
        val cancelledOffer =
            CallSignalPayload(
                callId = "call-cancelled",
                type = CallSignalType.OFFER,
                sentAtMs = 10_000L,
                sdp = "v=0",
            )
        val matchingHangup =
            CallSignalPayload(
                callId = "call-cancelled",
                type = CallSignalType.HANGUP,
                sentAtMs = 10_500L,
                reason = CallEndReason.COMPLETED,
            )
        val liveOffer =
            CallSignalPayload(
                callId = "call-live",
                type = CallSignalType.OFFER,
                sentAtMs = 11_000L,
                sdp = "v=0",
            )
        val filtered =
            filterCancelledCallSignals(
                listOf(peer to cancelledOffer, peer to matchingHangup, peer to liveOffer),
                activeCallKey = null,
            )
        assertEquals(listOf("call-live"), filtered.map { it.second.callId })

        // If call-cancelled was ALREADY active, its HANGUP must still be delivered to tear it down.
        val filteredWithActive =
            filterCancelledCallSignals(
                listOf(peer to matchingHangup),
                activeCallKey = peer to "call-cancelled",
            )
        assertEquals(1, filteredWithActive.size)

        // B-P1-6: FCM push filter accepts urgency=call / call_cancel / normal and rejects junk.
        assertTrue(VipiMessagingService.shouldHandlePushData(mapOf("kind" to "inbox_changed")))
        assertTrue(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "urgency" to "call")
            )
        )
        assertTrue(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "urgency" to "call_cancel")
            )
        )
        assertTrue(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "urgency" to "normal")
            )
        )
        assertFalse(VipiMessagingService.shouldHandlePushData(mapOf("kind" to "other")))
        assertFalse(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "urgency" to "unknown")
            )
        )
        assertFalse(
            VipiMessagingService.shouldHandlePushData(
                mapOf("kind" to "inbox_changed", "extra" to "1")
            )
        )

        // B-P1-4 / B-P2-3: CallAudioArbitration tracks active call state & triggers TTS stop hooks.
        var ttsStopped = 0
        val owner = Any()
        CallAudioArbitration.registerTtsStopHook(owner) { ttsStopped++ }
        try {
            CallAudioArbitration.setVoiceCallActive(true)
            assertTrue(CallAudioArbitration.isVoiceCallActive)
            // Activating a call automatically fires registered TTS stop hooks (B-P1-4).
            assertEquals(1, ttsStopped)
            CallAudioArbitration.stopAllTts()
            assertEquals(2, ttsStopped)
        } finally {
            CallAudioArbitration.setVoiceCallActive(false)
            CallAudioArbitration.unregisterTtsStopHook(owner)
        }
        assertFalse(CallAudioArbitration.isVoiceCallActive)
    }

    @Test
    fun cP0_1_and_cP0_2_and_cP1_5_bridgeHardeningTempHygieneAndSanitizedNames() {
        // C-P0-1: Sanitized generic filenames never expose source camera/gallery filenames.
        assertEquals("photo.jpg", MediaMetadataStripper.sanitizedFilename(AttachmentKind.PHOTO))
        assertEquals("video.mp4", MediaMetadataStripper.sanitizedFilename(AttachmentKind.VIDEO))
        assertEquals("voice.m4a", MediaMetadataStripper.sanitizedFilename(AttachmentKind.VOICE))

        // C-P1-5: Plaintext temp sweep pattern covers every transient file prefix/suffix.
        val uuid = UUID.randomUUID().toString()
        for (tempName in
            listOf(
                "$uuid.1700000000000.verified",
                "play-12345.verified",
                "inspect-999.private",
                "play-999.m4a",
                "capture-12345.jpg",
                "strip-abc.mp4",
                "raw-xyz.jpg",
            )) {
            assertTrue(
                "Expected temp pattern match: $tempName",
                AttachmentRepository.isPlaintextTempFile(tempName),
            )
        }
        for (keepName in listOf("$uuid.enc", "thumb-$uuid.jpg", "manifest.json")) {
            assertFalse(
                "Must not match non-temp file: $keepName",
                AttachmentRepository.isPlaintextTempFile(keepName),
            )
        }

        // C-P0-2: parseInbound rejects >256 KiB JSON payloads.
        val oversized =
            "{\"type\":\"speechText\",\"requestId\":\"r1\",\"text\":\"" +
                "a".repeat(263_000) +
                "\"}"
        assertNull(ImmersionBrowserBridge.parseInbound(oversized))

        // C-P0-2: parseInbound strips b* / block segments (no innerHTML block-slot path).
        val segJson =
            JSONObject()
                .put("type", "translateBatch")
                .put("batchId", "batch-1")
                .put("mode", "shallow")
                .put("sourceLanguage", "en")
                .put("targetLanguage", "es")
                .put(
                    "segments",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("id", "b0")
                                .put("text", "<b>evil</b>")
                                .put("kind", "block")
                        )
                        .put(
                            JSONObject()
                                .put("id", "t1")
                                .put("text", "Hello world")
                                .put("kind", "textNode")
                        ),
                )
                .toString()
        val parsedBatch =
            ImmersionBrowserBridge.parseInbound(segJson) as BrowserBridgeInbound.TranslateBatch
        assertEquals(listOf("t1"), parsedBatch.segments.map { it.id })

        // C-P0-2: parseInbound enforces 4 KiB per-paragraph and 64 KiB aggregate reader caps.
        val hugeParagraphs = JSONArray()
        for (i in 0 until 30) {
            hugeParagraphs.put(
                JSONObject()
                    .put("id", "r_$i")
                    .put("kind", "paragraph")
                    .put("text", "p".repeat(6_000))
            )
        }
        val readerJson =
            JSONObject()
                .put("type", "readerArticle")
                .put("requestId", "req-1")
                .put("title", "Title")
                .put("byline", "")
                .put("paragraphs", hugeParagraphs)
                .toString()
        val parsedReader =
            ImmersionBrowserBridge.parseInbound(readerJson)
                as BrowserBridgeInbound.ReaderArticleResult
        val paragraphs = parsedReader.article.paragraphs
        assertTrue(paragraphs.isNotEmpty())
        assertTrue(
            "Each paragraph must be <= 4 KiB UTF-8",
            paragraphs.all { it.text.toByteArray(Charsets.UTF_8).size <= 4 * 1024 },
        )
        val totalReaderBytes = paragraphs.sumOf { it.text.toByteArray(Charsets.UTF_8).size }
        assertTrue(
            "Aggregate reader bytes ($totalReaderBytes) must be <= 64 KiB",
            totalReaderBytes <= 64 * 1024,
        )

        // C-P0-2: Bridge enforces strict requestId matching and rate limits.
        var clock = 10_000L
        val received = ArrayList<BrowserBridgeInbound>()
        val bridge =
            ImmersionBrowserBridge(
                domScriptSource = "",
                onInbound = { received.add(it) },
                monoClockMs = { clock },
            )
        // Unrequested speechText with forged requestId MUST be dropped!
        val spoofedSpeech =
            JSONObject()
                .put("type", "speechText")
                .put("requestId", "spoof-1")
                .put("text", "hijacked")
                .toString()
        assertFalse(bridge.handleRawInboundMessage(spoofedSpeech))
        assertTrue(received.isEmpty())

        // Advance into a fresh sliding window before measuring the 60/s rate limit cap.
        clock += 1_100L
        // Flooding >60 inbound messages within 1 second hits rate limiter.
        val validPing =
            JSONObject()
                .put("type", "translateBatch")
                .put("batchId", "b-rate")
                .put("mode", "shallow")
                .put("sourceLanguage", "en")
                .put("targetLanguage", "es")
                .put(
                    "segments",
                    JSONArray().put(JSONObject().put("id", "t0").put("text", "hi")),
                )
                .toString()
        var acceptedCount = 0
        for (i in 0 until 80) {
            if (bridge.handleRawInboundMessage(validPing)) acceptedCount++
        }
        assertEquals(60, acceptedCount)
        clock += 1_100L
        assertTrue(bridge.handleRawInboundMessage(validPing))
    }

    @Test
    fun eP1_4_bidiIsolatesWrapCrossDirectionWordsAndPreserveBaseDirection() {
        // English sentence with Arabic practice word as the VERY FIRST word:
        // base direction MUST stay LTR (from dominantLanguage="en"), and "قهوة" MUST be FSI/PDI
        // wrapped!
        val sentence = "قهوة tomorrow?"
        val wordRange = 0..3 // "قهوة"
        assertEquals(View.TEXT_DIRECTION_LTR, ImmersionBidiText.resolveBaseTextDirection("en"))
        assertEquals(View.TEXT_DIRECTION_RTL, ImmersionBidiText.resolveBaseTextDirection("ar"))
        assertEquals(View.TEXT_DIRECTION_RTL, ImmersionBidiText.resolveBaseTextDirection("he-IL"))
        assertEquals(View.TEXT_DIRECTION_RTL, ImmersionBidiText.resolveBaseTextDirection("fa"))
        assertEquals(View.TEXT_DIRECTION_RTL, ImmersionBidiText.resolveBaseTextDirection("ur"))

        val isolated =
            ImmersionBidiText.isolateInsertedRanges(
                text = sentence,
                highlights = listOf(wordRange),
                spoken = wordRange,
                dominantLanguage = "en",
                practiceLanguage = "ar",
            )
        assertEquals("\u2068قهوة\u2069 tomorrow?", isolated.text)
        assertEquals(listOf(1..4), isolated.highlights)
        assertEquals("قهوة", isolated.text.substring(isolated.highlights[0]))
        assertEquals(1..4, isolated.spoken)

        // Pure LTR-in-LTR (en -> fr) leaves string identity intact.
        val ltr =
            ImmersionBidiText.isolateInsertedRanges(
                text = "Café tomorrow?",
                highlights = listOf(0..3),
                spoken = 0..3,
                dominantLanguage = "en",
                practiceLanguage = "fr",
            )
        assertEquals("Café tomorrow?", ltr.text)
        assertEquals(listOf(0..3), ltr.highlights)
    }

    @Test
    fun fP1_2_and_fP2_2_and_fP2_4_catalogReconciliationColdStartNoticesAndDspTarget() =
        runBlocking {
            // F-P2-2: Cold-start cachedCatalog == null produces deterministic per-language URLs.
            val coldLinks =
                resolveCatalogNoticeLinks(null, setOf("tr", "es")) { code ->
                    if (code == "es") "Spanish" else "Turkish"
                }
            assertEquals(2, coldLinks.size)
            assertEquals(
                "https://voices.mambovipi.app/v1/es/THIRD_PARTY_AUDIO_NOTICES.json",
                coldLinks[0].url,
            )
            assertEquals(
                "https://voices.mambovipi.app/v1/tr/THIRD_PARTY_AUDIO_NOTICES.json",
                coldLinks[1].url,
            )

            // F-P2-4: Neural TTS bridge target is -18.5 dBFS active-sample RMS.
            assertEquals(-18.5, HumanSpeechDsp.NEURAL_TARGET_DBFS, 1e-6)
            val sr = HumanSpeechDsp.SAMPLE_RATE
            val padded = ShortArray(sr)
            val activeStart = sr / 4
            val activeEnd = (sr * 3) / 4
            for (i in activeStart until activeEnd) {
                padded[i] = (sin(2.0 * PI * 440.0 * i / sr) * 2800.0).toInt().toShort()
            }
            val conditioned = HumanSpeechDsp.conditionNeuralBridgeWord(padded)
            var activeSumSq = 0.0
            var activeN = 0
            for (s in conditioned) {
                val v = s.toInt()
                if (abs(v) >= 96) {
                    activeSumSq += v.toDouble() * v.toDouble()
                    activeN++
                }
            }
            assertTrue(activeN > 1000)
            val actualDbfs = 20.0 * log10(sqrt(activeSumSq / activeN.toDouble()) / 32768.0)
            assertEquals(-18.5, actualDbfs, 0.5)

            // F-P1-2: Real loopback HTTP reconciliation updates Core Pack, Bloom & purges Stage 2
            // buckets when pack_rev / sha256 / bloom.sha256 / num_buckets change in
            // catalog-v1.json!
            val tmp = Files.createTempDirectory("vipi-audit3-reconcile").toFile()
            val noBackupDir = File(tmp, "noBackup").apply { mkdirs() }
            val cacheDir = File(tmp, "cache").apply { mkdirs() }
            val coreV1 = buildMinimalVpack("es", VpackPackKind.CORE, listOf("hola"), packRev = 1)
            val coreV2 =
                buildMinimalVpack("es", VpackPackKind.CORE, listOf("hola", "gracias"), packRev = 2)
            val bloomV1 = VpackBloomFilter.build("es", listOf("café"), 1024, 5).encode()
            val bloomV2 = VpackBloomFilter.build("es", listOf("café", "mañana"), 1024, 5).encode()
            val bucketV1 =
                buildMinimalVpack("es", VpackPackKind.BUCKET, listOf("café"), packRev = 1)
            val coreV1Sha = PronunciationCdnClient.sha256Hex(coreV1)
            val coreV2Sha = PronunciationCdnClient.sha256Hex(coreV2)
            val bloomV1Sha = PronunciationCdnClient.sha256Hex(bloomV1)
            val bloomV2Sha = PronunciationCdnClient.sha256Hex(bloomV2)

            val coreV1Path = "v1/es/es-core-v1-${coreV1Sha.take(8)}.vpack"
            val coreV2Path = "v1/es/es-core-v1-${coreV2Sha.take(8)}.vpack"
            val bloomV1Path = "v1/es/bloom-v1-${bloomV1Sha.take(8)}.bin"
            val bloomV2Path = "v1/es/bloom-v1-${bloomV2Sha.take(8)}.bin"

            val activeCatalogJson =
                AtomicReference(
                    buildHashedCatalogJson(
                        "es",
                        packRev = 1,
                        corePath = coreV1Path,
                        coreBytes = coreV1,
                        bloomPath = bloomV1Path,
                        bloomBytes = bloomV1,
                        numBuckets = 64,
                    )
                )
            val requests = CopyOnWriteArrayList<String>()
            val server =
                com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            server.createContext("/") { ex ->
                val path = ex.requestURI.path
                requests.add(path)
                val body: ByteArray? =
                    when (path) {
                        "/v1/catalog-v1.json" -> activeCatalogJson.get()
                        "/$coreV1Path" -> coreV1
                        "/$coreV2Path" -> coreV2
                        "/$bloomV1Path" -> bloomV1
                        "/$bloomV2Path" -> bloomV2
                        else -> null
                    }
                if (body == null) {
                    ex.sendResponseHeaders(404, -1)
                } else {
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
                ex.close()
            }
            server.start()
            try {
                val baseUrl = "http://127.0.0.1:${server.address.port}"
                val cdn = PronunciationCdnClient(baseUrl = baseUrl, allowCleartextLoopback = true)
                val store = PronunciationStoreInstance(noBackupDir, cacheDir, cdnClient = cdn)

                store.downloadCorePackFromCdn("es")
                assertNotNull(store.lookupOffline("es", "hola"))
                assertNull(store.lookupOffline("es", "gracias"))
                val oldHex = VpackBucketKey.bucketHex("es", "café", 64)
                store.putVerifiedBucket("es", oldHex, bucketV1)
                assertTrue(store.bucketFile("es", oldHex).isFile)

                activeCatalogJson.set(
                    buildHashedCatalogJson(
                        "es",
                        packRev = 2,
                        corePath = coreV2Path,
                        coreBytes = coreV2,
                        bloomPath = bloomV2Path,
                        bloomBytes = bloomV2,
                        numBuckets = 128,
                    )
                )
                val catalogV2 = store.getCatalog(forceRefresh = true)
                assertTrue(store.isCorePackOutdated("es", catalogV2))
                assertFalse(
                    "Old Stage 2 bucket must be cleared when num_buckets changes",
                    store.bucketFile("es", oldHex).isFile,
                )

                val didUpdate =
                    store.reconcileInstalledWithCatalog(
                        language = "es",
                        catalog = catalogV2,
                        refreshCorePack = true,
                    )
                assertTrue(didUpdate)
                assertFalse(store.isCorePackOutdated("es", catalogV2))
                assertNotNull(store.lookupOffline("es", "gracias"))
                assertTrue(requests.contains("/$coreV2Path"))
                assertTrue(requests.contains("/$bloomV2Path"))
            } finally {
                server.stop(0)
                tmp.deleteRecursively()
            }
        }

    private fun buildHashedCatalogJson(
        language: String,
        packRev: Int,
        corePath: String,
        coreBytes: ByteArray,
        bloomPath: String,
        bloomBytes: ByteArray,
        numBuckets: Int,
    ): ByteArray {
        val entry =
            JSONObject()
                .put("lang", language)
                .put("pack_rev", packRev)
                .put(
                    "core_pack",
                    JSONObject()
                        .put("path", corePath)
                        .put("bytes", coreBytes.size)
                        .put("sha256", PronunciationCdnClient.sha256Hex(coreBytes)),
                )
                .put(
                    "buckets",
                    JSONObject()
                        .put("num_buckets", numBuckets)
                        .put("url_template", "v1/$language/b/{bucket_hex}.vpack"),
                )
                .put(
                    "bloom",
                    JSONObject()
                        .put("path", bloomPath)
                        .put("bytes", bloomBytes.size)
                        .put("sha256", PronunciationCdnClient.sha256Hex(bloomBytes)),
                )
        val raw =
            JSONObject()
                .put("schema_version", 1)
                .put("cdn_base_url", "https://voices.mambovipi.app")
                .put("languages", JSONArray().put(entry))
                .toString()
        PronunciationCatalogParser.parse(raw)
        return raw.toByteArray(Charsets.UTF_8)
    }

    private fun buildMinimalVpack(
        language: String,
        packKind: VpackPackKind,
        terms: List<String>,
        packRev: Int,
    ): ByteArray {
        val stringPool = ByteArrayOutputStream()
        fun intern(s: String): Pair<Int, Int> {
            val b = s.toByteArray(Charsets.UTF_8)
            val off = stringPool.size()
            stringPool.write(b)
            return off to b.size
        }
        val spkName = intern("Ana")
        val spkSrc = intern("lingualibre")
        val spkUrl = intern("https://lingualibre.org/")
        val fakeOgg =
            byteArrayOf(
                'O'.code.toByte(),
                'g'.code.toByte(),
                'g'.code.toByte(),
                'S'.code.toByte(),
                0,
                2,
                0,
                0,
            )
        val sorted =
            terms.map { VpackBucketKey.termKeyHash64(language, it) to it }.sortedBy { it.first }
        val termStream = ByteArrayOutputStream()
        val clipStream = ByteArrayOutputStream()
        val audioStream = ByteArrayOutputStream()

        for ((idx, pair) in sorted.withIndex()) {
            val (hash, term) = pair
            val key = intern(term)
            val tBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            tBuf.putLong(hash.toLong())
            tBuf.putInt(key.first)
            tBuf.putShort(key.second.toShort())
            tBuf.putShort(1) // clip_run_len
            tBuf.putInt(idx) // first_clip_idx
            tBuf.putInt(0) // meta_off
            tBuf.putShort(0) // meta_len
            tBuf.putShort(co.fallsoft.vipi.pronunciation.VpackTerm.TERM_FLAG_SURFACE.toShort())
            tBuf.putInt(0)
            termStream.write(tBuf.array())

            val slug = intern("slug-$idx")
            val audioOff = audioStream.size()
            audioStream.write(fakeOgg)
            val cBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            cBuf.putInt(audioOff)
            cBuf.putInt(fakeOgg.size)
            cBuf.putInt(slug.first)
            cBuf.putShort(0) // speaker_idx
            cBuf.putShort(320) // duration_ms
            cBuf.putShort(10) // vad_start_ms
            cBuf.putShort(300) // vad_end_ms
            cBuf.putShort((-4096).toShort()) // lufs_q8
            cBuf.putShort(160) // f0
            cBuf.put(slug.second.toByte())
            cBuf.put(co.fallsoft.vipi.pronunciation.VpackClip.CLIP_FLAG_ANCHOR.toByte())
            val accentRaw = "$language-MX".toByteArray(Charsets.US_ASCII)
            val paddedAccent = ByteArray(6)
            accentRaw.copyInto(paddedAccent, 0, 0, minOf(6, accentRaw.size))
            cBuf.put(paddedAccent)
            clipStream.write(cBuf.array())
        }

        val spkBuf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        spkBuf.putInt(spkName.first)
        spkBuf.putInt(spkSrc.first)
        spkBuf.putInt(spkUrl.first)
        spkBuf.putShort(spkName.second.toShort())
        spkBuf.putShort(spkSrc.second.toShort())
        spkBuf.putShort(spkUrl.second.toShort())
        spkBuf.putShort(160)
        spkBuf.put(VpackLicense.CC_BY_4_0.id.toByte())
        spkBuf.put(1)
        spkBuf.putShort(0)

        val termBytes = termStream.toByteArray()
        val clipBytes = clipStream.toByteArray()
        val spkBytes = spkBuf.array()
        val strBytes = stringPool.toByteArray()
        val audioBytes = audioStream.toByteArray()

        val termOff = 64
        val clipOff = termOff + termBytes.size
        val spkOff = clipOff + clipBytes.size
        val strOff = spkOff + spkBytes.size
        val blobOff = strOff + strBytes.size
        val total = blobOff + audioBytes.size
        val full = ByteArray(total)
        val hdr = ByteBuffer.wrap(full, 0, 64).order(ByteOrder.LITTLE_ENDIAN)
        hdr.put(byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A))
        hdr.putShort(1)
        hdr.putShort(packKind.wireValue.toShort())
        val langBytes = ByteArray(8)
        language.toByteArray(Charsets.US_ASCII).copyInto(langBytes, 0, 0, minOf(8, language.length))
        hdr.put(langBytes)
        hdr.putInt(packRev)
        hdr.putInt(sorted.size)
        hdr.putInt(sorted.size)
        hdr.putInt(1)
        hdr.putInt(termOff)
        hdr.putInt(clipOff)
        hdr.putInt(spkOff)
        hdr.putInt(strOff)
        hdr.putInt(blobOff)
        hdr.putInt(total)
        hdr.putInt(0)

        termBytes.copyInto(full, termOff)
        clipBytes.copyInto(full, clipOff)
        spkBytes.copyInto(full, spkOff)
        strBytes.copyInto(full, strOff)
        audioBytes.copyInto(full, blobOff)

        val src = ByteArraySource(full)
        var crc = src.updateCrc32c(0xFFFFFFFF.toInt(), 0, 60)
        crc = src.updateCrc32c(crc, 64, full.size - 64)
        ByteBuffer.wrap(full, 60, 4)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(VpackCrc32c.finalize(crc).toInt())
        VpackReader.parse(full)
        return full
    }
}
