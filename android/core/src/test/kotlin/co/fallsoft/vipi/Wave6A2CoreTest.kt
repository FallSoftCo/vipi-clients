package co.fallsoft.vipi

import co.fallsoft.vipi.chat.DigestCategory
import co.fallsoft.vipi.chat.JumpBackAnchor
import co.fallsoft.vipi.chat.JumpBackAnchorPolicy
import co.fallsoft.vipi.chat.JumpBackSource
import co.fallsoft.vipi.chat.PeerTimezoneCalculator
import co.fallsoft.vipi.chat.PeerTimezoneHint
import co.fallsoft.vipi.chat.ReminderPreset
import co.fallsoft.vipi.chat.ReminderScheduleCalculator
import co.fallsoft.vipi.chat.SavedMessageRecord
import co.fallsoft.vipi.chat.SavedMessageWorkName
import co.fallsoft.vipi.chat.UnreadDigestBuilder
import co.fallsoft.vipi.chat.UnreadDigestMessage
import co.fallsoft.vipi.media.VoicePlaybackResumePolicy
import co.fallsoft.vipi.media.VoiceTimelineSlot
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave6A2CoreTest {
    @Test
    fun peerTimezoneHintWireJsonMatchesIosContractAndRejectsMalformedPayloads() {
        val active = PeerTimezoneHint(version = 1, revision = 1_760_000_000_123L, tz = "Asia/Tokyo")
        assertEquals(
            """{"version":1,"revision":1760000000123,"tz":"Asia/Tokyo"}""",
            active.encodeJson(),
        )
        assertFalse(active.isCleared)
        assertEquals("on|Asia/Tokyo", active.fingerprint)
        assertEquals(active, PeerTimezoneHint.parseJson(active.encodeJson()))

        // Revision-bumped opt-out tombstone matches exact wire format ("tz":null)
        val tombstone = PeerTimezoneHint(version = 1, revision = 1_760_000_000_999L, tz = null)
        assertEquals(
            """{"version":1,"revision":1760000000999,"tz":null}""",
            tombstone.encodeJson(),
        )
        assertTrue(tombstone.isCleared)
        assertEquals("off", tombstone.fingerprint)
        assertEquals(tombstone, PeerTimezoneHint.parseJson(tombstone.encodeJson()))

        // Fault tolerance: extra unknown fields are ignored cleanly
        val withExtras =
            PeerTimezoneHint.parseJson(
                """{"version":1,"revision":42,"tz":"America/New_York","future_obj":{"a":[1,2]},"flag":true}"""
            )
        assertEquals(PeerTimezoneHint(1, 42L, "America/New_York"), withExtras)

        // Fault tolerance: bad version, non-positive revision, invalid tz, wrong types -> null
        assertNull(PeerTimezoneHint.parseJson("""{"version":2,"revision":42,"tz":"Asia/Tokyo"}"""))
        assertNull(PeerTimezoneHint.parseJson("""{"version":1,"revision":0,"tz":"Asia/Tokyo"}"""))
        assertNull(PeerTimezoneHint.parseJson("""{"version":1,"revision":-5,"tz":"Asia/Tokyo"}"""))
        assertNull(
            PeerTimezoneHint.parseJson("""{"version":1,"revision":42,"tz":"Mars/Olympus"}""")
        )
        assertNull(PeerTimezoneHint.parseJson("""{"version":1,"revision":42,"tz":""}"""))
        assertNull(PeerTimezoneHint.parseJson("""{"version":1,"revision":42,"tz":12345}"""))
        assertNull(PeerTimezoneHint.parseJson("""{"version":1,"revision":"42","tz":"UTC"}"""))
        assertNull(PeerTimezoneHint.parseJson("""not-json"""))
        assertNull(PeerTimezoneHint.parseJson("""[]"""))
    }

    @Test
    fun peerTimezoneCalculatorEnforcesTwoHourThresholdAndQuietHoursBoundaries() {
        val localZone = ZoneId.of("America/New_York") // UTC-5 in Jan 2026
        val tokyoHint =
            PeerTimezoneHint(version = 1, revision = 100L, tz = "Asia/Tokyo") // UTC+9 (+14h)
        val chicagoHint =
            PeerTimezoneHint(version = 1, revision = 100L, tz = "America/Chicago") // UTC-6 (-1h)
        val denverHint =
            PeerTimezoneHint(
                version = 1,
                revision = 100L,
                tz = "America/Denver",
            ) // UTC-7 (-2h exact)
        val stJohnsHint =
            PeerTimezoneHint(
                version = 1,
                revision = 100L,
                tz = "America/St_Johns",
            ) // UTC-3:30 (+1.5h)
        val clearedHint = PeerTimezoneHint(version = 1, revision = 101L, tz = null)

        // 2026-01-15 09:40 EST -> 23:40 JST (11:40 PM for Maya, quiet hours)
        val instantMs =
            LocalDateTime.of(2026, 1, 15, 9, 40).atZone(localZone).toInstant().toEpochMilli()

        // < 2h offsets (0h, 1h, 1.5h) and tombstones must stay hidden
        assertNull(
            PeerTimezoneCalculator.compute(
                PeerTimezoneHint(1, 100L, "America/New_York"),
                "Maya",
                instantMs,
                localZone,
            )
        )
        assertNull(PeerTimezoneCalculator.compute(chicagoHint, "Maya", instantMs, localZone))
        assertNull(PeerTimezoneCalculator.compute(stJohnsHint, "Maya", instantMs, localZone))
        assertNull(PeerTimezoneCalculator.compute(clearedHint, "Maya", instantMs, localZone))
        assertNull(PeerTimezoneCalculator.compute(null, "Maya", instantMs, localZone))

        // Exact 2h delta (7200s) qualifies
        val denver =
            PeerTimezoneCalculator.compute(
                denverHint,
                "Maya",
                instantMs,
                localZone,
                Locale.US,
                is24Hour = false,
            )
        assertNotNull(denver)
        assertEquals(7_200, denver!!.offsetDeltaSeconds)
        assertEquals("7:40 AM for Maya", denver.labelForPeer)
        assertFalse(denver.isPeerQuietHours)

        // Tokyo +14h at 11:40 PM -> quiet hours true, formatted cleanly in 12h and 24h
        val tokyo12 =
            PeerTimezoneCalculator.compute(
                tokyoHint,
                "Maya",
                instantMs,
                localZone,
                Locale.US,
                is24Hour = false,
            )!!
        assertEquals("11:40 PM", tokyo12.formattedTime)
        assertEquals("11:40 PM for Maya", tokyo12.labelForPeer)
        assertEquals(14 * 3_600, tokyo12.offsetDeltaSeconds)
        assertTrue(tokyo12.isPeerQuietHours)

        val tokyo24 =
            PeerTimezoneCalculator.compute(
                tokyoHint,
                "Maya",
                instantMs,
                localZone,
                Locale.US,
                is24Hour = true,
            )!!
        assertEquals("23:40 for Maya", tokyo24.labelForPeer)

        val tokyoJa =
            PeerTimezoneCalculator.compute(
                tokyoHint,
                "マヤ",
                instantMs,
                localZone,
                Locale.JAPANESE,
                is24Hour = true,
            )!!
        assertEquals("23:40（マヤ）", tokyoJa.labelForPeer)

        val tokyoEs =
            PeerTimezoneCalculator.compute(
                tokyoHint,
                "Maya",
                instantMs,
                localZone,
                Locale.forLanguageTag("es-MX"),
                is24Hour = true,
            )!!
        assertEquals("23:40 para Maya", tokyoEs.labelForPeer)

        // Quiet hour exact boundaries: 21:59 false, 22:00 true, 00:00 true, 06:59 true, 07:00 false
        assertFalse(PeerTimezoneCalculator.isQuietHour(21))
        assertTrue(PeerTimezoneCalculator.isQuietHour(22))
        assertTrue(PeerTimezoneCalculator.isQuietHour(23))
        assertTrue(PeerTimezoneCalculator.isQuietHour(0))
        assertTrue(PeerTimezoneCalculator.isQuietHour(6))
        assertFalse(PeerTimezoneCalculator.isQuietHour(7))
        assertFalse(PeerTimezoneCalculator.isQuietHour(15))
    }

    @Test
    fun unreadDigestBuilderEnforcesMinimumThresholdAndExtractsDeterministicJumpTargets() {
        // 14 incoming messages -> null
        val fourteen =
            (1..14).map { i ->
                UnreadDigestMessage(messageId = "m-$i", text = "Hello $i", isOutgoing = false)
            }
        assertNull(UnreadDigestBuilder.build(fourteen))

        // 14 incoming + 5 outgoing -> still < 15 incoming -> null
        val mixedTooSmall =
            fourteen +
                (15..19).map { i ->
                    UnreadDigestMessage(messageId = "out-$i", text = "Mine $i", isOutgoing = true)
                }
        assertNull(UnreadDigestBuilder.build(mixedTooSmall))

        // 16 incoming messages across all 4 highlight categories + 1 outgoing ignored
        val burst =
            listOf(
                UnreadDigestMessage("m-1", "Hey everyone!", isOutgoing = false),
                UnreadDigestMessage(
                    "m-2",
                    "Agree with you!",
                    isOutgoing = false,
                    isReplyToYou = true,
                ),
                UnreadDigestMessage(
                    "m-3",
                    "Listen to https://open.spotify.com/track/abc123",
                    isOutgoing = false,
                ),
                UnreadDigestMessage("m-4", "Photo from dinner", isOutgoing = false, photoCount = 2),
                UnreadDigestMessage("m-5", "Voice note", isOutgoing = false, voiceNoteCount = 1),
                UnreadDigestMessage(
                    "m-6",
                    "My own reply",
                    isOutgoing = true,
                    isReplyToYou = true,
                    photoCount = 1,
                ),
                UnreadDigestMessage(
                    "m-7",
                    "Meet here https://maps.google.com/?q=Shibuya",
                    isOutgoing = false,
                ),
                UnreadDigestMessage("m-8", "Second reply", isOutgoing = false, isReplyToYou = true),
                UnreadDigestMessage("m-9", "Another photo", isOutgoing = false, photoCount = 1),
                UnreadDigestMessage(
                    "m-10",
                    "Another voice",
                    isOutgoing = false,
                    voiceNoteCount = 1,
                ),
                UnreadDigestMessage(
                    "m-11",
                    "Watch https://youtu.be/dQw4w9WgXcQ",
                    isOutgoing = false,
                ),
                UnreadDigestMessage("m-12", "Plain chat 1", isOutgoing = false),
                UnreadDigestMessage("m-13", "Plain chat 2", isOutgoing = false),
                UnreadDigestMessage("m-14", "Plain chat 3", isOutgoing = false),
                UnreadDigestMessage("m-15", "Plain chat 4", isOutgoing = false),
                UnreadDigestMessage("m-16", "Plain chat 5", isOutgoing = false),
                UnreadDigestMessage("m-17", "Plain chat 6", isOutgoing = false),
            )

        val digest = UnreadDigestBuilder.build(burst)
        assertNotNull(digest)
        assertEquals(16, digest!!.totalUnread)
        assertEquals("m-1", digest.firstUnreadMessageId)
        assertTrue(digest.hasHighlights)
        assertEquals(4, digest.rows.size)

        val byCategory = digest.rows.associateBy { it.category }
        assertEquals(2, byCategory[DigestCategory.REPLIES_TO_YOU]?.count)
        assertEquals("m-2", byCategory[DigestCategory.REPLIES_TO_YOU]?.firstMessageId)

        assertEquals(3, byCategory[DigestCategory.LINKS_AND_PLACES]?.count)
        assertEquals("m-3", byCategory[DigestCategory.LINKS_AND_PLACES]?.firstMessageId)
        assertEquals("Spotify", byCategory[DigestCategory.LINKS_AND_PLACES]?.previewHint)

        assertEquals(3, byCategory[DigestCategory.PHOTOS]?.count)
        assertEquals("m-4", byCategory[DigestCategory.PHOTOS]?.firstMessageId)

        assertEquals(2, byCategory[DigestCategory.VOICE_NOTES]?.count)
        assertEquals("m-5", byCategory[DigestCategory.VOICE_NOTES]?.firstMessageId)

        // 15 plain-text-only incoming messages -> valid digest with empty rows (still jumpable to
        // first unread)
        val plainFifteen =
            (1..15).map { i ->
                UnreadDigestMessage(messageId = "p-$i", text = "Message $i", isOutgoing = false)
            }
        val plainDigest = UnreadDigestBuilder.build(plainFifteen)!!
        assertEquals(15, plainDigest.totalUnread)
        assertEquals("p-1", plainDigest.firstUnreadMessageId)
        assertFalse(plainDigest.hasHighlights)
        assertTrue(plainDigest.rows.isEmpty())
    }

    @Test
    fun jumpBackAnchorPolicyPreservesOriginAcrossChainedJumpsAndClearsOnReturn() {
        // Self-jump produces no anchor
        assertNull(
            JumpBackAnchorPolicy.recordJump(
                current = null,
                returnMessageID = "m-50",
                targetMessageID = "m-50",
            )
        )

        // First jump from m-50 to m-12 captures return anchor m-50
        val first =
            JumpBackAnchorPolicy.recordJump(
                current = null,
                returnMessageID = "m-50",
                targetMessageID = "m-12",
                source = JumpBackSource.QUOTE_REPLY,
                nowMs = 1_000L,
            )
        assertNotNull(first)
        assertEquals("m-50", first!!.returnMessageID)
        assertEquals("m-12", first.targetMessageID)
        assertEquals(JumpBackAnchor.DEFAULT_LABEL, first.label)

        // Chained jump from m-12 to m-3 preserves original return anchor m-50
        val chained =
            JumpBackAnchorPolicy.recordJump(
                current = first,
                returnMessageID = "m-12",
                targetMessageID = "m-3",
                source = JumpBackSource.SEARCH,
                nowMs = 2_000L,
            )
        assertNotNull(chained)
        assertEquals("m-50", chained!!.returnMessageID)
        assertEquals("m-3", chained.targetMessageID)

        // Jumping directly back onto m-50 clears the anchor
        assertNull(
            JumpBackAnchorPolicy.recordJump(
                current = chained,
                returnMessageID = "m-3",
                targetMessageID = "m-50",
            )
        )

        // Manual scroll auto-clear when anchor becomes visible or scrolled to latest matching
        // anchor
        assertFalse(
            JumpBackAnchorPolicy.shouldClearOnScroll(
                anchor = chained,
                visibleMessageIds = setOf("m-10", "m-11"),
                isAtLatest = false,
                latestMessageId = "m-50",
            )
        )
        assertTrue(
            JumpBackAnchorPolicy.shouldClearOnScroll(
                anchor = chained,
                visibleMessageIds = setOf("m-49", "m-50"),
                isAtLatest = false,
                latestMessageId = "m-55",
            )
        )
        assertTrue(
            JumpBackAnchorPolicy.shouldClearOnScroll(
                anchor = chained,
                visibleMessageIds = setOf("m-48"),
                isAtLatest = true,
                latestMessageId = "m-50",
            )
        )
    }

    @Test
    fun savedMessageModelRoundTripsAndComputesDeterministicReminderTimes() {
        val excerpt =
            SavedMessageRecord.truncateExcerpt(
                "Line 1\n\t\"Quoted\" \\ path  " + "x".repeat(300),
                40,
            )
        assertTrue(excerpt.length <= 40)
        assertTrue(excerpt.endsWith("…"))
        assertFalse('\n' in excerpt)

        val record =
            SavedMessageRecord(
                conversationKey = "direct:peer-1",
                messageId = "msg-1",
                senderId = "peer-1",
                excerpt = "Meet at \"Shibuya\" \\ station",
                messageTimestampMs = 1_700_000_000_000L,
                savedAtMs = 1_700_000_050_000L,
                bookmarked = true,
                reminderAtMs = 1_700_003_600_000L,
            )
        val encoded = record.encodeJson()
        assertEquals(record, SavedMessageRecord.parseJson(encoded))
        assertEquals("direct:peer-1/msg-1", record.storageKey)
        assertEquals(
            "vipi-message-reminder-direct:peer-1-msg-1",
            SavedMessageWorkName.uniqueWorkName("direct:peer-1", "msg-1"),
        )
        assertEquals(
            "vipi-message-reminder-conv-direct:peer-1",
            SavedMessageWorkName.conversationTag("direct:peer-1"),
        )

        val zone = ZoneId.of("America/New_York")
        val afternoon =
            LocalDateTime.of(2026, 5, 10, 14, 30).atZone(zone).toInstant().toEpochMilli()
        assertEquals(
            afternoon + 3_600_000L,
            ReminderScheduleCalculator.computeTriggerEpochMs(
                ReminderPreset.IN_ONE_HOUR,
                afternoon,
                zone,
            ),
        )
        assertEquals(
            LocalDateTime.of(2026, 5, 10, 20, 0).atZone(zone).toInstant().toEpochMilli(),
            ReminderScheduleCalculator.computeTriggerEpochMs(
                ReminderPreset.TONIGHT,
                afternoon,
                zone,
            ),
        )
        assertEquals(
            LocalDateTime.of(2026, 5, 11, 9, 0).atZone(zone).toInstant().toEpochMilli(),
            ReminderScheduleCalculator.computeTriggerEpochMs(
                ReminderPreset.TOMORROW_MORNING,
                afternoon,
                zone,
            ),
        )

        // After 8 PM -> TONIGHT rolls cleanly to tomorrow 8 PM
        val lateEvening =
            LocalDateTime.of(2026, 5, 10, 21, 15).atZone(zone).toInstant().toEpochMilli()
        assertEquals(
            LocalDateTime.of(2026, 5, 11, 20, 0).atZone(zone).toInstant().toEpochMilli(),
            ReminderScheduleCalculator.computeTriggerEpochMs(
                ReminderPreset.TONIGHT,
                lateEvening,
                zone,
            ),
        )
    }

    @Test
    fun voicePlaybackResumePolicyEnforcesFifteenSecondGateAndConsecutiveAutoAdvance() {
        assertFalse(VoicePlaybackResumePolicy.isEligibleDuration(14_999L))
        assertTrue(VoicePlaybackResumePolicy.isEligibleDuration(15_000L))

        assertFalse(VoicePlaybackResumePolicy.shouldPersistPosition(5_000L, 14_000L))
        assertFalse(VoicePlaybackResumePolicy.shouldPersistPosition(999L, 30_000L))
        assertTrue(VoicePlaybackResumePolicy.shouldPersistPosition(1_000L, 30_000L))
        assertTrue(VoicePlaybackResumePolicy.shouldPersistPosition(28_499L, 30_000L))
        assertFalse(VoicePlaybackResumePolicy.shouldPersistPosition(28_500L, 30_000L))
        assertEquals(12_000L, VoicePlaybackResumePolicy.sanitizeRestoredPosition(12_000L, 30_000L))
        assertEquals(0L, VoicePlaybackResumePolicy.sanitizeRestoredPosition(29_000L, 30_000L))

        val timeline =
            listOf(
                VoiceTimelineSlot("v1", "att-1", isVoiceNote = true),
                VoiceTimelineSlot("v2", "att-2", isVoiceNote = true),
                VoiceTimelineSlot("t1", null, isVoiceNote = false),
                VoiceTimelineSlot("v3", "att-3", isVoiceNote = true),
            )
        assertEquals(
            "v2",
            VoicePlaybackResumePolicy.resolveNextConsecutiveVoiceMessageId(timeline, "v1"),
        )
        // Separated by text message t1 -> do not jump across non-voice message
        assertNull(VoicePlaybackResumePolicy.resolveNextConsecutiveVoiceMessageId(timeline, "v2"))
        // End of timeline -> null
        assertNull(VoicePlaybackResumePolicy.resolveNextConsecutiveVoiceMessageId(timeline, "v3"))
    }
}
