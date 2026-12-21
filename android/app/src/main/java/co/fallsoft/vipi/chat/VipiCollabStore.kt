package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupsV2Policy
import co.fallsoft.vipi.immersion.ConversationRef
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONObject

/*
 * VipiCollabStore — encrypted local vault persistence and CRDT merge coordinator for unified
 * E2EE collaborative objects (`collab_obj`).
 *
 * Ownership: Stores merged `CollabWireObject` JSON records in `VaultStore` under
 * `kind = "collab-object"` keyed `<scope_conv>/<obj_id>`.
 * Security/failure invariants: Strictly fails closed on unaccepted Message Requests (`!isTrusted`),
 * blocked peers, and peers needing identity recovery; enforces authenticated actor ownership on
 * incoming `PATCH` operations; atomically purged on conversation delete, group leave, and account
 * deletion.
 */
internal object VipiCollabStore {
    const val KIND_OBJECT = "collab-object"
    private const val MAX_WIRED_PAYLOAD_BYTES = 62_000
    private val globalPurgeEpoch = AtomicLong(0L)

    fun currentPurgeEpoch(): Long = globalPurgeEpoch.get()

    fun bumpGlobalPurgeEpoch() {
        globalPurgeEpoch.incrementAndGet()
    }

    fun objectKey(ref: ConversationRef, objectId: String): String = "${ref.storageKey}/$objectId"

    fun toJson(obj: CollabWireObject): JSONObject = JSONObject(obj.encodeJson())

    fun parseJson(raw: Any?): CollabWireObject? {
        val jsonStr =
            when (raw) {
                is JSONObject -> raw.toString()
                is String -> raw
                else -> return null
            }
        CollabWireObject.parseJson(jsonStr)?.let {
            return it
        }
        return parseLargePollOrRsvpJson(jsonStr)
    }

    /**
     * Lifts the actor cap up to [GroupsV2Policy.MAX_POLL_OR_RSVP_ACTORS] (`500`) for large-group
     * `decision` (polls) and `availability` (RSVPs) objects while keeping `tab_split` (`<= 32`) and
     * collaborative lists tightly bounded.
     */
    private fun parseLargePollOrRsvpJson(jsonStr: String): CollabWireObject? {
        val root = CollabJsonValue.parse(jsonStr) as? CollabJsonValue.Obj ?: return null
        val entries = root.entries
        if (entries["version"]?.asLongOrNull() != CollabWireObject.VERSION.toLong()) return null
        val kind = CollabKind.fromWire(entries["kind"]?.asStringOrNull()) ?: return null
        if (kind != CollabKind.DECISION && kind != CollabKind.AVAILABILITY) return null
        val rawActors = entries["actor_state"] as? CollabJsonValue.Obj ?: return null
        if (
            rawActors.entries.size !in
                (CollabWireObject.MAX_ACTORS_COUNT + 1)..GroupsV2Policy.MAX_POLL_OR_RSVP_ACTORS
        ) {
            return null
        }
        val strippedRoot =
            CollabJsonValue.Obj(
                entries.toMutableMap().apply {
                    put("actor_state", CollabJsonValue.Obj(emptyMap()))
                    put("digest", CollabJsonValue.Str(""))
                }
            )
        val base = CollabWireObject.fromJsonValue(strippedRoot) ?: return null
        val actorState =
            LinkedHashMap<String, Map<String, CollabLwwRegister>>(rawActors.entries.size)
        for ((actorId, actorVal) in rawActors.entries) {
            val normalizedActor = actorId.lowercase()
            if (
                normalizedActor.isEmpty() ||
                    normalizedActor.length > CollabWireObject.MAX_KEY_LENGTH
            ) {
                return null
            }
            val actorObj = actorVal as? CollabJsonValue.Obj ?: return null
            if (actorObj.entries.size > CollabWireObject.MAX_ACTOR_ENTRIES_COUNT) return null
            val regs = LinkedHashMap<String, CollabLwwRegister>(actorObj.entries.size)
            for ((k, v) in actorObj.entries) {
                if (k.isEmpty() || k.length > CollabWireObject.MAX_KEY_LENGTH) return null
                val regObj = v as? CollabJsonValue.Obj ?: return null
                val regVal = regObj.entries["v"] ?: return null
                if (!CollabWireObject.isValueWithinBounds(regVal)) return null
                val regHlc = CollabHlc.parse(regObj.entries["hlc"]?.asStringOrNull()) ?: return null
                regs[k] = CollabLwwRegister(value = regVal, hlc = regHlc)
            }
            if (regs.isNotEmpty()) actorState[normalizedActor] = regs
        }
        val rawDigest = entries["digest"]?.asStringOrNull()?.lowercase()?.trim().orEmpty()
        val full = base.copy(actorState = actorState, digest = rawDigest)
        val computed = VipiCollabCore.computeDigest(full)
        if (rawDigest.isNotEmpty() && rawDigest != computed) return null
        return full.copy(digest = computed)
    }

