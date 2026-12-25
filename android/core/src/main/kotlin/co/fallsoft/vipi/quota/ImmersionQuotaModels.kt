package co.fallsoft.vipi.quota

import java.util.Locale

/**
 * Canonical Phase 0 Subscription & Rolling 24h Immersion Quota constants shared 1:1 with Swift
 * `VipiCore` via `qa/protocol/immersion-quota-vectors-v1.json`.
 */
object ImmersionQuotaPolicy {
    const val SCHEMA_VERSION: Int = 1
    const val FREE_ROLLING_QUOTA_LIMIT: Int = 100
    const val ROLLING_WINDOW_MS: Long = 86_400_000L
    const val SHOW_VISIBLE_METER: Boolean = false
    const val HAS_FREE_TRIAL: Boolean = false
    const val ANNUAL_PRODUCT_ID: String = "vipi.immersion.annual"
    const val GOOGLE_PLAY_BASE_PLAN_ID: String = "annual"
    const val CANONICAL_UNLIMITED_TIER: String = "immersion_unlimited"
    const val OUTAGE_GRACE_MS: Long = 72L * 60L * 60L * 1_000L
    const val MAX_CHECKOUT_LATENCY_BUDGET_MS: Long = 30_000L
    const val MAX_PAUSED_BACKLOG_ITEMS: Int = 250
    const val MAX_ITEM_ID_LENGTH: Int = 128
    const val MAX_TREND_HISTORY_DAYS: Int = 30
    const val TREND_WINDOW_DAYS: Int = 14
    const val EMA_WINDOW_DAYS: Int = 7
    const val EMA_ALPHA: Double = 0.25
    const val MIN_ACCOUNT_AGE_DAYS: Int = 5
    const val MIN_ACCOUNT_AGE_MS: Long = 5L * 86_400_000L
    const val MIN_ACTIVE_DAYS_14D_FOR_PROMPT: Int = 5
    const val SOFT_PROMPT_SCORE_THRESHOLD: Double = 0.62
    const val WEIGHT_EMA_7D: Double = 0.28
    const val WEIGHT_SLOPE: Double = 0.14
    const val WEIGHT_ACTIVE_DAYS_14D: Double = 0.24
    const val WEIGHT_GESTURE_DEPTH: Double = 0.18
    const val WEIGHT_PEAK_RATIO: Double = 0.16
    const val NORM_CAP_EMA_7D: Double = 50.0
    const val NORM_CAP_SLOPE: Double = 4.0
    const val NORM_CAP_ACTIVE_DAYS_14D: Double = 10.0
    const val NORM_CAP_GESTURE_DEPTH: Double = 12.0
    const val BACKOFF_COOLDOWN_1_MS: Long = 7L * 86_400_000L
    const val BACKOFF_COOLDOWN_2_MS: Long = 21L * 86_400_000L
    const val BACKOFF_COOLDOWN_3_MS: Long = 45L * 86_400_000L
    const val MAX_DISMISSALS_BEFORE_PERMANENT: Int = 4

    val ALLOWED_UNLIMITED_PRODUCT_IDS: Set<String> =
        setOf(
            "vipi.immersion.annual",
            "vipi.base.annual",
            "vipi.plus.annual",
            "vipi.bot_mini.annual",
        )

    val LOCAL_ONLY_VAULT_KINDS: Set<String> =
        setOf(
            "immersion-quota",
            "immersion-quota-ring",
            "immersion-trend",
        )

    val LOCAL_ONLY_VAULT_KEYS: List<String> =
        listOf(
            "immersion-entitlement-cache-v1",
            "immersion-pause-state-v1",
            "immersion-quota-ring-v1",
            "immersion-quota-state-v1",
            "immersion-trend-aggregates-v1",
            "immersion-trend-backoff-v1",
        )
}

enum class ImmersionCountableSurface(val wireName: String) {
    CHAT_MESSAGE("chat_message"),
    ME_JOURNAL("me_journal"),
    PHOTO_OCR("photo_ocr"),
    BROWSER_PAGE("browser_page");

