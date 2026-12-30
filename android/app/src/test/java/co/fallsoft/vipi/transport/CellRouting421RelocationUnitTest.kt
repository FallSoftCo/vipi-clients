package co.fallsoft.vipi.transport

import co.fallsoft.vipi.auth.Authentication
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
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CellRouting421RelocationUnitTest {
    private val tempDirs = mutableListOf<File>()

    @After
    fun tearDown() {
        CellRoutingStore.clearActivePin()
        ServerClock.shared.reset()
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun makePrivateRecords(): PrivateRecords {
        val dir = Files.createTempDirectory("vipi-cell-421-test-").toFile().also(tempDirs::add)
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

    private fun makeAuthenticatedContext(
        userId: String = "user_421_test"
    ): Pair<PrivateRecords, Authentication> {
        val records = makePrivateRecords()
        records.write(
            "session",
            IdentityAuthority.VIPI_PRODUCTION.tag(
                JSONObject()
                    .put("userID", userId)
                    .put("accessToken", "test-access-token")
                    .put("refreshToken", "test-refresh-token")
                    .put("refreshedAtMs", System.currentTimeMillis())
            ),
        )
        return records to Authentication(appContextOrNull = null, records = records)
    }

    private fun makeLoopbackClient(
        port: Int,
        requestedHosts: CopyOnWriteArrayList<String>,
        onAfterResponse: ((host: String, code: Int) -> Unit)? = null,
    ): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                val original = chain.request()
                requestedHosts.add(original.url.host)
                val rewritten =
                    original.url.newBuilder().scheme("http").host("127.0.0.1").port(port).build()
                val response =
                    chain.proceed(
                        original
                            .newBuilder()
                            .url(rewritten)
                            .header("X-Test-Original-Host", original.url.host)
                            .build()
                    )
                onAfterResponse?.invoke(original.url.host, response.code)
                response
            }
            .build()

    @Test
    fun http421CellMovedBodyRepinsPersistsNotifiesAndRetriesOnce() = runBlocking {
        val requestedHosts = CopyOnWriteArrayList<String>()
        val notifications = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/me") { exchange ->
            val host = exchange.requestHeaders.getFirst("X-Test-Original-Host")
            val (status, body) =
                if (host == "eu.api.mambovipi.app") {
                    200 to JSONObject().put("id", "user_421_test").put("ok", true).toString()
                } else {
                    421 to
                        JSONObject()
                            .put("error", "cell_moved")
                            .put("home_public_url", "https://eu.api.mambovipi.app")
                            .toString()
                }
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val removeListener = CellRoutingStore.addChangeListener { notifications.add(it) }
        try {
            val (records, auth) = makeAuthenticatedContext()
            val client =
                ServiceClient(
                    authentication = auth,
                    userID = "user_421_test",
                    endpoint = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
                    http = makeLoopbackClient(server.address.port, requestedHosts),
                )

            val response = client.request("GET", "/v1/me")

            assertTrue(response.getBoolean("ok"))
            assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))
            assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.getActivePinnedUrl())
            assertEquals(listOf("https://eu.api.mambovipi.app"), notifications.toList())
            assertEquals(
                listOf("api.mambovipi.app", "eu.api.mambovipi.app"),
                requestedHosts.toList(),
            )
        } finally {
            removeListener()
            server.stop(0)
        }
    }

    @Test
    fun http421HeaderOnlyRepinsNormalizedOriginAndRetriesOnce() = runBlocking {
        val requestedHosts = CopyOnWriteArrayList<String>()
        val notifications = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/me") { exchange ->
            val host = exchange.requestHeaders.getFirst("X-Test-Original-Host")
            if (host == "ap.api.mambovipi.app") {
                val bytes = JSONObject().put("relocated", true).toString().toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            } else {
                exchange.responseHeaders.add(
                    CellRoutingStore.HEADER_HOME_CELL_URL,
                    "HTTPS://AP.API.MAMBOVIPI.APP:443/",
                )
                exchange.sendResponseHeaders(421, -1)
                exchange.close()
            }
        }
        server.start()
        val removeListener = CellRoutingStore.addChangeListener { notifications.add(it) }
        try {
            val (records, auth) = makeAuthenticatedContext()
            val client =
                ServiceClient(
                    authentication = auth,
                    userID = "user_421_test",
                    endpoint = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
                    http = makeLoopbackClient(server.address.port, requestedHosts),
                )

            val response = client.request("GET", "/v1/me")

            assertTrue(response.getBoolean("relocated"))
            assertEquals("https://ap.api.mambovipi.app", CellRoutingStore.load(records))
            assertEquals(listOf("https://ap.api.mambovipi.app"), notifications.toList())
            assertEquals(
                listOf("api.mambovipi.app", "ap.api.mambovipi.app"),
                requestedHosts.toList(),
            )
        } finally {
            removeListener()
            server.stop(0)
        }
    }

    @Test
    fun http421UntrustedUrlIsRejectedNeverPinsAndNeverRetries() = runBlocking {
        val requestedHosts = CopyOnWriteArrayList<String>()
        val notifications = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/me") { exchange ->
            val mode = exchange.requestHeaders.getFirst("X-Case")
            if (mode == "header-evil-body-valid") {
                exchange.responseHeaders.add(
                    CellRoutingStore.HEADER_HOME_CELL_URL,
                    "https://evil.example.com",
                )
                val bytes =
                    JSONObject()
                        .put("error", "cell_moved")
                        .put("home_public_url", "https://eu.api.mambovipi.app")
                        .toString()
                        .toByteArray()
                exchange.sendResponseHeaders(421, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            } else {
                val bytes =
                    JSONObject()
                        .put("error", "cell_moved")
                        .put("home_public_url", "https://evil.example.com")
                        .toString()
                        .toByteArray()
                exchange.sendResponseHeaders(421, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
        }
        server.start()
        val removeListener = CellRoutingStore.addChangeListener { notifications.add(it) }
        try {
            val (records, auth) = makeAuthenticatedContext()
            val bodyClient =
                ServiceClient(
                    authentication = auth,
                    userID = "user_421_test",
                    endpoint = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
                    http = makeLoopbackClient(server.address.port, requestedHosts),
                )

            try {
                bodyClient.request("GET", "/v1/me")
                fail("Expected ServiceFailure(421)")
            } catch (failure: ServiceFailure) {
                assertEquals(421, failure.status)
                assertEquals("cell_moved", failure.code)
                assertNull(failure.homePublicUrl)
            }
            assertNull(CellRoutingStore.load(records))
            assertNull(CellRoutingStore.getActivePinnedUrl())
            assertTrue(notifications.isEmpty())
            assertEquals(1, requestedHosts.size)

            requestedHosts.clear()
            val headerEvilClient =
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        val original = chain.request()
                        requestedHosts.add(original.url.host)
                        val rewritten =
                            original.url
                                .newBuilder()
                                .scheme("http")
                                .host("127.0.0.1")
                                .port(server.address.port)
                                .build()
                        chain.proceed(
                            original
                                .newBuilder()
                                .url(rewritten)
                                .header("X-Case", "header-evil-body-valid")
                                .build()
                        )
                    }
                    .build()
            val client2 =
                ServiceClient(
                    authentication = auth,
                    userID = "user_421_test",
                    endpoint = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
                    http = headerEvilClient,
                )
            try {
                client2.request("GET", "/v1/me")
                fail("Expected ServiceFailure(421) for evil header")
            } catch (failure: ServiceFailure) {
                assertEquals(421, failure.status)
            }
            assertNull(CellRoutingStore.load(records))
            assertNull(CellRoutingStore.getActivePinnedUrl())
            assertTrue(notifications.isEmpty())
            assertEquals(1, requestedHosts.size)
        } finally {
            removeListener()
            server.stop(0)
        }
    }

    @Test
    fun repeatedHttp421StopsAfterSingleRetry() = runBlocking {
        val requestedHosts = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/me") { exchange ->
            val host = exchange.requestHeaders.getFirst("X-Test-Original-Host")
            val nextUrl =
                if (host == "eu.api.mambovipi.app") "https://ap.api.mambovipi.app"
                else "https://eu.api.mambovipi.app"
            val bytes =
                JSONObject()
                    .put("error", "cell_moved")
                    .put("home_public_url", nextUrl)
                    .toString()
                    .toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(421, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val (records, auth) = makeAuthenticatedContext()
            val client =
                ServiceClient(
                    authentication = auth,
                    userID = "user_421_test",
                    endpoint = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
                    http = makeLoopbackClient(server.address.port, requestedHosts),
                )

            try {
                client.request("GET", "/v1/me")
                fail("Expected ServiceFailure(421) after 1 retry")
            } catch (failure: ServiceFailure) {
                assertEquals(421, failure.status)
                assertEquals("cell_moved", failure.code)
                assertEquals("https://ap.api.mambovipi.app", failure.homePublicUrl)
            }
            assertEquals(
                listOf("api.mambovipi.app", "eu.api.mambovipi.app"),
                requestedHosts.toList(),
            )
            // Second 421 must NOT trigger a second relocation write.
            assertEquals("https://eu.api.mambovipi.app", CellRoutingStore.load(records))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun http421DoesNotCommitOrRetryWhenSessionChangesMidFlight() = runBlocking {
        val requestedHosts = CopyOnWriteArrayList<String>()
        val notifications = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/me") { exchange ->
            val bytes =
                JSONObject()
                    .put("error", "cell_moved")
                    .put("home_public_url", "https://eu.api.mambovipi.app")
                    .toString()
                    .toByteArray()
            exchange.sendResponseHeaders(421, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val removeListener = CellRoutingStore.addChangeListener { notifications.add(it) }
        try {
            val (records, auth) = makeAuthenticatedContext()
            val client =
                ServiceClient(
                    authentication = auth,
                    userID = "user_421_test",
                    endpoint = CellRoutingStore.ACTIVE_BOOTSTRAP_BASE_URL,
                    http =
                        makeLoopbackClient(server.address.port, requestedHosts) { _, _ ->
                            auth.signOutLocally()
                        },
                )
            try {
                client.request("GET", "/v1/me")
                fail("Expected ServiceFailure(421)")
            } catch (failure: ServiceFailure) {
                assertEquals(421, failure.status)
            }
            assertNull(CellRoutingStore.load(records))
            assertNull(CellRoutingStore.getActivePinnedUrl())
            assertTrue(notifications.isEmpty())
            assertEquals(1, requestedHosts.size)
        } finally {
            removeListener()
            server.stop(0)
        }
    }

    @Test
    fun foregroundEventsRefreshesCellOn421AndThrottlesPinned401404() {
        assertTrue(
            ForegroundInboxEvents.shouldRefreshHomeCell(421, openedForMs = 0L, wasPinned = false)
        )
        assertTrue(
            ForegroundInboxEvents.shouldRefreshHomeCell(421, openedForMs = 0L, wasPinned = true)
        )
        assertFalse(
            ForegroundInboxEvents.shouldRefreshHomeCell(421, openedForMs = 500L, wasPinned = true)
        )
        assertTrue(
            ForegroundInboxEvents.shouldRefreshHomeCell(401, openedForMs = 0L, wasPinned = true)
        )
        assertTrue(
            ForegroundInboxEvents.shouldRefreshHomeCell(404, openedForMs = 0L, wasPinned = true)
        )
        assertFalse(
            ForegroundInboxEvents.shouldRefreshHomeCell(401, openedForMs = 0L, wasPinned = false)
        )
        assertFalse(
            ForegroundInboxEvents.shouldRefreshHomeCell(404, openedForMs = 0L, wasPinned = false)
        )

        val nowMs = AtomicLong(100_000L)
        val refreshCount = AtomicInteger(0)
        val hosts = CopyOnWriteArrayList<String>()
        val switchedToEu = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val device = DeviceCredential(UUID.randomUUID(), "dev-secret")
        val fakeSockets =
            object : WebSocket.Factory {
                override fun newWebSocket(
                    request: Request,
                    listener: WebSocketListener,
                ): WebSocket {
                    hosts.add(request.url.host)
                    val ws =
                        object : WebSocket {
                            override fun request() = request

                            override fun queueSize() = 0L

                            override fun send(text: String) = false

                            override fun send(bytes: okio.ByteString) = false

                            override fun close(code: Int, reason: String?) = true

                            override fun cancel() = Unit
                        }
                    if (request.url.host == "eu.api.mambovipi.app") {
                        switchedToEu.countDown()
                    } else {
                        val response =
                            Response.Builder()
                                .request(request)
                                .protocol(okhttp3.Protocol.HTTP_1_1)
                                .code(421)
                                .message("Misdirected Request")
                                .build()
                        listener.onFailure(ws, java.io.IOException("cell moved"), response)
                    }
                    return ws
                }
            }
        val events =
            ForegroundInboxEvents(
                scope = scope,
                accessToken = { "tok" },
                device = { device },
                synchronize = {},
                sockets = fakeSockets,
                retryPause = { kotlinx.coroutines.awaitCancellation() },
                assertMainThread = {},
                clockMs = { nowMs.get() },
                onRefreshHomeCell = {
                    refreshCount.incrementAndGet()
                    CellRoutingStore.setActivePinnedUrl("https://eu.api.mambovipi.app")
                },
            )
        try {
            events.start()
            assertTrue(
                "Expected WS to reconnect to eu cell",
                switchedToEu.await(5, TimeUnit.SECONDS),
            )
            assertEquals(1, refreshCount.get())
            assertEquals("eu.api.mambovipi.app", hosts.last())
        } finally {
            events.stop()
            scope.cancel()
        }
    }

    @Test
    fun foregroundEventsThrottlesRepeated401WhenPinned() {
        val nowMs = AtomicLong(100_000L)
        val refreshCount = AtomicInteger(0)
        val threeAttempts = CountDownLatch(3)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val device = DeviceCredential(UUID.randomUUID(), "dev-secret")
        CellRoutingStore.setActivePinnedUrl("https://ash.api.mambovipi.app")
        val fakeSockets =
            object : WebSocket.Factory {
                override fun newWebSocket(
                    request: Request,
                    listener: WebSocketListener,
                ): WebSocket {
                    val ws =
                        object : WebSocket {
                            override fun request() = request

                            override fun queueSize() = 0L

                            override fun send(text: String) = false

                            override fun send(bytes: okio.ByteString) = false

                            override fun close(code: Int, reason: String?) = true

                            override fun cancel() = Unit
                        }
                    val response =
                        Response.Builder()
                            .request(request)
                            .protocol(okhttp3.Protocol.HTTP_1_1)
                            .code(401)
                            .message("Unauthorized")
                            .build()
                    listener.onFailure(ws, java.io.IOException("401"), response)
                    threeAttempts.countDown()
                    return ws
                }
            }
        val events =
            ForegroundInboxEvents(
                scope = scope,
                accessToken = { "tok" },
                device = { device },
                synchronize = {},
                sockets = fakeSockets,
                retryPause = { nowMs.addAndGet(5_000L) },
                assertMainThread = {},
                clockMs = { nowMs.get() },
                onRefreshHomeCell = { refreshCount.incrementAndGet() },
            )
        try {
            events.start()
            assertTrue(threeAttempts.await(5, TimeUnit.SECONDS))
            assertEquals(1, refreshCount.get())
        } finally {
            events.stop()
            scope.cancel()
        }
    }

    @Test
    fun openWebSocketClose4421RefreshesHomeCellAndReconnectsWithoutDelayOrRevocation() {
        assertEquals(
            ForegroundInboxEvents.CloseAction.RECONNECT,
            ForegroundInboxEvents.classifyCloseCode(4421),
        )
        assertTrue(
            ForegroundInboxEvents.shouldRefreshHomeCell(
                4421,
                openedForMs = 60_000L,
                wasPinned = true,
            )
        )
        assertTrue(
            ForegroundInboxEvents.shouldRefreshHomeCell(
                4421,
                openedForMs = 500L,
                wasPinned = false,
            )
        )
        assertTrue(
            ForegroundInboxEvents.shouldRefreshHomeCell(4421, openedForMs = 0L, wasPinned = true)
        )
        assertTrue(
            ForegroundInboxEvents.shouldRefreshHomeCell(4421, openedForMs = 0L, wasPinned = false)
        )

        val nowMs = AtomicLong(100_000L)
        val refreshCount = AtomicInteger(0)
        val revokedCount = AtomicInteger(0)
        val retryDelays = CopyOnWriteArrayList<Long>()
        val hosts = CopyOnWriteArrayList<String>()
        val switchedToEu = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val device = DeviceCredential(UUID.randomUUID(), "dev-secret")
        CellRoutingStore.setActivePinnedUrl("https://ash.api.mambovipi.app")
        val fakeSockets =
            object : WebSocket.Factory {
                override fun newWebSocket(
                    request: Request,
                    listener: WebSocketListener,
                ): WebSocket {
                    hosts.add(request.url.host)
                    val ws =
                        object : WebSocket {
                            override fun request() = request

                            override fun queueSize() = 0L

                            override fun send(text: String) = false

                            override fun send(bytes: okio.ByteString) = false

                            override fun close(code: Int, reason: String?) = true

                            override fun cancel() = Unit
                        }
                    if (request.url.host == "eu.api.mambovipi.app") {
                        switchedToEu.countDown()
                    } else {
                        val openResponse =
                            Response.Builder()
                                .request(request)
                                .protocol(okhttp3.Protocol.HTTP_1_1)
                                .code(101)
                                .message("Switching Protocols")
                                .build()
                        listener.onOpen(ws, openResponse)
                        nowMs.addAndGet(60_000L)
                        listener.onClosing(ws, 4421, "cell_moved")
                    }
                    return ws
                }
            }
        val events =
            ForegroundInboxEvents(
                scope = scope,
                accessToken = { "tok" },
                device = { device },
                synchronize = {},
                sockets = fakeSockets,
                retryPause = { delayMs ->
                    retryDelays.add(delayMs)
                    kotlinx.coroutines.awaitCancellation()
                },
                onDeviceRevoked = { revokedCount.incrementAndGet() },
                assertMainThread = {},
                clockMs = { nowMs.get() },
                onRefreshHomeCell = {
                    refreshCount.incrementAndGet()
                    CellRoutingStore.setActivePinnedUrl("https://eu.api.mambovipi.app")
                },
            )
        try {
            events.start()
            assertTrue(
                "Expected open WS receiving 4421 to reconnect to eu cell",
                switchedToEu.await(5, TimeUnit.SECONDS),
            )
            assertEquals(1, refreshCount.get())
            assertEquals(0, revokedCount.get())
            assertTrue("Expected immediate reconnect without retryPause", retryDelays.isEmpty())
            assertEquals(
                listOf("ash.api.mambovipi.app", "eu.api.mambovipi.app"),
                hosts.toList(),
            )
        } finally {
            events.stop()
            scope.cancel()
        }
    }

    @Test
    fun immediateClose4421WithZeroOpenDurationRefreshesHomeCell() {
        val nowMs = AtomicLong(200_000L)
        val refreshCount = AtomicInteger(0)
        val hosts = CopyOnWriteArrayList<String>()
        val switchedToEu = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val device = DeviceCredential(UUID.randomUUID(), "dev-secret")
        val fakeSockets =
            object : WebSocket.Factory {
                override fun newWebSocket(
                    request: Request,
                    listener: WebSocketListener,
                ): WebSocket {
                    hosts.add(request.url.host)
                    val ws =
                        object : WebSocket {
                            override fun request() = request

                            override fun queueSize() = 0L

                            override fun send(text: String) = false

                            override fun send(bytes: okio.ByteString) = false

                            override fun close(code: Int, reason: String?) = true

                            override fun cancel() = Unit
                        }
                    if (request.url.host == "eu.api.mambovipi.app") {
                        switchedToEu.countDown()
                    } else {
                        listener.onClosed(ws, 4421, "cell_moved")
                    }
                    return ws
                }
            }
        val events =
            ForegroundInboxEvents(
                scope = scope,
                accessToken = { "tok" },
                device = { device },
                synchronize = {},
                sockets = fakeSockets,
                retryPause = { kotlinx.coroutines.awaitCancellation() },
                assertMainThread = {},
                clockMs = { nowMs.get() },
                onRefreshHomeCell = {
                    refreshCount.incrementAndGet()
                    CellRoutingStore.setActivePinnedUrl("https://eu.api.mambovipi.app")
                },
            )
        try {
            events.start()
            assertTrue(
                "Expected immediate WS 4421 to reconnect to eu cell",
                switchedToEu.await(5, TimeUnit.SECONDS),
            )
            assertEquals(1, refreshCount.get())
            assertEquals("eu.api.mambovipi.app", hosts.last())
        } finally {
            events.stop()
            scope.cancel()
        }
    }

    @Test
    fun normalCloseCodesNeverSpuriouslyRefreshHomeCell() {
        for (code in listOf(1000, 1001, 1006)) {
            assertFalse(
                "code $code (open 60s, pinned) must not refresh",
                ForegroundInboxEvents.shouldRefreshHomeCell(
                    code,
                    openedForMs = 60_000L,
                    wasPinned = true,
                ),
            )
            assertFalse(
                "code $code (open 0s, pinned) must not refresh",
                ForegroundInboxEvents.shouldRefreshHomeCell(
                    code,
                    openedForMs = 0L,
                    wasPinned = true,
                ),
            )
        }

        val nowMs = AtomicLong(300_000L)
        val refreshCount = AtomicInteger(0)
        val closeCodes = listOf(1000, 1001, 1006)
        val attempt = AtomicInteger(0)
        val done = CountDownLatch(1)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val device = DeviceCredential(UUID.randomUUID(), "dev-secret")
        CellRoutingStore.setActivePinnedUrl("https://ash.api.mambovipi.app")
        val fakeSockets =
            object : WebSocket.Factory {
                override fun newWebSocket(
                    request: Request,
                    listener: WebSocketListener,
                ): WebSocket {
                    val ws =
                        object : WebSocket {
                            override fun request() = request

                            override fun queueSize() = 0L

                            override fun send(text: String) = false

                            override fun send(bytes: okio.ByteString) = false

                            override fun close(code: Int, reason: String?) = true

                            override fun cancel() = Unit
                        }
                    val idx = attempt.getAndIncrement()
                    if (idx < closeCodes.size) {
                        val openResponse =
                            Response.Builder()
                                .request(request)
                                .protocol(okhttp3.Protocol.HTTP_1_1)
                                .code(101)
                                .message("Switching Protocols")
                                .build()
                        listener.onOpen(ws, openResponse)
                        nowMs.addAndGet(60_000L)
                        listener.onClosing(ws, closeCodes[idx], "")
                    } else {
                        done.countDown()
                    }
                    return ws
                }
            }
        val events =
            ForegroundInboxEvents(
                scope = scope,
                accessToken = { "tok" },
                device = { device },
                synchronize = {},
                sockets = fakeSockets,
                retryPause = { nowMs.addAndGet(1_000L) },
                assertMainThread = {},
                clockMs = { nowMs.get() },
                onRefreshHomeCell = { refreshCount.incrementAndGet() },
            )
        try {
            events.start()
            assertTrue(done.await(5, TimeUnit.SECONDS))
            assertEquals(0, refreshCount.get())
        } finally {
            events.stop()
            scope.cancel()
        }
    }

    @Test
    fun repeated4421WithFailingOrUnchangedRefreshBacksOffAndThrottles() {
        val nowMs = AtomicLong(400_000L)
        val refreshCount = AtomicInteger(0)
        val attempt = AtomicInteger(0)
        val retryDelays = CopyOnWriteArrayList<Long>()
        val fourPauses = CountDownLatch(4)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val device = DeviceCredential(UUID.randomUUID(), "dev-secret")
        CellRoutingStore.setActivePinnedUrl("https://ash.api.mambovipi.app")
        val fakeSockets =
            object : WebSocket.Factory {
                override fun newWebSocket(
                    request: Request,
                    listener: WebSocketListener,
                ): WebSocket {
                    val ws =
                        object : WebSocket {
                            override fun request() = request

                            override fun queueSize() = 0L

                            override fun send(text: String) = false

                            override fun send(bytes: okio.ByteString) = false

                            override fun close(code: Int, reason: String?) = true

                            override fun cancel() = Unit
                        }
                    val idx = attempt.getAndIncrement()
                    if (idx == 0) {
                        val openResponse =
                            Response.Builder()
                                .request(request)
                                .protocol(okhttp3.Protocol.HTTP_1_1)
                                .code(101)
                                .message("Switching Protocols")
                                .build()
                        listener.onOpen(ws, openResponse)
                        nowMs.addAndGet(60_000L)
                        listener.onClosing(ws, 4421, "cell_moved")
                    } else {
                        listener.onClosed(ws, 4421, "cell_moved")
                    }
                    return ws
                }
            }
        val events =
            ForegroundInboxEvents(
                scope = scope,
                accessToken = { "tok" },
                device = { device },
                synchronize = {},
                sockets = fakeSockets,
                retryPause = { delayMs ->
                    retryDelays.add(delayMs)
                    nowMs.addAndGet(5_000L)
                    fourPauses.countDown()
                    if (retryDelays.size >= 4) kotlinx.coroutines.awaitCancellation()
                },
                assertMainThread = {},
                randomLong = { _, until -> until - 1L },
                clockMs = { nowMs.get() },
                onRefreshHomeCell = {
                    val call = refreshCount.incrementAndGet()
                    if (call == 1) throw java.io.IOException("cell lookup failed")
                },
            )
        try {
            events.start()
            assertTrue(fourPauses.await(5, TimeUnit.SECONDS))
            // Only 1 refresh attempt within 30s throttle window (45s+ elapsed after 4th pause,
            // only 15s elapsed between attempts 1..4).
            assertEquals(1, refreshCount.get())
            // Attempt 0 was open 60s -> healthy spread max (15s); attempts 1..3 were immediate
            // 4421s -> exponential backoff max (2s, 4s, 8s).
            assertEquals(listOf(15_000L, 2_000L, 4_000L, 8_000L), retryDelays.toList())
        } finally {
            events.stop()
            scope.cancel()
        }
    }
}
