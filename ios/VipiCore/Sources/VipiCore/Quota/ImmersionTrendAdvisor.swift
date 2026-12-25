import Foundation

public struct DailyImmersionAggregate: Codable, Equatable, Sendable {
    public let dayIndex: Int64
    public let immersedCount: Int
    public let audioTapCount: Int
    public let holdRevealCount: Int
    public let scriptOrDepthToggleCount: Int
    public let ocrOrBrowserCount: Int
    public let distinctSurfaceCount: Int

    public init(
        dayIndex: Int64,
        immersedCount: Int = 0,
        audioTapCount: Int = 0,
        holdRevealCount: Int = 0,
        scriptOrDepthToggleCount: Int = 0,
        ocrOrBrowserCount: Int = 0,
        distinctSurfaceCount: Int = 0
    ) {
        self.dayIndex = dayIndex
        self.immersedCount = immersedCount
        self.audioTapCount = audioTapCount
        self.holdRevealCount = holdRevealCount
        self.scriptOrDepthToggleCount = scriptOrDepthToggleCount
        self.ocrOrBrowserCount = ocrOrBrowserCount
        self.distinctSurfaceCount = distinctSurfaceCount
    }
}

public struct TrendBackoffState: Codable, Equatable, Sendable {
    public let stage: TrendBackoffStage
    public let dismissalCount: Int
    public let cooldownUntilMs: Int64?
    public let permanentlySilenced: Bool
    public let lastPromptShownAtMs: Int64?
    public let lastPromptShownSessionId: String?

    public init(
        stage: TrendBackoffStage = .none,
        dismissalCount: Int = 0,
        cooldownUntilMs: Int64? = nil,
        permanentlySilenced: Bool = false,
        lastPromptShownAtMs: Int64? = nil,
        lastPromptShownSessionId: String? = nil
    ) {
        self.stage = stage
        self.dismissalCount = dismissalCount
        self.cooldownUntilMs = cooldownUntilMs
        self.permanentlySilenced = permanentlySilenced
        self.lastPromptShownAtMs = lastPromptShownAtMs
        self.lastPromptShownSessionId = lastPromptShownSessionId
    }
}

public struct TrendMetricsSnapshot: Equatable, Sendable {
    public let ema7d: Double
    public let slope: Double
    public let activeDays14d: Int
    public let gestureDepth: Double
    public let peakRatio: Double
    public let valueScore: Double

    public init(
        ema7d: Double,
        slope: Double,
        activeDays14d: Int,
        gestureDepth: Double,
        peakRatio: Double,
        valueScore: Double
    ) {
        self.ema7d = ema7d
        self.slope = slope
        self.activeDays14d = activeDays14d
        self.gestureDepth = gestureDepth
        self.peakRatio = peakRatio
        self.valueScore = valueScore
    }
}

public struct TrendPromptContext: Equatable, Sendable {
    public let deviceNowMs: Int64
    public let serverObservedMs: Int64?
    public let lastObservedServerMs: Int64
    public let accountCreatedAtMs: Int64
    public let currentSessionId: String
    public let platform: QuotaClientPlatform
    public let isSignedIn: Bool
    public let isGuest: Bool
    public let hasUnlimitedEntitlement: Bool
    public let isCalmIdleBreak: Bool
    public let isMidConversation: Bool
    public let isDowntimeOrAloneTimeActive: Bool
    public let isOnboardingActive: Bool
    public let isAccountDeletionInProgress: Bool
    public let hasRecentErrorOrFailure: Bool

