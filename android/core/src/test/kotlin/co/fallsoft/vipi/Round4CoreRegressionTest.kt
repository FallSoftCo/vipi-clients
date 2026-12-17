package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CallMeAction
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeStateMachine
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.CallMeWindow
import co.fallsoft.vipi.chat.CollabFractionalIndex
import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabItem
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabLwwRegister
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.PaymentDeepLinkBuilder
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.TabSplitCalculator
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabCore
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.DfineProposal
import co.fallsoft.vipi.immersion.ImmersionBrowserUrlPolicy
import co.fallsoft.vipi.immersion.OcrCandidate
import co.fallsoft.vipi.immersion.PhotoVisionPipelineCore
import co.fallsoft.vipi.immersion.PhotoVisionVocabRules
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round-4 pure-JVM regression suite covering CRDT, HLC, Payment, Call-Me, Calling, Vision, and URL
 * invariants.
 */
class Round4CoreRegressionTest {

    @Test
    fun suspendRunCatchingRethrowsCancellationAndWrapsNormalErrors() {
        assertThrows(CancellationException::class.java) {
            suspendRunCatching<Unit> { throw CancellationException("cancelled") }
        }
        val failure = suspendRunCatching<Int> { throw IOException("network down") }
        assertTrue(failure.isFailure)
        assertTrue(failure.exceptionOrNull() is IOException)
        assertEquals(42, suspendRunCatching { 42 }.getOrNull())
    }

    @Test
    fun callSignalingMapsHangupAndBusyToCallCancelWhileStayingSilentOnWire() {
        val hangup =
            CallSignalPayload(callId = "call-1", type = CallSignalType.HANGUP, sentAtMs = 1_000L)
        val busy =
            CallSignalPayload(callId = "call-1", type = CallSignalType.BUSY, sentAtMs = 1_000L)
        val offer =
            CallSignalPayload(callId = "call-1", type = CallSignalType.OFFER, sentAtMs = 1_000L)
        val answer =
            CallSignalPayload(callId = "call-1", type = CallSignalType.ANSWER, sentAtMs = 1_000L)

        assertEquals("call_cancel", hangup.transportUrgency)
        assertTrue(hangup.isSilentOnWire)
        assertEquals("call_cancel", busy.transportUrgency)
        assertTrue(busy.isSilentOnWire)
        assertEquals("call", offer.transportUrgency)
        assertFalse(offer.isSilentOnWire)
        assertNull(answer.transportUrgency)
        assertTrue(answer.isSilentOnWire)
    }

