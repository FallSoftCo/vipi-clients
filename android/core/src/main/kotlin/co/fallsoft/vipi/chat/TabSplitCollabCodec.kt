package co.fallsoft.vipi.chat

/** Settlement states derived from `CollabWireObject.actorState` for a `tab_split` object. */
enum class TabSettlementState {
    OPEN,
    CLAIMED_PAID,
    CONFIRMED,
}

/** Pure `:core` helper mapping `tab_split` domain state onto [CollabWireObject]. */
object TabSplitCollabCodec {
    const val FIELD_CREDITOR_ID = "creditor_id"
    const val FIELD_CURRENCY = "currency"
    const val FIELD_TOTAL_MINOR = "total_minor"
    const val FIELD_GROUP_ID = "group_id"
    const val ACTOR_KEY_PAYMENT_STATUS = "payment_status"
    const val ACTOR_KEY_RAIL = "rail"
    const val CREDITOR_CONFIRM_PREFIX = "confirmed_"

    fun createSplitObject(
        splitId: String,
        title: String,
        currency: String,
        totalMinor: Long,
        creditorId: String,
        sharesMinor: Map<String, Long>,
        groupId: String?,
        nowMs: Long,
    ): CollabWireObject {
        val normCreditor = creditorId.lowercase()
        val normGroup = groupId?.lowercase()
        val hlc = CollabHlc.tick(nowMs, null, normCreditor)
        val fields = LinkedHashMap<String, CollabLwwRegister>()
        fields[FIELD_CREDITOR_ID] = CollabLwwRegister(CollabJsonValue.Str(normCreditor), hlc)
        fields[FIELD_CURRENCY] = CollabLwwRegister(CollabJsonValue.Str(currency), hlc)
        fields[FIELD_TOTAL_MINOR] = CollabLwwRegister(CollabJsonValue.IntNum(totalMinor), hlc)
        if (normGroup != null) {
            fields[FIELD_GROUP_ID] = CollabLwwRegister(CollabJsonValue.Str(normGroup), hlc)
        }
        val items = LinkedHashMap<String, CollabItem>()
        var prevRank: String? = null
        for ((rawPid, amountMinor) in sharesMinor.entries.sortedBy { it.key.lowercase() }) {
            val participantId = rawPid.lowercase()
            val rank = CollabFractionalIndex.between(prevRank, null)
            prevRank = rank
            items["share:$participantId"] =
                CollabItem(
                    rank = rank,
                    deleted = false,
                    hlc = hlc,
                    data =
                        mapOf(
                            "participant_id" to CollabJsonValue.Str(participantId),
                            "amount_minor" to CollabJsonValue.IntNum(amountMinor),
                        ),
                )
        }
        return CollabWireObject(
                version = CollabWireObject.VERSION,
                id = splitId,
                kind = CollabKind.TAB_SPLIT,
                op = CollabOp.CREATE,
                hlc = hlc,
                title = CollabWireObject.sanitizeTitle(title.ifBlank { "Tab split" }),
                fields = fields,
                items = items,
                actorState = emptyMap(),
            )
            .withComputedDigest()
    }

    fun buildMarkSentPatch(
        existing: CollabWireObject,
        debtorId: String,
        railKindWire: String?,
        nowMs: Long,
    ): CollabWireObject {
        val hlc = CollabHlc.tick(nowMs, existing.hlc, debtorId)
        val normalizedDebtor = debtorId.lowercase()
        val actorMap = LinkedHashMap<String, CollabLwwRegister>()
        actorMap[ACTOR_KEY_PAYMENT_STATUS] =
            CollabLwwRegister(CollabJsonValue.Str("claimed_paid"), hlc)
        if (!railKindWire.isNullOrBlank()) {
            actorMap[ACTOR_KEY_RAIL] = CollabLwwRegister(CollabJsonValue.Str(railKindWire), hlc)
        }
        val fields =
            groupId(existing)?.let { gid ->
                mapOf(FIELD_GROUP_ID to CollabLwwRegister(CollabJsonValue.Str(gid), hlc))
            } ?: emptyMap()
        return CollabWireObject(
                version = CollabWireObject.VERSION,
                id = existing.id,
                kind = CollabKind.TAB_SPLIT,
                op = CollabOp.PATCH,
                hlc = hlc,
                title = existing.title,
                fields = fields,
                actorState = mapOf(normalizedDebtor to actorMap),
            )
            .withComputedDigest()
    }

