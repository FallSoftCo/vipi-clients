package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.ChatListRules
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.ConversationStreaks
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.chat.SavedMessageStore
import co.fallsoft.vipi.chat.Wave6BChatHooks
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class GroupCreationDraft(
    val title: String,
    val people: Set<UUID>,
    val createdGroup: UUID? = null,
)

/**
 * Account-bound encrypted storage. All calls execute on the native coordinator; no
 * network/suspension occurs inside vault transactions.
 */
internal class GroupsStore(val vault: VaultStore) {
    fun creationDraft(): GroupCreationDraft? = vault.transaction {
        vault.get("group-compose", "draft")?.let { data ->
            val fields = json(data)
            val people = fields.getJSONArray("people")
            GroupCreationDraft(
                fields.getString("title"),
                (0 until people.length()).map { UUID.fromString(people.getString(it)) }.toSet(),
                fields
                    .optNonNullString("created_group")
                    ?.takeIf(String::isNotEmpty)
                    ?.let(UUID::fromString),
            )
        }
    }

    fun saveCreationDraft(draft: GroupCreationDraft) = vault.transaction {
        saveCreationDraftInTransaction(draft)
    }

    fun saveCreationDraftInTransaction(draft: GroupCreationDraft) {
        require(
            draft.people.size < GroupsV2Policy.MAX_GROUP_MEMBERS_HARD_CAP &&
                vault.account !in draft.people
        )
        val fields =
            JSONObject()
                .put("title", draft.title)
                .put("people", JSONArray(draft.people.map(UUID::toString)))
        draft.createdGroup?.let { fields.put("created_group", it) }
        vault.put("group-compose", "draft", bytes(fields))
    }

    fun clearCreationDraft() = vault.transaction { vault.remove("group-compose", "draft") }

    fun snapshots() = vault.transaction { snapshotsInTransaction() }

    fun snapshotsInTransaction() =
        vault.ids("group-roster").map {
            GroupSnapshot.parse(json(requireNotNull(vault.get("group-roster", it))))
        }

    fun activeIDs(): Set<UUID>? = vault.transaction {
        vault.get("group-active", "ids")?.let { bytes ->
            val values = JSONArray(bytes.toString(Charsets.UTF_8))
            (0 until values.length()).map { UUID.fromString(values.getString(it)) }.toSet()
        }
    }

    fun saveActiveIDs(ids: Set<UUID>) = vault.transaction { saveActiveIDsInTransaction(ids) }

    fun saveActiveIDsInTransaction(ids: Set<UUID>) {
        vault.put(
            "group-active",
            "ids",
            JSONArray(ids.map(UUID::toString)).toString().toByteArray(Charsets.UTF_8),
        )
    }

    fun save(group: GroupSnapshot) = vault.transaction { saveInTransaction(group) }

    fun saveInTransaction(group: GroupSnapshot) {
        group.validate()
        val previous =
            vault.get("group-roster", group.id.toString())?.let { GroupSnapshot.parse(json(it)) }
        if (previous != null) {
            require(
                GroupProtocolNegotiation.isValidTransition(
                    previous.protocolVersion,
                    group.protocolVersion,
                )
            ) {
                "Group protocol downgrade from v${previous.protocolVersion} to v${group.protocolVersion} is forbidden."
            }
            require(previous.epoch <= group.epoch) {
                "The group changed. Refresh and review the people."
            }
        }
        val merged =
            if (
                group.isCompactSummary &&
                    previous != null &&
                    !previous.isCompactSummary &&
                    previous.epoch == group.epoch
            ) {
                group.copy(
                    members = previous.members,
                    invitations = previous.invitations,
                    joinRequests = previous.joinRequests,
                    isCompactSummary = false,
                )
            } else group
        val effective = GroupNotificationSupport.pruneAdmittedPendingLists(merged)
        val statusIdxMarker = "$GROUP_STATUS_INDEX_PREFIX${effective.id}"
        val hasExistingMessages by lazy {
            vault.pageIDs("group-message", "${effective.id}/", null, 1).isNotEmpty()
        }
        if (vault.get("metadata", statusIdxMarker) == null && !hasExistingMessages) {
            vault.put("metadata", statusIdxMarker, byteArrayOf(1))
        }
        if (
            vault.get(GROUP_HISTORY_META_KIND, effective.id.toString()) == null &&
                !hasExistingMessages
        ) {
            vault.put(GROUP_HISTORY_META_KIND, effective.id.toString(), byteArrayOf(1))
        }
        vault.put("group-roster", effective.id.toString(), bytes(effective.json()))
        effective.members.forEach { person ->
            vault.put(
                "group-member",
                "${effective.id}/${person.id}",
                bytes(
                    JSONObject()
                        .put("id", person.id)
                        .put("name", person.name)
                        .put("username", person.username)
                ),
            )
        }
    }

    fun cachedName(group: UUID, person: UUID): String? = vault.transaction {
        vault.get("group-member", "$group/$person")?.let { json(it).getString("name") }
    }

    fun draft(group: UUID): String = vault.transaction { draftInTransaction(group) }

    internal fun draftInTransaction(group: UUID): String {
        vault.get(GROUP_DRAFT_KIND, group.toString())?.let {
            return it.toString(Charsets.UTF_8)
        }
        return vault.get("group-preferences", group.toString())?.let { data ->
            json(data).optNonNullString("draft") ?: ""
        } ?: ""
    }

