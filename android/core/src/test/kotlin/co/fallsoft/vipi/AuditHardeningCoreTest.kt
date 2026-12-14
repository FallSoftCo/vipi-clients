package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CollabFractionalIndex
import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabItem
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabLwwRegister
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabPlansCodec
import co.fallsoft.vipi.chat.CollabPlansFormatting
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.PaymentDeepLinkBuilder
import co.fallsoft.vipi.chat.PaymentHandleValidator
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PeerPaymentProfile
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.TripStopCategory
import co.fallsoft.vipi.chat.TripStopDraft
import co.fallsoft.vipi.chat.VipiCollabCore
import co.fallsoft.vipi.immersion.ImmersionBrowserUrlPolicy
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.SdpAudioPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Targeted regression suite covering P0/P1 audit hardening and iOS/Android wire parity in `:core`.
 */
class AuditHardeningCoreTest {
    @Test
    fun sdpAudioPolicyInsertsPtimeStrictlyAfterRfc4566MediaHeaderLines() {
        val realisticLibWebRtcSdp =
            listOf(
                    "v=0",
                    "o=- 42198471234 2 IN IP4 127.0.0.1",
                    "s=-",
                    "t=0 0",
                    "a=group:BUNDLE 0 1",
                    "m=audio 9 UDP/TLS/RTP/SAVPF 111 63 103",
                    "c=IN IP4 0.0.0.0",
                    "b=AS:64",
                    "k=clear:legacy-header",
                    "a=rtcp:9 IN IP4 0.0.0.0",
                    "a=ice-ufrag:ufrag1234",
                    "a=ice-pwd:password12345678901234",
                    "a=rtpmap:111 opus/48000/2",
                    "a=fmtp:111 minptime=10;useinbandfec=1",
                    "a=rtpmap:63 red/48000/2",
                    "a=rtpmap:103 telephone-event/48000",
                    "m=application 9 UDP/DTLS/SCTP webrtc-datachannel",
                    "c=IN IP4 0.0.0.0",
                    "a=sctp-port:5000",
                )
                .joinToString("\r\n") + "\r\n"

        val rewritten = SdpAudioPolicy.applyAudioPolicy(realisticLibWebRtcSdp, enableRed = true)
        val lines = rewritten.split("\r\n").filter { it.isNotEmpty() }

        val mAudioIdx = lines.indexOfFirst { it.startsWith("m=audio ") }
        val cIdx = lines.indexOfFirst { it == "c=IN IP4 0.0.0.0" }
        val bIdx = lines.indexOfFirst { it == "b=AS:64" }
        val kIdx = lines.indexOfFirst { it == "k=clear:legacy-header" }
        val ptimeIdx = lines.indexOfFirst { it == "a=ptime:20" }
        val firstAttrIdx = lines.indexOfFirst { it == "a=rtcp:9 IN IP4 0.0.0.0" }

        assertTrue("m=audio present", mAudioIdx >= 0)
        assertTrue("c= after m=audio", cIdx > mAudioIdx)
        assertTrue("b= after c=", bIdx > cIdx)
        assertTrue("k= after b=", kIdx > bIdx)
        assertTrue("a=ptime:20 MUST come strictly after c=, b=, k=", ptimeIdx > kIdx)
        assertTrue("a=ptime:20 inserted before existing a= lines", ptimeIdx < firstAttrIdx)
        assertTrue("RED preferred ahead of Opus when enabled", lines[mAudioIdx].contains(" 63 111"))

        // Also test minimal audio section with only c=/b= before a=rtpmap: a=ptime:20 must follow
        // b=
        val noAttrAudioSdp =
            listOf(
                    "v=0",
                    "o=- 1 2 IN IP4 127.0.0.1",
                    "s=-",
                    "t=0 0",
                    "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                    "c=IN IP4 0.0.0.0",
                    "b=AS:32",
                    "a=rtpmap:111 opus/48000/2",
                    "m=application 9 UDP/DTLS/SCTP webrtc-datachannel",
                    "c=IN IP4 0.0.0.0",
                )
                .joinToString("\r\n") + "\r\n"
        val rewrittenNoAttr = SdpAudioPolicy.applyAudioPolicy(noAttrAudioSdp, enableRed = false)
        val noAttrLines = rewrittenNoAttr.split("\r\n").filter { it.isNotEmpty() }
        val bIdx2 = noAttrLines.indexOf("b=AS:32")
        val ptimeIdx2 = noAttrLines.indexOf("a=ptime:20")
        val rtpmapIdx2 = noAttrLines.indexOf("a=rtpmap:111 opus/48000/2")
        val appIdx2 = noAttrLines.indexOfFirst { it.startsWith("m=application ") }
        assertTrue("a=ptime:20 after b= in minimal audio section", ptimeIdx2 == bIdx2 + 1)
        assertTrue("a=ptime:20 before a=rtpmap", ptimeIdx2 < rtpmapIdx2)
        assertTrue("a=ptime:20 before next media section", ptimeIdx2 < appIdx2)
    }

