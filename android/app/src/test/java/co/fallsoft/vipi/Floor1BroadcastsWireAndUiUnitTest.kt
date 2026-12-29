package co.fallsoft.vipi

import co.fallsoft.vipi.broadcasts.ActiveRitualWindow
import co.fallsoft.vipi.broadcasts.BroadcastCodecResult
import co.fallsoft.vipi.broadcasts.BroadcastDeckCard
import co.fallsoft.vipi.broadcasts.BroadcastInnerContent
import co.fallsoft.vipi.broadcasts.BroadcastInnerEnvelope
import co.fallsoft.vipi.broadcasts.BroadcastRecipientWireTarget
import co.fallsoft.vipi.broadcasts.BroadcastsApiClient
import co.fallsoft.vipi.broadcasts.BroadcastsApiException
import co.fallsoft.vipi.broadcasts.BroadcastsInnerCodec
import co.fallsoft.vipi.broadcasts.BroadcastsLocalStore
import co.fallsoft.vipi.broadcasts.BroadcastsPolicy
import co.fallsoft.vipi.broadcasts.DailyRitualProceduralCatalog
import co.fallsoft.vipi.broadcasts.DecryptedBroadcastRecord
import co.fallsoft.vipi.broadcasts.Floor1BroadcastsUiState
import co.fallsoft.vipi.broadcasts.Floor1BroadcastsVisualProofRenderer
import co.fallsoft.vipi.broadcasts.GreetingRitualKind
import co.fallsoft.vipi.transport.DeviceCredential
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Live loopback HTTP wire & Floor `+1` Broadcasts local store / procedural scene / visual proof
 * verification against `vipi-backend` (`723bb874`).
 */
class Floor1BroadcastsWireAndUiUnitTest {
    private val actorId = "11111111-1111-4111-8111-111111111111"
    private val actorDevice =
        DeviceCredential(
            id = UUID.fromString("22222222-2222-4222-8222-222222222222"),
            secret = "device_secret_alpha",
        )
    private val peerMayaId = "33333333-3333-4333-8333-333333333333"
    private val peerMayaDeviceId = "44444444-4444-4444-8444-444444444444"
    private val sampleBid1 = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
    private val sampleBid2 = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"

    private data class CapturedWireCall(
        val method: String,
        val path: String,
        val query: String?,
        val authHeader: String?,
        val deviceIdHeader: String?,
        val deviceSecretHeader: String?,
        val cacheControlHeader: String?,
        val body: String,
    )

    private data class LoopbackReply(
        val status: Int,
        val body: String,
        val headers: Map<String, String> = mapOf("Cache-Control" to "private, no-store"),
    )