    fun saveDraft(group: UUID, text: String) = vault.transaction {
        saveDraftInTransaction(group, text)
    }

    fun saveDraftInTransaction(group: UUID, text: String) {
        if (text.isEmpty()) vault.remove(GROUP_DRAFT_KIND, group.toString())
        else vault.put(GROUP_DRAFT_KIND, group.toString(), text.toByteArray(Charsets.UTF_8))
    }

    fun allPreferences(): Map<UUID, GroupPreferences> = vault.transaction {
        val out = LinkedHashMap<UUID, GroupPreferences>()
        for (rawId in vault.ids("group-preferences")) {
            val id =
                try {
                    UUID.fromString(rawId)
                } catch (_: IllegalArgumentException) {
                    continue
                }
            out[id] = preferencesInTransaction(id)
        }
        out
    }

    fun preferences(group: UUID) = vault.transaction { preferencesInTransaction(group) }

    internal fun preferencesInTransaction(group: UUID): GroupPreferences {
        val prefs =
            vault.get("group-preferences", group.toString())?.let { data ->
                val o = json(data)
                val readArr = o.optJSONArray("read")
                val readSet =
                    if (readArr != null) {
                        (0 until readArr.length())
                            .map { UUID.fromString(readArr.getString(it)) }
                            .toSet()
                    } else emptySet()
                val watermark =
                    if (o.has("read_watermark_ms") && !o.isNull("read_watermark_ms")) {
                        o.getLong("read_watermark_ms")
                    } else Long.MIN_VALUE
                val explicitUnreadArr = o.optJSONArray("explicit_unread")
                val explicitUnreadSet =
                    if (explicitUnreadArr != null) {
                        (0 until explicitUnreadArr.length())
                            .mapNotNull { idx ->
                                runCatching { UUID.fromString(explicitUnreadArr.getString(idx)) }
                                    .getOrNull()
                            }
                            .take(GroupPreferences.MAX_EXPLICIT_UNREAD_IDS)
                            .toSet()
                    } else emptySet()
                val draftText =
                    vault.get(GROUP_DRAFT_KIND, group.toString())?.toString(Charsets.UTF_8)
                        ?: o.optNonNullString("draft")
                        ?: ""
                val pinnedAtMs =
                    if (o.has("pinned_at_ms") && !o.isNull("pinned_at_ms")) {
                        o.getLong("pinned_at_ms")
                    } else null
                GroupPreferences(
                    muted = o.optBoolean("muted", false),
                    read = readSet,
                    draft = draftText,
                    readWatermarkMs = watermark,
                    explicitUnread = explicitUnreadSet,
                    pinnedAtMs = pinnedAtMs,
                    archived = o.optBoolean("archived", false),
                    manualUnread = o.optBoolean("manual_unread", false),
                )
            }
                ?: GroupPreferences(
                    draft =
                        vault.get(GROUP_DRAFT_KIND, group.toString())?.toString(Charsets.UTF_8)
                            ?: ""
                )
        return prefs
    }

    private fun compactExplicitUnreadInTransaction(
        group: UUID,
        explicitUnread: Set<UUID>,
        readIds: Set<UUID>,
    ): Set<UUID> {
        val cleaned = explicitUnread.filterTo(LinkedHashSet()) { it !in readIds }
        if (cleaned.size <= GroupPreferences.MAX_EXPLICIT_UNREAD_IDS) return cleaned
        return cleaned
            .map { id -> id to (messageInTransaction(group, id)?.createdAt ?: 0L) }
            .sortedWith(
                compareByDescending<Pair<UUID, Long>> { it.second }.thenBy { it.first.toString() }
            )
            .take(GroupPreferences.MAX_EXPLICIT_UNREAD_IDS)
            .mapTo(LinkedHashSet()) { it.first }
    }

    private fun oldestUnreadTimestampInTransaction(
        group: UUID,
        candidatePrefs: GroupPreferences,
    ): Long? {
        var oldest: Long? = null
        for (msg in messagesInTransaction(group)) {
            if (
                msg.delivery == GroupDelivery.RECEIVED &&
                    msg.sender != vault.account &&
                    !msg.features.isNonTimelineEvent &&
                    !candidatePrefs.isRead(msg)
            ) {
                if (oldest == null || msg.createdAt < oldest) oldest = msg.createdAt
            }
        }
        return oldest
    }

