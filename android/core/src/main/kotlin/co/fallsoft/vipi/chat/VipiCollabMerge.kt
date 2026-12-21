package co.fallsoft.vipi.chat

import java.security.MessageDigest

/**
 * Deterministic CRDT merge, sender-authority / `tab_split` immutability sanitizer, and SHA-256
 * digest engine for [CollabWireObject] (cross-platform parity with iOS `VipiCollabMerge.swift`).
 */
object VipiCollabCore {
    private val IMMUTABLE_TAB_SPLIT_FIELDS: Set<String> =
        setOf("creditor_id", "currency", "total_minor", "shares_minor")

    private fun compareScalar(a: String, b: String): Int =
        CollabJsonValue.UNICODE_SCALAR_COMPARATOR.compare(a, b)

    fun mergeRegisters(a: CollabLwwRegister, b: CollabLwwRegister): CollabLwwRegister {
        val cmp = a.hlc.compareTo(b.hlc)
        if (cmp > 0) return a
        if (cmp < 0) return b
        return if (compareScalar(a.value.toCanonicalJson(), b.value.toCanonicalJson()) >= 0) a
        else b
    }

    fun mergeItems(a: CollabItem, b: CollabItem): CollabItem {
        val cmp = a.hlc.compareTo(b.hlc)
        if (cmp > 0) return a
        if (cmp < 0) return b
        if (a.deleted != b.deleted) return if (a.deleted) a else b
        val rankCmp = compareScalar(a.rank, b.rank)
        if (rankCmp != 0) return if (rankCmp > 0) a else b
        val aData = CollabJsonValue.Obj(a.data).toCanonicalJson()
        val bData = CollabJsonValue.Obj(b.data).toCanonicalJson()
        return if (compareScalar(aData, bData) >= 0) a else b
    }

    /**
     * Restricts ALL incoming collaborative operations (`CREATE`, `PATCH`, and `SNAPSHOT`) so that:
     * - `actor_state` updates may ONLY target [authenticatedSenderId].
     * - Initial `tab_split` `PATCH` when [existing] is `null` is rejected.
     * - Initial `tab_split` `CREATE`/`SNAPSHOT` requires a valid UUID `creditor_id` matching
     *   [authenticatedSenderId].
     * - Once a `tab_split` exists locally (`existing != null`), core financial terms
     *   (`creditor_id`, `currency`, `total_minor`, `shares_minor`, `share:*` items, and any item
     *   carrying `participant_id`) and non-empty `title` are frozen even on creditor-authored
     *   `PATCH` and `SNAPSHOT` messages.
     * - Non-creditors cannot mutate any `tab_split` field, item, or title.
     * - Incoming HLC timestamps are clamped to `[nowMs] + 24h` (resetting `seq = 0`).
     */
    private fun filterTabSplitPayload(
        incoming: CollabWireObject,
        normalizedSender: String,
        existing: CollabWireObject?,
    ): Triple<String, Map<String, CollabLwwRegister>, Map<String, CollabItem>>? {
        if (existing == null) {
            if (incoming.op == CollabOp.PATCH) return null
            val claimedCreditor = TabSplitCollabCodec.creditorId(incoming) ?: return null
            val validUuid = parseCanonicalUuid(claimedCreditor) ?: return null
            if (validUuid.toString() != normalizedSender) return null
            return Triple(incoming.title, incoming.fields, incoming.items)
        }
        val existingCreditor = TabSplitCollabCodec.creditorId(existing)
        if (existingCreditor == null || normalizedSender != existingCreditor) {
            return Triple(existing.title, emptyMap(), emptyMap())
        }
        val fields = incoming.fields.filterKeys { it !in IMMUTABLE_TAB_SPLIT_FIELDS }
        val items =
            incoming.items.filter { (itemId, candidate) ->
                !itemId.startsWith("share:") &&
                    !candidate.data.containsKey("participant_id") &&
                    existing.items[itemId]?.data?.containsKey("participant_id") != true
            }
        val title = if (existing.title.isNotEmpty()) existing.title else incoming.title
        return Triple(title, fields, items)
    }

    private fun clampPayloadTimestamps(obj: CollabWireObject, nowMs: Long): CollabWireObject =
        obj.copy(
            hlc = CollabHlc.clamp(obj.hlc, nowMs),
            fields =
                obj.fields.mapValues { (_, reg) ->
                    reg.copy(hlc = CollabHlc.clamp(reg.hlc, nowMs))
                },
            items =
                obj.items.mapValues { (_, item) ->
                    item.copy(hlc = CollabHlc.clamp(item.hlc, nowMs))
                },
            actorState =
                obj.actorState.mapValues { (_, regs) ->
                    regs.mapValues { (_, reg) -> reg.copy(hlc = CollabHlc.clamp(reg.hlc, nowMs)) }
                },
        )

