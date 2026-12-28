package co.fallsoft.vipi.transport

import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.CellRoutingPolicy
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.finishFallsoftLink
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
import kotlinx.coroutines.launch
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
        // L1: In-place guest claim preserves the validated home-cell pin.
        assertEquals("https://ap.api.mambovipi.app", CellRoutingStore.load(records))
        assertEquals("https://ap.api.mambovipi.app", CellRoutingStore.getActivePinnedUrl())

        // Collision switch to a DIFFERENT existing account must still clear the pin.
        auth.commitExistingAccountOverGuest(
            workOsUser = "user_existing_other",
            nextRecord =
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_existing_other")
                        .put("accessToken", "existing-token")
                        .put("refreshToken", "existing-rt")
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

    private fun makeLoopbackClient(loopbackPort: Int, seenHosts: MutableList<String>? = null) =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                val original = chain.request()
                seenHosts?.add(original.url.host)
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

    private fun unsignedJwt(sub: String, expEpochSeconds: Long): String {
        val enc = java.util.Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"none","typ":"JWT"}""".toByteArray())
        val payload = enc.encodeToString("""{"sub":"$sub","exp":$expEpochSeconds}""".toByteArray())
        return "$header.$payload.sig"
    }

    @Test
    fun c1ServiceFailureValidatesHomePublicUrlAndRejectsMaliciousOrigins(): Unit = runBlocking {
        val bodyRef = AtomicReference("{}")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/me") { exchange ->
            val bytes = bodyRef.get().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(409, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val records = makePrivateRecords()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_c1_sc")
                        .put("accessToken", "tok")
                        .put("refreshToken", "rt")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            val auth = Authentication(appContextOrNull = null, records = records)
            val client =
                ServiceClient(auth, "user_c1_sc", http = makeLoopbackClient(server.address.port))

            bodyRef.set(
                """{"error":"account_exists_on_other_cell","home_public_url":"HTTPS://EU.API.MAMBOVIPI.APP:443/"}"""
            )
            val validFailure =
                runCatching { client.request("PUT", "/v1/me", JSONObject()) }.exceptionOrNull()
                    as ServiceFailure
            assertEquals(409, validFailure.status)
            assertEquals("account_exists_on_other_cell", validFailure.code)
            assertEquals("https://eu.api.mambovipi.app", validFailure.homePublicUrl)

            bodyRef.set(
                """{"error":"account_exists_on_other_cell","home_public_url":"https://evil.example"}"""
            )
            val evilFailure =
                runCatching { client.request("PUT", "/v1/me", JSONObject()) }.exceptionOrNull()
                    as ServiceFailure
            assertEquals(409, evilFailure.status)
            assertNull(evilFailure.homePublicUrl)

            bodyRef.set(
                """{"error":"account_exists_on_other_cell","home_public_url":"http://ash.api.mambovipi.app"}"""
            )
            val httpFailure =
                runCatching { client.request("PUT", "/v1/me", JSONObject()) }.exceptionOrNull()
                    as ServiceFailure
            assertEquals(409, httpFailure.status)
            assertNull(httpFailure.homePublicUrl)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun c1GuestClaimHandlesOtherCellCollisionAndRejectsEvilUrl(): Unit = runBlocking {
        val bodyRef = AtomicReference("{}")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/guest/claim") { exchange ->
            val bytes = bodyRef.get().toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(409, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val api =
                co.fallsoft.vipi.auth.GuestSessionApi(
                    http = makeLoopbackClient(server.address.port)
                )
            val guestId = UUID.randomUUID()
            val guest =
                co.fallsoft.vipi.auth.GuestSessionRecord(
                    userId = guestId,
                    subject = "${co.fallsoft.vipi.auth.GuestProtocol.SUBJECT_PREFIX}$guestId",
                    username = "g_claim",
                    displayName = "Guest Claim",
                    deviceId = UUID.randomUUID(),
                    deviceSecret = "A".repeat(43),
                    origin = co.fallsoft.vipi.auth.GuestOrigin.ORGANIC,
                    allowedPeerId = UUID.randomUUID(),
                    allowedPeerUsername = "alice",
                    allowedPeerDisplayName = "Alice",
                    outboundCount = 0,
                    outboundCap = 4,
                    expiresAtIso = "2099-01-01T00:00:00Z",
                    accessToken = "guest-tok",
                    accessExpiresAtIso = "2099-01-01T00:00:00Z",
                )

            bodyRef.set(
                """{"error":"account_exists_on_other_cell","home_public_url":"https://ap.api.mambovipi.app"}"""
            )
            val otherCell =
                api.claimAccount(
                    record = guest,
                    workOsAccessToken = "workos-tok",
                    workOsResult = JSONObject(),
                    workOsUserId = "user_existing",
                    authority = IdentityAuthority.VIPI_PRODUCTION,
                ) as co.fallsoft.vipi.auth.GuestClaimOutcome.AlreadyExists
            assertEquals("https://ap.api.mambovipi.app", otherCell.collision.homePublicUrl)

            bodyRef.set(
                """{"error":"account_exists_on_other_cell","home_public_url":"https://evil.example"}"""
            )
            val evilCell =
                api.claimAccount(
                    record = guest,
                    workOsAccessToken = "workos-tok",
                    workOsResult = JSONObject(),
                    workOsUserId = "user_existing",
                    authority = IdentityAuthority.VIPI_PRODUCTION,
                ) as co.fallsoft.vipi.auth.GuestClaimOutcome.AlreadyExists
            assertNull(evilCell.collision.homePublicUrl)

            bodyRef.set("""{"error":"account_already_exists"}""")
            val sameCell =
                api.claimAccount(
                    record = guest,
                    workOsAccessToken = "workos-tok",
                    workOsResult = JSONObject(),
                    workOsUserId = "user_existing",
                    authority = IdentityAuthority.VIPI_PRODUCTION,
                ) as co.fallsoft.vipi.auth.GuestClaimOutcome.AlreadyExists
            assertNull(sameCell.collision.homePublicUrl)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun c1RelocateHomeCellForProfileConflictPinsHintOrFallsBackToCellEndpoint(): Unit =
        runBlocking {
            val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            val cellCalls = AtomicInteger(0)
            server.createContext("/v1/cell") { exchange ->
                cellCalls.incrementAndGet()
                val bytes =
                    """{"cell_id":"us-ash-1","home_public_url":"https://ap.api.mambovipi.app"}"""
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
                            .put("userID", "user_profile_c1")
                            .put("accessToken", "tok")
                            .put("refreshToken", "rt")
                            .put("refreshedAtMs", System.currentTimeMillis())
                    ),
                )
                val auth = Authentication(appContextOrNull = null, records = records)
                val client =
                    ServiceClient(
                        auth,
                        "user_profile_c1",
                        http = makeLoopbackClient(server.address.port),
                    )
                val device = DeviceCredential(UUID.randomUUID(), "B".repeat(43))

                // Valid hint pins directly without needing /v1/cell.
                val pinned =
                    co.fallsoft.vipi.chat.relocateHomeCellForProfileConflict(
                        sessionApi = client,
                        records = records,
                        device = device,
                        hint = "https://eu.api.mambovipi.app",
                    )
                assertEquals("https://eu.api.mambovipi.app", pinned)
                assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))
                assertEquals(0, cellCalls.get())

                // Malicious hint is rejected and falls back to GET /v1/cell.
                val fallback =
                    co.fallsoft.vipi.chat.relocateHomeCellForProfileConflict(
                        sessionApi = client,
                        records = records,
                        device = device,
                        hint = "https://evil.example",
                    )
                assertEquals("https://ap.api.mambovipi.app", fallback)
                assertEquals("https://ap.api.mambovipi.app", CellRoutingStore.load(records))
                assertEquals(1, cellCalls.get())

                // Custom non-prod endpoint must not pollute prod CellRoutingStore.
                val custom =
                    ServiceClient(auth, "user_profile_c1", endpoint = "https://staging.example.com")
                assertNull(
                    co.fallsoft.vipi.chat.relocateHomeCellForProfileConflict(
                        sessionApi = custom,
                        records = records,
                        device = device,
                        hint = "https://ash.api.mambovipi.app",
                    )
                )
                assertEquals("https://ap.api.mambovipi.app", CellRoutingStore.load(records))
            } finally {
                server.stop(0)
            }
        }

    @Test
    fun c1IdentityLinkRetriesOnceOnOtherCellAndGuardsAgainstLoops(): Unit = runBlocking {
        val (records, nowMs) = makePrivateRecords() to System.currentTimeMillis()
        val accountId = UUID.randomUUID()
        val requestId = UUID.randomUUID()
        val deviceId = UUID.randomUUID()
        val oldJwt = unsignedJwt("user_old_cell", (nowMs / 1000L) + 3600L)
        val newJwt = unsignedJwt("user_new_cell", (nowMs / 1000L) + 3600L)
        records.write(
            "session",
            IdentityAuthority.VIPI_PRODUCTION.tag(
                JSONObject()
                    .put("userID", "user_old_cell")
                    .put("accessToken", oldJwt)
                    .put("refreshToken", "rt_old")
                    .put("refreshedAtMs", nowMs)
            ),
        )
        val intent =
            co.fallsoft.vipi.auth.IdentityLinkIntent(
                accountId.toString(),
                requestId.toString(),
                "user_old_cell",
                deviceId.toString(),
                "D".repeat(43),
            )
        val candidate =
            IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.tag(
                JSONObject()
                    .put("userID", "user_new_cell")
                    .put("accessToken", newJwt)
                    .put("refreshToken", "rt_new")
            )
        val journal = co.fallsoft.vipi.auth.IdentityLinkJournal(intent, candidate)
        records.write("pending-identity-link", journal.json())

        val auth = Authentication(null, records, Dispatchers.IO, { nowMs })
        val postAttempts = AtomicInteger(0)
        val pinAtSecondPost = AtomicReference<String?>(null)
        auth.qualificationLinkRequest = { method, path, _, _, _ ->
            when {
                method == "POST" && path == "/v1/identity-links/fallsoft" -> {
                    if (postAttempts.incrementAndGet() == 1) {
                        throw ServiceFailure(
                            409,
                            "account_exists_on_other_cell",
                            homePublicUrl = "https://eu.api.mambovipi.app",
                        )
                    }
                    pinAtSecondPost.set(CellRoutingStore.getActivePinnedUrl())
                    JSONObject()
                        .put("request_id", requestId.toString())
                        .put("account_id", accountId.toString())
                        .put("authority_id", IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.recordID)
                        .put("authentication_subject", "user_new_cell")
                        .put("binding_revision", 1)
                }
                method == "GET" && path == "/v1/me" ->
                    JSONObject().put("id", accountId.toString()).put("username", "linked")
                else -> throw ServiceFailure(500, "unexpected")
            }
        }
        auth.finishFallsoftLink(journal, auth.generation)
        assertEquals(2, postAttempts.get())
        assertEquals("https://eu.api.mambovipi.app", pinAtSecondPost.get())
        assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))
        assertEquals("user_new_cell", auth.userID)

        // Bound check: if retry ALSO returns 409 account_exists_on_other_cell, fail after 2 calls.
        records.write(
            "session",
            IdentityAuthority.VIPI_PRODUCTION.tag(
                JSONObject()
                    .put("userID", "user_old_cell")
                    .put("accessToken", oldJwt)
                    .put("refreshToken", "rt_old")
                    .put("refreshedAtMs", nowMs)
            ),
        )
        val authLoop = Authentication(null, records, Dispatchers.IO, { nowMs })
        val loopAttempts = AtomicInteger(0)
        authLoop.qualificationLinkRequest = { _, _, _, _, _ ->
            loopAttempts.incrementAndGet()
            throw ServiceFailure(
                409,
                "account_exists_on_other_cell",
                homePublicUrl = "https://ap.api.mambovipi.app",
            )
        }
        val loopFailure =
            runCatching { authLoop.finishFallsoftLink(journal, authLoop.generation) }
                .exceptionOrNull() as ServiceFailure
        assertEquals(409, loopFailure.status)
        assertEquals(2, loopAttempts.get())
    }

    @Test
    fun h1AccountDeletionPreservesCellOriginAcrossPinClearAndValidatesInput(): Unit = runBlocking {
        val accountId = UUID.randomUUID()
        val legacyJson =
            JSONObject()
                .put("account", accountId.toString())
                .put("userID", "user_del")
                .put("secret", "S".repeat(43))
                .put("createdAt", 1_760_000_000_000L)
                .put("phase", "PREPARED")
                .put("localErased", false)
        assertNull(co.fallsoft.vipi.auth.DeletionRecord.parse(legacyJson).cellOrigin)

        val evilJson = JSONObject(legacyJson.toString()).put("cellOrigin", "https://evil.example")
        assertNull(co.fallsoft.vipi.auth.DeletionRecord.parse(evilJson).cellOrigin)

        val validJson =
            JSONObject(legacyJson.toString()).put("cellOrigin", "HTTPS://EU.API.MAMBOVIPI.APP/")
        val parsed = co.fallsoft.vipi.auth.DeletionRecord.parse(validJson)
        assertEquals("https://eu.api.mambovipi.app", parsed.cellOrigin)

        val seenHosts = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/account-deletions/$accountId") { exchange ->
            val bytes =
                """{"account_id":"$accountId","status":"deleted"}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.createContext("/v1/me") { exchange ->
            val bytes =
                if (exchange.requestMethod == "DELETE") {
                        """{"account_id":"$accountId","status":"deletion_requested"}"""
                    } else {
                        """{"id":"$accountId"}"""
                    }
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
                        .put("userID", "user_del")
                        .put("accessToken", "tok")
                        .put("refreshToken", "rt")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            CellRoutingStore.save(records, "https://eu.api.mambovipi.app")
            var saved: co.fallsoft.vipi.auth.DeletionRecord? = null
            val store =
                object : co.fallsoft.vipi.auth.DeletionStore {
                    override fun load() = saved

                    override fun save(record: co.fallsoft.vipi.auth.DeletionRecord) {
                        saved = record
                    }

                    override fun remove() {
                        saved = null
                    }
                }
            val auth = Authentication(appContextOrNull = null, records = records)
            val service =
                co.fallsoft.vipi.auth.AccountDeletionService(
                    authentication = auth,
                    http = makeLoopbackClient(server.address.port, seenHosts),
                )
            val deletion =
                co.fallsoft.vipi.auth.AccountDeletion(
                    store = store,
                    service = service,
                    erase = {},
                    signOut = {},
                )
            deletion.begin(accountId, "user_del") {}
            assertEquals("https://eu.api.mambovipi.app", saved?.cellOrigin)

            // Simulate eraseLocal() clearing CellRoutingStore before polling status/submit/probe.
            CellRoutingStore.clear(records)
            assertNull(CellRoutingStore.getActivePinnedUrl())

            val record = requireNotNull(saved)
            assertEquals("deleted", service.status(record).getString("status"))
            assertEquals("deletion_requested", service.submit(record).getString("status"))
            assertEquals(
                co.fallsoft.vipi.auth.DeletionProbeResult.ACCOUNT_ACTIVE,
                service.probeAccount(record),
            )
            assertEquals(
                listOf(
                    "eu.api.mambovipi.app",
                    "eu.api.mambovipi.app",
                    "eu.api.mambovipi.app",
                ),
                seenHosts.toList(),
            )

            // Malicious cellOrigin falls back safely to bootstrap.
            seenHosts.clear()
            assertEquals(
                "deleted",
                service
                    .status(record.copy(cellOrigin = "https://evil.example"))
                    .getString("status"),
            )
            assertEquals(
                listOf(CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL.toHttpUrl().host),
                seenHosts.toList(),
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun h4GuestSessionApiActiveBaseUrlTracksDynamicPinAndCustomEndpoint() {
        val dynamic = co.fallsoft.vipi.auth.GuestSessionApi()
        assertEquals(
            CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL.toHttpUrl().host,
            dynamic.activeBaseUrl().host,
        )

        CellRoutingStore.setActivePinnedUrl("https://eu.api.mambovipi.app")
        assertEquals("eu.api.mambovipi.app", dynamic.activeBaseUrl().host)

        val custom = co.fallsoft.vipi.auth.GuestSessionApi(endpoint = "https://staging.example.com")
        assertEquals("staging.example.com", custom.activeBaseUrl().host)
    }

    @Test
    fun m4DeferredInitialUserIdAppliesPreloadedHomeCellWithoutDiskRead() {
        val records = makePrivateRecords()
        records.write(
            "session",
            IdentityAuthority.VIPI_PRODUCTION.tag(
                JSONObject()
                    .put("userID", "user_m4")
                    .put("accessToken", "tok")
                    .put("refreshToken", "rt")
                    .put("refreshedAtMs", System.currentTimeMillis())
            ),
        )
        // Put a different cell on disk to prove applyDeferredInitialUserId uses the IO-preloaded
        // parameter rather than reading disk on Main.
        CellRoutingStore.save(records, "https://ash.api.mambovipi.app", updateActive = false)
        assertNull(CellRoutingStore.getActivePinnedUrl())

        val auth =
            Authentication(
                appContextOrNull = null,
                records = records,
                deferInitialSessionRead = true,
            )
        auth.applyDeferredInitialUserId("user_m4", "https://ap.api.mambovipi.app")
        assertEquals("user_m4", auth.userID)
        assertEquals("https://ap.api.mambovipi.app", CellRoutingStore.getActivePinnedUrl())

        // Passing null clears active pin without reading the disk value ("ash").
        val authNull =
            Authentication(
                appContextOrNull = null,
                records = records,
                deferInitialSessionRead = true,
            )
        authNull.applyDeferredInitialUserId("user_m4", null)
        assertNull(CellRoutingStore.getActivePinnedUrl())
    }

    @Test
    fun m4DeferredInitialUserIdDoesNotOverwriteSessionModifiedDuringLoad() {
        val records = makePrivateRecords()
        val auth =
            Authentication(
                appContextOrNull = null,
                records = records,
                deferInitialSessionRead = true,
            )
        // Simulate a sign-in or guest activation completing while deferred IO read was in flight.
        auth.userID = "user_live_race"
        CellRoutingStore.setActivePinnedUrl("https://eu.api.mambovipi.app")

        auth.applyDeferredInitialUserId("user_stale_disk", "https://ash.api.mambovipi.app")
        assertEquals("user_live_race", auth.userID)
        assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.getActivePinnedUrl())

        // Even a stale null pin from the pre-sign-in read must not wipe the live pin.
        val auth2 =
            Authentication(
                appContextOrNull = null,
                records = records,
                deferInitialSessionRead = true,
            )
        auth2.userID = "user_live_race_2"
        CellRoutingStore.setActivePinnedUrl("https://ap.api.mambovipi.app")
        auth2.applyDeferredInitialUserId(null, null)
        assertEquals("user_live_race_2", auth2.userID)
        assertEquals("https://ap.api.mambovipi.app", CellRoutingStore.getActivePinnedUrl())
    }

    @Test
    fun h3RefreshHomeCellAffinityWithGateCoalescesAndAppliesCooldown(): Unit = runBlocking {
        val cellCalls = AtomicInteger(0)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/cell") { exchange ->
            cellCalls.incrementAndGet()
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
            val bytes = """{"detail":"Not Found"}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(404, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val records = makePrivateRecords()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_h3_gate")
                        .put("accessToken", "tok")
                        .put("refreshToken", "rt")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            val auth = Authentication(appContextOrNull = null, records = records)
            val client =
                ServiceClient(auth, "user_h3_gate", http = makeLoopbackClient(server.address.port))
            val gate = co.fallsoft.vipi.chat.CellAffinityRefreshGate(cooldownMs = 30_000L)

            val first =
                async(Dispatchers.IO) {
                    co.fallsoft.vipi.chat.refreshHomeCellAffinityWithGate(
                        gate = gate,
                        client = client,
                        records = records,
                        device = null,
                        nowMonoMs = 10_000L,
                        shouldCommit = { true },
                    )
                }
            assertTrue(entered.await(5, TimeUnit.SECONDS))

            // Concurrent burst while in-flight must coalesce cleanly to 1 request.
            val concurrentSkipped =
                (1..5).map {
                    co.fallsoft.vipi.chat.refreshHomeCellAffinityWithGate(
                        gate = gate,
                        client = client,
                        records = records,
                        device = null,
                        nowMonoMs = 45_000L,
                        shouldCommit = { true },
                    )
                }
            assertTrue(concurrentSkipped.none { it })
            release.countDown()
            assertTrue(first.await())
            assertEquals(1, cellCalls.get())

            // Within 30s cooldown after 404, retries are suppressed.
            assertFalse(
                co.fallsoft.vipi.chat.refreshHomeCellAffinityWithGate(
                    gate = gate,
                    client = client,
                    records = records,
                    device = null,
                    nowMonoMs = 25_000L,
                    shouldCommit = { true },
                )
            )
            assertEquals(1, cellCalls.get())

            // After cooldown expires, a fresh attempt is allowed.
            assertTrue(
                co.fallsoft.vipi.chat.refreshHomeCellAffinityWithGate(
                    gate = gate,
                    client = client,
                    records = records,
                    device = null,
                    nowMonoMs = 40_000L,
                    shouldCommit = { true },
                )
            )
            assertEquals(2, cellCalls.get())

            // Backwards/stale timestamp after accepted attempt must NOT bypass cooldown or rewind
            // lastAttemptMonoMs.
            assertFalse(
                co.fallsoft.vipi.chat.refreshHomeCellAffinityWithGate(
                    gate = gate,
                    client = client,
                    records = records,
                    device = null,
                    nowMonoMs = 39_999L,
                    shouldCommit = { true },
                )
            )
            assertEquals(2, cellCalls.get())

            // ignoreCooldown bypasses cooldown (used right after PUT /v1/me -> 200 follows a
            // pre-profile GET /v1/cell -> 404).
            assertTrue(gate.tryAcquire(nowMonoMs = 40_001L, ignoreCooldown = true))
            assertFalse(gate.tryAcquire(nowMonoMs = 40_002L, ignoreCooldown = true))
            gate.release()
        } finally {
            release.countDown()
            server.stop(0)
        }
    }

    @Test
    fun h3CellAffinityRefreshGateIsAtomicUnderContentionAndReleasesOnCancel(): Unit = runBlocking {
        val gate = co.fallsoft.vipi.chat.CellAffinityRefreshGate(cooldownMs = 30_000L)
        val winners = AtomicInteger(0)
        val start = CountDownLatch(1)
        val threads =
            (0 until 16).map { idx ->
                Thread {
                    start.await()
                    if (gate.tryAcquire(10_000L + idx)) winners.incrementAndGet()
                }
                    .also { it.start() }
            }
        start.countDown()
        threads.forEach { it.join() }
        assertEquals(1, winners.get())
        gate.release()
        // Stale timestamp must stay suppressed inside cooldown.
        assertFalse(gate.tryAcquire(9_999L))
        // Cancellation inside refreshHomeCellAffinityWithGate must always release in-flight flag.
        val entered = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/cell") { exchange ->
            entered.countDown()
            Thread.sleep(500)
            val bytes = """{"detail":"Not Found"}""".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(404, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val records = makePrivateRecords()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_h3_cancel")
                        .put("accessToken", "tok")
                        .put("refreshToken", "rt")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            val auth = Authentication(appContextOrNull = null, records = records)
            val client =
                ServiceClient(
                    auth,
                    "user_h3_cancel",
                    http = makeLoopbackClient(server.address.port),
                )
            val cancelGate = co.fallsoft.vipi.chat.CellAffinityRefreshGate(cooldownMs = 30_000L)
            val job =
                launch(Dispatchers.IO) {
                    co.fallsoft.vipi.chat.refreshHomeCellAffinityWithGate(
                        gate = cancelGate,
                        client = client,
                        records = records,
                        device = null,
                        nowMonoMs = 1_000L,
                        shouldCommit = { true },
                    )
                }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            job.cancel()
            job.join()
            // Once cooldown expires, gate must NOT be stuck in-flight.
            assertTrue(cancelGate.tryAcquire(31_000L))
            cancelGate.release()
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun h3BestEffortRefreshReleasesGateViaSingleCompletionHook(): Unit = runBlocking {
        val entered = CountDownLatch(1)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/cell") { exchange ->
            entered.countDown()
            Thread.sleep(300)
            val bytes = """{"detail":"Not Found"}""".toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(404, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val records = makePrivateRecords()
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_h3_best_effort")
                        .put("accessToken", "tok")
                        .put("refreshToken", "rt")
                        .put("refreshedAtMs", System.currentTimeMillis())
                ),
            )
            val auth = Authentication(appContextOrNull = null, records = records)
            val client =
                ServiceClient(
                    auth,
                    "user_h3_best_effort",
                    http = makeLoopbackClient(server.address.port),
                )
            // Case 1: Already-cancelled scope releases gate synchronously via invokeOnCompletion
            // while keeping the cooldown active.
            val cancelledScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            cancelledScope.cancel()
            val preCancelledGate =
                co.fallsoft.vipi.chat.CellAffinityRefreshGate(cooldownMs = 30_000L)
            val cancelledJob =
                co.fallsoft.vipi.chat.launchHomeCellAffinityRefresh(
                    scope = cancelledScope,
                    gate = preCancelledGate,
                    client = client,
                    records = records,
                    device = null,
                    nowMonoMs = 5_000L,
                    isClosed = { false },
                )
            assertNotNull(cancelledJob)
            cancelledJob!!.join()
            assertFalse(preCancelledGate.tryAcquire(10_000L))
            assertTrue(preCancelledGate.tryAcquire(35_000L))
            preCancelledGate.release()

            // Case 2: Live scope cancelled mid-flight releases gate cleanly via invokeOnCompletion
            // once the job finishes (without leaving inFlight stuck true).
            val liveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val liveGate = co.fallsoft.vipi.chat.CellAffinityRefreshGate(cooldownMs = 30_000L)
            val liveJob =
                co.fallsoft.vipi.chat.launchHomeCellAffinityRefresh(
                    scope = liveScope,
                    gate = liveGate,
                    client = client,
                    records = records,
                    device = null,
                    nowMonoMs = 1_000L,
                    isClosed = { false },
                )
            assertNotNull(liveJob)
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            liveJob!!.cancel()
            liveJob.join()
            liveScope.cancel()
            assertFalse(liveGate.tryAcquire(15_000L))
            assertTrue(liveGate.tryAcquire(31_000L))
            liveGate.release()

            // Case 3: Normal completion (non-cancelled HTTP 404) releases gate via
            // invokeOnCompletion while preserving cooldown.
            val normalScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val normalGate = co.fallsoft.vipi.chat.CellAffinityRefreshGate(cooldownMs = 30_000L)
            val normalJob =
                co.fallsoft.vipi.chat.launchHomeCellAffinityRefresh(
                    scope = normalScope,
                    gate = normalGate,
                    client = client,
                    records = records,
                    device = null,
                    nowMonoMs = 2_000L,
                    isClosed = { false },
                )
            assertNotNull(normalJob)
            normalJob!!.join()
            normalScope.cancel()
            assertFalse(normalGate.tryAcquire(15_000L))
            assertTrue(normalGate.tryAcquire(32_000L))
            normalGate.release()

            // Case 4: Uncaught exception inside coroutine body still releases gate via
            // invokeOnCompletion while preserving cooldown.
            val capturedBodyError = AtomicReference<Throwable?>(null)
            val exceptionHandler =
                kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
                    capturedBodyError.set(throwable)
                }
            val throwingBodyScope =
                CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
            val throwingBodyGate =
                co.fallsoft.vipi.chat.CellAffinityRefreshGate(cooldownMs = 30_000L)
            val closedChecks = AtomicInteger(0)
            val throwingBodyJob =
                co.fallsoft.vipi.chat.launchHomeCellAffinityRefresh(
                    scope = throwingBodyScope,
                    gate = throwingBodyGate,
                    client = client,
                    records = records,
                    device = null,
                    nowMonoMs = 3_000L,
                    isClosed = {
                        if (closedChecks.incrementAndGet() >= 2) {
                            throw IllegalStateException("boom inside coroutine")
                        }
                        false
                    },
                )
            assertNotNull(throwingBodyJob)
            throwingBodyJob!!.join()
            throwingBodyScope.cancel()
            assertTrue(capturedBodyError.get() is IllegalStateException)
            assertFalse(throwingBodyGate.tryAcquire(15_000L))
            assertTrue(throwingBodyGate.tryAcquire(33_000L))
            throwingBodyGate.release()

            // Case 5: Synchronous throw from scope.launch (dispatch rejection) releases gate
            // instead of permanently leaking inFlight = true, while rethrowing and preserving
            // cooldown.
            val rejectingDispatcher =
                object : kotlinx.coroutines.CoroutineDispatcher() {
                    override fun dispatch(
                        context: kotlin.coroutines.CoroutineContext,
                        block: Runnable,
                    ) {
                        throw java.util.concurrent.RejectedExecutionException(
                            "dispatcher shut down"
                        )
                    }
                }
            val rejectingScope = CoroutineScope(SupervisorJob() + rejectingDispatcher)
            val rejectingGate = co.fallsoft.vipi.chat.CellAffinityRefreshGate(cooldownMs = 30_000L)
            var thrownByLaunch: Throwable? = null
            try {
                co.fallsoft.vipi.chat.launchHomeCellAffinityRefresh(
                    scope = rejectingScope,
                    gate = rejectingGate,
                    client = client,
                    records = records,
                    device = null,
                    nowMonoMs = 4_000L,
                    isClosed = { false },
                )
            } catch (error: java.util.concurrent.RejectedExecutionException) {
                thrownByLaunch = error
            }
            rejectingScope.cancel()
            assertNotNull(thrownByLaunch)
            assertFalse(rejectingGate.tryAcquire(15_000L))
            assertTrue(rejectingGate.tryAcquire(34_000L))
            rejectingGate.release()
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun createProfileHomeCellSkipsSaveOnSessionRevisionOrUserMismatch() {
        val baseUrl = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL
        val records = makePrivateRecords()
        records.write(
            "session",
            IdentityAuthority.VIPI_PRODUCTION.tag(
                JSONObject()
                    .put("userID", "user_profile_a")
                    .put("accessToken", "token-a")
                    .put("refreshToken", "rt-a")
                    .put("refreshedAtMs", System.currentTimeMillis())
            ),
        )
        val auth = Authentication(appContextOrNull = null, records = records)
        val client =
            ServiceClient(auth, "user_profile_a", endpoint = baseUrl, http = OkHttpClient())
        val startRevision = auth.signInRevision
        val startUser = auth.userID
        assertEquals("user_profile_a", startUser)

        val euProfile = JSONObject().put("home_public_url", "https://eu.api.mambovipi.app")
        val apProfile = JSONObject().put("home_public_url", "https://ap.api.mambovipi.app")

        // Mismatched revision must NOT save stale home_public_url.
        assertNull(
            co.fallsoft.vipi.chat.persistCreatedProfileHomeCellIfUnchanged(
                serviceClient = client,
                records = records,
                profileJson = apProfile,
                startRevision = startRevision - 1,
                startUser = startUser,
                shouldCommit = { true },
            )
        )
        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.getActivePinnedUrl())

        // Mismatched userID must NOT save stale home_public_url.
        assertNull(
            co.fallsoft.vipi.chat.persistCreatedProfileHomeCellIfUnchanged(
                serviceClient = client,
                records = records,
                profileJson = apProfile,
                startRevision = startRevision,
                startUser = "user_other_account",
                shouldCommit = { true },
            )
        )
        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.getActivePinnedUrl())

        // Closed session (shouldCommit == false) must NOT save home_public_url.
        assertNull(
            co.fallsoft.vipi.chat.persistCreatedProfileHomeCellIfUnchanged(
                serviceClient = client,
                records = records,
                profileJson = euProfile,
                startRevision = startRevision,
                startUser = startUser,
                shouldCommit = { false },
            )
        )
        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.getActivePinnedUrl())

        // Matching revision, user, and open session persists valid home_public_url.
        val saved =
            co.fallsoft.vipi.chat.persistCreatedProfileHomeCellIfUnchanged(
                serviceClient = client,
                records = records,
                profileJson = euProfile,
                startRevision = startRevision,
                startUser = startUser,
                shouldCommit = { true },
            )
        assertEquals("https://eu.api.mambovipi.app", saved)
        assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))
        assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.getActivePinnedUrl())

        // Signing out (bumping signInRevision and clearing userID) rejects late in-flight save.
        auth.signOutLocally()
        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.getActivePinnedUrl())
        assertNull(
            co.fallsoft.vipi.chat.persistCreatedProfileHomeCellIfUnchanged(
                serviceClient = client,
                records = records,
                profileJson = apProfile,
                startRevision = startRevision,
                startUser = startUser,
                shouldCommit = { true },
            )
        )
        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.getActivePinnedUrl())
    }
}
