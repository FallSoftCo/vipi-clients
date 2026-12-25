import Foundation

extension ImmersionQuotaCore {
    public static func resolveEntitlement(
        ctx: EntitlementEvaluationContext,
        effectiveNowMs: Int64
    ) -> EntitlementResolution {
        if ctx.platform == .desktop {
            return EntitlementResolution(
                hasUnlimitedImmersion: true,
                resolvedSource: "desktop",
                reason: "desktop_always_free"
            )
        }
        if let backend = resolveBackendEntitlement(ctx: ctx, effectiveNowMs: effectiveNowMs) {
            return backend
        }
        let (jwsRes, jwsErr) = resolveOfflineJwsEntitlement(
            ctx: ctx,
            effectiveNowMs: effectiveNowMs
        )
        if let jwsRes { return jwsRes }
        let denial = determineFreeOrExpiredReason(
            ctx: ctx,
            effectiveNowMs: effectiveNowMs,
            jwsRejection: jwsErr
        )
        return EntitlementResolution(
            hasUnlimitedImmersion: false,
            resolvedSource: "free_tier",
            reason: denial
        )
    }

    public static func evaluateFreeFeatureAccess(
        feature: VipiFreeFeature,
        usedInWindow: Int,
        tier: SubscriptionEntitlementTier
    ) -> FreeFeatureAccessDecision {
        let detail =
            (usedInWindow >= ImmersionQuotaPolicy.freeRollingQuotaLimit
                && !tier.grantsUnlimitedImmersion)
            ? "always_free_even_when_immersion_paused"
            : "always_free_forever"
        return FreeFeatureAccessDecision(
            feature: feature,
            allowed: true,
            gatedByImmersionQuota: false,
            showVisibleMeter: ImmersionQuotaPolicy.showVisibleMeter,
            reason: detail
        )
    }

    public static func validateCheckoutSheet(
        _ candidate: CheckoutSheetCandidate
    ) -> CheckoutSheetValidationResult {
        if candidate.productId != ImmersionQuotaPolicy.annualProductId {
            return CheckoutSheetValidationResult(valid: false, rejectedReason: "invalid_product_id")
        }
        if candidate.googlePlayBasePlanId != ImmersionQuotaPolicy.googlePlayBasePlanId {
            return CheckoutSheetValidationResult(
                valid: false,
                rejectedReason: "invalid_base_plan_id"
            )
        }
        if candidate.hasFreeTrialOffer {
            return CheckoutSheetValidationResult(
                valid: false,
                rejectedReason: "free_trial_forbidden"
            )
        }
        if !candidate.isProductPrefetched
            || candidate.estimatedOpenLatencyMs < 0
            || candidate.estimatedOpenLatencyMs > ImmersionQuotaPolicy.maxCheckoutLatencyBudgetMs
        {
            return CheckoutSheetValidationResult(
                valid: false,
                rejectedReason: "checkout_latency_or_prefetch_violation"
            )
        }
        if candidate.storefrontLocalizedAnnualPrice
            .trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        {
            return CheckoutSheetValidationResult(
                valid: false,
                rejectedReason: "missing_localized_storefront_price"
            )
        }
        if candidate.monthlyEquivShown
            && (candidate.annualFontSizePt < candidate.monthlyEquivFontSizePt
                || candidate.annualFontWeight < candidate.monthlyEquivFontWeight)
        {
            return CheckoutSheetValidationResult(
                valid: false,
                rejectedReason: "annual_price_not_prominent"
            )
        }
        if !candidate.hasRestorePurchasesAction || !candidate.hasTermsAndPrivacyLinks
            || !candidate.hasNotNowDismissAction
        {
            return CheckoutSheetValidationResult(
                valid: false,
                rejectedReason: "missing_compliance_footer_actions"
            )
        }
        if candidate.showsDirectWebBillingLink && !candidate.regionPermitsDirectWebBillingLink {
            return CheckoutSheetValidationResult(
                valid: false,
                rejectedReason: "direct_web_link_disallowed_in_region"
            )
        }
        return CheckoutSheetValidationResult(valid: true, rejectedReason: nil)
    }

