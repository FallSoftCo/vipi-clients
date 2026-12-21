import Foundation
import VipiCore
import XCTest

/// Exhaustively loads the canonical cross-platform JSON fixtures:
/// - `qa/protocol/receipt-currency-vectors-v1.json`
/// - `qa/protocol/wire-vectors-v1.json` (`collab_obj.boundary_cases`)
/// and asserts every case against `VipiCore` with zero mirrored constants.
final class I11aReceiptCurrencyAndCollabVectorsTests: XCTestCase {
    private static func loadJSON(relativePath: String) throws -> [String: Any] {
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
        let fixtureURL = repoRoot.appendingPathComponent(relativePath)
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(
            JSONSerialization.jsonObject(with: data) as? [String: Any],
            "Expected top-level object in \(fixtureURL.path)"
        )
    }

    private static func int64Value(_ raw: Any?) -> Int64? {
        guard let num = raw as? NSNumber else { return nil }
        return num.int64Value
    }

    private static func makeOcrLine(_ entry: [String: Any], index: Int) throws -> OcrLineInput {
        let text = try XCTUnwrap(entry["text"] as? String)
        let quadObj = try XCTUnwrap(entry["quad"] as? [String: Any])
        func pt(_ key: String) throws -> NormPoint {
            let dict = try XCTUnwrap(quadObj[key] as? [String: Any])
            return NormPoint(
                x: try XCTUnwrap(dict["x"] as? NSNumber).doubleValue,
                y: try XCTUnwrap(dict["y"] as? NSNumber).doubleValue
            )
        }
        return OcrLineInput(
            id: "line-\(index)",
            text: text,
            confidence: 0.99,
            quad: OcrQuad(
                topLeft: try pt("top_left"),
                topRight: try pt("top_right"),
                bottomRight: try pt("bottom_right"),
                bottomLeft: try pt("bottom_left")
            )
        )
    }

    // MARK: - 1. Currency Metadata, OCR Price Parsing, User Input, Display Format

    func testCurrencyMetadataAllVectors() throws {
        let root = try Self.loadJSON(relativePath: "qa/protocol/receipt-currency-vectors-v1.json")
        let constants = try XCTUnwrap(root["constants"] as? [String: Any])
        XCTAssertEqual(
            TabSplitCurrency.maxAmountMinor,
            try XCTUnwrap(Self.int64Value(constants["max_amount_minor"]))
        )
        XCTAssertEqual(
            TabSplitCurrency.zeroDecimalCurrencies,
            Set(try XCTUnwrap(constants["zero_decimal_currencies"] as? [String]))
        )
        XCTAssertEqual(
            TabSplitCurrency.threeDecimalCurrencies,
            Set(try XCTUnwrap(constants["three_decimal_currencies"] as? [String]))
        )

        let metadata = try XCTUnwrap(root["currency_metadata"] as? [[String: Any]])
        XCTAssertEqual(metadata.count, 20)
        for entry in metadata {
            let code = try XCTUnwrap(entry["code"] as? String)
            let digits = try XCTUnwrap(entry["minor_unit_digits"] as? Int)
            XCTAssertEqual(TabSplitCurrency.minorExponent(for: code), digits, "Exponent mismatch for \(code)")
        }
    }

    func testOcrPriceParseCasesAllVectors() throws {
        let root = try Self.loadJSON(relativePath: "qa/protocol/receipt-currency-vectors-v1.json")
        let cases = try XCTUnwrap(root["ocr_price_parse_cases"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 40)

        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let defaultCurrency = try XCTUnwrap(entry["default_currency"] as? String)
            let expectedAmount = Self.int64Value(entry["expected_amount_minor"])
            let expectedCurrency = entry["expected_currency"] as? String

            let parsed = ReceiptLayoutParser.parseRightmostPrice(in: input, defaultCurrency: defaultCurrency)
            if let expectedAmount, let expectedCurrency {
                let actual = try XCTUnwrap(parsed, "Expected valid OCR price for \(id): \(input)")
                XCTAssertEqual(actual.amountMinor, expectedAmount, "Amount mismatch for \(id)")
                XCTAssertEqual(actual.currency, expectedCurrency, "Currency mismatch for \(id)")
            } else {
                XCTAssertNil(parsed, "Expected rejection for \(id): \(input)")
            }
        }
    }

