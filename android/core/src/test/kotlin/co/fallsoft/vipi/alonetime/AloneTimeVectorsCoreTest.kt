package co.fallsoft.vipi.alonetime

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.etiquette.ContactEtiquetteOverride
import co.fallsoft.vipi.etiquette.EtiquetteAccountState
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.EtiquettePolicyInput
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.LocalRoutineEngine
import co.fallsoft.vipi.etiquette.LocalRoutineException
import co.fallsoft.vipi.etiquette.LocalRoutineExceptionKind
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies 100% of shared canonical golden vectors in `qa/protocol/alone-time-vectors-v1.json` (`>=
 * 85` vectors, shared byte-for-byte with Swift `VipiCoreTests/AloneTimeVectorTests.swift`) plus
 * pure-core security, lifecycle, and degradation boundary branches.
 */
class AloneTimeVectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) { "Failed to parse alone-time vectors at ${file.absolutePath}" }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/alone-time-vectors-v1.json"),
                File("../qa/protocol/alone-time-vectors-v1.json"),
                File("qa/protocol/alone-time-vectors-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error(
                "Missing qa/protocol/alone-time-vectors-v1.json (cwd=${File(".").absolutePath})"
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

    private fun parseTrust(raw: CollabJsonValue.Obj): EtiquetteTrustContext =
        EtiquetteTrustContext(
            isTrusted = raw.bool("is_trusted"),
            isBlocked = raw.bool("is_blocked"),
            isGuest = raw.bool("is_guest"),
            hasUnreviewedIdentityChange = raw.bool("has_unreviewed_identity_change"),
        )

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

    @Test
    fun protocolConstantsVectorCountAndBackupStrippingMatchGoldenSpec() {
        assertEquals(AloneTimeConstants.SCHEMA_VERSION.toLong(), root.long("schema_version"))
        val declaredTotal = root.long("total_vector_count").toInt()
        assertTrue("Expected >= 85 golden vectors, got $declaredTotal", declaredTotal >= 85)

        val actualSectionSum =
            root.arr("vip_bypass_validation_cases").size +
                root.arr("vip_etiquette_delivery_cases").size +
                root.arr("session_lifecycle_scenario_cases").size +
                root.arr("sanctuary_presentation_cases").size +
                root.arr("shelf_validation_cases").size +
                root.arr("moments_kept_ledger_cases").size +
                root.arr("escalating_waiting_room_and_micro_interrupt_cases").size +
                root.arr("ios_device_activity_and_app_group_cases").size +
                root.arr("android_usage_stats_degradation_cases").size
        assertEquals(declaredTotal, actualSectionSum)
        assertEquals(104, actualSectionSum)

        val c = root.obj("constants")
        assertEquals(AloneTimeConstants.MAX_VIP_PEERS.toLong(), c.long("max_vip_peers"))
        assertEquals(AloneTimeConstants.MAX_SHELF_ITEMS.toLong(), c.long("max_shelf_items"))
        assertEquals(
            AloneTimeConstants.MIN_SESSION_DURATION_MS,
            c.long("min_session_duration_ms"),
        )
        assertEquals(
            AloneTimeConstants.DEFAULT_MANUAL_DURATION_MS,
            c.long("default_manual_duration_ms"),
        )
        assertEquals(
            AloneTimeConstants.MAX_SESSION_DURATION_MS,
            c.long("max_session_duration_ms"),
        )
        assertEquals(
            AloneTimeConstants.QUICK_CHECK_PASS_DURATION_MS,
            c.long("quick_check_pass_duration_ms"),
        )
        assertEquals(
            AloneTimeConstants.MAX_QUICK_CHECK_PASSES_PER_WINDOW.toLong(),
            c.long("max_quick_check_passes_per_window"),
        )
        assertEquals(
            AloneTimeConstants.EARLY_EXIT_AUTO_COOLDOWN_MS,
            c.long("early_exit_auto_cooldown_ms"),
        )
        assertEquals(
            AloneTimeConstants.MIN_MEANINGFUL_MOMENT_MS,
            c.long("min_meaningful_moment_ms"),
        )
        assertEquals(
            AloneTimeConstants.HAPTIC_BREATH_INHALE_SEC.toLong(),
            c.long("haptic_breath_inhale_sec"),
        )
        assertEquals(
            AloneTimeConstants.HAPTIC_BREATH_EXHALE_SEC.toLong(),
            c.long("haptic_breath_exhale_sec"),
        )
        assertEquals(
            AloneTimeConstants.ESCALATING_WAIT_SECONDS,
            c.arr("escalating_wait_seconds").map { it.asLongOrNull()!!.toInt() },
        )
        assertEquals(
            AloneTimeConstants.IOS_DEVICE_ACTIVITY_MIN_INTERVAL_MIN.toLong(),
            c.long("ios_device_activity_min_interval_min"),
        )
        assertEquals(
            AloneTimeConstants.MIN_DRIFT_THRESHOLD_SEC.toLong(),
            c.long("min_drift_threshold_sec"),
        )
        assertEquals(
            AloneTimeConstants.DEFAULT_DRIFT_THRESHOLD_SEC.toLong(),
            c.long("default_drift_threshold_sec"),
        )
        assertEquals(
            AloneTimeConstants.MAX_DRIFT_THRESHOLD_SEC.toLong(),
            c.long("max_drift_threshold_sec"),
        )
        assertEquals(
            AloneTimeConstants.MAX_APP_GROUP_SNAPSHOT_BYTES.toLong(),
            c.long("max_app_group_snapshot_bytes"),
        )
        assertEquals(
            AloneTimeConstants.MAX_OPAQUE_TOKEN_HASHES.toLong(),
            c.long("max_opaque_token_hashes"),
        )

        val stripped =
            c.arr("history_backup_stripped_vault_kinds").map { it.asStringOrNull()!! }.toSet()
        assertEquals(AloneTimeConstants.HISTORY_BACKUP_STRIPPED_VAULT_KINDS, stripped)
        for (kind in stripped) {
            assertTrue(AloneTimeSessionEngine.shouldStripVaultKindFromBackup(kind))
        }
        assertTrue(AloneTimeSessionEngine.shouldStripVaultKindFromBackup("deferred-alert"))
        assertFalse(AloneTimeSessionEngine.shouldStripVaultKindFromBackup("alone-time-shelf"))

        val allVaultKinds = c.arr("all_local_vault_kinds").map { it.asStringOrNull()!! }.toSet()
        assertEquals(AloneTimeConstants.ALL_LOCAL_VAULT_KINDS, allVaultKinds)

        val appGroupKeys = c.arr("app_group_snapshot_keys").map { it.asStringOrNull()!! }.toSet()
        assertEquals(AloneTimeConstants.APP_GROUP_SNAPSHOT_KEYS, appGroupKeys)
    }

    @Test
    fun vipBypassValidationAndEtiquetteDeliveryMatchGoldenVectors() {
        val valCases = root.arr("vip_bypass_validation_cases")
        assertEquals(12, valCases.size)
        for (raw in valCases) {
            val v = raw as CollabJsonValue.Obj
            val id = v.str("id")
            val candidates =
                v.arr("candidates").map { cRaw ->
                    val c = cRaw as CollabJsonValue.Obj
                    AloneTimeVipCandidate(
                        peerId = c.str("peer_id"),
                        trust = parseTrust(c.obj("trust")),
                        isPendingMessageRequest = c.bool("is_pending_request"),
                    )
                }
            val res = AloneTimeVipPolicy.validateCandidates(v.str("self_peer_id"), candidates)
            assertEquals(
                id,
                v.arr("expected_accepted").map { it.asStringOrNull()!! },
                res.acceptedPeerIds,
            )
            val expRejected =
                v.arr("expected_rejected").map { rRaw ->
                    val r = rRaw as CollabJsonValue.Obj
                    AloneTimeVipRejection(r.str("peer_id"), r.str("reason"))
                }
            assertEquals(id, expRejected, res.rejected)
        }

        val delCases = root.arr("vip_etiquette_delivery_cases")
        assertEquals(12, delCases.size)
        for (raw in delCases) {
            val v = raw as CollabJsonValue.Obj
            val id = v.str("id")
            val baseInput =
                EtiquettePolicyInput(
                    nowMs = v.long("now_ms"),
                    createdAtMs = v.long("created_at_ms"),
                    accountState = EtiquetteAccountState.fromWire(v.str("account_state")),
                    contactOverride = ContactEtiquetteOverride.fromWire(v.str("contact_override")),
                    vipUrgentOnly = v.bool("vip_urgent_only"),
                    globalUrgentKnockEnabled = v.bool("global_urgent_knock_enabled"),
                    senderMode = requireNotNull(EtiquetteMode.fromWire(v.str("sender_mode"))),
                    isRepeatedBurst = v.bool("is_repeated_burst"),
                    allowCustomSound = v.bool("allow_custom_sound"),
                )
            val decision =
                AloneTimeVipPolicy.resolveIncomingDelivery(
                    AloneTimeVipDeliveryInput(
                        selfPeerId = v.str("self_peer_id"),
                        senderPeerId = v.str("sender_peer_id"),
                        configuredVipPeerIds =
                            v.arr("configured_vips").map { it.asStringOrNull()!! },
                        senderTrust = parseTrust(v.obj("sender_trust")),
                        isPendingMessageRequest = v.bool("is_pending_request"),
                        aloneTimeSchedule = parseSchedule(v.obj("schedule")),
                        etiquetteInput = baseInput,
                    )
                )
            assertEquals(id, v.str("expected_action"), decision.action.wireName)
            assertEquals(id, v.str("expected_reason"), decision.reason)
            assertEquals(id, v.optLong("expected_deliver_at_ms"), decision.deliverAlertAtMs)
            assertEquals(id, v.str("expected_sound"), decision.sound.wireName)
            assertEquals(id, v.str("expected_interruption"), decision.interruption.wireName)
            assertEquals(id, v.bool("expected_is_urgent_knock"), decision.isUrgentKnock)
            assertEquals(id, v.bool("expected_sender_sees_hold"), decision.senderSeesHoldStatus)
        }
    }

    @Test
    fun sessionLifecycleStateMachineAndLocalRoutineProjectionMatchGoldenVectors() {
        val scenarios = root.arr("session_lifecycle_scenario_cases")
        assertEquals(14, scenarios.size)
        for (raw in scenarios) {
            val sc = raw as CollabJsonValue.Obj
            val scId = sc.str("id")
            val baseSchedule = parseSchedule(sc.obj("schedule"))
            var state = AloneTimeSessionState()
            for ((idx, stepRaw) in sc.arr("steps").withIndex()) {
                val step = stepRaw as CollabJsonValue.Obj
                val label = "$scId#$idx"
                val nowMs = step.long("now_ms")
                val event: AloneTimeSessionEvent =
                    when (val evName = step.str("event")) {
                        "manual_start" ->
                            AloneTimeSessionEvent.ManualStart(
                                nowMs = nowMs,
                                durationMs = step.long("duration_ms"),
                                zone = requireNotNull(VipiTownZone.fromWire(step.str("zone"))),
                                vibe = requireNotNull(VipiTownVibe.fromWire(step.str("vibe"))),
                            )
                        "sync_routine" ->
                            AloneTimeSessionEvent.SyncWithLocalRoutine(
                                nowMs = nowMs,
                                schedule = baseSchedule,
                                autoActivateOnAlertHold = step.bool("auto_activate"),
                            )
                        "record_drift" -> AloneTimeSessionEvent.RecordDriftDetected(nowMs = nowMs)
                        "request_quick_check" ->
                            AloneTimeSessionEvent.RequestQuickCheckPass(nowMs = nowMs)
                        "advance_clock" ->
                            AloneTimeSessionEvent.AdvanceClock(
                                nowMs = nowMs,
                                enableEndWindowReflection = step.bool("enable_reflection"),
                            )
                        "resume_from_reflection" ->
                            AloneTimeSessionEvent.ResumeFromReflection(nowMs = nowMs)
                        "complete_reflection" ->
                            AloneTimeSessionEvent.CompleteReflection(nowMs = nowMs)
                        "early_exit" ->
                            AloneTimeSessionEvent.EarlyExitOneTap(
                                nowMs = nowMs,
                                cooldownDurationMs = step.long("cooldown_ms"),
                            )
                        "account_erased" -> AloneTimeSessionEvent.AccountSignedOutOrErased
                        else -> error("Unknown lifecycle event '$evName' in $label")
                    }
                state = AloneTimeSessionEngine.step(state, event)
                assertEquals(label, step.str("expected_phase"), state.phase.wireName)
                assertEquals(label, step.str("expected_source"), state.source.wireName)
                assertEquals(
                    label,
                    step.optLong("expected_session_ends_at_ms"),
                    state.sessionEndsAtMs,
                )
                assertEquals(
                    label,
                    step.optLong("expected_quick_check_ends_at_ms"),
                    state.quickCheckEndsAtMs,
                )
                assertEquals(
                    label,
                    step.optLong("expected_anchor_ping_at_ms"),
                    state.anchorPingAtMs,
                )
                assertEquals(
                    label,
                    step.optLong("expected_cooldown_ends_at_ms"),
                    state.cooldownEndsAtMs,
                )
                assertEquals(
                    label,
                    step.long("expected_drift_count").toInt(),
                    state.driftCountInWindow,
                )
                assertEquals(
                    label,
                    step.long("expected_quick_checks_used").toInt(),
                    state.quickChecksUsedInWindow,
                )
                assertEquals(
                    label,
                    step.bool("expected_pending_unwind"),
                    state.pendingUnwindJournalOffer,
                )

                val projected =
                    AloneTimeSessionEngine.projectOntoRoutineSchedule(baseSchedule, state, nowMs)
                val routineEval = LocalRoutineEngine.evaluate(projected, nowMs)
                assertEquals(
                    label,
                    step.bool("expected_routine_holds_alerts"),
                    routineEval.isAlertHolding,
                )
            }
        }
    }

    @Test
    fun sanctuaryPresentationShelfAndMomentsKeptLedgerMatchGoldenVectors() {
        val sancCases = root.arr("sanctuary_presentation_cases")
        assertEquals(10, sancCases.size)
        for (raw in sancCases) {
            val v = raw as CollabJsonValue.Obj
            val id = v.str("id")
            val phase = requireNotNull(AloneTimePhase.fromWire(v.str("phase")))
            val sessionState =
                AloneTimeSessionState(
                    phase = phase,
                    source =
                        if (phase.isSanctuaryActive) AloneTimeActivationSource.MANUAL
                        else AloneTimeActivationSource.NONE,
                    zone = requireNotNull(VipiTownZone.fromWire(v.str("zone"))),
                    vibe = requireNotNull(VipiTownVibe.fromWire(v.str("vibe"))),
                    sessionEndsAtMs = v.optLong("session_ends_at_ms"),
                )
            val threads =
                v.arr("threads").map { tRaw ->
                    val t = tRaw as CollabJsonValue.Obj
                    SanctuaryChatCandidate(
                        threadId = t.str("thread_id"),
                        peerId = t.optStr("peer_id"),
                        isMeThread = t.bool("is_me"),
                        hasUrgentBreakthrough = t.bool("has_urgent"),
                    )
                }
            val projected =
                SanctuaryPresentationProjector.project(
                    SanctuaryPresentationInput(
                        nowMs = v.long("now_ms"),
                        sessionState = sessionState,
                        schedule = parseSchedule(v.obj("schedule")),
                        validatedVipPeerIds = v.arr("vips").map { it.asStringOrNull()!! },
                        threads = threads,
                        shareAmbientStatus = v.bool("share_ambient"),
                        ambientPreset =
                            requireNotNull(
                                AloneTimeAmbientPreset.fromWire(v.str("ambient_preset"))
                            ),
                        rounding =
                            requireNotNull(
                                AloneTimeRoundingGranularity.fromWire(v.str("rounding"))
                            ),
                    )
                )
            assertEquals(id, v.bool("expected_sanctuary_active"), projected.isSanctuaryActive)
            assertEquals(id, v.bool("expected_warm_palette"), projected.useWarmDesaturatedPalette)
            assertEquals(id, v.bool("expected_hide_badges"), projected.hideUnreadBadgeCounts)
            assertEquals(id, v.bool("expected_fold_chats"), projected.foldNonUrgentChats)
            assertEquals(
                id,
                v.arr("expected_visible_threads").map { it.asStringOrNull()!! },
                projected.visibleThreadIds,
            )
            assertEquals(
                id,
                v.long("expected_folded_count").toInt(),
                projected.foldedNonUrgentChatCount,
            )
            assertEquals(id, v.str("expected_zone"), projected.vipiTownZone.wireName)
            assertEquals(id, v.str("expected_vibe"), projected.vipiTownVibe.wireName)
            assertEquals(
                id,
                v.str("expected_emitted_preset"),
                projected.emittedAmbientPreset.wireName,
            )
            assertEquals(id, v.optLong("expected_until_ms"), projected.aloneTimeUntilMs)
        }

        val shelfCases = root.arr("shelf_validation_cases")
        assertEquals(12, shelfCases.size)
        for (raw in shelfCases) {
            val v = raw as CollabJsonValue.Obj
            val id = v.str("id")
            val candidates =
                v.arr("candidates").map { cRaw ->
                    val c = cRaw as CollabJsonValue.Obj
                    AloneTimeShelfItem(
                        id = c.str("id"),
                        kind = requireNotNull(AloneTimeShelfKind.fromWire(c.str("kind"))),
                        targetRef = c.str("target_ref"),
                        durationMinutes = c.long("duration_min").toInt(),
                    )
                }
            val res = AloneTimeShelfValidator.buildShelf(candidates)
            assertEquals(
                id,
                v.arr("expected_kept_ids").map { it.asStringOrNull()!! },
                res.shelf.items.map { it.id },
            )
            val expRejected =
                v.arr("expected_rejected").map { rRaw ->
                    val r = rRaw as CollabJsonValue.Obj
                    AloneTimeShelfRejection(r.str("id"), r.str("reason"))
                }
            assertEquals(id, expRejected, res.rejected)
        }

        val ledgerCases = root.arr("moments_kept_ledger_cases")
        assertEquals(10, ledgerCases.size)
        for (raw in ledgerCases) {
            val v = raw as CollabJsonValue.Obj
            val id = v.str("id")
            val rawParseJson = v.optStr("parse_json")
            if (rawParseJson != null) {
                val parsed = MomentsKeptLedger.parseLocalJson(rawParseJson)
                if (!v.bool("expected_valid_json")) {
                    assertNull(id, parsed)
                    continue
                }
                requireNotNull(parsed) { "Expected valid ledger JSON in $id" }
                assertEquals(id, rawParseJson, parsed.toCanonicalJson())
                assertEquals(id, v.long("expected_quiet_windows").toInt(), parsed.quietWindowsKept)
                assertEquals(id, v.long("expected_media").toInt(), parsed.mediaOffRampsEnjoyed)
                assertEquals(id, v.long("expected_hobbies").toInt(), parsed.offlineHobbiesEnjoyed)
                assertEquals(
                    id,
                    v.long("expected_immersion").toInt(),
                    parsed.immersionBitesEnjoyed,
                )
                assertEquals(
                    id,
                    v.long("expected_unwind").toInt(),
                    parsed.unwindJournalNotesSaved,
                )
                assertEquals(
                    id,
                    v.optLong("expected_last_day")?.toInt(),
                    parsed.lastUpdatedEpochDay,
                )
            } else {
                var ledger = MomentsKeptLedger.EMPTY
                for (evRaw in v.arr("events")) {
                    val ev = evRaw as CollabJsonValue.Obj
                    val event: MomentsKeptEvent =
                        when (val t = ev.str("type")) {
                            "session_ended" ->
                                MomentsKeptEvent.SessionEnded(
                                    elapsedDurationMs = ev.long("elapsed_ms"),
                                    epochDay = ev.long("epoch_day").toInt(),
                                )
                            "off_ramp" ->
                                MomentsKeptEvent.ShelfOffRampEnjoyed(
                                    kind =
                                        requireNotNull(AloneTimeShelfKind.fromWire(ev.str("kind"))),
                                    epochDay = ev.long("epoch_day").toInt(),
                                )
                            "unwind_saved" ->
                                MomentsKeptEvent.UnwindJournalSaved(
                                    epochDay = ev.long("epoch_day").toInt()
                                )
                            "account_deleted" -> MomentsKeptEvent.AccountDeletedOrErased
                            else -> error("Unknown ledger event '$t' in $id")
                        }
                    ledger = ledger.apply(event)
                }
                val serialized = ledger.toCanonicalJson()
                assertFalse(id, "streak" in serialized)
                assertEquals(id, ledger, MomentsKeptLedger.parseLocalJson(serialized))
                assertEquals(id, v.long("expected_quiet_windows").toInt(), ledger.quietWindowsKept)
                assertEquals(id, v.long("expected_media").toInt(), ledger.mediaOffRampsEnjoyed)
                assertEquals(id, v.long("expected_hobbies").toInt(), ledger.offlineHobbiesEnjoyed)
                assertEquals(
                    id,
                    v.long("expected_immersion").toInt(),
                    ledger.immersionBitesEnjoyed,
                )
                assertEquals(
                    id,
                    v.long("expected_unwind").toInt(),
                    ledger.unwindJournalNotesSaved,
                )
                assertEquals(
                    id,
                    v.optLong("expected_last_day")?.toInt(),
                    ledger.lastUpdatedEpochDay,
                )
            }
        }
    }

    @Test
    fun antiHabituationIosDeviceActivityAndAndroidUsageStatsMatchGoldenVectors() {
        val antiCases = root.arr("escalating_waiting_room_and_micro_interrupt_cases")
        assertEquals(14, antiCases.size)
        for (raw in antiCases) {
            val v = raw as CollabJsonValue.Obj
            val id = v.str("id")
            when (val kind = v.str("type")) {
                "wait_only" -> {
                    assertEquals(
                        id,
                        v.long("expected_wait_sec").toInt(),
                        EscalatingWaitingRoom.waitDurationSeconds(v.long("drift_index").toInt()),
                    )
                }
                "sequence" -> {
                    val shelf =
                        AloneTimeShelf(
                            v.arr("shelf_ids").map { sid ->
                                AloneTimeShelfItem(
                                    id = sid.asStringOrNull()!!,
                                    kind = AloneTimeShelfKind.MEDIA_QUEUE,
                                    targetRef = "q_ref",
                                    durationMinutes = 15,
                                )
                            }
                        )
                    var prevKind: MicroInterruptKind? = null
                    var prevPrompt: String? = null
                    var prevShelfId: String? = null
                    for ((idx, expRaw) in v.arr("expected_steps").withIndex()) {
                        val exp = expRaw as CollabJsonValue.Obj
                        val label = "$id#$idx"
                        val dec =
                            AntiHabituationSelector.select(
                                MicroInterruptSelectionInput(
                                    sessionSeed = v.str("session_seed"),
                                    driftIndexOneBased = idx + 1,
                                    mirrorOptInEnabled = v.bool("mirror_opt_in"),
                                    cameraPermissionGranted = v.bool("camera_granted"),
                                    previousKind = prevKind,
                                    previousPromptId = prevPrompt,
                                    previousShelfItemId = prevShelfId,
                                    shelf = shelf,
                                )
                            )
                        if (prevKind != null) {
                            assertTrue(label, dec.kind != prevKind)
                        }
                        if (prevPrompt != null && dec.reflectionPromptId != null) {
                            assertTrue(label, dec.reflectionPromptId != prevPrompt)
                        }
                        if (prevShelfId != null && shelf.items.size > 1) {
                            assertTrue(label, dec.suggestedShelfItemId != prevShelfId)
                        }
                        assertMicroInterruptMatches(label, exp, dec)
                        prevKind = dec.kind
                        prevPrompt = dec.nextTrackedPromptId
                        prevShelfId = dec.suggestedShelfItemId
                    }
                }
                "single" -> {
                    val shelf =
                        AloneTimeShelf(
                            v.arr("shelf_ids").map { sid ->
                                AloneTimeShelfItem(
                                    id = sid.asStringOrNull()!!,
                                    kind = AloneTimeShelfKind.MEDIA_QUEUE,
                                    targetRef = "q_ref",
                                    durationMinutes = 15,
                                )
                            }
                        )
                    val dec =
                        AntiHabituationSelector.select(
                            MicroInterruptSelectionInput(
                                sessionSeed = v.str("session_seed"),
                                driftIndexOneBased = v.long("drift_index").toInt(),
                                mirrorOptInEnabled = v.bool("mirror_opt_in"),
                                cameraPermissionGranted = v.bool("camera_granted"),
                                previousKind =
                                    v.optStr("prev_kind")?.let {
                                        requireNotNull(MicroInterruptKind.fromWire(it))
                                    },
                                previousPromptId = v.optStr("prev_prompt"),
                                previousShelfItemId = v.optStr("prev_shelf_id"),
                                shelf = shelf,
                            )
                        )
                    assertMicroInterruptMatches(id, v.obj("expected"), dec)
                }
                else -> error("Unknown anti-habituation vector type '$kind' in $id")
            }
        }

        val iosCases = root.arr("ios_device_activity_and_app_group_cases")
        assertEquals(10, iosCases.size)
        for (raw in iosCases) {
            val v = raw as CollabJsonValue.Obj
            val id = v.str("id")
            when (val kind = v.str("type")) {
                "schedule_clamp" -> {
                    val plan =
                        IosDeviceActivityPolicy.clampSchedule(
                            startMinOfDay = v.long("start_min").toInt(),
                            endMinOfDay = v.long("end_min").toInt(),
                            requestedDriftThresholdSec = v.long("drift_threshold_sec").toInt(),
                            requestedWarningLeadSec = v.long("warning_lead_sec").toInt(),
                        )
                    assertEquals(id, v.long("expected_start_min").toInt(), plan.startMinOfDay)
                    assertEquals(
                        id,
                        v.long("expected_end_min").toInt(),
                        plan.effectiveEndMinOfDay,
                    )
                    assertEquals(
                        id,
                        v.long("expected_duration_min").toInt(),
                        plan.effectiveDurationMinutes,
                    )
                    assertEquals(id, v.bool("expected_clamped"), plan.clampedToMinFloor)
                    assertEquals(id, v.bool("expected_spans_midnight"), plan.spansMidnight)
                    assertEquals(
                        id,
                        v.long("expected_drift_sec").toInt(),
                        plan.effectiveDriftThresholdSec,
                    )
                    assertEquals(
                        id,
                        v.long("expected_warning_sec").toInt(),
                        plan.effectiveWarningLeadSec,
                    )
                    assertEquals(id, v.bool("expected_includes_past"), plan.includesPastActivity)
                }
                "snapshot_hash_and_round_trip" -> {
                    val actualSha =
                        IosGuardianAppGroupSnapshot.hashOpaqueToken(
                            v.str("raw_token_utf8").toByteArray(Charsets.UTF_8)
                        )
                    assertEquals(id, v.str("expected_token_sha256"), actualSha)
                    val parsed = IosGuardianAppGroupSnapshot.parseAndValidate(v.str("input_json"))
                    assertNotNull(id, parsed)
                    assertEquals(id, v.str("expected_canonical_json"), parsed!!.toCanonicalJson())
                }
                "snapshot_validate" -> {
                    val parsed = IosGuardianAppGroupSnapshot.parseAndValidate(v.str("input_json"))
                    assertEquals(id, v.bool("expected_valid"), parsed != null)
                }
                else -> error("Unknown iOS vector type '$kind' in $id")
            }
        }

        val androidCases = root.arr("android_usage_stats_degradation_cases")
        assertEquals(10, androidCases.size)
        for (raw in androidCases) {
            val v = raw as CollabJsonValue.Obj
            val id = v.str("id")
            val dec =
                AndroidGuardianHealthPolicy.evaluate(
                    AndroidGuardianRuntimeInput(
                        sessionPhase = requireNotNull(AloneTimePhase.fromWire(v.str("phase"))),
                        usageStatsPermissionGranted = v.bool("usage_stats_granted"),
                        notificationsPermissionGranted = v.bool("notifications_granted"),
                        overlayPermissionGranted = v.bool("overlay_granted"),
                        batterySaverActive = v.bool("battery_saver"),
                        fgsTimedOut = v.bool("fgs_timed_out"),
                        cumulativeForegroundDriftSec = v.long("drift_sec").toInt(),
                        driftThresholdSec = v.long("threshold_sec").toInt(),
                        accessibilityServiceRequested = v.bool("accessibility_requested"),
                    )
                )
            assertEquals(id, v.str("expected_mode"), dec.mode.wireName)
            assertEquals(id, v.str("expected_reason"), dec.reason)
            assertEquals(id, v.bool("expected_run_fgs"), dec.shouldRunSpecialUseFgs)
            assertEquals(id, v.long("expected_poll_sec").toInt(), dec.recommendedPollIntervalSec)
            assertEquals(id, v.str("expected_nudge_surface"), dec.nudgeSurface.wireName)
            assertEquals(id, v.bool("expected_tier1_preserved"), dec.tier1SanctuaryPreserved)
        }
    }

    @Test
    fun failClosedEdgeBranchesAndErasureInvariantsHold() {
        assertNull(AloneTimePhase.fromWire("unknown"))
        assertNull(AloneTimeActivationSource.fromWire("unknown"))
        assertNull(AloneTimeRoundingGranularity.fromWire("45m"))
        assertNull(AloneTimeAmbientPreset.fromWire("custom_bio"))
        assertNull(AloneTimeShelfKind.fromWire("web_feed"))
        assertNull(MicroInterruptKind.fromWire("hard_lock"))
        assertNull(AndroidGuardianMode.fromWire("accessibility_hook"))
        assertNull(AndroidNudgeSurface.fromWire("fullscreen_alarm"))

        val erasurePlan = MomentsKeptLedger.buildErasurePlan()
        assertEquals(AloneTimeConstants.ALL_LOCAL_VAULT_KINDS, erasurePlan.vaultKindsToWipe)
        assertEquals(AloneTimeConstants.APP_GROUP_SNAPSHOT_KEYS, erasurePlan.appGroupKeysToRemove)
        assertTrue(erasurePlan.stopOsDeviceActivityMonitors)
        assertTrue(erasurePlan.stopAndroidSpecialUseFgs)
        assertTrue(erasurePlan.clearManagedSettingsShields)

        val quietVipDecision =
            AloneTimeVipPolicy.resolveIncomingDelivery(
                AloneTimeVipDeliveryInput(
                    selfPeerId = "me",
                    senderPeerId = "vip-1",
                    configuredVipPeerIds = listOf("vip-1"),
                    senderTrust = EtiquetteTrustContext(isTrusted = true),
                    aloneTimeSchedule =
                        LocalRoutineSchedule(
                            tz = "UTC",
                            blocks = emptyList(),
                            exception =
                                LocalRoutineException(
                                    kind = LocalRoutineExceptionKind.ALONE_TIME,
                                    zone = VipiTownZone.HOME,
                                    vibe = VipiTownVibe.QUIET,
                                    expiresAtMs = 50_000L,
                                ),
                        ),
                    etiquetteInput =
                        EtiquettePolicyInput(
                            nowMs = 10_000L,
                            createdAtMs = 10_000L,
                            contactOverride = ContactEtiquetteOverride.QUIET,
                        ),
                )
            )
        assertEquals("silent", quietVipDecision.action.wireName)
        assertEquals("contact_override_quiet", quietVipDecision.reason)

        val inactive = AloneTimeSessionState()
        assertEquals(
            inactive,
            AloneTimeSessionEngine.step(
                inactive,
                AloneTimeSessionEvent.RecordDriftDetected(1_000L),
            ),
        )
        assertEquals(
            inactive,
            AloneTimeSessionEngine.step(
                inactive,
                AloneTimeSessionEvent.RequestQuickCheckPass(1_000L),
            ),
        )
        assertEquals(
            inactive,
            AloneTimeSessionEngine.step(inactive, AloneTimeSessionEvent.CompleteReflection(1_000L)),
        )
        assertEquals(
            inactive,
            AloneTimeSessionEngine.step(
                inactive,
                AloneTimeSessionEvent.ResumeFromReflection(1_000L),
            ),
        )
        assertEquals(
            inactive,
            AloneTimeSessionEngine.step(inactive, AloneTimeSessionEvent.EarlyExitOneTap(1_000L)),
        )

        val noReflectionEnd =
            AloneTimeSessionEngine.step(
                AloneTimeSessionEngine.step(
                    inactive,
                    AloneTimeSessionEvent.ManualStart(nowMs = 1_000L, durationMs = 900_000L),
                ),
                AloneTimeSessionEvent.AdvanceClock(
                    nowMs = 901_000L,
                    enableEndWindowReflection = false,
                ),
            )
        assertEquals(AloneTimePhase.INACTIVE, noReflectionEnd.phase)

        assertNull(MomentsKeptLedger.parseLocalJson("not-json"))
        assertNull(
            MomentsKeptLedger.parseLocalJson(
                """{"version":2,"quiet_windows_kept":0,"media_off_ramps_enjoyed":0,"offline_hobbies_enjoyed":0,"immersion_bites_enjoyed":0,"unwind_journal_notes_saved":0,"last_updated_epoch_day":null}"""
            )
        )
        assertNull(
            MomentsKeptLedger.parseLocalJson(
                """{"version":1,"quiet_windows_kept":-1,"media_off_ramps_enjoyed":0,"offline_hobbies_enjoyed":0,"immersion_bites_enjoyed":0,"unwind_journal_notes_saved":0,"last_updated_epoch_day":null}"""
            )
        )

        val badSnapshot =
            IosGuardianAppGroupSnapshot(
                version = 1,
                phase = AloneTimePhase.ACTIVE,
                sessionEndsAtMs = 50_000L,
                quickCheckEndsAtMs = null,
                cooldownEndsAtMs = null,
                driftCount = -1,
                driftThresholdSec = 600,
                opaqueTokenHashes = emptyList(),
                shelfOffRampKinds = emptyList(),
            )
        assertNull(badSnapshot.validated())

        val overlayOnlyBatterySaver =
            AndroidGuardianHealthPolicy.evaluate(
                AndroidGuardianRuntimeInput(
                    sessionPhase = AloneTimePhase.ACTIVE,
                    usageStatsPermissionGranted = true,
                    notificationsPermissionGranted = false,
                    overlayPermissionGranted = true,
                    batterySaverActive = true,
                    cumulativeForegroundDriftSec = 700,
                    driftThresholdSec = 600,
                )
            )
        assertEquals(AndroidGuardianMode.DEGRADED_BATTERY_SAVER, overlayOnlyBatterySaver.mode)
        assertEquals(AndroidNudgeSurface.IN_APP_SHELF_ONLY, overlayOnlyBatterySaver.nudgeSurface)
        assertFalse(overlayOnlyBatterySaver.shouldRunSpecialUseFgs)

        assertEquals(10, HapticBreathCadence().totalCycleSec)
        verifyAdditionalBoundaryAndMutationGuards()
    }

    private fun verifyAdditionalBoundaryAndMutationGuards() {
        val midnightPlan =
            IosDeviceActivityPolicy.clampSchedule(
                startMinOfDay = 1380,
                endMinOfDay = 1440,
                requestedDriftThresholdSec = 9_999,
                requestedWarningLeadSec = -10,
            )
        assertEquals(1440, midnightPlan.effectiveEndMinOfDay)
        assertFalse(midnightPlan.spansMidnight)
        assertEquals(0, midnightPlan.effectiveWarningLeadSec)

        val validHash =
            IosGuardianAppGroupSnapshot.hashOpaqueToken("tok-1".toByteArray(Charsets.UTF_8))
        val baseSnap =
            IosGuardianAppGroupSnapshot(
                phase = AloneTimePhase.ACTIVE,
                sessionEndsAtMs = 90_000L,
                quickCheckEndsAtMs = 30_000L,
                cooldownEndsAtMs = 120_000L,
                driftCount = 0,
                driftThresholdSec = 600,
                opaqueTokenHashes = listOf(validHash),
                shelfOffRampKinds = listOf(AloneTimeShelfKind.IMMERSION_BITE),
            )
        val roundTrippedSnap =
            IosGuardianAppGroupSnapshot.parseAndValidate(baseSnap.toCanonicalJson())
        assertEquals(baseSnap, roundTrippedSnap)
        assertNull(baseSnap.copy(version = 2).validated())
        assertNull(baseSnap.copy(driftThresholdSec = 30).validated())
        assertNull(baseSnap.copy(driftThresholdSec = 9_000).validated())
        assertNull(baseSnap.copy(opaqueTokenHashes = List(33) { validHash }).validated())
        assertNull(
            baseSnap
                .copy(shelfOffRampKinds = List(4) { AloneTimeShelfKind.MEDIA_QUEUE })
                .validated()
        )

        for (badJson in
            listOf(
                "[]",
                """{"version":"bad"}""",
                """{"version":1,"phase":"unknown"}""",
                """{"version":1,"phase":"active","session_ends_at_ms":"bad"}""",
                """{"version":1,"phase":"active","session_ends_at_ms":null,"quick_check_ends_at_ms":"bad"}""",
                """{"version":1,"phase":"active","session_ends_at_ms":null,"quick_check_ends_at_ms":null,"cooldown_ends_at_ms":"bad"}""",
                """{"version":1,"phase":"active","session_ends_at_ms":null,"quick_check_ends_at_ms":null,"cooldown_ends_at_ms":null,"drift_count":"bad"}""",
                """{"version":1,"phase":"active","session_ends_at_ms":null,"quick_check_ends_at_ms":null,"cooldown_ends_at_ms":null,"drift_count":0,"drift_threshold_sec":"bad"}""",
                """{"version":1,"phase":"active","session_ends_at_ms":null,"quick_check_ends_at_ms":null,"cooldown_ends_at_ms":null,"drift_count":0,"drift_threshold_sec":600,"opaque_token_hashes":"bad"}""",
                """{"version":1,"phase":"active","session_ends_at_ms":null,"quick_check_ends_at_ms":null,"cooldown_ends_at_ms":null,"drift_count":0,"drift_threshold_sec":600,"opaque_token_hashes":[123],"shelf_off_ramp_kinds":[]}""",
                """{"version":1,"phase":"active","session_ends_at_ms":null,"quick_check_ends_at_ms":null,"cooldown_ends_at_ms":null,"drift_count":0,"drift_threshold_sec":600,"opaque_token_hashes":[],"shelf_off_ramp_kinds":"bad"}""",
                """{"version":1,"phase":"active","session_ends_at_ms":null,"quick_check_ends_at_ms":null,"cooldown_ends_at_ms":null,"drift_count":0,"drift_threshold_sec":600,"opaque_token_hashes":[],"shelf_off_ramp_kinds":["bad_kind"]}""",
            )) {
            assertNull(badJson, IosGuardianAppGroupSnapshot.parseAndValidate(badJson))
        }

        for (badLedger in
            listOf(
                """{"version":1,"quiet_windows_kept":0,"media_off_ramps_enjoyed":-1,"offline_hobbies_enjoyed":0,"immersion_bites_enjoyed":0,"unwind_journal_notes_saved":0,"last_updated_epoch_day":null}""",
                """{"version":1,"quiet_windows_kept":0,"media_off_ramps_enjoyed":0,"offline_hobbies_enjoyed":-1,"immersion_bites_enjoyed":0,"unwind_journal_notes_saved":0,"last_updated_epoch_day":null}""",
                """{"version":1,"quiet_windows_kept":0,"media_off_ramps_enjoyed":0,"offline_hobbies_enjoyed":0,"immersion_bites_enjoyed":-1,"unwind_journal_notes_saved":0,"last_updated_epoch_day":null}""",
                """{"version":1,"quiet_windows_kept":0,"media_off_ramps_enjoyed":0,"offline_hobbies_enjoyed":0,"immersion_bites_enjoyed":0,"unwind_journal_notes_saved":-1,"last_updated_epoch_day":null}""",
                """{"version":1,"quiet_windows_kept":0,"media_off_ramps_enjoyed":0,"offline_hobbies_enjoyed":0,"immersion_bites_enjoyed":0,"unwind_journal_notes_saved":0,"last_updated_epoch_day":"bad"}""",
            )) {
            assertNull(badLedger, MomentsKeptLedger.parseLocalJson(badLedger))
        }
        val monotonicDayLedger =
            MomentsKeptLedger.EMPTY.apply(MomentsKeptEvent.UnwindJournalSaved(epochDay = 20_900))
                .apply(MomentsKeptEvent.UnwindJournalSaved(epochDay = 20_850))
        assertEquals(20_900, monotonicDayLedger.lastUpdatedEpochDay)

        val shelfEdge =
            AloneTimeShelfValidator.buildShelf(
                listOf(
                    AloneTimeShelfItem(
                        "s-data",
                        AloneTimeShelfKind.MEDIA_QUEUE,
                        "data:text/plain,1",
                        10,
                    ),
                    AloneTimeShelfItem(
                        "s-file",
                        AloneTimeShelfKind.MEDIA_QUEUE,
                        "file:///etc/hosts",
                        10,
                    ),
                    AloneTimeShelfItem("a".repeat(65), AloneTimeShelfKind.MEDIA_QUEUE, "q1", 10),
                    AloneTimeShelfItem("s-short-q", AloneTimeShelfKind.MEDIA_QUEUE, "q1", 2),
                )
            )
        assertTrue(shelfEdge.shelf.items.isEmpty())
        assertEquals(4, shelfEdge.rejected.size)

        val holdingSched =
            LocalRoutineSchedule(
                tz = "UTC",
                blocks = emptyList(),
                exception =
                    LocalRoutineException(
                        kind = LocalRoutineExceptionKind.ALONE_TIME,
                        zone = VipiTownZone.HOME,
                        vibe = VipiTownVibe.QUIET,
                        expiresAtMs = 100_000L,
                    ),
            )
        val clearedSched =
            AloneTimeSessionEngine.projectOntoRoutineSchedule(
                holdingSched,
                AloneTimeSessionState(),
                10_000L,
            )
        assertNull(clearedSched.exception)

        val autoDisabled =
            AloneTimeSessionEngine.step(
                AloneTimeSessionState(),
                AloneTimeSessionEvent.SyncWithLocalRoutine(
                    nowMs = 10_000L,
                    schedule = holdingSched,
                    autoActivateOnAlertHold = false,
                ),
            )
        assertEquals(AloneTimePhase.INACTIVE, autoDisabled.phase)

        val activeSession =
            AloneTimeSessionEngine.step(
                AloneTimeSessionState(),
                AloneTimeSessionEvent.ManualStart(nowMs = 1_000L, durationMs = 900_000L),
            )
        assertEquals(
            activeSession,
            AloneTimeSessionEngine.step(
                activeSession,
                AloneTimeSessionEvent.AdvanceClock(nowMs = 500_000L),
            ),
        )
        val expiredViaQuickCheck =
            AloneTimeSessionEngine.step(
                activeSession,
                AloneTimeSessionEvent.RequestQuickCheckPass(nowMs = 905_000L),
            )
        assertEquals(AloneTimePhase.RE_ENTRY_REFLECTION, expiredViaQuickCheck.phase)
        assertEquals(
            expiredViaQuickCheck,
            AloneTimeSessionEngine.step(
                expiredViaQuickCheck,
                AloneTimeSessionEvent.AdvanceClock(nowMs = 906_000L),
            ),
        )
        val resumedAfterExpiry =
            AloneTimeSessionEngine.step(
                expiredViaQuickCheck,
                AloneTimeSessionEvent.ResumeFromReflection(nowMs = 906_000L),
            )
        assertEquals(AloneTimePhase.INACTIVE, resumedAfterExpiry.phase)

        val inPass =
            AloneTimeSessionEngine.step(
                activeSession,
                AloneTimeSessionEvent.RequestQuickCheckPass(nowMs = 10_000L),
            )
        assertEquals(
            inPass,
            AloneTimeSessionEngine.step(
                inPass,
                AloneTimeSessionEvent.AdvanceClock(nowMs = 20_000L),
            ),
        )
        val inCooldown =
            AloneTimeSessionEngine.step(
                inPass,
                AloneTimeSessionEvent.EarlyExitOneTap(
                    nowMs = 30_000L,
                    cooldownDurationMs = 60_000L,
                ),
            )
        assertEquals(
            inCooldown,
            AloneTimeSessionEngine.step(
                inCooldown,
                AloneTimeSessionEvent.AdvanceClock(nowMs = 50_000L),
            ),
        )

        val overlayOnlyActive =
            AndroidGuardianHealthPolicy.evaluate(
                AndroidGuardianRuntimeInput(
                    sessionPhase = AloneTimePhase.ACTIVE,
                    usageStatsPermissionGranted = true,
                    notificationsPermissionGranted = false,
                    overlayPermissionGranted = true,
                    batterySaverActive = false,
                    cumulativeForegroundDriftSec = 700,
                    driftThresholdSec = 600,
                )
            )
        assertEquals(AndroidGuardianMode.ACTIVE_GUARDIAN, overlayOnlyActive.mode)
        assertEquals(AndroidNudgeSurface.SOFT_OVERLAY_CARD, overlayOnlyActive.nudgeSurface)
        assertFalse(overlayOnlyActive.shouldRunSpecialUseFgs)
    }

    private fun assertMicroInterruptMatches(
        label: String,
        exp: CollabJsonValue.Obj,
        dec: MicroInterruptDecision,
    ) {
        assertEquals(
            label,
            exp.long("effective_drift_index").toInt(),
            dec.effectiveDriftIndex,
        )
        assertEquals(
            label,
            exp.long("waiting_room_seconds").toInt(),
            dec.waitingRoomSeconds,
        )
        assertEquals(label, exp.str("kind"), dec.kind.wireName)
        assertEquals(
            label,
            exp.optLong("breath_inhale_sec")?.toInt(),
            dec.breathCadence?.inhaleSec,
        )
        assertEquals(
            label,
            exp.optLong("breath_exhale_sec")?.toInt(),
            dec.breathCadence?.exhaleSec,
        )
        assertEquals(label, exp.optStr("reflection_prompt_id"), dec.reflectionPromptId)
        assertEquals(label, exp.optStr("next_tracked_prompt_id"), dec.nextTrackedPromptId)
        assertEquals(label, exp.optStr("suggested_shelf_item_id"), dec.suggestedShelfItemId)
    }
}