    private fun withLoopbackServer(
        handler: (HttpExchange, String) -> LoopbackReply,
        block: suspend (String, List<CapturedWireCall>) -> Unit,
    ) = runBlocking {
        val calls = CopyOnWriteArrayList<CapturedWireCall>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val reqBody = exchange.requestBody.use { it.readBytes().toString(Charsets.UTF_8) }
            calls.add(
                CapturedWireCall(
                    method = exchange.requestMethod,
                    path = exchange.requestURI.path,
                    query = exchange.requestURI.rawQuery,
                    authHeader = exchange.requestHeaders.getFirst("Authorization"),
                    deviceIdHeader = exchange.requestHeaders.getFirst("X-Vipi-Device-ID"),
                    deviceSecretHeader = exchange.requestHeaders.getFirst("X-Vipi-Device-Secret"),
                    cacheControlHeader = exchange.requestHeaders.getFirst("Cache-Control"),
                    body = reqBody,
                )
            )
            val reply = handler(exchange, reqBody)
            exchange.responseHeaders.add("Content-Type", "application/json")
            for ((k, v) in reply.headers) {
                exchange.responseHeaders.add(k, v)
            }
            val bytes = reply.body.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(reply.status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}", calls)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun liveLoopbackWireContractSendFetchKeysetPaginationAndAckParity() {
        val distHash = BroadcastsPolicy.distributionHash("circle.close", 0)
        val ciphertext = ByteArray(48) { idx -> (idx + 7).toByte() }
        val ctB64 = BroadcastsPolicy.encodeBase64(ciphertext)

        withLoopbackServer(
            handler = { exchange, _ ->
                val method = exchange.requestMethod
                val path = exchange.requestURI.path
                val query = exchange.requestURI.rawQuery.orEmpty()
                when {
                    method == "POST" && path == "/v1/broadcasts" ->
                        LoopbackReply(
                            200,
                            """{"broadcast_id":"$sampleBid1","delivered_count":1,"expires_at":"2026-12-26T12:00:00+00:00","silent":true}""",
                        )
                    method == "GET" && path == "/v1/broadcasts" && "after=cur_page_1" in query ->
                        LoopbackReply(
                            200,
                            """{"broadcasts":[{"broadcast_id":"$sampleBid2","circle_slot":0,"ciphertext":"$ctB64","created_at":"2026-12-25T12:05:00+00:00","distribution_hash":"$distHash","expires_at":"2026-12-26T12:05:00+00:00","kind":"status_note","media_blob_id":null,"sealed_header":null,"silent":true}],"has_more":false,"next_cursor":null}""",
                        )
                    method == "GET" && path == "/v1/broadcasts" ->
                        LoopbackReply(
                            200,
                            """{"broadcasts":[{"broadcast_id":"$sampleBid1","circle_slot":0,"ciphertext":"$ctB64","created_at":"2026-12-25T12:00:00+00:00","distribution_hash":"$distHash","expires_at":"2026-12-26T12:00:00+00:00","kind":"circle_moment","media_blob_id":null,"sealed_header":null,"silent":true}],"has_more":true,"next_cursor":"cur_page_1"}""",
                        )
                    method == "POST" && path == "/v1/broadcasts/ack" ->
                        LoopbackReply(
                            200,
                            """{"acknowledged_count":2,"acknowledged_ids":["$sampleBid1","$sampleBid2"]}""",
                        )
                    else -> LoopbackReply(404, """{"error":"not_found"}""")
                }
            }
        ) { baseUrl, calls ->
            val client =
                BroadcastsApiClient(
                    tokenProvider = { "tok_live_alpha" },
                    endpoint = baseUrl,
                    allowCleartextLoopbackForTests = true,
                )

            val receipt =
                client.buildAndSendBroadcast(
                    broadcastId = sampleBid1,
                    ciphertext = ciphertext,
                    recipients =
                        listOf(
                            BroadcastRecipientWireTarget(
                                recipientId = peerMayaId,
                                recipientDeviceId = peerMayaDeviceId,
                            )
                        ),
                    actorId = actorId,
                    actorDevice = actorDevice,
                    distributionId = "circle.close",
                    circleSlot = 0,
                    kind = "circle_moment",
                    ttlSeconds = 200_000, // Clamped strictly to 86_400 (24h)!
                )
            assertEquals(sampleBid1, receipt.broadcastId)
            assertEquals(1, receipt.deliveredCount)
            assertTrue(receipt.silent)

            val items = client.fetchAllPendingBroadcasts(device = actorDevice, pageLimit = 20)
            assertEquals(listOf(sampleBid1, sampleBid2), items.map { it.broadcastId })
            assertEquals(distHash, items[0].distributionHash)

            val ack = client.ackBroadcasts(listOf(sampleBid1, sampleBid2), actorDevice)
            assertEquals(2, ack.acknowledgedCount)
            assertEquals(listOf(sampleBid1, sampleBid2), ack.acknowledgedIds)

            assertEquals(4, calls.size)
            val sendCall = calls[0]
            assertEquals("POST", sendCall.method)
            assertEquals("/v1/broadcasts", sendCall.path)
            assertEquals("Bearer tok_live_alpha", sendCall.authHeader)
            assertEquals(actorDevice.id.toString(), sendCall.deviceIdHeader)
            assertEquals("device_secret_alpha", sendCall.deviceSecretHeader)
            assertEquals("no-store", sendCall.cacheControlHeader)
            assertFalse(sendCall.body.contains("sender_id"))
            assertFalse(sendCall.body.contains("sender_device_id"))

            val sendJson = JSONObject(sendCall.body)
            assertEquals(86_400, sendJson.getInt("ttl_seconds"))
            assertEquals(true, sendJson.getBoolean("silent"))
            assertEquals("circle.close", sendJson.getString("distribution_id"))

            val ackCall = calls[3]
            assertEquals("POST", ackCall.method)
            assertEquals("/v1/broadcasts/ack", ackCall.path)
            val ackJson = JSONObject(ackCall.body)
            assertEquals(2, ackJson.getJSONArray("broadcast_ids").length())
        }
    }

