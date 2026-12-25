package co.fallsoft.vipi.quota

import java.util.Locale

/**
 * Pure JVM rolling-24h (`<= 100`) unique-ID immersion ring buffer, monotonic `ServerClock` rollback
 * guard, silent hard-pause & instant backlog unlock engine, entitlement resolver, `<30s` checkout
 * sheet validator, and `.vipihistory` / `AccountDeletion` storage hygiene.
 */
object ImmersionQuotaCore {
    fun resolveEffectiveClock(
        deviceNowMs: Long,
        serverObservedMs: Long?,
        lastObservedServerMs: Long,
        existingEntries: List<QuotaRingEntry> = emptyList(),
    ): EffectiveQuotaClock {
        val observed = (serverObservedMs ?: 0L).coerceAtLeast(0L)
        val highWater = maxOf(0L, lastObservedServerMs, observed)
        val safeDevice = deviceNowMs.coerceAtLeast(0L)
        val effectiveNow = maxOf(safeDevice, highWater)
        val belowEntry = existingEntries.any { safeDevice < it.immersedAtMs }
        val clamped = (deviceNowMs < highWater) || belowEntry
        return EffectiveQuotaClock(effectiveNow, highWater, clamped)
    }

    fun sanitizeItemId(raw: String?): String? {
        val trimmed = raw?.trim() ?: return null
        if (trimmed.isEmpty() || trimmed.length > ImmersionQuotaPolicy.MAX_ITEM_ID_LENGTH) {
            return null
        }
        return if (trimmed.any { it.code < 0x20 || it.code == 0x7F }) null else trimmed
    }

    fun normalizeRingBuffer(
        state: QuotaRingBufferState,
        deviceNowMs: Long,
        serverObservedMs: Long? = null,
    ): Pair<QuotaRingBufferState, EffectiveQuotaClock> {
        val clock =
            resolveEffectiveClock(
                deviceNowMs = deviceNowMs,
                serverObservedMs = serverObservedMs,
                lastObservedServerMs = state.lastObservedServerMs,
                existingEntries = state.entries,
            )
        val deduped = LinkedHashMap<String, QuotaRingEntry>()
        for (entry in state.entries) {
            val cleanId = sanitizeItemId(entry.itemId) ?: continue
            if (entry.immersedAtMs < 0L || isEntryExpired(entry, clock.effectiveNowMs)) continue
            val existing = deduped[cleanId]
            if (existing == null || entry.immersedAtMs < existing.immersedAtMs) {
                deduped[cleanId] = entry.copy(itemId = cleanId)
            }
        }
        val activeList =
            deduped.values.toList().let { list ->
                if (list.size <= ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT) list
                else
                    list
                        .sortedBy { it.immersedAtMs }
                        .takeLast(ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT)
            }
        val activeIds = activeList.mapTo(HashSet()) { it.itemId }
        val cleanBacklog =
            state.pausedBacklogItemIds
                .mapNotNull(::sanitizeItemId)
                .filterNot { it in activeIds }
                .distinct()
                .take(ImmersionQuotaPolicy.MAX_PAUSED_BACKLOG_ITEMS)
        val stillAtCap = activeList.size >= ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT
        val dismissedFlag = stillAtCap && state.checkoutDismissedInPauseWave
        val cleanTapped =
            sanitizeItemId(state.lastTappedPausedItemId)?.takeIf { it !in activeIds && stillAtCap }
        val normalized =
            QuotaRingBufferState(
                entries = activeList,
                lastObservedServerMs = clock.updatedLastObservedServerMs,
                pausedBacklogItemIds = cleanBacklog,
                lastTappedPausedItemId = cleanTapped,
                checkoutDismissedInPauseWave = dismissedFlag,
            )
        return normalized to clock
    }

    fun resolveEntitlement(
        ctx: EntitlementEvaluationContext,
        effectiveNowMs: Long,
    ): EntitlementResolution {
        if (ctx.platform == QuotaClientPlatform.DESKTOP) {
            return EntitlementResolution(true, "desktop", "desktop_always_free")
        }
        resolveBackendEntitlement(ctx, effectiveNowMs)?.let {
            return it
        }
        val jwsOutcome = resolveOfflineJwsEntitlement(ctx, effectiveNowMs)
        if (jwsOutcome.first != null) return jwsOutcome.first!!
        val denialReason = determineFreeOrExpiredReason(ctx, effectiveNowMs, jwsOutcome.second)
        return EntitlementResolution(false, "free_tier", denialReason)
    }

