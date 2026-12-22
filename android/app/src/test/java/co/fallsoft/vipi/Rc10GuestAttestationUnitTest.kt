package co.fallsoft.vipi

import co.fallsoft.vipi.auth.GuestAttestation
import co.fallsoft.vipi.auth.GuestProtocol
import co.fallsoft.vipi.auth.GuestSessionApi
import co.fallsoft.vipi.auth.GuestSessionStore
import co.fallsoft.vipi.auth.GuestStartOutcome
import co.fallsoft.vipi.auth.GuestStartRequestKind
import co.fallsoft.vipi.transport.VipiErrorCopy
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * RC10 Google Play Integrity client contract and fallback tests backed by the canonical shared
 * fixture `qa/protocol/attestation-v1.json` and a real loopback `HttpServer`.
 */
class Rc10GuestAttestationUnitTest {
    private val vectors: JSONObject by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/attestation-v1.json"),
                File("../qa/protocol/attestation-v1.json"),
                File("qa/protocol/attestation-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile } ?: error("Missing qa/protocol/attestation-v1.json")
        JSONObject(file.readText(Charsets.UTF_8))
    }

    private fun jsonStringSet(array: JSONArray): Set<String> =
        (0 until array.length()).mapTo(LinkedHashSet()) { array.getString(it) }