    @Test
    fun wireErrorHandling401Refresh429Cooldown410GoneAndZeroSenderLeakGuard() {
        val clock = AtomicLong(1_000_000L)
        val seq = AtomicInteger(0)

        withLoopbackServer(
            handler = { _, _ ->
                when (seq.incrementAndGet()) {
                    1 -> LoopbackReply(401, """{"error":"token_expired"}""")
                    2 ->
                        LoopbackReply(
                            200,
                            """{"broadcasts":[],"has_more":false,"next_cursor":null}""",
                        )
                    3 ->
                        LoopbackReply(
                            429,
                            """{"error":"too_many_requests"}""",
                            headers =
                                mapOf(
                                    "Cache-Control" to "private, no-store",
                                    "Retry-After" to "10",
                                ),
                        )
                    4 -> LoopbackReply(410, """{"error":"broadcast_gone"}""")
                    5 -> LoopbackReply(401, """{"error":"device_revoked"}""")
                    6 ->
                        LoopbackReply(
                            200,
                            """{"broadcasts":[],"has_more":false,"next_cursor":null}""",
                            headers = mapOf("Cache-Control" to "public, max-age=60"),
                        )
                    else ->
                        LoopbackReply(
                            200,
                            """{"broadcasts":[{"broadcast_id":"$sampleBid1","sender_id":"$peerMayaId","ciphertext":"AAAA","created_at":"2026-12-25T12:00:00+00:00","distribution_hash":"${"a".repeat(64)}","expires_at":"2026-12-26T12:00:00+00:00","silent":true}],"has_more":false,"next_cursor":null}""",
                        )
                }
            }
        ) { baseUrl, _ ->
            var rejectedSeen: String? = null
            val client =
                BroadcastsApiClient(
                    tokenProvider = { rejected ->
                        if (rejected != null) {
                            rejectedSeen = rejected
                            "tok_fresh_2"
                        } else {
                            "tok_stale_1"
                        }
                    },
                    endpoint = baseUrl,
                    clockMs = clock::get,
                    allowCleartextLoopbackForTests = true,
                )

            // 1. 401 refresh retries once with fresh bearer token.
            val page = client.fetchBroadcasts(actorDevice)
            assertTrue(page.broadcasts.isEmpty())
            assertEquals("tok_stale_1", rejectedSeen)

            // 2. 429 Retry-After enforces local per-scope backoff before hitting network again.
            try {
                client.fetchBroadcasts(actorDevice)
                fail("Expected 429 rate limit")
            } catch (err: BroadcastsApiException) {
                assertTrue(err.isRateLimited)
                assertEquals("too_many_requests", err.code)
            }
            try {
                client.fetchBroadcasts(actorDevice)
                fail("Expected local cooldown enforcement while Retry-After active")
            } catch (err: BroadcastsApiException) {
                assertTrue(err.isRateLimited)
                assertEquals("rate_limited", err.code)
            }

            // Advance past 10s Retry-After -> 410 Gone surfaces cleanly.
            clock.addAndGet(12_000L)
            try {
                client.fetchBroadcasts(actorDevice)
                fail("Expected 410 Gone")
            } catch (err: BroadcastsApiException) {
                assertTrue(err.isGone)
                assertEquals(410, err.status)
            }

            // 3. Non-refreshable 401 device_revoked fails closed without infinite refresh.
            try {
                client.fetchBroadcasts(actorDevice)
                fail("Expected 401 device_revoked")
            } catch (err: BroadcastsApiException) {
                assertTrue(err.isUnauthorized)
                assertEquals("device_revoked", err.code)
            }

            // 4. Unsafe public Cache-Control header fails closed!
            try {
                client.fetchBroadcasts(actorDevice)
                fail("Expected unsafe_public_cache_header rejection")
            } catch (err: BroadcastsApiException) {
                assertEquals("unsafe_public_cache_header", err.code)
            }

            // 5. Any leaked sender_id field on wire fails closed!
            try {
                client.fetchBroadcasts(actorDevice)
                fail("Expected forbidden_sender_metadata rejection")
            } catch (err: BroadcastsApiException) {
                assertEquals("forbidden_sender_metadata", err.code)
            }
        }
    }

