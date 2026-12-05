package co.fallsoft.vipi

import co.fallsoft.vipi.chat.MessageTimelineMetadata
import co.fallsoft.vipi.immersion.FullMessageTextView
import java.time.Instant
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class MessageTimelineMetadataDeviceTest {
    private val midday = Instant.parse("2026-11-19T17:00:00Z").toEpochMilli()

    @Test
    fun unchangedNativeParagraphUpdatesHiddenTimeAndDeliveryContext() {
        val instrumentation =
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val view = FullMessageTextView(instrumentation.targetContext)
            val original = "Keep my exact original."
            val exact = MessageTimelineMetadata.exactTime(midday, Locale.US)
            assertTrue(exact.contains("2026"))
            val queued = instrumentation.targetContext.getString(R.string.delivery_waiting)
            val delivered = instrumentation.targetContext.getString(R.string.delivery_delivered)
            view.bind(
                "你好。",
                original,
                listOf("你好。", original),
                android.graphics.Color.BLACK,
                "$exact · $queued",
            )
            assertEquals(
                "你好。. $exact · $queued",
                view.createAccessibilityNodeInfo().contentDescription.toString(),
            )
            view.bind(
                "你好。",
                original,
                listOf("你好。", original),
                android.graphics.Color.BLACK,
                "$exact · $delivered",
            )
            assertEquals("你好。", view.text.toString())
            assertEquals(original, view.originalMessage)
            assertEquals(
                "你好。. $exact · $delivered",
                view.createAccessibilityNodeInfo().contentDescription.toString(),
            )
        }
    }
}
