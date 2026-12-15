package co.fallsoft.vipi.chat

import java.security.MessageDigest
import java.util.UUID

/**
 * Pure JVM CRDT spine for Vipi's unified E2EE collaborative objects (`collab_obj`).
 *
 * Exact cross-platform wire schema (matches iOS byte-for-byte):
 * ```json
 * {
 *   "version": 1,
 *   "id": "<uuid>",
 *   "kind": "tab_split" | "trip" | "checklist" | "availability" | "decision",
 *   "op": "create" | "patch" | "snapshot",
 *   "hlc": "<epoch_ms>-<seq_4d>-<actor_8>",
 *   "title": "...",
 *   "fields": { "<key>": { "v": <json>, "hlc": "..." } },
 *   "items": { "<item_id>": { "rank": "<frac_idx>", "deleted": false, "hlc": "...", "data": {...} } },
 *   "actor_state": { "<actor_id>": { "<key>": { "v": <json>, "hlc": "..." } } },
 *   "digest": "<8-hex-sha256>"
 * }
 * ```
 */
enum class CollabKind(val wire: String) {
    TAB_SPLIT("tab_split"),
    TRIP("trip"),
    CHECKLIST("checklist"),
    AVAILABILITY("availability"),
    DECISION("decision");

    companion object {
        fun fromWire(raw: String?): CollabKind? = entries.firstOrNull { it.wire == raw }
    }
}

enum class CollabOp(val wire: String) {
    CREATE("create"),
    PATCH("patch"),
    SNAPSHOT("snapshot");

    companion object {
        fun fromWire(raw: String?): CollabOp? = entries.firstOrNull { it.wire == raw }
    }
}

/** Deterministic Hybrid Logical Clock formatted as `<epoch_ms>-<seq_4d>-<actor_8>`. */
data class CollabHlc(
    val epochMs: Long,
    val seq: Int,
    val actor8: String,
) : Comparable<CollabHlc> {
    init {
        require(epochMs >= 0L) { "HLC epochMs must be non-negative" }
        require(seq in 0..MAX_SEQ) { "HLC seq out of range: $seq" }
        require(actor8.length in 1..8 && actor8.all { it in '0'..'9' || it in 'a'..'z' }) {
            "Invalid HLC actor8: $actor8"
        }
    }

    fun format(): String = "$epochMs-${seq.toString().padStart(4, '0')}-$actor8"

    override fun compareTo(other: CollabHlc): Int {
        val c1 = epochMs.compareTo(other.epochMs)
        if (c1 != 0) return c1
        val c2 = seq.compareTo(other.seq)
        if (c2 != 0) return c2
        return actor8.compareTo(other.actor8)
    }

    companion object {
        const val MAX_SEQ = 9999

        fun actor8FromId(actorId: String): String {
            val cleaned = actorId.lowercase().filter { it in '0'..'9' || it in 'a'..'z' }.take(8)
            return if (cleaned.isEmpty()) "00000000" else cleaned.padEnd(8, '0')
        }

        fun parse(raw: String?): CollabHlc? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split('-')
            if (parts.size != 3) return null
            val epoch = parts[0].toLongOrNull()?.takeIf { it >= 0L } ?: return null
            val seqStr = parts[1]
            if (seqStr.length != 4 || !seqStr.all { it.isDigit() }) return null
            val seq = seqStr.toIntOrNull()?.takeIf { it in 0..MAX_SEQ } ?: return null
            val actor = parts[2].lowercase()
            if (actor.length !in 1..8 || !actor.all { it in '0'..'9' || it in 'a'..'z' }) {
                return null
            }
            return CollabHlc(epoch, seq, actor)
        }

        fun tick(nowMs: Long, last: CollabHlc?, actorId: String): CollabHlc {
            val safeNow = nowMs.coerceAtLeast(1L)
            val a8 = actor8FromId(actorId)
            if (last == null || safeNow > last.epochMs) {
                return CollabHlc(safeNow, 0, a8)
            }
            return if (last.seq < MAX_SEQ) {
                CollabHlc(last.epochMs, last.seq + 1, a8)
            } else {
                CollabHlc(last.epochMs + 1L, 0, a8)
            }
        }

        fun receive(
            nowMs: Long,
            local: CollabHlc?,
            remote: CollabHlc,
            actorId: String,
        ): CollabHlc {
            val safeNow = nowMs.coerceAtLeast(1L)
            val a8 = actor8FromId(actorId)
            val maxEpoch = maxOf(safeNow, local?.epochMs ?: 0L, remote.epochMs)
            val nextSeq =
                when {
                    maxEpoch == local?.epochMs && maxEpoch == remote.epochMs ->
                        maxOf(local.seq, remote.seq) + 1
                    maxEpoch == local?.epochMs -> local.seq + 1
                    maxEpoch == remote.epochMs -> remote.seq + 1
                    else -> 0
                }
            return if (nextSeq <= MAX_SEQ) {
                CollabHlc(maxEpoch, nextSeq, a8)
            } else {
                CollabHlc(maxEpoch + 1L, 0, a8)
            }
        }
    }
}

