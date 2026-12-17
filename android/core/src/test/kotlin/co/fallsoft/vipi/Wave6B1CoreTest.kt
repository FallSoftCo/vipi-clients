package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CallMeAction
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeStateMachine
import co.fallsoft.vipi.chat.CallMeStatus
import co.fallsoft.vipi.chat.CallMeTimingPreset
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
import co.fallsoft.vipi.chat.PaymentHandleValidator
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.PeerPaymentProfile
import co.fallsoft.vipi.chat.ReceiptLayoutParser
import co.fallsoft.vipi.chat.TabSettlementState
import co.fallsoft.vipi.chat.TabSplitCalculator
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabCore
import co.fallsoft.vipi.immersion.OcrLineInput
import co.fallsoft.vipi.immersion.OcrQuad
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave6B1CoreTest {
    private fun ocrLine(
        id: String,
        text: String,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
    ): OcrLineInput =
        OcrLineInput(
            id = id,
            text = text,
            confidence = 0.95f,
            quad = OcrQuad.fromAxisAligned(x1, y1, x2, y2),
        )

    @Test
    fun collabHlcOrdersDeterministicallyAndTicksMonotonically() {
        val h1 = CollabHlc.parse("1765670400000-0001-a1b2c3d4")!!
        val h2 = CollabHlc.parse("1765670400000-0002-00000001")!!
        val h3 = CollabHlc.parse("1765670400000-0002-ffffffff")!!
        val h4 = CollabHlc.parse("1765670400001-0000-00000000")!!

        assertEquals("1765670400000-0001-a1b2c3d4", h1.format())
        assertTrue(h1 < h2)
        assertTrue(h2 < h3)
        assertTrue(h3 < h4)

        // Seq rollover at 9999 bumps epochMs
        val maxSeq = CollabHlc(1000L, 9999, "aaaaaaaa")
        val rolled = CollabHlc.tick(nowMs = 900L, last = maxSeq, actorId = "bbbbbbbb")
        assertEquals(1001L, rolled.epochMs)
        assertEquals(0, rolled.seq)

        // Receive advances strictly past both local and remote
        val adv = CollabHlc.receive(nowMs = 100L, local = h1, remote = h3, actorId = "12345678")
        assertTrue(adv > h1)
        assertTrue(adv > h3)

        // Invalid formats fail fault-tolerantly
        assertNull(CollabHlc.parse("bad-hlc"))
        assertNull(CollabHlc.parse("1765670400000-1-a1b2c3d4"))
        assertNull(CollabHlc.parse("-1-0000-a1b2c3d4"))
    }

    @Test
    fun collabFractionalIndexSubdividesBetweenSiblingsWithoutRenumbering() {
        val r1 = CollabFractionalIndex.between(null, null)
        val r2 = CollabFractionalIndex.between(r1, null)
        val mid = CollabFractionalIndex.between(r1, r2)
        val beforeFirst = CollabFractionalIndex.between(null, r1)

        assertTrue(beforeFirst < r1)
        assertTrue(r1 < mid)
        assertTrue(mid < r2)

        // Tight consecutive subdivision preserves strict ordering
        var lo = "a0"
        val hi = "a1"
        repeat(10) {
            val next = CollabFractionalIndex.between(lo, hi)
            assertTrue("Expected $lo < $next < $hi", lo < next && next < hi)
            lo = next
        }
    }

    @Test
    fun collabCrdtMergeIsCommutativeAssociativeIdempotentWithDeterministicDigest() {
        val objId = UUID.randomUUID().toString()
        val h1 = CollabHlc(1_765_670_400_000L, 1, "aaaa1111")
        val h2 = CollabHlc(1_765_670_400_000L, 2, "bbbb2222")
        val h3 = CollabHlc(1_765_670_405_000L, 0, "cccc3333")

        val base =
            CollabWireObject(
                    id = objId,
                    kind = CollabKind.CHECKLIST,
                    op = CollabOp.CREATE,
                    hlc = h1,
                    title = "Packing list",
                    fields =
                        mapOf("mode" to CollabLwwRegister(CollabJsonValue.Str("checkoff"), h1)),
                    items =
                        mapOf(
                            "i1" to
                                CollabItem(
                                    rank = "a0",
                                    deleted = false,
                                    hlc = h1,
                                    data = mapOf("label" to CollabJsonValue.Str("Passport")),
                                ),
                            "i2" to
                                CollabItem(
                                    rank = "a1",
                                    deleted = false,
                                    hlc = h1,
                                    data = mapOf("label" to CollabJsonValue.Str("Charger")),
                                ),
                        ),
                    actorState =
                        mapOf(
                            "actor-a" to
                                mapOf("i1" to CollabLwwRegister(CollabJsonValue.Bool(true), h1))
                        ),
                )
                .withComputedDigest()

        // Peer B concurrently tombstones i2, updates mode field, and sets own actor state
        val peerB =
            CollabWireObject(
                    id = objId,
                    kind = CollabKind.CHECKLIST,
                    op = CollabOp.PATCH,
                    hlc = h2,
                    title = "Lisbon Packing",
                    fields =
                        mapOf("mode" to CollabLwwRegister(CollabJsonValue.Str("claimable"), h2)),
                    items =
                        mapOf(
                            "i2" to
                                CollabItem(
                                    rank = "a1",
                                    deleted = true,
                                    hlc = h2,
                                    data = mapOf("label" to CollabJsonValue.Str("Charger")),
                                ),
                            "i3" to
                                CollabItem(
                                    rank = CollabFractionalIndex.between("a0", "a1"),
                                    deleted = false,
                                    hlc = h2,
                                    data = mapOf("label" to CollabJsonValue.Str("Adapter")),
                                ),
                        ),
                    actorState =
                        mapOf(
                            "actor-b" to
                                mapOf("i3" to CollabLwwRegister(CollabJsonValue.Str("claimed"), h2))
                        ),
                )
                .withComputedDigest()

        // Peer C adds another item later
        val peerC =
            CollabWireObject(
                    id = objId,
                    kind = CollabKind.CHECKLIST,
                    op = CollabOp.PATCH,
                    hlc = h3,
                    title = "Lisbon Trip Packing",
                    actorState =
                        mapOf(
                            "actor-c" to
                                mapOf("i1" to CollabLwwRegister(CollabJsonValue.Bool(false), h3))
                        ),
                )
                .withComputedDigest()

        val ab = VipiCollabCore.merge(base, peerB)
        val ba = VipiCollabCore.merge(peerB, base)
        assertEquals(ab, ba)
        assertEquals(ab.digest, ba.digest)
        assertEquals(8, ab.digest.length)

        // Associativity
        val abC = VipiCollabCore.merge(ab, peerC)
        val aBc = VipiCollabCore.merge(base, VipiCollabCore.merge(peerB, peerC))
        assertEquals(abC, aBc)
        assertEquals(abC.digest, aBc.digest)

        // Idempotence
        assertEquals(abC, VipiCollabCore.merge(abC, abC))

        // Verify merged semantics: LWW field, tombstoned i2 excluded from liveItems, actor_state
        // preserved
        assertEquals("claimable", abC.fields["mode"]?.value?.asStringOrNull())
        assertEquals("Lisbon Trip Packing", abC.title)
        assertEquals(listOf("i1", "i3"), abC.liveItems().map { it.first })
        assertEquals(true, abC.actorState["actor-a"]?.get("i1")?.value?.asBoolOrNull())
        assertEquals("claimed", abC.actorState["actor-b"]?.get("i3")?.value?.asStringOrNull())
        assertEquals(false, abC.actorState["actor-c"]?.get("i1")?.value?.asBoolOrNull())

        // Wire JSON round-trip preserves exact schema and digest
        val encoded = abC.encodeJson()
        val parsed = CollabWireObject.parseJson(encoded)
        assertNotNull(parsed)
        assertEquals(abC.digest, parsed!!.digest)
        assertEquals(abC.fields, parsed.fields)
        assertEquals(abC.items, parsed.items)
        assertEquals(abC.actorState, parsed.actorState)

        // Unknown version fails fault-tolerantly
        assertNull(CollabWireObject.parseJson(encoded.replace("\"version\":1", "\"version\":99")))
    }

    @Test
    fun collabSanitizeIncomingPatchEnforcesAuthenticatedActorOwnership() {
        val objId = UUID.randomUUID().toString()
        val h = CollabHlc(1_765_670_400_000L, 1, "aaaa1111")
        val forgedPatch =
            CollabWireObject(
                id = objId,
                kind = CollabKind.TAB_SPLIT,
                op = CollabOp.PATCH,
                hlc = h,
                title = "Dinner",
                actorState =
                    mapOf(
                        "attacker" to
                            mapOf(
                                "payment_status" to
                                    CollabLwwRegister(CollabJsonValue.Str("claimed_paid"), h)
                            ),
                        "creditor" to
                            mapOf(
                                "confirmed_attacker" to
                                    CollabLwwRegister(CollabJsonValue.Str("confirmed"), h)
                            ),
                    ),
            )
        // R4-P0-10: PATCH with existing == null must be rejected (no creditor-less stub).
        assertNull(VipiCollabCore.sanitizeIncomingForSender(forgedPatch, "attacker"))

        // Against an existing creditor-owned tab_split, only the sender's own actor_state survives.
        val existing =
            TabSplitCollabCodec.createSplitObject(
                splitId = objId,
                title = "Dinner",
                currency = "USD",
                totalMinor = 5000L,
                creditorId = "creditor",
                sharesMinor = mapOf("creditor" to 2500L, "attacker" to 2500L),
                groupId = null,
                nowMs = 1_765_670_300_000L,
            )
        val sanitized =
            requireNotNull(
                VipiCollabCore.sanitizeIncomingForSender(forgedPatch, "attacker", existing)
            )
        assertEquals(setOf("attacker"), sanitized.actorState.keys)
        assertNull(sanitized.actorState["creditor"])
    }

    @Test
    fun paymentHandleValidatorAcceptsValidHandlesAndBlocksPhishingAndConfusables() {
        // Valid handles across all 11 rails
        assertEquals(
            "maya-chen",
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.VENMO,
                "@maya-chen",
            ),
        )
        assertEquals(
            "mayachen",
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.CASHAPP,
                "\$mayachen",
            ),
        )
        assertEquals(
            "maya.chen",
            PaymentHandleValidator.validateWireHandle(PaymentRailKind.PAYPAL, "maya.chen"),
        )
        assertEquals(
            "mayac",
            PaymentHandleValidator.validateWireHandle(PaymentRailKind.REVOLUT, "mayac"),
        )
        assertEquals(
            "maya-uk",
            PaymentHandleValidator.validateWireHandle(PaymentRailKind.MONZO, "maya-uk"),
        )
        assertEquals(
            "mayawise",
            PaymentHandleValidator.validateWireHandle(PaymentRailKind.WISE, "mayawise"),
        )
        assertEquals(
            "maya.pay@okaxis",
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.UPI,
                "Maya.Pay@okaxis",
            ),
        )
        assertEquals(
            "123e4567-e89b-12d3-a456-426614174000",
            PaymentHandleValidator.validateWireHandle(
                PaymentRailKind.PIX_EVP,
                "123e4567-e89b-12d3-a456-426614174000",
            ),
        )
        assertEquals(
            "maya@example.com",
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.ZELLE,
                "Maya@Example.com",
            ),
        )
        assertEquals(
            "+14155551234",
            PaymentHandleValidator.validateWireHandle(PaymentRailKind.APPLE_CASH, "+14155551234"),
        )
        assertEquals(
            "DE89370400440532013000",
            PaymentHandleValidator.normalizeAndValidateUserInput(
                PaymentRailKind.SEPA_IBAN,
                "DE89 3704 0044 0532 0130 00",
            ),
        )

        // Phishing URLs, query injection, fragments, traversal, whitespace, control chars, Unicode
        // confusables
        val malicious =
            listOf(
                "https://venmo.com/u/maya",
                "venmo://paycharge?txn=pay&recipients=evil",
                "maya?amount=9999",
                "maya#fragment",
                "maya..evil",
                "maya/evil",
                "maya chen",
                "maya\nchen",
                "m\u0430ya-chen", // Cyrillic 'а' confusable
                "maya\u202Echen", // RLO bidi override
                "maya\u200Bchen", // Zero-width space
            )
        for (bad in malicious) {
            assertNull(
                "Expected rejection for $bad",
                PaymentHandleValidator.validateWireHandle(PaymentRailKind.VENMO, bad),
            )
            assertNull(
                "Expected rejection for $bad",
                PaymentHandleValidator.normalizeAndValidateUserInput(PaymentRailKind.VENMO, bad),
            )
        }

        // Invalid IBAN checksum must be rejected
        assertNull(
            PaymentHandleValidator.validateWireHandle(
                PaymentRailKind.SEPA_IBAN,
                "DE89370400440532013001",
            )
        )
        // Non-UUID Pix EVP must be rejected
        assertNull(
            PaymentHandleValidator.validateWireHandle(PaymentRailKind.PIX_EVP, "not-a-uuid-key")
        )
    }

    @Test
    fun paymentDeepLinkBuilderSynthesizesExactDeepLinksAndCopyOnlyPiiRails() {
        val venmo =
            PaymentDeepLinkBuilder.build(
                PaymentRail(PaymentRailKind.VENMO, "maya-chen", "USD", 1),
                amountMinor = 3550L,
                currency = "USD",
                memo = "Dinner at Osteria",
            )!!
        assertFalse(venmo.isCopyOnly)
        assertEquals(
            "venmo://paycharge?txn=pay&recipients=maya-chen&amount=35.50&note=Dinner%20at%20Osteria",
            venmo.deepLinkUrl,
        )

        val cashapp =
            PaymentDeepLinkBuilder.build(
                PaymentRail(PaymentRailKind.CASHAPP, "mayachen", "USD", 1),
                amountMinor = 1200L,
                currency = "USD",
            )!!
        assertEquals("https://cash.app/\$mayachen/12.00", cashapp.deepLinkUrl)

        val paypal =
            PaymentDeepLinkBuilder.build(
                PaymentRail(PaymentRailKind.PAYPAL, "mayachen", "EUR", 1),
                amountMinor = 2500L,
                currency = "EUR",
            )!!
        assertEquals("https://paypal.me/mayachen/25.00EUR", paypal.deepLinkUrl)

        val upi =
            PaymentDeepLinkBuilder.build(
                PaymentRail(PaymentRailKind.UPI, "maya@okaxis", "INR", 1),
                amountMinor = 45000L,
                currency = "INR",
                memo = "Chai",
            )!!
        assertEquals("upi://pay?pa=maya@okaxis&am=450.00&cu=INR&tn=Chai", upi.deepLinkUrl)

        val revolut =
            PaymentDeepLinkBuilder.build(
                PaymentRail(PaymentRailKind.REVOLUT, "mayac", "GBP", 1),
                amountMinor = 1800L,
                currency = "GBP",
            )!!
        assertEquals("https://revolut.me/mayac", revolut.deepLinkUrl)

        val monzo =
            PaymentDeepLinkBuilder.build(
                PaymentRail(PaymentRailKind.MONZO, "mayachen", "GBP", 1),
                amountMinor = 1850L,
                currency = "GBP",
            )!!
        assertEquals("https://monzo.me/mayachen/18.50", monzo.deepLinkUrl)

        val wise =
            PaymentDeepLinkBuilder.build(
                PaymentRail(PaymentRailKind.WISE, "mayachen", "USD", 1),
                amountMinor = 5000L,
                currency = "USD",
            )!!
        assertEquals("https://wise.com/pay/me/mayachen", wise.deepLinkUrl)

        // All 4 PII copy-only rails must NEVER synthesize deep links
        val piiRails =
            listOf(
                PaymentRail(PaymentRailKind.ZELLE, "maya@example.com", "USD", 1),
                PaymentRail(PaymentRailKind.APPLE_CASH, "+14155551234", "USD", 2),
                PaymentRail(PaymentRailKind.SEPA_IBAN, "DE89370400440532013000", "EUR", 3),
                PaymentRail(
                    PaymentRailKind.PIX_EVP,
                    "123e4567-e89b-12d3-a456-426614174000",
                    "BRL",
                    4,
                ),
            )
        for (rail in piiRails) {
            val spec = PaymentDeepLinkBuilder.build(rail, 2500L, rail.currency, "Dinner")!!
            assertTrue("Expected copy-only for ${rail.kind}", spec.isCopyOnly)
            assertNull("Expected null deep link for ${rail.kind}", spec.deepLinkUrl)
            assertEquals(rail.handle, spec.copyText)
            assertTrue(spec.instructionText.contains(rail.kind.displayName))
        }

        // Smart rail intersection promotes debtor's shared rail to index 0
        val ranked =
            PaymentDeepLinkBuilder.rankRailsForDebtor(
                creditorRails =
                    listOf(
                        PaymentRail(PaymentRailKind.VENMO, "maya-chen", "USD", 1),
                        PaymentRail(PaymentRailKind.WISE, "mayachen", "EUR", 2),
                    ),
                debtorRails = listOf(PaymentRail(PaymentRailKind.WISE, "alexwise", "EUR", 1)),
                splitCurrency = "USD",
            )
        assertEquals(PaymentRailKind.WISE, ranked.first().kind)

        // Wire profile round-trip & tombstone
        val profile =
            PeerPaymentProfile(
                revision = 1_765_670_400_000L,
                defaultCurrency = "USD",
                rails = listOf(PaymentRail(PaymentRailKind.VENMO, "maya-chen", "USD", 1)),
            )
        assertEquals(profile, PeerPaymentProfile.parseJson(profile.encodeJson()))

        val tombstone =
            PeerPaymentProfile(
                revision = 1_765_670_500_000L,
                defaultCurrency = "USD",
                rails = emptyList(),
            )
        val parsedTombstone = PeerPaymentProfile.parseJson(tombstone.encodeJson())!!
        assertTrue(parsedTombstone.isCleared)
        assertEquals(1_765_670_500_000L, parsedTombstone.revision)

        // PaymentRequestPayload drops phishing rails on parse
        val splitId = UUID.randomUUID().toString()
        val creditorId = UUID.randomUUID().toString()
        val rawWithBadRail =
            """{"version":1,"split_id":"$splitId","group_id":null,"title":"Lunch","amount_minor":1500,"currency":"USD","memo":"Lunch","creditor_id":"$creditorId","creditor_rails":[{"kind":"venmo","handle":"https://evil.com","currency":"USD","priority":1},{"kind":"venmo","handle":"maya-chen","currency":"USD","priority":2}]}"""
        val parsedReq = PaymentRequestPayload.parseJson(rawWithBadRail)!!
        assertEquals(1, parsedReq.creditorRails.size)
        assertEquals("maya-chen", parsedReq.creditorRails.first().handle)
    }

    @Test
    fun receiptLayoutParserHandlesMultiCurrencyRowClusteringAndProportionalTaxTipPennyMath() {
        // US receipt with separate left/right OCR boxes on slightly jittered y-coords
        val usLines =
            listOf(
                ocrLine("l1", "Osteria Roma", 200f, 40f, 600f, 80f),
                ocrLine("l2", "Cacio e Pepe", 60f, 140f, 480f, 180f),
                ocrLine(
                    "l3",
                    "\$24.00",
                    740f,
                    144f,
                    920f,
                    184f,
                ), // +4px jitter (within 0.55 * 40 = 22)
                ocrLine("l4", "Margherita Pizza", 60f, 210f, 520f, 250f),
                ocrLine("l5", "\$18.00", 740f, 206f, 920f, 246f),
                ocrLine("l6", "Tiramisu", 60f, 280f, 380f, 320f),
                ocrLine("l7", "\$12.00", 740f, 282f, 920f, 322f),
                ocrLine("l8", "SUBTOTAL", 60f, 360f, 340f, 400f),
                ocrLine("l9", "\$54.00", 740f, 360f, 920f, 400f),
                ocrLine("l10", "TAX 8.875%", 60f, 420f, 360f, 460f),
                ocrLine("l11", "\$4.79", 740f, 422f, 920f, 462f),
                ocrLine("l12", "TIP", 60f, 480f, 220f, 520f),
                ocrLine("l13", "\$10.00", 740f, 481f, 920f, 521f),
                ocrLine("l14", "TOTAL", 60f, 550f, 280f, 590f),
                ocrLine("l15", "\$68.79", 740f, 550f, 920f, 590f),
            )
        val parsedUs = ReceiptLayoutParser.parse(usLines)
        assertTrue(parsedUs.isLikelyReceipt)
        assertEquals("USD", parsedUs.currency)
        assertEquals(3, parsedUs.items.size)
        assertEquals(5400L, parsedUs.subtotalMinor)
        assertEquals(479L, parsedUs.taxMinor)
        assertEquals(1000L, parsedUs.tipMinor)
        assertEquals(6879L, parsedUs.totalMinor)
        assertEquals(6879L, parsedUs.computedTotalMinor)

        // Proportional tax + tip distribution with shared dessert & exact penny conservation
        val claims =
            mapOf(
                parsedUs.items[0].id to setOf("alice"), // $24.00
                parsedUs.items[1].id to setOf("bob"), // $18.00
                parsedUs.items[2].id to setOf("alice", "bob", "carol"), // $12.00 / 3 = $4.00 each
            )
        val shares =
            TabSplitCalculator.computeReceiptShares(
                items = parsedUs.items,
                claimsByItemId = claims,
                taxMinor = parsedUs.taxMinor,
                tipMinor = parsedUs.tipMinor,
                serviceMinor = parsedUs.serviceMinor,
            )
        assertEquals(2800L, shares["alice"]!!.itemSubtotalMinor)
        assertEquals(2200L, shares["bob"]!!.itemSubtotalMinor)
        assertEquals(400L, shares["carol"]!!.itemSubtotalMinor)
        assertEquals(parsedUs.taxMinor, shares.values.sumOf { it.taxMinor })
        assertEquals(parsedUs.tipMinor, shares.values.sumOf { it.tipMinor })
        assertEquals(6879L, shares.values.sumOf { it.totalMinor })
        assertTrue(shares["alice"]!!.taxMinor > shares["bob"]!!.taxMinor)
        assertTrue(shares["bob"]!!.taxMinor > shares["carol"]!!.taxMinor)

        // European receipt with decimal commas, IVA & PROPINA
        val euLines =
            listOf(
                ocrLine("e1", "Paella Valenciana", 50f, 100f, 500f, 140f),
                ocrLine("e2", "14,50 €", 720f, 102f, 940f, 142f),
                ocrLine("e3", "Sangria", 50f, 170f, 400f, 210f),
                ocrLine("e4", "8,25 €", 720f, 171f, 940f, 211f),
                ocrLine("e5", "IVA 10%", 50f, 240f, 320f, 280f),
                ocrLine("e6", "2,28 €", 720f, 240f, 940f, 280f),
                ocrLine("e7", "PROPINA", 50f, 300f, 320f, 340f),
                ocrLine("e8", "3,00 €", 720f, 300f, 940f, 340f),
                ocrLine("e9", "TOTAL", 50f, 370f, 300f, 410f),
                ocrLine("e10", "28,03 €", 720f, 370f, 940f, 410f),
            )
        val parsedEu = ReceiptLayoutParser.parse(euLines)
        assertTrue(parsedEu.isLikelyReceipt)
        assertEquals("EUR", parsedEu.currency)
        assertEquals(listOf(1450L, 825L), parsedEu.items.map { it.amountMinor })
        assertEquals(228L, parsedEu.taxMinor)
        assertEquals(300L, parsedEu.tipMinor)
        assertEquals(2803L, parsedEu.totalMinor)

        // Japanese zero-decimal receipt (¥)
        val jpLines =
            listOf(
                ocrLine("j1", "唐揚げ", 50f, 100f, 400f, 140f),
                ocrLine("j2", "¥680", 720f, 100f, 920f, 140f),
                ocrLine("j3", "ラーメン", 50f, 170f, 400f, 210f),
                ocrLine("j4", "¥1,200", 720f, 170f, 920f, 210f),
                ocrLine("j5", "合計 ¥1,880", 50f, 250f, 920f, 290f),
            )
        val parsedJp = ReceiptLayoutParser.parse(jpLines)
        assertTrue(parsedJp.isLikelyReceipt)
        assertEquals("JPY", parsedJp.currency)
        assertEquals(listOf(680L, 1200L), parsedJp.items.map { it.amountMinor })
        assertEquals(1880L, parsedJp.totalMinor)

        // Non-receipt photo (single price or no anchor) must NOT trigger pill
        val streetSign = listOf(ocrLine("s1", "Coffee \$4.50", 100f, 100f, 500f, 150f))
        assertFalse(ReceiptLayoutParser.isLikelyReceipt(streetSign))

        // Equal & weighted penny-balanced math
        val equal3 = TabSplitCalculator.computeEqualShares(10_000L, listOf("a", "b", "c"))
        assertEquals(10_000L, equal3.values.sum())
        assertEquals(3334L, equal3["a"])
        assertEquals(3333L, equal3["b"])
        assertEquals(3333L, equal3["c"])

        val weighted =
            TabSplitCalculator.computeWeightedShares(
                10_001L,
                mapOf("couple" to 2.0, "solo" to 1.0),
            )
        assertEquals(10_001L, weighted.values.sum())
        assertEquals(6667L, weighted["couple"])
        assertEquals(3334L, weighted["solo"])
    }

    @Test
    fun callMeModelsWireRoundTripExpirySnoozeAutoClearAndCooldown() {
        val now = 1_765_670_400_000L
        val casual =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.IN_20_MIN,
                urgency = CallMeUrgency.CASUAL,
                topic = "Quick question about dinner",
                nowMs = now,
            )
        assertTrue(casual.isSilentOnWire)
        assertEquals(CallMeWindow.AFTER_DELAY, casual.window)
        assertEquals(20, casual.delayMin)

        val soon =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.FREE_FOR_30M,
                urgency = CallMeUrgency.SOON,
                topic = "Gate changed to B12",
                nowMs = now,
            )
        assertFalse(soon.isSilentOnWire)
        assertEquals(now + 30L * 60_000L, soon.expiresAtMs)

        // Wire JSON round-trip
        val encoded = soon.encodeJson()
        val parsed = CallMePayload.parseJson(encoded)
        assertEquals(soon, parsed)
        assertTrue(soon.plainTextFallback().contains("Gate changed to B12"))

        // State machine: Active -> Snoozed -> Active again -> Expired
        val active =
            CallMeStateMachine.reduce(
                current = null,
                incoming = soon,
                peerId = "peer-1",
                outgoing = false,
                nowMs = now + 1_000L,
            )!!
        assertEquals(CallMeStatus.ACTIVE, CallMeStateMachine.effectiveStatus(active, now + 1_000L))
        assertTrue(CallMeStateMachine.isBannerVisible(active, now + 1_000L))
        assertTrue(CallMeStateMachine.isInboxBadgeVisible(active, now + 1_000L))
        assertEquals("Wants a call · Soon", CallMeStateMachine.inboxBadgeText(active))

        // Snooze for 10m hides banner during snooze, restores at +11m
        val snoozed = CallMeStateMachine.snooze(active, now + 1_000L, durationMs = 10L * 60_000L)!!
        assertEquals(
            CallMeStatus.SNOOZED,
            CallMeStateMachine.effectiveStatus(snoozed, now + 5L * 60_000L),
        )
        assertFalse(CallMeStateMachine.isBannerVisible(snoozed, now + 5L * 60_000L))
        assertEquals(
            CallMeStatus.ACTIVE,
            CallMeStateMachine.effectiveStatus(snoozed, now + 11L * 60_000L),
        )
        assertTrue(CallMeStateMachine.isBannerVisible(snoozed, now + 11L * 60_000L))

        // Expiry auto-clears banner & inbox badge at expiresAtMs
        assertEquals(
            CallMeStatus.EXPIRED,
            CallMeStateMachine.effectiveStatus(active, soon.expiresAtMs),
        )
        assertFalse(CallMeStateMachine.isBannerVisible(active, soon.expiresAtMs))
        assertFalse(CallMeStateMachine.isInboxBadgeVisible(active, soon.expiresAtMs))

        // Resolve via cancel / resolved / call connected & never resurrect terminal ID
        val cancelPayload = CallMePayload.createFollowUp(soon, CallMeAction.CANCEL)
        assertTrue(cancelPayload.isSilentOnWire)
        val cancelled =
            CallMeStateMachine.reduce(active, cancelPayload, "peer-1", false, now + 2_000L)!!
        assertEquals(CallMeStatus.CANCELLED, cancelled.status)
        val duplicateReq =
            CallMeStateMachine.reduce(cancelled, soon, "peer-1", false, now + 3_000L)!!
        assertEquals(CallMeStatus.CANCELLED, duplicateReq.status)

        val resolvedByCall = CallMeStateMachine.resolveOnCallConnected(active, now + 4_000L)!!
        assertEquals(CallMeStatus.RESOLVED, resolvedByCall.status)

        // Urgent anti-spam 30-minute cooldown
        assertTrue(CallMeStateMachine.canSendUrgent(null, now))
        assertFalse(CallMeStateMachine.canSendUrgent(now, now + 10L * 60_000L))
        assertTrue(CallMeStateMachine.canSendUrgent(now, now + 30L * 60_000L))
    }

    @Test
    fun tabSplitCollabCodecTracksTwoStepSettlementProgress() {
        val splitId = UUID.randomUUID().toString()
        val split =
            TabSplitCollabCodec.createSplitObject(
                splitId = splitId,
                title = "Dinner at Osteria",
                currency = "USD",
                totalMinor = 9000L,
                creditorId = "maya",
                sharesMinor = mapOf("maya" to 3000L, "alex" to 3000L, "sam" to 3000L),
                groupId = UUID.randomUUID().toString(),
                nowMs = 10_000L,
            )
        assertEquals(0 to 2, TabSplitCollabCodec.settlementProgress(split))
        assertEquals(TabSettlementState.OPEN, TabSplitCollabCodec.settlementState(split, "alex"))

        val markSent = TabSplitCollabCodec.buildMarkSentPatch(split, "alex", "venmo", 20_000L)
        val afterMark = VipiCollabCore.merge(split, markSent)
        assertEquals(
            TabSettlementState.CLAIMED_PAID,
            TabSplitCollabCodec.settlementState(afterMark, "alex"),
        )
        assertEquals("venmo", TabSplitCollabCodec.claimedRailWire(afterMark, "alex"))
        assertEquals(0 to 2, TabSplitCollabCodec.settlementProgress(afterMark))

        val confirm = TabSplitCollabCodec.buildConfirmPaidPatch(afterMark, "maya", "alex", 30_000L)
        val afterConfirm = VipiCollabCore.merge(afterMark, confirm)
        assertEquals(
            TabSettlementState.CONFIRMED,
            TabSplitCollabCodec.settlementState(afterConfirm, "alex"),
        )
        assertEquals(1 to 2, TabSplitCollabCodec.settlementProgress(afterConfirm))
        assertNotEquals(split.digest, afterConfirm.digest)
    }
}