    fun evaluate(
        state: QuotaRingBufferState,
        request: QuotaEvaluationRequest,
    ): QuotaEvaluationDecision {
        val (normalized, clock) =
            normalizeRingBuffer(state, request.deviceNowMs, request.serverObservedMs)
        evaluateFailureOrExemptEvent(normalized, clock, request.event)?.let {
            return it
        }
        val entitlement = resolveEntitlement(request.entitlement, clock.effectiveNowMs)
        if (entitlement.hasUnlimitedImmersion) {
            val clearedPause =
                normalized.copy(
                    pausedBacklogItemIds = emptyList(),
                    lastTappedPausedItemId = null,
                    checkoutDismissedInPauseWave = false,
                )
            return buildDecision(
                outcome = QuotaEvaluationOutcome.ALLOW_UNLIMITED_ENTITLED,
                reason = entitlement.reason,
                chargedUnits = 0,
                clock = clock,
                state = clearedPause,
                shouldPresentCheckout = false,
                showPausedGlyph = false,
                keepSourceText = false,
            )
        }
        if (request.event == ImmersionInteractionEvent.EXPLICIT_IMMERSION_INTENT_ON_PAUSED) {
            return evaluateExplicitIntentOnPaused(normalized, clock, request)
        }
        val surface = checkNotNull(request.event.countableSurface)
        return evaluateCountableAttempt(normalized, clock, surface, request)
    }

    fun recordPauseCheckoutDismissal(state: QuotaRingBufferState): QuotaRingBufferState =
        state.copy(
            checkoutDismissedInPauseWave =
                state.entries.size >= ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT
        )

    fun unlockAndDrainPausedBacklog(
        state: QuotaRingBufferState,
        entitlementContext: EntitlementEvaluationContext,
        deviceNowMs: Long,
        serverObservedMs: Long? = null,
        visiblePausedItemIds: List<String> = emptyList(),
    ): QuotaBacklogUnlockResult {
        val (normalized, clock) = normalizeRingBuffer(state, deviceNowMs, serverObservedMs)
        val resolution = resolveEntitlement(entitlementContext, clock.effectiveNowMs)
        if (!resolution.hasUnlimitedImmersion) {
            return QuotaBacklogUnlockResult(false, resolution.reason, emptyList(), normalized)
        }
        val ordered = LinkedHashSet<String>()
        normalized.lastTappedPausedItemId?.let(ordered::add)
        visiblePausedItemIds.mapNotNull(::sanitizeItemId).forEach(ordered::add)
        normalized.pausedBacklogItemIds.forEach(ordered::add)
        val cleared =
            normalized.copy(
                pausedBacklogItemIds = emptyList(),
                lastTappedPausedItemId = null,
                checkoutDismissedInPauseWave = false,
            )
        return QuotaBacklogUnlockResult(true, resolution.reason, ordered.toList(), cleared)
    }

    fun evaluateFreeFeatureAccess(
        feature: VipiFreeFeature,
        usedInWindow: Int,
        tier: SubscriptionEntitlementTier,
    ): FreeFeatureAccessDecision {
        val detail =
            if (
                usedInWindow >= ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT &&
                    !tier.grantsUnlimitedImmersion
            ) {
                "always_free_even_when_immersion_paused"
            } else {
                "always_free_forever"
            }
        return FreeFeatureAccessDecision(
            feature = feature,
            allowed = true,
            gatedByImmersionQuota = false,
            showVisibleMeter = ImmersionQuotaPolicy.SHOW_VISIBLE_METER,
            reason = detail,
        )
    }