/** LWW scalar register (`{ "v": <json>, "hlc": "..." }`). */
data class CollabLwwRegister(
    val value: CollabJsonValue,
    val hlc: CollabHlc,
)

/**
 * Fractional-indexed, tombstoned item (`{ "rank": "...", "deleted": false, "hlc": "...", "data":
 * {...} }`).
 */
data class CollabItem(
    val rank: String,
    val deleted: Boolean,
    val hlc: CollabHlc,
    val data: Map<String, CollabJsonValue> = emptyMap(),
)

/**
 * Conflict-free ASCII Base-62 fractional indexer guaranteeing strictly ordered sibling ranks
 * without renumbering existing items (`"0".."9" < "A".."Z" < "a".."z"`).
 */
object CollabFractionalIndex {
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private const val BASE = ALPHABET.length
    private const val MID_CHAR = 'V'
    const val MAX_RANK_LENGTH = 64

    fun isValidRank(rank: String): Boolean =
        rank.isNotEmpty() && rank.length <= MAX_RANK_LENGTH && rank.all { it in ALPHABET }

    fun between(before: String?, after: String?): String {
        val lo = before?.takeIf { it.isNotEmpty() }
        val hi = after?.takeIf { it.isNotEmpty() }
        if (lo == null && hi == null) return "a0"
        if (lo != null && hi != null) {
            require(lo < hi) { "Fractional index bounds must satisfy before < after ($lo >= $hi)" }
        }
        val prefix = StringBuilder()
        var i = 0
        while (i < MAX_RANK_LENGTH - 1) {
            val loIdx = if (lo != null && i < lo.length) digit(lo[i]) else 0
            val hiIdx = if (hi != null && i < hi.length) digit(hi[i]) else BASE
            if (loIdx + 1 < hiIdx) {
                val mid = (loIdx + hiIdx) / 2
                prefix.append(ALPHABET[mid])
                return prefix.toString()
            }
            if (lo != null && i < lo.length) {
                prefix.append(lo[i])
            } else {
                prefix.append(ALPHABET[0])
            }
            i++
        }
        return prefix.append(MID_CHAR).toString()
    }

    private fun digit(ch: Char): Int {
        val idx = ALPHABET.indexOf(ch)
        require(idx >= 0) { "Invalid fractional index char: $ch" }
        return idx
    }
}