    @Test
    fun collabCoreEnforcesPostMergeCapsAndForbidsNonCreditorTabSplitFieldItemWrites() {
        val id = UUID.randomUUID().toString()
        val h1 = CollabHlc(1_765_670_400_000L, 1, "aaaa1111")
        val h2 = CollabHlc(1_765_670_400_001L, 1, "bbbb2222")
        val reg = CollabLwwRegister(CollabJsonValue.Str("v"), h1)

        // Post-merge fields > 128 rejected by mergeOrNull and merge()
        val leftFields = (0 until 100).associate { "f$it" to reg }
        val rightFields = (100 until 130).associate { "f$it" to reg.copy(hlc = h2) }
        val objA =
            CollabWireObject(
                id = id,
                kind = CollabKind.CHECKLIST,
                op = CollabOp.CREATE,
                hlc = h1,
                title = "A",
                fields = leftFields,
            )
        val objB =
            CollabWireObject(
                id = id,
                kind = CollabKind.CHECKLIST,
                op = CollabOp.PATCH,
                hlc = h2,
                title = "A",
                fields = rightFields,
            )
        assertNull(VipiCollabCore.mergeOrNull(objA, objB))
        assertThrows(IllegalArgumentException::class.java) { VipiCollabCore.merge(objA, objB) }

        // Post-merge items > 256 rejected
        val leftItems = (0 until 200).associate { "i$it" to CollabItem("a$it", false, h1) }
        val rightItems = (200 until 260).associate { "i$it" to CollabItem("b$it", false, h2) }
        val itemsA =
            CollabWireObject(
                id = id,
                kind = CollabKind.CHECKLIST,
                op = CollabOp.CREATE,
                hlc = h1,
                title = "I",
                items = leftItems,
            )
        val itemsB =
            CollabWireObject(
                id = id,
                kind = CollabKind.CHECKLIST,
                op = CollabOp.PATCH,
                hlc = h2,
                title = "I",
                items = rightItems,
            )
        assertNull(VipiCollabCore.mergeOrNull(itemsA, itemsB))

        // R4-P0-10: tab_split PATCH when existing == null must return null (no creditor-less stub!)
        val orphanPatch =
            CollabWireObject(
                id = id,
                kind = CollabKind.TAB_SPLIT,
                op = CollabOp.PATCH,
                hlc = h2,
                title = "Evil",
                fields = mapOf("evil" to reg),
                actorState =
                    mapOf(
                        "debtor" to
                            mapOf(
                                "payment_status" to
                                    CollabLwwRegister(CollabJsonValue.Str("claimed_paid"), h2)
                            )
                    ),
            )
        assertNull(VipiCollabCore.sanitizeIncomingForSender(orphanPatch, "debtor", existing = null))

        // R4-P0-9: Non-creditor writes to ANY field or item on tab_split are stripped!
        val split =
            TabSplitCollabCodec.createSplitObject(
                splitId = id,
                title = "Dinner",
                currency = "USD",
                totalMinor = 5_000L,
                creditorId = "creditor",
                sharesMinor = mapOf("creditor" to 2_500L, "debtor" to 2_500L),
                groupId = null,
                nowMs = 1_765_670_400_000L,
            )
        val debtorWrite =
            CollabWireObject(
                id = id,
                kind = CollabKind.TAB_SPLIT,
                op = CollabOp.PATCH,
                hlc = h2,
                title = "Hijacked",
                fields = mapOf("arbitrary_field" to reg.copy(hlc = h2)),
                items = mapOf("arbitrary_item" to CollabItem("a0", false, h2)),
                actorState =
                    mapOf(
                        "debtor" to
                            mapOf(
                                "payment_status" to
                                    CollabLwwRegister(CollabJsonValue.Str("claimed_paid"), h2)
                            )
                    ),
            )
        val sanitized =
            requireNotNull(
                VipiCollabCore.sanitizeIncomingForSender(debtorWrite, "debtor", existing = split)
            )
        assertTrue(
            "Non-creditor must not write any fields on tab_split",
            sanitized.fields.isEmpty(),
        )
        assertTrue("Non-creditor must not write any items on tab_split", sanitized.items.isEmpty())
        assertEquals("Dinner", sanitized.title)
        assertEquals(setOf("debtor"), sanitized.actorState.keys)
    }