    companion object {
        fun fromWireName(raw: String): ImmersionCountableSurface? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class ImmersionInteractionEvent(
    val wireName: String,
    val countableSurface: ImmersionCountableSurface?,
) {
    NEW_CHAT_MESSAGE_IMMERSION(
        "new_chat_message_immersion",
        ImmersionCountableSurface.CHAT_MESSAGE,
    ),
    NEW_GROUP_V2_MESSAGE_IMMERSION(
        "new_group_v2_message_immersion",
        ImmersionCountableSurface.CHAT_MESSAGE,
    ),
    NEW_ME_JOURNAL_IMMERSION(
        "new_me_journal_immersion",
        ImmersionCountableSurface.ME_JOURNAL,
    ),
    PHOTO_OCR_IMMERSION(
        "photo_ocr_immersion",
        ImmersionCountableSurface.PHOTO_OCR,
    ),
    BROWSER_PAGE_IMMERSION(
        "browser_page_immersion",
        ImmersionCountableSurface.BROWSER_PAGE,
    ),
    RERENDER_EXISTING("rerender_existing", null),
    AUDIO_PLAYBACK_TAP("audio_playback_tap", null),
    PRONUNCIATION_TAP("pronunciation_tap", null),
    HOLD_TO_REVEAL_NATIVE("hold_to_reveal_native", null),
    SCRIPT_ROMANIZATION_TOGGLE("script_romanization_toggle", null),
    SHALLOW_DEEP_TOGGLE_EXISTING("shallow_deep_toggle_existing", null),
    LIVE_COMPOSER_LENS_PREVIEW("live_composer_lens_preview", null),
    CANNED_ME_PROMPT_OR_RECEIPT("canned_me_prompt_or_receipt", null),
    TRANSLATION_FAILURE("translation_failure", null),
    MISSING_OFFLINE_MODEL("missing_offline_model", null),
    ALREADY_IN_TARGET_LANGUAGE("already_in_target_language", null),
    HISTORY_IMPORT_OR_SCROLL("history_import_or_scroll", null),
    GRAMMAR_ZOOM_EXISTING_OR_RESTING("grammar_zoom_existing_or_resting", null),
    EXPLICIT_IMMERSION_INTENT_ON_PAUSED("explicit_immersion_intent_on_paused", null);

    companion object {
        fun fromWireName(raw: String): ImmersionInteractionEvent? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class QuotaClientPlatform(val wireName: String) {
    IOS("ios"),
    ANDROID("android"),
    DESKTOP("vipi_desktop");

    companion object {
        fun fromWireName(raw: String): QuotaClientPlatform? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class SubscriptionEntitlementTier(
    val wireName: String,
    val grantsUnlimitedImmersion: Boolean,
) {
    FREE("free", false),
    IMMERSION_UNLIMITED("immersion_unlimited", true),
    LEGACY_BASE("base", true),
    LEGACY_BOT_MINI("bot_mini", true);

    companion object {
        fun fromWireName(raw: String): SubscriptionEntitlementTier? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class QuotaEvaluationOutcome(val wireName: String) {
    ALLOW_AND_COUNT("allow_and_count"),
    ALLOW_FREE_EXEMPT("allow_free_exempt"),
    ALLOW_ALREADY_COUNTED("allow_already_counted"),
    ALLOW_UNLIMITED_ENTITLED("allow_unlimited_entitled"),
    HONEST_MODEL_OR_FAILURE_NOTICE("honest_model_or_failure_notice"),
    SILENT_PAUSE("silent_pause"),
    OPEN_PREFETCHED_CHECKOUT("open_prefetched_checkout");

    companion object {
        fun fromWireName(raw: String): QuotaEvaluationOutcome? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class VipiFreeFeature(val wireName: String) {
    ORDINARY_E2EE_CHAT("ordinary_e2ee_chat"),
    ETIQUETTE("etiquette"),
    CUSTOM_SOUNDS("custom_sounds"),
    UNIVERSAL_SHARE("universal_share"),
    ME_MODE("me_mode"),
    GRAMMAR_0X_TO_2X("grammar_0x_to_2x"),
    BUILTIN_KEYBOARD("builtin_keyboard"),
    ALONE_TIME("alone_time"),
    VIPITOWN("vipitown"),
    VOICE_CALLS("voice_calls"),
    HISTORY_BACKUP("history_backup");

    companion object {
        fun fromWireName(raw: String): VipiFreeFeature? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class TrendBackoffStage(val wireName: String) {
    NONE("none"),
    COOLDOWN_7D("cooldown_7d"),
    COOLDOWN_21D("cooldown_21d"),
    COOLDOWN_45D("cooldown_45d"),
    PERMANENT_SILENCE("permanent_silence");

    companion object {
        fun fromWireName(raw: String): TrendBackoffStage? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class TrendPromptResponse(val wireName: String) {
    NOT_NOW("not_now"),
    DONT_ASK_AGAIN("dont_ask_again"),
    SEE_UNLIMITED("see_unlimited");

    companion object {
        fun fromWireName(raw: String): TrendPromptResponse? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

enum class QuotaErasureTrigger(val wireName: String) {
    ACCOUNT_DELETION("account_deletion"),
    SIGN_OUT("sign_out"),
    DEVICE_REPLACEMENT("device_replacement");

    companion object {
        fun fromWireName(raw: String): QuotaErasureTrigger? = entries.firstOrNull {
            it.wireName == raw.trim().lowercase(Locale.ROOT)
        }
    }
}

data class QuotaRingEntry(
    val itemId: String,
    val surface: ImmersionCountableSurface,
    val immersedAtMs: Long,
)

data class QuotaRingBufferState(
    val entries: List<QuotaRingEntry> = emptyList(),
    val lastObservedServerMs: Long = 0L,
    val pausedBacklogItemIds: List<String> = emptyList(),
    val lastTappedPausedItemId: String? = null,
    val checkoutDismissedInPauseWave: Boolean = false,
)

data class EffectiveQuotaClock(
    val effectiveNowMs: Long,
    val updatedLastObservedServerMs: Long,
    val rollbackClamped: Boolean,
)

data class OfflineSignedJwsEntitlement(
    val signatureVerified: Boolean,
    val productId: String,
    val accountMatchesCurrentUser: Boolean = true,
    val expiresAtMs: Long,
    val revokedAtMs: Long? = null,
)

data class EntitlementEvaluationContext(
    val platform: QuotaClientPlatform = QuotaClientPlatform.IOS,
    val backendTier: SubscriptionEntitlementTier = SubscriptionEntitlementTier.FREE,
    val backendExpiresAtMs: Long? = null,
    val outageGraceUntilMs: Long? = null,
    val isBackendReachable: Boolean = true,
    val backendExplicitlyRevoked: Boolean = false,
    val offlineSignedJws: OfflineSignedJwsEntitlement? = null,
)

data class EntitlementResolution(
    val hasUnlimitedImmersion: Boolean,
    val resolvedSource: String,
    val reason: String,
)

data class QuotaEvaluationRequest(
    val event: ImmersionInteractionEvent,
    val itemId: String? = null,
    val deviceNowMs: Long,
    val serverObservedMs: Long? = null,
    val isExplicitUserIntent: Boolean = false,
    val bypassPauseWaveSuppression: Boolean = false,
    val entitlement: EntitlementEvaluationContext = EntitlementEvaluationContext(),
)

data class QuotaEvaluationDecision(
    val outcome: QuotaEvaluationOutcome,
    val reason: String,
    val chargedUnits: Int,
    val usedInWindow: Int,
    val remainingFreeInWindow: Int,
    val nextSlotAvailableAtMs: Long?,
    val effectiveNowMs: Long,
    val rollbackClamped: Boolean,
    val showVisibleMeter: Boolean,
    val shouldPresentCheckoutSheet: Boolean,
    val showSubtlePausedGlyph: Boolean,
    val showFakeFailureOrMissingModelCopy: Boolean,
    val keepReadableInSourceLanguage: Boolean,
    val updatedState: QuotaRingBufferState,
)

data class QuotaBacklogUnlockResult(
    val unlocked: Boolean,
    val reason: String,
    val drainedItemIds: List<String>,
    val updatedState: QuotaRingBufferState,
)

data class FreeFeatureAccessDecision(
    val feature: VipiFreeFeature,
    val allowed: Boolean,
    val gatedByImmersionQuota: Boolean,
    val showVisibleMeter: Boolean,
    val reason: String,
)

data class CheckoutSheetCandidate(
    val productId: String,
    val googlePlayBasePlanId: String,
    val isProductPrefetched: Boolean,
    val estimatedOpenLatencyMs: Long,
    val storefrontLocalizedAnnualPrice: String,
    val hasFreeTrialOffer: Boolean = false,
    val annualFontSizePt: Double = 17.0,
    val annualFontWeight: Int = 600,
    val monthlyEquivShown: Boolean = false,
    val monthlyEquivFontSizePt: Double = 13.0,
    val monthlyEquivFontWeight: Int = 400,
    val hasRestorePurchasesAction: Boolean = true,
    val hasTermsAndPrivacyLinks: Boolean = true,
    val hasNotNowDismissAction: Boolean = true,
    val showsDirectWebBillingLink: Boolean = false,
    val regionPermitsDirectWebBillingLink: Boolean = false,
)

data class CheckoutSheetValidationResult(
    val valid: Boolean,
    val rejectedReason: String?,
)

data class DailyImmersionAggregate(
    val dayIndex: Long,
    val immersedCount: Int = 0,
    val audioTapCount: Int = 0,
    val holdRevealCount: Int = 0,
    val scriptOrDepthToggleCount: Int = 0,
    val ocrOrBrowserCount: Int = 0,
    val distinctSurfaceCount: Int = 0,
)

data class TrendBackoffState(
    val stage: TrendBackoffStage = TrendBackoffStage.NONE,
    val dismissalCount: Int = 0,
    val cooldownUntilMs: Long? = null,
    val permanentlySilenced: Boolean = false,
    val lastPromptShownAtMs: Long? = null,
    val lastPromptShownSessionId: String? = null,
)

data class TrendMetricsSnapshot(
    val ema7d: Double,
    val slope: Double,
    val activeDays14d: Int,
    val gestureDepth: Double,
    val peakRatio: Double,
    val valueScore: Double,
)

data class TrendPromptContext(
    val deviceNowMs: Long,
    val serverObservedMs: Long? = null,
    val lastObservedServerMs: Long = 0L,
    val accountCreatedAtMs: Long,
    val currentSessionId: String,
    val platform: QuotaClientPlatform = QuotaClientPlatform.IOS,
    val isSignedIn: Boolean = true,
    val isGuest: Boolean = false,
    val hasUnlimitedEntitlement: Boolean = false,
    val isCalmIdleBreak: Boolean = true,
    val isMidConversation: Boolean = false,
    val isDowntimeOrAloneTimeActive: Boolean = false,
    val isOnboardingActive: Boolean = false,
    val isAccountDeletionInProgress: Boolean = false,
    val hasRecentErrorOrFailure: Boolean = false,
)

data class TrendPromptDecision(
    val shouldShowCalmPrompt: Boolean,
    val reason: String,
    val showVisibleMeter: Boolean,
    val effectiveNowMs: Long,
    val metrics: TrendMetricsSnapshot,
    val backoffStage: TrendBackoffStage,
)

data class TrendPromptResponseOutcome(
    val opensPrefetchedCheckout: Boolean,
    val updatedBackoff: TrendBackoffState,
)

data class QuotaPersistentState(
    val version: Int = ImmersionQuotaPolicy.SCHEMA_VERSION,
    val ringState: QuotaRingBufferState = QuotaRingBufferState(),
    val dailyAggregates: List<DailyImmersionAggregate> = emptyList(),
    val trendBackoff: TrendBackoffState = TrendBackoffState(),
)

data class QuotaPersistentStateDecodeResult(
    val state: QuotaPersistentState?,
    val errorReason: String?,
)

data class QuotaErasureResult(
    val trigger: QuotaErasureTrigger,
    val wipedVaultKeys: List<String>,
    val clearedState: QuotaPersistentState,
)
