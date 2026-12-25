import Foundation

/// Canonical Phase 0 Subscription & Rolling 24h Immersion Quota constants shared 1:1 with Android
/// `:core` via `qa/protocol/immersion-quota-vectors-v1.json`.
public enum ImmersionQuotaPolicy: Sendable {
    public static let schemaVersion: Int = 1
    public static let freeRollingQuotaLimit: Int = 100
    public static let rollingWindowMs: Int64 = 86_400_000
    public static let showVisibleMeter: Bool = false
    public static let hasFreeTrial: Bool = false
    public static let annualProductId: String = "vipi.immersion.annual"
    public static let googlePlayBasePlanId: String = "annual"
    public static let canonicalUnlimitedTier: String = "immersion_unlimited"
    public static let outageGraceMs: Int64 = 72 * 60 * 60 * 1_000
    public static let maxCheckoutLatencyBudgetMs: Int64 = 30_000
    public static let maxPausedBacklogItems: Int = 250
    public static let maxItemIdLength: Int = 128
    public static let maxTrendHistoryDays: Int = 30
    public static let trendWindowDays: Int = 14
    public static let emaWindowDays: Int = 7
    public static let emaAlpha: Double = 0.25
    public static let minAccountAgeDays: Int = 5
    public static let minAccountAgeMs: Int64 = 5 * 86_400_000
    public static let minActiveDays14dForPrompt: Int = 5
    public static let softPromptScoreThreshold: Double = 0.62
    public static let weightEma7d: Double = 0.28
    public static let weightSlope: Double = 0.14
    public static let weightActiveDays14d: Double = 0.24
    public static let weightGestureDepth: Double = 0.18
    public static let weightPeakRatio: Double = 0.16
    public static let normCapEma7d: Double = 50.0
    public static let normCapSlope: Double = 4.0
    public static let normCapActiveDays14d: Double = 10.0
    public static let normCapGestureDepth: Double = 12.0
    public static let backoffCooldown1Ms: Int64 = 7 * 86_400_000
    public static let backoffCooldown2Ms: Int64 = 21 * 86_400_000
    public static let backoffCooldown3Ms: Int64 = 45 * 86_400_000
    public static let maxDismissalsBeforePermanent: Int = 4

    public static let allowedUnlimitedProductIds: Set<String> = [
        "vipi.immersion.annual",
        "vipi.base.annual",
        "vipi.plus.annual",
        "vipi.bot_mini.annual"
    ]

    public static let localOnlyVaultKinds: Set<String> = [
        "immersion-quota",
        "immersion-quota-ring",
        "immersion-trend"
    ]

    public static let localOnlyVaultKeys: [String] = [
        "immersion-entitlement-cache-v1",
        "immersion-pause-state-v1",
        "immersion-quota-ring-v1",
        "immersion-quota-state-v1",
        "immersion-trend-aggregates-v1",
        "immersion-trend-backoff-v1"
    ]
}

public enum ImmersionCountableSurface: String, Codable, Sendable, CaseIterable {
    case chatMessage = "chat_message"
    case meJournal = "me_journal"
    case photoOcr = "photo_ocr"
    case browserPage = "browser_page"

    public static func fromWireName(_ raw: String) -> ImmersionCountableSurface? {
        ImmersionCountableSurface(
            rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        )
    }
}

