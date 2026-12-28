package co.fallsoft.vipi.transport

import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.CellRoutingPolicy
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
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
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CellRoutingAffinityAppTest {
    private val tempDirs = mutableListOf<File>()

    @After
    fun tearDown() {
        CellRoutingStore.clearActivePin()
        ServerClock.shared.reset()
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun makePrivateRecords(): PrivateRecords {
        val dir = Files.createTempDirectory("vipi-cell-routing-test-").toFile().also(tempDirs::add)
        val keys = ConcurrentHashMap<String, SecretKey>()
        val keyProvider =
            object : PrivateRecordKeyProvider {
                override fun getKey(alias: String): SecretKey? = keys[alias]

                override fun generateKey(alias: String): SecretKey =
                    KeyGenerator.getInstance("AES")
                        .apply { init(256) }
                        .generateKey()
                        .also { keys[alias] = it }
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
        return PrivateRecords(dir, keyProvider, storage)
    }

    private fun locateFixture(): File =
        listOf(
                File("../../qa/protocol/cell-routing-vectors-v1.json"),
                File("../qa/protocol/cell-routing-vectors-v1.json"),
                File("qa/protocol/cell-routing-vectors-v1.json"),
            )
            .firstOrNull { it.isFile }
            ?: error("Could not locate qa/protocol/cell-routing-vectors-v1.json")

    @Test
    fun allCellResponseVectorsMatchCanonicalFixture() {
        val root = JSONObject(locateFixture().readText(Charsets.UTF_8))
        val vectors = root.getJSONArray("cell_response_vectors")
        for (i in 0 until vectors.length()) {
            val obj = vectors.getJSONObject(i)
            val id = obj.getString("id")
            val json = obj.getString("json")
            val expected = if (obj.isNull("expected")) null else obj.getString("expected")
            val actual = CellRoutingStore.parseHomePublicUrlFromCellJson(json)
            assertEquals("cell_response_vector '$id' failed", expected, actual)
        }
    }

    @Test
    fun storePersistsRevalidatesRejectsTamperingAndClears() {
        val records = makePrivateRecords()
        assertNull(CellRoutingStore.load(records))
        assertEquals(
            CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
            CellRoutingStore.effectiveApiBaseUrl(),
        )

        val saved = CellRoutingStore.save(records, "HTTPS://EU.API.MAMBOVIPI.APP:443/")
        assertEquals("https://eu.api.mambovipi.app", saved)
        assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))
        assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.effectiveApiBaseUrl())

        // Invalid write must NOT overwrite an existing valid pin
        assertNull(CellRoutingStore.save(records, "https://evil.com"))
        assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))
        assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.effectiveApiBaseUrl())

        // Tampered on-disk record must fail closed on read
        records.write(
            CellRoutingStore.RECORD_NAME,
            JSONObject().put("home_public_url", "http://ash.api.mambovipi.app"),
        )
        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.hydrateFromRecords(records))
        assertEquals(
            CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
            CellRoutingStore.effectiveApiBaseUrl(),
        )

        // Restore valid pin then verify clear wipes both disk and memory
        assertNotNull(CellRoutingStore.save(records, "https://ash.api.mambovipi.app"))
        CellRoutingStore.clear(records)
        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.getActivePinnedUrl())
        assertEquals(
            CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
            CellRoutingStore.effectiveApiBaseUrl(),
        )
    }

    @Test
    fun signOutLocallyClearsPinnedHomeCellAndResetsServerClock() {
        val records = makePrivateRecords()
        CellRoutingStore.save(records, "https://ap.api.mambovipi.app")
        val anchored =
            ServerClock.shared.recordAuthenticatedSample(
                serverNowMs = 1_760_000_000_000L,
                rttMs = 20L,
                fromExplicitEndpoint = true,
                responseUrl = "https://ap.api.mambovipi.app/v1/sender-certificate".toHttpUrl(),
                expectedBaseUrl = "https://ap.api.mambovipi.app".toHttpUrl(),
                localWallMs = 1_760_000_000_000L,
                monoMs = 10_000L,
            )
        assertTrue(anchored)
        assertNotNull(ServerClock.shared.anchoredServerNowMs(1_760_000_000_000L, 10_000L))

        val auth = Authentication(appContextOrNull = null, records = records)
        auth.signOutLocally()

        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.getActivePinnedUrl())
        assertNull(ServerClock.shared.anchoredServerNowMs(1_760_000_000_000L, 10_000L))
    }

    @Test
    fun serverClockAcceptsRegionalHomeCellsAndRejectsSpoofHosts() {
        val clock = ServerClock()
        val now = 1_760_000_000_000L
        assertTrue(
            clock.recordAuthenticatedSample(
                serverNowMs = now,
                rttMs = 10L,
                fromExplicitEndpoint = true,
                responseUrl = "https://ash.api.mambovipi.app/v1/sender-certificate".toHttpUrl(),
                expectedBaseUrl = "https://ash.api.mambovipi.app".toHttpUrl(),
                localWallMs = now,
                monoMs = 5_000L,
            )
        )
        assertTrue(
            clock.recordAuthenticatedSample(
                serverNowMs = now + 500L,
                rttMs = 10L,
                fromExplicitEndpoint = true,
                responseUrl = "https://eu.api.mambovipi.app/v1/sender-certificate".toHttpUrl(),
                expectedBaseUrl = "https://eu.api.mambovipi.app".toHttpUrl(),
                localWallMs = now + 500L,
                monoMs = 6_000L,
            )
        )
        assertFalse(
            clock.recordAuthenticatedSample(
                serverNowMs = now + 1_000L,
                rttMs = 10L,
                fromExplicitEndpoint = true,
                responseUrl =
                    "https://evil.ash.api.mambovipi.app/v1/sender-certificate".toHttpUrl(),
                expectedBaseUrl = "https://evil.ash.api.mambovipi.app".toHttpUrl(),
                localWallMs = now + 1_000L,
                monoMs = 7_000L,
            )
        )
        assertFalse(
            clock.recordAuthenticatedSample(
                serverNowMs = now + 1_000L,
                rttMs = 10L,
                fromExplicitEndpoint = true,
                responseUrl =
                    "https://api.mambovipi.app.evil.com/v1/sender-certificate".toHttpUrl(),
                expectedBaseUrl = "https://api.mambovipi.app.evil.com".toHttpUrl(),
                localWallMs = now + 1_000L,
                monoMs = 7_000L,
            )
        )
    }

    @Test
    fun refreshFromServiceHandles200SingleCell404NullAndMaliciousPayload(): Unit = runBlocking {
        val statusRef = AtomicInteger(200)
        val bodyRef =
            AtomicReference(
                JSONObject()
                    .put("cell_id", "us-ash-1")
                    .put("public_url", "https://ash.api.mambovipi.app")
                    .put("home_cell_id", "eu-fsn-1")
                    .put("home_public_url", "https://eu.api.mambovipi.app")
                    .toString()
            )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/cell") { exchange ->
            val bytes = bodyRef.get().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(statusRef.get(), bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val baseUrl = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL
            val records = makePrivateRecords()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_cell_test")
                        .put("accessToken", "test-token")
                        .put("refreshToken", "rt-initial")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            val auth = Authentication(appContextOrNull = null, records = records)
            val loopbackPort = server.address.port
            // Intercept api.mambovipi.app -> local loopback HTTP server without disabling
            // validation
            val interceptorClient =
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        val original = chain.request()
                        val rewritten =
                            original.url
                                .newBuilder()
                                .scheme("http")
                                .host("127.0.0.1")
                                .port(loopbackPort)
                                .build()
                        chain.proceed(original.newBuilder().url(rewritten).build())
                    }
                    .build()
            val client =
                ServiceClient(auth, "user_cell_test", endpoint = baseUrl, http = interceptorClient)
            val device = DeviceCredential(UUID.randomUUID(), "secret-value")

            // 1. Valid cross-cell response persists and returns Pinned
            val pinned = CellRoutingStore.refreshFromService(client, records, device)
            assertEquals(CellAffinityOutcome.Pinned("https://eu.api.mambovipi.app"), pinned)
            assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))

            // 2. Identical response returns Unchanged
            val unchanged = CellRoutingStore.refreshFromService(client, records, device)
            assertEquals(CellAffinityOutcome.Unchanged("https://eu.api.mambovipi.app"), unchanged)

            // 3. Single-cell 404 returns Unavailable without clearing or throwing
            statusRef.set(404)
            bodyRef.set("""{"detail":"Not Found"}""")
            assertEquals(
                CellAffinityOutcome.Unavailable,
                CellRoutingStore.refreshFromService(client, records, device),
            )
            assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))

            // 4. Single-cell null home_public_url returns Unavailable without throwing
            statusRef.set(200)
            bodyRef.set("""{"cell_id":"single","home_public_url":null}""")
            assertEquals(
                CellAffinityOutcome.Unavailable,
                CellRoutingStore.refreshFromService(client, records, device),
            )

            // 5. Malicious host returns Rejected and preserves existing valid pin
            bodyRef.set("""{"cell_id":"us-ash-1","home_public_url":"https://evil.com"}""")
            assertEquals(
                CellAffinityOutcome.Rejected,
                CellRoutingStore.refreshFromService(client, records, device),
            )
            assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))

            // 6. Non-string home_public_url returns Rejected
            bodyRef.set("""{"cell_id":"us-ash-1","home_public_url":42}""")
            assertEquals(
                CellAffinityOutcome.Rejected,
                CellRoutingStore.refreshFromService(client, records, device),
            )
            assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))

            // 7. Subsequent ServiceClient requests route to the pinned home cell URL
            assertEquals("https://eu.api.mambovipi.app".toHttpUrl(), client.activeBaseUrl())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun serverClockRejectsSandboxAndCrossEnvironmentTimestamps() {
        val prodClock = ServerClock()
        val now = 1_760_000_000_000L
        assertFalse(
            prodClock.recordAuthenticatedSample(
                serverNowMs = now,
                rttMs = 10L,
                fromExplicitEndpoint = true,
                responseUrl = "https://sandbox.api.mambovipi.app/v1/sender-certificate".toHttpUrl(),
                expectedBaseUrl = "https://sandbox.api.mambovipi.app".toHttpUrl(),
                localWallMs = now,
                monoMs = 5_000L,
            )
        )
        assertNull(prodClock.anchoredServerNowMs(now, 5_000L))

        val sandboxClock = ServerClock(trustedHost = "sandbox.api.mambovipi.app")
        assertFalse(
            sandboxClock.recordAuthenticatedSample(
                serverNowMs = now,
                rttMs = 10L,
                fromExplicitEndpoint = true,
                responseUrl = "https://ash.api.mambovipi.app/v1/sender-certificate".toHttpUrl(),
                expectedBaseUrl = "https://ash.api.mambovipi.app".toHttpUrl(),
                localWallMs = now,
                monoMs = 5_000L,
            )
        )
        assertNull(sandboxClock.anchoredServerNowMs(now, 5_000L))
        assertTrue(
            sandboxClock.recordAuthenticatedSample(
                serverNowMs = now,
                rttMs = 10L,
                fromExplicitEndpoint = true,
                responseUrl = "https://sandbox.api.mambovipi.app/v1/sender-certificate".toHttpUrl(),
                expectedBaseUrl = "https://sandbox.api.mambovipi.app".toHttpUrl(),
                localWallMs = now,
                monoMs = 5_000L,
            )
        )
        assertNotNull(sandboxClock.anchoredServerNowMs(now, 5_000L))
    }

    @Test
    fun delayedRefreshFromOldUserCannotPoisonNextUsersHomeCell(): Unit = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/cell") { exchange ->
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
            val bytes =
                JSONObject()
                    .put("cell_id", "us-ash-1")
                    .put("home_public_url", "https://ash.api.mambovipi.app")
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val records = makePrivateRecords()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_a")
                        .put("accessToken", "token-a")
                        .put("refreshToken", "rt-a")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            val auth = Authentication(appContextOrNull = null, records = records)
            val loopbackPort = server.address.port
            val http =
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        val original = chain.request()
                        val rewritten =
                            original.url
                                .newBuilder()
                                .scheme("http")
                                .host("127.0.0.1")
                                .port(loopbackPort)
                                .build()
                        chain.proceed(original.newBuilder().url(rewritten).build())
                    }
                    .build()
            val clientA = ServiceClient(auth, "user_a", http = http)
            val device = DeviceCredential(UUID.randomUUID(), "secret-value")

            val inFlight =
                async(Dispatchers.IO) {
                    CellRoutingStore.refreshFromService(clientA, records, device)
                }
            assertTrue(entered.await(5, TimeUnit.SECONDS))

            // User A signs out and User B becomes active with eu home cell BEFORE A's /v1/cell
            // returns.
            auth.signOutLocally()
            CellRoutingStore.save(records, "https://eu.api.mambovipi.app")
            release.countDown()

            assertEquals(CellAffinityOutcome.Unavailable, inFlight.await())
            assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))
            assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.getActivePinnedUrl())
        } finally {
            release.countDown()
            server.stop(0)
        }
    }

    @Test
    fun guestActivationAndClaimClearStaleCellPinAndServerClock() {
        val records = makePrivateRecords()
        val now = 1_760_000_000_000L
        val auth = Authentication(appContextOrNull = null, records = records)

        CellRoutingStore.save(records, "https://ash.api.mambovipi.app")
        assertTrue(
            ServerClock.shared.recordAuthenticatedSample(
                serverNowMs = now,
                rttMs = 10L,
                fromExplicitEndpoint = true,
                responseUrl = "https://ash.api.mambovipi.app/v1/sender-certificate".toHttpUrl(),
                expectedBaseUrl = "https://ash.api.mambovipi.app".toHttpUrl(),
                localWallMs = now,
                monoMs = 5_000L,
            )
        )
        val guestId = UUID.randomUUID()
        val guest =
            co.fallsoft.vipi.auth.GuestSessionRecord(
                userId = guestId,
                subject = "${co.fallsoft.vipi.auth.GuestProtocol.SUBJECT_PREFIX}$guestId",
                username = "g_test",
                displayName = "Guest Test",
                deviceId = UUID.randomUUID(),
                deviceSecret = "device-secret",
                origin = co.fallsoft.vipi.auth.GuestOrigin.INVITE,
                allowedPeerId = UUID.randomUUID(),
                allowedPeerUsername = "alice",
                allowedPeerDisplayName = "Alice",
                outboundCount = 0,
                outboundCap = 4,
                expiresAtIso = "2099-01-01T00:00:00Z",
                accessToken = "guest-token",
                accessExpiresAtIso = "2099-01-01T00:00:00Z",
            )
        auth.activateGuestSession(guest)
        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.getActivePinnedUrl())
        assertNull(ServerClock.shared.anchoredServerNowMs(now, 5_000L))

        CellRoutingStore.save(records, "https://ap.api.mambovipi.app")
        auth.commitClaimedGuestSession(
            workOsUser = "user_claimed",
            nextRecord =
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_claimed")
                        .put("accessToken", "claimed-token")
                        .put("refreshToken", "claimed-rt")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            guestSubject = guest.subject,
        )
        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.getActivePinnedUrl())
    }

    @Test
    fun customBootstrapServiceClientCannotPoisonProdPin(): Unit = runBlocking {
        val records = makePrivateRecords()
        CellRoutingStore.save(records, "https://eu.api.mambovipi.app")
        val auth = Authentication(appContextOrNull = null, records = records)
        val custom = ServiceClient(auth, "user_custom", endpoint = "https://staging.example.com")
        assertEquals(
            CellAffinityOutcome.Unavailable,
            CellRoutingStore.refreshFromService(custom, records),
        )
        assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))
        assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.getActivePinnedUrl())
    }

    @Test
    fun foregroundEventsReconnectsOnceOffMainThreadAndDoesNotResurrectAfterStop(): Unit =
        runBlocking {
            val hosts = CopyOnWriteArrayList<String>()
            val secondConnect = CountDownLatch(2)
            val openSockets = CopyOnWriteArrayList<WebSocket>()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val dummySocketFactory = WebSocket.Factory { request: Request, _: WebSocketListener ->
                hosts.add(request.url.host)
                secondConnect.countDown()
                val ws =
                    object : WebSocket {
                        override fun request(): Request = request

                        override fun queueSize(): Long = 0L

                        override fun send(text: String): Boolean = true

                        override fun send(bytes: okio.ByteString): Boolean = true

                        override fun close(code: Int, reason: String?): Boolean = true

                        override fun cancel() = Unit
                    }
                openSockets.add(ws)
                ws
            }
            val device = DeviceCredential(UUID.randomUUID(), "secret")
            val events =
                ForegroundInboxEvents(
                    scope = scope,
                    accessToken = { "tok" },
                    device = { device },
                    synchronize = {},
                    sockets = dummySocketFactory,
                    assertMainThread = {},
                )
            try {
                events.start()
                val firstConnect = CompletableDeferred<Unit>()
                repeat(50) {
                    if (hosts.isNotEmpty()) firstConnect.complete(Unit)
                    else kotlinx.coroutines.delay(10)
                }
                val activeHost = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL.removePrefix("https://")
                assertTrue(firstConnect.isCompleted)
                assertEquals(listOf(activeHost), hosts.toList())

                // Trigger home-cell affinity change from a background thread; must reconnect ONCE.
                CellRoutingStore.setActivePinnedUrl("https://ash.api.mambovipi.app")
                assertTrue(secondConnect.await(5, TimeUnit.SECONDS))
                kotlinx.coroutines.delay(50)
                assertEquals(listOf(activeHost, "ash.api.mambovipi.app"), hosts.toList())

                // Setting the exact same URL must NOT reconnect again.
                CellRoutingStore.setActivePinnedUrl("https://ash.api.mambovipi.app")
                kotlinx.coroutines.delay(50)
                assertEquals(2, hosts.size)

                // After stop(), changing the pin must NOT resurrect a socket.
                events.stop()
                CellRoutingStore.setActivePinnedUrl("https://eu.api.mambovipi.app")
                kotlinx.coroutines.delay(50)
                assertEquals(2, hosts.size)
            } finally {
                events.stop()
                scope.cancel()
            }
        }

    @Test
    fun cell503RetryAfterDoesNotStallSubsequentMeRequest(): Unit = runBlocking {
        assertEquals("cell", ServiceClient.cooldownScope("/v1/cell"))
        assertEquals("default", ServiceClient.cooldownScope("/v1/me"))

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/cell") { exchange ->
            val bytes = """{"error":"service_unavailable"}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.responseHeaders.add("Retry-After", "30")
            exchange.sendResponseHeaders(503, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/v1/me") { exchange ->
            val bytes = """{"id":"user_test"}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val records = makePrivateRecords()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_cell_503")
                        .put("accessToken", "tok-503")
                        .put("refreshToken", "rt-503")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            val auth = Authentication(appContextOrNull = null, records = records)
            val loopbackPort = server.address.port
            val http =
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        val original = chain.request()
                        val rewritten =
                            original.url
                                .newBuilder()
                                .scheme("http")
                                .host("127.0.0.1")
                                .port(loopbackPort)
                                .build()
                        chain.proceed(original.newBuilder().url(rewritten).build())
                    }
                    .build()
            val retryPauseCalls = CopyOnWriteArrayList<Long>()
            val client =
                ServiceClient(
                    auth,
                    "user_cell_503",
                    http = http,
                    retryPause = { retryPauseCalls.add(it) },
                )

            assertEquals(
                CellAffinityOutcome.Unavailable,
                CellRoutingStore.refreshFromService(client, records),
            )
            val profile = client.request("GET", "/v1/me")
            assertEquals("user_test", profile.getString("id"))
            assertTrue(
                "GET /v1/cell 503 Retry-After must not stall GET /v1/me: $retryPauseCalls",
                retryPauseCalls.isEmpty(),
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun foregroundEventsRecordConnectedBaseAtomicallySnapshotsCurrentPin(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val device = DeviceCredential(UUID.randomUUID(), "secret")
        val events =
            ForegroundInboxEvents(
                scope = scope,
                accessToken = { "tok" },
                device = { device },
                synchronize = {},
                sockets =
                    WebSocket.Factory { request: Request, _: WebSocketListener ->
                        object : WebSocket {
                            override fun request(): Request = request

                            override fun queueSize(): Long = 0L

                            override fun send(text: String): Boolean = true

                            override fun send(bytes: okio.ByteString): Boolean = true

                            override fun close(code: Int, reason: String?): Boolean = true

                            override fun cancel() = Unit
                        }
                    },
                assertMainThread = {},
            )
        try {
            assertNull(events.recordConnectedBase(1L))
            CellRoutingStore.setActivePinnedUrl("https://ash.api.mambovipi.app")
            events.start()
            assertEquals("ash.api.mambovipi.app", events.recordConnectedBase(1L)?.host)
            assertNull(events.recordConnectedBase(999L))
            events.stop()
            assertNull(events.recordConnectedBase(1L))
        } finally {
            events.stop()
            scope.cancel()
        }
    }

    @Test
    fun meshBootstrapDefaultsAndServerClockTrustMeshAndRegionalCells() {
        val expectedBootstrap =
            CellRoutingPolicy.bootstrapBaseUrl(
                co.fallsoft.vipi.BuildConfig.DEBUG &&
                    co.fallsoft.vipi.BuildConfig.VIPI_MESH_BOOTSTRAP
            )
        assertEquals(expectedBootstrap, CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL)
        val bootstrapHost =
            CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL.removePrefix("https://")
                .substringBefore('/')
                .substringBefore(':')
        assertEquals(
            CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
            co.fallsoft.vipi.broadcasts.BroadcastsApiClient.DEFAULT_ENDPOINT,
        )
        assertEquals(bootstrapHost, ServerClock.TRUSTED_HOST)
        assertTrue(
            CellRoutingPolicy.isTrustedApiHost(
                "mesh.api.mambovipi.app",
                CellRoutingPolicy.MESH_BOOTSTRAP_BASE_URL,
            )
        )
        assertTrue(
            CellRoutingPolicy.isTrustedApiHost(
                "eu.api.mambovipi.app",
                CellRoutingPolicy.MESH_BOOTSTRAP_BASE_URL,
            )
        )
        assertFalse(
            CellRoutingPolicy.isTrustedApiHost(
                "sandbox.api.mambovipi.app",
                CellRoutingPolicy.MESH_BOOTSTRAP_BASE_URL,
            )
        )

        val meshClock =
            ServerClock(
                trustedHost = "mesh.api.mambovipi.app",
                wallClockMs = { 1_750_000_000_000L },
                monoClockMs = { 1_000L },
            )
        val meshSample = 1_750_000_005_000L
        assertTrue(
            meshClock.recordAuthenticatedSample(
                serverNowMs = meshSample,
                rttMs = 20L,
                fromExplicitEndpoint = true,
                responseUrl = "https://mesh.api.mambovipi.app/v1/cell".toHttpUrl(),
                expectedBaseUrl = "https://mesh.api.mambovipi.app".toHttpUrl(),
                localWallMs = 1_750_000_000_000L,
                monoMs = 1_000L,
            )
        )
        assertTrue(
            meshClock.recordAuthenticatedSample(
                serverNowMs = meshSample + 1_000L,
                rttMs = 20L,
                fromExplicitEndpoint = true,
                responseUrl = "https://ash.api.mambovipi.app/v1/me".toHttpUrl(),
                expectedBaseUrl = "https://ash.api.mambovipi.app".toHttpUrl(),
                localWallMs = 1_750_000_001_000L,
                monoMs = 2_000L,
            )
        )
        assertFalse(
            meshClock.recordAuthenticatedSample(
                serverNowMs = meshSample + 99_000L,
                rttMs = 20L,
                fromExplicitEndpoint = true,
                responseUrl = "https://sandbox.api.mambovipi.app/v1/me".toHttpUrl(),
                expectedBaseUrl = "https://sandbox.api.mambovipi.app".toHttpUrl(),
                localWallMs = 1_750_000_002_000L,
                monoMs = 3_000L,
            )
        )
    }
}
