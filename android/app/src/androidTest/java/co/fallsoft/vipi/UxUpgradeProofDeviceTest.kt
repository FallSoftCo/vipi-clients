package co.fallsoft.vipi

import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonHeader
import co.fallsoft.vipi.broadcasts.ParticipantHorizonMember
import co.fallsoft.vipi.chat.HorizonBackPillButton
import co.fallsoft.vipi.chat.HorizonCompactThreadControls
import co.fallsoft.vipi.chat.HorizonIdentityPillContent
import co.fallsoft.vipi.chat.WalkieSwipeChatRow
import co.fallsoft.vipi.chat.WalkieSwipeRowActions
import co.fallsoft.vipi.chat.WalkieSwipeRowController
import co.fallsoft.vipi.chat.WalkieSwipeRowUiState
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.ConversationWaterScene
import co.fallsoft.vipi.ui.VipiTheme
import co.fallsoft.vipi.ui.rememberWaterClock
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.walkieflow.ChatThreadKind
import co.fallsoft.vipi.walkieflow.WalkieFlowSessionState
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Physical-device visual proof & touch-isolation test capturing real GPU-rendered screenshots on
 * Google Pixel 6 for:
 * 1. 1:1 Chat Horizon-as-Header ("Maya Chen")
 * 2. Group Chat Horizon-as-Header ("Kyoto Trip" + transient notice cleanly BELOW Horizon)
 * 3. Floor 0 Chat List row settled open on "Call me" (tap-confirm, NOT auto-triggered!)
 * 4. Floor 0 Chat List row pulled past "Call me" into live Walkie PTT (waveform + timer + pulse)
 */
class UxUpgradeProofDeviceTest {
    @get:Rule
    val compose = androidx.compose.ui.test.junit4.v2.createAndroidComposeRule<ComponentActivity>()

