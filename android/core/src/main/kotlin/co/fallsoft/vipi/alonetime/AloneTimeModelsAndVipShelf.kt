package co.fallsoft.vipi.alonetime

import co.fallsoft.vipi.etiquette.ContactEtiquetteOverride
import co.fallsoft.vipi.etiquette.EtiquettePolicy
import co.fallsoft.vipi.etiquette.EtiquettePolicyDecision
import co.fallsoft.vipi.etiquette.EtiquettePolicyInput
import co.fallsoft.vipi.etiquette.EtiquetteTrustContext
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule

/** Canonical Phase 7 Alone Time protocol, policy, and safety bounds. */
object AloneTimeConstants {
    const val SCHEMA_VERSION = 1
    const val MAX_VIP_PEERS = 2
    const val MAX_SHELF_ITEMS = 3
    const val MIN_SESSION_DURATION_MS = 900_000L
    const val DEFAULT_MANUAL_DURATION_MS = 3_600_000L
    const val MAX_SESSION_DURATION_MS = 43_200_000L
    const val QUICK_CHECK_PASS_DURATION_MS = 300_000L
    const val MAX_QUICK_CHECK_PASSES_PER_WINDOW = 2
    const val EARLY_EXIT_AUTO_COOLDOWN_MS = 1_800_000L
    const val MIN_MEANINGFUL_MOMENT_MS = 300_000L
    const val HAPTIC_BREATH_INHALE_SEC = 4
    const val HAPTIC_BREATH_EXHALE_SEC = 6
    val ESCALATING_WAIT_SECONDS: List<Int> = listOf(3, 5, 8)
    const val IOS_DEVICE_ACTIVITY_MIN_INTERVAL_MIN = 15
    const val MIN_DRIFT_THRESHOLD_SEC = 60
    const val DEFAULT_DRIFT_THRESHOLD_SEC = 600
    const val MAX_DRIFT_THRESHOLD_SEC = 7_200
    const val MAX_APP_GROUP_SNAPSHOT_BYTES = 4_096
    const val MAX_OPAQUE_TOKEN_HASHES = 32

    val HISTORY_BACKUP_STRIPPED_VAULT_KINDS: Set<String> =
        setOf(
            "alone-time-session",
            "alone-time-cooldown",
            "alone-time-guardian-tokens",
        )

    val ALL_LOCAL_VAULT_KINDS: Set<String> =
        setOf(
            "alone-time-session",
            "alone-time-cooldown",
            "alone-time-guardian-tokens",
            "alone-time-shelf",
            "alone-time-vip-peers",
            "alone-time-moments-ledger",
        )

    val APP_GROUP_SNAPSHOT_KEYS: Set<String> =
        setOf(
            "alone_time_guardian_snapshot_v1",
            "alone_time_shield_state_v1",
        )

    val CURATED_HOBBY_PRESETS: Set<String> =
        setOf(
            "guitar",
            "piano",
            "sketch",
            "read_book",
            "stretch",
            "tea",
            "walk",
            "journal",
            "meditate",
            "cook",
        )
}

/** Deterministic Alone Time session lifecycle states. */
enum class AloneTimePhase(val wireName: String) {
    INACTIVE("inactive"),
    ACTIVE("active"),
    QUICK_CHECK_PASS("quick_check_pass"),
    COOLDOWN("cooldown"),
    RE_ENTRY_REFLECTION("re_entry_reflection");

    val isSanctuaryActive: Boolean
        get() = this == ACTIVE || this == QUICK_CHECK_PASS || this == RE_ENTRY_REFLECTION

    val holdsNonVipAlerts: Boolean
        get() = isSanctuaryActive

    companion object {
        fun fromWire(raw: String?): AloneTimePhase? = entries.firstOrNull { it.wireName == raw }
    }
}

/** Origin of an active Alone Time window. */
enum class AloneTimeActivationSource(val wireName: String) {
    NONE("none"),
    MANUAL("manual"),
    SCHEDULED_ROUTINE("scheduled_routine");

    companion object {
        fun fromWire(raw: String?): AloneTimeActivationSource? = entries.firstOrNull {
            it.wireName == raw
        }
    }
}

/** Privacy-preserving rounding quantum for VipiTown `"alone_time_until"` emission. */
enum class AloneTimeRoundingGranularity(val minutes: Int, val wireName: String) {
    FIFTEEN_MIN(15, "15m"),
    THIRTY_MIN(30, "30m");

    val quantumMs: Long
        get() = minutes.toLong() * 60_000L

    companion object {
        fun fromWire(raw: String?): AloneTimeRoundingGranularity? = entries.firstOrNull {
            it.wireName == raw
        }
    }
}

/** Coarse ambient VipiTown status preset (zero private app-usage or freeform text leakage). */
enum class AloneTimeAmbientPreset(val wireName: String) {
    NONE("none"),
    QUIETLY_ALONE("quietly_alone"),
    LISTENING_TO_MUSIC("listening_to_music"),
    READING_OFFLINE("reading_offline");