public enum ImmersionInteractionEvent: String, Codable, Sendable, CaseIterable {
    case newChatMessageImmersion = "new_chat_message_immersion"
    case newGroupV2MessageImmersion = "new_group_v2_message_immersion"
    case newMeJournalImmersion = "new_me_journal_immersion"
    case photoOcrImmersion = "photo_ocr_immersion"
    case browserPageImmersion = "browser_page_immersion"
    case rerenderExisting = "rerender_existing"
    case audioPlaybackTap = "audio_playback_tap"
    case pronunciationTap = "pronunciation_tap"
    case holdToRevealNative = "hold_to_reveal_native"
    case scriptRomanizationToggle = "script_romanization_toggle"
    case shallowDeepToggleExisting = "shallow_deep_toggle_existing"
    case liveComposerLensPreview = "live_composer_lens_preview"
    case cannedMePromptOrReceipt = "canned_me_prompt_or_receipt"
    case translationFailure = "translation_failure"
    case missingOfflineModel = "missing_offline_model"
    case alreadyInTargetLanguage = "already_in_target_language"
    case historyImportOrScroll = "history_import_or_scroll"
    case grammarZoomExistingOrResting = "grammar_zoom_existing_or_resting"
    case explicitImmersionIntentOnPaused = "explicit_immersion_intent_on_paused"

    public var countableSurface: ImmersionCountableSurface? {
        switch self {
        case .newChatMessageImmersion, .newGroupV2MessageImmersion:
            .chatMessage
        case .newMeJournalImmersion:
            .meJournal
        case .photoOcrImmersion:
            .photoOcr
        case .browserPageImmersion:
            .browserPage
        default:
            nil
        }
    }

    public static func fromWireName(_ raw: String) -> ImmersionInteractionEvent? {
        ImmersionInteractionEvent(
            rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        )
    }
}

public enum QuotaClientPlatform: String, Codable, Sendable, CaseIterable {
    case ios
    case android
    case desktop = "vipi_desktop"

    public static func fromWireName(_ raw: String) -> QuotaClientPlatform? {
        QuotaClientPlatform(
            rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        )
    }
}

public enum SubscriptionEntitlementTier: String, Codable, Sendable, CaseIterable {
    case free
    case immersionUnlimited = "immersion_unlimited"
    case legacyBase = "base"
    case legacyBotMini = "bot_mini"

    public var grantsUnlimitedImmersion: Bool {
        self != .free
    }

    public static func fromWireName(_ raw: String) -> SubscriptionEntitlementTier? {
        SubscriptionEntitlementTier(
            rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        )
    }
}

public enum QuotaEvaluationOutcome: String, Codable, Sendable, CaseIterable {
    case allowAndCount = "allow_and_count"
    case allowFreeExempt = "allow_free_exempt"
    case allowAlreadyCounted = "allow_already_counted"
    case allowUnlimitedEntitled = "allow_unlimited_entitled"
    case honestModelOrFailureNotice = "honest_model_or_failure_notice"
    case silentPause = "silent_pause"
    case openPrefetchedCheckout = "open_prefetched_checkout"

    public static func fromWireName(_ raw: String) -> QuotaEvaluationOutcome? {
        QuotaEvaluationOutcome(
            rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        )
    }
}

public enum VipiFreeFeature: String, Codable, Sendable, CaseIterable {
    case ordinaryE2eeChat = "ordinary_e2ee_chat"
    case etiquette
    case customSounds = "custom_sounds"
    case universalShare = "universal_share"
    case meMode = "me_mode"
    case grammar0xTo2x = "grammar_0x_to_2x"
    case builtinKeyboard = "builtin_keyboard"
    case aloneTime = "alone_time"
    case vipitown
    case voiceCalls = "voice_calls"
    case historyBackup = "history_backup"

    public static func fromWireName(_ raw: String) -> VipiFreeFeature? {
        VipiFreeFeature(rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())
    }
}

public enum TrendBackoffStage: String, Codable, Sendable, CaseIterable {
    case none
    case cooldown7d = "cooldown_7d"
    case cooldown21d = "cooldown_21d"
    case cooldown45d = "cooldown_45d"
    case permanentSilence = "permanent_silence"

    public static func fromWireName(_ raw: String) -> TrendBackoffStage? {
        TrendBackoffStage(
            rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        )
    }
}

public enum TrendPromptResponse: String, Codable, Sendable, CaseIterable {
    case notNow = "not_now"
    case dontAskAgain = "dont_ask_again"
    case seeUnlimited = "see_unlimited"

    public static func fromWireName(_ raw: String) -> TrendPromptResponse? {
        TrendPromptResponse(
            rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        )
    }
}

