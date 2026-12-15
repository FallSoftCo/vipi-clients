package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Asserts every canonical vector in `qa/protocol/groups-v2-vectors-v1.json` against the pure JVM
 * Kotlin Groups v2 protocol core (`co.fallsoft.vipi.groups`).
 */
class GroupsV2CoreVectorsTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) {
            "Failed to parse golden groups v2 fixture at ${file.absolutePath}"
        }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/groups-v2-vectors-v1.json"),
                File("../qa/protocol/groups-v2-vectors-v1.json"),
                File("qa/protocol/groups-v2-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing canonical groups-v2-vectors-v1.json (cwd=${File(".").absolutePath})")
    }

    private fun CollabJsonValue.Obj.obj(key: String): CollabJsonValue.Obj =
        requireNotNull(entries[key] as? CollabJsonValue.Obj) { "Missing object key '$key'" }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array key '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string key '$key'" }

    private fun CollabJsonValue.Obj.optStr(key: String): String? = entries[key]?.asStringOrNull()

    private fun CollabJsonValue.Obj.long(key: String): Long =
        requireNotNull(entries[key]?.asLongOrNull()) { "Missing long key '$key'" }

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool key '$key'" }

    private fun decodeHex(hex: String): ByteArray {
        require(hex.length % 2 == 0)
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun parseMembers(arr: List<CollabJsonValue>): List<GroupsV2Member> = arr.map { raw ->
        val m = raw as CollabJsonValue.Obj
        GroupsV2Member(m.str("user_id"), requireNotNull(GroupsV2Role.fromWire(m.str("role"))))
    }

    private fun parseRoster(obj: CollabJsonValue.Obj): GroupsV2Roster =
        GroupsV2Roster(
            groupId = obj.str("group_id"),
            epoch = obj.long("epoch").toInt(),
            revision = obj.long("revision").toInt(),
            members = parseMembers(obj.arr("members")),
            maxMembers = obj.long("max_members").toInt(),
        )

    @Test
    fun canonicalConstantsMatchGoldenVectorSpec() {
        val c = root.obj("constants")
        assertEquals(
            c.long("max_group_members_default").toInt(),
            GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT,
        )
        assertEquals(
            c.long("max_group_members_hard_cap").toInt(),
            GroupsV2Policy.MAX_GROUP_MEMBERS_HARD_CAP,
        )
        assertEquals(
            c.long("large_group_ux_threshold").toInt(),
            GroupsV2Policy.LARGE_GROUP_UX_THRESHOLD,
        )
        assertEquals(
            c.long("max_mentions_per_message").toInt(),
            GroupsV2Policy.MAX_MENTIONS_PER_MESSAGE,
        )
        assertEquals(
            c.long("max_tab_split_participants").toInt(),
            GroupsV2Policy.MAX_TAB_SPLIT_PARTICIPANTS,
        )
        assertEquals(
            c.long("max_poll_or_rsvp_actors").toInt(),
            GroupsV2Policy.MAX_POLL_OR_RSVP_ACTORS,
        )
        assertEquals(c.long("sender_key_max_age_ms"), SenderKeyRotationPolicy.MAX_KEY_AGE_MS)
        assertEquals(
            c.long("sender_key_max_messages").toInt(),
            SenderKeyRotationPolicy.MAX_MESSAGES_PER_KEY,
        )
        assertEquals(c.long("protocol_v1").toInt(), GroupProtocolNegotiation.PROTOCOL_V1)
        assertEquals(c.long("protocol_v2").toInt(), GroupProtocolNegotiation.PROTOCOL_V2)
    }

    @Test
    fun rosterHashVectorsMatchByteForByteUpTo250Members() {
        val cases = root.arr("roster_hash_vectors")
        assertEquals(3, cases.size)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val gid = c.str("group_id")
            val epoch = c.long("epoch").toInt()
            val revision = c.long("revision").toInt()
            val members = parseMembers(c.arr("members"))

            assertEquals(
                "hash b64 case=$name",
                c.str("expected_hash_b64"),
                GroupsV2RosterHash.compute(gid, epoch, revision, members),
            )
            assertEquals(
                "hash hex case=$name",
                c.str("expected_hash_hex"),
                GroupsV2RosterHash.computeHex(gid, epoch, revision, members),
            )
            // Shuffled reverse order MUST yield identical canonical roster hash.
            assertEquals(
                "reversed order case=$name",
                c.str("expected_hash_b64"),
                GroupsV2RosterHash.compute(gid, epoch, revision, members.reversed()),
            )
        }
    }

    @Test
    fun validCompactControlTransitionsVerifyAndProduceExactNextRoster() {
        val cases = root.arr("compact_control_valid_vectors")
        assertTrue(cases.size >= 8)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val currentRoster = parseRoster(c.obj("current_roster"))
            val sender = c.str("authenticated_sender")
            val control = CompactGroupControl.fromJsonObject(c.obj("control"))

            val next = GroupsV2ControlValidator.applyCompactControl(currentRoster, control, sender)
            assertEquals("nextEpoch $name", c.long("expected_next_epoch").toInt(), next.epoch)
            assertEquals("nextRev $name", c.long("expected_next_revision").toInt(), next.revision)
            assertEquals(
                "memberCount $name",
                c.long("expected_member_count").toInt(),
                next.members.size,
            )
            assertEquals(
                "nextHash $name",
                c.str("expected_next_hash_b64"),
                GroupsV2RosterHash.compute(next),
            )

            val expectedMembers = parseMembers(c.arr("expected_members"))
            assertEquals("members $name", expectedMembers, next.members)

            // Canonical JSON round-trip check
            val reparsed =
                CompactGroupControl.fromJsonObject(
                    CollabJsonValue.parse(control.toCanonicalJson()) as CollabJsonValue.Obj
                )
            assertEquals("roundtrip $name", control, reparsed)
        }
    }

    @Test
    fun invalidCompactControlsFailClosedWithExactErrors() {
        val cases = root.arr("compact_control_invalid_vectors")
        assertTrue(cases.size >= 10)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val expectedError = c.str("expected_error")
            val currentRoster = parseRoster(c.obj("current_roster"))
            val sender = c.str("authenticated_sender")
            val control = CompactGroupControl.fromJsonObject(c.obj("control"))

            try {
                GroupsV2ControlValidator.applyCompactControl(currentRoster, control, sender)
                fail("Expected GroupsV2ValidationException($expectedError) for '$name'")
            } catch (ex: GroupsV2ValidationException) {
                assertEquals("error code for '$name'", expectedError, ex.code.wire)
            }
        }
    }

    @Test
    fun bootstrapRosterPacketDecodeVerifyAndRoundTripMatchVectors() {
        val section = root.obj("bootstrap_roster_packet_vectors")
        val valid = section.arr("valid_packets")
        assertEquals(2, valid.size)

        for (raw in valid) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val zlibBytes = decodeHex(c.str("zlib_hex"))
            val fromZlib = BootstrapRosterPacket.decodeAndVerify(zlibBytes)
            assertEquals("groupId $name", c.str("expected_group_id"), fromZlib.groupId)
            assertEquals("epoch $name", c.long("expected_epoch").toInt(), fromZlib.epoch)
            assertEquals("revision $name", c.long("expected_revision").toInt(), fromZlib.revision)
            assertEquals(
                "keyGen $name",
                c.long("expected_key_generation").toInt(),
                fromZlib.keyGeneration,
            )
            assertEquals(
                "memberCount $name",
                c.long("expected_member_count").toInt(),
                fromZlib.members.size,
            )
            assertEquals("rosterHash $name", c.str("expected_roster_hash"), fromZlib.rosterHash)
            assertEquals("titleKey $name", c.optStr("expected_title_key_b64"), fromZlib.titleKeyB64)

            val rawJson = c.optStr("raw_json")
            if (rawJson != null) {
                val fromRaw =
                    BootstrapRosterPacket.decodeAndVerify(rawJson.toByteArray(Charsets.UTF_8))
                assertEquals("raw==zlib $name", fromRaw, fromZlib)
                assertEquals(
                    "canonical raw $name",
                    rawJson,
                    fromRaw.encodeRaw().toString(Charsets.UTF_8),
                )
            }

            // Re-encode with Kotlin zlib and re-decode cleanly.
            val roundTripped = BootstrapRosterPacket.decodeAndVerify(fromZlib.encodeZlib())
            assertEquals("zlib roundtrip $name", fromZlib, roundTripped)
        }

        val invalid = section.arr("invalid_packets")
        assertTrue(invalid.size >= 3)
        for (raw in invalid) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val expectedError = c.str("expected_error")
            try {
                BootstrapRosterPacket.decodeAndVerify(decodeHex(c.str("payload_hex")))
                fail("Expected BootstrapRosterPacket failure($expectedError) for '$name'")
            } catch (ex: GroupsV2ValidationException) {
                assertEquals("bootstrap error for '$name'", expectedError, ex.code.wire)
            }
        }
    }

    @Test
    fun policyThresholdsSenderKeyRotationAndProtocolNegotiationMatchVectors() {
        val policyCases = root.arr("policy_threshold_vectors")
        assertTrue(policyCases.size >= 8)
        for (raw in policyCases) {
            val c = raw as CollabJsonValue.Obj
            val count = c.long("member_count").toInt()
            val b = GroupsV2Policy.behaviorFor(count)
            assertEquals("isLargeGroup($count)", c.bool("is_large_group"), b.isLargeGroup)
            assertEquals(
                "readReceipts($count)",
                c.bool("per_member_read_receipts_enabled"),
                b.perMemberReadReceiptsEnabled,
            )
            assertEquals(
                "deliveryReceipts($count)",
                c.bool("per_member_delivery_receipts_enabled"),
                b.perMemberDeliveryReceiptsEnabled,
            )
            assertEquals(
                "typing($count)",
                c.bool("typing_indicators_enabled"),
                b.typingIndicatorsEnabled,
            )
            assertEquals("pushLevel($count)", c.str("default_push_level"), b.defaultPushLevel.wire)
            assertEquals(
                "thumbFirst($count)",
                c.bool("require_thumbnail_first_media"),
                b.requireThumbnailFirstMedia,
            )
            assertEquals(
                "maxMentions($count)",
                c.long("max_mentions_per_message").toInt(),
                b.maxMentionsPerMessage,
            )
            assertEquals(
                "maxTabSplit($count)",
                c.long("max_tab_split_participants").toInt(),
                b.maxTabSplitParticipants,
            )
            assertEquals(
                "maxPollRsvp($count)",
                c.long("max_poll_or_rsvp_actors").toInt(),
                b.maxPollOrRsvpActors,
            )
            assertEquals(
                "autoplay($count)",
                c.bool("continuous_tts_autoplay_allowed"),
                b.continuousTtsAutoplayAllowed,
            )
            assertEquals("ringAll($count)", c.bool("ring_all_on_voice_call"), b.ringAllOnVoiceCall)
            assertEquals(
                "paymentProfile($count)",
                c.bool("broadcast_payment_profile"),
                b.broadcastPaymentProfile,
            )
        }

        assertTrue(GroupsV2Policy.isValidMemberLimit(250))
        assertTrue(GroupsV2Policy.isValidMemberLimit(500))
        assertFalse(GroupsV2Policy.isValidMemberLimit(1))
        assertFalse(GroupsV2Policy.isValidMemberLimit(501))
        assertTrue(GroupsV2Policy.isValidMentionCount(10))
        assertFalse(GroupsV2Policy.isValidMentionCount(11))
        assertTrue(GroupsV2Policy.isValidTabSplitParticipants(32))
        assertFalse(GroupsV2Policy.isValidTabSplitParticipants(33))
        assertTrue(GroupsV2Policy.isValidPollOrRsvpActors(500))
        assertFalse(GroupsV2Policy.isValidPollOrRsvpActors(501))
        assertEquals(GroupPushLevel.ALL, GroupPushLevel.fromWire("all"))
        assertEquals(GroupPushLevel.MENTIONS, GroupPushLevel.fromWire("mentions"))
        assertEquals(GroupPushLevel.MUTED, GroupPushLevel.fromWire("muted"))
        assertNull(GroupPushLevel.fromWire("loud"))

        val rotCases = root.arr("sender_key_rotation_vectors")
        assertTrue(rotCases.size >= 6)
        for (raw in rotCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val stObj = c.obj("state")
            val state =
                SenderKeyRotationState(
                    keyGeneration = stObj.long("key_generation").toInt(),
                    serverKeyGeneration = stObj.long("server_key_generation").toInt(),
                    createdAtMs = stObj.long("created_at_ms"),
                    messagesSent = stObj.long("messages_sent").toInt(),
                    memberRemovedSinceLastSend = stObj.bool("member_removed_since_last_send"),
                    deviceReplaced = stObj.bool("device_replaced"),
                )
            val decision = SenderKeyRotationPolicy.evaluate(state, c.long("now_ms"))
            assertEquals("mustRotate $name", c.bool("expected_must_rotate"), decision.mustRotate)
            val expectedReasons = c.arr("expected_reasons").map { it.asStringOrNull()!! }
            assertEquals("reasons $name", expectedReasons, decision.reasons.map { it.wire })
        }

        val negCases = root.arr("protocol_negotiation_vectors")
        assertTrue(negCases.size >= 5)
        for (raw in negCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val versions = c.arr("active_device_versions").map { it.asLongOrNull()!!.toInt() }
            val dec =
                GroupProtocolNegotiation.evaluateUpgrade(
                    c.long("current_version").toInt(),
                    versions,
                )
            assertEquals("eligible $name", c.bool("expected_eligible"), dec.eligibleForUpgrade)
            assertEquals(
                "target $name",
                c.long("expected_target_version").toInt(),
                dec.targetVersion,
            )
            assertEquals(
                "blocking $name",
                c.long("expected_blocking_count").toInt(),
                dec.blockingDeviceCount,
            )
        }
        assertTrue(GroupProtocolNegotiation.isValidTransition(1, 2))
        assertTrue(GroupProtocolNegotiation.isValidTransition(2, 2))
        assertFalse(GroupProtocolNegotiation.isValidTransition(2, 1))
    }
}