    private fun saveScreenshot(name: String): File {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.waitForIdle()
        Thread.sleep(280)
        val bmp: Bitmap =
            requireNotNull(automation.takeScreenshot()) {
                "uiAutomation.takeScreenshot() returned null"
            }
        val outDir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File(outDir, "$name.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    @Test
    fun captureAllFourUxUpgradeProofPanelsAndVerifyTouchIsolation() {
        val mayaId = UUID.fromString("11111111-1111-4111-8111-111111111111")
        val kyotoId = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val kenjiId = UUID.fromString("33333333-3333-4333-8333-333333333333")

        var activePanel by mutableIntStateOf(1)
        var identityTaps by mutableIntStateOf(0)
        var backTaps by mutableIntStateOf(0)
        var callMeTaps by mutableIntStateOf(0)
        val session = WalkieFlowSessionState()
        val mayaRowController = WalkieSwipeRowController(session)

        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge()
            WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                compose.activity.window.isStatusBarContrastEnforced = false
            }
        }

        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                val palette = vipiPalette()
                when (activePanel) {
                    1 ->
                        Box(Modifier.fillMaxSize().background(palette.canvas)) {
                            ConversationWaterScene(
                                deep = false,
                                motionEnabled = false,
                                modifier = Modifier.fillMaxSize(),
                                clock = rememberWaterClock(),
                            )
                            Column(Modifier.fillMaxSize()) {
                                ParticipantChatHorizonHeader(
                                    self =
                                        co.fallsoft.vipi.broadcasts.ParticipantHorizonSelfInfo(
                                            userId = "self-arjun",
                                            displayName = "Arjun",
                                            placeId = "us/nyc/brooklyn/williamsburg",
                                            activeBuildingId = "home",
                                            mirrorIdentity = null,
                                        ),
                                    participants =
                                        listOf(
                                            ParticipantHorizonMember(
                                                userId = mayaId.toString(),
                                                displayName = "Maya Chen",
                                                explicitPlaceId = "jp/kyoto/higashiyama/gion",
                                            )
                                        ),
                                    slots =
                                        co.fallsoft.vipi.broadcasts.ParticipantHorizonHeaderSlots(
                                            backControl = { HorizonBackPillButton { backTaps++ } },
                                            identityControl = {
                                                HorizonIdentityPillContent(
                                                    name = "Maya Chen",
                                                    peerId = mayaId,
                                                    onClick = { identityTaps++ },
                                                    clickLabel = "Open profile",
                                                )
                                            },
                                            trailingControls = {
                                                HorizonCompactThreadControls(
                                                    language =
                                                        co.fallsoft.vipi.chat
                                                            .HorizonLanguageControlsState(
                                                                source = "en",
                                                                target = "ja",
                                                                defaultTarget = "ja",
                                                                usesDefault = true,
                                                                onLanguage = {},
                                                                onUseDefaultLanguage = {},
                                                            ),
                                                    mode = ImmersionMode.NEW_WORD,
                                                    onMode = {},
                                                    autoplay = false,
                                                    audioAvailable = true,
                                                    onAutoplay = {},
                                                )
                                                IconButton(
                                                    onClick = {},
                                                    modifier = Modifier.size(32.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.Call,
                                                        contentDescription = "Call",
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {},
                                                    modifier = Modifier.size(32.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.MoreVert,
                                                        contentDescription = "Options",
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            },
                                        ),
                                )
                                SampleChatTimeline(
                                    bubbles =
                                        listOf(
                                            false to
                                                "Just landed in Kyoto — the light along Kamo River is unreal right now.",
                                            true to
                                                "Send a photo when you reach Gion! Did the rain clear up?",
                                            false to
                                                "Completely clear. Grabbed matcha near Ninenzaka and waiting for sunset.",
                                        )
                                )
                            }
                        }

                    2 ->
                        Box(Modifier.fillMaxSize().background(palette.canvas)) {
                            ConversationWaterScene(
                                deep = false,
                                motionEnabled = false,
                                modifier = Modifier.fillMaxSize(),
                                clock = rememberWaterClock(),
                            )
                            Column(Modifier.fillMaxSize()) {
                                ParticipantChatHorizonHeader(
                                    self =
                                        co.fallsoft.vipi.broadcasts.ParticipantHorizonSelfInfo(
                                            userId = "self-arjun",
                                            displayName = "Arjun",
                                            placeId = "us/nyc/brooklyn/williamsburg",
                                            activeBuildingId = "cafe",
                                            mirrorIdentity = null,
                                        ),
                                    participants =
                                        listOf(
                                            ParticipantHorizonMember(
                                                userId = mayaId.toString(),
                                                displayName = "Maya Chen",
                                                explicitPlaceId = "jp/kyoto/higashiyama/gion",
                                            ),
                                            ParticipantHorizonMember(
                                                userId = kenjiId.toString(),
                                                displayName = "Kenji Sato",
                                                explicitPlaceId =
                                                    "ch/bernese_oberland/lauterbrunnen",
                                            ),
                                        ),
                                    slots =
                                        co.fallsoft.vipi.broadcasts.ParticipantHorizonHeaderSlots(
                                            backControl = { HorizonBackPillButton { backTaps++ } },
                                            identityControl = {
                                                HorizonIdentityPillContent(
                                                    name = "Kyoto Trip",
                                                    peerId = kyotoId,
                                                    subtitle = "3 members · 2 langs",
                                                    onClick = { identityTaps++ },
                                                    clickLabel = "Group info",
                                                )
                                            },
                                            trailingControls = {
                                                HorizonCompactThreadControls(
                                                    language =
                                                        co.fallsoft.vipi.chat
                                                            .HorizonLanguageControlsState(
                                                                source = "en",
                                                                target = "ja",
                                                                defaultTarget = "ja",
                                                                usesDefault = true,
                                                                onLanguage = {},
                                                                onUseDefaultLanguage = {},
                                                            ),
                                                    mode = ImmersionMode.FULL_MESSAGES,
                                                    onMode = {},
                                                    autoplay = true,
                                                    audioAvailable = true,
                                                    onAutoplay = {},
                                                )
                                                IconButton(
                                                    onClick = {},
                                                    modifier = Modifier.size(32.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Outlined.MoreVert,
                                                        contentDescription = "Options",
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            },
                                        ),
                                )
                                // Transient notice tucked cleanly BELOW the Horizon-as-Header stage
                                Surface(
                                    color = palette.surface.copy(alpha = 0.94f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Row(
                                        modifier =
                                            Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            Icons.Outlined.Sync,
                                            contentDescription = null,
                                            tint = palette.action,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            "Reconnecting · Messages will send when back online",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = palette.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                SampleChatTimeline(
                                    bubbles =
                                        listOf(
                                            false to
                                                "Maya: Dinner reservation confirmed for 7:30pm near Pontocho Alley!",
                                            false to
                                                "Kenji: Perfect, I'll grab train passes for Arashiyama tomorrow morning.",
                                            true to "Love this plan. Counting down the days!",
                                        )
                                )
                            }
                        }

                    3,
                    4 ->
                        Column(
                            Modifier.fillMaxSize().background(palette.canvas).padding(top = 52.dp)
                        ) {
                            Text(
                                "Chats",
                                style =
                                    MaterialTheme.typography.headlineSmall.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                color = palette.ink,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            )
                            Text(
                                if (activePanel == 3)
                                    "Slide right on Maya Chen → \"Call me\" settles open (tap to confirm)"
                                else
                                    "Pull past \"Call me\" → live Walkie PTT (waveform + timer + pulse)",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.secondary,
                                modifier =
                                    Modifier.padding(start = 18.dp, end = 18.dp, bottom = 10.dp),
                            )
                            HorizontalDivider(color = palette.outline.copy(alpha = 0.25f))
                            val mayaState =
                                WalkieSwipeRowUiState(
                                    threadId = "peer-maya",
                                    displayName = "Maya Chen",
                                    threadKind = ChatThreadKind.DIRECT,
                                    isTrusted = true,
                                    isGuest = false,
                                    supportsCallMe = true,
                                    liveAudioLevel = 0.78f,
                                )
                            WalkieSwipeChatRow(
                                state = mayaState,
                                actions = WalkieSwipeRowActions(onCallMeTap = { callMeTaps++ }),
                                controller = mayaRowController,
                                openRowId = "peer-maya",
                            ) {
                                SampleInboxRow(
                                    initials = "MC",
                                    name = "Maya Chen",
                                    preview = "Completely clear. Grabbed matcha near Ninenzaka!",
                                    time = "2m",
                                    accent = Color(0xFF4F7CAC),
                                )
                            }
                            HorizontalDivider(color = palette.outline.copy(alpha = 0.18f))
                            SampleInboxRow(
                                initials = "KT",
                                name = "Kyoto Trip",
                                preview = "Kenji: I'll grab train passes for tomorrow morning.",
                                time = "14m",
                                accent = Color(0xFFC97B4B),
                            )
                            HorizontalDivider(color = palette.outline.copy(alpha = 0.18f))
                            SampleInboxRow(
                                initials = "KS",
                                name = "Kenji Sato",
                                preview = "See you at Shibuya station at 6?",
                                time = "1h",
                                accent = Color(0xFF5D8A73),
                            )
                        }
                }
            }
        }

        // Panel 1: 1:1 Chat Horizon-as-Header + Touch Isolation Assertion
        compose.onNodeWithTag("chat-participant-horizon-banner").assertIsDisplayed()
        compose.onNodeWithTag("conversation-identity-pill").performClick()
        assertEquals("Identity pill MUST consume touch & NOT open Broadcasts", 1, identityTaps)
        assertTrue(
            compose
                .onAllNodesWithTag("chat-participant-scoped-broadcasts-modal")
                .fetchSemanticsNodes()
                .isEmpty()
        )
        saveScreenshot("ux_proof_pixel6_panel1_dm")

        // Panel 2: Group Chat Horizon-as-Header with notice tucked BELOW Horizon
        compose.runOnUiThread { activePanel = 2 }
        compose.onNodeWithTag("chat-participant-horizon-banner").assertIsDisplayed()
        saveScreenshot("ux_proof_pixel6_panel2_group")

        // Panel 3: Floor 0 Chat List settled open on "Call me" (tap-confirm, NOT auto-triggered!)
        val mayaCfg =
            WalkieSwipeRowUiState(
                    threadId = "peer-maya",
                    displayName = "Maya Chen",
                    supportsCallMe = true,
                )
                .toSwipeConfig(isRtl = false, reduceMotion = false)
        compose.runOnUiThread {
            activePanel = 3
            mayaRowController.onDragBegan(
                mayaCfg,
                startXInRowDp = 80,
                rowWidthDp = 412,
                nowMs = 1_000L,
            )
            mayaRowController.onDragDelta(mayaCfg, rawDxDp = 82, rawDyDp = 0, nowMs = 1_080L)
            mayaRowController.onDragEnded(mayaCfg, nowMs = 1_150L)
        }
        compose.onNodeWithTag("inbox-swipe-call-me-peer-maya").assertIsDisplayed()
        assertEquals("Settling CALL_ME_ARMED MUST NOT auto-trigger Call me", 0, callMeTaps)
        saveScreenshot("ux_proof_pixel6_panel3_callme")

        // Verify explicit tap triggers Call me callback
        compose.onNodeWithTag("inbox-swipe-call-me-peer-maya").performClick()
        assertEquals(1, callMeTaps)

        // Panel 4: Floor 0 Chat List pulled past "Call me" into live Walkie PTT!
        compose.runOnUiThread {
            activePanel = 4
            mayaRowController.onDragBegan(
                mayaCfg,
                startXInRowDp = 80,
                rowWidthDp = 412,
                nowMs = 2_000L,
            )
            mayaRowController.onDragDelta(mayaCfg, rawDxDp = 136, rawDyDp = 0, nowMs = 2_050L)
            mayaRowController.onTimerTick(mayaCfg, nowMs = 3_450L)
        }
        saveScreenshot("ux_proof_pixel6_panel4_walkie")
    }
}

@Composable
private fun SampleChatTimeline(bubbles: List<Pair<Boolean, String>>) {
    val palette = vipiPalette()
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        bubbles.forEach { (outgoing, text) ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (outgoing) palette.outgoing else palette.surface,
                    shadowElevation = 1.dp,
                ) {
                    Text(
                        text = text,
                        color = if (outgoing) palette.outgoingInk else palette.ink,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SampleInboxRow(
    initials: String,
    name: String,
    preview: String,
    time: String,
    accent: Color,
) {
    val palette = vipiPalette()
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(palette.surface)
                .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape).background(accent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                initials,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    name,
                    color = palette.ink,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    maxLines = 1,
                )
                Text(time, color = palette.secondary, fontSize = 12.sp)
            }
            Text(
                preview,
                color = palette.secondary,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
