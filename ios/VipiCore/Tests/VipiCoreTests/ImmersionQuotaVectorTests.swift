import Foundation
import VipiCore
import XCTest

/// Verifies every canonical golden vector in `qa/protocol/immersion-quota-vectors-v1.json` (`120`
/// deterministic vectors shared identically with Android `:core:test`
/// `ImmersionQuotaVectorsCoreTest`), plus all codec and edge branches.
final class ImmersionQuotaVectorTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
        let fileURL = URL(fileURLWithPath: #filePath)
        let repoRoot =
            fileURL
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
        let fixtureURL =
            repoRoot
            .appendingPathComponent("qa")
            .appendingPathComponent("protocol")
            .appendingPathComponent("immersion-quota-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private static func parseEntries(_ rawList: [[String: Any]]) throws -> [QuotaRingEntry] {
        try rawList.map { item in
            let itemId = try XCTUnwrap(item["item_id"] as? String)
            let surfRaw = try XCTUnwrap(item["surface"] as? String)
            let surf = try XCTUnwrap(ImmersionCountableSurface.fromWireName(surfRaw))
            let atMs = try XCTUnwrap((item["immersed_at_ms"] as? NSNumber)?.int64Value)
            return QuotaRingEntry(itemId: itemId, surface: surf, immersedAtMs: atMs)
        }
    }

    private static func parseOfflineJws(_ raw: Any?) throws -> OfflineSignedJwsEntitlement? {
        guard let dict = raw as? [String: Any] else { return nil }
        return OfflineSignedJwsEntitlement(
            signatureVerified: try XCTUnwrap(dict["signature_verified"] as? Bool),
            productId: try XCTUnwrap(dict["product_id"] as? String),
            accountMatchesCurrentUser: try XCTUnwrap(dict["account_matches"] as? Bool),
            expiresAtMs: try XCTUnwrap((dict["expires_at_ms"] as? NSNumber)?.int64Value),
            revokedAtMs: (dict["revoked_at_ms"] as? NSNumber)?.int64Value
        )
    }

    func testGoldenVectorCountMeetsMinimum95AndConstantsMatch() throws {
        let root = try Self.loadVectors()
        let declaredTotal = try XCTUnwrap((root["total_vector_count"] as? NSNumber)?.intValue)
        XCTAssertGreaterThanOrEqual(declaredTotal, 95)

        let sections = [
            "clock_and_ring_buffer_cases",
            "counting_matrix_cases",
            "silent_pause_and_entitlement_cases",
            "free_forever_feature_gate_cases",
            "behavioral_trend_advisor_cases",
            "checkout_backup_and_erasure_cases"
        ]
        var sum = 0
        for key in sections {
            let arr = try XCTUnwrap(root[key] as? [[String: Any]])
            sum += arr.count
        }
        XCTAssertEqual(declaredTotal, sum)

        let c = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(ImmersionQuotaPolicy.schemaVersion, (c["schema_version"] as? NSNumber)?.intValue)
        XCTAssertEqual(
            ImmersionQuotaPolicy.freeRollingQuotaLimit,
            (c["free_rolling_quota_limit"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.rollingWindowMs,
            (c["rolling_window_ms"] as? NSNumber)?.int64Value
        )
        XCTAssertFalse(ImmersionQuotaPolicy.showVisibleMeter)
        XCTAssertEqual(ImmersionQuotaPolicy.showVisibleMeter, c["show_visible_meter"] as? Bool)
        XCTAssertFalse(ImmersionQuotaPolicy.hasFreeTrial)
        XCTAssertEqual(ImmersionQuotaPolicy.hasFreeTrial, c["has_free_trial"] as? Bool)
        XCTAssertEqual(ImmersionQuotaPolicy.annualProductId, c["annual_product_id"] as? String)
        XCTAssertEqual(
            ImmersionQuotaPolicy.googlePlayBasePlanId,
            c["google_play_base_plan_id"] as? String
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.canonicalUnlimitedTier,
            c["canonical_unlimited_tier"] as? String
        )
        XCTAssertEqual(ImmersionQuotaPolicy.outageGraceMs, (c["outage_grace_ms"] as? NSNumber)?.int64Value)
        XCTAssertEqual(
            ImmersionQuotaPolicy.maxCheckoutLatencyBudgetMs,
            (c["max_checkout_latency_budget_ms"] as? NSNumber)?.int64Value
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.maxPausedBacklogItems,
            (c["max_paused_backlog_items"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.maxItemIdLength,
            (c["max_item_id_length"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.maxTrendHistoryDays,
            (c["max_trend_history_days"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.trendWindowDays,
            (c["trend_window_days"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(ImmersionQuotaPolicy.emaWindowDays, (c["ema_window_days"] as? NSNumber)?.intValue)
        XCTAssertEqual(ImmersionQuotaPolicy.emaAlpha, (c["ema_alpha"] as? NSNumber)?.doubleValue)
        XCTAssertEqual(
            ImmersionQuotaPolicy.minAccountAgeDays,
            (c["min_account_age_days"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.minAccountAgeMs,
            (c["min_account_age_ms"] as? NSNumber)?.int64Value
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.minActiveDays14dForPrompt,
            (c["min_active_days_14d_for_prompt"] as? NSNumber)?.intValue
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.softPromptScoreThreshold,
            (c["soft_prompt_score_threshold"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(ImmersionQuotaPolicy.weightEma7d, (c["weight_ema_7d"] as? NSNumber)?.doubleValue)
        XCTAssertEqual(ImmersionQuotaPolicy.weightSlope, (c["weight_slope"] as? NSNumber)?.doubleValue)
        XCTAssertEqual(
            ImmersionQuotaPolicy.weightActiveDays14d,
            (c["weight_active_days_14d"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.weightGestureDepth,
            (c["weight_gesture_depth"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.weightPeakRatio,
            (c["weight_peak_ratio"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(ImmersionQuotaPolicy.normCapEma7d, (c["norm_cap_ema_7d"] as? NSNumber)?.doubleValue)
        XCTAssertEqual(ImmersionQuotaPolicy.normCapSlope, (c["norm_cap_slope"] as? NSNumber)?.doubleValue)
        XCTAssertEqual(
            ImmersionQuotaPolicy.normCapActiveDays14d,
            (c["norm_cap_active_days_14d"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.normCapGestureDepth,
            (c["norm_cap_gesture_depth"] as? NSNumber)?.doubleValue
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.backoffCooldown1Ms,
            (c["backoff_cooldown_1_ms"] as? NSNumber)?.int64Value
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.backoffCooldown2Ms,
            (c["backoff_cooldown_2_ms"] as? NSNumber)?.int64Value
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.backoffCooldown3Ms,
            (c["backoff_cooldown_3_ms"] as? NSNumber)?.int64Value
        )
        XCTAssertEqual(
            ImmersionQuotaPolicy.maxDismissalsBeforePermanent,
            (c["max_dismissals_before_permanent"] as? NSNumber)?.intValue
        )
    }

    func testClockAndRingBufferSlidingWindowAndRollbackVectorsMatch() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["clock_and_ring_buffer_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 20)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let rawEntries = try XCTUnwrap(entry["initial_entries"] as? [[String: Any]])
            let state = QuotaRingBufferState(
                entries: try Self.parseEntries(rawEntries),
                lastObservedServerMs: try XCTUnwrap(
                    (entry["initial_last_server_ms"] as? NSNumber)?.int64Value
                )
            )
            let eventRaw = try XCTUnwrap(entry["event"] as? String)
            let req = QuotaEvaluationRequest(
                event: try XCTUnwrap(ImmersionInteractionEvent.fromWireName(eventRaw)),
                itemId: entry["item_id"] as? String,
                deviceNowMs: try XCTUnwrap((entry["device_now_ms"] as? NSNumber)?.int64Value),
                serverObservedMs: (entry["server_observed_ms"] as? NSNumber)?.int64Value
            )
            let dec = ImmersionQuotaCore.evaluate(state: state, request: req)
            XCTAssertEqual(dec.outcome.rawValue, entry["expected_outcome"] as? String, "outcome '\(name)'")
            XCTAssertEqual(dec.reason, entry["expected_reason"] as? String, "reason '\(name)'")
            XCTAssertEqual(
                dec.chargedUnits,
                (entry["expected_charged_units"] as? NSNumber)?.intValue,
                "charged '\(name)'"
            )
            XCTAssertEqual(
                dec.usedInWindow,
                (entry["expected_used_in_window"] as? NSNumber)?.intValue,
                "used '\(name)'"
            )
            XCTAssertEqual(
                dec.remainingFreeInWindow,
                (entry["expected_remaining_free"] as? NSNumber)?.intValue,
                "rem '\(name)'"
            )
            XCTAssertEqual(
                dec.effectiveNowMs,
                (entry["expected_effective_now_ms"] as? NSNumber)?.int64Value,
                "effNow '\(name)'"
            )
            XCTAssertEqual(
                dec.updatedState.lastObservedServerMs,
                (entry["expected_last_server_ms"] as? NSNumber)?.int64Value,
                "srvMs '\(name)'"
            )
            XCTAssertEqual(
                dec.rollbackClamped,
                entry["expected_rollback_clamped"] as? Bool,
                "clamped '\(name)'"
            )
            XCTAssertEqual(
                dec.nextSlotAvailableAtMs,
                (entry["expected_next_slot_ms"] as? NSNumber)?.int64Value,
                "nextSlot '\(name)'"
            )
            XCTAssertFalse(dec.showVisibleMeter, "meter '\(name)'")
            XCTAssertLessThanOrEqual(dec.updatedState.entries.count, 100, "cap '\(name)'")
            if let expFirstTs = (entry["expected_first_entry_immersed_at_ms"] as? NSNumber)?.int64Value {
                XCTAssertEqual(
                    dec.updatedState.entries.first?.immersedAtMs,
                    expFirstTs,
                    "firstTs '\(name)'"
                )
            }
        }
    }

    func testExactCountingMatrixZeroDoubleCountAndZeroFalseChargeVectorsMatch() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["counting_matrix_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 24)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let nowMs = try XCTUnwrap((entry["now_ms"] as? NSNumber)?.int64Value)
            let rawEntries = try XCTUnwrap(entry["initial_entries"] as? [[String: Any]])
            let state = QuotaRingBufferState(
                entries: try Self.parseEntries(rawEntries),
                lastObservedServerMs: nowMs
            )
            let eventRaw = try XCTUnwrap(entry["event"] as? String)
            let req = QuotaEvaluationRequest(
                event: try XCTUnwrap(ImmersionInteractionEvent.fromWireName(eventRaw)),
                itemId: entry["item_id"] as? String,
                deviceNowMs: nowMs,
                serverObservedMs: nowMs
            )
            let dec = ImmersionQuotaCore.evaluate(state: state, request: req)
            XCTAssertEqual(dec.outcome.rawValue, entry["expected_outcome"] as? String, "outcome '\(name)'")
            XCTAssertEqual(dec.reason, entry["expected_reason"] as? String, "reason '\(name)'")
            XCTAssertEqual(
                dec.chargedUnits,
                (entry["expected_charged_units"] as? NSNumber)?.intValue,
                "charged '\(name)'"
            )
            XCTAssertEqual(
                dec.usedInWindow,
                (entry["expected_used_after"] as? NSNumber)?.intValue,
                "used '\(name)'"
            )
            XCTAssertFalse(dec.showVisibleMeter, "meter '\(name)'")
            if let expSurf = entry["expected_surface_recorded"] as? String {
                XCTAssertEqual(
                    dec.updatedState.entries.last?.surface.rawValue,
                    expSurf,
                    "surf '\(name)'"
                )
            }
        }
    }

    func testSilentPauseEntitlementOutageGraceOfflineJwsAndBacklogDrainVectorsMatch() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["silent_pause_and_entitlement_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 26)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let nowMs = try XCTUnwrap((entry["now_ms"] as? NSNumber)?.int64Value)
            let rawEntries = try XCTUnwrap(entry["initial_entries"] as? [[String: Any]])
            let state = QuotaRingBufferState(
                entries: try Self.parseEntries(rawEntries),
                lastObservedServerMs: nowMs,
                pausedBacklogItemIds: try XCTUnwrap(entry["paused_backlog"] as? [String]),
                lastTappedPausedItemId: entry["last_tapped_paused_id"] as? String,
                checkoutDismissedInPauseWave: try XCTUnwrap(entry["dismissed_in_wave"] as? Bool)
            )
            let platformRaw = try XCTUnwrap(entry["platform"] as? String)
            let tierRaw = try XCTUnwrap(entry["backend_tier"] as? String)
            let entCtx = EntitlementEvaluationContext(
                platform: try XCTUnwrap(QuotaClientPlatform.fromWireName(platformRaw)),
                backendTier: try XCTUnwrap(SubscriptionEntitlementTier.fromWireName(tierRaw)),
                backendExpiresAtMs: (entry["backend_expires_at_ms"] as? NSNumber)?.int64Value,
                outageGraceUntilMs: (entry["outage_grace_until_ms"] as? NSNumber)?.int64Value,
                isBackendReachable: try XCTUnwrap(entry["is_backend_reachable"] as? Bool),
                backendExplicitlyRevoked: try XCTUnwrap(entry["backend_revoked"] as? Bool),
                offlineSignedJws: try Self.parseOfflineJws(entry["offline_jws"])
            )
            let op = try XCTUnwrap(entry["op"] as? String)
            if op == "drain_backlog" {
                let visible = try XCTUnwrap(entry["visible_paused_ids"] as? [String])
                let res = ImmersionQuotaCore.unlockAndDrainPausedBacklog(
                    state: state,
                    entitlementContext: entCtx,
                    deviceNowMs: nowMs,
                    serverObservedMs: nowMs,
                    visiblePausedItemIds: visible
                )
                XCTAssertEqual(res.unlocked, entry["expected_unlocked"] as? Bool, "unlocked '\(name)'")
                XCTAssertEqual(res.reason, entry["expected_reason"] as? String, "reason '\(name)'")
                XCTAssertEqual(
                    res.drainedItemIds,
                    entry["expected_drained_ids"] as? [String],
                    "drained '\(name)'"
                )
                XCTAssertEqual(
                    res.updatedState.pausedBacklogItemIds,
                    entry["expected_backlog_after"] as? [String],
                    "after '\(name)'"
                )
            } else {
                let eventRaw = try XCTUnwrap(entry["event"] as? String)
                let req = QuotaEvaluationRequest(
                    event: try XCTUnwrap(ImmersionInteractionEvent.fromWireName(eventRaw)),
                    itemId: entry["item_id"] as? String,
                    deviceNowMs: nowMs,
                    serverObservedMs: nowMs,
                    isExplicitUserIntent: try XCTUnwrap(entry["is_explicit_intent"] as? Bool),
                    bypassPauseWaveSuppression: try XCTUnwrap(entry["bypass_suppression"] as? Bool),
                    entitlement: entCtx
                )
                let dec = ImmersionQuotaCore.evaluate(state: state, request: req)
                XCTAssertEqual(dec.outcome.rawValue, entry["expected_outcome"] as? String, "outcome '\(name)'")
                XCTAssertEqual(dec.reason, entry["expected_reason"] as? String, "reason '\(name)'")
                XCTAssertEqual(
                    dec.shouldPresentCheckoutSheet,
                    entry["expected_present_checkout"] as? Bool,
                    "checkout '\(name)'"
                )
                XCTAssertEqual(
                    dec.showSubtlePausedGlyph,
                    entry["expected_subtle_glyph"] as? Bool,
                    "glyph '\(name)'"
                )
                XCTAssertEqual(
                    dec.showFakeFailureOrMissingModelCopy,
                    entry["expected_fake_error"] as? Bool,
                    "fakeErr '\(name)'"
                )
                XCTAssertEqual(
                    dec.keepReadableInSourceLanguage,
                    entry["expected_keep_source_text"] as? Bool,
                    "srcText '\(name)'"
                )
                XCTAssertEqual(dec.showVisibleMeter, entry["expected_show_meter"] as? Bool, "meter '\(name)'")
                XCTAssertEqual(
                    dec.updatedState.pausedBacklogItemIds,
                    entry["expected_backlog"] as? [String],
                    "backlog '\(name)'"
                )
            }
        }
    }

    func testAllOtherFeaturesFreeForeverAndTrendAdvisorVectorsMatch() throws {
        let root = try Self.loadVectors()
        let freeCases = try XCTUnwrap(root["free_forever_feature_gate_cases"] as? [[String: Any]])
        for entry in freeCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let feat = try XCTUnwrap(
                VipiFreeFeature.fromWireName(XCTUnwrap(entry["feature"] as? String))
            )
            let tier = try XCTUnwrap(
                SubscriptionEntitlementTier.fromWireName(XCTUnwrap(entry["tier"] as? String))
            )
            let used = try XCTUnwrap((entry["used_in_window"] as? NSNumber)?.intValue)
            let dec = ImmersionQuotaCore.evaluateFreeFeatureAccess(
                feature: feat,
                usedInWindow: used,
                tier: tier
            )
            XCTAssertEqual(dec.allowed, entry["expected_allowed"] as? Bool, "allowed '\(name)'")
            XCTAssertEqual(
                dec.gatedByImmersionQuota,
                entry["expected_gated_by_quota"] as? Bool,
                "gated '\(name)'"
            )
            XCTAssertEqual(
                dec.showVisibleMeter,
                entry["expected_show_visible_meter"] as? Bool,
                "meter '\(name)'"
            )
            XCTAssertEqual(dec.reason, entry["expected_reason"] as? String, "reason '\(name)'")
        }

        let trendCases = try XCTUnwrap(root["behavioral_trend_advisor_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(trendCases.count, 24)
        for entry in trendCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let op = try XCTUnwrap(entry["op"] as? String)
            if op == "evaluate_prompt" {
                let rawAggs = try XCTUnwrap(entry["daily_aggregates"] as? [[String: Any]])
                let aggs: [DailyImmersionAggregate] = try rawAggs.map { a in
                    DailyImmersionAggregate(
                        dayIndex: try XCTUnwrap((a["day_index"] as? NSNumber)?.int64Value),
                        immersedCount: try XCTUnwrap((a["immersed_count"] as? NSNumber)?.intValue),
                        audioTapCount: try XCTUnwrap((a["audio_tap_count"] as? NSNumber)?.intValue),
                        holdRevealCount: try XCTUnwrap((a["hold_reveal_count"] as? NSNumber)?.intValue),
                        scriptOrDepthToggleCount: try XCTUnwrap(
                            (a["script_or_depth_toggle_count"] as? NSNumber)?.intValue
                        ),
                        ocrOrBrowserCount: try XCTUnwrap(
                            (a["ocr_or_browser_count"] as? NSNumber)?.intValue
                        ),
                        distinctSurfaceCount: try XCTUnwrap(
                            (a["distinct_surface_count"] as? NSNumber)?.intValue
                        )
                    )
                }
                let stageRaw = try XCTUnwrap(entry["backoff_stage"] as? String)
                let backoff = TrendBackoffState(
                    stage: try XCTUnwrap(TrendBackoffStage.fromWireName(stageRaw)),
                    dismissalCount: try XCTUnwrap((entry["dismissal_count"] as? NSNumber)?.intValue),
                    cooldownUntilMs: (entry["cooldown_until_ms"] as? NSNumber)?.int64Value,
                    permanentlySilenced: try XCTUnwrap(entry["permanently_silenced"] as? Bool),
                    lastPromptShownSessionId: entry["last_prompt_session_id"] as? String
                )
                let platformRaw = try XCTUnwrap(entry["platform"] as? String)
                let ctx = TrendPromptContext(
                    deviceNowMs: try XCTUnwrap((entry["device_now_ms"] as? NSNumber)?.int64Value),
                    serverObservedMs: (entry["server_observed_ms"] as? NSNumber)?.int64Value,
                    lastObservedServerMs: try XCTUnwrap(
                        (entry["last_observed_server_ms"] as? NSNumber)?.int64Value
                    ),
                    accountCreatedAtMs: try XCTUnwrap(
                        (entry["account_created_at_ms"] as? NSNumber)?.int64Value
                    ),
                    currentSessionId: try XCTUnwrap(entry["current_session_id"] as? String),
                    platform: try XCTUnwrap(QuotaClientPlatform.fromWireName(platformRaw)),
                    isSignedIn: try XCTUnwrap(entry["is_signed_in"] as? Bool),
                    isGuest: try XCTUnwrap(entry["is_guest"] as? Bool),
                    hasUnlimitedEntitlement: try XCTUnwrap(
                        entry["has_unlimited_entitlement"] as? Bool
                    ),
                    isCalmIdleBreak: try XCTUnwrap(entry["is_calm_idle_break"] as? Bool),
                    isMidConversation: try XCTUnwrap(entry["is_mid_conversation"] as? Bool),
                    isDowntimeOrAloneTimeActive: try XCTUnwrap(
                        entry["is_downtime_or_alone_time"] as? Bool
                    ),
                    isOnboardingActive: try XCTUnwrap(entry["is_onboarding_active"] as? Bool),
                    isAccountDeletionInProgress: try XCTUnwrap(
                        entry["is_account_deletion_active"] as? Bool
                    ),
                    hasRecentErrorOrFailure: try XCTUnwrap(entry["has_recent_error"] as? Bool)
                )
                let dec = ImmersionTrendAdvisor.evaluateCalmPrompt(
                    dailyAggregates: aggs,
                    backoffState: backoff,
                    context: ctx
                )
                XCTAssertEqual(
                    dec.shouldShowCalmPrompt,
                    entry["expected_should_show"] as? Bool,
                    "show '\(name)'"
                )
                XCTAssertEqual(dec.reason, entry["expected_reason"] as? String, "reason '\(name)'")
                XCTAssertEqual(
                    dec.showVisibleMeter,
                    entry["expected_show_visible_meter"] as? Bool,
                    "meter '\(name)'"
                )
                let m = try XCTUnwrap(entry["expected_metrics"] as? [String: Any])
                XCTAssertEqual(
                    dec.metrics.ema7d,
                    try XCTUnwrap((m["ema_7d"] as? NSNumber)?.doubleValue),
                    accuracy: 1e-6,
                    "ema '\(name)'"
                )
                XCTAssertEqual(
                    dec.metrics.slope,
                    try XCTUnwrap((m["slope"] as? NSNumber)?.doubleValue),
                    accuracy: 1e-6,
                    "slope '\(name)'"
                )
                XCTAssertEqual(
                    dec.metrics.activeDays14d,
                    (m["active_days_14d"] as? NSNumber)?.intValue,
                    "active '\(name)'"
                )
                XCTAssertEqual(
                    dec.metrics.gestureDepth,
                    try XCTUnwrap((m["gesture_depth"] as? NSNumber)?.doubleValue),
                    accuracy: 1e-6,
                    "depth '\(name)'"
                )
                XCTAssertEqual(
                    dec.metrics.peakRatio,
                    try XCTUnwrap((m["peak_ratio"] as? NSNumber)?.doubleValue),
                    accuracy: 1e-6,
                    "peak '\(name)'"
                )
                XCTAssertEqual(
                    dec.metrics.valueScore,
                    try XCTUnwrap((m["value_score"] as? NSNumber)?.doubleValue),
                    accuracy: 1e-6,
                    "score '\(name)'"
                )
            } else {
                let stageRaw = try XCTUnwrap(entry["initial_stage"] as? String)
                let initial = TrendBackoffState(
                    stage: try XCTUnwrap(TrendBackoffStage.fromWireName(stageRaw)),
                    dismissalCount: try XCTUnwrap(
                        (entry["initial_dismissals"] as? NSNumber)?.intValue
                    ),
                    cooldownUntilMs: (entry["initial_cooldown_ms"] as? NSNumber)?.int64Value,
                    permanentlySilenced: try XCTUnwrap(entry["initial_permanently_silenced"] as? Bool)
                )
                let respRaw = try XCTUnwrap(entry["response"] as? String)
                let out = ImmersionTrendAdvisor.recordPromptResponse(
                    backoffState: initial,
                    response: try XCTUnwrap(TrendPromptResponse.fromWireName(respRaw)),
                    effectiveNowMs: try XCTUnwrap((entry["now_ms"] as? NSNumber)?.int64Value),
                    sessionId: try XCTUnwrap(entry["session_id"] as? String)
                )
                XCTAssertEqual(
                    out.opensPrefetchedCheckout,
                    entry["expected_opens_checkout"] as? Bool,
                    "open '\(name)'"
                )
                XCTAssertEqual(
                    out.updatedBackoff.stage.rawValue,
                    entry["expected_stage"] as? String,
                    "stage '\(name)'"
                )
                XCTAssertEqual(
                    out.updatedBackoff.dismissalCount,
                    (entry["expected_dismissals"] as? NSNumber)?.intValue,
                    "cnt '\(name)'"
                )
                XCTAssertEqual(
                    out.updatedBackoff.cooldownUntilMs,
                    (entry["expected_cooldown_ms"] as? NSNumber)?.int64Value,
                    "cd '\(name)'"
                )
                XCTAssertEqual(
                    out.updatedBackoff.permanentlySilenced,
                    entry["expected_permanently_silenced"] as? Bool,
                    "perm '\(name)'"
                )
            }
        }
    }

    func testCheckoutComplianceBackupExclusionErasureAndPersistenceVectorsMatch() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["checkout_backup_and_erasure_cases"] as? [[String: Any]])
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let op = try XCTUnwrap(entry["op"] as? String)
            switch op {
            case "validate_checkout":
                let cand = CheckoutSheetCandidate(
                    productId: try XCTUnwrap(entry["product_id"] as? String),
                    googlePlayBasePlanId: try XCTUnwrap(entry["base_plan_id"] as? String),
                    isProductPrefetched: try XCTUnwrap(entry["is_prefetched"] as? Bool),
                    estimatedOpenLatencyMs: try XCTUnwrap(
                        (entry["latency_ms"] as? NSNumber)?.int64Value
                    ),
                    storefrontLocalizedAnnualPrice: try XCTUnwrap(
                        entry["localized_annual_price"] as? String
                    ),
                    hasFreeTrialOffer: try XCTUnwrap(entry["has_free_trial"] as? Bool),
                    annualFontSizePt: try XCTUnwrap(
                        (entry["annual_font_pt"] as? NSNumber)?.doubleValue
                    ),
                    annualFontWeight: try XCTUnwrap(
                        (entry["annual_font_weight"] as? NSNumber)?.intValue
                    ),
                    monthlyEquivShown: try XCTUnwrap(entry["monthly_equiv_shown"] as? Bool),
                    monthlyEquivFontSizePt: try XCTUnwrap(
                        (entry["monthly_font_pt"] as? NSNumber)?.doubleValue
                    ),
                    monthlyEquivFontWeight: try XCTUnwrap(
                        (entry["monthly_font_weight"] as? NSNumber)?.intValue
                    ),
                    hasRestorePurchasesAction: try XCTUnwrap(entry["has_restore"] as? Bool),
                    hasTermsAndPrivacyLinks: try XCTUnwrap(entry["has_terms_privacy"] as? Bool),
                    hasNotNowDismissAction: try XCTUnwrap(entry["has_not_now"] as? Bool),
                    showsDirectWebBillingLink: try XCTUnwrap(entry["shows_direct_web"] as? Bool),
                    regionPermitsDirectWebBillingLink: try XCTUnwrap(
                        entry["region_permits_direct_web"] as? Bool
                    )
                )
                let res = ImmersionQuotaCore.validateCheckoutSheet(cand)
                XCTAssertEqual(res.valid, entry["expected_valid"] as? Bool, "valid '\(name)'")
                XCTAssertEqual(
                    res.rejectedReason,
                    entry["expected_reason"] as? String,
                    "reason '\(name)'"
                )
            case "backup_filter":
                let excluded = ImmersionQuotaCore.shouldExcludeFromHistoryBackup(
                    vaultKind: try XCTUnwrap(entry["vault_kind"] as? String),
                    recordKey: try XCTUnwrap(entry["record_key"] as? String)
                )
                XCTAssertEqual(excluded, entry["expected_excluded"] as? Bool, "excluded '\(name)'")
            case "erasure":
                let trig = try XCTUnwrap(
                    QuotaErasureTrigger.fromWireName(XCTUnwrap(entry["trigger"] as? String))
                )
                let res = ImmersionQuotaCore.wipeOnAccountErasure(trigger: trig)
                XCTAssertEqual(
                    res.wipedVaultKeys,
                    entry["expected_wiped_keys"] as? [String],
                    "keys '\(name)'"
                )
                XCTAssertTrue(res.clearedState.ringState.entries.isEmpty)
                XCTAssertEqual(res.clearedState.ringState.lastObservedServerMs, 0)
                XCTAssertTrue(res.clearedState.dailyAggregates.isEmpty)
                XCTAssertEqual(res.clearedState.trendBackoff.stage, .none)
            case "persistence_roundtrip":
                let json = try XCTUnwrap(entry["canonical_json"] as? String)
                let dec = ImmersionQuotaCore.decodePersistentStateJson(json)
                XCTAssertEqual(dec.state != nil, entry["expected_valid"] as? Bool)
                XCTAssertNil(dec.errorReason)
                let st = try XCTUnwrap(dec.state)
                XCTAssertEqual(
                    st.ringState.entries.count,
                    (entry["expected_ring_count"] as? NSNumber)?.intValue
                )
                XCTAssertEqual(
                    st.ringState.lastObservedServerMs,
                    (entry["expected_last_server_ms"] as? NSNumber)?.int64Value
                )
                XCTAssertEqual(
                    st.trendBackoff.stage.rawValue,
                    entry["expected_backoff_stage"] as? String
                )
                XCTAssertEqual(ImmersionQuotaCore.encodePersistentStateJson(st), json)
            default:
                XCTFail("Unknown op in '\(name)': \(op)")
            }
        }
    }

    func testCodecErrorBranchesAndEdgeGuardsCovered() {
        XCTAssertNil(ImmersionQuotaCore.sanitizeItemId(nil))
        XCTAssertNil(ImmersionQuotaCore.sanitizeItemId("bad\u{0000}id"))
        XCTAssertNil(ImmersionQuotaCore.sanitizeItemId("bad\u{007F}id"))
        XCTAssertNil(QuotaEvaluationOutcome.fromWireName("unknown"))

        let entries = (1...100).map { idx in
            QuotaRingEntry(
                itemId: "m-\(idx)",
                surface: .chatMessage,
                immersedAtMs: Int64(10_000 + idx)
            )
        }
        let full = QuotaRingBufferState(entries: entries)
        XCTAssertTrue(
            ImmersionQuotaCore.recordPauseCheckoutDismissal(full).checkoutDismissedInPauseWave
        )
        XCTAssertFalse(
            ImmersionQuotaCore.recordPauseCheckoutDismissal(QuotaRingBufferState())
                .checkoutDismissedInPauseWave
        )

        let tapCounted = ImmersionQuotaCore.evaluate(
            state: full,
            request: QuotaEvaluationRequest(
                event: .explicitImmersionIntentOnPaused,
                itemId: "m-1",
                deviceNowMs: 20_000
            )
        )
        XCTAssertEqual(tapCounted.outcome, .allowAlreadyCounted)

        let aggs = (0...9).map { d in
            DailyImmersionAggregate(
                dayIndex: Int64(20_360 + d),
                immersedCount: 45,
                audioTapCount: 8,
                holdRevealCount: 4,
                scriptOrDepthToggleCount: 3,
                ocrOrBrowserCount: 2,
                distinctSurfaceCount: 3
            )
        }
        let baseCtx = TrendPromptContext(
            deviceNowMs: 20_370 * 86_400_000,
            accountCreatedAtMs: 20_350 * 86_400_000,
            currentSessionId: "s-cov"
        )
        let silenced = ImmersionTrendAdvisor.evaluateCalmPrompt(
            dailyAggregates: aggs,
            backoffState: TrendBackoffState(
                stage: .permanentSilence,
                dismissalCount: 4,
                permanentlySilenced: true
            ),
            context: baseCtx
        )
        XCTAssertEqual(silenced.reason, "permanently_silenced")

        let cooldown = ImmersionTrendAdvisor.evaluateCalmPrompt(
            dailyAggregates: aggs,
            backoffState: TrendBackoffState(
                stage: .cooldown7d,
                dismissalCount: 1,
                cooldownUntilMs: baseCtx.deviceNowMs + 60_000
            ),
            context: baseCtx
        )
        XCTAssertEqual(cooldown.reason, "backoff_cooldown_active")

        XCTAssertEqual(
            ImmersionQuotaCore.decodePersistentStateJson("{bad").errorReason,
            "malformed_json"
        )
        XCTAssertEqual(
            ImmersionQuotaCore.decodePersistentStateJson("{}").errorReason,
            "missing_version"
        )
        XCTAssertEqual(
            ImmersionQuotaCore.decodePersistentStateJson("{\"version\":9}").errorReason,
            "unsupported_version"
        )

        // Defense-in-depth: explicit backend revocation MUST defeat even an unexpired verified JWS.
        let revokedOverJws = ImmersionQuotaCore.resolveEntitlement(
            ctx: EntitlementEvaluationContext(
                platform: .ios,
                backendTier: .free,
                isBackendReachable: false,
                backendExplicitlyRevoked: true,
                offlineSignedJws: OfflineSignedJwsEntitlement(
                    signatureVerified: true,
                    productId: ImmersionQuotaPolicy.annualProductId,
                    accountMatchesCurrentUser: true,
                    expiresAtMs: 999_999_999,
                    revokedAtMs: nil
                )
            ),
            effectiveNowMs: 10_000
        )
        XCTAssertFalse(revokedOverJws.hasUnlimitedImmersion)
        XCTAssertEqual(revokedOverJws.resolvedSource, "free_tier")
        XCTAssertEqual(revokedOverJws.reason, "entitlement_revoked")
    }
}
