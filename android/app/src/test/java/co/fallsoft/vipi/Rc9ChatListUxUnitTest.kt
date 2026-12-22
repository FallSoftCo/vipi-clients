package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatListPrefs
import co.fallsoft.vipi.chat.ChatListPrefsStore
import co.fallsoft.vipi.chat.ChatListRules
import co.fallsoft.vipi.chat.ChatThread
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.InboxEntry
import co.fallsoft.vipi.chat.InboxFilterMode
import co.fallsoft.vipi.chat.InboxGroup
import co.fallsoft.vipi.chat.InboxRowMeta
import co.fallsoft.vipi.chat.MessageReaction
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PinDecision
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.clampInboxSwipeLogicalOffset
import co.fallsoft.vipi.chat.defaultUnmutedPushLevelForGroup
import co.fallsoft.vipi.chat.inboxSearchCandidateRows
import co.fallsoft.vipi.chat.isGroupEffectivelyMuted
import co.fallsoft.vipi.chat.isGroupSoleOwnerBlockedFromLeave
import co.fallsoft.vipi.chat.nextArchivedTargetForRow
import co.fallsoft.vipi.chat.pruneAndFilterSelected
import co.fallsoft.vipi.chat.resolveInboxRowMeta
import co.fallsoft.vipi.chat.resolveSettledRowOffset
import co.fallsoft.vipi.chat.settleInboxSwipeOffset
import co.fallsoft.vipi.chat.shouldRenderInboxRowsSection
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupNotificationSupport
import co.fallsoft.vipi.groups.GroupPreferences
import co.fallsoft.vipi.groups.GroupPushLevel
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.shouldReplaceListPreferencesSnapshot
import co.fallsoft.vipi.notifications.QuickReplyReceiver
import java.io.File
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Rc9ChatListUxUnitTest {

    private fun loadVectors(): JSONObject {
        val candidates =
            listOf(
                File("../qa/protocol/chat-list-prefs-v1.json"),
                File("qa/protocol/chat-list-prefs-v1.json"),
                File("../../qa/protocol/chat-list-prefs-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error(
                    "Could not locate qa/protocol/chat-list-prefs-v1.json from ${File(".").absolutePath}"
                )
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    @Test
    fun canonicalContractPinSortAutoUnarchiveUnreadBadgeAndFilterVectorsMatch() {
        val vectors = loadVectors()
        assertEquals(vectors.getInt("version"), ChatListRules.VERSION)
        assertEquals(vectors.getInt("max_pinned"), ChatListRules.MAX_PINNED)
        assertEquals(vectors.getBoolean("unpin_on_archive"), ChatListRules.UNPIN_ON_ARCHIVE)
        assertEquals(vectors.getString("dm_vault_kind"), ChatListRules.DM_VAULT_KIND)

        val filterModes = vectors.getJSONArray("filter_modes")
        assertEquals(
            (0 until filterModes.length()).map { filterModes.getString(it) },
            InboxFilterMode.entries.map { it.wire },
        )

        val pinCases = vectors.getJSONArray("pin_cases")
        for (i in 0 until pinCases.length()) {
            val c = pinCases.getJSONObject(i)
            val decision =
                ChatListRules.canPin(
                    existingPinned = c.getInt("existing_pinned"),
                    alreadyPinned = c.getBoolean("already_pinned"),
                    archived = c.getBoolean("archived"),
                    maxPinned = vectors.getInt("max_pinned"),
                )
            assertEquals(c.getString("name"), c.getBoolean("allowed"), decision.allowed)
            assertEquals(c.getString("name"), c.getString("reason"), decision.reason)
        }

        val sortCases = vectors.getJSONArray("sort_cases")
        for (i in 0 until sortCases.length()) {
            val c = sortCases.getJSONObject(i)
            val itemsJson = c.getJSONArray("items")
            val items = (0 until itemsJson.length()).map { itemsJson.getJSONObject(it) }
            val (main, archived) =
                ChatListRules.sortMainAndArchived(
                    items = items,
                    key = { it.getString("key") },
                    timestampMs = {
                        if (it.isNull("timestamp_ms")) null else it.getLong("timestamp_ms")
                    },
                    pinnedAtMs = {
                        if (it.isNull("pinned_at_ms")) null else it.getLong("pinned_at_ms")
                    },
                    archived = { it.getBoolean("archived") },
                )
            assertEquals(
                c.getString("name") + " main",
                jsonStringList(c.getJSONArray("expected_main_keys")),
                main.map { it.getString("key") },
            )
            assertEquals(
                c.getString("name") + " archived",
                jsonStringList(c.getJSONArray("expected_archived_keys")),
                archived.map { it.getString("key") },
            )
        }

        val autoUnarchiveCases = vectors.getJSONArray("auto_unarchive_cases")
        for (i in 0 until autoUnarchiveCases.length()) {
            val c = autoUnarchiveCases.getJSONObject(i)
            val unarchive =
                ChatListRules.shouldAutoUnarchive(
                    archived = c.getBoolean("archived"),
                    isIncoming = c.getBoolean("is_incoming"),
                    isNewMessage = c.getBoolean("is_new_message"),
                    isSilent = c.getBoolean("is_silent"),
                    isMuted = c.getBoolean("is_muted"),
                )
            val resultingArchived = if (unarchive) false else c.getBoolean("archived")
            assertEquals(c.getString("name"), c.getBoolean("expected_archived"), resultingArchived)
        }

        val badgeCases = vectors.getJSONArray("unread_badge_cases")
        for (i in 0 until badgeCases.length()) {
            val c = badgeCases.getJSONObject(i)
            assertEquals(
                c.getString("name") + " showsUnread",
                c.getBoolean("expected_shows_unread"),
                ChatListRules.showsUnread(
                    realUnread = c.getInt("real_unread"),
                    manualUnread = c.getBoolean("manual_unread"),
                ),
            )
            assertEquals(
                c.getString("name") + " badgeContribution",
                c.getInt("expected_badge_contribution"),
                ChatListRules.badgeContribution(
                    realUnread = c.getInt("real_unread"),
                    manualUnread = c.getBoolean("manual_unread"),
                    muted = c.getBoolean("muted"),
                    archived = c.getBoolean("archived"),
                ),
            )
        }

        val filterCases = vectors.getJSONArray("filter_cases")
        for (i in 0 until filterCases.length()) {
            val c = filterCases.getJSONObject(i)
            val mode = InboxFilterMode.entries.first { it.wire == c.getString("filter") }
            val itemsJson = c.getJSONArray("items")
            val items = (0 until itemsJson.length()).map { itemsJson.getJSONObject(it) }
            val filtered =
                ChatListRules.filterEntries(
                    items = items,
                    filter = mode,
                    isGroup = { it.getBoolean("is_group") },
                    realUnread = { it.getInt("real_unread") },
                    manualUnread = { it.getBoolean("manual_unread") },
                    archived = { it.getBoolean("archived") },
                )
            assertEquals(
                c.getString("name"),
                jsonStringList(c.getJSONArray("expected_keys")),
                filtered.map { it.getString("key") },
            )
        }
    }

    @Test
    fun groupPreferencesDirtyCheckPersistsEachNewFieldAndReadsLegacyRows() {
        val account = UUID.fromString("10000000-0000-4000-8000-000000000001")
        val groupId = UUID.fromString("20000000-0000-4000-8000-000000000002")
        val vault = TestVaultStore(account)

        // Seed a legacy group-preferences JSON row lacking pinned_at_ms, archived, manual_unread.
        vault.transaction {
            val legacy = JSONObject().put("muted", false).put("read", JSONArray())
            vault.put(
                "group-preferences",
                groupId.toString(),
                legacy.toString().toByteArray(Charsets.UTF_8),
            )
        }
        val initialStore = GroupsStore(vault)
        val loadedLegacy = initialStore.preferences(groupId)
        assertFalse(loadedLegacy.muted)
        assertNull(loadedLegacy.pinnedAtMs)
        assertFalse(loadedLegacy.archived)
        assertFalse(loadedLegacy.manualUnread)

        // Change ONLY pinnedAtMs on an already-existing row (tests GroupsStore dirty-check!).
        initialStore.preferences(groupId) { it.copy(pinnedAtMs = 1_700_000_000_123L) }
        val afterPinReload = GroupsStore(vault).preferences(groupId)
        assertEquals(1_700_000_000_123L, afterPinReload.pinnedAtMs)
        assertFalse(afterPinReload.archived)
        assertFalse(afterPinReload.manualUnread)

        // Change ONLY archived (clearing pin via applyGroupArchive).
        GroupsStore(vault).preferences(groupId) { ChatListRules.applyGroupArchive(it, true) }
        val afterArchiveReload = GroupsStore(vault).preferences(groupId)
        assertNull(afterArchiveReload.pinnedAtMs)
        assertTrue(afterArchiveReload.archived)
        assertFalse(afterArchiveReload.manualUnread)

        // Change ONLY manualUnread.
        GroupsStore(vault).preferences(groupId) { it.copy(manualUnread = true) }
        val afterManualReload = GroupsStore(vault).preferences(groupId)
        assertTrue(afterManualReload.archived)
        assertTrue(afterManualReload.manualUnread)

        // Clearing manualUnread via markMessagesRead with empty visibleIds returns true and
        // persists.
        assertTrue(GroupsStore(vault).markMessagesRead(groupId, emptySet(), account))
        assertFalse(GroupsStore(vault).preferences(groupId).manualUnread)
        assertFalse(GroupsStore(vault).markMessagesRead(groupId, emptySet(), account))
    }

    @Test
    fun groupAutoUnarchiveAndMarkAllCurrentReadRespectMuteSilentDuplicateOutgoingAndWatermark() {
        val account = UUID.fromString("10000000-0000-4000-8000-000000000010")
        val peer = UUID.fromString("10000000-0000-4000-8000-000000000011")
        val groupId = UUID.fromString("20000000-0000-4000-8000-000000000012")
        val vault = TestVaultStore(account)
        val store = GroupsStore(vault)

        fun receivedMsg(
            id: UUID,
            ts: Long,
            sender: UUID = peer,
            silent: Boolean = false,
            features: ChatFeatures = ChatFeatures.EMPTY,
        ) =
            GroupMessage(
                id = id,
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = sender,
                text = "msg",
                createdAt = ts,
                delivery = GroupDelivery.RECEIVED,
                silent = silent,
                actionDevice = if (features.reaction != null) UUID.randomUUID() else null,
                features = features,
            )

        // 1. Outgoing stays archived.
        store.preferences(groupId) { it.copy(archived = true, muted = false) }
        store.saveMessage(receivedMsg(UUID.randomUUID(), 1_000L, sender = account))
        assertTrue(store.preferences(groupId).archived)

        // 2. Silent incoming stays archived.
        store.saveMessage(receivedMsg(UUID.randomUUID(), 1_001L, silent = true))
        assertTrue(store.preferences(groupId).archived)

        // 3. Muted incoming stays archived.
        store.preferences(groupId) { it.copy(archived = true, muted = true) }
        store.saveMessage(receivedMsg(UUID.randomUUID(), 1_002L))
        assertTrue(store.preferences(groupId).archived)

        // 4. Non-timeline event (reaction) stays archived.
        store.preferences(groupId) { it.copy(archived = true, muted = false) }
        val targetId = UUID.randomUUID()
        store.saveMessage(
            receivedMsg(
                UUID.randomUUID(),
                1_003L,
                features =
                    ChatFeatures(
                        reaction =
                            MessageReaction(
                                message = targetId,
                                sender = peer,
                                sequence = 1,
                                emoji = "👍",
                            )
                    ),
            )
        )
        assertTrue(store.preferences(groupId).archived)

        // 5. Duplicate delivery stays archived.
        val dupId = UUID.randomUUID()
        val dupMsg = receivedMsg(dupId, 1_004L)
        store.saveMessage(dupMsg)
        assertFalse(store.preferences(groupId).archived)
        store.preferences(groupId) { it.copy(archived = true, muted = false) }
        store.saveMessage(dupMsg)
        assertTrue(store.preferences(groupId).archived)

        // 6. Incoming behind readWatermarkMs preserves explicitUnread AND unarchives.
        store.preferences(groupId) {
            it.copy(archived = true, muted = false, readWatermarkMs = 5_000L, manualUnread = true)
        }
        val behindWatermarkId = UUID.randomUUID()
        store.saveMessage(receivedMsg(behindWatermarkId, 2_000L))
        val afterBehind = store.preferences(groupId)
        assertFalse(afterBehind.archived)
        assertTrue(behindWatermarkId in afterBehind.explicitUnread)

        // 7. markAllCurrentRead clears explicitUnread, manualUnread, inbox cache, and posted alert.
        vault.transaction {
            vault.put(
                GroupNotificationSupport.POSTED_GROUP_NOTIFICATION_KIND,
                groupId.toString(),
                "posted-id".toByteArray(Charsets.UTF_8),
            )
        }
        assertTrue(store.markAllCurrentRead(groupId, account))
        val cleared = store.preferences(groupId)
        assertFalse(cleared.manualUnread)
        assertTrue(cleared.explicitUnread.isEmpty())
        assertEquals(0, store.unread(groupId, account))
        assertNull(
            vault.rawValue(
                GroupNotificationSupport.POSTED_GROUP_NOTIFICATION_KIND,
                groupId.toString(),
            )
        )
    }

    @Test
    fun dmVaultRoundTripDeleteCleanupAutoUnarchiveMarkReadAndMuteSuppression() {
        val account = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
        val peerA = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")
        val peerB = UUID.fromString("cccccccc-cccc-4ccc-8ccc-cccccccccccc")
        val vault = TestVaultStore(account)
        val history = ConversationHistory(vault)

        assertEquals(
            "direct:${peerA.toString().lowercase(Locale.ROOT)}",
            ChatListPrefsStore.storageKey(peerA),
        )

        val prefsA =
            ChatListPrefs(
                pinnedAtMs = 1_700_000_001_000L,
                archived = false,
                manualUnread = true,
                muted = true,
            )
        vault.transaction {
            ChatListPrefsStore.putDirectInTransaction(vault, peerA, prefsA)
            ChatListPrefsStore.putDirectInTransaction(vault, peerB, ChatListPrefs(archived = true))
        }
        val reloaded = vault.transaction { ChatListPrefsStore.allDirectInTransaction(vault) }
        assertEquals(prefsA, reloaded[peerA])
        assertEquals(ChatListPrefs(archived = true), reloaded[peerB])

        // Default prefs remove the vault row.
        vault.transaction {
            ChatListPrefsStore.putDirectInTransaction(vault, peerB, ChatListPrefs())
        }
        assertNull(
            vault.rawValue(ChatListRules.DM_VAULT_KIND, ChatListPrefsStore.storageKey(peerB))
        )

        // Record muted + unmuted incoming messages and verify auto-unarchive rules.
        vault.transaction {
            ChatListPrefsStore.putDirectInTransaction(
                vault,
                peerB,
                ChatListPrefs(archived = true, muted = false),
            )
            val silentId = UUID.randomUUID()
            ConversationHistory.record(
                vault,
                "incoming",
                silentId,
                peerB,
                1_000L,
                unread = true,
                silent = true,
            )
            assertTrue(ChatListPrefsStore.getDirectInTransaction(vault, peerB).archived)
            val outId = UUID.randomUUID()
            ConversationHistory.record(vault, "outgoing", outId, peerB, 1_001L, unread = false)
            assertTrue(ChatListPrefsStore.getDirectInTransaction(vault, peerB).archived)
            // Duplicate of silentId stays archived.
            ConversationHistory.record(vault, "incoming", silentId, peerB, 1_000L, unread = true)
            assertTrue(ChatListPrefsStore.getDirectInTransaction(vault, peerB).archived)
            // Non-silent incoming unmuted unarchives.
            val msgId = UUID.randomUUID()
            ConversationHistory.record(vault, "incoming", msgId, peerB, 1_002L, unread = true)
            assertFalse(ChatListPrefsStore.getDirectInTransaction(vault, peerB).archived)
        }

        // Muted incoming stays archived AND buildNotificationDeliveryInTransaction returns null.
        val mutedMsgId = UUID.randomUUID()
        vault.transaction {
            ChatListPrefsStore.putDirectInTransaction(
                vault,
                peerA,
                ChatListPrefs(archived = true, muted = true),
            )
            val envelope =
                ChatEnvelope(
                    id = mutedMsgId,
                    sender = peerA,
                    recipient = account,
                    createdAt = 2_000L,
                    type = 1,
                    ciphertext = byteArrayOf(1, 2, 3),
                )
            vault.put(
                "incoming",
                mutedMsgId.toString(),
                StoredChat(envelope, "Secret", "delivered").encode(),
            )
            ConversationHistory.record(vault, "incoming", mutedMsgId, peerA, 2_000L, unread = true)
            assertTrue(ChatListPrefsStore.getDirectInTransaction(vault, peerA).archived)
            assertNull(
                MessageRequests.buildNotificationDeliveryInTransaction(
                    vault = vault,
                    peer = peerA,
                    notificationPreviews = false,
                    protectedStorageAvailable = true,
                )
            )
            // Unmuting restores alert delivery immediately.
            ChatListPrefsStore.putDirectInTransaction(vault, peerA, ChatListPrefs(muted = false))
            assertNotNull(
                MessageRequests.buildNotificationDeliveryInTransaction(
                    vault = vault,
                    peer = peerA,
                    notificationPreviews = false,
                    protectedStorageAvailable = true,
                )
            )
        }

        // markRead clears manualUnread even when realUnread == 0, AND respects expectedUnread
        // guard.
        assertTrue(history.markRead(peerA))
        vault.transaction {
            ChatListPrefsStore.putDirectInTransaction(
                vault,
                peerA,
                ChatListPrefs(manualUnread = true),
            )
        }
        assertTrue(history.markRead(peerA, expectedUnread = 0))
        assertFalse(
            vault.transaction {
                ChatListPrefsStore.getDirectInTransaction(vault, peerA).manualUnread
            }
        )

        // Racing unread arrival: expectedUnread = 0 MUST NOT swallow unread = 1 or clear
        // manualUnread.
        vault.transaction {
            ChatListPrefsStore.putDirectInTransaction(
                vault,
                peerA,
                ChatListPrefs(manualUnread = true),
            )
            ConversationHistory.record(
                vault,
                "incoming",
                UUID.randomUUID(),
                peerA,
                3_000L,
                unread = true,
            )
        }
        assertFalse(history.markRead(peerA, expectedUnread = 0))
        assertTrue(
            vault.transaction {
                ChatListPrefsStore.getDirectInTransaction(vault, peerA).manualUnread
            }
        )

        // deleteConversation wipes peerA's prefs and keeps peerB's prefs.
        vault.transaction {
            ChatListPrefsStore.putDirectInTransaction(
                vault,
                peerB,
                ChatListPrefs(pinnedAtMs = 999L),
            )
        }
        MessageRequests.deleteConversation(vault, peerA)
        assertNull(
            vault.rawValue(ChatListRules.DM_VAULT_KIND, ChatListPrefsStore.storageKey(peerA))
        )
        assertEquals(
            999L,
            vault.transaction {
                ChatListPrefsStore.getDirectInTransaction(vault, peerB).pinnedAtMs
            },
        )
    }

    @Test
    fun pinCapUnpinOnArchiveAndSwipeClampSettleBehaveCleanly() {
        val (pinned1, d1) =
            ChatListRules.applyPinToggle(ChatListPrefs(), existingPinned = 4, nowMs = 500L)
        assertEquals(PinDecision.OK, d1)
        assertEquals(500L, pinned1.pinnedAtMs)

        val (rejected, d2) =
            ChatListRules.applyPinToggle(ChatListPrefs(), existingPinned = 5, nowMs = 600L)
        assertEquals(PinDecision.PIN_LIMIT_REACHED, d2)
        assertNull(rejected.pinnedAtMs)

        val (unpinned, d3) = ChatListRules.applyPinToggle(pinned1, existingPinned = 5, nowMs = 700L)
        assertEquals(PinDecision.OK, d3)
        assertNull(unpinned.pinnedAtMs)

        val (unarchivedAndPinned, d4) =
            ChatListRules.applyPinToggle(
                ChatListPrefs(archived = true),
                existingPinned = 3,
                nowMs = 800L,
            )
        assertEquals(PinDecision.UNARCHIVE_AND_PIN, d4)
        assertFalse(unarchivedAndPinned.archived)
        assertEquals(800L, unarchivedAndPinned.pinnedAtMs)

        val archivedAfterPin = ChatListRules.applyArchive(pinned1, archived = true)
        assertTrue(archivedAfterPin.archived)
        assertNull(archivedAfterPin.pinnedAtMs)

        val groupArchived =
            ChatListRules.applyGroupArchive(GroupPreferences(pinnedAtMs = 500L), archived = true)
        assertTrue(groupArchived.archived)
        assertNull(groupArchived.pinnedAtMs)

        assertEquals(
            152f,
            clampInboxSwipeLogicalOffset(300f, maxLeadingPx = 152f, maxTrailingPx = 152f),
        )
        assertEquals(
            -152f,
            clampInboxSwipeLogicalOffset(-300f, maxLeadingPx = 152f, maxTrailingPx = 152f),
        )
        assertEquals(152f, settleInboxSwipeOffset(70f, maxLeadingPx = 152f, maxTrailingPx = 152f))
        assertEquals(-152f, settleInboxSwipeOffset(-70f, maxLeadingPx = 152f, maxTrailingPx = 152f))
        assertEquals(0f, settleInboxSwipeOffset(20f, maxLeadingPx = 152f, maxTrailingPx = 152f))
    }

    @Test
    fun groupPushLevelMutedIsRespectedEvenWhenLocalMutedFalseAndReloadsAllPrefs() {
        val account = UUID.fromString("30000000-0000-4000-8000-000000000001")
        val peer = UUID.fromString("30000000-0000-4000-8000-000000000002")
        val groupId = UUID.fromString("40000000-0000-4000-8000-000000000003")
        val vault = TestVaultStore(account)
        val store = GroupsStore(vault)

        val mutedRoster =
            GroupSnapshot(
                id = groupId,
                title = "Muted V2",
                epoch = 1,
                state = "active",
                members =
                    listOf(
                        GroupMember(
                            account,
                            "Me",
                            "me",
                            GroupRole.OWNER,
                            joinedEpoch = 1,
                            device = null,
                        ),
                        GroupMember(
                            peer,
                            "Peer",
                            "peer",
                            GroupRole.MEMBER,
                            joinedEpoch = 1,
                            device = null,
                        ),
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
                pushLevel = GroupPushLevel.MUTED,
            )
        store.save(mutedRoster)
        store.preferences(groupId) { it.copy(muted = false, archived = true, pinnedAtMs = null) }

        val entry = InboxGroup(mutedRoster, latest = null, unread = 4)
        val meta = resolveInboxRowMeta(entry, emptyMap(), store.allPreferences())
        assertTrue(isGroupEffectivelyMuted(mutedRoster, GroupPreferences(muted = false)))
        assertTrue(meta.muted)
        assertEquals(0, meta.badgeContribution)
        assertEquals(GroupPushLevel.ALL, defaultUnmutedPushLevelForGroup(mutedRoster))

        // Incoming message into a pushLevel=MUTED group (even with prefs.muted=false) stays
        // archived.
        store.saveMessage(
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = peer,
                text = "ping",
                createdAt = 5_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        )
        val reloadedPrefs = GroupsStore(vault).allPreferences()
        assertTrue(reloadedPrefs.getValue(groupId).archived)

        // Unmuting target for a large group never returns MUTED.
        val largeMembers =
            (0 until 30).map { idx ->
                GroupMember(
                    if (idx == 0) account else UUID.randomUUID(),
                    "U$idx",
                    "u$idx",
                    if (idx == 0) GroupRole.OWNER else GroupRole.MEMBER,
                    joinedEpoch = 1,
                    device = null,
                )
            }
        val largeGroup = mutedRoster.copy(members = largeMembers, pushLevel = GroupPushLevel.MUTED)
        assertEquals(GroupPushLevel.MENTIONS, defaultUnmutedPushLevelForGroup(largeGroup))

        // Reloading allPreferences on a fresh store preserves pinnedAtMs / archived / manualUnread.
        val pinnedGroupId = UUID.fromString("40000000-0000-4000-8000-000000000004")
        store.preferences(pinnedGroupId) { it.copy(pinnedAtMs = 777_000L, manualUnread = true) }
        val freshAll = GroupsStore(vault).allPreferences()
        assertEquals(777_000L, freshAll.getValue(pinnedGroupId).pinnedAtMs)
        assertTrue(freshAll.getValue(pinnedGroupId).manualUnread)
        assertTrue(freshAll.getValue(groupId).archived)
    }

    @Test
    fun inboxSearchIncludesArchivedChatsEvenWhenMainInboxIsEmpty() {
        val peer = UUID.fromString("50000000-0000-4000-8000-000000000001")
        val groupId = UUID.fromString("50000000-0000-4000-8000-000000000002")
        val mainEntry = InboxEntry.Direct(ChatThread(peer, latest = null, unread = 0))
        val archivedEntry =
            InboxGroup(
                GroupSnapshot(
                    id = groupId,
                    title = "Old Trip",
                    epoch = 1,
                    state = "active",
                    members = emptyList(),
                    invitations = emptyList(),
                ),
                latest = null,
                unread = 1,
            )

        assertEquals(
            listOf(mainEntry),
            inboxSearchCandidateRows(listOf(mainEntry), listOf(archivedEntry), searchQuery = "  "),
        )
        assertEquals(
            listOf(mainEntry, archivedEntry),
            inboxSearchCandidateRows(
                listOf(mainEntry),
                listOf(archivedEntry),
                searchQuery = "trip",
            ),
        )
        assertEquals(
            listOf(archivedEntry),
            inboxSearchCandidateRows(emptyList(), listOf(archivedEntry), searchQuery = "trip"),
        )
        assertFalse(shouldRenderInboxRowsSection(emptyList(), listOf(archivedEntry), ""))
        assertTrue(shouldRenderInboxRowsSection(emptyList(), listOf(archivedEntry), "trip"))
    }

    @Test
    fun round1ReviewFixesSwipeDeadZoneCompactSummaryVersionGuardPurgeAndSelection() {
        // 1. Swipe 0.45f release settles to full revealed offset (no 0.4f/0.5f dead zone).
        assertEquals(
            152f,
            resolveSettledRowOffset(
                selectionMode = false,
                revealedHere = true,
                dragOffsetPx = 152f * 0.45f,
                maxLeadingPx = 152f,
                maxTrailingPx = 152f,
            ),
        )
        assertEquals(
            -152f,
            resolveSettledRowOffset(
                selectionMode = false,
                revealedHere = true,
                dragOffsetPx = -152f * 0.45f,
                maxLeadingPx = 152f,
                maxTrailingPx = 152f,
            ),
        )
        assertEquals(
            0f,
            resolveSettledRowOffset(
                selectionMode = true,
                revealedHere = true,
                dragOffsetPx = 152f,
                maxLeadingPx = 152f,
                maxTrailingPx = 152f,
            ),
        )

        // 2. Archived search hit toggles !meta.archived (unarchives instead of no-op).
        assertFalse(nextArchivedTargetForRow(InboxRowMeta(archived = true)))
        assertTrue(nextArchivedTargetForRow(InboxRowMeta(archived = false)))

        // 3. Compact-summary v2 group uses effectiveMemberCount (not members.size == 0).
        val owner = UUID.fromString("60000000-0000-4000-8000-000000000001")
        val compactGroupId = UUID.fromString("60000000-0000-4000-8000-000000000002")
        val compactLarge =
            GroupSnapshot(
                id = compactGroupId,
                title = "Big Room",
                epoch = 1,
                state = "active",
                members = listOf(GroupMember(owner, "Owner", "owner", GroupRole.OWNER, 1, null)),
                invitations = emptyList(),
                protocolVersion = 2,
                pushLevel = GroupPushLevel.MUTED,
                memberCount = 40,
                isCompactSummary = true,
            )
        assertEquals(GroupPushLevel.MENTIONS, defaultUnmutedPushLevelForGroup(compactLarge))
        assertTrue(isGroupSoleOwnerBlockedFromLeave(compactLarge, owner))

        // 4. Stale listPreferencesVersion snapshot must not overwrite newer mutation.
        assertTrue(shouldReplaceListPreferencesSnapshot(currentVersion = 3L, expectedVersion = 3L))
        assertFalse(shouldReplaceListPreferencesSnapshot(currentVersion = 4L, expectedVersion = 3L))

        // 5. purgeGroupHistoryInTransaction resets chat-list fields while preserving read state so
        // rejoin never resurrects pre-leave read messages as unread (R4-P0-5).
        val vault = TestVaultStore(owner)
        val store = GroupsStore(vault)
        val peer = UUID.fromString("60000000-0000-4000-8000-000000000003")
        val preLeaveMsgId = UUID.fromString("60000000-0000-4000-8000-000000000004")
        store.saveMessage(
            GroupMessage(
                id = preLeaveMsgId,
                group = compactGroupId,
                epoch = 1,
                membershipRevision = 1,
                sender = peer,
                text = "Already read",
                createdAt = 10_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        )
        assertTrue(store.markMessagesRead(compactGroupId, setOf(preLeaveMsgId), owner))
        store.preferences(compactGroupId) {
            it.copy(
                pinnedAtMs = 123_456L,
                archived = true,
                manualUnread = true,
                muted = true,
                readWatermarkMs = 10_000L,
            )
        }
        assertTrue(store.preferences(compactGroupId).isPinned)
        vault.transaction { GroupsStore.purgeGroupHistoryInTransaction(vault, compactGroupId) }
        val afterPurgeStore = GroupsStore(vault)
        val afterPurge = afterPurgeStore.preferences(compactGroupId)
        assertNull(afterPurge.pinnedAtMs)
        assertFalse(afterPurge.archived)
        assertFalse(afterPurge.manualUnread)
        assertFalse(afterPurge.muted)
        assertEquals(0, afterPurgeStore.inboxSummary(compactGroupId).second)

        // 6. Bulk selection prunes to visibleRows; quick-reply clears manualUnread even when empty.
        val p1 = UUID.fromString("70000000-0000-4000-8000-000000000001")
        val p2 = UUID.fromString("70000000-0000-4000-8000-000000000002")
        val r1 = InboxEntry.Direct(ChatThread(p1, latest = null, unread = 0))
        val r2 = InboxEntry.Direct(ChatThread(p2, latest = null, unread = 0))
        assertEquals(listOf(r1), pruneAndFilterSelected(listOf(r1), setOf(r1.key, r2.key)))
        assertFalse(QuickReplyReceiver.shouldMarkGroupReadAfterQuickReply(emptySet(), false))
        assertTrue(QuickReplyReceiver.shouldMarkGroupReadAfterQuickReply(emptySet(), true))
        assertTrue(QuickReplyReceiver.shouldMarkGroupReadAfterQuickReply(setOf(p1), false))
    }

    private fun jsonStringList(array: JSONArray): List<String> =
        (0 until array.length()).map { array.getString(it) }
}
