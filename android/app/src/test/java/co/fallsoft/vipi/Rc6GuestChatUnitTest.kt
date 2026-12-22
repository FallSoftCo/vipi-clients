package co.fallsoft.vipi

import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.applyGuestExpiredIfCurrent
import co.fallsoft.vipi.app.claimGuestWithFreshToken
import co.fallsoft.vipi.app.collisionUseAnotherEmailLaunch
import co.fallsoft.vipi.app.guestSafeScreens
import co.fallsoft.vipi.app.resolveAccountDeletionTarget
import co.fallsoft.vipi.app.shouldShowSettingsDeleteAccount
import co.fallsoft.vipi.app.shouldShowSettingsSaveAccount
import co.fallsoft.vipi.app.shouldShowSettingsSignOut
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.AccountDeletionService
import co.fallsoft.vipi.auth.AccountTier
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionProbeResult
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.auth.DeletionStore
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.auth.GuestClaimOutcome
import co.fallsoft.vipi.auth.GuestOrigin
import co.fallsoft.vipi.auth.GuestProtocol
import co.fallsoft.vipi.auth.GuestRefreshOutcome
import co.fallsoft.vipi.auth.GuestSessionApi
import co.fallsoft.vipi.auth.GuestSessionRecord
import co.fallsoft.vipi.auth.GuestSessionStore
import co.fallsoft.vipi.auth.GuestStartOutcome
import co.fallsoft.vipi.auth.GuestStartRequestKind
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.PendingInvitation
import co.fallsoft.vipi.auth.SignInProvider
import co.fallsoft.vipi.auth.buildSignInAuthorizationURLString
import co.fallsoft.vipi.auth.effectiveGuestOutboundCount
import co.fallsoft.vipi.auth.parseGuestClaimResponse
import co.fallsoft.vipi.auth.resolveAccountTier
import co.fallsoft.vipi.auth.resolveGuestStartRequest
import co.fallsoft.vipi.auth.shouldShowGuestCapCard
import co.fallsoft.vipi.chat.isSessionFatalSendFailure
import co.fallsoft.vipi.chat.terminalSendState
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.notifications.isPushRegistrationAllowed
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.VipiErrorCopy
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.Dispatchers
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
 * Slice 4 contract & lifecycle tests backed by the canonical shared fixture
 * `qa/protocol/guest-vectors-v1.json` and a real loopback `HttpServer`.
 */
