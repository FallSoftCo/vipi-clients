package co.fallsoft.vipi.auth

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JwtExpiryTest {
    private fun encodeUrl(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))

    private fun jwt(payload: String, header: String = """{"alg":"RS256","typ":"JWT"}"""): String =
        "${encodeUrl(header)}.${encodeUrl(payload)}.sig"

    @Test
    fun parsesValidNumericExpirationClaim() {
        val token = jwt("""{"sub":"user_123","iat":1700000000,"exp":1700000300}""")
        assertEquals(1700000300L, parseJwtExpirationEpochSeconds(token))
    }

    @Test
    fun parsesFractionalOrEscapedPayloadBeforeExp() {
        val token =
            jwt(
                """{"note":"escaped \"exp\":999","nested":{"exp":1},"exp":1700000450.0,"role":"user"}"""
            )
        assertEquals(1700000450L, parseJwtExpirationEpochSeconds(token))
    }

    @Test
    fun detectsExpiredAndWithinSkewTokens() {
        val exp = 1_700_000_300L
        val token = jwt("""{"sub":"user_123","exp":$exp}""")

        // Fresh: more than 90s remaining
        assertFalse(
            isJwtExpiredOrExpiringSoon(token, nowEpochSeconds = exp - 91L, skewSeconds = 90L)
        )
        // Boundary: exactly 90s remaining -> expiring soon
        assertTrue(
            isJwtExpiredOrExpiringSoon(token, nowEpochSeconds = exp - 90L, skewSeconds = 90L)
        )
        // Within skew
        assertTrue(
            isJwtExpiredOrExpiringSoon(token, nowEpochSeconds = exp - 10L, skewSeconds = 90L)
        )
        // Exactly expired
        assertTrue(isJwtExpiredOrExpiringSoon(token, nowEpochSeconds = exp, skewSeconds = 90L))
        // Past expired
        assertTrue(
            isJwtExpiredOrExpiringSoon(token, nowEpochSeconds = exp + 3600L, skewSeconds = 90L)
        )
    }

    @Test
    fun opaqueOrMalformedTokensReturnNullAndFalse() {
        val opaqueOrMalformed =
            listOf(
                "",
                "token-1",
                "synthetic-old-access",
                "a.b",
                "a.b.c.d",
                "not-base64!.not-base64!.sig",
                "${encodeUrl("not-json")}.${encodeUrl("""{"exp":1700000300}""")}.sig",
                jwt("""{"sub":"user_123"}"""),
                jwt("""{"sub":"user_123","exp":"1700000300"}"""),
                jwt("""{"sub":"user_123","exp":null}"""),
                jwt("""{"nested":{"exp":1700000300}}"""),
                jwt("""{"exp":invalid}"""),
            )
        for (token in opaqueOrMalformed) {
            assertNull("Expected null exp for $token", parseJwtExpirationEpochSeconds(token))
            assertFalse(
                "Expected false expiringSoon for $token",
                isJwtExpiredOrExpiringSoon(token, nowEpochSeconds = 2_000_000_000L),
            )
        }
    }
}
