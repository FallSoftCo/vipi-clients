package co.fallsoft.vipi

import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeStore
import co.fallsoft.vipi.chat.CallMeTimingPreset
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabLwwRegister
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.LinkSnapshot
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PeerPaymentProfile
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.TabSettlementState
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.Wave6BChatHooks
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupApprovedPerson
import co.fallsoft.vipi.groups.GroupControlAction
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupPendingControl
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupRosterTransition
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.GroupInboxProtocol
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fast JVM branch-coverage tests for `ServiceClient`, `ChatFeatures`, `MediaCryptography` models,
 * `HistoryBackupCodec` writer/validator, `GroupPendingControl`, `Wave6BChatHooks`, and
 * `VipiCollabStore` conflict/fallback guards.
 */
class AppBranchCoverageUnitTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested transaction" }
            val snapshot = records.entries.associate { it.key to it.value.copyOf() }
            inTx = true
            return try {
                block()
            } catch (e: Throwable) {
                records.clear()
                records.putAll(snapshot)
                throw e
            } finally {
                inTx = false
            }
        }

        override fun get(kind: String, id: String): ByteArray? = records[kind to id]?.copyOf()

        override fun put(kind: String, id: String, value: ByteArray) {
            records[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            records.remove(kind to id)
        }

        override fun ids(kind: String): List<String> =
            records.keys.filter { it.first == kind }.map { it.second }.sorted()

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> {
            val upper = prefix + '\uFFFF'
            val bound = before ?: upper
            return records.keys
                .asSequence()
                .filter { it.first == kind }
                .map { it.second }
                .filter { it >= prefix && it < upper && it < bound }
                .sortedDescending()
                .take(limit)
                .toList()
        }
    }

    private fun testAuth(dir: File, userId: String, accessToken: String): Authentication {
        val keys = mutableMapOf<String, SecretKey>()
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
                ) = baseFile.writeBytes(bytes)

                override fun syncDirectory(directory: File) = Unit
            }
        val records = PrivateRecords(dir, keyProvider, storage)
        records.write(
            "session",
            IdentityAuthority.VIPI_PRODUCTION.tag(
                JSONObject()
                    .put("userID", userId)
                    .put("accessToken", accessToken)
                    .put("refreshToken", "rt-initial")
                    .put("refreshedAtMs", System.currentTimeMillis())
            ),
        )
        return Authentication(
            appContextOrNull = null,
            records = records,
            ioDispatcher = Dispatchers.IO,
        )
    }

    private fun runLocalServer(
        handler:
            (method: String, path: String, headers: Map<String, String>, attempt: Int) -> Pair<
                    Int,
                    String,
                >?,
        block: suspend (baseUrl: String) -> Unit,
    ) = runBlocking {
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val count = AtomicInteger(0)
        val worker = Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                try {
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                    val requestLine = reader.readLine() ?: continue
                    val parts = requestLine.split(' ')
                    val method = parts.getOrElse(0) { "GET" }
                    val path = parts.getOrElse(1) { "/" }
                    val headers = LinkedHashMap<String, String>()
                    var contentLen = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        val colon = line.indexOf(':')
                        if (colon > 0) {
                            val k = line.substring(0, colon).trim().lowercase()
                            val v = line.substring(colon + 1).trim()
                            headers[k] = v
                            if (k == "content-length") contentLen = v.toIntOrNull() ?: 0
                        }
                    }
                    if (contentLen > 0) {
                        val buf = CharArray(contentLen)
                        var read = 0
                        while (read < contentLen) {
                            val n = reader.read(buf, read, contentLen - read)
                            if (n <= 0) break
                            read += n
                        }
                    }
                    val resp = handler(method, path, headers, count.incrementAndGet())
                    if (resp == null) {
                        // Abrupt EOF drop to exercise capability reconnect path
                        socket.close()
                        continue
                    }
                    val (code, body) = resp
                    val bodyBytes = body.toByteArray(Charsets.UTF_8)
                    val out = socket.getOutputStream()
                    val headerText =
                        if (code == 204) {
                            "HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n"
                        } else {
                            "HTTP/1.1 $code OK\r\nContent-Type: application/json\r\nContent-Length: ${bodyBytes.size}\r\nConnection: close\r\n\r\n"
                        }
                    out.write(headerText.toByteArray(Charsets.US_ASCII))
                    if (code != 204) out.write(bodyBytes)
                    out.flush()
                } finally {
                    runCatching { socket.close() }
                }
            }
        }
            .apply {
                isDaemon = true
                start()
            }
        try {
            block("http://127.0.0.1:${server.localPort}")
        } finally {
            runCatching { server.close() }
            worker.join(1_000)
        }
    }

    @Test
    fun serviceClientCoversEndpointsAuthRefreshRetryLegacy404AndCapabilityReconnect() {
        val dir = Files.createTempDirectory("vipi-sc-test").toFile()
        try {
            val auth = testAuth(dir, "user_sc_1", "tok-initial")
            // Endpoint validation rejections
            assertThrows(IllegalArgumentException::class.java) {
                ServiceClient(auth, "user_sc_1", "http://example.com")
            }
            assertThrows(IllegalArgumentException::class.java) {
                ServiceClient(auth, "user_sc_1", "https://api.mambovipi.app/extra")
            }
            assertThrows(IllegalArgumentException::class.java) {
                ServiceClient(auth, "user_sc_1", "https://user:pass@api.mambovipi.app")
            }

            // GroupInboxProtocol matching
            val msgId = UUID.randomUUID()
            assertTrue(GroupInboxProtocol.supports("GET", "/v1/messages/pending"))
            assertTrue(GroupInboxProtocol.supports("GET", "/v1/messages/$msgId"))
            assertTrue(GroupInboxProtocol.supports("POST", "/v1/messages/$msgId/receipt"))
            assertFalse(GroupInboxProtocol.supports("DELETE", "/v1/messages/$msgId"))
            assertFalse(GroupInboxProtocol.supports("GET", "/v1/profile"))

            val device = DeviceCredential(UUID.randomUUID(), "secret-1")
            val seenAuthHeaders = mutableListOf<String?>()
            var seenGroupHeader = false
            var seenFeaturesHeader = false

            auth.qualificationExchange = {
                JSONObject()
                    .put("user", JSONObject().put("id", "user_sc_1"))
                    .put("access_token", "tok-refreshed")
                    .put("refresh_token", "rt-refreshed")
            }

            runLocalServer(
                handler = { method, path, headers, attempt ->
                    seenAuthHeaders += headers["authorization"]
                    if (headers["x-vipi-group-protocol"] == "2") seenGroupHeader = true
                    if (headers["x-vipi-chat-features"] == "1") seenFeaturesHeader = true
                    when {
                        path.startsWith("/v1/messages/pending") -> 200 to """{"messages":[]}"""
                        path == "/v1/empty" -> 204 to ""
                        path == "/v1/refresh-me" ->
                            if (headers["authorization"] == "Bearer tok-initial") {
                                401 to """{"error":"token_expired"}"""
                            } else {
                                200 to """{"ok":true}"""
                            }
                        path == "/v1/revoked" -> 401 to """{"error":"device_revoked"}"""
                        path == "/v1/conflict" ->
                            409 to
                                """{"error":"cooldown","next_change_at":"2027-01-01T00:00:00Z"}"""
                        path == "/v1/invitations/draft" -> 404 to """{"detail":"Not Found"}"""
                        path == "/v1/auth/magic/start" -> 404 to """{"detail":"Not Found"}"""
                        path == "/v1/auth/magic/verify" -> 404 to """{"detail":"Not Found"}"""
                        path.startsWith("/v1/media/capability/") ->
                            if (attempt == 1) null else 200 to """{"supported":true}"""
                        path == "/v1/calls/turn-credentials" ->
                            200 to
                                """{"ice_servers":[{"urls":["stun:stun.example.com:3478"]}],"ttl_seconds":300}"""
                        else -> 500 to "not-json"
                    }
                }
            ) { baseUrl ->
                val client = ServiceClient(auth, "user_sc_1", baseUrl)

                // Invalid paths rejected before network
                assertTrue(runCatching { client.request("GET", "/v2/bad") }.isFailure)
                assertTrue(runCatching { client.request("GET", "/v1/../secret") }.isFailure)
                assertTrue(runCatching { client.request("GET", "/v1/a?b=1") }.isFailure)
                assertTrue(
                    runCatching {
                        client.groupInboxRequest("GET", "/v1/profile", null, device, emptyMap())
                    }
                        .isFailure
                )

                // Capability EOF reconnect (attempt 1 drops socket -> fresh reconnect succeeds)
                val cap =
                    client.request(
                        "GET",
                        "/v1/media/capability/${UUID.randomUUID()}",
                        device = device,
                    )
                assertTrue(cap.getBoolean("supported"))

                // Group inbox request sets both X-Vipi-Group-Protocol and X-Vipi-Chat-Features
                val pending =
                    client.groupInboxRequest(
                        "GET",
                        "/v1/messages/pending",
                        null,
                        device,
                        mapOf("after" to "c1"),
                    )
                assertEquals(0, pending.getJSONArray("messages").length())
                assertTrue(seenGroupHeader)
                assertTrue(seenFeaturesHeader)

                // 204 empty response
                assertEquals(0, client.request("DELETE", "/v1/empty").length())

                // Refreshable 401 automatically retries once with refreshed token
                assertTrue(client.request("POST", "/v1/refresh-me").getBoolean("ok"))
                assertTrue(seenAuthHeaders.contains("Bearer tok-refreshed"))

                // Non-refreshable 401 fails immediately with ServiceFailure
                val revoked =
                    runCatching { client.request("GET", "/v1/revoked") }.exceptionOrNull()
                        as ServiceFailure
                assertEquals(401, revoked.status)
                assertEquals("device_revoked", revoked.code)

                // Structured 409 preserves nextChangeAt
                val conflict =
                    runCatching { client.request("POST", "/v1/conflict", JSONObject().put("a", 1)) }
                        .exceptionOrNull() as ServiceFailure
                assertEquals(409, conflict.status)
                assertEquals("2027-01-01T00:00:00Z", conflict.nextChangeAt)

                // Legacy FastAPI 404 translations
                val draftErr =
                    runCatching { client.draftInvitation() }.exceptionOrNull() as ServiceFailure
                assertEquals("invitation_endpoint_missing", draftErr.code)
                val magicStartErr =
                    runCatching { client.startMagicAuth("Maya@Example.com") }.exceptionOrNull()
                        as ServiceFailure
                assertEquals("magic_auth_unavailable", magicStartErr.code)
                val magicVerifyErr =
                    runCatching { client.verifyMagicAuth("Maya@Example.com", "123456") }
                        .exceptionOrNull() as ServiceFailure
                assertEquals("magic_auth_unavailable", magicVerifyErr.code)

                // Unparseable 500 body falls back to service_unavailable
                val err500 =
                    runCatching { client.request("GET", "/v1/boom") }.exceptionOrNull()
                        as ServiceFailure
                assertEquals(500, err500.status)
                assertEquals("service_unavailable", err500.code)

                // TURN helper
                val turn = client.fetchTurnCredentials(device)
                assertEquals(300, turn.ttlSeconds)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun chatFeaturesCoversLinksSafeLinkSnippetWriteWireAndParseEdgeCases() {
        // Link extraction & trailing punctuation/brackets balancing
        val extracted =
            ChatFeatures.links(
                    "See (https://example.com/a_(b)). Also [https://example.org/x], http://bad.com, https://127.0.0.1/x!"
                )
                .toList()
        assertEquals(listOf("https://example.com/a_(b)", "https://example.org/x"), extracted)

        // safeLink rejections
        for (bad in
            listOf(
                "http://example.com/path",
                "https://example.com/" + "a".repeat(2050),
                "https://user:pass@example.com/",
                "https://foo@example.com/",
                "https://example.com:8443/path",
                "https://localhost/path",
                "https://host.local/path",
                "https://host.internal/path",
                "https://host.onion/path",
                "https://192.168.1.1/path",
                "https://[::1]/path",
                "https://example.com/a\nb",
            )) {
            assertNull("Expected safeLink rejection for $bad", ChatFeatures.safeLink(bad))
        }
        assertNotNull(ChatFeatures.safeLink("https://example.com/guide"))

        // Multi-byte UTF-8 snippet truncation at <= 512 bytes
        val longEmoji = "🍣".repeat(200) // 4 bytes each = 800 bytes
        val snip = ChatFeatures.snippet(longEmoji)
        assertTrue(snip.toByteArray(Charsets.UTF_8).size <= 512)
        assertEquals(128, snip.codePointCount(0, snip.length))

        // writeWire progressive trimming when payload exceeds 62KB
        val hugeThumb = "A".repeat(61_500)
        val previewFeatures =
            ChatFeatures(
                reply = MessageQuote(UUID.randomUUID(), UUID.randomUUID(), "text", "Short"),
                preview = LinkSnapshot("https://example.com/a", "Title", thumbnail = hugeThumb),
            )
        val wire1 = JSONObject().put("text", "A".repeat(1_000))
        previewFeatures.writeWire(wire1)
        val cf1 = wire1.getJSONObject("chat_features")
        assertFalse(cf1.getJSONObject("link_preview").has("thumbnail_jpeg"))

        // If still > 62KB without thumbnail, drop link_preview completely while keeping reply
        val wire2 = JSONObject().put("text", "B".repeat(61_980))
        previewFeatures.writeWire(wire2)
        assertFalse(wire2.optJSONObject("chat_features")?.has("link_preview") == true)

        // Oversized collabObj dropped by writeWire
        val bigCollab =
            CollabWireObject(
                id = UUID.randomUUID().toString(),
                kind = CollabKind.CHECKLIST,
                op = CollabOp.CREATE,
                hlc = CollabHlc(1000L, 0, "11111111"),
                title = "Big",
                fields =
                    mapOf(
                        "blob" to
                            CollabLwwRegister(
                                CollabJsonValue.Str("X".repeat(63_000)),
                                CollabHlc(1000L, 0, "11111111"),
                            )
                    ),
            )
        val wire3 = JSONObject().put("text", "hi")
        ChatFeatures(collabObj = bigCollab).writeWire(wire3)
        assertFalse(wire3.has(CollabWireObject.FIELD_NAME))

        // Invalid reply kind / link URL not in text / blank title safely ignored
        val badReplyAndPreview =
            JSONObject()
                .put(
                    "chat_features",
                    JSONObject()
                        .put("version", 1)
                        .put(
                            "reply",
                            JSONObject()
                                .put("message_id", UUID.randomUUID().toString())
                                .put("sender_id", UUID.randomUUID().toString())
                                .put("kind", "unknown_kind")
                                .put("excerpt", "hi"),
                        )
                        .put(
                            "link_preview",
                            JSONObject()
                                .put("url", "https://not-in-text.example.com/x")
                                .put("title", "Preview"),
                        ),
                )
        val parsedBad = ChatFeatures.parse(badReplyAndPreview, "No links here")
        assertNull(parsedBad.reply)
        assertNull(parsedBad.preview)
    }

    @Test
    fun mediaManifestAndHistoryBackupCodecAndGroupPendingControlValidateStrictly() {
        val sha = "a".repeat(64)
        val orig = MediaPart(UUID.randomUUID(), "original", 100L, 128L, sha)
        val thumb = MediaPart(UUID.randomUUID(), "thumbnail", 50L, 78L, sha)
        val key = ByteArray(32) { it.toByte() }
        val manifest =
            AttachmentManifest(
                id = UUID.randomUUID(),
                kind = AttachmentKind.PHOTO,
                key = key,
                original = orig,
                thumbnail = thumb,
                filename = "sunset.jpg",
                contentType = "image/jpeg",
                width = 800,
                height = 600,
                durationMillis = null,
            )
        assertEquals(manifest, AttachmentManifest.parse(JSONObject(manifest.json().toString())))
        assertEquals(listOf(orig.blobId, thumb.blobId), manifest.blobIds)
        assertEquals(manifest.hashCode(), manifest.copy(key = key.copyOf()).hashCode())

        // Validation rejections on MediaPart & AttachmentManifest
        assertThrows(IllegalArgumentException::class.java) { orig.copy(role = "bad").validate() }
        assertThrows(IllegalArgumentException::class.java) {
            orig.copy(ciphertextBytes = 100L).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            orig.copy(ciphertextSHA256 = "XYZ").validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            manifest.copy(key = ByteArray(16)).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            manifest.copy(filename = "bad\u0001.jpg").validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            manifest.copy(thumbnail = orig.copy(role = "thumbnail")).validate()
        }
        assertThrows(IllegalArgumentException::class.java) { manifest.copy(width = 0).validate() }
        assertThrows(IllegalArgumentException::class.java) {
            manifest.copy(durationMillis = 200_000L).validate()
        }
        assertThrows(IllegalArgumentException::class.java) {
            AttachmentManifest.parse(JSONObject(manifest.json().toString()).put("version", 2))
        }

        // HistoryBackupCodec password & write validation
        assertFalse(HistoryBackupCodec.validPassword("short11char"))
        assertTrue(HistoryBackupCodec.validPassword("twelve-chars!"))
        assertFalse(HistoryBackupCodec.validPassword("a".repeat(1025)))

        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val backupFile = Files.createTempFile("vipi-hbc-test", ".vipibackup").toFile()
        try {
            val summary =
                HistoryBackupCodec.write(backupFile, "valid-passphrase-123", account) { emit ->
                    emit(
                        JSONObject()
                            .put("type", "peer")
                            .put("id", peer.toString())
                            .put("username", "maya_chen")
                            .put("display_name", "Maya Chen")
                    )
                    emit(
                        JSONObject()
                            .put("type", "message")
                            .put("id", msgId.toString())
                            .put("peer_id", peer.toString())
                            .put("direction", "incoming")
                            .put("sent_at_ms", 1_700_000_000_000L)
                            .put("text", "Hola Maya!")
                    )
                }
            assertEquals(HistoryBackupCodec.Summary(1, 1), summary)
            assertTrue(backupFile.length() > 56L)

            // Header, size, bad magic, and wrong-password GCM tag rejection run purely on JVM
            // (full android.util.JsonReader inspect/read runs on Pixel 6 in
            // RealVaultCollabAndCryptoDeviceTest).
            assertTrue(
                runCatching {
                    HistoryBackupCodec.read(backupFile, "wrong-passphrase-999", account)
                }
                    .isFailure
            )
            val truncatedFile = Files.createTempFile("vipi-hbc-short", ".vipibackup").toFile()
            val badMagicFile = Files.createTempFile("vipi-hbc-magic", ".vipibackup").toFile()
            try {
                truncatedFile.writeBytes(ByteArray(32))
                assertTrue(
                    runCatching {
                        HistoryBackupCodec.read(truncatedFile, "valid-passphrase-123", account)
                    }
                        .isFailure
                )
                badMagicFile.writeBytes(
                    backupFile.readBytes().apply { this[0] = (this[0].toInt() xor 0xFF).toByte() }
                )
                assertTrue(
                    runCatching {
                        HistoryBackupCodec.read(badMagicFile, "valid-passphrase-123", account)
                    }
                        .isFailure
                )
            } finally {
                truncatedFile.delete()
                badMagicFile.delete()
            }

            // Reject invalid record schemas, duplicate peers, control chars, bad username,
            // peer after message, unknown peer, bad direction, blank text, and unsupported type.
            val invalidCases: List<(emit: (JSONObject) -> Unit) -> Unit> =
                listOf(
                    { emit ->
                        emit(
                            JSONObject()
                                .put("type", "peer")
                                .put("id", account.toString())
                                .put("username", JSONObject.NULL)
                                .put("display_name", JSONObject.NULL)
                        )
                    },
                    { emit ->
                        emit(
                            JSONObject()
                                .put("type", "peer")
                                .put("id", peer.toString())
                                .put("username", "INVALID_CAPS!")
                                .put("display_name", JSONObject.NULL)
                        )
                    },
                    { emit ->
                        emit(
                            JSONObject()
                                .put("type", "peer")
                                .put("id", peer.toString())
                                .put("username", JSONObject.NULL)
                                .put("display_name", "Bad\u0007Name")
                        )
                    },
                    { emit ->
                        emit(
                            JSONObject()
                                .put("type", "message")
                                .put("id", UUID.randomUUID().toString())
                                .put("peer_id", UUID.randomUUID().toString())
                                .put("direction", "incoming")
                                .put("sent_at_ms", 1_700_000_000_000L)
                                .put("text", "Unknown peer")
                        )
                    },
                    { emit ->
                        emit(
                            JSONObject()
                                .put("type", "peer")
                                .put("id", peer.toString())
                                .put("username", JSONObject.NULL)
                                .put("display_name", JSONObject.NULL)
                        )
                        emit(
                            JSONObject()
                                .put("type", "message")
                                .put("id", UUID.randomUUID().toString())
                                .put("peer_id", peer.toString())
                                .put("direction", "sideways")
                                .put("sent_at_ms", 1_700_000_000_000L)
                                .put("text", "Bad dir")
                        )
                    },
                    { emit ->
                        emit(
                            JSONObject()
                                .put("type", "peer")
                                .put("id", peer.toString())
                                .put("username", JSONObject.NULL)
                                .put("display_name", JSONObject.NULL)
                        )
                        emit(
                            JSONObject()
                                .put("type", "message")
                                .put("id", UUID.randomUUID().toString())
                                .put("peer_id", peer.toString())
                                .put("direction", "outgoing")
                                .put("sent_at_ms", 1_700_000_000_000L)
                                .put("text", "   ")
                        )
                    },
                    { emit ->
                        emit(JSONObject().put("type", "unknown_future_record"))
                    },
                )
            val badDir = Files.createTempDirectory("vipi-hbc-bad-dir").toFile()
            try {
                for (badCase in invalidCases) {
                    val badFile = File(badDir, "bad-${UUID.randomUUID()}.vipibackup")
                    assertTrue(
                        runCatching {
                            HistoryBackupCodec.write(
                                badFile,
                                "valid-passphrase-123",
                                account,
                                records = badCase,
                            )
                        }
                            .isFailure
                    )
                    assertFalse("Failed backup write must not publish target", badFile.exists())
                }
                assertTrue(
                    "Failed backup write must remove all .partial files",
                    badDir.listFiles().orEmpty().isEmpty(),
                )
            } finally {
                badDir.deleteRecursively()
            }
        } finally {
            backupFile.delete()
        }

        // GroupPendingControl JSON roundtrip
        val groupId = UUID.randomUUID()
        val actor = UUID.randomUUID()
        val target = UUID.randomUUID()
        val transition =
            GroupRosterTransition(
                actor = actor,
                action = GroupControlAction.ADD,
                target = target,
                fromRevision = 1,
                toRevision = 2,
                serverEpoch = 1,
                previousMembers = listOf(GroupApprovedPerson(actor, GroupRole.OWNER)),
                members =
                    listOf(
                        GroupApprovedPerson(actor, GroupRole.OWNER),
                        GroupApprovedPerson(target, GroupRole.MEMBER),
                    ),
            )
        val pending =
            GroupPendingControl(
                id = UUID.randomUUID(),
                group = groupId,
                sender = actor,
                senderDevice = UUID.randomUUID(),
                pinnedIdentity = byteArrayOf(5, 6, 7, 8),
                transition = transition,
            )
        val parsedPending = GroupPendingControl.parse(JSONObject(pending.json().toString()))
        assertEquals(pending.id, parsedPending.id)
        assertEquals(pending.group, parsedPending.group)
        assertEquals(pending.sender, parsedPending.sender)
        assertArrayEquals(pending.pinnedIdentity, parsedPending.pinnedIdentity)
        assertEquals(pending.transition, parsedPending.transition)
    }

    @Test
    fun wave6BChatHooksAndVipiCollabStoreCoverConflictRemovedGroupAndOmittedGroupFallback() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val groupRef = ConversationRef.Group(groupId)
        val directRef = ConversationRef.Direct(peer)
        MessageRequests.accept(vault, peer)
        val now = 1_700_000_000_000L

        // Configure own payment profile so outgoing hooks attach payment_profile
        PeerPaymentProfileStore.saveOwnConfig(
            vault = vault,
            scope = co.fallsoft.vipi.chat.PaymentProfileScope.TRUSTED_CONTACTS,
            defaultCurrency = "USD",
            rails = listOf(PaymentRail(PaymentRailKind.VENMO, "my-handle", "USD", 1)),
            nowMs = now,
        )

        val splitId = UUID.randomUUID().toString()
        val split =
            TabSplitCollabCodec.createSplitObject(
                splitId = splitId,
                title = "Roadtrip",
                currency = "USD",
                totalMinor = 10_000L,
                creditorId = vault.account.toString(),
                sharesMinor = mapOf(vault.account.toString() to 5_000L, peer.toString() to 5_000L),
                groupId = groupId.toString(),
                nowMs = now,
            )
        val ping =
            CallMePayload.createRequest(
                CallMeTimingPreset.WHEN_FREE,
                CallMeUrgency.SOON,
                "Sync",
                now,
            )

        // Direct draft + queue + status + receive hooks
        val msgId = UUID.randomUUID()
        val outPayload = JSONObject().put("text", "Hi")
        vault.transaction {
            Wave6BChatHooks.onDirectSaveDraftInTransaction(
                vault,
                peer,
                ChatFeatures(collabObj = split, callMe = ping),
                now,
            )
            Wave6BChatHooks.onDirectQueuePayloadInTransaction(
                vault,
                outPayload,
                peer,
                "dev-1",
                msgId,
                ChatFeatures.EMPTY,
                now,
            )
            Wave6BChatHooks.onDirectOutgoingStatusInTransaction(vault, msgId, "delivered")
        }
        assertTrue(outPayload.has(PeerPaymentProfile.FIELD_NAME))
        assertNotNull(CallMeStore.activeForPeer(vault, peer, now + 100L))

        // Group hooks: save, prepare, delivery status, receive, release authorized
        val groupMsg =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = vault.account,
                text = "Split",
                createdAt = now,
                delivery = GroupDelivery.ACCEPTED,
                features = ChatFeatures(collabObj = split),
            )
        val gOut = JSONObject().put("text", "group")
        val gDeliveryId = UUID.randomUUID()
        vault.transaction {
            Wave6BChatHooks.onGroupSaveMessageInTransaction(vault, groupMsg)
            Wave6BChatHooks.onGroupPreparePayloadInTransaction(
                vault,
                gOut,
                groupId,
                peer,
                "dev-1",
                gDeliveryId,
                ChatFeatures.EMPTY,
                now,
            )
            Wave6BChatHooks.onGroupDeliveryStatusInTransaction(vault, gDeliveryId, "accepted")
            val roster =
                JSONObject()
                    .put("group_id", groupId.toString())
                    .put("revision", 1)
                    .put(
                        "members",
                        JSONArray()
                            .put(
                                JSONObject()
                                    .put("user_id", vault.account.toString())
                                    .put("role", "owner")
                            )
                            .put(
                                JSONObject().put("user_id", peer.toString()).put("role", "member")
                            ),
                    )
            vault.put(
                "group-approved",
                groupId.toString(),
                roster.toString().toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "group-active",
                "ids",
                JSONArray().put(groupId.toString()).toString().toByteArray(Charsets.UTF_8),
            )
        }

        // Omitted group_id DM patch falls back to mirroring into matching active group split!
        val patchNoGroupId =
            TabSplitCollabCodec.buildMarkSentPatch(
                split.copy(fields = split.fields - TabSplitCollabCodec.FIELD_GROUP_ID),
                peer.toString(),
                "venmo",
                now + 5_000L,
            )
        vault.transaction {
            Wave6BChatHooks.onDirectReceiveInTransaction(
                vault,
                peer,
                JSONObject(),
                ChatFeatures(collabObj = patchNoGroupId),
                now + 5_000L,
            )
        }
        assertEquals(
            TabSettlementState.CLAIMED_PAID,
            TabSplitCollabCodec.settlementState(
                VipiCollabStore.get(vault, groupRef, splitId)!!,
                peer.toString(),
            ),
        )

        // group-membership-conflict blocks DM->group mirroring
        val split2Id = UUID.randomUUID().toString()
        val split2 = split.copy(id = split2Id).withComputedDigest()
        VipiCollabStore.applyLocal(vault, groupRef, split2)
        vault.transaction {
            vault.put("group-membership-conflict", groupId.toString(), byteArrayOf(1))
            val patch2 =
                TabSplitCollabCodec.buildMarkSentPatch(
                    split2,
                    peer.toString(),
                    "venmo",
                    now + 6_000L,
                )
            VipiCollabStore.receiveInTransaction(vault, directRef, peer, patch2)
        }
        assertEquals(
            TabSettlementState.OPEN,
            TabSplitCollabCodec.settlementState(
                VipiCollabStore.get(vault, groupRef, split2Id)!!,
                peer.toString(),
            ),
        )

        // Removed group (missing from group-active) also blocks DM->group mirroring
        vault.transaction {
            vault.remove("group-membership-conflict", groupId.toString())
            vault.put("group-active", "ids", JSONArray().toString().toByteArray(Charsets.UTF_8))
            val patch3 =
                TabSplitCollabCodec.buildMarkSentPatch(
                    split2,
                    peer.toString(),
                    "venmo",
                    now + 7_000L,
                )
            VipiCollabStore.receiveInTransaction(vault, directRef, peer, patch3)
        }
        assertEquals(
            TabSettlementState.OPEN,
            TabSplitCollabCodec.settlementState(
                VipiCollabStore.get(vault, groupRef, split2Id)!!,
                peer.toString(),
            ),
        )

        // Block & delete & group purge hooks wipe cleanly
        assertNotNull(VipiCollabStore.findTabSplit(vault, splitId, directRef, groupId))
        assertTrue(
            VipiCollabStore.listForConversation(vault, groupRef, CollabKind.TAB_SPLIT).size >= 2
        )
        vault.transaction {
            Wave6BChatHooks.onDirectConversationDeleteInTransaction(vault, peer)
            Wave6BChatHooks.onPeerBlockedInTransaction(vault, peer)
            Wave6BChatHooks.onGroupPurgeInTransaction(vault, groupId)
        }
        assertTrue(VipiCollabStore.listForConversation(vault, groupRef).isEmpty())
        assertTrue(VipiCollabStore.listForConversation(vault, directRef).isEmpty())
    }
}
