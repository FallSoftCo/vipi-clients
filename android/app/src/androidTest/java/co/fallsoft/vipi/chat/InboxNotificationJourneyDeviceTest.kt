package co.fallsoft.vipi

import android.app.Application
import androidx.compose.ui.test.*
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.notifications.NotificationTaxonomy
import co.fallsoft.vipi.notifications.PushDelivery
import java.io.File
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class InboxNotificationJourneyDeviceTest : InboxJourneyBase() {
    @Test
    fun settingsSelectsPrivateLocalPreviewsAndHonorsRedaction() {
        val service =
            JourneyServices(
                profileRequired = false,
                accountDisplayName = "Alex",
                peerDisplayName = "Maya",
                translationFactory = {
                    object : LanguageTranslation {
                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = error("Notification must never start a model download")

                        override suspend fun isReady(source: String, target: String) = true

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ) =
                            if (text == "New reply after consent") "Nueva respuesta"
                            else "respuesta"

                        override fun close() = Unit
                    }
                },
            )
        val incoming =
            Row(service.peer, "Maya", "Coffee at six?", System.currentTimeMillis(), unread = 1)
        MainActivityJourneyFixture(
                "settings-previews",
                { app ->
                    // Earlier versions stored both “off” and “never set” as an absent token.
                    MessageVault(app, service.account).use {
                        it.transaction { it.remove("local", "notification-previews") }
                    }
                    seed(app, service, listOf(incoming))
                    service.model(app)
                },
            )
            .use { f ->
                try {
                    f.launch()
                    screen(f, Screen.HOME)
                    compose.onNodeWithTag("inbox-enable-previews").assertDoesNotExist()
                    compose
                        .onNodeWithText(f.base.getString(R.string.settings_message_previews))
                        .assertDoesNotExist()
                    compose
                        .onNodeWithText(f.base.getString(R.string.notification_reply_later))
                        .assertDoesNotExist()
                    paint(f, "inbox-without-preview-offer")
                    compose
                        .onNodeWithContentDescription(f.base.getString(R.string.nav_settings))
                        .performClick()
                    screen(f, Screen.SETTINGS)
                    compose
                        .onAllNodesWithText(f.base.getString(R.string.settings_title))
                        .assertCountEquals(1)
                    paint(f, "settings-profile-and-chats")
                    val toggle = compose.onNodeWithTag("settings-message-previews")
                    toggle
                        .performScrollTo()
                        .assertIsOff()
                        .assertTextContains(f.base.getString(R.string.settings_message_previews))
                    val generic = f.base.getString(R.string.notification_new_message_body)
                    fun notification(unlocked: Boolean) =
                        PushDelivery.buildNotifications(f.base, f.model.chat!!, unlocked)
                            .single()
                            .notification
                    fun body(note: android.app.Notification) =
                        note.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString()
                    compose.runOnIdle { assertEquals(generic, body(notification(true))) }
                    compose.onNodeWithText(generic).performScrollTo()
                    paint(f, "settings-preview-private")
                    toggle.performScrollTo().performClick().assertIsOn()
                    compose
                        .onNodeWithText(f.base.getString(R.string.settings_sample_message))
                        .performScrollTo()
                    paint(f, "settings-preview-content")
                    compose.runOnIdle {
                        assertEquals(
                            "Opting in does not reveal older history",
                            generic,
                            body(notification(true)),
                        )
                    }
                    kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Main) {
                        val chat = requireNotNull(f.model.chat)
                        chat.send("I am reading a book now.", service.peer)
                        chat.synchronize()
                        require(service.peerReceived == "I am reading a book now.")
                        service.queueAdditionalPeerReplyAndSignalInbox("New reply after consent")
                    }
                    compose.waitUntil(15_000) { service.friendReplyReceipts.get() == 1 }
                    // The encrypted arrival uses the same new-word selection as its chat bubble.
                    compose.waitUntil(15_000) {
                        body(notification(true)).contains("respuesta")
                    }
                    val shallow = body(notification(true))
                    assertNotEquals("respuesta", shallow)
                    compose.runOnIdle { f.model.selectImmersionMode(ImmersionMode.FULL_MESSAGES) }
                    compose.waitUntil(15_000) { body(notification(true)) == "Nueva respuesta" }
                    compose.runOnIdle {
                        assertTrue(
                            "A preview never marked the message read",
                            service.seenMessages.isEmpty(),
                        )
                        val privateNote = notification(true)
                        assertEquals("Nueva respuesta", body(privateNote))
                        assertEquals(
                            "Maya",
                            privateNote.extras.getString(android.app.Notification.EXTRA_TITLE),
                        )
                        assertEquals(
                            android.app.Notification.VISIBILITY_PRIVATE,
                            privateNote.visibility,
                        )
                        assertEquals(generic, body(privateNote.publicVersion))
                        assertEquals(generic, body(notification(false)))
                    }
                    f.relaunch(service::model)
                    screen(f, Screen.HOME)
                    compose.waitUntil(15_000) { body(notification(true)) == "Nueva respuesta" }
                    compose.runOnIdle {
                        assertTrue(f.model.chat!!.notificationPreviews)
                        assertEquals("Nueva respuesta", body(notification(true)))
                        f.model.chat!!.markRead(service.peer)
                        assertTrue(
                            PushDelivery.buildNotifications(f.base, f.model.chat!!, true).isEmpty()
                        )
                    }
                    compose
                        .onNodeWithContentDescription(f.base.getString(R.string.nav_settings))
                        .performClick()
                    screen(f, Screen.SETTINGS)
                    toggle.performScrollTo().performClick().assertIsOff()
                    compose
                        .onNodeWithText(f.base.getString(R.string.settings_theme))
                        .performScrollTo()
                        .performClick()
                    compose
                        .onNodeWithText(f.base.getString(R.string.appearance_dark))
                        .performClick()
                    compose.onNodeWithText(f.base.getString(R.string.nav_help)).performScrollTo()
                    paint(f, "settings-dark-about")
                    service.assertNoPurchase()
                } finally {
                    f.stopActivity()
                    service.close()
                }
            }
    }

    @Test
    fun realShadeShowsSeparatePrivateRepliesAndEachTapOpensItsFriend() {
        val service =
            JourneyServices(
                profileRequired = false,
                accountDisplayName = "Alex",
                peerDisplayName = "Maya",
            )
        val second = UUID.randomUUID()
        val firstText = "The train leaves at six."
        val nextText = "I'll meet you at the station."
        val otherText = "Dinner is ready."
        val freshMaya = "I’ll bring the tickets."
        val now = System.currentTimeMillis()
        MainActivityJourneyFixture(
                "notification-shade",
                { app ->
                    seed(
                        app,
                        service,
                        listOf(
                            Row(service.peer, "Maya", firstText, now, unread = 1),
                            Row(second, "Sam", "See you soon", now - 30_000),
                        ),
                    )
                    service.model(app)
                },
            )
            .use { f ->
                val manager = f.base.getSystemService(android.app.NotificationManager::class.java)
                val device = f.device
                fun notes() =
                    manager.activeNotifications.filter {
                        it.notification.channelId in NotificationTaxonomy.ALL_CHANNEL_IDS
                    }
                fun show(text: String) =
                    check(
                        device.wait(
                            androidx.test.uiautomator.Until.hasObject(
                                androidx.test.uiautomator.By.text(text)
                            ),
                            8_000,
                        )
                    )
                fun capture(name: String) {
                    device.waitForIdle()
                    check(device.takeScreenshot(File(f.output, "$name.png")))
                    device.dumpWindowHierarchy(File(f.output, "$name.xml"))
                }
                fun home() {
                    check(device.pressHome())
                    compose.waitUntil(8_000) {
                        !androidx.lifecycle.ProcessLifecycleOwner.get()
                            .lifecycle
                            .currentState
                            .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
                    }
                }
                fun notify() =
                    f.instrumentation.runOnMainSync {
                        PushDelivery.notify(f.base, requireNotNull(f.model.chat))
                    }
                try {
                    device.executeShellCommand(
                        "pm grant ${f.base.packageName} android.permission.POST_NOTIFICATIONS"
                    )
                    f.launch()
                    screen(f, Screen.HOME)
                    val chat = requireNotNull(f.model.chat)
                    assertTrue(chat.notificationPreviews)
                    kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Main) {
                        chat.send("See you there.", service.peer)
                        chat.synchronize()
                        check(service.peerReceived == "See you there.")
                    }
                    home()
                    kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Main) {
                        service.queueAdditionalPeerReplyAndSignalInbox(
                            nextText,
                            wakeForeground = false,
                        )
                        chat.synchronize()
                    }
                    assertEquals(1, service.friendReplyReceipts.get())
                    notify()
                    compose.waitUntil(8_000) { notes().size == 1 }
                    check(device.openNotification())
                    show(nextText)
                    capture("01-one-friend")
                    device.pressBack()
                    notes().single().let { manager.cancel(it.tag, it.id) }
                    compose.waitUntil(5_000) { notes().isEmpty() }
                    notify()
                    android.os.SystemClock.sleep(250)
                    assertTrue(
                        "Duplicate notification wake must respect dismissal",
                        notes().isEmpty(),
                    )
                    f.instrumentation.runOnMainSync {
                        seed(
                            f.model.getApplication(),
                            service,
                            listOf(Row(second, "Sam", otherText, now + 10_000, unread = 1)),
                        )
                    }
                    kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Main) {
                        chat.synchronize()
                    }
                    notify()
                    compose.waitUntil(8_000) { notes().size == 1 }
                    assertEquals(
                        otherText,
                        notes()
                            .single()
                            .notification
                            .extras
                            .getCharSequence(android.app.Notification.EXTRA_TEXT),
                    )
                    kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Main) {
                        service.queueAdditionalPeerReplyAndSignalInbox(
                            freshMaya,
                            wakeForeground = false,
                        )
                        chat.synchronize()
                    }
                    notify()
                    compose.waitUntil(8_000) { notes().size == 2 }
                    check(device.openNotification())
                    show(freshMaya)
                    show(otherText)
                    capture("02-two-friends")
                    val generic = f.base.getString(R.string.notification_new_message_body)
                    f.instrumentation.runOnMainSync {
                        for (note in PushDelivery.buildNotifications(f.base, chat, true)) {
                            assertEquals(
                                android.app.Notification.VISIBILITY_PRIVATE,
                                note.notification.visibility,
                            )
                            assertEquals(
                                generic,
                                note.notification.publicVersion.extras.getCharSequence(
                                    android.app.Notification.EXTRA_TEXT
                                ),
                            )
                        }
                        assertEquals(
                            generic,
                            PushDelivery.buildNotifications(f.base, chat, false)
                                .single()
                                .notification
                                .extras
                                .getCharSequence(android.app.Notification.EXTRA_TEXT),
                        )
                    }
                    val expand =
                        device.findObject(
                            androidx.test.uiautomator.By.res(
                                "com.android.systemui",
                                "expand_button",
                            )
                        )
                    if (
                        device.hasObject(androidx.test.uiautomator.By.text("2")) && expand != null
                    ) {
                        expand.click()
                        show(otherText)
                        capture("02b-two-friends-expanded")
                    }
                    device.findObject(androidx.test.uiautomator.By.text(otherText)).click()
                    screen(f, Screen.CONVERSATION)
                    assertEquals(second, f.model.selectedPeer)
                    compose.waitUntil(5_000) { notes().size == 1 }
                    f.capture("03-sam-opened")
                    check(device.openNotification())
                    show(freshMaya)
                    device.findObject(androidx.test.uiautomator.By.text(freshMaya)).click()
                    compose.waitUntil(8_000) { f.model.selectedPeer == service.peer }
                    compose.waitUntil(5_000) { notes().isEmpty() }
                    f.capture("04-maya-opened")
                    // An explicit OFF must redact even future deliveries and cancel
                    // existing shade content without reusing the previous consent.
                    f.instrumentation.runOnMainSync { chat.changeNotificationPreviews(false) }
                    home()
                    kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.Main) {
                        service.queueAdditionalPeerReplyAndSignalInbox(
                            "Hidden after opting out.",
                            wakeForeground = false,
                        )
                        chat.synchronize()
                    }
                    notify()
                    compose.waitUntil(8_000) { notes().size == 1 }
                    check(device.openNotification())
                    show(generic)
                    capture("05-previews-off")
                    assertFalse(
                        device.hasObject(
                            androidx.test.uiautomator.By.text("Hidden after opting out.")
                        )
                    )
                    device.pressBack()
                    f.instrumentation.runOnMainSync { f.model.authentication.signOutLocally() }
                    compose.waitUntil(5_000) { notes().isEmpty() }
                    File(f.output, "verified.json")
                        .writeText(
                            JSONObject()
                                .put("actualSystemShade", true)
                                .put("singleAndMultiTap", true)
                                .put("opaqueExternalPushTransportSimulated", true)
                                .put("privatePublicVersion", true)
                                .put("signoutCleared", true)
                                .toString()
                        )
                } finally {
                    PushDelivery.clearPosted(f.base)
                    f.finishAfterExternalIntent()
                    service.close()
                }
            }
    }

    @Test
    fun lockedEmulatorRedactsPostedReplyAndSignoutRemovesIt() {
        val service = JourneyServices(profileRequired = false)
        val body = "A private message for the unlocked screen."
        MainActivityJourneyFixture(
                "notification-lock",
                { app ->
                    seed(
                        app,
                        service,
                        listOf(
                            Row(service.peer, "Maya", body, System.currentTimeMillis(), unread = 1)
                        ),
                    )
                    service.model(app)
                },
            )
            .use { f ->
                val device = f.device
                val keyguard = f.base.getSystemService(android.app.KeyguardManager::class.java)
                val manager = f.base.getSystemService(android.app.NotificationManager::class.java)
                check(!keyguard.isDeviceSecure)
                val settings =
                    listOf(
                        "lock_screen_show_notifications",
                        "lock_screen_allow_private_notifications",
                        "lock_screen_lock_after_timeout",
                    )
                val original = settings.associateWith {
                    device.executeShellCommand("settings get secure $it").trim()
                }
                val wasDisabled = device.executeShellCommand("locksettings get-disabled").trim()
                val pin = "781534" // ephemeral owned emulator only
                try {
                    device.executeShellCommand(
                        "pm grant ${f.base.packageName} android.permission.POST_NOTIFICATIONS"
                    )
                    check(
                        device.executeShellCommand("locksettings set-pin $pin").contains("set to")
                    )
                    device.executeShellCommand(
                        "settings put secure lock_screen_show_notifications 1"
                    )
                    device.executeShellCommand(
                        "settings put secure lock_screen_allow_private_notifications 0"
                    )
                    device.executeShellCommand(
                        "settings put secure lock_screen_lock_after_timeout 0"
                    )
                    f.launch()
                    screen(f, Screen.HOME)
                    device.pressHome()
                    compose.waitUntil(8_000) {
                        !androidx.lifecycle.ProcessLifecycleOwner.get()
                            .lifecycle
                            .currentState
                            .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
                    }
                    f.instrumentation.runOnMainSync { PushDelivery.notify(f.base, f.model.chat!!) }
                    compose.waitUntil(8_000) {
                        manager.activeNotifications.any {
                            it.notification.extras.getCharSequence(
                                android.app.Notification.EXTRA_TEXT
                            ) == body
                        }
                    }
                    device.sleep()
                    android.os.SystemClock.sleep(750)
                    device.wakeUp()
                    compose.waitUntil(8_000) { keyguard.isDeviceLocked }
                    device.openNotification()
                    device.waitForIdle()
                    check(device.takeScreenshot(File(f.output, "01-secure-keyguard.png")))
                    device.dumpWindowHierarchy(File(f.output, "01-secure-keyguard.xml"))
                    assertFalse(device.hasObject(androidx.test.uiautomator.By.text(body)))
                    assertFalse(device.hasObject(androidx.test.uiautomator.By.text("Maya")))
                    f.instrumentation.runOnMainSync { f.model.authentication.signOutLocally() }
                    compose.waitUntil(5_000) {
                        manager.activeNotifications.none {
                            it.notification.channelId in NotificationTaxonomy.ALL_CHANNEL_IDS
                        }
                    }
                    File(f.output, "verified.json")
                        .writeText(
                            JSONObject()
                                .put("isDeviceLocked", keyguard.isDeviceLocked)
                                .put("hideSensitiveContent", true)
                                .put("noSenderOrMessageInLockscreen", true)
                                .put("signoutRemovedAlert", true)
                                .toString()
                        )
                } finally {
                    device.executeShellCommand("locksettings clear --old $pin")
                    device.executeShellCommand("wm dismiss-keyguard")
                    if (wasDisabled in setOf("true", "false"))
                        device.executeShellCommand("locksettings set-disabled $wasDisabled")
                    original.forEach { (key, value) ->
                        device.executeShellCommand(
                            if (value == "null") "settings delete secure $key"
                            else "settings put secure $key $value"
                        )
                    }
                    device.sleep()
                    android.os.SystemClock.sleep(400)
                    device.wakeUp()
                    device.executeShellCommand("wm dismiss-keyguard")
                    PushDelivery.clearPosted(f.base)
                    f.stopActivity()
                    service.close()
                }
            }
    }

    @Test
    fun suppressesUnsafeAndHistoricalAlertsAndErasesThePostedCard() {
        val service = JourneyServices(profileRequired = false)
        val now = System.currentTimeMillis()
        val peers = (0..4).map { UUID.randomUUID() }
        val rows = peers.mapIndexed { i, peer ->
            Row(peer, "Contact $i", "Private fixture $i", now - i * 1000L, unread = 1)
        }
        MainActivityJourneyFixture(
                "notification-eligibility",
                { app ->
                    seed(app, service, rows)
                    MessageVault(app, service.account).use { v ->
                        v.transaction {
                            v.put("blocked", peers[1].toString(), byteArrayOf(1))
                            v.put("peer-recovery-needed", peers[2].toString(), byteArrayOf(1))
                            val k = peers[3].toString()
                            val summary =
                                JSONObject(
                                    requireNotNull(v.get("thread", k)).toString(Charsets.UTF_8)
                                )
                            summary.remove("notificationDeliveryTracked")
                            v.put("thread", k, summary.toString().toByteArray())
                        }
                    }
                    service.model(app)
                },
            )
            .use { f ->
                val manager = f.base.getSystemService(android.app.NotificationManager::class.java)
                try {
                    f.device.executeShellCommand(
                        "pm grant ${f.base.packageName} android.permission.POST_NOTIFICATIONS"
                    )
                    f.launch()
                    screen(f, Screen.HOME)
                    val chat = requireNotNull(f.model.chat)
                    compose.runOnIdle {
                        MessageVault(f.model.getApplication(), service.account).use { v ->
                            v.transaction {
                                v.remove("incoming", rows[4].id.toString())
                            }
                        }
                        val alerts = PushDelivery.buildNotifications(f.base, chat, true)
                        assertEquals(
                            listOf(rows[0].text),
                            alerts.map {
                                it.notification.extras.getCharSequence(
                                    android.app.Notification.EXTRA_TEXT
                                )
                            },
                        )
                        f.model.openNotification(peers[0].toString(), "different-account")
                        assertEquals(Screen.HOME, f.model.screen)
                    }
                    f.device.pressHome()
                    compose.waitUntil(5_000) {
                        !androidx.lifecycle.ProcessLifecycleOwner.get()
                            .lifecycle
                            .currentState
                            .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
                    }
                    f.instrumentation.runOnMainSync { PushDelivery.notify(f.base, chat) }
                    compose.waitUntil(5_000) {
                        manager.activeNotifications.any {
                            it.notification.channelId in NotificationTaxonomy.ALL_CHANNEL_IDS
                        }
                    }
                    val app: Application = f.model.getApplication()
                    f.stopActivity()
                    AccountDeletion.eraseLocal(
                        app,
                        DeletionRecord(service.account, chat.userID, "synthetic", now),
                    )
                    compose.waitUntil(5_000) {
                        manager.activeNotifications.none {
                            it.notification.channelId in NotificationTaxonomy.ALL_CHANNEL_IDS
                        }
                    }
                    assertFalse(File(app.noBackupFilesDir, "messages/${service.account}").exists())
                } finally {
                    PushDelivery.clearPosted(f.base)
                    f.stopActivity()
                    service.close()
                }
            }
    }
}