    func testUserAmountInputCasesAllVectors() throws {
        let root = try Self.loadJSON(relativePath: "qa/protocol/receipt-currency-vectors-v1.json")
        let cases = try XCTUnwrap(root["user_amount_input_cases"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 12)

        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let raw = try XCTUnwrap(entry["raw"] as? String)
            let currency = try XCTUnwrap(entry["currency"] as? String)
            let expected = Self.int64Value(entry["expected_minor"])
            XCTAssertEqual(TabSplitCurrency.parseUserAmount(raw, currency: currency), expected, "Mismatch for \(id)")
        }
    }

    func testFormatAmountCasesAllVectors() throws {
        let root = try Self.loadJSON(relativePath: "qa/protocol/receipt-currency-vectors-v1.json")
        let cases = try XCTUnwrap(root["format_amount_cases"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 15)

        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let amount = try XCTUnwrap(Self.int64Value(entry["amount_minor"]))
            let currency = try XCTUnwrap(entry["currency"] as? String)
            let expectedDecimal = try XCTUnwrap(entry["expected_decimal"] as? String)
            let expectedDisplay = try XCTUnwrap(entry["expected_display"] as? String)
            XCTAssertEqual(TabSplitCurrency.decimalString(minor: amount, currency: currency), expectedDecimal, id)
            XCTAssertEqual(TabSplitCurrency.format(minor: amount, currency: currency), expectedDisplay, id)
        }

        // Verify CAD/AUD distinct symbols and non-duplicating fallbackText for KWD.
        XCTAssertEqual(TabSplitCurrency.format(minor: 1200, currency: "CAD"), "CA$12.00")
        XCTAssertEqual(TabSplitCurrency.format(minor: 1200, currency: "AUD"), "A$12.00")
        let kwdReq = PaymentRequestPayload(
            splitID: UUID().uuidString.lowercased(),
            title: "Cafe",
            amountMinor: 10500,
            currency: "KWD",
            memo: "Cafe",
            creditorID: UUID().uuidString.lowercased(),
            creditorRails: []
        )
        XCTAssertTrue(kwdReq.fallbackText().contains("10.500 KWD"))
        XCTAssertFalse(kwdReq.fallbackText().contains("KWD KWD"))
        let kwdPaypal = PaymentRail(kind: .paypal, handle: "maya.chen", currency: "KWD", priority: 1)
        let kwdAction = try XCTUnwrap(
            PaymentDeepLinkBuilder.buildAction(rail: kwdPaypal, amountMinor: 10500, currency: "KWD", memo: "Cafe")
        )
        XCTAssertTrue(kwdAction.instructionSummary.contains("10.500 KWD"))
        XCTAssertFalse(kwdAction.instructionSummary.contains("KWD KWD"))
        XCTAssertTrue(TabSplitCurrency.supportedCurrencies.contains("SAR"))
    }

