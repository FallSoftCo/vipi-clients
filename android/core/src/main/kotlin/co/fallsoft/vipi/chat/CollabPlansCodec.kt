package co.fallsoft.vipi.chat

import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/**
 * Pure JVM `:core` codec for Wave 6B-2 collaborative objects (`trip`, `checklist`, `availability`,
 * `decision`) layered directly on top of [CollabWireObject] and [VipiCollabCore].
 */
object CollabPlansCodec {
    const val FIELD_DESTINATION = "destination"
    const val FIELD_START_DATE = "start_date"
    const val FIELD_END_DATE = "end_date"
    const val FIELD_TZ = "tz"
    const val VOTE_PREFIX = "vote:"

    const val FIELD_CLAIMABLE = "claimable"
    const val CLAIM_PREFIX = "claim:"

    const val FIELD_NOTE = "note"
    const val FIELD_LOCKED_SLOT_ID = "locked_slot_id"
    const val RSVP_PREFIX = "rsvp:"

    const val FIELD_SUMMARY = "summary"
    const val FIELD_EVENT_DATE_MS = "event_date_ms"
    const val FIELD_SOURCE_MSG_ID = "source_msg_id"
    const val FIELD_ARCHIVED = "archived"
    const val DECISION_AUTO_HIDE_GRACE_MS = 6L * 60L * 60L * 1000L

    private const val MAX_TRIP_DAYS = 60

    fun validateStopUrl(raw: String?): String? = CollabPlansFormatting.validateStopUrl(raw)

    fun extractPlacesLinkCandidate(
        text: String,
        previewUrl: String? = null,
        previewTitle: String? = null,
    ): TripStopDraft? =
        CollabPlansFormatting.extractPlacesLinkCandidate(text, previewUrl, previewTitle)

    fun suggestStopFromPlacesLink(url: String, snapshotTitle: String? = null): TripStopDraft? =
        CollabPlansFormatting.suggestStopFromPlacesLink(url, snapshotTitle)

    fun formatProjectedSlotTime(
        startMs: Long,
        endMs: Long? = null,
        viewerZone: ZoneId,
        locale: Locale = Locale.US,
    ): String = CollabPlansFormatting.formatProjectedSlotTime(startMs, endMs, viewerZone, locale)

    fun formatDecisionStripLabel(
        decision: DecisionPinState,
        viewerZone: ZoneId,
        locale: Locale = Locale.US,
    ): String = CollabPlansFormatting.formatDecisionStripLabel(decision, viewerZone, locale)

    private fun nextRank(existing: CollabWireObject, existingId: String? = null): String =
        existingId?.let { existing.items[it]?.rank }
            ?: CollabFractionalIndex.between(existing.items.values.maxOfOrNull { it.rank }, null)

    private fun buildPatch(
        existing: CollabWireObject,
        expectedKind: CollabKind,
        hlc: CollabHlc,
        normActor: String,
        fields: Map<String, CollabLwwRegister> = emptyMap(),
        items: Map<String, CollabItem> = emptyMap(),
        actorRegs: Map<String, CollabLwwRegister> = emptyMap(),
    ): CollabWireObject {
        require(existing.kind == expectedKind) { "Expected ${expectedKind.wire} collab object" }
        return CollabWireObject(
                version = CollabWireObject.VERSION,
                id = existing.id,
                kind = expectedKind,
                op = CollabOp.PATCH,
                hlc = hlc,
                title = existing.title,
                fields = fields,
                items = items,
                actorState = if (actorRegs.isEmpty()) emptyMap() else mapOf(normActor to actorRegs),
            )
            .withComputedDigest()
    }

    // ---------- 1. Trip / Itinerary Planner (`kind = "trip"`) ----------