    private fun randomBase64UrlNonce(): String {
        val bytes = ByteArray(32) { idx -> (idx * 7 + 13).toByte() }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private suspend fun withLoopbackServer(
        handler: (HttpExchange) -> Pair<Int, String>,
        block: suspend (String) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val (status, body) = handler(exchange)
            exchange.responseHeaders.add("Content-Type", "application/json")
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}")
        } finally {
            server.stop(0)
        }
    }

    private fun syntheticCreateResponse(guestUid: UUID, deviceId: UUID, peerId: UUID): JSONObject =
        JSONObject()
            .put("access_token", "hdr.payload.sig")
            .put("expires_at", "2026-12-22T05:00:00+00:00")
            .put("id", guestUid.toString())
            .put("device_id", deviceId.toString())
            .put("username", "g_0123456789abcdef")
            .put("display_name", "Guest")
            .put("is_guest", true)
            .put("guest_origin", "organic")
            .put("guest_allowed_peer_id", peerId.toString())
            .put("guest_outbound_count", 0)
            .put("guest_outbound_cap", 4)
            .put("guest_expires_at", "2026-12-29T00:00:00+00:00")
            .put(
                "peer",
                JSONObject()
                    .put("id", peerId.toString())
                    .put("username", "rjuniyer")
                    .put("display_name", "Rjun"),
            )

    @Test
    fun canonicalAttestationVectorsMatchKotlinConstants() {
        val endpoint = vectors.getJSONObject("challenge_endpoint")
        assertEquals("POST", endpoint.getString("method"))
        assertEquals(GuestAttestation.PATH_CHALLENGE, endpoint.getString("path"))
        assertEquals(200, endpoint.getInt("status"))
        assertEquals(
            setOf(GuestAttestation.FIELD_DEVICE_ID, GuestAttestation.FIELD_PLATFORM),
            jsonStringSet(endpoint.getJSONArray("request_fields")),
        )
        assertEquals(
            setOf(
                GuestAttestation.FIELD_CHALLENGE_ID,
                GuestAttestation.FIELD_NONCE,
                GuestAttestation.FIELD_EXPIRES_AT,
            ),
            jsonStringSet(endpoint.getJSONArray("response_fields")),
        )

        val sessionFields = jsonStringSet(vectors.getJSONArray("session_attestation_fields"))
        assertTrue(GuestAttestation.FIELD_ATTESTATION_TOKEN in sessionFields)
        assertTrue(GuestAttestation.FIELD_ATTESTATION_PROVIDER in sessionFields)
        assertTrue(GuestAttestation.FIELD_ATTESTATION_CHALLENGE_ID in sessionFields)

        assertTrue(
            GuestAttestation.PROVIDER_PLAY_INTEGRITY in
                jsonStringSet(vectors.getJSONArray("providers"))
        )
        assertEquals("play_integrity", GuestAttestation.PROVIDER_PLAY_INTEGRITY)

        assertTrue(
            GuestAttestation.PLATFORM_ANDROID in jsonStringSet(vectors.getJSONArray("platforms"))
        )
        assertEquals("android", GuestAttestation.PLATFORM_ANDROID)

        val playIntegrity = vectors.getJSONObject("android_play_integrity")
        assertEquals("co.fallsoft.vipi", playIntegrity.getString("package_name"))
        assertEquals(GuestAttestation.PACKAGE_NAME, playIntegrity.getString("package_name"))
        assertEquals("712167704443", playIntegrity.getString("cloud_project_number"))
        assertEquals(
            playIntegrity.getString("cloud_project_number"),
            GuestAttestation.CLOUD_PROJECT_NUMBER.toString(),
        )

        val errors = jsonStringSet(vectors.getJSONArray("error_codes"))
        assertTrue("attestation_failed" in errors)
        assertTrue("attestation_not_configured" in errors)
        for (code in errors) {
            assertTrue("GuestProtocol missing $code", code in GuestProtocol.ERROR_CODES)
            assertNotNull("VipiErrorCopy missing $code", VipiErrorCopy.mappedBackendCodes[code])
        }
    }

    @Test
    fun createSessionBodySerializesWithAndWithoutAttestationFields() = runBlocking {
        val device = GuestSessionStore.generateDeviceCredential()
        val challengeId = UUID.randomUUID().toString()

        // Group invites still produce null body (zero HTTP request).
        assertNull(
            GuestSessionApi.buildCreateSessionBody(
                requestKind = GuestStartRequestKind.GroupInviteRequiresSignIn,
                device = device,
                attestationToken = "tok_unused",
                attestationProvider = GuestAttestation.PROVIDER_PLAY_INTEGRITY,
                attestationChallengeId = challengeId,
            )
        )

        // Without attestation fields, none are serialized.
        val unattested =
            GuestSessionApi.buildCreateSessionBody(GuestStartRequestKind.Organic, device)!!
        assertFalse(unattested.has("attestation_token"))
        assertFalse(unattested.has("attestation_provider"))
        assertFalse(unattested.has("attestation_challenge_id"))

        // Blank token omits provider and challenge_id too (no orphaned metadata).
        val blankToken =
            GuestSessionApi.buildCreateSessionBody(
                requestKind = GuestStartRequestKind.Organic,
                device = device,
                attestationToken = "   ",
                attestationProvider = GuestAttestation.PROVIDER_PLAY_INTEGRITY,
                attestationChallengeId = challengeId,
            )!!
        assertFalse(blankToken.has("attestation_token"))
        assertFalse(blankToken.has("attestation_provider"))
        assertFalse(blankToken.has("attestation_challenge_id"))

        // Backwards-compatible token-only call sends only attestation_token.
        val legacyOnly =
            GuestSessionApi.buildCreateSessionBody(
                requestKind = GuestStartRequestKind.Organic,
                device = device,
                attestationToken = "legacy_tok",
            )!!
        assertEquals("legacy_tok", legacyOnly.getString("attestation_token"))
        assertFalse(legacyOnly.has("attestation_provider"))
        assertFalse(legacyOnly.has("attestation_challenge_id"))

        // Full Play Integrity payload serializes all three fields over real HTTP.
        val capturedBodies = ArrayList<JSONObject>()
        val guestUid = UUID.randomUUID()
        val peerId = UUID.randomUUID()
        val nextResp =
            AtomicReference(201 to syntheticCreateResponse(guestUid, device.id, peerId).toString())
        withLoopbackServer(
            handler = { exchange ->
                val raw = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
                synchronized(capturedBodies) { capturedBodies.add(JSONObject(raw)) }
                nextResp.get()
            }
        ) { endpoint ->
            val api = GuestSessionApi(endpoint)
            val withoutAttest = api.createSession(GuestStartRequestKind.Organic, device)
            assertTrue(withoutAttest is GuestStartOutcome.Started)

            val withAttest =
                api.createSession(
                    requestKind = GuestStartRequestKind.InviteToken("inv_1"),
                    device = device,
                    attestationToken = "play_jws_sample",
                    attestationProvider = GuestAttestation.PROVIDER_PLAY_INTEGRITY,
                    attestationChallengeId = challengeId,
                )
            assertTrue(withAttest is GuestStartOutcome.Started)

            // Server enforce mode returning 403 attestation_failed surfaces mapped failure code.
            nextResp.set(403 to JSONObject().put("error", "attestation_failed").toString())
            val rejected = api.createSession(GuestStartRequestKind.Organic, device)
            assertEquals(GuestStartOutcome.Failed("attestation_failed", 403), rejected)
            assertEquals(
                R.string.guest_error_attestation_failed,
                VipiErrorCopy.mappedBackendCodes["attestation_failed"]?.stringRes,
            )
        }

        assertEquals(3, capturedBodies.size)
        assertFalse(capturedBodies[0].has("attestation_token"))
        assertFalse(capturedBodies[0].has("attestation_provider"))
        assertFalse(capturedBodies[0].has("attestation_challenge_id"))

        assertEquals("inv_1", capturedBodies[1].getString("invite_token"))
        assertEquals("play_jws_sample", capturedBodies[1].getString("attestation_token"))
        assertEquals("play_integrity", capturedBodies[1].getString("attestation_provider"))
        assertEquals(challengeId, capturedBodies[1].getString("attestation_challenge_id"))
    }

    @Test
    fun fetchRequestsChallengePassesNonceAndHandlesTokenProviderFailuresAndCancellation() =
        runBlocking {
            val deviceId = UUID.randomUUID()
            val challengeId = UUID.randomUUID().toString()
            val nonce = randomBase64UrlNonce()
            val capturedMethod = AtomicReference("")
            val capturedPath = AtomicReference("")
            val capturedBody = AtomicReference<JSONObject?>(null)

            withLoopbackServer(
                handler = { exchange ->
                    capturedMethod.set(exchange.requestMethod)
                    capturedPath.set(exchange.requestURI.path)
                    val raw = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
                    capturedBody.set(JSONObject(raw))
                    200 to
                        JSONObject()
                            .put("challenge_id", challengeId)
                            .put("nonce", nonce)
                            .put("expires_at", "2026-12-22T05:02:00+00:00")
                            .toString()
                }
            ) { endpoint ->
                val baseUrl = endpoint.toHttpUrl()
                val seenNonce = AtomicReference<String?>(null)
                val payload =
                    GuestAttestation.fetchWithTokenProvider(
                        deviceId = deviceId,
                        baseUrl = baseUrl,
                        tokenProvider = { received ->
                            seenNonce.set(received)
                            "jws_from_provider"
                        },
                    )
                assertEquals("POST", capturedMethod.get())
                assertEquals("/v1/guest/challenge", capturedPath.get())
                assertEquals(deviceId.toString(), capturedBody.get()!!.getString("device_id"))
                assertEquals("android", capturedBody.get()!!.getString("platform"))
                assertEquals(nonce, seenNonce.get())
                assertNotNull(payload)
                assertEquals("jws_from_provider", payload!!.token)
                assertEquals("play_integrity", payload.provider)
                assertEquals(challengeId, payload.challengeId)

                // Token provider returning null, blank, throwing, or timing out falls back to null.
                assertNull(GuestAttestation.fetchWithTokenProvider(deviceId, baseUrl) { null })
                assertNull(GuestAttestation.fetchWithTokenProvider(deviceId, baseUrl) { "  " })
                assertNull(
                    GuestAttestation.fetchWithTokenProvider(deviceId, baseUrl) {
                        throw IllegalStateException("Play Services unavailable")
                    }
                )
                assertNull(
                    GuestAttestation.fetchWithTokenProvider(
                        deviceId = deviceId,
                        baseUrl = baseUrl,
                        tokenTimeoutMs = 150L,
                        tokenProvider = {
                            delay(2_000L)
                            "too_late"
                        },
                    )
                )

                // Outer coroutine cancellation MUST propagate as CancellationException.
                val entered = CompletableDeferred<Unit>()
                val job = async {
                    GuestAttestation.fetchWithTokenProvider(
                        deviceId = deviceId,
                        baseUrl = baseUrl,
                        tokenTimeoutMs = 5_000L,
                        tokenProvider = {
                            entered.complete(Unit)
                            delay(5_000L)
                            "never"
                        },
                    )
                }
                entered.await()
                job.cancel()
                try {
                    job.await()
                    fail("Expected CancellationException to propagate")
                } catch (_: CancellationException) {}
            }
        }

    @Test
    fun fetchGracefullyReturnsNullOnHttpErrorsMalformedPayloadAndTimeout() = runBlocking {
        val deviceId = UUID.randomUUID()
        val validChallengeId = UUID.randomUUID().toString()
        val validNonce = randomBase64UrlNonce()
        val response = AtomicReference(404 to """{"error":"not_found"}""")
        val delayMs = AtomicReference(0L)
        val tokenCalls = AtomicInteger(0)

        withLoopbackServer(
            handler = {
                val wait = delayMs.get()
                if (wait > 0L) Thread.sleep(wait)
                response.get()
            }
        ) { endpoint ->
            val baseUrl = endpoint.toHttpUrl()
            val cases =
                listOf(
                    404 to """{"error":"not_found"}""",
                    500 to """{"error":"service_unavailable"}""",
                    503 to """{"error":"guest_unavailable"}""",
                    200 to "",
                    200 to "{invalid-json",
                    200 to
                        JSONObject()
                            .put("challenge_id", "not-a-uuid")
                            .put("nonce", validNonce)
                            .put("expires_at", "2026-12-22T05:02:00+00:00")
                            .toString(),
                    200 to
                        JSONObject()
                            .put("challenge_id", validChallengeId)
                            .put("nonce", "short")
                            .put("expires_at", "2026-12-22T05:02:00+00:00")
                            .toString(),
                    200 to
                        JSONObject()
                            .put("challenge_id", validChallengeId)
                            .put("nonce", validNonce)
                            .put("expires_at", "")
                            .toString(),
                )
            for (case in cases) {
                response.set(case)
                val result =
                    GuestAttestation.fetchWithTokenProvider(deviceId, baseUrl) {
                        tokenCalls.incrementAndGet()
                        "should_not_be_called"
                    }
                assertNull("Expected null fallback for case $case", result)
            }
            assertEquals(0, tokenCalls.get())

            // Slow server exceeding challengeTimeoutMs returns null promptly.
            response.set(
                200 to
                    JSONObject()
                        .put("challenge_id", validChallengeId)
                        .put("nonce", validNonce)
                        .put("expires_at", "2026-12-22T05:02:00+00:00")
                        .toString()
            )
            delayMs.set(800L)
            val startMs = System.currentTimeMillis()
            val timedOut =
                GuestAttestation.fetchWithTokenProvider(
                    deviceId = deviceId,
                    baseUrl = baseUrl,
                    challengeTimeoutMs = 150L,
                    tokenProvider = {
                        tokenCalls.incrementAndGet()
                        "should_not_be_called"
                    },
                )
            val elapsedMs = System.currentTimeMillis() - startMs
            assertNull(timedOut)
            assertTrue("Timeout should return quickly (elapsed=${elapsedMs}ms)", elapsedMs < 700L)
            assertEquals(0, tokenCalls.get())
            delayMs.set(0L)
        }

        // Cleartext non-loopback endpoint is rejected fail-closed.
        try {
            GuestAttestation.validateBaseUrl("http://api.mambovipi.app".toHttpUrl())
            fail("Expected non-loopback cleartext HTTP endpoint to be rejected")
        } catch (_: IllegalArgumentException) {}
    }
}