    private fun compactReadStateInTransaction(
        group: UUID,
        prefs: GroupPreferences,
    ): GroupPreferences {
        var watermark = prefs.readWatermarkMs
        val cleanExplicit =
            compactExplicitUnreadInTransaction(group, prefs.explicitUnread, prefs.read)
        var pruned =
            if (watermark == Long.MIN_VALUE) prefs.read
            else
                prefs.read.filterTo(LinkedHashSet()) { id ->
                    val msg = messageInTransaction(group, id)
                    msg != null && msg.createdAt > watermark
                }
        if (pruned.size > GroupPreferences.MAX_OUT_OF_ORDER_READ_IDS) {
            val withTimes =
                pruned
                    .map { id -> id to (messageInTransaction(group, id)?.createdAt ?: 0L) }
                    .sortedWith(
                        compareByDescending<Pair<UUID, Long>> { it.second }
                            .thenBy { it.first.toString() }
                    )
            val evicted = withTimes.drop(GroupPreferences.MAX_OUT_OF_ORDER_READ_IDS)
            val maxEvictedTs = evicted.maxOfOrNull { it.second } ?: Long.MIN_VALUE
            val candidatePrefs =
                prefs.copy(
                    read = pruned,
                    readWatermarkMs = watermark,
                    explicitUnread = cleanExplicit,
                )
            val oldestUnreadTs = oldestUnreadTimestampInTransaction(group, candidatePrefs)
            val maxSafeWatermark =
                if (oldestUnreadTs != null) oldestUnreadTs - 1L else Long.MAX_VALUE
            val targetWatermark = minOf(maxEvictedTs, maxSafeWatermark)
            if (targetWatermark > watermark) watermark = targetWatermark
            pruned =
                withTimes
                    .filter { it.second > watermark }
                    .take(MAX_RETAINED_GAP_READ_IDS)
                    .mapTo(LinkedHashSet()) { it.first }
        }
        return prefs.copy(
            read = pruned,
            readWatermarkMs = watermark,
            explicitUnread = cleanExplicit,
        )
    }

    internal fun preferencesInTransactionWrite(group: UUID, value: GroupPreferences) {
        writePreferencesInTransaction(group, value)
    }

    private fun writePreferencesInTransaction(group: UUID, value: GroupPreferences) {
        val obj =
            JSONObject()
                .put("muted", value.muted)
                .put("archived", value.archived)
                .put("manual_unread", value.manualUnread)
                .put("read", JSONArray(value.read.map(UUID::toString)))
        if (value.pinnedAtMs != null) {
            obj.put("pinned_at_ms", value.pinnedAtMs)
        }
        if (value.readWatermarkMs != Long.MIN_VALUE) {
            obj.put("read_watermark_ms", value.readWatermarkMs)
        }
        if (value.explicitUnread.isNotEmpty()) {
            obj.put("explicit_unread", JSONArray(value.explicitUnread.map(UUID::toString)))
        }
        vault.put("group-preferences", group.toString(), bytes(obj))
    }

    fun preferences(group: UUID, change: (GroupPreferences) -> GroupPreferences) =
        vault.transaction {
            val old = preferencesInTransaction(group)
            val rawNext = change(old)
            val value = compactReadStateInTransaction(group, rawNext)
            if (value.draft != old.draft) {
                saveDraftInTransaction(group, value.draft)
            }
            val readChanged =
                value.read != old.read ||
                    value.readWatermarkMs != old.readWatermarkMs ||
                    value.explicitUnread != old.explicitUnread
            if (readChanged) {
                if (
                    value.readWatermarkMs != old.readWatermarkMs ||
                        value.explicitUnread != old.explicitUnread
                ) {
                    vault.remove("group-inbox", group.toString())
                } else {
                    vault.get("group-inbox", group.toString())?.let { data ->
                        val index = json(data)
                        fun received(id: UUID): Boolean =
                            messageInTransaction(group, id)?.let { message ->
                                message.delivery == GroupDelivery.RECEIVED &&
                                    !message.features.isNonTimelineEvent &&
                                    message.sender != vault.account
                            } == true
                        val newlyRead = (value.read - old.read).count(::received)
                        val newlyUnread = (old.read - value.read).count(::received)
                        val updatedUnread =
                            (index.getInt("unread") - newlyRead + newlyUnread).coerceAtLeast(0)
                        index.put("unread", updatedUnread)
                        vault.put("group-inbox", group.toString(), bytes(index))
                    }
                }
            }
            val listPrefsChanged =
                value.pinnedAtMs != old.pinnedAtMs ||
                    value.archived != old.archived ||
                    value.manualUnread != old.manualUnread
            if (
                value.muted != old.muted ||
                    listPrefsChanged ||
                    readChanged ||
                    vault.get("group-preferences", group.toString()) == null
            ) {
                writePreferencesInTransaction(group, value)
            }
        }

    /**
     * O(|visibleIds|) read-marking without scanning all group messages or growing read sets
     * unboundedly.
     */
    fun markMessagesRead(group: UUID, visibleIds: Set<UUID>, account: UUID): Boolean {
        return vault.transaction {
            val cancelledHolds =
                EtiquetteHoldStore.cancelConversationInTransaction(vault, group, isGroup = true)
            val old = preferencesInTransaction(group)
            val newlyRead = mutableListOf<GroupMessage>()
            for (id in visibleIds) {
                val msg = messageInTransaction(group, id) ?: continue
                if (
                    msg.sender != account &&
                        msg.delivery == GroupDelivery.RECEIVED &&
                        !msg.features.isNonTimelineEvent &&
                        !old.isRead(msg)
                ) {
                    newlyRead += msg
                }
            }
            if (newlyRead.isEmpty()) {
                if (old.manualUnread) {
                    writePreferencesInTransaction(group, old.copy(manualUnread = false))
                    return@transaction true
                }
                return@transaction cancelledHolds > 0
            }
            val newlyReadIds = newlyRead.map { it.id }
            val updated =
                compactReadStateInTransaction(
                    group,
                    old.copy(
                        read = old.read + newlyReadIds,
                        explicitUnread = old.explicitUnread - newlyReadIds.toSet(),
                        manualUnread = false,
                    ),
                )
            writePreferencesInTransaction(group, updated)
            if (updated.readWatermarkMs != old.readWatermarkMs) {
                vault.remove("group-inbox", group.toString())
            } else {
                vault.get("group-inbox", group.toString())?.let { data ->
                    val index = json(data)
                    val nextUnread = (index.getInt("unread") - newlyRead.size).coerceAtLeast(0)
                    index.put("unread", nextUnread)
                    vault.put("group-inbox", group.toString(), bytes(index))
                    if (nextUnread == 0) {
                        GroupNotificationSupport.clearPostedInTransaction(vault, group)
                    }
                }
            }
            true
        }
    }

