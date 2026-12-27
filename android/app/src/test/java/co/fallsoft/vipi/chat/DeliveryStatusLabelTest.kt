package co.fallsoft.vipi.chat

import co.fallsoft.vipi.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeliveryStatusLabelTest {
    @Test
    fun incomingReceivedAndBlankNeverMapToUnknownOrRenderStatusText() {
        for (state in listOf("received", "", "unexpected_state")) {
            assertEquals(R.string.delivery_received, deliveryLabelRes(state, outgoing = false))
            assertFalse(
                "Incoming state '$state' must not render status text",
                shouldShowMessageStatusText(state, outgoing = false, error = false),
            )
        }
        assertEquals(R.string.delivery_imported, deliveryLabelRes("imported", outgoing = false))
        assertTrue(shouldShowMessageStatusText("imported", outgoing = false, error = false))
    }

    @Test
    fun outgoingStatesPreserveDeliveryAndErrorVisibility() {
        assertEquals(R.string.delivery_sent, deliveryLabelRes("accepted", outgoing = true))
        assertEquals(R.string.delivery_delivered, deliveryLabelRes("delivered", outgoing = true))
        assertEquals(R.string.delivery_read, deliveryLabelRes("read", outgoing = true))
        assertEquals(
            R.string.delivery_unknown,
            deliveryLabelRes("unexpected_state", outgoing = true),
        )
        assertFalse(shouldShowMessageStatusText("accepted", outgoing = true, error = false))
        assertFalse(shouldShowMessageStatusText("read", outgoing = true, error = false))
        assertTrue(shouldShowMessageStatusText("failed", outgoing = true, error = true))
        assertTrue(shouldShowMessageStatusText("unexpected_state", outgoing = true, error = false))
    }
}