public enum QuotaErasureTrigger: String, Codable, Sendable, CaseIterable {
    case accountDeletion = "account_deletion"
    case signOut = "sign_out"
    case deviceReplacement = "device_replacement"

    public static func fromWireName(_ raw: String) -> QuotaErasureTrigger? {
        QuotaErasureTrigger(
            rawValue: raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        )
    }
}

public struct QuotaRingEntry: Codable, Equatable, Sendable {
    public let itemId: String
    public let surface: ImmersionCountableSurface
    public let immersedAtMs: Int64

    public init(itemId: String, surface: ImmersionCountableSurface, immersedAtMs: Int64) {
        self.itemId = itemId
        self.surface = surface
        self.immersedAtMs = immersedAtMs
    }
}

public struct QuotaRingBufferState: Codable, Equatable, Sendable {
    public let entries: [QuotaRingEntry]
    public let lastObservedServerMs: Int64
    public let pausedBacklogItemIds: [String]
    public let lastTappedPausedItemId: String?
    public let checkoutDismissedInPauseWave: Bool

    public init(
        entries: [QuotaRingEntry] = [],
        lastObservedServerMs: Int64 = 0,
        pausedBacklogItemIds: [String] = [],
        lastTappedPausedItemId: String? = nil,
        checkoutDismissedInPauseWave: Bool = false
    ) {
        self.entries = entries
        self.lastObservedServerMs = lastObservedServerMs
        self.pausedBacklogItemIds = pausedBacklogItemIds
        self.lastTappedPausedItemId = lastTappedPausedItemId
        self.checkoutDismissedInPauseWave = checkoutDismissedInPauseWave
    }
}

public struct EffectiveQuotaClock: Equatable, Sendable {
    public let effectiveNowMs: Int64
    public let updatedLastObservedServerMs: Int64
    public let rollbackClamped: Bool

    public init(
        effectiveNowMs: Int64,
        updatedLastObservedServerMs: Int64,
        rollbackClamped: Bool
    ) {
        self.effectiveNowMs = effectiveNowMs
        self.updatedLastObservedServerMs = updatedLastObservedServerMs
        self.rollbackClamped = rollbackClamped
    }
}

public struct OfflineSignedJwsEntitlement: Codable, Equatable, Sendable {
    public let signatureVerified: Bool
    public let productId: String
    public let accountMatchesCurrentUser: Bool
    public let expiresAtMs: Int64
    public let revokedAtMs: Int64?

    public init(
        signatureVerified: Bool,
        productId: String,
        accountMatchesCurrentUser: Bool = true,
        expiresAtMs: Int64,
        revokedAtMs: Int64? = nil
    ) {
        self.signatureVerified = signatureVerified
        self.productId = productId
        self.accountMatchesCurrentUser = accountMatchesCurrentUser
        self.expiresAtMs = expiresAtMs
        self.revokedAtMs = revokedAtMs
    }
}

public struct EntitlementEvaluationContext: Equatable, Sendable {
    public let platform: QuotaClientPlatform
    public let backendTier: SubscriptionEntitlementTier
    public let backendExpiresAtMs: Int64?
    public let outageGraceUntilMs: Int64?
    public let isBackendReachable: Bool
    public let backendExplicitlyRevoked: Bool
    public let offlineSignedJws: OfflineSignedJwsEntitlement?

    public init(
        platform: QuotaClientPlatform = .ios,
        backendTier: SubscriptionEntitlementTier = .free,
        backendExpiresAtMs: Int64? = nil,
        outageGraceUntilMs: Int64? = nil,
        isBackendReachable: Bool = true,
        backendExplicitlyRevoked: Bool = false,
        offlineSignedJws: OfflineSignedJwsEntitlement? = nil
    ) {
        self.platform = platform
        self.backendTier = backendTier
        self.backendExpiresAtMs = backendExpiresAtMs
        self.outageGraceUntilMs = outageGraceUntilMs
        self.isBackendReachable = isBackendReachable
        self.backendExplicitlyRevoked = backendExplicitlyRevoked
        self.offlineSignedJws = offlineSignedJws
    }
}