    fun clearManualUnread(group: UUID): Boolean = vault.transaction {
        val old = preferencesInTransaction(group)
        if (!old.manualUnread) return@transaction false
        writePreferencesInTransaction(group, old.copy(manualUnread = false))
        true
    }

    fun markAllCurrentRead(group: UUID, account: UUID): Boolean = vault.transaction {
        markAllCurrentReadInTransaction(group, account)
    }

    fun markAllCurrentReadBatch(
        groups: Collection<UUID>,
        account: UUID,
    ): Map<UUID, GroupPreferences> {
        if (groups.isEmpty()) return emptyMap()
        return vault.transaction {
            val updated = LinkedHashMap<UUID, GroupPreferences>()
            for (group in groups) {
                if (markAllCurrentReadInTransaction(group, account)) {
                    updated[group] = preferencesInTransaction(group)
                }
            }
            updated
        }
    }

    private fun markAllCurrentReadInTransaction(group: UUID, account: UUID): Boolean {
        val cancelledHolds =
            EtiquetteHoldStore.cancelConversationInTransaction(vault, group, isGroup = true)
        val old = preferencesInTransaction(group)
        val newestIncomingTs =
            messagesInTransaction(group)
                .filter {
                    it.sender != account &&
                        it.delivery == GroupDelivery.RECEIVED &&
                        !it.features.isNonTimelineEvent
                }
                .maxOfOrNull { it.createdAt }
        val nextWatermark =
            if (newestIncomingTs != null) maxOf(old.readWatermarkMs, newestIncomingTs)
            else old.readWatermarkMs
        val changed =
            old.manualUnread ||
                old.explicitUnread.isNotEmpty() ||
                nextWatermark != old.readWatermarkMs ||
                cancelledHolds > 0
        if (!changed) return false
        val updated =
            old.copy(
                read = emptySet(),
                readWatermarkMs = nextWatermark,
                explicitUnread = emptySet(),
                manualUnread = false,
            )
        writePreferencesInTransaction(group, updated)
        vault.remove("group-inbox", group.toString())
        GroupNotificationSupport.clearPostedInTransaction(vault, group)
        return true
    }

    /** Constant-time O(1) single-message point lookup. */
    fun message(group: UUID, id: UUID): GroupMessage? = vault.transaction {
        messageInTransaction(group, id)
    }

    fun deleteMessage(group: UUID, id: UUID): co.fallsoft.vipi.chat.HeldConversationMeta? =
        vault.transaction {
            deleteMessageInTransaction(group, id)
        }

    fun deleteMessageInTransaction(
        group: UUID,
        id: UUID,
    ): co.fallsoft.vipi.chat.HeldConversationMeta? {
        val key = "$group/$id"
        val existing = vault.get("group-message", key)?.let { GroupMessage.parse(json(it)) }
        if (existing != null) {
            vault.remove(GROUP_HISTORY_KIND, historyCursor(group, existing.createdAt, id))
        }
        vault.remove("group-message", key)
        vault.remove(GROUP_QUEUED_KIND, key)
        vault.remove(GROUP_QUARANTINE_KIND, key)
        vault.remove("group-inbox", group.toString())
        val prefs = preferencesInTransaction(group)
        val rosterMuted =
            vault.get("group-roster", group.toString())?.let {
                runCatching { GroupSnapshot.parse(json(it)).pushLevel == GroupPushLevel.MUTED }
                    .getOrDefault(false)
            } == true
        return EtiquetteHoldStore.onMessageDeletedOrExpiredInTransaction(
            vault = vault,
            conversationId = group,
            isGroup = true,
            messageId = id,
            muted = prefs.muted || rosterMuted,
        )
    }

    fun messageInTransaction(group: UUID, id: UUID): GroupMessage? =
        vault.get("group-message", "$group/$id")?.let { GroupMessage.parse(json(it)) }

    fun messages(group: UUID) = vault.transaction {
        messagesInTransaction(group).filter { !it.features.isNonTimelineEvent }
    }

    fun messagesInTransaction(group: UUID): List<GroupMessage> =
        GroupMessage.sorted(
            collectPrefixedKeys(vault, "group-message", "$group/").mapNotNull { key ->
                vault.get("group-message", key)?.let { GroupMessage.parse(json(it)) }
            }
        )

