package co.fallsoft.vipi

import co.fallsoft.vipi.notifications.CONVERSATION_PROMPT_COOLDOWN_MS
import co.fallsoft.vipi.notifications.ConversationPromptTarget
import co.fallsoft.vipi.notifications.ConversationPromptTrigger
import co.fallsoft.vipi.notifications.INBOX_PROMPT_COOLDOWN_MS
import co.fallsoft.vipi.notifications.NotificationEnableAction
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import co.fallsoft.vipi.notifications.NotificationPromptStore
import co.fallsoft.vipi.notifications.NotificationPromptSurface
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.notifications.resolveAndroidEnableAction
import co.fallsoft.vipi.notifications.unwrapNotificationActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPromptCoordinatorTest {
    private class InMemoryPromptStore : NotificationPromptStore {
        private val longs = mutableMapOf<String, Long>()
        private val booleans = mutableMapOf<String, Boolean>()

        override fun getLong(key: String, defaultValue: Long): Long = longs[key] ?: defaultValue

        override fun putLong(key: String, value: Long) {
            longs[key] = value
        }

        override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
            booleans[key] ?: defaultValue

        override fun putBoolean(key: String, value: Boolean) {
            booleans[key] = value
        }
    }

    @Test
    fun emptyInboxPromptVisibilityTracksAuthStateAndNotificationPermission() {
        var allowed = false
        val coordinator =
            NotificationPromptCoordinator(InMemoryPromptStore(), { allowed }, { 1_000L })

        assertTrue(coordinator.shouldShowEmptyInboxPrompt(signedInReady = true, isEmpty = true))
        assertFalse(coordinator.shouldShowEmptyInboxPrompt(signedInReady = false, isEmpty = true))
        assertFalse(coordinator.shouldShowEmptyInboxPrompt(signedInReady = true, isEmpty = false))

        allowed = true
        assertTrue(coordinator.refreshAvailability())
        assertFalse(coordinator.shouldShowEmptyInboxPrompt(signedInReady = true, isEmpty = true))

        allowed = false
        assertFalse(coordinator.refreshAvailability())
        assertTrue(coordinator.shouldShowEmptyInboxPrompt(signedInReady = true, isEmpty = true))
    }

    @Test
    fun populatedInboxBannerVisibilityTracksConversationsAndPermission() {
        var allowed = false
        val coordinator =
            NotificationPromptCoordinator(InMemoryPromptStore(), { allowed }, { 1_000L })

        assertTrue(
            coordinator.shouldShowPopulatedInboxPrompt(
                signedInReady = true,
                hasConversations = true,
            )
        )
        assertFalse(
            coordinator.shouldShowPopulatedInboxPrompt(
                signedInReady = false,
                hasConversations = true,
            )
        )
        assertFalse(
            coordinator.shouldShowPopulatedInboxPrompt(
                signedInReady = true,
                hasConversations = false,
            )
        )

        allowed = true
        assertTrue(coordinator.refreshAvailability())
        assertFalse(
            coordinator.shouldShowPopulatedInboxPrompt(
                signedInReady = true,
                hasConversations = true,
            )
        )
    }

    @Test
    fun inboxCooldownsPersistAndExpireAfterThreeDays() {
        val store = InMemoryPromptStore()
        var now = 10_000L
        val coordinator = NotificationPromptCoordinator(store, { false }, { now })

        coordinator.dismissInboxPrompt(NotificationPromptSurface.EMPTY_INBOX)
        assertFalse(coordinator.shouldShowEmptyInboxPrompt(signedInReady = true, isEmpty = true))
        // Populated inbox uses an independent per-context cooldown.
        assertTrue(
            coordinator.shouldShowPopulatedInboxPrompt(
                signedInReady = true,
                hasConversations = true,
            )
        )

        // Cooldown persists across coordinator recreation before 72 hours elapse.
        now += INBOX_PROMPT_COOLDOWN_MS - 1
        val recreated = NotificationPromptCoordinator(store, { false }, { now })
        assertFalse(recreated.shouldShowEmptyInboxPrompt(signedInReady = true, isEmpty = true))

        // After 72 hours, the empty inbox prompt becomes eligible again.
        now += 1
        assertTrue(recreated.shouldShowEmptyInboxPrompt(signedInReady = true, isEmpty = true))

        // Populated inbox 72-hour persistence and expiry across recreation.
        recreated.dismissInboxPrompt(NotificationPromptSurface.POPULATED_INBOX)
        assertFalse(
            recreated.shouldShowPopulatedInboxPrompt(signedInReady = true, hasConversations = true)
        )
        now += INBOX_PROMPT_COOLDOWN_MS - 1
        val recreatedPopulated = NotificationPromptCoordinator(store, { false }, { now })
        assertFalse(
            recreatedPopulated.shouldShowPopulatedInboxPrompt(
                signedInReady = true,
                hasConversations = true,
            )
        )
        now += 1
        assertTrue(
            recreatedPopulated.shouldShowPopulatedInboxPrompt(
                signedInReady = true,
                hasConversations = true,
            )
        )
    }

    @Test
    fun negativeClockSkewDoesNotLockOutCooldowns() {
        val store = InMemoryPromptStore()
        var now = 50_000L
        val coordinator = NotificationPromptCoordinator(store, { false }, { now })

        coordinator.dismissInboxPrompt(NotificationPromptSurface.EMPTY_INBOX)
        coordinator.dismissConversationPrompt(recordCooldown = true)
        assertTrue(coordinator.isInCooldown(NotificationPromptSurface.EMPTY_INBOX))
        assertTrue(coordinator.isInCooldown(NotificationPromptSurface.CONVERSATION))

        // Device clock jumps backwards below the stored dismissal timestamp.
        now = 40_000L
        assertFalse(coordinator.isInCooldown(NotificationPromptSurface.EMPTY_INBOX))
        assertFalse(coordinator.isInCooldown(NotificationPromptSurface.CONVERSATION))
        assertTrue(coordinator.shouldShowEmptyInboxPrompt(signedInReady = true, isEmpty = true))
        assertFalse(coordinator.conversationShownOrHandled)
    }

    @Test
    fun stateRevisionPermissionAskedAndNonCooldownDismissalWorkCorrectly() {
        val store = InMemoryPromptStore()
        var allowed = false
        val coordinator = NotificationPromptCoordinator(store, { allowed }, { 1_000L })

        assertEquals(0, coordinator.stateRevision)
        assertFalse(coordinator.permissionAsked)

        coordinator.markPermissionAsked()
        assertTrue(coordinator.permissionAsked)
        assertEquals(1, coordinator.stateRevision)
        // Persists across recreation.
        assertTrue(NotificationPromptCoordinator(store, { false }, { 1_000L }).permissionAsked)

        // onPermissionResult bumps revision even when allowed stays false (to re-check rationale).
        assertFalse(coordinator.onPermissionResult())
        assertEquals(2, coordinator.stateRevision)

        // dismissConversationPrompt(recordCooldown = false) clears UI without recording cooldown.
        coordinator.offerAfterSend("Maya")
        coordinator.dismissConversationPrompt(recordCooldown = false)
        assertNull(coordinator.activeConversationPrompt)
        assertFalse(coordinator.conversationShownOrHandled)
        assertEquals(2, coordinator.stateRevision)

        // dismissInboxPrompt bumps revision.
        coordinator.dismissInboxPrompt(NotificationPromptSurface.POPULATED_INBOX)
        assertEquals(3, coordinator.stateRevision)

        // refreshAvailability bumps revision only when availability changes.
        assertFalse(coordinator.refreshAvailability())
        assertEquals(3, coordinator.stateRevision)
        allowed = true
        assertTrue(coordinator.refreshAvailability())
        assertEquals(4, coordinator.stateRevision)
    }

    @Test
    fun conversationPostSendAndReceivedTriggersHonorPermissionsAndCooldown() {
        val store = InMemoryPromptStore()
        var allowed = false
        var now = 5_000L
        val coordinator = NotificationPromptCoordinator(store, { allowed }, { now })

        assertFalse(coordinator.conversationShownOrHandled)

        // Opening a conversation with a received message triggers the received-message prompt.
        coordinator.offerForReceivedMessage("Maya")
        assertEquals(
            ConversationPromptTarget("Maya", ConversationPromptTrigger.RECEIVED_MESSAGE, false),
            coordinator.activeConversationPrompt,
        )

        // Leaving the conversation without dismissing clears transient UI without burning cooldown.
        coordinator.clearTransientConversationPrompt()
        assertNull(coordinator.activeConversationPrompt)
        assertFalse(coordinator.conversationShownOrHandled)

        // Post-send triggers the post-send prompt.
        coordinator.offerAfterSend("Maya")
        assertEquals(
            ConversationPromptTarget("Maya", ConversationPromptTrigger.POST_SEND, false),
            coordinator.activeConversationPrompt,
        )
        // An incoming message arriving while post-send is already visible does not overwrite it.
        coordinator.offerForReceivedMessage("Maya")
        assertEquals(
            ConversationPromptTarget("Maya", ConversationPromptTrigger.POST_SEND, false),
            coordinator.activeConversationPrompt,
        )

        // Explicit dismissal starts the 48-hour conversation cooldown.
        coordinator.dismissConversationPrompt(recordCooldown = true)
        assertNull(coordinator.activeConversationPrompt)
        assertTrue(coordinator.conversationShownOrHandled)

        // Neither post-send nor received-message prompts appear during cooldown, even across
        // relaunch.
        now += CONVERSATION_PROMPT_COOLDOWN_MS - 1
        val relaunched = NotificationPromptCoordinator(store, { allowed }, { now })
        assertTrue(relaunched.conversationShownOrHandled)
        relaunched.offerAfterSend("Maya")
        relaunched.offerForReceivedMessage("Maya")
        relaunched.offerForReceivedMessage("Hiking Club", isGroup = true)
        assertNull(relaunched.activeConversationPrompt)

        // Populated inbox banner remains independent of conversation dismissal.
        assertTrue(
            relaunched.shouldShowPopulatedInboxPrompt(signedInReady = true, hasConversations = true)
        )

        // Once 48 hours pass with notifications still disabled, group and direct prompts re-enable.
        now += 1
        assertFalse(relaunched.conversationShownOrHandled)
        relaunched.offerForReceivedMessage("Hiking Club", isGroup = true)
        assertEquals(
            ConversationPromptTarget(
                "Hiking Club",
                ConversationPromptTrigger.RECEIVED_MESSAGE,
                true,
            ),
            relaunched.activeConversationPrompt,
        )
    }

    @Test
    fun replyNotificationEducationDelegatesToCoordinator() {
        val store = InMemoryPromptStore()
        var now = 2_000L
        val coordinator = NotificationPromptCoordinator(store, { false }, { now })
        val education = ReplyNotificationEducation(coordinator)

        assertNull(education.friend)
        assertFalse(education.shownOrHandled)
        assertFalse(education.permissionAsked)
        assertFalse(education.settingsUnavailable)

        education.receivedMessageOpened("Maya")
        assertEquals("Maya", education.friend)
        education.clearPresentation()
        assertNull(education.friend)
        assertFalse(education.shownOrHandled)

        education.committedUserSend("Maya")
        assertEquals("Maya", education.friend)
        education.failedSettings()
        assertTrue(education.settingsUnavailable)
        education.markPermissionAsked()
        assertTrue(education.permissionAsked)

        education.dismiss()
        assertNull(education.friend)
        assertFalse(education.settingsUnavailable)
        assertTrue(education.shownOrHandled)

        // Cooldown expires cleanly after 48h.
        now += CONVERSATION_PROMPT_COOLDOWN_MS
        assertFalse(education.shownOrHandled)
    }

    @Test
    fun enablingNotificationsImmediatelyClearsActivePromptsAndErrors() {
        var allowed = false
        val coordinator =
            NotificationPromptCoordinator(InMemoryPromptStore(), { allowed }, { 1_000L })

        coordinator.offerForReceivedMessage("Maya")
        coordinator.markSettingsUnavailable()
        assertEquals("Maya", coordinator.activeConversationPrompt?.title)
        assertTrue(coordinator.settingsUnavailable)

        allowed = true
        assertTrue(coordinator.refreshAvailability())
        assertNull(coordinator.activeConversationPrompt)
        assertFalse(coordinator.settingsUnavailable)
        assertTrue(coordinator.conversationShownOrHandled)
        assertFalse(coordinator.shouldShowEmptyInboxPrompt(signedInReady = true, isEmpty = true))
        assertFalse(
            coordinator.shouldShowPopulatedInboxPrompt(
                signedInReady = true,
                hasConversations = true,
            )
        )

        // Offers while enabled are silently ignored.
        coordinator.offerAfterSend("Maya")
        coordinator.offerForReceivedMessage("Maya")
        coordinator.offerAfterSend("Weekend Trip", isGroup = true)
        assertNull(coordinator.activeConversationPrompt)
    }

    @Test
    fun unwrapNotificationActivityHandlesNestedWrappersNullAndCycles() {
        class FakeActivity
        class FakeWrapper(var base: Any?)

        val activity = FakeActivity()
        val inner = FakeWrapper(activity)
        val outer = FakeWrapper(inner)
        val leaf = FakeWrapper(null)
        val cycle = FakeWrapper(null).also { it.base = it }

        fun resolve(node: Any?): FakeActivity? =
            unwrapNotificationActivity(
                current = node,
                isActivity = { it as? FakeActivity },
                baseContextOf = { (it as? FakeWrapper)?.base },
            )

        assertSame(activity, resolve(activity))
        assertSame(activity, resolve(outer))
        assertNull(resolve(leaf))
        assertNull(resolve(cycle))
        assertNull(resolve("not-a-context"))
        assertNull(resolve(null))
    }

    @Test
    fun androidEnableActionFollowsOsPermissionAndRationaleSemantics() {
        // Android 13+ first request: ask permission directly.
        assertEquals(
            NotificationEnableAction.REQUEST_PERMISSION,
            resolveAndroidEnableAction(
                sdkInt = 33,
                permissionGranted = false,
                askedBefore = false,
                shouldShowRationale = false,
            ),
        )
        // Android 13+ denied once with rationale available: ask permission directly again.
        assertEquals(
            NotificationEnableAction.REQUEST_PERMISSION,
            resolveAndroidEnableAction(
                sdkInt = 34,
                permissionGranted = false,
                askedBefore = true,
                shouldShowRationale = true,
            ),
        )
        // Android 13+ permanently denied (asked before, rationale false): open notification
        // settings.
        assertEquals(
            NotificationEnableAction.OPEN_SETTINGS,
            resolveAndroidEnableAction(
                sdkInt = 35,
                permissionGranted = false,
                askedBefore = true,
                shouldShowRationale = false,
            ),
        )
        // Android 13+ runtime permission granted, but channel/app notifications disabled at OS
        // level.
        assertEquals(
            NotificationEnableAction.OPEN_SETTINGS,
            resolveAndroidEnableAction(
                sdkInt = 33,
                permissionGranted = true,
                askedBefore = true,
                shouldShowRationale = false,
            ),
        )
        // Pre-Android 13 (no POST_NOTIFICATIONS runtime permission): open notification settings.
        assertEquals(
            NotificationEnableAction.OPEN_SETTINGS,
            resolveAndroidEnableAction(
                sdkInt = 32,
                permissionGranted = true,
                askedBefore = false,
                shouldShowRationale = false,
            ),
        )
    }
}
