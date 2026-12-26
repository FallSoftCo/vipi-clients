package co.fallsoft.vipi.broadcasts

import co.fallsoft.vipi.chat.PeerTimezoneHint
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** Contextual Floor `0` Daily Ritual moment kinds surfaced quietly below the Horizon strip. */
enum class DailyRitualMomentKind(val wireName: String) {
    MORNING_SUNRISE("morning_sunrise"),
    ON_MY_WAY("on_my_way"),
    GOODNIGHT_LANTERN("goodnight_lantern"),
}

/**
 * Pure evaluated contextual Daily Ritual moment for Floor `0` (Chat Floor), surfaced seamlessly
 * below/on the low sight-line Horizon strip and directly above the list of chats.
 */
data class DailyRitualContextualMoment(
    val momentKey: String,
    val kind: DailyRitualMomentKind,
    val ritualKind: GreetingRitualKind?,
    val sceneId: String,
    val peerSenderNames: List<String>,
    val abroadClockLabel: String?,
    val leadReplyToBroadcastId: String?,
    val defaultStatusNote: String?,
)

/**
 * Pure deterministic policy governing:
 * 1. Contextual surfacing of **Daily Rituals on Floor `0` (Chat Floor)** right below the Horizon
 *    strip and above the chat list (morning sunrise window, active transit/commute moment, or
 *    evening twilight lantern window — suppressed during deep scroll, Alone Time, quiet hours, or
 *    once sent/dismissed for that window).
 * 2. Strict separation of **Floor `+1` Broadcasts** (stripping all `RitualClusterCard` items so
 *    Floor `+1` is 100% pure Full-Screen Horizon + personal Broadcasts) and contact-to-broadcast
 *    focus resolution.
 */
object DailyRitualMomentPolicy {
    const val COMPACT_SCROLL_HIDE_PT: Int = 72

    fun evaluate(
        nowMs: Long,
        localZoneId: String,
        deck: BroadcastDeckResult,
        hasActiveTransitSignal: Boolean = false,
        aloneTimeActive: Boolean = false,
        riverScrollOffsetPt: Int = 0,
        dismissedMomentKeys: Set<String> = emptySet(),
        completedMomentKeys: Set<String> = emptySet(),
    ): DailyRitualContextualMoment? {
        if (aloneTimeActive) return null
        if (riverScrollOffsetPt >= COMPACT_SCROLL_HIDE_PT) return null

        val zone =
            PeerTimezoneHint.normalizeZoneId(localZoneId)?.let(ZoneId::of) ?: ZoneId.of("UTC")
        val zdt = Instant.ofEpochMilli(nowMs).atZone(zone)
        val minuteOfDay = zdt.hour * 60 + zdt.minute
        val civilDate: LocalDate = zdt.toLocalDate()

        val (kind, bucketDate) =
            when {
                minuteOfDay in
                    BroadcastsPolicy.MORNING_START_MIN until BroadcastsPolicy.MORNING_END_MIN ->
                    DailyRitualMomentKind.MORNING_SUNRISE to civilDate
                minuteOfDay >= BroadcastsPolicy.GOODNIGHT_START_MIN ->
                    DailyRitualMomentKind.GOODNIGHT_LANTERN to civilDate
                minuteOfDay < BroadcastsPolicy.GOODNIGHT_END_MIN ->
                    DailyRitualMomentKind.GOODNIGHT_LANTERN to civilDate.minusDays(1)
                minuteOfDay in
                    BroadcastsPolicy.MORNING_END_MIN until BroadcastsPolicy.GOODNIGHT_START_MIN &&
                    hasActiveTransitSignal -> DailyRitualMomentKind.ON_MY_WAY to civilDate
                else -> return null
            }

        val momentKey = "$bucketDate:${kind.wireName}"
        if (momentKey in dismissedMomentKeys || momentKey in completedMomentKeys) {
            return null
        }

        val ritualCluster =
            deck.cards.filterIsInstance<BroadcastDeckCard.RitualClusterCard>().firstOrNull()
        val entries = ritualCluster?.entries.orEmpty()
        val lead = entries.firstOrNull()
        val peerNames = entries.map { it.senderDisplayName.substringBefore(' ') }.distinct().take(3)
        val abroadClock = entries.firstNotNullOfOrNull { formatAbroadClock(it.crossTimezoneBridge) }

        return when (kind) {
            DailyRitualMomentKind.MORNING_SUNRISE ->
                DailyRitualContextualMoment(
                    momentKey = momentKey,
                    kind = kind,
                    ritualKind = GreetingRitualKind.MORNING,
                    sceneId = lead?.sceneId ?: GreetingRitualKind.MORNING.defaultSceneId,
                    peerSenderNames = peerNames,
                    abroadClockLabel = abroadClock,
                    leadReplyToBroadcastId = lead?.broadcastId,
                    defaultStatusNote = null,
                )
            DailyRitualMomentKind.GOODNIGHT_LANTERN ->
                DailyRitualContextualMoment(
                    momentKey = momentKey,
                    kind = kind,
                    ritualKind = GreetingRitualKind.GOODNIGHT,
                    sceneId = lead?.sceneId ?: "paper_lanterns",
                    peerSenderNames = peerNames,
                    abroadClockLabel = abroadClock,
                    leadReplyToBroadcastId = lead?.broadcastId,
                    defaultStatusNote = null,
                )
            DailyRitualMomentKind.ON_MY_WAY ->
                DailyRitualContextualMoment(
                    momentKey = momentKey,
                    kind = kind,
                    ritualKind = null,
                    sceneId = "gentle_rain",
                    peerSenderNames = emptyList(),
                    abroadClockLabel = null,
                    leadReplyToBroadcastId = null,
                    defaultStatusNote = "On my way",
                )
        }
    }

