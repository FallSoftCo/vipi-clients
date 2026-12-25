package co.fallsoft.vipi.quota

import co.fallsoft.vipi.chat.CollabJsonValue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Loads `qa/protocol/immersion-quota-vectors-v1.json` (`120` canonical vectors) and verifies 100%
 * parity with Swift `VipiCoreTests.ImmersionQuotaVectorTests`, plus all codec and edge branches.
 */
class ImmersionQuotaVectorsCoreTest {
    private val root: CollabJsonValue.Obj by lazy {
        val candidates =
            listOf(
                File("../../qa/protocol/immersion-quota-vectors-v1.json"),
                File("../qa/protocol/immersion-quota-vectors-v1.json"),
                File("qa/protocol/immersion-quota-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile } ?: error("Missing immersion-quota-vectors-v1.json")
        requireNotNull(CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj)
    }

    private fun CollabJsonValue.Obj.str(k: String): String =
        (entries[k] as CollabJsonValue.Str).value

    private fun CollabJsonValue.Obj.optStr(k: String): String? =
        (entries[k] as? CollabJsonValue.Str)?.value

    private fun CollabJsonValue.Obj.long(k: String): Long = entries[k]!!.asLongOrNull()!!

    private fun CollabJsonValue.Obj.optLong(k: String): Long? = entries[k]?.asLongOrNull()

    private fun CollabJsonValue.Obj.bool(k: String): Boolean =
        (entries[k] as CollabJsonValue.Bool).value

    private fun CollabJsonValue.Obj.double(k: String): Double =
        when (val v = entries[k]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Expected number for '$k'")
        }

    private fun CollabJsonValue.Obj.arr(k: String): List<CollabJsonValue> =
        (entries[k] as CollabJsonValue.Arr).items

    private fun parseEntries(items: List<CollabJsonValue>): List<QuotaRingEntry> =
        items.map { raw ->
            val o = raw as CollabJsonValue.Obj
            QuotaRingEntry(
                itemId = o.str("item_id"),
                surface = requireNotNull(ImmersionCountableSurface.fromWireName(o.str("surface"))),
                immersedAtMs = o.long("immersed_at_ms"),
            )
        }

    private fun parseOfflineJws(raw: CollabJsonValue?): OfflineSignedJwsEntitlement? {
        val o = raw as? CollabJsonValue.Obj ?: return null
        return OfflineSignedJwsEntitlement(
            signatureVerified = o.bool("signature_verified"),
            productId = o.str("product_id"),
            accountMatchesCurrentUser = o.bool("account_matches"),
            expiresAtMs = o.long("expires_at_ms"),
            revokedAtMs = o.optLong("revoked_at_ms"),
        )
    }

    @Test
    fun goldenVectorCountMeetsMinimum95AndAllSharedConstantsMatch() {
        val declaredTotal = root.long("total_vector_count").toInt()
        assertTrue("Expected >= 95 golden vectors, got $declaredTotal", declaredTotal >= 95)
        val sections =
            listOf(
                "clock_and_ring_buffer_cases",
                "counting_matrix_cases",
                "silent_pause_and_entitlement_cases",
                "free_forever_feature_gate_cases",
                "behavioral_trend_advisor_cases",
                "checkout_backup_and_erasure_cases",
            )
        assertEquals(declaredTotal, sections.sumOf { root.arr(it).size })

        val c = root.entries["constants"] as CollabJsonValue.Obj
        assertEquals(c.long("schema_version").toInt(), ImmersionQuotaPolicy.SCHEMA_VERSION)
        assertEquals(
            c.long("free_rolling_quota_limit").toInt(),
            ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT,
        )
        assertEquals(c.long("rolling_window_ms"), ImmersionQuotaPolicy.ROLLING_WINDOW_MS)
        assertFalse(ImmersionQuotaPolicy.SHOW_VISIBLE_METER)
        assertEquals(c.bool("show_visible_meter"), ImmersionQuotaPolicy.SHOW_VISIBLE_METER)
        assertFalse(ImmersionQuotaPolicy.HAS_FREE_TRIAL)
        assertEquals(c.bool("has_free_trial"), ImmersionQuotaPolicy.HAS_FREE_TRIAL)
        assertEquals(c.str("annual_product_id"), ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID)
        assertEquals(
            c.str("google_play_base_plan_id"),
            ImmersionQuotaPolicy.GOOGLE_PLAY_BASE_PLAN_ID,
        )
        assertEquals(
            c.str("canonical_unlimited_tier"),
            ImmersionQuotaPolicy.CANONICAL_UNLIMITED_TIER,
        )
        assertEquals(c.long("outage_grace_ms"), ImmersionQuotaPolicy.OUTAGE_GRACE_MS)
        assertEquals(
            c.long("max_checkout_latency_budget_ms"),
            ImmersionQuotaPolicy.MAX_CHECKOUT_LATENCY_BUDGET_MS,
        )
        assertEquals(
            c.long("max_paused_backlog_items").toInt(),
            ImmersionQuotaPolicy.MAX_PAUSED_BACKLOG_ITEMS,
        )
        assertEquals(c.long("max_item_id_length").toInt(), ImmersionQuotaPolicy.MAX_ITEM_ID_LENGTH)
        assertEquals(
            c.long("max_trend_history_days").toInt(),
            ImmersionQuotaPolicy.MAX_TREND_HISTORY_DAYS,
        )
        assertEquals(c.long("trend_window_days").toInt(), ImmersionQuotaPolicy.TREND_WINDOW_DAYS)
        assertEquals(c.long("ema_window_days").toInt(), ImmersionQuotaPolicy.EMA_WINDOW_DAYS)
        assertEquals(c.double("ema_alpha"), ImmersionQuotaPolicy.EMA_ALPHA, 0.0)
        assertEquals(
            c.long("min_account_age_days").toInt(),
            ImmersionQuotaPolicy.MIN_ACCOUNT_AGE_DAYS,
        )
        assertEquals(c.long("min_account_age_ms"), ImmersionQuotaPolicy.MIN_ACCOUNT_AGE_MS)
        assertEquals(
            c.long("min_active_days_14d_for_prompt").toInt(),
            ImmersionQuotaPolicy.MIN_ACTIVE_DAYS_14D_FOR_PROMPT,
        )
        assertEquals(
            c.double("soft_prompt_score_threshold"),
            ImmersionQuotaPolicy.SOFT_PROMPT_SCORE_THRESHOLD,
            0.0,
        )
        assertEquals(c.double("weight_ema_7d"), ImmersionQuotaPolicy.WEIGHT_EMA_7D, 0.0)
        assertEquals(c.double("weight_slope"), ImmersionQuotaPolicy.WEIGHT_SLOPE, 0.0)
        assertEquals(
            c.double("weight_active_days_14d"),
            ImmersionQuotaPolicy.WEIGHT_ACTIVE_DAYS_14D,
            0.0,
        )
        assertEquals(
            c.double("weight_gesture_depth"),
            ImmersionQuotaPolicy.WEIGHT_GESTURE_DEPTH,
            0.0,
        )
        assertEquals(c.double("weight_peak_ratio"), ImmersionQuotaPolicy.WEIGHT_PEAK_RATIO, 0.0)
        assertEquals(c.double("norm_cap_ema_7d"), ImmersionQuotaPolicy.NORM_CAP_EMA_7D, 0.0)
        assertEquals(c.double("norm_cap_slope"), ImmersionQuotaPolicy.NORM_CAP_SLOPE, 0.0)
        assertEquals(
            c.double("norm_cap_active_days_14d"),
            ImmersionQuotaPolicy.NORM_CAP_ACTIVE_DAYS_14D,
            0.0,
        )
        assertEquals(
            c.double("norm_cap_gesture_depth"),
            ImmersionQuotaPolicy.NORM_CAP_GESTURE_DEPTH,
            0.0,
        )
        assertEquals(c.long("backoff_cooldown_1_ms"), ImmersionQuotaPolicy.BACKOFF_COOLDOWN_1_MS)
        assertEquals(c.long("backoff_cooldown_2_ms"), ImmersionQuotaPolicy.BACKOFF_COOLDOWN_2_MS)
        assertEquals(c.long("backoff_cooldown_3_ms"), ImmersionQuotaPolicy.BACKOFF_COOLDOWN_3_MS)
        assertEquals(
            c.long("max_dismissals_before_permanent").toInt(),
            ImmersionQuotaPolicy.MAX_DISMISSALS_BEFORE_PERMANENT,
        )
    }

    @Test
    fun clockAndRingBufferSlidingWindowAndRollbackVectorsMatch() {
        val cases = root.arr("clock_and_ring_buffer_cases")
        assertTrue(cases.size >= 20)
        for (raw in cases) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val state =
                QuotaRingBufferState(
                    entries = parseEntries(o.arr("initial_entries")),
                    lastObservedServerMs = o.long("initial_last_server_ms"),
                )
            val req =
                QuotaEvaluationRequest(
                    event = requireNotNull(ImmersionInteractionEvent.fromWireName(o.str("event"))),
                    itemId = o.optStr("item_id"),
                    deviceNowMs = o.long("device_now_ms"),
                    serverObservedMs = o.optLong("server_observed_ms"),
                )
            val dec = ImmersionQuotaCore.evaluate(state, req)
            assertEquals("outcome '$name'", o.str("expected_outcome"), dec.outcome.wireName)
            assertEquals("reason '$name'", o.str("expected_reason"), dec.reason)
            assertEquals(
                "charged '$name'",
                o.long("expected_charged_units").toInt(),
                dec.chargedUnits,
            )
            assertEquals(
                "used '$name'",
                o.long("expected_used_in_window").toInt(),
                dec.usedInWindow,
            )
            assertEquals(
                "rem '$name'",
                o.long("expected_remaining_free").toInt(),
                dec.remainingFreeInWindow,
            )
            assertEquals("effNow '$name'", o.long("expected_effective_now_ms"), dec.effectiveNowMs)
            assertEquals(
                "srvMs '$name'",
                o.long("expected_last_server_ms"),
                dec.updatedState.lastObservedServerMs,
            )
            assertEquals(
                "clamped '$name'",
                o.bool("expected_rollback_clamped"),
                dec.rollbackClamped,
            )
            assertEquals(
                "nextSlot '$name'",
                o.optLong("expected_next_slot_ms"),
                dec.nextSlotAvailableAtMs,
            )
            assertFalse("meter '$name'", dec.showVisibleMeter)
            assertTrue("cap '$name'", dec.updatedState.entries.size <= 100)
            o.optLong("expected_first_entry_immersed_at_ms")?.let { expTs ->
                assertEquals(
                    "firstTs '$name'",
                    expTs,
                    dec.updatedState.entries.first().immersedAtMs,
                )
            }
        }
    }

    @Test
    fun exactCountingMatrixZeroDoubleCountAndZeroFalseChargeVectorsMatch() {
        val cases = root.arr("counting_matrix_cases")
        assertTrue(cases.size >= 24)
        for (raw in cases) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val nowMs = o.long("now_ms")
            val state =
                QuotaRingBufferState(
                    entries = parseEntries(o.arr("initial_entries")),
                    lastObservedServerMs = nowMs,
                )
            val req =
                QuotaEvaluationRequest(
                    event = requireNotNull(ImmersionInteractionEvent.fromWireName(o.str("event"))),
                    itemId = o.optStr("item_id"),
                    deviceNowMs = nowMs,
                    serverObservedMs = nowMs,
                )
            val dec = ImmersionQuotaCore.evaluate(state, req)
            assertEquals("outcome '$name'", o.str("expected_outcome"), dec.outcome.wireName)
            assertEquals("reason '$name'", o.str("expected_reason"), dec.reason)
            assertEquals(
                "charged '$name'",
                o.long("expected_charged_units").toInt(),
                dec.chargedUnits,
            )
            assertEquals("used '$name'", o.long("expected_used_after").toInt(), dec.usedInWindow)
            assertFalse("meter '$name'", dec.showVisibleMeter)
            o.optStr("expected_surface_recorded")?.let { expSurf ->
                assertEquals(
                    "surf '$name'",
                    expSurf,
                    dec.updatedState.entries.last().surface.wireName,
                )
            }
        }
    }