    fun sanitizeIncomingForSender(
        incoming: CollabWireObject,
        authenticatedSenderId: String,
        existing: CollabWireObject? = null,
        nowMs: Long? = null,
    ): CollabWireObject? {
        val normalizedSender = authenticatedSenderId.lowercase()
        val own =
            incoming.actorState[normalizedSender] ?: incoming.actorState[authenticatedSenderId]
        val filteredActors = if (own != null) mapOf(normalizedSender to own) else emptyMap()
        val (safeTitle, filteredFields, filteredItems) =
            if (incoming.kind == CollabKind.TAB_SPLIT) {
                filterTabSplitPayload(incoming, normalizedSender, existing) ?: return null
            } else {
                Triple(incoming.title, incoming.fields, incoming.items)
            }
        val base =
            incoming.copy(
                title = safeTitle,
                fields = filteredFields,
                items = filteredItems,
                actorState = filteredActors,
            )
        val clamped = if (nowMs != null) clampPayloadTimestamps(base, nowMs) else base
        return clamped.withComputedDigest()
    }

    /**
     * Bounded, commutative, associative, idempotent CRDT merge returning `null` if the post-merge
     * state exceeds `fields.size <= 128`, `items.size <= 256`, per-actor register count `<= 64`, or
     * serialized object size `<= 64 KiB`.
     */
    fun mergeOrNull(
        local: CollabWireObject,
        remote: CollabWireObject,
        maxActors: Int? = null,
    ): CollabWireObject? {
        if (local.id != remote.id || local.kind != remote.kind) return null
        val mergedHlc = if (local.hlc >= remote.hlc) local.hlc else remote.hlc
        val mergedTitle =
            when {
                local.title.isEmpty() -> remote.title
                remote.title.isEmpty() -> local.title
                local.hlc > remote.hlc -> local.title
                remote.hlc > local.hlc -> remote.title
                else ->
                    if (compareScalar(local.title, remote.title) >= 0) local.title else remote.title
            }

        val mergedFields =
            mergeRegisterMap(local.fields, remote.fields, CollabWireObject.MAX_FIELDS_COUNT)
                ?: return null
        val mergedItems =
            mergeItemMap(local.items, remote.items, CollabWireObject.MAX_ITEMS_COUNT) ?: return null
        val mergedActors =
            mergeActorStates(local.actorState, remote.actorState, maxActors) ?: return null

        val merged =
            CollabWireObject(
                    version = CollabWireObject.VERSION,
                    id = local.id,
                    kind = local.kind,
                    op = CollabOp.SNAPSHOT,
                    hlc = mergedHlc,
                    title = mergedTitle,
                    fields = mergedFields,
                    items = mergedItems,
                    actorState = mergedActors,
                )
                .withComputedDigest()
        if (
            merged.encodeJson().toByteArray(Charsets.UTF_8).size >
                CollabWireObject.MAX_SERIALIZED_OBJECT_BYTES
        ) {
            return null
        }
        return merged
    }

    private fun mergeRegisterMap(
        local: Map<String, CollabLwwRegister>,
        remote: Map<String, CollabLwwRegister>,
        maxEntries: Int,
    ): LinkedHashMap<String, CollabLwwRegister>? {
        val merged = LinkedHashMap<String, CollabLwwRegister>()
        for (k in
            (local.keys + remote.keys).sortedWith(CollabJsonValue.UNICODE_SCALAR_COMPARATOR)) {
            val a = local[k]
            val b = remote[k]
            merged[k] =
                when {
                    a == null -> b!!
                    b == null -> a
                    else -> mergeRegisters(a, b)
                }
        }
        return if (merged.size > maxEntries) null else merged
    }

    private fun mergeItemMap(
        local: Map<String, CollabItem>,
        remote: Map<String, CollabItem>,
        maxEntries: Int,
    ): LinkedHashMap<String, CollabItem>? {
        val merged = LinkedHashMap<String, CollabItem>()
        for (id in
            (local.keys + remote.keys).sortedWith(CollabJsonValue.UNICODE_SCALAR_COMPARATOR)) {
            val a = local[id]
            val b = remote[id]
            merged[id] =
                when {
                    a == null -> b!!
                    b == null -> a
                    else -> mergeItems(a, b)
                }
        }
        return if (merged.size > maxEntries) null else merged
    }