    companion object {
        fun fromWire(raw: String?): AloneTimeAmbientPreset? = entries.firstOrNull {
            it.wireName == raw
        }
    }
}

/** Curated restorative off-ramp categories on the pre-committed Alone Time Shelf. */
enum class AloneTimeShelfKind(val wireName: String) {
    MEDIA_QUEUE("media_queue"),
    OFFLINE_HOBBY("offline_hobby"),
    IMMERSION_BITE("immersion_bite");

    companion object {
        fun fromWire(raw: String?): AloneTimeShelfKind? = entries.firstOrNull { it.wireName == raw }
    }
}

/** Candidate peer evaluated for Alone Time VIP bypass (`0..2` max). */
data class AloneTimeVipCandidate(
    val peerId: String,
    val trust: EtiquetteTrustContext,
    val isPendingMessageRequest: Boolean = false,
)

/** Explicit reason why a candidate peer was rejected from Alone Time VIP bypass. */
data class AloneTimeVipRejection(
    val peerId: String,
    val reason: String,
)

/** Result of validating candidate VIP peers for Alone Time. */
data class AloneTimeVipValidationResult(
    val acceptedPeerIds: List<String>,
    val rejected: List<AloneTimeVipRejection>,
)

/** Input for resolving incoming message alert behavior during Alone Time via [EtiquettePolicy]. */
data class AloneTimeVipDeliveryInput(
    val selfPeerId: String,
    val senderPeerId: String,
    val configuredVipPeerIds: List<String>,
    val senderTrust: EtiquetteTrustContext,
    val isPendingMessageRequest: Boolean = false,
    val aloneTimeSchedule: LocalRoutineSchedule,
    val etiquetteInput: EtiquettePolicyInput,
)

/**
 * Enforces Alone Time `0..2` VIP bypass cap, fail-closed trust checks, and zero-duplicate
 * delegation into [EtiquettePolicy.resolve].
 */
object AloneTimeVipPolicy {
    fun validateCandidates(
        selfPeerId: String,
        candidates: List<AloneTimeVipCandidate>,
    ): AloneTimeVipValidationResult {
        val cleanSelf = selfPeerId.trim()
        val seen = HashSet<String>()
        val accepted = ArrayList<String>(AloneTimeConstants.MAX_VIP_PEERS)
        val rejected = ArrayList<AloneTimeVipRejection>()
        for (candidate in candidates) {
            val cleanId = candidate.peerId.trim()
            if (cleanId.isEmpty() || cleanId == cleanSelf) {
                rejected.add(AloneTimeVipRejection(cleanId, "invalid_or_self"))
                continue
            }
            if (!seen.add(cleanId)) {
                rejected.add(AloneTimeVipRejection(cleanId, "duplicate_peer"))
                continue
            }
            val rejectionReason =
                when {
                    candidate.trust.isBlocked -> "blocked_peer"
                    candidate.trust.hasUnreviewedIdentityChange -> "unreviewed_identity_change"
                    !candidate.trust.isTrusted ||
                        candidate.trust.isGuest ||
                        candidate.isPendingMessageRequest -> "message_request_or_untrusted"
                    accepted.size >= AloneTimeConstants.MAX_VIP_PEERS -> "vip_cap_exceeded"
                    else -> null
                }
            if (rejectionReason != null) {
                rejected.add(AloneTimeVipRejection(cleanId, rejectionReason))
            } else {
                accepted.add(cleanId)
            }
        }
        return AloneTimeVipValidationResult(acceptedPeerIds = accepted, rejected = rejected)
    }

    fun resolveIncomingDelivery(input: AloneTimeVipDeliveryInput): EtiquettePolicyDecision {
        val cleanSelf = input.selfPeerId.trim()
        val cleanSender = input.senderPeerId.trim()
        val cappedVipSet = LinkedHashSet<String>()
        for (rawVip in input.configuredVipPeerIds) {
            val trimmed = rawVip.trim()
            if (trimmed.isNotEmpty() && trimmed != cleanSelf) {
                cappedVipSet.add(trimmed)
                if (cappedVipSet.size == AloneTimeConstants.MAX_VIP_PEERS) break
            }
        }
        val liveVipEligible =
            cleanSender.isNotEmpty() &&
                cleanSender != cleanSelf &&
                cleanSender in cappedVipSet &&
                input.senderTrust.canShareOrAcceptProfileHints &&
                !input.isPendingMessageRequest
        val base = input.etiquetteInput
        val effectiveOverride =
            when {
                base.contactOverride == ContactEtiquetteOverride.QUIET ->
                    ContactEtiquetteOverride.QUIET
                liveVipEligible -> ContactEtiquetteOverride.VIP
                else -> ContactEtiquetteOverride.DEFAULT
            }
        return EtiquettePolicy.resolve(
            base.copy(
                isBlocked = base.isBlocked || input.senderTrust.isBlocked,
                hasUnreviewedIdentityChange =
                    base.hasUnreviewedIdentityChange ||
                        input.senderTrust.hasUnreviewedIdentityChange,
                isTrusted =
                    base.isTrusted && input.senderTrust.isTrusted && !input.isPendingMessageRequest,
                isGuestPeer = base.isGuestPeer || input.senderTrust.isGuest,
                contactOverride = effectiveOverride,
                receiverSchedule = input.aloneTimeSchedule,
            )
        )
    }
}

