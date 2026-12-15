package co.fallsoft.vipi.auth

import androidx.work.ListenableWorker
import co.fallsoft.vipi.chat.postDeviceWithV1Fallback
import co.fallsoft.vipi.chat.publishKeysWithV1Fallback
import co.fallsoft.vipi.chat.shouldPublishLastResortKem
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.transport.GroupInboxProtocol
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Unit tests verifying v1.1.0 audit fixes across protocol header negotiation (`P0-1`), HTTP `422`
 * pre-v2 rolling-deploy fallbacks (`P0-2`), `SessionKeepAliveWorker` retry-storm prevention
 * (`P1-6`), and bundled WebRTC / Pronunciation legal notices (`P1-4`).
 */
class V110AuditProtocolAuthAndNoticesUnitTest {

    private class MemoryKeyProvider : PrivateRecordKeyProvider {
        private val keys = mutableMapOf<String, SecretKey>()

        override fun getKey(alias: String): SecretKey? = keys[alias]

        override fun generateKey(alias: String): SecretKey =
            KeyGenerator.getInstance("AES")
                .apply { init(256) }
                .generateKey()
                .also { keys[alias] = it }
    }

    private class DirectFileStorage : PrivateRecordStorage {
        override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

        override fun writeAtomic(baseFile: File, bytes: ByteArray, syncDirectory: () -> Unit) {
            baseFile.parentFile?.mkdirs()
            baseFile.writeBytes(bytes)
            syncDirectory()
        }

        override fun syncDirectory(directory: File) = Unit
    }