    private fun mergeActorStates(
        local: Map<String, Map<String, CollabLwwRegister>>,
        remote: Map<String, Map<String, CollabLwwRegister>>,
        maxActors: Int?,
    ): Map<String, Map<String, CollabLwwRegister>>? {
        val rawActors = LinkedHashMap<String, Map<String, CollabLwwRegister>>()
        for (actor in
            (local.keys + remote.keys).sortedWith(CollabJsonValue.UNICODE_SCALAR_COMPARATOR)) {
            val combined =
                mergeRegisterMap(
                    local[actor].orEmpty(),
                    remote[actor].orEmpty(),
                    CollabWireObject.MAX_ACTOR_ENTRIES_COUNT,
                ) ?: return null
            if (combined.isNotEmpty()) rawActors[actor] = combined
        }
        if (maxActors == null || rawActors.size <= maxActors) return rawActors
        return rawActors.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Map<String, CollabLwwRegister>>> { e ->
                        e.value.values.maxOfOrNull { it.hlc }
                    }
                    .thenBy(CollabJsonValue.UNICODE_SCALAR_COMPARATOR) { it.key }
            )
            .take(maxActors)
            .associateTo(LinkedHashMap(maxActors)) { it.key to it.value }
    }

    /**
     * Commutative, associative, idempotent CRDT merge of two [CollabWireObject] states with the
     * same `id` and `kind`. Throws [IllegalArgumentException] if the merged object exceeds CRDT
     * bounds (`fields <= 128`, `items <= 256`, actor entries `<= 64`, serialized size `<= 64 KiB`).
     */
    fun merge(local: CollabWireObject, remote: CollabWireObject): CollabWireObject {
        require(local.id == remote.id && local.kind == remote.kind) {
            "Cannot merge different collab objects (${local.id}/${local.kind} vs ${remote.id}/${remote.kind})"
        }
        return requireNotNull(mergeOrNull(local, remote)) {
            "Merged collab object exceeds CRDT bounds"
        }
    }

    /**
     * Computes deterministic 8-lowercase-hex SHA-256 digest over canonical Unicode-scalar-sorted
     * CRDT state.
     */
    fun computeDigest(obj: CollabWireObject): String {
        val sb = StringBuilder(256)
        sb.append("v").append(obj.version).append('\n')
        sb.append(obj.id).append('\n')
        sb.append(obj.kind.wire).append('\n')
        sb.append(obj.title).append('\n')
        for (k in obj.fields.keys.sortedWith(CollabJsonValue.UNICODE_SCALAR_COMPARATOR)) {
            val reg = obj.fields.getValue(k)
            sb.append("F:")
                .append(k)
                .append('=')
                .append(reg.hlc.format())
                .append(':')
                .append(reg.value.toCanonicalJson())
                .append('\n')
        }
        for (itemId in obj.items.keys.sortedWith(CollabJsonValue.UNICODE_SCALAR_COMPARATOR)) {
            val item = obj.items.getValue(itemId)
            sb.append("I:")
                .append(itemId)
                .append('=')
                .append(item.hlc.format())
                .append(':')
                .append(item.rank)
                .append(':')
                .append(item.deleted)
                .append(':')
                .append(CollabJsonValue.Obj(item.data).toCanonicalJson())
                .append('\n')
        }
        for (actorId in obj.actorState.keys.sortedWith(CollabJsonValue.UNICODE_SCALAR_COMPARATOR)) {
            val actorMap = obj.actorState.getValue(actorId)
            for (k in actorMap.keys.sortedWith(CollabJsonValue.UNICODE_SCALAR_COMPARATOR)) {
                val reg = actorMap.getValue(k)
                sb.append("A:")
                    .append(actorId)
                    .append(':')
                    .append(k)
                    .append('=')
                    .append(reg.hlc.format())
                    .append(':')
                    .append(reg.value.toCanonicalJson())
                    .append('\n')
            }
        }
        val hash =
            MessageDigest.getInstance("SHA-256").digest(sb.toString().toByteArray(Charsets.UTF_8))
        val hex = StringBuilder(8)
        for (i in 0 until 4) {
            val b = hash[i].toInt() and 0xFF
            hex.append(HEX_CHARS[b ushr 4])
            hex.append(HEX_CHARS[b and 0x0F])
        }
        return hex.toString()
    }

    private const val HEX_CHARS = "0123456789abcdef"
}