/** Single curated restorative off-ramp item on the pre-committed Alone Time Shelf. */
data class AloneTimeShelfItem(
    val id: String,
    val kind: AloneTimeShelfKind,
    val targetRef: String,
    val durationMinutes: Int,
)

/** Rejection record for an invalid or excess Alone Time Shelf item. */
data class AloneTimeShelfRejection(
    val id: String,
    val reason: String,
)

/** Bounded (`0..3`) pre-committed restorative off-ramp shelf. */
data class AloneTimeShelf(val items: List<AloneTimeShelfItem> = emptyList())

/** Result of validating a user's Alone Time Shelf configuration. */
data class AloneTimeShelfValidationResult(
    val shelf: AloneTimeShelf,
    val rejected: List<AloneTimeShelfRejection>,
)

/** Validates Alone Time Shelf items (zero feed scraping, zero arbitrary URLs, bounded `0..3`). */
object AloneTimeShelfValidator {
    private val SAFE_TOKEN_REGEX = Regex("^[A-Za-z0-9_-]{1,64}$")
    private val BCP47_SHORT_REGEX = Regex("^[a-z]{2,3}(?:-[A-Za-z0-9]{2,4})?$")

    fun buildShelf(candidates: List<AloneTimeShelfItem>): AloneTimeShelfValidationResult {
        val seenIds = HashSet<String>()
        val accepted = ArrayList<AloneTimeShelfItem>(AloneTimeConstants.MAX_SHELF_ITEMS)
        val rejected = ArrayList<AloneTimeShelfRejection>()
        for (item in candidates) {
            val cleanId = item.id.trim()
            val cleanRef = item.targetRef.trim()
            if (!isSafeIdentifier(cleanId) || !isSafeIdentifier(cleanRef)) {
                rejected.add(
                    AloneTimeShelfRejection(cleanId, "arbitrary_url_or_unsafe_ref_forbidden")
                )
                continue
            }
            if (!seenIds.add(cleanId)) {
                rejected.add(AloneTimeShelfRejection(cleanId, "duplicate_shelf_item"))
                continue
            }
            val kindError = validateKindSpecifics(item.kind, cleanRef, item.durationMinutes)
            if (kindError != null) {
                rejected.add(AloneTimeShelfRejection(cleanId, kindError))
                continue
            }
            if (accepted.size >= AloneTimeConstants.MAX_SHELF_ITEMS) {
                rejected.add(AloneTimeShelfRejection(cleanId, "shelf_cap_exceeded"))
                continue
            }
            accepted.add(
                AloneTimeShelfItem(
                    id = cleanId,
                    kind = item.kind,
                    targetRef = cleanRef,
                    durationMinutes = item.durationMinutes,
                )
            )
        }
        return AloneTimeShelfValidationResult(
            shelf = AloneTimeShelf(accepted),
            rejected = rejected,
        )
    }

    private fun isSafeIdentifier(raw: String): Boolean {
        if (raw.isEmpty() || raw.length > 64) return false
        val lower = raw.lowercase()
        if (
            "://" in lower ||
                lower.startsWith("www.") ||
                lower.startsWith("http:") ||
                lower.startsWith("https:") ||
                lower.startsWith("javascript:") ||
                lower.startsWith("data:") ||
                lower.startsWith("file:") ||
                ".." in lower
        ) {
            return false
        }
        return SAFE_TOKEN_REGEX.matches(raw)
    }

    private fun validateKindSpecifics(
        kind: AloneTimeShelfKind,
        cleanRef: String,
        durationMinutes: Int,
    ): String? =
        when (kind) {
            AloneTimeShelfKind.MEDIA_QUEUE ->
                if (durationMinutes in 5..180) null else "invalid_duration_minutes"
            AloneTimeShelfKind.OFFLINE_HOBBY ->
                when {
                    cleanRef !in AloneTimeConstants.CURATED_HOBBY_PRESETS ->
                        "unsupported_hobby_preset"
                    durationMinutes !in 5..180 -> "invalid_duration_minutes"
                    else -> null
                }
            AloneTimeShelfKind.IMMERSION_BITE ->
                when {
                    !BCP47_SHORT_REGEX.matches(cleanRef) -> "invalid_language_tag"
                    durationMinutes !in 1..5 -> "invalid_duration_minutes"
                    else -> null
                }
        }
}
