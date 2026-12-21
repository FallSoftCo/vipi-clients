package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.awaitSyncSlotForFullSync
import co.fallsoft.vipi.groups.GroupAlertSkipReason
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupNotificationSupport
import co.fallsoft.vipi.groups.GroupPreferences
import co.fallsoft.vipi.groups.GroupPushLevel
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.notifications.CallCancelPushRequest
import co.fallsoft.vipi.notifications.DeletionLoadState
import co.fallsoft.vipi.notifications.SyncInboxOutcome
import co.fallsoft.vipi.notifications.executeCallCancelPushSync
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for RC6-A16a Bug #4 (`executeCallCancelPushSync` ordering and guards) and pure
 * `GroupAlertSkipReason` parity with `GroupNotificationSupport.isMessageAlertable`.
 */
class Rc6A16aCallCancelAndReasonsUnitTest {

    @Test
    fun callCancelFastPathClearsRingingNotificationBeforeFollowUpSync() = runBlocking {
        val events = mutableListOf<String>()
        val outcome =
            executeCallCancelPushSync(
                CallCancelPushRequest(
                    storageFaultCanRetry = { true },
                    sessionReady = { true },
                    userUnlocked = true,
                    cachedVaultLoadFailed = false,
                    drainCallSignals = {
                        events += "drain"
                        true
                    },
                    loadDeletion = {
                        events += "deletion"
                        DeletionLoadState.ABSENT
                    },
                    isAccountActive = {
                        events += "active"
                        true
                    },
                    hasRingingCall = {
                        events += "ringing"
                        false
                    },
                    clearIncomingCall = { events += "clear" },
                    resolveUnknownSenders = { events += "resolve_unknown" },
                    enqueueFollowUpSync = { events += "follow_up" },
                    onHandled = { events += "handled" },
                )
            )
        assertEquals(SyncInboxOutcome.COMPLETE, outcome)
        assertEquals(
            listOf(
                "active",
                "drain",
                "deletion",
                "active",
                "ringing",
                "clear",
                "resolve_unknown",
                "follow_up",
                "handled",
            ),
            events,
        )
    }

    @Test
    fun fullSyncWaitsForCallCancelFastPathWithoutSyncAgainHijack() = runBlocking {
        var syncing = true
        var callCancelActive = true
        var syncAgainSet = false
        var awaited = 0
        val acquiredAfterCallCancel =
            awaitSyncSlotForFullSync(
                isSyncing = { syncing },
                isCallCancelActive = { callCancelActive },
                requestSyncAgain = { syncAgainSet = true },
                awaitDone = {
                    awaited++
                    callCancelActive = false
                    syncing = false
                },
                onAfterCallCancelWait = { true },
            )
        assertTrue(acquiredAfterCallCancel)
        assertFalse(syncAgainSet)
        assertEquals(1, awaited)

        // When a normal full sync is active, coalesce via syncAgain and return false.
        syncing = true
        callCancelActive = false
        syncAgainSet = false
        awaited = 0
        val coalescedNormal =
            awaitSyncSlotForFullSync(
                isSyncing = { syncing },
                isCallCancelActive = { callCancelActive },
                requestSyncAgain = { syncAgainSet = true },
                awaitDone = {
                    awaited++
                    syncing = false
                },
                onAfterCallCancelWait = { true },
            )
        assertFalse(coalescedNormal)
        assertTrue(syncAgainSet)
        assertEquals(1, awaited)

        // If session closes while waiting on call_cancel, do not enter full sync.
        syncing = true
        callCancelActive = true
        val closedAfterWait =
            awaitSyncSlotForFullSync(
                isSyncing = { syncing },
                isCallCancelActive = { callCancelActive },
                requestSyncAgain = { syncAgainSet = true },
                awaitDone = {
                    callCancelActive = false
                    syncing = false
                },
                onAfterCallCancelWait = { false },
            )
        assertFalse(closedAfterWait)
    }

