package co.fallsoft.vipi

import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.isPaymentRequestIdentityLocked
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.groups.BootstrapRosterPacket
import co.fallsoft.vipi.groups.BroadcastItem
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSafetyFilter
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupTitleCrypto
import co.fallsoft.vipi.groups.GroupV2BroadcastPayload
import co.fallsoft.vipi.groups.GroupsCrypto
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.GroupsV2BroadcastCodec
import co.fallsoft.vipi.groups.GroupsV2Role
import co.fallsoft.vipi.groups.PendingSkdmRequest
import co.fallsoft.vipi.groups.canonicalLowerUuid
import co.fallsoft.vipi.groups.optNonNullString
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.Base64
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RC6 Slice A6 golden-vector parity suite consuming `qa/backup/vectors.json`,
 * `qa/protocol/wire-vectors-v1.json`, and `qa/protocol/groups-v2-vectors-v1.json` directly from
 * disk (no hardcoded mirror fixtures).
 */
class A6CodecAndGroupsParityUnitTest {
    private fun loadJson(relPath: String): JSONObject {
        val candidates = listOf(File("../../$relPath"), File("../$relPath"), File(relPath))
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing fixture $relPath (cwd=${File(".").absolutePath})")
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    private val backupFixture: JSONObject by lazy { loadJson("qa/backup/vectors.json") }
    private val wireFixture: JSONObject by lazy { loadJson("qa/protocol/wire-vectors-v1.json") }
    private val gv2Fixture: JSONObject by lazy { loadJson("qa/protocol/groups-v2-vectors-v1.json") }

    private fun decodeHex(hex: String): ByteArray =
        ByteArray(hex.length / 2) { i -> hex.substring(i * 2, i * 2 + 2).toInt(16).toByte() }

    private fun cloneJson(obj: JSONObject): JSONObject = JSONObject(obj.toString())

    private fun validateBackupRecords(
        account: UUID,
        records: List<JSONObject>,
    ): List<JSONObject> {
        val validator = HistoryBackupCodec.Validation(account)
        return records.map(validator::accept)
    }

    @Test
    fun backupBoundaryCasesDisallowedCharsZwnjZwjAndStrictUsernameMatchReference() {
        val baseArr = backupFixture.getJSONArray("records")
        val base = (0 until baseArr.length()).map { cloneJson(baseArr.getJSONObject(it)) }
        val account = UUID.fromString(base[0].getString("account_id"))
        val cases = backupFixture.getJSONObject("boundary_cases").getJSONArray("cases")
        val byName =
            (0 until cases.length()).associate { i ->
                val obj = cases.getJSONObject(i)
                obj.getString("name") to obj
            }

        // 1. BiDi marks (U+200E/U+200F) in peer display_name must fail closed.
        val bidiPeer =
            cloneJson(byName.getValue("peer_display_name_bidi_marks").getJSONObject("record"))
        val bidiRecords =
            listOf(
                cloneJson(base[0]),
                bidiPeer,
                cloneJson(base[2]).put("peer_id", bidiPeer.getString("id")),
                cloneJson(base[3]).put("peer_id", bidiPeer.getString("id")),
                cloneJson(base[4]),
            )
        assertThrows(IllegalArgumentException::class.java) {
            validateBackupRecords(account, bidiRecords)
        }

        // 2. Whitespace-only display_name normalizes to null without mutating caller input.
        val blankPeer =
            cloneJson(byName.getValue("peer_display_name_whitespace_only").getJSONObject("record"))
        val blankRecords =
            listOf(
                cloneJson(base[0]),
                blankPeer,
                cloneJson(base[2]).put("peer_id", blankPeer.getString("id")),
                cloneJson(base[3]).put("peer_id", blankPeer.getString("id")),
                cloneJson(base[4]),
            )
        val normalized = validateBackupRecords(account, blankRecords)
        assertTrue(normalized[1].isNull("display_name"))
        assertEquals("   ", blankPeer.getString("display_name"))

        // 3-4. NBSP-only and NEL-only message text must be rejected.
        for (name in listOf("message_text_nbsp_only", "message_text_nel_only")) {
            val badMsg = cloneJson(byName.getValue(name).getJSONObject("record"))
            val records = base.map(::cloneJson).toMutableList().apply { this[2] = badMsg }
            assertThrows("Expected rejection for $name", IllegalArgumentException::class.java) {
                validateBackupRecords(account, records)
            }
        }

        // ZWNJ (U+200C) and ZWJ (U+200D) stay allowed in display_name.
        for (name in
            listOf(
                "می\u200cخواهم",
                "Family \uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66",
            )) {
            val records = base.map(::cloneJson)
            records[1].put("display_name", name)
            assertEquals(name, validateBackupRecords(account, records)[1].getString("display_name"))
        }

        // All 17 disallowed BiDi/C0/C1/ZWSP/BOM chars must fail closed in display_name.
        val disallowedChars =
            listOf(
                '\u2066',
                '\u2067',
                '\u2068',
                '\u2069',
                '\u202a',
                '\u202b',
                '\u202c',
                '\u202d',
                '\u202e',
                '\u200e',
                '\u200f',
                '\u061c',
                '\u200b',
                '\ufeff',
                '\u0085',
                '\u009b',
                '\u0007',
            )
        assertEquals(17, disallowedChars.size)
        for (ch in disallowedChars) {
            val records = base.map(::cloneJson)
            records[1].put("display_name", "a${ch}b")
            assertThrows(
                "Expected rejection for U+${"%04X".format(ch.code)}",
                IllegalArgumentException::class.java,
            ) {
                validateBackupRecords(account, records)
            }
        }

        // Username must NEVER coerce blank/NBSP/NEL/empty/non-string to null.
        for (badUsername in listOf<Any>("   ", " \u00a0\t ", "\u0085", "", 123)) {
            val records = base.map(::cloneJson)
            records[1].put("username", badUsername)
            assertThrows(
                "Expected strict username rejection for '$badUsername'",
                IllegalArgumentException::class.java,
            ) {
                validateBackupRecords(account, records)
            }
        }

        // Real encrypted write/read round-trip normalizes blank/NBSP/NEL display_name to null.
        val dir = Files.createTempDirectory("vipi-a6-backup").toFile()
        try {
            val password = "correct horse vipi 2026"
            for (blankName in listOf("   ", " \u00a0 ", "\u0085")) {
                val peerRow = cloneJson(base[1]).put("display_name", blankName)
                val outFile = File(dir, "blank-${blankName.hashCode()}.vipihistory")
                HistoryBackupCodec.write(outFile, password, account) { emit ->
                    emit(peerRow)
                    emit(cloneJson(base[2]))
                    emit(cloneJson(base[3]))
                }
                assertEquals(blankName, peerRow.getString("display_name"))
                val readRows = mutableListOf<JSONObject>()
                HistoryBackupCodec.read(outFile, password, account, record = readRows::add)
                assertEquals("rafiki", readRows[1].getString("username"))
                assertTrue(readRows[1].isNull("display_name"))
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun chatFeaturesBoundaryCasesAndSafeLinkRulesMatchWireVectors() {
        val boundary = wireFixture.getJSONObject("chat_features").getJSONObject("boundary_cases")

        val invalidCases = boundary.getJSONArray("invalid_feature_cases")
        assertTrue(invalidCases.length() >= 5)
        for (i in 0 until invalidCases.length()) {
            val c = invalidCases.getJSONObject(i)
            val name = c.getString("name")
            val outer = JSONObject().put("chat_features", JSONObject(c.getString("wire_json")))
            val parsed = ChatFeatures.parse(outer, c.getString("parent_text"))
            if (c.has("expected_reaction_accepted")) {
                assertNull(name, parsed.reaction)
                assertEquals(
                    name,
                    c.getBoolean("expected_is_non_timeline_event"),
                    parsed.isNonTimelineEvent,
                )
            }
            if (c.has("expected_reply_accepted")) {
                assertNull(name, parsed.reply)
            }
            if (c.has("expected_preview_accepted")) {
                assertNull(name, parsed.preview)
            }
        }

        // JSON null thumbnail_jpeg must not coerce to literal "null".
        val nullThumbOuter =
            JSONObject()
                .put(
                    "chat_features",
                    JSONObject()
                        .put("version", 1)
                        .put(
                            "link_preview",
                            JSONObject()
                                .put("url", "https://example.com/guide")
                                .put("title", "Guide")
                                .put("thumbnail_jpeg", JSONObject.NULL),
                        ),
                )
        val parsedThumb = ChatFeatures.parse(nullThumbOuter, "See https://example.com/guide")
        assertNotNull(parsedThumb.preview)
        assertNull(parsedThumb.preview?.thumbnail)

        val rejectedLinks = boundary.getJSONArray("safe_link_rejected_urls")
        assertTrue(rejectedLinks.length() >= 5)
        for (i in 0 until rejectedLinks.length()) {
            val c = rejectedLinks.getJSONObject(i)
            assertNull(c.getString("name"), ChatFeatures.safeLink(c.getString("url")))
        }
        // Additional X1/I6 parity blocks: .home, @ in authority, control char, numeric/IPv6 hosts.
        for (badUrl in
            listOf(
                "https://printer.home/status",
                "https://user@example.com/account",
                "https://example.com/\u0007path",
                "https://127.0.0.1/admin",
                "https://[::1]/admin",
            )) {
            assertNull("Expected safeLink rejection for $badUrl", ChatFeatures.safeLink(badUrl))
        }
        assertNotNull(ChatFeatures.safeLink("https://example.com/guide"))

        // Ignored reaction events must be excluded from GroupSafetyControls.reportableMessages.
        val me = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val group = UUID.randomUUID()
        val ignoredReactionMsg =
            GroupMessage(
                id = UUID.randomUUID(),
                group = group,
                epoch = 1,
                membershipRevision = 1,
                sender = peer,
                text = ChatFeatures.EVENT_BODY,
                createdAt = 1_765_670_400_000L,
                delivery = GroupDelivery.RECEIVED,
                features = ChatFeatures(ignoredReactionEvent = true),
            )
        assertTrue(
            GroupSafetyFilter.reportableMessages(listOf(ignoredReactionMsg), me, emptySet())
                .isEmpty()
        )
    }

    @Test
    fun sealedReceiptValidationRejectsUppercaseAndMalformedUuidsAndGroupContext() {
        val sr = wireFixture.getJSONObject("sealed_receipt")
        val valid = sr.getJSONArray("valid_receipts")
        for (i in 0 until valid.length()) {
            val c = valid.getJSONObject(i)
            val (state, ids) =
                MessagingCore.validateSealedReceipt(
                    JSONObject(c.getString("wire_json")),
                    UUID.fromString(c.getString("authenticated_sender_id")),
                    UUID.fromString(c.getString("recipient_account_id")),
                )
            assertEquals(c.getString("expected_target_state"), state)
            assertEquals(1, ids.size)
        }
        val invalid = sr.getJSONArray("invalid_receipts")
        assertEquals(3, invalid.length())
        for (i in 0 until invalid.length()) {
            val c = invalid.getJSONObject(i)
            assertThrows(c.getString("name"), IllegalArgumentException::class.java) {
                MessagingCore.validateSealedReceipt(
                    JSONObject(c.getString("wire_json")),
                    UUID.fromString(c.getString("authenticated_sender_id")),
                    UUID.fromString(c.getString("recipient_account_id")),
                )
            }
        }

        // Non-sealed incoming envelope carrying group context must also be rejected.
        val badNonSealed =
            JSONObject().put("cipher_type", 3).put("group_id", UUID.randomUUID().toString())
        assertThrows(IllegalArgumentException::class.java) {
            MessagingCore.requireDirectEnvelope(badNonSealed)
        }
    }

    @Test
    fun skdmRequestsBroadcastAppLayerAndTitleKeyEpochVectorsMatchContract() {
        // 1. skdm_requests_response_vectors
        val skdm = gv2Fixture.getJSONObject("skdm_requests_response_vectors")
        val validResponses = skdm.getJSONArray("valid_responses")
        for (i in 0 until validResponses.length()) {
            val c = validResponses.getJSONObject(i)
            val parsed = PendingSkdmRequest.parseResponseJson(c.getString("response_json"))
            assertEquals(c.getString("name"), c.getInt("expected_count"), parsed.size)
            if (c.getString("name") == "single_pending_skdm_request_fractional_microseconds") {
                assertEquals(
                    Instant.parse("2026-12-20T16:00:00.123456Z").toEpochMilli(),
                    parsed.single().requestedAtMs,
                )
            }
        }
        val invalidResponses = skdm.getJSONArray("invalid_responses")
        for (i in 0 until invalidResponses.length()) {
            val c = invalidResponses.getJSONObject(i)
            assertThrows(c.getString("name"), Exception::class.java) {
                PendingSkdmRequest.parseResponseJson(c.getString("response_json"))
            }
        }
        val invalidItems = skdm.getJSONArray("invalid_items")
        for (i in 0 until invalidItems.length()) {
            val c = invalidItems.getJSONObject(i)
            assertThrows(c.getString("name"), Exception::class.java) {
                PendingSkdmRequest.parse(JSONObject(c.getString("item_json")))
            }
        }
        // Uppercase requester_id and requester_device_id must also fail closed.
        for (field in listOf("requester_id", "requester_device_id")) {
            val bad =
                JSONObject()
                    .put("group_id", "10000000-0000-4000-8000-000000000001")
                    .put("requester_id", "cccccccc-0000-4000-8000-000000000003")
                    .put("requester_device_id", "c1c1c1c1-0000-4000-8000-000000000033")
                    .put("requested_at", "2026-12-20T16:00:00Z")
                    .put(field, "CCCCCCCC-0000-4000-8000-000000000003")
            assertThrows(IllegalArgumentException::class.java) { PendingSkdmRequest.parse(bad) }
        }

        // 2. broadcast_app_layer_invalid_vectors (exercised through full decodeAndVerifyBroadcast)
        val bcastInvalid = gv2Fixture.getJSONArray("broadcast_app_layer_invalid_vectors")
        assertEquals(5, bcastInvalid.length())
        for (i in 0 until bcastInvalid.length()) {
            val c = bcastInvalid.getJSONObject(i)
            val name = c.getString("name")
            val raw = c.getString("raw_json")
            val rawBytes = raw.toByteArray(Charsets.UTF_8)
            val wire = GroupV2BroadcastPayload.decode(rawBytes)
            val bcastGroup =
                GroupSnapshot(
                    id = UUID.fromString(wire.groupId),
                    title = "GV2 Parity",
                    epoch = wire.epoch,
                    state = "active",
                    members =
                        listOf(
                            GroupMember(
                                UUID.fromString(wire.senderId),
                                "Bob",
                                "bob",
                                GroupRole.OWNER,
                                1,
                                UUID.fromString(wire.senderDeviceId),
                            )
                        ),
                    invitations = emptyList(),
                    protocolVersion = 2,
                )
            val item =
                BroadcastItem(
                    seq = i.toLong() + 1L,
                    messageId = UUID.fromString(wire.messageId),
                    senderId = UUID.fromString(wire.senderId),
                    senderDeviceId = UUID.fromString(wire.senderDeviceId),
                    epoch = wire.epoch,
                    kind = "message",
                    cipherType = 7,
                    ciphertextB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 1 }),
                    attachmentIds = emptyList(),
                    silent = false,
                    createdAtMs = wire.createdAtMs,
                    expiresAt = "",
                )
            val decoded =
                GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                    group = bcastGroup,
                    item = item,
                    plaintext = rawBytes,
                    nowMs = wire.createdAtMs + 1_000L,
                )
            val parsed = decoded.message.features
            // GV1 parseIncomingGroupFeatures must match GV2 broadcast handling identically.
            val gv1FeaturePayload =
                JSONObject().also { obj ->
                    wire.chatFeaturesJson?.let { obj.put("chat_features", JSONObject(it)) }
                    wire.paymentRequestJson?.let {
                        obj.put(PaymentRequestPayload.FIELD_NAME, JSONObject(it))
                    }
                    wire.callMeJson?.let { obj.put("call_me", JSONObject(it)) }
                }
            val gv1Parsed =
                GroupsCrypto.parseIncomingGroupFeatures(
                    gv1FeaturePayload,
                    wire.text,
                    UUID.fromString(wire.senderId),
                )
            assertEquals("gv1==gv2 $name", parsed, gv1Parsed)
            when (name) {
                "invalid_reaction_event_extra_key",
                "invalid_reaction_event_zero_sequence",
                "invalid_reaction_event_control_emoji" -> {
                    assertNull(name, parsed.reaction)
                    assertTrue(name, parsed.isNonTimelineEvent)
                }
                "payment_request_creditor_id_mismatch" -> {
                    assertNull(name, parsed.paymentRequest)
                    val rawReq =
                        requireNotNull(PaymentRequestPayload.parseJson(wire.paymentRequestJson!!))
                    assertTrue(
                        isPaymentRequestIdentityLocked(
                            vault = null,
                            peer = UUID.fromString(c.getString("authenticated_sender_id")),
                            creditorId = rawReq.creditorId,
                            isDebtor = true,
                        )
                    )
                }
                "call_me_inside_group_broadcast_ignored" -> {
                    assertNotNull(name, wire.callMeJson)
                    assertNull(name, parsed.callMe)
                }
            }
        }
        // NBSP-only and NEL-only GV2 broadcast text with no attachments/features must be rejected.
        for (blankText in listOf("\u00a0", "\u0085")) {
            val blankWire =
                GroupV2BroadcastPayload(
                    messageId = "55555555-0000-4000-8000-000000000999",
                    groupId = "10000000-0000-4000-8000-000000000001",
                    senderId = "bbbbbbbb-0000-4000-8000-000000000002",
                    senderDeviceId = "b1b1b1b1-0000-4000-8000-000000000022",
                    epoch = 5,
                    membershipRevision = 10,
                    createdAtMs = 1_765_670_500_000L,
                    text = blankText,
                )
            val blankGroup =
                GroupSnapshot(
                    id = UUID.fromString(blankWire.groupId),
                    title = "Blank",
                    epoch = 5,
                    state = "active",
                    members =
                        listOf(
                            GroupMember(
                                UUID.fromString(blankWire.senderId),
                                "Bob",
                                "bob",
                                GroupRole.OWNER,
                                1,
                                UUID.fromString(blankWire.senderDeviceId),
                            )
                        ),
                    invitations = emptyList(),
                    protocolVersion = 2,
                )
            val blankItem =
                BroadcastItem(
                    seq = 99L,
                    messageId = UUID.fromString(blankWire.messageId),
                    senderId = UUID.fromString(blankWire.senderId),
                    senderDeviceId = UUID.fromString(blankWire.senderDeviceId),
                    epoch = 5,
                    kind = "message",
                    cipherType = 7,
                    ciphertextB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 1 }),
                    attachmentIds = emptyList(),
                    silent = false,
                    createdAtMs = blankWire.createdAtMs,
                    expiresAt = "",
                )
            assertThrows(IllegalArgumentException::class.java) {
                GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                    group = blankGroup,
                    item = blankItem,
                    plaintext = blankWire.encode(),
                    nowMs = blankWire.createdAtMs + 1_000L,
                )
            }
        }

        // Outgoing GV2 broadcast encoder must never emit call_me.
        val groupId = UUID.fromString("10000000-0000-4000-8000-000000000001")
        val selfId = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001")
        val vault = TestVaultStore(selfId)
        val store = GroupsStore(vault)
        val snap =
            GroupSnapshot(
                id = groupId,
                title = "Parity",
                epoch = 5,
                state = "active",
                members =
                    listOf(
                        GroupMember(selfId, "Alice", "alice", GroupRole.OWNER, 1, UUID.randomUUID())
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        val payload =
            GroupsV2BroadcastCodec.buildBroadcastPayload(
                account = selfId,
                deviceId = UUID.randomUUID(),
                store = store,
                group = snap,
                message =
                    GroupMessage(
                        id = UUID.randomUUID(),
                        group = groupId,
                        epoch = 5,
                        membershipRevision = 1,
                        sender = selfId,
                        text = "hi",
                        createdAt = 1_765_670_400_000L,
                        delivery = GroupDelivery.QUEUED,
                    ),
                approvedRevision = 1,
                nowMs = 1_765_670_400_000L,
            )
        assertNull(payload.callMeJson)

        // 3. title_key_epoch_binding_vectors against real GroupsMembership + GroupTitleCrypto
        val titleCases =
            gv2Fixture.getJSONObject("title_key_epoch_binding_vectors").getJSONArray("cases")
        assertEquals(3, titleCases.length())
        for (i in 0 until titleCases.length()) {
            val c = titleCases.getJSONObject(i)
            val name = c.getString("name")
            val packet = BootstrapRosterPacket.decodeAndVerify(decodeHex(c.getString("zlib_hex")))
            val localAccount = UUID.fromString("cccccccc-0000-4000-8000-000000000003")
            val owner = UUID.fromString("aaaaaaaa-0000-4000-8000-000000000001")
            val testVault = TestVaultStore(localAccount)
            val membership = GroupsMembership(testVault)
            val envEpoch = c.getInt("envelope_epoch")
            val serverMembers =
                packet.members.map { m ->
                    val role =
                        when (m.role) {
                            GroupsV2Role.OWNER -> GroupRole.OWNER
                            GroupsV2Role.ADMIN -> GroupRole.ADMIN
                            GroupsV2Role.MEMBER -> GroupRole.MEMBER
                        }
                    GroupMember(UUID.fromString(m.canonicalUserId), "M", "user_m", role, 1, null)
                }
            val serverGroup =
                GroupSnapshot(
                    id = UUID.fromString(packet.groupId),
                    title = "Title Test",
                    epoch = envEpoch,
                    state = "active",
                    members = serverMembers,
                    invitations = emptyList(),
                    protocolVersion = 2,
                )
            if (c.getBoolean("expected_title_key_applied")) {
                testVault.transaction {
                    membership.bootstrapFromPacketInTransaction(packet, owner, serverGroup)
                }
                val saved = GroupTitleCrypto.loadRecord(serverGroup.id, testVault)
                assertNotNull(name, saved)
                assertEquals(name, envEpoch, saved!!.epoch)
                assertArrayEquals(
                    name,
                    Base64.getDecoder().decode(c.getString("expected_title_key_b64")),
                    saved.key,
                )
            } else {
                assertThrows(name, IllegalArgumentException::class.java) {
                    testVault.transaction {
                        membership.bootstrapFromPacketInTransaction(packet, owner, serverGroup)
                    }
                }
                assertNull(name, GroupTitleCrypto.loadRecord(serverGroup.id, testVault))
            }
        }
    }

    @Test
    fun optNonNullStringCanonicalLowerUuidAndGroupSnapshotNullSafety() {
        val obj =
            JSONObject()
                .put("null_field", JSONObject.NULL)
                .put("int_field", 42)
                .put("bool_field", true)
                .put("str_field", "ok")
                .put("lower_uuid", "11111111-1111-4111-8111-111111111111")
                .put("upper_uuid", "aaaaaaaa-1111-4111-8111-111111111111".uppercase())
                .put("short_uuid", "1-2-3-4-5")

        assertNull(obj.optNonNullString("missing"))
        assertNull(obj.optNonNullString("null_field"))
        assertNull(obj.optNonNullString("int_field"))
        assertNull(obj.optNonNullString("bool_field"))
        assertEquals("ok", obj.optNonNullString("str_field"))
        assertEquals(
            UUID.fromString("11111111-1111-4111-8111-111111111111"),
            obj.canonicalLowerUuid("lower_uuid"),
        )
        assertThrows(IllegalArgumentException::class.java) { obj.canonicalLowerUuid("upper_uuid") }
        assertThrows(IllegalArgumentException::class.java) { obj.canonicalLowerUuid("short_uuid") }

        val owner = UUID.randomUUID()
        val gid = UUID.randomUUID()
        val snap =
            GroupSnapshot.parse(
                JSONObject()
                    .put("id", gid.toString())
                    .put("title", JSONObject.NULL)
                    .put("epoch", 1)
                    .put("state", JSONObject.NULL)
                    .put("encrypted_title", Base64.getEncoder().encodeToString(ByteArray(32) { 9 }))
                    .put("push_level", JSONObject.NULL)
                    .put("my_role", JSONObject.NULL)
                    .put("compact_summary", true)
                    .put("member_count", 2)
            )
        assertEquals("", snap.title)
        assertEquals("active", snap.state)
        assertEquals(32, snap.encryptedTitle?.size)
        assertNull(snap.myRole)

        val snapNullEncTitle =
            GroupSnapshot.parse(
                JSONObject()
                    .put("id", gid.toString())
                    .put("title", "Plain")
                    .put("epoch", 1)
                    .put("encrypted_title", JSONObject.NULL)
                    .put("compact_summary", true)
                    .put("member_count", 2)
            )
        assertNull(snapNullEncTitle.encryptedTitle)

        val vault = TestVaultStore(owner)
        val store = GroupsStore(vault)
        vault.transaction {
            vault.put(
                "group-preferences",
                gid.toString(),
                JSONObject().put("draft", JSONObject.NULL).toString().toByteArray(Charsets.UTF_8),
            )
        }
        assertEquals("", store.draft(gid))
        assertEquals("", store.preferences(gid).draft)
    }
}