    fun buildConfirmPaidPatch(
        existing: CollabWireObject,
        creditorId: String,
        debtorId: String,
        nowMs: Long,
    ): CollabWireObject {
        val hlc = CollabHlc.tick(nowMs, existing.hlc, creditorId)
        val normalizedCreditor = creditorId.lowercase()
        val normalizedDebtor = debtorId.lowercase()
        val actorMap =
            mapOf(
                "$CREDITOR_CONFIRM_PREFIX$normalizedDebtor" to
                    CollabLwwRegister(CollabJsonValue.Str("confirmed"), hlc)
            )
        val fields =
            groupId(existing)?.let { gid ->
                mapOf(FIELD_GROUP_ID to CollabLwwRegister(CollabJsonValue.Str(gid), hlc))
            } ?: emptyMap()
        return CollabWireObject(
                version = CollabWireObject.VERSION,
                id = existing.id,
                kind = CollabKind.TAB_SPLIT,
                op = CollabOp.PATCH,
                hlc = hlc,
                title = existing.title,
                fields = fields,
                actorState = mapOf(normalizedCreditor to actorMap),
            )
            .withComputedDigest()
    }

    fun creditorId(obj: CollabWireObject): String? =
        obj.fields[FIELD_CREDITOR_ID]?.value?.asStringOrNull()?.lowercase()

    fun currency(obj: CollabWireObject): String =
        obj.fields[FIELD_CURRENCY]?.value?.asStringOrNull() ?: "USD"

    fun totalMinor(obj: CollabWireObject): Long =
        obj.fields[FIELD_TOTAL_MINOR]?.value?.asLongOrNull()?.takeIf {
            it in 1L..PaymentRequestPayload.MAX_AMOUNT_MINOR
        } ?: 0L

    fun groupId(obj: CollabWireObject): String? =
        obj.fields[FIELD_GROUP_ID]?.value?.asStringOrNull()?.lowercase()

    fun sharesMinor(obj: CollabWireObject): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        for ((_, item) in obj.liveItems()) {
            val pid = item.data["participant_id"]?.asStringOrNull()?.lowercase() ?: continue
            val amt =
                item.data["amount_minor"]?.asLongOrNull()?.takeIf {
                    it in 1L..PaymentRequestPayload.MAX_AMOUNT_MINOR
                } ?: continue
            out[pid] = amt
        }
        if (out.isEmpty()) {
            val sharesField = obj.fields["shares_minor"]?.value as? CollabJsonValue.Obj
            sharesField?.entries?.forEach { (pid, rawAmt) ->
                val amt =
                    rawAmt.asLongOrNull()?.takeIf {
                        it in 1L..PaymentRequestPayload.MAX_AMOUNT_MINOR
                    } ?: return@forEach
                out[pid.lowercase()] = amt
            }
        }
        return out
    }

    fun settlementState(obj: CollabWireObject, debtorId: String): TabSettlementState {
        val normalizedDebtor = debtorId.lowercase()
        val creditor = creditorId(obj)
        if (creditor != null && normalizedDebtor == creditor) return TabSettlementState.CONFIRMED
        val confirmed = creditor?.let { cId ->
            obj.actorState[cId]
                ?.get("$CREDITOR_CONFIRM_PREFIX$normalizedDebtor")
                ?.value
                ?.asStringOrNull()
        }
        if (confirmed == "confirmed") return TabSettlementState.CONFIRMED
        val debtorStatus =
            obj.actorState[normalizedDebtor]?.get(ACTOR_KEY_PAYMENT_STATUS)?.value?.asStringOrNull()
        return if (debtorStatus == "claimed_paid") TabSettlementState.CLAIMED_PAID
        else TabSettlementState.OPEN
    }

    fun claimedRailWire(obj: CollabWireObject, debtorId: String): String? =
        obj.actorState[debtorId.lowercase()]?.get(ACTOR_KEY_RAIL)?.value?.asStringOrNull()

    /** Returns `(settledCount, totalDebtorsCount)` excluding the creditor. */
    fun settlementProgress(obj: CollabWireObject): Pair<Int, Int> {
        val creditor = creditorId(obj)
        val debtors = sharesMinor(obj).keys.filter { it != creditor }
        val settled = debtors.count { settlementState(obj, it) == TabSettlementState.CONFIRMED }
        return settled to debtors.size
    }
}