    fun validateCheckoutSheet(candidate: CheckoutSheetCandidate): CheckoutSheetValidationResult =
        when {
            candidate.productId != ImmersionQuotaPolicy.ANNUAL_PRODUCT_ID ->
                CheckoutSheetValidationResult(false, "invalid_product_id")
            candidate.googlePlayBasePlanId != ImmersionQuotaPolicy.GOOGLE_PLAY_BASE_PLAN_ID ->
                CheckoutSheetValidationResult(false, "invalid_base_plan_id")
            candidate.hasFreeTrialOffer ->
                CheckoutSheetValidationResult(false, "free_trial_forbidden")
            !candidate.isProductPrefetched ||
                candidate.estimatedOpenLatencyMs < 0L ||
                candidate.estimatedOpenLatencyMs >
                    ImmersionQuotaPolicy.MAX_CHECKOUT_LATENCY_BUDGET_MS ->
                CheckoutSheetValidationResult(false, "checkout_latency_or_prefetch_violation")
            candidate.storefrontLocalizedAnnualPrice.trim().isEmpty() ->
                CheckoutSheetValidationResult(false, "missing_localized_storefront_price")
            candidate.monthlyEquivShown &&
                (candidate.annualFontSizePt < candidate.monthlyEquivFontSizePt ||
                    candidate.annualFontWeight < candidate.monthlyEquivFontWeight) ->
                CheckoutSheetValidationResult(false, "annual_price_not_prominent")
            !candidate.hasRestorePurchasesAction ||
                !candidate.hasTermsAndPrivacyLinks ||
                !candidate.hasNotNowDismissAction ->
                CheckoutSheetValidationResult(false, "missing_compliance_footer_actions")
            candidate.showsDirectWebBillingLink && !candidate.regionPermitsDirectWebBillingLink ->
                CheckoutSheetValidationResult(false, "direct_web_link_disallowed_in_region")
            else -> CheckoutSheetValidationResult(true, null)
        }

    fun shouldExcludeFromHistoryBackup(vaultKind: String, recordKey: String): Boolean {
        val kindNorm = vaultKind.trim().lowercase(Locale.ROOT)
        val keyNorm = recordKey.trim().lowercase(Locale.ROOT)
        if (kindNorm in ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KINDS) return true
        if (kindNorm.startsWith("immersion-quota-") || kindNorm.startsWith("immersion-trend-")) {
            return true
        }
        if (keyNorm in ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KEYS) return true
        return keyNorm.startsWith("immersion-quota-") ||
            keyNorm.startsWith("immersion-trend-") ||
            keyNorm.startsWith("immersion-pause-") ||
            keyNorm.startsWith("immersion-entitlement-")
    }

    fun wipeOnAccountErasure(trigger: QuotaErasureTrigger): QuotaErasureResult =
        QuotaErasureResult(
            trigger = trigger,
            wipedVaultKeys = ImmersionQuotaPolicy.LOCAL_ONLY_VAULT_KEYS.sorted(),
            clearedState = QuotaPersistentState(),
        )

    fun encodePersistentStateJson(state: QuotaPersistentState): String =
        QuotaPersistentCodec.encode(state)

    fun decodePersistentStateJson(rawJson: String): QuotaPersistentStateDecodeResult =
        QuotaPersistentCodec.decode(rawJson)

    private fun isEntryExpired(entry: QuotaRingEntry, effectiveNowMs: Long): Boolean =
        effectiveNowMs >= entry.immersedAtMs &&
            (effectiveNowMs - entry.immersedAtMs) >= ImmersionQuotaPolicy.ROLLING_WINDOW_MS

    private fun nextSlotAvailableMs(entries: List<QuotaRingEntry>): Long? {
        if (entries.size < ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT) return null
        val oldest = entries.minOfOrNull { it.immersedAtMs } ?: return null
        return oldest + ImmersionQuotaPolicy.ROLLING_WINDOW_MS
    }