    @Test
    fun collabHlcClampsFarFutureDriftAndPreventsLongMaxOverflow() {
        val nowMs = 1_765_670_400_000L
        val poisoned = CollabHlc(Long.MAX_VALUE, CollabHlc.MAX_SEQ, "zzzzzzzz")
        val local = CollabHlc(nowMs, 1, "aaaaaaaa")

        // CollabHlc.receive clamps far-future remote HLC to nowMs + 24h without crashing!
        val received =
            CollabHlc.receive(nowMs = nowMs, local = local, remote = poisoned, actorId = "aaaaaaaa")
        assertEquals(nowMs + CollabHlc.MAX_FUTURE_DRIFT_MS, received.epochMs)
        assertTrue(received.epochMs > nowMs)

        // CollabHlc.tick and receive at Long.MAX_VALUE / MAX_SEQ never wrap to Long.MIN_VALUE!
        val ticked = CollabHlc.tick(nowMs = nowMs, last = poisoned, actorId = "aaaaaaaa")
        assertEquals(Long.MAX_VALUE, ticked.epochMs)
        assertEquals(CollabHlc.MAX_SEQ, ticked.seq)
        val receivedMax =
            CollabHlc.receive(
                nowMs = Long.MAX_VALUE,
                local = poisoned,
                remote = poisoned,
                actorId = "aaaaaaaa",
            )
        assertEquals(Long.MAX_VALUE, receivedMax.epochMs)
        assertEquals(CollabHlc.MAX_SEQ, receivedMax.seq)

        // sanitizeIncomingForSender with nowMs clamps all incoming HLCs to nowMs + 24h!
        val id = UUID.randomUUID().toString()
        val futureObj =
            CollabWireObject(
                id = id,
                kind = CollabKind.CHECKLIST,
                op = CollabOp.CREATE,
                hlc = poisoned,
                title = "Poison",
                fields = mapOf("k" to CollabLwwRegister(CollabJsonValue.Str("x"), poisoned)),
                items = mapOf("i1" to CollabItem("a0", false, poisoned)),
                actorState =
                    mapOf(
                        "alice" to
                            mapOf("v" to CollabLwwRegister(CollabJsonValue.Bool(true), poisoned))
                    ),
            )
        val clamped =
            requireNotNull(
                VipiCollabCore.sanitizeIncomingForSender(
                    futureObj,
                    "alice",
                    existing = null,
                    nowMs = nowMs,
                )
            )
        val expectedMax = nowMs + CollabHlc.MAX_FUTURE_DRIFT_MS
        assertEquals(expectedMax, clamped.hlc.epochMs)
        assertEquals(expectedMax, clamped.fields["k"]!!.hlc.epochMs)
        assertEquals(expectedMax, clamped.items["i1"]!!.hlc.epochMs)
        assertEquals(expectedMax, clamped.actorState["alice"]!!["v"]!!.hlc.epochMs)
    }

    @Test
    fun collabFractionalIndexHandles64CharMaxRankAndJsonCodecEnforcesBounds() {
        val maxZ = "z".repeat(CollabFractionalIndex.MAX_RANK_LENGTH)
        val next = CollabFractionalIndex.between(maxZ, null)
        assertTrue(
            "Rank must stay <= 64 chars",
            next.length <= CollabFractionalIndex.MAX_RANK_LENGTH,
        )
        assertTrue("Rank must remain valid", CollabFractionalIndex.isValidRank(next))
        assertTrue("Rank must NEVER sort before 64-char 'z' predecessor", next >= maxZ)

        // 63 'z's + 'a' still finds a strictly greater 64-char midpoint!
        val almostMax = "z".repeat(63) + "a"
        val mid64 = CollabFractionalIndex.between(almostMax, null)
        assertEquals(64, mid64.length)
        assertTrue(mid64 > almostMax)

        // CollabJsonValue caps string length & out-of-range DoubleNum.asLongOrNull()
        assertNull(CollabJsonValue.DoubleNum(1e25).asLongOrNull())
        assertEquals(42L, CollabJsonValue.DoubleNum(42.0).asLongOrNull())
        val oversizedStr = "\"" + "a".repeat(CollabJsonValue.MAX_STRING_LENGTH + 1) + "\""
        assertNull(CollabJsonValue.parse(oversizedStr))
        val oversizedValObj =
            """{"version":1,"id":"${UUID.randomUUID()}","kind":"checklist","op":"create","hlc":"1000-0000-aaaaaaaa","title":"T","fields":{"k":{"v":"${"x".repeat(CollabWireObject.MAX_VALUE_STRING_LENGTH + 1)}","hlc":"1000-0000-aaaaaaaa"}},"items":{},"actor_state":{},"digest":""}"""
        assertNull(CollabWireObject.parseJson(oversizedValObj))
    }

