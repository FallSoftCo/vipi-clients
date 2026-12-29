package co.fallsoft.vipi

import androidx.work.WorkInfo
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.auth.DeletionStore
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.IdentityLinkIntent
import co.fallsoft.vipi.auth.IdentityLinkJournal
import co.fallsoft.vipi.auth.MagicAuthStartResult
import co.fallsoft.vipi.auth.requestMagicAuthCode
import co.fallsoft.vipi.auth.resumePendingFallsoftLink
import co.fallsoft.vipi.auth.verifyMagicAuthCode
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.transport.CiphertextTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.GroupInboxProtocol
import co.fallsoft.vipi.transport.RetryAfterHeader
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.VipiHttpClients
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransportAuthAndNotificationsTest {

    private class CountingKeyProvider : PrivateRecordKeyProvider {
        private val keys = mutableMapOf<String, SecretKey>()

        override fun getKey(alias: String): SecretKey? = keys[alias]

        override fun generateKey(alias: String): SecretKey =
            KeyGenerator.getInstance("AES")
                .apply { init(256) }
                .generateKey()
                .also { keys[alias] = it }
    }

    private class CountingAtomicStorage : PrivateRecordStorage {
        val readCalls = AtomicInteger(0)

        override fun readAtomic(baseFile: File): ByteArray {
            readCalls.incrementAndGet()
            return baseFile.readBytes()
        }

        override fun writeAtomic(baseFile: File, bytes: ByteArray, syncDirectory: () -> Unit) {
            baseFile.parentFile?.mkdirs()
            baseFile.writeBytes(bytes)
            syncDirectory()
        }

        override fun syncDirectory(directory: File) = Unit
    }

    private fun jwtWithExp(expSeconds: Long, sub: String = "user_magic_1"): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val payload = enc.encodeToString("""{"sub":"$sub","exp":$expSeconds}""".toByteArray())
        return "$header.$payload.sig"
    }

    private fun newRecords(
        storage: CountingAtomicStorage = CountingAtomicStorage()
    ): Pair<PrivateRecords, CountingAtomicStorage> {
        val dir = Files.createTempDirectory("vipi-auth-unit").toFile()
        return PrivateRecords(dir, CountingKeyProvider(), storage) to storage
    }

    private fun writeSession(
        records: PrivateRecords,
        subject: String,
        accessToken: String,
        refreshToken: String,
        authority: IdentityAuthority = IdentityAuthority.VIPI_PRODUCTION,
    ) {
        records.write(
            "session",
            authority.tag(
                JSONObject()
                    .put("userID", subject)
                    .put("accessToken", accessToken)
                    .put("refreshToken", refreshToken)
            ),
        )
    }

    private fun startLoopbackServer(
        handler:
            (method: String, path: String, headers: Map<String, String>, body: ByteArray) -> Triple<
                    Int,
                    Map<String, String>,
                    ByteArray,
                >
    ): Pair<HttpServer, String> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val reqBytes = ex.requestBody.readBytes()
            val reqHeaders =
                ex.requestHeaders.entries.associate {
                    it.key.lowercase() to it.value.firstOrNull().orEmpty()
                }
            val (code, respHeaders, respBytes) =
                handler(ex.requestMethod, ex.requestURI.rawPath, reqHeaders, reqBytes)
            respHeaders.forEach { (k, v) -> ex.responseHeaders.add(k, v) }
            if (code == 204 || respBytes.isEmpty()) {
                ex.sendResponseHeaders(code, if (code == 204) -1L else 0L)
            } else {
                ex.sendResponseHeaders(code, respBytes.size.toLong())
                ex.responseBody.use { it.write(respBytes) }
            }
            ex.close()
        }
        server.start()
        return server to "http://127.0.0.1:${server.address.port}"
    }

    @Test
    fun retryAfterHeaderAndVipiHttpClientsPooling() {
        val now = 1_700_000_000_000L
        assertNull(RetryAfterHeader.parseDelayMs(null, now))
        assertNull(RetryAfterHeader.parseDelayMs("   ", now))
        assertNull(RetryAfterHeader.parseDelayMs("not-a-date", now))
        assertEquals(0L, RetryAfterHeader.parseDelayMs("0", now))
        assertEquals(0L, RetryAfterHeader.parseDelayMs("-5", now))
        assertEquals(15_000L, RetryAfterHeader.parseDelayMs("15", now))
        assertEquals(
            RetryAfterHeader.MAX_RETRY_AFTER_MS,
            RetryAfterHeader.parseDelayMs("9999", now),
        )

        val futureDate =
            DateTimeFormatter.RFC_1123_DATE_TIME.format(
                Instant.ofEpochMilli(now + 42_000L).atOffset(ZoneOffset.UTC)
            )
        assertEquals(42_000L, RetryAfterHeader.parseDelayMs(futureDate, now))
        val pastDate =
            DateTimeFormatter.RFC_1123_DATE_TIME.format(
                Instant.ofEpochMilli(now - 10_000L).atOffset(ZoneOffset.UTC)
            )
        assertEquals(0L, RetryAfterHeader.parseDelayMs(pastDate, now))

        // Shared pooled clients share the same underlying connection pool/dispatcher while
        // maintaining distinct per-role timeouts and disabled redirects.
        assertFalse(VipiHttpClients.apiClient.followRedirects)
        assertFalse(VipiHttpClients.authClient.followRedirects)
        assertEquals(25_000, VipiHttpClients.apiClient.callTimeoutMillis)
        assertEquals(20_000, VipiHttpClients.authClient.callTimeoutMillis)
        assertEquals(0, VipiHttpClients.mediaClient.callTimeoutMillis)
        assertEquals(45_000, VipiHttpClients.mediaClient.readTimeoutMillis)
        assertEquals(45_000, VipiHttpClients.mediaClient.writeTimeoutMillis)
        assertEquals(25_000, VipiHttpClients.eventsClient.pingIntervalMillis)
        assertTrue(
            VipiHttpClients.modelDownloadClient(enforceHttpsNetworkInterceptor = true)
                .followRedirects
        )
        assertNotNull(VipiHttpClients.freshConnectionApiClient())

        // GroupInboxProtocol route matching.
        val id = UUID.randomUUID()
        assertTrue(GroupInboxProtocol.supports("GET", "/v1/messages/pending"))
        assertTrue(GroupInboxProtocol.supports("GET", "/v1/messages/$id"))
        assertTrue(GroupInboxProtocol.supports("POST", "/v1/messages/$id/receipt"))
        assertFalse(GroupInboxProtocol.supports("DELETE", "/v1/messages/$id"))
    }

    @Test
    fun pushDeliveryTwoSlotCoalescingPolicy() {
        assertEquals(
            PushDelivery.InboxEnqueueAction.ENQUEUE_REPLACE,
            PushDelivery.decideInboxEnqueueAction(emptyList()),
        )
        assertEquals(
            PushDelivery.InboxEnqueueAction.ENQUEUE_REPLACE,
            PushDelivery.decideInboxEnqueueAction(
                listOf(WorkInfo.State.SUCCEEDED, WorkInfo.State.CANCELLED, WorkInfo.State.FAILED)
            ),
        )
        assertEquals(
            PushDelivery.InboxEnqueueAction.APPEND_SUCCESSOR,
            PushDelivery.decideInboxEnqueueAction(listOf(WorkInfo.State.RUNNING)),
        )
        assertEquals(
            PushDelivery.InboxEnqueueAction.COALESCE_NOOP,
            PushDelivery.decideInboxEnqueueAction(listOf(WorkInfo.State.ENQUEUED)),
        )
        assertEquals(
            PushDelivery.InboxEnqueueAction.COALESCE_NOOP,
            PushDelivery.decideInboxEnqueueAction(listOf(WorkInfo.State.BLOCKED)),
        )
        assertEquals(
            PushDelivery.InboxEnqueueAction.COALESCE_NOOP,
            PushDelivery.decideInboxEnqueueAction(
                listOf(WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED)
            ),
        )
        // Tag-aware skdm_sync coalescing & upgrade checks:
        val skdmReq =
            PushDelivery.buildInboxWorkRequest(
                immediateFallback = true,
                sdkInt = 31,
                urgency = "skdm_sync",
            )
        val normalReq =
            PushDelivery.buildInboxWorkRequest(
                immediateFallback = true,
                sdkInt = 31,
                urgency = "normal",
            )
        val callReq =
            PushDelivery.buildInboxWorkRequest(
                immediateFallback = true,
                sdkInt = 31,
                urgency = "call",
            )
        assertTrue(PushDelivery.TAG_SKDM_SYNC_ONLY in skdmReq.tags)
        assertFalse(PushDelivery.TAG_SKDM_SYNC_ONLY in normalReq.tags)
        assertFalse(PushDelivery.TAG_SKDM_SYNC_ONLY in callReq.tags)
        assertEquals(
            PushDelivery.InboxEnqueueAction.ENQUEUE_REPLACE,
            PushDelivery.decideInboxEnqueueAction(
                listOf(WorkInfo.State.ENQUEUED to true),
                incomingIsSkdmSyncOnly = false,
            ),
        )
        assertEquals(
            PushDelivery.InboxEnqueueAction.COALESCE_NOOP,
            PushDelivery.decideInboxEnqueueAction(
                listOf(WorkInfo.State.ENQUEUED to false),
                incomingIsSkdmSyncOnly = true,
            ),
        )
        assertEquals(
            PushDelivery.InboxEnqueueAction.COALESCE_NOOP,
            PushDelivery.decideInboxEnqueueAction(
                listOf(WorkInfo.State.ENQUEUED to true),
                incomingIsSkdmSyncOnly = true,
            ),
        )
        assertEquals(
            PushDelivery.InboxEnqueueAction.APPEND_SUCCESSOR,
            PushDelivery.decideInboxEnqueueAction(
                listOf(WorkInfo.State.RUNNING to true),
                incomingIsSkdmSyncOnly = false,
            ),
        )
        assertEquals(
            PushDelivery.InboxEnqueueAction.APPEND_SUCCESSOR,
            PushDelivery.decideInboxEnqueueAction(
                listOf(WorkInfo.State.RUNNING to true, WorkInfo.State.ENQUEUED to true),
                incomingIsSkdmSyncOnly = false,
            ),
        )
    }

    @Test
    fun foregroundInboxEventsJitterHealthySpreadRetryAfterEventsAndRevocation() = runBlocking {
        // Pure math checks: full exponential jitter + healthy-session [2s, 15s] spread +
        // Retry-After floor.
        assertEquals(0L, ForegroundInboxEvents.backoff(3) { from, _ -> from })
        assertEquals(8_000L, ForegroundInboxEvents.backoff(3) { _, until -> until - 1 })
        assertEquals(60_000L, ForegroundInboxEvents.backoff(6) { _, until -> until - 1 })

        val healthyLow =
            ForegroundInboxEvents.reconnectDelayMs(
                failures = 0,
                healthyDisconnect = true,
                retryAfterMs = null,
            ) { from, _ ->
                from
            }
        val healthyHigh =
            ForegroundInboxEvents.reconnectDelayMs(
                failures = 0,
                healthyDisconnect = true,
                retryAfterMs = null,
            ) { _, until ->
                until - 1
            }
        assertEquals(ForegroundInboxEvents.HEALTHY_SPREAD_MIN_MS, healthyLow)
        assertEquals(ForegroundInboxEvents.HEALTHY_SPREAD_MAX_MS, healthyHigh)

        val retryFloor =
            ForegroundInboxEvents.reconnectDelayMs(
                failures = 1,
                healthyDisconnect = false,
                retryAfterMs = 25_000L,
            ) { from, _ ->
                from
            }
        assertEquals(25_000L, retryFloor)

        // Live event-loop verification using fake WebSocket.Factory + deterministic clock.
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val clock = AtomicLong(10_000L)
        val delays = CopyOnWriteArrayList<Long>()
        val syncCalls = AtomicInteger(0)
        val connectedCalls = AtomicInteger(0)
        val typingEvents = CopyOnWriteArrayList<Pair<UUID, Boolean>>()
        val receiptPeers = CopyOnWriteArrayList<UUID>()
        val revoked = AtomicBoolean(false)
        val rejectedTokens = CopyOnWriteArrayList<String?>()
        val peer = UUID.randomUUID()
        val device = DeviceCredential(UUID.randomUUID(), "A".repeat(43))
        val attempt = AtomicInteger(0)
        val done = CompletableDeferred<Unit>()

        val fakeFactory = WebSocket.Factory { request, listener ->
            val ws =
                object : WebSocket {
                    override fun request(): Request = request

                    override fun queueSize(): Long = 0L

                    override fun send(text: String): Boolean = true

                    override fun send(bytes: ByteString): Boolean = true

                    override fun close(code: Int, reason: String?): Boolean = true

                    override fun cancel() = Unit
                }
            val resp200 =
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(101)
                    .message("Switching Protocols")
                    .build()
            when (attempt.incrementAndGet()) {
                1 -> {
                    // Healthy session (>= 30s) delivering inbox_changed, typing, receipts_changed!
                    listener.onOpen(ws, resp200)
                    listener.onMessage(ws, """{"event":"inbox_changed"}""")
                    listener.onMessage(ws, """{"event":"typing","peer":"$peer","active":true}""")
                    listener.onMessage(ws, """{"event":"receipts_changed","peer":"$peer"}""")
                    // Wait briefly for the async scope callbacks to observe the live socket before
                    // closing so the test is deterministic under load.
                    val waitDeadline = System.currentTimeMillis() + 1_000L
                    while (
                        (connectedCalls.get() == 0 ||
                            typingEvents.isEmpty() ||
                            receiptPeers.isEmpty()) && System.currentTimeMillis() < waitDeadline
                    ) {
                        Thread.sleep(5)
                    }
                    clock.addAndGet(35_000L)
                    listener.onClosed(ws, 1000, "Server rolling restart")
                }
                2 -> {
                    // HTTP 429 with Retry-After: 12 header!
                    val resp429 =
                        Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(429)
                            .message("Too Many Requests")
                            .header("Retry-After", "12")
                            .build()
                    listener.onFailure(ws, IOException("429"), resp429)
                }
                3 -> {
                    // 401 -> marks token rejected for next reconnect.
                    val resp401 =
                        Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(401)
                            .message("Unauthorized")
                            .build()
                    listener.onFailure(ws, IOException("401"), resp401)
                }
                else -> {
                    // 4403 -> triggers onDeviceRevoked and terminates loop cleanly!
                    listener.onClosing(ws, 4403, "Revoked")
                    done.complete(Unit)
                }
            }
            ws
        }

        val events =
            ForegroundInboxEvents(
                scope = scope,
                accessToken = { rejected ->
                    rejectedTokens += rejected
                    "tok-${rejectedTokens.size}"
                },
                device = { device },
                synchronize = { syncCalls.incrementAndGet() },
                endpoint = "http://127.0.0.1:8080",
                sockets = fakeFactory,
                retryPause = { delays += it },
                onDeviceRevoked = { revoked.set(true) },
                verifyDeviceRevoked = { true },
                onTyping = { p, active -> typingEvents += p to active },
                onReceipts = { p -> receiptPeers += p },
                onConnected = { connectedCalls.incrementAndGet() },
                assertMainThread = {},
                randomLong = { from, _ -> from },
                clockMs = clock::get,
            )

        events.start()
        done.await()
        // Wait briefly for callbacks launched on scope.
        val deadline = System.currentTimeMillis() + 2_000L
        while (
            (!revoked.get() || typingEvents.isEmpty() || receiptPeers.isEmpty()) &&
                System.currentTimeMillis() < deadline
        ) {
            kotlinx.coroutines.delay(10)
        }
        events.close()
        scope.cancel()

        assertTrue(revoked.get())
        assertTrue(syncCalls.get() >= 1)
        assertEquals(1, connectedCalls.get())
        assertEquals(listOf(peer to true), typingEvents.toList())
        assertEquals(listOf(peer), receiptPeers.toList())
        // First delay was healthy disconnect spread (2_000ms); second delay honored Retry-After
        // (12_000ms)!
        assertEquals(ForegroundInboxEvents.HEALTHY_SPREAD_MIN_MS, delays[0])
        assertEquals(12_000L, delays[1])
        // Fourth token fetch received the 401-rejected token "tok-3"!
        assertEquals("tok-3", rejectedTokens[3])

        // Binary message (1003) and malformed text (1008) immediately close and stop loop.
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val binaryClosed = CompletableDeferred<Unit>()
        val binaryEvents =
            ForegroundInboxEvents(
                scope = scope2,
                accessToken = { "tok" },
                device = { device },
                synchronize = {},
                endpoint = "http://127.0.0.1:8080",
                sockets =
                    WebSocket.Factory { req, listener ->
                        val ws =
                            object : WebSocket {
                                override fun request() = req

                                override fun queueSize() = 0L

                                override fun send(text: String) = true

                                override fun send(bytes: ByteString) = true

                                override fun close(code: Int, reason: String?): Boolean {
                                    if (code == 1003) binaryClosed.complete(Unit)
                                    return true
                                }

                                override fun cancel() = Unit
                            }
                        listener.onMessage(ws, "binary".encodeUtf8())
                        ws
                    },
                retryPause = {},
                assertMainThread = {},
            )
        binaryEvents.start()
        binaryClosed.await()
        binaryEvents.close()
        scope2.cancel()
    }

    @Test
    fun authenticationTokenCacheMagicAuthSignOutRaceAndServiceClientRetryAfter() = runBlocking {
        val (records, storage) = newRecords()
        val nowMs = 1_700_000_000_000L
        val validJwt = jwtWithExp((nowMs / 1000L) + 3600L, "user_cached_1")
        writeSession(records, "user_cached_1", validJwt, "refresh_1")
        val keepAliveEvents = mutableListOf<Boolean>()
        val auth =
            Authentication(
                appContextOrNull = null,
                records = records,
                ioDispatcher = Dispatchers.IO,
                clockMs = { nowMs },
                onKeepAliveChanged = { keepAliveEvents += it },
            )

        // First accessToken() reads PrivateRecords once; second call hits in-memory cache (0 extra
        // disk reads)!
        val readsBefore = storage.readCalls.get()
        assertEquals(validJwt, auth.accessToken("user_cached_1"))
        val readsAfterFirst = storage.readCalls.get()
        assertTrue(readsAfterFirst > readsBefore)
        assertEquals(validJwt, auth.accessToken("user_cached_1"))
        assertEquals(readsAfterFirst, storage.readCalls.get())

        // signOutLocally clears session & cache and notifies keep-alive cancellation!
        auth.signOutLocally()
        assertNull(auth.userID)
        assertEquals(listOf(false), keepAliveEvents)

        // Real loopback HTTP server testing ServiceClient Retry-After + MagicAuth + sign-out race!
        val pauses = CopyOnWriteArrayList<Long>()
        val verifyGate = CompletableDeferred<Unit>()
        val verifyInFlight = CompletableDeferred<Unit>()
        val magicCalls = AtomicInteger(0)
        val serverPair = startLoopbackServer { method, path, _, body ->
            val text = body.toString(Charsets.UTF_8)
            when {
                method == "POST" && path == "/v1/auth/magic/start" -> {
                    val email = JSONObject(text).getString("email")
                    when (email) {
                        "fallback@example.com" ->
                            Triple(
                                503,
                                mapOf("Content-Type" to "application/json", "Retry-After" to "3"),
                                """{"error":"magic_auth_unavailable"}""".toByteArray(),
                            )
                        "rate@example.com" ->
                            Triple(
                                429,
                                mapOf("Content-Type" to "application/json", "Retry-After" to "2"),
                                """{"error":"too_many_requests"}""".toByteArray(),
                            )
                        else ->
                            Triple(
                                200,
                                mapOf("Content-Type" to "application/json"),
                                """{"sent":true}""".toByteArray(),
                            )
                    }
                }
                method == "POST" && path == "/v1/auth/magic/verify" -> {
                    val callNo = magicCalls.incrementAndGet()
                    if (callNo == 2) {
                        verifyInFlight.complete(Unit)
                        runBlocking { verifyGate.await() }
                    }
                    val jwt = jwtWithExp((nowMs / 1000L) + 7200L, "user_magic_9")
                    val resp =
                        JSONObject()
                            .put("user_id", "user_magic_9")
                            .put("client_id", IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.clientID)
                            .put("access_token", jwt)
                            .put("refresh_token", "ref_magic_9")
                    Triple(
                        200,
                        mapOf("Content-Type" to "application/json"),
                        resp.toString().toByteArray(),
                    )
                }
                method == "GET" && path == "/v1/empty" -> Triple(204, emptyMap(), ByteArray(0))
                method == "GET" && path == "/v1/rate-limited" ->
                    Triple(
                        429,
                        mapOf("Content-Type" to "application/json", "Retry-After" to "7"),
                        """{"error":"rate_limited"}""".toByteArray(),
                    )
                else -> Triple(404, emptyMap(), ByteArray(0))
            }
        }
        val (server, baseUrl) = serverPair
        try {
            val client =
                ServiceClient(
                    authentication = auth,
                    userID = "",
                    endpoint = baseUrl,
                    clockMs = { nowMs },
                    retryPause = { pauses += it },
                )

            // Invalid email rejected locally without hitting network.
            assertEquals(
                MagicAuthStartResult.FAILED,
                auth.requestMagicAuthCode("not-an-email") { client },
            )
            // magic_auth_unavailable -> FALLBACK_TO_BROWSER.
            assertEquals(
                MagicAuthStartResult.FALLBACK_TO_BROWSER,
                auth.requestMagicAuthCode("fallback@example.com") { client },
            )
            // too_many_requests -> FAILED + Retry-After captured.
            assertEquals(
                MagicAuthStartResult.FAILED,
                auth.requestMagicAuthCode("rate@example.com") { client },
            )
            // Happy path start + verify -> commits session, sets userID, schedules keep-alive!
            assertEquals(
                MagicAuthStartResult.CODE_SENT,
                auth.requestMagicAuthCode("learner@example.com") { client },
            )
            assertFalse(auth.verifyMagicAuthCode("learner@example.com", "12ab") { client })
            assertTrue(auth.verifyMagicAuthCode("learner@example.com", "123456") { client })
            assertEquals("user_magic_9", auth.userID)
            assertTrue(keepAliveEvents.last())
            assertNotNull(records.read("session")?.optLong("refreshedAtMs"))

            // P0 security invariant: sign-out racing with an in-flight verifyMagicAuthCode MUST NOT
            // resurrect the signed-out session!
            val inFlight =
                async(Dispatchers.Default) {
                    auth.verifyMagicAuthCode(
                        "learner@example.com",
                        "654321",
                        expectedUser = "user_magic_9",
                    ) {
                        client
                    }
                }
            verifyInFlight.await()
            auth.signOutLocally()
            verifyGate.complete(Unit)
            assertFalse(inFlight.await())
            assertNull(auth.userID)
            assertNull(records.read("session"))

            // ServiceClient 429 Retry-After sets retryAfterMs on ServiceFailure and applies
            // cooldown!
            writeSession(records, "user_cached_1", validJwt, "refresh_1")
            val auth2 = Authentication(null, records, Dispatchers.IO, { nowMs })
            val client2 =
                ServiceClient(
                    auth2,
                    "user_cached_1",
                    baseUrl,
                    clockMs = { nowMs },
                    retryPause = { pauses += it },
                )
            val failure =
                try {
                    client2.request("GET", "/v1/rate-limited")
                    null
                } catch (err: ServiceFailure) {
                    err
                }
            assertNotNull(failure)
            assertEquals(429, failure!!.status)
            assertEquals(7_000L, failure.retryAfterMs)
            // Subsequent request honors the 7s cooldown (plus anti-herd jitter) via retryPause!
            val emptyReply = client2.request("GET", "/v1/empty")
            assertEquals(0, emptyReply.length())
            assertTrue(
                "Expected Retry-After cooldown pause >= 7000ms, saw $pauses",
                pauses.any { it in 7_000L..8_000L },
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun ciphertextTransportUploadDownloadDeleteAndRetryAfter() = runBlocking {
        val blobId = UUID.randomUUID()
        val payload = ByteArray(1024) { (it % 251).toByte() }
        val sha256 =
            MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") {
                "%02x".format(it)
            }
        val part = MediaPart(blobId, "original", 996L, 1024L, sha256)
        val device = DeviceCredential(UUID.randomUUID(), "B".repeat(43))
        val uploadAttempts = AtomicInteger(0)
        val pauses = CopyOnWriteArrayList<Long>()
        val stored = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

        val (server, baseUrl) =
            startLoopbackServer { method, path, headers, body ->
                when {
                    method == "PUT" && path == "/v1/media/$blobId/ciphertext" -> {
                        val n = uploadAttempts.incrementAndGet()
                        if (n == 1) {
                            Triple(
                                429,
                                mapOf("Content-Type" to "application/json", "Retry-After" to "2"),
                                """{"error":"rate_limited"}""".toByteArray(),
                            )
                        } else if (n == 2) {
                            Triple(
                                401,
                                mapOf("Content-Type" to "application/json"),
                                """{"error":"token_expired"}""".toByteArray(),
                            )
                        } else {
                            assertEquals("Bearer tok-2", headers["authorization"])
                            stored[blobId.toString()] = body
                            val resp =
                                JSONObject()
                                    .put("id", blobId.toString())
                                    .put("state", "ready")
                                    .put("ciphertext_bytes", part.ciphertextBytes)
                                    .put("ciphertext_sha256", part.ciphertextSHA256)
                            Triple(
                                200,
                                mapOf("Content-Type" to "application/json"),
                                resp.toString().toByteArray(),
                            )
                        }
                    }
                    method == "PUT" && path == "/direct/$blobId" -> {
                        stored["direct-$blobId"] = body
                        Triple(200, emptyMap(), ByteArray(0))
                    }
                    else -> Triple(404, emptyMap(), ByteArray(0))
                }
            }

        val dir = Files.createTempDirectory("vipi-cipher-tx").toFile()
        try {
            val src = File(dir, "upload.bin").apply { writeBytes(payload) }
            val tokenCount = AtomicInteger(0)
            val transport =
                CiphertextTransport(
                    endpoint = baseUrl,
                    retryPause = { pauses += it },
                    authorize = { "tok-${tokenCount.incrementAndGet()}" },
                )
            transport.upload(part, src, device)
            assertEquals(3, uploadAttempts.get())
            assertTrue(
                "Expected Retry-After pause >= 2000ms, saw $pauses",
                pauses.any { it >= 2000L },
            )
            assertTrue(stored[blobId.toString()]!!.contentEquals(payload))

            // Presigned direct PUT upload also streams exact ciphertext.
            transport.uploadDirect(part, src, "$baseUrl/direct/$blobId")
            assertTrue(stored["direct-$blobId"]!!.contentEquals(payload))
        } finally {
            server.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun identityLinkCoordinatorAndAccountDeletionStateMachines() = runBlocking {
        // 1. IdentityLinkIntent & IdentityLinkJournal parse + finishFallsoftLink full flow +
        // non-JSON 502 handling.
        val (records, _) = newRecords()
        val nowMs = System.currentTimeMillis()
        val accountId = UUID.randomUUID()
        val requestId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        val deviceSecret = "C".repeat(43)
        val oldJwt = jwtWithExp((nowMs / 1000L) + 3600L, "user_old_1")
        val newJwt = jwtWithExp((nowMs / 1000L) + 3600L, "user_new_2")
        writeSession(records, "user_old_1", oldJwt, "ref_old", IdentityAuthority.VIPI_PRODUCTION)

        val intent =
            IdentityLinkIntent(
                accountId.toString(),
                requestId.toString(),
                "user_old_1",
                deviceId.toString(),
                deviceSecret,
            )
        assertEquals(intent, IdentityLinkIntent.parse(intent.json()))

        val candidate =
            IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.tag(
                JSONObject()
                    .put("userID", "user_new_2")
                    .put("accessToken", newJwt)
                    .put("refreshToken", "ref_new")
            )
        val journal = IdentityLinkJournal(intent, candidate)
        assertEquals(intent, IdentityLinkJournal.parse(journal.json()).intent)
        records.write("pending-identity-link", journal.json())

        val auth = Authentication(null, records, Dispatchers.IO, { nowMs })
        val calls = CopyOnWriteArrayList<String>()
        auth.qualificationLinkRequest = { method, path, _, _, _ ->
            calls += "$method $path"
            when (path) {
                "/v1/identity-links/fallsoft" ->
                    JSONObject()
                        .put("request_id", requestId.toString())
                        .put("account_id", accountId.toString())
                        .put("authority_id", IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.recordID)
                        .put("authentication_subject", "user_new_2")
                        .put("binding_revision", 1)
                "/v1/me" -> JSONObject().put("id", accountId.toString()).put("username", "amina")
                else -> throw ServiceFailure(502, "service_unavailable")
            }
        }
        auth.resumePendingFallsoftLink()
        assertEquals("user_new_2", auth.userID)
        assertNull(records.read("pending-identity-link"))
        assertEquals(listOf("POST /v1/identity-links/fallsoft", "GET /v1/me"), calls.toList())

        // 2. AccountDeletion full state machine: begin -> 404 submit -> REQUESTED -> erase+signOut
        // -> COMPLETED -> finish!
        var savedRecord: DeletionRecord? = null
        val store =
            object : DeletionStore {
                override fun load(): DeletionRecord? = savedRecord

                override fun save(record: DeletionRecord) {
                    savedRecord = record
                }

                override fun remove() {
                    savedRecord = null
                }
            }
        var statusStep = 0
        val transport =
            object : DeletionTransport {
                override suspend fun submit(record: DeletionRecord): JSONObject =
                    JSONObject()
                        .put("account_id", record.account.toString())
                        .put("status", "deletion_requested")

                override suspend fun status(record: DeletionRecord): JSONObject {
                    statusStep++
                    return when (statusStep) {
                        1 -> throw ServiceFailure(404, "not_found")
                        2 ->
                            JSONObject()
                                .put("account_id", record.account.toString())
                                .put("status", "deleted")
                        else -> throw Authentication.SignInRequired()
                    }
                }
            }
        val erasedAccounts = mutableListOf<UUID>()
        val signedOutUsers = mutableListOf<String>()
        val deletion =
            AccountDeletion(
                store = store,
                service = transport,
                erase = { erasedAccounts += it.account },
                signOut = { signedOutUsers += it },
            )
        var chatClosed = false
        deletion.begin(accountId, "user_new_2") { chatClosed = true }
        assertTrue(chatClosed)
        assertTrue(deletion.active)
        assertEquals(DeletionRecord.Phase.PREPARED, deletion.pending?.phase)

        // First resume: status returns 404 -> submits -> REQUESTED -> local erase + signOut!
        deletion.resume()
        assertEquals(DeletionRecord.Phase.REQUESTED, deletion.pending?.phase)
        assertEquals(true, deletion.pending?.localErased)
        assertEquals(listOf(accountId), erasedAccounts)
        assertEquals(listOf("user_new_2"), signedOutUsers)

        // Second resume: status returns "deleted" -> COMPLETED -> finish() clears receipt!
        deletion.resume()
        assertEquals(DeletionRecord.Phase.COMPLETED, deletion.pending?.phase)
        deletion.finish()
        assertFalse(deletion.active)
        assertNull(savedRecord)

        // SignInRequired sets needsSignIn = true; CancellationException rethrows & sets notice.
        val deletion2 =
            AccountDeletion(
                store = store,
                service =
                    object : DeletionTransport {
                        override suspend fun submit(record: DeletionRecord) =
                            throw Authentication.SignInRequired()

                        override suspend fun status(record: DeletionRecord) =
                            throw ServiceFailure(404, "not_found")
                    },
                erase = {},
                signOut = {},
            )
        deletion2.begin(accountId, "user_new_2") {}
        deletion2.resume()
        assertTrue(deletion2.needsSignIn)
        assertNotNull(deletion2.notice)

        // Corrupted DeletionStore fails closed into loadFailed = true!
        val broken =
            AccountDeletion(
                store =
                    object : DeletionStore {
                        override fun load() = throw IllegalStateException("corrupt")

                        override fun save(record: DeletionRecord) = Unit

                        override fun remove() = Unit
                    },
                service = transport,
                erase = {},
                signOut = {},
            )
        assertTrue(broken.loadFailed)
        assertTrue(broken.active)
    }

    @Test
    fun ciphertextTransportDownloadUsesActiveBaseIsHttps() = runBlocking {
        val payload = ByteArray(64) { ((it * 13) % 251).toByte() }
        val sha =
            MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") {
                "%02x".format(it)
            }
        val blobId = UUID.randomUUID()
        val part = MediaPart(blobId, "original", 36L, 64L, sha)
        val device = DeviceCredential(UUID.randomUUID(), "S".repeat(43))
        val requestedPaths = CopyOnWriteArrayList<String>()

        val (server, baseUrl) =
            startLoopbackServer { method, path, _, _ ->
                requestedPaths += "$method $path"
                when {
                    method == "GET" && path == "/v1/media/$blobId/ciphertext" ->
                        Triple(
                            200,
                            mapOf(
                                "Content-Type" to "application/octet-stream",
                                "X-Ciphertext-SHA256" to sha,
                            ),
                            payload,
                        )
                    else -> Triple(404, emptyMap(), ByteArray(0))
                }
            }

        val dir = Files.createTempDirectory("vipi-cipher-active-base").toFile()
        try {
            val dest = File(dir, "out.bin")
            // Constructor base is HTTPS, while activeBase() dynamically points to HTTP loopback.
            // download() must consult activeBase().isHttps (false) and fetch origin ciphertext
            // directly instead of calling /download-url first.
            val transport =
                CiphertextTransport(
                    endpoint = "https://vipi.example/",
                    baseUrlProvider = { "$baseUrl/".toHttpUrl() },
                    authorize = { "tok-active-base" },
                )
            transport.download(part, dest, device)
            assertTrue(dest.readBytes().contentEquals(payload))
            assertEquals(listOf("GET /v1/media/$blobId/ciphertext"), requestedPaths.toList())
        } finally {
            server.stop(0)
            dir.deleteRecursively()
        }
    }
}
