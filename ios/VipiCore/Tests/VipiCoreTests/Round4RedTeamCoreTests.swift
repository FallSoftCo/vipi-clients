import Foundation
import Testing
@testable import VipiCore

@Suite("Round 4 Red-Team VipiCore Regression Tests")
struct Round4RedTeamCoreTests {

    // MARK: - R4-P0-8: Remote 1-Message Crash Loop Elimination (1e20, Int64.max, Int64.min)

    @Test("CollabJsonValue.intValue never traps on out-of-range doubles (1e20, -1e20, NaN, Inf)")
    func collabJsonValueOutOfRangeDoubles() {
        #expect(CollabJsonValue.double(1e20).intValue == nil)
        #expect(CollabJsonValue.double(-1e20).intValue == nil)
        #expect(CollabJsonValue.double(1e300).intValue == nil)
        #expect(CollabJsonValue.double(Double.nan).intValue == nil)
        #expect(CollabJsonValue.double(Double.infinity).intValue == nil)
        #expect(CollabJsonValue.double(-Double.infinity).intValue == nil)
        #expect(CollabJsonValue.double(42.5).intValue == nil)
        #expect(CollabJsonValue.double(42.0).intValue == 42)
        #expect(CollabJsonValue.int(Int64.max).intValue == Int64.max)
        #expect(CollabJsonValue.int(Int64.min).intValue == Int64.min)
    }

    @Test("DecisionViewModel.isActive never overflows on Int64.max and caps absurd event dates")
    func decisionIsActiveInt64MaxNoTrap() throws {
        let now: Int64 = 1_765_670_400_000
        let extreme = DecisionViewModel(
            decisionID: UUID().uuidString.lowercased(),
            title: "Extreme",
            summary: "Extreme",
            eventDateMs: Int64.max,
            sourceMsgID: nil,
            archived: false,
            updatedAtMs: now
        )
        #expect(extreme.isActive(nowMs: now))

        // Crafted wire object with event_date_ms = Int64.max drops absurd date cleanly in parseState.
        let id = UUID().uuidString.lowercased()
        let hlc = VipiCollabHLC(epochMs: now, seq: 0, actor: "aaaaaaaa")!.rawValue
        let obj = VipiCollabObject(
            id: id,
            kind: .decision,
            hlc: hlc,
            title: "Dinner",
            fields: [
                "summary": CollabRegister(v: .string("Dinner"), hlc: hlc),
                "event_date_ms": CollabRegister(v: .int(Int64.max), hlc: hlc)
            ],
            updatedAtMs: now
        )
        let parsed = try #require(DecisionCollabCodec.parseState(from: obj))
        #expect(parsed.eventDateMs == nil)
        #expect(parsed.isActive(nowMs: now))
    }

    @Test("TabSplitCurrency.format and decimalString never trap on Int64.min and parseUserAmount guards JPY/max")
    func tabSplitCurrencyInt64MinAndParseGuards() {
        #expect(TabSplitCurrency.decimalString(minor: Int64.min, currency: "USD") == "-92233720368547758.08")
        #expect(TabSplitCurrency.decimalString(minor: Int64.min, currency: "JPY") == "-9223372036854775808")
        #expect(TabSplitCurrency.format(minor: Int64.min, currency: "USD").hasPrefix("-$"))
        #expect(TabSplitCurrency.format(minor: Int64.min, currency: "JPY").hasPrefix("-¥"))

        // Zero-decimal currencies accept exact zero fractional tails ("50.00" -> 50)
        // and reject non-zero fractional input ("50.50" -> nil) per receipt-currency-vectors-v1.json.
        #expect(TabSplitCurrency.parseUserAmount("50.00", currency: "JPY") == 50)
        #expect(TabSplitCurrency.parseUserAmount("50.00", currency: "KRW") == 50)
        #expect(TabSplitCurrency.parseUserAmount("50.50", currency: "JPY") == nil)
        #expect(TabSplitCurrency.parseUserAmount("50.50", currency: "KRW") == nil)
        #expect(TabSplitCurrency.parseUserAmount("5,000", currency: "JPY") == 5000)
        // Upper bound enforcement.
        #expect(TabSplitCurrency.parseUserAmount("99999999999", currency: "JPY") == nil)
        #expect(TabSplitCurrency.parseUserAmount("10000001.00", currency: "USD") == nil)
        #expect(TabSplitCurrency.parseUserAmount("35.50", currency: "USD") == 3550)
    }

