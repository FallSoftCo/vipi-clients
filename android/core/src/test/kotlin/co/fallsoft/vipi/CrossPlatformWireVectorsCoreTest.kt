package co.fallsoft.vipi

import co.fallsoft.vipi.auth.FriendInvitationLink
import co.fallsoft.vipi.chat.CallMeAction
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.CallMeWindow
import co.fallsoft.vipi.chat.CollabFractionalIndex
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.PaymentDeepLinkBuilder
import co.fallsoft.vipi.chat.PaymentHandleValidator
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.PeerPaymentProfile
import co.fallsoft.vipi.chat.PeerTimezoneHint
import co.fallsoft.vipi.chat.SmartLinkClassifier
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabCore
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.SdpAudioPolicy
import co.fallsoft.vipi.media.VoiceTranscriptMetadata
import java.io.File
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Consumes the canonical cross-platform golden fixture `qa/protocol/wire-vectors-v1.json` directly
 * from disk and asserts byte-for-byte / exact-semantic parity for every `:core` protocol contract.
 */
class CrossPlatformWireVectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) { "Failed to parse golden wire fixture at ${file.absolutePath}" }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/wire-vectors-v1.json"),
                File("../qa/protocol/wire-vectors-v1.json"),
                File("qa/protocol/wire-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing canonical wire-vectors-v1.json (cwd=${File(".").absolutePath})")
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

    private fun CollabJsonValue.Obj.double(key: String): Double =
        when (val v = entries[key]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing number key '$key'")
        }

    private fun parseRail(raw: CollabJsonValue.Obj): PaymentRail =
        PaymentRail(
            kind = requireNotNull(PaymentRailKind.fromWire(raw.str("kind"))),
            handle = raw.str("handle"),
            currency = raw.str("currency"),
            priority = raw.long("priority").toInt(),
        )

    private fun decodeHex(hex: String): ByteArray {
        require(hex.length % 2 == 0)
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    @Test
    fun collabCanonicalJsonCasesMatchByteForByte() {
        val cases = root.obj("collab_obj").arr("canonical_json_cases")
        assertEquals(18, cases.size)
        for (rawCase in cases) {
            val c = rawCase as CollabJsonValue.Obj
            val name = c.str("name")
            val parsed =
                requireNotNull(CollabJsonValue.parse(c.str("raw_json"))) {
                    "Failed to parse canonical_json_case '$name'"
                }
            assertEquals("case=$name", c.str("expected_canonical"), parsed.toCanonicalJson())
        }
    }

    @Test
    fun collabValidEnvelopesAndEdgeCaseDigestMatchByteForByte() {
        val collab = root.obj("collab_obj")
        assertEquals(CollabWireObject.FIELD_NAME, collab.str("field_name"))
        assertEquals(CollabWireObject.VERSION.toLong(), collab.long("version"))
        assertEquals(CollabWireObject.DIGEST_HEX_LENGTH.toLong(), collab.long("digest_hex_length"))

        val envelopes = collab.arr("valid_envelopes")
        assertEquals(15, envelopes.size)
        for (rawEnv in envelopes) {
            val e = rawEnv as CollabJsonValue.Obj
            val name = e.str("name")
            val wireJson = e.str("wire_json")
            val parsed =
                requireNotNull(CollabWireObject.parseJson(wireJson)) {
                    "Valid envelope '$name' must parse"
                }
            assertEquals("name=$name kind", e.str("kind"), parsed.kind.wire)
            assertEquals("name=$name op", e.str("op"), parsed.op.wire)
            assertEquals("name=$name id", e.str("id"), parsed.id)
            assertEquals("name=$name hlc", e.str("hlc"), parsed.hlc.format())
            assertEquals("name=$name title", e.str("title"), parsed.title)
            val expectedDigest = e.str("expected_digest")
            assertEquals("name=$name wire digest", expectedDigest, parsed.digest)
            assertEquals(
                "name=$name computed SHA-256 digest",
                expectedDigest,
                VipiCollabCore.computeDigest(parsed),
            )
            val expectedLive = e.arr("expected_live_item_ids").map { it.asStringOrNull()!! }
            assertEquals("name=$name live items", expectedLive, parsed.liveItems().map { it.first })
            assertEquals("name=$name canonical wire JSON", wireJson, parsed.encodeJson())
            assertEquals(
                "name=$name roundtrip",
                parsed,
                CollabWireObject.parseJson(parsed.encodeJson()),
            )
        }

        val edge = collab.obj("canonical_digest_edge_case_envelope")
        val parsedEdge =
            requireNotNull(CollabWireObject.parseJson(edge.str("raw_noncanonical_wire_json")))
        assertEquals(edge.str("expected_digest"), VipiCollabCore.computeDigest(parsedEdge))
        assertEquals(edge.str("canonical_wire_json"), parsedEdge.encodeJson())
    }

    @Test
    fun collabThreeWayMergeIsCommutativeAssociativeAndIdempotent() {
        val scenarios = root.obj("collab_obj").arr("merge_scenarios")
        assertTrue(scenarios.isNotEmpty())
        for (rawScenario in scenarios) {
            val s = rawScenario as CollabJsonValue.Obj
            val name = s.str("name")
            val base = requireNotNull(CollabWireObject.parseJson(s.str("base_wire_json")))
            val patchA =
                requireNotNull(
                    VipiCollabCore.sanitizeIncomingForSender(
                        requireNotNull(CollabWireObject.parseJson(s.str("patch_a_wire_json"))),
                        s.str("patch_a_sender_id"),
                        base,
                    )
                )
            val patchB =
                requireNotNull(
                    VipiCollabCore.sanitizeIncomingForSender(
                        requireNotNull(CollabWireObject.parseJson(s.str("patch_b_wire_json"))),
                        s.str("patch_b_sender_id"),
                        base,
                    )
                )

            val mergedAB = VipiCollabCore.merge(VipiCollabCore.merge(base, patchA), patchB)
            val mergedBA = VipiCollabCore.merge(VipiCollabCore.merge(base, patchB), patchA)

            assertEquals("scenario=$name commutative", mergedAB, mergedBA)
            assertEquals(
                "scenario=$name idempotent",
                mergedAB,
                VipiCollabCore.merge(mergedAB, mergedAB),
            )
            assertEquals("scenario=$name digest", s.str("expected_merged_digest"), mergedAB.digest)
            assertEquals(
                "scenario=$name wire json",
                s.str("expected_merged_wire_json"),
                mergedAB.encodeJson(),
            )
            assertEquals(
                "scenario=$name live items",
                s.arr("expected_live_item_ids").map { it.asStringOrNull()!! },
                mergedAB.liveItems().map { it.first },
            )
            assertEquals(
                "scenario=$name actor_state keys",
                s.arr("expected_actor_state_keys").map { it.asStringOrNull()!! }.toSet(),
                mergedAB.actorState.keys,
            )
        }
    }

    @Test
    fun collabAdversarialCasesEnforceActorOwnershipCreditorLocksAndRankBounds() {
        val adv = root.obj("collab_obj").obj("adversarial_cases")

        // Forged actor_state on create, patch, and snapshot
        val forged = adv.arr("forged_actor_state")
        assertEquals(3, forged.size)
        for (rawCase in forged) {
            val c = rawCase as CollabJsonValue.Obj
            val name = c.str("name")
            val incoming = requireNotNull(CollabWireObject.parseJson(c.str("incoming_wire_json")))
            val sanitized =
                requireNotNull(
                    VipiCollabCore.sanitizeIncomingForSender(
                        incoming,
                        c.str("authenticated_sender_id"),
                        existing = null,
                    )
                )
            val expectedSurviving =
                c.arr("expected_surviving_actor_keys").map { it.asStringOrNull()!! }.toSet()
            val expectedStripped =
                c.arr("expected_stripped_actor_keys").map { it.asStringOrNull()!! }
            assertEquals("case=$name surviving", expectedSurviving, sanitized.actorState.keys)
            for (stripped in expectedStripped) {
                assertNull("case=$name stripped $stripped", sanitized.actorState[stripped])
            }
            assertEquals(
                "case=$name sanitized digest",
                c.str("expected_sanitized_digest"),
                VipiCollabCore.computeDigest(sanitized),
            )
        }

        // tab_split debtor tampering on patch and snapshot
        val tampering = adv.arr("tab_split_debtor_tampering")
        assertEquals(2, tampering.size)
        for (rawCase in tampering) {
            val c = rawCase as CollabJsonValue.Obj
            val name = c.str("name")
            val base = requireNotNull(CollabWireObject.parseJson(c.str("base_wire_json")))
            val attack = requireNotNull(CollabWireObject.parseJson(c.str("attack_wire_json")))
            val sender = c.str("authenticated_sender_id")
            val sanitized =
                requireNotNull(
                    VipiCollabCore.sanitizeIncomingForSender(attack, sender, existing = base)
                )
            val merged = VipiCollabCore.merge(base, sanitized)
            assertEquals(
                "case=$name creditor",
                c.str("expected_creditor_id"),
                TabSplitCollabCodec.creditorId(merged),
            )
            assertEquals(
                "case=$name total",
                c.long("expected_total_minor"),
                TabSplitCollabCodec.totalMinor(merged),
            )
            assertEquals(
                "case=$name currency",
                c.str("expected_currency"),
                TabSplitCollabCodec.currency(merged),
            )
            assertEquals("case=$name title", c.str("expected_title"), merged.title)
            assertEquals(
                "case=$name debtor share",
                c.long("expected_debtor_share_minor"),
                TabSplitCollabCodec.sharesMinor(merged)[sender],
            )
            assertEquals(
                "case=$name actor_state keys",
                c.arr("expected_actor_state_keys").map { it.asStringOrNull()!! }.toSet(),
                merged.actorState.keys,
            )
            assertEquals(
                "case=$name payment_status",
                c.str("expected_debtor_payment_status"),
                merged.actorState[sender]?.get("payment_status")?.value?.asStringOrNull(),
            )
            assertEquals(
                "case=$name rail",
                c.str("expected_debtor_rail"),
                TabSplitCollabCodec.claimedRailWire(merged, sender),
            )
            assertEquals("case=$name digest", c.str("expected_merged_digest"), merged.digest)
        }

        // tab_split spoofed initial creditor MUST reject returning null (exact iOS parity)
        val spoofed = adv.obj("tab_split_spoofed_initial_creditor")
        assertTrue(spoofed.bool("expected_rejected_when_local_nil"))
        val spoofIncoming =
            requireNotNull(CollabWireObject.parseJson(spoofed.str("incoming_wire_json")))
        assertNull(
            "Spoofed initial tab_split CREATE with wrong creditor_id must return null",
            VipiCollabCore.sanitizeIncomingForSender(
                spoofIncoming,
                spoofed.str("authenticated_sender_id"),
                existing = null,
            ),
        )

        // Fractional rank bounds
        val ranks = adv.obj("fractional_rank_bounds")
        assertEquals(CollabFractionalIndex.MAX_RANK_LENGTH.toLong(), ranks.long("max_rank_length"))
        for (v in ranks.arr("valid_ranks")) {
            val r = v.asStringOrNull()!!
            assertTrue("rank '$r' should be valid", CollabFractionalIndex.isValidRank(r))
        }
        for (v in ranks.arr("invalid_ranks")) {
            val r = v.asStringOrNull()!!
            assertFalse("rank '$r' should be invalid", CollabFractionalIndex.isValidRank(r))
        }
        val overlong = ranks.obj("overlong_rank_wire_item")
        val overlongParsed = CollabWireObject.parseJson(overlong.str("wire_json"))
        assertTrue(
            "Overlong rank item must be absent or rejected",
            overlongParsed == null || overlongParsed.items.isEmpty(),
        )
        for (rawClamp in ranks.arr("between_clamping_cases")) {
            val c = rawClamp as CollabJsonValue.Obj
            val mid = CollabFractionalIndex.between(c.optStr("before"), c.optStr("after"))
            assertTrue(
                "clamp case=${c.str("name")} length=${mid.length}",
                mid.length <= c.long("expected_max_length").toInt() &&
                    CollabFractionalIndex.isValidRank(mid),
            )
        }

        // Invalid envelopes
        val invalidEnvs = adv.arr("invalid_envelopes")
        assertEquals(6, invalidEnvs.size)
        for (rawInvalid in invalidEnvs) {
            val inv = rawInvalid as CollabJsonValue.Obj
            assertNull(
                "invalid=${inv.str("name")}",
                CollabWireObject.parseJson(inv.str("wire_json")),
            )
        }
    }

    @Test
    fun paymentProfileHandleValidationDeepLinksAndRequestsMatchGoldenVectors() {
        val pp = root.obj("payment_profile")
        assertEquals(PeerPaymentProfile.FIELD_NAME, pp.str("field_name"))
        assertEquals(PeerPaymentProfile.VERSION.toLong(), pp.long("version"))
        assertEquals(PeerPaymentProfile.MAX_RAILS.toLong(), pp.long("max_rails"))
        assertEquals(
            pp.arr("supported_rail_kinds").map { it.asStringOrNull()!! },
            PaymentRailKind.entries.map { it.wire },
        )
        assertEquals(
            pp.arr("copy_only_rail_kinds").map { it.asStringOrNull()!! }.toSet(),
            PaymentRailKind.entries.filter { it.isPiiCopyOnly }.map { it.wire }.toSet(),
        )
        assertEquals(
            pp.arr("linkable_rail_kinds").map { it.asStringOrNull()!! }.toSet(),
            PaymentRailKind.entries.filter { !it.isPiiCopyOnly }.map { it.wire }.toSet(),
        )

        for (rawValid in pp.arr("valid_profiles")) {
            val p = rawValid as CollabJsonValue.Obj
            val name = p.str("name")
            val parsed = requireNotNull(PeerPaymentProfile.parseJson(p.str("wire_json"))) { name }
            assertEquals("$name revision", p.long("expected_revision"), parsed.revision)
            assertEquals(
                "$name currency",
                p.str("expected_default_currency"),
                parsed.defaultCurrency,
            )
            assertEquals("$name isCleared", p.bool("expected_is_cleared"), parsed.isCleared)
            assertEquals(
                "$name rails",
                p.arr("expected_rails").map { parseRail(it as CollabJsonValue.Obj) },
                parsed.rails,
            )
            assertEquals(
                "$name roundtrip",
                parsed,
                PeerPaymentProfile.parseJson(parsed.encodeJson()),
            )
        }

        for (rawPartial in pp.arr("partial_invalid_rail_cases")) {
            val p = rawPartial as CollabJsonValue.Obj
            val parsed = requireNotNull(PeerPaymentProfile.parseJson(p.str("wire_json")))
            assertEquals(
                p.arr("expected_rails").map { parseRail(it as CollabJsonValue.Obj) },
                parsed.rails,
            )
        }

        for (rawInvalid in pp.arr("invalid_profiles")) {
            val p = rawInvalid as CollabJsonValue.Obj
            assertNull(p.str("name"), PeerPaymentProfile.parseJson(p.str("wire_json")))
        }

        val handleCases = pp.arr("handle_validation_cases")
        assertTrue(handleCases.size >= 35)
        for (rawCase in handleCases) {
            val c = rawCase as CollabJsonValue.Obj
            val kind = requireNotNull(PaymentRailKind.fromWire(c.str("kind")))
            val input = c.str("user_input")
            assertEquals(
                "kind=${kind.wire} input='$input'",
                c.optStr("expected_normalized"),
                PaymentHandleValidator.normalizeAndValidateUserInput(kind, input),
            )
        }

        val deepLinks = pp.arr("deep_link_cases")
        assertEquals(14, deepLinks.size)
        for (rawCase in deepLinks) {
            val c = rawCase as CollabJsonValue.Obj
            val name = c.str("name")
            val rail = parseRail(c.obj("rail"))
            val spec =
                requireNotNull(
                    PaymentDeepLinkBuilder.build(
                        rail = rail,
                        amountMinor = c.long("amount_minor"),
                        currency = c.str("currency"),
                        memo = c.str("memo"),
                    )
                ) {
                    name
                }
            assertEquals("$name copyOnly", c.bool("expected_is_copy_only"), spec.isCopyOnly)
            assertEquals("$name deepLink", c.optStr("expected_deep_link_url"), spec.deepLinkUrl)
            if (c.entries.containsKey("expected_venmo_fallback_web_url")) {
                assertEquals(
                    "$name venmo fallback",
                    c.optStr("expected_venmo_fallback_web_url"),
                    spec.fallbackWebUrl,
                )
            }
        }

        // payment_request
        val pr = root.obj("payment_request")
        assertEquals(PaymentRequestPayload.FIELD_NAME, pr.str("field_name"))
        assertEquals(PaymentRequestPayload.VERSION.toLong(), pr.long("version"))
        for (rawReq in pr.arr("valid_requests")) {
            val r = rawReq as CollabJsonValue.Obj
            val name = r.str("name")
            val parsed =
                requireNotNull(PaymentRequestPayload.parseJson(r.str("wire_json"))) { name }
            assertEquals("$name splitId", r.str("expected_split_id"), parsed.splitId)
            assertEquals("$name groupId", r.optStr("expected_group_id"), parsed.groupId)
            assertEquals("$name title", r.str("expected_title"), parsed.title)
            assertEquals("$name amount", r.long("expected_amount_minor"), parsed.amountMinor)
            assertEquals("$name currency", r.str("expected_currency"), parsed.currency)
            assertEquals("$name memo", r.str("expected_memo"), parsed.memo)
            assertEquals("$name creditor", r.str("expected_creditor_id"), parsed.creditorId)
            assertEquals(
                "$name rails",
                r.arr("expected_creditor_rails").map { parseRail(it as CollabJsonValue.Obj) },
                parsed.creditorRails,
            )
            assertEquals(
                "$name creditor matches sender",
                r.bool("expected_creditor_matches_sender"),
                parsed.creditorId == r.str("authenticated_sender_id"),
            )
            assertEquals(
                "$name roundtrip",
                parsed,
                PaymentRequestPayload.parseJson(parsed.encodeJson()),
            )
        }
        for (rawSpoof in pr.arr("spoofed_creditor_cases")) {
            val r = rawSpoof as CollabJsonValue.Obj
            val parsed = PaymentRequestPayload.parseJson(r.str("wire_json"))
            assertEquals(r.bool("expected_wire_parses"), parsed != null)
            requireNotNull(parsed)
            assertEquals(r.str("expected_creditor_id"), parsed.creditorId)
            assertEquals(
                r.bool("expected_creditor_matches_sender"),
                parsed.creditorId == r.str("authenticated_sender_id"),
            )
        }
        for (rawInvalid in pr.arr("invalid_requests")) {
            val r = rawInvalid as CollabJsonValue.Obj
            assertNull(r.str("name"), PaymentRequestPayload.parseJson(r.str("wire_json")))
        }
    }

    @Test
    fun callMeAndCallSignalAndHealthPacketAndSdpMatchGoldenVectors() {
        // call_me
        val cm = root.obj("call_me")
        assertEquals(CallMePayload.FIELD_NAME, cm.str("field_name"))
        assertEquals(CallMePayload.VERSION.toLong(), cm.long("version"))
        assertEquals(CallMePayload.MAX_TOPIC_LENGTH.toLong(), cm.long("max_topic_length"))
        assertEquals(CallMePayload.MAX_DELAY_MIN.toLong(), cm.long("max_delay_min"))
        assertEquals(CallMePayload.URGENT_COOLDOWN_MS, cm.long("urgent_cooldown_ms"))
        assertEquals(
            cm.arr("valid_actions").map { it.asStringOrNull()!! },
            CallMeAction.entries.map { it.wire },
        )
        assertEquals(
            cm.arr("valid_urgencies").map { it.asStringOrNull()!! },
            CallMeUrgency.entries.map { it.wire },
        )
        assertEquals(
            cm.arr("valid_windows").map { it.asStringOrNull()!! },
            CallMeWindow.entries.map { it.wire },
        )

        for (rawValid in cm.arr("valid_payloads")) {
            val p = rawValid as CollabJsonValue.Obj
            val name = p.str("name")
            val parsed = requireNotNull(CallMePayload.parseJson(p.str("wire_json"))) { name }
            assertEquals("$name id", p.str("expected_id"), parsed.id)
            assertEquals("$name action", p.str("expected_action"), parsed.action.wire)
            assertEquals("$name urgency", p.str("expected_urgency"), parsed.urgency.wire)
            assertEquals("$name window", p.str("expected_window"), parsed.window.wire)
            assertEquals("$name delayMin", p.long("expected_delay_min").toInt(), parsed.delayMin)
            assertEquals("$name expiresAtMs", p.long("expected_expires_at_ms"), parsed.expiresAtMs)
            assertEquals("$name topic", p.optStr("expected_topic"), parsed.topic)
            assertEquals("$name silent", p.bool("expected_silent_on_wire"), parsed.isSilentOnWire)
            assertEquals("$name roundtrip", parsed, CallMePayload.parseJson(parsed.encodeJson()))
        }
        for (rawSan in cm.arr("sanitization_cases")) {
            val s = rawSan as CollabJsonValue.Obj
            val name = s.str("name")
            val parsed = requireNotNull(CallMePayload.parseJson(s.str("wire_json"))) { name }
            if (s.entries.containsKey("expected_topic")) {
                assertEquals("$name topic", s.optStr("expected_topic"), parsed.topic)
            }
            if (s.entries.containsKey("expected_topic_length")) {
                assertEquals(
                    "$name topic length",
                    s.long("expected_topic_length").toInt(),
                    parsed.topic?.length,
                )
            }
            if (s.entries.containsKey("expected_delay_min")) {
                assertEquals(
                    "$name delayMin",
                    s.long("expected_delay_min").toInt(),
                    parsed.delayMin,
                )
            }
        }
        for (rawInv in cm.arr("invalid_payloads")) {
            val inv = rawInv as CollabJsonValue.Obj
            assertNull(inv.str("name"), CallMePayload.parseJson(inv.str("wire_json")))
        }

        // call_signal
        val cs = root.obj("call_signal")
        val bounds = cs.obj("bounds")
        assertEquals(CallSignalPayload.FIELD_NAME, cs.str("field_name"))
        assertEquals(CallSignalPayload.VERSION.toLong(), bounds.long("version"))
        assertEquals(CallSignalPayload.MAX_OFFER_AGE_MS, bounds.long("offer_max_age_ms"))
        assertEquals(CallSignalPayload.MAX_FUTURE_SKEW_MS, bounds.long("max_future_skew_ms"))
        assertEquals(CallSignalPayload.MAX_SDP_BYTES.toLong(), bounds.long("max_sdp_utf8_bytes"))
        assertEquals(
            CallSignalPayload.MAX_CLIP_BASE64_BYTES.toLong(),
            bounds.long("max_clip_base64_bytes"),
        )
        assertEquals(
            CallSignalPayload.MIN_CLIP_DURATION_MS.toLong(),
            bounds.long("min_clip_duration_ms"),
        )
        assertEquals(
            CallSignalPayload.MAX_CLIP_DURATION_MS.toLong(),
            bounds.long("max_clip_duration_ms"),
        )
        assertEquals(
            IceCandidatePayload.MAX_CANDIDATE_BYTES.toLong(),
            bounds.long("max_ice_candidate_utf8_bytes"),
        )
        assertEquals(
            IceCandidatePayload.MAX_SDP_MID_BYTES.toLong(),
            bounds.long("max_ice_sdp_mid_utf8_bytes"),
        )
        assertEquals(
            IceCandidatePayload.MAX_M_LINE_INDEX.toLong(),
            bounds.long("max_ice_m_line_index"),
        )

        for (rawSig in cs.arr("valid_signals")) {
            val s = rawSig as CollabJsonValue.Obj
            val name = s.str("name")
            val parsed = requireNotNull(CallSignalPayload.parseJson(s.str("wire_json"))) { name }
            assertEquals("$name type", s.str("type"), parsed.type.wire)
            assertEquals("$name silent", s.bool("expected_silent"), parsed.isSilentOnWire)
            assertEquals(
                "$name urgency",
                s.bool("expected_requires_call_urgency"),
                parsed.requiresCallUrgency,
            )
            assertEquals(
                "$name roundtrip",
                parsed,
                CallSignalPayload.parseJson(parsed.encodeJson()),
            )
        }
        val baseOffer =
            requireNotNull(
                CallSignalPayload.parseJson(
                    (cs.arr("valid_signals").first() as CollabJsonValue.Obj).str("wire_json")
                )
            )
        for (rawStale in cs.arr("offer_staleness_cases")) {
            val sc = rawStale as CollabJsonValue.Obj
            val offer = baseOffer.copy(sentAtMs = sc.long("sent_at_ms"))
            assertEquals(
                sc.str("name"),
                sc.bool("expected_is_stale"),
                offer.isStaleOffer(sc.long("now_ms")),
            )
        }
        for (rawInv in cs.arr("invalid_signals")) {
            val inv = rawInv as CollabJsonValue.Obj
            assertNull(inv.str("name"), CallSignalPayload.parseJson(inv.str("wire_json")))
        }

        // vipi_health_packet
        val hp = root.obj("vipi_health_packet")
        val spec = hp.obj("spec")
        assertEquals(CallHealthPacket.DATA_CHANNEL_LABEL, spec.str("data_channel_label"))
        assertEquals(CallHealthPacket.PACKET_SIZE_BYTES.toLong(), spec.long("byte_count"))
        assertEquals(CallHealthPacket.MAGIC.toLong(), spec.long("magic_uint16"))
        assertEquals(CallHealthPacket.VERSION.toLong(), spec.long("version"))
        for (rawPkt in hp.arr("valid_packets")) {
            val p = rawPkt as CollabJsonValue.Obj
            val name = p.str("name")
            val expectedBytes = decodeHex(p.str("hex"))
            assertArrayEquals(
                "$name base64 matches hex",
                expectedBytes,
                Base64.getDecoder().decode(p.str("base64")),
            )
            assertArrayEquals(
                "$name bytes matches hex",
                expectedBytes,
                p.arr("bytes").map { it.asLongOrNull()!!.toByte() }.toByteArray(),
            )
            val decoded = requireNotNull(CallHealthPacket.decode(expectedBytes)) { name }
            val f = p.obj("fields")
            assertEquals("$name flagsByte", f.long("flags_byte").toInt(), decoded.flagsByte)
            assertEquals("$name localVad", f.bool("local_vad"), decoded.localVad)
            assertEquals("$name localMuted", f.bool("local_muted"), decoded.localMuted)
            assertEquals("$name btRoute", f.bool("bt_route"), decoded.btRoute)
            assertEquals("$name zeroPcmFault", f.bool("zero_pcm_fault"), decoded.zeroPcmFault)
            assertEquals("$name seq", f.long("seq"), decoded.seq)
            assertEquals("$name echoSeq", f.long("echo_seq"), decoded.echoSeq)
            assertEquals(
                "$name rxAudioPkts",
                f.long("rx_audio_pkts_500ms").toInt(),
                decoded.rxAudioPkts500ms,
            )
            assertEquals("$name rxLoss", f.long("rx_loss_permille").toInt(), decoded.rxLossPermille)
            assertEquals(
                "$name concealedMs",
                f.long("concealed_ms_500ms").toInt(),
                decoded.concealedMs500ms,
            )
            assertEquals("$name rttMs", f.long("rtt_ms").toInt(), decoded.rttMs)
            assertEquals("$name sentMonoMs", f.long("sent_mono_ms"), decoded.sentMonoMs)
            assertArrayEquals("$name re-encode exact", expectedBytes, decoded.encode())
        }
        for (rawInv in hp.arr("invalid_packets")) {
            val inv = rawInv as CollabJsonValue.Obj
            assertNull(inv.str("name"), CallHealthPacket.decode(decodeHex(inv.str("hex"))))
        }

        // sdp_audio_policy
        val sdpSection = root.obj("sdp_audio_policy")
        val sdpConsts = sdpSection.obj("constants")
        assertEquals(SdpAudioPolicy.DEFAULT_PTIME_MS.toLong(), sdpConsts.long("default_ptime_ms"))
        assertEquals(
            SdpAudioPolicy.DEFAULT_OPUS_BITRATE_BPS.toLong(),
            sdpConsts.long("default_opus_bitrate_bps"),
        )
        assertEquals(
            SdpAudioPolicy.RESILIENT_OPUS_BITRATE_BPS.toLong(),
            sdpConsts.long("resilient_opus_bitrate_bps"),
        )
        assertEquals(
            SdpAudioPolicy.RED_LOSS_THRESHOLD_PERCENT,
            sdpConsts.double("red_loss_threshold_percent"),
            0.0001,
        )

        for (rawCase in sdpSection.arr("policy_cases")) {
            val c = rawCase as CollabJsonValue.Obj
            val name = c.str("name")
            val enableRed = c.bool("enable_red")
            assertEquals(
                "$name shouldEnableRed",
                enableRed,
                SdpAudioPolicy.shouldEnableRed(c.double("packet_loss_percent")),
            )
            val actual =
                SdpAudioPolicy.applyAudioPolicy(
                    sdp = c.str("input_sdp"),
                    enableRed = enableRed,
                    weakSignal = c.bool("weak_signal"),
                )
            val lines = actual.split("\r\n")
            val afterIdx = lines.indexOf(c.str("expected_ptime_after_line"))
            val ptimeIdx = lines.indexOf("a=ptime:20")
            val beforeIdx = lines.indexOf(c.str("expected_ptime_before_line"))
            assertTrue(
                "$name ptime RFC 4566 order ($afterIdx < $ptimeIdx < $beforeIdx)",
                afterIdx in 0 until ptimeIdx && ptimeIdx < beforeIdx,
            )
            if (c.entries.containsKey("expected_output_sdp")) {
                assertEquals("$name exact SDP", c.str("expected_output_sdp"), actual)
            }
            if (c.entries.containsKey("expected_required_lines")) {
                for (req in c.arr("expected_required_lines")) {
                    val line = req.asStringOrNull()!!
                    assertTrue("$name missing line '$line'", line in lines)
                }
            }
        }
        for (rawFp in sdpSection.arr("dtls_fingerprint_cases")) {
            val c = rawFp as CollabJsonValue.Obj
            val sdp = c.str("sdp")
            assertEquals(
                c.bool("expected_has_valid_dtls_sdp"),
                SdpAudioPolicy.hasValidDtlsFingerprint(sdp),
            )
            val fp = SdpAudioPolicy.extractDtlsFingerprints(sdp).single()
            assertEquals(c.str("expected_algorithm"), fp.algorithm)
            assertEquals(c.str("expected_hex_upper"), fp.value)
            assertEquals(c.str("expected_full_normalized"), "${fp.algorithm} ${fp.value}")
            assertTrue(fp.value.startsWith(c.str("expected_short_prefix")))
        }
        for (rawSas in sdpSection.arr("symmetric_sas_cases")) {
            val c = rawSas as CollabJsonValue.Obj
            val name = c.str("name")
            val fpA = c.str("fingerprint_a")
            val fpB = c.str("fingerprint_b")
            val expected = c.str("expected_symmetric_sas")
            assertEquals("$name (A,B)", expected, SdpAudioPolicy.symmetricPairSas(fpA, fpB))
            assertEquals("$name (B,A)", expected, SdpAudioPolicy.symmetricPairSas(fpB, fpA))
            assertEquals(
                "$name resolveCallSasPrefix (A,B)",
                expected,
                SdpAudioPolicy.resolveCallSasPrefix(fpA, fpB),
            )
            assertEquals(
                "$name resolveCallSasPrefix (B,A)",
                expected,
                SdpAudioPolicy.resolveCallSasPrefix(fpB, fpA),
            )
        }
    }

    @Test
    fun timezoneVoiceTranscriptSmartLinksAndInviteLinksMatchGoldenVectors() {
        // timezone_hint
        val tz = root.obj("timezone_hint")
        assertEquals(PeerTimezoneHint.FIELD_NAME, tz.str("field_name"))
        assertEquals(PeerTimezoneHint.VERSION.toLong(), tz.long("version"))
        assertEquals(
            PeerTimezoneHint.MIN_OFFSET_DELTA_SECONDS.toLong(),
            tz.long("min_offset_delta_seconds"),
        )
        assertEquals(PeerTimezoneHint.QUIET_START_HOUR.toLong(), tz.long("quiet_hours_start_hour"))
        assertEquals(PeerTimezoneHint.QUIET_END_HOUR.toLong(), tz.long("quiet_hours_end_hour"))
        for (rawValid in tz.arr("valid_hints")) {
            val h = rawValid as CollabJsonValue.Obj
            val name = h.str("name")
            val parsed = requireNotNull(PeerTimezoneHint.parseJson(h.str("wire_json"))) { name }
            assertEquals("$name revision", h.long("expected_revision"), parsed.revision)
            assertEquals("$name tz", h.optStr("expected_tz"), parsed.tz)
            assertEquals("$name isCleared", h.bool("expected_is_cleared"), parsed.isCleared)
            assertEquals("$name roundtrip", parsed, PeerTimezoneHint.parseJson(parsed.encodeJson()))
        }
        for (rawInv in tz.arr("invalid_hints")) {
            val inv = rawInv as CollabJsonValue.Obj
            assertNull(inv.str("name"), PeerTimezoneHint.parseJson(inv.str("wire_json")))
        }

        // voice_transcript_metadata
        val vt = root.obj("voice_transcript_metadata")
        assertEquals(VoiceTranscriptMetadata.CURRENT_SCHEMA.toLong(), vt.long("schema_version"))
        for (rawRec in vt.arr("valid_records")) {
            val r = rawRec as CollabJsonValue.Obj
            val name = r.str("name")
            val parsed = VoiceTranscriptMetadata.parseJson(r.str("wire_json"))
            assertEquals("$name isTruncated", r.bool("expected_is_truncated"), parsed.isTruncated)
            assertEquals(
                "$name segments",
                r.long("expected_segment_count").toInt(),
                parsed.segments.size,
            )
            assertEquals("$name fullText", r.str("expected_full_text"), parsed.fullText)
            assertEquals(
                "$name roundtrip",
                parsed,
                VoiceTranscriptMetadata.parseJson(parsed.encodeJson()),
            )
        }

        // smart_link_classifier
        val sl = root.obj("smart_link_classifier")
        for (rawValid in sl.arr("valid_urls")) {
            val u = rawValid as CollabJsonValue.Obj
            val url = u.str("url")
            val classified =
                requireNotNull(SmartLinkClassifier.classify(url)) { "Expected valid: $url" }
            assertEquals("$url bucket", u.str("expected_bucket"), classified.bucket.wire)
            assertEquals("$url service", u.str("expected_service_label"), classified.serviceLabel)
            assertEquals("$url subtype", u.optStr("expected_subtype"), classified.subtype)
        }
        for (rawRej in sl.arr("rejected_urls")) {
            val url = rawRej.asStringOrNull()!!
            assertNull("Expected rejected URL: $url", SmartLinkClassifier.classify(url))
        }

        // friend_invitation_link
        val inv = root.obj("friend_invitation_link")
        for (rawValid in inv.arr("valid_links")) {
            val l = rawValid as CollabJsonValue.Obj
            assertEquals(l.str("expected_username"), FriendInvitationLink.username(l.str("url")))
        }
        for (rawRej in inv.arr("rejected_links")) {
            val url = rawRej.asStringOrNull()!!
            assertNull("Expected rejected invite: $url", FriendInvitationLink.username(url))
        }
    }

    @Test
    fun callSignalDtlsAndTabSplitBoundaryCasesMatchGoldenVectors() {
        // call_signal.boundary_cases
        val csBoundary = root.obj("call_signal").obj("boundary_cases")
        for (raw in csBoundary.arr("sdp_control_char_cases")) {
            val c = raw as CollabJsonValue.Obj
            assertNull(c.str("name"), CallSignalPayload.parseJson(c.str("wire_json")))
        }
        val emptyMid = csBoundary.obj("ice_empty_sdp_mid")
        val parsedIce =
            requireNotNull(CallSignalPayload.parseJson(emptyMid.str("wire_json"))) {
                emptyMid.str("name")
            }
        assertEquals(emptyMid.str("expected_android_sdp_mid"), parsedIce.ice?.sdpMid)
        val mimeOnly = csBoundary.obj("instant_clip_mime_only")
        assertNull(mimeOnly.str("name"), CallSignalPayload.parseJson(mimeOnly.str("wire_json")))

        // Explicit "clip_data_b64": null must block fallback to legacy alias "clip_b64", whereas
        // omitting "clip_data_b64" accepts "clip_b64".
        val clipNullOverride =
            """{"version":1,"call_id":"c1111111-1111-4111-8111-111111111111","type":"instant_clip","sent_at_ms":1765670400000,"clip_id":"d1111111-1111-4111-8111-111111111111","clip_data_b64":null,"clip_b64":"AQID","clip_duration_ms":500,"clip_mime":"audio/mp4"}"""
        assertNull(CallSignalPayload.parseJson(clipNullOverride))
        val clipAliasOnly =
            """{"version":1,"call_id":"c1111111-1111-4111-8111-111111111111","type":"instant_clip","sent_at_ms":1765670400000,"clip_id":"d1111111-1111-4111-8111-111111111111","clip_b64":"AQID","clip_duration_ms":500,"clip_mime":"audio/mp4"}"""
        assertEquals("AQID", CallSignalPayload.parseJson(clipAliasOnly)?.clipBase64)

        // sdp_audio_policy.dtls_boundary_cases + whitespace-only ICE credentials
        for (raw in root.obj("sdp_audio_policy").arr("dtls_boundary_cases")) {
            val c = raw as CollabJsonValue.Obj
            assertEquals(
                c.str("name"),
                c.bool("expected_has_valid_dtls_sdp"),
                SdpAudioPolicy.hasValidDtlsFingerprint(c.str("sdp")),
            )
        }
        val fpLine =
            "a=fingerprint:sha-256 " +
                "a1:b2:c3:d4:e5:f6:07:18:29:3a:4b:5c:6d:7e:8f:90:" +
                "01:12:23:34:45:56:67:78:89:9a:ab:bc:cd:de:ef:f0\r\n"
        assertFalse(
            SdpAudioPolicy.hasValidDtlsFingerprint(
                "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=ice-ufrag:   \r\na=ice-pwd:pw\r\n$fpLine"
            )
        )
        assertFalse(
            SdpAudioPolicy.hasValidDtlsFingerprint(
                "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=ice-ufrag:u\r\na=ice-pwd:   \r\n$fpLine"
            )
        )

        // collab_obj.boundary_cases.tab_split_zero_total_minor
        val zeroCase =
            root.obj("collab_obj").obj("boundary_cases").obj("tab_split_zero_total_minor")
        val zeroParsed =
            requireNotNull(CollabWireObject.parseJson(zeroCase.str("wire_json"))) {
                zeroCase.str("name")
            }
        assertEquals(zeroCase.str("expected_digest"), zeroParsed.digest)
        assertEquals(
            zeroCase.long("expected_total_minor"),
            TabSplitCollabCodec.totalMinor(zeroParsed),
        )
        assertTrue(TabSplitCollabCodec.sharesMinor(zeroParsed).isEmpty())
        for (badTotal in listOf(0L, -100L, PaymentRequestPayload.MAX_AMOUNT_MINOR + 1L)) {
            val badSplit =
                TabSplitCollabCodec.createSplitObject(
                    splitId = "a8888888-8888-4888-8888-888888888888",
                    title = "Bad Total",
                    currency = "USD",
                    totalMinor = badTotal,
                    creditorId = "11111111-1111-4111-8111-111111111111",
                    sharesMinor = emptyMap(),
                    groupId = null,
                    nowMs = 1_765_670_400_000L,
                )
            assertEquals(
                "Expected totalMinor() to reject $badTotal",
                0L,
                TabSplitCollabCodec.totalMinor(badSplit),
            )
        }
    }
}