    fun createTrip(
        tripId: String,
        title: String,
        destination: String,
        startDate: String,
        endDate: String,
        tz: String? = null,
        actorId: String,
        nowMs: Long,
        initialStops: List<Pair<String, TripStopDraft>> = emptyList(),
    ): CollabWireObject {
        val hlc = CollabHlc.tick(nowMs, null, actorId.lowercase(Locale.ROOT))
        val safeDest = CollabPlansFormatting.sanitizeText(destination)
        val safeStart =
            CollabPlansFormatting.normalizeIsoDate(startDate) ?: LocalDate.ofEpochDay(0).toString()
        val rawEnd = CollabPlansFormatting.normalizeIsoDate(endDate) ?: safeStart
        val safeEnd = if (rawEnd < safeStart) safeStart else rawEnd
        val fields =
            linkedMapOf(
                FIELD_DESTINATION to CollabLwwRegister(CollabJsonValue.Str(safeDest), hlc),
                FIELD_START_DATE to CollabLwwRegister(CollabJsonValue.Str(safeStart), hlc),
                FIELD_END_DATE to CollabLwwRegister(CollabJsonValue.Str(safeEnd), hlc),
            )
        CollabPlansFormatting.validateTimeZone(tz)?.let {
            fields[FIELD_TZ] = CollabLwwRegister(CollabJsonValue.Str(it), hlc)
        }
        val items = LinkedHashMap<String, CollabItem>()
        var prevRank: String? = null
        for ((stopId, draft) in initialStops) {
            val rank = CollabFractionalIndex.between(prevRank, null)
            prevRank = rank
            items[stopId] = CollabItem(rank, false, hlc, buildStopData(draft))
        }
        return CollabWireObject(
                id = tripId,
                kind = CollabKind.TRIP,
                op = CollabOp.CREATE,
                hlc = hlc,
                title =
                    CollabWireObject.sanitizeTitle(title.ifBlank { safeDest.ifBlank { "Trip" } }),
                fields = fields,
                items = items,
            )
            .withComputedDigest()
    }

    fun buildUpsertTripStopPatch(
        existing: CollabWireObject,
        stopId: String,
        draft: TripStopDraft,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val norm = actorId.lowercase(Locale.ROOT)
        val hlc = CollabHlc.tick(nowMs, existing.hlc, norm)
        val item = CollabItem(nextRank(existing, stopId), false, hlc, buildStopData(draft))
        return buildPatch(existing, CollabKind.TRIP, hlc, norm, items = mapOf(stopId to item))
    }

    fun buildDeleteTripStopPatch(
        existing: CollabWireObject,
        stopId: String,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val norm = actorId.lowercase(Locale.ROOT)
        val hlc = CollabHlc.tick(nowMs, existing.hlc, norm)
        val tomb =
            CollabItem(
                nextRank(existing, stopId),
                true,
                hlc,
                existing.items[stopId]?.data ?: emptyMap(),
            )
        return buildPatch(existing, CollabKind.TRIP, hlc, norm, items = mapOf(stopId to tomb))
    }

    fun buildToggleTripVotePatch(
        existing: CollabWireObject,
        stopId: String,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val norm = actorId.lowercase(Locale.ROOT)
        val hlc = CollabHlc.tick(nowMs, existing.hlc, norm)
        val key = "$VOTE_PREFIX$stopId"
        val isUp = existing.actorState[norm]?.get(key)?.value?.asStringOrNull() == "up"
        val nextVal: CollabJsonValue = if (isUp) CollabJsonValue.Null else CollabJsonValue.Str("up")
        return buildPatch(
            existing,
            CollabKind.TRIP,
            hlc,
            norm,
            actorRegs = mapOf(key to CollabLwwRegister(nextVal, hlc)),
        )
    }

    fun parseTrip(obj: CollabWireObject): TripPlanState? = CollabPlansParser.parseTrip(obj)

    private fun buildStopData(draft: TripStopDraft): Map<String, CollabJsonValue> {
        val data =
            linkedMapOf<String, CollabJsonValue>(
                "day" to CollabJsonValue.IntNum(draft.day.coerceIn(1, MAX_TRIP_DAYS).toLong()),
                "category" to CollabJsonValue.Str(draft.category.wire),
                "title" to
                    CollabJsonValue.Str(
                        CollabPlansFormatting.sanitizeText(draft.title).ifBlank { "Stop" }
                    ),
            )
        CollabPlansFormatting.normalizeStopTime(draft.time)?.let {
            data["time"] = CollabJsonValue.Str(it)
        }
        CollabPlansFormatting.validateStopUrl(draft.url)?.let {
            data["url"] = CollabJsonValue.Str(it)
        }
        CollabPlansFormatting.sanitizeText(draft.notes, CollabPlansFormatting.MAX_NOTES_LEN)
            .takeIf { it.isNotEmpty() }
            ?.let { data["notes"] = CollabJsonValue.Str(it) }
        return data
    }

    // ---------- 2. Live Shared Checklists & Claim Lists (`kind = "checklist"`) ----------