    public static func shouldExcludeFromHistoryBackup(vaultKind: String, recordKey: String) -> Bool {
        let kindNorm = vaultKind.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let keyNorm = recordKey.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if ImmersionQuotaPolicy.localOnlyVaultKinds.contains(kindNorm) { return true }
        if kindNorm.hasPrefix("immersion-quota-") || kindNorm.hasPrefix("immersion-trend-") {
            return true
        }
        if ImmersionQuotaPolicy.localOnlyVaultKeys.contains(keyNorm) { return true }
        return keyNorm.hasPrefix("immersion-quota-") || keyNorm.hasPrefix("immersion-trend-")
            || keyNorm.hasPrefix("immersion-pause-") || keyNorm.hasPrefix("immersion-entitlement-")
    }

    public static func wipeOnAccountErasure(trigger: QuotaErasureTrigger) -> QuotaErasureResult {
        QuotaErasureResult(
            trigger: trigger,
            wipedVaultKeys: ImmersionQuotaPolicy.localOnlyVaultKeys.sorted(),
            clearedState: QuotaPersistentState()
        )
    }

    public static func encodePersistentStateJson(_ state: QuotaPersistentState) -> String {
        QuotaPersistentCodec.encode(state)
    }

    public static func decodePersistentStateJson(
        _ rawJson: String
    ) -> QuotaPersistentStateDecodeResult {
        QuotaPersistentCodec.decode(rawJson)
    }

    private static func resolveBackendEntitlement(
        ctx: EntitlementEvaluationContext,
        effectiveNowMs: Int64
    ) -> EntitlementResolution? {
        guard ctx.backendTier.grantsUnlimitedImmersion, !ctx.backendExplicitlyRevoked else {
            return nil
        }
        if ctx.backendExpiresAtMs == nil || effectiveNowMs < ctx.backendExpiresAtMs! {
            return EntitlementResolution(
                hasUnlimitedImmersion: true,
                resolvedSource: "backend_entitlement",
                reason: "active_entitlement_\(ctx.backendTier.rawValue)"
            )
        }
        if let graceUntil = ctx.outageGraceUntilMs, effectiveNowMs <= graceUntil {
            return EntitlementResolution(
                hasUnlimitedImmersion: true,
                resolvedSource: "outage_grace",
                reason: "outage_grace_72h"
            )
        }
        if let expires = ctx.backendExpiresAtMs, !ctx.isBackendReachable,
            (effectiveNowMs - expires) <= ImmersionQuotaPolicy.outageGraceMs
        {
            return EntitlementResolution(
                hasUnlimitedImmersion: true,
                resolvedSource: "outage_grace",
                reason: "outage_grace_72h"
            )
        }
        return nil
    }

    private static func resolveOfflineJwsEntitlement(
        ctx: EntitlementEvaluationContext,
        effectiveNowMs: Int64
    ) -> (EntitlementResolution?, String?) {
        if ctx.backendExplicitlyRevoked { return (nil, "entitlement_revoked") }
        guard let jws = ctx.offlineSignedJws else { return (nil, nil) }
        let productNorm = jws.productId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if !jws.signatureVerified { return (nil, "jws_signature_invalid") }
        if !jws.accountMatchesCurrentUser { return (nil, "jws_account_mismatch") }
        if jws.revokedAtMs != nil { return (nil, "entitlement_revoked") }
        if !ImmersionQuotaPolicy.allowedUnlimitedProductIds.contains(productNorm) {
            return (nil, "jws_unsupported_product")
        }
        if effectiveNowMs < jws.expiresAtMs {
            let res = EntitlementResolution(
                hasUnlimitedImmersion: true,
                resolvedSource: "offline_signed_jws",
                reason: "offline_signed_jws"
            )
            return (res, nil)
        }
        if !ctx.isBackendReachable
            && (effectiveNowMs - jws.expiresAtMs) <= ImmersionQuotaPolicy.outageGraceMs
        {
            let res = EntitlementResolution(
                hasUnlimitedImmersion: true,
                resolvedSource: "offline_signed_jws_grace",
                reason: "offline_signed_jws_outage_grace"
            )
            return (res, nil)
        }
        return (nil, "jws_expired")
    }

    private static func determineFreeOrExpiredReason(
        ctx: EntitlementEvaluationContext,
        effectiveNowMs: Int64,
        jwsRejection: String?
    ) -> String {
        if ctx.backendExplicitlyRevoked { return "entitlement_revoked" }
        if let jwsRejection { return jwsRejection }
        if let expires = ctx.backendExpiresAtMs, ctx.backendTier.grantsUnlimitedImmersion,
            effectiveNowMs >= expires
        {
            return ctx.isBackendReachable ? "subscription_expired" : "outage_grace_expired"
        }
        return "free_tier_100_per_24h"
    }
}