class Rc6GuestChatUnitTest {
    private val vectors: JSONObject by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/guest-vectors-v1.json"),
                File("../qa/protocol/guest-vectors-v1.json"),
                File("qa/protocol/guest-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing qa/protocol/guest-vectors-v1.json")
        JSONObject(file.readText(Charsets.UTF_8))
    }

    private fun jsonStringSet(array: JSONArray): Set<String> =
        (0 until array.length()).mapTo(LinkedHashSet()) { array.getString(it) }

    private fun syntheticJwt(expEpochSec: Long): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"HS256","typ":"JWT"}""".toByteArray())
        val payload = enc.encodeToString("""{"exp":$expEpochSec}""".toByteArray())
        return "$header.$payload.sig"
    }

    private suspend fun withLoopbackServer(
        handler: (HttpExchange) -> Triple<Int, String, Map<String, String>>,
        block: suspend (String) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val (status, body, headers) = handler(exchange)
            exchange.responseHeaders.add("Content-Type", "application/json")
            headers.forEach { (k, v) -> exchange.responseHeaders.add(k, v) }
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

    private fun realTempRecords(dir: File): PrivateRecords {
        val keys = ConcurrentHashMap<String, SecretKey>()
        val keyProvider =
            object : PrivateRecordKeyProvider {
                override fun getKey(alias: String): SecretKey? = keys[alias]

                override fun generateKey(alias: String): SecretKey =
                    keys.computeIfAbsent(alias) {
                        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
                    }

                override fun deleteKey(alias: String) {
                    keys.remove(alias)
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
                    val temp = File(baseFile.parentFile, "${baseFile.name}.tmp")
                    temp.writeBytes(bytes)
                    check(temp.renameTo(baseFile))
                    syncDirectory()
                }

                override fun syncDirectory(directory: File) = Unit
            }
        return PrivateRecords(
            directory = File(dir, "private-records"),
            keyProvider = keyProvider,
            storage = storage,
        )
    }

    private fun sampleGuestRecord(
        userId: UUID = UUID.randomUUID(),
        peerId: UUID = UUID.randomUUID(),
        device: DeviceCredential = GuestSessionStore.generateDeviceCredential(),
        origin: GuestOrigin = GuestOrigin.INVITE,
        peerUsername: String = "alice_friend",
        outboundCount: Int = 0,
        outboundCap: Int = GuestProtocol.OUTBOUND_MESSAGE_CAP,
    ): GuestSessionRecord =
        GuestSessionRecord(
            userId = userId,
            subject = "${GuestProtocol.SUBJECT_PREFIX}$userId",
            username = "g_0123456789abcdef",
            displayName = "Guest",
            deviceId = device.id,
            deviceSecret = device.secret,
            origin = origin,
            allowedPeerId = peerId,
            allowedPeerUsername = peerUsername,
            allowedPeerDisplayName = "Alice",
            outboundCount = outboundCount,
            outboundCap = outboundCap,
            expiresAtIso = "2026-12-28T00:00:00+00:00",
            accessToken = syntheticJwt(System.currentTimeMillis() / 1000L + 3600L),
            accessExpiresAtIso = "2026-12-22T01:00:00+00:00",
        )

    @Test
    fun canonicalGuestVectorsMatchKotlinConstantsAndErrorCopy() {
        assertEquals(vectors.getInt("version"), GuestProtocol.VERSION)
        assertEquals(vectors.getString("advance_trigger"), GuestProtocol.ADVANCE_TRIGGER)
        assertEquals(
            vectors.getInt("guest_outbound_message_cap"),
            GuestProtocol.OUTBOUND_MESSAGE_CAP,
        )
        assertEquals(vectors.getInt("guest_ttl_hours"), GuestProtocol.TTL_HOURS)
        assertEquals(vectors.getInt("guest_jwt_ttl_seconds"), GuestProtocol.JWT_TTL_SECONDS)
        assertEquals(
            vectors.getInt("guest_max_ciphertext_bytes"),
            GuestProtocol.MAX_CIPHERTEXT_BYTES,
        )
        assertEquals(
            vectors.getString("guest_default_peer_username"),
            GuestProtocol.DEFAULT_PEER_USERNAME,
        )
        assertEquals(vectors.getString("authority"), GuestProtocol.AUTHORITY)
        assertEquals(vectors.getString("issuer"), GuestProtocol.ISSUER)
        assertEquals(vectors.getString("subject_prefix"), GuestProtocol.SUBJECT_PREFIX)
        assertEquals(vectors.getString("username_prefix"), GuestProtocol.USERNAME_PREFIX)
        assertEquals(jsonStringSet(vectors.getJSONArray("origins")), GuestProtocol.ORIGINS)
        assertEquals(
            jsonStringSet(vectors.getJSONArray("attestation_modes")),
            GuestProtocol.ATTESTATION_MODES,
        )
        val endpoints = vectors.getJSONObject("endpoints")
        assertEquals("POST", endpoints.getJSONObject("create_session").getString("method"))
        assertEquals(
            GuestProtocol.PATH_CREATE_SESSION,
            endpoints.getJSONObject("create_session").getString("path"),
        )
        assertEquals(201, endpoints.getJSONObject("create_session").getInt("status"))
        assertEquals(202, endpoints.getJSONObject("create_session").getInt("draft_status"))
        assertEquals("POST", endpoints.getJSONObject("refresh_session").getString("method"))
        assertEquals(
            GuestProtocol.PATH_REFRESH_SESSION,
            endpoints.getJSONObject("refresh_session").getString("path"),
        )
        assertEquals(200, endpoints.getJSONObject("refresh_session").getInt("status"))
        assertEquals("POST", endpoints.getJSONObject("claim_account").getString("method"))
        assertEquals(
            GuestProtocol.PATH_CLAIM_ACCOUNT,
            endpoints.getJSONObject("claim_account").getString("path"),
        )
        assertEquals(200, endpoints.getJSONObject("claim_account").getInt("status"))
        val meFields = vectors.getJSONObject("me_fields")
        assertEquals(
            jsonStringSet(meFields.getJSONArray("always")),
            GuestProtocol.ME_FIELDS_ALWAYS,
        )
        assertEquals(
            jsonStringSet(meFields.getJSONArray("when_guest")),
            GuestProtocol.ME_FIELDS_WHEN_GUEST,
        )
        assertEquals(
            jsonStringSet(vectors.getJSONArray("claim_response_fields")),
            GuestProtocol.CLAIM_RESPONSE_FIELDS,
        )
        val vectorErrors = jsonStringSet(vectors.getJSONArray("error_codes"))
        assertEquals(vectorErrors, GuestProtocol.ERROR_CODES)
        for (code in vectorErrors) {
            assertNotNull(
                "VipiErrorCopy must map canonical guest error code '$code'",
                VipiErrorCopy.mappedBackendCodes[code],
            )
        }
    }

    @Test
    fun accountTierAndGuestSafeScreensStayStrictlySeparated() {
        val guest = sampleGuestRecord()
        assertEquals(AccountTier.SignedOutPreview, resolveAccountTier(null, null))
        assertEquals(AccountTier.SignedOutPreview, resolveAccountTier(null, guest))
        assertEquals(AccountTier.Guest(guest), resolveAccountTier(guest.subject, guest))
        assertEquals(AccountTier.Full("user_real"), resolveAccountTier("user_real", guest))
        assertEquals(AccountTier.Full("user_real"), resolveAccountTier("user_real", null))

        // Signed-out guestSafeScreens remains untouched (no auth-only destinations).
        assertFalse(Screen.CONVERSATION in guestSafeScreens)
        assertFalse(Screen.GROUPS in guestSafeScreens)
        assertFalse(Screen.NEW_CHAT in guestSafeScreens)
        assertFalse(Screen.PROFILE in guestSafeScreens)
        assertFalse(Screen.DELETE_ACCOUNT in guestSafeScreens)
        assertFalse(Screen.BACKUP in guestSafeScreens)

        val roundTripped = GuestSessionRecord.parse(guest.json())
        assertEquals(guest, roundTripped)
        try {
            GuestSessionRecord.parse(guest.json().put("authority", "vipi-production"))
            fail("Must reject non-guest authority")
        } catch (_: IllegalArgumentException) {}
        try {
            GuestSessionRecord.parse(guest.json().put("outboundCap", 0))
            fail("Must reject non-positive outbound cap")
        } catch (_: IllegalArgumentException) {}
        try {
            GuestSessionRecord.parse(guest.json().put("deviceSecret", "short"))
            fail("Must reject malformed device secret")
        } catch (_: IllegalArgumentException) {}
    }

    @Test
    fun inviteVsOrganicRoutingAwaitingInviterUnavailableAndGroupInvite() = runBlocking {
        assertEquals(GuestStartRequestKind.Organic, resolveGuestStartRequest(null, null))
        assertEquals(
            GuestStartRequestKind.InviteToken("tok_abc"),
            resolveGuestStartRequest(PendingInvitation("tok_abc", null, isGroup = false), null),
        )
        assertEquals(
            GuestStartRequestKind.InviteUsername("alice_inviter"),
            resolveGuestStartRequest(null, "  Alice_Inviter "),
        )
        assertEquals(
            GuestStartRequestKind.GroupInviteRequiresSignIn,
            resolveGuestStartRequest(PendingInvitation("grp_tok", null, isGroup = true), null),
        )

        val hits = AtomicInteger(0)
        val lastBody = AtomicReference<JSONObject?>(null)
        val nextResponse = AtomicReference<Pair<Int, JSONObject>>(500 to JSONObject())
        val devPeerId = UUID.randomUUID()
        val inviterPeerId = UUID.randomUUID()
        val guestUid = UUID.randomUUID()

        withLoopbackServer(
            handler = { exchange ->
                hits.incrementAndGet()
                val raw = exchange.requestBody.bufferedReader(Charsets.UTF_8).readText()
                lastBody.set(if (raw.isBlank()) JSONObject() else JSONObject(raw))
                val (status, json) = nextResponse.get()
                Triple(status, json.toString(), emptyMap())
            }
        ) { endpoint ->
            val api = GuestSessionApi(endpoint)
            val device = GuestSessionStore.generateDeviceCredential()

            // Group invite sends zero HTTP requests.
            val groupOutcome =
                api.createSession(GuestStartRequestKind.GroupInviteRequiresSignIn, device)
            assertEquals(GuestStartOutcome.GroupRequiresFullSignIn, groupOutcome)
            assertEquals(0, hits.get())

            // Organic open omits invite_token and invite_username.
            nextResponse.set(
                201 to
                    JSONObject()
                        .put("access_token", syntheticJwt(1_900_000_000L))
                        .put("expires_at", "2026-12-22T01:00:00+00:00")
                        .put("id", guestUid.toString())
                        .put("device_id", device.id.toString())
                        .put("username", "g_0000111122223333")
                        .put("display_name", "Guest")
                        .put("is_guest", true)
                        .put("guest_origin", "organic")
                        .put("guest_allowed_peer_id", devPeerId.toString())
                        .put("guest_outbound_count", 0)
                        .put("guest_outbound_cap", 4)
                        .put("guest_expires_at", "2026-12-28T00:00:00+00:00")
                        .put(
                            "peer",
                            JSONObject()
                                .put("id", devPeerId.toString())
                                .put("username", "rjuniyer")
                                .put("display_name", "Rjun"),
                        )
            )
            val organic = api.createSession(GuestStartRequestKind.Organic, device)
            assertTrue(organic is GuestStartOutcome.Started)
            assertFalse(lastBody.get()!!.has("invite_token"))
            assertFalse(lastBody.get()!!.has("invite_username"))
            assertEquals(
                devPeerId,
                (organic as GuestStartOutcome.Started).record.allowedPeerId,
            )

            // Friend invite token routes directly to inviter (never @rjuniyer).
            nextResponse.set(
                201 to
                    JSONObject()
                        .put("access_token", syntheticJwt(1_900_000_000L))
                        .put("expires_at", "2026-12-22T01:00:00+00:00")
                        .put("id", guestUid.toString())
                        .put("device_id", device.id.toString())
                        .put("username", "g_aaaabbbbccccdddd")
                        .put("display_name", "Guest")
                        .put("is_guest", true)
                        .put("guest_origin", "invite")
                        .put("guest_allowed_peer_id", inviterPeerId.toString())
                        .put("guest_outbound_count", 0)
                        .put("guest_outbound_cap", 4)
                        .put("guest_expires_at", "2026-12-28T00:00:00+00:00")
                        .put(
                            "peer",
                            JSONObject()
                                .put("id", inviterPeerId.toString())
                                .put("username", "maya_friend")
                                .put("display_name", "Maya"),
                        )
            )
            val invited = api.createSession(GuestStartRequestKind.InviteToken("tok_live_1"), device)
            assertEquals("tok_live_1", lastBody.get()!!.getString("invite_token"))
            assertFalse(lastBody.get()!!.has("invite_username"))
            assertEquals(
                inviterPeerId,
                (invited as GuestStartOutcome.Started).record.allowedPeerId,
            )
            assertEquals(GuestOrigin.INVITE, invited.record.origin)

            // 202 awaiting_inviter stays calm waiting (never redirects to @rjuniyer).
            nextResponse.set(202 to JSONObject().put("status", "awaiting_inviter"))
            assertEquals(
                GuestStartOutcome.AwaitingInviter,
                api.createSession(GuestStartRequestKind.InviteToken("tok_draft"), device),
            )

            // 404 invite_unavailable / person_not_found never redirect to @rjuniyer.
            nextResponse.set(404 to JSONObject().put("error", "invite_unavailable"))
            assertEquals(
                GuestStartOutcome.InviteUnavailable("invite_unavailable"),
                api.createSession(GuestStartRequestKind.InviteToken("tok_dead"), device),
            )
            nextResponse.set(404 to JSONObject().put("error", "person_not_found"))
            assertEquals(
                GuestStartOutcome.InviteUnavailable("person_not_found"),
                api.createSession(GuestStartRequestKind.InviteUsername("ghost_user"), device),
            )
            assertEquals("ghost_user", lastBody.get()!!.getString("invite_username"))
            assertFalse(lastBody.get()!!.has("invite_token"))
        }
    }

    @Test
    fun messageCapTriggersSaveAccountOnFourthMessageAndServerCapReached() {
        assertEquals(0, effectiveGuestOutboundCount(0, 0, 4))
        assertEquals(3, effectiveGuestOutboundCount(2, 3, 4))
        assertEquals(4, effectiveGuestOutboundCount(4, 1, 4))
        assertEquals(4, effectiveGuestOutboundCount(9, 4, 4))

        assertFalse(shouldShowGuestCapCard(true, 0, 0, 4, false))
        assertFalse(shouldShowGuestCapCard(true, 3, 3, 4, false))
        assertTrue(shouldShowGuestCapCard(true, 3, 4, 4, false))
        assertTrue(shouldShowGuestCapCard(true, 4, 0, 4, false))
        assertTrue(shouldShowGuestCapCard(true, 1, 1, 4, true))
        assertFalse(shouldShowGuestCapCard(false, 4, 4, 4, true))

        assertEquals("failed", terminalSendState(ServiceFailure(403, "guest_cap_reached")))
        assertEquals("failed", terminalSendState(ServiceFailure(403, "guest_peer_not_allowed")))
        assertEquals("failed", terminalSendState(ServiceFailure(403, "guest_text_only")))
        assertEquals("failed", terminalSendState(ServiceFailure(403, "guest_calls_disabled")))
        assertTrue(isSessionFatalSendFailure(ServiceFailure(401, "guest_expired")))
    }

    @Test
    fun claimInPlacePreservesUuidAndDeviceUnlocksPushAndComputesDeveloperPrompt() = runBlocking {
        val dir = Files.createTempDirectory("vipi-guest-claim-${UUID.randomUUID()}").toFile()
        try {
            val records = realTempRecords(dir)
            val guest = sampleGuestRecord(origin = GuestOrigin.INVITE, peerUsername = "maya_friend")
            val auth =
                Authentication(
                    appContextOrNull = null,
                    records = records,
                    ioDispatcher = Dispatchers.IO,
                )
            auth.activateGuestSession(guest)
            assertTrue(auth.isGuest)
            assertEquals(guest.subject, auth.userID)
            assertTrue(GuestSessionStore.isPersistedGuestSession(records))
            assertFalse(
                isPushRegistrationAllowed(
                    messagesAllowed = true,
                    incomingCallsAllowed = true,
                    isGuest = GuestSessionStore.isPersistedGuestSession(records),
                )
            )

            // Apply /v1/me guest fields update.
            val updated =
                GuestSessionStore.applyMeFields(
                    records,
                    guest.subject,
                    JSONObject()
                        .put("is_guest", true)
                        .put("guest_origin", "invite")
                        .put("guest_allowed_peer_id", guest.allowedPeerId.toString())
                        .put("guest_outbound_count", 3)
                        .put("guest_outbound_cap", 4)
                        .put("guest_expires_at", "2026-12-29T00:00:00+00:00"),
                )
            assertEquals(3, updated!!.outboundCount)

            val capturedAuthHeader = AtomicReference("")
            val capturedDevId = AtomicReference("")
            val capturedDevSecret = AtomicReference("")
            withLoopbackServer(
                handler = { exchange ->
                    capturedAuthHeader.set(exchange.requestHeaders.getFirst("Authorization") ?: "")
                    capturedDevId.set(exchange.requestHeaders.getFirst("X-Vipi-Device-ID") ?: "")
                    capturedDevSecret.set(
                        exchange.requestHeaders.getFirst("X-Vipi-Device-Secret") ?: ""
                    )
                    Triple(
                        200,
                        JSONObject()
                            .put("id", guest.userId.toString())
                            .put("username", "maya_guest_claimed")
                            .put("display_name", "Alex")
                            .put("is_guest", false)
                            .put("prompt_add_developer", true)
                            .put("claimed_in_place", true)
                            .toString(),
                        emptyMap(),
                    )
                }
            ) { endpoint ->
                val api = GuestSessionApi(endpoint)
                val workOsResult =
                    JSONObject()
                        .put("access_token", syntheticJwt(1_900_000_000L))
                        .put("refresh_token", "rt_workos_claimed")
                val outcome =
                    api.claimAccount(
                        record = guest,
                        workOsAccessToken = "workos_tok_real",
                        workOsResult = workOsResult,
                        workOsUserId = "user_claimed_123",
                        authority = IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                        displayName = "Alex",
                    )
                assertEquals("Bearer ${guest.accessToken}", capturedAuthHeader.get())
                assertEquals(guest.deviceId.toString(), capturedDevId.get())
                assertEquals(guest.deviceSecret, capturedDevSecret.get())
                assertTrue(outcome is GuestClaimOutcome.Claimed)
                val claimed = (outcome as GuestClaimOutcome.Claimed).result
                assertEquals(guest.userId, claimed.id)
                assertFalse(claimed.isGuest)
                assertTrue(claimed.claimedInPlace)
                assertTrue(claimed.promptAddDeveloper)

                val nextSession =
                    auth.sessionRecord(
                        workOsResult,
                        "user_claimed_123",
                        IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                    )
                auth.commitClaimedGuestSession("user_claimed_123", nextSession, guest.subject)
                assertEquals("user_claimed_123", auth.userID)
                assertFalse(auth.isGuest)
                assertFalse(GuestSessionStore.isPersistedGuestSession(records))
                assertNull(GuestSessionStore.load(records))
                assertTrue(
                    isPushRegistrationAllowed(
                        messagesAllowed = true,
                        incomingCallsAllowed = true,
                        isGuest = GuestSessionStore.isPersistedGuestSession(records),
                    )
                )
            }

            // Organic claim must reflect prompt_add_developer == false; bad claims fail closed.
            val organicParsed =
                parseGuestClaimResponse(
                    JSONObject()
                        .put("id", guest.userId.toString())
                        .put("username", "alex_org")
                        .put("display_name", "Alex")
                        .put("is_guest", false)
                        .put("prompt_add_developer", false)
                        .put("claimed_in_place", true),
                    guest.userId,
                )
            assertFalse(organicParsed.promptAddDeveloper)
            try {
                parseGuestClaimResponse(
                    JSONObject()
                        .put("id", UUID.randomUUID().toString())
                        .put("username", "wrong")
                        .put("display_name", "Wrong")
                        .put("is_guest", false)
                        .put("prompt_add_developer", false)
                        .put("claimed_in_place", true),
                    guest.userId,
                )
                fail("Must reject mismatched UUID on claim")
            } catch (_: IllegalArgumentException) {}
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun collisionBothPathsAndMagicAuthFallbackPreserveLoginHintRules() = runBlocking {
        val dir = Files.createTempDirectory("vipi-guest-collision-${UUID.randomUUID()}").toFile()
        try {
            val records = realTempRecords(dir)
            val guest = sampleGuestRecord()
            val auth =
                Authentication(
                    appContextOrNull = null,
                    records = records,
                    ioDispatcher = Dispatchers.IO,
                )
            auth.activateGuestSession(guest)

            val workOsResult =
                JSONObject()
                    .put("access_token", syntheticJwt(1_900_000_000L))
                    .put("refresh_token", "rt_existing")
            withLoopbackServer(
                handler = {
                    Triple(
                        409,
                        JSONObject().put("error", "account_already_exists").toString(),
                        emptyMap(),
                    )
                }
            ) { endpoint ->
                val outcome =
                    GuestSessionApi(endpoint)
                        .claimAccount(
                            record = guest,
                            workOsAccessToken = "workos_existing_tok",
                            workOsResult = workOsResult,
                            workOsUserId = "user_existing_99",
                            authority = IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                        )
                assertTrue(outcome is GuestClaimOutcome.AlreadyExists)
                // Guest session stays untouched until user explicitly picks an option.
                assertTrue(auth.isGuest)
                assertEquals(guest.subject, auth.userID)

                // Option 2: "Use another email" MUST enforce max_age=0 AND cleared login_hint!
                val launch = collisionUseAnotherEmailLaunch()
                assertEquals(SignInProvider.EMAIL, launch.provider)
                assertTrue(launch.forceFreshPrompt)
                assertNull(launch.loginHint)
                val baseStart =
                    "https://api.workos.com/user_management/authorize" +
                        "?client_id=client_fixture" +
                        "&redirect_uri=co.fallsoft.vipi%3A%2F%2Fauth%2Fcallback" +
                        "&response_type=code" +
                        "&state=state_1" +
                        "&login_hint=stale%40example.com"
                val anotherEmailUrl =
                    buildSignInAuthorizationURLString(
                            start = baseStart,
                            provider = launch.provider,
                            reauthenticate = false,
                            forceFreshPrompt = launch.forceFreshPrompt,
                            loginHint = launch.loginHint,
                        )
                        .toHttpUrl()
                assertEquals(listOf("authkit"), anotherEmailUrl.queryParameterValues("provider"))
                assertEquals(listOf("0"), anotherEmailUrl.queryParameterValues("max_age"))
                assertEquals(listOf("sign-in"), anotherEmailUrl.queryParameterValues("screen_hint"))
                assertTrue(
                    "Use another email MUST omit login_hint (KB-AND-A15b.1)",
                    anotherEmailUrl.queryParameterValues("login_hint").isEmpty(),
                )

                // Magic Auth browser fallback (non-collision) keeps max_age=0 AND login_hint.
                val fallbackUrl =
                    buildSignInAuthorizationURLString(
                            start = baseStart,
                            provider = SignInProvider.EMAIL,
                            reauthenticate = false,
                            forceFreshPrompt = true,
                            loginHint = "alice@example.com",
                        )
                        .toHttpUrl()
                assertEquals(listOf("0"), fallbackUrl.queryParameterValues("max_age"))
                assertEquals(
                    listOf("alice@example.com"),
                    fallbackUrl.queryParameterValues("login_hint"),
                )

                // Option 1: "Sign in to existing account" commits existing WorkOS session cleanly.
                val nextSession =
                    auth.sessionRecord(
                        workOsResult,
                        "user_existing_99",
                        IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                    )
                auth.commitExistingAccountOverGuest(
                    "user_existing_99",
                    nextSession,
                    guest.subject,
                )
                assertEquals("user_existing_99", auth.userID)
                assertFalse(auth.isGuest)
                assertNull(GuestSessionStore.load(records))
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun refreshExpiredWs4401Vs4403DeletionHeadersAccountDeletedAndSettingsEscapeHatches() =
        runBlocking {
            val dir = Files.createTempDirectory("vipi-guest-edge-${UUID.randomUUID()}").toFile()
            try {
                val records = realTempRecords(dir)
                val guest = sampleGuestRecord()
                val auth =
                    Authentication(
                        appContextOrNull = null,
                        records = records,
                        ioDispatcher = Dispatchers.IO,
                    )
                auth.activateGuestSession(guest)

                val refreshMode = AtomicReference("ok")
                val capturedHeaders = ConcurrentHashMap<String, String>()
                withLoopbackServer(
                    handler = { exchange ->
                        capturedHeaders["id"] =
                            exchange.requestHeaders.getFirst("X-Vipi-Device-ID") ?: ""
                        capturedHeaders["secret"] =
                            exchange.requestHeaders.getFirst("X-Vipi-Device-Secret") ?: ""
                        when (exchange.requestURI.path) {
                            GuestProtocol.PATH_REFRESH_SESSION ->
                                if (refreshMode.get() == "ok") {
                                    Triple(
                                        200,
                                        JSONObject()
                                            .put("access_token", syntheticJwt(1_910_000_000L))
                                            .put("expires_at", "2026-12-22T02:00:00+00:00")
                                            .put("guest_expires_at", "2026-12-29T00:00:00+00:00")
                                            .toString(),
                                        emptyMap(),
                                    )
                                } else {
                                    Triple(
                                        401,
                                        JSONObject().put("error", "guest_expired").toString(),
                                        emptyMap(),
                                    )
                                }
                            "/v1/me" ->
                                Triple(
                                    202,
                                    JSONObject()
                                        .put("account_id", guest.userId.toString())
                                        .put("status", "deletion_requested")
                                        .toString(),
                                    emptyMap(),
                                )
                            else -> Triple(404, "{}", emptyMap())
                        }
                    }
                ) { endpoint ->
                    val api = GuestSessionApi(endpoint)
                    auth.guestSessionApi = api

                    // 1. Refresh succeeds with device proof headers.
                    val refreshed = api.refreshSession(guest)
                    assertTrue(refreshed is GuestRefreshOutcome.Refreshed)
                    assertEquals(guest.deviceId.toString(), capturedHeaders["id"])
                    assertEquals(guest.deviceSecret, capturedHeaders["secret"])

                    // 2. Guest DELETE /v1/me passes X-Vipi-Device-ID + Secret (>10m no reauth).
                    val deletionService = AccountDeletionService(auth, endpoint = endpoint)
                    val delRecord =
                        DeletionRecord(
                            account = guest.userId,
                            userID = guest.subject,
                            secret = "receipt_secret_123",
                            createdAt = 1_000L,
                        )
                    val delResp = deletionService.submit(delRecord)
                    assertEquals("deletion_requested", delResp.getString("status"))
                    assertEquals(guest.deviceId.toString(), capturedHeaders["id"])
                    assertEquals(guest.deviceSecret, capturedHeaders["secret"])

                    // 3. 401 guest_expired marks terminal guestExpired (no retry storm).
                    refreshMode.set("expired")
                    try {
                        auth.accessToken(guest.subject, rejected = guest.accessToken)
                        fail("Expected GuestExpired")
                    } catch (_: Authentication.GuestExpired) {}
                    assertTrue(auth.guestExpired)

                    // 4. 403 account_deleted preserved in probeAccount (KB-AND-A13.3).
                    val probeService =
                        AccountDeletionService(
                            auth,
                            requestMe = { throw ServiceFailure(403, "account_deleted") },
                            endpoint = endpoint,
                        )
                    assertEquals(
                        DeletionProbeResult.ACCOUNT_GONE,
                        probeService.probeAccount(delRecord),
                    )
                }

                // 5. WS close 4401 vs 4403 strictly separated.
                assertEquals(
                    ForegroundInboxEvents.CloseAction.REFRESH_TOKEN_OR_STOP,
                    ForegroundInboxEvents.classifyCloseCode(4401),
                )
                assertEquals(
                    ForegroundInboxEvents.CloseAction.VERIFY_DEVICE_REVOKED,
                    ForegroundInboxEvents.classifyCloseCode(4403),
                )

                // 6. Settings escape hatches visible for guests and loadFailed
                // (KB-AND-A13.2/A15b.2).
                assertTrue(shouldShowSettingsSaveAccount(isGuest = true))
                assertFalse(shouldShowSettingsSaveAccount(isGuest = false))
                assertTrue(
                    shouldShowSettingsSignOut(
                        userID = null,
                        hasProfile = false,
                        hasChat = false,
                        deletionLoadFailed = true,
                    )
                )
                assertTrue(
                    shouldShowSettingsDeleteAccount(
                        userID = guest.subject,
                        hasProfile = false,
                        hasChat = true,
                        isGuest = true,
                    )
                )
                assertTrue(
                    shouldShowSettingsDeleteAccount(
                        userID = null,
                        hasProfile = false,
                        hasChat = false,
                        isGuest = true,
                        deletionLoadFailed = true,
                    )
                )
                assertFalse(
                    shouldShowSettingsDeleteAccount(
                        userID = null,
                        hasProfile = false,
                        hasChat = false,
                        isGuest = false,
                    )
                )
            } finally {
                dir.deleteRecursively()
            }
        }

    @Test
    fun claimGuestWithFreshTokenRefreshesExpiredJwtRetriesOnceOn401AndMapsExpired() = runBlocking {
        val dir =
            Files.createTempDirectory("vipi-guest-claim-refresh-${UUID.randomUUID()}").toFile()
        try {
            val records = realTempRecords(dir)
            val nowMs = java.util.concurrent.atomic.AtomicLong(1_766_360_000_000L)
            val initialExpSec = (nowMs.get() / 1000L) + 3_600L
            val expiredAfterHourJwt = syntheticJwt(initialExpSec)
            val freshJwt1 = syntheticJwt(initialExpSec + 7_200L)
            val freshJwt2 = syntheticJwt(initialExpSec + 10_800L)
            val guest = sampleGuestRecord().copy(accessToken = expiredAfterHourJwt)
            val auth =
                Authentication(
                    appContextOrNull = null,
                    records = records,
                    ioDispatcher = Dispatchers.IO,
                    clockMs = nowMs::get,
                )
            auth.activateGuestSession(guest)
            // Advance 61+ minutes so the 1h guest JWT expires naturally.
            nowMs.addAndGet(3_700_000L)

            val refreshCount = AtomicInteger(0)
            val nextRefreshJwt = AtomicReference(freshJwt1)
            val claimCount = AtomicInteger(0)
            val claimAuthHeaders = java.util.Collections.synchronizedList(mutableListOf<String>())
            val scenario = AtomicReference("refresh_then_ok")
            val workOsResult =
                JSONObject()
                    .put("access_token", syntheticJwt(1_960_000_000L))
                    .put("refresh_token", "rt_workos_round2")
            withLoopbackServer(
                handler = { exchange ->
                    when (exchange.requestURI.path) {
                        GuestProtocol.PATH_REFRESH_SESSION -> {
                            refreshCount.incrementAndGet()
                            if (scenario.get() == "refresh_expired") {
                                Triple(
                                    401,
                                    JSONObject().put("error", "guest_expired").toString(),
                                    emptyMap(),
                                )
                            } else {
                                Triple(
                                    200,
                                    JSONObject()
                                        .put("access_token", nextRefreshJwt.get())
                                        .put("expires_at", "2026-12-22T02:00:00+00:00")
                                        .put("guest_expires_at", "2026-12-29T00:00:00+00:00")
                                        .toString(),
                                    emptyMap(),
                                )
                            }
                        }
                        GuestProtocol.PATH_CLAIM_ACCOUNT -> {
                            val attempt = claimCount.incrementAndGet()
                            claimAuthHeaders.add(
                                exchange.requestHeaders.getFirst("Authorization") ?: ""
                            )
                            val mode = scenario.get()
                            if (
                                (mode == "skew_retry_once" && attempt == 1) ||
                                    mode == "skew_fails_twice"
                            ) {
                                Triple(
                                    401,
                                    JSONObject().put("error", "sign_in_required").toString(),
                                    emptyMap(),
                                )
                            } else {
                                Triple(
                                    200,
                                    JSONObject()
                                        .put("id", guest.userId.toString())
                                        .put("username", "alex_r2")
                                        .put("display_name", "Alex")
                                        .put("is_guest", false)
                                        .put("prompt_add_developer", false)
                                        .put("claimed_in_place", true)
                                        .toString(),
                                    emptyMap(),
                                )
                            }
                        }
                        else -> Triple(404, "{}", emptyMap())
                    }
                }
            ) { endpoint ->
                auth.guestSessionApi = GuestSessionApi(endpoint)

                // A: Expired 1h JWT refreshes BEFORE claimAccount is called.
                val ok =
                    claimGuestWithFreshToken(
                        authentication = auth,
                        guestRecord = guest,
                        workOsAccessToken = "workos_tok_a",
                        workOsResult = workOsResult,
                        workOsUserId = "user_claimed_a",
                        authority = IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                    )
                assertTrue(ok is GuestClaimOutcome.Claimed)
                assertEquals(1, refreshCount.get())
                assertEquals(1, claimCount.get())
                assertEquals(listOf("Bearer $freshJwt1"), claimAuthHeaders)

                // B: First 401 sign_in_required (clock skew) triggers 1-shot refresh + retry.
                refreshCount.set(0)
                claimCount.set(0)
                claimAuthHeaders.clear()
                scenario.set("skew_retry_once")
                nextRefreshJwt.set(freshJwt2)
                val freshGuest = guest.copy(accessToken = freshJwt1)
                auth.activateGuestSession(freshGuest)
                val retried =
                    claimGuestWithFreshToken(
                        authentication = auth,
                        guestRecord = freshGuest,
                        workOsAccessToken = "workos_tok_b",
                        workOsResult = workOsResult,
                        workOsUserId = "user_claimed_b",
                        authority = IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                    )
                assertTrue(retried is GuestClaimOutcome.Claimed)
                assertEquals(1, refreshCount.get())
                assertEquals(2, claimCount.get())
                assertEquals(listOf("Bearer $freshJwt1", "Bearer $freshJwt2"), claimAuthHeaders)

                // C: Double 401 sign_in_required stops after exactly 1 retry (no storm).
                refreshCount.set(0)
                claimCount.set(0)
                claimAuthHeaders.clear()
                scenario.set("skew_fails_twice")
                nextRefreshJwt.set(freshJwt2)
                val twiceGuest = guest.copy(accessToken = freshJwt1)
                auth.activateGuestSession(twiceGuest)
                val failed =
                    claimGuestWithFreshToken(
                        authentication = auth,
                        guestRecord = twiceGuest,
                        workOsAccessToken = "workos_tok_c",
                        workOsResult = workOsResult,
                        workOsUserId = "user_claimed_c",
                        authority = IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                    )
                assertTrue(failed is GuestClaimOutcome.Failed)
                assertEquals(401, (failed as GuestClaimOutcome.Failed).status)
                assertEquals("sign_in_required", failed.code)
                assertEquals(1, refreshCount.get())
                assertEquals(2, claimCount.get())

                // D: Refresh returning 401 guest_expired maps cleanly to Expired without claim.
                refreshCount.set(0)
                claimCount.set(0)
                scenario.set("refresh_expired")
                val dExpSec = (nowMs.get() / 1000L) + 3_600L
                val expiredGuest = guest.copy(accessToken = syntheticJwt(dExpSec))
                auth.activateGuestSession(expiredGuest)
                nowMs.addAndGet(3_700_000L)
                val expired =
                    claimGuestWithFreshToken(
                        authentication = auth,
                        guestRecord = expiredGuest,
                        workOsAccessToken = "workos_tok_d",
                        workOsResult = workOsResult,
                        workOsUserId = "user_claimed_d",
                        authority = IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                    )
                assertEquals(GuestClaimOutcome.Expired, expired)
                assertEquals(1, refreshCount.get())
                assertEquals(0, claimCount.get())
                assertTrue(auth.guestExpired)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun guestDeletionTargetResolvesWithoutChatOrProfileAndPreservesNonGuestGuard() {
        val dir = Files.createTempDirectory("vipi-guest-del-target-${UUID.randomUUID()}").toFile()
        try {
            val records = realTempRecords(dir)
            val guest = sampleGuestRecord()
            GuestSessionStore.save(records, guest)

            // Guest with chat == null resolves from GuestSessionStore.
            assertEquals(
                guest.userId to guest.subject,
                resolveAccountDeletionTarget(
                    chatUserId = null,
                    chatProfileId = null,
                    chatNeedsProfile = false,
                    chatIsGuest = false,
                    authIsGuest = true,
                    authUserId = guest.subject,
                    records = records,
                ),
            )

            // Guest with chat != null && profile == null && needsProfile == false resolves cleanly.
            assertEquals(
                guest.userId to guest.subject,
                resolveAccountDeletionTarget(
                    chatUserId = guest.subject,
                    chatProfileId = null,
                    chatNeedsProfile = false,
                    chatIsGuest = true,
                    authIsGuest = true,
                    authUserId = guest.subject,
                    records = records,
                ),
            )

            // Guest without stored GuestSessionRecord still parses UUID from guest_ prefix.
            GuestSessionStore.remove(records)
            assertEquals(
                guest.userId to guest.subject,
                resolveAccountDeletionTarget(
                    chatUserId = null,
                    chatProfileId = null,
                    chatNeedsProfile = false,
                    chatIsGuest = false,
                    authIsGuest = true,
                    authUserId = guest.subject,
                    records = records,
                ),
            )

            // Non-guest without chat or profile/needsProfile stays null.
            assertNull(
                resolveAccountDeletionTarget(
                    chatUserId = null,
                    chatProfileId = null,
                    chatNeedsProfile = false,
                    chatIsGuest = false,
                    authIsGuest = false,
                    authUserId = "user_full_1",
                    records = records,
                )
            )
            assertNull(
                resolveAccountDeletionTarget(
                    chatUserId = "user_full_1",
                    chatProfileId = null,
                    chatNeedsProfile = false,
                    chatIsGuest = false,
                    authIsGuest = false,
                    authUserId = "user_full_1",
                    records = records,
                )
            )
            // Non-guest with needsProfile == true still succeeds.
            assertEquals(
                "user_full_1",
                resolveAccountDeletionTarget(
                        chatUserId = "user_full_1",
                        chatProfileId = null,
                        chatNeedsProfile = true,
                        chatIsGuest = false,
                        authIsGuest = false,
                        authUserId = "user_full_1",
                        records = records,
                    )
                    ?.second,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun expiredGuestDeletionCompletesErasureAndUsesConfiguredEndpoint() = runBlocking {
        val dir = Files.createTempDirectory("vipi-guest-del-exp-${UUID.randomUUID()}").toFile()
        try {
            val records = realTempRecords(dir)
            val guest = sampleGuestRecord().copy(accessToken = syntheticJwt(1_950_000_000L))
            val auth =
                Authentication(
                    appContextOrNull = null,
                    records = records,
                    ioDispatcher = Dispatchers.IO,
                )
            auth.activateGuestSession(guest)

            val seenPaths = java.util.Collections.synchronizedList(mutableListOf<String>())
            withLoopbackServer(
                handler = { exchange ->
                    seenPaths.add("${exchange.requestMethod} ${exchange.requestURI.path}")
                    when {
                        exchange.requestURI.path.startsWith("/v1/account-deletions/") ->
                            Triple(404, "{}", emptyMap())
                        exchange.requestMethod == "DELETE" &&
                            exchange.requestURI.path == "/v1/me" ->
                            Triple(
                                401,
                                JSONObject().put("error", "guest_expired").toString(),
                                emptyMap(),
                            )
                        exchange.requestMethod == "GET" && exchange.requestURI.path == "/v1/me" ->
                            Triple(
                                401,
                                JSONObject().put("error", "guest_expired").toString(),
                                emptyMap(),
                            )
                        else -> Triple(404, "{}", emptyMap())
                    }
                }
            ) { endpoint ->
                val service = AccountDeletionService(auth, endpoint = endpoint)

                // A: status() and default requestMe both hit configured loopback endpoint,
                // and submit() returning 401 guest_expired completes erasure cleanly.
                val storeA = MemoryDeletionStore()
                val erasedA = AtomicInteger(0)
                val signedOutA = AtomicInteger(0)
                val deletionA =
                    AccountDeletion(
                        store = storeA,
                        service = service,
                        erase = { erasedA.incrementAndGet() },
                        signOut = { signedOutA.incrementAndGet() },
                    )
                deletionA.begin(guest.userId, guest.subject) {}
                deletionA.resume()
                assertEquals(DeletionRecord.Phase.COMPLETED, deletionA.pending?.phase)
                assertEquals(true, deletionA.pending?.localErased)
                assertFalse(deletionA.needsSignIn)
                assertFalse(deletionA.terminalRecoveryAvailable)
                assertEquals(1, erasedA.get())
                assertEquals(1, signedOutA.get())
                assertTrue(seenPaths.contains("GET /v1/account-deletions/${guest.userId}"))
                assertTrue(seenPaths.contains("DELETE /v1/me"))

                // B: >7d old guest record probes default /v1/me -> 401 guest_expired ->
                // ACCOUNT_GONE.
                seenPaths.clear()
                val oldGuestRecord =
                    DeletionRecord(
                        account = guest.userId,
                        userID = guest.subject,
                        secret = "receipt_old",
                        createdAt = System.currentTimeMillis() - (8L * 86_400_000L),
                    )
                val storeB = MemoryDeletionStore(oldGuestRecord)
                val erasedB = AtomicInteger(0)
                val signedOutB = AtomicInteger(0)
                val deletionB =
                    AccountDeletion(
                        store = storeB,
                        service = service,
                        erase = { erasedB.incrementAndGet() },
                        signOut = { signedOutB.incrementAndGet() },
                    )
                deletionB.resume()
                assertEquals(DeletionRecord.Phase.COMPLETED, deletionB.pending?.phase)
                assertEquals(true, deletionB.pending?.localErased)
                assertFalse(deletionB.needsSignIn)
                assertFalse(deletionB.terminalRecoveryAvailable)
                assertEquals(1, erasedB.get())
                assertEquals(1, signedOutB.get())
                assertTrue(seenPaths.contains("GET /v1/me"))

                // C: Authentication.GuestExpired thrown directly by submit() completes cleanly.
                val storeC = MemoryDeletionStore()
                val erasedC = AtomicInteger(0)
                val signedOutC = AtomicInteger(0)
                val deletionC =
                    AccountDeletion(
                        store = storeC,
                        service =
                            object : DeletionTransport {
                                override suspend fun submit(record: DeletionRecord): JSONObject =
                                    throw Authentication.GuestExpired()

                                override suspend fun status(record: DeletionRecord): JSONObject =
                                    throw ServiceFailure(404, "not_found")
                            },
                        erase = { erasedC.incrementAndGet() },
                        signOut = { signedOutC.incrementAndGet() },
                    )
                deletionC.begin(guest.userId, guest.subject) {}
                deletionC.resume()
                assertEquals(DeletionRecord.Phase.COMPLETED, deletionC.pending?.phase)
                assertEquals(true, deletionC.pending?.localErased)
                assertFalse(deletionC.needsSignIn)
                assertFalse(deletionC.terminalRecoveryAvailable)
                assertEquals(1, erasedC.get())
                assertEquals(1, signedOutC.get())

                // D: Full (non-guest) account receiving GuestExpired / 401 guest_expired
                // MUST stay NEEDS_SIGN_IN (never auto-erase a full account).
                val fullRecord =
                    DeletionRecord(
                        account = UUID.randomUUID(),
                        userID = "user_full_123",
                        secret = "receipt_full",
                        createdAt = 1_000L,
                    )
                val fullGuestExpiredProbe =
                    AccountDeletionService(
                        auth,
                        endpoint = endpoint,
                        requestMe = { throw Authentication.GuestExpired() },
                    )
                assertEquals(
                    DeletionProbeResult.NEEDS_SIGN_IN,
                    fullGuestExpiredProbe.probeAccount(fullRecord),
                )
                val fullHttp401Probe =
                    AccountDeletionService(
                        auth,
                        endpoint = endpoint,
                        requestMe = { throw ServiceFailure(401, "guest_expired") },
                    )
                assertEquals(
                    DeletionProbeResult.NEEDS_SIGN_IN,
                    fullHttp401Probe.probeAccount(fullRecord),
                )
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun retiringGuestExpiredCallbackDoesNotExpireClaimedOrSwitchedAccount() {
        val dir = Files.createTempDirectory("vipi-guest-callback-${UUID.randomUUID()}").toFile()
        try {
            val records = realTempRecords(dir)
            val guest = sampleGuestRecord()
            val otherGuest = sampleGuestRecord()
            val auth =
                Authentication(
                    appContextOrNull = null,
                    records = records,
                    ioDispatcher = Dispatchers.IO,
                )
            auth.activateGuestSession(guest)

            // Same active guest -> marks guestExpired = true.
            assertTrue(applyGuestExpiredIfCurrent(auth, guest.subject))
            assertTrue(auth.guestExpired)

            // Switched to another guest -> retiring callback is ignored.
            auth.activateGuestSession(otherGuest)
            assertFalse(applyGuestExpiredIfCurrent(auth, guest.subject))
            assertFalse(auth.guestExpired)

            // Claimed in place onto a full WorkOS account -> retiring callback is ignored.
            auth.activateGuestSession(guest)
            val workOsSession =
                auth.sessionRecord(
                    JSONObject()
                        .put("access_token", syntheticJwt(1_960_000_000L))
                        .put("refresh_token", "rt_claimed"),
                    "user_claimed_r2",
                    IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                )
            auth.commitClaimedGuestSession("user_claimed_r2", workOsSession, guest.subject)
            assertFalse(auth.isGuest)
            assertFalse(applyGuestExpiredIfCurrent(auth, guest.subject))
            assertFalse(auth.guestExpired)
        } finally {
            dir.deleteRecursively()
        }
    }

    private class MemoryDeletionStore(initial: DeletionRecord? = null) : DeletionStore {
        private var current: DeletionRecord? = initial

        override fun load(): DeletionRecord? = current

        override fun save(record: DeletionRecord) {
            current = record
        }

        override fun remove() {
            current = null
        }
    }
}
