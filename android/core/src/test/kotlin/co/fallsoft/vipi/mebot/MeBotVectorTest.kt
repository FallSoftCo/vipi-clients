package co.fallsoft.vipi.mebot

import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.etiquette.ContactEtiquetteOverride
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.horizon.HorizonAmbientSignals
import co.fallsoft.vipi.horizon.HorizonOmnibarRouter
import co.fallsoft.vipi.horizon.HorizonPresenceZone
import co.fallsoft.vipi.horizon.HorizonRoomDraftStore
import co.fallsoft.vipi.horizon.HorizonZoomStage
import co.fallsoft.vipi.horizon.LivingHorizonPhysics
import co.fallsoft.vipi.horizon.LocalPresenceArbiter
import co.fallsoft.vipi.horizon.PresenceLocalGeofenceState
import co.fallsoft.vipi.horizon.PresenceManualException
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Loads the canonical cross-platform golden vector fixture `qa/protocol/me-bot-intents-v1.json`
 * directly from disk and verifies 100% deterministic parity across all 5 `"Me"` NLU stages,
 * multi-turn adaptation, 15-step Undo, ~1/week reflections, zero-separation immersion, and **The
 * Living Horizon (`0× / 1× / 2×`)** physics & draft isolation.
 */
class MeBotVectorTest {
    private val root: CollabJsonValue.Obj by lazy {
        val file = locateFixtureFile()
        val parsed = CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        requireNotNull(parsed) { "Failed to parse me-bot-intents-v1.json at ${file.absolutePath}" }
    }