public struct EntitlementResolution: Equatable, Sendable {
    public let hasUnlimitedImmersion: Bool
    public let resolvedSource: String
    public let reason: String

    public init(hasUnlimitedImmersion: Bool, resolvedSource: String, reason: String) {
        self.hasUnlimitedImmersion = hasUnlimitedImmersion
        self.resolvedSource = resolvedSource
        self.reason = reason
    }
}

public struct QuotaEvaluationRequest: Equatable, Sendable {
    public let event: ImmersionInteractionEvent
    public let itemId: String?
    public let deviceNowMs: Int64
    public let serverObservedMs: Int64?
    public let isExplicitUserIntent: Bool
    public let bypassPauseWaveSuppression: Bool
    public let entitlement: EntitlementEvaluationContext

    public init(
        event: ImmersionInteractionEvent,
        itemId: String? = nil,
        deviceNowMs: Int64,
        serverObservedMs: Int64? = nil,
        isExplicitUserIntent: Bool = false,
        bypassPauseWaveSuppression: Bool = false,
        entitlement: EntitlementEvaluationContext = EntitlementEvaluationContext()
    ) {
        self.event = event
        self.itemId = itemId
        self.deviceNowMs = deviceNowMs
        self.serverObservedMs = serverObservedMs
        self.isExplicitUserIntent = isExplicitUserIntent
        self.bypassPauseWaveSuppression = bypassPauseWaveSuppression
        self.entitlement = entitlement
    }
}

public struct QuotaEvaluationDecision: Equatable, Sendable {
    public let outcome: QuotaEvaluationOutcome
    public let reason: String
    public let chargedUnits: Int
    public let usedInWindow: Int
    public let remainingFreeInWindow: Int
    public let nextSlotAvailableAtMs: Int64?
    public let effectiveNowMs: Int64
    public let rollbackClamped: Bool
    public let showVisibleMeter: Bool
    public let shouldPresentCheckoutSheet: Bool
    public let showSubtlePausedGlyph: Bool
    public let showFakeFailureOrMissingModelCopy: Bool
    public let keepReadableInSourceLanguage: Bool
    public let updatedState: QuotaRingBufferState

    public init(
        outcome: QuotaEvaluationOutcome,
        reason: String,
        chargedUnits: Int,
        usedInWindow: Int,
        remainingFreeInWindow: Int,
        nextSlotAvailableAtMs: Int64?,
        effectiveNowMs: Int64,
        rollbackClamped: Bool,
        showVisibleMeter: Bool,
        shouldPresentCheckoutSheet: Bool,
        showSubtlePausedGlyph: Bool,
        showFakeFailureOrMissingModelCopy: Bool,
        keepReadableInSourceLanguage: Bool,
        updatedState: QuotaRingBufferState
    ) {
        self.outcome = outcome
        self.reason = reason
        self.chargedUnits = chargedUnits
        self.usedInWindow = usedInWindow
        self.remainingFreeInWindow = remainingFreeInWindow
        self.nextSlotAvailableAtMs = nextSlotAvailableAtMs
        self.effectiveNowMs = effectiveNowMs
        self.rollbackClamped = rollbackClamped
        self.showVisibleMeter = showVisibleMeter
        self.shouldPresentCheckoutSheet = shouldPresentCheckoutSheet
        self.showSubtlePausedGlyph = showSubtlePausedGlyph
        self.showFakeFailureOrMissingModelCopy = showFakeFailureOrMissingModelCopy
        self.keepReadableInSourceLanguage = keepReadableInSourceLanguage
        self.updatedState = updatedState
    }
}

public struct QuotaBacklogUnlockResult: Equatable, Sendable {
    public let unlocked: Bool
    public let reason: String
    public let drainedItemIds: [String]
    public let updatedState: QuotaRingBufferState

