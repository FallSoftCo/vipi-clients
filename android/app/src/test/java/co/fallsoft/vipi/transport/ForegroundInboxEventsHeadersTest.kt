package co.fallsoft.vipi.transport

import java.util.UUID
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundInboxEventsHeadersTest {
    @Test
    fun buildEventsRequestAlwaysIncludesChatFeaturesAndProtocolHeaders() {
        val deviceId = UUID.fromString("11111111-2222-3333-4444-555555555555")
        val device = DeviceCredential(deviceId, "secret-token-value")
        val request =
            ForegroundInboxEvents.buildEventsRequest(
                base = "https://api.mambovipi.app".toHttpUrl(),
                token = "access-jwt-value",
                currentDevice = device,
            )

        assertEquals("/v1/events", request.url.encodedPath)
        assertEquals("Bearer access-jwt-value", request.header("Authorization"))
        assertEquals(deviceId.toString(), request.header("X-Vipi-Device-ID"))
        assertEquals("secret-token-value", request.header("X-Vipi-Device-Secret"))
        assertEquals("1", request.header("X-Vipi-Chat-Features"))
        assertEquals("1", request.header("X-Vipi-Delivery-Stream"))
        assertEquals("1", request.header("X-Vipi-Chat-Events"))
        assertEquals("2", request.header("X-Vipi-Group-Protocol"))
    }
}