    fun writeWireIfFits(payload: JSONObject, obj: CollabWireObject): Boolean {
        val json = toJson(obj)
        payload.put(CollabWireObject.FIELD_NAME, json)
        if (payload.toString().toByteArray(Charsets.UTF_8).size > MAX_WIRED_PAYLOAD_BYTES) {
            payload.remove(CollabWireObject.FIELD_NAME)
            return false
        }
        return true
    }

    /** Optimistically merges and persists a locally created or edited collaborative object. */
    fun applyLocal(
        vault: VaultStore,
        ref: ConversationRef,
        incoming: CollabWireObject,
    ): CollabWireObject = vault.transaction { applyLocalInTransaction(vault, ref, incoming) }

    private fun maxActorsFor(kind: CollabKind): Int =
        when (kind) {
            CollabKind.DECISION,
            CollabKind.AVAILABILITY -> GroupsV2Policy.MAX_POLL_OR_RSVP_ACTORS
            else -> CollabWireObject.MAX_ACTORS_COUNT
        }

    /**
     * Deterministically bounds `actorState` to the kind's cap (500 for polls/RSVPs, 64 otherwise)
     * before vault write so a 501st voter after member churn never bricks or wipes an existing
     * poll/RSVP. Keeps the most recently active actors (tie-broken by canonical actor ID).
     */
    internal fun capMergedActors(obj: CollabWireObject): CollabWireObject {
        val limit = maxActorsFor(obj.kind)
        if (obj.actorState.size <= limit) return obj
        val retained =
            obj.actorState.entries
                .sortedWith(
                    compareByDescending<Map.Entry<String, Map<String, CollabLwwRegister>>> { entry
                            ->
                            entry.value.values.maxOfOrNull { it.hlc }
                        }
                        .thenBy(CollabJsonValue.UNICODE_SCALAR_COMPARATOR) { it.key }
                )
                .take(limit)
                .associateTo(LinkedHashMap(limit)) { it.key to it.value }
        return obj.copy(actorState = retained).withComputedDigest()
    }

