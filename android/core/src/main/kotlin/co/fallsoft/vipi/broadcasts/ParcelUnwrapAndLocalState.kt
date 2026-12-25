package co.fallsoft.vipi.broadcasts

import co.fallsoft.vipi.chat.PeerTimezoneHint
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Interactive hands-on try-it card inside a First-Friday [ParcelDefinition] (`<= 60s`). */
data class ParcelTryItCard(
    val cardId: String,
    val featureSlug: String,
    val title: String,
    val sandboxKind: String,
    val estimatedSeconds: Int,
    val supportsMeSandbox: Boolean = true,
)

/**
 * Validated First-Friday `Parcel` drop definition (`1..3` interactive try-it cards, per-card &
 * total `estimatedSeconds <= 60`).
 */
data class ParcelDefinition(
    val parcelId: String,
    val sequenceNumber: Int,
    val title: String,
    val subtitle: String,
    val unlockAtMs: Long,
    val activeUntilMs: Long,
    val cards: List<ParcelTryItCard>,
) {
    val totalEstimatedSeconds: Int
        get() = cards.sumOf { it.estimatedSeconds }

    val cardIds: Set<String>
        get() = cards.mapTo(LinkedHashSet()) { it.cardId }
}

/**
 * Local-only (`MessageVault` `parcel-unwrap-state`) per-parcel progress & permanent vanish state.
 */
data class ParcelProgress(
    val parcelId: String,
    val unwrappedAtMs: Long? = null,
    val completedCardIds: Set<String> = emptySet(),
    val dismissedAtMs: Long? = null,
    val completedAtMs: Long? = null,
    val archivedPreInstall: Boolean = false,
) {
    val isPermanentlyVanished: Boolean
        get() = dismissedAtMs != null || completedAtMs != null || archivedPreInstall
}

/**
 * Deterministic evaluation of the transient `Parcel` unwrap slot between Floor `+0.5 Horizon` and
 * Floor `+1 Broadcasts`, enforcing Vipi's hard anti-nagging laws.
 */
data class ParcelSlotEvaluation(
    val parcelId: String,
    val shouldMountTransientSlot: Boolean,
    val isPermanentlyVanished: Boolean,
    val completedCardCount: Int,
    val totalCardCount: Int,
    val osBadgeDelta: Int = 0,
    val emitsTelemetry: Boolean = false,
    val sendsMarketingPush: Boolean = false,
    val archivedInAtlas: Boolean = true,
)

/** Pure state machine & validator for Floor `+0.5` Transient `Parcel` Unwrap. */
object ParcelUnwrapEngine {
    private val PARCEL_ID_REGEX = Regex("^[a-z0-9][a-z0-9_-]{0,63}$")

    /**
     * Computes the day-of-month (`1..7`) of the First Friday of `(year, month)` (`month in 1..12`)
     * and its `17:00` local civil unlock epoch timestamp in [localZoneId].
     */
    fun firstFridayDayOfMonth(year: Int, month: Int): Int? {
        if (year !in 2024..2100 || month !in 1..12) return null
        val firstDay = LocalDate.of(year, month, 1)
        val offset = (DayOfWeek.FRIDAY.value - firstDay.dayOfWeek.value + 7) % 7
        return 1 + offset
    }

    fun firstFridayUnlockEpochMs(
        year: Int,
        month: Int,
        localZoneId: String,
        unlockHour: Int = 17,
        unlockMinute: Int = 0,
    ): Long? {
        val day = firstFridayDayOfMonth(year, month) ?: return null
        if (unlockHour !in 0..23 || unlockMinute !in 0..59) return null
        val zone = PeerTimezoneHint.normalizeZoneId(localZoneId)?.let(ZoneId::of) ?: return null
        val zdt =
            ZonedDateTime.of(
                LocalDate.of(year, month, day),
                LocalTime.of(unlockHour, unlockMinute),
                zone,
            )
        return zdt.toInstant().toEpochMilli()
    }

