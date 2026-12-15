package co.fallsoft.vipi

import android.content.ContextWrapper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.chat.ActiveVoiceCallState
import co.fallsoft.vipi.chat.CallScreen
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatInlinePlansPane
import co.fallsoft.vipi.chat.ChatMediaDrawerBody
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabPlanSheetState
import co.fallsoft.vipi.chat.CollabPlansCodec
import co.fallsoft.vipi.chat.InstantClipItem
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PaymentRequestDmCard
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.media.PcmFrameSnapshot
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.io.File
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Real Compose UI + real SQLCipher `MessageVault` tests on Pixel 6 for:
 * 1. `PaymentRequestDmCard` identity lock (unverified change, spoofed UUID, non-UUID fail-closed,
 *    and trusted creditor enabled).
 * 2. `CallScreen` across ringing/connecting/connected/health-pills/instant-clips with real clicks.
 * 3. `ChatMediaDrawerBody` + `ChatInlinePlansPane` backed by real SQLCipher `MessageVault`.
 * 4. Real Android ICU verification of `ChatFeatures` reaction emoji parsing (`"🎉"`).
 */
class Phase6RealUiDeviceTest {
    @get:Rule val compose = createComposeRule()

    private class SyntheticTransport(private val owner: UUID, private val peer: UUID) :
        ChatTransport {
        override suspend fun request(
            method: String,
            path: String,
            body: JSONObject?,
            device: DeviceCredential?,
            query: Map<String, String>,
        ): JSONObject =
            when {
                path == "/v1/me" -> ChatProfile(owner, "phase6_owner", "Owner").json()
                path == "/v1/devices" ->
                    JSONObject()
                        .put("id", requireNotNull(body).getString("device_id"))
                        .put("active", true)
                path == "/v1/keys" -> JSONObject().put("revision", 1).put("remaining", 20)
                path == "/v1/people/creditor_peer" ->
                    ChatProfile(peer, "creditor_peer", "Creditor Peer").json()
                path == "/v1/messages/pending" ->
                    JSONObject().put("messages", JSONArray()).put("next_cursor", JSONObject.NULL)
                else -> JSONObject()
            }
    }

    private class RecordingEngine : VoiceCallMediaEngine {
        var muted = false
        var closed = false
        override var isRedEnabled = false
            private set

        override val isClipsChannelOpen = true
        override val isMicEnabled: Boolean
            get() = !muted

        override val isRemotePlayoutMuted: Boolean = false

        override fun startOutgoingCall(
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) = Unit

        override fun prepareIncomingOffer(
            remoteOfferSdp: String,
            iceServers: List<IceServerConfig>,
            listener: VoiceCallEngineListener,
        ) = Unit

        override fun answerIncomingCall() = Unit

        override fun applyRemoteAnswer(remoteAnswerSdp: String) = Unit

        override fun applyRemoteIceRestartOffer(remoteOfferSdp: String, polite: Boolean) = Unit

        override fun addRemoteIceCandidate(candidate: co.fallsoft.vipi.media.IceCandidatePayload) =
            Unit

        override fun setMicrophoneMuted(muted: Boolean) {
            this.muted = muted
        }

        override fun setRemotePlayoutMuted(muted: Boolean) = Unit

        override fun setRedEnabled(enabled: Boolean) {
            isRedEnabled = enabled
        }

        override fun restartIce() = Unit

        override fun sendHealthPacket(packet: co.fallsoft.vipi.media.CallHealthPacket): Boolean =
            true

        override fun sendInstantClip(
            clipId: String,
            bytes: ByteArray,
            durationMs: Int,
            mime: String,
        ): Boolean = true

        override fun pollHealthStats(
            onStats: (co.fallsoft.vipi.media.VoiceCallStatsSnapshot) -> Unit
        ) = Unit

        override fun close() {
            closed = true
        }
    }

    private class RecordingAudio : CallAudioController {
        var speakerToggles = 0
        var phoneMicSwitches = 0
        override var routeState = CallAudioRouteState()
        override val pcmSnapshot = PcmFrameSnapshot()

        override fun activateForCall(
            onRouteChanged: (CallAudioRouteState) -> Unit,
            onAudioFocusLost: (transient: Boolean) -> Unit,
            onAudioFocusGained: () -> Unit,
        ) = Unit