    @Test
    fun callCancelFastPathPreservesNewRingingCallAndRespectsAllGuards() = runBlocking {
        var cleared = 0
        var followUps = 0
        var handled = 0
        assertEquals(
            SyncInboxOutcome.COMPLETE,
            executeCallCancelPushSync(
                CallCancelPushRequest(
                    storageFaultCanRetry = { true },
                    sessionReady = { true },
                    userUnlocked = true,
                    cachedVaultLoadFailed = false,
                    drainCallSignals = { true },
                    loadDeletion = { DeletionLoadState.ABSENT },
                    isAccountActive = { true },
                    hasRingingCall = { true },
                    clearIncomingCall = { cleared++ },
                    enqueueFollowUpSync = { followUps++ },
                    onHandled = { handled++ },
                )
            ),
        )
        assertEquals(0, cleared)
        assertEquals(1, followUps)
        assertEquals(1, handled)

        // Pre-drain storage fault -> never drains, clears, or enqueues.
        var drained = false
        assertEquals(
            SyncInboxOutcome.STORAGE_FAULT,
            executeCallCancelPushSync(
                CallCancelPushRequest(
                    storageFaultCanRetry = { false },
                    sessionReady = { true },
                    userUnlocked = true,
                    cachedVaultLoadFailed = false,
                    drainCallSignals = {
                        drained = true
                        true
                    },
                    loadDeletion = { DeletionLoadState.ABSENT },
                    isAccountActive = { true },
                    hasRingingCall = { false },
                    clearIncomingCall = { cleared++ },
                    enqueueFollowUpSync = { followUps++ },
                    onHandled = { handled++ },
                )
            ),
        )
        assertFalse(drained)
        assertEquals(0, cleared)

        // Deletion pending / unavailable -> never clears, resolves unknown senders, or enqueues.
        var unknownResolved = 0
        assertEquals(
            SyncInboxOutcome.COMPLETE,
            executeCallCancelPushSync(
                CallCancelPushRequest(
                    storageFaultCanRetry = { true },
                    sessionReady = { true },
                    userUnlocked = true,
                    cachedVaultLoadFailed = false,
                    drainCallSignals = { true },
                    loadDeletion = { DeletionLoadState.PENDING },
                    isAccountActive = { true },
                    hasRingingCall = { false },
                    clearIncomingCall = { cleared++ },
                    resolveUnknownSenders = { unknownResolved++ },
                    enqueueFollowUpSync = { followUps++ },
                    onHandled = { handled++ },
                )
            ),
        )
        assertEquals(
            SyncInboxOutcome.RETRY,
            executeCallCancelPushSync(
                CallCancelPushRequest(
                    storageFaultCanRetry = { true },
                    sessionReady = { true },
                    userUnlocked = true,
                    cachedVaultLoadFailed = false,
                    drainCallSignals = { true },
                    loadDeletion = { DeletionLoadState.UNAVAILABLE },
                    isAccountActive = { true },
                    hasRingingCall = { false },
                    clearIncomingCall = { cleared++ },
                    resolveUnknownSenders = { unknownResolved++ },
                    enqueueFollowUpSync = { followUps++ },
                    onHandled = { handled++ },
                )
            ),
        )
        assertEquals(0, cleared)
        assertEquals(0, unknownResolved)

        // Inactive account -> never clears or enqueues.
        assertEquals(
            SyncInboxOutcome.COMPLETE,
            executeCallCancelPushSync(
                CallCancelPushRequest(
                    storageFaultCanRetry = { true },
                    sessionReady = { true },
                    userUnlocked = true,
                    cachedVaultLoadFailed = false,
                    drainCallSignals = { true },
                    loadDeletion = { DeletionLoadState.ABSENT },
                    isAccountActive = { false },
                    hasRingingCall = { false },
                    clearIncomingCall = { cleared++ },
                    enqueueFollowUpSync = { followUps++ },
                    onHandled = { handled++ },
                )
            ),
        )
        assertEquals(0, cleared)

        // Failed drain returns RETRY yet still clears stale call notification when idle.
        assertEquals(
            SyncInboxOutcome.RETRY,
            executeCallCancelPushSync(
                CallCancelPushRequest(
                    storageFaultCanRetry = { true },
                    sessionReady = { true },
                    userUnlocked = true,
                    cachedVaultLoadFailed = false,
                    drainCallSignals = { false },
                    loadDeletion = { DeletionLoadState.ABSENT },
                    isAccountActive = { true },
                    hasRingingCall = { false },
                    clearIncomingCall = { cleared++ },
                    enqueueFollowUpSync = { followUps++ },
                    onHandled = { handled++ },
                )
            ),
        )
        assertEquals(1, cleared)
        assertEquals(1, followUps)
        assertEquals(1, handled)
    }