    private fun locateFixtureFile(): File {
        val candidates =
            listOf(
                File("../../qa/protocol/me-bot-intents-v1.json"),
                File("../qa/protocol/me-bot-intents-v1.json"),
                File("qa/protocol/me-bot-intents-v1.json"),
            )
        return candidates.firstOrNull { it.isFile }
            ?: error("Missing qa/protocol/me-bot-intents-v1.json (cwd=${File(".").absolutePath})")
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

    private fun CollabJsonValue.Obj.optLong(key: String): Long? = entries[key]?.asLongOrNull()

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool key '$key'" }

    private fun CollabJsonValue.Obj.optBool(key: String): Boolean? = entries[key]?.asBoolOrNull()

    private fun loadDefaultContacts(): List<MeBotContact> =
        root.arr("default_contacts").map { raw ->
            val o = raw as CollabJsonValue.Obj
            MeBotContact(
                id = o.str("id"),
                displayName = o.str("display_name"),
                handle = o.str("handle"),
                trusted = o.bool("trusted"),
            )
        }

    @Test
    fun canonicalConstantsMatchEngineAndHorizonPhysics() {
        assertEquals(1L, root.long("schema_version"))
        val c = root.obj("constants")
        assertEquals(MeBotEngine.TAU_LOW_BP.toLong(), c.long("tau_low_bp"))
        assertEquals(MeBotEngine.TAU_DIRECT_BP.toLong(), c.long("tau_direct_bp"))
        assertEquals(MeBotEngine.MARGIN_DELTA_BP.toLong(), c.long("margin_delta_bp"))
        assertEquals(MeBotEngine.MAX_ALIASES.toLong(), c.long("max_aliases"))
        assertEquals(MeBotEngine.MAX_FRAMES.toLong(), c.long("max_frames"))
        assertEquals(MeBotEngine.MAX_TYPOS.toLong(), c.long("max_typos"))
        assertEquals(MeBotEngine.MAX_UNDO_STEPS.toLong(), c.long("max_undo_steps"))
        assertEquals(MeBotEngine.REFLECTION_COOLDOWN_MS, c.long("reflection_cooldown_ms"))
        assertEquals(LivingHorizonPhysics.HEIGHT_0X_PT.toLong(), c.long("horizon_height_0x_pt"))
        assertEquals(
            LivingHorizonPhysics.HEIGHT_1X_CALM_PT.toLong(),
            c.long("horizon_height_1x_calm_pt"),
        )
        assertEquals(
            LivingHorizonPhysics.HEIGHT_1X_LIVE_PT.toLong(),
            c.long("horizon_height_1x_live_pt"),
        )
        assertEquals(
            LivingHorizonPhysics.SNAP_DETENT_BP.toLong(),
            c.long("horizon_snap_detent_bp"),
        )
        assertEquals(
            LivingHorizonPhysics.REDUCED_MOTION_FADE_MS.toLong(),
            c.long("horizon_reduced_motion_fade_ms"),
        )
        assertEquals(
            LocalPresenceArbiter.GEOFENCE_DWELL_MS,
            c.long("presence_geofence_dwell_ms"),
        )
    }

    @Test
    fun allSingleTurnNluAndNarrativeGuardVectorsPass() {
        val contacts = loadDefaultContacts()
        val vectors = root.arr("single_turn_nlu_vectors")
        assertTrue(vectors.size >= 28)

        for (raw in vectors) {
            val v = raw as CollabJsonValue.Obj
            val name = v.str("name")
            val initVault =
                MeBotVaultState(
                    routineSharingEnabled = v.optBool("initial_routine_sharing_enabled") ?: true
                )
            val engine =
                MeBotEngine(
                    knownLanguage = v.str("known_language"),
                    targetLanguage = v.str("target_language"),
                    initialContacts = contacts,
                    initialVault = initVault,
                )
            val res = engine.processInput(v.str("input"), nowMs = 1_000_000L)

            assertEquals("[$name] intent", v.str("expected_intent"), res.intent.wire)
            assertEquals("[$name] state", v.str("expected_state"), res.dialogueState.wire)
            assertEquals("[$name] tier", v.str("expected_tier"), res.tier.wire)
            assertEquals("[$name] mutated", v.bool("expected_mutated"), res.mutatedVault)

            v.optStr("expected_window_kind")?.let {
                assertEquals("[$name] windowKind", it, res.slots.windowKind?.wireName)
            }
            v.optLong("expected_start_min")?.let {
                assertEquals("[$name] startMin", it.toInt(), res.slots.startMin)
            }
            v.optLong("expected_end_min")?.let {
                assertEquals("[$name] endMin", it.toInt(), res.slots.endMin)
            }
            v.optLong("expected_days_mask")?.let {
                assertEquals("[$name] daysMask", it.toInt(), res.slots.daysMask)
            }
            v.optLong("expected_duration_min")?.let {
                assertEquals("[$name] durationMin", it.toInt(), res.slots.durationMin)
            }
            v.optBool("expected_enabled")?.let {
                assertEquals("[$name] enabled", it, res.slots.enabled)
            }
            v.optStr("expected_sound_action")?.let {
                assertEquals("[$name] soundAction", it, res.slots.soundAction)
            }
            v.optStr("expected_contact_id")?.let {
                assertEquals("[$name] contactId", it, res.slots.contactId)
            }
            v.optStr("expected_ambiguous_slot")?.let {
                assertEquals("[$name] ambiguousSlot", it, res.ambiguousSlotName)
            }
            if (v.entries.containsKey("expected_ambiguous_contacts")) {
                val expected = v.arr("expected_ambiguous_contacts").map { it.asStringOrNull()!! }
                assertEquals("[$name] ambiguousContacts", expected, res.slots.ambiguousContactIds)
            }
            if (v.entries.containsKey("expected_ambiguous_times")) {
                val expected = v.arr("expected_ambiguous_times").map { it.asStringOrNull()!! }
                assertEquals("[$name] ambiguousTimes", expected, res.slots.ambiguousTimeOptions)
            }
            if (v.entries.containsKey("expected_disambiguation_options")) {
                val expected =
                    v.arr("expected_disambiguation_options").map { it.asStringOrNull()!! }
                assertEquals(
                    "[$name] disambiguationOptions",
                    expected,
                    res.disambiguationOptions.map { it.wire },
                )
            }
            v.optStr("expected_sheet_id")?.let {
                assertEquals("[$name] sheetId", it, res.sheetId)
            }
            v.optBool("expected_requires_auth")?.let {
                assertEquals("[$name] requiresAuth", it, res.requiresExplicitAuth)
            }
            v.optStr("expected_language_code")?.let {
                assertEquals("[$name] languageCode", it, res.slots.languageCode)
            }
            v.optStr("expected_lookup_query")?.let {
                assertEquals("[$name] lookupQuery", it, res.slots.lookupQuery)
            }
            if (v.entries.containsKey("expected_checklist_items")) {
                val expected = v.arr("expected_checklist_items").map { it.asStringOrNull()!! }
                assertEquals("[$name] checklistItems", expected, res.slots.checklistItems)
            }
            v.optStr("expected_reminder_bucket")?.let {
                assertEquals("[$name] reminderBucket", it, res.slots.reminderWhenBucket)
            }
            v.optStr("expected_reminder_text")?.let {
                assertEquals("[$name] reminderText", it, res.slots.reminderText)
            }
            v.optStr("expected_filter_tag")?.let {
                assertEquals("[$name] filterTag", it, res.slots.filterTag)
            }
            v.optStr("expected_typo_key")?.let { typoKey ->
                assertEquals(
                    "[$name] typo",
                    v.str("expected_typo_val"),
                    res.correctedTypos[typoKey],
                )
            }
            v.optBool("expected_narrative_captured")?.let {
                assertEquals("[$name] narrativeCaptured", it, res.narrativeCaptured)
                assertTrue(
                    "[$name] narrative must never mutate routineWindows",
                    engine.vault.routineWindows.isEmpty(),
                )
            }
            if (v.entries.containsKey("expected_cue_chip_kinds")) {
                val expected = v.arr("expected_cue_chip_kinds").map { it.asStringOrNull()!! }
                assertEquals("[$name] cueChips", expected, res.cueChips.map { it.kind.wire })
            }
        }
    }

    @Test
    fun multiTurnAdaptationAndUndoDecayScenariosPass() {
        val contacts = loadDefaultContacts()
        val scenarios = root.arr("multi_turn_adaptation_scenarios")
        assertEquals(4, scenarios.size)

        for (rawScenario in scenarios) {
            val sc = rawScenario as CollabJsonValue.Obj
            val scName = sc.str("name")
            val engine = MeBotEngine(initialContacts = contacts)

            for ((idx, rawStep) in sc.arr("steps").withIndex()) {
                val step = rawStep as CollabJsonValue.Obj
                val label = "[$scName#$idx]"
                val res =
                    if (step.str("kind") == "chip") {
                        val intent = requireNotNull(MeBotIntent.fromWire(step.str("chip_intent")))
                        val patch =
                            MeBotSlots(
                                contactId = step.optStr("chip_contact_id"),
                                durationMin = step.optLong("chip_duration_min")?.toInt(),
                            )
                        engine.handleStructuredChip(intent, patch, nowMs = step.long("now_ms"))
                    } else {
                        engine.processInput(step.str("input"), nowMs = step.long("now_ms"))
                    }

                assertEquals("$label intent", step.str("expected_intent"), res.intent.wire)
                assertEquals("$label state", step.str("expected_state"), res.dialogueState.wire)
                step.optBool("expected_enabled")?.let {
                    assertEquals("$label enabled", it, res.slots.enabled)
                }
                step.optBool("expected_mutated")?.let {
                    assertEquals("$label mutated", it, res.mutatedVault)
                }
                step.optLong("expected_undo_depth")?.let {
                    assertEquals("$label undoDepth", it.toInt(), res.undoDepth)
                }
                step.optLong("expected_alias_count")?.let {
                    assertEquals(
                        "$label aliasCount",
                        it.toInt(),
                        engine.learnedAliasesSnapshot().size,
                    )
                }
                step.optLong("expected_frame_count")?.let {
                    assertEquals(
                        "$label frameCount",
                        it.toInt(),
                        engine.inducedFramesSnapshot().size,
                    )
                }
                step.optLong("expected_start_min")?.let {
                    assertEquals("$label startMin", it.toInt(), res.slots.startMin)
                }
                step.optLong("expected_end_min")?.let {
                    assertEquals("$label endMin", it.toInt(), res.slots.endMin)
                }
                step.optBool("expected_requires_auth")?.let {
                    assertEquals("$label requiresAuth", it, res.requiresExplicitAuth)
                }
            }
        }
    }

    @Test
    fun fifteenStepUndoRingBufferBackupStripAndAtomicErasureHold() {
        val engine = MeBotEngine(initialContacts = loadDefaultContacts())
        val langs =
            listOf(
                "ja",
                "fr",
                "de",
                "it",
                "pt",
                "ko",
                "zh",
                "ar",
                "hi",
                "ru",
                "tr",
                "sw",
                "es",
                "ja",
                "fr",
                "de",
                "ko",
            )
        for ((i, code) in langs.withIndex()) {
            val langName =
                mapOf(
                        "ja" to "Japanese",
                        "fr" to "French",
                        "de" to "German",
                        "it" to "Italian",
                        "pt" to "Portuguese",
                        "ko" to "Korean",
                        "zh" to "Chinese",
                        "ar" to "Arabic",
                        "hi" to "Hindi",
                        "ru" to "Russian",
                        "tr" to "Turkish",
                        "sw" to "Swahili",
                        "es" to "Spanish",
                    )
                    .getValue(code)
            val res = engine.processInput("Switch practice language to $langName", nowMs = i * 100L)
            assertEquals(MeBotIntent.SWITCH_PRACTICE_LANGUAGE, res.intent)
            assertTrue(res.mutatedVault)
        }
        assertEquals(MeBotEngine.MAX_UNDO_STEPS, engine.undoDepth())
        assertEquals("ko", engine.vault.practiceLanguage)

        engine.processInput("when I say shh, mean pause my routine tonight", nowMs = 9_000L)
        engine.processInput("quiet journal reflection by the sea", nowMs = 9_500L)

        val backupIncluded =
            engine.exportBackupReflectionSummary(includeJournalAndReflection = true)
        assertEquals(1, backupIncluded["aliases"])
        assertEquals(1, backupIncluded["journal"])
        assertEquals(
            "Undo buffer must always be stripped from .vipihistory",
            0,
            backupIncluded["undo"],
        )

        val backupOptOut = engine.exportBackupReflectionSummary(includeJournalAndReflection = false)
        assertEquals(0, backupOptOut["aliases"])
        assertEquals(0, backupOptOut["journal"])

        val u1 = engine.processInput("undo", nowMs = 10_000L)
        assertTrue(u1.mutatedVault)
        assertEquals(14, engine.undoDepth())
        assertEquals("de", engine.vault.practiceLanguage)

        engine.clearForSignOutOrErasure()
        assertEquals(0, engine.undoDepth())
        assertTrue(engine.learnedAliasesSnapshot().isEmpty())
        assertTrue(engine.inducedFramesSnapshot().isEmpty())
        assertTrue(engine.vault.journalEntries.isEmpty())
    }

    @Test
    fun notableWeeklyReflectionGateVectorsPass() {
        val engine = MeBotEngine()
        for (raw in root.arr("notable_reflection_vectors")) {
            val v = raw as CollabJsonValue.Obj
            val name = v.str("name")
            val peerMap =
                v.obj("late_defer_by_peer").entries.mapValues { (_, countVal) ->
                    countVal.asLongOrNull()!!.toInt()
                }
            val suggestion =
                engine.evaluateNotableReflection(
                    ReflectionSignals(
                        isColdReEntry = v.bool("is_cold_re_entry"),
                        isInDowntime = v.bool("is_in_downtime"),
                        isGuestAccount = v.bool("is_guest_account"),
                        nowMs = v.long("now_ms"),
                        lastReflectionShownAtMs = v.optLong("last_reflection_shown_at_ms"),
                        fridayLatePauseCount21d = v.long("friday_late_pause_count_21d").toInt(),
                        lateDeferCountByPeer21d = peerMap,
                    )
                )
            val expectedKind = v.optStr("expected_kind")
            if (expectedKind == null) {
                assertNull("[$name] expected null reflection", suggestion)
            } else {
                assertNotNull("[$name] expected reflection", suggestion)
                assertEquals("[$name] kind", expectedKind, suggestion!!.kind)
                assertEquals(
                    "[$name] intent",
                    v.str("expected_intent"),
                    suggestion.suggestedIntent.wire,
                )
                v.optStr("expected_peer_id")?.let {
                    assertEquals("[$name] peerId", it, suggestion.targetPeerId)
                }
            }
        }
    }

    @Test
    fun zeroSeparationImmersionAndLiteralProtectionVectorsPass() {
        val imm = root.obj("zero_separation_immersion_vectors")
        val locales = imm.arr("required_day1_locales").map { it.asStringOrNull()!! }
        assertEquals(14, locales.size)
        for (loc in locales) {
            assertTrue(loc in MeBotImmersionRenderer.SUPPORTED_DAY1_LOCALES)
            val immersed =
                MeBotImmersionRenderer.resolveChromeString(
                    "composer",
                    "en",
                    loc,
                    isHoldingToReveal = false,
                )
            val revealed =
                MeBotImmersionRenderer.resolveChromeString(
                    "composer",
                    "en",
                    loc,
                    isHoldingToReveal = true,
                )
            assertTrue(immersed.isNotBlank())
            assertEquals("Write a note or adjust Vipi…", revealed)
        }

        val sample = imm.str("literal_preservation_sample")
        val expectedLiterals = imm.arr("expected_protected_literals").map { it.asStringOrNull()!! }
        assertEquals(expectedLiterals, MeBotImmersionRenderer.extractProtectedLiterals(sample))

        for (rawCase in imm.arr("chrome_render_cases")) {
            val c = rawCase as CollabJsonValue.Obj
            val key = c.str("key")
            val known = c.str("known_language")
            val target = c.str("target_language")
            val arg = c.optStr("literal_arg")
            assertEquals(
                c.str("expected_immersed"),
                MeBotImmersionRenderer.resolveChromeString(key, known, target, false, arg),
            )
            assertEquals(
                c.str("expected_held_reveal"),
                MeBotImmersionRenderer.resolveChromeString(key, known, target, true, arg),
            )
        }
    }

    @Test
    fun livingHorizonScrollPhysicsOffsetPreservationTouchAxisOmnibarAndPresencePass() {
        val hz = root.obj("living_horizon_vectors")

        for (raw in hz.arr("scroll_and_detent_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val signals =
                HorizonAmbientSignals(
                    aroundPeerCount = c.long("around_peers").toInt(),
                    activeRitualWindow = c.bool("active_ritual"),
                    untriedDropCount = c.long("untried_drops").toInt(),
                    commuteDelayMinutes = c.long("commute_delay_min").toInt(),
                )
            val reduceMotion = c.bool("reduce_motion")
            val base = LivingHorizonPhysics.initial(signals, reduceMotion)
            val snap =
                when (c.str("action")) {
                    "initial" -> base
                    "scroll" ->
                        LivingHorizonPhysics.onRiverScroll(
                            base,
                            c.long("scroll_offset_pt").toInt(),
                            signals,
                            reduceMotion,
                        )
                    "pull_release" ->
                        LivingHorizonPhysics.onVerticalPullRelease(
                            base,
                            c.long("pull_distance_pt").toInt(),
                            c.long("fling_velocity_pt_s").toInt(),
                            c.bool("started_at_top"),
                            signals,
                            reduceMotion,
                        )
                    else -> error("Unknown horizon action")
                }
            assertEquals("[$name] stage", c.str("expected_stage"), snap.stage.wire)
            assertEquals(
                "[$name] height",
                c.long("expected_height_pt").toInt(),
                snap.headerHeightPt,
            )
            c.optBool("expected_calm_sky")?.let {
                assertEquals("[$name] calmSky", it, snap.calmEmptySky)
            }
            c.optBool("expected_haptic")?.let {
                assertEquals("[$name] haptic", it, snap.emitsHapticDetentTick)
            }
            c.optLong("expected_duration_ms")?.let {
                assertEquals("[$name] duration", it.toInt(), snap.transitionDurationMs)
            }
            c.optStr("expected_motion_mode")?.let {
                assertEquals("[$name] motionMode", it, snap.motionMode.wire)
            }
        }

        for (raw in hz.arr("scroll_offset_preservation_scenarios")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val signals = HorizonAmbientSignals(aroundPeerCount = 2)
            val start = LivingHorizonPhysics.initial(signals, reduceMotion = false)
            val scrolled =
                LivingHorizonPhysics.onRiverScroll(
                    start,
                    c.long("initial_scroll_pt").toInt(),
                    signals,
                    reduceMotion = false,
                )
            assertEquals("[$name] preTap", c.str("expected_pre_tap_stage"), scrolled.stage.wire)
            val expanded =
                LivingHorizonPhysics.onTapOrAccessibilityToggle(
                    scrolled,
                    signals,
                    reduceMotion = false,
                )
            assertEquals("[$name] expanded", c.str("expected_expanded_stage"), expanded.stage.wire)
            val collapsed =
                LivingHorizonPhysics.onVerticalPullRelease(
                    expanded,
                    pullDistancePt = -100,
                    flingVelocityPtPerSec = -700,
                    gestureStartedAtTop = true,
                    signals = signals,
                    reduceMotion = false,
                )
            assertEquals(
                "[$name] restoredStage",
                c.str("expected_restored_stage"),
                collapsed.stage.wire,
            )
            assertEquals(
                "[$name] restoredOffset",
                c.long("expected_restored_scroll_pt").toInt(),
                collapsed.riverScrollOffsetPt,
            )
        }

        for (raw in hz.arr("touch_axis_cases")) {
            val c = raw as CollabJsonValue.Obj
            val owner =
                LivingHorizonPhysics.classifyTouchAxis(
                    startXPt = c.long("start_x_pt").toInt(),
                    viewportWidthPt = c.long("viewport_width_pt").toInt(),
                    dxPt = c.long("dx_pt").toInt(),
                    dyPt = c.long("dy_pt").toInt(),
                    rowSettledOffsetPt = c.long("settled_offset_pt").toInt(),
                    isRightToLeft = c.bool("rtl"),
                )
            assertEquals("[${c.str("name")}] owner", c.str("expected_owner"), owner.wire)
        }

        val draftStore = HorizonRoomDraftStore(initialActivePeerId = "maya_c")
        draftStore.updateActiveDraft("keep this between us")
        assertTrue(draftStore.selectPeer("alex"))
        assertEquals("alex", draftStore.tetherTargetPeerId)
        assertEquals("alex", draftStore.sendPillAvatarPeerId)
        assertEquals("", draftStore.activeDraft().text)
        assertEquals(setOf("maya_c"), draftStore.savedDraftPeers())
        draftStore.updateActiveDraft("train delayed?")
        val sent = requireNotNull(draftStore.sendActiveDraft())
        assertEquals("alex", sent.recipientPeerId)
        assertEquals("train delayed?", sent.text)
        draftStore.selectPeer("maya_c")
        assertEquals("keep this between us", draftStore.activeDraft().text)

        val engine = MeBotEngine(initialContacts = loadDefaultContacts())
        for (raw in hz.arr("omnibar_routing_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val decision =
                HorizonOmnibarRouter.route(
                    rawInput = c.str("input"),
                    openAtlasTapped = c.bool("atlas_tapped"),
                    meEngine = engine,
                )
            assertEquals("[$name] route", c.str("expected_route"), decision.kind.wire)
            c.optBool("expected_is_e2ee")?.let {
                assertEquals("[$name] isE2ee", it, decision.isE2eeSurface)
            }
            c.optStr("expected_peer_id")?.let {
                assertEquals("[$name] peerId", it, decision.matchedPeerId)
            }
            c.optStr("expected_me_intent")?.let {
                assertEquals("[$name] meIntent", it, decision.meIntent?.wire)
            }
            c.optBool("expected_save_chip")?.let {
                assertEquals("[$name] saveChip", it, decision.offersSaveToMeChip)
            }
        }

        val routineMap =
            mapOf(
                RoutineWindowKind.DOWNTIME to
                    RoutineWindowSpec(RoutineWindowKind.DOWNTIME, startMin = 1380, endMin = 420),
                RoutineWindowKind.FOCUS to
                    RoutineWindowSpec(
                        RoutineWindowKind.FOCUS,
                        startMin = 540,
                        endMin = 1020,
                        daysMask = RoutineWindowSpec.WEEKDAYS_MASK,
                    ),
            )
        for (raw in hz.arr("presence_arbiter_cases")) {
            val c = raw as CollabJsonValue.Obj
            val name = c.str("name")
            val manual =
                c.optStr("manual_zone")?.let { z ->
                    PresenceManualException(
                        zone = requireNotNull(HorizonPresenceZone.fromWire(z)),
                        vibe = c.str("manual_vibe"),
                        expiresAtMs = c.long("manual_expires_ms"),
                        pausedQuiet = c.bool("manual_paused_quiet"),
                    )
                }
            val gf =
                c.optStr("geofence_zone")?.let { z ->
                    PresenceLocalGeofenceState(
                        zone = requireNotNull(HorizonPresenceZone.fromWire(z)),
                        enteredAtMs = c.optLong("geofence_entered_ms"),
                    )
                }
            val res =
                LocalPresenceArbiter.resolve(
                    nowMs = c.long("now_ms"),
                    localMinuteOfDay = c.long("minute_of_day").toInt(),
                    localDayBit = c.long("day_bit").toInt(),
                    manualException = manual,
                    geofence = gf,
                    routineWindows = routineMap,
                )
            assertEquals("[$name] zone", c.str("expected_zone"), res.zone.wire)
            assertEquals("[$name] tier", c.str("expected_tier"), res.sourceTier)
            assertEquals(
                "[$name] broadcast",
                c.bool("expected_emits_broadcast"),
                res.emitsBroadcast,
            )
            assertEquals(
                "[$name] viewPeers",
                c.bool("expected_can_view_peers"),
                res.canViewLivePeerOccupancy,
            )
        }

        val schedule =
            LocalPresenceArbiter.buildWidgetAutoDecaySchedule(
                nowMs = 1_000_000L,
                peerAroundUntilMs = listOf(1_600_000L, 3_400_000L),
            )
        assertEquals(
            listOf(1_000_000L, 1_600_000L, 1_900_000L, 2_800_000L, 3_400_000L),
            schedule,
        )
        assertFalse(HorizonZoomStage.COMPACTED_0X == HorizonZoomStage.EXPANDED_2X)
    }

    @Test
    fun edgeBranchesLruCapsConfirmLadderAndLifecycleInvariantsHold() {
        val engine = MeBotEngine(initialContacts = loadDefaultContacts())
        engine.learnEntityNickname("mom", "elena")

        val vip = engine.processInput("Allow mom during downtime", nowMs = 1_000L)
        assertEquals(MeBotIntent.SET_CONTACT_ETIQUETTE, vip.intent)
        assertEquals("elena", vip.slots.contactId)
        assertEquals(ContactEtiquetteOverride.VIP, engine.vault.contactEtiquette["elena"])

        val muted = engine.processInput("Mute @alex for 30m", nowMs = 2_000L)
        assertEquals(MeBotIntent.MUTE_CONTACT, muted.intent)
        assertTrue(engine.vault.mutedContactsUntilMs.containsKey("alex"))
        val unmuted = engine.processInput("Unmute @alex", nowMs = 3_000L)
        assertEquals(MeBotIntent.MUTE_CONTACT, unmuted.intent)
        assertFalse(engine.vault.mutedContactsUntilMs.containsKey("alex"))

        val venmo = engine.processInput("Add Venmo @alex_pay", nowMs = 4_000L)
        assertEquals(MeBotIntent.MANAGE_PAYMENT_HANDLE, venmo.intent)
        assertEquals("@alex_pay", engine.vault.paymentHandles["venmo"])

        assertEquals(MeBotIntent.SHOW_PROFILE_CARD, engine.processInput("Show my profile").intent)
        assertEquals(
            MeBotIntent.SHARE_INVITE_LINK,
            engine.processInput("Show my invite link").intent,
        )
        assertEquals(MeBotIntent.EXPORT_BACKUP, engine.processInput("Export backup").intent)
        assertEquals(MeBotIntent.HELP_OVERVIEW, engine.processInput("What can you do?").intent)
        assertEquals(
            MeBotIntent.INSPECT_LEARNED_MEMORY,
            engine.processInput("What have I taught Me?").intent,
        )
        assertEquals(
            MeBotIntent.MANAGE_CUSTOM_SOUND,
            engine.processInput("Reset my sound to default").intent,
        )

        // Missing time range requests slot; 3-step confirmation ladder: disambiguate -> confirm ->
        // direct
        val missingRange = engine.processInput("quiet hours", nowMs = 4_500L)
        assertEquals(MeBotDialogueState.AWAITING_SLOT, missingRange.dialogueState)
        assertEquals("time_range", missingRange.ambiguousSlotName)

        val step1Disambig = engine.processInput("quiet @alex", nowMs = 5_000L)
        assertEquals(MeBotDialogueState.AWAITING_DISAMBIGUATION, step1Disambig.dialogueState)
        engine.handleStructuredChip(
            MeBotIntent.SET_CONTACT_ETIQUETTE,
            MeBotSlots(contactId = "alex", etiquetteOverride = ContactEtiquetteOverride.QUIET),
            nowMs = 5_100L,
        )
        val step2Confirm = engine.processInput("quiet @alex", nowMs = 5_200L)
        assertEquals(MeBotDialogueState.AWAITING_CONFIRM, step2Confirm.dialogueState)
        val confirmed =
            engine.handleStructuredChip(
                MeBotIntent.SET_CONTACT_ETIQUETTE,
                MeBotSlots(contactId = "alex", etiquetteOverride = ContactEtiquetteOverride.QUIET),
                nowMs = 5_500L,
            )
        assertEquals(MeBotDialogueState.EXECUTED, confirmed.dialogueState)
        val step3Direct = engine.processInput("quiet @alex", nowMs = 5_800L)
        assertEquals(MeBotDialogueState.EXECUTED, step3Direct.dialogueState)

        // LRU cap enforcement: 205 aliases -> 200, 105 typos -> 100, 105 frames -> 100
        for (i in 1..205) {
            engine.processInput(
                "when I say shortcut$i, mean pause my routine tonight",
                nowMs = 10_000L + i,
            )
        }
        assertEquals(MeBotEngine.MAX_ALIASES, engine.learnedAliasesSnapshot().size)
        assertTrue(engine.forgetAlias("shortcut205"))
        assertFalse(engine.forgetAlias("nonexistent_alias"))

        for (i in 1..105) {
            engine.learnTypo("typo$i", "quiet", nowMs = 20_000L + i, explicit = true)
        }
        assertEquals(MeBotEngine.MAX_TYPOS, engine.learnedTyposSnapshot().size)

        for (i in 1..105) {
            engine.processInput(
                "when I say 11-7 bedframe$i, mean sleep 11pm to 7am",
                nowMs = 30_000L + i,
            )
        }
        assertEquals(MeBotEngine.MAX_FRAMES, engine.inducedFramesSnapshot().size)

        // Empty undo buffer returns non-mutating IDLE
        engine.clearForSignOutOrErasure()
        val emptyUndo = engine.processInput("undo")
        assertFalse(emptyUndo.mutatedVault)
        assertEquals(MeBotDialogueState.IDLE, emptyUndo.dialogueState)

        // Horizon edge branches: collapse below threshold stays 2x, tap in 2x collapses, lens &
        // voice draft
        val sig = HorizonAmbientSignals(aroundPeerCount = 1)
        val init = LivingHorizonPhysics.initial(sig, reduceMotion = false)
        val exp = LivingHorizonPhysics.onTapOrAccessibilityToggle(init, sig, reduceMotion = false)
        assertEquals(HorizonZoomStage.EXPANDED_2X, exp.stage)
        assertEquals(exp, LivingHorizonPhysics.onRiverScroll(exp, 200, sig, reduceMotion = false))
        val stayExp =
            LivingHorizonPhysics.onVerticalPullRelease(
                exp,
                -30,
                -100,
                true,
                sig,
                reduceMotion = false,
            )
        assertEquals(HorizonZoomStage.EXPANDED_2X, stayExp.stage)
        val tapCol = LivingHorizonPhysics.onTapOrAccessibilityToggle(exp, sig, reduceMotion = false)
        assertEquals(HorizonZoomStage.RESTING_1X, tapCol.stage)

        val drafts = HorizonRoomDraftStore("maya_c")
        assertEquals("bubbles", drafts.toggleLens())
        assertEquals("town", drafts.toggleLens())
        drafts.updateActiveDraft("", hasVoiceDraft = true)
        assertTrue(drafts.activeDraft().isNonEmpty)
        drafts.clearAll()
        assertNull(drafts.activePeerId)

        // Geofence exited >= 3m ago falls back to default routine
        val exitedGf =
            LocalPresenceArbiter.resolve(
                nowMs = 1_000_000L,
                localMinuteOfDay = 800,
                localDayBit = 1,
                manualException = null,
                geofence =
                    PresenceLocalGeofenceState(
                        zone = HorizonPresenceZone.CAFE,
                        enteredAtMs = 100_000L,
                        exitedAtMs = 700_000L,
                    ),
                routineWindows = emptyMap(),
            )
        assertEquals("default_routine", exitedGf.sourceTier)
        assertEquals(HorizonPresenceZone.HOME, exitedGf.zone)
    }
}