    private fun ensureStatusIndexesInTransaction(group: UUID) {
        val marker = "$GROUP_STATUS_INDEX_PREFIX$group"
        if (vault.get("metadata", marker) != null) return
        val prefix = "$group/"
        if (vault.pageIDs("group-message", prefix, null, 1).isNotEmpty()) {
            for (key in collectPrefixedKeys(vault, "group-message", prefix)) {
                val msg =
                    vault.get("group-message", key)?.let { GroupMessage.parse(json(it)) }
                        ?: continue
                if (msg.sender == vault.account && msg.delivery == GroupDelivery.QUEUED) {
                    vault.put(GROUP_QUEUED_KIND, key, byteArrayOf(1))
                }
                if (msg.delivery == GroupDelivery.WITHHELD) {
                    vault.put(GROUP_QUARANTINE_KIND, key, byteArrayOf(1))
                }
            }
        }
        vault.put("metadata", marker, byteArrayOf(1))
    }

    /** O(K) lookup of queued outgoing messages via secondary index (never scans all messages). */
    fun queuedMessages(group: UUID, limit: Int = 50): List<GroupMessage> = vault.transaction {
        queuedMessagesInTransaction(group, limit)
    }

    fun queuedMessagesInTransaction(group: UUID, limit: Int = 50): List<GroupMessage> {
        ensureStatusIndexesInTransaction(group)
        val keys = collectPrefixedKeys(vault, GROUP_QUEUED_KIND, "$group/")
        if (keys.isEmpty()) return emptyList()
        return keys
            .mapNotNull { key ->
                val msg = vault.get("group-message", key)?.let { GroupMessage.parse(json(it)) }
                if (
                    msg == null ||
                        msg.sender != vault.account ||
                        msg.delivery != GroupDelivery.QUEUED
                ) {
                    vault.remove(GROUP_QUEUED_KIND, key)
                    null
                } else msg
            }
            .let(GroupMessage::sorted)
            .take(limit)
    }

    /**
     * O(Q) lookup of quarantined/withheld messages via secondary index (never scans all messages).
     */
    fun quarantinedMessagesInTransaction(group: UUID): List<GroupMessage> {
        ensureStatusIndexesInTransaction(group)
        val keys = collectPrefixedKeys(vault, GROUP_QUARANTINE_KIND, "$group/")
        if (keys.isEmpty()) return emptyList()
        return keys.mapNotNull { key ->
            val msg = vault.get("group-message", key)?.let { GroupMessage.parse(json(it)) }
            if (msg == null || msg.delivery != GroupDelivery.WITHHELD) {
                vault.remove(GROUP_QUARANTINE_KIND, key)
                null
            } else msg
        }
    }

    fun saveMessage(value: GroupMessage) = vault.transaction { saveMessageInTransaction(value) }

    fun saveMessageInTransaction(value: GroupMessage) {
        val key = "${value.group}/${value.id}"
        val previous = vault.get("group-message", key)?.let { GroupMessage.parse(json(it)) }
        if (previous != null)
            require(
                previous.copy(
                    delivery = value.delivery,
                    withheldReason = value.withheldReason,
                    broadcastSeq = previous.broadcastSeq ?: value.broadcastSeq,
                ) == value
            ) {
                "Group message context changed"
            }
        ConversationStreaks.group(vault, value)
        vault.put("group-message", key, bytes(value.json()))
        if (value.sender == vault.account && value.delivery == GroupDelivery.QUEUED) {
            vault.put(GROUP_QUEUED_KIND, key, byteArrayOf(1))
        } else if (previous == null || previous.delivery == GroupDelivery.QUEUED) {
            vault.remove(GROUP_QUEUED_KIND, key)
        }
        if (value.delivery == GroupDelivery.WITHHELD) {
            vault.put(GROUP_QUARANTINE_KIND, key, byteArrayOf(1))
        } else if (previous == null || previous.delivery == GroupDelivery.WITHHELD) {
            vault.remove(GROUP_QUARANTINE_KIND, key)
        }
        if (value.delivery == GroupDelivery.EXPIRED) {
            EtiquetteHoldStore.onMessageDeletedOrExpiredInTransaction(
                vault = vault,
                conversationId = value.group,
                isGroup = true,
                messageId = value.id,
                muted = preferencesInTransaction(value.group).muted,
            )
        }
        Wave6BChatHooks.onGroupSaveMessageInTransaction(vault, value)
        recordTrackedLatestSeqInTransaction(value)
        if (!value.features.isNonTimelineEvent) {
            recordGroupHistoryInTransaction(vault, value.group, value.id, value.createdAt)
            if (value.delivery != GroupDelivery.WITHHELD) {
                ChatMediaDrawerStore.indexGroupMessageInTransaction(vault, value)
            }
        }
        if (
            (previous?.delivery != value.delivery || previous.broadcastSeq != value.broadcastSeq) &&
                !value.features.isNonTimelineEvent
        ) {
            recordExplicitUnreadIfBehindWatermarkInTransaction(value, previous)
            autoUnarchiveIfNeededInTransaction(value, previous)
            updateInboxInTransaction(value, previous)
        }
        if (value.delivery in setOf(GroupDelivery.ACCEPTED, GroupDelivery.RECEIVED)) {
            val ref = ConversationRef.Group(value.group)
            val ledger = ConversationReactions(vault)
            val change = value.features.reaction
            if (change != null) {
                ledger.record(
                    ref,
                    change,
                    value.sender,
                    requireNotNull(value.actionDevice),
                    value.id,
                )
            } else if (!value.features.isNonTimelineEvent) {
                ledger.resolve(ref, value.id, value.sender)
            }
        }
    }

