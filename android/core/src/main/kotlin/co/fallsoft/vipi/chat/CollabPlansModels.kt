package co.fallsoft.vipi.chat

import co.fallsoft.vipi.immersion.ImmersionBrowserUrlPolicy
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class TripStopCategory(val wire: String) {
    TRANSIT("transit"),
    STAY("stay"),
    FOOD("food"),
    ACTIVITY("activity"),
    PIN("pin");

    companion object {
        fun fromWire(raw: String?): TripStopCategory =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: PIN
    }
}

data class TripStopDraft(
    val day: Int = 1,
    val category: TripStopCategory = TripStopCategory.PIN,
    val title: String,
    val time: String? = null,
    val url: String? = null,
    val notes: String? = null,
)

data class TripStop(
    val id: String,
    val rank: String,
    val day: Int,
    val category: TripStopCategory,
    val title: String,
    val time: String?,
    val url: String?,
    val notes: String?,
    val upvotes: Int,
    val upvotedBy: Set<String>,
)

data class TripPlanState(
    val id: String,
    val title: String,
    val destination: String,
    val startDate: String,
    val endDate: String,
    val tz: String?,
    val stops: List<TripStop>,
    val dayCount: Int,
    val hlc: CollabHlc,
) {
    fun stopsForDay(day: Int): List<TripStop> = stops.filter { it.day == day }
}

data class ChecklistItemState(
    val id: String,
    val rank: String,
    val text: String,
    val done: Boolean,
    val claimedBy: Set<String>,
)

data class ChecklistPlanState(
    val id: String,
    val title: String,
    val claimable: Boolean,
    val items: List<ChecklistItemState>,
    val doneCount: Int,
    val claimedCount: Int,
    val totalCount: Int,
    val hlc: CollabHlc,
) {
    fun progressSummary(): String =
        when {
            totalCount == 0 -> "No items yet"
            claimable -> "$claimedCount of $totalCount claimed"
            else -> "$doneCount of $totalCount done"
        }
}

enum class AvailabilityRsvp(val wire: String) {
    YES("yes"),
    MAYBE("maybe"),
    NO("no");

    companion object {
        fun fromWire(raw: String?): AvailabilityRsvp? = entries.firstOrNull {
            it.wire.equals(raw?.trim(), ignoreCase = true)
        }
    }
}

data class AvailabilitySlotInput(
    val id: String,
    val startMs: Long,
    val endMs: Long? = null,
    val label: String,
)

data class AvailabilitySlotState(
    val id: String,
    val rank: String,
    val startMs: Long,
    val endMs: Long?,
    val label: String,
    val yesActors: Set<String>,
    val maybeActors: Set<String>,
    val noActors: Set<String>,
    val isWinner: Boolean,
    val isLocked: Boolean,
)

data class AvailabilityPlanState(
    val id: String,
    val title: String,
    val note: String?,
    val lockedSlotId: String?,
    val slots: List<AvailabilitySlotState>,
    val bestSlotId: String?,
    val hlc: CollabHlc,
) {
    val lockedSlot: AvailabilitySlotState?
        get() = lockedSlotId?.let { lid -> slots.firstOrNull { it.id == lid } }

    val bestSlot: AvailabilitySlotState?
        get() = bestSlotId?.let { bid -> slots.firstOrNull { it.id == bid } }
}

data class DecisionPinState(
    val id: String,
    val title: String,
    val summary: String,
    val eventDateMs: Long?,
    val sourceMsgId: String?,
    val archived: Boolean,
    val hlc: CollabHlc,
) {
    fun isActiveAt(nowMs: Long): Boolean {
        if (archived) return false
        val eventMs = eventDateMs ?: return true
        return eventMs + CollabPlansCodec.DECISION_AUTO_HIDE_GRACE_MS >= nowMs
    }
}

/**
 * Pure JVM validation, Places-link auto-extraction, timezone projection, and plain-text fallbacks.
 */
object CollabPlansFormatting {
    const val MAX_TEXT_LEN = 240
    const val MAX_NOTES_LEN = 500
    const val MAX_TIME_LABEL_LEN = 24
    internal val TIME_PATTERN = Regex("""^(\d{1,2}):(\d{2})$""")