    @Test
    fun getMeSendsGroupProtocolV2HeaderOverLiveHttpLoopback() = runBlocking {
        assertTrue(GroupInboxProtocol.advertisesV2("/v1/me"))
        assertTrue(GroupInboxProtocol.advertisesV2("/v1/me/username"))

        val capturedHeaders = CopyOnWriteArrayList<Pair<String, Map<String, String>>>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val headers =
                ex.requestHeaders.entries.associate {
                    it.key.lowercase() to it.value.firstOrNull().orEmpty()
                }
            capturedHeaders += ex.requestURI.rawPath to headers
            val negotiated = if (headers["x-vipi-group-protocol"] == "2") 2 else 1
            val resp =
                JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("username", "alice_v11")
                    .put("display_name", "Alice")
                    .put("group_protocol_version", negotiated)
                    .toString()
                    .toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(200, resp.size.toLong())
            ex.responseBody.use { it.write(resp) }
            ex.close()
        }
        server.start()
        val dir = Files.createTempDirectory("vipi-me-hdr-").toFile()
        try {
            val records = PrivateRecords(dir, MemoryKeyProvider(), DirectFileStorage())
            val enc = Base64.getUrlEncoder().withoutPadding()
            val exp = (System.currentTimeMillis() / 1000L) + 3600L
            val jwt =
                "${enc.encodeToString("""{"alg":"RS256"}""".toByteArray())}." +
                    "${enc.encodeToString("""{"sub":"user_v11","exp":$exp}""".toByteArray())}.sig"
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_v11")
                        .put("accessToken", jwt)
                        .put("refreshToken", "rt_v11")
                ),
            )
            val auth = Authentication(appContextOrNull = null, records = records)
            val client =
                ServiceClient(
                    auth,
                    "user_v11",
                    endpoint = "http://127.0.0.1:${server.address.port}",
                )
            val me = client.request("GET", "/v1/me")
            assertEquals(2, me.getInt("group_protocol_version"))
            val (path, hdrs) = capturedHeaders.single()
            assertEquals("/v1/me", path)
            assertEquals("2", hdrs["x-vipi-group-protocol"])
        } finally {
            server.stop(0)
            dir.deleteRecursively()
        }
    }

    @Test
    fun postDevices422RetriesOnceWithoutGroupProtocolVersionAndNeverLoops() = runBlocking {
        val baseBody =
            JSONObject()
                .put("device_id", UUID.randomUUID().toString())
                .put("secret", "secret-token")

        // 1. Upgraded v2 server accepts on first attempt
        val v2Calls = mutableListOf<JSONObject>()
        val v2Outcome =
            postDeviceWithV1Fallback(baseBody) { payload ->
                v2Calls += JSONObject(payload.toString())
                JSONObject().put("id", payload.getString("device_id")).put("active", true)
            }
        assertEquals(1, v2Calls.size)
        assertEquals(2, v2Calls.single().getInt("group_protocol_version"))
        assertFalse(v2Outcome.fellBackToV1)

        // 2. Pre-v2 extra="forbid" server rejects group_protocol_version with 422 -> strips &
        // retries ONCE
        val legacyCalls = mutableListOf<JSONObject>()
        val legacyOutcome =
            postDeviceWithV1Fallback(JSONObject(baseBody.toString()).put("replace_active", true)) {
                payload ->
                legacyCalls += JSONObject(payload.toString())
                if (payload.has("group_protocol_version")) {
                    throw ServiceFailure(422, "service_unavailable")
                }
                JSONObject().put("id", payload.getString("device_id")).put("active", true)
            }
        assertEquals(2, legacyCalls.size)
        assertTrue(legacyCalls[0].has("group_protocol_version"))
        assertFalse(legacyCalls[1].has("group_protocol_version"))
        assertTrue(legacyCalls[1].getBoolean("replace_active"))
        assertTrue(legacyOutcome.fellBackToV1)

        // 3. Persistent 422 (e.g. invalid secret) stops after 2 calls and NEVER loops infinitely!
        var persistentAttempts = 0
        try {
            postDeviceWithV1Fallback(baseBody) {
                persistentAttempts++
                throw ServiceFailure(422, "invalid_device")
            }
            fail("Expected ServiceFailure on persistent 422")
        } catch (err: ServiceFailure) {
            assertEquals(422, err.status)
        }
        assertEquals(2, persistentAttempts)

        // 4. Non-422 errors (409/500) do NOT retry
        var conflictAttempts = 0
        try {
            postDeviceWithV1Fallback(baseBody) {
                conflictAttempts++
                throw ServiceFailure(409, "device_replacement_confirmation_required")
            }
            fail("Expected 409 ServiceFailure")
        } catch (err: ServiceFailure) {
            assertEquals(409, err.status)
        }
        assertEquals(1, conflictAttempts)
    }

    @Test
    fun putKeys422RetriesOnceWithoutLastResortKemAndHandlesAbsentInventoryField() = runBlocking {
        // 1. Inventory absent has_last_resort_kem -> pre-v2 server, do not force empty upload loop
        assertEquals(
            false to false,
            shouldPublishLastResortKem(JSONObject().put("remaining", 50), true),
        )
        assertEquals(
            true to true,
            shouldPublishLastResortKem(
                JSONObject().put("remaining", 50).put("has_last_resort_kem", false),
                false,
            ),
        )
        assertEquals(
            false to false,
            shouldPublishLastResortKem(
                JSONObject().put("remaining", 50).put("has_last_resort_kem", true),
                false,
            ),
        )
        assertEquals(
            true to false,
            shouldPublishLastResortKem(
                JSONObject().put("remaining", 50).put("has_last_resort_kem", true),
                true,
            ),
        )

        val publication =
            JSONObject()
                .put("revision", 3)
                .put("one_time", JSONArray().put(JSONObject().put("id", 1)))
                .put("last_resort_kem", JSONObject().put("key_id", 1_000_000_001))

        // 2. Pre-v2 extra="forbid" server rejects last_resort_kem with 422 -> strips & retries ONCE
        val calls = mutableListOf<JSONObject>()
        val result =
            publishKeysWithV1Fallback(publication) { payload ->
                calls += JSONObject(payload.toString())
                if (payload.has("last_resort_kem")) {
                    throw ServiceFailure(422, "service_unavailable")
                }
                JSONObject().put("revision", payload.getInt("revision"))
            }
        assertEquals(3, result.getInt("revision"))
        assertEquals(2, calls.size)
        assertTrue(calls[0].has("last_resort_kem"))
        assertFalse(calls[1].has("last_resort_kem"))
        assertEquals(3, calls[1].getInt("revision"))

        // 3. Persistent 422 fails after 2 calls and NEVER loops infinitely!
        var attempts = 0
        try {
            publishKeysWithV1Fallback(publication) {
                attempts++
                throw ServiceFailure(422, "invalid_keys")
            }
            fail("Expected persistent 422 failure")
        } catch (err: ServiceFailure) {
            assertEquals(422, err.status)
        }
        assertEquals(2, attempts)

        // 4. Non-422 failure (401) throws immediately without retry
        var authAttempts = 0
        try {
            publishKeysWithV1Fallback(publication) {
                authAttempts++
                throw ServiceFailure(401, "device_revoked")
            }
            fail("Expected 401 failure")
        } catch (err: ServiceFailure) {
            assertEquals(401, err.status)
        }
        assertEquals(1, authAttempts)
    }

    @Test
    fun sessionKeepAliveWorkerStopsImmediatelyOnSignInRequiredAndRetriesTransientIo() =
        runBlocking {
            // 1. Terminal SignInRequired -> immediate non-retry Result.failure() at attempt 0!
            val signInResult =
                SessionKeepAliveWorker.executeKeepAlive(
                    runAttemptCount = 0,
                    loadDeletionPending = { false },
                    activeUserId = { "user_revoked" },
                    refreshSession = { throw Authentication.SignInRequired() },
                )
            assertEquals(ListenableWorker.Result.failure(), signInResult)

            // 2. Transient IOException -> Result.retry() up to attempt 4, then Result.failure() at
            // 5!
            for (attempt in 0 until SessionKeepAliveWorker.MAX_RETRY_ATTEMPTS) {
                val retryResult =
                    SessionKeepAliveWorker.executeKeepAlive(
                        runAttemptCount = attempt,
                        loadDeletionPending = { false },
                        activeUserId = { "user_offline" },
                        refreshSession = { throw IOException("temporary network drop") },
                    )
                assertEquals(
                    "Attempt $attempt must retry",
                    ListenableWorker.Result.retry(),
                    retryResult,
                )
            }
            val exhaustedResult =
                SessionKeepAliveWorker.executeKeepAlive(
                    runAttemptCount = SessionKeepAliveWorker.MAX_RETRY_ATTEMPTS,
                    loadDeletionPending = { false },
                    activeUserId = { "user_offline" },
                    refreshSession = { throw IOException("still offline") },
                )
            assertEquals(ListenableWorker.Result.failure(), exhaustedResult)

            // 3. Pending deletion or signed-out -> clean Result.success() without calling refresh
            var refreshCalled = false
            assertEquals(
                ListenableWorker.Result.success(),
                SessionKeepAliveWorker.executeKeepAlive(
                    runAttemptCount = 0,
                    loadDeletionPending = { true },
                    activeUserId = { "user_deleting" },
                    refreshSession = {
                        refreshCalled = true
                        true
                    },
                ),
            )
            assertEquals(
                ListenableWorker.Result.success(),
                SessionKeepAliveWorker.executeKeepAlive(
                    runAttemptCount = 0,
                    loadDeletionPending = { false },
                    activeUserId = { null },
                    refreshSession = {
                        refreshCalled = true
                        true
                    },
                ),
            )
            assertFalse(refreshCalled)

            // 4. Unreadable deletion store -> retry; CancellationException -> rethrows; success ->
            // success
            assertEquals(
                ListenableWorker.Result.retry(),
                SessionKeepAliveWorker.executeKeepAlive(
                    runAttemptCount = 0,
                    loadDeletionPending = { throw IllegalStateException("keystore busy") },
                    activeUserId = { "user_ok" },
                    refreshSession = { true },
                ),
            )
            try {
                SessionKeepAliveWorker.executeKeepAlive(
                    runAttemptCount = 0,
                    loadDeletionPending = { false },
                    activeUserId = { "user_ok" },
                    refreshSession = { throw CancellationException("cancelled") },
                )
                fail("Expected CancellationException to propagate")
            } catch (_: CancellationException) {}

            assertEquals(
                ListenableWorker.Result.success(),
                SessionKeepAliveWorker.executeKeepAlive(
                    runAttemptCount = 0,
                    loadDeletionPending = { false },
                    activeUserId = { "user_ok" },
                    refreshSession = { true },
                ),
            )
        }

    @Test
    fun bundledLegalNoticesIncludeStreamWebRtcAndHumanPronunciationCorpora() {
        val assetCandidates =
            listOf(
                File("src/main/assets"),
                File("app/src/main/assets"),
                File("android/app/src/main/assets"),
            )
        val assetsRoot = assetCandidates.firstOrNull { it.isDirectory }
        assertNotNull("Could not locate android/app/src/main/assets", assetsRoot)

        // 1. Third-party inventory includes io.getstream:stream-webrtc-android:1.3.10
        val thirdParty =
            JSONObject(File(assetsRoot!!, "legal/third-party/index.json").readText(Charsets.UTF_8))
                .getJSONArray("packages")
        var foundWebRtc = false
        for (i in 0 until thirdParty.length()) {
            if (
                thirdParty.getJSONObject(i).getString("coordinate") ==
                    "io.getstream:stream-webrtc-android:1.3.10"
            ) {
                foundWebRtc = true
            }
        }
        assertTrue("third-party/index.json must contain stream-webrtc-android:1.3.10", foundWebRtc)

        // 2. Upstream index pins both Stream Apache-2.0 & Google WebRTC BSD-3-Clause with valid
        // hashes
        val upstream =
            JSONObject(File(assetsRoot, "legal/upstream/index.json").readText(Charsets.UTF_8))
                .getJSONArray("licenses")
        val coords = HashSet<String>()
        for (i in 0 until upstream.length()) {
            val row = upstream.getJSONObject(i)
            coords += row.getString("coordinate")
            val file = File(assetsRoot, row.getString("asset"))
            assertTrue("Missing upstream license file ${row.getString("asset")}", file.isFile)
            val bytes = file.readBytes()
            assertEquals(row.getInt("bytes"), bytes.size)
            val sha =
                MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                    "%02x".format(it)
                }
            assertEquals(row.getString("sha256"), sha)
        }
        assertTrue("io.getstream:stream-webrtc-android:1.3.10:Apache-2.0" in coords)
        assertTrue("webrtc:google-webrtc:BSD-3-Clause" in coords)

        // 3. Pronunciation audio notice surfaces all open-licensed human audio corpora
        val noticeText =
            NativePronunciationStore.formatAudioAttributionNotice(emptyList()).joinToString("\n")
        for (required in
            listOf(
                "CC0-1.0",
                "CC-BY-4.0",
                "CC-BY-SA-4.0",
                "Lingua Libre",
                "Wikimedia Commons",
                "Wiktionary",
                "Shtooka",
                "Tatoeba",
                "Google FLEURS",
                "Mozilla Common Voice",
            )) {
            assertTrue("Audio notices must mention $required", noticeText.contains(required))
        }
    }
}