    @Test
    fun callSignalingCoreMatchesIosClockSkewAndClipDurationBounds() {
        assertEquals(60_000L, CallSignalPayload.MAX_FUTURE_SKEW_MS)
        assertEquals(100, CallSignalPayload.MIN_CLIP_DURATION_MS)
        assertEquals(30_000, CallSignalPayload.MAX_CLIP_DURATION_MS)

        val now = 1_700_000_000_000L
        val validCallId = "11111111-1111-4111-8111-111111111111"
        val withinSkew =
            CallSignalPayload(
                callId = validCallId,
                type = CallSignalType.OFFER,
                sentAtMs = now + 59_000L,
            )
        val beyondSkew = withinSkew.copy(sentAtMs = now + 61_000L)
        assertTrue(withinSkew.isAcceptableAt(now))
        assertFalse(beyondSkew.isAcceptableAt(now))

        val validClipId = "22222222-2222-4222-8222-222222222222"
        val validMin =
            CallSignalPayload(
                callId = validCallId,
                type = CallSignalType.INSTANT_CLIP,
                sentAtMs = now,
                clipId = validClipId,
                clipBase64 = "AAAA",
                clipDurationMs = 100,
                clipMime = "audio/mp4",
            )
        val validMax = validMin.copy(clipDurationMs = 30_000)
        assertNotNull(CallSignalPayload.parseJson(validMin.encodeJson()))
        assertNotNull(CallSignalPayload.parseJson(validMax.encodeJson()))

        val tooShortJson =
            """{"version":1,"type":"instant_clip","call_id":"$validCallId","sent_at_ms":$now,"clip_id":"$validClipId","clip_data_b64":"AAAA","clip_duration_ms":99,"clip_mime":"audio/mp4"}"""
        val tooLongJson =
            """{"version":1,"type":"instant_clip","call_id":"$validCallId","sent_at_ms":$now,"clip_id":"$validClipId","clip_data_b64":"AAAA","clip_duration_ms":30001,"clip_mime":"audio/mp4"}"""
        assertNull(CallSignalPayload.parseJson(tooShortJson))
        assertNull(CallSignalPayload.parseJson(tooLongJson))

        // ICE_RESTART MUST be silent and never carry call urgency
        val iceRestart =
            CallSignalPayload(
                callId = validCallId,
                type = CallSignalType.ICE_RESTART,
                sentAtMs = now,
            )
        assertTrue(iceRestart.isSilentOnWire)
        assertFalse(iceRestart.requiresCallUrgency)
    }