/** Complete wire and materialized representation of a `VipiCollab` CRDT object (`collab_obj`). */
data class CollabWireObject(
    val version: Int = VERSION,
    val id: String,
    val kind: CollabKind,
    val op: CollabOp,
    val hlc: CollabHlc,
    val title: String,
    val fields: Map<String, CollabLwwRegister> = emptyMap(),
    val items: Map<String, CollabItem> = emptyMap(),
    val actorState: Map<String, Map<String, CollabLwwRegister>> = emptyMap(),
    val digest: String = "",
) {
    /** Returns a copy with deterministically recomputed 8-hex SHA-256 state digest. */
    fun withComputedDigest(): CollabWireObject = copy(digest = VipiCollabCore.computeDigest(this))

    /** Returns non-deleted items sorted deterministically by fractional index rank, then ID. */
    fun liveItems(): List<Pair<String, CollabItem>> =
        items.entries
            .filter { !it.value.deleted }
            .sortedWith(compareBy<Map.Entry<String, CollabItem>>({ it.value.rank }, { it.key }))
            .map { it.key to it.value }

    /** Serializes to the exact cross-platform `collab_obj` wire JSON format. */
    fun encodeJson(): String {
        val normalized = if (digest.length == DIGEST_HEX_LENGTH) this else withComputedDigest()
        val sb = StringBuilder(256)
        sb.append("{\"version\":").append(normalized.version)
        sb.append(",\"id\":")
        CollabJsonValue.appendEscapedString(sb, normalized.id)
        sb.append(",\"kind\":")
        CollabJsonValue.appendEscapedString(sb, normalized.kind.wire)
        sb.append(",\"op\":")
        CollabJsonValue.appendEscapedString(sb, normalized.op.wire)
        sb.append(",\"hlc\":")
        CollabJsonValue.appendEscapedString(sb, normalized.hlc.format())
        sb.append(",\"title\":")
        CollabJsonValue.appendEscapedString(sb, normalized.title)
        sb.append(",\"fields\":{")
        normalized.fields.keys.sorted().forEachIndexed { idx, key ->
            if (idx > 0) sb.append(',')
            CollabJsonValue.appendEscapedString(sb, key)
            sb.append(':')
            appendRegister(sb, normalized.fields.getValue(key))
        }
        sb.append("},\"items\":{")
        normalized.items.keys.sorted().forEachIndexed { idx, itemId ->
            if (idx > 0) sb.append(',')
            val item = normalized.items.getValue(itemId)
            CollabJsonValue.appendEscapedString(sb, itemId)
            sb.append(":{\"rank\":")
            CollabJsonValue.appendEscapedString(sb, item.rank)
            sb.append(",\"deleted\":").append(item.deleted)
            sb.append(",\"hlc\":")
            CollabJsonValue.appendEscapedString(sb, item.hlc.format())
            sb.append(",\"data\":")
            CollabJsonValue.appendJson(sb, CollabJsonValue.Obj(item.data))
            sb.append('}')
        }
        sb.append("},\"actor_state\":{")
        normalized.actorState.keys.sorted().forEachIndexed { aIdx, actorId ->
            if (aIdx > 0) sb.append(',')
            CollabJsonValue.appendEscapedString(sb, actorId)
            sb.append(":{")
            val actorMap = normalized.actorState.getValue(actorId)
            actorMap.keys.sorted().forEachIndexed { kIdx, key ->
                if (kIdx > 0) sb.append(',')
                CollabJsonValue.appendEscapedString(sb, key)
                sb.append(':')
                appendRegister(sb, actorMap.getValue(key))
            }
            sb.append('}')
        }
        sb.append("},\"digest\":")
        CollabJsonValue.appendEscapedString(sb, normalized.digest)
        sb.append('}')
        return sb.toString()
    }

    companion object {
        const val FIELD_NAME = "collab_obj"
        const val VERSION = 1
        const val DIGEST_HEX_LENGTH = 8
        const val MAX_TITLE_LENGTH = 200
        const val MAX_FIELDS_COUNT = 128
        const val MAX_ITEMS_COUNT = 256
        const val MAX_ACTORS_COUNT = 64
        const val MAX_ACTOR_ENTRIES_COUNT = 64
        const val MAX_KEY_LENGTH = 64
        const val MAX_ITEM_DATA_COUNT = 64

        private fun appendRegister(sb: StringBuilder, reg: CollabLwwRegister) {
            sb.append("{\"v\":")
            CollabJsonValue.appendJson(sb, reg.value)
            sb.append(",\"hlc\":")
            CollabJsonValue.appendEscapedString(sb, reg.hlc.format())
            sb.append('}')
        }

        /** Fault-tolerant pure-JVM parser for `collab_obj` wire JSON. */
        fun parseJson(json: String): CollabWireObject? {
            val root = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
            return fromJsonValue(root)
        }

        fun fromJsonValue(root: CollabJsonValue.Obj): CollabWireObject? {
            val entries = root.entries
            val version = entries["version"]?.asLongOrNull() ?: return null
            if (version != VERSION.toLong()) return null
            val rawId = entries["id"]?.asStringOrNull()?.trim() ?: return null
            val id = runCatching { UUID.fromString(rawId).toString() }.getOrNull() ?: return null
            val kind = CollabKind.fromWire(entries["kind"]?.asStringOrNull()) ?: return null
            val op = CollabOp.fromWire(entries["op"]?.asStringOrNull()) ?: return null
            val hlc = CollabHlc.parse(entries["hlc"]?.asStringOrNull()) ?: return null
            val rawTitle = entries["title"]?.asStringOrNull() ?: ""
            val title = sanitizeTitle(rawTitle)

            val fields = LinkedHashMap<String, CollabLwwRegister>()
            val rawFields = entries["fields"] as? CollabJsonValue.Obj
            if (rawFields != null) {
                if (rawFields.entries.size > MAX_FIELDS_COUNT) return null
                for ((k, v) in rawFields.entries) {
                    if (k.isEmpty() || k.length > MAX_KEY_LENGTH) return null
                    val reg = parseRegister(v) ?: return null
                    fields[k] = reg
                }
            }

            val items = LinkedHashMap<String, CollabItem>()
            val rawItems = entries["items"] as? CollabJsonValue.Obj
            if (rawItems != null) {
                if (rawItems.entries.size > MAX_ITEMS_COUNT) return null
                for ((itemId, v) in rawItems.entries) {
                    if (itemId.isEmpty() || itemId.length > MAX_KEY_LENGTH) return null
                    val item = parseItem(v) ?: return null
                    items[itemId] = item
                }
            }

            val actorState = LinkedHashMap<String, Map<String, CollabLwwRegister>>()
            val rawActors = entries["actor_state"] as? CollabJsonValue.Obj
            if (rawActors != null) {
                if (rawActors.entries.size > MAX_ACTORS_COUNT) return null
                for ((actorId, actorVal) in rawActors.entries) {
                    val normalizedActor = actorId.lowercase()
                    if (normalizedActor.isEmpty() || normalizedActor.length > MAX_KEY_LENGTH) {
                        return null
                    }
                    val actorObj = actorVal as? CollabJsonValue.Obj ?: return null
                    if (actorObj.entries.size > MAX_ACTOR_ENTRIES_COUNT) return null
                    val regs = LinkedHashMap<String, CollabLwwRegister>()
                    for ((k, v) in actorObj.entries) {
                        if (k.isEmpty() || k.length > MAX_KEY_LENGTH) return null
                        val reg = parseRegister(v) ?: return null
                        regs[k] = reg
                    }
                    if (regs.isNotEmpty()) actorState[normalizedActor] = regs
                }
            }

            val rawDigest = entries["digest"]?.asStringOrNull()?.lowercase()?.trim().orEmpty()
            if (
                rawDigest.isNotEmpty() &&
                    (rawDigest.length != DIGEST_HEX_LENGTH ||
                        !rawDigest.all { it in "0123456789abcdef" })
            ) {
                return null
            }
            val obj =
                CollabWireObject(
                    version = VERSION,
                    id = id,
                    kind = kind,
                    op = op,
                    hlc = hlc,
                    title = title,
                    fields = fields,
                    items = items,
                    actorState = actorState,
                    digest = rawDigest,
                )
            val computed = VipiCollabCore.computeDigest(obj)
            val finalDigest = if (rawDigest.isNotEmpty()) rawDigest else computed
            return obj.copy(digest = finalDigest)
        }

        fun sanitizeTitle(raw: String): String =
            raw.filterNot { it.isISOControl() }.trim().take(MAX_TITLE_LENGTH)

        private fun parseRegister(value: CollabJsonValue): CollabLwwRegister? {
            val obj = value as? CollabJsonValue.Obj ?: return null
            val v = obj.entries["v"] ?: return null
            val hlc = CollabHlc.parse(obj.entries["hlc"]?.asStringOrNull()) ?: return null
            return CollabLwwRegister(value = v, hlc = hlc)
        }

        private fun parseItem(value: CollabJsonValue): CollabItem? {
            val obj = value as? CollabJsonValue.Obj ?: return null
            val rank =
                obj.entries["rank"]?.asStringOrNull()?.takeIf(CollabFractionalIndex::isValidRank)
                    ?: return null
            val deleted = obj.entries["deleted"]?.asBoolOrNull() ?: return null
            val hlc = CollabHlc.parse(obj.entries["hlc"]?.asStringOrNull()) ?: return null
            val dataObj = obj.entries["data"] as? CollabJsonValue.Obj
            val dataEntries = dataObj?.entries ?: emptyMap()
            if (dataEntries.size > MAX_ITEM_DATA_COUNT) return null
            return CollabItem(rank = rank, deleted = deleted, hlc = hlc, data = dataEntries)
        }
    }
}