    public init(
        deviceNowMs: Int64,
        serverObservedMs: Int64? = nil,
        lastObservedServerMs: Int64 = 0,
        accountCreatedAtMs: Int64,
        currentSessionId: String,
        platform: QuotaClientPlatform = .ios,
        isSignedIn: Bool = true,
        isGuest: Bool = false,
        hasUnlimitedEntitlement: Bool = false,
        isCalmIdleBreak: Bool = true,
        isMidConversation: Bool = false,
        isDowntimeOrAloneTimeActive: Bool = false,
        isOnboardingActive: Bool = false,
        isAccountDeletionInProgress: Bool = false,
        hasRecentErrorOrFailure: Bool = false
    ) {
        self.deviceNowMs = deviceNowMs
        self.serverObservedMs = serverObservedMs
        self.lastObservedServerMs = lastObservedServerMs
        self.accountCreatedAtMs = accountCreatedAtMs
        self.currentSessionId = currentSessionId
        self.platform = platform
        self.isSignedIn = isSignedIn
        self.isGuest = isGuest
        self.hasUnlimitedEntitlement = hasUnlimitedEntitlement
        self.isCalmIdleBreak = isCalmIdleBreak
        self.isMidConversation = isMidConversation
        self.isDowntimeOrAloneTimeActive = isDowntimeOrAloneTimeActive
        self.isOnboardingActive = isOnboardingActive
        self.isAccountDeletionInProgress = isAccountDeletionInProgress
        self.hasRecentErrorOrFailure = hasRecentErrorOrFailure
    }
}

public struct TrendPromptDecision: Equatable, Sendable {
    public let shouldShowCalmPrompt: Bool
    public let reason: String
    public let showVisibleMeter: Bool
    public let effectiveNowMs: Int64
    public let metrics: TrendMetricsSnapshot
    public let backoffStage: TrendBackoffStage

    public init(
        shouldShowCalmPrompt: Bool,
        reason: String,
        showVisibleMeter: Bool,
        effectiveNowMs: Int64,
        metrics: TrendMetricsSnapshot,
        backoffStage: TrendBackoffStage
    ) {
        self.shouldShowCalmPrompt = shouldShowCalmPrompt
        self.reason = reason
        self.showVisibleMeter = showVisibleMeter
        self.effectiveNowMs = effectiveNowMs
        self.metrics = metrics
        self.backoffStage = backoffStage
    }
}

public struct TrendPromptResponseOutcome: Equatable, Sendable {
    public let opensPrefetchedCheckout: Bool
    public let updatedBackoff: TrendBackoffState

    public init(opensPrefetchedCheckout: Bool, updatedBackoff: TrendBackoffState) {
        self.opensPrefetchedCheckout = opensPrefetchedCheckout
        self.updatedBackoff = updatedBackoff
    }
}

public struct QuotaPersistentState: Codable, Equatable, Sendable {
    public let version: Int
    public let ringState: QuotaRingBufferState
    public let dailyAggregates: [DailyImmersionAggregate]
    public let trendBackoff: TrendBackoffState

    public init(
        version: Int = ImmersionQuotaPolicy.schemaVersion,
        ringState: QuotaRingBufferState = QuotaRingBufferState(),
        dailyAggregates: [DailyImmersionAggregate] = [],
        trendBackoff: TrendBackoffState = TrendBackoffState()
    ) {
        self.version = version
        self.ringState = ringState
        self.dailyAggregates = dailyAggregates
        self.trendBackoff = trendBackoff
    }
}

public struct QuotaPersistentStateDecodeResult: Equatable, Sendable {
    public let state: QuotaPersistentState?
    public let errorReason: String?

    public init(state: QuotaPersistentState?, errorReason: String?) {
        self.state = state
        self.errorReason = errorReason
    }
}

public struct QuotaErasureResult: Equatable, Sendable {
    public let trigger: QuotaErasureTrigger
    public let wipedVaultKeys: [String]
    public let clearedState: QuotaPersistentState

    public init(
        trigger: QuotaErasureTrigger,
        wipedVaultKeys: [String],
        clearedState: QuotaPersistentState
    ) {
        self.trigger = trigger
        self.wipedVaultKeys = wipedVaultKeys
        self.clearedState = clearedState
    }
}