    fun validateDefinition(raw: ParcelDefinition): BroadcastCodecResult<ParcelDefinition> {
        if (!PARCEL_ID_REGEX.matches(raw.parcelId)) {
            return BroadcastCodecResult.Err("invalid_parcel_id")
        }
        if (raw.sequenceNumber < 1) return BroadcastCodecResult.Err("invalid_parcel_sequence")
        val cleanTitle = BroadcastGraphemes.sanitizeSingleLine(raw.title)
        if (cleanTitle.isEmpty() || BroadcastGraphemes.count(cleanTitle) > 80) {
            return BroadcastCodecResult.Err("invalid_parcel_title")
        }
        val cleanSubtitle = BroadcastGraphemes.sanitizeSingleLine(raw.subtitle)
        if (cleanSubtitle.isEmpty() || BroadcastGraphemes.count(cleanSubtitle) > 120) {
            return BroadcastCodecResult.Err("invalid_parcel_subtitle")
        }
        if (raw.unlockAtMs <= 0L || raw.activeUntilMs <= raw.unlockAtMs) {
            return BroadcastCodecResult.Err("invalid_parcel_window")
        }
        if (raw.cards.isEmpty()) return BroadcastCodecResult.Err("parcel_cards_empty")
        if (raw.cards.size > BroadcastsPolicy.MAX_PARCEL_CARDS) {
            return BroadcastCodecResult.Err("parcel_too_many_cards")
        }
        val seenCardIds = HashSet<String>()
        val cleanCards = ArrayList<ParcelTryItCard>(raw.cards.size)
        var totalSeconds = 0
        for (card in raw.cards) {
            if (!PARCEL_ID_REGEX.matches(card.cardId)) {
                return BroadcastCodecResult.Err("invalid_parcel_card_id")
            }
            if (!seenCardIds.add(card.cardId)) {
                return BroadcastCodecResult.Err("duplicate_parcel_card_id")
            }
            if (!BroadcastsPolicy.isValidKindSlug(card.featureSlug)) {
                return BroadcastCodecResult.Err("invalid_parcel_feature_slug")
            }
            if (!BroadcastsPolicy.isValidKindSlug(card.sandboxKind)) {
                return BroadcastCodecResult.Err("invalid_parcel_sandbox_kind")
            }
            val cardTitle = BroadcastGraphemes.sanitizeSingleLine(card.title)
            if (cardTitle.isEmpty() || BroadcastGraphemes.count(cardTitle) > 80) {
                return BroadcastCodecResult.Err("invalid_parcel_card_title")
            }
            if (card.estimatedSeconds !in 1..BroadcastsPolicy.MAX_PARCEL_CARD_SECONDS) {
                return BroadcastCodecResult.Err("invalid_parcel_card_duration")
            }
            totalSeconds += card.estimatedSeconds
            cleanCards.add(card.copy(title = cardTitle))
        }
        if (totalSeconds > BroadcastsPolicy.MAX_PARCEL_TOTAL_SECONDS) {
            return BroadcastCodecResult.Err("parcel_total_duration_exceeded")
        }
        return BroadcastCodecResult.Ok(
            raw.copy(title = cleanTitle, subtitle = cleanSubtitle, cards = cleanCards)
        )
    }

    /** Records opening the wax seal (no-op if already permanently dismissed or completed). */
    fun unwrap(progress: ParcelProgress, nowMs: Long): ParcelProgress {
        if (progress.isPermanentlyVanished) return progress
        return if (progress.unwrappedAtMs != null) progress
        else progress.copy(unwrappedAtMs = nowMs)
    }

    /** 1-tap escape hatch: permanently vanishes the transient `+0.5` Parcel slot forever! */
    fun dismissOneTap(progress: ParcelProgress, nowMs: Long): ParcelProgress {
        if (progress.dismissedAtMs != null) return progress
        return progress.copy(dismissedAtMs = nowMs)
    }

    /**
     * Marks a try-it card complete; once all cards in [definition] are tried, sets `completedAtMs`
     * so `shouldMountTransientSlot` becomes permanently `false`.
     */
    fun completeTryItCard(
        definition: ParcelDefinition,
        progress: ParcelProgress,
        cardId: String,
        nowMs: Long,
    ): ParcelProgress {
        if (cardId !in definition.cardIds) return progress
        val updatedSet = progress.completedCardIds + cardId
        val allDone = updatedSet.containsAll(definition.cardIds)
        return progress.copy(
            unwrappedAtMs = progress.unwrappedAtMs ?: nowMs,
            completedCardIds = updatedSet,
            completedAtMs = progress.completedAtMs ?: (if (allDone) nowMs else null),
        )
    }