/** Deterministic CRDT merge & SHA-256 digest engine for [CollabWireObject]. */
object VipiCollabCore {
    fun mergeRegisters(a: CollabLwwRegister, b: CollabLwwRegister): CollabLwwRegister {
        val cmp = a.hlc.compareTo(b.hlc)
        if (cmp > 0) return a
        if (cmp < 0) return b
        return if (a.value.toCanonicalJson() >= b.value.toCanonicalJson()) a else b
    }

    fun mergeItems(a: CollabItem, b: CollabItem): CollabItem {
        val cmp = a.hlc.compareTo(b.hlc)
        if (cmp > 0) return a
        if (cmp < 0) return b
        if (a.deleted != b.deleted) return if (a.deleted) a else b
        val rankCmp = a.rank.compareTo(b.rank)
        if (rankCmp != 0) return if (rankCmp > 0) a else b
        val aData = CollabJsonValue.Obj(a.data).toCanonicalJson()
        val bData = CollabJsonValue.Obj(b.data).toCanonicalJson()
        return if (aData >= bData) a else b
    }

    private val TAB_SPLIT_PROTECTED_FIELDS =
        setOf(
            TabSplitCollabCodec.FIELD_CREDITOR_ID,
            TabSplitCollabCodec.FIELD_TOTAL_MINOR,
            TabSplitCollabCodec.FIELD_CURRENCY,
            "mode",
            "shares_minor",
            "creditor_rails",
            TabSplitCollabCodec.FIELD_GROUP_ID,
        )

