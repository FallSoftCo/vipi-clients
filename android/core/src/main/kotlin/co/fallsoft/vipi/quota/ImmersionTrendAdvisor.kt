package co.fallsoft.vipi.quota

/**
 * Pure JVM local deterministic behavioral trend engagement model (`ImmersionTrendAdvisor`).
 *
 * Computes 100% offline numeric signals (`ema_7d`, `slope`, `active_days_14d`, `gesture_depth`,
 * `peak_ratio`, `value_score`) with zero message text, zero peer IDs, and zero cloud telemetry,
 * enforcing calm idle-break gates and escalating anti-nag backoff (`7d -> 21d -> 45d ->
 * permanent`).
 */
object ImmersionTrendAdvisor {
    fun pruneHistory(
        dailyAggregates: List<DailyImmersionAggregate>,
        currentDayIndex: Long,
    ): List<DailyImmersionAggregate> {
        val minDay = currentDayIndex - (ImmersionQuotaPolicy.MAX_TREND_HISTORY_DAYS - 1).toLong()
        val merged = LinkedHashMap<Long, DailyImmersionAggregate>()
        for (agg in dailyAggregates) {
            if (agg.dayIndex < minDay || agg.dayIndex > currentDayIndex) continue
            val sanitized =
                DailyImmersionAggregate(
                    dayIndex = agg.dayIndex,
                    immersedCount = agg.immersedCount.coerceAtLeast(0),
                    audioTapCount = agg.audioTapCount.coerceAtLeast(0),
                    holdRevealCount = agg.holdRevealCount.coerceAtLeast(0),
                    scriptOrDepthToggleCount = agg.scriptOrDepthToggleCount.coerceAtLeast(0),
                    ocrOrBrowserCount = agg.ocrOrBrowserCount.coerceAtLeast(0),
                    distinctSurfaceCount = agg.distinctSurfaceCount.coerceIn(0, 4),
                )
            val prev = merged[agg.dayIndex]
            merged[agg.dayIndex] =
                if (prev == null) sanitized
                else
                    DailyImmersionAggregate(
                        dayIndex = agg.dayIndex,
                        immersedCount = prev.immersedCount + sanitized.immersedCount,
                        audioTapCount = prev.audioTapCount + sanitized.audioTapCount,
                        holdRevealCount = prev.holdRevealCount + sanitized.holdRevealCount,
                        scriptOrDepthToggleCount =
                            prev.scriptOrDepthToggleCount + sanitized.scriptOrDepthToggleCount,
                        ocrOrBrowserCount = prev.ocrOrBrowserCount + sanitized.ocrOrBrowserCount,
                        distinctSurfaceCount =
                            maxOf(prev.distinctSurfaceCount, sanitized.distinctSurfaceCount),
                    )
        }
        return merged.values.sortedBy { it.dayIndex }
    }

