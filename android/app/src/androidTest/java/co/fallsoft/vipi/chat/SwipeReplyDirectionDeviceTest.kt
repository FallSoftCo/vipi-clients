package co.fallsoft.vipi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.chat.ActionFooter
import co.fallsoft.vipi.chat.BubbleFooterColumn
import co.fallsoft.vipi.chat.ConversationMessageRow
import co.fallsoft.vipi.chat.QuoteStrip
import co.fallsoft.vipi.chat.messageSwipes
import co.fallsoft.vipi.immersion.ChatGesturesFloatingBanner
import co.fallsoft.vipi.immersion.ChatGesturesGuideDialog
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.immersion.registerBubblePlayback
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SwipeReplyDirectionDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun swipeDirectionMatchesMessageSide() {
        var incomingReplies by mutableIntStateOf(0)
        var outgoingReplies by mutableIntStateOf(0)
        var reactionOpens by mutableIntStateOf(0)

        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                val gestures = remember { FullMessageGestures() }
                Column(
                    Modifier.fillMaxSize()
                        .fullMessageGestures(gestures)
                        .padding(horizontal = 40.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    ConversationMessageRow(
                        outgoing = false,
                        bubbleModifier =
                            Modifier.messageSwipes(
                                    gestures,
                                    "incoming",
                                    outgoing = false,
                                    reply = { incomingReplies++ },
                                    actions = { reactionOpens++ },
                                )
                                .testTag("incoming-bubble"),
                    ) {
                        Text("Hello from Maya", Modifier.padding(14.dp))
                    }
                    ConversationMessageRow(
                        outgoing = true,
                        bubbleModifier =
                            Modifier.messageSwipes(
                                    gestures,
                                    "outgoing",
                                    outgoing = true,
                                    reply = { outgoingReplies++ },
                                    actions = { reactionOpens++ },
                                )
                                .testTag("outgoing-bubble"),
                    ) {
                        Text("Reply from me", Modifier.padding(14.dp))
                    }
                }
            }
        }

        // Swiping left on an incoming bubble (freed for artifact pager) must not reply or react.
        compose.onNodeWithTag("incoming-bubble").performTouchInput { swipeLeft() }
        compose.runOnIdle {
            assertEquals(0, incomingReplies)
            assertEquals(0, reactionOpens)
        }

        // Swiping right on an incoming bubble replies.
        compose.onNodeWithTag("incoming-bubble").performTouchInput {
            swipe(start = Offset(40f, centerY), end = Offset(centerX + 200f, centerY))
        }
        compose.runOnIdle { assertEquals(1, incomingReplies) }

        // Swiping left on an outgoing bubble (freed for artifact pager) must not reply.
        compose.onNodeWithTag("outgoing-bubble").performTouchInput { swipeLeft() }
        compose.runOnIdle {
            assertEquals(0, outgoingReplies)
            assertEquals(0, reactionOpens)
        }

        // Swiping right on an outgoing bubble replies (unidirectional swipe-right).
        compose.onNodeWithTag("outgoing-bubble").performTouchInput {
            swipe(start = Offset(40f, centerY), end = Offset(centerX + 200f, centerY))
        }
        compose.runOnIdle { assertEquals(1, outgoingReplies) }
    }

    @Test
    fun replyTapPriorityPlaysTtsEverywhereExceptQuoteStrip() {
        var plays by mutableIntStateOf(0)
        var quoteJumps by mutableIntStateOf(0)
        var actionOpens by mutableIntStateOf(0)
        val msgID = UUID.randomUUID().toString()
        val me = UUID.randomUUID()

        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                val gestures = remember { FullMessageGestures() }
                DisposableEffect(gestures, msgID) { onDispose { gestures.remove(msgID) } }
                Column(Modifier.fillMaxSize().fullMessageGestures(gestures).padding(24.dp)) {
                    ConversationMessageRow(
                        outgoing = true,
                        bubbleModifier =
                            Modifier.registerBubblePlayback(gestures, msgID)
                                .testTag("reply-bubble"),
                    ) {
                        BubbleFooterColumn(
                            body = {
                                Box(Modifier.testTag("quote-box")) {
                                    QuoteStrip(
                                        author = "Maya",
                                        snippet =
                                            "This is a much wider quoted message than the short reply below",
                                        onBounds = {
                                            gestures.registerQuote(msgID, it) { quoteJumps++ }
                                        },
                                        jump = { quoteJumps++ },
                                    )
                                }
                                Row(
                                    Modifier.width(260.dp)
                                        .padding(horizontal = 15.dp, vertical = 10.dp)
                                ) {
                                    Box(
                                        Modifier.onGloballyPositioned {
                                            gestures.register(msgID, it.boundsInWindow()) {
                                                plays++
                                            }
                                        }
                                    ) {
                                        Text("Sí")
                                    }
                                    Box(Modifier.weight(1f).testTag("bubble-empty-right")) {
                                        Text(" ")
                                    }
                                }
                            },
                            footer = {
                                Box(
                                    Modifier.padding(horizontal = 15.dp, vertical = 6.dp)
                                        .testTag("reply-meta")
                                ) {
                                    ActionFooter(
                                        id = msgID,
                                        outgoing = true,
                                        open = false,
                                        openChange = { if (it) actionOpens++ },
                                        actions = gestures.actions,
                                        reactions = emptyMap(),
                                        me = me,
                                        author = { "You" },
                                        reply = {},
                                        react = {},
                                    ) {
                                        Text("8:02 PM ✓✓")
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }

        // Direct tap on quoted message jumps to quote and does not trigger TTS.
        compose.onNodeWithTag("quote-box").performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 2_000) { quoteJumps == 1 }
        compose.runOnIdle {
            assertEquals(1, quoteJumps)
            assertEquals(0, plays)
        }

        // Tap on the wide empty bubble space to the right of short reply text triggers TTS (after
        // double-tap window).
        compose.onNodeWithTag("bubble-empty-right").performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 2_000) { plays == 1 }
        compose.runOnIdle {
            assertEquals(1, quoteJumps)
            assertEquals(1, plays)
        }

        // Tap on timestamp/metadata triggers TTS and never opens a menu.
        compose.onNodeWithTag("reply-meta").performTouchInput { click() }
        compose.waitUntil(timeoutMillis = 2_000) { plays == 2 }
        compose.runOnIdle {
            assertEquals(2, plays)
            assertEquals(0, actionOpens)
        }
    }

    @Test
    fun quoteMatchesBubbleWidthAndInChatGestureOnboardingShowsAllFiveInteractions() {
        var dismissed by androidx.compose.runtime.mutableStateOf(false)
        var showGuide by androidx.compose.runtime.mutableStateOf(false)
        var quoteWidth = 0f
        var bubbleWidth = 0f

        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                Box(Modifier.fillMaxSize().padding(16.dp)) {
                    ConversationMessageRow(
                        outgoing = false,
                        bubbleModifier =
                            Modifier.onGloballyPositioned { bubbleWidth = it.size.width.toFloat() },
                    ) {
                        BubbleFooterColumn(
                            quote = {
                                QuoteStrip(
                                    author = "Maya",
                                    snippet = "Short quote",
                                    onBounds = { quoteWidth = it.width },
                                    jump = {},
                                )
                            },
                            body = {
                                Text(
                                    "This reply message is intentionally much wider than the short quote above",
                                    Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                )
                            },
                            footer = {
                                Text("8:02 PM", Modifier.padding(end = 10.dp, bottom = 6.dp))
                            },
                        )
                    }
                    ChatGesturesFloatingBanner(
                        dismissed = dismissed,
                        composing = false,
                        deferred = false,
                        onOpenGuide = { showGuide = true },
                        onDismiss = { dismissed = true },
                        modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter),
                    )
                    if (showGuide)
                        ChatGesturesGuideDialog {
                            dismissed = true
                            showGuide = false
                        }
                }
            }
        }

        compose.runOnIdle {
            org.junit.Assert.assertTrue(
                "Short quote card ($quoteWidth) should expand near bubble width ($bubbleWidth)",
                quoteWidth > bubbleWidth * 0.85f,
            )
        }
        compose.onNodeWithTag("chat-gestures-banner").assertIsDisplayed().performClick()
        compose.onNodeWithText("Tap a message").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Press & hold").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Double-tap").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Swipe right").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Hold top-outer corner").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Got it").performClick()
        compose.onNodeWithTag("chat-gestures-banner").assertDoesNotExist()
    }
}