/// Pure Swift 6.2 local deterministic behavioral trend engagement model (`ImmersionTrendAdvisor`).
public enum ImmersionTrendAdvisor: Sendable {
    public static func pruneHistory(
        dailyAggregates: [DailyImmersionAggregate],
        currentDayIndex: Int64
    ) -> [DailyImmersionAggregate] {
        let minDay = currentDayIndex - Int64(ImmersionQuotaPolicy.maxTrendHistoryDays - 1)
        var merged: [Int64: DailyImmersionAggregate] = [:]
        for agg in dailyAggregates {
            if agg.dayIndex < minDay || agg.dayIndex > currentDayIndex { continue }
            let sanitized = DailyImmersionAggregate(
                dayIndex: agg.dayIndex,
                immersedCount: max(0, agg.immersedCount),
                audioTapCount: max(0, agg.audioTapCount),
                holdRevealCount: max(0, agg.holdRevealCount),
                scriptOrDepthToggleCount: max(0, agg.scriptOrDepthToggleCount),
                ocrOrBrowserCount: max(0, agg.ocrOrBrowserCount),
                distinctSurfaceCount: min(4, max(0, agg.distinctSurfaceCount))
            )
            if let prev = merged[agg.dayIndex] {
                merged[agg.dayIndex] = DailyImmersionAggregate(
                    dayIndex: agg.dayIndex,
                    immersedCount: prev.immersedCount + sanitized.immersedCount,
                    audioTapCount: prev.audioTapCount + sanitized.audioTapCount,
                    holdRevealCount: prev.holdRevealCount + sanitized.holdRevealCount,
                    scriptOrDepthToggleCount: prev.scriptOrDepthToggleCount
                        + sanitized.scriptOrDepthToggleCount,
                    ocrOrBrowserCount: prev.ocrOrBrowserCount + sanitized.ocrOrBrowserCount,
                    distinctSurfaceCount: max(
                        prev.distinctSurfaceCount,
                        sanitized.distinctSurfaceCount
                    )
                )
            } else {
                merged[agg.dayIndex] = sanitized
            }
        }
        return merged.values.sorted { $0.dayIndex < $1.dayIndex }
    }

    public static func computeMetrics(
        dailyAggregates: [DailyImmersionAggregate],
        effectiveNowMs: Int64
    ) -> TrendMetricsSnapshot {
        let currentDay = max(0, effectiveNowMs) / ImmersionQuotaPolicy.rollingWindowMs
        let pruned = pruneHistory(dailyAggregates: dailyAggregates, currentDayIndex: currentDay)
        var byDay: [Int64: DailyImmersionAggregate] = [:]
        for item in pruned { byDay[item.dayIndex] = item }
        let startDay = currentDay - Int64(ImmersionQuotaPolicy.trendWindowDays - 1)

        var counts = [Int](repeating: 0, count: ImmersionQuotaPolicy.trendWindowDays)
        var activeDays = 0
        var maxDailyCount = 0
        var weightedActionsTotal = 0.0

        for idx in 0..<ImmersionQuotaPolicy.trendWindowDays {
            let agg = byDay[startDay + Int64(idx)]
            let c = agg?.immersedCount ?? 0
            counts[idx] = c
            if c > 0 { activeDays += 1 }
            if c > maxDailyCount { maxDailyCount = c }
            if let agg {
                weightedActionsTotal +=
                    1.0 * Double(agg.audioTapCount) + 1.0 * Double(agg.holdRevealCount)
                    + 1.5 * Double(agg.scriptOrDepthToggleCount)
                    + 2.0 * Double(agg.ocrOrBrowserCount)
                    + 0.5 * Double(agg.distinctSurfaceCount)
            }
        }

        var ema = Double(counts[0])
        for idx in 1..<ImmersionQuotaPolicy.trendWindowDays {
            ema =
                ImmersionQuotaPolicy.emaAlpha * Double(counts[idx])
                + (1.0 - ImmersionQuotaPolicy.emaAlpha) * ema
        }

        var prior7Sum = 0.0
        var recent7Sum = 0.0
        for idx in 0..<7 {
            prior7Sum += Double(counts[idx])
            recent7Sum += Double(counts[idx + 7])
        }
        let slope = ((recent7Sum / 7.0) - (prior7Sum / 7.0)) / 7.0
        let gestureDepth = weightedActionsTotal / Double(max(1, activeDays))
        let peakRatio = clamp01(
            Double(maxDailyCount) / Double(ImmersionQuotaPolicy.freeRollingQuotaLimit)
        )

        let normEma = clamp01(ema / ImmersionQuotaPolicy.normCapEma7d)
        let normSlope = clamp01(slope / ImmersionQuotaPolicy.normCapSlope)
        let normActive = clamp01(Double(activeDays) / ImmersionQuotaPolicy.normCapActiveDays14d)
        let normDepth = clamp01(gestureDepth / ImmersionQuotaPolicy.normCapGestureDepth)
        let normPeak = clamp01(peakRatio)

        let valueScore =
            ImmersionQuotaPolicy.weightEma7d * normEma
            + ImmersionQuotaPolicy.weightSlope * normSlope
            + ImmersionQuotaPolicy.weightActiveDays14d * normActive
            + ImmersionQuotaPolicy.weightGestureDepth * normDepth
            + ImmersionQuotaPolicy.weightPeakRatio * normPeak

        return TrendMetricsSnapshot(
            ema7d: ema,
            slope: slope,
            activeDays14d: activeDays,
            gestureDepth: gestureDepth,
            peakRatio: peakRatio,
            valueScore: valueScore
        )
    }