    fun computeMetrics(
        dailyAggregates: List<DailyImmersionAggregate>,
        effectiveNowMs: Long,
    ): TrendMetricsSnapshot {
        val currentDay = effectiveNowMs.coerceAtLeast(0L) / ImmersionQuotaPolicy.ROLLING_WINDOW_MS
        val pruned = pruneHistory(dailyAggregates, currentDay)
        val byDay = pruned.associateBy { it.dayIndex }
        val startDay = currentDay - (ImmersionQuotaPolicy.TREND_WINDOW_DAYS - 1).toLong()

        val counts = IntArray(ImmersionQuotaPolicy.TREND_WINDOW_DAYS)
        var activeDays = 0
        var maxDailyCount = 0
        var weightedActionsTotal = 0.0

        for (i in 0 until ImmersionQuotaPolicy.TREND_WINDOW_DAYS) {
            val agg = byDay[startDay + i.toLong()]
            val c = agg?.immersedCount ?: 0
            counts[i] = c
            if (c > 0) activeDays += 1
            if (c > maxDailyCount) maxDailyCount = c
            if (agg != null) {
                weightedActionsTotal +=
                    1.0 * agg.audioTapCount.toDouble() +
                        1.0 * agg.holdRevealCount.toDouble() +
                        1.5 * agg.scriptOrDepthToggleCount.toDouble() +
                        2.0 * agg.ocrOrBrowserCount.toDouble() +
                        0.5 * agg.distinctSurfaceCount.toDouble()
            }
        }

        var ema = counts[0].toDouble()
        for (i in 1 until ImmersionQuotaPolicy.TREND_WINDOW_DAYS) {
            ema =
                ImmersionQuotaPolicy.EMA_ALPHA * counts[i].toDouble() +
                    (1.0 - ImmersionQuotaPolicy.EMA_ALPHA) * ema
        }

        var prior7Sum = 0.0
        var recent7Sum = 0.0
        for (i in 0 until 7) {
            prior7Sum += counts[i].toDouble()
            recent7Sum += counts[i + 7].toDouble()
        }
        val slope = ((recent7Sum / 7.0) - (prior7Sum / 7.0)) / 7.0
        val gestureDepth = weightedActionsTotal / maxOf(1, activeDays).toDouble()
        val peakRatio =
            (maxDailyCount.toDouble() / ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT.toDouble())
                .coerceIn(0.0, 1.0)

        val normEma = (ema / ImmersionQuotaPolicy.NORM_CAP_EMA_7D).coerceIn(0.0, 1.0)
        val normSlope = (slope / ImmersionQuotaPolicy.NORM_CAP_SLOPE).coerceIn(0.0, 1.0)
        val normActive =
            (activeDays.toDouble() / ImmersionQuotaPolicy.NORM_CAP_ACTIVE_DAYS_14D).coerceIn(
                0.0,
                1.0,
            )
        val normDepth =
            (gestureDepth / ImmersionQuotaPolicy.NORM_CAP_GESTURE_DEPTH).coerceIn(0.0, 1.0)
        val normPeak = peakRatio.coerceIn(0.0, 1.0)

        val valueScore =
            ImmersionQuotaPolicy.WEIGHT_EMA_7D * normEma +
                ImmersionQuotaPolicy.WEIGHT_SLOPE * normSlope +
                ImmersionQuotaPolicy.WEIGHT_ACTIVE_DAYS_14D * normActive +
                ImmersionQuotaPolicy.WEIGHT_GESTURE_DEPTH * normDepth +
                ImmersionQuotaPolicy.WEIGHT_PEAK_RATIO * normPeak

        return TrendMetricsSnapshot(
            ema7d = ema,
            slope = slope,
            activeDays14d = activeDays,
            gestureDepth = gestureDepth,
            peakRatio = peakRatio,
            valueScore = valueScore,
        )
    }

    fun evaluateCalmPrompt(
        dailyAggregates: List<DailyImmersionAggregate>,
        backoffState: TrendBackoffState,
        context: TrendPromptContext,
    ): TrendPromptDecision {
        val clock =
            ImmersionQuotaCore.resolveEffectiveClock(
                deviceNowMs = context.deviceNowMs,
                serverObservedMs = context.serverObservedMs,
                lastObservedServerMs = context.lastObservedServerMs,
            )
        val metrics = computeMetrics(dailyAggregates, clock.effectiveNowMs)
        checkContextAndBackoffGates(context, backoffState, clock.effectiveNowMs)?.let { blocked ->
            return TrendPromptDecision(
                shouldShowCalmPrompt = false,
                reason = blocked,
                showVisibleMeter = ImmersionQuotaPolicy.SHOW_VISIBLE_METER,
                effectiveNowMs = clock.effectiveNowMs,
                metrics = metrics,
                backoffStage = backoffState.stage,
            )
        }
        if (metrics.activeDays14d < ImmersionQuotaPolicy.MIN_ACTIVE_DAYS_14D_FOR_PROMPT) {
            return TrendPromptDecision(
                shouldShowCalmPrompt = false,
                reason = "insufficient_active_days",
                showVisibleMeter = ImmersionQuotaPolicy.SHOW_VISIBLE_METER,
                effectiveNowMs = clock.effectiveNowMs,
                metrics = metrics,
                backoffStage = backoffState.stage,
            )
        }
        if (metrics.valueScore < ImmersionQuotaPolicy.SOFT_PROMPT_SCORE_THRESHOLD) {
            return TrendPromptDecision(
                shouldShowCalmPrompt = false,
                reason = "score_below_threshold",
                showVisibleMeter = ImmersionQuotaPolicy.SHOW_VISIBLE_METER,
                effectiveNowMs = clock.effectiveNowMs,
                metrics = metrics,
                backoffStage = backoffState.stage,
            )
        }
        return TrendPromptDecision(
            shouldShowCalmPrompt = true,
            reason = "eligible_calm_idle_prompt",
            showVisibleMeter = ImmersionQuotaPolicy.SHOW_VISIBLE_METER,
            effectiveNowMs = clock.effectiveNowMs,
            metrics = metrics,
            backoffStage = backoffState.stage,
        )
    }