    private fun resolveBackendEntitlement(
        ctx: EntitlementEvaluationContext,
        effectiveNowMs: Long,
    ): EntitlementResolution? {
        if (!ctx.backendTier.grantsUnlimitedImmersion || ctx.backendExplicitlyRevoked) return null
        val expires = ctx.backendExpiresAtMs
        if (expires == null || effectiveNowMs < expires) {
            return EntitlementResolution(
                true,
                "backend_entitlement",
                "active_entitlement_${ctx.backendTier.wireName}",
            )
        }
        if (ctx.outageGraceUntilMs != null && effectiveNowMs <= ctx.outageGraceUntilMs) {
            return EntitlementResolution(true, "outage_grace", "outage_grace_72h")
        }
        if (
            !ctx.isBackendReachable &&
                (effectiveNowMs - expires) <= ImmersionQuotaPolicy.OUTAGE_GRACE_MS
        ) {
            return EntitlementResolution(true, "outage_grace", "outage_grace_72h")
        }
        return null
    }

    private fun resolveOfflineJwsEntitlement(
        ctx: EntitlementEvaluationContext,
        effectiveNowMs: Long,
    ): Pair<EntitlementResolution?, String?> {
        if (ctx.backendExplicitlyRevoked) return null to "entitlement_revoked"
        val jws = ctx.offlineSignedJws ?: return null to null
        val productNorm = jws.productId.trim().lowercase(Locale.ROOT)
        return when {
            !jws.signatureVerified -> null to "jws_signature_invalid"
            !jws.accountMatchesCurrentUser -> null to "jws_account_mismatch"
            jws.revokedAtMs != null -> null to "entitlement_revoked"
            productNorm !in ImmersionQuotaPolicy.ALLOWED_UNLIMITED_PRODUCT_IDS ->
                null to "jws_unsupported_product"
            effectiveNowMs < jws.expiresAtMs ->
                EntitlementResolution(true, "offline_signed_jws", "offline_signed_jws") to null
            !ctx.isBackendReachable &&
                (effectiveNowMs - jws.expiresAtMs) <= ImmersionQuotaPolicy.OUTAGE_GRACE_MS ->
                EntitlementResolution(
                    true,
                    "offline_signed_jws_grace",
                    "offline_signed_jws_outage_grace",
                ) to null
            else -> null to "jws_expired"
        }
    }

    private fun determineFreeOrExpiredReason(
        ctx: EntitlementEvaluationContext,
        effectiveNowMs: Long,
        jwsRejection: String?,
    ): String {
        if (ctx.backendExplicitlyRevoked) return "entitlement_revoked"
        if (jwsRejection != null) return jwsRejection
        val expires = ctx.backendExpiresAtMs
        if (
            ctx.backendTier.grantsUnlimitedImmersion && expires != null && effectiveNowMs >= expires
        ) {
            return if (!ctx.isBackendReachable) "outage_grace_expired" else "subscription_expired"
        }
        return "free_tier_100_per_24h"
    }

    private fun evaluateFailureOrExemptEvent(
        state: QuotaRingBufferState,
        clock: EffectiveQuotaClock,
        event: ImmersionInteractionEvent,
    ): QuotaEvaluationDecision? {
        if (
            event == ImmersionInteractionEvent.MISSING_OFFLINE_MODEL ||
                event == ImmersionInteractionEvent.TRANSLATION_FAILURE
        ) {
            return buildDecision(
                outcome = QuotaEvaluationOutcome.HONEST_MODEL_OR_FAILURE_NOTICE,
                reason = event.wireName,
                chargedUnits = 0,
                clock = clock,
                state = state,
                shouldPresentCheckout = false,
                showPausedGlyph = false,
                keepSourceText = true,
            )
        }
        val exemptReason =
            when (event) {
                ImmersionInteractionEvent.RERENDER_EXISTING -> "exempt_rerender_existing"
                ImmersionInteractionEvent.AUDIO_PLAYBACK_TAP -> "exempt_audio_playback"
                ImmersionInteractionEvent.PRONUNCIATION_TAP -> "exempt_pronunciation_tap"
                ImmersionInteractionEvent.HOLD_TO_REVEAL_NATIVE -> "exempt_hold_to_reveal"
                ImmersionInteractionEvent.SCRIPT_ROMANIZATION_TOGGLE -> "exempt_script_toggle"
                ImmersionInteractionEvent.SHALLOW_DEEP_TOGGLE_EXISTING ->
                    "exempt_shallow_deep_toggle"
                ImmersionInteractionEvent.LIVE_COMPOSER_LENS_PREVIEW -> "exempt_live_composer_lens"
                ImmersionInteractionEvent.CANNED_ME_PROMPT_OR_RECEIPT -> "exempt_canned_me_prompt"
                ImmersionInteractionEvent.ALREADY_IN_TARGET_LANGUAGE ->
                    "exempt_already_target_language"
                ImmersionInteractionEvent.HISTORY_IMPORT_OR_SCROLL ->
                    "exempt_history_import_or_scroll"
                ImmersionInteractionEvent.GRAMMAR_ZOOM_EXISTING_OR_RESTING -> "exempt_grammar_zoom"
                else -> null
            } ?: return null
        return buildDecision(
            outcome = QuotaEvaluationOutcome.ALLOW_FREE_EXEMPT,
            reason = exemptReason,
            chargedUnits = 0,
            clock = clock,
            state = state,
            shouldPresentCheckout = false,
            showPausedGlyph = false,
            keepSourceText = false,
        )
    }