    private fun recordExplicitUnreadIfBehindWatermarkInTransaction(
        value: GroupMessage,
        previous: GroupMessage?,
    ) {
        if (
            value.delivery != GroupDelivery.RECEIVED ||
                previous?.delivery == GroupDelivery.RECEIVED ||
                value.sender == vault.account ||
                EtiquetteHoldStore.isMessageHeldInTransaction(
                    vault,
                    value.group,
                    isGroup = true,
                    messageId = value.id,
                )
        ) {
            return
        }
        val prefs = preferencesInTransaction(value.group)
        if (
            prefs.readWatermarkMs == Long.MIN_VALUE ||
                value.createdAt > prefs.readWatermarkMs ||
                value.id in prefs.read ||
                value.id in prefs.explicitUnread
        ) {
            return
        }
        val updatedExplicit =
            compactExplicitUnreadInTransaction(
                value.group,
                prefs.explicitUnread + value.id,
                prefs.read,
            )
        writePreferencesInTransaction(value.group, prefs.copy(explicitUnread = updatedExplicit))
    }

    private fun autoUnarchiveIfNeededInTransaction(value: GroupMessage, previous: GroupMessage?) {
        val isNewReceived =
            value.delivery == GroupDelivery.RECEIVED &&
                previous?.delivery != GroupDelivery.RECEIVED &&
                value.sender != vault.account
        if (
            !isNewReceived ||
                EtiquetteHoldStore.isMessageHeldInTransaction(
                    vault,
                    value.group,
                    isGroup = true,
                    messageId = value.id,
                )
        ) {
            return
        }
        val prefs = preferencesInTransaction(value.group)
        val rosterMuted =
            vault.get("group-roster", value.group.toString())?.let {
                runCatching { GroupSnapshot.parse(json(it)).pushLevel == GroupPushLevel.MUTED }
                    .getOrDefault(false)
            } == true
        if (
            ChatListRules.shouldAutoUnarchive(
                archived = prefs.archived,
                isIncoming = true,
                isNewMessage = true,
                isSilent = value.silent,
                isMuted = prefs.muted || rosterMuted,
            )
        ) {
            writePreferencesInTransaction(value.group, prefs.copy(archived = false))
        }
    }

    private fun readTrackedLatestSeqInTransaction(group: UUID): GroupMessage? {
        val raw =
            vault.get("metadata", "$GROUP_LATEST_SEQ_PREFIX$group")?.toString(Charsets.UTF_8)
                ?: return null
        val id = runCatching { UUID.fromString(raw) }.getOrNull() ?: return null
        return messageInTransaction(group, id)?.takeIf { eligible(it) && it.broadcastSeq != null }
    }

    private fun recordTrackedLatestSeqInTransaction(value: GroupMessage) {
        if (!eligible(value) || value.broadcastSeq == null) return
        val existing = readTrackedLatestSeqInTransaction(value.group)
        if (existing == null || GroupMessage.compareEligibleForInbox(value, existing) > 0) {
            vault.put(
                "metadata",
                "$GROUP_LATEST_SEQ_PREFIX${value.group}",
                value.id.toString().toByteArray(Charsets.UTF_8),
            )
        }
    }

    private fun eligible(message: GroupMessage) =
        !message.features.isNonTimelineEvent &&
            message.delivery in setOf(GroupDelivery.ACCEPTED, GroupDelivery.RECEIVED)

    private fun updateInboxInTransaction(value: GroupMessage, previous: GroupMessage?) {
        val group = value.group.toString()
        val saved = vault.get("group-inbox", group)?.let(::json) ?: return
        if (previous != null && eligible(previous)) {
            vault.remove("group-inbox", group)
            return
        }
        if (!eligible(value)) return
        val existingLatest =
            saved.optNonNullString("latest")?.takeIf(String::isNotEmpty)?.let { id ->
                runCatching { UUID.fromString(id) }
                    .getOrNull()
                    ?.let {
                        messageInTransaction(value.group, it)
                    }
            }
        if (
            existingLatest == null ||
                GroupMessage.compareEligibleForInbox(value, existingLatest) > 0
        ) {
            saved.put("latest", value.id).put("time", value.createdAt)
        }
        if (
            value.delivery == GroupDelivery.RECEIVED &&
                value.sender != vault.account &&
                !preferencesInTransaction(value.group).isRead(value) &&
                !EtiquetteHoldStore.isMessageHeldInTransaction(
                    vault,
                    value.group,
                    isGroup = true,
                    messageId = value.id,
                )
        )
            saved.put("unread", saved.getInt("unread") + 1)
        vault.put("group-inbox", group, bytes(saved))
    }

    private fun isUnreadIncoming(msg: GroupMessage, prefs: GroupPreferences): Boolean =
        eligible(msg) &&
            msg.delivery == GroupDelivery.RECEIVED &&
            msg.sender != vault.account &&
            !prefs.isRead(msg)

    private fun countUnreadExplicitInTransaction(
        group: UUID,
        prefs: GroupPreferences,
        countedExplicit: Set<UUID>,
        heldIds: Set<UUID>,
    ): Int =
        prefs.explicitUnread.count { id ->
            id !in countedExplicit &&
                id !in heldIds &&
                messageInTransaction(group, id)?.let { isUnreadIncoming(it, prefs) } == true
        }

