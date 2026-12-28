package co.fallsoft.vipi

import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.DeletionProbeResult
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.auth.DeletionStore
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.broadcasts.BroadcastE2eeCodec
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastInnerEnvelope
import co.fallsoft.vipi.broadcasts.BroadcastRecipientWireTarget
import co.fallsoft.vipi.broadcasts.BroadcastsApiClient
import co.fallsoft.vipi.broadcasts.BroadcastsApiException
import co.fallsoft.vipi.broadcasts.BroadcastsInnerCodec
import co.fallsoft.vipi.broadcasts.BroadcastsLocalStore
import co.fallsoft.vipi.broadcasts.BroadcastsPolicy
import co.fallsoft.vipi.broadcasts.PreparedBroadcastPublishRequest
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.CircleBroadcastPublisher
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.RoutedMessage
import co.fallsoft.vipi.etiquette.DirectEtiquetteWirePlanner
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.Base64
import java.util.Locale
import java.util.Optional
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.signal.libsignal.metadata.certificate.ServerCertificate
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey

/** Real regression tests for Phase 3 Wave A Android fixes (BUG-17, BUG-14, BUG-13, BUG-02). */
class Phase3WaveARegressionUnitTest {

    @Test
    fun bug17_callOfferNeverSetsSilentWhileIceAndCancelStaySilent() {
        val offer =
            CallSignalPayload(
                callId = UUID.randomUUID().toString(),
                type = CallSignalType.OFFER,
                sentAtMs = 1_765_670_400_000L,
                sdp = "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n",
            )
        val offerPlan =
            DirectEtiquetteWirePlanner.planDirect(
                etiquette = null,
                createdAtMs = 1_765_670_400_000L,
                transportSilent = true,
                isNonTimelineControl = true,
                urgency = offer.transportUrgency,
            )
        assertEquals("call", offer.transportUrgency)
        assertFalse(
            "Call offer with urgency=call MUST NOT set silent=true (HTTP 422 conflict)",
            offerPlan.silent,
        )
        val routedOffer =
            RoutedMessage(
                envelope =
                    ChatEnvelope(
                        id = UUID.randomUUID(),
                        sender = UUID.randomUUID(),
                        recipient = UUID.randomUUID(),
                        createdAt = 1_765_670_400_000L,
                        type = 4,
                        ciphertext = ByteArray(64) { 7 },
                    ),
                senderDevice = UUID.randomUUID(),
                recipientDevice = UUID.randomUUID(),
                silent = offerPlan.silent,
                urgency = offer.transportUrgency,
            )
        val offerJson = routedOffer.sendJSON()
        assertEquals("call", offerJson.getString("urgency"))
        assertFalse(offerJson.optBoolean("silent", false))

        val ice =
            CallSignalPayload(
                callId = offer.callId,
                type = CallSignalType.ICE,
                sentAtMs = 1_765_670_400_100L,
                ice =
                    IceCandidatePayload(
                        "0",
                        0,
                        "candidate:1 1 UDP 2122252543 127.0.0.1 50000 typ host",
                    ),
            )
        val icePlan =
            DirectEtiquetteWirePlanner.planDirect(
                etiquette = null,
                createdAtMs = 1_765_670_400_100L,
                transportSilent = ice.isSilentOnWire,
                isNonTimelineControl = true,
                urgency = ice.transportUrgency,
            )
        assertNull(ice.transportUrgency)
        assertTrue("ICE candidate must stay silent", icePlan.silent)

        val hangup =
            CallSignalPayload(
                callId = offer.callId,
                type = CallSignalType.HANGUP,
                sentAtMs = 1_765_670_401_000L,
                reason = CallEndReason.COMPLETED,
            )
        val hangupPlan =
            DirectEtiquetteWirePlanner.planDirect(
                etiquette = null,
                createdAtMs = 1_765_670_401_000L,
                transportSilent = hangup.isSilentOnWire,
                isNonTimelineControl = true,
                urgency = hangup.transportUrgency,
            )
        assertEquals("call_cancel", hangup.transportUrgency)
        assertTrue("Call hangup must stay silent with urgency=call_cancel", hangupPlan.silent)
    }