    public static func evaluateCalmPrompt(
        dailyAggregates: [DailyImmersionAggregate],
        backoffState: TrendBackoffState,
        context: TrendPromptContext
    ) -> TrendPromptDecision {
        let clock = ImmersionQuotaCore.resolveEffectiveClock(
            deviceNowMs: context.deviceNowMs,
            serverObservedMs: context.serverObservedMs,
            lastObservedServerMs: context.lastObservedServerMs
        )
        let metrics = computeMetrics(
            dailyAggregates: dailyAggregates,
            effectiveNowMs: clock.effectiveNowMs
        )
        if let blocked = checkContextAndBackoffGates(
            ctx: context,
            backoff: backoffState,
            effectiveNowMs: clock.effectiveNowMs
        ) {
            return TrendPromptDecision(
                shouldShowCalmPrompt: false,
                reason: blocked,
                showVisibleMeter: ImmersionQuotaPolicy.showVisibleMeter,
                effectiveNowMs: clock.effectiveNowMs,
                metrics: metrics,
                backoffStage: backoffState.stage
            )
        }
        if metrics.activeDays14d < ImmersionQuotaPolicy.minActiveDays14dForPrompt {
            return TrendPromptDecision(
                shouldShowCalmPrompt: false,
                reason: "insufficient_active_days",
                showVisibleMeter: ImmersionQuotaPolicy.showVisibleMeter,
                effectiveNowMs: clock.effectiveNowMs,
                metrics: metrics,
                backoffStage: backoffState.stage
            )
        }
        if metrics.valueScore < ImmersionQuotaPolicy.softPromptScoreThreshold {
            return TrendPromptDecision(
                shouldShowCalmPrompt: false,
                reason: "score_below_threshold",
                showVisibleMeter: ImmersionQuotaPolicy.showVisibleMeter,
                effectiveNowMs: clock.effectiveNowMs,
                metrics: metrics,
                backoffStage: backoffState.stage
            )
        }
        return TrendPromptDecision(
            shouldShowCalmPrompt: true,
            reason: "eligible_calm_idle_prompt",
            showVisibleMeter: ImmersionQuotaPolicy.showVisibleMeter,
            effectiveNowMs: clock.effectiveNowMs,
            metrics: metrics,
            backoffStage: backoffState.stage
        )
    }

    public static func recordPromptResponse(
        backoffState: TrendBackoffState,
        response: TrendPromptResponse,
        effectiveNowMs: Int64,
        sessionId: String
    ) -> TrendPromptResponseOutcome {
        let safeNow = max(0, effectiveNowMs)
        let cleanSession = sessionId.trimmingCharacters(in: .whitespacesAndNewlines)
        switch response {
        case .seeUnlimited:
            let next = TrendBackoffState(
                stage: backoffState.stage,
                dismissalCount: backoffState.dismissalCount,
                cooldownUntilMs: backoffState.cooldownUntilMs,
                permanentlySilenced: backoffState.permanentlySilenced,
                lastPromptShownAtMs: safeNow,
                lastPromptShownSessionId: cleanSession
            )
            return TrendPromptResponseOutcome(opensPrefetchedCheckout: true, updatedBackoff: next)
        case .dontAskAgain:
            let next = TrendBackoffState(
                stage: .permanentSilence,
                dismissalCount: backoffState.dismissalCount + 1,
                cooldownUntilMs: nil,
                permanentlySilenced: true,
                lastPromptShownAtMs: safeNow,
                lastPromptShownSessionId: cleanSession
            )
            return TrendPromptResponseOutcome(opensPrefetchedCheckout: false, updatedBackoff: next)
        case .notNow:
            return applyNotNowEscalation(
                backoffState: backoffState,
                safeNow: safeNow,
                cleanSession: cleanSession
            )
        }
    }