    /** Evaluates whether the transient Parcel slot between `+0.5` and `+1` mounts right now. */
    fun evaluateSlot(
        definition: ParcelDefinition,
        progress: ParcelProgress?,
        nowMs: Long,
        installedAtMs: Long = 0L,
        hasUrgentInterruption: Boolean = false,
    ): ParcelSlotEvaluation {
        val eff = progress ?: ParcelProgress(parcelId = definition.parcelId)
        val preInstallBacklog = installedAtMs > definition.unlockAtMs || eff.archivedPreInstall
        val permanentlyVanished = eff.isPermanentlyVanished || preInstallBacklog
        val isActiveWindow = nowMs in definition.unlockAtMs until definition.activeUntilMs
        val completedCount = eff.completedCardIds.count { it in definition.cardIds }
        val allCardsDone = completedCount >= definition.cards.size
        val shouldMount =
            isActiveWindow && !permanentlyVanished && !allCardsDone && !hasUrgentInterruption
        return ParcelSlotEvaluation(
            parcelId = definition.parcelId,
            shouldMountTransientSlot = shouldMount,
            isPermanentlyVanished = permanentlyVanished || allCardsDone,
            completedCardCount = completedCount,
            totalCardCount = definition.cards.size,
            osBadgeDelta = 0,
            emitsTelemetry = false,
            sendsMarketingPush = false,
            archivedInAtlas = true,
        )
    }
}

/** Local Sender-Key circle audience slot state (`0..63`) with automatic epoch bump on peer wipe. */
data class CircleSlotKeyState(
    val circleSlot: Int,
    val distributionId: String,
    val keyEpoch: Int,
    val memberPeerIds: Set<String>,
    val needsKeyRotation: Boolean = false,
) {
    val distributionHash: String
        get() = BroadcastsPolicy.distributionHash(distributionId, circleSlot)
}

/**
 * Unified pure-core local state container for Floor `+1` Broadcasts, Daily Ritual keepsakes,
 * zero-vault-key widget snapshots, and Floor `+0.5` Parcel unwrap progress — guaranteeing zero
 * residue on [wipePeer] and [wipeForAccountDeletion].
 */