    fun sanitizeText(raw: String?, maxLen: Int = MAX_TEXT_LEN): String =
        raw.orEmpty().filterNot { it.isISOControl() }.trim().take(maxLen)

    fun normalizeIsoDate(raw: String?): String? {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.length != 10) return null
        return runCatching { LocalDate.parse(cleaned).toString() }.getOrNull()
    }

    fun normalizeStopTime(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val m = TIME_PATTERN.matchEntire(trimmed)
        if (m != null) {
            val hour = m.groupValues[1].toIntOrNull()
            val minute = m.groupValues[2].toIntOrNull()
            if (hour != null && minute != null && hour in 0..23 && minute in 0..59) {
                return String.format(Locale.ROOT, "%02d:%02d", hour, minute)
            }
        }
        return sanitizeText(trimmed, MAX_TIME_LABEL_LEN).ifEmpty { null }
    }

    fun validateTimeZone(raw: String?): String? {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty() || cleaned.length > 64 || cleaned.any(Char::isISOControl)) return null
        return runCatching { ZoneId.of(cleaned).id }.getOrNull()
    }

    /** Strictly validates public HTTPS stop URLs via [ImmersionBrowserUrlPolicy]. */
    fun validateStopUrl(raw: String?): String? {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty() || cleaned.any(Char::isISOControl)) return null
        val authority =
            cleaned
                .substringAfter("://", "")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
        if (authority.isEmpty() || '@' in authority) return null
        return if (ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(cleaned)) cleaned else null
    }

    /**
     * Extracts a zero-network `Places & Plans` stop draft from message text / optional sender link
     * preview (`DrawerBucket.PLACES` via [SmartLinkClassifier]).
     */
    fun extractPlacesLinkCandidate(
        text: String,
        previewUrl: String? = null,
        previewTitle: String? = null,
    ): TripStopDraft? {
        val link =
            SmartLinkClassifier.extractLinks(text, previewUrl, previewTitle).firstOrNull {
                it.bucket == DrawerBucket.PLACES
            } ?: return null
        return suggestStopFromClassifiedLink(link)
    }

    fun suggestStopFromPlacesLink(url: String, snapshotTitle: String? = null): TripStopDraft? {
        val link = SmartLinkClassifier.classify(url, snapshotTitle) ?: return null
        return if (link.bucket == DrawerBucket.PLACES) suggestStopFromClassifiedLink(link) else null
    }

    private fun suggestStopFromClassifiedLink(link: ClassifiedLink): TripStopDraft {
        val label = link.serviceLabel.lowercase(Locale.ROOT)
        val subtype = link.subtype?.lowercase(Locale.ROOT).orEmpty()
        val category =
            when {
                label == "airbnb" && subtype == "stay" -> TripStopCategory.STAY
                label in setOf("yelp", "opentable", "resy") -> TripStopCategory.FOOD
                label in setOf("eventbrite", "luma") -> TripStopCategory.ACTIVITY
                label == "airbnb" && subtype == "experience" -> TripStopCategory.ACTIVITY
                else -> TripStopCategory.PIN
            }
        val title = if (link.hasSnapshotTitle) link.title else (link.subtype ?: link.title)
        return TripStopDraft(
            day = 1,
            category = category,
            title = sanitizeText(title).ifBlank { link.serviceLabel },
            url = validateStopUrl(link.url),
        )
    }

    /** Projects an availability slot epoch timestamp into [viewerZone] for local display. */
    fun formatProjectedSlotTime(
        startMs: Long,
        endMs: Long? = null,
        viewerZone: ZoneId,
        locale: Locale = Locale.US,
    ): String {
        val startZoned = Instant.ofEpochMilli(startMs).atZone(viewerZone)
        val dateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", locale)
        val timeFmt = DateTimeFormatter.ofPattern("h:mm a", locale)
        val zoneShort = DateTimeFormatter.ofPattern("zzz", locale).format(startZoned)
        val datePart = startZoned.format(dateFmt)
        val startTimePart = startZoned.format(timeFmt)
        if (endMs == null || endMs <= startMs) return "$datePart · $startTimePart $zoneShort"
        val endZoned = Instant.ofEpochMilli(endMs).atZone(viewerZone)
        val endPart =
            if (endZoned.toLocalDate() == startZoned.toLocalDate()) endZoned.format(timeFmt)
            else "${endZoned.format(dateFmt)} ${endZoned.format(timeFmt)}"
        return "$datePart · $startTimePart–$endPart $zoneShort"
    }

    fun formatDecisionStripLabel(
        decision: DecisionPinState,
        viewerZone: ZoneId,
        locale: Locale = Locale.US,
    ): String {
        val eventMs = decision.eventDateMs ?: return decision.summary
        val zoned = Instant.ofEpochMilli(eventMs).atZone(viewerZone)
        val timeText = zoned.format(DateTimeFormatter.ofPattern("h:mm a", locale))
        return "${decision.summary} @ $timeText"
    }

    fun parseLocalDateTimeToEpochMs(dateIso: String, timeHm: String, zone: ZoneId): Long? {
        val normDate = normalizeIsoDate(dateIso) ?: return null
        val normTime = normalizeStopTime(timeHm) ?: return null
        return runCatching {
            LocalDate.parse(normDate)
                .atTime(LocalTime.parse(normTime))
                .atZone(zone)
                .toInstant()
                .toEpochMilli()
        }
            .getOrNull()
    }

    fun tripPlainTextFallback(
        title: String,
        destination: String,
        startDate: String,
        endDate: String,
    ): String {
        val dates = if (startDate.isNotBlank()) " ($startDate – $endDate)" else ""
        val dest =
            if (destination.isNotBlank() && !title.equals(destination, true)) " · $destination"
            else ""
        return "Trip: ${title.ifBlank { "Itinerary" }}$dest$dates"
    }

    fun checklistPlainTextFallback(title: String, claimable: Boolean, itemCount: Int): String {
        val kindLabel = if (claimable) "Claim list" else "Checklist"
        return "$kindLabel: ${title.ifBlank { kindLabel }} ($itemCount items)"
    }

    fun availabilityPlainTextFallback(title: String, slotCount: Int): String =
        "Find a time: ${title.ifBlank { "Time options" }} ($slotCount options)"

    fun decisionPlainTextFallback(summary: String, eventDateMs: Long?, zone: ZoneId): String {
        val clean = sanitizeText(summary).ifBlank { "Decision" }
        val suffix = eventDateMs?.let { " · ${formatProjectedSlotTime(it, null, zone)}" }.orEmpty()
        return "✓ Decision: $clean$suffix"
    }
}