    fun createChecklist(
        checklistId: String,
        title: String,
        claimable: Boolean,
        initialItems: List<Pair<String, String>>,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val hlc = CollabHlc.tick(nowMs, null, actorId.lowercase(Locale.ROOT))
        val items = LinkedHashMap<String, CollabItem>()
        var prevRank: String? = null
        for ((itemId, rawText) in initialItems) {
            val clean = CollabPlansFormatting.sanitizeText(rawText)
            if (clean.isEmpty()) continue
            val rank = CollabFractionalIndex.between(prevRank, null)
            prevRank = rank
            items[itemId] =
                CollabItem(
                    rank,
                    false,
                    hlc,
                    mapOf(
                        "text" to CollabJsonValue.Str(clean),
                        "done" to CollabJsonValue.Bool(false),
                    ),
                )
        }
        val cleanTitle =
            CollabWireObject.sanitizeTitle(
                title.ifBlank { if (claimable) "Who's bringing what?" else "Shared checklist" }
            )
        return CollabWireObject(
                id = checklistId,
                kind = CollabKind.CHECKLIST,
                op = CollabOp.CREATE,
                hlc = hlc,
                title = cleanTitle,
                fields =
                    mapOf(
                        FIELD_CLAIMABLE to CollabLwwRegister(CollabJsonValue.Bool(claimable), hlc)
                    ),
                items = items,
            )
            .withComputedDigest()
    }

    fun buildAddChecklistItemPatch(
        existing: CollabWireObject,
        itemId: String,
        text: String,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val norm = actorId.lowercase(Locale.ROOT)
        val hlc = CollabHlc.tick(nowMs, existing.hlc, norm)
        val item =
            CollabItem(
                nextRank(existing),
                false,
                hlc,
                mapOf(
                    "text" to
                        CollabJsonValue.Str(
                            CollabPlansFormatting.sanitizeText(text).ifBlank { "Item" }
                        ),
                    "done" to CollabJsonValue.Bool(false),
                ),
            )
        return buildPatch(existing, CollabKind.CHECKLIST, hlc, norm, items = mapOf(itemId to item))
    }

    fun buildToggleChecklistDonePatch(
        existing: CollabWireObject,
        itemId: String,
        done: Boolean,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val norm = actorId.lowercase(Locale.ROOT)
        val hlc = CollabHlc.tick(nowMs, existing.hlc, norm)
        val itemText =
            CollabPlansFormatting.sanitizeText(
                    existing.items[itemId]?.data?.get("text")?.asStringOrNull()
                )
                .ifBlank { "Item" }
        val updated =
            CollabItem(
                nextRank(existing, itemId),
                false,
                hlc,
                mapOf(
                    "text" to CollabJsonValue.Str(itemText),
                    "done" to CollabJsonValue.Bool(done),
                ),
            )
        return buildPatch(
            existing,
            CollabKind.CHECKLIST,
            hlc,
            norm,
            items = mapOf(itemId to updated),
        )
    }

    fun buildDeleteChecklistItemPatch(
        existing: CollabWireObject,
        itemId: String,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val norm = actorId.lowercase(Locale.ROOT)
        val hlc = CollabHlc.tick(nowMs, existing.hlc, norm)
        val tomb =
            CollabItem(
                nextRank(existing, itemId),
                true,
                hlc,
                existing.items[itemId]?.data ?: emptyMap(),
            )
        return buildPatch(existing, CollabKind.CHECKLIST, hlc, norm, items = mapOf(itemId to tomb))
    }

    fun buildToggleChecklistClaimPatch(
        existing: CollabWireObject,
        itemId: String,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val norm = actorId.lowercase(Locale.ROOT)
        val hlc = CollabHlc.tick(nowMs, existing.hlc, norm)
        val key = "$CLAIM_PREFIX$itemId"
        val claimed = existing.actorState[norm]?.get(key)?.value?.asBoolOrNull() == true
        return buildPatch(
            existing,
            CollabKind.CHECKLIST,
            hlc,
            norm,
            actorRegs = mapOf(key to CollabLwwRegister(CollabJsonValue.Bool(!claimed), hlc)),
        )
    }

    fun parseChecklist(obj: CollabWireObject): ChecklistPlanState? =
        CollabPlansParser.parseChecklist(obj)

    // ---------- 3. Timezone-Projected Availability / Date Finder (`kind = "availability"`)
    // ----------

    fun createAvailability(
        availabilityId: String,
        title: String,
        note: String? = null,
        slots: List<AvailabilitySlotInput>,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val hlc = CollabHlc.tick(nowMs, null, actorId.lowercase(Locale.ROOT))
        val fields = LinkedHashMap<String, CollabLwwRegister>()
        CollabPlansFormatting.sanitizeText(note, CollabPlansFormatting.MAX_NOTES_LEN)
            .takeIf { it.isNotEmpty() }
            ?.let { fields[FIELD_NOTE] = CollabLwwRegister(CollabJsonValue.Str(it), hlc) }
        val items = LinkedHashMap<String, CollabItem>()
        var prevRank: String? = null
        for (slot in slots.take(8)) {
            val rank = CollabFractionalIndex.between(prevRank, null)
            prevRank = rank
            val data =
                linkedMapOf<String, CollabJsonValue>(
                    "start_ms" to CollabJsonValue.IntNum(slot.startMs),
                    "label" to
                        CollabJsonValue.Str(
                            CollabPlansFormatting.sanitizeText(slot.label).ifBlank { "Option" }
                        ),
                )
            slot.endMs
                ?.takeIf { it > slot.startMs }
                ?.let { data["end_ms"] = CollabJsonValue.IntNum(it) }
            items[slot.id] = CollabItem(rank, false, hlc, data)
        }
        return CollabWireObject(
                id = availabilityId,
                kind = CollabKind.AVAILABILITY,
                op = CollabOp.CREATE,
                hlc = hlc,
                title = CollabWireObject.sanitizeTitle(title.ifBlank { "Find a time" }),
                fields = fields,
                items = items,
            )
            .withComputedDigest()
    }