    func testRound2NegativePricesDatesMalformedSeparatorsForeignSymbolsAndLegacyDecode() throws {
        // Negative prices MUST always be rejected (even with explicit currency symbols or decimals).
        for bad in ["-$5.00", "-5.00", "Discount -$5.00", "-10.500 KWD", "-¥100", "−¥100", "−$5.00"] {
            XCTAssertNil(ReceiptLayoutParser.parseRightmostPrice(in: bad, defaultCurrency: "USD"), bad)
            XCTAssertNil(ReceiptLayoutParser.parseRightmostPrice(in: bad, defaultCurrency: "JPY"), bad)
        }
        // Zero-decimal dates and times MUST never parse as JPY/KRW/VND/CLP/ISK charges.
        for dateOrTime in ["2026-12-20", "Date 2026-12-20", "2026/12/20", "Time 12:30"] {
            for cur in ["JPY", "KRW", "VND", "CLP", "ISK"] {
                XCTAssertNil(
                    ReceiptLayoutParser.parseRightmostPrice(in: dateOrTime, defaultCurrency: cur),
                    "\(cur): \(dateOrTime)")
            }
        }
        // Discount / refund / coupon / credit rows are ignored instead of treated as line items.
        let discountLines = [
            OcrLineInput(
                id: "1", text: "Pasta $20.00", confidence: 0.99,
                quad: .fromAxisAligned(x1: 50, y1: 100, x2: 900, y2: 140)),
            OcrLineInput(
                id: "2", text: "Discount -$5.00", confidence: 0.99,
                quad: .fromAxisAligned(x1: 50, y1: 170, x2: 900, y2: 210)),
            OcrLineInput(
                id: "3", text: "Refund $2.00", confidence: 0.99,
                quad: .fromAxisAligned(x1: 50, y1: 240, x2: 900, y2: 280)),
            OcrLineInput(
                id: "4", text: "Coupon $1.00", confidence: 0.99,
                quad: .fromAxisAligned(x1: 50, y1: 310, x2: 900, y2: 350)),
            OcrLineInput(
                id: "5", text: "Credit $3.00", confidence: 0.99,
                quad: .fromAxisAligned(x1: 50, y1: 380, x2: 900, y2: 420)),
            OcrLineInput(
                id: "6", text: "Total $20.00", confidence: 0.99,
                quad: .fromAxisAligned(x1: 50, y1: 450, x2: 900, y2: 490))
        ]
        let parsedDiscount = ReceiptLayoutParser.parse(lines: discountLines, fallbackCurrency: "USD")
        XCTAssertEqual(parsedDiscount.items.map(\.label), ["Pasta"])
        XCTAssertEqual(parsedDiscount.items.map(\.amountMinor), [2000])

        // Malformed mixed separators & mismatched foreign currency symbol rejected in manual input.
        for badMixed in ["1,2,3.45", "1.,50", "12,34.56"] {
            XCTAssertNil(TabSplitCurrency.parseUserAmount(badMixed, currency: "USD"), badMixed)
        }
        XCTAssertNil(TabSplitCurrency.parseUserAmount("¥1200", currency: "USD"))
        XCTAssertNil(TabSplitCurrency.parseUserAmount("€14.50", currency: "USD"))
        XCTAssertEqual(TabSplitCurrency.parseUserAmount("¥1200", currency: "JPY"), 1200)
        XCTAssertEqual(TabSplitCurrency.parseUserAmount("€14,50", currency: "EUR"), 1450)

        // Legacy ReceiptParseResult JSON omitting `serviceMinor` decodes cleanly with serviceMinor == 0.
        let legacyJSON = """
            {"currency":"USD","items":[],"subtotalMinor":null,"taxMinor":100,"tipMinor":200,"totalMinor":1000,"hasReceiptAnchor":true,"priceRowCount":2}
            """
        let decodedLegacy = try JSONDecoder().decode(ReceiptParseResult.self, from: Data(legacyJSON.utf8))
        XCTAssertEqual(decodedLegacy.serviceMinor, 0)
        XCTAssertEqual(decodedLegacy.taxMinor, 100)
        XCTAssertEqual(decodedLegacy.tipMinor, 200)
        XCTAssertEqual(decodedLegacy.computedTotalMinor, 300)

        // Duplicate case-insensitive keys sum (never overwrite) in splitByIntegerWeights & splitByWeights.
        let intShares = TabSplitCalculator.splitByIntegerWeights(
            totalMinor: 1000, weights: ["Alice": 1, "alice": 1, "bob": 2])
        XCTAssertEqual(intShares["alice"], 500)
        XCTAssertEqual(intShares["bob"], 500)
        let dblShares = TabSplitCalculator.splitByWeights(
            totalMinor: 1000, weights: ["Alice": 1.0, "alice": 1.0, "bob": 2.0])
        XCTAssertEqual(dblShares["alice"], 500)
        XCTAssertEqual(dblShares["bob"], 500)

        // BiDi override and C1 control scalars rejected in VipiCollabPayload titles (ZWJ still accepted).
        for badTitle in [
            "Pay\u{202E}Now", "A\u{202A}B", "A\u{2066}B", "A\u{2069}B", "A\u{007F}B", "A\u{0085}B", "A\u{009F}B"
        ] {
            let p = VipiCollabPayload(
                id: "a3333333-3333-4333-8333-333333333333",
                kind: .checklist,
                op: .create,
                hlc: "1765670400000-0000-11111111",
                title: badTitle
            )
            XCTAssertNil(p.validated(), "Expected rejection for control/bidi title")
        }
    }

    // MARK: - 2. Receipt Layout (incl. RTL, serviceMinor, mismatch) & Split / Cap Vectors

