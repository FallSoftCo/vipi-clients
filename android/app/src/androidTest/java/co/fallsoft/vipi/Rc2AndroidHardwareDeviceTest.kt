package co.fallsoft.vipi

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.InAppMessageBannerCard
import co.fallsoft.vipi.chat.ActiveVoiceCallState
import co.fallsoft.vipi.chat.CallScreen
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.MessageChoice
import co.fallsoft.vipi.chat.MessageOriginalChooser
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.TabSettlementState
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.TabSplitSummaryCard
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupPushLevel
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageBubble
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.ConversationSpeech
import co.fallsoft.vipi.speech.PlayingWord
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical-device hardware regression suite for RC2-B Android fixes, executed in isolated
 * `co.fallsoft.vipi.sourcecontextqa` without touching release `co.fallsoft.vipi` (`vc 55`).
 */
@RunWith(AndroidJUnit4::class)
class Rc2AndroidHardwareDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val tempDirs = mutableListOf<File>()

    @Before
    fun setUp() {
        compose.activityRule.scenario.onActivity { activity ->
            activity.setShowWhenLocked(true)
            activity.setTurnScreenOn(true)
        }
    }

    @After
    fun tearDown() {
        PushDelivery.clearPushRegistered(context)
        PushDelivery.resetActivityVisibilityForTests()
        PushDelivery.clearPosted(context)
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun isolatedContext(): ContextWrapper {
        val dir = File(context.cacheDir, "rc2-hw-${UUID.randomUUID()}").apply { mkdirs() }
        tempDirs += dir
        return object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = dir

            override fun getFilesDir(): File = dir

            override fun getCacheDir(): File = dir
        }
    }

    @Test
    fun p0_1_selfHealingPushRegistrationAndVisibilityTrackerOnDevice() {
        PushDelivery.clearPushRegistered(context)
        val device = UUID.randomUUID()
        val now = 1_700_000_000_000L

        assertFalse(
            PushDelivery.isPushRegistrationCurrent(context, "acct-1", device, "tok-v1", now)
        )
        PushDelivery.markPushRegistered(context, "acct-1", device, "tok-v1", now)
        assertTrue(
            PushDelivery.isPushRegistrationCurrent(
                context,
                "acct-1",
                device,
                "tok-v1",
                now + 60_000L,
            )
        )
        assertFalse(
            "Rotated FCM token must force re-registration",
            PushDelivery.isPushRegistrationCurrent(
                context,
                "acct-1",
                device,
                "tok-v2",
                now + 60_000L,
            ),
        )
        assertFalse(
            "Registration older than 24h must force periodic re-confirmation",
            PushDelivery.isPushRegistrationCurrent(
                context,
                "acct-1",
                device,
                "tok-v1",
                now + PushDelivery.PUSH_RECONFIRM_INTERVAL_MS + 1_000L,
            ),
        )

        // Real visibility tracker overrides ProcessLifecycleOwner immediately with 0ms lag.
        PushDelivery.setActivityVisible(false)
        assertFalse(PushDelivery.isUiActivelyVisible(context))
    }

    @Test
    fun p0_3_incomingCallChannelCallStyleFullScreenIntentAndPrivacyOnDevice() {
        PushDelivery.ensureIncomingCallChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = manager.getNotificationChannel(PushDelivery.INCOMING_CALL_CHANNEL)
        assertNotNull("Dedicated vipi_incoming_calls channel must exist", channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertTrue(
            "Channel lockscreenVisibility must be PRIVATE (0) or system default VISIBILITY_NO_OVERRIDE (-1000), got ${channel.lockscreenVisibility}",
            channel.lockscreenVisibility == Notification.VISIBILITY_PRIVATE ||
                channel.lockscreenVisibility == -1000,
        )

        val callId = UUID.randomUUID().toString()
        val unlockedWithPreviews =
            PushDelivery.buildIncomingCallNotification(
                context = context,
                account = "acct-call",
                callId = callId,
                callerName = "Sofía Mendoza",
                notificationPreviews = true,
                protectedStorageAvailable = true,
                deviceLocked = false,
            )
        assertEquals(PushDelivery.INCOMING_CALL_CHANNEL, unlockedWithPreviews.channelId)
        assertNotNull(
            "Incoming call notification must attach fullScreenIntent",
            unlockedWithPreviews.fullScreenIntent,
        )
        assertTrue(
            "Incoming call must be ongoing",
            (unlockedWithPreviews.flags and Notification.FLAG_ONGOING_EVENT) != 0,
        )
        assertFalse(
            "Incoming call must not auto-cancel",
            (unlockedWithPreviews.flags and Notification.FLAG_AUTO_CANCEL) != 0,
        )
        assertEquals(NotificationCompat.CATEGORY_CALL, unlockedWithPreviews.category)
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, unlockedWithPreviews.visibility)
        assertNotNull("CallStyle must expose publicVersion", unlockedWithPreviews.publicVersion)
        val answerIntent =
            unlockedWithPreviews.extras.getParcelable(
                Notification.EXTRA_ANSWER_INTENT,
                PendingIntent::class.java,
            )
        val declineIntent =
            unlockedWithPreviews.extras.getParcelable(
                Notification.EXTRA_DECLINE_INTENT,
                PendingIntent::class.java,
            )
        assertNotNull("CallStyle must wire Answer PendingIntent", answerIntent)
        assertNotNull("CallStyle must wire Decline PendingIntent", declineIntent)
        if (Build.VERSION.SDK_INT >= 31) {
            assertTrue(
                "Answer PendingIntent must be Activity-backed (no Android 12+ trampoline)",
                answerIntent!!.isActivity,
            )
            assertTrue("Answer PendingIntent must be immutable", answerIntent.isImmutable)
            assertTrue(
                "Decline PendingIntent must remain Broadcast-backed",
                declineIntent!!.isBroadcast,
            )
            assertTrue("Decline PendingIntent must be immutable", declineIntent.isImmutable)
            assertTrue(
                "Content PendingIntent must be Activity-backed",
                unlockedWithPreviews.contentIntent.isActivity,
            )
            assertTrue(
                "Content PendingIntent must be immutable",
                unlockedWithPreviews.contentIntent.isImmutable,
            )
        }

        val secondCallNotification =
            PushDelivery.buildIncomingCallNotification(
                context = context,
                account = "acct-call",
                callId = UUID.randomUUID().toString(),
                callerName = "Marco",
                notificationPreviews = true,
                protectedStorageAvailable = true,
                deviceLocked = false,
            )
        val answerIntent2 =
            secondCallNotification.extras.getParcelable(
                Notification.EXTRA_ANSWER_INTENT,
                PendingIntent::class.java,
            )
        val declineIntent2 =
            secondCallNotification.extras.getParcelable(
                Notification.EXTRA_DECLINE_INTENT,
                PendingIntent::class.java,
            )
        assertNotEquals(
            "Distinct callIds must produce distinct Answer PendingIntents",
            answerIntent,
            answerIntent2,
        )
        assertNotEquals(
            "Distinct callIds must produce distinct Decline PendingIntents",
            declineIntent,
            declineIntent2,
        )

        // Stale callId clear must preserve the active incoming-call notification.
        if (PushDelivery.incomingCallAllowed(context)) {
            val activePeer = UUID.randomUUID()
            val nm = context.getSystemService(NotificationManager::class.java)
            PushDelivery.resetActivityVisibilityForTests()
            PushDelivery.setActivityVisible(false)
            try {
                PushDelivery.notifyIncomingCall(
                    context = context,
                    account = "acct-call",
                    callId = callId,
                    callerName = "Sofía Mendoza",
                    notificationPreviews = false,
                    callerPeer = activePeer,
                )
                PushDelivery.clearIncomingCall(context, UUID.randomUUID().toString())
                assertTrue(
                    "Stale callId must not cancel active incoming-call notification",
                    nm.activeNotifications.any { it.tag == "vipi-incoming-call" && it.id == 4 },
                )
                PushDelivery.clearIncomingCall(context, callId, peer = activePeer)
                assertFalse(
                    "Matching callId+peer must cancel active incoming-call notification",
                    nm.activeNotifications.any { it.tag == "vipi-incoming-call" && it.id == 4 },
                )
            } finally {
                PushDelivery.clearIncomingCall(context)
                PushDelivery.resetActivityVisibilityForTests()
            }
        }
        val person =
            unlockedWithPreviews.extras.getParcelable(
                Notification.EXTRA_CALL_PERSON,
                android.app.Person::class.java,
            )
        assertEquals("Sofía Mendoza", person?.name?.toString())

        // Lock-screen / preview-off redaction must hide caller identity.
        val redacted =
            PushDelivery.buildIncomingCallNotification(
                context = context,
                account = "acct-call",
                callId = callId,
                callerName = "Sofía Mendoza",
                notificationPreviews = false,
                protectedStorageAvailable = true,
                deviceLocked = false,
            )
        val redactedPerson =
            redacted.extras.getParcelable(
                Notification.EXTRA_CALL_PERSON,
                android.app.Person::class.java,
            )
        assertEquals(
            context.getString(R.string.notification_incoming_call_title),
            redactedPerson?.name?.toString(),
        )
        val locked =
            PushDelivery.buildIncomingCallNotification(
                context = context,
                account = "acct-call",
                callId = callId,
                callerName = "Sofía Mendoza",
                notificationPreviews = true,
                protectedStorageAvailable = true,
                deviceLocked = true,
            )
        val lockedPerson =
            locked.extras.getParcelable(
                Notification.EXTRA_CALL_PERSON,
                android.app.Person::class.java,
            )
        assertEquals(
            context.getString(R.string.notification_incoming_call_title),
            lockedPerson?.name?.toString(),
        )
    }

    @Test
    fun p0_2_and_p1_4_groupsV2ShadeNotificationsAndStaleNoticeClearingWithRealVault() {
        val accountId = UUID.randomUUID()
        val peerId = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val failNextPending = AtomicBoolean(true)
        val iso = isolatedContext()

        val transport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject =
                    when {
                        method == "GET" && path == "/v1/me" ->
                            JSONObject()
                                .put("id", accountId.toString())
                                .put("username", "android_tester")
                                .put("display_name", "Android Tester")
                                .put("group_protocol_version", 2)
                        method == "POST" && path == "/v1/devices" ->
                            JSONObject()
                                .put("id", body!!.getString("device_id"))
                                .put("active", true)
                        method == "GET" && path == "/v1/keys" ->
                            JSONObject().put("remaining", 100).put("has_last_resort_kem", true)
                        method == "PUT" && path == "/v1/devices/chat-features" ->
                            JSONObject().put("version", 1)
                        method == "GET" && path == "/v1/messages/pending" -> {
                            if (failNextPending.getAndSet(false)) {
                                throw ServiceFailure(503, "temporary_outage")
                            }
                            JSONObject().put("messages", JSONArray())
                        }
                        method == "GET" && path == "/v1/groups" ->
                            JSONObject().put("groups", JSONArray()).put("invitations", JSONArray())
                        else -> JSONObject()
                    }
            }

        val session = ChatSession(iso, transport, "rc2-user-$accountId")
        try {
            runBlocking {
                withContext(Dispatchers.Main.immediate) {
                    session.start()
                    assertNotNull("Transient failure must populate chat.notice", session.notice)
                    session.synchronize()
                    assertTrue(session.lastSyncComplete)
                    assertNull(
                        "Clean synchronize must clear stale Can't connect notice",
                        session.notice,
                    )

                    val groups = requireNotNull(session.groups)
                    val snapshot =
                        GroupSnapshot(
                            id = groupId,
                            title = "Madrid Weekend",
                            epoch = 1,
                            state = "active",
                            members =
                                listOf(
                                    GroupMember(
                                        accountId,
                                        "Android Tester",
                                        "android_tester",
                                        GroupRole.OWNER,
                                        1,
                                        UUID.randomUUID(),
                                    ),
                                    GroupMember(
                                        peerId,
                                        "Carlos",
                                        "carlos_m",
                                        GroupRole.MEMBER,
                                        1,
                                        UUID.randomUUID(),
                                    ),
                                ),
                            invitations = emptyList(),
                            protocolVersion = 2,
                            pushLevel = GroupPushLevel.ALL,
                        )
                    groups.put(snapshot)
                    val msg =
                        GroupMessage(
                            id = UUID.randomUUID(),
                            group = groupId,
                            epoch = 1,
                            membershipRevision = 1,
                            sender = peerId,
                            text = "¡Nos vemos a las 8!",
                            createdAt = System.currentTimeMillis(),
                            delivery = GroupDelivery.RECEIVED,
                        )
                    groups.store.saveMessage(msg)
                    session.changeNotificationPreviews(true)

                    val alerts =
                        PushDelivery.buildNotifications(
                            context = iso,
                            chat = session,
                            protectedStorageAvailable = true,
                        )
                    assertEquals(1, alerts.size)
                    val alert = alerts.single()
                    assertEquals(PushDelivery.groupTag(session.userID, groupId), alert.tag)
                    assertEquals(mapOf(groupId to msg.renderID), alert.groupDeliveries)
                    assertEquals(
                        "Madrid Weekend",
                        alert.notification.extras
                            .getCharSequence(Notification.EXTRA_TITLE)
                            ?.toString(),
                    )
                    assertEquals(
                        "Carlos: ¡Nos vemos a las 8!",
                        alert.notification.extras
                            .getCharSequence(Notification.EXTRA_TEXT)
                            ?.toString(),
                    )
                    assertEquals(Notification.VISIBILITY_PRIVATE, alert.notification.visibility)
                    assertNotNull(alert.notification.publicVersion)

                    session.groupNotificationPosted(alert.groupDeliveries)
                    val secondWake =
                        PushDelivery.buildNotifications(
                            iso,
                            session,
                            protectedStorageAvailable = true,
                        )
                    assertEquals(1, secondWake.size)
                    assertTrue(secondWake.single().groupDeliveries.isEmpty())

                    session.changeNotificationPreviews(false)
                    val hiddenAlerts =
                        PushDelivery.buildNotifications(
                            iso,
                            session,
                            protectedStorageAvailable = true,
                        )
                    assertEquals(1, hiddenAlerts.size)
                    assertEquals(
                        iso.getString(R.string.notification_new_message_body),
                        hiddenAlerts
                            .single()
                            .notification
                            .extras
                            .getCharSequence(Notification.EXTRA_TEXT)
                            ?.toString(),
                    )
                }
            }
        } finally {
            runBlocking { withContext(Dispatchers.Main.immediate) { session.close() } }
        }
    }

    @Test
    fun p2_7_callScreenDisplaysDtlsSasCodeOnPixel6() {
        val peerId = UUID.randomUUID()
        val callState =
            ActiveVoiceCallState(
                callId = UUID.randomUUID().toString(),
                peer = peerId,
                peerName = "Sofía",
                sessionState = CallSessionState.CONNECTED,
                dtlsFingerprintPrefix = "A1:B2:C3:D4",
            )
        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                CallScreen(
                    call = callState,
                    controller = VoiceCallController.ensureInitialized(context),
                )
            }
        }
        compose.onNodeWithTag("call-dtls-sas-code").assertIsDisplayed()
        compose
            .onNodeWithText("${context.getString(R.string.call_encrypted_subtitle)} · A1:B2:C3:D4")
            .assertIsDisplayed()
    }

    @Test
    fun p2_8_inAppMessageBannerRendersAndNavigatesOnTap() {
        val peerId = UUID.randomUUID()
        val bannerOpened = AtomicBoolean(false)
        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                InAppMessageBannerCard(
                    message =
                        ChatSession.IncomingBannerMessage(
                            conversation = ConversationRef.Direct(peerId),
                            messageId = "m-1",
                            title = "Sofía",
                            senderName = null,
                            preview = "¿Cenamos hoy?",
                        ),
                    onOpen = { bannerOpened.set(true) },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithTag("in-app-message-banner").assertIsDisplayed().performClick()
        assertTrue("Tapping in-app banner must invoke onOpen", bannerOpened.get())
    }

    @Test
    fun p2_10_copyOriginalMessageChooserOrdersNewestFirst() {
        val chronological =
            listOf(
                MessageChoice("1", "Oldest message first"),
                MessageChoice("2", "Newest message last"),
            )
        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                MessageOriginalChooser(messages = chronological.asReversed(), dismiss = {})
            }
        }
        val newestNode = compose.onNodeWithText("Newest message last").assertIsDisplayed()
        val oldestNode = compose.onNodeWithText("Oldest message first").assertIsDisplayed()
        assertTrue(
            "Newest message must render above oldest message",
            newestNode.fetchSemanticsNode().boundsInRoot.top <
                oldestNode.fetchSemanticsNode().boundsInRoot.top,
        )
    }

    @Test
    fun p2_11_deepModeBubbleShowsCalmDownloadingInsteadOfRedFailureFlash() {
        val iso = isolatedContext()
        val failingTranslator =
            object : LanguageTranslation {
                override suspend fun prepare(
                    source: String,
                    target: String,
                    cellularAllowed: Boolean,
                ) = Unit

                override suspend fun isReady(source: String, target: String) = false

                override suspend fun translate(
                    text: String,
                    source: String,
                    target: String,
                ): String = throw IllegalStateException("model_not_downloaded")

                override fun close() = Unit
            }
        val translation =
            ConversationTranslation(
                context = iso,
                source = "en",
                target = "es",
                translator = failingTranslator,
                language =
                    object : MessageTranslationLanguage {
                        override suspend fun identify(text: String) = "en"

                        override fun close() = Unit
                    },
                mode = ImmersionMode.FULL_MESSAGES,
            )
        translation.setDownloadingModels(true)
        val speech =
            object : ConversationSpeech {
                override val state = SpeechState.READY
                override val error: String? = null
                override val interruption = 0L
                override var activeMessage by mutableStateOf<String?>(null)
                override var playingWord by mutableStateOf<PlayingWord?>(null)

                override fun toggle(message: String, spans: List<SpeechSpan>) = Unit

                override fun toggleTranslation(message: String, value: FullMessageTranslation) =
                    Unit

                override fun stop() = Unit

                override fun showMutedVolumeControl() = Unit

                override fun failureMessage() = "unavailable"
            }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val audio = runBlocking {
            withContext(Dispatchers.Main.immediate) {
                ConversationAutoplay(translation, speech, scope) {}
            }
        }
        val gestures = FullMessageGestures()
        try {
            compose.setContent {
                VipiTheme(Appearance.LIGHT) {
                    Surface {
                        FullMessageBubble(
                            text = "Good morning everyone",
                            id = "msg-deep-1",
                            translation = translation,
                            gestures = gestures,
                            audio = audio,
                            metadata = {},
                        )
                    }
                }
            }
            compose.onNodeWithTag("translation-downloading-status").assertIsDisplayed()
            assertEquals(
                "Must not flash Translation failed while model download is active",
                0,
                compose
                    .onAllNodesWithText(context.getString(R.string.full_message_failed))
                    .fetchSemanticsNodes()
                    .size,
            )
        } finally {
            scope.cancel()
            translation.close()
        }
    }

    @Test
    fun p2_12_openTabSplitDetailShowsClaimedPaidBadgeAndConfirmPaidForCreditor() {
        val accountId = UUID.randomUUID()
        val peerId = UUID.randomUUID()
        val iso = isolatedContext()
        val transport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject =
                    when {
                        method == "GET" && path == "/v1/me" ->
                            JSONObject()
                                .put("id", accountId.toString())
                                .put("username", "creditor_u")
                                .put("display_name", "Creditor")
                                .put("group_protocol_version", 2)
                        method == "POST" && path == "/v1/devices" ->
                            JSONObject()
                                .put("id", body!!.getString("device_id"))
                                .put("active", true)
                        method == "GET" && path == "/v1/keys" ->
                            JSONObject().put("remaining", 100).put("has_last_resort_kem", true)
                        else -> JSONObject().put("messages", JSONArray())
                    }
            }
        val session = ChatSession(iso, transport, "rc2-split-$accountId")
        try {
            runBlocking { withContext(Dispatchers.Main.immediate) { session.start() } }
            val vault = requireNotNull(session.streakVault)
            vault.transaction {
                co.fallsoft.vipi.chat.MessageRequests.markAcceptedInTransaction(vault, peerId)
            }
            val ref = ConversationRef.Direct(peerId)
            val splitId = UUID.randomUUID().toString()
            val nowMs = System.currentTimeMillis()
            val created =
                TabSplitCollabCodec.createSplitObject(
                    splitId = splitId,
                    title = "Tapas Dinner",
                    currency = "USD",
                    totalMinor = 5_000L,
                    creditorId = accountId.toString(),
                    sharesMinor =
                        mapOf(accountId.toString() to 2_500L, peerId.toString() to 2_500L),
                    groupId = null,
                    nowMs = nowMs,
                )
            val claimed =
                TabSplitCollabCodec.buildMarkSentPatch(
                    existing = created,
                    debtorId = peerId.toString(),
                    railKindWire = PaymentRailKind.VENMO.wire,
                    nowMs = nowMs + 10L,
                )
            VipiCollabStore.applyLocal(vault, ref, created)
            val received = vault.transaction {
                VipiCollabStore.receiveInTransaction(vault, ref, peerId, claimed, nowMs + 10L)
            }
            assertNotNull("Debtor mark-sent patch must merge into creditor vault", received)
            val merged = requireNotNull(VipiCollabStore.get(vault, ref, splitId))
            assertEquals(
                TabSettlementState.CLAIMED_PAID,
                TabSplitCollabCodec.settlementState(merged, peerId.toString()),
            )
            compose.setContent {
                VipiTheme(Appearance.LIGHT) {
                    val scope = rememberCoroutineScope()
                    TabSplitSummaryCard(
                        chat = session,
                        ref = ref,
                        wireObj = merged.copy(op = CollabOp.SNAPSHOT),
                        author = { if (it == peerId) "Sofía" else "You" },
                        scope = scope,
                        initiallyExpanded = true,
                    )
                }
            }
            compose
                .onNodeWithTag("tab-split-claimed-paid-badge-$peerId", useUnmergedTree = true)
                .assertIsDisplayed()
            compose
                .onNodeWithText(
                    context.getString(R.string.tab_split_status_claimed_paid),
                    useUnmergedTree = true,
                )
                .assertIsDisplayed()
            compose
                .onNodeWithText(context.getString(R.string.tab_split_confirm_paid))
                .assertIsDisplayed()
            // Collapsing the card preserves a visible Claimed paid header badge.
            compose.onNodeWithTag("tab-split-summary-card-$splitId").performClick()
            compose
                .onNodeWithTag("tab-split-claimed-paid-header-badge", useUnmergedTree = true)
                .assertIsDisplayed()
        } finally {
            runBlocking { withContext(Dispatchers.Main.immediate) { session.close() } }
        }
    }
}