    @Test("TabSplitCollabCodec rejects out-of-range total_minor and splitByWeights handles Infinity safely")
    func tabSplitBoundsAndWeightedInfinity() {
        let now: Int64 = 1_765_670_400_000
        let hlc = VipiCollabHLC(epochMs: now, seq: 0, actor: "aaaaaaaa")!.rawValue
        let creditor = UUID().uuidString.lowercased()
        let oversized = VipiCollabObject(
            id: UUID().uuidString.lowercased(),
            kind: .tabSplit,
            hlc: hlc,
            title: "Bill",
            fields: [
                "creditor_id": CollabRegister(v: .string(creditor), hlc: hlc),
                "currency": CollabRegister(v: .string("USD"), hlc: hlc),
                "total_minor": CollabRegister(v: .int(Int64.min), hlc: hlc)
            ],
            updatedAtMs: now
        )
        #expect(TabSplitCollabCodec.parseState(from: oversized) == nil)

        let overMax = VipiCollabObject(
            id: UUID().uuidString.lowercased(),
            kind: .tabSplit,
            hlc: hlc,
            title: "Bill",
            fields: [
                "creditor_id": CollabRegister(v: .string(creditor), hlc: hlc),
                "currency": CollabRegister(v: .string("USD"), hlc: hlc),
                "total_minor": CollabRegister(v: .int(TabSplitCurrency.maxAmountMinor + 1), hlc: hlc)
            ],
            updatedAtMs: now
        )
        #expect(TabSplitCollabCodec.parseState(from: overMax) == nil)

        // Two Double.greatestFiniteMagnitude weights overflow sum to +Infinity -> must return empty, never trap.
        let infWeights: [String: Double] = [
            "a": Double.greatestFiniteMagnitude,
            "b": Double.greatestFiniteMagnitude
        ]
        #expect(TabSplitCalculator.splitByWeights(totalMinor: 1000, weights: infWeights).isEmpty)
    }

    // MARK: - R4-P0-9 + R4-P0-10 + R4-P1-27 + R4-P2-2: CRDT Caps, TabSplit Auth, HLC Clamp & Digest Sort

    @Test("Two-step PATCH-before-CREATE tab_split creditor spoof is rejected and non-creditor writes blocked")
    func tabSplitTwoStepPatchSpoofBlocked() throws {
        let now: Int64 = 1_765_670_400_000
        let splitID = UUID()
        let alice = UUID()
        let mallory = UUID()
        let aliceKey = alice.uuidString.lowercased()
        let malloryKey = mallory.uuidString.lowercased()
        let hlc1 = VipiCollabHLC(epochMs: now, seq: 0, actor: VipiCollabHLC.actorTag(from: malloryKey))!.rawValue

        // Step 1: Mallory sends PATCH before CREATE -> must return nil (no creditor-less stub!).
        let prePatch = VipiCollabPayload(
            id: splitID.uuidString.lowercased(),
            kind: .tabSplit,
            op: .patch,
            hlc: hlc1,
            fields: ["note": CollabRegister(v: .string("stub"), hlc: hlc1)],
            actorState: [malloryKey: ["status": CollabRegister(v: .string("x"), hlc: hlc1)]]
        )
        #expect(
            VipiCollabReducer.merge(local: nil, incoming: prePatch, authenticatedSenderID: malloryKey, nowMs: now)
                == nil)