    @Test
    fun paymentDeepLinkBuilderEnforcesStrictRailCurrencyCompatibilityAndCalculatorBounds() {
        val venmo = PaymentRail(PaymentRailKind.VENMO, "maya-chen", currency = "USD", priority = 1)
        val upi = PaymentRail(PaymentRailKind.UPI, "maya@okaxis", currency = "INR", priority = 2)
        val monzo = PaymentRail(PaymentRailKind.MONZO, "mayachen", currency = "GBP", priority = 3)
        val cashUsd =
            PaymentRail(PaymentRailKind.CASHAPP, "mayachen", currency = "USD", priority = 4)
        val paypal = PaymentRail(PaymentRailKind.PAYPAL, "mayachen", currency = "USD", priority = 5)

        // Currency-mismatch MUST omit prefilled deepLinkUrl (never open Venmo with $50,000 for
        // ₩50,000!)
        val venmoKrw = requireNotNull(PaymentDeepLinkBuilder.build(venmo, 50_000L, "KRW", "BBQ"))
        assertNull(venmoKrw.deepLinkUrl)
        assertTrue(venmoKrw.isCopyOnly)

        val venmoJpy = requireNotNull(PaymentDeepLinkBuilder.build(venmo, 5_000L, "JPY", "Ramen"))
        assertNull(venmoJpy.deepLinkUrl)
        assertTrue(venmoJpy.isCopyOnly)

        val upiUsd = requireNotNull(PaymentDeepLinkBuilder.build(upi, 2_500L, "USD", "Lunch"))
        assertNull(upiUsd.deepLinkUrl)
        assertTrue(upiUsd.isCopyOnly)

        val monzoEur = requireNotNull(PaymentDeepLinkBuilder.build(monzo, 2_500L, "EUR", "Drinks"))
        assertNull(monzoEur.deepLinkUrl)
        assertTrue(monzoEur.isCopyOnly)

        val cashGbpMismatch =
            requireNotNull(PaymentDeepLinkBuilder.build(cashUsd, 2_500L, "GBP", "Tea"))
        assertNull(cashGbpMismatch.deepLinkUrl)
        assertTrue(cashGbpMismatch.isCopyOnly)

        // Matching currencies emit exact prefilled deep links!
        assertNotNull(PaymentDeepLinkBuilder.build(venmo, 2_500L, "USD", "Lunch")!!.deepLinkUrl)
        assertNotNull(PaymentDeepLinkBuilder.build(upi, 25_000L, "INR", "Chai")!!.deepLinkUrl)
        assertNotNull(PaymentDeepLinkBuilder.build(monzo, 2_500L, "GBP", "Pub")!!.deepLinkUrl)
        assertNotNull(PaymentDeepLinkBuilder.build(cashUsd, 2_500L, "USD", "Coffee")!!.deepLinkUrl)
        val paypalEur = requireNotNull(PaymentDeepLinkBuilder.build(paypal, 2_500L, "EUR", "Tapas"))
        assertEquals("https://paypal.me/mayachen/25.00EUR", paypalEur.deepLinkUrl)

        // Amount exceeding MAX_AMOUNT_MINOR rejected
        assertNull(
            PaymentDeepLinkBuilder.build(venmo, PaymentRequestPayload.MAX_AMOUNT_MINOR + 1L, "USD")
        )

        // Ranking promotes currency-compatible rail ahead of incompatible shared rail!
        val ranked =
            PaymentDeepLinkBuilder.rankRailsForDebtor(
                creditorRails = listOf(venmo, monzo),
                debtorRails = listOf(venmo),
                splitCurrency = "GBP",
            )
        assertEquals(PaymentRailKind.MONZO, ranked.first().kind)

        // JPY / USD thousands comma & MAX_AMOUNT_MINOR caps & Infinity weighted shares
        assertEquals(5_000L, TabSplitCalculator.parseMajorInputToMinor("5,000", "JPY"))
        assertEquals(120_000L, TabSplitCalculator.parseMajorInputToMinor("1,200", "USD"))
        assertEquals(1_450L, TabSplitCalculator.parseMajorInputToMinor("14,50", "EUR"))
        assertNull(TabSplitCalculator.parseMajorInputToMinor("999999999999", "USD"))
        assertTrue(
            TabSplitCalculator.computeWeightedShares(
                    1_000L,
                    mapOf("a" to Double.MAX_VALUE, "b" to Double.MAX_VALUE),
                )
                .isEmpty()
        )
        // Receiver TabSplitCollabCodec rejects absurd totalMinor/sharesMinor > MAX_AMOUNT_MINOR
        val absurdSplit =
            TabSplitCollabCodec.createSplitObject(
                splitId = UUID.randomUUID().toString(),
                title = "Huge",
                currency = "USD",
                totalMinor = PaymentRequestPayload.MAX_AMOUNT_MINOR + 100L,
                creditorId = "c",
                sharesMinor = mapOf("c" to PaymentRequestPayload.MAX_AMOUNT_MINOR + 100L),
                groupId = null,
                nowMs = 1_000L,
            )
        assertEquals(0L, TabSplitCollabCodec.totalMinor(absurdSplit))
        assertTrue(TabSplitCollabCodec.sharesMinor(absurdSplit).isEmpty())
    }

