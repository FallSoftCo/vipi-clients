package co.fallsoft.vipi

import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Until
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.LinkSnapshot
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.chat.MessageReaction
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.HoldEducation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import java.util.UUID
import org.junit.Test

/**
 * Regular MainActivity + durable synthetic account. The paired relay test covers actual transport.
 */
class MessageActionsJourneyTest {
    @Test
    fun composeReplyThenOpenEmbeddedPreviewAndReactionControls() {
        val service =
            JourneyServices(
                false,
                accountDisplayName = "Alex",
                peerDisplayName = "Maya",
                translationFactory = {
                    object : LanguageTranslation {
                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = Unit

                        override suspend fun isReady(source: String, target: String) = true

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ) =
                            when (text) {
                                "Coffee by the station?" -> "¿Café cerca de la estación?"
                                "Let's meet here: https://example.com/" ->
                                    "Nos vemos aquí: https://example.com/"
                                else -> text
                            }

                        override fun close() = Unit
                    }
                },
            )
        val original = UUID.randomUUID()
        val featureRow = UUID.randomUUID()
        val device = UUID.randomUUID()
        val url = "https://example.com/"
        val originalBody = "Coffee by the station?"
        val msg = "Let's meet here: $url"
        MainActivityJourneyFixture(
                "message-actions",
                { app ->
                    val peerDeviceId = service.ensurePeerCore(app)
                    MessageVault(app, service.account).use { vault ->
                        ConversationHistory(vault)
                        HoldEducation(vault).dismiss()
                        vault.transaction {
                            vault.put(
                                "contact",
                                service.peer.toString(),
                                ChatProfile(service.peer, "maya", "Maya")
                                    .json()
                                    .toString()
                                    .toByteArray(),
                            )
                            vault.put(
                                "peer-device",
                                service.peer.toString(),
                                peerDeviceId.toString().toByteArray(Charsets.UTF_8),
                            )
                            val now = System.currentTimeMillis() - 10_000
                            fun row(
                                id: UUID,
                                text: String,
                                out: Boolean,
                                time: Long,
                                features: ChatFeatures,
                            ) {
                                val sender = if (out) service.account else service.peer
                                val e =
                                    ChatEnvelope(
                                        id,
                                        sender,
                                        if (out) service.peer else service.account,
                                        time,
                                        2,
                                        ByteArray(64),
                                    )
                                val kind = if (out) "outgoing" else "incoming"
                                vault.put(
                                    kind,
                                    id.toString(),
                                    StoredChat(e, text, "delivered", true, features = features)
                                        .encode(),
                                )
                                ConversationHistory.record(vault, kind, id, service.peer, time)
                            }
                            row(original, originalBody, true, now, ChatFeatures.EMPTY)
                            row(
                                featureRow,
                                msg,
                                false,
                                now + 1000,
                                ChatFeatures(
                                    MessageQuote(original, service.account, "text", originalBody),
                                    LinkSnapshot(url, "Saturday coffee • Station Café"),
                                ),
                            )
                            ConversationReactions(vault)
                                .record(
                                    ConversationRef.Direct(service.peer),
                                    MessageReaction(original, service.account, 1, "❤️"),
                                    service.peer,
                                    device,
                                    UUID.randomUUID(),
                                )
                        }
                        service.generatedPeerReplies[featureRow] = msg
                    }
                    service.model(app)
                },
            )
            .use { f ->
                f.instrumentation.runOnMainSync {
                    f.model.selectImmersionMode(ImmersionMode.FULL_MESSAGES)
                    f.model.changeConversationAnimation(false)
                }
                f.launch()
                fun node(selector: BySelector) =
                    requireNotNull(f.device.wait(Until.findObject(selector), 16_000)) {
                        "Missing native control: $selector"
                    }
                fun capture(name: String) {
                    f.instrumentation.waitForIdleSync()
                    android.os.SystemClock.sleep(350)
                    f.capture(name)
                }
                node(By.text("Maya")).click()
                node(By.text("Saturday coffee • Station Café"))
                val originalView = By.descStartsWith("¿Café cerca de la estación?.")
                val incomingView = By.descStartsWith("Nos vemos aquí:")
                node(originalView)
                node(incomingView)
                capture("01-reply-card-and-reaction")
                // Verify adding a reaction to an un-reacted bubble does not shift it vertically.
                val initialIncomingBounds = node(incomingView).visibleBounds
                run {
                    val cornerX =
                        initialIncomingBounds.right - 12 * f.base.resources.displayMetrics.density
                    val header =
                        f.device
                            .findObjects(By.text("You"))
                            .maxBy { it.visibleBounds.top }
                            .visibleBounds
                    val cornerY = header.top + 6 * f.base.resources.displayMetrics.density
                    val downTime = android.os.SystemClock.uptimeMillis()
                    fun cornerTouch(action: Int) {
                        val event =
                            android.view.MotionEvent.obtain(
                                downTime,
                                android.os.SystemClock.uptimeMillis(),
                                action,
                                cornerX,
                                cornerY,
                                0,
                            )
                        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                        try {
                            check(f.instrumentation.uiAutomation.injectInputEvent(event, true))
                        } finally {
                            event.recycle()
                        }
                    }
                    cornerTouch(android.view.MotionEvent.ACTION_DOWN)
                    try {
                        node(By.desc(f.base.getString(R.string.message_more_emoji)))
                    } finally {
                        cornerTouch(android.view.MotionEvent.ACTION_UP)
                    }
                    node(By.text("👍")).click()
                    val reactionDesc =
                        By.descStartsWith("${f.base.getString(R.string.message_reactions)}: 1")
                    val badgeDeadline = android.os.SystemClock.uptimeMillis() + 8_000L
                    var reactionBadges = f.device.findObjects(reactionDesc)
                    while (
                        reactionBadges.size < 2 &&
                            android.os.SystemClock.uptimeMillis() < badgeDeadline
                    ) {
                        android.os.SystemClock.sleep(50)
                        reactionBadges = f.device.findObjects(reactionDesc)
                    }
                    check(reactionBadges.size == 2) {
                        "Expected 👍 reaction pill on incoming bubble in addition to ❤️ on outgoing, found ${reactionBadges.size}"
                    }
                    f.instrumentation.waitForIdleSync()
                    capture("01a-after-reaction-add")
                    val afterFirstReaction = node(incomingView).visibleBounds
                    check(
                        kotlin.math.abs(afterFirstReaction.top - initialIncomingBounds.top) <= 1
                    ) {
                        "Reaction shifted bubble vertically: before=${initialIncomingBounds.top} after=${afterFirstReaction.top}"
                    }
                    check(
                        kotlin.math.abs(
                            afterFirstReaction.height() - initialIncomingBounds.height()
                        ) <= 1
                    ) {
                        "Reaction changed bubble height: before=${initialIncomingBounds.height()} after=${afterFirstReaction.height()}"
                    }
                }
                val rect = node(originalView).visibleBounds
                val start = android.os.SystemClock.uptimeMillis()
                fun pointer(action: Int) {
                    val event =
                        android.view.MotionEvent.obtain(
                            start,
                            android.os.SystemClock.uptimeMillis(),
                            action,
                            rect.exactCenterX(),
                            rect.exactCenterY(),
                            0,
                        )
                    event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    try {
                        check(f.instrumentation.uiAutomation.injectInputEvent(event, true))
                    } finally {
                        event.recycle()
                    }
                }
                pointer(android.view.MotionEvent.ACTION_DOWN)
                try {
                    node(By.descStartsWith("$originalBody."))
                    capture("01b-held-original")
                } finally {
                    pointer(android.view.MotionEvent.ACTION_UP)
                }
                node(originalView)
                val editor = By.clazz("android.widget.EditText")
                node(editor).click()
                node(editor).text = "I'll be there."
                // Focus opens the real IME; wait for its animation and the transcript's
                // follow-latest
                // remeasure before using screen coordinates. Keep the drag outside Android's back
                // edge.
                capture("gesture-before-swipe")
                if (
                    f.device.findObject(incomingView) == null &&
                        f.unobscuredWindow().bottom < f.device.displayHeight * 0.8
                ) {
                    // In a short window the keyboard can cover the entire message above its link
                    // preview.
                    f.hideKeyboard()
                    check(node(editor).text == "I'll be there.")
                    capture("compact-keyboard-dismissed")
                }
                val from = node(incomingView).visibleBounds
                val density = f.base.resources.displayMetrics.density
                val startX = maxOf(from.left + 32 * density, from.centerX() - 32 * density)
                val endX = minOf(f.device.displayWidth - 32 * density, startX + 115 * density)
                require(endX - startX > 60 * density)
                val y = from.exactCenterY()
                val down = android.os.SystemClock.uptimeMillis()
                fun swipePoint(action: Int, x: Float) {
                    val event =
                        android.view.MotionEvent.obtain(
                            down,
                            android.os.SystemClock.uptimeMillis(),
                            action,
                            x,
                            y,
                            0,
                        )
                    event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    try {
                        check(f.instrumentation.uiAutomation.injectInputEvent(event, false))
                    } finally {
                        event.recycle()
                    }
                }
                swipePoint(android.view.MotionEvent.ACTION_DOWN, startX)
                try {
                    for (step in 1..6) {
                        android.os.SystemClock.sleep(18)
                        swipePoint(
                            android.view.MotionEvent.ACTION_MOVE,
                            startX + (endX - startX) * step / 6f,
                        )
                    }
                } finally {
                    swipePoint(android.view.MotionEvent.ACTION_UP, endX)
                }
                java.io
                    .File(f.output, "swipe.json")
                    .writeText(
                        org.json
                            .JSONObject()
                            .put("paragraph", from.toShortString())
                            .put("x1", startX)
                            .put("x2", endX)
                            .put("y", y)
                            .put("duration_ms", android.os.SystemClock.uptimeMillis() - down)
                            .toString()
                    )
                capture("gesture-after-swipe")
                val close = By.desc(f.base.getString(R.string.message_remove_quote))
                node(close)
                check(node(editor).text == "I'll be there.")
                capture("02-swipe-reply-keeps-draft")
                node(close).click()
                check(node(editor).text == "I'll be there.")
                node(editor).text = ""
                check(
                    f.device
                        .findObjects(By.desc(f.base.getString(R.string.message_actions)))
                        .isEmpty()
                )
                val replyBounds = node(incomingView).visibleBounds
                val quoteHeader =
                    f.device
                        .findObjects(By.text("You"))
                        .maxBy { it.visibleBounds.top }
                        .visibleBounds
                val cornerX = replyBounds.right - 12 * density
                val cornerY = quoteHeader.top + 6 * density
                val cornerDown = android.os.SystemClock.uptimeMillis()
                fun cornerPointer(action: Int) {
                    val event =
                        android.view.MotionEvent.obtain(
                            cornerDown,
                            android.os.SystemClock.uptimeMillis(),
                            action,
                            cornerX,
                            cornerY,
                            0,
                        )
                    event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    try {
                        check(f.instrumentation.uiAutomation.injectInputEvent(event, true))
                    } finally {
                        event.recycle()
                    }
                }
                cornerPointer(android.view.MotionEvent.ACTION_DOWN)
                try {
                    val more = By.desc(f.base.getString(R.string.message_more_emoji))
                    node(more)
                    capture("03-message-action-menu")
                } finally {
                    cornerPointer(android.view.MotionEvent.ACTION_UP)
                }
                node(By.desc(f.base.getString(R.string.message_more_emoji))).click()
                node(By.text(f.base.getString(R.string.message_any_emoji)))
                node(By.text("🔥")).click()
                node(By.descStartsWith(f.base.getString(R.string.message_reactions)))
                f.hideKeyboard()
                f.instrumentation.waitForIdleSync()
                capture("04-reaction-no-shift")
                val beforeQuoteTap = node(incomingView).visibleBounds
                node(By.text("¿Café cerca de la estación?")).click()
                capture("05-quote-highlight")
                f.instrumentation.waitForIdleSync()
                val afterStable = node(incomingView).visibleBounds
                check(kotlin.math.abs(afterStable.top - beforeQuoteTap.top) <= 1) {
                    "Unexpected bubble shift: before=${beforeQuoteTap.top} after=${afterStable.top}"
                }
            }
    }

    @Test
    fun scrollableTimelineQuoteCancelAndFirstLetterRemainStable() {
        val service =
            JourneyServices(
                false,
                accountDisplayName = "Alex",
                peerDisplayName = "Maya",
                translationFactory = {
                    object : LanguageTranslation {
                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = Unit

                        override suspend fun isReady(source: String, target: String) = true

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ) = text

                        override fun close() = Unit
                    }
                },
            )
        val device = UUID.randomUUID()
        val latestMessageText = "Scrollable tail message 18"
        MainActivityJourneyFixture(
                "composer-stability",
                { app ->
                    val peerDeviceId = service.ensurePeerCore(app)
                    MessageVault(app, service.account).use { vault ->
                        ConversationHistory(vault)
                        HoldEducation(vault).dismiss()
                        vault.transaction {
                            vault.put(
                                "contact",
                                service.peer.toString(),
                                ChatProfile(service.peer, "maya", "Maya")
                                    .json()
                                    .toString()
                                    .toByteArray(),
                            )
                            vault.put(
                                "peer-device",
                                service.peer.toString(),
                                peerDeviceId.toString().toByteArray(Charsets.UTF_8),
                            )
                            val baseTime = System.currentTimeMillis() - 60_000
                            for (index in 1..18) {
                                val id = UUID.randomUUID()
                                val out = index % 2 == 1
                                val body =
                                    if (index == 18) latestMessageText
                                    else "History turn $index keeping the transcript full."
                                val sender = if (out) service.account else service.peer
                                val envelope =
                                    ChatEnvelope(
                                        id,
                                        sender,
                                        if (out) service.peer else service.account,
                                        baseTime + index * 1000L,
                                        2,
                                        ByteArray(64),
                                    )
                                val kind = if (out) "outgoing" else "incoming"
                                vault.put(
                                    kind,
                                    id.toString(),
                                    StoredChat(envelope, body, "delivered", true).encode(),
                                )
                                ConversationHistory.record(
                                    vault,
                                    kind,
                                    id,
                                    service.peer,
                                    baseTime + index * 1000L,
                                )
                            }
                        }
                    }
                    service.model(app)
                },
            )
            .use { f ->
                f.instrumentation.runOnMainSync {
                    f.model.selectImmersionMode(ImmersionMode.FULL_MESSAGES)
                    f.model.changeConversationAnimation(false)
                }
                f.launch()
                fun node(selector: BySelector) =
                    requireNotNull(f.device.wait(Until.findObject(selector), 16_000)) {
                        "Missing native control: $selector"
                    }
                node(By.text("Maya")).click()
                val tailSelector = By.descStartsWith("$latestMessageText.")
                val editorSelector = By.clazz("android.widget.EditText")
                node(tailSelector)
                f.performAndAwaitKeyboard { node(editorSelector).click() }

                val emptyInput = node(editorSelector).visibleBounds
                val emptyTail = node(tailSelector).visibleBounds

                node(editorSelector).text = "y"
                f.instrumentation.waitForIdleSync()
                android.os.SystemClock.sleep(120)
                val firstLetterInput = node(editorSelector).visibleBounds
                val firstLetterTail = node(tailSelector).visibleBounds
                check(kotlin.math.abs(firstLetterInput.height() - emptyInput.height()) <= 1) {
                    "First letter changed input height: before=${emptyInput.height()} after=${firstLetterInput.height()}"
                }
                check(kotlin.math.abs(firstLetterInput.top - emptyInput.top) <= 1) {
                    "First letter shifted input top: before=${emptyInput.top} after=${firstLetterInput.top}"
                }
                check(kotlin.math.abs(firstLetterTail.top - emptyTail.top) <= 1) {
                    "First letter shifted tail message: before=${emptyTail.top} after=${firstLetterTail.top}"
                }

                node(editorSelector).text = "あ"
                f.instrumentation.waitForIdleSync()
                android.os.SystemClock.sleep(120)
                val nonLatinInput = node(editorSelector).visibleBounds
                val nonLatinTail = node(tailSelector).visibleBounds
                check(kotlin.math.abs(nonLatinInput.height() - emptyInput.height()) <= 2) {
                    "Non-Latin first letter changed input height: before=${emptyInput.height()} after=${nonLatinInput.height()}"
                }
                check(kotlin.math.abs(nonLatinTail.top - emptyTail.top) <= 2) {
                    "Non-Latin first letter shifted tail message: before=${emptyTail.top} after=${nonLatinTail.top}"
                }

                node(editorSelector).text = ""
                f.instrumentation.waitForIdleSync()

                // Swipe right on latest incoming bubble to add QuoteStrip.
                val from = node(tailSelector).visibleBounds
                val density = f.base.resources.displayMetrics.density
                val startX = maxOf(from.left + 32 * density, from.centerX() - 32 * density)
                val endX = minOf(f.device.displayWidth - 32 * density, startX + 115 * density)
                val y = from.exactCenterY()
                val down = android.os.SystemClock.uptimeMillis()
                fun swipePoint(action: Int, x: Float) {
                    val event =
                        android.view.MotionEvent.obtain(
                            down,
                            android.os.SystemClock.uptimeMillis(),
                            action,
                            x,
                            y,
                            0,
                        )
                    event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    try {
                        check(f.instrumentation.uiAutomation.injectInputEvent(event, false))
                    } finally {
                        event.recycle()
                    }
                }
                swipePoint(android.view.MotionEvent.ACTION_DOWN, startX)
                try {
                    for (step in 1..6) {
                        android.os.SystemClock.sleep(18)
                        swipePoint(
                            android.view.MotionEvent.ACTION_MOVE,
                            startX + (endX - startX) * step / 6f,
                        )
                    }
                } finally {
                    swipePoint(android.view.MotionEvent.ACTION_UP, endX)
                }

                val close = By.desc(f.base.getString(R.string.message_remove_quote))
                val closeBounds = node(close).visibleBounds
                val quoteDeadline = android.os.SystemClock.uptimeMillis() + 800L
                var quoteTail = node(tailSelector).visibleBounds
                var quoteClose = closeBounds
                while (android.os.SystemClock.uptimeMillis() < quoteDeadline) {
                    f.instrumentation.waitForIdleSync()
                    android.os.SystemClock.sleep(40)
                    val nextTail = node(tailSelector).visibleBounds
                    val nextClose = node(close).visibleBounds
                    val settled =
                        nextTail.bottom <= nextClose.top + 2 &&
                            kotlin.math.abs(nextTail.top - quoteTail.top) <= 1 &&
                            kotlin.math.abs(nextClose.top - quoteClose.top) <= 1
                    quoteTail = nextTail
                    quoteClose = nextClose
                    if (settled) break
                }
                val afterQuoteImmediate = quoteTail
                android.os.SystemClock.sleep(160)
                val afterQuoteSettled = node(tailSelector).visibleBounds
                check(afterQuoteSettled.bottom <= quoteClose.top + 2) {
                    "Quoted tail covered by footer: tailBottom=${afterQuoteSettled.bottom} quoteTop=${quoteClose.top}"
                }
                check(kotlin.math.abs(afterQuoteSettled.top - afterQuoteImmediate.top) <= 2) {
                    "Adding quote caused delayed jump: immediate=${afterQuoteImmediate.top} settled=${afterQuoteSettled.top}"
                }

                node(close).click()
                val cancelDeadline = android.os.SystemClock.uptimeMillis() + 800L
                var cancelTail = node(tailSelector).visibleBounds
                while (android.os.SystemClock.uptimeMillis() < cancelDeadline) {
                    f.instrumentation.waitForIdleSync()
                    android.os.SystemClock.sleep(40)
                    val nextTail = node(tailSelector).visibleBounds
                    val settled =
                        kotlin.math.abs(nextTail.top - emptyTail.top) <= 2 &&
                            kotlin.math.abs(nextTail.top - cancelTail.top) <= 1
                    cancelTail = nextTail
                    if (settled) break
                }
                val afterCancelImmediate = cancelTail
                android.os.SystemClock.sleep(160)
                val afterCancelSettled = node(tailSelector).visibleBounds
                val afterCancelInput = node(editorSelector).visibleBounds
                check(kotlin.math.abs(afterCancelSettled.top - afterCancelImmediate.top) <= 2) {
                    "Cancelling quote caused delayed jump: immediate=${afterCancelImmediate.top} settled=${afterCancelSettled.top}"
                }
                check(kotlin.math.abs(afterCancelInput.top - emptyInput.top) <= 2) {
                    "Cancelling quote shifted input: before=$emptyInput after=$afterCancelInput emptyTail=$emptyTail afterQuote=$afterQuoteSettled afterCancel=$afterCancelSettled"
                }
                check(kotlin.math.abs(afterCancelSettled.top - emptyTail.top) <= 2) {
                    "Cancelling quote did not return cleanly to bottom: before=${emptyTail} after=${afterCancelSettled} emptyInput=$emptyInput afterQuote=$afterQuoteSettled afterCancelInput=$afterCancelInput"
                }
            }
    }
}