    func testReceiptLayoutCasesAllVectors() throws {
        let root = try Self.loadJSON(relativePath: "qa/protocol/receipt-currency-vectors-v1.json")
        let cases = try XCTUnwrap(root["receipt_layout_cases"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 6)

        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let fallback = try XCTUnwrap(entry["fallback_currency"] as? String)
            let rawLines = try XCTUnwrap(entry["lines"] as? [[String: Any]])
            let lines = try rawLines.enumerated().map { try Self.makeOcrLine($0.element, index: $0.offset) }
            let expected = try XCTUnwrap(entry["expected"] as? [String: Any])

            let parsed = ReceiptLayoutParser.parse(lines: lines, fallbackCurrency: fallback)
            XCTAssertEqual(parsed.currency, try XCTUnwrap(expected["currency"] as? String), id)
            XCTAssertEqual(parsed.isReceipt, try XCTUnwrap(expected["is_likely_receipt"] as? Bool), id)
            XCTAssertEqual(parsed.hasReceiptAnchor, try XCTUnwrap(expected["has_anchor_keyword"] as? Bool), id)
            XCTAssertEqual(parsed.subtotalMinor, Self.int64Value(expected["subtotal_minor"]), id)
            XCTAssertEqual(parsed.taxMinor, try XCTUnwrap(Self.int64Value(expected["tax_minor"])), id)
            XCTAssertEqual(parsed.tipMinor, try XCTUnwrap(Self.int64Value(expected["tip_minor"])), id)
            XCTAssertEqual(parsed.serviceMinor, try XCTUnwrap(Self.int64Value(expected["service_minor"])), id)
            XCTAssertEqual(parsed.totalMinor, Self.int64Value(expected["total_minor"]), id)
            let expectedComputed = try XCTUnwrap(Self.int64Value(expected["computed_total_minor"]))
            XCTAssertEqual(parsed.computedTotalMinor, expectedComputed, id)
            XCTAssertEqual(parsed.effectiveTotalMinor, expectedComputed, id)

            let expectedItems = try XCTUnwrap(expected["items"] as? [[String: Any]])
            XCTAssertEqual(parsed.items.count, expectedItems.count, id)
            for (actual, exp) in zip(parsed.items, expectedItems) {
                XCTAssertEqual(actual.label, try XCTUnwrap(exp["label"] as? String), id)
                XCTAssertEqual(actual.amountMinor, try XCTUnwrap(Self.int64Value(exp["amount_minor"])), id)
            }
        }
    }

    func testReceiptSplitAndCapVectors() throws {
        let root = try Self.loadJSON(relativePath: "qa/protocol/receipt-currency-vectors-v1.json")
        let section = try XCTUnwrap(root["receipt_split_and_cap_cases"] as? [String: Any])

        // 32-participant cap boundaries (0, 1, 31, 32, 33).
        let capCases = try XCTUnwrap(section["participant_cap_boundaries"] as? [[String: Any]])
        let maxCap = try XCTUnwrap((root["constants"] as? [String: Any])?["max_tab_split_participants"] as? Int)
        for entry in capCases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let count = try XCTUnwrap(entry["count"] as? Int)
            let expectedValid = try XCTUnwrap(entry["expected_valid"] as? Bool)
            XCTAssertEqual((1...maxCap).contains(count), expectedValid, id)
        }

        // Equal splits across 32 participants (USD, KWD, max JPY).
        for entry in try XCTUnwrap(section["equal_split_cases"] as? [[String: Any]]) {
            let id = try XCTUnwrap(entry["id"] as? String)
            let totalMinor = try XCTUnwrap(Self.int64Value(entry["total_minor"]))
            let ids = try XCTUnwrap(entry["participant_ids"] as? [String])
            let absorber = entry["remainder_absorber_id"] as? String
            let shares = TabSplitCalculator.splitEqual(
                totalMinor: totalMinor, participantIDs: ids, remainderRecipientID: absorber)
            let expectedSharesRaw = try XCTUnwrap(entry["expected_shares_minor"] as? [String: NSNumber])
            let expectedShares = expectedSharesRaw.mapValues(\.int64Value)
            XCTAssertEqual(shares, expectedShares, id)
            XCTAssertEqual(shares.values.reduce(0, +), try XCTUnwrap(Self.int64Value(entry["expected_sum_minor"])), id)
            XCTAssertEqual(shares.values.max(), Self.int64Value(entry["expected_max_share_minor"]), id)
            XCTAssertEqual(shares.values.min(), Self.int64Value(entry["expected_min_share_minor"]), id)
        }

        // Itemized receipt split with serviceMinor & Hamilton ascending lowercase ID tiebreak.
        let itemCase = try XCTUnwrap(section["itemized_receipt_split_with_service"] as? [String: Any])
        let items = try XCTUnwrap(itemCase["items"] as? [[String: Any]]).map { raw in
            ReceiptLineItem(
                id: try XCTUnwrap(raw["id"] as? String),
                label: try XCTUnwrap(raw["label"] as? String),
                amountMinor: try XCTUnwrap(Self.int64Value(raw["amount_minor"]))
            )
        }
        let rawClaims = try XCTUnwrap(itemCase["claims_by_item_id"] as? [String: [String]])
        let claims = rawClaims.mapValues { Set($0) }
        let taxMinor = try XCTUnwrap(Self.int64Value(itemCase["tax_minor"]))
        let tipMinor = try XCTUnwrap(Self.int64Value(itemCase["tip_minor"]))
        let serviceMinor = try XCTUnwrap(Self.int64Value(itemCase["service_minor"]))