    @Test
    fun bug14_pushRegistrationRequiresReadyDeviceAndCreatedProfile() {
        assertFalse(
            "Pre-profile session must NOT attempt PUT /v1/devices/push (avoids 404 profile_required)",
            VipiModel.canAttemptPushRegistration(
                ready = true,
                isSessionClosed = false,
                needsProfile = true,
                needsIdentitySetup = false,
                hasProfile = false,
                needsReauthentication = false,
                needsDeviceRecovery = false,
            ),
        )
        assertFalse(
            VipiModel.canAttemptPushRegistration(
                ready = true,
                isSessionClosed = false,
                needsProfile = false,
                needsIdentitySetup = true,
                hasProfile = true,
                needsReauthentication = false,
                needsDeviceRecovery = false,
            )
        )
        assertFalse(
            VipiModel.canAttemptPushRegistration(
                ready = false,
                isSessionClosed = false,
                needsProfile = false,
                needsIdentitySetup = false,
                hasProfile = true,
                needsReauthentication = false,
                needsDeviceRecovery = false,
            )
        )
        assertTrue(
            VipiModel.canAttemptPushRegistration(
                ready = true,
                isSessionClosed = false,
                needsProfile = false,
                needsIdentitySetup = false,
                hasProfile = true,
                needsReauthentication = false,
                needsDeviceRecovery = false,
            )
        )
    }

    private data class SealedBroadcastPair(
        val aliceId: UUID,
        val bobId: UUID,
        val aliceVault: TestVaultStore,
        val bobVault: TestVaultStore,
        val aliceCore: MessagingCore,
        val bobCore: MessagingCore,
    )

    private fun setupSealedBroadcastPair(nowMs: Long): SealedBroadcastPair {
        val trustRoot = ECKeyPair.generate()
        val serverPair = ECKeyPair.generate()
        val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val aliceVault = TestVaultStore(aliceId)
        val bobVault = TestVaultStore(bobId)
        val aliceCore = MessagingCore(aliceVault, trustRoots = listOf(trustRoot.publicKey))
        val bobCore = MessagingCore(bobVault, trustRoots = listOf(trustRoot.publicKey))

        val expiresMs = nowMs + 86_400_000L
        val alicePub = aliceCore.keys.publication(nowMs, count = 4, forceLastResortPublish = true)
        val bobPub = bobCore.keys.publication(nowMs, count = 4, forceLastResortPublish = true)
        bobCore.keys.published(1)
        val aliceIdentityPub =
            ECPublicKey(Base64.getDecoder().decode(alicePub.getString("identity_key")))
        val aliceCert =
            serverCert.issue(
                serverPair.privateKey,
                aliceId.toString(),
                Optional.empty(),
                1,
                aliceIdentityPub,
                expiresMs,
            )
        aliceCore.keys.saveSenderCertificate(
            bytes = aliceCert.serialized,
            expiresMs = expiresMs,
            serverNowMs = nowMs,
            fetchedAtWallMs = nowMs,
        )
        val reqId = UUID.randomUUID()
        val claimResponse =
            JSONObject()
                .put("request_id", reqId.toString())
                .put("user_id", bobId.toString())
                .put("device_id", bobCore.device.id.toString())
                .put("signal_device_id", 1)
                .put("registration_id", bobPub.getInt("registration_id"))
                .put("identity_key", bobPub.getString("identity_key"))
                .put("signed", bobPub.getJSONObject("signed"))
                .put("one_time", bobPub.getJSONArray("one_time").getJSONObject(0))
        aliceVault.transaction {
            aliceVault.put(
                "pending-claim",
                bobId.toString(),
                reqId.toString().toByteArray(Charsets.UTF_8),
            )
        }
        aliceCore.keys.establish(bobId, reqId, claimResponse)
        return SealedBroadcastPair(aliceId, bobId, aliceVault, bobVault, aliceCore, bobCore)
    }

