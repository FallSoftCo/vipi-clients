package co.fallsoft.vipi

import co.fallsoft.vipi.auth.isJwtExpiredOrExpiringSoon
import co.fallsoft.vipi.auth.parseJwtExpirationEpochSeconds
import co.fallsoft.vipi.chat.CallMeAction
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeRecord
import co.fallsoft.vipi.chat.CallMeStateMachine
import co.fallsoft.vipi.chat.CallMeStatus
import co.fallsoft.vipi.chat.CallMeTimingPreset
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.ReminderPreset
import co.fallsoft.vipi.chat.ReminderScheduleCalculator
import co.fallsoft.vipi.chat.SavedMessageRecord
import co.fallsoft.vipi.chat.SavedMessageWorkName
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Deep edge-case & branch coverage suite for `:core` codecs and state machines. */
class CoreEdgeBranchCoverageTest {
    private fun b64Url(text: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(text.toByteArray(Charsets.UTF_8))

    private fun jwtToken(payloadJson: String, headerJson: String = """{"alg":"RS256"}"""): String =
        "${b64Url(headerJson)}.${b64Url(payloadJson)}.sig"

    @Test
    fun jwtExpiryScannerCoversAllJsonEscapeNestedAndNumericBranches() {
        // Oversized, malformed segment counts, bad base64, non-object header
        assertNull(parseJwtExpirationEpochSeconds("a".repeat(65_537)))
        assertNull(parseJwtExpirationEpochSeconds("only.two"))
        assertNull(parseJwtExpirationEpochSeconds(".abc.sig"))
        assertNull(parseJwtExpirationEpochSeconds("abc..sig"))
        assertNull(parseJwtExpirationEpochSeconds("!!!.!!!.sig"))
        assertNull(parseJwtExpirationEpochSeconds(jwtToken("""{"exp":100}""", "[]")))
        assertNull(parseJwtExpirationEpochSeconds(jwtToken("{}")))
        assertNull(parseJwtExpirationEpochSeconds(jwtToken("[]")))

        // Complex skipped values before exp: escapes, unicode, nested objects/arrays, bools, null,
        // negative/fractional/scientific numbers
        val complexPayload =
            """{
                "esc": "\"\\\/\b\f\n\r\t\u0041",
                "nested": {"inner": [1, -2.5, 1e+3, 2E-1, true, false, null, {"a": "b}c"}]},
                "arr": ["[x]", false, true, null],
                "flagT": true,
                "flagF": false,
                "nothing": null,
                "neg": -42.5e-2,
                "exp": 1700000000
            }"""
        assertEquals(1_700_000_000L, parseJwtExpirationEpochSeconds(jwtToken(complexPayload)))

        // Scientific and fractional RFC 7519 NumericDate exp
        assertEquals(1_700_000_000L, parseJwtExpirationEpochSeconds(jwtToken("""{"exp":1.7e9}""")))
        assertEquals(
            1_700_000_000L,
            parseJwtExpirationEpochSeconds(jwtToken("""{"exp":1700000000.0}""")),
        )
        assertEquals(
            1_700_000_000L,
            parseJwtExpirationEpochSeconds(jwtToken("""{"exp":1700000000.5}""")),
        )
        assertEquals(-5L, parseJwtExpirationEpochSeconds(jwtToken("""{"exp":-5}""")))

        // Malformed exp values and scanner syntax errors
        for (bad in
            listOf(
                """{"exp":1e30}""",
                """{"exp":0123}""",
                """{"exp":1.}""",
                """{"exp":1e}""",
                """{"exp":1e+}""",
                """{"exp":"1700"}""",
                """{"a":"\x","exp":100}""",
                """{"a":"\u12","exp":100}""",
                """{"a":"\uZZZZ","exp":100}""",
                """{"a":"raw""" + "\u0001" + """","exp":100}""",
                """{"a":"unterminated""",
                """{"a":trux,"exp":100}""",
                """{"a":falsx,"exp":100}""",
                """{"a":nulx,"exp":100}""",
                """{"a":1.,"exp":100}""",
                """{"a":1e+,"exp":100}""",
                """{"a":{unclosed,"exp":100}""",
                """{"a":1 "exp":100}""",
                """{"a" 1,"exp":100}""",
                """{123:1,"exp":100}""",
                """{"a":@,"exp":100}""",
                """{"a":1}""",
            )) {
            assertNull("Expected null for $bad", parseJwtExpirationEpochSeconds(jwtToken(bad)))
        }

        // Expiry boundary & overflow checks
        val tok = jwtToken("""{"exp":1000}""")
        assertTrue(isJwtExpiredOrExpiringSoon(tok, nowEpochSeconds = 1000L, skewSeconds = 90L))
        assertTrue(isJwtExpiredOrExpiringSoon(tok, nowEpochSeconds = 910L, skewSeconds = 90L))
        assertFalse(isJwtExpiredOrExpiringSoon(tok, nowEpochSeconds = 909L, skewSeconds = 90L))
        assertFalse(isJwtExpiredOrExpiringSoon(tok, nowEpochSeconds = 999L, skewSeconds = -10L))
        val maxTok = jwtToken("""{"exp":${Long.MAX_VALUE}}""")
        assertFalse(isJwtExpiredOrExpiringSoon(maxTok, nowEpochSeconds = -10L, skewSeconds = 90L))
        assertFalse(isJwtExpiredOrExpiringSoon("opaque-token", nowEpochSeconds = 1000L))
    }

    @Test
    fun collabJsonCodecCoversAllValueAccessorsEscapesDepthAndErrorPaths() {
        assertEquals(10L, CollabJsonValue.IntNum(10L).asLongOrNull())
        assertEquals(10L, CollabJsonValue.DoubleNum(10.0).asLongOrNull())
        assertNull(CollabJsonValue.DoubleNum(10.5).asLongOrNull())
        assertNull(CollabJsonValue.DoubleNum(Double.NaN).asLongOrNull())
        assertNull(CollabJsonValue.Str("10").asLongOrNull())
        assertEquals("hi", CollabJsonValue.Str("hi").asStringOrNull())
        assertNull(CollabJsonValue.IntNum(1).asStringOrNull())
        assertEquals(true, CollabJsonValue.Bool(true).asBoolOrNull())
        assertNull(CollabJsonValue.Null.asBoolOrNull())

        // Large double > 1e15 & non-finite & control chars
        assertEquals("null", CollabJsonValue.DoubleNum(Double.NEGATIVE_INFINITY).toCanonicalJson())
        assertEquals("10000000000000000", CollabJsonValue.DoubleNum(1e16).toCanonicalJson())
        assertEquals(
            "\"\\b\\f\\n\\r\\t\\\"\\\\\\u0007\"",
            CollabJsonValue.Str("\b\u000C\n\r\t\"\\\u0007").toCanonicalJson(),
        )

        // Valid escapes, empty obj/arr, huge integer fallback to DoubleNum
        assertEquals(CollabJsonValue.Obj(emptyMap()), CollabJsonValue.parse("{}"))
        assertEquals(CollabJsonValue.Arr(emptyList()), CollabJsonValue.parse("[]"))
        assertEquals(
            CollabJsonValue.Str("A/\"\\\b\u000C\n\r\t"),
            CollabJsonValue.parse(""""\u0041\/\"\\\b\f\n\r\t""""),
        )
        assertTrue(
            CollabJsonValue.parse("99999999999999999999999999999") is CollabJsonValue.DoubleNum
        )
        assertTrue(CollabJsonValue.parse("-1.5e+2") is CollabJsonValue.DoubleNum)

        // Nesting > 24 rejected
        val deep = "[".repeat(26) + "1" + "]".repeat(26)
        assertNull(CollabJsonValue.parse(deep))

        // Malformed inputs
        for (bad in
            listOf(
                "",
                "   ",
                "true trailing",
                "trux",
                "falsx",
                "nulx",
                "{",
                """{"k"}""",
                """{"k":1""",
                """{"k":1 2}""",
                "[",
                "[1",
                "[1 2]",
                "\"unterminated",
                "\"\\x\"",
                "\"\\u12\"",
                "\"\\uZZZZ\"",
                "\"\u0001\"",
                "-",
                "1.",
                "1e",
                "1e+",
                "1e9999",
            )) {
            assertNull("Expected null for '$bad'", CollabJsonValue.parse(bad))
        }
    }

    @Test
    fun savedMessageModelCoversScheduleCalculatorValidationAndJsonEdgeCases() {
        val zone = ZoneId.of("America/New_York")
        val afternoon = ZonedDateTime.of(2026, 12, 10, 14, 0, 0, 0, zone).toInstant().toEpochMilli()
        val nearEight =
            ZonedDateTime.of(2026, 12, 10, 19, 59, 30, 0, zone).toInstant().toEpochMilli()
        val afterEight =
            ZonedDateTime.of(2026, 12, 10, 21, 0, 0, 0, zone).toInstant().toEpochMilli()

        assertEquals(ReminderPreset.IN_ONE_HOUR, ReminderPreset.fromWire("in_1h"))
        assertEquals(ReminderPreset.TONIGHT, ReminderPreset.fromWire("tonight"))
        assertEquals(ReminderPreset.TOMORROW_MORNING, ReminderPreset.fromWire("tomorrow_9am"))
        assertNull(ReminderPreset.fromWire("never"))

        assertEquals(
            afternoon + ReminderScheduleCalculator.ONE_HOUR_MS,
            ReminderScheduleCalculator.computeTriggerEpochMs(
                ReminderPreset.IN_ONE_HOUR,
                afternoon,
                zone,
            ),
        )
        val tonightToday =
            ZonedDateTime.of(2026, 12, 10, 20, 0, 0, 0, zone).toInstant().toEpochMilli()
        val tonightTomorrow =
            ZonedDateTime.of(2026, 12, 11, 20, 0, 0, 0, zone).toInstant().toEpochMilli()
        val tomorrowNine =
            ZonedDateTime.of(2026, 12, 11, 9, 0, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(
            tonightToday,
            ReminderScheduleCalculator.computeTriggerEpochMs(
                ReminderPreset.TONIGHT,
                afternoon,
                zone,
            ),
        )
        assertEquals(
            tonightTomorrow,
            ReminderScheduleCalculator.computeTriggerEpochMs(
                ReminderPreset.TONIGHT,
                nearEight,
                zone,
            ),
        )
        assertEquals(
            tonightTomorrow,
            ReminderScheduleCalculator.computeTriggerEpochMs(
                ReminderPreset.TONIGHT,
                afterEight,
                zone,
            ),
        )
        assertEquals(
            tomorrowNine,
            ReminderScheduleCalculator.computeTriggerEpochMs(
                ReminderPreset.TOMORROW_MORNING,
                afternoon,
                zone,
            ),
        )
        assertTrue(
            ReminderScheduleCalculator.computeDelayMs(
                ReminderPreset.IN_ONE_HOUR,
                afternoon,
                zone,
            ) == ReminderScheduleCalculator.ONE_HOUR_MS
        )

        assertEquals("vipi-message-reminder-conv-d:1", SavedMessageWorkName.conversationTag("d:1"))
        assertEquals(
            "vipi-message-reminder-d:1-m1",
            SavedMessageWorkName.uniqueWorkName("d:1", "m1"),
        )

        assertEquals("", SavedMessageRecord.truncateExcerpt("hello", 0))
        assertEquals(
            "hello world",
            SavedMessageRecord.truncateExcerpt("  hello\u0007\n\tworld  ", 40),
        )
        assertEquals("abcd…", SavedMessageRecord.truncateExcerpt("abcdefghij", 5))

        // Roundtrip with escapes, optional fields, and bookmarked=false
        val escapedRec =
            SavedMessageRecord(
                conversationKey = "direct:p1",
                messageId = "m1",
                senderId = "s1",
                excerpt = "Line1\n\"quote\"\\path\b\u000C\r\t\u0002",
                messageTimestampMs = 100L,
                savedAtMs = 200L,
                bookmarked = false,
                reminderAtMs = 500L,
            )
        assertEquals("direct:p1/m1", escapedRec.storageKey)
        assertEquals(escapedRec, SavedMessageRecord.parseJson(escapedRec.encodeJson()))

        // Minimal record with null senderId and reminderAtMs, plus unicode escape in parseJson
        val minimal =
            SavedMessageRecord.parseJson(
                """{"v":1,"c":"d:1","m":"m2","s":null,"e":"\u0041\/ok","mt":1,"st":2,"b":true,"r":null}"""
            )
        assertNotNull(minimal)
        assertNull(minimal!!.senderId)
        assertNull(minimal.reminderAtMs)
        assertEquals("A/ok", minimal.excerpt)

        // Malformed saved message records
        for (bad in
            listOf(
                "",
                "{}",
                "{} junk",
                """{"v":2,"c":"d:1","m":"m1","mt":1,"st":2}""",
                """{"v":1,"c":"","m":"m1","mt":1,"st":2}""",
                """{"v":1,"c":"d:1","m":"","mt":1,"st":2}""",
                """{"v":1,"c":"d:1","m":"m1","mt":-1,"st":2}""",
                """{"v":1,"c":"d:1","m":"m1","mt":1,"st":-2}""",
                """{"v":1,"c":"d:1","m":"m1","e":"\x","mt":1,"st":2}""",
                """{"v":1,"c":"d:1","m":"m1","e":"\u12","mt":1,"st":2}""",
                """{"v":1,"c":"d:1","m":"m1","e":"\uZZZZ","mt":1,"st":2}""",
                """{"v":1,"c":"d:1","m":"m1","e":trux,"mt":1,"st":2}""",
                """{"v":1,"c":"d:1","m":"m1","e":falsx,"mt":1,"st":2}""",
                """{"v":1,"c":"d:1","m":"m1","e":nulx,"mt":1,"st":2}""",
                """{"v":1,"c":"d:1","m":"m1","mt":1""",
                """{"v":1,"c":"d:1","m":"m1" "mt":1}""",
                """{"v":1,"c":"d:1","m":"m1","mt" 1}""",
            )) {
            assertNull("Expected null for $bad", SavedMessageRecord.parseJson(bad))
        }
    }

    @Test
    fun callMeModelsStateMachineAndFallbacksCoverAllTransitions() {
        val now = 1_700_000_000_000L
        val reqFree =
            CallMePayload.createRequest(
                CallMeTimingPreset.WHEN_FREE,
                CallMeUrgency.CASUAL,
                "  Dinner\nplans ",
                now,
            )
        assertTrue(reqFree.plainTextFallback().contains("when you're free"))
        assertTrue(reqFree.plainTextFallback().contains("Dinner plans"))
        val req20 =
            CallMePayload.createRequest(CallMeTimingPreset.IN_20_MIN, CallMeUrgency.SOON, null, now)
        assertEquals("Call me (in 20 min)", req20.plainTextFallback())
        val req1h =
            CallMePayload.createRequest(
                CallMeTimingPreset.AFTER_1_HR,
                CallMeUrgency.URGENT,
                null,
                now,
            )
        assertEquals("Call me (after 1 hr)", req1h.plainTextFallback())
        val req30 =
            CallMePayload.createRequest(
                CallMeTimingPreset.FREE_FOR_30M,
                CallMeUrgency.SOON,
                "Airport",
                now,
            )
        assertTrue(req30.plainTextFallback().contains("free for 30 min"))

        val ack = CallMePayload.createFollowUp(req20, CallMeAction.ACK)
        val cancel = CallMePayload.createFollowUp(req20, CallMeAction.CANCEL)
        val resolved = CallMePayload.createFollowUp(req20, CallMeAction.RESOLVED)
        assertTrue(ack.plainTextFallback().isNotBlank())
        assertTrue(cancel.plainTextFallback().isNotBlank())
        assertTrue(resolved.plainTextFallback().isNotBlank())
        assertTrue(
            runCatching { CallMePayload.createFollowUp(req20, CallMeAction.REQUEST) }.isFailure
        )

        val active =
            requireNotNull(
                CallMeStateMachine.reduce(null, req20, "peer-1", outgoing = false, nowMs = now)
            )
        assertEquals(CallMeStatus.ACTIVE, CallMeStateMachine.effectiveStatus(active, now + 1000L))
        assertTrue(CallMeStateMachine.isActiveOrSnoozed(active, now + 1000L))
        assertTrue(CallMeStateMachine.isBannerVisible(active, now + 1000L))
        assertTrue(CallMeStateMachine.isInboxBadgeVisible(active, now + 1000L))
        assertEquals("Wants a call · Soon", CallMeStateMachine.inboxBadgeText(active))
        assertEquals(active, CallMeRecord.parseJson(active.encodeJson()))
        assertNull(CallMeRecord.parseJson("""{"bad":1}"""))

        // Snooze active record, verify snoozed then active after snooze expires
        val snoozed = requireNotNull(CallMeStateMachine.snooze(active, now + 1000L, 60_000L))
        assertEquals(
            CallMeStatus.SNOOZED,
            CallMeStateMachine.effectiveStatus(snoozed, now + 30_000L),
        )
        assertFalse(CallMeStateMachine.isBannerVisible(snoozed, now + 30_000L))
        assertTrue(CallMeStateMachine.isActiveOrSnoozed(snoozed, now + 30_000L))
        assertEquals(
            CallMeStatus.ACTIVE,
            CallMeStateMachine.effectiveStatus(snoozed, now + 70_000L),
        )

        // Snoozing past expiresAtMs marks EXPIRED
        val snoozeExpire =
            requireNotNull(CallMeStateMachine.snooze(active, req20.expiresAtMs - 10_000L))
        assertEquals(CallMeStatus.EXPIRED, snoozeExpire.status)
        assertNull(CallMeStateMachine.snooze(snoozeExpire, req20.expiresAtMs))

        // Terminal ACK prevents duplicate REQUEST resurrection
        val acked =
            requireNotNull(CallMeStateMachine.reduce(active, ack, "peer-1", false, now + 2000L))
        assertEquals(CallMeStatus.ACKED, acked.status)
        val dup =
            requireNotNull(CallMeStateMachine.reduce(acked, req20, "peer-1", false, now + 3000L))
        assertEquals(CallMeStatus.ACKED, dup.status)

        // Mismatched ID ignored for ACK/CANCEL, accepted for RESOLVED
        val wrongAck =
            CallMeStateMachine.reduce(
                active,
                ack.copy(id = "00000000-0000-4000-8000-000000000000"),
                "peer-1",
                false,
                now + 2000L,
            )
        assertEquals(active, wrongAck)
        val cancelled =
            requireNotNull(CallMeStateMachine.reduce(active, cancel, "peer-1", false, now + 2000L))
        assertEquals(CallMeStatus.CANCELLED, cancelled.status)
        val resolvedRec =
            requireNotNull(
                CallMeStateMachine.reduce(
                    active,
                    resolved.copy(id = "00000000-0000-4000-8000-000000000000"),
                    "peer-1",
                    false,
                    now + 2000L,
                )
            )
        assertEquals(CallMeStatus.RESOLVED, resolvedRec.status)

        // Expired incoming REQUEST
        assertNull(CallMeStateMachine.reduce(null, req20, "peer-1", false, req20.expiresAtMs + 1L))
        val expiredExisting =
            requireNotNull(
                CallMeStateMachine.reduce(active, req20, "peer-1", false, req20.expiresAtMs + 1L)
            )
        assertEquals(CallMeStatus.EXPIRED, expiredExisting.status)

        // resolveOnCallConnected + urgent cooldown
        assertEquals(
            CallMeStatus.RESOLVED,
            CallMeStateMachine.resolveOnCallConnected(active, now + 5000L)?.status,
        )
        assertNull(CallMeStateMachine.resolveOnCallConnected(null, now))
        assertNull(CallMeStateMachine.resolveOnCallConnected(acked, now + 5000L))
        assertTrue(CallMeStateMachine.canSendUrgent(null, now))
        assertFalse(CallMeStateMachine.canSendUrgent(now, now + 10_000L))
        assertTrue(CallMeStateMachine.canSendUrgent(now, now + CallMePayload.URGENT_COOLDOWN_MS))
    }
}