internal object CollabPlansParser {
    private const val MAX_TRIP_DAYS = 60

    fun parseTrip(obj: CollabWireObject): TripPlanState? {
        if (obj.kind != CollabKind.TRIP) return null
        val dest =
            CollabPlansFormatting.sanitizeText(
                obj.fields[CollabPlansCodec.FIELD_DESTINATION]?.value?.asStringOrNull()
            )
        val start =
            CollabPlansFormatting.normalizeIsoDate(
                    obj.fields[CollabPlansCodec.FIELD_START_DATE]?.value?.asStringOrNull()
                )
                .orEmpty()
        val end =
            CollabPlansFormatting.normalizeIsoDate(
                obj.fields[CollabPlansCodec.FIELD_END_DATE]?.value?.asStringOrNull()
            ) ?: start
        val tz =
            CollabPlansFormatting.validateTimeZone(
                obj.fields[CollabPlansCodec.FIELD_TZ]?.value?.asStringOrNull()
            )
        val stops =
            obj.liveItems()
                .mapNotNull { (stopId, item) ->
                    val title =
                        CollabPlansFormatting.sanitizeText(item.data["title"]?.asStringOrNull())
                    if (title.isEmpty()) return@mapNotNull null
                    val voteKey = "${CollabPlansCodec.VOTE_PREFIX}$stopId"
                    val voters =
                        obj.actorState.entries
                            .filter { (_, regs) -> regs[voteKey]?.value?.asStringOrNull() == "up" }
                            .map { it.key.lowercase(Locale.ROOT) }
                            .toSortedSet()
                    TripStop(
                        id = stopId,
                        rank = item.rank,
                        day = (item.data["day"]?.asLongOrNull()?.toInt() ?: 1).coerceAtLeast(1),
                        category =
                            TripStopCategory.fromWire(item.data["category"]?.asStringOrNull()),
                        title = title,
                        time =
                            CollabPlansFormatting.normalizeStopTime(
                                item.data["time"]?.asStringOrNull()
                            ),
                        url =
                            CollabPlansFormatting.validateStopUrl(
                                item.data["url"]?.asStringOrNull()
                            ),
                        notes =
                            CollabPlansFormatting.sanitizeText(
                                    item.data["notes"]?.asStringOrNull(),
                                    CollabPlansFormatting.MAX_NOTES_LEN,
                                )
                                .ifEmpty { null },
                        upvotes = voters.size,
                        upvotedBy = voters,
                    )
                }
                .sortedWith(
                    compareBy<TripStop>(
                        { it.day },
                        {
                            when {
                                it.time == null -> 2
                                CollabPlansFormatting.TIME_PATTERN.matches(it.time) -> 0
                                else -> 1
                            }
                        },
                        { it.time.orEmpty() },
                        { it.rank },
                        { it.id },
                    )
                )
        val rangeDays =
            if (start.isNotEmpty() && end.isNotEmpty()) {
                runCatching {
                        (ChronoUnit.DAYS.between(LocalDate.parse(start), LocalDate.parse(end))
                                .toInt() + 1)
                            .coerceIn(1, MAX_TRIP_DAYS)
                    }
                    .getOrDefault(1)
            } else 1
        val maxStopDay = stops.maxOfOrNull { it.day } ?: 1
        return TripPlanState(
            id = obj.id,
            title = obj.title.ifBlank { dest.ifBlank { "Trip" } },
            destination = dest,
            startDate = start,
            endDate = end,
            tz = tz,
            stops = stops,
            dayCount = maxOf(rangeDays, maxStopDay, 1).coerceAtMost(MAX_TRIP_DAYS),
            hlc = obj.hlc,
        )
    }