    @Test
    fun bug13_realEncryptPostGetDecryptRoundTripAndTamperRejection() = runBlocking {
        val nowMs = 1_798_437_600_000L
        val createdIso = BroadcastsPolicy.formatIsoTimestampUtc(nowMs)
        val expiresIso = BroadcastsPolicy.formatIsoTimestampUtc(nowMs + 86_400_000L)
        val pair = setupSealedBroadcastPair(nowMs)
        val postedBodies = CopyOnWriteArrayList<JSONObject>()
        val ackedIds = CopyOnWriteArrayList<String>()
        val wireQueue = CopyOnWriteArrayList<JSONObject>()
        val postStatus = AtomicInteger(200)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/broadcasts/ack") { ex ->
            val body = JSONObject(ex.requestBody.bufferedReader(Charsets.UTF_8).readText())
            val ids = body.getJSONArray("broadcast_ids")
            val acked = JSONArray()
            for (i in 0 until ids.length()) {
                val id = ids.getString(i)
                ackedIds += id
                acked.put(id)
            }
            val resp =
                JSONObject()
                    .put("acknowledged_count", acked.length())
                    .put("acknowledged_ids", acked)
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        server.createContext("/v1/broadcasts") { ex ->
            if (ex.requestMethod == "POST") {
                if (postStatus.get() != 200) {
                    val err = """{"error":"service_unavailable"}""".toByteArray(Charsets.UTF_8)
                    ex.responseHeaders.add("Content-Type", "application/json")
                    ex.sendResponseHeaders(postStatus.get(), err.size.toLong())
                    ex.responseBody.use { it.write(err) }
                    return@createContext
                }
                val body = JSONObject(ex.requestBody.bufferedReader(Charsets.UTF_8).readText())
                postedBodies += body
                val target = body.getJSONArray("recipients").getJSONObject(0)
                val distHash =
                    BroadcastsPolicy.distributionHash(
                        body.optString("distribution_id", null).takeUnless { it.isNullOrEmpty() },
                        if (body.isNull("circle_slot")) null else body.getInt("circle_slot"),
                    )
                wireQueue +=
                    JSONObject()
                        .put("broadcast_id", body.getString("broadcast_id"))
                        .put("distribution_hash", distHash)
                        .put("circle_slot", body.opt("circle_slot") ?: JSONObject.NULL)
                        .put("kind", body.opt("kind") ?: JSONObject.NULL)
                        .put("ciphertext", body.getString("ciphertext"))
                        .put("sealed_header", target.get("sealed_header"))
                        .put("media_blob_id", JSONObject.NULL)
                        .put("silent", true)
                        .put("created_at", createdIso)
                        .put("expires_at", expiresIso)
                val resp =
                    JSONObject()
                        .put("broadcast_id", body.getString("broadcast_id"))
                        .put("delivered_count", body.getJSONArray("recipients").length())
                        .put("expires_at", expiresIso)
                        .put("silent", true)
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, resp.size.toLong())
                ex.responseBody.use { it.write(resp) }
            } else {
                val resp =
                    JSONObject()
                        .put("broadcasts", JSONArray(wireQueue))
                        .put("has_more", false)
                        .put("next_cursor", JSONObject.NULL)
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, resp.size.toLong())
                ex.responseBody.use { it.write(resp) }
            }
        }
        server.start()
        val aliceDir = Files.createTempDirectory("vipi-bug13-alice").toFile()
        val bobDir = Files.createTempDirectory("vipi-bug13-bob").toFile()
        try {
            val aliceStore =
                BroadcastsLocalStore(
                    noBackupFilesDir = aliceDir,
                    prefs = null,
                    selfUserId = pair.aliceId.toString().lowercase(Locale.ROOT),
                    selfDisplayName = "Quiet Oyster",
                    clockMs = { nowMs },
                )
            val bobStore =
                BroadcastsLocalStore(
                    noBackupFilesDir = bobDir,
                    prefs = null,
                    selfUserId = pair.bobId.toString().lowercase(Locale.ROOT),
                    selfDisplayName = "Bob",
                    clockMs = { nowMs },
                )
            val apiClient =
                BroadcastsApiClient(
                    tokenProvider = { "tok-loopback" },
                    endpoint = "http://127.0.0.1:${server.address.port}",
                    allowCleartextLoopbackForTests = true,
                )
            val secretNote = "Quiet coffee over Brooklyn"
            val broadcastId = UUID.randomUUID().toString().lowercase(Locale.ROOT)
            val keyBytes = BroadcastE2eeCodec.generateKey()
            val env =
                BroadcastInnerEnvelope(
                    broadcastId = broadcastId,
                    sentAtMs = nowMs,
                    expiresAtMs = nowMs + 86_400_000L,
                    audienceSubsetId = "circle.close",
                    keyEpoch = 1,
                    content = BroadcastInnerContent.StatusNote(text = secretNote, moodEmoji = "☕"),
                )
            val ctBytes =
                BroadcastE2eeCodec.encryptBytes(
                    BroadcastsInnerCodec.encodeInnerEnvelopeJson(env),
                    broadcastId,
                    keyBytes,
                )
            val headerBytes =
                BroadcastE2eeCodec.encodeHeaderJson(broadcastId, keyBytes, "Quiet Oyster")
                    .toByteArray(Charsets.UTF_8)
            val sealedHeader =
                requireNotNull(pair.aliceCore.encryptOpaqueSealed(headerBytes, pair.bobId, nowMs))
            assertTrue(
                "Real PQ-XDH SealedSender header must fit inside MAX_SEALED_HEADER_BYTES",
                sealedHeader.size in
                    BroadcastsPolicy.MIN_SEALED_HEADER_BYTES..BroadcastsPolicy
                            .MAX_SEALED_HEADER_BYTES,
            )
            val receipt =
                aliceStore.publishPreparedBroadcast(
                    PreparedBroadcastPublishRequest(
                        envelope = env,
                        ciphertext = ctBytes,
                        recipients =
                            listOf(
                                BroadcastRecipientWireTarget(
                                    recipientId = pair.bobId.toString().lowercase(Locale.ROOT),
                                    recipientDeviceId =
                                        pair.bobCore.device.id.toString().lowercase(Locale.ROOT),
                                    sealedHeader = sealedHeader,
                                )
                            ),
                        apiClient = apiClient,
                        device = pair.aliceCore.device,
                        nowMs = nowMs,
                    )
                )
            assertEquals(broadcastId, receipt.broadcastId)
            val wireReq = postedBodies.single()
            assertTrue(wireReq.getBoolean("silent"))
            assertFalse(wireReq.has("sender_id"))
            val decodedWireCt = Base64.getDecoder().decode(wireReq.getString("ciphertext"))
            assertFalse(
                "Wire ciphertext must NOT leak plaintext",
                String(decodedWireCt, Charsets.ISO_8859_1).contains("Brooklyn"),
            )
            assertEquals(1, aliceStore.localState.activePayloads.size)

            // Real Bob GET -> SealedSender decrypt -> VB1\0 AES-256-GCM decrypt -> ingest -> ACK.
            val ingested =
                bobStore.syncFromServer(
                    apiClient = apiClient,
                    device = pair.bobCore.device,
                    decryptor = { item, rxMs ->
                        CircleBroadcastPublisher.decryptWireItem(
                            item = item,
                            receivedAtMs = rxMs,
                            core = pair.bobCore,
                            certNowMs = nowMs,
                        )
                    },
                    nowMs = nowMs,
                )
            assertEquals(1, ingested)
            val received = requireNotNull(bobStore.localState.activePayloads[broadcastId])
            assertEquals(
                pair.aliceId.toString().lowercase(Locale.ROOT),
                received.authenticatedSenderId,
            )
            assertEquals("Quiet Oyster", received.senderDisplayName)
            assertEquals(
                secretNote,
                (received.envelope.content as BroadcastInnerContent.StatusNote).text,
            )
            assertEquals(listOf(broadcastId), ackedIds.toList())

            // Tampered ciphertext MUST be rejected and NOT ingested or acked.
            val tamperedId = UUID.randomUUID().toString().lowercase(Locale.ROOT)
            val badKey = BroadcastE2eeCodec.generateKey()
            val tamperedEnv = env.copy(broadcastId = tamperedId)
            val tamperedCt =
                BroadcastE2eeCodec.encryptBytes(
                        BroadcastsInnerCodec.encodeInnerEnvelopeJson(tamperedEnv),
                        tamperedId,
                        badKey,
                    )
                    .also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
            val tamperedSealed =
                requireNotNull(
                    pair.aliceCore.encryptOpaqueSealed(
                        BroadcastE2eeCodec.encodeHeaderJson(tamperedId, badKey, "Quiet Oyster")
                            .toByteArray(Charsets.UTF_8),
                        pair.bobId,
                        nowMs,
                    )
                )
            wireQueue.clear()
            ackedIds.clear()
            wireQueue +=
                JSONObject()
                    .put("broadcast_id", tamperedId)
                    .put("distribution_hash", BroadcastsPolicy.distributionHash("circle.close", 0))
                    .put("circle_slot", 0)
                    .put("kind", "status_note")
                    .put("ciphertext", Base64.getEncoder().encodeToString(tamperedCt))
                    .put("sealed_header", Base64.getEncoder().encodeToString(tamperedSealed))
                    .put("media_blob_id", JSONObject.NULL)
                    .put("silent", true)
                    .put("created_at", createdIso)
                    .put("expires_at", expiresIso)
            val tamperedIngested =
                bobStore.syncFromServer(
                    apiClient = apiClient,
                    device = pair.bobCore.device,
                    decryptor = { item, rxMs ->
                        CircleBroadcastPublisher.decryptWireItem(item, rxMs, pair.bobCore, nowMs)
                    },
                    nowMs = nowMs,
                )
            assertEquals(0, tamperedIngested)
            assertNull(bobStore.localState.activePayloads[tamperedId])
            assertTrue("Tampered broadcast must NOT be ACKed", ackedIds.isEmpty())

            // Wrong broadcast_id binding (AAD / header mismatch) MUST fail closed.
            val wrongBid = UUID.randomUUID().toString().lowercase(Locale.ROOT)
            val wrongBidSealed =
                requireNotNull(
                    pair.aliceCore.encryptOpaqueSealed(
                        BroadcastE2eeCodec.encodeHeaderJson(broadcastId, keyBytes, "Quiet Oyster")
                            .toByteArray(Charsets.UTF_8),
                        pair.bobId,
                        nowMs,
                    )
                )
            wireQueue.clear()
            wireQueue +=
                JSONObject()
                    .put("broadcast_id", wrongBid)
                    .put("distribution_hash", BroadcastsPolicy.distributionHash("circle.close", 0))
                    .put("circle_slot", 0)
                    .put("kind", "status_note")
                    .put("ciphertext", Base64.getEncoder().encodeToString(ctBytes))
                    .put("sealed_header", Base64.getEncoder().encodeToString(wrongBidSealed))
                    .put("media_blob_id", JSONObject.NULL)
                    .put("silent", true)
                    .put("created_at", createdIso)
                    .put("expires_at", expiresIso)
            val wrongBidIngested =
                bobStore.syncFromServer(
                    apiClient = apiClient,
                    device = pair.bobCore.device,
                    decryptor = { item, rxMs ->
                        CircleBroadcastPublisher.decryptWireItem(item, rxMs, pair.bobCore, nowMs)
                    },
                    nowMs = nowMs,
                )
            assertEquals(0, wrongBidIngested)
            assertNull(bobStore.localState.activePayloads[wrongBid])

            // Publish honesty: failed POST (503) MUST NOT ingest sender's own local sent card.
            postStatus.set(503)
            val failedId = UUID.randomUUID().toString().lowercase(Locale.ROOT)
            val failedEnv = env.copy(broadcastId = failedId)
            try {
                aliceStore.publishPreparedBroadcast(
                    PreparedBroadcastPublishRequest(
                        envelope = failedEnv,
                        ciphertext = ctBytes,
                        recipients =
                            listOf(
                                BroadcastRecipientWireTarget(
                                    recipientId = pair.bobId.toString().lowercase(Locale.ROOT),
                                    recipientDeviceId =
                                        pair.bobCore.device.id.toString().lowercase(Locale.ROOT),
                                    sealedHeader = sealedHeader,
                                )
                            ),
                        apiClient = apiClient,
                        device = pair.aliceCore.device,
                        nowMs = nowMs,
                    )
                )
                fail("Expected BroadcastsApiException on HTTP 503")
            } catch (expected: BroadcastsApiException) {
                assertEquals(503, expected.status)
            }
            assertNull(
                "Failed POST must NOT fabricate a local sent card",
                aliceStore.localState.activePayloads[failedId],
            )
        } finally {
            server.stop(0)
            aliceDir.deleteRecursively()
            bobDir.deleteRecursively()
        }
    }

    @Test
    fun bug13_workOsSubjectStorePublishesWithCanonicalUuidOverride() = runBlocking {
        val nowMs = 1_798_437_600_000L
        val expiresIso = BroadcastsPolicy.formatIsoTimestampUtc(nowMs + 86_400_000L)
        val pair = setupSealedBroadcastPair(nowMs)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val postedCount = AtomicInteger(0)
        server.createContext("/v1/broadcasts") { ex ->
            val body = JSONObject(ex.requestBody.bufferedReader(Charsets.UTF_8).readText())
            postedCount.incrementAndGet()
            val resp =
                JSONObject()
                    .put("broadcast_id", body.getString("broadcast_id"))
                    .put("delivered_count", body.getJSONArray("recipients").length())
                    .put("expires_at", expiresIso)
                    .put("silent", true)
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
        }
        server.start()
        val storeDir = Files.createTempDirectory("vipi-bug13-workos").toFile()
        try {
            val workOsSubject = "user_01JREALWORKOSSUBJECT"
            val store =
                BroadcastsLocalStore(
                    noBackupFilesDir = storeDir,
                    prefs = null,
                    selfUserId = workOsSubject,
                    selfDisplayName = "You",
                    clockMs = { nowMs },
                )
            val apiClient =
                BroadcastsApiClient(
                    tokenProvider = { "tok-loopback" },
                    endpoint = "http://127.0.0.1:${server.address.port}",
                    allowCleartextLoopbackForTests = true,
                )
            val canonicalAliceId = pair.aliceId.toString().lowercase(Locale.ROOT)
            val broadcastId = UUID.randomUUID().toString().lowercase(Locale.ROOT)
            val keyBytes = BroadcastE2eeCodec.generateKey()
            val env =
                BroadcastInnerEnvelope(
                    broadcastId = broadcastId,
                    sentAtMs = nowMs,
                    expiresAtMs = nowMs + 86_400_000L,
                    audienceSubsetId = "circle.close",
                    keyEpoch = 1,
                    content =
                        BroadcastInnerContent.StatusNote(text = "Evening walk", moodEmoji = "🌙"),
                )
            val ctBytes =
                BroadcastE2eeCodec.encryptBytes(
                    BroadcastsInnerCodec.encodeInnerEnvelopeJson(env),
                    broadcastId,
                    keyBytes,
                )
            val sealedHeader =
                requireNotNull(
                    pair.aliceCore.encryptOpaqueSealed(
                        BroadcastE2eeCodec.encodeHeaderJson(broadcastId, keyBytes, "Quiet Oyster")
                            .toByteArray(Charsets.UTF_8),
                        pair.bobId,
                        nowMs,
                    )
                )
            val recipients =
                listOf(
                    BroadcastRecipientWireTarget(
                        recipientId = pair.bobId.toString().lowercase(Locale.ROOT),
                        recipientDeviceId =
                            pair.bobCore.device.id.toString().lowercase(Locale.ROOT),
                        sealedHeader = sealedHeader,
                    )
                )
            // Without canonical UUID override, WorkOS subject MUST fail validation
            // (invalid_actor_id).
            try {
                store.publishPreparedBroadcast(
                    PreparedBroadcastPublishRequest(
                        envelope = env,
                        ciphertext = ctBytes,
                        recipients = recipients,
                        apiClient = apiClient,
                        device = pair.aliceCore.device,
                        nowMs = nowMs,
                    )
                )
                fail("Expected invalid_actor_id when selfUserId is a non-UUID WorkOS subject")
            } catch (expected: BroadcastsApiException) {
                assertEquals(400, expected.status)
                assertEquals("invalid_actor_id", expected.code)
            }
            assertEquals(0, postedCount.get())

            // With canonical UUID override (as CircleBroadcastPublisher supplies), POST succeeds
            // (200) and stores the sender's own card under the canonical UUID & display name.
            val receipt =
                store.publishPreparedBroadcast(
                    PreparedBroadcastPublishRequest(
                        envelope = env,
                        ciphertext = ctBytes,
                        recipients = recipients,
                        apiClient = apiClient,
                        device = pair.aliceCore.device,
                        nowMs = nowMs,
                        selfUserIdOverride = canonicalAliceId,
                        selfDisplayNameOverride = "Quiet Oyster",
                    )
                )
            assertEquals(broadcastId, receipt.broadcastId)
            assertEquals(1, postedCount.get())
            val storedCard = requireNotNull(store.localState.activePayloads[broadcastId])
            assertEquals(canonicalAliceId, storedCard.authenticatedSenderId)
            assertEquals("Quiet Oyster", storedCard.senderDisplayName)

            BroadcastsLocalStore.clearForAccountDeletion(storeDir, null)
            assertTrue(store.localState.activePayloads.isEmpty())
        } finally {
            server.stop(0)
            storeDir.deleteRecursively()
        }
    }

    @Test
    fun bug02_cancelPreparedOnlyClearsUnsubmittedDeletionRecord() {
        var stored: DeletionRecord? =
            DeletionRecord(
                account = UUID.randomUUID(),
                userID = "user-bug02",
                secret = "s".repeat(43),
                createdAt = 1_798_437_600_000L,
                phase = DeletionRecord.Phase.PREPARED,
                localErased = false,
            )
        val store =
            object : DeletionStore {
                override fun load(): DeletionRecord? = stored

                override fun save(record: DeletionRecord) {
                    stored = record
                }

                override fun remove() {
                    stored = null
                }
            }
        val service =
            object : DeletionTransport {
                override suspend fun submit(record: DeletionRecord): JSONObject = JSONObject()

                override suspend fun status(record: DeletionRecord): JSONObject = JSONObject()

                override suspend fun probeAccount(record: DeletionRecord): DeletionProbeResult =
                    DeletionProbeResult.UNKNOWN
            }
        var erased = false
        val deletion =
            AccountDeletion(
                store = store,
                service = service,
                erase = { erased = true },
                signOut = {},
                signOutCurrentSession = {},
            )
        assertTrue(deletion.active)
        assertTrue(deletion.cancelPrepared())
        assertFalse(deletion.active)
        assertNull(stored)
        assertFalse("Cancelling PREPARED deletion must NOT erase local data", erased)

        // Accepted deletion must NOT be silently dropped by cancelPrepared().
        stored =
            DeletionRecord(
                account = UUID.randomUUID(),
                userID = "user-bug02",
                secret = "s".repeat(43),
                createdAt = 1_798_437_600_000L,
                phase = DeletionRecord.Phase.REQUESTED,
                localErased = false,
            )
        val acceptedDeletion =
            AccountDeletion(
                store = store,
                service = service,
                erase = { erased = true },
                signOut = {},
                signOutCurrentSession = {},
            )
        assertFalse(acceptedDeletion.cancelPrepared())
        assertTrue(acceptedDeletion.active)
        assertNotNull(stored)
    }
}