    /**
     * Restricts ALL incoming collaborative operations (`CREATE`, `PATCH`, and `SNAPSHOT`) so that
     * `actor_state` updates may ONLY target [authenticatedSenderId], rejects initial `tab_split`
     * `CREATE`/`SNAPSHOT` whose `creditor_id` does not match [authenticatedSenderId], and enforces
     * `tab_split` creator/creditor field & share/receipt item protection against debtor tampering.
     */
    fun sanitizeIncomingForSender(
        incoming: CollabWireObject,
        authenticatedSenderId: String,
        existing: CollabWireObject? = null,
    ): CollabWireObject? {
        val normalizedSender = authenticatedSenderId.lowercase()
        val own =
            incoming.actorState[normalizedSender] ?: incoming.actorState[authenticatedSenderId]
        val filteredActors = if (own != null) mapOf(normalizedSender to own) else emptyMap()

        var filteredFields = incoming.fields
        var filteredItems = incoming.items
        var safeTitle = incoming.title
        if (incoming.kind == CollabKind.TAB_SPLIT) {
            if (
                existing == null &&
                    (incoming.op == CollabOp.CREATE || incoming.op == CollabOp.SNAPSHOT)
            ) {
                val claimedCreditor = TabSplitCollabCodec.creditorId(incoming)
                if (claimedCreditor != normalizedSender) return null
            }
            val existingCreditor = existing?.let { TabSplitCollabCodec.creditorId(it) }
            val stripProtected =
                when {
                    existing != null ->
                        existingCreditor == null || normalizedSender != existingCreditor
                    incoming.op == CollabOp.PATCH -> true
                    else -> false
                }
            if (stripProtected) {
                filteredFields = incoming.fields.filterKeys { it !in TAB_SPLIT_PROTECTED_FIELDS }
                filteredItems =
                    incoming.items.filterKeys {
                        !it.startsWith("share:") && !it.startsWith("receipt:")
                    }
                if (existing != null) safeTitle = existing.title
            }
        }
        return incoming.copy(
            title = safeTitle,
            fields = filteredFields,
            items = filteredItems,
            actorState = filteredActors,
        )
    }

