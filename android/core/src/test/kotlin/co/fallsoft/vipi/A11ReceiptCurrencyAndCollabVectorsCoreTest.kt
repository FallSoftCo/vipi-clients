package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabLwwRegister
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.PaymentDeepLinkBuilder
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.ReceiptLayoutParser
import co.fallsoft.vipi.chat.TabSplitCalculator
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabCore
import co.fallsoft.vipi.chat.parseCanonicalUuid
import co.fallsoft.vipi.immersion.NormPoint
import co.fallsoft.vipi.immersion.OcrLineInput
import co.fallsoft.vipi.immersion.OcrQuad
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Canonical cross-platform golden vector assertions for `RC6-A11` loading BOTH
 * `qa/protocol/receipt-currency-vectors-v1.json` and `qa/protocol/wire-vectors-v1.json` directly
 * from disk (zero mirrored hardcoded copies).
 */
class A11ReceiptCurrencyAndCollabVectorsCoreTest {
    private val receiptRoot: CollabJsonValue.Obj by lazy {
        loadFixture("receipt-currency-vectors-v1.json")
    }
    private val wireRoot: CollabJsonValue.Obj by lazy { loadFixture("wire-vectors-v1.json") }

    private fun loadFixture(name: String): CollabJsonValue.Obj {
        val candidates =
            listOf(
                File("../../qa/protocol/$name"),
                File("../qa/protocol/$name"),
                File("qa/protocol/$name"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Missing canonical fixture $name (cwd=${File(".").absolutePath})")
        return requireNotNull(
            CollabJsonValue.parse(file.readText(Charsets.UTF_8)) as? CollabJsonValue.Obj
        ) {
            "Failed to parse $name at ${file.absolutePath}"
        }
    }

    private fun CollabJsonValue.Obj.obj(key: String): CollabJsonValue.Obj =
        requireNotNull(entries[key] as? CollabJsonValue.Obj) { "Missing object '$key'" }

    private fun CollabJsonValue.Obj.arr(key: String): List<CollabJsonValue> =
        requireNotNull(entries[key] as? CollabJsonValue.Arr) { "Missing array '$key'" }.items

    private fun CollabJsonValue.Obj.str(key: String): String =
        requireNotNull(entries[key]?.asStringOrNull()) { "Missing string '$key'" }

    private fun CollabJsonValue.Obj.optStr(key: String): String? = entries[key]?.asStringOrNull()

    private fun CollabJsonValue.Obj.long(key: String): Long =
        requireNotNull(entries[key]?.asLongOrNull()) { "Missing long '$key'" }

    private fun CollabJsonValue.Obj.optLong(key: String): Long? = entries[key]?.asLongOrNull()

    private fun CollabJsonValue.Obj.bool(key: String): Boolean =
        requireNotNull(entries[key]?.asBoolOrNull()) { "Missing bool '$key'" }

    private fun CollabJsonValue.Obj.double(key: String): Double =
        when (val v = entries[key]) {
            is CollabJsonValue.DoubleNum -> v.value
            is CollabJsonValue.IntNum -> v.value.toDouble()
            else -> error("Missing number '$key'")
        }

    private fun parseOcrLine(idx: Int, obj: CollabJsonValue.Obj): OcrLineInput {
        val q = obj.obj("quad")
        fun pt(k: String): NormPoint {
            val p = q.obj(k)
            return NormPoint(p.double("x").toFloat(), p.double("y").toFloat())
        }
        return OcrLineInput(
            id = "l$idx",
            text = obj.str("text"),
            confidence = 1f,
            quad = OcrQuad(pt("top_left"), pt("top_right"), pt("bottom_right"), pt("bottom_left")),
        )
    }

    @Test
    fun receiptCurrencyVectorsMetadataParseFormatAndLayoutMatchGoldenFixture() {
        val constants = receiptRoot.obj("constants")
        assertEquals(PaymentRequestPayload.MAX_AMOUNT_MINOR, constants.long("max_amount_minor"))
        assertEquals(
            TabSplitCalculator.MAX_PARTICIPANTS.toLong(),
            constants.long("max_tab_split_participants"),
        )
        assertEquals(
            constants.arr("zero_decimal_currencies").map { it.asStringOrNull()!! }.toSet(),
            PaymentDeepLinkBuilder.ZERO_DECIMAL_CURRENCIES,
        )
        assertEquals(
            constants.arr("three_decimal_currencies").map { it.asStringOrNull()!! }.toSet(),
            PaymentDeepLinkBuilder.THREE_DECIMAL_CURRENCIES,
        )
        assertTrue("SAR" in PaymentDeepLinkBuilder.SUPPORTED_CURRENCIES)

        val metadata = receiptRoot.arr("currency_metadata")
        assertTrue(metadata.size >= 20)
        for (raw in metadata) {
            val m = raw as CollabJsonValue.Obj
            assertEquals(
                m.str("code"),
                m.long("minor_unit_digits").toInt(),
                PaymentDeepLinkBuilder.minorUnitDigits(m.str("code")),
            )
        }

        val ocrCases = receiptRoot.arr("ocr_price_parse_cases")
        assertTrue(ocrCases.size >= 40)
        for (raw in ocrCases) {
            val c = raw as CollabJsonValue.Obj
            val id = c.str("id")
            val parsed =
                ReceiptLayoutParser.parseRightmostPrice(c.str("input"), c.str("default_currency"))
            val expectedAmt = c.optLong("expected_amount_minor")
            if (expectedAmt == null) {
                assertNull("ocr case=$id expected null", parsed)
            } else {
                assertNotNull("ocr case=$id expected $expectedAmt", parsed)
                assertEquals("ocr case=$id amount", expectedAmt, parsed!!.first)
                assertEquals("ocr case=$id currency", c.str("expected_currency"), parsed.second)
            }
        }

        val userCases = receiptRoot.arr("user_amount_input_cases")
        assertTrue(userCases.size >= 12)
        for (raw in userCases) {
            val c = raw as CollabJsonValue.Obj
            val id = c.str("id")
            assertEquals(
                "user case=$id",
                c.optLong("expected_minor"),
                TabSplitCalculator.parseMajorInputToMinor(c.str("raw"), c.str("currency")),
            )
        }
        // Foreign currency symbols MUST be rejected on manual entry.
        assertNull(TabSplitCalculator.parseMajorInputToMinor("€10.00", "USD"))
        assertNull(TabSplitCalculator.parseMajorInputToMinor("¥1200", "USD"))
        assertNull(TabSplitCalculator.parseMajorInputToMinor("\$10.00", "EUR"))
        assertNull(TabSplitCalculator.parseMajorInputToMinor("£10.00", "JPY"))
        assertNull(TabSplitCalculator.parseMajorInputToMinor("0", "USD"))
        assertNull(TabSplitCalculator.parseMajorInputToMinor("-5.00", "USD"))
        assertNull(TabSplitCalculator.parseMajorInputToMinor("1,23.45", "USD"))

        val fmtCases = receiptRoot.arr("format_amount_cases")
        assertTrue(fmtCases.size >= 15)
        for (raw in fmtCases) {
            val c = raw as CollabJsonValue.Obj
            val id = c.str("id")
            val amt = c.long("amount_minor")
            val cur = c.str("currency")
            assertEquals(
                "fmt decimal $id",
                c.str("expected_decimal"),
                PaymentDeepLinkBuilder.formatDecimalAmount(amt, cur),
            )
            assertEquals(
                "fmt display $id",
                c.str("expected_display"),
                PaymentDeepLinkBuilder.formatDisplayAmount(amt, cur),
            )
        }

        val layouts = receiptRoot.arr("receipt_layout_cases")
        assertEquals(5, layouts.size)
        for (raw in layouts) {
            val c = raw as CollabJsonValue.Obj
            val id = c.str("id")
            val lines =
                c.arr("lines").mapIndexed { idx, line ->
                    parseOcrLine(idx, line as CollabJsonValue.Obj)
                }
            val parsed = ReceiptLayoutParser.parse(lines, c.str("fallback_currency"))
            val exp = c.obj("expected")
            assertEquals("layout $id currency", exp.str("currency"), parsed.currency)
            assertEquals(
                "layout $id isLikelyReceipt",
                exp.bool("is_likely_receipt"),
                parsed.isLikelyReceipt,
            )
            assertEquals(
                "layout $id hasAnchor",
                exp.bool("has_anchor_keyword"),
                parsed.hasAnchorKeyword,
            )
            assertEquals("layout $id subtotal", exp.optLong("subtotal_minor"), parsed.subtotalMinor)
            assertEquals("layout $id tax", exp.long("tax_minor"), parsed.taxMinor)
            assertEquals("layout $id tip", exp.long("tip_minor"), parsed.tipMinor)
            assertEquals("layout $id service", exp.long("service_minor"), parsed.serviceMinor)
            assertEquals("layout $id total", exp.optLong("total_minor"), parsed.totalMinor)
            assertEquals(
                "layout $id computed",
                exp.long("computed_total_minor"),
                parsed.computedTotalMinor,
            )
            val expItems = exp.arr("items").map { it as CollabJsonValue.Obj }
            assertEquals("layout $id items count", expItems.size, parsed.items.size)
            expItems.forEachIndexed { i, ei ->
                assertEquals("layout $id item[$i] label", ei.str("label"), parsed.items[i].label)
                assertEquals(
                    "layout $id item[$i] amount",
                    ei.long("amount_minor"),
                    parsed.items[i].amountMinor,
                )
            }
        }
    }

    @Test
    fun receiptCapsSplitsDuplicatesDiscountRejectionAndLanguageFallback() {
        val splitSec = receiptRoot.obj("receipt_split_and_cap_cases")
        for (raw in splitSec.arr("participant_cap_boundaries")) {
            val c = raw as CollabJsonValue.Obj
            assertEquals(
                c.str("id"),
                c.bool("expected_valid"),
                TabSplitCalculator.isValidParticipantCount(c.long("count").toInt()),
            )
        }
        for (raw in splitSec.arr("equal_split_cases")) {
            val c = raw as CollabJsonValue.Obj
            val id = c.str("id")
            val pids = c.arr("participant_ids").map { it.asStringOrNull()!! }
            val actual =
                TabSplitCalculator.computeEqualShares(
                    totalMinor = c.long("total_minor"),
                    participantIds = pids,
                    remainderAbsorberId = c.optStr("remainder_absorber_id"),
                )
            val exp = c.obj("expected_shares_minor").entries.mapValues { it.value.asLongOrNull()!! }
            assertEquals("$id shares", exp, actual)
            assertEquals("$id sum", c.long("expected_sum_minor"), actual.values.sum())
            assertEquals("$id max", c.long("expected_max_share_minor"), actual.values.maxOrNull())
            assertEquals("$id min", c.long("expected_min_share_minor"), actual.values.minOrNull())
        }

        val itemSplit = splitSec.obj("itemized_receipt_split_with_service")
        val items =
            itemSplit.arr("items").map { raw ->
                val o = raw as CollabJsonValue.Obj
                co.fallsoft.vipi.chat.ParsedReceiptLineItem(
                    id = o.str("id"),
                    label = o.str("label"),
                    amountMinor = o.long("amount_minor"),
                    currency = itemSplit.str("currency"),
                )
            }
        val claims =
            itemSplit.obj("claims_by_item_id").entries.mapValues { (_, v) ->
                (v as CollabJsonValue.Arr).items.map { it.asStringOrNull()!! }.toSet()
            }
        val breakdown =
            TabSplitCalculator.computeReceiptShares(
                items = items,
                claimsByItemId = claims,
                taxMinor = itemSplit.long("tax_minor"),
                tipMinor = itemSplit.long("tip_minor"),
                serviceMinor = itemSplit.long("service_minor"),
            )
        val expBreak = itemSplit.obj("expected_breakdown")
        assertEquals(expBreak.entries.keys, breakdown.keys)
        for ((pid, rawExp) in expBreak.entries) {
            val e = rawExp as CollabJsonValue.Obj
            val a = breakdown.getValue(pid)
            assertEquals("$pid subtotal", e.long("item_subtotal_minor"), a.itemSubtotalMinor)
            assertEquals("$pid tax", e.long("tax_minor"), a.taxMinor)
            assertEquals("$pid tip", e.long("tip_minor"), a.tipMinor)
            assertEquals("$pid service", e.long("service_minor"), a.serviceMinor)
            assertEquals("$pid total", e.long("total_minor"), a.totalMinor)
        }
        assertEquals(
            itemSplit.long("expected_grand_total_minor"),
            breakdown.values.sumOf { it.totalMinor },
        )

        // Duplicate case-insensitive keys sum weights cleanly.
        val dupInt =
            TabSplitCalculator.computeSharesByIntegerWeights(
                100L,
                mapOf("Alice" to 1L, "alice" to 2L, "bob" to 1L),
            )
        assertEquals(mapOf("alice" to 75L, "bob" to 25L), dupInt)

        val dupDbl =
            TabSplitCalculator.computeWeightedShares(
                100L,
                mapOf("Alice" to 1.0, "alice" to 2.0, "bob" to 1.0),
            )
        assertEquals(mapOf("alice" to 75L, "bob" to 25L), dupDbl)

        // Negative prices, discount/refund/coupon/credit lines, and zero-decimal date/time tokens
        // rejected.
        for (bad in
            listOf(
                "-\$5.00",
                "-¥100",
                "−¥100",
                "-10.500 KWD",
                "12:30",
                "2026-12-20",
                "2026/12/20",
                "¥5e18",
            )) {
            assertNull(
                "Expected rejected token '$bad' (USD)",
                ReceiptLayoutParser.parseRightmostPrice(bad, "USD"),
            )
            assertNull(
                "Expected rejected token '$bad' (JPY)",
                ReceiptLayoutParser.parseRightmostPrice(bad, "JPY"),
            )
        }
        val quad = { y: Float, x0: Float, x1: Float ->
            OcrQuad(
                NormPoint(x0, y),
                NormPoint(x1, y),
                NormPoint(x1, y + 40f),
                NormPoint(x0, y + 40f),
            )
        }
        val discountReceipt =
            ReceiptLayoutParser.parse(
                listOf(
                    OcrLineInput("1", "Burger", 1f, quad(100f, 50f, 300f)),
                    OcrLineInput("2", "\$15.00", 1f, quad(100f, 700f, 900f)),
                    OcrLineInput("3", "Discount", 1f, quad(170f, 50f, 300f)),
                    OcrLineInput("4", "-\$3.00", 1f, quad(170f, 700f, 900f)),
                    OcrLineInput("5", "Coupon", 1f, quad(240f, 50f, 300f)),
                    OcrLineInput("6", "\$2.00", 1f, quad(240f, 700f, 900f)),
                    OcrLineInput("7", "Refund", 1f, quad(310f, 50f, 300f)),
                    OcrLineInput("8", "\$5.00", 1f, quad(310f, 700f, 900f)),
                    OcrLineInput("9", "Credit", 1f, quad(380f, 50f, 300f)),
                    OcrLineInput("10", "\$1.00", 1f, quad(380f, 700f, 900f)),
                    OcrLineInput("11", "Total", 1f, quad(450f, 50f, 300f)),
                    OcrLineInput("12", "\$12.00", 1f, quad(450f, 700f, 900f)),
                )
            )
        assertEquals(1, discountReceipt.items.size)
        assertEquals("Burger", discountReceipt.items[0].label)

        // Fallback currency inference: user preference beats conversation language.
        assertEquals("KWD", ReceiptLayoutParser.inferFallbackCurrency("KWD", "ja"))
        assertEquals("JPY", ReceiptLayoutParser.inferFallbackCurrency(null, "ja"))
        assertEquals("KRW", ReceiptLayoutParser.inferFallbackCurrency(null, "ko"))
        assertEquals("ILS", ReceiptLayoutParser.inferFallbackCurrency(null, "he"))
        assertEquals("USD", ReceiptLayoutParser.inferFallbackCurrency(null, "es"))
    }

    @Test
    fun round2RedTeamReceiptPrefixMinusTotalAndCanonicalUuidRegressions() {
        // P1: Token-adjacency disambiguation keeps prefix AND suffix+trailing-digit prices exact.
        for (defaultCurrency in listOf("USD", "KWD")) {
            assertEquals(
                1_200L to "JPY",
                ReceiptLayoutParser.parseRightmostPrice("2 ¥1,200", defaultCurrency),
            )
            assertEquals(
                1_250L to "USD",
                ReceiptLayoutParser.parseRightmostPrice("Ramen 2 \$12.50", defaultCurrency),
            )
            assertEquals(
                1_200L to "JPY",
                ReceiptLayoutParser.parseRightmostPrice("2026/12/20 ¥1,200", defaultCurrency),
            )
            assertEquals(
                1_400L to "USD",
                ReceiptLayoutParser.parseRightmostPrice("Beer x2 \$14.00", defaultCurrency),
            )
        }
        // Suffix currency + trailing digit/quantity AND legitimate suffix currencies stay intact.
        assertEquals(
            1_500L to "USD",
            ReceiptLayoutParser.parseRightmostPrice("15.00 USD 2", "EUR"),
        )
        assertEquals(
            12_500L to "KWD",
            ReceiptLayoutParser.parseRightmostPrice("12.500 د.ك 2", "USD"),
        )
        assertEquals(
            10_000L to "EUR",
            ReceiptLayoutParser.parseRightmostPrice("100€ 2", "USD"),
        )
        assertEquals(
            1_500L to "EUR",
            ReceiptLayoutParser.parseRightmostPrice("15.00 EUR 20", "USD"),
        )
        assertEquals(
            10_000L to "EUR",
            ReceiptLayoutParser.parseRightmostPrice("100 € 2x", "USD"),
        )
        assertEquals(
            1_200L to "JPY",
            ReceiptLayoutParser.parseRightmostPrice("1,200 ¥", "USD"),
        )
        assertEquals(
            1_250L to "EUR",
            ReceiptLayoutParser.parseRightmostPrice("12.50 EUR", "USD"),
        )
        assertEquals(
            4_500L to "USD",
            ReceiptLayoutParser.parseRightmostPrice("Total 45.00 USD", "EUR"),
        )
        assertEquals(
            1_200L to "JPY",
            ReceiptLayoutParser.parseRightmostPrice("Total 1200 ¥", "USD"),
        )
        assertEquals(
            1_250L to "USD",
            ReceiptLayoutParser.parseRightmostPrice("Ramen \$12.50 2", "EUR"),
        )
        assertEquals(
            1_200L to "JPY",
            ReceiptLayoutParser.parseRightmostPrice("¥1,200 2", "USD"),
        )
        // Glued OCR ISO codes parse cleanly; trailing word suffixes stay rejected.
        for (defaultCurrency in listOf("EUR", "KWD")) {
            assertEquals(
                1_250L to "USD",
                ReceiptLayoutParser.parseRightmostPrice("12.50USD", defaultCurrency),
            )
            assertEquals(
                1_250L to "USD",
                ReceiptLayoutParser.parseRightmostPrice("USD12.50", defaultCurrency),
            )
            assertEquals(
                10_500L to "KWD",
                ReceiptLayoutParser.parseRightmostPrice("10.500KWD", defaultCurrency),
            )
        }
        assertNull(ReceiptLayoutParser.parseRightmostPrice("12.50 EURabc", "USD"))
        assertNull(ReceiptLayoutParser.parseRightmostPrice("12.50 USDabc 2", "EUR"))
        // Dual-currency and repeated-currency rows keep rightmost price & currency intact.
        assertEquals(
            2_000L to "EUR",
            ReceiptLayoutParser.parseRightmostPrice("10.00 USD 20.00 EUR", "JPY"),
        )
        assertEquals(
            20_000L to "EUR",
            ReceiptLayoutParser.parseRightmostPrice("100 € 200 €", "USD"),
        )
        assertEquals(
            2_000L to "USD",
            ReceiptLayoutParser.parseRightmostPrice("\$10.00 \$20.00", "EUR"),
        )

        // P1: Separator hyphens on normal receipt lines remain valid.
        assertEquals(
            500L to "USD",
            ReceiptLayoutParser.parseRightmostPrice("Latte - \$5.00", "EUR"),
        )
        assertEquals(
            500L to "USD",
            ReceiptLayoutParser.parseRightmostPrice("Coffee (Large) - \$5.00", "EUR"),
        )
        assertEquals(
            900L to "USD",
            ReceiptLayoutParser.parseRightmostPrice("Item #1 - \$9.00", "EUR"),
        )
        assertEquals(
            4_500L to "USD",
            ReceiptLayoutParser.parseRightmostPrice("Total - \$45.00", "EUR"),
        )
        assertEquals(
            1_200L to "JPY",
            ReceiptLayoutParser.parseRightmostPrice("Ramen - ¥1,200", "USD"),
        )
        assertEquals(
            2_000L to "EUR",
            ReceiptLayoutParser.parseRightmostPrice("Subtotal - €20.00", "USD"),
        )

        // P2: Unary negative signs rejected (space-separated after start/delimiter, Unicode minus,
        // adjacent ASCII '-').
        for (neg in listOf("- \$5.00", "(- \$5.00)", "Discount: - \$3.00", "− ¥100", "-\$5.00")) {
            assertNull(
                "Expected rejected negative '$neg'",
                ReceiptLayoutParser.parseRightmostPrice(neg, "USD"),
            )
        }

        // P2: "Refund/Discount/Coupon/Credit Memo Total" and "Discount - $3.00" are IGNORED while
        // "Credit Card Total $50.00" remains TOTAL.
        val quad = { y: Float, x0: Float, x1: Float ->
            OcrQuad(
                NormPoint(x0, y),
                NormPoint(x1, y),
                NormPoint(x1, y + 40f),
                NormPoint(x0, y + 40f),
            )
        }
        val adjReceipt =
            ReceiptLayoutParser.parse(
                listOf(
                    OcrLineInput("1", "Pasta", 1f, quad(100f, 50f, 300f)),
                    OcrLineInput("2", "\$50.00", 1f, quad(100f, 700f, 900f)),
                    OcrLineInput("3", "Refund Total \$10.00", 1f, quad(170f, 50f, 900f)),
                    OcrLineInput("4", "Discount Total \$5.00", 1f, quad(240f, 50f, 900f)),
                    OcrLineInput("5", "Coupon Total \$2.00", 1f, quad(310f, 50f, 900f)),
                    OcrLineInput("6", "Credit Memo Total \$3.00", 1f, quad(380f, 50f, 900f)),
                    OcrLineInput("7", "Discount - \$3.00", 1f, quad(450f, 50f, 900f)),
                    OcrLineInput("8", "Credit Card Total \$50.00", 1f, quad(520f, 50f, 900f)),
                )
            )
        assertEquals(1, adjReceipt.items.size)
        assertEquals(5_000L, adjReceipt.totalMinor)

        // P2: Strict canonical 36-char UUID matching Swift UUID(uuidString:) in VipiCollabMerge.
        assertNull(parseCanonicalUuid("1-1-4001-8001-1"))
        val fullUuid = "00000001-0001-4001-8001-000000000001"
        assertEquals(fullUuid, parseCanonicalUuid(fullUuid)?.toString())
        assertEquals(fullUuid, parseCanonicalUuid(fullUuid.uppercase())?.toString())
        val hlc = CollabHlc(1_765_670_400_000L, 1, "00000001")
        val shortCreditorCreate =
            CollabWireObject(
                id = "00000000-0000-4000-8000-000000000099",
                kind = CollabKind.TAB_SPLIT,
                op = CollabOp.CREATE,
                hlc = hlc,
                title = "Short UUID",
                fields =
                    mapOf(
                        "creditor_id" to
                            CollabLwwRegister(CollabJsonValue.Str("1-1-4001-8001-1"), hlc),
                        "currency" to CollabLwwRegister(CollabJsonValue.Str("USD"), hlc),
                        "total_minor" to CollabLwwRegister(CollabJsonValue.IntNum(1_000L), hlc),
                    ),
            )
        assertNull(
            VipiCollabCore.sanitizeIncomingForSender(
                incoming = shortCreditorCreate,
                authenticatedSenderId = fullUuid,
                existing = null,
                nowMs = 1_765_670_400_000L,
            )
        )
    }

    @Test
    fun collabBoundaryVectorsHlcEvictionDepthTitleUnicodeSortAndImmutabilityMatchFixture() {
        val boundary = wireRoot.obj("collab_obj").obj("boundary_cases")

        // 1. HLC clamp (seq=0) and Int64.MAX saturation (no wrap).
        for (raw in boundary.arr("hlc_clock_clamp_cases")) {
            val c = raw as CollabJsonValue.Obj
            val incoming = requireNotNull(CollabHlc.parse(c.str("incoming_hlc")))
            val clamped = CollabHlc.clamp(incoming, c.long("now_ms"))
            assertEquals(c.str("id"), c.str("expected_clamped_hlc"), clamped.format())
        }

        // 2. 64-actor canonical eviction (oldest evicted, newest retained, exact digest).
        val eviction = boundary.obj("actor_eviction_max_cap_cases").obj("eviction_case")
        val maxActors = eviction.long("max_actors").toInt()
        val localEv = requireNotNull(CollabWireObject.parseJson(eviction.str("local_wire_json")))
        val remoteEv =
            requireNotNull(CollabWireObject.parseJson(eviction.str("remote_patch_wire_json")))
        val mergedEv =
            requireNotNull(VipiCollabCore.mergeOrNull(localEv, remoteEv, maxActors = maxActors))
        assertEquals(
            eviction.long("expected_canonical_actor_count").toInt(),
            mergedEv.actorState.size,
        )
        assertFalse(mergedEv.actorState.containsKey(eviction.str("oldest_evicted_actor_id")))
        assertTrue(mergedEv.actorState.containsKey(eviction.str("newest_retained_actor_id")))
        assertEquals(eviction.str("expected_evicted_merged_digest"), mergedEv.digest)

        // 3. Numeric & counter overflow cases.
        for (raw in boundary.arr("numeric_and_counter_overflow_cases")) {
            val c = raw as CollabJsonValue.Obj
            when (val id = c.str("id")) {
                "hlc_seq_9999_tick_rollover",
                "hlc_int64_max_seq_9999_saturates" -> {
                    val last = requireNotNull(CollabHlc.parse(c.str("last_hlc")))
                    val next = CollabHlc.tick(c.long("now_ms"), last, c.str("actor_id"))
                    assertEquals(id, c.str("expected_next_hlc"), next.format())
                }
                "hlc_seq_10000_rejected",
                "hlc_negative_epoch_rejected",
                "hlc_epoch_int64_max_plus_one_rejected" ->
                    assertNull(id, CollabHlc.parse(c.str("raw_hlc")))
                "json_int64_max_roundtrip",
                "json_int64_min_roundtrip" -> {
                    val parsed = requireNotNull(CollabJsonValue.parse(c.str("raw_json")))
                    assertEquals(id, c.str("expected_canonical"), parsed.toCanonicalJson())
                    assertEquals(id, c.long("expected_int64"), parsed.asLongOrNull())
                }
                "json_int64_max_plus_one_not_int64" -> {
                    val parsed = requireNotNull(CollabJsonValue.parse(c.str("raw_json")))
                    assertNull(id, parsed.asLongOrNull())
                }
                "tab_split_total_minor_max_plus_one_rejected",
                "tab_split_total_minor_int64_max_rejected" -> {
                    val obj =
                        TabSplitCollabCodec.createSplitObject(
                            splitId = "a8888888-8888-4888-8888-888888888888",
                            title = "Overflow",
                            currency = "USD",
                            totalMinor = c.long("total_minor"),
                            creditorId = "11111111-1111-4111-8111-111111111111",
                            sharesMinor = emptyMap(),
                            groupId = null,
                            nowMs = 1_765_670_400_000L,
                        )
                    assertEquals(id, 0L, TabSplitCollabCodec.totalMinor(obj))
                }
            }
        }

        // 4. Nesting depth cap aligned to 6.
        val depthSection = boundary.obj("nesting_depth_limit_cases")
        assertEquals(6L, CollabWireObject.MAX_VALUE_NESTING_DEPTH.toLong())
        for (raw in depthSection.arr("cases")) {
            val c = raw as CollabJsonValue.Obj
            val depth = c.long("nesting_depth").toInt()
            val parsed = CollabJsonValue.parse(c.str("value_json"))
            val valid = parsed != null && CollabWireObject.isValueWithinBounds(parsed)
            assertEquals("depth=$depth", c.bool("expected_valid_swift"), valid)
        }

        // 5. Title normalization: NBSP trimmed, BEL stripped, surrogate pairs & ZWJ family never
        // split.
        for (raw in boundary.obj("title_length_and_normalization_cases").arr("cases")) {
            val c = raw as CollabJsonValue.Obj
            val id = c.str("id")
            val sanitized = CollabWireObject.sanitizeTitle(c.str("raw_title"))
            // Must always encode cleanly in canonical JSON without throwing unpaired surrogate
            // error.
            assertTrue(
                "$id encodes cleanly",
                CollabJsonValue.Str(sanitized).toCanonicalJson().startsWith("\""),
            )
            when (id) {
                "title_200_ascii_valid" -> assertEquals(200, sanitized.length)
                "title_201_ascii_over_cap" -> assertEquals(200, sanitized.length)
                "title_199_ascii_plus_sushi_emoji_surrogate_split" -> {
                    assertEquals(c.str("raw_title"), sanitized)
                    assertEquals(200, CollabWireObject.graphemeCount(sanitized))
                }
                "title_embedded_bel_control_char" -> assertEquals("TripPlan", sanitized)
                "title_leading_trailing_ascii_whitespace" -> assertEquals("Dinner", sanitized)
                "title_nbsp_only" -> assertEquals("", sanitized)
                "title_zwj_family_emoji" -> {
                    assertEquals(c.str("raw_title"), sanitized)
                    assertEquals(1, CollabWireObject.graphemeCount(sanitized))
                }
            }
        }

        // 6. Non-BMP Unicode scalar sort parity across JSON keys AND top-level CRDT envelope
        // digest.
        val sortSec = boundary.obj("non_bmp_unicode_scalar_sort_cases")
        val jsonSortCase = sortSec.obj("canonical_json_object_case")
        val sortedJson = requireNotNull(CollabJsonValue.parse(jsonSortCase.str("raw_json")))
        assertEquals(jsonSortCase.str("expected_canonical"), sortedJson.toCanonicalJson())
        val envSortCase = sortSec.obj("envelope_field_key_sort_case")
        val envParsed = requireNotNull(CollabWireObject.parseJson(envSortCase.str("wire_json")))
        assertEquals(envSortCase.str("expected_digest"), VipiCollabCore.computeDigest(envParsed))
        assertEquals(envSortCase.str("expected_digest"), envParsed.digest)

        // 7. tab_split auth & creditor PATCH/SNAPSHOT immutability (+ non-share: participant_id
        // items).
        for (raw in boundary.arr("tab_split_auth_and_immutability_cases")) {
            val c = raw as CollabJsonValue.Obj
            when (val id = c.str("id")) {
                "tab_split_creditor_patch_immutable_financial_terms" -> {
                    val base = requireNotNull(CollabWireObject.parseJson(c.str("base_wire_json")))
                    val patch =
                        requireNotNull(
                            CollabWireObject.parseJson(c.str("creditor_patch_wire_json"))
                        )
                    val sender = c.str("authenticated_sender_id")
                    val sanPatch =
                        requireNotNull(
                            VipiCollabCore.sanitizeIncomingForSender(patch, sender, base)
                        )
                    val mergedPatch = VipiCollabCore.merge(base, sanPatch)
                    assertEquals(
                        "$id patch creditor",
                        c.str("expected_creditor_id"),
                        TabSplitCollabCodec.creditorId(mergedPatch),
                    )
                    assertEquals(
                        "$id patch currency",
                        c.str("expected_currency"),
                        TabSplitCollabCodec.currency(mergedPatch),
                    )
                    assertEquals(
                        "$id patch total",
                        c.long("expected_total_minor"),
                        TabSplitCollabCodec.totalMinor(mergedPatch),
                    )
                    assertEquals("$id patch title", c.str("expected_title"), mergedPatch.title)
                    assertEquals(
                        "$id patch digest",
                        c.str("expected_merged_digest"),
                        mergedPatch.digest,
                    )

                    // Same attack disguised as SNAPSHOT with a non-"share:" item carrying
                    // participant_id.
                    val spoofSnap =
                        patch.copy(
                            op = co.fallsoft.vipi.chat.CollabOp.SNAPSHOT,
                            items =
                                patch.items +
                                    ("SneakyRow" to
                                        co.fallsoft.vipi.chat.CollabItem(
                                            rank = "a2",
                                            deleted = false,
                                            hlc = patch.hlc,
                                            data =
                                                mapOf(
                                                    "participant_id" to
                                                        CollabJsonValue.Str(
                                                            "22222222-2222-4222-8222-222222222222"
                                                        ),
                                                    "amount_minor" to
                                                        CollabJsonValue.IntNum(999_999L),
                                                ),
                                        )),
                        )
                    val sanSnap =
                        requireNotNull(
                            VipiCollabCore.sanitizeIncomingForSender(spoofSnap, sender, base)
                        )
                    val mergedSnap = VipiCollabCore.merge(base, sanSnap)
                    assertFalse(mergedSnap.items.containsKey("SneakyRow"))
                    assertEquals(
                        "$id snapshot digest",
                        c.str("expected_merged_digest"),
                        mergedSnap.digest,
                    )
                }
                "tab_split_initial_create_missing_creditor_id",
                "tab_split_initial_create_malformed_creditor_uuid",
                "tab_split_patch_before_create_rejected" -> {
                    val inc =
                        requireNotNull(CollabWireObject.parseJson(c.str("incoming_wire_json")))
                    assertNull(
                        id,
                        VipiCollabCore.sanitizeIncomingForSender(
                            inc,
                            c.str("authenticated_sender_id"),
                            null,
                        ),
                    )
                }
                "tab_split_initial_create_uppercase_creditor_uuid_normalized" -> {
                    val inc =
                        requireNotNull(CollabWireObject.parseJson(c.str("incoming_wire_json")))
                    val san =
                        requireNotNull(
                            VipiCollabCore.sanitizeIncomingForSender(
                                inc,
                                c.str("authenticated_sender_id"),
                                null,
                            )
                        )
                    assertEquals(
                        c.str("expected_normalized_creditor_id"),
                        TabSplitCollabCodec.creditorId(san),
                    )
                }
            }
        }
    }
}