    private fun evaluateExplicitIntentOnPaused(
        state: QuotaRingBufferState,
        clock: EffectiveQuotaClock,
        request: QuotaEvaluationRequest,
    ): QuotaEvaluationDecision {
        val cleanId = sanitizeItemId(request.itemId)
        if (cleanId != null && state.entries.any { it.itemId == cleanId }) {
            return buildDecision(
                outcome = QuotaEvaluationOutcome.ALLOW_ALREADY_COUNTED,
                reason = "already_counted_in_window",
                chargedUnits = 0,
                clock = clock,
                state = state,
                shouldPresentCheckout = false,
                showPausedGlyph = false,
                keepSourceText = false,
            )
        }
        if (cleanId != null && state.entries.size < ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT) {
            val appended =
                state.entries +
                    QuotaRingEntry(
                        cleanId,
                        ImmersionCountableSurface.CHAT_MESSAGE,
                        clock.effectiveNowMs,
                    )
            val nextState =
                state.copy(
                    entries = appended,
                    pausedBacklogItemIds = state.pausedBacklogItemIds.filterNot { it == cleanId },
                    lastTappedPausedItemId = null,
                )
            return buildDecision(
                outcome = QuotaEvaluationOutcome.ALLOW_AND_COUNT,
                reason = "reopened_slot_counted_on_tap",
                chargedUnits = 1,
                clock = clock,
                state = nextState,
                shouldPresentCheckout = false,
                showPausedGlyph = false,
                keepSourceText = false,
            )
        }
        return buildPausedOrCheckoutDecision(
            state = state,
            clock = clock,
            cleanId = cleanId,
            explicitPull = true,
            bypassSuppression = request.bypassPauseWaveSuppression,
        )
    }

    private fun evaluateCountableAttempt(
        state: QuotaRingBufferState,
        clock: EffectiveQuotaClock,
        surface: ImmersionCountableSurface,
        request: QuotaEvaluationRequest,
    ): QuotaEvaluationDecision {
        val cleanId =
            sanitizeItemId(request.itemId)
                ?: return buildDecision(
                    outcome = QuotaEvaluationOutcome.HONEST_MODEL_OR_FAILURE_NOTICE,
                    reason = "invalid_item_id",
                    chargedUnits = 0,
                    clock = clock,
                    state = state,
                    shouldPresentCheckout = false,
                    showPausedGlyph = false,
                    keepSourceText = true,
                )
        if (state.entries.any { it.itemId == cleanId }) {
            return buildDecision(
                outcome = QuotaEvaluationOutcome.ALLOW_ALREADY_COUNTED,
                reason = "already_counted_in_window",
                chargedUnits = 0,
                clock = clock,
                state = state,
                shouldPresentCheckout = false,
                showPausedGlyph = false,
                keepSourceText = false,
            )
        }
        if (state.entries.size < ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT) {
            val appended = state.entries + QuotaRingEntry(cleanId, surface, clock.effectiveNowMs)
            val nextState =
                state.copy(
                    entries = appended,
                    pausedBacklogItemIds = state.pausedBacklogItemIds.filterNot { it == cleanId },
                )
            return buildDecision(
                outcome = QuotaEvaluationOutcome.ALLOW_AND_COUNT,
                reason = "counted_unique_${surface.wireName}",
                chargedUnits = 1,
                clock = clock,
                state = nextState,
                shouldPresentCheckout = false,
                showPausedGlyph = false,
                keepSourceText = false,
            )
        }
        val inherentExplicit =
            surface == ImmersionCountableSurface.PHOTO_OCR ||
                surface == ImmersionCountableSurface.BROWSER_PAGE
        return buildPausedOrCheckoutDecision(
            state = state,
            clock = clock,
            cleanId = cleanId,
            explicitPull = request.isExplicitUserIntent || inherentExplicit,
            bypassSuppression = request.bypassPauseWaveSuppression,
        )
    }

