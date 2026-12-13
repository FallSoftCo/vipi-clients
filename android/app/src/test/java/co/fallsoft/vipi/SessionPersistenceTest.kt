package co.fallsoft.vipi

import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.parseWorkOsExchangeResponse
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SessionPersistenceTest {
    private class InMemoryKeyProvider : PrivateRecordKeyProvider {
        val keys = mutableMapOf<String, SecretKey>()
        var generateCalls = 0

        override fun getKey(alias: String): SecretKey? = keys[alias]

        override fun generateKey(alias: String): SecretKey {
            generateCalls++
            return KeyGenerator.getInstance("AES")
                .apply { init(256) }
                .generateKey()
                .also { keys[alias] = it }
        }
    }

    private class JvmAtomicRecordStorage : PrivateRecordStorage {
        override fun readAtomic(baseFile: File): ByteArray {
            val backupFile = File("${baseFile.path}.bak")
            if (backupFile.exists()) {
                baseFile.delete()
                check(backupFile.renameTo(baseFile)) { "Failed to promote backup record" }
            }
            return baseFile.readBytes()
        }

        override fun writeAtomic(baseFile: File, bytes: ByteArray, syncDirectory: () -> Unit) {
            val newFile = File("${baseFile.path}.new")
            val backupFile = File("${baseFile.path}.bak")
            if (baseFile.exists() && !backupFile.exists()) {
                check(baseFile.renameTo(backupFile)) { "Failed to rotate backup record" }
            }
            newFile.writeBytes(bytes)
            baseFile.delete()
            check(newFile.renameTo(baseFile)) { "Failed to commit record" }
            backupFile.delete()
            syncDirectory()
        }

        override fun syncDirectory(directory: File) = Unit
    }

    private fun jwtWithExp(
        expEpochSeconds: Long,
        jti: String = UUID.randomUUID().toString(),
    ): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val payload =
            encoder.encodeToString(
                """{"sub":"user_test_1","exp":$expEpochSeconds,"jti":"$jti"}""".toByteArray()
            )
        return "$header.$payload.sig"
    }

    private fun newRecords(
        dir: File = Files.createTempDirectory("vipi-records-test").toFile(),
        keyProvider: InMemoryKeyProvider = InMemoryKeyProvider(),
    ): PrivateRecords = PrivateRecords(dir, keyProvider, JvmAtomicRecordStorage())

    private fun writeSession(
        records: PrivateRecords,
        subject: String = "user_test_1",
        accessToken: String,
        refreshToken: String,
        refreshedAtMs: Long? = null,
        authority: IdentityAuthority = IdentityAuthority.VIPI_PRODUCTION,
    ) {
        val json =
            authority.tag(
                JSONObject()
                    .put("userID", subject)
                    .put("accessToken", accessToken)
                    .put("refreshToken", refreshToken)
            )
        if (refreshedAtMs != null) json.put("refreshedAtMs", refreshedAtMs)
        records.write("session", json)
    }

    private fun newAuth(
        records: PrivateRecords,
        clockMs: () -> Long = { 1_700_000_000_000L },
        authenticateUrl: String = "https://api.workos.com/user_management/authenticate",
    ): Authentication =
        Authentication(
            appContextOrNull = null,
            records = records,
            ioDispatcher = Dispatchers.IO,
            clockMs = clockMs,
            authenticateUrl = authenticateUrl,
        )

    @Test
    fun concurrentRefreshAcrossTwoAuthenticationInstancesHitsWorkOsOnce() {
        runBlocking {
            val dir = Files.createTempDirectory("vipi-concurrent-auth").toFile()
            try {
                val keys = InMemoryKeyProvider()
                val records1 = newRecords(dir, keys)
                val records2 = newRecords(dir, keys)
                val nowMs = 1_700_000_000_000L
                val expiredJwt = jwtWithExp(nowMs / 1000L - 300L, "expired-1")
                val freshJwt = jwtWithExp(nowMs / 1000L + 300L, "fresh-2")
                writeSession(
                    records1,
                    accessToken = expiredJwt,
                    refreshToken = "rt-single-use-1",
                    refreshedAtMs = nowMs - 600_000L,
                )

                val auth1 = newAuth(records1, clockMs = { nowMs })
                val auth2 = newAuth(records2, clockMs = { nowMs })

                val exchangeCalls = AtomicInteger(0)
                val enteredExchange = CompletableDeferred<Unit>()
                val releaseExchange = CompletableDeferred<Unit>()

                val exchange: suspend (JSONObject) -> JSONObject = { fields ->
                    val count = exchangeCalls.incrementAndGet()
                    assertEquals("rt-single-use-1", fields.getString("refresh_token"))
                    if (count == 1) {
                        enteredExchange.complete(Unit)
                        releaseExchange.await()
                    }
                    JSONObject()
                        .put("user", JSONObject().put("id", "user_test_1"))
                        .put("access_token", freshJwt)
                        .put("refresh_token", "rt-rotated-2")
                }
                auth1.qualificationExchange = exchange
                auth2.qualificationExchange = exchange

                // Both instances trigger proactive/401 refresh concurrently.
                val first =
                    async(Dispatchers.Default) { auth1.accessToken("user_test_1", expiredJwt) }
                enteredExchange.await()
                val second =
                    async(Dispatchers.Default) { auth2.accessToken("user_test_1", expiredJwt) }
                val third = async(Dispatchers.Default) { auth2.accessToken("user_test_1") }
                releaseExchange.complete(Unit)

                val tokens = awaitAll(first, second, third)
                assertEquals(listOf(freshJwt, freshJwt, freshJwt), tokens)
                assertEquals(1, exchangeCalls.get())
                assertEquals("rt-rotated-2", records1.read("session")!!.getString("refreshToken"))
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun callerCancellationMidRefreshStillCommitsRotatedRefreshToken() {
        runBlocking {
            val dir = Files.createTempDirectory("vipi-cancel-auth").toFile()
            try {
                val keys = InMemoryKeyProvider()
                val records = newRecords(dir, keys)
                val nowMs = 1_700_000_000_000L
                val expiredJwt = jwtWithExp(nowMs / 1000L - 120L, "expired-cancel")
                val rotatedJwt = jwtWithExp(nowMs / 1000L + 300L, "rotated-after-cancel")
                writeSession(
                    records,
                    accessToken = expiredJwt,
                    refreshToken = "rt-before-cancel",
                    refreshedAtMs = nowMs - 600_000L,
                )

                val auth1 = newAuth(records, clockMs = { nowMs })
                val auth2 = newAuth(newRecords(dir, keys), clockMs = { nowMs })

                val exchangeStarted = CompletableDeferred<Unit>()
                val allowExchangeFinish = CompletableDeferred<Unit>()
                val exchangeCalls = AtomicInteger(0)

                auth1.qualificationExchange = { fields ->
                    exchangeCalls.incrementAndGet()
                    assertEquals("rt-before-cancel", fields.getString("refresh_token"))
                    exchangeStarted.complete(Unit)
                    allowExchangeFinish.await()
                    JSONObject()
                        .put("user", JSONObject().put("id", "user_test_1"))
                        .put("access_token", rotatedJwt)
                        .put("refresh_token", "rt-persisted-despite-cancel")
                }
                auth2.qualificationExchange = {
                    error("Second wake must not reuse old refresh token")
                }

                var callerCancelled = false
                val fcmJob =
                    launch(Dispatchers.Default) {
                        try {
                            auth1.accessToken("user_test_1", expiredJwt)
                            fail("Expected caller cancellation")
                        } catch (_: CancellationException) {
                            callerCancelled = true
                        }
                    }

                exchangeStarted.await()
                fcmJob.cancel()
                fcmJob.join()
                assertTrue(callerCancelled)

                // Let WorkOS respond after caller already timed out / cancelled.
                allowExchangeFinish.complete(Unit)

                // Subsequent wake waits for the in-flight lock and receives the committed rotated
                // session.
                val nextToken = auth2.accessToken("user_test_1")
                assertEquals(rotatedJwt, nextToken)
                assertEquals(1, exchangeCalls.get())
                val saved = records.read("session")!!
                assertEquals(rotatedJwt, saved.getString("accessToken"))
                assertEquals("rt-persisted-despite-cancel", saved.getString("refreshToken"))
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun workOsErrorMappingNarrowsSignInRequiredToAuthAndGrantErrors() {
        runBlocking {
            // Direct parser assertions
            assertThrows(Authentication.SignInRequired::class.java) {
                parseWorkOsExchangeResponse(401, """{"error":"unauthorized"}""")
            }
            assertThrows(Authentication.SignInRequired::class.java) {
                parseWorkOsExchangeResponse(400, """{"error":"invalid_grant"}""")
            }
            assertThrows(Authentication.SignInRequired::class.java) {
                parseWorkOsExchangeResponse(400, """{"code":"session_expired"}""")
            }
            assertThrows(Authentication.SignInRequired::class.java) {
                parseWorkOsExchangeResponse(400, """{"error":{"code":"invalid_token"}}""")
            }
            for (transient in
                listOf(
                    400 to """{"error":"temporarily_unavailable"}""",
                    400 to "",
                    403 to "<html>Cloudflare challenge</html>",
                    429 to """{"error":"rate_limit_exceeded"}""",
                    502 to "Bad Gateway",
                )) {
                assertThrows(Authentication.ExchangeFailure::class.java) {
                    parseWorkOsExchangeResponse(transient.first, transient.second)
                }
            }

            // End-to-end HTTP check confirming non-grant 400 / 403 preserves session and 400
            // invalid_grant throws SignInRequired
            val dir = Files.createTempDirectory("vipi-workos-http").toFile()
            var responseCode = 403
            var responseBody = "<html>Cloudflare WAF</html>"
            val server =
                HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                    createContext("/user_management/authenticate") { exchange ->
                        val payload = responseBody.toByteArray()
                        exchange.sendResponseHeaders(responseCode, payload.size.toLong())
                        exchange.responseBody.use { it.write(payload) }
                    }
                    start()
                }
            try {
                val records = newRecords(dir)
                writeSession(records, accessToken = "tok-1", refreshToken = "rt-1")
                val auth =
                    newAuth(
                        records,
                        authenticateUrl =
                            "http://127.0.0.1:${server.address.port}/user_management/authenticate",
                    )

                // WAF 403 -> transient ExchangeFailure, never SignInRequired
                assertThrows(Authentication.ExchangeFailure::class.java) {
                    runBlocking { auth.accessToken("user_test_1", "tok-1") }
                }
                assertNotNull(records.read("session"))

                // Non-grant 400 -> transient ExchangeFailure
                responseCode = 400
                responseBody = """{"error":"server_busy"}"""
                assertThrows(Authentication.ExchangeFailure::class.java) {
                    runBlocking { auth.accessToken("user_test_1", "tok-1") }
                }

                // 400 invalid_grant -> SignInRequired
                responseCode = 400
                responseBody = """{"error":"invalid_grant","error_description":"Token expired"}"""
                assertThrows(Authentication.SignInRequired::class.java) {
                    runBlocking { auth.accessToken("user_test_1", "tok-1") }
                }

                // 401 -> SignInRequired
                responseCode = 401
                responseBody = ""
                assertThrows(Authentication.SignInRequired::class.java) {
                    runBlocking { auth.accessToken("user_test_1", "tok-1") }
                }
            } finally {
                server.stop(0)
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun privateRecordsRecoversBackupSessionAndGuardsAgainstKeystoreLoss() {
        val dir = Files.createTempDirectory("vipi-records-bak").toFile()
        try {
            val keys = InMemoryKeyProvider()
            val records = newRecords(dir, keys)
            writeSession(records, accessToken = "access-bak", refreshToken = "refresh-bak")
            assertEquals(1, keys.generateCalls)

            // Simulate crash between AtomicFile.startWrite() rename (base -> .bak) and
            // finishWrite().
            val base = File(dir, "session")
            val backup = File(dir, "session.bak")
            assertTrue(base.renameTo(backup))
            assertFalse(base.exists())
            assertTrue(backup.exists())

            val recovered = records.read("session")
            assertNotNull("Expected session.bak recovery", recovered)
            assertEquals("access-bak", recovered!!.getString("accessToken"))
            assertEquals("refresh-bak", recovered.getString("refreshToken"))

            // Simulate Keystore losing the wrapping key while encrypted records still exist on
            // disk.
            keys.keys.clear()
            assertThrows(IllegalStateException::class.java) { records.read("session") }
            assertThrows(IllegalStateException::class.java) {
                records.write("pending-sign-in", JSONObject().put("state", "s"))
            }
            assertEquals(
                "Keystore loss guard must never overwrite/regenerate key when records exist",
                1,
                keys.generateCalls,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun serviceClientAndCiphertextTransportRefreshOnGeneric401AndSkipRevokedOrRecentAuth() {
        runBlocking {
            val dir = Files.createTempDirectory("vipi-service-401").toFile()
            var nextStatus = 401
            var nextBody = "Unauthorized"
            val seenAuthHeaders = mutableListOf<String?>()
            val server =
                HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                    createContext("/v1/me") { exchange ->
                        seenAuthHeaders.add(exchange.requestHeaders.getFirst("Authorization"))
                        val status = nextStatus
                        val body = nextBody.toByteArray()
                        if (status == 401 && nextBody == "Unauthorized") {
                            // First attempt fails with non-JSON 401; retry succeeds with 200 JSON.
                            nextStatus = 200
                            nextBody = """{"id":"${UUID.randomUUID()}"}"""
                        }
                        exchange.sendResponseHeaders(status, body.size.toLong())
                        exchange.responseBody.use { it.write(body) }
                    }
                    createContext("/v1/media/") { exchange ->
                        seenAuthHeaders.add(exchange.requestHeaders.getFirst("Authorization"))
                        val status = nextStatus
                        val body = nextBody.toByteArray()
                        if (status == 401 && nextBody == "Proxy 401") {
                            nextStatus = 200
                            nextBody =
                                """{"id":"${exchange.requestURI.path.split('/')[3]}","state":"ready","ciphertext_bytes":36,"ciphertext_sha256":"${"a".repeat(64)}","url":""}"""
                        }
                        exchange.sendResponseHeaders(status, body.size.toLong())
                        exchange.responseBody.use { it.write(body) }
                    }
                    start()
                }
            try {
                val records = newRecords(dir)
                writeSession(records, accessToken = "tok-initial", refreshToken = "rt-initial")
                val auth = newAuth(records)
                val refreshCount = AtomicInteger(0)
                auth.qualificationExchange = { fields ->
                    val n = refreshCount.incrementAndGet()
                    assertEquals("refresh_token", fields.getString("grant_type"))
                    JSONObject()
                        .put("user", JSONObject().put("id", "user_test_1"))
                        .put("access_token", "tok-refreshed-$n")
                        .put("refresh_token", "rt-refreshed-$n")
                }

                val client =
                    ServiceClient(auth, "user_test_1", "http://127.0.0.1:${server.address.port}")

                // 1. Non-JSON 401 triggers refresh + retry -> succeeds 200
                val me = client.request("GET", "/v1/me")
                assertTrue(me.has("id"))
                assertEquals(1, refreshCount.get())
                assertEquals(
                    listOf("Bearer tok-initial", "Bearer tok-refreshed-1"),
                    seenAuthHeaders,
                )

                // 2. JSON generic 401 triggers refresh + retry
                seenAuthHeaders.clear()
                nextStatus = 401
                nextBody = """{"error":"token_invalid"}"""
                var secondFailed = false
                try {
                    // Since mock didn't flip to 200 on second call, attempt 1 also gets 401 after
                    // refresh.
                    client.request("GET", "/v1/me")
                } catch (e: ServiceFailure) {
                    secondFailed = e.status == 401
                }
                assertTrue(secondFailed)
                assertEquals(2, refreshCount.get())
                assertEquals(
                    listOf("Bearer tok-refreshed-1", "Bearer tok-refreshed-2"),
                    seenAuthHeaders,
                )

                // 3. Explicit device_revoked 401 does NOT trigger refresh
                seenAuthHeaders.clear()
                nextStatus = 401
                nextBody = """{"error":"device_revoked"}"""
                val revoked =
                    assertThrows(ServiceFailure::class.java) {
                        runBlocking { client.request("GET", "/v1/me") }
                    }
                assertEquals("device_revoked", revoked.code)
                assertEquals(2, refreshCount.get())
                assertEquals(listOf("Bearer tok-refreshed-2"), seenAuthHeaders)

                // 4. Explicit recent_sign_in_required 401 does NOT trigger refresh
                seenAuthHeaders.clear()
                nextStatus = 401
                nextBody = """{"error":"recent_sign_in_required"}"""
                val recent =
                    assertThrows(ServiceFailure::class.java) {
                        runBlocking { client.request("GET", "/v1/me") }
                    }
                assertEquals("recent_sign_in_required", recent.code)
                assertEquals(2, refreshCount.get())
                assertEquals(listOf("Bearer tok-refreshed-2"), seenAuthHeaders)

                // 5. CiphertextTransport refreshes on non-JSON 401
                seenAuthHeaders.clear()
                nextStatus = 401
                nextBody = "Proxy 401"
                val part =
                    MediaPart(
                        blobId = UUID.randomUUID(),
                        role = "original",
                        plaintextBytes = 8,
                        ciphertextBytes = 36,
                        ciphertextSHA256 = "a".repeat(64),
                    )
                val tempUpload = File(dir, "cipher.bin").apply { writeBytes(ByteArray(36)) }
                val device = DeviceCredential(UUID.randomUUID(), "a".repeat(43))
                val uploaded = client.media.upload(part, tempUpload, device)
                assertEquals("ready", uploaded.getString("state"))
                assertEquals(3, refreshCount.get())
                assertEquals(
                    listOf("Bearer tok-refreshed-2", "Bearer tok-refreshed-3"),
                    seenAuthHeaders,
                )
            } finally {
                server.stop(0)
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun refreshSessionIfNeededRefreshesAfterInactivityIntervalAndSkipsWhenFresh() {
        runBlocking {
            val dir = Files.createTempDirectory("vipi-keepalive-test").toFile()
            try {
                val nowMs = AtomicLong(1_700_000_000_000L)
                val records = newRecords(dir)
                val freshJwt = jwtWithExp(nowMs.get() / 1000L + 300L, "fresh")
                writeSession(
                    records,
                    accessToken = freshJwt,
                    refreshToken = "rt-1",
                    refreshedAtMs = nowMs.get(),
                )
                val auth = newAuth(records, clockMs = { nowMs.get() })
                val refreshes = AtomicInteger(0)
                auth.qualificationExchange = { fields ->
                    val n = refreshes.incrementAndGet()
                    assertEquals("rt-$n", fields.getString("refresh_token"))
                    JSONObject()
                        .put("user", JSONObject().put("id", "user_test_1"))
                        .put("access_token", jwtWithExp(nowMs.get() / 1000L + 300L, "jwt-$n"))
                        .put("refresh_token", "rt-${n + 1}")
                }

                // Fresh token & recent timestamp -> no network call
                assertTrue(auth.refreshSessionIfNeeded("user_test_1"))
                assertEquals(0, refreshes.get())

                // Advance clock 12 hours -> proactively refreshes even before user opens app
                nowMs.addAndGet(Authentication.DEFAULT_KEEP_ALIVE_AGE_MS)
                assertTrue(auth.refreshSessionIfNeeded("user_test_1"))
                assertEquals(1, refreshes.get())
                assertEquals("rt-2", records.read("session")!!.getString("refreshToken"))

                // Subsequent immediate check skips redundant refresh
                assertTrue(auth.refreshSessionIfNeeded("user_test_1"))
                assertEquals(1, refreshes.get())

                // Transient 403 propagates IOException for WorkManager Result.retry()
                nowMs.addAndGet(Authentication.DEFAULT_KEEP_ALIVE_AGE_MS)
                auth.qualificationExchange = { throw Authentication.ExchangeFailure(403) }
                assertThrows(Authentication.ExchangeFailure::class.java) {
                    runBlocking { auth.refreshSessionIfNeeded("user_test_1") }
                }
                assertEquals("rt-2", records.read("session")!!.getString("refreshToken"))

                // Permanent SignInRequired returns false cleanly
                auth.qualificationExchange = { throw Authentication.SignInRequired() }
                assertFalse(auth.refreshSessionIfNeeded("user_test_1"))
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun proactiveExpiredJwtRefreshDedupesAndRejectsEmptyRotatedTokens() {
        runBlocking {
            val dir = Files.createTempDirectory("vipi-proactive-jwt").toFile()
            try {
                val nowMs = 1_700_000_000_000L
                val expiringSoonJwt = jwtWithExp(nowMs / 1000L + 30L, "expiring-soon")
                val freshJwt = jwtWithExp(nowMs / 1000L + 300L, "fresh")
                val keys = InMemoryKeyProvider()
                val records = newRecords(dir, keys)
                writeSession(
                    records,
                    accessToken = expiringSoonJwt,
                    refreshToken = "rt-original",
                    refreshedAtMs = nowMs,
                )
                val auth1 = newAuth(records, clockMs = { nowMs })
                val auth2 = newAuth(newRecords(dir, keys), clockMs = { nowMs })

                // Blank or JSONObject.NULL rotated tokens are rejected without overwriting session.
                for (badResponse in
                    listOf(
                        JSONObject()
                            .put("user", JSONObject().put("id", "user_test_1"))
                            .put("access_token", "")
                            .put("refresh_token", "rt-2"),
                        JSONObject()
                            .put("user", JSONObject().put("id", "user_test_1"))
                            .put("access_token", freshJwt)
                            .put("refresh_token", JSONObject.NULL),
                    )) {
                    auth1.qualificationExchange = { badResponse }
                    assertThrows(IllegalArgumentException::class.java) {
                        runBlocking { auth1.accessToken("user_test_1") }
                    }
                    assertEquals("rt-original", records.read("session")!!.getString("refreshToken"))
                }

                // Concurrent proactive refresh (`rejected == null`) hits WorkOS once.
                val calls = AtomicInteger(0)
                val started = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                val exchange: suspend (JSONObject) -> JSONObject = { fields ->
                    if (calls.incrementAndGet() == 1) {
                        started.complete(Unit)
                        release.await()
                    }
                    assertEquals("rt-original", fields.getString("refresh_token"))
                    JSONObject()
                        .put("user", JSONObject().put("id", "user_test_1"))
                        .put("access_token", freshJwt)
                        .put("refresh_token", "rt-fresh")
                }
                auth1.qualificationExchange = exchange
                auth2.qualificationExchange = exchange

                val a = async(Dispatchers.Default) { auth1.accessToken("user_test_1") }
                started.await()
                val b = async(Dispatchers.Default) { auth2.accessToken("user_test_1") }
                release.complete(Unit)

                assertEquals(listOf(freshJwt, freshJwt), awaitAll(a, b))
                assertEquals(1, calls.get())
                assertEquals("rt-fresh", records.read("session")!!.getString("refreshToken"))
            } finally {
                dir.deleteRecursively()
            }
        }
    }
}