    public init(
        unlocked: Bool,
        reason: String,
        drainedItemIds: [String],
        updatedState: QuotaRingBufferState
    ) {
        self.unlocked = unlocked
        self.reason = reason
        self.drainedItemIds = drainedItemIds
        self.updatedState = updatedState
    }
}

public struct FreeFeatureAccessDecision: Equatable, Sendable {
    public let feature: VipiFreeFeature
    public let allowed: Bool
    public let gatedByImmersionQuota: Bool
    public let showVisibleMeter: Bool
    public let reason: String

    public init(
        feature: VipiFreeFeature,
        allowed: Bool,
        gatedByImmersionQuota: Bool,
        showVisibleMeter: Bool,
        reason: String
    ) {
        self.feature = feature
        self.allowed = allowed
        self.gatedByImmersionQuota = gatedByImmersionQuota
        self.showVisibleMeter = showVisibleMeter
        self.reason = reason
    }
}

public struct CheckoutSheetCandidate: Equatable, Sendable {
    public let productId: String
    public let googlePlayBasePlanId: String
    public let isProductPrefetched: Bool
    public let estimatedOpenLatencyMs: Int64
    public let storefrontLocalizedAnnualPrice: String
    public let hasFreeTrialOffer: Bool
    public let annualFontSizePt: Double
    public let annualFontWeight: Int
    public let monthlyEquivShown: Bool
    public let monthlyEquivFontSizePt: Double
    public let monthlyEquivFontWeight: Int
    public let hasRestorePurchasesAction: Bool
    public let hasTermsAndPrivacyLinks: Bool
    public let hasNotNowDismissAction: Bool
    public let showsDirectWebBillingLink: Bool
    public let regionPermitsDirectWebBillingLink: Bool

    public init(
        productId: String,
        googlePlayBasePlanId: String,
        isProductPrefetched: Bool,
        estimatedOpenLatencyMs: Int64,
        storefrontLocalizedAnnualPrice: String,
        hasFreeTrialOffer: Bool = false,
        annualFontSizePt: Double = 17.0,
        annualFontWeight: Int = 600,
        monthlyEquivShown: Bool = false,
        monthlyEquivFontSizePt: Double = 13.0,
        monthlyEquivFontWeight: Int = 400,
        hasRestorePurchasesAction: Bool = true,
        hasTermsAndPrivacyLinks: Bool = true,
        hasNotNowDismissAction: Bool = true,
        showsDirectWebBillingLink: Bool = false,
        regionPermitsDirectWebBillingLink: Bool = false
    ) {
        self.productId = productId
        self.googlePlayBasePlanId = googlePlayBasePlanId
        self.isProductPrefetched = isProductPrefetched
        self.estimatedOpenLatencyMs = estimatedOpenLatencyMs
        self.storefrontLocalizedAnnualPrice = storefrontLocalizedAnnualPrice
        self.hasFreeTrialOffer = hasFreeTrialOffer
        self.annualFontSizePt = annualFontSizePt
        self.annualFontWeight = annualFontWeight
        self.monthlyEquivShown = monthlyEquivShown
        self.monthlyEquivFontSizePt = monthlyEquivFontSizePt
        self.monthlyEquivFontWeight = monthlyEquivFontWeight
        self.hasRestorePurchasesAction = hasRestorePurchasesAction
        self.hasTermsAndPrivacyLinks = hasTermsAndPrivacyLinks
        self.hasNotNowDismissAction = hasNotNowDismissAction
        self.showsDirectWebBillingLink = showsDirectWebBillingLink
        self.regionPermitsDirectWebBillingLink = regionPermitsDirectWebBillingLink
    }
}

public struct CheckoutSheetValidationResult: Equatable, Sendable {
    public let valid: Bool
    public let rejectedReason: String?

    public init(valid: Bool, rejectedReason: String?) {
        self.valid = valid
        self.rejectedReason = rejectedReason
    }
}
