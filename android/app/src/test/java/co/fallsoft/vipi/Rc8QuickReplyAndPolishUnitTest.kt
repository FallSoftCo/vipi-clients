package co.fallsoft.vipi

import android.app.PendingIntent
import co.fallsoft.vipi.chat.shouldOfferDirectReplyNotificationPrompt
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.crypto.VaultCorruptException
import co.fallsoft.vipi.crypto.VaultFullException
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.shouldClearGroupNotificationAfterMarkRead
import co.fallsoft.vipi.notifications.QuickReplyOutcome
import co.fallsoft.vipi.notifications.QuickReplyReceiver
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Rc8QuickReplyAndPolishUnitTest {

    @Test
    fun quickReplyRequestCodeIsDeterministicUniqueAndDisjointFromAlertIds() {
        val account = "user-a"
        val peerA = UUID.fromString("11111111-1111-4111-8111-111111111111")
        val peerB = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val groupG = UUID.fromString("33333333-3333-4333-8333-333333333333")
        val dmSameIdAsGroup =
            QuickReplyReceiver.quickReplyRequestCode(account, peer = groupG, groupId = null)
        val groupCode =
            QuickReplyReceiver.quickReplyRequestCode(account, peer = null, groupId = groupG)
        val dmACode =
            QuickReplyReceiver.quickReplyRequestCode(account, peer = peerA, groupId = null)
        val dmARepeat =
            QuickReplyReceiver.quickReplyRequestCode(account, peer = peerA, groupId = null)
        val dmBCode =
            QuickReplyReceiver.quickReplyRequestCode(account, peer = peerB, groupId = null)
        val otherAccountDmA =
            QuickReplyReceiver.quickReplyRequestCode("user-b", peer = peerA, groupId = null)

        assertEquals(dmACode, dmARepeat)
        assertNotEquals(dmACode, dmBCode)
        assertNotEquals(dmACode, groupCode)
        assertNotEquals(dmBCode, groupCode)
        assertNotEquals(dmSameIdAsGroup, groupCode)
        assertNotEquals(dmACode, otherAccountDmA)
        for (code in listOf(dmACode, dmBCode, groupCode, dmSameIdAsGroup, otherAccountDmA)) {
            assertTrue("request code must be positive: $code", code > 0)
            assertNotEquals(1, code)
            assertNotEquals(2, code)
            assertNotEquals(3, code)
            assertNotEquals(4, code)
            assertEquals("top nibble reserved for quick reply", 0x4, (code ushr 28) and 0xF)
        }
    }

    @Test
    fun quickReplyEligibilityRejectsRequestsCallsNullBodyAndDirectBootLocked() {
        val peer = UUID.fromString("11111111-1111-4111-8111-111111111111")
        val group = UUID.fromString("33333333-3333-4333-8333-333333333333")

        assertTrue(
            QuickReplyReceiver.isQuickReplyEligible(
                peer = peer,
                groupId = null,
                body = "Hello",
                isMessageRequest = false,
                protectedStorageAvailable = true,
            )
        )
        assertTrue(
            QuickReplyReceiver.isQuickReplyEligible(
                peer = null,
                groupId = group,
                body = "Alice: Hello",
                isMessageRequest = false,
                protectedStorageAvailable = true,
            )
        )
        assertFalse(
            QuickReplyReceiver.isQuickReplyEligible(
                peer = peer,
                groupId = null,
                body = "Hello",
                isMessageRequest = true,
                protectedStorageAvailable = true,
            )
        )
        assertFalse(
            QuickReplyReceiver.isQuickReplyEligible(
                peer = peer,
                groupId = null,
                body = null,
                isMessageRequest = false,
                protectedStorageAvailable = true,
            )
        )
        assertFalse(
            QuickReplyReceiver.isQuickReplyEligible(
                peer = peer,
                groupId = null,
                body = "   ",
                isMessageRequest = false,
                protectedStorageAvailable = true,
            )
        )
        assertFalse(
            QuickReplyReceiver.isQuickReplyEligible(
                peer = peer,
                groupId = null,
                body = "Hello",
                isMessageRequest = false,
                protectedStorageAvailable = false,
            )
        )
        assertFalse(
            QuickReplyReceiver.isQuickReplyEligible(
                peer = null,
                groupId = null,
                body = "Incoming call",
                isMessageRequest = false,
                protectedStorageAvailable = true,
            )
        )
        assertFalse(
            QuickReplyReceiver.isQuickReplyEligible(
                peer = peer,
                groupId = group,
                body = "Ambiguous target",
                isMessageRequest = false,
                protectedStorageAvailable = true,
            )
        )
    }

    @Test
    fun replyTextValidationEnforcesNonBlankAnd32KbUtf8Bound() {
        assertNull(QuickReplyReceiver.validateReplyText(null))
        assertNull(QuickReplyReceiver.validateReplyText(""))
        assertNull(QuickReplyReceiver.validateReplyText("   \n\t  "))
        assertEquals("Hola!", QuickReplyReceiver.validateReplyText("  Hola!  "))

        val exactAscii = "a".repeat(32_768)
        assertNotNull(QuickReplyReceiver.validateReplyText(exactAscii))
        assertNull(QuickReplyReceiver.validateReplyText("a".repeat(32_769)))

        // Each 4-byte emoji exceeds 32,768 UTF-8 bytes even when UTF-16 length is far smaller.
        val exactEmoji = "\uD83D\uDE00".repeat(32_768 / 4)
        assertEquals(32_768, exactEmoji.toByteArray(Charsets.UTF_8).size)
        assertNotNull(QuickReplyReceiver.validateReplyText(exactEmoji))
        assertNull(QuickReplyReceiver.validateReplyText(exactEmoji + "\uD83D\uDE00"))
    }

    @Test
    fun errorClassificationSeparatesTerminalFailuresFromOfflineRetries() {
        val peer = UUID.fromString("44444444-4444-4444-8444-444444444444")
        val terminalCodes =
            listOf(
                403 to "guest_cap_reached",
                401 to "guest_expired",
                403 to "account_deleted",
                403 to "blocked",
                403 to "contact_blocked",
                409 to "recipient_identity_changed",
                401 to "device_revoked",
            )
        for ((status, code) in terminalCodes) {
            assertEquals(
                "Expected FAILED for $status/$code",
                QuickReplyOutcome.FAILED,
                QuickReplyReceiver.classifyQuickReplyError(
                    ServiceFailure(status, code),
                    persisted = true,
                ),
            )
        }
        assertEquals(
            QuickReplyOutcome.FAILED,
            QuickReplyReceiver.classifyQuickReplyError(PeerIdentityChanged(peer), persisted = true),
        )
        assertEquals(
            QuickReplyOutcome.FAILED,
            QuickReplyReceiver.classifyQuickReplyError(VaultFullException(), persisted = false),
        )
        assertEquals(
            QuickReplyOutcome.FAILED,
            QuickReplyReceiver.classifyQuickReplyError(VaultCorruptException(), persisted = true),
        )
        assertEquals(
            QuickReplyOutcome.OFFLINE_QUEUED,
            QuickReplyReceiver.classifyQuickReplyError(IOException("offline"), persisted = true),
        )
        assertEquals(
            QuickReplyOutcome.FAILED,
            QuickReplyReceiver.classifyQuickReplyError(IOException("offline"), persisted = false),
        )
        assertEquals(
            QuickReplyOutcome.OFFLINE_QUEUED,
            QuickReplyReceiver.classifyQuickReplyError(
                ServiceFailure(503, "service_unavailable"),
                persisted = true,
            ),
        )
    }

    @Test
    fun journalAndGroupDeliveryClassificationMatchesExpectedOutcomes() {
        assertEquals(
            QuickReplyOutcome.SENT,
            QuickReplyReceiver.classifyDirectJournalState("accepted", sessionTerminal = false),
        )
        assertEquals(
            QuickReplyOutcome.SENT,
            QuickReplyReceiver.classifyDirectJournalState("delivered", sessionTerminal = true),
        )
        assertEquals(
            QuickReplyOutcome.FAILED,
            QuickReplyReceiver.classifyDirectJournalState("failed", sessionTerminal = false),
        )
        assertEquals(
            QuickReplyOutcome.OFFLINE_QUEUED,
            QuickReplyReceiver.classifyDirectJournalState("queued", sessionTerminal = false),
        )
        assertEquals(
            QuickReplyOutcome.FAILED,
            QuickReplyReceiver.classifyDirectJournalState("queued", sessionTerminal = true),
        )
        assertEquals(
            QuickReplyOutcome.SENT,
            QuickReplyReceiver.classifyGroupDeliveryName("ACCEPTED", sessionTerminal = false),
        )
        assertEquals(
            QuickReplyOutcome.FAILED,
            QuickReplyReceiver.classifyGroupDeliveryName(
                "MEMBERSHIP_CHANGED",
                sessionTerminal = false,
            ),
        )
        assertEquals(
            QuickReplyOutcome.FAILED,
            QuickReplyReceiver.classifyGroupDeliveryName(
                "IDENTITY_CHANGED",
                sessionTerminal = false,
            ),
        )
        assertEquals(
            QuickReplyOutcome.OFFLINE_QUEUED,
            QuickReplyReceiver.classifyGroupDeliveryName("QUEUED", sessionTerminal = false),
        )
        assertEquals(
            QuickReplyOutcome.FAILED,
            QuickReplyReceiver.classifyGroupDeliveryName("QUEUED", sessionTerminal = true),
        )
    }

    @Test
    fun groupMessagePrefixRemovalAndPendingIntentFlagsMatchContracts() {
        assertEquals(
            "Hola equipo",
            QuickReplyReceiver.extractGroupMessageText(
                body = "Alice: Hola equipo",
                senderName = "Alice",
                isGroup = true,
            ),
        )
        assertEquals(
            "Alice: Hola",
            QuickReplyReceiver.extractGroupMessageText(
                body = "Alice: Hola",
                senderName = "Alice",
                isGroup = false,
            ),
        )
        assertEquals(
            PendingIntent.FLAG_UPDATE_CURRENT,
            QuickReplyReceiver.quickReplyPendingIntentFlags(sdkInt = 30),
        )
        assertEquals(
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            QuickReplyReceiver.quickReplyPendingIntentFlags(sdkInt = 31),
        )
    }

    @Test
    fun notificationPromptSuppressedForGuestsBlockedAndRequests() {
        assertTrue(
            shouldOfferDirectReplyNotificationPrompt(
                blocked = false,
                isMessageRequest = false,
                isGuest = false,
            )
        )
        assertFalse(
            shouldOfferDirectReplyNotificationPrompt(
                blocked = false,
                isMessageRequest = false,
                isGuest = true,
            )
        )
        assertFalse(
            shouldOfferDirectReplyNotificationPrompt(
                blocked = true,
                isMessageRequest = false,
                isGuest = false,
            )
        )
        assertFalse(
            shouldOfferDirectReplyNotificationPrompt(
                blocked = false,
                isMessageRequest = true,
                isGuest = false,
            )
        )
    }

    @Test
    fun markReadOnlyRunsAfterConfirmedSentOutcome() {
        assertTrue(QuickReplyReceiver.shouldMarkReadForQuickReplyOutcome(QuickReplyOutcome.SENT))
        assertFalse(
            QuickReplyReceiver.shouldMarkReadForQuickReplyOutcome(QuickReplyOutcome.OFFLINE_QUEUED)
        )
        assertFalse(QuickReplyReceiver.shouldMarkReadForQuickReplyOutcome(QuickReplyOutcome.FAILED))
    }

    @Test
    fun ensureGroupProtocolReadyChecksUncachedProtocolAndStopsOnTerminalState() = runBlocking {
        val uncachedCalls = AtomicInteger(0)
        assertTrue(
            QuickReplyReceiver.ensureGroupProtocolReady(
                hasCachedProtocol = { false },
                checkProtocol = {
                    uncachedCalls.incrementAndGet()
                    true
                },
                isTerminal = { false },
            )
        )
        assertEquals(1, uncachedCalls.get())

        val cachedCalls = AtomicInteger(0)
        assertTrue(
            QuickReplyReceiver.ensureGroupProtocolReady(
                hasCachedProtocol = { true },
                checkProtocol = {
                    cachedCalls.incrementAndGet()
                    true
                },
                isTerminal = { false },
            )
        )
        assertEquals(0, cachedCalls.get())

        var terminalAfterRefresh = false
        assertFalse(
            QuickReplyReceiver.ensureGroupProtocolReady(
                hasCachedProtocol = { false },
                checkProtocol = {
                    terminalAfterRefresh = true
                    false
                },
                isTerminal = { terminalAfterRefresh },
            )
        )
        assertTrue(terminalAfterRefresh)

        val terminalCachedCalls = AtomicInteger(0)
        assertFalse(
            QuickReplyReceiver.ensureGroupProtocolReady(
                hasCachedProtocol = { true },
                checkProtocol = {
                    terminalCachedCalls.incrementAndGet()
                    true
                },
                isTerminal = { true },
            )
        )
        assertEquals(0, terminalCachedCalls.get())
    }

    @Test
    fun groupMarkReadClearNotificationFlagRespectsSpinnerPreservation() {
        val account = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa")
        val peer = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb")
        val groupId = UUID.fromString("cccccccc-cccc-4ccc-8ccc-cccccccccccc")
        val messageId = UUID.fromString("dddddddd-dddd-4ddd-8ddd-dddddddddddd")
        val store = GroupsStore(TestVaultStore(account))
        store.saveMessage(
            GroupMessage(
                id = messageId,
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = peer,
                text = "Hola",
                createdAt = 1_700_000_000_000L,
                delivery = GroupDelivery.RECEIVED,
            )
        )
        assertEquals(1, store.unread(groupId, account))
        assertTrue(store.markMessagesRead(groupId, setOf(messageId), account))
        assertEquals(0, store.unread(groupId, account))
        assertFalse(
            shouldClearGroupNotificationAfterMarkRead(
                clearNotification = false,
                remainingUnread = store.unread(groupId, account),
            )
        )
        assertTrue(
            shouldClearGroupNotificationAfterMarkRead(
                clearNotification = true,
                remainingUnread = store.unread(groupId, account),
            )
        )
        assertFalse(
            shouldClearGroupNotificationAfterMarkRead(
                clearNotification = true,
                remainingUnread = 1,
            )
        )
    }
}