    fun buildAvailabilityRsvpPatch(
        existing: CollabWireObject,
        slotId: String,
        rsvp: AvailabilityRsvp,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val norm = actorId.lowercase(Locale.ROOT)
        val hlc = CollabHlc.tick(nowMs, existing.hlc, norm)
        return buildPatch(
            existing,
            CollabKind.AVAILABILITY,
            hlc,
            norm,
            actorRegs =
                mapOf(
                    "$RSVP_PREFIX$slotId" to CollabLwwRegister(CollabJsonValue.Str(rsvp.wire), hlc)
                ),
        )
    }

    fun buildLockAvailabilitySlotPatch(
        existing: CollabWireObject,
        slotId: String,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val norm = actorId.lowercase(Locale.ROOT)
        val hlc = CollabHlc.tick(nowMs, existing.hlc, norm)
        return buildPatch(
            existing,
            CollabKind.AVAILABILITY,
            hlc,
            norm,
            fields =
                mapOf(FIELD_LOCKED_SLOT_ID to CollabLwwRegister(CollabJsonValue.Str(slotId), hlc)),
        )
    }

    fun parseAvailability(obj: CollabWireObject): AvailabilityPlanState? =
        CollabPlansParser.parseAvailability(obj)

    // ---------- 4. Group / Chat Decision Pin (`kind = "decision"`) ----------

    fun createDecision(
        decisionId: String,
        summary: String,
        eventDateMs: Long? = null,
        sourceMsgId: String? = null,
        actorId: String,
        nowMs: Long,
        title: String? = null,
    ): CollabWireObject {
        val hlc = CollabHlc.tick(nowMs, null, actorId.lowercase(Locale.ROOT))
        val safeSummary = CollabPlansFormatting.sanitizeText(summary).ifBlank { "Decision" }
        val fields =
            linkedMapOf(
                FIELD_SUMMARY to CollabLwwRegister(CollabJsonValue.Str(safeSummary), hlc),
                FIELD_ARCHIVED to CollabLwwRegister(CollabJsonValue.Bool(false), hlc),
            )
        eventDateMs?.let {
            fields[FIELD_EVENT_DATE_MS] = CollabLwwRegister(CollabJsonValue.IntNum(it), hlc)
        }
        CollabPlansFormatting.sanitizeText(sourceMsgId, 64)
            .takeIf { it.isNotEmpty() }
            ?.let { fields[FIELD_SOURCE_MSG_ID] = CollabLwwRegister(CollabJsonValue.Str(it), hlc) }
        return CollabWireObject(
                id = decisionId,
                kind = CollabKind.DECISION,
                op = CollabOp.CREATE,
                hlc = hlc,
                title =
                    CollabWireObject.sanitizeTitle(title?.ifBlank { safeSummary } ?: safeSummary),
                fields = fields,
            )
            .withComputedDigest()
    }

    fun buildArchiveDecisionPatch(
        existing: CollabWireObject,
        archived: Boolean = true,
        actorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val norm = actorId.lowercase(Locale.ROOT)
        val hlc = CollabHlc.tick(nowMs, existing.hlc, norm)
        return buildPatch(
            existing,
            CollabKind.DECISION,
            hlc,
            norm,
            fields =
                mapOf(FIELD_ARCHIVED to CollabLwwRegister(CollabJsonValue.Bool(archived), hlc)),
        )
    }

    fun parseDecision(obj: CollabWireObject): DecisionPinState? =
        CollabPlansParser.parseDecision(obj)

    /**
     * Picks the primary active, non-archived, non-expired, non-dismissed decision for the top
     * strip.
     */
    fun activeBannerDecision(
        objects: List<CollabWireObject>,
        nowMs: Long,
        dismissedIds: Set<String> = emptySet(),
    ): DecisionPinState? = CollabPlansParser.activeBannerDecision(objects, nowMs, dismissedIds)
}