    fun applyLocalInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
        incoming: CollabWireObject,
    ): CollabWireObject {
        val key = objectKey(ref, incoming.id)
        val existing = readKeyInTransaction(vault, key)
        val merged =
            if (existing != null && existing.kind == incoming.kind) {
                VipiCollabCore.mergeOrNull(
                    existing,
                    incoming,
                    maxActors = maxActorsFor(existing.kind),
                ) ?: return existing
            } else {
                val candidate = capMergedActors(incoming.withComputedDigest())
                if (
                    candidate.encodeJson().toByteArray(Charsets.UTF_8).size >
                        CollabWireObject.MAX_SERIALIZED_OBJECT_BYTES
                ) {
                    return existing ?: candidate
                }
                candidate
            }
        writeKeyInTransaction(vault, key, merged)
        mirrorCrossScopeTabSplitPatchInTransaction(
            vault = vault,
            sourceRef = ref,
            patch = incoming,
            authenticatedSender = null,
            nowMs = null,
        )
        return merged
    }

    /**
     * Merges an incoming E2EE `collab_obj` payload inside a vault transaction.
     *
     * Strictly fails closed on unaccepted direct Message Requests (`!isTrusted`), blocked peers,
     * peers needing identity recovery, per-conversation object cap (`<= 100`), post-merge field /
     * item / serialized-size caps, and future HLC drift (`+24h`).
     */
    fun receiveInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
        sender: UUID,
        incoming: CollabWireObject,
        nowMs: Long = System.currentTimeMillis(),
    ): CollabWireObject? {
        if (sender == vault.account) return null
        if (vault.get("blocked", sender.toString()) != null) return null
        if (vault.get("peer-recovery-needed", sender.toString()) != null) return null
        // Accepted-but-unverified identity changes (`KIND_IDENTITY_CHANGE`) permit non-payment
        // collab objects (matching iOS `acceptedUnverifiedMarker`) while keeping financial
        // `tab_split` mutations fail-closed until safety-number verification.
        if (
            incoming.kind == CollabKind.TAB_SPLIT &&
                PeerPaymentProfileStore.hasUnverifiedIdentityChangeInTransaction(vault, sender)
        ) {
            return null
        }
        if (ref is ConversationRef.Direct) {
            if (ref.peer != sender) return null
            if (!MessageRequests.isTrustedInTransaction(vault, ref.peer)) return null
        }

        val key = objectKey(ref, incoming.id)
        val existing = readKeyInTransaction(vault, key)
        // R4-P0-10: Never persist a creditor-less tab_split stub in direct/group scope when an
        // incoming PATCH has no local object, while still mirroring an authenticated member's 1:1
        // DM settlement patch into an existing approved group tab_split.
        if (
            existing == null &&
                incoming.kind == CollabKind.TAB_SPLIT &&
                incoming.op == CollabOp.PATCH
        ) {
            return mirrorCrossScopeTabSplitPatchInTransaction(
                vault = vault,
                sourceRef = ref,
                patch = incoming,
                authenticatedSender = sender,
                hintGroupId = TabSplitCollabCodec.groupId(incoming),
                nowMs = nowMs,
            )
        }
        if (
            existing == null &&
                collectPrefixedKeys(vault, KIND_OBJECT, "${ref.storageKey}/").size >=
                    CollabWireObject.MAX_OBJECTS_PER_CONVERSATION
        ) {
            return null
        }
        val sanitized =
            VipiCollabCore.sanitizeIncomingForSender(
                incoming = incoming,
                authenticatedSenderId = sender.toString(),
                existing = existing,
                nowMs = nowMs,
            ) ?: return null
        val merged =
            if (existing != null && existing.kind == sanitized.kind) {
                VipiCollabCore.mergeOrNull(
                    existing,
                    sanitized,
                    maxActors = maxActorsFor(existing.kind),
                ) ?: return null
            } else {
                val candidate = capMergedActors(sanitized.withComputedDigest())
                if (
                    candidate.fields.size > CollabWireObject.MAX_FIELDS_COUNT ||
                        candidate.items.size > CollabWireObject.MAX_ITEMS_COUNT ||
                        candidate.actorState.values.any {
                            it.size > CollabWireObject.MAX_ACTOR_ENTRIES_COUNT
                        } ||
                        candidate.encodeJson().toByteArray(Charsets.UTF_8).size >
                            CollabWireObject.MAX_SERIALIZED_OBJECT_BYTES
                ) {
                    return null
                }
                candidate
            }
        writeKeyInTransaction(vault, key, merged)
        mirrorCrossScopeTabSplitPatchInTransaction(
            vault = vault,
            sourceRef = ref,
            patch = sanitized,
            authenticatedSender = sender,
            hintGroupId = TabSplitCollabCodec.groupId(incoming),
            nowMs = nowMs,
        )
        return merged
    }

    fun get(vault: VaultStore, ref: ConversationRef, objectId: String): CollabWireObject? =
        vault.transaction {
            getInTransaction(vault, ref, objectId)
        }

    fun getInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
        objectId: String,
    ): CollabWireObject? {
        if (ref is ConversationRef.Direct) {
            if (vault.get("blocked", ref.peer.toString()) != null) return null
            if (!MessageRequests.isTrustedInTransaction(vault, ref.peer)) return null
        }
        return readKeyInTransaction(vault, objectKey(ref, objectId))
    }

    /**
     * Looks up a collaborative object by ID preferring [preferredRef], falling back to group scope.
     */
    fun findTabSplit(
        vault: VaultStore,
        splitId: String,
        preferredRef: ConversationRef,
        groupId: UUID? = null,
    ): CollabWireObject? = vault.transaction {
        if (preferredRef is ConversationRef.Direct) {
            if (vault.get("blocked", preferredRef.peer.toString()) != null) return@transaction null
            if (!MessageRequests.isTrustedInTransaction(vault, preferredRef.peer)) {
                return@transaction null
            }
        }
        if (groupId != null) {
            val memberToVerify =
                when (preferredRef) {
                    is ConversationRef.Direct -> preferredRef.peer
                    is ConversationRef.Group -> vault.account
                }
            if (isActiveGroupMemberInTransaction(vault, groupId, memberToVerify)) {
                readKeyInTransaction(vault, objectKey(ConversationRef.Group(groupId), splitId))
                    ?.let {
                        return@transaction it
                    }
            }
        }
        if (
            preferredRef is ConversationRef.Group &&
                !isActiveGroupMemberInTransaction(vault, preferredRef.groupID, vault.account)
        ) {
            return@transaction null
        }
        getInTransaction(vault, preferredRef, splitId)
    }

    fun listForConversation(
        vault: VaultStore,
        ref: ConversationRef,
        kindFilter: CollabKind? = null,
    ): List<CollabWireObject> = vault.transaction {
        listForConversationInTransaction(vault, ref, kindFilter)
    }

    fun listForConversationInTransaction(
        vault: VaultStore,
        ref: ConversationRef,
        kindFilter: CollabKind? = null,
    ): List<CollabWireObject> {
        if (ref is ConversationRef.Direct) {
            if (vault.get("blocked", ref.peer.toString()) != null) return emptyList()
            if (!MessageRequests.isTrustedInTransaction(vault, ref.peer)) return emptyList()
        }
        val prefix = "${ref.storageKey}/"
        val out = ArrayList<CollabWireObject>()
        for (key in collectPrefixedKeys(vault, KIND_OBJECT, prefix)) {
            val obj = readKeyInTransaction(vault, key) ?: continue
            if (kindFilter == null || obj.kind == kindFilter) out.add(obj)
        }
        return out.sortedByDescending { it.hlc }
    }

    fun purgeConversationInTransaction(vault: VaultStore, ref: ConversationRef): Int {
        val prefix = "${ref.storageKey}/"
        val keys = collectPrefixedKeys(vault, KIND_OBJECT, prefix)
        for (key in keys) {
            vault.remove(KIND_OBJECT, key)
        }
        return keys.size
    }

    fun purgeAllInTransaction(vault: VaultStore): Int {
        val keys = vault.ids(KIND_OBJECT)
        for (key in keys) {
            vault.remove(KIND_OBJECT, key)
        }
        return keys.size
    }

    /**
     * When a 1:1 DM settlement patch arrives for a group-originated `tab_split`, mirror the
     * authenticated patch into the existing group `collab-object` so the Group Summary Card
     * reflects live progress (`"1 of 3 settled"`).
     */
    private fun mirrorCrossScopeTabSplitPatchInTransaction(
        vault: VaultStore,
        sourceRef: ConversationRef,
        patch: CollabWireObject,
        authenticatedSender: UUID?,
        hintGroupId: String? = null,
        nowMs: Long? = null,
    ): CollabWireObject? {
        if (patch.kind != CollabKind.TAB_SPLIT) return null
        val groupIdStr = TabSplitCollabCodec.groupId(patch) ?: hintGroupId
        val parsedGroupId = groupIdStr?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        val groupTargetKey = parsedGroupId?.let { objectKey(ConversationRef.Group(it), patch.id) }
        if (
            parsedGroupId != null &&
                groupTargetKey != null &&
                groupTargetKey != objectKey(sourceRef, patch.id)
        ) {
            if (
                authenticatedSender != null &&
                    !isActiveGroupMemberInTransaction(vault, parsedGroupId, authenticatedSender)
            ) {
                return null
            }
            val existingGroup = readKeyInTransaction(vault, groupTargetKey)
            if (existingGroup != null && existingGroup.kind == CollabKind.TAB_SPLIT) {
                val safePatch =
                    if (authenticatedSender != null) {
                        VipiCollabCore.sanitizeIncomingForSender(
                            incoming = patch,
                            authenticatedSenderId = authenticatedSender.toString(),
                            existing = existingGroup,
                            nowMs = nowMs,
                        ) ?: return null
                    } else patch
                val mergedGroup =
                    VipiCollabCore.mergeOrNull(
                        existingGroup,
                        safePatch,
                        maxActors = maxActorsFor(existingGroup.kind),
                    ) ?: return null
                writeKeyInTransaction(vault, groupTargetKey, mergedGroup)
                return mergedGroup
            }
            return null
        }
        // Fallback: if patch didn't repeat group_id, find any existing group scope holding
        // patch.id where authenticatedSender is an active approved member.
        var lastMirrored: CollabWireObject? = null
        if (sourceRef is ConversationRef.Direct) {
            val suffix = "/${patch.id}"
            for (key in vault.ids(KIND_OBJECT)) {
                if (key.startsWith("group:") && key.endsWith(suffix)) {
                    val gidStr = key.removePrefix("group:").removeSuffix(suffix)
                    val gid = runCatching { UUID.fromString(gidStr) }.getOrNull() ?: continue
                    if (
                        authenticatedSender != null &&
                            !isActiveGroupMemberInTransaction(vault, gid, authenticatedSender)
                    ) {
                        continue
                    }
                    val existingGroup = readKeyInTransaction(vault, key) ?: continue
                    if (existingGroup.kind == CollabKind.TAB_SPLIT) {
                        val safePatch =
                            if (authenticatedSender != null) {
                                VipiCollabCore.sanitizeIncomingForSender(
                                    incoming = patch,
                                    authenticatedSenderId = authenticatedSender.toString(),
                                    existing = existingGroup,
                                    nowMs = nowMs,
                                ) ?: continue
                            } else patch
                        val mergedGroup =
                            VipiCollabCore.mergeOrNull(
                                existingGroup,
                                safePatch,
                                maxActors = maxActorsFor(existingGroup.kind),
                            ) ?: continue
                        writeKeyInTransaction(vault, key, mergedGroup)
                        lastMirrored = mergedGroup
                    }
                }
            }
        }
        return lastMirrored
    }

    /**
     * Verifies [sender] and the local account are both active members of the locally authenticated
     * group roster (`group-approved`) with no membership conflict and (when tracked) active status.
     */
    private fun isActiveGroupMemberInTransaction(
        vault: VaultStore,
        groupId: UUID,
        sender: UUID,
    ): Boolean {
        val gidStr = groupId.toString()
        if (vault.get("group-membership-conflict", gidStr) != null) return false
        val activeRaw = vault.get("group-active", "ids")
        if (activeRaw != null) {
            val isActive = runCatching {
                val arr = org.json.JSONArray(activeRaw.toString(Charsets.UTF_8))
                (0 until arr.length()).any { arr.optString(it) == gidStr }
            }
                .getOrDefault(false)
            if (!isActive) return false
        }
        val approvedRaw = vault.get("group-approved", gidStr) ?: return false
        return runCatching {
                val obj = JSONObject(approvedRaw.toString(Charsets.UTF_8))
                val members = obj.optJSONArray("members") ?: return@runCatching false
                var hasSender = false
                var hasSelf = false
                val senderStr = sender.toString()
                val selfStr = vault.account.toString()
                for (i in 0 until members.length()) {
                    val uid = members.optJSONObject(i)?.optString("user_id") ?: continue
                    if (uid == senderStr) hasSender = true
                    if (uid == selfStr) hasSelf = true
                }
                hasSender && hasSelf
            }
            .getOrDefault(false)
    }

    private fun readKeyInTransaction(vault: VaultStore, key: String): CollabWireObject? {
        val bytes = vault.get(KIND_OBJECT, key) ?: return null
        return parseJson(bytes.toString(Charsets.UTF_8))
    }

    private fun writeKeyInTransaction(vault: VaultStore, key: String, obj: CollabWireObject) {
        vault.put(KIND_OBJECT, key, obj.encodeJson().toByteArray(Charsets.UTF_8))
    }

    private fun collectPrefixedKeys(vault: VaultStore, kind: String, prefix: String): List<String> {
        val result = mutableListOf<String>()
        var before: String? = null
        while (true) {
            val page = vault.pageIDs(kind, prefix, before, 100)
            if (page.isEmpty()) break
            result += page
            if (page.size < 100) break
            before = page.last()
        }
        return result
    }
}