    private static func applyNotNowEscalation(
        backoffState: TrendBackoffState,
        safeNow: Int64,
        cleanSession: String
    ) -> TrendPromptResponseOutcome {
        if backoffState.permanentlySilenced || backoffState.stage == .permanentSilence {
            let next = TrendBackoffState(
                stage: .permanentSilence,
                dismissalCount: backoffState.dismissalCount,
                cooldownUntilMs: nil,
                permanentlySilenced: true,
                lastPromptShownAtMs: safeNow,
                lastPromptShownSessionId: cleanSession
            )
            return TrendPromptResponseOutcome(opensPrefetchedCheckout: false, updatedBackoff: next)
        }
        let nextDismissals = backoffState.dismissalCount + 1
        let nextStage: TrendBackoffStage
        let cooldownMs: Int64?
        let perm: Bool
        switch nextDismissals {
        case 1:
            nextStage = .cooldown7d
            cooldownMs = safeNow + ImmersionQuotaPolicy.backoffCooldown1Ms
            perm = false
        case 2:
            nextStage = .cooldown21d
            cooldownMs = safeNow + ImmersionQuotaPolicy.backoffCooldown2Ms
            perm = false
        case 3:
            nextStage = .cooldown45d
            cooldownMs = safeNow + ImmersionQuotaPolicy.backoffCooldown3Ms
            perm = false
        default:
            nextStage = .permanentSilence
            cooldownMs = nil
            perm = true
        }
        let next = TrendBackoffState(
            stage: nextStage,
            dismissalCount: nextDismissals,
            cooldownUntilMs: cooldownMs,
            permanentlySilenced: perm,
            lastPromptShownAtMs: safeNow,
            lastPromptShownSessionId: cleanSession
        )
        return TrendPromptResponseOutcome(opensPrefetchedCheckout: false, updatedBackoff: next)
    }

    private static func checkContextAndBackoffGates(
        ctx: TrendPromptContext,
        backoff: TrendBackoffState,
        effectiveNowMs: Int64
    ) -> String? {
        if !ctx.isSignedIn { return "signed_out" }
        if ctx.isGuest { return "guest_account" }
        if ctx.platform == .desktop { return "desktop_always_free" }
        if ctx.hasUnlimitedEntitlement { return "already_entitled_or_in_grace" }
        if ctx.isOnboardingActive { return "onboarding_active" }
        if ctx.isAccountDeletionInProgress { return "account_deletion_active" }
        if ctx.isMidConversation { return "mid_conversation" }
        if !ctx.isCalmIdleBreak { return "not_calm_idle_break" }
        if ctx.isDowntimeOrAloneTimeActive { return "downtime_or_alone_time" }
        if ctx.hasRecentErrorOrFailure { return "recent_error_cooldown" }
        let accountAgeMs = effectiveNowMs - max(0, ctx.accountCreatedAtMs)
        if accountAgeMs < ImmersionQuotaPolicy.minAccountAgeMs {
            return "account_age_below_minimum"
        }
        if backoff.permanentlySilenced || backoff.stage == .permanentSilence {
            return "permanently_silenced"
        }
        if let until = backoff.cooldownUntilMs, effectiveNowMs < until {
            return "backoff_cooldown_active"
        }
        let sess = ctx.currentSessionId.trimmingCharacters(in: .whitespacesAndNewlines)
        if !sess.isEmpty && backoff.lastPromptShownSessionId == sess {
            return "already_prompted_in_session"
        }
        return nil
    }

    private static func clamp01(_ value: Double) -> Double {
        min(1.0, max(0.0, value))
    }
}