    /** Strips Daily Rituals completely so Floor `+1` renders pure personal Broadcasts only. */
    fun floor1BroadcastCards(deck: BroadcastDeckResult): List<BroadcastDeckCard> =
        deck.cards.filterNot { it is BroadcastDeckCard.RitualClusterCard }

    /** Resolves the contact `senderId` for a Floor `+1` broadcast card (`null` for Digest). */
    fun senderIdForCard(card: BroadcastDeckCard, selfUserId: String? = null): String? {
        val raw =
            when (card) {
                is BroadcastDeckCard.MomentCard -> card.record.authenticatedSenderId
                is BroadcastDeckCard.VoicePostcardCard -> card.record.authenticatedSenderId
                is BroadcastDeckCard.StatusNoteCard -> card.record.authenticatedSenderId
                is BroadcastDeckCard.RitualClusterCard,
                is BroadcastDeckCard.SundayDigestCard -> null
            }
        return raw?.takeIf { it.isNotBlank() && it != selfUserId }
    }

    /** Resolves the first matching card index for a tapped Horizon friend or toolbar contact. */
    fun cardIndexForSender(cards: List<BroadcastDeckCard>, senderId: String): Int {
        if (senderId.isBlank()) return -1
        return cards.indexOfFirst { card ->
            when (card) {
                is BroadcastDeckCard.MomentCard -> card.record.authenticatedSenderId == senderId
                is BroadcastDeckCard.VoicePostcardCard ->
                    card.record.authenticatedSenderId == senderId
                is BroadcastDeckCard.StatusNoteCard -> card.record.authenticatedSenderId == senderId
                is BroadcastDeckCard.RitualClusterCard,
                is BroadcastDeckCard.SundayDigestCard -> false
            }
        }
    }

    /** Concise warm whisper preview for Floor `+0.5` in-space floating broadcast postcards. */
    fun previewSnippetForCard(card: BroadcastDeckCard): String? =
        when (card) {
            is BroadcastDeckCard.StatusNoteCard -> {
                val prefix = card.statusNote.moodEmoji?.takeIf { it.isNotBlank() }?.let { "$it " }
                BroadcastGraphemes.truncate((prefix.orEmpty() + card.statusNote.text).trim(), 34)
            }
            is BroadcastDeckCard.MomentCard ->
                card.moment.caption
                    ?.takeIf { it.isNotBlank() }
                    ?.let { BroadcastGraphemes.truncate(it.trim(), 34) }
            is BroadcastDeckCard.VoicePostcardCard -> {
                val secs = ((card.postcard.durationMs + 500L) / 1_000L).coerceAtLeast(1L)
                card.postcard.transcriptHint
                    ?.takeIf { it.isNotBlank() }
                    ?.let { BroadcastGraphemes.truncate(it.trim(), 30) } ?: "0:%02d".format(secs)
            }
            is BroadcastDeckCard.RitualClusterCard,
            is BroadcastDeckCard.SundayDigestCard -> null
        }

    private fun formatAbroadClock(bridge: CrossTimezoneRitualBridge): String? {
        if (!bridge.isBridgedAbroad || !bridge.isTimezoneShared) return null
        val city = bridge.peerZoneId?.substringAfterLast('/')?.replace('_', ' ') ?: return null
        val h = bridge.peerHour24 ?: return city
        val m = bridge.peerMinute ?: 0
        return String.format(Locale.US, "%s %02d:%02d", city, h, m)
    }
}