data class BroadcastsLocalState(
    val activePayloads: Map<String, DecryptedBroadcastRecord> = emptyMap(),
    val circleSlots: Map<Int, CircleSlotKeyState> = emptyMap(),
    val peerSenderKeyDistributions: Map<String, Set<String>> = emptyMap(),
    val peerTimezoneHints: Map<String, PeerTimezoneHint> = emptyMap(),
    val blockedPeerIds: Set<String> = emptySet(),
    val ritualKeepsakes: RitualKeepsakeLedger = RitualKeepsakeLedger(),
    val widgetSnapshot: WidgetBroadcastSnapshot? = null,
    val pendingDmReplyStubs: Map<String, BroadcastDmReplyStub> = emptyMap(),
    val parcelDefinitions: Map<String, ParcelDefinition> = emptyMap(),
    val parcelProgress: Map<String, ParcelProgress> = emptyMap(),
) {
    val isCompletelyEmpty: Boolean
        get() =
            activePayloads.isEmpty() &&
                circleSlots.isEmpty() &&
                peerSenderKeyDistributions.isEmpty() &&
                peerTimezoneHints.isEmpty() &&
                blockedPeerIds.isEmpty() &&
                !ritualKeepsakes.optedIn &&
                ritualKeepsakes.countsByPeer.isEmpty() &&
                ritualKeepsakes.seenBroadcastIdsByPeer.isEmpty() &&
                (widgetSnapshot == null || widgetSnapshot.items.isEmpty()) &&
                pendingDmReplyStubs.isEmpty() &&
                parcelDefinitions.isEmpty() &&
                parcelProgress.isEmpty()

    fun hasResidueForPeer(peerId: String): Boolean {
        val peerBroadcastIds =
            activePayloads.values
                .filter { it.authenticatedSenderId == peerId }
                .mapTo(HashSet()) { it.envelope.broadcastId }
        if (peerBroadcastIds.isNotEmpty()) return true
        if (circleSlots.values.any { peerId in it.memberPeerIds }) return true
        if (peerId in peerSenderKeyDistributions) return true
        if (peerId in peerTimezoneHints) return true
        if (peerId in ritualKeepsakes.countsByPeer) return true
        if (peerId in ritualKeepsakes.seenBroadcastIdsByPeer) return true
        if (pendingDmReplyStubs.values.any { it.recipientPeerId == peerId }) return true
        return false
    }

    /**
     * Atomically wipes every payload, Sender-Key session, timezone hint, ritual keepsake, pending
     * DM reply stub, widget card, and Circle audience membership for [peerId] (bumping `keyEpoch`
     * on affected Circle slots for forward secrecy).
     */
    fun wipePeer(peerId: String, nowMs: Long = 0L): BroadcastsLocalState {
        if (peerId.isBlank()) return this
        val removedBroadcastIds =
            activePayloads.values
                .filter { it.authenticatedSenderId == peerId }
                .mapTo(HashSet()) { it.envelope.broadcastId }
        val remainingPayloads = activePayloads.filterValues { it.authenticatedSenderId != peerId }
        val updatedSlots = circleSlots.mapValues { (_, slot) ->
            if (peerId in slot.memberPeerIds) {
                slot.copy(
                    keyEpoch = slot.keyEpoch + 1,
                    memberPeerIds = slot.memberPeerIds - peerId,
                    needsKeyRotation = true,
                )
            } else {
                slot
            }
        }
        val remainingStubs = pendingDmReplyStubs.filterValues {
            it.recipientPeerId != peerId && it.broadcastId !in removedBroadcastIds
        }
        val updatedWidget =
            if (widgetSnapshot != null) {
                BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
                    records = remainingPayloads.values.toList(),
                    nowMs = nowMs,
                    blockedPeerIds = blockedPeerIds,
                )
            } else {
                null
            }
        return copy(
            activePayloads = remainingPayloads,
            circleSlots = updatedSlots,
            peerSenderKeyDistributions = peerSenderKeyDistributions - peerId,
            peerTimezoneHints = peerTimezoneHints - peerId,
            ritualKeepsakes = ritualKeepsakes.wipePeer(peerId),
            widgetSnapshot = updatedWidget,
            pendingDmReplyStubs = remainingStubs,
        )
    }

    /**
     * Evicts all expired broadcast payloads, pending DM reply stubs, and widget items at [nowMs].
     */
    fun purgeExpired(nowMs: Long): BroadcastsLocalState {
        val freshPayloads = activePayloads.filterValues { nowMs < it.envelope.expiresAtMs }
        val freshStubs = pendingDmReplyStubs.filterValues { nowMs < it.broadcastExpiresAtMs }
        val freshWidget = widgetSnapshot?.purgeExpired(nowMs)
        return copy(
            activePayloads = freshPayloads,
            widgetSnapshot = freshWidget,
            pendingDmReplyStubs = freshStubs,
        )
    }

    /**
     * Records or clears a self-issued E2EE `PeerTimezoneHint` for [peerId] without requiring `:app`
     * callers outside `chat` to import `co.fallsoft.vipi.chat.PeerTimezoneHint`.
     */
    fun withPeerTimezone(
        peerId: String,
        zoneId: String?,
        revisionMs: Long,
    ): BroadcastsLocalState {
        if (peerId.isBlank() || revisionMs <= 0L) return this
        val normalized = zoneId?.let(PeerTimezoneHint::normalizeZoneId)
        if (zoneId != null && normalized == null) return this
        val hint = PeerTimezoneHint(revision = revisionMs, tz = normalized)
        return copy(peerTimezoneHints = peerTimezoneHints + (peerId to hint))
    }

    /**
     * Atomically wipes ALL active payloads, circle keys/slots, peer Sender-Key sessions, timezone
     * hints, blocked peers, ritual keepsakes, widget snapshots, pending DM reply stubs, and parcel
     * unwrap state on `AccountDeletion` with zero residue.
     */
    fun wipeForAccountDeletion(): BroadcastsLocalState = BroadcastsLocalState()
}