    private fun buildPausedOrCheckoutDecision(
        state: QuotaRingBufferState,
        clock: EffectiveQuotaClock,
        cleanId: String?,
        explicitPull: Boolean,
        bypassSuppression: Boolean,
    ): QuotaEvaluationDecision {
        val nextBacklog =
            if (cleanId == null || cleanId in state.pausedBacklogItemIds) {
                state.pausedBacklogItemIds
            } else {
                (state.pausedBacklogItemIds + cleanId).take(
                    ImmersionQuotaPolicy.MAX_PAUSED_BACKLOG_ITEMS
                )
            }
        val nextTapped =
            if (explicitPull && cleanId != null) cleanId else state.lastTappedPausedItemId
        val nextState =
            state.copy(
                pausedBacklogItemIds = nextBacklog,
                lastTappedPausedItemId = nextTapped,
            )
        if (!explicitPull) {
            return buildDecision(
                outcome = QuotaEvaluationOutcome.SILENT_PAUSE,
                reason = "quota_100_reached_silent_pause",
                chargedUnits = 0,
                clock = clock,
                state = nextState,
                shouldPresentCheckout = false,
                showPausedGlyph = nextState.checkoutDismissedInPauseWave,
                keepSourceText = true,
            )
        }
        if (!nextState.checkoutDismissedInPauseWave || bypassSuppression) {
            return buildDecision(
                outcome = QuotaEvaluationOutcome.OPEN_PREFETCHED_CHECKOUT,
                reason = "paused_explicit_intent_checkout",
                chargedUnits = 0,
                clock = clock,
                state = nextState,
                shouldPresentCheckout = true,
                showPausedGlyph = nextState.checkoutDismissedInPauseWave,
                keepSourceText = true,
            )
        }
        return buildDecision(
            outcome = QuotaEvaluationOutcome.SILENT_PAUSE,
            reason = "paused_checkout_already_dismissed_in_wave",
            chargedUnits = 0,
            clock = clock,
            state = nextState,
            shouldPresentCheckout = false,
            showPausedGlyph = true,
            keepSourceText = true,
        )
    }

    private fun buildDecision(
        outcome: QuotaEvaluationOutcome,
        reason: String,
        chargedUnits: Int,
        clock: EffectiveQuotaClock,
        state: QuotaRingBufferState,
        shouldPresentCheckout: Boolean,
        showPausedGlyph: Boolean,
        keepSourceText: Boolean,
    ): QuotaEvaluationDecision {
        val used = state.entries.size
        val rem = (ImmersionQuotaPolicy.FREE_ROLLING_QUOTA_LIMIT - used).coerceAtLeast(0)
        return QuotaEvaluationDecision(
            outcome = outcome,
            reason = reason,
            chargedUnits = chargedUnits,
            usedInWindow = used,
            remainingFreeInWindow = rem,
            nextSlotAvailableAtMs = nextSlotAvailableMs(state.entries),
            effectiveNowMs = clock.effectiveNowMs,
            rollbackClamped = clock.rollbackClamped,
            showVisibleMeter = ImmersionQuotaPolicy.SHOW_VISIBLE_METER,
            shouldPresentCheckoutSheet = shouldPresentCheckout,
            showSubtlePausedGlyph = showPausedGlyph,
            showFakeFailureOrMissingModelCopy = false,
            keepReadableInSourceLanguage = keepSourceText,
            updatedState = state,
        )
    }
}