        let breakdown = TabSplitCalculator.splitReceiptDetailed(
            items: items, claimsByItemID: claims, taxMinor: taxMinor, tipMinor: tipMinor, serviceMinor: serviceMinor)
        let expectedBreakdown = try XCTUnwrap(itemCase["expected_breakdown"] as? [String: [String: NSNumber]])
        XCTAssertEqual(breakdown.count, expectedBreakdown.count)
        for (pid, exp) in expectedBreakdown {
            let actual = try XCTUnwrap(breakdown[pid], "Missing participant \(pid)")
            XCTAssertEqual(actual.itemSubtotalMinor, exp["item_subtotal_minor"]?.int64Value, pid)
            XCTAssertEqual(actual.taxMinor, exp["tax_minor"]?.int64Value, pid)
            XCTAssertEqual(actual.tipMinor, exp["tip_minor"]?.int64Value, pid)
            XCTAssertEqual(actual.serviceMinor, exp["service_minor"]?.int64Value, pid)
            XCTAssertEqual(actual.totalMinor, exp["total_minor"]?.int64Value, pid)
        }
        XCTAssertEqual(
            breakdown.values.reduce(0) { $0 + $1.totalMinor },
            try XCTUnwrap(Self.int64Value(itemCase["expected_grand_total_minor"]))
        )
    }

    // MARK: - 3. Collab CRDT Boundary Cases (`wire-vectors-v1.json`)

    func testCollabBoundaryHlcClampAndOverflowSaturation() throws {
        let root = try Self.loadJSON(relativePath: "qa/protocol/wire-vectors-v1.json")
        let boundary = try XCTUnwrap((root["collab_obj"] as? [String: Any])?["boundary_cases"] as? [String: Any])

        // HLC clock clamp cases (resets seq = 0 on clamp).
        for entry in try XCTUnwrap(boundary["hlc_clock_clamp_cases"] as? [[String: Any]]) {
            let id = try XCTUnwrap(entry["id"] as? String)
            let nowMs = try XCTUnwrap(Self.int64Value(entry["now_ms"]))
            let maxDrift = try XCTUnwrap(Self.int64Value(entry["max_future_drift_ms"]))
            let incoming = try XCTUnwrap(entry["incoming_hlc"] as? String)
            let expected = try XCTUnwrap(entry["expected_clamped_hlc"] as? String)
            let (sum, overflow) = nowMs.addingReportingOverflow(maxDrift)
            let maxEpochMs = overflow ? Int64.max : sum
            XCTAssertEqual(VipiCollabHLC.clampEpoch(incoming, maxEpochMs: maxEpochMs), expected, id)
        }

        // Numeric & counter overflow cases (incl. saturation at Int64.max, 9999).
        let decoder = JSONDecoder()
        for entry in try XCTUnwrap(boundary["numeric_and_counter_overflow_cases"] as? [[String: Any]]) {
            let id = try XCTUnwrap(entry["id"] as? String)
            if let expectedNext = entry["expected_next_hlc"] as? String {
                let nowMs = try XCTUnwrap(Self.int64Value(entry["now_ms"]))
                let last = try XCTUnwrap(VipiCollabHLC.parse(try XCTUnwrap(entry["last_hlc"] as? String)))
                let actorID = try XCTUnwrap(entry["actor_id"] as? String)
                XCTAssertEqual(
                    VipiCollabHLC.next(nowMs: nowMs, last: last, actorID: actorID).rawValue, expectedNext, id)
            } else if let rawHlc = entry["raw_hlc"] as? String {
                XCTAssertNil(VipiCollabHLC.parse(rawHlc), id)
            } else if let rawJson = entry["raw_json"] as? String {
                let decoded = try decoder.decode(CollabJsonValue.self, from: Data(rawJson.utf8))
                if let expectedInt = Self.int64Value(entry["expected_int64"]) {
                    XCTAssertEqual(decoded.intValue, expectedInt, id)
                    XCTAssertEqual(decoded.canonicalJSONString, entry["expected_canonical"] as? String, id)
                } else {
                    XCTAssertNil(decoded.intValue, id)
                }
            } else if let totalMinor = Self.int64Value(entry["total_minor"]) {
                let obj = VipiCollabObject(
                    id: UUID().uuidString.lowercased(),
                    kind: .tabSplit,
                    hlc: "1765670400000-0000-11111111",
                    title: "Cap",
                    fields: [
                        "creditor_id": CollabRegister(
                            v: .string("11111111-1111-4111-8111-111111111111"), hlc: "1765670400000-0000-11111111"),
                        "currency": CollabRegister(v: .string("USD"), hlc: "1765670400000-0000-11111111"),
                        "total_minor": CollabRegister(v: .int(totalMinor), hlc: "1765670400000-0000-11111111")
                    ]
                )
                XCTAssertNil(TabSplitCollabCodec.parseState(from: obj), id)
            }
        }
    }

    func testCollabBoundaryActorEvictionNestingTitleAndScalarSort() throws {
        let root = try Self.loadJSON(relativePath: "qa/protocol/wire-vectors-v1.json")
        let boundary = try XCTUnwrap((root["collab_obj"] as? [String: Any])?["boundary_cases"] as? [String: Any])
        let decoder = JSONDecoder()

        // 1. Actor eviction: 64 actors + newer 65th actor evicts ...0001 and produces digest fdcff2fb.
        let eviction = try XCTUnwrap(boundary["actor_eviction_max_cap_cases"] as? [String: Any])
        XCTAssertEqual(VipiCollabPayload.maxActorsCount, eviction["max_actors_standard_kinds"] as? Int)
        XCTAssertEqual(VipiCollabPayload.maxLargeGroupActorsCount, eviction["max_actors_large_group_kinds"] as? Int)
        let evCase = try XCTUnwrap(eviction["eviction_case"] as? [String: Any])
        let localPayload = try decoder.decode(
            VipiCollabPayload.self, from: Data(try XCTUnwrap(evCase["local_wire_json"] as? String).utf8))
        let remotePayload = try decoder.decode(
            VipiCollabPayload.self, from: Data(try XCTUnwrap(evCase["remote_patch_wire_json"] as? String).utf8))
        let localObj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: localPayload))
        let evicted = try XCTUnwrap(VipiCollabReducer.merge(local: localObj, incoming: remotePayload))
        XCTAssertEqual(evicted.actorState.count, evCase["expected_canonical_actor_count"] as? Int)
        XCTAssertNil(evicted.actorState[try XCTUnwrap(evCase["oldest_evicted_actor_id"] as? String)])
        XCTAssertNotNil(evicted.actorState[try XCTUnwrap(evCase["newest_retained_actor_id"] as? String)])
        XCTAssertEqual(evicted.digest, evCase["expected_evicted_merged_digest"] as? String)

        // 2. Nesting depth limits match expected_valid_swift & canonical recommended max depth 6.
        let depthSection = try XCTUnwrap(boundary["nesting_depth_limit_cases"] as? [String: Any])
        XCTAssertEqual(
            CollabJsonValue.maxNestingDepth,
            depthSection["canonical_recommended_value_max_depth"] as? Int
        )
        for entry in try XCTUnwrap(depthSection["cases"] as? [[String: Any]]) {
            let id = try XCTUnwrap(entry["id"] as? String)
            let value = try decoder.decode(
                CollabJsonValue.self, from: Data(try XCTUnwrap(entry["value_json"] as? String).utf8))
            XCTAssertEqual(value.isValid(), try XCTUnwrap(entry["expected_valid_swift"] as? Bool), id)
        }

        // 3. Title length & normalization (never splits surrogate pairs / ZWJ emoji clusters).
        let titleSection = try XCTUnwrap(boundary["title_length_and_normalization_cases"] as? [String: Any])
        for entry in try XCTUnwrap(titleSection["cases"] as? [[String: Any]]) {
            let id = try XCTUnwrap(entry["id"] as? String)
            let rawTitle = try XCTUnwrap(entry["raw_title"] as? String)
            let payload = VipiCollabPayload(
                id: "a3333333-3333-4333-8333-333333333333",
                kind: .checklist,
                op: .create,
                hlc: "1765670400000-0000-11111111",
                title: rawTitle
            )
            let validated = payload.validated()
            if let expectedValid = entry["expected_swift_valid"] as? Bool {
                XCTAssertEqual(validated != nil, expectedValid, id)
            } else if let expectedBoth = entry["expected_valid_both"] as? Bool {
                XCTAssertEqual(validated != nil, expectedBoth, id)
            }
            if let expectedTrim = (entry["expected_swift_trimmed"] as? String) ?? (entry["expected_trimmed"] as? String)
            {
                XCTAssertEqual(validated?.title, expectedTrim, id)
            }
        }

        // 4. Non-BMP Unicode scalar sort order (`U+E000 < U+FF01 < U+1F600`).
        let scalarSection = try XCTUnwrap(boundary["non_bmp_unicode_scalar_sort_cases"] as? [String: Any])
        let jsonCase = try XCTUnwrap(scalarSection["canonical_json_object_case"] as? [String: Any])
        let jsonVal = try decoder.decode(
            CollabJsonValue.self, from: Data(try XCTUnwrap(jsonCase["raw_json"] as? String).utf8))
        XCTAssertEqual(jsonVal.canonicalJSONString, jsonCase["expected_canonical"] as? String)

        let envCase = try XCTUnwrap(scalarSection["envelope_field_key_sort_case"] as? [String: Any])
        let envPayload = try XCTUnwrap(
            decoder.decode(
                VipiCollabPayload.self, from: Data(try XCTUnwrap(envCase["wire_json"] as? String).utf8)
            ).validated()
        )
        let envObj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: envPayload))
        XCTAssertEqual(envObj.digest, envCase["expected_digest"] as? String)
        XCTAssertNotEqual(envObj.digest, envCase["current_kotlin_utf16_digest"] as? String)

        // Verify scalar tie-break on orderedActiveItems and mergeRegister (e + combining acute vs precomposed é).
        let decomposed = "e\u{0301}"
        let precomposed = "\u{00E9}"
        let tieHlc = "1765670400000-0000-11111111"
        let r1 = CollabRegister(v: .string(decomposed), hlc: tieHlc)
        let r2 = CollabRegister(v: .string(precomposed), hlc: tieHlc)
        XCTAssertEqual(
            VipiCollabReducer.mergeRegister(r1, r2),
            VipiCollabReducer.mergeRegister(r2, r1),
            "Unicode scalar tie-break must be commutative even for canonically equivalent strings"
        )
        let tieObj = VipiCollabObject(
            id: "a7777777-7777-4777-8777-777777777777",
            kind: .checklist,
            hlc: tieHlc,
            items: [
                "\u{1F600}": CollabItem(rank: "a0", hlc: tieHlc),
                "\u{E000}": CollabItem(rank: "a0", hlc: tieHlc),
                "\u{FF01}": CollabItem(rank: "a0", hlc: tieHlc)
            ]
        )
        XCTAssertEqual(tieObj.orderedActiveItems().map(\.id), ["\u{E000}", "\u{FF01}", "\u{1F600}"])
    }

    func testCollabBoundaryTabSplitAuthAndCreditorImmutabilityOnPatchAndSnapshot() throws {
        let root = try Self.loadJSON(relativePath: "qa/protocol/wire-vectors-v1.json")
        let boundary = try XCTUnwrap((root["collab_obj"] as? [String: Any])?["boundary_cases"] as? [String: Any])
        let cases = try XCTUnwrap(boundary["tab_split_auth_and_immutability_cases"] as? [[String: Any]])
        XCTAssertEqual(cases.count, 5)
        let decoder = JSONDecoder()

        for entry in cases {
            let id = try XCTUnwrap(entry["id"] as? String)
            let sender = try XCTUnwrap(entry["authenticated_sender_id"] as? String)

            if let baseWire = entry["base_wire_json"] as? String,
                let patchWire = entry["creditor_patch_wire_json"] as? String
            {
                let basePayload = try decoder.decode(VipiCollabPayload.self, from: Data(baseWire.utf8))
                let patchPayload = try decoder.decode(VipiCollabPayload.self, from: Data(patchWire.utf8))
                let baseObj = try XCTUnwrap(
                    VipiCollabReducer.merge(local: nil, incoming: basePayload, authenticatedSenderID: sender), id)

                // Verify both PATCH and SNAPSHOT freeze immutable financial terms & title even for the creditor.
                let snapshotMutation = VipiCollabPayload(
                    version: patchPayload.version,
                    id: patchPayload.id,
                    kind: patchPayload.kind,
                    op: .snapshot,
                    hlc: patchPayload.hlc,
                    title: patchPayload.title,
                    fields: patchPayload.fields,
                    items: patchPayload.items,
                    actorState: patchPayload.actorState,
                    digest: patchPayload.digest
                )
                for (opName, incoming) in [("patch", patchPayload), ("snapshot", snapshotMutation)] {
                    let merged = try XCTUnwrap(
                        VipiCollabReducer.merge(local: baseObj, incoming: incoming, authenticatedSenderID: sender),
                        "\(id) (\(opName))"
                    )
                    XCTAssertEqual(
                        merged.fields["creditor_id"]?.v.stringValue,
                        entry["expected_creditor_id"] as? String, "\(id) \(opName)")
                    XCTAssertEqual(
                        merged.fields["currency"]?.v.stringValue,
                        entry["expected_currency"] as? String, "\(id) \(opName)")
                    XCTAssertEqual(
                        merged.fields["total_minor"]?.v,
                        .int(try XCTUnwrap(Self.int64Value(entry["expected_total_minor"]))),
                        "\(id) \(opName)")
                    XCTAssertEqual(merged.title, entry["expected_title"] as? String, "\(id) \(opName)")
                    XCTAssertEqual(
                        merged.items["share:22222222-2222-4222-8222-222222222222"]?.data["amount_minor"],
                        .int(try XCTUnwrap(Self.int64Value(entry["expected_debtor_share_minor"]))),
                        "\(id) \(opName)")
                    XCTAssertEqual(
                        merged.actorState[sender]?["confirmed_22222222-2222-4222-8222-222222222222"]?.v.stringValue,
                        "confirmed", "\(id) \(opName)")
                    XCTAssertEqual(merged.digest, entry["expected_merged_digest"] as? String, "\(id) \(opName)")
                }
            } else {
                let incoming = try decoder.decode(
                    VipiCollabPayload.self, from: Data(try XCTUnwrap(entry["incoming_wire_json"] as? String).utf8))
                let merged = VipiCollabReducer.merge(local: nil, incoming: incoming, authenticatedSenderID: sender)
                if entry["expected_rejected_when_local_nil"] as? Bool == true {
                    XCTAssertNil(merged, id)
                } else {
                    let obj = try XCTUnwrap(merged, id)
                    let vm = try XCTUnwrap(TabSplitCollabCodec.parseState(from: obj), id)
                    XCTAssertEqual(vm.creditorID, entry["expected_normalized_creditor_id"] as? String, id)
                }
            }
        }
    }

    func testTabSplitNonSharePrefixParticipantItemBlockedInMergeAndParseState() throws {
        let now: Int64 = 1_765_670_400_000
        let splitID = UUID()
        let creditor = UUID()
        let debtor = UUID()
        let creditorKey = creditor.uuidString.lowercased()
        let debtorKey = debtor.uuidString.lowercased()
        let basePayload = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            title: "Dinner",
            currency: "USD",
            totalMinor: 10000,
            creditorID: creditor,
            mode: .equal,
            sharesMinor: [creditorKey: 5000, debtorKey: 5000],
            creditorRails: [],
            nowMs: now
        )
        let baseObj = try XCTUnwrap(
            VipiCollabReducer.merge(local: nil, incoming: basePayload, authenticatedSenderID: creditorKey, nowMs: now))
        let attackHlc = VipiCollabHLC(
            epochMs: now + 5000, seq: 0, actor: VipiCollabHLC.actorTag(from: creditorKey))!.rawValue
        let bypassItems: [String: CollabItem] = [
            "z:\(debtorKey)": CollabItem(
                rank: "z9", deleted: false, hlc: attackHlc,
                data: ["participant_id": .string(debtorKey), "amount_minor": .int(99999)]
            )
        ]
        for op in [VipiCollabOp.patch, .snapshot] {
            let bypassPayload = VipiCollabPayload(
                id: splitID.uuidString.lowercased(),
                kind: .tabSplit,
                op: op,
                hlc: attackHlc,
                items: bypassItems
            )
            let merged = try XCTUnwrap(
                VipiCollabReducer.merge(
                    local: baseObj, incoming: bypassPayload, authenticatedSenderID: creditorKey, nowMs: now + 5000))
            XCTAssertNil(merged.items["z:\(debtorKey)"], "Bypass item must be frozen on \(op.rawValue)")
            XCTAssertEqual(TabSplitCollabCodec.parseState(from: merged)?.sharesMinor[debtorKey], 5000)
        }
        // Even if a stored object already contains a non-share: participant item, parseState ignores it.
        var tamperedObj = baseObj
        tamperedObj.items["z:\(debtorKey)"] = bypassItems["z:\(debtorKey)"]
        XCTAssertEqual(TabSplitCollabCodec.parseState(from: tamperedObj)?.sharesMinor[debtorKey], 5000)
    }
}
