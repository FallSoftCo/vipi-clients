package co.fallsoft.vipi

import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.DurableSignalStore
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.groups.BroadcastDecryptResult
import co.fallsoft.vipi.groups.BroadcastItem
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupPreferences
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupV2BroadcastPayload
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.GroupsV2BroadcastCodec
import co.fallsoft.vipi.groups.GroupsV2Coordinator
import co.fallsoft.vipi.groups.GroupsV2CryptoBackend
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceClient
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Optional
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.signal.libsignal.metadata.certificate.CertificateValidator
import org.signal.libsignal.metadata.certificate.InvalidCertificateException
import org.signal.libsignal.metadata.certificate.ServerCertificate
import org.signal.libsignal.protocol.ecc.ECKeyPair

class A3ClockAndOrderingUnitTest {

    private val baseUrl = "https://api.mambovipi.app".toHttpUrl()
    private val sampleServerMs = 1_766_250_000_000L

    private fun buildResponse(
        url: String = "https://api.mambovipi.app/v1/messages/pending",
        code: Int = 200,
        headers: List<Pair<String, String>> = emptyList(),
        cached: Boolean = false,
        redirected: Boolean = false,
    ): Response {
        val req = Request.Builder().url(url).build()
        val builder =
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_2)
                .code(code)
                .message(if (code in 200..299) "OK" else "ERR")
                .body("{}".toResponseBody("application/json".toMediaType()))
        for ((k, v) in headers) builder.addHeader(k, v)
        if (cached) {
            builder.cacheResponse(
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_2)
                    .code(200)
                    .message("OK")
                    .build()
            )
        }
        if (redirected) {
            val priorReq = Request.Builder().url("https://api.mambovipi.app/old").build()
            builder.priorResponse(
                Response.Builder()
                    .request(priorReq)
                    .protocol(Protocol.HTTP_2)
                    .code(302)
                    .message("Found")
                    .build()
            )
        }
        return builder.build()
    }

    private fun rfc1123(epochMs: Long): String =
        DateTimeFormatter.RFC_1123_DATE_TIME.format(
            Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC)
        )

    @Test
    fun serverClockAcceptsValidSamplesAndPrefersExplicitSenderCert() {
        val clock = ServerClock()
        val skew = 15L * 60L * 1_000L
        val localWall = sampleServerMs - skew

        // Explicit /v1/sender-certificate sample anchors with half-RTT midpoint.
        assertTrue(
            clock.recordHttpResponse(
                response = buildResponse("https://api.mambovipi.app/v1/sender-certificate"),
                expectedBaseUrl = baseUrl,
                rttMs = 400L,
                explicitServerNowMs = sampleServerMs,
                fromExplicitEndpoint = true,
                localWallMs = localWall,
                monoMs = 10_000L,
            )
        )
        assertEquals(sampleServerMs + 200L, clock.effectiveServerNowMs(localWall, 10_000L))
        assertEquals(
            sampleServerMs + 200L + 5_000L,
            clock.effectiveServerNowMs(localWall + 5_000L, 15_000L),
        )

        // HTTP Date fallback within 10 minutes is ignored while explicit anchor is fresh.
        val otherDateMs = sampleServerMs + 60_000L
        assertFalse(
            clock.recordHttpResponse(
                response =
                    buildResponse(headers = listOf("Date" to rfc1123(otherDateMs), "Age" to " 0 ")),
                expectedBaseUrl = baseUrl,
                rttMs = 100L,
                localWallMs = localWall + 5_000L,
                monoMs = 10_000L + ServerClock.EXPLICIT_SAMPLE_PREFERENCE_MS - 1L,
            )
        )
        assertEquals(
            sampleServerMs + 200L + 5_000L,
            clock.effectiveServerNowMs(localWall + 5_000L, 15_000L),
        )

        // Once 10 minutes elapse, HTTP Date fallback is accepted.
        val laterMono = 10_000L + ServerClock.EXPLICIT_SAMPLE_PREFERENCE_MS
        val laterWall = localWall + ServerClock.EXPLICIT_SAMPLE_PREFERENCE_MS
        assertTrue(
            clock.recordHttpResponse(
                response =
                    buildResponse(headers = listOf("Date" to rfc1123(otherDateMs), "Age" to "0")),
                expectedBaseUrl = baseUrl,
                rttMs = 200L,
                localWallMs = laterWall,
                monoMs = laterMono,
            )
        )
        val expectedRounded = (otherDateMs / 1_000L) * 1_000L + 100L
        assertEquals(expectedRounded, clock.effectiveServerNowMs(laterWall, laterMono))

        // Explicit :443 matches default HTTPS port 443.
        assertTrue(
            clock.recordHttpResponse(
                response =
                    buildResponse(
                        "https://api.mambovipi.app:443/v1/messages/pending",
                        headers = listOf("Date" to rfc1123(otherDateMs)),
                    ),
                expectedBaseUrl = baseUrl,
                rttMs = 0L,
                localWallMs = laterWall,
                monoMs = laterMono + ServerClock.EXPLICIT_SAMPLE_PREFERENCE_MS,
            )
        )
    }

    @Test
    fun serverClockRejectsUnsafeResponsesAndInvalidAgeOrPlausibility() {
        val clock = ServerClock()
        val date = rfc1123(sampleServerMs)

        // RTT > 10s and negative RTT
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(headers = listOf("Date" to date)),
                baseUrl,
                10_001L,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(headers = listOf("Date" to date)),
                baseUrl,
                -1L,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        // Non-2xx
        for (code in listOf(302, 304, 400, 429, 500)) {
            assertFalse(
                clock.recordHttpResponse(
                    buildResponse(code = code, headers = listOf("Date" to date)),
                    baseUrl,
                    50L,
                    localWallMs = sampleServerMs,
                    monoMs = 1_000L,
                )
            )
        }
        // HTTP scheme, wrong host, and :8443 port mismatch
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(
                    "http://api.mambovipi.app/v1/messages/pending",
                    headers = listOf("Date" to date),
                ),
                baseUrl,
                50L,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(
                    "https://evil.example/v1/messages/pending",
                    headers = listOf("Date" to date),
                ),
                baseUrl,
                50L,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(
                    "https://api.mambovipi.app:8443/v1/messages/pending",
                    headers = listOf("Date" to date),
                ),
                baseUrl,
                50L,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(
                    "https://api.mambovipi.app/v1/messages/pending",
                    headers = listOf("Date" to date),
                ),
                "https://api.mambovipi.app:8443".toHttpUrl(),
                50L,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        // Redirect & OkHttp cacheResponse
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(headers = listOf("Date" to date), redirected = true),
                baseUrl,
                50L,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(headers = listOf("Date" to date), cached = true),
                baseUrl,
                50L,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        // Strict Age header enforcement (including leading-zero "00")
        for (badAge in listOf("00", "1", "120", "120, 0", "0, 0", "0.0", "+0", "-0", "", "abc")) {
            assertFalse(
                "Age=$badAge should be rejected",
                clock.recordHttpResponse(
                    buildResponse(headers = listOf("Date" to date, "Age" to badAge)),
                    baseUrl,
                    50L,
                    localWallMs = sampleServerMs,
                    monoMs = 1_000L,
                ),
            )
        }
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(headers = listOf("Date" to date, "Age" to "0", "Age" to "5")),
                baseUrl,
                50L,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        // Conflicting Date headers & malformed explicit server_now_ms
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(
                    headers = listOf("Date" to date, "Date" to rfc1123(sampleServerMs + 5_000L))
                ),
                baseUrl,
                50L,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        assertFalse(
            clock.recordHttpResponse(
                buildResponse(headers = listOf("Date" to date)),
                baseUrl,
                50L,
                explicitServerNowMs = null,
                hasMalformedExplicitServerNow = true,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        // Implausible serverNowMs
        for (badMs in
            listOf(
                0L,
                1L,
                ServerClock.MIN_PLAUSIBLE_SERVER_MS - 1L,
                ServerClock.MAX_PLAUSIBLE_SERVER_MS + 1L,
            )) {
            assertFalse(
                clock.recordAuthenticatedSample(
                    badMs,
                    10L,
                    true,
                    baseUrl,
                    baseUrl,
                    localWallMs = sampleServerMs,
                    monoMs = 1_000L,
                )
            )
        }
        // Valid boundaries
        assertTrue(
            clock.recordAuthenticatedSample(
                ServerClock.MIN_PLAUSIBLE_SERVER_MS,
                0L,
                true,
                baseUrl,
                baseUrl,
                localWallMs = sampleServerMs,
                monoMs = 1_000L,
            )
        )
        assertTrue(
            clock.recordAuthenticatedSample(
                ServerClock.MAX_PLAUSIBLE_SERVER_MS,
                0L,
                true,
                baseUrl,
                baseUrl,
                localWallMs = sampleServerMs,
                monoMs = 2_000L,
            )
        )
        // Strict HTTP date formats (rejects impossible calendar dates like 31 Feb 2026)
        assertNotNull(ServerClock.parseHttpDateMs("Sun, 20 Dec 2026 19:00:00 GMT"))
        assertNotNull(ServerClock.parseHttpDateMs("Sunday, 20-Dec-26 19:00:00 GMT"))
        assertNotNull(ServerClock.parseHttpDateMs("Sun Dec 20 19:00:00 2026"))
        assertNotNull(ServerClock.parseHttpDateMs("Sun Dec  6 19:00:00 2026"))
        assertNull(ServerClock.parseHttpDateMs("Sun, 31 Feb 2026 19:00:00 GMT"))
        assertNull(ServerClock.parseHttpDateMs("Sat, 31 Feb 26 19:00:00 GMT"))
        assertNull(ServerClock.parseHttpDateMs("Sat Feb 31 19:00:00 2026"))
        assertNull(ServerClock.parseHttpDateMs("Mon, 20 Dec 2026 19:00:00 GMT"))
        assertNull(ServerClock.parseHttpDateMs("not-a-date"))
    }

    @Test
    fun serverClockInvalidatesOnWallJumpMonoRegressionOverflowResetAndConcurrency() {
        val clock = ServerClock()
        val localWall = sampleServerMs - 60_000L
        assertTrue(
            clock.recordAuthenticatedSample(
                sampleServerMs,
                0L,
                true,
                baseUrl,
                baseUrl,
                localWallMs = localWall,
                monoMs = 10_000L,
            )
        )
        // Exact 30_000 ms drift remains valid
        assertEquals(
            sampleServerMs + 1_000L,
            clock.effectiveServerNowMs(localWall + 31_000L, 11_000L),
        )
        // 30_001 ms wall jump invalidates immediately
        assertEquals(localWall + 31_001L, clock.effectiveServerNowMs(localWall + 31_001L, 11_000L))
        assertEquals(0L, clock.offsetMs(localWall + 1_000L, 11_000L))

        // Monotonic regression invalidates both effectiveServerNowMs and stale lastExplicitMonoMs
        assertTrue(
            clock.recordAuthenticatedSample(
                sampleServerMs,
                0L,
                true,
                baseUrl,
                baseUrl,
                localWallMs = localWall,
                monoMs = 10_000L,
            )
        )
        assertEquals(localWall + 500L, clock.effectiveServerNowMs(localWall + 500L, 9_999L))
        assertEquals(0L, clock.offsetMs(localWall + 1_000L, 11_000L))

        // Monotonic regression during a non-explicit sample must clear stale explicit preference.
        assertTrue(
            clock.recordAuthenticatedSample(
                sampleServerMs,
                0L,
                true,
                baseUrl,
                baseUrl,
                localWallMs = localWall,
                monoMs = 50_000L,
            )
        )
        assertTrue(
            clock.recordAuthenticatedSample(
                sampleServerMs + 5_000L,
                0L,
                false,
                baseUrl,
                baseUrl,
                localWallMs = localWall,
                monoMs = 10_000L,
            )
        )
        // Because stale lastExplicitMonoMs=50_000 was cleared, a later non-explicit sample at
        // 50_100 succeeds.
        assertTrue(
            clock.recordAuthenticatedSample(
                sampleServerMs + 9_000L,
                0L,
                false,
                baseUrl,
                baseUrl,
                localWallMs = localWall,
                monoMs = 50_100L,
            )
        )
        assertEquals(sampleServerMs + 9_000L, clock.effectiveServerNowMs(localWall, 50_100L))

        // Overflow-safe subtraction check
        assertTrue(
            clock.recordAuthenticatedSample(
                sampleServerMs,
                0L,
                true,
                baseUrl,
                baseUrl,
                localWallMs = Long.MIN_VALUE + 5L,
                monoMs = 10_000L,
            )
        )
        assertEquals(Long.MAX_VALUE, clock.effectiveServerNowMs(Long.MAX_VALUE, 10_001L))
        assertNull(ServerClock.subtractChecked(Long.MAX_VALUE, -1L))
        assertNull(ServerClock.subtractChecked(Long.MIN_VALUE, 1L))

        // Reset clears anchor immediately
        assertTrue(
            clock.recordAuthenticatedSample(
                sampleServerMs,
                0L,
                true,
                baseUrl,
                baseUrl,
                localWallMs = localWall,
                monoMs = 10_000L,
            )
        )
        assertEquals(60_000L, clock.offsetMs(localWall, 10_000L))
        clock.reset()
        assertEquals(0L, clock.offsetMs(localWall, 10_000L))

        // Concurrent reader/writer safety
        val pool = Executors.newFixedThreadPool(8)
        val latch = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>(null)
        val tasks =
            (0 until 8).map { worker ->
                pool.submit {
                    try {
                        latch.await()
                        for (i in 0 until 500) {
                            val mono = 100_000L + i
                            val wall = sampleServerMs - 10_000L + i
                            if (worker % 2 == 0) {
                                clock.recordAuthenticatedSample(
                                    sampleServerMs + i,
                                    20L,
                                    i % 5 == 0,
                                    baseUrl,
                                    baseUrl,
                                    localWallMs = wall,
                                    monoMs = mono,
                                )
                            } else {
                                val eff = clock.effectiveServerNowMs(wall, mono)
                                val cert = clock.sealedCertCheckNowMs(wall, mono)
                                assertTrue(cert >= wall)
                                assertTrue(eff == wall || eff == wall + 10_010L)
                            }
                        }
                    } catch (t: Throwable) {
                        failure.compareAndSet(null, t)
                    }
                }
            }
        latch.countDown()
        tasks.forEach { it.get(10, TimeUnit.SECONDS) }
        pool.shutdownNow()
        assertNull(failure.get())
    }

    @Test
    fun negativeServerOffsetNeverExtendsExpiredSenderCertificate() {
        val clock = ServerClock()
        val serverNow = sampleServerMs
        val fastPhoneWall = serverNow + 25L * 3_600_000L // +25h fast clock
        val expiresMs = serverNow + 24L * 3_600_000L // 24h cert from real serverNow

        assertTrue(
            clock.recordAuthenticatedSample(
                serverNowMs = serverNow,
                rttMs = 0L,
                fromExplicitEndpoint = true,
                responseUrl = baseUrl,
                expectedBaseUrl = baseUrl,
                localWallMs = fastPhoneWall,
                monoMs = 100_000L,
            )
        )
        assertTrue(clock.offsetMs(fastPhoneWall, 100_000L) < -24L * 3_600_000L)
        assertEquals(fastPhoneWall, clock.sealedCertCheckNowMs(fastPhoneWall, 100_000L))

        val trustRoot = ECKeyPair.generate()
        val serverPair = ECKeyPair.generate()
        val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
        val vault = TestVaultStore()
        val mono = AtomicLong(100_000L)
        val keys = SignalKeys(DurableSignalStore(vault), mono::get)
        val pubB64 = keys.publication(serverNow, 1).getString("identity_key")
        val identityPub =
            org.signal.libsignal.protocol.ecc.ECPublicKey(Base64.getDecoder().decode(pubB64))
        val cert =
            serverCert.issue(
                serverPair.privateKey,
                vault.account.toString(),
                Optional.empty(),
                1,
                identityPub,
                expiresMs,
            )
        keys.saveSenderCertificate(
            bytes = cert.serialized,
            expiresMs = expiresMs,
            serverNowMs = serverNow,
            fetchedAtWallMs = fastPhoneWall,
        )

        val checkNow = clock.sealedCertCheckNowMs(fastPhoneWall, 100_000L)
        // Must return null even though server_now_ms != null and monoRemaining is ~24h!
        assertNull(keys.cachedSenderCertificate(checkNow))
        assertThrows(InvalidCertificateException::class.java) {
            CertificateValidator(listOf(trustRoot.publicKey)).validate(cert, checkNow)
        }
    }

    @Test
    fun skewedPhoneGv2FreshnessExactBoundaryAndDmOrdering() {
        val groupId = UUID.randomUUID()
        val senderId = UUID.randomUUID()
        val senderDevice = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val createdAt = sampleServerMs
        val group =
            GroupSnapshot(
                id = groupId,
                title = "GV2 Skew",
                epoch = 1,
                state = "active",
                members =
                    listOf(
                        GroupMember(senderId, "Alice", "alice", GroupRole.OWNER, 1, senderDevice)
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        val wire =
            GroupV2BroadcastPayload(
                messageId = msgId.toString().lowercase(),
                groupId = groupId.toString().lowercase(),
                senderId = senderId.toString().lowercase(),
                senderDeviceId = senderDevice.toString().lowercase(),
                epoch = 1,
                membershipRevision = 1,
                createdAtMs = createdAt,
                text = "hello gv2",
            )
        val item =
            BroadcastItem(
                seq = 1L,
                messageId = msgId,
                senderId = senderId,
                senderDeviceId = senderDevice,
                epoch = 1,
                kind = "message",
                cipherType = 1,
                ciphertextB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 1 }),
                attachmentIds = emptyList(),
                silent = false,
                createdAtMs = createdAt,
                expiresAt = Instant.ofEpochMilli(createdAt + 7L * 86_400_000L).toString(),
            )
        assertEquals(7L * 86_400_000L + 300_000L, GroupsV2BroadcastCodec.MAX_BROADCAST_TTL_MS)
        val exactBoundary = createdAt + GroupsV2BroadcastCodec.MAX_BROADCAST_TTL_MS
        assertEquals(
            "hello gv2",
            GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                    group,
                    item,
                    wire.encode(),
                    exactBoundary,
                )
                .message
                .text,
        )
        assertThrows(IllegalArgumentException::class.java) {
            GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                group,
                item,
                wire.encode(),
                exactBoundary + 1L,
            )
        }

        // -15m skewed phone: outgoing DM accepted at T+5s sorts after delayed incoming DM accepted
        // at T.
        val clock = ServerClock()
        val skewedWall = sampleServerMs - 15L * 60L * 1_000L
        assertTrue(
            clock.recordAuthenticatedSample(
                sampleServerMs,
                0L,
                true,
                baseUrl,
                baseUrl,
                localWallMs = skewedWall,
                monoMs = 5_000L,
            )
        )
        val effectiveNow = clock.effectiveServerNowMs(skewedWall, 5_000L)
        assertEquals(sampleServerMs, effectiveNow)

        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val journal = MessageJournal(vault)
        val history = ConversationHistory(vault)

        val delayedIncomingId = UUID.randomUUID()
        val delayedEnv =
            ChatEnvelope(
                delayedIncomingId,
                peer,
                account,
                sampleServerMs - 15L * 60L * 1_000L,
                3,
                ByteArray(48) { 2 },
            )
        journal.receive(
            delayedEnv,
            effectiveNow,
            serverAcceptedAtMs = sampleServerMs,
            validateRoute = {},
        ) { _, _ ->
            JSONObject()
                .put("version", 1)
                .put("id", delayedIncomingId.toString())
                .put("sender", peer.toString())
                .put("recipient", account.toString())
                .put("createdAt", delayedEnv.createdAt)
                .put("text", "delayed incoming")
                .toString()
                .toByteArray(Charsets.UTF_8)
        }

        val outgoingId = UUID.randomUUID()
        journal.queue(
            id = outgoingId,
            recipient = peer,
            text = "outgoing reply",
            createdAt = sampleServerMs - 10L * 60L * 1_000L,
            now = effectiveNow,
        ) { _ ->
            3 to ByteArray(48) { 3 }
        }
        // Before server acceptance, delayed incoming (accepted=T) leads over outgoing
        // (created=T-10m).
        assertEquals(delayedIncomingId, history.threads().first().latest?.id)
        // Once server accepts outgoing at T+5s, outgoing leads in timeline &
        // threads().first().latest!
        journal.applyStatus(outgoingId, "accepted", serverAcceptedAtMs = sampleServerMs + 5_000L)
        assertEquals(outgoingId, history.threads().first().latest?.id)
        assertEquals(listOf(outgoingId, delayedIncomingId), history.messages(peer).map { it.id })
        assertEquals(
            listOf(delayedIncomingId, outgoingId),
            history.messages(peer).sortedWith(ChatItem.ascendingComparator).map { it.id },
        )
    }

    @Test
    fun outOfOrderServerAcceptedAtPreservesBackupExportAndCursorMonotonicity() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val journal = MessageJournal(vault)
        val history = ConversationHistory(vault)

        val m1Id = UUID.randomUUID()
        val m2Id = UUID.randomUUID()
        val m1Env = ChatEnvelope(m1Id, peer, account, 100L, 3, ByteArray(48) { 4 })
        val m2Env = ChatEnvelope(m2Id, peer, account, 200L, 3, ByteArray(48) { 5 })

        fun payload(env: ChatEnvelope, text: String) =
            JSONObject()
                .put("version", 1)
                .put("id", env.id.toString())
                .put("sender", peer.toString())
                .put("recipient", account.toString())
                .put("createdAt", env.createdAt)
                .put("text", text)
                .toString()
                .toByteArray(Charsets.UTF_8)

        journal.receive(m1Env, 600L, serverAcceptedAtMs = 500L, validateRoute = {}) { _, _ ->
            payload(m1Env, "M1")
        }
        journal.receive(m2Env, 600L, serverAcceptedAtMs = 200L, validateRoute = {}) { _, _ ->
            payload(m2Env, "M2")
        }

        val rawThread = vault.transaction {
            JSONObject(
                requireNotNull(vault.get("thread", peer.toString())).toString(Charsets.UTF_8)
            )
        }
        assertTrue(
            "Summary.latest must stay cursor-monotonic at M2 (200)",
            rawThread.getString("latest").endsWith("/$m2Id"),
        )
        assertTrue(
            "Summary.latestDisplay must point to M1 (accepted=500)",
            rawThread.getString("latestDisplay").endsWith("/$m1Id"),
        )
        assertEquals(m1Id, history.threads().first().latest?.id)
        assertEquals(listOf(m1Id, m2Id), history.messages(peer).map { it.id })

        val backupFile: File = Files.createTempFile("a3-backup-", ".vipi").toFile()
        val password = "CorrectHorseBatteryStaple!99"
        try {
            val backupStore = HistoryBackupStore(vault)
            val summary = backupStore.export(backupFile, password)
            assertEquals(2, summary.messages)
            val exportedIds = readExportedMessageIds(backupFile, password, account)
            assertEquals(setOf(m1Id, m2Id), exportedIds)
        } finally {
            backupFile.delete()
        }
    }

    private fun readExportedMessageIds(file: File, password: String, account: UUID): Set<UUID> {
        val ids = mutableSetOf<UUID>()
        DataInputStream(BufferedInputStream(FileInputStream(file))).use { input ->
            val header = ByteArray(36).also(input::readFully)
            assertEquals("VIPIHST1", header.copyOfRange(0, 8).toString(Charsets.US_ASCII))
            val iterations = ByteBuffer.wrap(header, 8, 4).int
            val salt = header.copyOfRange(12, 28)
            val chars = Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray()
            val key =
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(PBEKeySpec(chars, salt, iterations, 256))
                    .encoded
            var index = 0
            var ended = false
            while (!ended) {
                val length = input.readInt()
                val lengthBytes = ByteBuffer.allocate(4).putInt(length).array()
                val encrypted = ByteArray(length).also(input::readFully)
                val nonce =
                    header.copyOfRange(28, 36) + ByteBuffer.allocate(4).putInt(index).array()
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(key, "AES"),
                    GCMParameterSpec(128, nonce),
                )
                cipher.updateAAD(
                    header + ByteBuffer.allocate(4).putInt(index).array() + lengthBytes
                )
                val row = JSONObject(cipher.doFinal(encrypted).toString(Charsets.UTF_8))
                when (row.getString("type")) {
                    "metadata" -> assertEquals(account.toString(), row.getString("account_id"))
                    "message" -> ids += UUID.fromString(row.getString("id"))
                    "end" -> ended = true
                }
                index++
            }
            assertEquals(-1, input.read())
        }
        return ids
    }

    @Test
    fun gv2StrictFiveTupleOrderingCoversLegacyUpgradedAnchoredFailuresPendingAndTransitivity() {
        val groupId = UUID.randomUUID()
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()

        fun msg(
            text: String,
            createdAt: Long,
            delivery: GroupDelivery,
            seq: Long? = null,
            id: UUID = UUID.randomUUID(),
        ) = GroupMessage(id, groupId, 1, 1, alice, text, createdAt, delivery, broadcastSeq = seq)

        // 1. Pure v1 group: strictly chronological (createdAt, id)
        val v1Late = msg("v1-late", 300L, GroupDelivery.RECEIVED)
        val v1EarlyQueued = msg("v1-early-q", 100L, GroupDelivery.QUEUED)
        val v1MidFailed = msg("v1-mid-f", 200L, GroupDelivery.FAILED)
        assertEquals(
            listOf("v1-early-q", "v1-mid-f", "v1-late"),
            GroupMessage.sorted(listOf(v1Late, v1MidFailed, v1EarlyQueued)).map { it.text },
        )

        // 2. Upgraded v1->v2 group with anchored failures strictly between seq 2 and seq 3,
        // and -15m skewed queued send pinned at the tail.
        val legacy1 = msg("legacy1", 10L, GroupDelivery.RECEIVED, seq = null)
        val legacy2 =
            msg(
                "legacy2",
                999L,
                GroupDelivery.ACCEPTED,
                seq = null,
            ) // higher wall clock, still bucket 0
        val failBeforeSeq1 = msg("fail-pre1", 50L, GroupDelivery.FAILED, seq = null)
        val seq1 = msg("seq1", 150L, GroupDelivery.RECEIVED, seq = 1L)
        val seq2 = msg("seq2", 200L, GroupDelivery.RECEIVED, seq = 2L)
        val failBetween2And3 = msg("fail-2-3", 300L, GroupDelivery.FAILED, seq = null)
        val expBetween2And3 = msg("exp-2-3", 350L, GroupDelivery.EXPIRED, seq = null)
        val seq3 = msg("seq3", 400L, GroupDelivery.RECEIVED, seq = 3L)
        val queuedSkewed = msg("queued-skew", 1L, GroupDelivery.QUEUED, seq = null)

        val all =
            listOf(
                queuedSkewed,
                seq3,
                expBetween2And3,
                failBetween2And3,
                seq2,
                seq1,
                failBeforeSeq1,
                legacy2,
                legacy1,
            )
        val expectedOrder =
            listOf(
                "legacy1",
                "legacy2",
                "fail-pre1",
                "seq1",
                "seq2",
                "fail-2-3",
                "exp-2-3",
                "seq3",
                "queued-skew",
            )
        val ordered = GroupMessage.sorted(all)
        assertEquals(expectedOrder, ordered.map { it.text })
        assertEquals(expectedOrder.reversed(), GroupMessage.sortedNewestFirst(all).map { it.text })

        // Verify inverted seq/time: seq4 (t=180) sorts after seq3 (t=400), and prefix-max anchors
        // t=300 failure after seq4 (prefixMaxSeq(300) == 4).
        val seq4Inverted = msg("seq4", 180L, GroupDelivery.RECEIVED, seq = 4L)
        val withInverted = all + seq4Inverted
        assertEquals(
            listOf(
                "legacy1",
                "legacy2",
                "fail-pre1",
                "seq1",
                "seq2",
                "seq3",
                "seq4",
                "fail-2-3",
                "exp-2-3",
                "queued-skew",
            ),
            GroupMessage.sorted(withInverted).map { it.text },
        )

        // Verify persistence through GroupsStore & inboxSummary picks highest broadcastSeq
        val vault = TestVaultStore(bob)
        val store = GroupsStore(vault)
        withInverted.forEach(store::saveMessage)
        assertEquals(
            GroupMessage.sorted(withInverted).map { it.text },
            store.messages(groupId).map { it.text },
        )
        assertEquals(
            GroupMessage.sortedNewestFirst(withInverted).map { it.text },
            store.pageMessages(groupId).map { it.second.text },
        )
        assertEquals("seq4", store.inboxSummary(groupId).first?.text)

        // sortedEntries / sortedNewestFirstEntries match sorted / sortedNewestFirst and preserve
        // cursors
        val entries = all.mapIndexed { idx, m -> "c$idx" to m }
        assertEquals(expectedOrder, GroupMessage.sortedEntries(entries).map { it.second.text })
        assertEquals(
            expectedOrder.reversed(),
            GroupMessage.sortedNewestFirstEntries(entries).map { it.second.text },
        )

        // Duplicate createdAt tie-break places sequenced message before unsequenced failure,
        // and MEMBERSHIP_CHANGED / IDENTITY_CHANGED anchor in bucket 1 (never above seq 1).
        val failSameAsSeq2 = msg("fail-at-200", 200L, GroupDelivery.FAILED, seq = null)
        val membershipChanged =
            msg("member-chg", 310L, GroupDelivery.MEMBERSHIP_CHANGED, seq = null)
        val identityChanged = msg("ident-chg", 320L, GroupDelivery.IDENTITY_CHANGED, seq = null)
        val withEdgeFailures = all + listOf(failSameAsSeq2, membershipChanged, identityChanged)
        val edgeOrder = GroupMessage.sorted(withEdgeFailures).map { it.text }
        assertEquals(
            listOf(
                "legacy1",
                "legacy2",
                "fail-pre1",
                "seq1",
                "seq2",
                "fail-at-200",
                "fail-2-3",
                "member-chg",
                "ident-chg",
                "exp-2-3",
                "seq3",
                "queued-skew",
            ),
            edgeOrder,
        )
        // Idempotence and permutation invariance (strict total order).
        assertEquals(
            edgeOrder,
            GroupMessage.sorted(GroupMessage.sorted(withEdgeFailures)).map { it.text },
        )
        assertEquals(edgeOrder, GroupMessage.sorted(withEdgeFailures.asReversed()).map { it.text })

        // Empty / pure-v1 group in GroupsStore preserves chronological (createdAt, id) order
        val v1Group = UUID.randomUUID()
        val v1Vault = TestVaultStore(bob)
        val v1Store = GroupsStore(v1Vault)
        assertTrue(v1Store.messages(v1Group).isEmpty())
        listOf(v1Late, v1EarlyQueued, v1MidFailed).forEach {
            v1Store.saveMessage(it.copy(group = v1Group))
        }
        assertEquals(
            listOf("v1-early-q", "v1-mid-f", "v1-late"),
            v1Store.messages(v1Group).map { it.text },
        )
    }

    @Test
    fun groupsStoreInboxSummaryHandlesWatermarkSkewAndNullToNonNullSeq() {
        val groupId = UUID.randomUUID()
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val vault = TestVaultStore(bob)
        val store = GroupsStore(vault)

        val newerWallLowerSeq =
            GroupMessage(
                UUID.randomUUID(),
                groupId,
                1,
                1,
                alice,
                "newer-wall-seq1",
                2_000L,
                GroupDelivery.RECEIVED,
                broadcastSeq = 1L,
            )
        val olderWallHigherSeq =
            GroupMessage(
                UUID.randomUUID(),
                groupId,
                1,
                1,
                alice,
                "older-wall-seq5",
                1_000L,
                GroupDelivery.RECEIVED,
                broadcastSeq = 5L,
            )
        store.preferences(groupId) { GroupPreferences(readWatermarkMs = 1_500L) }
        store.saveMessage(newerWallLowerSeq)
        store.saveMessage(olderWallHigherSeq)
        // Force full rebuild through watermark path
        vault.transaction { vault.remove("group-inbox", groupId.toString()) }
        val (rebuiltLatest, rebuiltUnread) = store.inboxSummary(groupId)
        assertEquals("older-wall-seq5", rebuiltLatest?.text)
        // Both are unread: newerWallLowerSeq is above watermark and olderWallHigherSeq is recorded
        // in explicitUnread upon arriving behind readWatermarkMs.
        assertEquals(2, rebuiltUnread)

        // Updating broadcastSeq null -> non-null with unchanged ACCEPTED delivery invalidates cache
        val ownUnsequenced =
            GroupMessage(
                UUID.randomUUID(),
                groupId,
                1,
                1,
                bob,
                "own-seq9",
                1_800L,
                GroupDelivery.ACCEPTED,
                broadcastSeq = null,
            )
        store.saveMessage(ownUnsequenced)
        assertEquals("older-wall-seq5", store.inboxSummary(groupId).first?.text)
        store.saveMessage(ownUnsequenced.copy(broadcastSeq = 9L))
        assertEquals("own-seq9", store.inboxSummary(groupId).first?.text)
    }

    @Test
    fun serviceClientRecordServerClockEnforcesEndpointAndStatusInvariants() {
        val dir = Files.createTempDirectory("a3-sc-").toFile()
        val keyProvider =
            object : PrivateRecordKeyProvider {
                private val keys = mutableMapOf<String, SecretKey>()

                override fun getKey(alias: String): SecretKey? = keys[alias]

                override fun generateKey(alias: String): SecretKey =
                    KeyGenerator.getInstance("AES")
                        .apply { init(256) }
                        .generateKey()
                        .also {
                            keys[alias] = it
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
                    baseFile.writeBytes(bytes)
                    syncDirectory()
                }

                override fun syncDirectory(directory: File) = Unit
            }
        val records = PrivateRecords(dir, keyProvider, storage)
        val auth = Authentication(null, records)
        val client = ServiceClient(auth, "user_a3", "https://api.mambovipi.app")
        val clock = ServerClock()
        val date = rfc1123(sampleServerMs + 60_000L)
        val localWall = sampleServerMs - 10_000L

        try {
            // 1. Valid /v1/sender-certificate server_now_ms anchors as explicit sample
            val certReq =
                Request.Builder().url("https://api.mambovipi.app/v1/sender-certificate").build()
            client.recordServerClock(
                request = certReq,
                response =
                    buildResponse(
                        "https://api.mambovipi.app/v1/sender-certificate",
                        headers = listOf("Date" to date),
                    ),
                json = JSONObject().put("server_now_ms", sampleServerMs),
                endWall = localWall,
                startMono = 1_000L,
                endMono = 1_200L,
                clock = clock,
            )
            assertEquals(sampleServerMs + 100L, clock.effectiveServerNowMs(localWall, 1_200L))

            // 2. Malformed server_now_ms on /v1/sender-certificate must NOT fall back to Date
            clock.reset()
            client.recordServerClock(
                request = certReq,
                response =
                    buildResponse(
                        "https://api.mambovipi.app/v1/sender-certificate",
                        headers = listOf("Date" to date),
                    ),
                json = JSONObject().put("server_now_ms", "not-a-number"),
                endWall = localWall,
                startMono = 1_000L,
                endMono = 1_100L,
                clock = clock,
            )
            assertEquals(0L, clock.offsetMs(localWall, 1_100L))

            // 3. Omitted server_now_ms on /v1/sender-certificate falls back to Date
            client.recordServerClock(
                request = certReq,
                response =
                    buildResponse(
                        "https://api.mambovipi.app/v1/sender-certificate",
                        headers = listOf("Date" to date),
                    ),
                json = JSONObject(),
                endWall = localWall,
                startMono = 1_000L,
                endMono = 1_200L,
                clock = clock,
            )
            assertEquals(
                ((sampleServerMs + 60_000L) / 1_000L) * 1_000L + 100L,
                clock.effectiveServerNowMs(localWall, 1_200L),
            )

            // 4. Non-/v1/sender-certificate response carrying server_now_ms ignores it (uses Date
            // only)
            clock.reset()
            val otherReq =
                Request.Builder().url("https://api.mambovipi.app/v1/messages/pending").build()
            client.recordServerClock(
                request = otherReq,
                response =
                    buildResponse(
                        "https://api.mambovipi.app/v1/messages/pending",
                        headers = listOf("Date" to date),
                    ),
                json = JSONObject().put("server_now_ms", sampleServerMs),
                endWall = localWall,
                startMono = 2_000L,
                endMono = 2_200L,
                clock = clock,
            )
            assertEquals(
                ((sampleServerMs + 60_000L) / 1_000L) * 1_000L + 100L,
                clock.effectiveServerNowMs(localWall, 2_200L),
            )

            // 5. 204 without Date, 4xx/5xx, redirect, cached never anchor
            clock.reset()
            client.recordServerClock(
                otherReq,
                buildResponse(code = 204),
                JSONObject(),
                localWall,
                1_000L,
                1_050L,
                clock,
            )
            assertEquals(0L, clock.offsetMs(localWall, 1_050L))
            for (code in listOf(400, 429, 500, 503)) {
                client.recordServerClock(
                    otherReq,
                    buildResponse(code = code, headers = listOf("Date" to date)),
                    JSONObject(),
                    localWall,
                    1_000L,
                    1_050L,
                    clock,
                )
            }
            client.recordServerClock(
                otherReq,
                buildResponse(headers = listOf("Date" to date), redirected = true),
                JSONObject(),
                localWall,
                1_000L,
                1_050L,
                clock,
            )
            client.recordServerClock(
                otherReq,
                buildResponse(headers = listOf("Date" to date), cached = true),
                JSONObject(),
                localWall,
                1_000L,
                1_050L,
                clock,
            )
            assertEquals(0L, clock.offsetMs(localWall, 1_050L))
        } finally {
            ServerClock.shared.reset()
            dir.deleteRecursively()
        }
    }

    @Test
    fun forgedTinyServerNowSlowPhoneCertAndCoordinatorSnapshot() {
        // Forged tiny serverNowMs=1L on SignalKeys.saveSenderCertificate must remain bounded by
        // wallRemaining
        val trustRoot = ECKeyPair.generate()
        val serverPair = ECKeyPair.generate()
        val serverCert = ServerCertificate(trustRoot.privateKey, 1, serverPair.publicKey)
        val vault = TestVaultStore()
        val mono = AtomicLong(100_000L)
        val keys = SignalKeys(DurableSignalStore(vault), mono::get)
        val pubB64 = keys.publication(sampleServerMs, 1).getString("identity_key")
        val identityPub =
            org.signal.libsignal.protocol.ecc.ECPublicKey(Base64.getDecoder().decode(pubB64))
        val expiresMs = sampleServerMs + 60_000L
        val cert =
            serverCert.issue(
                serverPair.privateKey,
                vault.account.toString(),
                Optional.empty(),
                1,
                identityPub,
                expiresMs,
            )
        keys.saveSenderCertificate(
            bytes = cert.serialized,
            expiresMs = expiresMs,
            serverNowMs = 1L,
            fetchedAtWallMs = sampleServerMs,
        )
        assertNull(keys.cachedSenderCertificate(expiresMs))

        // Slow phone (-15m): sealedCertCheckNowMs advances to server time and rejects expired cert
        val clock = ServerClock()
        val slowWall = sampleServerMs - 15L * 60L * 1_000L
        assertTrue(
            clock.recordAuthenticatedSample(
                sampleServerMs,
                0L,
                true,
                baseUrl,
                baseUrl,
                localWallMs = slowWall,
                monoMs = 5_000L,
            )
        )
        val slowCertCheckNow = clock.sealedCertCheckNowMs(slowWall, 5_000L)
        assertEquals(sampleServerMs, slowCertCheckNow)
        assertThrows(InvalidCertificateException::class.java) {
            CertificateValidator(listOf(trustRoot.publicKey))
                .validate(cert, slowCertCheckNow + 60_001L)
        }

        // GroupsV2Coordinator.clockSnapshot() always ensures certNowMs >= nowMs
        val dummyTransport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ) = JSONObject()
            }
        val dummyBackend =
            object : GroupsV2CryptoBackend {
                override val localDeviceId: UUID = UUID.randomUUID()

                override fun hasLocalSenderKeyInTransaction(groupId: UUID) = false

                override fun deleteLocalSenderKeyInTransaction(groupId: UUID) = Unit

                override fun createLocalSenderKeySkdmInTransaction(groupId: UUID) =
                    throw UnsupportedOperationException()

                override fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray) =
                    throw UnsupportedOperationException()

                override fun decryptBroadcastInTransaction(
                    groupId: UUID,
                    senderUserId: UUID,
                    ciphertext: ByteArray,
                ): BroadcastDecryptResult = throw UnsupportedOperationException()

                override fun processSenderKeyDistributionInTransaction(
                    groupId: UUID,
                    senderUserId: UUID,
                    skdmBytes: ByteArray,
                ) = throw UnsupportedOperationException()

                override fun containsPeerSessionInTransaction(peerId: UUID) = false

                override fun hasPeerSession(peerId: UUID) = false

                override fun deletePeerSessionInTransaction(peerId: UUID) = Unit

                override fun establishGroupPeer(
                    peer: UUID,
                    requestID: UUID,
                    response: JSONObject,
                    autoAcceptUnverifiedChange: Boolean,
                ) = throw UnsupportedOperationException()

                override fun sealPairwiseInTransaction(peerId: UUID, plaintext: ByteArray) =
                    throw UnsupportedOperationException()

                override fun openPairwiseInTransaction(
                    peerId: UUID,
                    cipherType: Int,
                    ciphertext: ByteArray,
                ) = throw UnsupportedOperationException()
            }
        val coordinator =
            GroupsV2Coordinator(
                account = vault.account,
                api = GroupsAPI(dummyTransport, DeviceCredential(UUID.randomUUID(), "secret")),
                store = GroupsStore(vault),
                membership = GroupsMembership(vault),
                senderKeys = GroupsV2SenderKeys(vault, dummyBackend),
                wallClockMs = { 5_000L },
                certNowMs = { 4_000L },
            )
        assertEquals(5_000L to 5_000L, coordinator.clockSnapshot())
    }

    @Test
    fun dmPaginationMinCursorOmittedAcceptedAtAndDanglingLatestRecovery() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val journal = MessageJournal(vault)
        val history = ConversationHistory(vault)

        fun incomingPayload(env: ChatEnvelope, text: String) =
            JSONObject()
                .put("version", 1)
                .put("id", env.id.toString())
                .put("sender", peer.toString())
                .put("recipient", account.toString())
                .put("createdAt", env.createdAt)
                .put("text", text)
                .toString()
                .toByteArray(Charsets.UTF_8)

        // 4 messages with out-of-order serverAcceptedAtMs across 2 pages of size 2
        val m1 = UUID.randomUUID()
        val m2 = UUID.randomUUID()
        val m3 = UUID.randomUUID()
        val m4 = UUID.randomUUID()
        val specs =
            listOf(
                Triple(m1, 100L, 900L),
                Triple(m2, 200L, 250L),
                Triple(m3, 300L, 800L),
                Triple(m4, 400L, 450L),
            )
        for ((id, created, accepted) in specs) {
            val env =
                ChatEnvelope(id, peer, account, created, 3, ByteArray(48) { created.toByte() })
            journal.receive(env, 1_000L, serverAcceptedAtMs = accepted, validateRoute = {}) { _, _
                ->
                incomingPayload(env, "msg-$created")
            }
        }
        val page1 = history.messages(peer, before = null, limit = 2)
        assertEquals(listOf(m3, m4), page1.map { it.id })
        // minOfOrNull { it.cursor } advances to m3 (300), fetching m2 and m1 with zero skips
        val page2 = history.messages(peer, before = page1.minOfOrNull { it.cursor }, limit = 2)
        assertEquals(listOf(m1, m2), page2.map { it.id })
        assertEquals(setOf(m1, m2, m3, m4), (page1 + page2).map { it.id }.toSet())

        // Outgoing DM with omitted accepted_at_ms leaves serverAcceptedAtMs null until accepted
        // later
        val outId = UUID.randomUUID()
        journal.queue(outId, peer, "out-later", createdAt = 150L, now = 1_000L) { _ ->
            3 to ByteArray(48) { 77 }
        }
        journal.applyStatus(outId, "accepted", serverAcceptedAtMs = null)
        assertNull(journal.outgoing(outId)?.serverAcceptedAtMs)
        journal.applyStatus(outId, "delivered", serverAcceptedAtMs = 1_200L)
        assertEquals(1_200L, journal.outgoing(outId)?.serverAcceptedAtMs)
        assertEquals(outId, history.threads().first().latest?.id)

        // Whitespace latestDisplay and dangling legacy latest both heal to valid incoming record
        val healPeer = UUID.randomUUID()
        val dangling = "$healPeer/0000000000000000010/${UUID.randomUUID()}"
        val validId = UUID.randomUUID()
        vault.transaction {
            vault.put(
                "thread",
                healPeer.toString(),
                JSONObject()
                    .put("peer", healPeer.toString())
                    .put("latest", dangling)
                    .put("latestDisplay", "   ")
                    .put("unread", 0)
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            ConversationHistory.record(vault, "incoming", validId, healPeer, 50L, unread = false)
        }
        val healedThread = vault.transaction {
            JSONObject(
                requireNotNull(vault.get("thread", healPeer.toString())).toString(Charsets.UTF_8)
            )
        }
        assertTrue(healedThread.getString("latestDisplay").endsWith("/$validId"))
    }

    @Test
    fun legacyStoredChatAndSummaryJsonDecodeSafely() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val env = ChatEnvelope(msgId, peer, account, 1_000L, 3, ByteArray(48) { 9 })
        val legacyJson =
            JSONObject()
                .put("envelope", env.json())
                .put("text", "legacy hello")
                .put("state", "delivered")
                .put("seen", false)
        assertNull(
            StoredChat.parse(legacyJson.toString().toByteArray(Charsets.UTF_8)).serverAcceptedAtMs
        )

        for (bad in listOf<Any>(0L, -5L, "500", 500.5, true, JSONObject.NULL)) {
            val mutated = JSONObject(legacyJson.toString()).put("server_accepted_at_ms", bad)
            assertNull(
                StoredChat.parse(mutated.toString().toByteArray(Charsets.UTF_8)).serverAcceptedAtMs
            )
        }

        val vault = TestVaultStore(account)
        val stored = StoredChat(env, "legacy hello", "delivered", serverAcceptedAtMs = 5_000L)
        vault.seedRaw("incoming", msgId.toString(), stored.encode())
        // Seed legacy history without metadata/history-index to verify upgrade preserves
        // serverAcceptedAtMs.
        val upgradedHistory = ConversationHistory(vault)
        assertEquals(msgId, upgradedHistory.threads().first().latest?.id)
        assertEquals(5_000L, upgradedHistory.threads().first().latest?.serverAcceptedAtMs)

        // Legacy thread JSON lacking latestDisplay still decodes and updates safely on next record.
        val cursor1 = "$peer/" + String.format("%019d", 1_000L) + "/$msgId"
        vault.transaction {
            vault.put(
                "thread",
                peer.toString(),
                JSONObject()
                    .put("peer", peer.toString())
                    .put("latest", cursor1)
                    .put("unread", 1)
                    .toString()
                    .toByteArray(),
            )
        }
        assertEquals(msgId, upgradedHistory.threads().first().latest?.id)
        val msg2Id = UUID.randomUUID()
        val msg2 =
            StoredChat(
                ChatEnvelope(msg2Id, peer, account, 1_500L, 3, ByteArray(48) { 10 }),
                "older accepted",
                "delivered",
                serverAcceptedAtMs = 2_000L,
            )
        vault.transaction {
            vault.put("incoming", msg2Id.toString(), msg2.encode())
            ConversationHistory.record(
                vault,
                "incoming",
                msg2Id,
                peer,
                1_500L,
                unread = true,
                serverAcceptedAtMs = 2_000L,
            )
        }
        val rawThread = vault.transaction {
            JSONObject(
                requireNotNull(vault.get("thread", peer.toString())).toString(Charsets.UTF_8)
            )
        }
        assertTrue(rawThread.getString("latest").endsWith("/$msg2Id"))
        assertTrue(rawThread.getString("latestDisplay").endsWith("/$msgId"))
        assertEquals(msgId, upgradedHistory.threads().first().latest?.id)
    }
}