    @Test
    fun groupAlertSkipReasonCoversAllReasonsAndMatchesIsMessageAlertable() {
        val self = UUID.randomUUID()
        val alice = UUID.randomUUID()
        val blocked = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val group =
            GroupSnapshot(
                id = groupId,
                title = "Study",
                epoch = 1,
                state = "active",
                members = emptyList(),
                invitations = emptyList(),
            )
        val base =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = alice,
                text = "Hola",
                createdAt = 1_000L,
                delivery = GroupDelivery.RECEIVED,
            )

        fun assertReason(
            expected: GroupAlertSkipReason?,
            g: GroupSnapshot = group,
            prefs: GroupPreferences = GroupPreferences(),
            msg: GroupMessage = base,
        ) {
            val actual =
                GroupNotificationSupport.alertSkipReason(
                    group = g,
                    prefs = prefs,
                    message = msg,
                    account = self,
                    selfUsername = "learner",
                    blockedPeers = setOf(blocked),
                )
            assertEquals(expected, actual)
            assertEquals(
                expected == null,
                GroupNotificationSupport.isMessageAlertable(
                    group = g,
                    prefs = prefs,
                    message = msg,
                    account = self,
                    selfUsername = "learner",
                    blockedPeers = setOf(blocked),
                ),
            )
        }

        assertReason(null)
        assertReason(GroupAlertSkipReason.MUTED, prefs = GroupPreferences(muted = true))
        assertReason(
            GroupAlertSkipReason.PUSH_LEVEL_MUTED,
            g = group.copy(pushLevel = GroupPushLevel.MUTED),
        )
        assertReason(
            GroupAlertSkipReason.DELIVERY_NOT_RECEIVED,
            msg = base.copy(delivery = GroupDelivery.QUEUED),
        )
        assertReason(GroupAlertSkipReason.SELF_OR_BLOCKED, msg = base.copy(sender = self))
        assertReason(GroupAlertSkipReason.SELF_OR_BLOCKED, msg = base.copy(sender = blocked))
        assertReason(
            GroupAlertSkipReason.SILENT_OR_WITHHELD_OR_NON_TIMELINE,
            msg = base.copy(silent = true),
        )
        assertReason(
            GroupAlertSkipReason.SILENT_OR_WITHHELD_OR_NON_TIMELINE,
            msg = base.copy(withheldReason = "identity_changed"),
        )
        assertReason(
            GroupAlertSkipReason.SILENT_OR_WITHHELD_OR_NON_TIMELINE,
            msg = base.copy(features = ChatFeatures(ignoredReactionEvent = true)),
        )
        assertReason(
            GroupAlertSkipReason.ALREADY_READ,
            prefs = GroupPreferences(read = setOf(base.id)),
        )
        assertReason(
            GroupAlertSkipReason.MENTIONS_ONLY_UNMATCHED,
            g = group.copy(pushLevel = GroupPushLevel.MENTIONS),
        )
        assertEquals("already_posted", GroupAlertSkipReason.ALREADY_POSTED.wire)
        assertEquals("no_recent_messages", GroupAlertSkipReason.NO_RECENT_MESSAGES.wire)

        val store = GroupsStore(TestVaultStore(self))
        assertNull(
            GroupNotificationSupport.latestAlertableUnread(
                store = store,
                group = group,
                account = self,
                selfUsername = "learner",
                blockedPeers = setOf(blocked),
            )
        )
        store.saveMessage(base)
        val first =
            GroupNotificationSupport.latestAlertableUnread(
                store,
                group,
                self,
                "learner",
                setOf(blocked),
            )
        assertTrue(first?.pending == true)
        GroupNotificationSupport.markPosted(store, mapOf(groupId to base.renderID))
        val second =
            GroupNotificationSupport.latestAlertableUnread(
                store,
                group,
                self,
                "learner",
                setOf(blocked),
            )
        assertFalse(second!!.pending)
    }
}