    @Test
    fun callMeClampsFarFutureExpiryBrowserOriginLowercasesHostAndVisionGuardsNaN() {
        val nowMs = 1_765_670_400_000L
        val sticky =
            CallMePayload(
                id = UUID.randomUUID().toString(),
                action = CallMeAction.REQUEST,
                urgency = CallMeUrgency.URGENT,
                window = CallMeWindow.WHEN_FREE,
                delayMin = 0,
                expiresAtMs = Long.MAX_VALUE,
                topic = "Forever",
            )
        val reduced =
            requireNotNull(
                CallMeStateMachine.reduce(
                    current = null,
                    incoming = sticky,
                    peerId = "peer-1",
                    outgoing = false,
                    nowMs = nowMs,
                )
            )
        assertEquals(nowMs + CallMePayload.MAX_TTL_MS, reduced.payload.expiresAtMs)

        // Browser origin lowercases mixed-case host
        assertEquals(
            "https://example.com",
            ImmersionBrowserUrlPolicy.originFor("https://Example.COM/article?x=1"),
        )

        // PhotoVisionPipelineCore & PhotoVisionVocabRules never crash on NaN / Infinity
        val nanLogits = FloatArray(4) { Float.NaN }
        val nanBoxes = floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY, 0.5f, 0.5f)
        assertTrue(
            PhotoVisionPipelineCore.decodeDfineProposals(
                    logits = nanLogits,
                    boxes = nanBoxes,
                    dfineLabels = listOf("dog", "cat", "car", "cup"),
                    numQueries = 1,
                    numClasses = 4,
                )
                .isEmpty()
        )
        val nanProposal = DfineProposal(0, "dog", Float.NaN, 0.1f, 0.1f, 0.5f, 0.5f)
        assertNull(
            PhotoVisionPipelineCore.classifyProposal(
                proposal = nanProposal,
                embedding = FloatArray(4) { Float.NaN },
                coreLabels = listOf("dog"),
                coreEmbeddings = floatArrayOf(1f, 0f, 0f, 0f),
                coreIndexByLabel = mapOf("dog" to 0),
                coreToSub = emptyMap(),
                subPackProvider = { null },
                dim = 4,
            )
        )
        val safeBox =
            PhotoVisionVocabRules.toVisionBox(
                Float.NaN,
                Float.NEGATIVE_INFINITY,
                Float.POSITIVE_INFINITY,
                Float.NaN,
            )
        assertTrue(safeBox.x1 in 0..999 && safeBox.x2 in (safeBox.x1 + 1)..1000)
        val filteredOcr =
            PhotoVisionVocabRules.filterOcrCandidates(
                listOf(
                    OcrCandidate("Menu", Float.NaN, 0.1f, 0.5f, 0.3f, confidence = Float.NaN),
                    OcrCandidate("Coffee", 0.1f, 0.1f, 0.5f, 0.3f, confidence = Float.NaN),
                )
            )
        assertEquals(1, filteredOcr.size)
        assertEquals("Coffee", filteredOcr.single().label)
    }
}