    @Test
    fun localStoreSyncTtlEviction60GraphemeCapDmReplyRoutingRitualsAndAccountErasure() {
        val tempRoot = Files.createTempDirectory("vipi-floor1-store-test").toFile()
        try {
            // 2026-12-25T08:30:00Z -> Morning ritual window (05:00-11:30 UTC)
            var nowMs = 1_766_651_400_000L
            val store =
                BroadcastsLocalStore(
                    noBackupFilesDir = tempRoot,
                    prefs = null,
                    selfUserId = actorId,
                    selfDisplayName = "Arjun",
                    zoneIdProvider = { ZoneId.of("UTC") },
                    clockMs = { nowMs },
                )
            store.setRitualKeepsakesOptIn(true, nowMs)
            store.registerPeerTimezone(peerMayaId, "Asia/Tokyo", nowMs)
            store.configureCircleSlot(
                circleSlot = 0,
                distributionId = "circle.close",
                keyEpoch = 2,
                memberPeerIds = setOf(peerMayaId),
                nowMs = nowMs,
            )
            store.registerPeerSenderKeyDistribution(
                peerId = peerMayaId,
                distributionId = "circle.close",
                circleSlot = 0,
            )

            // 1. All 6 procedural Daily Ritual scenes are strictly < 10 KB.
            assertEquals(6, DailyRitualProceduralCatalog.ALL_SCENES.size)
            for (spec in DailyRitualProceduralCatalog.ALL_SCENES) {
                assertTrue(
                    "Scene ${spec.sceneId} exceeded 10 KB",
                    spec.serializedByteCount < DailyRitualProceduralCatalog.MAX_SCENE_SPEC_BYTES,
                )
                assertTrue(spec.serializedByteCount > 80)
            }

            // 2. 60-grapheme-cluster Status Note cap across ZWJ emoji, flags, & Hangul.
            val over60 = "👨‍👩‍👧‍👦🇺🇸한글e\u0301".repeat(20)
            val (cappedText, graphemeCount) = store.sanitizeStatusDraft(over60)
            assertEquals(60, graphemeCount)
            assertTrue(
                BroadcastsInnerCodec.validateStatusNote(cappedText, "🍵") is BroadcastCodecResult.Ok
            )
            assertTrue(
                BroadcastsInnerCodec.validateStatusNote(cappedText + "!", null)
                    is BroadcastCodecResult.Err
            )

            // 3. Live syncFromServer + ACK roundtrip over loopback HTTP server.
            val momentEnv =
                BroadcastInnerEnvelope(
                    broadcastId = sampleBid1,
                    sentAtMs = nowMs - 60_000L,
                    expiresAtMs = nowMs + 3_600_000L,
                    audienceSubsetId = "circle.close",
                    keyEpoch = 2,
                    content =
                        BroadcastInnerContent.CircleMoment(
                            mediaBlobId = "77777777-7777-4777-8777-777777777777",
                            mediaSha256 = "d".repeat(64),
                            mimeType = "image/jpeg",
                            widthPx = 1080,
                            heightPx = 1350,
                            caption = "Matcha & morning sketch",
                            thumbnailRef = "sketch_01.jpg",
                        ),
                )
            val innerBytes =
                BroadcastsInnerCodec.encodeInnerEnvelopeJson(momentEnv).toByteArray(Charsets.UTF_8)
            val innerBytesBid2 =
                BroadcastsInnerCodec.encodeInnerEnvelopeJson(
                        momentEnv.copy(broadcastId = sampleBid2)
                    )
                    .toByteArray(Charsets.UTF_8)
            val sampleBid3 = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
            val innerBytesBid3 =
                BroadcastsInnerCodec.encodeInnerEnvelopeJson(
                        momentEnv.copy(broadcastId = sampleBid3)
                    )
                    .toByteArray(Charsets.UTF_8)
            val sampleBid4 = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee"
            val distHash = BroadcastsPolicy.distributionHash("circle.close", 0)
            val otherSlotDistHash = BroadcastsPolicy.distributionHash("circle.family", 1)
            val unauthorizedDistHash = BroadcastsPolicy.distributionHash("forged.dist", null)
            // Maya also holds a SenderKey on slot 1, so ONLY pre-decrypt slot-0 hash binding blocks
            // a cross-slot hash mismatch on circle_slot=0!
            store.registerPeerSenderKeyDistribution(
                peerId = peerMayaId,
                distributionId = "circle.family",
                circleSlot = 1,
            )

            withLoopbackServer(
                handler = { exchange, _ ->
                    when (exchange.requestURI.path) {
                        "/v1/broadcasts" ->
                            LoopbackReply(
                                200,
                                """{"broadcasts":[
                                    {"broadcast_id":"$sampleBid1","circle_slot":0,"ciphertext":"${BroadcastsPolicy.encodeBase64(innerBytes)}","created_at":"2026-12-25T08:29:00+00:00","distribution_hash":"$distHash","expires_at":"2026-12-25T09:30:00+00:00","kind":"circle_moment","media_blob_id":null,"sealed_header":null,"silent":true},
                                    {"broadcast_id":"$sampleBid2","circle_slot":0,"ciphertext":"${BroadcastsPolicy.encodeBase64(innerBytesBid2)}","created_at":"2026-12-25T08:29:00+00:00","distribution_hash":"$otherSlotDistHash","expires_at":"2026-12-25T09:30:00+00:00","kind":"circle_moment","media_blob_id":null,"sealed_header":null,"silent":true},
                                    {"broadcast_id":"$sampleBid3","circle_slot":null,"ciphertext":"${BroadcastsPolicy.encodeBase64(innerBytesBid3)}","created_at":"2026-12-25T08:29:00+00:00","distribution_hash":"$unauthorizedDistHash","expires_at":"2026-12-25T09:30:00+00:00","kind":"circle_moment","media_blob_id":null,"sealed_header":null,"silent":true},
                                    {"broadcast_id":"$sampleBid4","circle_slot":0,"ciphertext":"${BroadcastsPolicy.encodeBase64(innerBytes)}","created_at":"2026-12-25T08:29:00+00:00","distribution_hash":"$distHash","expires_at":"2026-12-25T09:30:00+00:00","kind":"circle_moment","media_blob_id":null,"sealed_header":null,"silent":true}
                                ],"has_more":false,"next_cursor":null}""",
                            )
                        "/v1/broadcasts/ack" ->
                            LoopbackReply(
                                200,
                                """{"acknowledged_count":1,"acknowledged_ids":["$sampleBid1"]}""",
                            )
                        else -> LoopbackReply(404, """{"error":"not_found"}""")
                    }
                }
            ) { baseUrl, calls ->
                val apiClient =
                    BroadcastsApiClient(
                        tokenProvider = { "tok_sync" },
                        endpoint = baseUrl,
                        clockMs = { nowMs },
                        allowCleartextLoopbackForTests = true,
                    )
                val decryptedWireIds = ArrayList<String>()
                val ingested =
                    store.syncFromServer(
                        apiClient = apiClient,
                        device = actorDevice,
                        decryptor = { wireItem, recvMs ->
                            decryptedWireIds.add(wireItem.broadcastId)
                            val decoded =
                                BroadcastsInnerCodec.decodeInnerEnvelopeJson(
                                    wireItem.ciphertext.toString(Charsets.UTF_8)
                                )
                            (decoded as? BroadcastCodecResult.Ok)?.value?.let { env ->
                                DecryptedBroadcastRecord(
                                    authenticatedSenderId = peerMayaId,
                                    senderDisplayName = "Maya",
                                    envelope = env,
                                    receivedAtMs = recvMs,
                                )
                            }
                        },
                        nowMs = nowMs,
                    )
                // sampleBid1 ingested; sampleBid2 blocked pre-decrypt by slot-0 distribution_hash;
                // sampleBid3 blocked post-decrypt by sender distribution authorization;
                // sampleBid4 blocked by outer/inner broadcast_id mismatch!
                assertEquals(1, ingested)
                assertFalse(sampleBid2 in decryptedWireIds)
                assertNotNull(store.localState.activePayloads[sampleBid1])
                assertNull(store.localState.activePayloads[sampleBid2])
                assertNull(store.localState.activePayloads[sampleBid3])
                assertNull(store.localState.activePayloads[sampleBid4])
                assertEquals(2, calls.size)
                assertEquals("/v1/broadcasts/ack", calls[1].path)
            }

            // Ingest cross-TZ Tokyo Goodnight Ritual + Sunday Digest.
            val ritualBid = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
            assertTrue(
                store.ingestDecryptedRecord(
                    DecryptedBroadcastRecord(
                        authenticatedSenderId = peerMayaId,
                        senderDisplayName = "Maya",
                        envelope =
                            BroadcastInnerEnvelope(
                                broadcastId = ritualBid,
                                sentAtMs = nowMs - 30_000L,
                                expiresAtMs = nowMs + 7_200_000L,
                                audienceSubsetId = "circle.close",
                                keyEpoch = 2,
                                content =
                                    BroadcastInnerContent.GreetingRitual(
                                        ritualKind = GreetingRitualKind.GOODNIGHT,
                                        sceneId = "starry_window",
                                        note = "Goodnight from Tokyo",
                                    ),
                            ),
                        receivedAtMs = nowMs,
                    ),
                    nowMs = nowMs,
                )
            )

            val morningDeck = store.currentDeck(nowMs = nowMs)
            assertEquals(ActiveRitualWindow.MORNING, morningDeck.activeRitualWindow)
            assertEquals(2, morningDeck.cards.size)
            val cluster =
                morningDeck.cards.filterIsInstance<BroadcastDeckCard.RitualClusterCard>().single()
            assertEquals(1, cluster.abroadCount)

            // 4. 1-tap private 1:1 DM reply routing & self/digest rejection.
            var routedPeerId: String? = null
            var routedThreadKind: String? = null
            val replyRes =
                store.routePrivateDmReply(
                    broadcastId = sampleBid1,
                    replyText = "Love that sketch!",
                    nowMs = nowMs,
                ) { peerId, stub ->
                    routedPeerId = peerId
                    routedThreadKind = stub.targetThreadKind
                }
            assertTrue(replyRes is BroadcastCodecResult.Ok)
            assertEquals(peerMayaId, routedPeerId)
            assertEquals("direct_1to1", routedThreadKind)

            // Reload from disk verifies persistence & zero-vault-key widget snapshot.
            store.flushPendingWrites()
            val reloaded =
                BroadcastsLocalStore(
                    noBackupFilesDir = tempRoot,
                    prefs = null,
                    selfUserId = actorId,
                    zoneIdProvider = { ZoneId.of("UTC") },
                    clockMs = { nowMs },
                )
            assertNotNull(reloaded.localState.activePayloads[sampleBid1])
            val widgetFile = File(tempRoot, "broadcasts/broadcast-widget-snapshot.json")
            assertTrue(widgetFile.isFile)
            val widgetJson = widgetFile.readText(Charsets.UTF_8)
            assertTrue(widgetJson.contains("\"contains_vault_key_material\":false"))
            assertFalse(widgetJson.contains("sender_id"))

            // 5. Advance clock +4.5h to 13:00 UTC -> sampleBid1 TTL expired & ritual dissolved!
            nowMs += 4 * 3_600_000L + 1_800_000L
            val middayDeck = store.currentDeck(nowMs = nowMs)
            assertEquals(ActiveRitualWindow.DISSOLVED, middayDeck.activeRitualWindow)
            assertTrue(middayDeck.cards.isEmpty())
            assertNull(store.localState.activePayloads[sampleBid1])
            assertNull(store.localState.pendingDmReplyStubs[sampleBid1])

            // 6. Peer wipe bumps Circle slot keyEpoch; account erasure wipes everything cleanly.
            store.wipePeer(peerMayaId, nowMs)
            assertFalse(store.localState.hasResidueForPeer(peerMayaId))
            assertEquals(3, store.localState.circleSlots[0]?.keyEpoch)
            assertTrue(store.localState.circleSlots[0]?.needsKeyRotation == true)

            BroadcastsLocalStore.clearForAccountDeletion(tempRoot, null)
            assertFalse(File(tempRoot, BroadcastsLocalStore.DIR_NAME).exists())
            assertTrue(store.localState.isCompletelyEmpty)
            assertTrue(reloaded.localState.isCompletelyEmpty)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun highDpiGuavaAndInkVisualProofRendersAllFourPanelsCleanly() {
        val customTarget =
            System.getenv("VIPI_FLOOR1_PROOF_OUT")?.trim()?.takeIf { it.isNotEmpty() }
        val outFile =
            if (customTarget != null) {
                File(customTarget)
            } else {
                Files.createTempFile("floor1_broadcasts_proof_", ".png").toFile()
            }
        try {
            val deck = Floor1BroadcastsVisualProofRenderer.renderProofPng(outFile)
            val uiState = Floor1BroadcastsUiState(deck = deck)
            assertEquals(5, uiState.deck.cards.size)
            assertTrue(outFile.isFile && outFile.length() > 80_000L)
            val decoded = ImageIO.read(outFile)
            assertNotNull(decoded)
            assertEquals(Floor1BroadcastsVisualProofRenderer.WIDTH_PX, decoded.width)
            assertEquals(Floor1BroadcastsVisualProofRenderer.HEIGHT_PX, decoded.height)
        } finally {
            if (customTarget == null) {
                outFile.delete()
            }
        }
    }

    @Test
    fun broadcastMediaBlobIdAndStructuredReplyQuoteMatchIosParity() {
        val blobId = "77777777-7777-4777-8777-777777777777"
        val broadcastId = "11111111-1111-4111-8111-111111111111"
        val peerId = java.util.UUID.fromString("22222222-2222-4222-8222-222222222222")
        val voiceContent =
            BroadcastInnerContent.VoicePostcard(
                mediaBlobId = blobId,
                mediaSha256 = "a".repeat(64),
                mimeType = "audio/mp4",
                durationMs = 9_600L,
                waveformSamples = listOf(20, 45, 70),
                transcriptHint = null,
            )
        val momentContent =
            BroadcastInnerContent.CircleMoment(
                mediaBlobId = blobId,
                mediaSha256 = "b".repeat(64),
                mimeType = "image/jpeg",
                widthPx = 1080,
                heightPx = 1350,
                caption = "Coffee",
                thumbnailRef = null,
            )
        assertEquals(
            blobId,
            co.fallsoft.vipi.chat.CircleBroadcastPublisher.resolveBroadcastMediaBlobId(
                voiceContent
            ),
        )
        assertEquals(
            blobId,
            co.fallsoft.vipi.chat.CircleBroadcastPublisher.resolveBroadcastMediaBlobId(
                momentContent
            ),
        )
        assertNull(
            co.fallsoft.vipi.chat.CircleBroadcastPublisher.resolveBroadcastMediaBlobId(
                BroadcastInnerContent.StatusNote(text = "Calm evening", moodEmoji = "🌙")
            )
        )

        val nowMs = 1_766_652_000_000L
        val record =
            DecryptedBroadcastRecord(
                authenticatedSenderId = peerId.toString(),
                senderDisplayName = "Maya",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = broadcastId,
                        sentAtMs = nowMs - 10_000L,
                        expiresAtMs = nowMs + 3_600_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 1,
                        content = voiceContent,
                    ),
                receivedAtMs = nowMs,
            )
        val stubRes =
            co.fallsoft.vipi.broadcasts.BroadcastsDeckEngine.buildPrivateDmReplyStub(
                record = record,
                selfUserId = "self-user",
                replyText = "Sounds so peaceful!",
                nowMs = nowMs,
            )
        assertTrue(stubRes is BroadcastCodecResult.Ok)
        val stub = (stubRes as BroadcastCodecResult.Ok).value
        assertEquals("Voice postcard (10s)", stub.previewSnippet)

        val features = co.fallsoft.vipi.chat.buildBroadcastReplyFeatures(stub, peerId)
        assertNotNull(features)
        val reply = features!!.reply
        assertNotNull(reply)
        assertEquals(java.util.UUID.fromString(broadcastId), reply!!.message)
        assertEquals(peerId, reply.sender)
        assertEquals("text", reply.kind)
        assertEquals("Voice postcard (10s)", reply.excerpt)
    }

    @Test
    fun publishPreparedBroadcastSerializesMediaBlobIdOnWire() =
        kotlinx.coroutines.runBlocking {
            val blobId = "77777777-7777-4777-8777-777777777777"
            val broadcastId = "33333333-3333-4333-8333-333333333333"
            val nowMs = 1_766_652_000_000L
            var capturedBody = ""
            val server =
                com.sun.net.httpserver.HttpServer.create(
                    java.net.InetSocketAddress("127.0.0.1", 0),
                    0,
                )
            server.createContext("/v1/broadcasts") { ex ->
                capturedBody = ex.requestBody.readBytes().toString(Charsets.UTF_8)
                val resp =
                    """{"broadcast_id":"$broadcastId","delivered_count":1,"expires_at":"2026-12-26T12:00:00+00:00","silent":true}"""
                        .toByteArray(Charsets.UTF_8)
                ex.responseHeaders.add("Content-Type", "application/json")
                ex.sendResponseHeaders(200, resp.size.toLong())
                ex.responseBody.use { it.write(resp) }
            }
            server.start()
            val tempRoot = Files.createTempDirectory("vipi-broadcast-media-blob-").toFile()
            try {
                val store =
                    BroadcastsLocalStore(
                        noBackupFilesDir = tempRoot,
                        prefs = null,
                        selfUserId = "44444444-4444-4444-8444-444444444444",
                        clockMs = { nowMs },
                    )
                val apiClient =
                    BroadcastsApiClient(
                        tokenProvider = { "tok-loopback" },
                        endpoint = "http://127.0.0.1:${server.address.port}",
                        allowCleartextLoopbackForTests = true,
                    )
                val voice =
                    BroadcastInnerContent.VoicePostcard(
                        mediaBlobId = blobId,
                        mediaSha256 = "c".repeat(64),
                        mimeType = "audio/mp4",
                        durationMs = 9_600L,
                        waveformSamples = listOf(25, 50, 75),
                        transcriptHint = null,
                    )
                val env =
                    BroadcastInnerEnvelope(
                        broadcastId = broadcastId,
                        sentAtMs = nowMs,
                        expiresAtMs = nowMs + 86_400_000L,
                        audienceSubsetId = "circle.close",
                        keyEpoch = 1,
                        content = voice,
                    )
                val device =
                    co.fallsoft.vipi.transport.DeviceCredential(
                        java.util.UUID.fromString("55555555-5555-4555-8555-555555555555"),
                        "tok-device",
                    )
                store.publishPreparedBroadcast(
                    co.fallsoft.vipi.broadcasts.PreparedBroadcastPublishRequest(
                        envelope = env,
                        ciphertext = ByteArray(48) { idx -> (idx + 7).toByte() },
                        recipients =
                            listOf(
                                BroadcastRecipientWireTarget(
                                    recipientId = "66666666-6666-4666-8666-666666666666",
                                    recipientDeviceId = "88888888-8888-4888-8888-888888888888",
                                    sealedHeader = ByteArray(48) { idx -> (idx + 1).toByte() },
                                )
                            ),
                        apiClient = apiClient,
                        device = device,
                        mediaBlobId = blobId,
                        nowMs = nowMs,
                    )
                )
                store.flushPendingWrites()
                val bodyJson = org.json.JSONObject(capturedBody)
                assertEquals(blobId, bodyJson.optString("media_blob_id"))
            } finally {
                server.stop(0)
                BroadcastsLocalStore.clearForAccountDeletion(tempRoot, null)
                tempRoot.deleteRecursively()
            }
        }
}
