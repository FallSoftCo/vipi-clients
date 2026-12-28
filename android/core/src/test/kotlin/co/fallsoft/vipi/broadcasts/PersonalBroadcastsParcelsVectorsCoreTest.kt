package co.fallsoft.vipi.broadcasts

import co.fallsoft.vipi.chat.PeerTimezoneHint
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies all 100 canonical golden vectors in
 * `qa/protocol/personal-broadcasts-parcels-vectors-v1.json` (shared byte-for-byte with Swift 6
 * `PersonalBroadcastsParcelsVectorTests` and `vipi-backend` @ `723bb874`), plus edge/branch
 * invariants across wire codecs, inner payloads, ritual windows, 1:1 DM reply stubs, widget
 * snapshots, First-Friday Parcels, and account/peer erasure.
 */
class PersonalBroadcastsParcelsVectorsCoreTest {
    private val root: BroadcastJson.ObjVal by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/personal-broadcasts-parcels-vectors-v1.json"),
                File("../qa/protocol/personal-broadcasts-parcels-vectors-v1.json"),
                File("qa/protocol/personal-broadcasts-parcels-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing personal-broadcasts-parcels-vectors-v1.json")
        requireNotNull(BroadcastJson.parse(file.readText(Charsets.UTF_8)) as? BroadcastJson.ObjVal)
    }

    private fun BroadcastJson.ObjVal.str(k: String): String =
        requireNotNull(entries[k]?.strictString())

    private fun BroadcastJson.ObjVal.optStr(k: String): String? =
        when (val v = entries[k]) {
            null,
            BroadcastJson.Null -> null
            else -> requireNotNull(v.strictString())
        }

    private fun BroadcastJson.ObjVal.int(k: String): Int = requireNotNull(entries[k]?.strictInt())

    private fun BroadcastJson.ObjVal.optInt(k: String): Int? =
        when (val v = entries[k]) {
            null,
            BroadcastJson.Null -> null
            else -> requireNotNull(v.strictInt())
        }

    private fun BroadcastJson.ObjVal.long(k: String): Long =
        requireNotNull(entries[k]?.strictLong())

    private fun BroadcastJson.ObjVal.optLong(k: String): Long? =
        when (val v = entries[k]) {
            null,
            BroadcastJson.Null -> null
            else -> requireNotNull(v.strictLong())
        }

    private fun BroadcastJson.ObjVal.bool(k: String): Boolean =
        requireNotNull(entries[k]?.strictBool())

    private fun BroadcastJson.ObjVal.optBool(k: String): Boolean? = entries[k]?.strictBool()

    private fun BroadcastJson.ObjVal.arr(k: String): List<BroadcastJson> =
        (entries[k] as BroadcastJson.ArrVal).items

    private fun BroadcastJson.ObjVal.obj(k: String): BroadcastJson.ObjVal =
        entries[k] as BroadcastJson.ObjVal

    private fun patternBytes(size: Int): ByteArray =
        ByteArray(size) { i -> ((i * 31 + 7) and 0xFF).toByte() }

    private fun deterministicUuid(index: Int): String =
        "00000000-0000-4000-8000-%012x".format(index + 1)

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    @Test
    fun goldenVectorCountMeetsMinimum80AndConstantsMatchBackend723bb874() {
        val declaredTotal = root.int("total_vector_count")
        assertTrue("Expected >= 80 vectors, got $declaredTotal", declaredTotal >= 80)
        assertEquals("723bb874", root.str("backend_parity_commit"))
        val sections =
            listOf(
                "distribution_hash_cases",
                "wire_contract_cases",
                "inner_payload_cases",
                "ritual_window_and_deck_cases",
                "dm_reply_stub_cases",
                "widget_snapshot_cases",
                "parcel_unwrap_cases",
                "hygiene_erasure_cases",
            )
        assertEquals(declaredTotal, sections.sumOf { root.arr(it).size })

        val c = root.obj("constants")
        assertEquals(BroadcastsPolicy.SCHEMA_VERSION, c.int("schema_version"))
        assertEquals(
            BroadcastsPolicy.DISTRIBUTION_HASH_DOMAIN_PREFIX.toByteArray(Charsets.UTF_8).toHex(),
            c.str("distribution_hash_domain_prefix_hex"),
        )
        assertEquals(BroadcastsPolicy.MIN_TTL_SECONDS, c.int("min_ttl_seconds"))
        assertEquals(BroadcastsPolicy.MAX_TTL_SECONDS, c.int("max_ttl_seconds"))
        assertEquals(BroadcastsPolicy.MIN_CIPHERTEXT_BYTES, c.int("min_ciphertext_bytes"))
        assertEquals(BroadcastsPolicy.MAX_CIPHERTEXT_BYTES, c.int("max_ciphertext_bytes"))
        assertEquals(BroadcastsPolicy.MIN_SEALED_HEADER_BYTES, c.int("min_sealed_header_bytes"))
        assertEquals(BroadcastsPolicy.MAX_SEALED_HEADER_BYTES, c.int("max_sealed_header_bytes"))
        assertEquals(BroadcastsPolicy.MIN_CIRCLE_SLOT, c.int("min_circle_slot"))
        assertEquals(BroadcastsPolicy.MAX_CIRCLE_SLOT, c.int("max_circle_slot"))
        assertEquals(BroadcastsPolicy.MAX_RECIPIENTS, c.int("max_recipients"))
        assertEquals(BroadcastsPolicy.MAX_FETCH_LIMIT, c.int("max_fetch_limit"))
        assertEquals(BroadcastsPolicy.MAX_ACK_BATCH, c.int("max_ack_batch"))
        assertEquals(BroadcastsPolicy.MAX_STATUS_NOTE_GRAPHEMES, c.int("max_status_note_graphemes"))
        assertEquals(
            BroadcastsPolicy.MAX_VOICE_POSTCARD_DURATION_MS,
            c.long("max_voice_postcard_duration_ms"),
        )
        assertEquals(
            BroadcastsPolicy.MAX_VOICE_WAVEFORM_SAMPLES,
            c.int("max_voice_waveform_samples"),
        )
        assertEquals(BroadcastsPolicy.MAX_DM_REPLY_STUB_BYTES, c.int("max_dm_reply_stub_bytes"))
        assertEquals(BroadcastsPolicy.MORNING_START_MIN, c.int("morning_start_min"))
        assertEquals(BroadcastsPolicy.MORNING_END_MIN, c.int("morning_end_min"))
        assertEquals(BroadcastsPolicy.GOODNIGHT_START_MIN, c.int("goodnight_start_min"))
        assertEquals(BroadcastsPolicy.GOODNIGHT_END_MIN, c.int("goodnight_end_min"))
        assertEquals(
            BroadcastsPolicy.CROSS_TZ_MIN_DELTA_SECONDS,
            c.int("cross_tz_min_delta_seconds"),
        )
        assertEquals(BroadcastsPolicy.CROSS_TZ_MAX_AGE_MS, c.long("cross_tz_max_age_ms"))
        assertEquals(BroadcastsPolicy.HORIZON_TOP_ORB_LIMIT, c.int("horizon_top_orb_limit"))
        assertEquals(BroadcastsPolicy.MAX_PARCEL_CARDS, c.int("max_parcel_cards"))
        assertEquals(BroadcastsPolicy.MAX_PARCEL_CARD_SECONDS, c.int("max_parcel_card_seconds"))
        assertEquals(BroadcastsPolicy.MAX_PARCEL_TOTAL_SECONDS, c.int("max_parcel_total_seconds"))
        assertEquals(
            BroadcastsPolicy.RITUAL_MILESTONES,
            c.arr("ritual_milestones").map { requireNotNull(it.strictInt()) },
        )
        assertEquals(
            BroadcastsPolicy.LOCAL_VAULT_KINDS,
            c.arr("local_vault_kinds").mapTo(LinkedHashSet()) { requireNotNull(it.strictString()) },
        )
    }

    @Test
    fun distributionHashVectorsMatchBackendByteForByte() {
        val cases = root.arr("distribution_hash_cases")
        assertTrue(cases.isNotEmpty())
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            val distId = c.optStr("distribution_id")
            val slot = c.optInt("circle_slot")
            val actual = BroadcastsPolicy.distributionHash(distId, slot)
            assertEquals("Mismatch on $name", c.str("expected_hash"), actual)
        }
    }

    @Test
    fun wireContractSendFetchAndAckVectorsMatchAllGoldenCases() {
        val cases = root.arr("wire_contract_cases")
        assertTrue(cases.size >= 20)
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            when (val op = c.str("op")) {
                "send_request" -> verifySendWireVector(name, c)
                "fetch_response" -> verifyFetchWireVector(name, c)
                "ack_request" -> verifyAckWireVector(name, c)
                else -> error("Unknown wire op $op")
            }
        }
    }

    private fun verifySendWireVector(name: String, c: BroadcastJson.ObjVal) {
        val actorId = c.str("actor_id")
        val actorDevId = c.str("actor_device_id")
        val rawJson =
            c.optStr("raw_json")
                ?: buildSyntheticSendJson(
                    ctBytes = c.int("synthetic_ciphertext_bytes"),
                    shBytes = c.optInt("synthetic_sealed_header_bytes"),
                    recipientCount = c.int("synthetic_recipient_count"),
                )
        val decoded = BroadcastsWireCodec.decodeSendRequestJson(rawJson, actorId, actorDevId)
        if (c.bool("valid")) {
            val req = requireNotNull(decoded.valueOrNull) { "Expected valid on $name: $decoded" }
            assertTrue(req.silent)
            assertEquals(name, c.int("expected_ttl_seconds"), req.ttlSeconds)
            assertEquals(name, c.int("expected_recipient_count"), req.recipients.size)
            assertEquals(name, c.str("expected_distribution_hash"), req.computedDistributionHash)

            val encoded = BroadcastsWireCodec.encodeSendRequestJson(req)
            assertFalse(encoded.contains("\"sender_id\""))
            assertFalse(encoded.contains("\"sender_device_id\""))
            val roundTrip = BroadcastsWireCodec.decodeSendRequestJson(encoded, actorId, actorDevId)
            assertEquals(name, req, roundTrip.valueOrNull)
        } else {
            assertEquals(name, c.str("expected_error"), decoded.errorOrNull)
        }
    }

    private fun buildSyntheticSendJson(
        ctBytes: Int,
        shBytes: Int?,
        recipientCount: Int,
    ): String {
        val ctB64 = BroadcastsPolicy.encodeBase64(patternBytes(ctBytes))
        val shJson =
            shBytes?.let { BroadcastJson.StrVal(BroadcastsPolicy.encodeBase64(patternBytes(it))) }
                ?: BroadcastJson.Null
        val recs =
            (0 until recipientCount).map { idx ->
                BroadcastJson.ObjVal(
                    mapOf(
                        "recipient_id" to BroadcastJson.StrVal(deterministicUuid(idx + 100)),
                        "recipient_device_id" to
                            BroadcastJson.StrVal(deterministicUuid(idx + 5000)),
                        "sealed_header" to shJson,
                    )
                )
            }
        return BroadcastJson.ObjVal(
                mapOf(
                    "broadcast_id" to BroadcastJson.StrVal("11111111-2222-4333-8444-555555555555"),
                    "ciphertext" to BroadcastJson.StrVal(ctB64),
                    "silent" to BroadcastJson.BoolVal(true),
                    "recipients" to BroadcastJson.ArrVal(recs),
                )
            )
            .toCanonicalJson()
    }

    private fun verifyFetchWireVector(name: String, c: BroadcastJson.ObjVal) {
        val decoded = BroadcastsWireCodec.decodeFetchResponseJson(c.str("raw_json"))
        if (c.bool("valid")) {
            val page = requireNotNull(decoded.valueOrNull) { "Expected valid on $name: $decoded" }
            assertEquals(name, c.int("expected_item_count"), page.broadcasts.size)
            assertEquals(name, c.bool("expected_has_more"), page.hasMore)
            assertTrue(page.broadcasts.all { it.silent })
        } else {
            assertEquals(name, c.str("expected_error"), decoded.errorOrNull)
        }
    }

    private fun verifyAckWireVector(name: String, c: BroadcastJson.ObjVal) {
        val rawJson =
            c.optStr("raw_json")
                ?: BroadcastJson.ObjVal(
                        mapOf(
                            "broadcast_ids" to
                                BroadcastJson.ArrVal(
                                    (0 until c.int("synthetic_ack_count")).map {
                                        BroadcastJson.StrVal(deterministicUuid(it))
                                    }
                                )
                        )
                    )
                    .toCanonicalJson()
        val decoded = BroadcastsWireCodec.decodeAckRequestJson(rawJson)
        if (c.bool("valid")) {
            val req = requireNotNull(decoded.valueOrNull) { "Expected valid on $name: $decoded" }
            assertEquals(name, c.int("expected_ack_count"), req.broadcastIds.size)
            val redecoded =
                BroadcastsWireCodec.decodeAckRequestJson(
                    BroadcastsWireCodec.encodeAckRequestJson(req)
                )
            assertEquals(req, redecoded.valueOrNull)
        } else {
            assertEquals(name, c.str("expected_error"), decoded.errorOrNull)
        }
    }

    @Test
    fun innerPayloadEnvelopeAndStatusNote60GraphemeVectorsMatch() {
        val cases = root.arr("inner_payload_cases")
        assertTrue(cases.size >= 15)
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            val decoded = BroadcastsInnerCodec.decodeInnerEnvelopeJson(c.str("raw_json"))
            if (c.bool("valid")) {
                val env =
                    requireNotNull(decoded.valueOrNull) { "Expected valid on $name: $decoded" }
                assertEquals(name, c.str("expected_type"), env.content.wireType)
                c.optInt("expected_grapheme_count")?.let { expGraphemes ->
                    val note = env.content as BroadcastInnerContent.StatusNote
                    assertEquals(name, expGraphemes, note.graphemeCount)
                }
                c.optStr("expected_scene_id")?.let { expScene ->
                    val ritual = env.content as BroadcastInnerContent.GreetingRitual
                    assertEquals(name, expScene, ritual.sceneId)
                }
                if (env.content is BroadcastInnerContent.SundayDigest) {
                    assertFalse(env.content.triggersPushAlert)
                    assertEquals(0, env.content.osBadgeDelta)
                }
                val encoded = BroadcastsInnerCodec.encodeInnerEnvelopeJson(env)
                val roundTrip = BroadcastsInnerCodec.decodeInnerEnvelopeJson(encoded)
                assertEquals(name, env, roundTrip.valueOrNull)
            } else {
                assertEquals(name, c.str("expected_error"), decoded.errorOrNull)
                c.optStr("raw_for_truncate")?.let { rawText ->
                    val truncated = BroadcastsInnerCodec.truncateStatusNote(rawText)
                    assertEquals(name, c.str("expected_truncated"), truncated)
                    assertEquals(name, 60, BroadcastGraphemes.count(truncated))
                }
            }
        }
    }

    @Test
    fun ritualWindowBoundariesAndChronologicalDeckBuilderMatchGoldenVectors() {
        val cases = root.arr("ritual_window_and_deck_cases")
        assertTrue(cases.size >= 14)
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            when (c.str("kind")) {
                "minute_window" -> {
                    val actual =
                        BroadcastsDeckEngine.activeRitualWindowForMinuteOfDay(
                            c.int("minute_of_day")
                        )
                    assertEquals(name, c.str("expected_window"), actual.wireName)
                }
                "deck_build" -> verifyDeckBuildVector(name, c)
                else -> error("Unknown deck test kind")
            }
        }
    }

    private fun verifyDeckBuildVector(name: String, c: BroadcastJson.ObjVal) {
        val nowMs = c.long("now_ms")
        val localZone = c.str("local_zone_id")
        val selfUser = c.str("self_user_id")
        val blocked =
            c.arr("blocked_peer_ids").mapTo(HashSet()) { requireNotNull(it.strictString()) }
        val tzObj = c.obj("peer_timezones")
        val tzMap =
            tzObj.entries.mapValues { (_, v) ->
                PeerTimezoneHint(revision = 1_000L, tz = v.strictString())
            }
        val records = c.arr("records").map { parseVectorRecord(it as BroadcastJson.ObjVal) }

        val deck =
            BroadcastsDeckEngine.buildBroadcastDeck(
                records = records,
                nowMs = nowMs,
                localZoneId = localZone,
                blockedPeerIds = blocked,
                peerTimezoneHints = tzMap,
                selfUserId = selfUser,
            )
        assertEquals(name, c.str("expected_active_window"), deck.activeRitualWindow.wireName)
        assertEquals(
            name,
            c.arr("expected_card_ids").map { requireNotNull(it.strictString()) },
            deck.cards.map { it.cardId },
        )
        val cluster = deck.cards.filterIsInstance<BroadcastDeckCard.RitualClusterCard>()
        assertTrue(name, cluster.size <= 1)
        val clusterTotal = cluster.firstOrNull()?.totalCount ?: 0
        val abroadCount = cluster.firstOrNull()?.abroadCount ?: 0
        assertEquals(name, c.int("expected_ritual_cluster_total"), clusterTotal)
        assertEquals(name, c.int("expected_ritual_abroad_count"), abroadCount)

        assertEquals(name, c.int("expected_horizon_count"), deck.horizonPreview.count)
        assertEquals(name, c.int("expected_horizon_raw_count"), deck.horizonPreview.rawItemCount)
        assertEquals(
            name,
            c.str("expected_freshness_band"),
            deck.horizonPreview.freshnessBand.wireName,
        )
        assertTrue(deck.horizonPreview.topSenderOrbs.size <= BroadcastsPolicy.HORIZON_TOP_ORB_LIMIT)
        assertEquals(
            name,
            c.arr("expected_top_orb_senders").map { requireNotNull(it.strictString()) },
            deck.horizonPreview.topSenderOrbs.map { it.senderId },
        )
    }

    private fun parseVectorRecord(o: BroadcastJson.ObjVal): DecryptedBroadcastRecord {
        val sha = "a".repeat(64)
        val mediaId = "99999999-aaaa-4bbb-8ccc-dddddddddddd"
        val content: BroadcastInnerContent =
            when (val t = o.str("type")) {
                "circle_moment" ->
                    BroadcastInnerContent.CircleMoment(
                        mediaBlobId = mediaId,
                        mediaSha256 = sha,
                        mimeType = "image/webp",
                        widthPx = 1080,
                        heightPx = 1440,
                        caption = o.optStr("caption"),
                        thumbnailRef = "thumb.webp",
                    )
                "voice_postcard" ->
                    BroadcastInnerContent.VoicePostcard(
                        mediaBlobId = mediaId,
                        mediaSha256 = sha,
                        mimeType = "audio/ogg",
                        durationMs = o.long("duration_ms"),
                        waveformSamples = listOf(15, 50, 85, 40),
                        transcriptHint = null,
                    )
                "status_note" -> BroadcastInnerContent.StatusNote(text = o.str("text"))
                "greeting_ritual" ->
                    BroadcastInnerContent.GreetingRitual(
                        ritualKind =
                            requireNotNull(GreetingRitualKind.fromWire(o.str("ritual_kind"))),
                        sceneId = o.str("scene_id"),
                        mirrorPoseId = o.optStr("mirror_pose_id"),
                        note = o.optStr("note"),
                    )
                else -> error("Unsupported vector record type $t")
            }
        return DecryptedBroadcastRecord(
            authenticatedSenderId = o.str("sender_id"),
            senderDisplayName = o.str("sender_name"),
            senderAvatarRef = o.optStr("avatar_ref"),
            envelope =
                BroadcastInnerEnvelope(
                    broadcastId = o.str("broadcast_id"),
                    sentAtMs = o.long("sent_at_ms"),
                    expiresAtMs = o.long("expires_at_ms"),
                    audienceSubsetId = "close_friends",
                    keyEpoch = 1,
                    content = content,
                ),
            receivedAtMs = o.long("sent_at_ms") + 500L,
            isSeen = o.bool("is_seen"),
        )
    }

    @Test
    fun private1To1DmReplyStubVectorsEnforce8192ByteCapAndZeroPublicComments() {
        val cases = root.arr("dm_reply_stub_cases")
        assertTrue(cases.size >= 8)
        val sha = "b".repeat(64)
        val mediaId = "99999999-aaaa-4bbb-8ccc-dddddddddddd"
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            val decodeOnly = c.optStr("decode_only_raw_json")
            if (decodeOnly != null) {
                val res = BroadcastsDeckEngine.decodePrivateDmReplyStub(decodeOnly)
                assertEquals(name, c.str("expected_error"), res.errorOrNull)
                continue
            }
            val snippet = c.str("preview_input")
            val content: BroadcastInnerContent =
                when (c.str("broadcast_type")) {
                    "circle_moment" ->
                        BroadcastInnerContent.CircleMoment(
                            mediaId,
                            sha,
                            "image/jpeg",
                            800,
                            800,
                            snippet,
                            null,
                        )
                    "voice_postcard" ->
                        BroadcastInnerContent.VoicePostcard(
                            mediaId,
                            sha,
                            "audio/ogg",
                            15_000L,
                            listOf(20, 60, 40),
                            snippet,
                        )
                    "status_note" -> BroadcastInnerContent.StatusNote(snippet)
                    "sunday_digest" ->
                        BroadcastInnerContent.SundayDigest("2026-12-20", 4, listOf("Maya"), snippet)
                    else -> error("Unexpected broadcast_type")
                }
            val rec =
                DecryptedBroadcastRecord(
                    authenticatedSenderId = c.str("sender_id"),
                    senderDisplayName = "Peer",
                    envelope =
                        BroadcastInnerEnvelope(
                            broadcastId = "11111111-2222-4333-8444-555555555555",
                            sentAtMs = c.long("sent_at_ms"),
                            expiresAtMs = c.long("expires_at_ms"),
                            audienceSubsetId = "close_friends",
                            keyEpoch = 1,
                            content = content,
                        ),
                    receivedAtMs = c.long("sent_at_ms"),
                )
            val res =
                BroadcastsDeckEngine.buildPrivateDmReplyStub(
                    record = rec,
                    selfUserId = c.str("self_user_id"),
                    replyText = c.str("reply_text"),
                    nowMs = c.long("now_ms"),
                )
            if (c.bool("valid")) {
                val stub = requireNotNull(res.valueOrNull) { "Expected valid stub on $name: $res" }
                assertEquals("direct_1to1", stub.targetThreadKind)
                assertFalse(stub.allowsPublicComments)
                assertTrue(stub.utf8ByteLength <= BroadcastsPolicy.MAX_DM_REPLY_STUB_BYTES)
                c.optInt("expected_exact_bytes")?.let { exact ->
                    assertEquals(name, exact, stub.utf8ByteLength)
                }
                val decoded = BroadcastsDeckEngine.decodePrivateDmReplyStub(stub.toCanonicalJson())
                assertEquals(name, stub, decoded.valueOrNull)
            } else {
                assertEquals(name, c.str("expected_error"), res.errorOrNull)
            }
        }
    }

    @Test
    fun zeroVaultKeyWidgetSnapshotVectorsMatchAndRejectAllSecretLeaks() {
        val cases = root.arr("widget_snapshot_cases")
        assertTrue(cases.size >= 8)
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            val decoded =
                BroadcastsDeckEngine.decodeWidgetBroadcastSnapshot(
                    c.str("raw_json"),
                    c.long("now_ms"),
                )
            if (c.bool("valid")) {
                val snap =
                    requireNotNull(decoded.valueOrNull) { "Expected valid on $name: $decoded" }
                assertFalse(snap.containsVaultKeyMaterial)
                assertEquals(name, c.int("expected_item_count"), snap.items.size)
                assertEquals(name, c.optLong("expected_next_expiry_ms"), snap.nextExpiryAtMs)
            } else {
                assertEquals(name, c.str("expected_error"), decoded.errorOrNull)
            }
        }
    }

    @Test
    fun parcelUnwrapVectorsEnforce3CardsCap60sCapOneTapPermanentVanishAndZeroNagging() {
        val cases = root.arr("parcel_unwrap_cases")
        assertTrue(cases.size >= 12)
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            if ("first_friday_checks" in c.entries) {
                for (chkRaw in c.arr("first_friday_checks")) {
                    val chk = chkRaw as BroadcastJson.ObjVal
                    val day =
                        ParcelUnwrapEngine.firstFridayDayOfMonth(chk.int("year"), chk.int("month"))
                    assertEquals(name, chk.int("expected_day"), day)
                    assertNotNull(
                        ParcelUnwrapEngine.firstFridayUnlockEpochMs(
                            chk.int("year"),
                            chk.int("month"),
                            "America/New_York",
                        )
                    )
                }
                continue
            }
            val cards =
                c.arr("cards").map { item ->
                    val co = item as BroadcastJson.ObjVal
                    ParcelTryItCard(
                        cardId = co.str("card_id"),
                        featureSlug = co.str("feature_slug"),
                        title = co.str("title"),
                        sandboxKind = co.str("sandbox_kind"),
                        estimatedSeconds = co.int("estimated_seconds"),
                    )
                }
            val rawDef =
                ParcelDefinition(
                    parcelId = c.str("parcel_id"),
                    sequenceNumber = c.int("sequence"),
                    title = c.str("title"),
                    subtitle = c.str("subtitle"),
                    unlockAtMs = c.long("unlock_at_ms"),
                    activeUntilMs = c.long("active_until_ms"),
                    cards = cards,
                )
            val defRes = ParcelUnwrapEngine.validateDefinition(rawDef)
            if (!c.bool("valid_definition")) {
                assertEquals(name, c.str("expected_error"), defRes.errorOrNull)
                continue
            }
            val def = requireNotNull(defRes.valueOrNull) { "Expected valid def on $name: $defRes" }
            assertTrue(def.cards.size in 1..BroadcastsPolicy.MAX_PARCEL_CARDS)
            assertTrue(def.totalEstimatedSeconds <= BroadcastsPolicy.MAX_PARCEL_TOTAL_SECONDS)

            var progress = ParcelProgress(parcelId = def.parcelId)
            var stepTs = def.unlockAtMs + 1_000L
            for (actJson in c.arr("actions")) {
                val act = requireNotNull(actJson.strictString())
                progress =
                    when {
                        act == "unwrap" -> ParcelUnwrapEngine.unwrap(progress, stepTs)
                        act == "dismiss" -> ParcelUnwrapEngine.dismissOneTap(progress, stepTs)
                        act.startsWith("complete:") ->
                            ParcelUnwrapEngine.completeTryItCard(
                                def,
                                progress,
                                act.removePrefix("complete:"),
                                stepTs,
                            )
                        else -> error("Unknown parcel action $act")
                    }
                stepTs += 5_000L
            }
            val eval =
                ParcelUnwrapEngine.evaluateSlot(
                    definition = def,
                    progress = progress,
                    nowMs = c.long("now_ms"),
                    installedAtMs = c.long("installed_at_ms"),
                    hasUrgentInterruption = c.optBool("has_urgent_interruption") ?: false,
                )
            assertEquals(name, c.bool("expected_should_mount"), eval.shouldMountTransientSlot)
            assertEquals(name, c.bool("expected_permanently_vanished"), eval.isPermanentlyVanished)
            assertEquals(name, c.int("expected_os_badge_delta"), eval.osBadgeDelta)
            assertEquals(name, c.bool("expected_emits_telemetry"), eval.emitsTelemetry)
            assertEquals(name, c.bool("expected_archived_in_atlas"), eval.archivedInAtlas)
            assertFalse(eval.sendsMarketingPush)

            if (eval.isPermanentlyVanished && c.arr("actions").isNotEmpty()) {
                val laterEval =
                    ParcelUnwrapEngine.evaluateSlot(
                        definition = def,
                        progress = ParcelUnwrapEngine.unwrap(progress, c.long("now_ms") + 60_000L),
                        nowMs = c.long("now_ms") + 60_000L,
                        installedAtMs = c.long("installed_at_ms"),
                    )
                assertFalse(
                    "Permanently vanished parcel must never remount ($name)",
                    laterEval.shouldMountTransientSlot,
                )
            }
        }
    }

    @Test
    fun hygienePeerWipeAndAccountDeletionVectorsLeaveZeroResidue() {
        val cases = root.arr("hygiene_erasure_cases")
        assertEquals(4, cases.size)
        val nowMs = 1_766_660_000_000L
        for (raw in cases) {
            val c = raw as BroadcastJson.ObjVal
            val name = c.str("name")
            when (c.str("op")) {
                "wipe_peer",
                "wipe_peer_non_member_slot" -> {
                    val targetPeer = c.str("target_peer_id")
                    val survivingPeer = c.str("surviving_peer_id")
                    val initialEpoch = c.int("initial_circle_epoch")
                    val populated =
                        buildPopulatedLocalState(
                            peerA = "peer_maya",
                            peerB = survivingPeer,
                            initialEpoch = initialEpoch,
                            nowMs = nowMs,
                        )
                    val wiped = populated.wipePeer(targetPeer, nowMs)
                    assertEquals(
                        name,
                        c.bool("expected_target_residue"),
                        wiped.hasResidueForPeer(targetPeer),
                    )
                    assertEquals(
                        name,
                        c.bool("expected_surviving_residue"),
                        wiped.hasResidueForPeer(survivingPeer),
                    )
                    assertEquals(
                        name,
                        c.int("expected_rotated_circle_epoch"),
                        wiped.circleSlots.getValue(0).keyEpoch,
                    )
                    c.optInt("expected_widget_remaining_count")?.let { expCount ->
                        assertEquals(name, expCount, wiped.widgetSnapshot?.items?.size)
                    }
                }
                "wipe_account_deletion" -> {
                    val populated =
                        buildPopulatedLocalState(
                            peerA = "peer_maya",
                            peerB = "peer_sam",
                            initialEpoch = 2,
                            nowMs = nowMs,
                        )
                    assertFalse(populated.isCompletelyEmpty)
                    val wiped = populated.wipeForAccountDeletion()
                    assertEquals(name, c.bool("expected_completely_empty"), wiped.isCompletelyEmpty)
                    assertFalse(wiped.hasResidueForPeer("peer_maya"))
                    assertFalse(wiped.hasResidueForPeer("peer_sam"))
                    assertNull(wiped.widgetSnapshot)
                }
                "purge_expired" -> {
                    val populated =
                        buildPopulatedLocalState(
                            peerA = "peer_maya",
                            peerB = "peer_sam",
                            initialEpoch = 2,
                            nowMs = nowMs,
                            peerAExpiresAtMs = nowMs + 5_000L,
                            peerBExpiresAtMs = nowMs + 60_000L,
                        )
                    val purged = populated.purgeExpired(nowMs + 5_000L)
                    assertEquals(
                        name,
                        c.int("expected_remaining_payloads"),
                        purged.activePayloads.size,
                    )
                    assertEquals(
                        name,
                        c.int("expected_remaining_stubs"),
                        purged.pendingDmReplyStubs.size,
                    )
                    assertEquals(
                        name,
                        c.int("expected_remaining_widget_items"),
                        purged.widgetSnapshot?.items?.size,
                    )
                }
            }
        }
    }

    private fun buildPopulatedLocalState(
        peerA: String,
        peerB: String,
        initialEpoch: Int,
        nowMs: Long,
        peerAExpiresAtMs: Long = nowMs + 30_000L,
        peerBExpiresAtMs: Long = nowMs + 60_000L,
    ): BroadcastsLocalState {
        val bidA = "11111111-2222-4333-8444-555555555555"
        val bidB = "22222222-3333-4444-8555-666666666666"
        val recA =
            DecryptedBroadcastRecord(
                authenticatedSenderId = peerA,
                senderDisplayName = "Maya",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = bidA,
                        sentAtMs = nowMs - 120_000L,
                        expiresAtMs = peerAExpiresAtMs,
                        audienceSubsetId = "close_friends",
                        keyEpoch = initialEpoch,
                        content = BroadcastInnerContent.StatusNote("Hello from Maya"),
                    ),
                receivedAtMs = nowMs - 119_500L,
            )
        val recB =
            DecryptedBroadcastRecord(
                authenticatedSenderId = peerB,
                senderDisplayName = "Sam",
                envelope =
                    BroadcastInnerEnvelope(
                        broadcastId = bidB,
                        sentAtMs = nowMs - 110_000L,
                        expiresAtMs = peerBExpiresAtMs,
                        audienceSubsetId = "close_friends",
                        keyEpoch = initialEpoch,
                        content = BroadcastInnerContent.StatusNote("Hello from Sam"),
                    ),
                receivedAtMs = nowMs - 109_500L,
            )
        val stubA =
            BroadcastsDeckEngine.buildPrivateDmReplyStub(recA, "user_self", "Hi Maya!", nowMs)
                .valueOrNull!!
        val stubB =
            BroadcastsDeckEngine.buildPrivateDmReplyStub(recB, "user_self", "Hi Sam!", nowMs)
                .valueOrNull!!
        val ledger =
            RitualKeepsakeLedger(optedIn = true)
                .recordRitual(peerA, bidA, GreetingRitualKind.MORNING)
                .recordRitual(peerB, bidB, GreetingRitualKind.GOODNIGHT)
        val widget = BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(listOf(recA, recB), nowMs)
        val parcelDef =
            ParcelDefinition(
                parcelId = "parcel-001-demo",
                sequenceNumber = 1,
                title = "Parcel #1",
                subtitle = "Try it",
                unlockAtMs = nowMs - 10_000L,
                activeUntilMs = nowMs + 90_000L,
                cards = listOf(ParcelTryItCard("card-1", "walkie_ptt", "Walkie", "ptt", 20)),
            )
        return BroadcastsLocalState(
            activePayloads = mapOf(bidA to recA, bidB to recB),
            circleSlots =
                mapOf(
                    0 to
                        CircleSlotKeyState(
                            circleSlot = 0,
                            distributionId = "close_friends",
                            keyEpoch = initialEpoch,
                            memberPeerIds = setOf(peerA, peerB),
                        )
                ),
            peerSenderKeyDistributions =
                mapOf(peerA to setOf("d".repeat(64)), peerB to setOf("e".repeat(64))),
            peerTimezoneHints =
                mapOf(
                    peerA to PeerTimezoneHint(revision = 1L, tz = "Asia/Tokyo"),
                    peerB to PeerTimezoneHint(revision = 1L, tz = "America/New_York"),
                ),
            blockedPeerIds = setOf("peer_blocked"),
            ritualKeepsakes = ledger,
            widgetSnapshot = widget,
            pendingDmReplyStubs = mapOf(bidA to stubA, bidB to stubB),
            parcelDefinitions = mapOf(parcelDef.parcelId to parcelDef),
            parcelProgress =
                mapOf(
                    parcelDef.parcelId to ParcelProgress(parcelDef.parcelId, unwrappedAtMs = nowMs)
                ),
        )
    }

    @Test
    fun ritualKeepsakeOptInMilestonesPrivacyFallbackAndCodecEdgeBranches() {
        var optedOut = RitualKeepsakeLedger(optedIn = false)
        optedOut = optedOut.recordRitual("peer_mom", "b1", GreetingRitualKind.MORNING)
        assertEquals(0, optedOut.cumulativeCount("peer_mom"))
        assertTrue(optedOut.unlockedMilestones("peer_mom").isEmpty())

        var ledger = RitualKeepsakeLedger(optedIn = true)
        repeat(35) { i ->
            ledger = ledger.recordRitual("peer_mom", "bid_$i", GreetingRitualKind.MORNING)
        }
        // Re-recording an existing broadcastId is strictly idempotent.
        ledger = ledger.recordRitual("peer_mom", "bid_0", GreetingRitualKind.MORNING)
        assertEquals(35, ledger.cumulativeCount("peer_mom"))
        assertEquals(35, ledger.cumulativeCount("peer_mom", GreetingRitualKind.MORNING))
        assertEquals(0, ledger.cumulativeCount("peer_mom", GreetingRitualKind.GOODNIGHT))
        assertEquals(listOf(10, 30), ledger.unlockedMilestones("peer_mom"))

        // Opted-out PeerTimezoneHint (tz = null) never leaks timezone ID.
        val optedOutBridge =
            BroadcastsDeckEngine.evaluateCrossTimezoneBridge(
                ritualKind = GreetingRitualKind.MORNING,
                sentAtMs = 1_766_650_000_000L,
                nowMs = 1_766_654_000_000L,
                localZoneId = "America/New_York",
                peerHint = PeerTimezoneHint(revision = 2L, tz = null),
            )
        assertFalse(optedOutBridge.isTimezoneShared)
        assertFalse(optedOutBridge.isBridgedAbroad)
        assertNull(optedOutBridge.peerZoneId)

        // Hangul Jamo decomposed L+V+T clusters count as 1 grapheme matching Swift Character.
        assertEquals(1, BroadcastGraphemes.count("\u1100\u1161\u11A8"))
        assertEquals(1, BroadcastGraphemes.count("\r\n"))

        // Duplicate JSON keys, receipt & ack response validation, and fetch query bounds.
        assertNull(BroadcastJson.parse("{\"silent\":false,\"silent\":true}"))
        assertEquals(
            "invalid_broadcast_limit",
            BroadcastsWireCodec.validateFetchQuery(limit = 101).errorOrNull,
        )
        assertEquals(
            "invalid_broadcast_cursor",
            BroadcastsWireCodec.validateFetchQuery(limit = 20, after = "").errorOrNull,
        )
        assertEquals(
            20 to "cur_ok",
            BroadcastsWireCodec.validateFetchQuery(limit = 20, after = "cur_ok").valueOrNull,
        )

        val receiptOk =
            BroadcastsWireCodec.decodeSendReceiptJson(
                "{\"broadcast_id\":\"11111111-2222-4333-8444-555555555555\"," +
                    "\"delivered_count\":4,\"expires_at\":\"2026-12-26T08:00:00+00:00\",\"silent\":true}"
            )
        assertEquals(4, receiptOk.valueOrNull?.deliveredCount)
        val receiptBadSilent =
            BroadcastsWireCodec.decodeSendReceiptJson(
                "{\"broadcast_id\":\"11111111-2222-4333-8444-555555555555\"," +
                    "\"delivered_count\":4,\"expires_at\":\"2026-12-26T08:00:00+00:00\",\"silent\":false}"
            )
        assertEquals("broadcast_must_be_silent", receiptBadSilent.errorOrNull)

        val ackRespOk =
            BroadcastsWireCodec.decodeAckResponseJson(
                "{\"acknowledged_count\":1," +
                    "\"acknowledged_ids\":[\"11111111-2222-4333-8444-555555555555\"]}"
            )
        assertEquals(1, ackRespOk.valueOrNull?.acknowledgedCount)
        val ackRespMismatch =
            BroadcastsWireCodec.decodeAckResponseJson(
                "{\"acknowledged_count\":2," +
                    "\"acknowledged_ids\":[\"11111111-2222-4333-8444-555555555555\"]}"
            )
        assertEquals("acknowledged_count_mismatch", ackRespMismatch.errorOrNull)
    }

    @Test
    fun wireAliasConflictsFetchItemRejectionsAndJsonStrictnessGuards() {
        val actorId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val actorDev = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
        val bobId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        val bobDev = "b1111111-1111-4111-8111-111111111111"
        val bid1 = "11111111-2222-4333-8444-555555555555"
        val bid2 = "22222222-3333-4444-8555-666666666666"
        val ct48 = BroadcastsPolicy.encodeBase64(patternBytes(48))
        val sh48 = BroadcastsPolicy.encodeBase64(patternBytes(48))
        val sh64 = BroadcastsPolicy.encodeBase64(patternBytes(64))

        // Conflicting broadcast_id vs id alias
        val conflictBid =
            BroadcastsWireCodec.decodeSendRequestJson(
                "{\"broadcast_id\":\"$bid1\",\"id\":\"$bid2\",\"ciphertext\":\"$ct48\"," +
                    "\"recipients\":[{\"recipient_id\":\"$bobId\",\"recipient_device_id\":\"$bobDev\"}]}",
                actorId,
                actorDev,
            )
        assertEquals("ambiguous_broadcast_id", conflictBid.errorOrNull)

        // Conflicting recipient_device_id vs device_id alias
        val conflictDid =
            BroadcastsWireCodec.decodeSendRequestJson(
                "{\"broadcast_id\":\"$bid1\",\"ciphertext\":\"$ct48\"," +
                    "\"recipients\":[{\"recipient_id\":\"$bobId\"," +
                    "\"recipient_device_id\":\"$bobDev\",\"device_id\":\"$bid2\"}]}",
                actorId,
                actorDev,
            )
        assertEquals("ambiguous_device_id", conflictDid.errorOrNull)

        // Conflicting duplicate recipient device target (same device, different sealed_header)
        val dupConflict =
            BroadcastsWireCodec.validateAndBuildSendRequest(
                broadcastId = bid1,
                ciphertext = patternBytes(48),
                recipients =
                    listOf(
                        BroadcastRecipientWireTarget(bobId, bobDev, patternBytes(48)),
                        BroadcastRecipientWireTarget(bobId, bobDev, patternBytes(64)),
                    ),
                actorId = actorId,
                actorDeviceId = actorDev,
            )
        assertEquals("duplicate_recipient_conflict", dupConflict.errorOrNull)

        // Self-target via actor_device_id
        val selfDev =
            BroadcastsWireCodec.validateAndBuildSendRequest(
                broadcastId = bid1,
                ciphertext = patternBytes(48),
                recipients = listOf(BroadcastRecipientWireTarget(bobId, actorDev, null)),
                actorId = actorId,
                actorDeviceId = actorDev,
            )
        assertEquals("self_broadcast_not_allowed", selfDev.errorOrNull)

        // Single broadcast_id ACK mode + conflicting broadcast_ids + ids
        val singleAck = BroadcastsWireCodec.decodeAckRequestJson("{\"broadcast_id\":\"$bid1\"}")
        assertEquals(listOf(bid1), singleAck.valueOrNull?.broadcastIds)
        val bothPluralAck =
            BroadcastsWireCodec.decodeAckRequestJson(
                "{\"broadcast_ids\":[\"$bid1\"],\"ids\":[\"$bid2\"]}"
            )
        assertEquals("ambiguous_broadcast_ids", bothPluralAck.errorOrNull)
        assertEquals(
            "broadcast_ids_required",
            BroadcastsWireCodec.validateAndBuildAckRequest(null, null).errorOrNull,
        )

        // GET /v1/broadcasts item rejections: silent=false, bad sealed_header size, bad timestamps
        val distHash = BroadcastsPolicy.distributionHash("close_friends", 1)
        val noisyItem =
            BroadcastsWireCodec.decodeFetchResponseJson(
                "{\"broadcasts\":[{\"broadcast_id\":\"$bid1\",\"distribution_hash\":\"$distHash\"," +
                    "\"circle_slot\":1,\"kind\":\"moment\",\"ciphertext\":\"$ct48\"," +
                    "\"sealed_header\":\"$sh48\",\"media_blob_id\":null,\"silent\":false," +
                    "\"created_at\":\"2026-12-25T08:00:00Z\",\"expires_at\":\"2026-12-26T08:00:00Z\"}]," +
                    "\"has_more\":false,\"next_cursor\":null}"
            )
        assertEquals("broadcast_must_be_silent", noisyItem.errorOrNull)

        val reversedTsItem =
            BroadcastsWireCodec.decodeFetchResponseJson(
                "{\"broadcasts\":[{\"broadcast_id\":\"$bid1\",\"distribution_hash\":\"$distHash\"," +
                    "\"circle_slot\":1,\"kind\":\"moment\",\"ciphertext\":\"$ct48\"," +
                    "\"sealed_header\":\"$sh64\",\"media_blob_id\":null,\"silent\":true," +
                    "\"created_at\":\"2026-12-26T08:00:00Z\",\"expires_at\":\"2026-12-25T08:00:00Z\"}]," +
                    "\"has_more\":false,\"next_cursor\":null}"
            )
        assertEquals("invalid_expires_at", reversedTsItem.errorOrNull)

        // Naive ISO timestamp rejected, UTC formatting round-trips, JSON escapes & Base64 pad bits
        assertNull(BroadcastsPolicy.parseIsoTimestampMs("2026-12-25T08:00:00"))
        val formattedIso = BroadcastsPolicy.formatIsoTimestampUtc(1_766_654_400_000L)
        assertEquals(1_766_654_400_000L, BroadcastsPolicy.parseIsoTimestampMs(formattedIso))
        assertNull(BroadcastsPolicy.decodeStrictBase64("AB=="))

        val escapedObj =
            BroadcastJson.ObjVal(
                mapOf(
                    "ctrl" to BroadcastJson.StrVal("a\"b\\c\bd\u000Ce\nf\rg\th\u001Fi"),
                    "num" to BroadcastJson.DoubleVal(12.5),
                )
            )
        val reparsed = BroadcastJson.parse(escapedObj.toCanonicalJson()) as? BroadcastJson.ObjVal
        assertEquals(
            "a\"b\\c\bd\u000Ce\nf\rg\th\u001Fi",
            reparsed?.entries?.get("ctrl")?.strictString(),
        )
    }

    @Test
    fun emptyDeckQuietHorizonDigestWidgetRoundTripAndParcelValidationBranches() {
        val nowMs = 1_798_234_200_000L // 2026-12-25T21:30:00Z == 16:30 EST (dissolved)
        // Empty deck -> EMPTY horizon preview (empty-floor honesty)
        val emptyDeck =
            BroadcastsDeckEngine.buildBroadcastDeck(
                records = emptyList(),
                nowMs = nowMs,
                localZoneId = "America/New_York",
            )
        assertEquals(0, emptyDeck.cards.size)
        assertEquals(BroadcastFreshnessBand.EMPTY, emptyDeck.horizonPreview.freshnessBand)
        assertTrue(emptyDeck.horizonPreview.topSenderOrbs.isEmpty())

        // SundayDigest + 10h-old StatusNote + untrusted peer + duplicate ritual sender in Goodnight
        val goodnightNowMs = 1_798_250_400_000L // 21:00 EST (goodnight window)
        val digestEnv =
            BroadcastInnerEnvelope(
                broadcastId = "11111111-2222-4333-8444-555555555555",
                sentAtMs = goodnightNowMs - 36_000_000L,
                expiresAtMs = goodnightNowMs + 30_000_000L,
                audienceSubsetId = "self_digest",
                keyEpoch = 1,
                content =
                    BroadcastInnerContent.SundayDigest(
                        weekStartIsoDate = "2026-12-20",
                        highlightsCount = 5,
                        friendDisplayNames = listOf("Maya", "Sam"),
                        summaryLine = "5 calm moments this week",
                    ),
            )
        val quietNoteEnv =
            BroadcastInnerEnvelope(
                broadcastId = "22222222-3333-4444-8555-666666666666",
                sentAtMs = goodnightNowMs - 28_800_000L, // 8h old -> QUIET band
                expiresAtMs = goodnightNowMs + 40_000_000L,
                audienceSubsetId = "close_friends",
                keyEpoch = 1,
                content = BroadcastInnerContent.StatusNote("Quiet reading afternoon"),
            )
        val olderRitual =
            BroadcastInnerEnvelope(
                broadcastId = "33333333-4444-4555-8666-777777777777",
                sentAtMs = goodnightNowMs - 25_000_000L,
                expiresAtMs = goodnightNowMs + 40_000_000L,
                audienceSubsetId = "close_friends",
                keyEpoch = 1,
                content =
                    BroadcastInnerContent.GreetingRitual(
                        ritualKind = GreetingRitualKind.GOODNIGHT,
                        sceneId = "starry_window",
                        mirrorPoseId = "sleepy_moon",
                        note = "Early goodnight",
                    ),
            )
        val newerRitualSameSender =
            olderRitual.copy(
                broadcastId = "44444444-5555-4666-8777-888888888888",
                sentAtMs = goodnightNowMs - 24_000_000L,
                content =
                    BroadcastInnerContent.GreetingRitual(
                        ritualKind = GreetingRitualKind.GOODNIGHT,
                        sceneId = "fireflies",
                        mirrorPoseId = "sleepy_moon",
                        note = "Updated goodnight",
                    ),
            )
        val untrustedNote = quietNoteEnv.copy(broadcastId = "55555555-6666-4777-8888-999999999999")

        val records =
            listOf(
                DecryptedBroadcastRecord(
                    "user_self",
                    "Me",
                    envelope = digestEnv,
                    receivedAtMs = goodnightNowMs,
                ),
                DecryptedBroadcastRecord(
                    "peer_maya",
                    "Maya",
                    envelope = quietNoteEnv,
                    receivedAtMs = goodnightNowMs,
                ),
                DecryptedBroadcastRecord(
                    "peer_sam",
                    "Sam",
                    envelope = olderRitual,
                    receivedAtMs = goodnightNowMs,
                ),
                DecryptedBroadcastRecord(
                    "peer_sam",
                    "Sam",
                    envelope = newerRitualSameSender,
                    receivedAtMs = goodnightNowMs,
                ),
                DecryptedBroadcastRecord(
                    "peer_untrusted",
                    "Stranger",
                    envelope = untrustedNote,
                    receivedAtMs = goodnightNowMs,
                ),
            )
        val quietDeck =
            BroadcastsDeckEngine.buildBroadcastDeck(
                records = records,
                nowMs = goodnightNowMs,
                localZoneId = "America/New_York",
                untrustedPeerIds = setOf("peer_untrusted"),
                selfUserId = "user_self",
            )
        assertEquals(ActiveRitualWindow.GOODNIGHT, quietDeck.activeRitualWindow)
        assertEquals(3, quietDeck.cards.size) // digest + note + 1 deduplicated ritual cluster
        assertEquals(BroadcastFreshnessBand.QUIET, quietDeck.horizonPreview.freshnessBand)
        assertEquals(
            listOf("peer_sam", "peer_maya"),
            quietDeck.horizonPreview.topSenderOrbs.map { it.senderId },
        )

        // GreetingRitual DM reply stub with inline thumbnail bytes
        val ritualRec =
            DecryptedBroadcastRecord(
                "peer_sam",
                "Sam",
                envelope = newerRitualSameSender,
                receivedAtMs = goodnightNowMs,
            )
        val stubWithThumb =
            BroadcastsDeckEngine.buildPrivateDmReplyStub(
                record = ritualRec,
                selfUserId = "user_self",
                replyText = "Sleep well!",
                nowMs = goodnightNowMs,
                thumbnailPreviewBytes = patternBytes(120),
            )
        assertNotNull(stubWithThumb.valueOrNull?.thumbnailBase64)
        assertEquals(
            stubWithThumb.valueOrNull,
            BroadcastsDeckEngine.decodePrivateDmReplyStub(
                    stubWithThumb.valueOrNull!!.toCanonicalJson()
                )
                .valueOrNull,
        )

        // Widget snapshot round-trip + empty factory
        val widgetSnap =
            BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
                records = records,
                nowMs = goodnightNowMs,
                untrustedPeerIds = setOf("peer_untrusted"),
            )
        assertEquals(
            widgetSnap,
            BroadcastsDeckEngine.decodeWidgetBroadcastSnapshot(
                    widgetSnap.toCanonicalJson(),
                    goodnightNowMs,
                )
                .valueOrNull,
        )
        assertTrue(WidgetBroadcastSnapshot.empty(goodnightNowMs).items.isEmpty())

        // Inner payload edge rejections & Parcel validation error branches
        assertEquals(
            "invalid_mood_emoji",
            BroadcastsInnerCodec.validateStatusNote("Calm evening", moodEmoji = "☀️🌙").errorOrNull,
        )
        val dupCardParcel =
            ParcelDefinition(
                parcelId = "parcel-dup",
                sequenceNumber = 1,
                title = "Dup",
                subtitle = "Sub",
                unlockAtMs = 1_000L,
                activeUntilMs = 2_000L,
                cards =
                    listOf(
                        ParcelTryItCard("same-id", "feat_a", "A", "demo_a", 15),
                        ParcelTryItCard("same-id", "feat_b", "B", "demo_b", 15),
                    ),
            )
        assertEquals(
            "duplicate_parcel_card_id",
            ParcelUnwrapEngine.validateDefinition(dupCardParcel).errorOrNull,
        )
        val slotKey = CircleSlotKeyState(2, "family_circle", 1, setOf("peer_sam"))
        assertEquals(
            BroadcastsPolicy.distributionHash("family_circle", 2),
            slotKey.distributionHash,
        )
        assertFalse(
            RitualKeepsakeLedger(optedIn = true)
                .recordRitual("peer_sam", "b1", GreetingRitualKind.MORNING)
                .wipeAll()
                .optedIn
        )
    }

    @Test
    fun voicePostcardOptionalE2eeKeyFieldsRoundTripAndRejectMalformedValues() {
        val keyBytes = ByteArray(32) { i -> (i + 1).toByte() }
        val keyB64 = BroadcastsPolicy.encodeBase64(keyBytes)
        val attachmentId = "12345678-1234-4234-8234-1234567890ab"
        val blobId = "99999999-aaaa-4bbb-8ccc-dddddddddddd"
        val sha = "75d5662ee797e5d7e9db75a49223871d3c1def633f88e46281621204f409971b"

        val env =
            BroadcastInnerEnvelope(
                version = 1,
                broadcastId = "11111111-2222-4333-8444-555555555555",
                sentAtMs = 1_766_654_400_000L,
                expiresAtMs = 1_766_740_800_000L,
                audienceSubsetId = "circle.close",
                keyEpoch = 2,
                content =
                    BroadcastInnerContent.VoicePostcard(
                        mediaBlobId = blobId,
                        mediaSha256 = sha,
                        mimeType = "audio/mp4",
                        durationMs = 8_500L,
                        waveformSamples = listOf(12, 48, 84, 30),
                        transcriptHint = null,
                        mediaKeyB64 = keyB64,
                        mediaAttachmentId = attachmentId,
                        mediaPlaintextBytes = 14_320L,
                    ),
            )
        val encoded = BroadcastsInnerCodec.encodeInnerEnvelopeJson(env)
        val decoded =
            BroadcastsInnerCodec.decodeInnerEnvelopeJson(encoded).valueOrNull?.content
                as? BroadcastInnerContent.VoicePostcard
        assertNotNull(decoded)
        assertEquals(keyB64, decoded!!.mediaKeyB64)
        assertEquals(attachmentId, decoded.mediaAttachmentId)
        assertEquals(14_320L, decoded.mediaPlaintextBytes)

        // Legacy payload without E2EE key fields remains backward-compatible
        val legacyEnv =
            env.copy(
                content =
                    BroadcastInnerContent.VoicePostcard(
                        mediaBlobId = blobId,
                        mediaSha256 = sha,
                        mimeType = "audio/mp4",
                        durationMs = 5_000L,
                        waveformSamples = listOf(20, 40),
                        transcriptHint = null,
                    )
            )
        val legacyJson = BroadcastsInnerCodec.encodeInnerEnvelopeJson(legacyEnv)
        assertFalse(legacyJson.contains("media_key_b64"))
        assertFalse(legacyJson.contains("media_attachment_id"))
        assertFalse(legacyJson.contains("media_plaintext_bytes"))
        val legacyDecoded =
            BroadcastsInnerCodec.decodeInnerEnvelopeJson(legacyJson).valueOrNull?.content
                as? BroadcastInnerContent.VoicePostcard
        assertNotNull(legacyDecoded)
        assertNull(legacyDecoded!!.mediaKeyB64)
        assertNull(legacyDecoded.mediaAttachmentId)
        assertNull(legacyDecoded.mediaPlaintextBytes)

        // Reject malformed key length, attachment id, and plaintext byte count
        val badKey =
            BroadcastsInnerCodec.validateEnvelope(
                env.copy(
                    content =
                        (env.content as BroadcastInnerContent.VoicePostcard).copy(
                            mediaKeyB64 = BroadcastsPolicy.encodeBase64(ByteArray(16))
                        )
                )
            )
        assertEquals("invalid_media_key", badKey.errorOrNull)

        val badAtt =
            BroadcastsInnerCodec.validateEnvelope(
                env.copy(content = env.content.copy(mediaAttachmentId = "not-a-uuid"))
            )
        assertEquals("invalid_media_attachment_id", badAtt.errorOrNull)

        val badBytes =
            BroadcastsInnerCodec.validateEnvelope(
                env.copy(content = env.content.copy(mediaPlaintextBytes = 0L))
            )
        assertEquals("invalid_media_plaintext_bytes", badBytes.errorOrNull)
    }
}