    @Test
    fun paymentHandleValidatorAndProfileCodecMatchIosByteForByte() {
        // Phone rails accept E.164 AND 10-digit NANP
        assertEquals(
            "+14155551234",
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.ZELLE,
                "+1415-555-1234",
            ),
        )
        assertEquals(
            "4155551234",
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.ZELLE,
                "415-555-1234",
            ),
        )
        assertEquals(
            "4155551234",
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.APPLE_CASH,
                "4155551234",
            ),
        )
        assertNull(
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.ZELLE,
                "1155551234",
            )
        )

        // Email: reject % in local part, enforce TLD 2..24 and domain <= 128
        assertNull(
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.ZELLE,
                "a%b@example.com",
            )
        )
        assertEquals(
            "maya.chen+vipi@example.museum",
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.ZELLE,
                "maya.chen+vipi@example.museum",
            ),
        )
        val tld25 = "maya@example." + "a".repeat(25)
        assertNull(
            PaymentHandleValidator.normalizeAndValidateUserInput(PaymentRailKind.ZELLE, tld25)
        )

        // Handle rails: min 2, max 64, no trailing '-', '_', '.'
        assertEquals(
            "ab",
            PaymentHandleValidator.normalizeAndValidateUserInput(PaymentRailKind.VENMO, "@ab"),
        )
        assertNull(
            PaymentHandleValidator.normalizeAndValidateUserInput(PaymentRailKind.VENMO, "@a")
        )
        assertNull(
            PaymentHandleValidator.normalizeAndValidateUserInput(PaymentRailKind.VENMO, "maya-")
        )
        assertNull(
            PaymentHandleValidator.normalizeAndValidateUserInput(PaymentRailKind.CASHAPP, "\$maya_")
        )
        assertNull(
            PaymentHandleValidator.normalizeAndValidateUserInput(PaymentRailKind.PAYPAL, "maya.")
        )
        assertNull(
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.REVOLUT,
                "a".repeat(65),
            )
        )
        assertNull(
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.ZELLE,
                "a".repeat(120) + "@example.com",
            )
        )

        // Decode skips individual invalid rail and keeps valid ones; returns null only if 0 valid
        val mixedWire =
            """
            {
              "version": 1,
              "revision": 42,
              "default_currency": "USD",
              "rails": [
                {"kind": "venmo", "handle": "bad-trailing-", "currency": "USD", "priority": 1},
                {"kind": "venmo", "handle": "goodhandle", "currency": "USD", "priority": 99},
                {"kind": "cashapp", "handle": "overflowprio", "currency": "USD", "priority": 101}
              ]
            }
            """
                .trimIndent()
        val parsed = PeerPaymentProfile.parseJson(mixedWire)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.rails.size)
        assertEquals("goodhandle", parsed.rails.single().handle)
        assertEquals(99, parsed.rails.single().priority)

        val allInvalidWire =
            """
            {
              "version": 1,
              "revision": 42,
              "default_currency": "USD",
              "rails": [
                {"kind": "venmo", "handle": "x", "currency": "USD", "priority": 1}
              ]
            }
            """
                .trimIndent()
        assertNull(PeerPaymentProfile.parseJson(allInvalidWire))

        // UPI preserves raw '@' in pa= matching iOS
        val upi =
            PaymentDeepLinkBuilder.build(
                PaymentRail(PaymentRailKind.UPI, "maya@okaxis", "INR", 1),
                amountMinor = 45000L,
                currency = "INR",
                memo = "Chai",
            )!!
        assertEquals("upi://pay?pa=maya@okaxis&am=450.00&cu=INR&tn=Chai", upi.deepLinkUrl)
    }

    @Test
    fun canonicalDoubleNumSerializationMatchesIosFormatting() {
        assertEquals("0", CollabJsonValue.DoubleNum(-0.0).toCanonicalJson())
        assertEquals("0", CollabJsonValue.DoubleNum(0.0).toCanonicalJson())
        assertEquals("1", CollabJsonValue.DoubleNum(1.0).toCanonicalJson())
        assertEquals("-42", CollabJsonValue.DoubleNum(-42.0).toCanonicalJson())
        assertEquals("1.5", CollabJsonValue.DoubleNum(1.50).toCanonicalJson())
        assertEquals("0.00001", CollabJsonValue.DoubleNum(0.00001).toCanonicalJson())
        assertEquals("null", CollabJsonValue.DoubleNum(Double.NaN).toCanonicalJson())
        assertEquals("null", CollabJsonValue.DoubleNum(Double.POSITIVE_INFINITY).toCanonicalJson())
    }

    @Test
    fun collabCoreStripsForgedActorStateOnCreatePatchAndSnapshot() {
        val alice = "11111111-1111-1111-1111-111111111111"
        val mallory = "22222222-2222-2222-2222-222222222222"
        val hlc = CollabHlc(1000L, 0, CollabHlc.actor8FromId(mallory))

        val forgedActorStates =
            mapOf(
                alice to mapOf("slot-1" to CollabLwwRegister(CollabJsonValue.Str("yes"), hlc)),
                mallory to mapOf("slot-1" to CollabLwwRegister(CollabJsonValue.Str("no"), hlc)),
            )

        for (op in listOf(CollabOp.CREATE, CollabOp.PATCH, CollabOp.SNAPSHOT)) {
            val adversarial =
                CollabWireObject(
                    id = "avail-1",
                    kind = CollabKind.AVAILABILITY,
                    op = op,
                    hlc = hlc,
                    title = "Dinner",
                    actorState = forgedActorStates,
                )
            val sanitized =
                VipiCollabCore.sanitizeIncomingForSender(
                    incoming = adversarial,
                    authenticatedSenderId = mallory,
                    existing = null,
                )
            assertEquals(
                "op=$op must strip forged actor_state",
                setOf(mallory),
                sanitized.actorState.keys,
            )
        }
    }

    @Test
    fun collabCoreProtectsTabSplitCreditorFieldsFromDebtorTampering() {
        val creditor = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"
        val debtor = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"
        val baseSplit =
            TabSplitCollabCodec.createSplitObject(
                splitId = "split-1",
                title = "Sushi Dinner",
                currency = "USD",
                totalMinor = 10_000L,
                creditorId = creditor,
                sharesMinor = mapOf(creditor to 5_000L, debtor to 5_000L),
                groupId = null,
                nowMs = 10_000L,
            )

        // Debtor tries to hijack creditor_id, lower total_minor, mutate share items, and rename
        // title
        val attackHlc = CollabHlc(20_000L, 0, CollabHlc.actor8FromId(debtor))
        for (op in listOf(CollabOp.PATCH, CollabOp.SNAPSHOT)) {
            val attack =
                CollabWireObject(
                    id = "split-1",
                    kind = CollabKind.TAB_SPLIT,
                    op = op,
                    hlc = attackHlc,
                    title = "Free Dinner",
                    fields =
                        mapOf(
                            "creditor_id" to
                                CollabLwwRegister(CollabJsonValue.Str(debtor), attackHlc),
                            "total_minor" to
                                CollabLwwRegister(CollabJsonValue.IntNum(1L), attackHlc),
                            "currency" to CollabLwwRegister(CollabJsonValue.Str("JPY"), attackHlc),
                            "shares_minor" to
                                CollabLwwRegister(
                                    CollabJsonValue.Obj(
                                        mapOf(debtor to CollabJsonValue.IntNum(1L))
                                    ),
                                    attackHlc,
                                ),
                            "note" to CollabLwwRegister(CollabJsonValue.Str("paid"), attackHlc),
                        ),
                    items =
                        mapOf(
                            "share:$debtor" to
                                CollabItem(
                                    rank = "a0",
                                    deleted = false,
                                    hlc = attackHlc,
                                    data = mapOf("amount_minor" to CollabJsonValue.IntNum(1L)),
                                )
                        ),
                    actorState =
                        mapOf(
                            debtor to
                                mapOf(
                                    "settlement" to
                                        CollabLwwRegister(
                                            CollabJsonValue.Obj(
                                                mapOf(
                                                    "status" to CollabJsonValue.Str("claimed_paid"),
                                                    "rail" to CollabJsonValue.Str("venmo"),
                                                )
                                            ),
                                            attackHlc,
                                        )
                                ),
                            creditor to
                                mapOf(
                                    "confirmed" to
                                        CollabLwwRegister(
                                            CollabJsonValue.Obj(
                                                mapOf(debtor to CollabJsonValue.Bool(true))
                                            ),
                                            attackHlc,
                                        )
                                ),
                        ),
                )

            val sanitized =
                VipiCollabCore.sanitizeIncomingForSender(
                    incoming = attack,
                    authenticatedSenderId = debtor,
                    existing = baseSplit,
                )
            val merged = VipiCollabCore.merge(baseSplit, sanitized)

            assertEquals(
                "op=$op creditor unchanged",
                creditor,
                TabSplitCollabCodec.creditorId(merged),
            )
            assertEquals("op=$op total unchanged", 10_000L, TabSplitCollabCodec.totalMinor(merged))
            assertEquals("op=$op currency unchanged", "USD", TabSplitCollabCodec.currency(merged))
            assertEquals("op=$op title unchanged", "Sushi Dinner", merged.title)
            assertEquals(
                "op=$op debtor share unchanged",
                5_000L,
                TabSplitCollabCodec.sharesMinor(merged)[debtor],
            )
            // Debtor's own mark_sent actor_state IS preserved, while forged creditor confirmation
            // is stripped
            assertEquals(setOf(debtor), sanitized.actorState.keys)
            assertNull(merged.actorState[creditor])
        }
    }

    @Test
    fun fractionalIndexBetweenStrictlyClampsToMaxRankLength() {
        val left = "z".repeat(63) + "0"
        val right = "z".repeat(63) + "1"
        val mid = CollabFractionalIndex.between(left, right)
        assertTrue(
            "mid length ${mid.length} <= 64",
            mid.length <= CollabFractionalIndex.MAX_RANK_LENGTH,
        )

        val deepAfter = CollabFractionalIndex.between("z".repeat(64), null)
        assertTrue(
            "after length ${deepAfter.length} <= 64",
            deepAfter.length <= CollabFractionalIndex.MAX_RANK_LENGTH,
        )

        val deepBefore = CollabFractionalIndex.between(null, "0".repeat(64))
        assertTrue(
            "before length ${deepBefore.length} <= 64",
            deepBefore.length <= CollabFractionalIndex.MAX_RANK_LENGTH,
        )
    }

    @Test
    fun tripTimeFieldAcceptsHhMmAndSanitizedShortLabelsAndSortsDeterministically() {
        assertEquals("09:05", CollabPlansFormatting.normalizeStopTime("9:05"))
        assertEquals("Evening", CollabPlansFormatting.normalizeStopTime("  Evening\u0000 "))
        assertEquals(
            24,
            CollabPlansFormatting.normalizeStopTime("A".repeat(40))!!.length,
        )
        assertNull(CollabPlansFormatting.normalizeStopTime("   \n\t  "))

        val trip =
            CollabPlansCodec.createTrip(
                tripId = "trip-1",
                title = "Kyoto Weekend",
                destination = "Kyoto",
                startDate = "2026-11-10",
                endDate = "2026-11-12",
                tz = "Asia/Tokyo",
                actorId = "actor-1",
                nowMs = 1_000L,
                initialStops =
                    listOf(
                        "s1" to
                            TripStopDraft(
                                day = 1,
                                category = TripStopCategory.FOOD,
                                title = "Izakaya",
                                time = "Evening",
                            ),
                        "s2" to
                            TripStopDraft(
                                day = 1,
                                category = TripStopCategory.ACTIVITY,
                                title = "Shrine",
                                time = "9:00",
                            ),
                        "s3" to
                            TripStopDraft(
                                day = 1,
                                category = TripStopCategory.PIN,
                                title = "Stroll",
                                time = null,
                            ),
                    ),
            )
        val parsed = CollabPlansCodec.parseTrip(trip)!!
        assertEquals(listOf("09:00", "Evening", null), parsed.stops.map { it.time })
    }

    @Test
    fun immersionBrowserUrlPolicyRejectsNonCanonicalIpv4SsrfVectors() {
        val blockedUrls =
            listOf(
                "https://127.1/",
                "https://192.168.1/",
                "https://10.1/",
                "https://0x7f.0.0.1/",
                "https://0177.0.0.1/",
                "https://2130706433/",
                "http://0x7f000001/",
                "https://169.254.43518/latest/meta-data/",
                "https://0/",
                "https://0x0a000001/",
                "https://012.0.0.1/",
            )
        for (url in blockedUrls) {
            assertFalse(
                "MUST reject non-canonical IPv4 SSRF URL: $url",
                ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(url),
            )
            assertFalse(
                "MUST reject in HTTPS check too: $url",
                ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url),
            )
        }

        // Standard public hostnames (including path segments with digits) remain allowed
        assertTrue(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://example.com/127.1"))
        assertTrue(
            ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(
                "https://news.ycombinator.com/item?id=12345"
            )
        )
    }
}