        override fun startNetworkMonitor(onNetworkTransition: () -> Unit) = Unit

        override fun setSpeakerEnabled(enabled: Boolean) {
            speakerToggles++
            routeState =
                routeState.copy(
                    speakerEnabled = enabled,
                    activeRoute = if (enabled) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE,
                )
        }

        override fun switchToPhoneMic() {
            phoneMicSwitches++
        }

        override fun selectRoute(route: CallAudioRoute) {
            routeState = routeState.copy(activeRoute = route)
        }

        override fun playEarcon(kind: CallEarconKind, haptic: Boolean) = Unit

        override fun onPreEncoderPcm(
            bytes: ByteArray,
            sampleRateHz: Int,
            channels: Int,
            muted: Boolean,
        ) = Unit

        override fun release() = Unit
    }

    @Test
    fun paymentRequestDmCardEnforcesIdentityLockSpoofedAndNonUuidCreditorFailClosed() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "pay-card-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(base) {
                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            }
        val owner = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val spoofed = UUID.randomUUID()
        val rail = PaymentRail(PaymentRailKind.VENMO, "maya", "USD")
        var currentRequest by
            mutableStateOf(
                PaymentRequestPayload(
                    splitId = UUID.randomUUID().toString(),
                    creditorId = peer.toString(),
                    amountMinor = 2_500L,
                    currency = "USD",
                    title = "Sushi Dinner",
                    memo = "Thanks",
                    creditorRails = listOf(rail),
                )
            )
        var verifyClicks = 0
        lateinit var chat: ChatSession
        var created = false

        try {
            runBlocking {
                withContext(Dispatchers.Main) {
                    chat =
                        ChatSession(
                            isolated,
                            SyntheticTransport(owner, peer),
                            "pay-ui-${UUID.randomUUID()}",
                        )
                    created = true
                    chat.start()
                    chat.find("creditor_peer")
                }
            }

            compose.setContent {
                VipiTheme(Appearance.LIGHT) {
                    val scope = rememberCoroutineScope()
                    Column(Modifier.fillMaxSize()) {
                        PaymentRequestDmCard(
                            chat = chat,
                            peer = peer,
                            request = currentRequest,
                            outgoing = false,
                            onOpenSecurityNumber = { verifyClicks++ },
                            scope = scope,
                        )
                    }
                }
            }

            // 1. Trusted matching creditor -> pay button enabled, no lock banner.
            compose.onNodeWithTag("payment-pay-button").assertIsDisplayed()
            compose.onNodeWithTag("payment-identity-lock-banner").assertDoesNotExist()

            // 2. Spoofed creditor UUID (valid UUID != peer) -> locked!
            compose.runOnUiThread {
                currentRequest =
                    currentRequest.copy(splitId = "split-spoofed", creditorId = spoofed.toString())
            }
            compose.waitForIdle()
            compose.onNodeWithTag("payment-identity-lock-banner").assertIsDisplayed()
            compose.onNodeWithTag("payment-pay-button").assertDoesNotExist()

            // 3. Non-UUID creditor_id ("not-a-uuid") -> MUST fail CLOSED!
            compose.runOnUiThread {
                currentRequest =
                    currentRequest.copy(splitId = "split-non-uuid", creditorId = "not-a-uuid")
            }
            compose.waitForIdle()
            compose.onNodeWithTag("payment-identity-lock-banner").assertIsDisplayed()
            compose.onNodeWithTag("payment-pay-button").assertDoesNotExist()

            // 4. Matching creditor + unverified identity change in real SQLCipher vault -> locked!
            val vault = requireNotNull(chat.streakVault)
            vault.transaction {
                PeerPaymentProfileStore.markIdentityChangeInTransaction(vault, peer)
            }
            compose.runOnUiThread {
                currentRequest =
                    currentRequest.copy(splitId = "split-id-changed", creditorId = peer.toString())
                chat.bumpRevision()
            }
            compose.waitForIdle()
            compose.onNodeWithTag("payment-identity-lock-banner").assertIsDisplayed()
            compose.onNodeWithTag("payment-pay-button").assertDoesNotExist()
            compose.onNodeWithText("Verify security number").performClick()
            compose.waitForIdle()
            assertEquals(1, verifyClicks)
        } finally {
            if (created) runBlocking { withContext(Dispatchers.Main) { chat.close() } }
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$owner")
            }
        }
    }

    @Test
    fun callScreenRendersAllStatesHealthPillsAndInstantClipsWithRealClicks() {
        val peer = UUID.randomUUID()
        val engine = RecordingEngine()
        val audio = RecordingAudio()
        val controller =
            VoiceCallController(
                engineFactory = { engine },
                audioFactory = { audio },
                autoStartTimers = false,
            )
        var callState by
            mutableStateOf(
                ActiveVoiceCallState(
                    callId = "call-ui-1",
                    peer = peer,
                    peerName = "Mateo",
                    sessionState = CallSessionState.INCOMING_RINGING,
                    isPreRingWarm = true,
                )
            )

        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                CallScreen(call = callState, controller = controller)
            }
        }

        // 1. Ringing incoming with pre-ring warm label + Answer/Decline buttons.
        compose.onNodeWithTag("voice-call-screen").assertIsDisplayed()
        compose.onNodeWithTag("call-peer-name").assertIsDisplayed()
        compose.onNodeWithTag("call-prering-warm-label").assertIsDisplayed()
        compose.onNodeWithTag("call-answer-button").assertIsDisplayed()
        compose.onNodeWithTag("call-decline-button").assertIsDisplayed().performClick()

        // 2. Connecting state.
        compose.runOnUiThread {
            callState =
                callState.copy(sessionState = CallSessionState.CONNECTING, isPreRingWarm = false)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("call-status-line").assertIsDisplayed()
        compose.onNodeWithTag("call-mute-button").assertIsDisplayed()

        // 3. Connected state with MIC_ROUTE_FAULT pill -> real clicks on
        // mute/speaker/use-phone-mic.
        compose.runOnUiThread {
            callState =
                callState.copy(
                    sessionState = CallSessionState.CONNECTED,
                    connectedAtMs = System.currentTimeMillis() - 5_000L,
                    healthState = CallHealthState.MIC_ROUTE_FAULT,
                )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("call-health-pill-mic_route_fault").assertIsDisplayed()
        compose.onNodeWithTag("call-use-phone-mic").assertIsDisplayed().performClick()
        compose.onNodeWithTag("call-mute-button").performClick()
        compose.onNodeWithTag("call-speaker-button").performClick()

        // 4. Connected state with OFFER_INSTANT_CLIPS health pill -> button displayed & clickable.
        compose.runOnUiThread {
            callState = callState.copy(healthState = CallHealthState.OFFER_INSTANT_CLIPS)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("call-health-pill-offer_instant_clips").assertIsDisplayed()
        compose.onNodeWithTag("call-switch-instant-clips").assertIsDisplayed().performClick()

        // 5. Instant Clips mode with learner 0.75x speed toggle & resume live call banner.
        compose.runOnUiThread {
            callState =
                callState.copy(
                    sessionState = CallSessionState.INSTANT_CLIPS,
                    healthState = CallHealthState.CALM,
                    signalRecoveredInClipsMode = true,
                    instantClips =
                        listOf(
                            InstantClipItem(
                                id = "clip-1",
                                outgoing = false,
                                durationMs = 2_400,
                                bytes = byteArrayOf(1, 2, 3),
                                mime = "audio/mp4",
                                createdAtMs = System.currentTimeMillis(),
                            )
                        ),
                )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("call-clip-speed").assertIsDisplayed().performClick()
        compose.onNodeWithTag("call-resume-live").assertIsDisplayed().performClick()
        compose.onNodeWithTag("call-instant-clip-hold").assertIsDisplayed()
    }

    @Test
    fun mediaDrawerAndPlansPaneBackedByRealSqlCipherVaultSupportFilteringAndJump() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "drawer-plans-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(base) {
                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            }
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val spotifyMsgId = UUID.randomUUID()
        val youtubeMsgId = UUID.randomUUID()
        val articleMsgId = UUID.randomUUID()
        val photoMsgId = UUID.randomUUID()
        val jumpedIds = mutableListOf<UUID>()
        var showPlansPane by mutableStateOf(false)
        lateinit var planSheetState: CollabPlanSheetState

        try {
            MessageVault(isolated, account).use { vault ->
                val ref = ConversationRef.Direct(peer)
                val now = System.currentTimeMillis()
                val sha = "b".repeat(64)
                val photo =
                    AttachmentManifest(
                        id = UUID.randomUUID(),
                        kind = AttachmentKind.PHOTO,
                        key = ByteArray(32) { 7 },
                        original = MediaPart(UUID.randomUUID(), "original", 4096, 4124, sha),
                        thumbnail = null,
                        filename = "cafe.jpg",
                        contentType = "image/jpeg",
                        width = 640,
                        height = 480,
                    )
                val tripId = UUID.randomUUID().toString()
                val checklistId = UUID.randomUUID().toString()
                val splitId = UUID.randomUUID().toString()
                val trip =
                    CollabPlansCodec.createTrip(
                        tripId = tripId,
                        title = "Kyoto Spring Trip",
                        destination = "Kyoto",
                        startDate = "2027-04-10",
                        endDate = "2027-04-15",
                        actorId = account.toString(),
                        nowMs = now + 30L,
                    )
                val checklist =
                    CollabPlansCodec.createChecklist(
                        checklistId = checklistId,
                        title = "Packing List",
                        claimable = true,
                        initialItems = listOf("item-1" to "Passport"),
                        actorId = account.toString(),
                        nowMs = now + 20L,
                    )
                val split =
                    TabSplitCollabCodec.createSplitObject(
                        splitId = splitId,
                        title = "Ramen Dinner",
                        currency = "USD",
                        totalMinor = 4_800L,
                        creditorId = account.toString(),
                        sharesMinor = mapOf(peer.toString() to 2_400L),
                        groupId = null,
                        nowMs = now + 10L,
                    )

                vault.transaction {
                    MessageRequests.markAcceptedInTransaction(vault, peer)
                    ChatMediaDrawerStore.indexDirectMessageInTransaction(
                        vault = vault,
                        peer = peer,
                        messageId = spotifyMsgId,
                        timestampMs = now - 4_000L,
                        outgoing = false,
                        senderId = peer,
                        text = "Song https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
                    )
                    ChatMediaDrawerStore.indexDirectMessageInTransaction(
                        vault = vault,
                        peer = peer,
                        messageId = youtubeMsgId,
                        timestampMs = now - 3_000L,
                        outgoing = true,
                        senderId = account,
                        text = "Clip https://www.youtube.com/watch?v=dQw4w9WgXcQ",
                    )
                    ChatMediaDrawerStore.indexDirectMessageInTransaction(
                        vault = vault,
                        peer = peer,
                        messageId = articleMsgId,
                        timestampMs = now - 2_000L,
                        outgoing = false,
                        senderId = peer,
                        text = "Guide https://developer.android.com/kotlin",
                    )
                    ChatMediaDrawerStore.indexDirectMessageInTransaction(
                        vault = vault,
                        peer = peer,
                        messageId = photoMsgId,
                        timestampMs = now - 1_000L,
                        outgoing = false,
                        senderId = peer,
                        text = "Cafe view",
                        attachments = listOf(photo),
                    )
                    VipiCollabStore.applyLocalInTransaction(vault, ref, trip)
                    VipiCollabStore.applyLocalInTransaction(vault, ref, checklist)
                    VipiCollabStore.applyLocalInTransaction(vault, ref, split)
                }

                compose.setContent {
                    VipiTheme(Appearance.LIGHT) {
                        planSheetState = remember { CollabPlanSheetState() }
                        if (!showPlansPane) {
                            ChatMediaDrawerBody(
                                vault = vault,
                                ref = ref,
                                isGroup = false,
                                revision = 1,
                                blockedSenders = emptySet(),
                                photoRepository = null,
                                translation = null,
                                author = { if (it == peer) "Maya" else "You" },
                                openPhoto = null,
                                includePlansChip = true,
                                onJumpToMessage = { jumpedIds += it },
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            ChatInlinePlansPane(
                                vault = vault,
                                ref = ref,
                                revision = 1,
                                canCreate = true,
                                plans = planSheetState,
                                onOpenTabSplit = {},
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }

                // Wait for async IO drawer load from real SQLCipher vault.
                compose.waitUntil(3_000) {
                    runCatching {
                            compose.onNodeWithTag("drawer-chip-music").assertIsDisplayed()
                            true
                        }
                        .getOrDefault(false)
                }
                compose.onNodeWithTag("drawer-chip-all").assertIsDisplayed()
                compose.onNodeWithTag("drawer-chip-plans").assertIsDisplayed()

                // Filter to Music chip and tap jump-to-message on Spotify card!
                compose.onNodeWithTag("drawer-chip-music").performClick()
                compose.waitUntil(3_000) {
                    runCatching {
                            compose.onNodeWithTag("drawer-jump-$spotifyMsgId-0").assertIsDisplayed()
                            true
                        }
                        .getOrDefault(false)
                }
                compose.onNodeWithTag("drawer-jump-$spotifyMsgId-0").performClick()
                compose.waitForIdle()
                assertEquals(listOf(spotifyMsgId), jumpedIds)

                // Switch to Plans chip inside Media Drawer -> all 3 plans rendered (scroll
                // LazyColumn
                // so assertions work in both portrait and compact landscape).
                compose.onNodeWithTag("drawer-chip-plans").performClick()
                compose.waitUntil(3_000) {
                    runCatching {
                            compose.onNodeWithTag("drawer-plans-list").assertIsDisplayed()
                            true
                        }
                        .getOrDefault(false)
                }
                compose
                    .onNodeWithTag("drawer-plans-list")
                    .performScrollToNode(hasTestTag("drawer-plan-card-trip-$tripId"))
                compose.onNodeWithTag("drawer-plan-card-trip-$tripId").assertIsDisplayed()
                compose
                    .onNodeWithTag("drawer-plans-list")
                    .performScrollToNode(hasTestTag("drawer-plan-card-checklist-$checklistId"))
                compose.onNodeWithTag("drawer-plan-card-checklist-$checklistId").assertIsDisplayed()
                compose
                    .onNodeWithTag("drawer-plans-list")
                    .performScrollToNode(hasTestTag("drawer-plan-card-tab_split-$splitId"))
                compose.onNodeWithTag("drawer-plan-card-tab_split-$splitId").assertIsDisplayed()

                // Switch to inline Plans pane -> verify quick-create row + clicking plan opens it.
                compose.runOnUiThread { showPlansPane = true }
                compose.waitUntil(3_000) {
                    runCatching {
                            compose.onNodeWithTag("plans-quick-create-row").assertIsDisplayed()
                            compose.onNodeWithTag("drawer-plans-list").assertIsDisplayed()
                            true
                        }
                        .getOrDefault(false)
                }
                compose
                    .onNodeWithTag("drawer-plans-list")
                    .performScrollToNode(hasTestTag("drawer-plan-card-trip-$tripId"))
                compose.onNodeWithTag("drawer-plan-card-trip-$tripId").performClick()
                compose.waitForIdle()
                assertEquals(tripId, planSheetState.openTripId)
            }
        } finally {
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }

    @Test
    fun androidIcuParsesGoldenChatFeaturesReactionEmoji() {
        val targetMsg = UUID.fromString("11111111-1111-4111-8111-111111111111")
        val targetSender = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val payload =
            JSONObject()
                .put(
                    "chat_features",
                    JSONObject()
                        .put("version", 1)
                        .put(
                            "reaction",
                            JSONObject()
                                .put("message_id", targetMsg.toString())
                                .put("target_sender_id", targetSender.toString())
                                .put("emoji", "🎉")
                                .put("sequence", 1),
                        ),
                )
        val parsed = ChatFeatures.parse(payload, text = ChatFeatures.EVENT_BODY)
        val reaction = parsed.reaction
        assertNotNull("Android ICU must accept 🎉 reaction emoji", reaction)
        assertEquals(targetMsg, reaction!!.message)
        assertEquals(targetSender, reaction.sender)
        assertEquals("🎉", reaction.emoji)
        assertEquals(1, reaction.sequence)
        assertTrue(ChatFeatures.validEmoji("🎉"))
    }
}