    fun parseChecklist(obj: CollabWireObject): ChecklistPlanState? {
        if (obj.kind != CollabKind.CHECKLIST) return null
        val claimable = obj.fields[CollabPlansCodec.FIELD_CLAIMABLE]?.value?.asBoolOrNull() == true
        val items =
            obj.liveItems().mapNotNull { (itemId, item) ->
                val text = CollabPlansFormatting.sanitizeText(item.data["text"]?.asStringOrNull())
                if (text.isEmpty()) return@mapNotNull null
                val claimKey = "${CollabPlansCodec.CLAIM_PREFIX}$itemId"
                val claimants =
                    obj.actorState.entries
                        .filter { (_, regs) -> regs[claimKey]?.value?.asBoolOrNull() == true }
                        .map { it.key.lowercase(Locale.ROOT) }
                        .toSortedSet()
                ChecklistItemState(
                    id = itemId,
                    rank = item.rank,
                    text = text,
                    done = item.data["done"]?.asBoolOrNull() == true,
                    claimedBy = claimants,
                )
            }
        return ChecklistPlanState(
            id = obj.id,
            title =
                obj.title.ifBlank { if (claimable) "Who's bringing what?" else "Shared checklist" },
            claimable = claimable,
            items = items,
            doneCount = items.count { it.done },
            claimedCount = items.count { it.claimedBy.isNotEmpty() },
            totalCount = items.size,
            hlc = obj.hlc,
        )
    }

