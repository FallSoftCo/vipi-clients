package co.fallsoft.vipi.etiquette

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.PeerTimezoneCalculator
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Loads `qa/protocol/etiquette-vectors-v1.json` directly from disk and verifies 100% cross-platform
 * parity for Unified `LocalRoutine`, `routine_hint`, `EtiquettePayload`, `EtiquetteSlotResolver`,
 * `PushWakeScheduleMath`, `EtiquettePolicy.resolve`, `DeferredThreadStateMachine`, and 14-locale
 * `PeerTimezoneCalculator` whisper labels.
 */
class EtiquetteVectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) { "Failed to parse etiquette vectors at ${file.absolutePath}" }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/etiquette-vectors-v1.json"),
                File("../qa/protocol/etiquette-vectors-v1.json"),
                File("qa/protocol/etiquette-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error(
                "Missing qa/protocol/etiquette-vectors-v1.json (cwd=${File(".").absolutePath})"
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

    private fun CollabJsonValue.Obj.optBool(key: String): Boolean? = entries[key]?.asBoolOrNull()

    private fun decodeHex(hex: String): ByteArray {
        require(hex.length % 2 == 0)
        return ByteArray(hex.length / 2) { idx ->
            hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
        }
    }

    private fun parseSchedule(raw: CollabJsonValue.Obj): LocalRoutineSchedule {
        val exception =
            raw.optObj("exception")?.let { ex ->
                LocalRoutineException(
                    kind = requireNotNull(LocalRoutineExceptionKind.fromWire(ex.str("kind"))),
                    zone = requireNotNull(VipiTownZone.fromWire(ex.str("zone"))),
                    vibe = requireNotNull(VipiTownVibe.fromWire(ex.str("vibe"))),
                    expiresAtMs = ex.long("expires_at_ms"),
                )
            }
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
            exception = exception,
        )
    }

    private fun parseTrust(raw: CollabJsonValue.Obj): EtiquetteTrustContext =
        EtiquetteTrustContext(
            isTrusted = raw.bool("is_trusted"),
            isBlocked = raw.bool("is_blocked"),
            isGuest = raw.bool("is_guest"),
            hasUnreviewedIdentityChange = raw.bool("has_unreviewed_identity_change"),
        )

    private fun parseRoutineHintObj(raw: CollabJsonValue.Obj?): PeerRoutineHint? {
        if (raw == null) return null
        return PeerRoutineHint.parseWire(
            raw.toCanonicalJson(),
            EtiquetteTrustContext(isTrusted = true),
        )
    }

    @Test
    fun protocolConstantsAndBackupStrippingKindsMatchGoldenSpec() {
        assertEquals(1L, root.long("schema_version"))
        val c = root.obj("constants")
        assertEquals(EtiquettePayload.VERSION.toLong(), c.long("etiquette_version"))
        assertEquals(PeerRoutineHint.VERSION.toLong(), c.long("routine_hint_version"))
        assertEquals(EtiquettePayload.MAX_DEFER_HORIZON_MS, c.long("max_defer_horizon_ms"))
        assertEquals(EtiquettePayload.MIN_CUSTOM_LEAD_MS, c.long("min_custom_lead_ms"))
        assertEquals(
            LocalRoutineEngine.ROUTINE_QUANTUM_MIN.toLong(),
            c.long("routine_block_quantum_min"),
        )
        assertEquals(
            LocalRoutineEngine.SERVER_QUIET_QUANTUM_MIN.toLong(),
            c.long("server_quiet_quantum_min"),
        )
        assertEquals(PushWakeScheduleMath.WAKE_BUCKET_MS, c.long("push_wake_bucket_ms"))
        assertEquals(PeerRoutineHint.MAX_WINDOWS.toLong(), c.long("max_routine_hint_windows"))
        assertEquals(EtiquettePolicy.URGENT_KNOCK_COOLDOWN_MS, c.long("urgent_knock_cooldown_ms"))
        assertEquals(EtiquettePayload.MIN_BURST_HOLD_SEC.toLong(), c.long("burst_hold_min_sec"))
        assertEquals(EtiquettePayload.MAX_BURST_HOLD_SEC.toLong(), c.long("burst_hold_max_sec"))
        assertEquals(
            EtiquettePayload.REQUIRED_CHAT_FEATURES_VERSION.toLong(),
            c.long("required_chat_features_version_for_visible_message"),
        )

        val stripped =
            c.arr("history_backup_stripped_vault_kinds").mapNotNull { it.asStringOrNull() }
        assertEquals(
            DeferredThreadStateMachine.HISTORY_BACKUP_STRIPPED_VAULT_KINDS,
            stripped.toSet(),
        )
        for (kind in stripped) {
            assertTrue(DeferredThreadStateMachine.shouldStripVaultKindFromBackup(kind))
        }
        assertFalse(DeferredThreadStateMachine.shouldStripVaultKindFromBackup("incoming"))
        assertFalse(DeferredThreadStateMachine.shouldStripVaultKindFromBackup("routine-local"))
    }

    @Test
    fun peerTimezoneWhisper14LocalesMatchGoldenVectors() {
        val cases = root.arr("peer_timezone_whisper_i18n_cases")
        assertEquals(15, cases.size)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val locale = c.str("locale")
            val actual =
                PeerTimezoneCalculator.formatLabelForPeer(
                    formattedTime = c.str("clock"),
                    peerDisplayName = c.str("peer_name"),
                    localeIdentifier = locale,
                )
            assertEquals("locale=$locale", c.str("expected"), actual)
        }
    }

    @Test
    fun localRoutineRoundingDstOvernightAndServerQuietWindowsMatchGoldenVectors() {
        val lr = root.obj("local_routine")
        val roundingCases = lr.arr("rounding_30m_cases")
        assertEquals(4, roundingCases.size)
        for (raw in roundingCases) {
            val c = raw as CollabJsonValue.Obj
            val rawStart = c.long("raw_start_min").toInt()
            val rawEnd = c.long("raw_end_min").toInt()
            val rounded = LocalRoutineEngine.roundWindowTo30Min(rawStart, rawEnd)
            if (c.bool("kept")) {
                assertNotNull(rounded)
                assertEquals(c.long("expected_start_min").toInt(), rounded!!.first)
                assertEquals(c.long("expected_end_min").toInt(), rounded.second)
            } else {
                assertNull(rounded)
            }
        }

        val evalCases = lr.arr("evaluation_cases")
        assertEquals(10, evalCases.size)
        for (raw in evalCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val eval =
                LocalRoutineEngine.evaluate(parseSchedule(c.obj("schedule")), c.long("now_ms"))
            assertEquals(name, c.bool("expected_is_alert_holding"), eval.isAlertHolding)
            assertEquals(name, c.optStr("expected_active_kind"), eval.activeKind?.wireName)
            assertEquals(name, c.str("expected_zone"), eval.zone.wireName)
            assertEquals(name, c.str("expected_vibe"), eval.vibe.wireName)
            assertEquals(name, c.optLong("expected_hold_ends_at_ms"), eval.holdEndsAtMs)
        }

        val travelCases = lr.arr("timezone_travel_and_server_quiet_cases")
        assertEquals(5, travelCases.size)
        for (raw in travelCases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val res =
                LocalRoutineEngine.applyTimezoneTravel(
                    schedule = parseSchedule(c.obj("schedule")),
                    newTz = c.str("new_tz"),
                    nowMs = c.long("now_ms"),
                    previousRevision = c.long("previous_revision"),
                )
            assertEquals(name, c.str("expected_tz"), res.updatedSchedule.tz)
            assertEquals(name, c.bool("expected_tz_changed"), res.tzChanged)
            assertEquals(name, c.long("expected_revision"), res.revision)
            assertEquals(
                name,
                c.bool("expected_server_quiet_enabled"),
                res.serverQuietWindow.enabled,
            )
            val expectedBlocks =
                c.arr("expected_utc_blocks").map { item ->
                    val b = item as CollabJsonValue.Obj
                    ServerQuietUtcBlock(
                        startUtcMin = b.long("start_utc_min").toInt(),
                        endUtcMin = b.long("end_utc_min").toInt(),
                    )
                }
            assertEquals(name, expectedBlocks, res.serverQuietWindow.blocksUtc)
        }
    }

    @Test
    fun routineHintOutboundPrivacyInboundValidationAndRevisionMonotonicityMatchGoldenVectors() {
        val rh = root.obj("routine_hint_cases")
        for (raw in rh.arr("outbound_derivation_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val hint =
                LocalRoutineEngine.deriveRoutineHint(
                    schedule = parseSchedule(c.obj("schedule")),
                    revision = c.long("revision"),
                    trust = parseTrust(c.obj("trust")),
                )
            if (c.bool("expected_emitted")) {
                assertNotNull(name, hint)
                assertEquals(name, c.str("expected_canonical_json"), hint!!.toCanonicalJson())
            } else {
                assertNull(name, hint)
            }
        }

        for (raw in rh.arr("inbound_wire_validation_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val parsed = PeerRoutineHint.parseWire(c.str("wire_json"), parseTrust(c.obj("trust")))
            if (c.bool("expected_valid")) {
                assertNotNull(name, parsed)
                assertEquals(name, c.optBool("expected_enabled"), parsed!!.enabled)
                assertEquals(
                    name,
                    c.optLong("expected_window_count")?.toInt(),
                    parsed.windows.size,
                )
            } else {
                assertNull(name, parsed)
            }
        }

        for (raw in rh.arr("revision_monotonicity_cases")) {
            val c = raw as CollabJsonValue.Obj
            assertEquals(
                c.bool("expected_accepted"),
                PeerRoutineHint.shouldAcceptRevision(
                    c.long("stored_revision"),
                    c.long("incoming_revision"),
                ),
            )
        }
    }

    @Test
    fun etiquetteWireSlotsComposerSheetGroupsV2PushWakesAndAntiPullForwardMatchGoldenVectors() {
        val section = root.obj("etiquette_wire_and_slots")

        for (raw in section.arr("wire_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val decoded =
                EtiquettePayload.decodeWire(
                    json = c.str("wire_json"),
                    createdAtMs = c.long("created_at_ms"),
                    transportSilent = c.bool("transport_silent"),
                )
            assertEquals(name, c.bool("expected_valid"), decoded.payload != null)
            assertEquals(name, c.str("expected_effective_mode"), decoded.effectiveMode.wireName)
            assertEquals(
                name,
                c.optLong("expected_clamped_deliver_at_ms"),
                decoded.payload?.deliverAlertAtMs,
            )
            if (decoded.payload != null) {
                assertEquals(
                    name,
                    c.long("expected_required_chat_features_version").toInt(),
                    decoded.payload.requiredChatFeaturesVersion,
                )
            }
        }

        for (raw in section.arr("slot_resolution_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val slot =
                EtiquetteSlotResolver.resolveBucket(
                    bucket = requireNotNull(EtiquetteBucket.fromWire(c.str("bucket"))),
                    nowMs = c.long("now_ms"),
                    senderTz = c.str("sender_tz"),
                    peerRoutineHint = parseRoutineHintObj(c.optObj("peer_routine_hint")),
                    peerTimezoneId = c.optStr("peer_timezone_id"),
                )
            assertEquals(name, c.long("expected_deliver_at_ms"), slot.deliverAlertAtMs)
            assertEquals(name, c.str("expected_target_tz"), slot.targetTz)
        }

        for (raw in section.arr("custom_pick_time_cases")) {
            val c = raw as CollabJsonValue.Obj
            val res =
                EtiquetteSlotResolver.validateCustomPickTime(
                    nowMs = c.long("now_ms"),
                    pickedMs = c.long("picked_ms"),
                )
            assertEquals(c.bool("expected_valid"), res.isValid)
            assertEquals(c.optStr("expected_error"), res.errorCode)
        }

        for (raw in section.arr("composer_five_row_sheet_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val rows =
                EtiquetteSlotResolver.buildComposerSheetRows(
                    nowMs = c.long("now_ms"),
                    senderTz = c.str("sender_tz"),
                    peerRoutineHint = parseRoutineHintObj(c.optObj("peer_routine_hint")),
                    peerTimezoneId = c.optStr("peer_timezone_id"),
                )
            assertEquals(name, 5, rows.size)
            assertEquals(
                name,
                c.arr("expected_row_kinds").mapNotNull { it.asStringOrNull() },
                rows.map { it.kind.wireName },
            )
            assertEquals(
                name,
                c.arr("expected_row_timestamps_ms").map { it.asLongOrNull() },
                rows.map { it.deliverAlertAtMs },
            )
        }

        for (raw in section.arr("push_wake_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val secret = decodeHex(c.str("secret_hex"))
            val bucket =
                PushWakeScheduleMath.quantizeTo30MinUtcBucket(
                    targetMs = c.long("target_ms"),
                    createdAtMs = c.long("created_at_ms"),
                )
            val jitter =
                PushWakeScheduleMath.deterministicJitterMs(
                    secret = secret,
                    deviceId = c.str("device_id"),
                    wakeBucketAtMs = bucket,
                    spreadMs = c.long("spread_ms"),
                )
            val fireAt =
                PushWakeScheduleMath.computeFireAtMs(
                    secret = secret,
                    deviceId = c.str("device_id"),
                    createdAtMs = c.long("created_at_ms"),
                    targetMs = c.long("target_ms"),
                    spreadMs = c.long("spread_ms"),
                )
            assertEquals(name, c.long("expected_wake_bucket_at_ms"), bucket)
            assertEquals(name, c.long("expected_jitter_ms"), jitter)
            assertEquals(name, c.long("expected_fire_at_ms"), fireAt)
        }

        for (raw in section.arr("groups_v2_member_resolution_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val members =
                c.arr("members").map { item ->
                    val m = item as CollabJsonValue.Obj
                    GroupEtiquetteMemberInput(
                        memberId = m.str("member_id"),
                        tz = m.str("tz"),
                    )
                }
            val resolved =
                EtiquetteSlotResolver.resolveGroupV2Members(
                    bucket = requireNotNull(EtiquetteBucket.fromWire(c.str("bucket"))),
                    createdAtMs = c.long("created_at_ms"),
                    members = members,
                )
            val expDeliver = c.obj("expected_member_deliver_at_ms")
            val expWake = c.obj("expected_member_wake_bucket_utc_ms")
            for (r in resolved) {
                assertEquals(name, expDeliver.long(r.memberId), r.deliverAlertAtMs)
                assertEquals(name, expWake.long(r.memberId), r.wakeBucketUtcMs)
            }
        }

        for (raw in section.arr("anti_pull_forward_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val original =
                EtiquettePayload(
                    mode = requireNotNull(EtiquetteMode.fromWire(c.str("original_mode"))),
                    deliverAlertAtMs = c.optLong("original_deliver_at_ms"),
                )
            val attempted =
                EtiquettePayload(
                    mode = requireNotNull(EtiquetteMode.fromWire(c.str("attempted_mode"))),
                    deliverAlertAtMs = c.optLong("attempted_deliver_at_ms"),
                )
            assertEquals(
                name,
                c.bool("expected_sender_edit_allowed"),
                EtiquetteMutationGuard.isSenderPostSendEditAllowed(original, attempted),
            )
            val reconciled = EtiquetteMutationGuard.reconcileIncomingReplay(original, attempted)
            assertEquals(name, c.str("expected_replay_mode"), reconciled.mode.wireName)
            assertEquals(
                name,
                c.optLong("expected_replay_deliver_at_ms"),
                reconciled.deliverAlertAtMs,
            )
        }

        for (raw in section.arr("whisper_pill_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val pill =
                EtiquetteSlotResolver.evaluateWhisperPill(
                    nowMs = c.long("now_ms"),
                    senderTz = c.str("sender_tz"),
                    peerName = c.str("peer_name"),
                    localeIdentifier = c.str("locale"),
                    peerRoutineHint = parseRoutineHintObj(c.optObj("peer_routine_hint")),
                    peerTimezoneId = c.optStr("peer_timezone_id"),
                    trust = parseTrust(c.obj("trust")),
                )
            assertEquals(name, c.bool("expected_visible"), pill.isVisible)
            assertEquals(name, c.optStr("expected_reason"), pill.reason)
            assertEquals(name, c.optLong("expected_hold_until_ms"), pill.holdUntilMs)
        }
    }

    @Test
    fun etiquettePolicyPrecedenceMatrixMatchesAll19GoldenVectors() {
        val cases = root.arr("etiquette_policy_precedence_cases")
        assertEquals(19, cases.size)
        for (raw in cases) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val input =
                EtiquettePolicyInput(
                    nowMs = c.long("now_ms"),
                    createdAtMs = c.long("created_at_ms"),
                    accountState = EtiquetteAccountState.fromWire(c.str("account_state")),
                    isBlocked = c.bool("is_blocked"),
                    hasUnreviewedIdentityChange = c.bool("has_unreviewed_identity_change"),
                    isNonTimelineControl = c.bool("is_non_timeline_control"),
                    isChatMuted = c.bool("is_chat_muted"),
                    isTrusted = c.bool("is_trusted"),
                    isGuestPeer = c.bool("is_guest_peer"),
                    osFocusActive = c.bool("os_focus_active"),
                    contactOverride = ContactEtiquetteOverride.fromWire(c.str("contact_override")),
                    vipUrgentOnly = c.bool("vip_urgent_only"),
                    globalUrgentKnockEnabled = c.bool("global_urgent_knock_enabled"),
                    lastUrgentKnockAtMs = c.optLong("last_urgent_knock_at_ms"),
                    receiverSchedule = c.optObj("receiver_schedule")?.let { parseSchedule(it) },
                    senderMode = requireNotNull(EtiquetteMode.fromWire(c.str("sender_mode"))),
                    senderDeliverAtMs = c.optLong("sender_deliver_at_ms"),
                    isRepeatedBurst = c.bool("is_repeated_burst"),
                    allowCustomSound = c.bool("allow_custom_sound"),
                )
            val decision = EtiquettePolicy.resolve(input)
            assertEquals(name, c.str("expected_action"), decision.action.wireName)
            assertEquals(name, c.str("expected_reason"), decision.reason)
            assertEquals(name, c.optLong("expected_deliver_at_ms"), decision.deliverAlertAtMs)
            assertEquals(name, c.str("expected_sound"), decision.sound.wireName)
            assertEquals(name, c.str("expected_interruption"), decision.interruption.wireName)
            assertEquals(name, c.bool("expected_is_urgent_knock"), decision.isUrgentKnock)
            assertEquals(
                name,
                c.bool("expected_sender_sees_hold_status"),
                decision.senderSeesHoldStatus,
            )
        }
    }

    @Test
    fun heldToReleasedStateMachineAndCancellationScenariosMatchGoldenVectors() {
        val scenarios = root.arr("held_to_released_state_machine_cases")
        assertEquals(7, scenarios.size)
        for (rawScenario in scenarios) {
            val sc = rawScenario as CollabJsonValue.Obj
            val name = sc.str("name")
            val init = sc.obj("initial")
            var state =
                DeferredThreadState(
                    releasedUnreadCount = init.long("released_unread").toInt(),
                    manualUnread = init.bool("manual_unread"),
                    archived = init.bool("archived"),
                    muted = init.bool("muted"),
                )
            sc.arr("steps").forEachIndexed { idx, rawStep ->
                val step = rawStep as CollabJsonValue.Obj
                val label = "$name#$idx"
                val event =
                    when (val ev = step.str("event")) {
                        "incoming_deferred" ->
                            DeferredThreadEvent.IncomingDeferredHold(
                                messageId = step.str("message_id"),
                                releaseAtMs = step.long("release_at_ms"),
                                nowMs = step.long("now_ms"),
                            )
                        "incoming_whisper" ->
                            DeferredThreadEvent.IncomingWhisper(step.str("message_id"))
                        "incoming_immediate" ->
                            DeferredThreadEvent.IncomingImmediateAlert(step.str("message_id"))
                        "advance_clock" ->
                            DeferredThreadEvent.AdvanceClock(nowMs = step.long("now_ms"))
                        "open_thread" -> DeferredThreadEvent.OpenOrReadThread
                        "set_muted" -> DeferredThreadEvent.SetMuted(step.bool("muted"))
                        "peer_blocked" -> DeferredThreadEvent.PeerBlockedOrIdentityChanged
                        "delete_or_expire_message" ->
                            DeferredThreadEvent.DeleteOrExpireMessage(step.str("message_id"))
                        "account_erased" -> DeferredThreadEvent.AccountSignedOutOrErased
                        "manual_release_now" -> DeferredThreadEvent.ManualReleaseNow
                        else -> error("Unknown step event '$ev'")
                    }
                state = DeferredThreadStateMachine.step(state, event)
                assertEquals(
                    label,
                    step.long("expected_visible_unread").toInt(),
                    state.visibleUnreadCount,
                )
                assertEquals(label, step.bool("expected_shows_unread"), state.showsUnreadDot)
                assertEquals(
                    label,
                    step.long("expected_badge").toInt(),
                    state.appBadgeContribution,
                )
                assertEquals(label, step.bool("expected_archived"), state.archived)
                assertEquals(
                    label,
                    step.long("expected_held_count").toInt(),
                    state.heldMessages.size,
                )
                assertEquals(
                    label,
                    step.optLong("expected_pending_alarm_ms"),
                    state.pendingOsAlarmAtMs,
                )
                assertEquals(
                    label,
                    step.long("expected_fired_notifications").toInt(),
                    state.firedNotificationsCount,
                )
                step.optLong("expected_last_collapsed_count")?.let { expCollapsed ->
                    assertEquals(label, expCollapsed.toInt(), state.lastCollapsedNotificationCount)
                }
            }
        }
    }

    @Test
    fun securityLifecycleAndSerializationEdgeInvariantsHold() {
        // 1. Canonical JSON round-trip on EtiquettePayload strips any non-null note
        val payload =
            EtiquettePayload(
                mode = EtiquetteMode.DEFER,
                bucket = EtiquetteBucket.MID_MORNING,
                deliverAlertAtMs = 1_768_500_000_000L,
                targetTz = "Asia/Tokyo",
                note = "should-never-serialize",
            )
        val wire = payload.toCanonicalJson()
        assertFalse(wire.contains("should-never-serialize"))
        val decoded = EtiquettePayload.decodeWire(wire, 1_768_490_000_000L, transportSilent = false)
        assertEquals(EtiquetteMode.DEFER, decoded.payload?.mode)
        assertEquals(1_768_500_000_000L, decoded.payload?.deliverAlertAtMs)

        // 2. ZONE_OVERRIDE exception overrides VipiTown zone while preserving underlying downtime
        // hold
        val sched =
            LocalRoutineSchedule(
                tz = "UTC",
                blocks =
                    listOf(
                        LocalRoutineBlock(
                            id = "sleep",
                            kind = RoutineWindowKind.DOWNTIME,
                            zone = VipiTownZone.SLEEPING,
                            vibe = VipiTownVibe.QUIET,
                            days = WeekdayMask.ALL_DAYS,
                            startMin = 0,
                            endMin = 420,
                        )
                    ),
                exception =
                    LocalRoutineException(
                        kind = LocalRoutineExceptionKind.ZONE_OVERRIDE,
                        zone = VipiTownZone.TRAVEL,
                        vibe = VipiTownVibe.AROUND,
                        expiresAtMs = 50_000_000L,
                    ),
            )
        val eval = LocalRoutineEngine.evaluate(sched, nowMs = 3_600_000L)
        assertTrue(eval.isAlertHolding)
        assertEquals(VipiTownZone.TRAVEL, eval.zone)
        assertEquals(VipiTownVibe.AROUND, eval.vibe)

        // 3. Fire-time TOCTOU fail-closed guard, idempotent duplicate hold, control no-op,
        // manualUnread badge
        var state = DeferredThreadState(manualUnread = true, archived = false, muted = false)
        assertEquals(1, state.appBadgeContribution)
        state = DeferredThreadStateMachine.step(state, DeferredThreadEvent.IncomingControl)
        assertEquals(1, state.appBadgeContribution)
        state =
            DeferredThreadStateMachine.step(
                state,
                DeferredThreadEvent.IncomingDeferredHold(
                    "dup-1",
                    releaseAtMs = 5_000L,
                    nowMs = 1_000L,
                ),
            )
        state =
            DeferredThreadStateMachine.step(
                state,
                DeferredThreadEvent.IncomingDeferredHold(
                    "dup-1",
                    releaseAtMs = 5_000L,
                    nowMs = 1_100L,
                ),
            )
        assertEquals(1, state.heldMessages.size)
        // Fire-time block race drops held messages and fires 0 notifications
        state =
            DeferredThreadStateMachine.step(
                state,
                DeferredThreadEvent.AdvanceClock(nowMs = 6_000L, isBlocked = true),
            )
        assertEquals(0, state.heldMessages.size)
        assertEquals(0, state.firedNotificationsCount)

        // Past-due IncomingDeferredHold releases immediately
        val immediate =
            DeferredThreadStateMachine.step(
                DeferredThreadState(),
                DeferredThreadEvent.IncomingDeferredHold(
                    "past-1",
                    releaseAtMs = 1_000L,
                    nowMs = 2_000L,
                ),
            )
        assertEquals(1, immediate.visibleUnreadCount)
        assertEquals(1, immediate.firedNotificationsCount)

        // Guest peer is always gated and denied custom sound / urgent knock
        val guestDecision =
            EtiquettePolicy.resolve(
                EtiquettePolicyInput(
                    nowMs = 10_000L,
                    createdAtMs = 10_000L,
                    isTrusted = true,
                    isGuestPeer = true,
                    contactOverride = ContactEtiquetteOverride.VIP,
                    globalUrgentKnockEnabled = true,
                    senderMode = EtiquetteMode.URGENT_KNOCK,
                    allowCustomSound = true,
                )
            )
        assertEquals(EtiquetteDecisionAction.GATE, guestDecision.action)
        assertEquals(EtiquetteSoundDecision.NONE, guestDecision.sound)
        assertFalse(guestDecision.isUrgentKnock)
    }

    @Test
    fun deriveServerQuietWindowDisablesWhenNoDowntimeBlocksExist() {
        val nowMs = 1_760_000_000_000L
        val emptySchedule =
            LocalRoutineSchedule(
                tz = "America/New_York",
                blocks = emptyList(),
                serverQuietWindowEnabled = true,
            )
        val emptyWindow = LocalRoutineEngine.deriveServerQuietWindow(emptySchedule, nowMs)
        assertFalse(emptyWindow.enabled)
        assertTrue(emptyWindow.blocksUtc.isEmpty())

        val focusOnlySchedule =
            LocalRoutineSchedule(
                tz = "America/New_York",
                blocks =
                    listOf(
                        LocalRoutineBlock(
                            id = "focus-1",
                            kind = RoutineWindowKind.FOCUS,
                            zone = VipiTownZone.WORK,
                            vibe = VipiTownVibe.FOCUS,
                            days = WeekdayMask.WEEKDAYS,
                            startMin = 540,
                            endMin = 1020,
                        )
                    ),
                serverQuietWindowEnabled = true,
            )
        val focusOnlyWindow = LocalRoutineEngine.deriveServerQuietWindow(focusOnlySchedule, nowMs)
        assertFalse(focusOnlyWindow.enabled)
        assertTrue(focusOnlyWindow.blocksUtc.isEmpty())
    }
}
