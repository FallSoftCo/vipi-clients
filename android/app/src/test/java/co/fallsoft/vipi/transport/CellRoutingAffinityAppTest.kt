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
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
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
            val expected =
                if (obj.isNull("expected")) null else obj.getString("expected")
            val actual = CellRoutingStore.parseHomePublicUrlFromCellJson(json)
            assertEquals("cell_response_vector '$id' failed", expected, actual)
        }
    }

    @Test
    fun storePersistsRevalidatesRejectsTamperingAndClears() {
        val records = makePrivateRecords()
        assertNull(CellRoutingStore.load(records))
        assertEquals(
            CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL,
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
            CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL,
            CellRoutingStore.effectiveApiBaseUrl(),
        )

        // Restore valid pin then verify clear wipes both disk and memory
        assertNotNull(CellRoutingStore.save(records, "https://ash.api.mambovipi.app"))
        CellRoutingStore.clear(records)
        assertNull(CellRoutingStore.load(records))
        assertNull(CellRoutingStore.getActivePinnedUrl())
        assertEquals(
            CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL,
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
                responseUrl = "https://evil.ash.api.mambovipi.app/v1/sender-certificate".toHttpUrl(),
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
                responseUrl = "https://api.mambovipi.app.evil.com/v1/sender-certificate".toHttpUrl(),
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
            val baseUrl = "https://api.mambovipi.app"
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
            // Intercept api.mambovipi.app -> local loopback HTTP server without disabling validation
            val interceptorClient =
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        val original = chain.request()
                        val rewritten =
                            original
                                .url
                                .newBuilder()
                                .scheme("http")
                                .host("127.0.0.1")
                                .port(loopbackPort)
                                .build()
                        chain.proceed(original.newBuilder().url(rewritten).build())
                    }
                    .build()
            val client = ServiceClient(auth, "user_cell_test", endpoint = baseUrl, http = interceptorClient)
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
}
