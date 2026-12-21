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
                GroupsV2RosterHash.compute(gid, revision, members),
            )
            assertEquals(
                "hash hex case=$name",
                c.str("expected_hash_hex"),
                GroupsV2RosterHash.computeHex(gid, revision, members),
            )
            // Mutable server epoch MUST NOT alter canonical roster_hash.
            assertEquals(
                "epoch-compat case=$name",
                c.str("expected_hash_b64"),
                GroupsV2RosterHash.compute(gid, epoch, revision, members),
            )
            assertEquals(
                "epoch-bumped invariance case=$name",
                c.str("expected_hash_b64"),
                GroupsV2RosterHash.compute(gid, epoch + 99, revision, members),
            )
            assertEquals(
                "roster epoch invariance case=$name",
                c.str("expected_hash_b64"),
                GroupsV2RosterHash.compute(GroupsV2Roster(gid, epoch + 42, revision, members)),
            )
            // Shuffled reverse order MUST yield identical canonical roster hash.
            assertEquals(
                "reversed order case=$name",
                c.str("expected_hash_b64"),
                GroupsV2RosterHash.compute(gid, revision, members.reversed()),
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
            val envelopeEpoch = c.entries["envelope_epoch"]?.asLongOrNull()?.toInt()

            val next =
                GroupsV2ControlValidator.applyCompactControl(
                    currentRoster,
                    control,
                    sender,
                    envelopeEpoch = envelopeEpoch,
                )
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
            val envelopeEpoch = c.entries["envelope_epoch"]?.asLongOrNull()?.toInt()

            try {
                GroupsV2ControlValidator.applyCompactControl(
                    currentRoster,
                    control,
                    sender,
                    envelopeEpoch = envelopeEpoch,
                )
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

    @Test
    fun skdmPayloadVectorsMatchByteForByteAndRejectTampered() {
        val section = root.obj("skdm_payload_vectors")
        assertEquals(GroupV2SKDMPayload.WIRE_KIND, section.str("wire_kind"))

        val valid = section.arr("valid_payloads")
        assertTrue(valid.size >= 3)
        for (raw in valid) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val inputJson = c.optStr("input_json") ?: c.str("canonical_json")
            val canonicalJson = c.str("canonical_json")
            val exp = c.obj("expected")

            val decoded = GroupV2SKDMPayload.decode(inputJson.toByteArray(Charsets.UTF_8))
            assertEquals("groupId $name", exp.str("group_id"), decoded.groupId)
            assertEquals("distId $name", exp.str("distribution_id"), decoded.distributionId)
            assertEquals("senderId $name", exp.str("sender_id"), decoded.senderId)
            assertEquals(
                "senderDeviceId $name",
                exp.str("sender_device_id"),
                decoded.senderDeviceId,
            )
            assertEquals("keyGen $name", exp.long("key_generation").toInt(), decoded.keyGeneration)
            assertEquals("skdmB64 $name", exp.str("skdm_b64"), decoded.skdmB64)
            assertEquals(
                "bootstrap $name",
                exp.optStr("bootstrap_roster_zlib"),
                decoded.bootstrapRosterZlib,
            )
            assertTrue("skdmBytes non-empty $name", decoded.skdmBytes().isNotEmpty())
            if (decoded.bootstrapRosterZlib != null) {
                val bsBytes = decoded.bootstrapRosterZlibBytes()!!
                val bsPacket = BootstrapRosterPacket.decodeAndVerify(bsBytes)
                assertEquals(decoded.groupId, bsPacket.groupId)
            } else {
                assertNull(decoded.bootstrapRosterZlibBytes())
            }

            // Re-encoding MUST match canonical JSON byte-for-byte.
            assertEquals("canonical encode $name", canonicalJson, decoded.encodeJson())
            assertEquals(
                "bytes roundtrip $name",
                decoded,
                GroupV2SKDMPayload.decode(decoded.encode()),
            )
        }

        val invalid = section.arr("invalid_payloads")
        assertTrue(invalid.size >= 10)
        for (raw in invalid) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val expectedError = c.str("expected_error")
            try {
                GroupV2SKDMPayload.decode(c.str("raw_json").toByteArray(Charsets.UTF_8))
                fail("Expected GroupV2SKDMPayload failure($expectedError) for '$name'")
            } catch (ex: GroupsV2ValidationException) {
                assertEquals("skdm error for '$name'", expectedError, ex.code.wire)
            }
        }

        // Encode-side strict validation (uppercase UUID normalizes; mismatch/bad keyGen rejected).
        val upper =
            GroupV2SKDMPayload(
                groupId = "10000000-0000-4000-8000-000000000001".uppercase(),
                distributionId = "10000000-0000-4000-8000-000000000001",
                senderId = "AAAAAAAA-0000-4000-8000-000000000001",
                senderDeviceId = "A1A1A1A1-0000-4000-8000-000000000011",
                keyGeneration = 1,
                skdmB64 = "AQIDBA==",
            )
        val decodedUpper = GroupV2SKDMPayload.decode(upper.encode())
        assertEquals("10000000-0000-4000-8000-000000000001", decodedUpper.groupId)
        assertEquals("aaaaaaaa-0000-4000-8000-000000000001", decodedUpper.senderId)

        try {
            upper.copy(distributionId = "20000000-0000-4000-8000-000000000002").encode()
            fail("Expected encode rejection for distribution_id != group_id")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals("distribution_id_mismatch", ex.code.wire)
        }
        try {
            upper.copy(keyGeneration = 0).encode()
            fail("Expected encode rejection for key_generation < 1")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals("invalid_key_generation", ex.code.wire)
        }
        try {
            upper.copy(skdmB64 = "").encode()
            fail("Expected encode rejection for empty skdm_b64")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals("invalid_skdm", ex.code.wire)
        }
    }

    @Test
    fun broadcastPayloadVectorsMatchByteForByteAndRejectTampered() {
        val section = root.obj("broadcast_payload_vectors")
        assertEquals(GroupV2BroadcastPayload.WIRE_KIND, section.str("wire_kind"))

        val valid = section.arr("valid_payloads")
        assertTrue(valid.size >= 5)
        for (raw in valid) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val canonicalJson = c.str("canonical_json")
            val exp = c.obj("expected")

            val decoded = GroupV2BroadcastPayload.decode(canonicalJson.toByteArray(Charsets.UTF_8))
            assertEquals("messageId $name", exp.str("message_id"), decoded.messageId)
            assertEquals("groupId $name", exp.str("group_id"), decoded.groupId)
            assertEquals("senderId $name", exp.str("sender_id"), decoded.senderId)
            assertEquals(
                "senderDeviceId $name",
                exp.str("sender_device_id"),
                decoded.senderDeviceId,
            )
            assertEquals("epoch $name", exp.long("epoch").toInt(), decoded.epoch)
            assertEquals(
                "membershipRevision $name",
                exp.long("membership_revision").toInt(),
                decoded.membershipRevision,
            )
            assertEquals("createdAtMs $name", exp.long("created_at_ms"), decoded.createdAtMs)
            assertEquals("text $name", exp.str("text"), decoded.text)
            assertEquals("attachment $name", exp.optStr("attachment_json"), decoded.attachmentJson)
            assertEquals(
                "chatFeatures $name",
                exp.optStr("chat_features_json"),
                decoded.chatFeaturesJson,
            )
            assertEquals("collabObj $name", exp.optStr("collab_obj_json"), decoded.collabObjJson)
            assertEquals(
                "paymentProfile $name",
                exp.optStr("payment_profile_json"),
                decoded.paymentProfileJson,
            )
            assertEquals(
                "paymentRequest $name",
                exp.optStr("payment_request_json"),
                decoded.paymentRequestJson,
            )
            assertEquals("callMe $name", exp.optStr("call_me_json"), decoded.callMeJson)

            // Re-encoding MUST match canonical JSON byte-for-byte with zero spurious keys.
            assertEquals("canonical encode $name", canonicalJson, decoded.encodeJson())
            assertEquals(
                "bytes roundtrip $name",
                decoded,
                GroupV2BroadcastPayload.decode(decoded.encode()),
            )
        }

        val invalid = section.arr("invalid_payloads")
        assertTrue(invalid.size >= 11)
        for (raw in invalid) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val expectedError = c.str("expected_error")
            try {
                GroupV2BroadcastPayload.decode(c.str("raw_json").toByteArray(Charsets.UTF_8))
                fail("Expected GroupV2BroadcastPayload failure($expectedError) for '$name'")
            } catch (ex: GroupsV2ValidationException) {
                assertEquals("broadcast error for '$name'", expectedError, ex.code.wire)
            }
        }

        // Encode-side strict validation.
        val sample =
            GroupV2BroadcastPayload(
                messageId = "55555555-0000-4000-8000-000000000001",
                groupId = "10000000-0000-4000-8000-000000000001",
                senderId = "aaaaaaaa-0000-4000-8000-000000000001",
                senderDeviceId = "a1a1a1a1-0000-4000-8000-000000000011",
                epoch = 0,
                membershipRevision = 1,
                createdAtMs = 0L,
                text = "hi",
            )
        assertEquals(sample, GroupV2BroadcastPayload.decode(sample.encode()))
        try {
            sample.copy(text = "").encode()
            fail("Expected encode rejection for empty content")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals("empty_content", ex.code.wire)
        }
        try {
            sample.copy(chatFeaturesJson = "[1,2,3]").encode()
            fail("Expected encode rejection for non-object chat_features")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals("invalid_json", ex.code.wire)
        }
    }

    @Test
    fun groupMediaGrantVectorsEnforceAttachmentValidationAndHistoryIsolation() {
        val section = root.obj("group_media_grant_vectors")
        assertEquals(
            section.long("broadcast_grant_ttl_ms"),
            GroupMediaGrantPolicy.BROADCAST_GRANT_TTL_MS,
        )

        val attachCases = section.arr("broadcast_attachment_validation")
        assertTrue(attachCases.size >= 8)
        for (raw in attachCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val attachmentIds = c.arr("attachment_ids").map { it.asStringOrNull()!! }
            val blobStatesObj = c.obj("blob_states")
            val blobStates =
                blobStatesObj.entries.mapValues { (_, v) ->
                    requireNotNull(GroupMediaBlobState.fromWire(v.asStringOrNull()!!))
                }
            val res =
                GroupMediaGrantPolicy.validateBroadcastAttachments(
                    attachmentIds = attachmentIds,
                    mediaEnabled = c.bool("media_enabled"),
                    mediaDraining = c.bool("media_draining"),
                    blobStatesById = blobStates,
                )
            assertEquals("valid $name", c.bool("expected_valid"), res.valid)
            assertEquals("status $name", c.long("expected_http_status").toInt(), res.httpStatus)
            assertEquals("error $name", c.optStr("expected_error"), res.errorCode)
            val expectedIds = c.arr("expected_canonical_blob_ids").map { it.asStringOrNull()!! }
            assertEquals("canonicalIds $name", expectedIds, res.canonicalBlobIds)
        }

        val dlCases = section.arr("download_authorization")
        assertTrue(dlCases.size >= 10)
        for (raw in dlCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val reqObj = c.obj("request")
            val grantObj = reqObj.entries["group_grant"] as? CollabJsonValue.Obj
            val grant = grantObj?.let { g ->
                GroupMediaGrantRecord(
                    blobId = g.str("blob_id"),
                    groupId = g.str("group_id"),
                    epochFloor = g.long("epoch_floor").toInt(),
                    expiresAtMs = g.long("expires_at_ms"),
                )
            }
            val req =
                GroupMediaDownloadRequest(
                    blobExists = reqObj.bool("blob_exists"),
                    blobState =
                        requireNotNull(GroupMediaBlobState.fromWire(reqObj.str("blob_state"))),
                    blobExpiresAtMs = reqObj.long("blob_expires_at_ms"),
                    ownerId = reqObj.str("owner_id"),
                    ownerDeviceId = reqObj.str("owner_device_id"),
                    ownerDeletedOrSuspended = reqObj.bool("owner_deleted_or_suspended"),
                    requesterId = reqObj.str("requester_id"),
                    requesterDeviceId = reqObj.str("requester_device_id"),
                    blockedBetweenOwnerAndRequester =
                        reqObj.bool("blocked_between_owner_and_requester"),
                    groupGrant = grant,
                    groupActive = reqObj.bool("group_active"),
                    requesterIsActiveMember = reqObj.bool("requester_is_active_member"),
                    requesterJoinedEpoch =
                        reqObj.entries["requester_joined_epoch"]?.asLongOrNull()?.toInt(),
                    nowMs = reqObj.long("now_ms"),
                )
            val decision = GroupMediaGrantPolicy.evaluateDownload(req)
            assertEquals("allowed $name", c.bool("expected_allowed"), decision.allowed)
            assertEquals(
                "status $name",
                c.long("expected_http_status").toInt(),
                decision.httpStatus,
            )
            assertEquals("error $name", c.optStr("expected_error"), decision.errorCode)
        }
    }

    @Test
    fun zipBombAndOversizedRawJsonBootstrapPacketsAreRejected() {
        val section = root.obj("zip_bomb_vectors")
        assertEquals(
            BootstrapRosterPacket.MAX_DECOMPRESSED_BYTES.toLong(),
            section.long("max_decompressed_bytes"),
        )
        val bombs = section.arr("compressed_bombs")
        assertTrue(bombs.size >= 2)
        for (raw in bombs) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val expectedError = c.str("expected_error")
            val payload = decodeHex(c.str("payload_hex"))
            assertTrue(
                "bomb $name must inflate beyond cap",
                c.long("decompressed_bytes") > BootstrapRosterPacket.MAX_DECOMPRESSED_BYTES,
            )
            try {
                BootstrapRosterPacket.decodeAndVerify(payload)
                fail("Expected zip bomb rejection($expectedError) for '$name'")
            } catch (ex: GroupsV2ValidationException) {
                assertEquals("zip bomb error for '$name'", expectedError, ex.code.wire)
            }
        }

        val rawSpec = section.obj("raw_json_oversized")
        val fillChar = rawSpec.str("fill_char")[0]
        val fillCount = rawSpec.long("fill_count").toInt()
        val rawOversized =
            (rawSpec.str("prefix") + fillChar.toString().repeat(fillCount) + rawSpec.str("suffix"))
                .toByteArray(Charsets.UTF_8)
        assertEquals(rawSpec.long("total_bytes").toInt(), rawOversized.size)
        try {
            BootstrapRosterPacket.decodeAndVerify(rawOversized)
            fail("Expected oversized raw JSON bootstrap rejection")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals(rawSpec.str("expected_error"), ex.code.wire)
        }
    }

    @Test
    fun booleanTypeConfusionVectorsRejectedInBootstrapAndCompactControls() {
        val section = root.obj("boolean_type_confusion_vectors")

        val bsCases = section.arr("bootstrap_packet_cases")
        assertTrue(bsCases.size >= 5)
        for (raw in bsCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val expectedError = c.str("expected_error")
            try {
                BootstrapRosterPacket.decodeAndVerify(c.str("raw_json").toByteArray(Charsets.UTF_8))
                fail("Expected bootstrap type-confusion rejection($expectedError) for '$name'")
            } catch (ex: GroupsV2ValidationException) {
                assertEquals("bootstrap confusion error '$name'", expectedError, ex.code.wire)
            }
        }

        val ctrlCases = section.arr("compact_control_cases")
        assertTrue(ctrlCases.size >= 7)
        for (raw in ctrlCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val expectedError = c.str("expected_error")
            val obj = CollabJsonValue.parse(c.str("raw_json")) as CollabJsonValue.Obj
            try {
                CompactGroupControl.fromJsonObject(obj)
                fail("Expected control type-confusion rejection($expectedError) for '$name'")
            } catch (ex: GroupsV2ValidationException) {
                assertEquals("control confusion error '$name'", expectedError, ex.code.wire)
            }
        }
    }

    @Test
    fun forwardCompatUnknownFieldsVectorsMatchCanonicalContract() {
        val section = root.obj("forward_compat_unknown_fields_vectors")

        val skdmCase = section.obj("skdm_valid_with_unknown_fields")
        val decodedSkdm =
            GroupV2SKDMPayload.decode(skdmCase.str("input_json").toByteArray(Charsets.UTF_8))
        assertEquals(skdmCase.str("expected_canonical_json"), decodedSkdm.encodeJson())

        val bcastCases = section.arr("broadcast_valid_with_unknown_fields")
        assertTrue(bcastCases.size >= 2)
        for (raw in bcastCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val decoded =
                GroupV2BroadcastPayload.decode(c.str("input_json").toByteArray(Charsets.UTF_8))
            assertEquals(
                "forward-compat broadcast $name",
                c.str("expected_canonical_json"),
                decoded.encodeJson(),
            )
        }

        val emptyUnknown = section.obj("broadcast_empty_text_only_unknown_structured_field")
        try {
            GroupV2BroadcastPayload.decode(emptyUnknown.str("raw_json").toByteArray(Charsets.UTF_8))
            fail("Expected empty_content rejection for empty text with only unknown extension keys")
        } catch (ex: GroupsV2ValidationException) {
            assertEquals(emptyUnknown.str("expected_error"), ex.code.wire)
        }

        val ctrlCase = section.obj("compact_control_valid_with_unknown_fields")
        val nextRoster =
            GroupsV2ControlValidator.applyCompactControl(
                parseRoster(ctrlCase.obj("current_roster")),
                CompactGroupControl.fromJsonObject(ctrlCase.obj("control")),
                ctrlCase.str("authenticated_sender"),
            )
        assertEquals(ctrlCase.str("expected_next_hash_b64"), GroupsV2RosterHash.compute(nextRoster))

        val bsCase = section.obj("bootstrap_packet_valid_with_unknown_fields")
        val bsPacket =
            BootstrapRosterPacket.decodeAndVerify(
                bsCase.str("input_json").toByteArray(Charsets.UTF_8)
            )
        assertEquals(
            bsCase.str("expected_canonical_raw_json"),
            bsPacket.encodeRaw().toString(Charsets.UTF_8),
        )
    }

    @Test
    fun titleKeyEpochBindingVectorsDecodeAndCheckEpochMatch() {
        val cases = root.obj("title_key_epoch_binding_vectors").arr("cases")
        assertEquals(3, cases.size)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val packet = BootstrapRosterPacket.decodeAndVerify(decodeHex(c.str("zlib_hex")))
            assertEquals("epoch $name", c.long("packet_epoch").toInt(), packet.epoch)
            assertEquals("rosterHash $name", c.str("expected_roster_hash"), packet.rosterHash)
            assertEquals("titleKey $name", c.str("expected_title_key_b64"), packet.titleKeyB64)
            assertEquals(
                "epochMatches $name",
                c.bool("expected_epoch_matches"),
                packet.epoch == c.long("envelope_epoch").toInt(),
            )
        }
    }
}