    @Test
    fun silentPauseEntitlementOutageGraceOfflineJwsAndBacklogDrainVectorsMatch() {
        val cases = root.arr("silent_pause_and_entitlement_cases")
        assertTrue(cases.size >= 26)
        for (raw in cases) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val nowMs = o.long("now_ms")
            val state =
                QuotaRingBufferState(
                    entries = parseEntries(o.arr("initial_entries")),
                    lastObservedServerMs = nowMs,
                    pausedBacklogItemIds =
                        o.arr("paused_backlog").map { (it as CollabJsonValue.Str).value },
                    lastTappedPausedItemId = o.optStr("last_tapped_paused_id"),
                    checkoutDismissedInPauseWave = o.bool("dismissed_in_wave"),
                )
            val entCtx =
                EntitlementEvaluationContext(
                    platform = requireNotNull(QuotaClientPlatform.fromWireName(o.str("platform"))),
                    backendTier =
                        requireNotNull(
                            SubscriptionEntitlementTier.fromWireName(o.str("backend_tier"))
                        ),
                    backendExpiresAtMs = o.optLong("backend_expires_at_ms"),
                    outageGraceUntilMs = o.optLong("outage_grace_until_ms"),
                    isBackendReachable = o.bool("is_backend_reachable"),
                    backendExplicitlyRevoked = o.bool("backend_revoked"),
                    offlineSignedJws = parseOfflineJws(o.entries["offline_jws"]),
                )
            if (o.str("op") == "drain_backlog") {
                val visible = o.arr("visible_paused_ids").map { (it as CollabJsonValue.Str).value }
                val res =
                    ImmersionQuotaCore.unlockAndDrainPausedBacklog(
                        state = state,
                        entitlementContext = entCtx,
                        deviceNowMs = nowMs,
                        serverObservedMs = nowMs,
                        visiblePausedItemIds = visible,
                    )
                val expDrained =
                    o.arr("expected_drained_ids").map { (it as CollabJsonValue.Str).value }
                val expAfter =
                    o.arr("expected_backlog_after").map { (it as CollabJsonValue.Str).value }
                assertEquals("unlocked '$name'", o.bool("expected_unlocked"), res.unlocked)
                assertEquals("reason '$name'", o.str("expected_reason"), res.reason)
                assertEquals("drained '$name'", expDrained, res.drainedItemIds)
                assertEquals("after '$name'", expAfter, res.updatedState.pausedBacklogItemIds)
            } else {
                val req =
                    QuotaEvaluationRequest(
                        event =
                            requireNotNull(ImmersionInteractionEvent.fromWireName(o.str("event"))),
                        itemId = o.optStr("item_id"),
                        deviceNowMs = nowMs,
                        serverObservedMs = nowMs,
                        isExplicitUserIntent = o.bool("is_explicit_intent"),
                        bypassPauseWaveSuppression = o.bool("bypass_suppression"),
                        entitlement = entCtx,
                    )
                val dec = ImmersionQuotaCore.evaluate(state, req)
                val expBacklog = o.arr("expected_backlog").map { (it as CollabJsonValue.Str).value }
                assertEquals("outcome '$name'", o.str("expected_outcome"), dec.outcome.wireName)
                assertEquals("reason '$name'", o.str("expected_reason"), dec.reason)
                assertEquals(
                    "checkout '$name'",
                    o.bool("expected_present_checkout"),
                    dec.shouldPresentCheckoutSheet,
                )
                assertEquals(
                    "glyph '$name'",
                    o.bool("expected_subtle_glyph"),
                    dec.showSubtlePausedGlyph,
                )
                assertEquals(
                    "fakeErr '$name'",
                    o.bool("expected_fake_error"),
                    dec.showFakeFailureOrMissingModelCopy,
                )
                assertEquals(
                    "srcText '$name'",
                    o.bool("expected_keep_source_text"),
                    dec.keepReadableInSourceLanguage,
                )
                assertEquals("meter '$name'", o.bool("expected_show_meter"), dec.showVisibleMeter)
                assertEquals("backlog '$name'", expBacklog, dec.updatedState.pausedBacklogItemIds)
            }
        }
    }

    @Test
    fun allOtherFeaturesFreeForeverAndTrendAdvisorVectorsMatch() {
        for (raw in root.arr("free_forever_feature_gate_cases")) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            val feat = requireNotNull(VipiFreeFeature.fromWireName(o.str("feature")))
            val tier = requireNotNull(SubscriptionEntitlementTier.fromWireName(o.str("tier")))
            val dec =
                ImmersionQuotaCore.evaluateFreeFeatureAccess(
                    feat,
                    o.long("used_in_window").toInt(),
                    tier,
                )
            assertEquals("allowed '$name'", o.bool("expected_allowed"), dec.allowed)
            assertEquals(
                "gated '$name'",
                o.bool("expected_gated_by_quota"),
                dec.gatedByImmersionQuota,
            )
            assertEquals(
                "meter '$name'",
                o.bool("expected_show_visible_meter"),
                dec.showVisibleMeter,
            )
            assertEquals("reason '$name'", o.str("expected_reason"), dec.reason)
        }

        val trendCases = root.arr("behavioral_trend_advisor_cases")
        assertTrue(trendCases.size >= 24)
        for (raw in trendCases) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            if (o.str("op") == "evaluate_prompt") {
                val aggs =
                    o.arr("daily_aggregates").map { aRaw ->
                        val a = aRaw as CollabJsonValue.Obj
                        DailyImmersionAggregate(
                            dayIndex = a.long("day_index"),
                            immersedCount = a.long("immersed_count").toInt(),
                            audioTapCount = a.long("audio_tap_count").toInt(),
                            holdRevealCount = a.long("hold_reveal_count").toInt(),
                            scriptOrDepthToggleCount =
                                a.long("script_or_depth_toggle_count").toInt(),
                            ocrOrBrowserCount = a.long("ocr_or_browser_count").toInt(),
                            distinctSurfaceCount = a.long("distinct_surface_count").toInt(),
                        )
                    }
                val backoff =
                    TrendBackoffState(
                        stage =
                            requireNotNull(TrendBackoffStage.fromWireName(o.str("backoff_stage"))),
                        dismissalCount = o.long("dismissal_count").toInt(),
                        cooldownUntilMs = o.optLong("cooldown_until_ms"),
                        permanentlySilenced = o.bool("permanently_silenced"),
                        lastPromptShownSessionId = o.optStr("last_prompt_session_id"),
                    )
                val ctx =
                    TrendPromptContext(
                        deviceNowMs = o.long("device_now_ms"),
                        serverObservedMs = o.optLong("server_observed_ms"),
                        lastObservedServerMs = o.long("last_observed_server_ms"),
                        accountCreatedAtMs = o.long("account_created_at_ms"),
                        currentSessionId = o.str("current_session_id"),
                        platform =
                            requireNotNull(QuotaClientPlatform.fromWireName(o.str("platform"))),
                        isSignedIn = o.bool("is_signed_in"),
                        isGuest = o.bool("is_guest"),
                        hasUnlimitedEntitlement = o.bool("has_unlimited_entitlement"),
                        isCalmIdleBreak = o.bool("is_calm_idle_break"),
                        isMidConversation = o.bool("is_mid_conversation"),
                        isDowntimeOrAloneTimeActive = o.bool("is_downtime_or_alone_time"),
                        isOnboardingActive = o.bool("is_onboarding_active"),
                        isAccountDeletionInProgress = o.bool("is_account_deletion_active"),
                        hasRecentErrorOrFailure = o.bool("has_recent_error"),
                    )
                val dec = ImmersionTrendAdvisor.evaluateCalmPrompt(aggs, backoff, ctx)
                assertEquals(
                    "show '$name'",
                    o.bool("expected_should_show"),
                    dec.shouldShowCalmPrompt,
                )
                assertEquals("reason '$name'", o.str("expected_reason"), dec.reason)
                assertEquals(
                    "meter '$name'",
                    o.bool("expected_show_visible_meter"),
                    dec.showVisibleMeter,
                )
                val m = o.entries["expected_metrics"] as CollabJsonValue.Obj
                assertEquals("ema '$name'", m.double("ema_7d"), dec.metrics.ema7d, 1e-6)
                assertEquals("slope '$name'", m.double("slope"), dec.metrics.slope, 1e-6)
                assertEquals(
                    "active '$name'",
                    m.long("active_days_14d").toInt(),
                    dec.metrics.activeDays14d,
                )
                assertEquals(
                    "depth '$name'",
                    m.double("gesture_depth"),
                    dec.metrics.gestureDepth,
                    1e-6,
                )
                assertEquals("peak '$name'", m.double("peak_ratio"), dec.metrics.peakRatio, 1e-6)
                assertEquals("score '$name'", m.double("value_score"), dec.metrics.valueScore, 1e-6)
            } else {
                val initial =
                    TrendBackoffState(
                        stage =
                            requireNotNull(TrendBackoffStage.fromWireName(o.str("initial_stage"))),
                        dismissalCount = o.long("initial_dismissals").toInt(),
                        cooldownUntilMs = o.optLong("initial_cooldown_ms"),
                        permanentlySilenced = o.bool("initial_permanently_silenced"),
                    )
                val out =
                    ImmersionTrendAdvisor.recordPromptResponse(
                        backoffState = initial,
                        response =
                            requireNotNull(TrendPromptResponse.fromWireName(o.str("response"))),
                        effectiveNowMs = o.long("now_ms"),
                        sessionId = o.str("session_id"),
                    )
                assertEquals(
                    "open '$name'",
                    o.bool("expected_opens_checkout"),
                    out.opensPrefetchedCheckout,
                )
                assertEquals(
                    "stage '$name'",
                    o.str("expected_stage"),
                    out.updatedBackoff.stage.wireName,
                )
                assertEquals(
                    "cnt '$name'",
                    o.long("expected_dismissals").toInt(),
                    out.updatedBackoff.dismissalCount,
                )
                assertEquals(
                    "cd '$name'",
                    o.optLong("expected_cooldown_ms"),
                    out.updatedBackoff.cooldownUntilMs,
                )
                assertEquals(
                    "perm '$name'",
                    o.bool("expected_permanently_silenced"),
                    out.updatedBackoff.permanentlySilenced,
                )
            }
        }
    }

    @Test
    fun checkoutComplianceBackupExclusionErasureAndPersistenceVectorsMatch() {
        for (raw in root.arr("checkout_backup_and_erasure_cases")) {
            val o = raw as CollabJsonValue.Obj
            val name = o.str("name")
            when (o.str("op")) {
                "validate_checkout" -> {
                    val cand =
                        CheckoutSheetCandidate(
                            productId = o.str("product_id"),
                            googlePlayBasePlanId = o.str("base_plan_id"),
                            isProductPrefetched = o.bool("is_prefetched"),
                            estimatedOpenLatencyMs = o.long("latency_ms"),
                            storefrontLocalizedAnnualPrice = o.str("localized_annual_price"),
                            hasFreeTrialOffer = o.bool("has_free_trial"),
                            annualFontSizePt = o.double("annual_font_pt"),
                            annualFontWeight = o.long("annual_font_weight").toInt(),
                            monthlyEquivShown = o.bool("monthly_equiv_shown"),
                            monthlyEquivFontSizePt = o.double("monthly_font_pt"),
                            monthlyEquivFontWeight = o.long("monthly_font_weight").toInt(),
                            hasRestorePurchasesAction = o.bool("has_restore"),
                            hasTermsAndPrivacyLinks = o.bool("has_terms_privacy"),
                            hasNotNowDismissAction = o.bool("has_not_now"),
                            showsDirectWebBillingLink = o.bool("shows_direct_web"),
                            regionPermitsDirectWebBillingLink = o.bool("region_permits_direct_web"),
                        )
                    val res = ImmersionQuotaCore.validateCheckoutSheet(cand)
                    assertEquals("valid '$name'", o.bool("expected_valid"), res.valid)
                    assertEquals("reason '$name'", o.optStr("expected_reason"), res.rejectedReason)
                }
                "backup_filter" -> {
                    val excluded =
                        ImmersionQuotaCore.shouldExcludeFromHistoryBackup(
                            o.str("vault_kind"),
                            o.str("record_key"),
                        )
                    assertEquals("excluded '$name'", o.bool("expected_excluded"), excluded)
                }
                "erasure" -> {
                    val trig = requireNotNull(QuotaErasureTrigger.fromWireName(o.str("trigger")))
                    val res = ImmersionQuotaCore.wipeOnAccountErasure(trig)
                    val expKeys =
                        o.arr("expected_wiped_keys").map { (it as CollabJsonValue.Str).value }
                    assertEquals("keys '$name'", expKeys, res.wipedVaultKeys)
                    assertTrue(res.clearedState.ringState.entries.isEmpty())
                    assertEquals(0L, res.clearedState.ringState.lastObservedServerMs)
                    assertTrue(res.clearedState.dailyAggregates.isEmpty())
                    assertEquals(TrendBackoffStage.NONE, res.clearedState.trendBackoff.stage)
                }
                "persistence_roundtrip" -> {
                    val json = o.str("canonical_json")
                    val dec = ImmersionQuotaCore.decodePersistentStateJson(json)
                    assertEquals(o.bool("expected_valid"), dec.state != null)
                    assertNull(dec.errorReason)
                    val st = dec.state!!
                    assertEquals(
                        o.long("expected_ring_count").toInt(),
                        st.ringState.entries.size,
                    )
                    assertEquals(
                        o.long("expected_last_server_ms"),
                        st.ringState.lastObservedServerMs,
                    )
                    assertEquals(o.str("expected_backoff_stage"), st.trendBackoff.stage.wireName)
                    assertEquals(json, ImmersionQuotaCore.encodePersistentStateJson(st))
                }
                else -> error("Unknown op in '$name'")
            }
        }
    }

    @Test
    fun codecErrorBranchesAndEdgeGuardsCovered() {
        assertNull(ImmersionQuotaCore.sanitizeItemId(null))
        assertNull(ImmersionQuotaCore.sanitizeItemId("bad\u0000id"))
        assertNull(ImmersionQuotaCore.sanitizeItemId("bad\u007Fid"))
        assertNull(QuotaEvaluationOutcome.fromWireName("unknown"))

        val full =
            QuotaRingBufferState(
                entries =
                    (1..100).map {
                        QuotaRingEntry(
                            "m-$it",
                            ImmersionCountableSurface.CHAT_MESSAGE,
                            10_000L + it,
                        )
                    }
            )
        assertTrue(
            ImmersionQuotaCore.recordPauseCheckoutDismissal(full).checkoutDismissedInPauseWave
        )
        assertFalse(
            ImmersionQuotaCore.recordPauseCheckoutDismissal(QuotaRingBufferState())
                .checkoutDismissedInPauseWave
        )

        val notEntitledDrain =
            ImmersionQuotaCore.unlockAndDrainPausedBacklog(
                state = full.copy(pausedBacklogItemIds = listOf("m-101")),
                entitlementContext = EntitlementEvaluationContext(backendExplicitlyRevoked = true),
                deviceNowMs = 50_000L,
            )
        assertFalse(notEntitledDrain.unlocked)
        assertEquals("entitlement_revoked", notEntitledDrain.reason)

        val explicitOutage =
            ImmersionQuotaCore.resolveEntitlement(
                EntitlementEvaluationContext(
                    backendTier = SubscriptionEntitlementTier.IMMERSION_UNLIMITED,
                    backendExpiresAtMs = 10_000L,
                    outageGraceUntilMs = 90_000L,
                    isBackendReachable = true,
                ),
                effectiveNowMs = 50_000L,
            )
        assertTrue(explicitOutage.hasUnlimitedImmersion)
        assertEquals("outage_grace_72h", explicitOutage.reason)

        val unsupportedSku =
            ImmersionQuotaCore.resolveEntitlement(
                EntitlementEvaluationContext(
                    offlineSignedJws =
                        OfflineSignedJwsEntitlement(
                            true,
                            "vipi.verified_human.consumable",
                            true,
                            90_000L,
                        )
                ),
                effectiveNowMs = 10_000L,
            )
        assertFalse(unsupportedSku.hasUnlimitedImmersion)
        assertEquals("jws_unsupported_product", unsupportedSku.reason)

        val expiredJws =
            ImmersionQuotaCore.resolveEntitlement(
                EntitlementEvaluationContext(
                    isBackendReachable = true,
                    offlineSignedJws =
                        OfflineSignedJwsEntitlement(true, "vipi.immersion.annual", true, 5_000L),
                ),
                effectiveNowMs = 10_000L,
            )
        assertFalse(expiredJws.hasUnlimitedImmersion)
        assertEquals("jws_expired", expiredJws.reason)

        val mergedHistory =
            ImmersionTrendAdvisor.pruneHistory(
                listOf(
                    DailyImmersionAggregate(10L, 5, 1, 1, 1, 0, 1),
                    DailyImmersionAggregate(50L, 10, 2, 1, 1, 1, 2),
                    DailyImmersionAggregate(50L, 8, 3, 2, 0, 1, 3),
                    DailyImmersionAggregate(99L, 4, 0, 0, 0, 0, 1),
                ),
                currentDayIndex = 50L,
            )
        assertEquals(1, mergedHistory.size)
        assertEquals(18, mergedHistory.single().immersedCount)
        assertEquals(3, mergedHistory.single().distinctSurfaceCount)

        val alreadyPerm =
            ImmersionTrendAdvisor.recordPromptResponse(
                TrendBackoffState(TrendBackoffStage.PERMANENT_SILENCE, 4, null, true),
                TrendPromptResponse.NOT_NOW,
                100_000L,
                "s-perm",
            )
        assertTrue(alreadyPerm.updatedBackoff.permanentlySilenced)
        assertEquals(4, alreadyPerm.updatedBackoff.dismissalCount)

        assertEquals(
            "invalid_base_plan_id",
            ImmersionQuotaCore.validateCheckoutSheet(
                    CheckoutSheetCandidate("vipi.immersion.annual", "monthly", true, 100L, "$36/yr")
                )
                .rejectedReason,
        )
        assertEquals(
            "missing_localized_storefront_price",
            ImmersionQuotaCore.validateCheckoutSheet(
                    CheckoutSheetCandidate("vipi.immersion.annual", "annual", true, 100L, " ")
                )
                .rejectedReason,
        )
        assertEquals(
            "missing_compliance_footer_actions",
            ImmersionQuotaCore.validateCheckoutSheet(
                    CheckoutSheetCandidate(
                        "vipi.immersion.annual",
                        "annual",
                        true,
                        100L,
                        "$36/yr",
                        hasRestorePurchasesAction = false,
                    )
                )
                .rejectedReason,
        )
        assertTrue(
            ImmersionQuotaCore.shouldExcludeFromHistoryBackup("immersion-quota-custom", "any")
        )
        assertTrue(ImmersionQuotaCore.shouldExcludeFromHistoryBackup("local", "immersion-pause-x"))

        assertEquals(
            "malformed_json",
            ImmersionQuotaCore.decodePersistentStateJson("{bad").errorReason,
        )
        assertEquals(
            "missing_version",
            ImmersionQuotaCore.decodePersistentStateJson("{}").errorReason,
        )
        assertEquals(
            "unsupported_version",
            ImmersionQuotaCore.decodePersistentStateJson("""{"version":9}""").errorReason,
        )
        assertEquals(
            "missing_ring_state",
            ImmersionQuotaCore.decodePersistentStateJson("""{"version":1}""").errorReason,
        )
        assertNotNull(
            ImmersionQuotaCore.encodePersistentStateJson(
                QuotaPersistentState(
                    ringState = QuotaRingBufferState(lastTappedPausedItemId = "m-101")
                )
            )
        )

        val tapAlreadyCounted =
            ImmersionQuotaCore.evaluate(
                full,
                QuotaEvaluationRequest(
                    event = ImmersionInteractionEvent.EXPLICIT_IMMERSION_INTENT_ON_PAUSED,
                    itemId = "m-1",
                    deviceNowMs = 20_000L,
                ),
            )
        assertEquals(QuotaEvaluationOutcome.ALLOW_ALREADY_COUNTED, tapAlreadyCounted.outcome)

        val aggs =
            (0..9).map { d ->
                DailyImmersionAggregate(20_360L + d, 45, 8, 4, 3, 2, 3)
            }
        val baseTrendCtx =
            TrendPromptContext(
                deviceNowMs = 20_370L * 86_400_000L,
                accountCreatedAtMs = 20_350L * 86_400_000L,
                currentSessionId = "s-cov",
            )
        val silencedDec =
            ImmersionTrendAdvisor.evaluateCalmPrompt(
                aggs,
                TrendBackoffState(TrendBackoffStage.PERMANENT_SILENCE, 4, null, true),
                baseTrendCtx,
            )
        assertEquals("permanently_silenced", silencedDec.reason)
        val cooldownDec =
            ImmersionTrendAdvisor.evaluateCalmPrompt(
                aggs,
                TrendBackoffState(
                    TrendBackoffStage.COOLDOWN_7D,
                    1,
                    baseTrendCtx.deviceNowMs + 60_000L,
                    false,
                ),
                baseTrendCtx,
            )
        assertEquals("backoff_cooldown_active", cooldownDec.reason)

        assertEquals(
            "invalid_product_id",
            ImmersionQuotaCore.validateCheckoutSheet(
                    CheckoutSheetCandidate("vipi.wrong.monthly", "annual", true, 100L, "$36/yr")
                )
                .rejectedReason,
        )
        assertEquals(
            "annual_price_not_prominent",
            ImmersionQuotaCore.validateCheckoutSheet(
                    CheckoutSheetCandidate(
                        "vipi.immersion.annual",
                        "annual",
                        true,
                        100L,
                        "$36/yr",
                        annualFontSizePt = 18.0,
                        annualFontWeight = 400,
                        monthlyEquivShown = true,
                        monthlyEquivFontSizePt = 14.0,
                        monthlyEquivFontWeight = 700,
                    )
                )
                .rejectedReason,
        )
        assertEquals(
            "missing_daily_aggregates",
            ImmersionQuotaCore.decodePersistentStateJson("""{"version":1,"ringState":{}}""")
                .errorReason,
        )
        assertEquals(
            "missing_trend_backoff",
            ImmersionQuotaCore.decodePersistentStateJson(
                    """{"version":1,"ringState":{},"dailyAggregates":[]}"""
                )
                .errorReason,
        )
        assertEquals(
            "invalid_ring_state",
            ImmersionQuotaCore.decodePersistentStateJson(
                    """{"version":1,"ringState":{},"dailyAggregates":[],"trendBackoff":{}}"""
                )
                .errorReason,
        )
        assertEquals(
            "invalid_daily_aggregates",
            ImmersionQuotaCore.decodePersistentStateJson(
                    """{"version":1,"ringState":{"entries":[],"lastObservedServerMs":0,"pausedBacklogItemIds":[],"lastTappedPausedItemId":null,"checkoutDismissedInPauseWave":false},"dailyAggregates":[{}],"trendBackoff":{}}"""
                )
                .errorReason,
        )
        assertEquals(
            "invalid_trend_backoff",
            ImmersionQuotaCore.decodePersistentStateJson(
                    """{"version":1,"ringState":{"entries":[],"lastObservedServerMs":0,"pausedBacklogItemIds":[],"lastTappedPausedItemId":null,"checkoutDismissedInPauseWave":false},"dailyAggregates":[],"trendBackoff":{"stage":"bad"}}"""
                )
                .errorReason,
        )

        // Defense-in-depth: explicit backend revocation MUST defeat even an unexpired verified JWS.
        val revokedOverJws =
            ImmersionQuotaCore.resolveEntitlement(
                EntitlementEvaluationContext(
                    backendTier = SubscriptionEntitlementTier.FREE,
                    isBackendReachable = false,
                    backendExplicitlyRevoked = true,
                    offlineSignedJws =
                        OfflineSignedJwsEntitlement(
                            signatureVerified = true,
                            productId = ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID,
                            accountMatchesCurrentUser = true,
                            expiresAtMs = 999_999_999L,
                            revokedAtMs = null,
                        ),
                ),
                effectiveNowMs = 10_000L,
            )
        assertFalse(revokedOverJws.hasUnlimitedImmersion)
        assertEquals("free_tier", revokedOverJws.resolvedSource)
        assertEquals("entitlement_revoked", revokedOverJws.reason)
    }
}