    fun parseAvailability(obj: CollabWireObject): AvailabilityPlanState? {
        if (obj.kind != CollabKind.AVAILABILITY) return null
        val note =
            CollabPlansFormatting.sanitizeText(
                    obj.fields[CollabPlansCodec.FIELD_NOTE]?.value?.asStringOrNull(),
                    CollabPlansFormatting.MAX_NOTES_LEN,
                )
                .ifEmpty { null }
        val lockedId =
            obj.fields[CollabPlansCodec.FIELD_LOCKED_SLOT_ID]
                ?.value
                ?.asStringOrNull()
                ?.trim()
                ?.ifEmpty { null }
        val rawSlots =
            obj.liveItems()
                .mapNotNull { (slotId, item) ->
                    val startMs = item.data["start_ms"]?.asLongOrNull() ?: return@mapNotNull null
                    val endMs = item.data["end_ms"]?.asLongOrNull()?.takeIf { it > startMs }
                    val label =
                        CollabPlansFormatting.sanitizeText(item.data["label"]?.asStringOrNull())
                            .ifBlank { "Option" }
                    val rsvpKey = "${CollabPlansCodec.RSVP_PREFIX}$slotId"
                    val yes = sortedSetOf<String>()
                    val maybe = sortedSetOf<String>()
                    val no = sortedSetOf<String>()
                    for ((actor, regs) in obj.actorState) {
                        val norm = actor.lowercase(Locale.ROOT)
                        when (AvailabilityRsvp.fromWire(regs[rsvpKey]?.value?.asStringOrNull())) {
                            AvailabilityRsvp.YES -> yes.add(norm)
                            AvailabilityRsvp.MAYBE -> maybe.add(norm)
                            AvailabilityRsvp.NO -> no.add(norm)
                            null -> Unit
                        }
                    }
                    AvailabilitySlotState(
                        slotId,
                        item.rank,
                        startMs,
                        endMs,
                        label,
                        yes,
                        maybe,
                        no,
                        false,
                        slotId == lockedId,
                    )
                }
                .sortedWith(
                    compareBy<AvailabilitySlotState>({ it.startMs }, { it.rank }, { it.id })
                )
        val bestSlotId =
            rawSlots
                .filter { it.yesActors.isNotEmpty() || it.maybeActors.isNotEmpty() }
                .minWithOrNull(
                    compareByDescending<AvailabilitySlotState> { it.yesActors.size }
                        .thenBy { it.noActors.size }
                        .thenByDescending { it.maybeActors.size }
                        .thenBy { it.startMs }
                        .thenBy { it.rank }
                        .thenBy { it.id }
                )
                ?.id
        val slots = rawSlots.map { it.copy(isWinner = it.id == bestSlotId) }
        return AvailabilityPlanState(
            id = obj.id,
            title = obj.title.ifBlank { "Find a time" },
            note = note,
            lockedSlotId = lockedId?.takeIf { lid -> slots.any { it.id == lid } },
            slots = slots,
            bestSlotId = bestSlotId,
            hlc = obj.hlc,
        )
    }

    fun parseDecision(obj: CollabWireObject): DecisionPinState? {
        if (obj.kind != CollabKind.DECISION) return null
        val summary =
            CollabPlansFormatting.sanitizeText(
                    obj.fields[CollabPlansCodec.FIELD_SUMMARY]?.value?.asStringOrNull()
                )
                .ifBlank { obj.title }
        if (summary.isEmpty()) return null
        return DecisionPinState(
            id = obj.id,
            title = obj.title.ifBlank { summary },
            summary = summary,
            eventDateMs = obj.fields[CollabPlansCodec.FIELD_EVENT_DATE_MS]?.value?.asLongOrNull(),
            sourceMsgId =
                obj.fields[CollabPlansCodec.FIELD_SOURCE_MSG_ID]
                    ?.value
                    ?.asStringOrNull()
                    ?.trim()
                    ?.ifEmpty { null },
            archived = obj.fields[CollabPlansCodec.FIELD_ARCHIVED]?.value?.asBoolOrNull() == true,
            hlc = obj.hlc,
        )
    }

    fun activeBannerDecision(
        objects: List<CollabWireObject>,
        nowMs: Long,
        dismissedIds: Set<String> = emptySet(),
    ): DecisionPinState? =
        objects
            .asSequence()
            .filter { it.kind == CollabKind.DECISION && it.id !in dismissedIds }
            .mapNotNull(::parseDecision)
            .filter { it.isActiveAt(nowMs) }
            .sortedWith(
                compareBy<DecisionPinState>(
                        { it.eventDateMs == null },
                        { it.eventDateMs ?: Long.MAX_VALUE },
                    )
                    .thenByDescending { it.hlc }
            )
            .firstOrNull()
}