    fun recordPromptResponse(
        backoffState: TrendBackoffState,
        response: TrendPromptResponse,
        effectiveNowMs: Long,
        sessionId: String,
    ): TrendPromptResponseOutcome {
        val safeNow = effectiveNowMs.coerceAtLeast(0L)
        val cleanSession = sessionId.trim()
        return when (response) {
            TrendPromptResponse.SEE_UNLIMITED ->
                TrendPromptResponseOutcome(
                    opensPrefetchedCheckout = true,
                    updatedBackoff =
                        backoffState.copy(
                            lastPromptShownAtMs = safeNow,
                            lastPromptShownSessionId = cleanSession,
                        ),
                )
            TrendPromptResponse.DONT_ASK_AGAIN ->
                TrendPromptResponseOutcome(
                    opensPrefetchedCheckout = false,
                    updatedBackoff =
                        TrendBackoffState(
                            stage = TrendBackoffStage.PERMANENT_SILENCE,
                            dismissalCount = backoffState.dismissalCount + 1,
                            cooldownUntilMs = null,
                            permanentlySilenced = true,
                            lastPromptShownAtMs = safeNow,
                            lastPromptShownSessionId = cleanSession,
                        ),
                )
            TrendPromptResponse.NOT_NOW -> {
                if (
                    backoffState.permanentlySilenced ||
                        backoffState.stage == TrendBackoffStage.PERMANENT_SILENCE
                ) {
                    TrendPromptResponseOutcome(
                        opensPrefetchedCheckout = false,
                        updatedBackoff =
                            backoffState.copy(
                                stage = TrendBackoffStage.PERMANENT_SILENCE,
                                cooldownUntilMs = null,
                                permanentlySilenced = true,
                                lastPromptShownAtMs = safeNow,
                                lastPromptShownSessionId = cleanSession,
                            ),
                    )
                } else {
                    val nextDismissals = backoffState.dismissalCount + 1
                    val (nextStage, cooldownMs, perm) =
                        when (nextDismissals) {
                            1 ->
                                Triple(
                                    TrendBackoffStage.COOLDOWN_7D,
                                    safeNow + ImmersionQuotaPolicy.BACKOFF_COOLDOWN_1_MS,
                                    false,
                                )
                            2 ->
                                Triple(
                                    TrendBackoffStage.COOLDOWN_21D,
                                    safeNow + ImmersionQuotaPolicy.BACKOFF_COOLDOWN_2_MS,
                                    false,
                                )
                            3 ->
                                Triple(
                                    TrendBackoffStage.COOLDOWN_45D,
                                    safeNow + ImmersionQuotaPolicy.BACKOFF_COOLDOWN_3_MS,
                                    false,
                                )
                            else -> Triple(TrendBackoffStage.PERMANENT_SILENCE, null, true)
                        }
                    TrendPromptResponseOutcome(
                        opensPrefetchedCheckout = false,
                        updatedBackoff =
                            TrendBackoffState(
                                stage = nextStage,
                                dismissalCount = nextDismissals,
                                cooldownUntilMs = cooldownMs,
                                permanentlySilenced = perm,
                                lastPromptShownAtMs = safeNow,
                                lastPromptShownSessionId = cleanSession,
                            ),
                    )
                }
            }
        }
    }

    private fun checkContextAndBackoffGates(
        ctx: TrendPromptContext,
        backoff: TrendBackoffState,
        effectiveNowMs: Long,
    ): String? {
        if (!ctx.isSignedIn) return "signed_out"
        if (ctx.isGuest) return "guest_account"
        if (ctx.platform == QuotaClientPlatform.DESKTOP) return "desktop_always_free"
        if (ctx.hasUnlimitedEntitlement) return "already_entitled_or_in_grace"
        if (ctx.isOnboardingActive) return "onboarding_active"
        if (ctx.isAccountDeletionInProgress) return "account_deletion_active"
        if (ctx.isMidConversation) return "mid_conversation"
        if (!ctx.isCalmIdleBreak) return "not_calm_idle_break"
        if (ctx.isDowntimeOrAloneTimeActive) return "downtime_or_alone_time"
        if (ctx.hasRecentErrorOrFailure) return "recent_error_cooldown"
        val accountAgeMs = effectiveNowMs - ctx.accountCreatedAtMs.coerceAtLeast(0L)
        if (accountAgeMs < ImmersionQuotaPolicy.MIN_ACCOUNT_AGE_MS) {
            return "account_age_below_minimum"
        }
        if (backoff.permanentlySilenced || backoff.stage == TrendBackoffStage.PERMANENT_SILENCE) {
            return "permanently_silenced"
        }
        if (backoff.cooldownUntilMs != null && effectiveNowMs < backoff.cooldownUntilMs) {
            return "backoff_cooldown_active"
        }
        val sess = ctx.currentSessionId.trim()
        if (sess.isNotEmpty() && backoff.lastPromptShownSessionId == sess) {
            return "already_prompted_in_session"
        }
        return null
    }
}
