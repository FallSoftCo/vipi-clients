package co.fallsoft.vipi.etiquette

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.groups.GroupPushLevel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Loads `qa/protocol/etiquette-group-vectors-v1.json` directly from disk and asserts 100%
 * cross-platform wire parity with `vipi-backend` commit `6dd65a6c` for `hold_burst` (`90..180s`),
 * Groups v2 per-receiver `next_open`/`silent` wake deferral, `EtiquettePolicy` Phase 4 cases, and
 * `PushWakeNotificationMetadata`.
 */
class GroupEtiquetteVectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) {
            "Failed to parse etiquette-group-vectors-v1.json at ${file.absolutePath}"
        }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/etiquette-group-vectors-v1.json"),
                File("../qa/protocol/etiquette-group-vectors-v1.json"),
                File("qa/protocol/etiquette-group-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error(
                "Missing qa/protocol/etiquette-group-vectors-v1.json (cwd=${File(".").absolutePath})"
            )
    }

    private fun CollabJsonValue.Obj.obj(key: String): CollabJsonValue.Obj =
        requireNotNull(entries[key] as? CollabJsonValue.Obj) { "Missing object key '$key'" }

    private fun CollabJsonValue.Obj.optObj(key: String): CollabJsonValue.Obj? =
        entries[key] as? CollabJsonValue.Obj

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array key '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string key '$key'" }

    private fun CollabJsonValue.Obj.optStr(key: String): String? = entries[key]?.asStringOrNull()

    private fun CollabJsonValue.Obj.long(key: String): Long =
        requireNotNull(entries[key]?.asLongOrNull()) { "Missing long key '$key'" }

    private fun CollabJsonValue.Obj.optLong(key: String): Long? = entries[key]?.asLongOrNull()

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool key '$key'" }

    private fun parseSchedule(raw: CollabJsonValue.Obj): LocalRoutineSchedule {
        val blocks =
            raw.arr("blocks").map { item ->
                val b = item as CollabJsonValue.Obj
                LocalRoutineBlock(
                    id = b.str("id"),
                    kind = b.optStr("kind")?.let { requireNotNull(RoutineWindowKind.fromWire(it)) },
                    zone = requireNotNull(VipiTownZone.fromWire(b.str("zone"))),
                    vibe = requireNotNull(VipiTownVibe.fromWire(b.str("vibe"))),
                    days = b.long("days").toInt(),
                    startMin = b.long("start_min").toInt(),
                    endMin = b.long("end_min").toInt(),
                )
            }
        return LocalRoutineSchedule(
            tz = raw.str("tz"),
            blocks = blocks,
            shareRoutineHint = raw.bool("share_routine_hint"),
            serverQuietWindowEnabled = raw.bool("server_quiet_window_enabled"),
        )
    }

    private fun parseEtiquetteInput(raw: CollabJsonValue.Obj?): EtiquettePayload? {
        if (raw == null) return null
        return EtiquettePayload(
            mode = requireNotNull(EtiquetteMode.fromWire(raw.str("mode"))),
            bucket = raw.optStr("bucket")?.let { requireNotNull(EtiquetteBucket.fromWire(it)) },
            deliverAlertAtMs = raw.optLong("deliver_alert_at_ms"),
            targetTz = raw.optStr("target_tz"),
            burstGroupId = raw.optStr("burst_group_id"),
            burstHoldSec = raw.optLong("burst_hold_sec")?.toInt(),
        )
    }

    @Test
    fun constantsAndGroupEtiquettePreferencesMatchGoldenVectors() {
        assertEquals(1L, root.long("schema_version"))
        val c = root.obj("constants")
        assertEquals(EtiquettePayload.MIN_BURST_HOLD_SEC.toLong(), c.long("burst_hold_min_sec"))
        assertEquals(EtiquettePayload.MAX_BURST_HOLD_SEC.toLong(), c.long("burst_hold_max_sec"))
        assertEquals(
            EtiquettePayload.DEFAULT_BURST_HOLD_SEC.toLong(),
            c.long("burst_hold_default_sec"),
        )
        assertEquals(EtiquettePayload.MAX_BURST_CAP_MS, c.long("burst_hold_max_cap_ms"))
        assertEquals(
            GroupEtiquettePreference.PRESET_BURST_HOLD_SECONDS.map { it.toLong() },
            c.arr("preset_burst_hold_seconds").mapNotNull { it.asLongOrNull() },
        )
        assertEquals(
            GroupEtiquettePlanner.MAX_MEMBER_OVERRIDES.toLong(),
            c.long("max_member_overrides"),
        )

        val prefCases = root.arr("group_etiquette_preference_cases")
        assertEquals(7, prefCases.size)
        for (raw in prefCases) {
            val tc = raw as CollabJsonValue.Obj
            val name = tc.str("name")
            val mode = GroupEtiquettePreferenceMode.fromWire(tc.optStr("mode_raw"))
            val rawHold = tc.optLong("burst_hold_seconds")?.toInt()
            val pref = GroupEtiquettePreference(mode = mode, burstHoldSeconds = rawHold)
            assertEquals(name, tc.str("expected_mode"), pref.mode.wireName)
            assertEquals(
                name,
                tc.optLong("expected_effective_hold_sec")?.toInt(),
                pref.effectiveBurstHoldSeconds,
            )
            assertEquals(name, tc.bool("expected_valid_wire"), pref.isValidWire)
            assertEquals(name, tc.str("expected_canonical_json"), pref.toCanonicalJson())
        }
    }

    @Test
    fun holdBurstWireBoundsAndCoalescerScenariosMatchGoldenVectors() {
        val wireCases = root.arr("hold_burst_wire_bounds_cases")
        assertEquals(8, wireCases.size)
        for (raw in wireCases) {
            val tc = raw as CollabJsonValue.Obj
            val name = tc.str("name")
            val decoded =
                EtiquettePayload.decodeWire(
                    json = tc.str("wire_json"),
                    createdAtMs = 1_768_478_400_000L,
                    transportSilent = false,
                )
            assertEquals(name, tc.bool("expected_valid"), decoded.payload != null)
            assertEquals(
                name,
                tc.optLong("expected_hold_sec")?.toInt(),
                decoded.payload?.burstHoldSec,
            )
        }

        val scenarios = root.arr("hold_burst_coalescer_scenarios")
        assertEquals(3, scenarios.size)
        for (rawScenario in scenarios) {
            val sc = rawScenario as CollabJsonValue.Obj
            val name = sc.str("name")
            val schedule = sc.optObj("receiver_schedule")?.let { parseSchedule(it) }
            var window: HoldBurstWindowState? = null
            sc.arr("steps").forEachIndexed { idx, rawStep ->
                val step = rawStep as CollabJsonValue.Obj
                val label = "$name#$idx"
                val res =
                    HoldBurstCoalescer.scheduleOrCoalesce(
                        existing = window,
                        messageId = step.str("message_id"),
                        nowMs = step.long("now_ms"),
                        requestedHoldSec = step.optLong("requested_hold_sec")?.toInt(),
                        receiverSchedule = schedule,
                    )
                assertEquals(label, step.long("expected_release_at_ms"), res.releaseAtMs)
                assertEquals(label, step.bool("expected_coalesced"), res.coalesced)
                assertEquals(label, step.bool("expected_capped"), res.cappedAtCeiling)
                assertEquals(
                    label,
                    step.bool("expected_overridden_quiet"),
                    res.overriddenByQuietWindow,
                )
                assertEquals(label, step.long("expected_burst_count").toInt(), res.burstCount)
                assertEquals(label, step.bool("expected_has_open_state"), res.state != null)
                window = res.state
            }
        }
    }

    @Test
    fun directAndGroupBroadcastWirePlansAndNegativeValidationMatchGoldenVectors() {
        val directCases = root.arr("direct_etiquette_wire_plan_cases")
        assertEquals(4, directCases.size)
        for (raw in directCases) {
            val tc = raw as CollabJsonValue.Obj
            val name = tc.str("name")
            val plan =
                DirectEtiquetteWirePlanner.planDirect(
                    etiquette = parseEtiquetteInput(tc.optObj("etiquette")),
                    createdAtMs = tc.long("created_at_ms"),
                    resolvedDeliverAtMs = tc.optLong("resolved_deliver_at_ms"),
                    transportSilent = tc.bool("transport_silent"),
                    isNonTimelineControl = tc.bool("is_non_timeline_control"),
                    urgency = tc.optStr("urgency"),
                )
            assertEquals(name, tc.bool("expected_silent"), plan.silent)
            assertEquals(name, tc.optStr("expected_delivery_mode"), plan.deliveryMode?.wireName)
            assertEquals(name, tc.optLong("expected_wake_bucket_at_ms"), plan.wakeBucketAtMs)
            assertEquals(
                name,
                tc.optLong("expected_burst_hold_seconds")?.toInt(),
                plan.burstHoldSeconds,
            )
        }

        val groupCases = root.arr("group_broadcast_plan_cases")
        assertEquals(4, groupCases.size)
        for (raw in groupCases) {
            val tc = raw as CollabJsonValue.Obj
            val name = tc.str("name")
            val members =
                tc.arr("members").map { rawMember ->
                    val m = rawMember as CollabJsonValue.Obj
                    val hint =
                        m.optObj("routine_hint")?.let {
                            PeerRoutineHint.parseWire(
                                it.toCanonicalJson(),
                                EtiquetteTrustContext(isTrusted = true),
                            )
                        }
                    GroupBroadcastMemberEtiquetteInput(
                        memberId = m.str("member_id"),
                        tz = m.optStr("tz"),
                        routineHint = hint,
                        explicitMode =
                            m.optStr("explicit_mode")?.let { WireDeliveryMode.fromWire(it) },
                        explicitBurstHoldSec = m.optLong("explicit_burst_hold_sec")?.toInt(),
                    )
                }
            val plan =
                GroupEtiquettePlanner.planBroadcast(
                    etiquette = parseEtiquetteInput(tc.optObj("etiquette")),
                    createdAtMs = tc.long("created_at_ms"),
                    senderTz = tc.str("sender_tz"),
                    members = members,
                    transportSilent = tc.bool("transport_silent"),
                    isControl = tc.bool("is_control"),
                )
            assertEquals(name, tc.bool("expected_valid_for_backend"), plan.isValidForBackend())
            assertEquals(name, tc.str("expected_canonical_wire_json"), plan.toCanonicalWireJson())
        }

        val negCases = root.arr("broadcast_validation_negative_cases")
        assertEquals(8, negCases.size)
        for (raw in negCases) {
            val tc = raw as CollabJsonValue.Obj
            val name = tc.str("name")
            val memberWakes =
                tc.obj("member_wake_buckets_ms").entries.mapValues { (_, v) ->
                    requireNotNull(v.asLongOrNull())
                }
            val memberModes =
                tc.obj("member_delivery_modes").entries.mapValues { (_, v) ->
                    requireNotNull(WireDeliveryMode.fromWire(v.asStringOrNull()))
                }
            val memberHolds =
                tc.obj("member_burst_hold_seconds").entries.mapValues { (_, v) ->
                    requireNotNull(v.asLongOrNull()).toInt()
                }
            val plan =
                GroupBroadcastEtiquetteWirePlan(
                    isControl = tc.bool("is_control"),
                    silent = tc.bool("silent"),
                    deliveryMode =
                        tc.optStr("delivery_mode")?.let { WireDeliveryMode.fromWire(it) },
                    wakeBucketAtMs = tc.optLong("wake_bucket_at_ms"),
                    burstHoldSeconds = tc.optLong("burst_hold_seconds")?.toInt(),
                    memberWakeBucketsMs = memberWakes,
                    memberDeliveryModes = memberModes,
                    memberBurstHoldSeconds = memberHolds,
                )
            assertEquals(name, tc.bool("expected_valid"), plan.isValidForBackend())
        }
    }

    @Test
    fun groupReceiverWakeDeferralPhase4PolicyAndPushMetadataMatchGoldenVectors() {
        val wakeCases = root.arr("group_receiver_wake_deferral_cases")
        assertEquals(9, wakeCases.size)
        for (raw in wakeCases) {
            val tc = raw as CollabJsonValue.Obj
            val name = tc.str("name")
            val verdict =
                GroupEtiquettePlanner.resolveReceiverWakeDeferral(
                    pushLevel = requireNotNull(GroupPushLevel.fromWire(tc.str("push_level"))),
                    isMentioned = tc.bool("is_mentioned"),
                    senderDefaultMode =
                        tc.optStr("sender_default_mode")?.let { WireDeliveryMode.fromWire(it) },
                    senderMemberMode =
                        tc.optStr("sender_member_mode")?.let { WireDeliveryMode.fromWire(it) },
                    senderDefaultWakeBucketMs = tc.optLong("sender_default_wake_bucket_ms"),
                    senderMemberWakeBucketMs = tc.optLong("sender_member_wake_bucket_ms"),
                    senderBurstHoldSeconds = tc.optLong("sender_burst_hold_seconds")?.toInt(),
                    cursorPreference =
                        GroupEtiquettePreference.fromWire(
                            tc.optStr("cursor_mode"),
                            tc.optLong("cursor_burst_hold_seconds")?.toInt(),
                        ),
                    devicePreference =
                        GroupEtiquettePreference.fromWire(
                            tc.optStr("device_mode"),
                            tc.optLong("device_burst_hold_seconds")?.toInt(),
                        ),
                    nowMs = tc.long("now_ms"),
                    activeQuietWindowEndMs = tc.optLong("active_quiet_window_end_ms"),
                )
            assertEquals(name, tc.str("expected_route"), verdict.route.wireName)
            assertEquals(name, tc.optLong("expected_wake_bucket_at_ms"), verdict.wakeBucketAtMs)
            assertEquals(
                name,
                tc.optLong("expected_burst_hold_seconds")?.toInt(),
                verdict.burstHoldSeconds,
            )
            assertEquals(name, tc.str("expected_reason"), verdict.reason)
        }

        val policyCases = root.arr("etiquette_policy_phase4_cases")
        assertEquals(5, policyCases.size)
        for (raw in policyCases) {
            val tc = raw as CollabJsonValue.Obj
            val name = tc.str("name")
            val decision =
                EtiquettePolicy.resolve(
                    EtiquettePolicyInput(
                        nowMs = tc.long("now_ms"),
                        createdAtMs = tc.long("created_at_ms"),
                        contactOverride =
                            ContactEtiquetteOverride.fromWire(tc.str("contact_override")),
                        receiverSchedule =
                            tc.optObj("receiver_schedule")?.let { parseSchedule(it) },
                        senderMode = requireNotNull(EtiquetteMode.fromWire(tc.str("sender_mode"))),
                        senderBurstHoldSec = tc.optLong("sender_burst_hold_sec")?.toInt(),
                        existingBurstStartedAtMs = tc.optLong("existing_burst_started_at_ms"),
                        existingBurstFireAtMs = tc.optLong("existing_burst_fire_at_ms"),
                        existingBurstCapAtMs = tc.optLong("existing_burst_cap_at_ms"),
                        receiverEtiquetteMode =
                            GroupEtiquettePreferenceMode.fromWire(
                                tc.str("receiver_etiquette_mode")
                            ),
                        receiverBurstHoldSec = tc.optLong("receiver_burst_hold_sec")?.toInt(),
                    )
                )
            assertEquals(name, tc.str("expected_action"), decision.action.wireName)
            assertEquals(name, tc.str("expected_reason"), decision.reason)
            assertEquals(name, tc.optLong("expected_deliver_at_ms"), decision.deliverAlertAtMs)
            assertEquals(
                name,
                tc.bool("expected_sender_sees_hold_status"),
                decision.senderSeesHoldStatus,
            )
        }

        val pushCases = root.arr("push_wake_metadata_cases")
        assertEquals(5, pushCases.size)
        for (raw in pushCases) {
            val tc = raw as CollabJsonValue.Obj
            val name = tc.str("name")
            val fields = tc.obj("fields").entries.mapValues { (_, v) -> v.asStringOrNull() }
            val parsed = PushWakeNotificationMetadata.parse(fields)
            assertEquals(name, tc.bool("expected_is_inbox_changed"), parsed.isInboxChanged)
            assertEquals(name, tc.bool("expected_is_wake_v1"), parsed.isWakeV1)
            assertEquals(
                name,
                tc.optLong("expected_burst_count")?.toInt(),
                parsed.burstCount,
            )
            assertEquals(name, tc.bool("expected_is_hold_burst_wake"), parsed.isHoldBurstWake)
        }

        // Anti-pull-forward replay guard retains larger burstHoldSec
        val existingBurst =
            EtiquettePayload(
                mode = EtiquetteMode.HOLD_BURST,
                burstGroupId = "550e8400-e29b-41d4-a716-446655440009",
                burstHoldSec = 150,
            )
        val replayedBurst =
            EtiquettePayload(
                mode = EtiquetteMode.HOLD_BURST,
                burstGroupId = "550e8400-e29b-41d4-a716-446655440009",
                burstHoldSec = 90,
            )
        val reconciled =
            EtiquetteMutationGuard.reconcileIncomingReplay(existingBurst, replayedBurst)
        assertEquals(EtiquetteMode.HOLD_BURST, reconciled.mode)
        assertEquals(150, reconciled.burstHoldSec)
        assertNotNull(reconciled.burstGroupId)
        assertNull(GroupEtiquettePreferenceMode.fromWireStrict("unknown_mode"))
        assertFalse(WireDeliveryMode.CONTROL.isAllowedForGroupMember)
        assertTrue(WireDeliveryMode.HOLD_BURST.isAllowedForGroupMember)
    }
}