        // Creditor-less CREATE also rejected.
        let creditorlessCreate = VipiCollabPayload(
            id: splitID.uuidString.lowercased(),
            kind: .tabSplit,
            op: .create,
            hlc: hlc1,
            title: "No Creditor",
            fields: ["currency": CollabRegister(v: .string("USD"), hlc: hlc1)]
        )
        #expect(
            VipiCollabReducer.merge(
                local: nil, incoming: creditorlessCreate, authenticatedSenderID: malloryKey, nowMs: now) == nil
        )

        // Legitimate Alice CREATE succeeds.
        let validCreate = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            title: "Dinner",
            currency: "USD",
            totalMinor: 4000,
            creditorID: alice,
            mode: .equal,
            sharesMinor: [aliceKey: 2000, malloryKey: 2000],
            creditorRails: [],
            nowMs: now
        )
        let created = try #require(
            VipiCollabReducer.merge(local: nil, incoming: validCreate, authenticatedSenderID: aliceKey, nowMs: now)
        )

        // Mallory cannot write arbitrary fields or arbitrary items on Alice's tab_split, only her own actorState.
        let hlc2 = VipiCollabHLC(epochMs: now + 5000, seq: 0, actor: VipiCollabHLC.actorTag(from: malloryKey))!.rawValue
        let roguePatch = VipiCollabPayload(
            id: splitID.uuidString.lowercased(),
            kind: .tabSplit,
            op: .patch,
            hlc: hlc2,
            fields: ["injected_field": CollabRegister(v: .string("pwn"), hlc: hlc2)],
            items: ["injected_item": CollabItem(rank: "a5", deleted: false, hlc: hlc2, data: ["x": .int(1)])],
            actorState: [malloryKey: ["payment_status": CollabRegister(v: .string("claimed_paid"), hlc: hlc2)]]
        )
        let merged = try #require(
            VipiCollabReducer.merge(
                local: created, incoming: roguePatch, authenticatedSenderID: malloryKey, nowMs: now + 5000)
        )
        #expect(merged.fields["injected_field"] == nil)
        #expect(merged.items["injected_item"] == nil)
        #expect(merged.actorState[malloryKey]?["payment_status"]?.v == .string("claimed_paid"))
    }

    @Test("CRDT post-merge caps enforce fields<=128, items<=256, per-kind actors 500/64, and 64 KiB byte cap")
    func crdtPostMergeCapsAndValueBounds() throws {
        let now: Int64 = 1_765_670_400_000
        let objID = UUID().uuidString.lowercased()
        let hlc1 = VipiCollabHLC(epochMs: now, seq: 0, actor: "aaaaaaaa")!.rawValue
        let hlc2 = VipiCollabHLC(epochMs: now + 1000, seq: 0, actor: "bbbbbbbb")!.rawValue

        // String > 4096 UTF-8 bytes rejected in validation.
        let hugeString = String(repeating: "a", count: CollabJsonValue.maxStringUTF8Bytes + 1)
        let invalidStringPayload = VipiCollabPayload(
            id: objID,
            kind: .checklist,
            op: .create,
            hlc: hlc1,
            fields: ["huge": CollabRegister(v: .string(hugeString), hlc: hlc1)]
        )
        #expect(invalidStringPayload.validated() == nil)

        // Post-merge fields cap <= 128 across 2 valid payloads (80 + 80 = 160 -> capped at 128).
        var fieldsA: [String: CollabRegister] = [:]
        var fieldsB: [String: CollabRegister] = [:]
        for i in 0..<80 {
            fieldsA[String(format: "f_%03d", i)] = CollabRegister(v: .int(Int64(i)), hlc: hlc1)
            fieldsB[String(format: "g_%03d", i)] = CollabRegister(v: .int(Int64(i)), hlc: hlc2)
        }
        let objA = try #require(
            VipiCollabReducer.merge(
                local: nil,
                incoming: VipiCollabPayload(id: objID, kind: .checklist, op: .create, hlc: hlc1, fields: fieldsA),
                nowMs: now
            )
        )
        let objAB = try #require(
            VipiCollabReducer.merge(
                local: objA,
                incoming: VipiCollabPayload(id: objID, kind: .checklist, op: .patch, hlc: hlc2, fields: fieldsB),
                nowMs: now + 1000
            )
        )
        #expect(objAB.fields.count == VipiCollabPayload.maxFieldsCount)

        // Per-kind actor cap: 500 for decision/availability vs 64 for checklist/trip/tabSplit.
        #expect(VipiCollabPayload.maxActorsCount(for: .availability) == 500)
        #expect(VipiCollabPayload.maxActorsCount(for: .decision) == 500)
        #expect(VipiCollabPayload.maxActorsCount(for: .checklist) == 64)
        #expect(VipiCollabPayload.maxActorsCount(for: .tabSplit) == 64)

        // 64 KiB serialized cap rejects bloating patch and preserves local object.
        let chunk = String(repeating: "z", count: 3500)
        var bloatFields: [String: CollabRegister] = [:]
        for i in 0..<25 {
            bloatFields["big_\(i)"] = CollabRegister(v: .string(chunk), hlc: hlc2)
        }
        let afterBloat = try #require(
            VipiCollabReducer.merge(
                local: objA,
                incoming: VipiCollabPayload(id: objID, kind: .checklist, op: .patch, hlc: hlc2, fields: bloatFields),
                nowMs: now + 1000
            )
        )
        #expect(afterBloat == objA)
    }

    @Test("Far-future HLC clock poisoning is clamped to nowMs + 24h")
    func farFutureHLCClamped() throws {
        let now: Int64 = 1_765_670_400_000
        let objID = UUID().uuidString.lowercased()
        let poisonedHLC = "9223372036854775807-9999-zzzzzzzz"
        let attack = VipiCollabPayload(
            id: objID,
            kind: .checklist,
            op: .create,
            hlc: poisonedHLC,
            title: "Poisoned",
            fields: ["k": CollabRegister(v: .string("locked"), hlc: poisonedHLC)]
        )
        let merged = try #require(VipiCollabReducer.merge(local: nil, incoming: attack, nowMs: now))
        let parsedObjHLC = try #require(VipiCollabHLC.parse(merged.hlc))
        let fieldHLC = try #require(merged.fields["k"]?.hlc)
        let parsedFieldHLC = try #require(VipiCollabHLC.parse(fieldHLC))
        #expect(parsedObjHLC.epochMs == now + VipiCollabHLC.maxFutureSkewMs)
        #expect(parsedFieldHLC.epochMs == now + VipiCollabHLC.maxFutureSkewMs)

        // After 25h, a legitimate update MUST supersede the clamped poisoned register!
        let later = now + VipiCollabHLC.maxFutureSkewMs + 3_600_000
        let honestHLC = VipiCollabHLC(epochMs: later, seq: 0, actor: "aaaaaaaa")!.rawValue
        let recovery = VipiCollabPayload(
            id: objID,
            kind: .checklist,
            op: .patch,
            hlc: honestHLC,
            fields: ["k": CollabRegister(v: .string("recovered"), hlc: honestHLC)]
        )
        let recovered = try #require(VipiCollabReducer.merge(local: merged, incoming: recovery, nowMs: later))
        #expect(recovered.fields["k"]?.v == .string("recovered"))
    }

    // MARK: - R4-P1-29: Currency-Mismatch Deep-Link Financial Amplification Guard

    @Test("PaymentDeepLinkBuilder blocks cross-currency amplification on fixed-currency rails")
    func paymentDeepLinkCurrencyMismatchBlocked() throws {
        let venmoUSD = PaymentRail(kind: .venmo, handle: "maya-chen", currency: "USD", priority: 1)
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: venmoUSD, amountMinor: 50_000, currency: "KRW", memo: "BBQ") == nil
        )
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: venmoUSD, amountMinor: 5_000, currency: "JPY", memo: "Ramen")
                == nil)
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: venmoUSD, amountMinor: 5_000, currency: "EUR", memo: "Tapas")
                == nil)
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: venmoUSD, amountMinor: 5_000, currency: "USD", memo: "Dinner")
                != nil)

        let upiINR = PaymentRail(kind: .upi, handle: "maya@okaxis", currency: "INR", priority: 1)
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: upiINR, amountMinor: 5_000, currency: "USD", memo: "Dinner") == nil
        )
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: upiINR, amountMinor: 5_000, currency: "INR", memo: "Chai") != nil)

        let monzoGBP = PaymentRail(kind: .monzo, handle: "mayac", currency: "GBP", priority: 1)
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: monzoGBP, amountMinor: 5_000, currency: "USD", memo: "Dinner")
                == nil)
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: monzoGBP, amountMinor: 5_000, currency: "GBP", memo: "Pub") != nil)

        let pixBRL = PaymentRail(
            kind: .pixEvp, handle: "123e4567-e89b-12d3-a456-426614174000", currency: "BRL", priority: 1)
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: pixBRL, amountMinor: 5_000, currency: "USD", memo: "Dinner") == nil
        )
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: pixBRL, amountMinor: 5_000, currency: "BRL", memo: "Cafe") != nil)

        let cashappUSD = PaymentRail(kind: .cashapp, handle: "mayachen", currency: "USD", priority: 1)
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: cashappUSD, amountMinor: 50_000, currency: "KRW", memo: "BBQ")
                == nil)
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: cashappUSD, amountMinor: 5_000, currency: "GBP", memo: "Pub")
                == nil)
        #expect(
            PaymentDeepLinkBuilder.buildAction(rail: cashappUSD, amountMinor: 5_000, currency: "USD", memo: "Lunch")
                != nil)

        // PayPal.me carries explicit currency suffix -> safe across currencies!
        let paypalUSD = PaymentRail(kind: .paypal, handle: "mayachen", currency: "USD", priority: 2)
        let paypalJPY = try #require(
            PaymentDeepLinkBuilder.buildAction(rail: paypalUSD, amountMinor: 5_000, currency: "JPY", memo: "Ramen")
        )
        #expect(paypalJPY.url?.absoluteString == "https://paypal.me/mayachen/5000JPY")

        // prioritizedRails puts currency-compatible PayPal ahead of incompatible Venmo for KRW.
        let ordered = PaymentDeepLinkBuilder.prioritizedRails(
            creditorRails: [venmoUSD, paypalUSD],
            debtorRails: [venmoUSD],
            currency: "KRW"
        )
        #expect(ordered.first?.kind == .paypal)
    }

    // MARK: - R4-P1-1: CallSignalPayload transportUrgency = "call_cancel"

    @Test("CallSignalPayload maps hangup and busy to transportUrgency call_cancel while staying silent")
    func callSignalHangupAndBusyUrgency() {
        let cid = UUID()
        let offer = CallSignalPayload.makeOffer(callID: cid, sdp: "v=0\r\n", sentAtMs: 1_765_670_400_000)
        #expect(offer.transportUrgency == "call")
        #expect(!offer.shouldSendSilently)

        let hangup = CallSignalPayload.makeHangup(callID: cid, reason: .declined, sentAtMs: 1_765_670_401_000)
        #expect(hangup.transportUrgency == "call_cancel")
        #expect(hangup.shouldSendSilently)

        let busy = CallSignalPayload.makeBusy(callID: cid, sentAtMs: 1_765_670_401_000)
        #expect(busy.transportUrgency == "call_cancel")
        #expect(busy.shouldSendSilently)

        let answer = CallSignalPayload.makeAnswer(callID: cid, sdp: "v=0\r\n", sentAtMs: 1_765_670_402_000)
        #expect(answer.transportUrgency == nil)
        #expect(answer.shouldSendSilently)
    }

    // MARK: - R4-P2-5: PhotoVisionPipelineCore NaN Safety

    @Test("PhotoVisionPipelineCore handles NaN and Infinity floats without trapping")
    func photoVisionNaNGuards() {
        let rect = PhotoVisionNormalizedRect(x1: .nan, y1: .infinity, x2: -.infinity, y2: .nan)
        let box = rect.toPhotoVisionBox()
        #expect(box.x1 == 0 && box.y1 == 0 && box.x2 == 1 && box.y2 == 1)

        let normalized = PhotoVisionPipelineCore.l2Normalize([.nan, 1.0, .infinity])
        #expect(normalized == [0, 0, 0])

        let dot = PhotoVisionPipelineCore.dotProduct([1, 2], matrix: [.nan, 1], row: 0, dim: 2)
        #expect(dot == 0)
    }
}