    /**
     * Commutative, associative, idempotent CRDT merge of two [CollabWireObject] states with the
     * same `id` and `kind`.
     */
    fun merge(local: CollabWireObject, remote: CollabWireObject): CollabWireObject {
        require(local.id == remote.id && local.kind == remote.kind) {
            "Cannot merge different collab objects (${local.id}/${local.kind} vs ${remote.id}/${remote.kind})"
        }
        val mergedHlc = if (local.hlc >= remote.hlc) local.hlc else remote.hlc
        val mergedTitle =
            when {
                local.title.isEmpty() -> remote.title
                remote.title.isEmpty() -> local.title
                local.hlc > remote.hlc -> local.title
                remote.hlc > local.hlc -> remote.title
                else -> if (local.title >= remote.title) local.title else remote.title
            }

        val mergedFields = LinkedHashMap<String, CollabLwwRegister>()
        for (k in (local.fields.keys + remote.fields.keys).sorted()) {
            val a = local.fields[k]
            val b = remote.fields[k]
            mergedFields[k] =
                when {
                    a == null -> b!!
                    b == null -> a
                    else -> mergeRegisters(a, b)
                }
        }

        val mergedItems = LinkedHashMap<String, CollabItem>()
        for (id in (local.items.keys + remote.items.keys).sorted()) {
            val a = local.items[id]
            val b = remote.items[id]
            mergedItems[id] =
                when {
                    a == null -> b!!
                    b == null -> a
                    else -> mergeItems(a, b)
                }
        }

        val mergedActors = LinkedHashMap<String, Map<String, CollabLwwRegister>>()
        for (actor in (local.actorState.keys + remote.actorState.keys).sorted()) {
            val aMap = local.actorState[actor].orEmpty()
            val bMap = remote.actorState[actor].orEmpty()
            val combined = LinkedHashMap<String, CollabLwwRegister>()
            for (k in (aMap.keys + bMap.keys).sorted()) {
                val a = aMap[k]
                val b = bMap[k]
                combined[k] =
                    when {
                        a == null -> b!!
                        b == null -> a
                        else -> mergeRegisters(a, b)
                    }
            }
            if (combined.isNotEmpty()) mergedActors[actor] = combined
        }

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
        return merged.withComputedDigest()
    }

    /** Computes deterministic 8-lowercase-hex SHA-256 digest over canonical sorted CRDT state. */
    fun computeDigest(obj: CollabWireObject): String {
        val sb = StringBuilder(256)
        sb.append("v").append(obj.version).append('\n')
        sb.append(obj.id).append('\n')
        sb.append(obj.kind.wire).append('\n')
        sb.append(obj.title).append('\n')
        for (k in obj.fields.keys.sorted()) {
            val reg = obj.fields.getValue(k)
            sb.append("F:")
                .append(k)
                .append('=')
                .append(reg.hlc.format())
                .append(':')
                .append(reg.value.toCanonicalJson())
                .append('\n')
        }
        for (itemId in obj.items.keys.sorted()) {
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
        for (actorId in obj.actorState.keys.sorted()) {
            val actorMap = obj.actorState.getValue(actorId)
            for (k in actorMap.keys.sorted()) {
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