    fun inboxSummary(group: UUID): Pair<GroupMessage?, Int> = vault.transaction {
        val key = group.toString()
        val cached = vault.get("group-inbox", key)?.let(::json)
        if (cached != null) {
            val latest =
                cached.optNonNullString("latest")?.takeIf(String::isNotEmpty)?.let { id ->
                    vault.get("group-message", "$group/$id")?.let { GroupMessage.parse(json(it)) }
                }
            return@transaction latest to cached.getInt("unread")
        }
        ensureGroupHistoryBackfilledInTransaction(vault, group)
        val prefs = preferencesInTransaction(group)
        val heldIds = EtiquetteHoldStore.heldMessageIdsInTransaction(vault, group, isGroup = true)
        val trackedLatest = readTrackedLatestSeqInTransaction(group)
        var latest: GroupMessage? = trackedLatest
        var unread = 0
        var before: String? = null
        val countedExplicit = HashSet<UUID>()
        var pastWatermark = false
        loop@ while (true) {
            val page = vault.pageIDs(GROUP_HISTORY_KIND, "$group/", before, 100)
            if (page.isEmpty()) break
            for (cursor in page) {
                val msg = readGroupHistoryMessageInTransaction(vault, group, cursor) ?: continue
                if (!eligible(msg)) continue
                if (latest == null || GroupMessage.compareEligibleForInbox(msg, latest) > 0) {
                    latest = msg
                }
                if (!pastWatermark) {
                    if (msg.createdAt <= prefs.readWatermarkMs) {
                        if (trackedLatest != null || latest.broadcastSeq == null) break@loop
                        pastWatermark = true
                    } else if (msg.id !in heldIds && isUnreadIncoming(msg, prefs)) {
                        unread++
                        countedExplicit += msg.id
                    }
                }
            }
            if (page.size < 100) break
            before = page.last()
        }
        if (trackedLatest == null && latest?.broadcastSeq != null) {
            recordTrackedLatestSeqInTransaction(latest)
        }
        unread += countUnreadExplicitInTransaction(group, prefs, countedExplicit, heldIds)
        val summary = JSONObject().put("unread", unread)
        if (latest != null) summary.put("latest", latest.id).put("time", latest.createdAt)
        vault.put("group-inbox", key, bytes(summary))
        latest to unread
    }

    fun pageMessages(
        group: UUID,
        before: String? = null,
        limit: Int = 50,
    ): List<Pair<String, GroupMessage>> = vault.transaction {
        pageGroupHistoryInTransaction(vault, group, before, limit)
    }

    fun unread(group: UUID, account: UUID): Int {
        if (account == vault.account) return inboxSummary(group).second
        val prefs = preferences(group)
        return messages(group).count {
            it.sender != account && it.delivery == GroupDelivery.RECEIVED && !prefs.isRead(it)
        }
    }

    companion object {
        const val GROUP_HISTORY_KIND = "group-history"
        const val GROUP_HISTORY_META_KIND = "group-history-meta"
        const val GROUP_QUEUED_KIND = "group-queued"
        const val GROUP_QUARANTINE_KIND = "group-quarantine"
        const val GROUP_DRAFT_KIND = "group-draft"
        const val GROUP_V2_CURSOR_KIND = co.fallsoft.vipi.crypto.GroupsVaultKinds.V2_CURSOR
        private const val GROUP_STATUS_INDEX_PREFIX = "group-status-idx-"
        private const val GROUP_LATEST_SEQ_PREFIX = "group-latest-seq-"
        private const val MAX_RETAINED_GAP_READ_IDS = 2048

        fun json(bytes: ByteArray) = JSONObject(bytes.toString(Charsets.UTF_8))

        fun bytes(json: JSONObject) = json.toString().toByteArray(Charsets.UTF_8)

        fun historyCursor(group: UUID, createdAt: Long, id: UUID): String =
            "$group/" + String.format(Locale.ROOT, "%019d", createdAt.coerceAtLeast(0L)) + "/$id"

        fun recordGroupHistoryInTransaction(
            vault: VaultStore,
            group: UUID,
            id: UUID,
            createdAt: Long,
        ) {
            val cursor = historyCursor(group, createdAt, id)
            vault.put(GROUP_HISTORY_KIND, cursor, bytes(JSONObject().put("id", id.toString())))
        }

        /**
         * Backfills up to [chunkSize] legacy group messages into `group-history` in one
         * transaction. Returns `true` when backfill for [group] is complete.
         */
        fun ensureGroupHistoryBackfilledStepInTransaction(
            vault: VaultStore,
            group: UUID,
            chunkSize: Int = 100,
        ): Boolean {
            val metaKey = group.toString()
            val meta = vault.get(GROUP_HISTORY_META_KIND, metaKey)
            if (meta != null && meta.contentEquals(byteArrayOf(1))) return true
            val cursorKey = "cursor/$metaKey"
            val before = vault.get(GROUP_HISTORY_META_KIND, cursorKey)?.toString(Charsets.UTF_8)
            val keys = vault.pageIDs("group-message", "$group/", before, chunkSize.coerceIn(1, 100))
            for (key in keys) {
                val raw = vault.get("group-message", key) ?: continue
                val msg = runCatching { GroupMessage.parse(json(raw)) }.getOrNull() ?: continue
                if (msg.features.isNonTimelineEvent) continue
                recordGroupHistoryInTransaction(vault, msg.group, msg.id, msg.createdAt)
            }
            if (keys.size < chunkSize.coerceIn(1, 100)) {
                vault.remove(GROUP_HISTORY_META_KIND, cursorKey)
                vault.put(GROUP_HISTORY_META_KIND, metaKey, byteArrayOf(1))
                return true
            }
            vault.put(GROUP_HISTORY_META_KIND, cursorKey, keys.last().toByteArray(Charsets.UTF_8))
            return false
        }

        fun ensureGroupHistoryBackfilledInTransaction(vault: VaultStore, group: UUID) {
            while (!ensureGroupHistoryBackfilledStepInTransaction(vault, group, chunkSize = 100)) {
                // Continue until all legacy records for this group are indexed.
            }
        }

        fun readGroupHistoryMessageInTransaction(
            vault: VaultStore,
            group: UUID,
            cursor: String,
        ): GroupMessage? {
            val rawRef = vault.get(GROUP_HISTORY_KIND, cursor) ?: return null
            val msgId =
                runCatching { json(rawRef).getString("id") }.getOrNull()?.takeIf { it.isNotEmpty() }
                    ?: return null
            val rawMsg = vault.get("group-message", "$group/$msgId") ?: return null
            return runCatching { GroupMessage.parse(json(rawMsg)) }.getOrNull()
        }

        fun pageGroupHistoryInTransaction(
            vault: VaultStore,
            group: UUID,
            before: String? = null,
            limit: Int = 50,
        ): List<Pair<String, GroupMessage>> {
            ensureGroupHistoryBackfilledInTransaction(vault, group)
            return GroupMessage.sortedNewestFirstEntries(
                vault.pageIDs(GROUP_HISTORY_KIND, "$group/", before, limit).mapNotNull { cursor ->
                    readGroupHistoryMessageInTransaction(vault, group, cursor)?.let { cursor to it }
                }
            )
        }

        private fun collectPrefixedKeys(
            vault: VaultStore,
            kind: String,
            prefix: String,
        ): List<String> {
            val keys = mutableListOf<String>()
            var before: String? = null
            while (true) {
                val page = vault.pageIDs(kind, prefix, before, 100)
                if (page.isEmpty()) break
                keys += page
                if (page.size < 100) break
                before = page.last()
            }
            return keys
        }

        fun purgeGroupHistoryInTransaction(vault: VaultStore, group: UUID) {
            val prefix = "$group/"
            listOf(GROUP_HISTORY_KIND, GROUP_QUEUED_KIND, GROUP_QUARANTINE_KIND).forEach { kind ->
                collectPrefixedKeys(vault, kind, prefix).forEach { vault.remove(kind, it) }
            }
            vault.remove(GROUP_HISTORY_META_KIND, group.toString())
            vault.remove(GROUP_HISTORY_META_KIND, "cursor/$group")
            vault.remove(GROUP_DRAFT_KIND, group.toString())
            vault.remove("group-inbox", group.toString())
            if (vault.get("group-preferences", group.toString()) != null) {
                val store = GroupsStore(vault)
                val existing = store.preferencesInTransaction(group)
                store.preferencesInTransactionWrite(
                    group,
                    existing.copy(
                        muted = false,
                        draft = "",
                        pinnedAtMs = null,
                        archived = false,
                        manualUnread = false,
                    ),
                )
            }
            GroupNotificationSupport.clearPostedInTransaction(vault, group)
            EtiquetteHoldStore.cancelConversationInTransaction(vault, group, isGroup = true)
            GroupsV2SenderKeys.purgeGroupMetadataInTransaction(vault, group)
            vault.remove("metadata", "$GROUP_STATUS_INDEX_PREFIX$group")
            vault.remove("metadata", "$GROUP_LATEST_SEQ_PREFIX$group")
        }

        fun purgeGroupDerivedIndexesInTransaction(vault: VaultStore, group: UUID) {
            val ref = ConversationRef.Group(group)
            purgeGroupHistoryInTransaction(vault, group)
            SavedMessageStore.purgeConversationInTransaction(vault, ref)
            ChatMediaDrawerStore.purgeConversationInTransaction(vault, ref)
            Wave6BChatHooks.onGroupPurgeInTransaction(vault, group)
        }

        fun purgeAllGroupHistoryInTransaction(vault: VaultStore) {
            val kinds =
                (listOf(
                        GROUP_HISTORY_KIND,
                        GROUP_HISTORY_META_KIND,
                        GROUP_QUEUED_KIND,
                        GROUP_QUARANTINE_KIND,
                        GROUP_DRAFT_KIND,
                        GroupNotificationSupport.POSTED_GROUP_NOTIFICATION_KIND,
                        GroupsMembership.KIND_APPROVED_EPOCH,
                    ) + GroupsV2SenderKeys.ALL_VAULT_KINDS)
                    .distinct()
            for (kind in kinds) vault.ids(kind).forEach { vault.remove(kind, it) }
            vault
                .ids("metadata")
                .filter { it.startsWith(GROUP_LATEST_SEQ_PREFIX) }
                .forEach { vault.remove("metadata", it) }
        }
    }
}
