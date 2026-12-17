import Foundation
import Testing
@testable import VipiCore

@Suite("Wave 6B-1 Core")
struct Wave6B1CoreTests {

    // MARK: - VipiCollab CRDT Spine

    @Test("HLC parsing, ordering, and monotonicity")
    func hlcOrderingAndMonotonicity() {
        let a = VipiCollabHLC.parse("1765670400000-0001-aabbccdd")
        let b = VipiCollabHLC.parse("1765670400000-0002-00000001")
        let c = VipiCollabHLC.parse("1765670400001-0000-00000001")
        #expect(a != nil)
        #expect(b != nil)
        #expect(c != nil)
        #expect(a! < b!)
        #expect(b! < c!)
        #expect(
            VipiCollabHLC.compare("1765670400000-0001-aaaaaaaa", "1765670400000-0001-bbbbbbbb") == .orderedAscending)
        #expect(VipiCollabHLC.parse("bad-hlc") == nil)
        #expect(VipiCollabHLC.parse("1765670400000-12-aabbccdd") == nil)

        // Clock rollback still advances seq monotonically.
        let t1 = VipiCollabHLC.next(nowMs: 5000, last: nil, actorID: "DEADBEEF-1111-2222-3333-444455556666")
        #expect(t1.rawValue == "5000-0000-deadbeef")
        let t2 = VipiCollabHLC.next(nowMs: 4000, last: t1, actorID: "DEADBEEF-1111-2222-3333-444455556666")
        #expect(t2.rawValue == "5000-0001-deadbeef")
        #expect(t1 < t2)
    }

    @Test("FractionalIndex produces strictly ordered ranks across head, middle, and tail inserts")
    func fractionalIndexOrdering() {
        var ranks = [FractionalIndex.initial()]
        // Append 25 items to tail.
        for _ in 0..<25 {
            let next = FractionalIndex.between(ranks.last, nil)
            #expect(ranks.last! < next)
            ranks.append(next)
        }
        // Prepend 10 items to head.
        for _ in 0..<10 {
            let prev = FractionalIndex.between(nil, ranks.first)
            #expect(prev < ranks.first!)
            ranks.insert(prev, at: 0)
        }
        // Insert 20 items repeatedly between two adjacent items.
        var left = "a0"
        let right = "a1"
        for _ in 0..<20 {
            let mid = FractionalIndex.between(left, right)
            #expect(left < mid)
            #expect(mid < right)
            left = mid
        }
    }

    @Test("VipiCollab CRDT merge is commutative, associative, idempotent with deterministic 8-hex digest")
    func collabCrdtMergePropertiesAndWireSchema() throws {
        let objID = UUID().uuidString.lowercased()
        let alice = UUID().uuidString.lowercased()
        let bob = UUID().uuidString.lowercased()
        let hlc1 = VipiCollabHLC.next(nowMs: 1_765_670_400_000, last: nil, actorID: alice).rawValue
        let hlc2 = VipiCollabHLC.next(nowMs: 1_765_670_401_000, last: nil, actorID: bob).rawValue
        let hlc3 = VipiCollabHLC.next(nowMs: 1_765_670_402_000, last: nil, actorID: alice).rawValue

        let createPayload = VipiCollabReducer.makePayload(
            id: objID,
            kind: .tabSplit,
            op: .create,
            hlc: hlc1,
            title: "Dinner at Osteria",
            fields: [
                "creditor_id": CollabRegister(v: .string(alice), hlc: hlc1),
                "currency": CollabRegister(v: .string("USD"), hlc: hlc1),
                "total_minor": CollabRegister(v: .int(14200), hlc: hlc1)
            ],
            items: [
                "dish-1": CollabItem(rank: "a0", deleted: false, hlc: hlc1, data: ["label": .string("Pasta")]),
                "dish-2": CollabItem(rank: "a1", deleted: false, hlc: hlc1, data: ["label": .string("Wine")])
            ],
            actorState: [
                alice: ["status": CollabRegister(v: .string("confirmed"), hlc: hlc1)]
            ]
        )

        // Verify exact wire JSON schema keys.
        let encoded = try JSONEncoder().encode(createPayload)
        let jsonObject = try #require(JSONSerialization.jsonObject(with: encoded) as? [String: Any])
        #expect(jsonObject["version"] as? Int == 1)
        #expect(jsonObject["id"] as? String == objID)
        #expect(jsonObject["kind"] as? String == "tab_split")
        #expect(jsonObject["op"] as? String == "create")
        #expect(jsonObject["hlc"] as? String == hlc1)
        #expect(jsonObject["title"] as? String == "Dinner at Osteria")
        #expect(jsonObject["fields"] is [String: Any])
        #expect(jsonObject["items"] is [String: Any])
        #expect(jsonObject["actor_state"] is [String: Any])
        let digestHex = try #require(jsonObject["digest"] as? String)
        #expect(digestHex.count == 8)

        let decoded = try JSONDecoder().decode(VipiCollabPayload.self, from: encoded)
        #expect(decoded == createPayload)

        // Concurrent patches from Bob (debtor actor_state) and Alice (creditor items/fields + actor_state).
        let bobPatch = VipiCollabReducer.makePayload(
            id: objID,
            kind: .tabSplit,
            op: .patch,
            hlc: hlc2,
            actorState: [
                bob: ["status": CollabRegister(v: .string("claimed_paid"), hlc: hlc2)]
            ]
        )
        let alicePatch = VipiCollabReducer.makePayload(
            id: objID,
            kind: .tabSplit,
            op: .patch,
            hlc: hlc3,
            fields: ["note": CollabRegister(v: .string("Great pasta"), hlc: hlc3)],
            items: [
                "dish-2": CollabItem(rank: "a1", deleted: true, hlc: hlc3, data: ["label": .string("Wine")]),
                "dish-3": CollabItem(rank: "a0V", deleted: false, hlc: hlc3, data: ["label": .string("Tiramisu")])
            ],
            actorState: [
                alice: ["settled_\(bob)": CollabRegister(v: .string("confirmed"), hlc: hlc3)]
            ]
        )

        // Order 1: create -> bob -> alice
        let m1a = VipiCollabReducer.merge(local: nil, incoming: createPayload, authenticatedSenderID: alice)
        let m1b = VipiCollabReducer.merge(local: m1a, incoming: bobPatch, authenticatedSenderID: bob)
        let m1c = VipiCollabReducer.merge(local: m1b, incoming: alicePatch, authenticatedSenderID: alice)

        // Order 2: create -> alice -> bob
        let m2a = VipiCollabReducer.merge(local: nil, incoming: createPayload, authenticatedSenderID: alice)
        let m2b = VipiCollabReducer.merge(local: m2a, incoming: alicePatch, authenticatedSenderID: alice)
        let m2c = VipiCollabReducer.merge(local: m2b, incoming: bobPatch, authenticatedSenderID: bob)

        let state1 = try #require(m1c)
        let state2 = try #require(m2c)
        #expect(state1.digest == state2.digest)
        #expect(state1.fields == state2.fields)
        #expect(state1.items == state2.items)
        #expect(state1.actorState == state2.actorState)

        // Ordered active items exclude tombstoned dish-2 and sort dish-1 ("a0") before dish-3 ("a0V").
        let activeIDs = state1.orderedActiveItems().map(\.id)
        #expect(activeIDs == ["dish-1", "dish-3"])

        // Idempotency: re-applying bobPatch does not alter state or digest.
        let reapplied = try #require(
            VipiCollabReducer.merge(local: state1, incoming: bobPatch, authenticatedSenderID: bob))
        #expect(reapplied.digest == state1.digest)

        // Security: patch from Bob attempting to spoof Alice's actor_state is ignored.
        let spoofPatch = VipiCollabReducer.makePayload(
            id: objID,
            kind: .tabSplit,
            op: .patch,
            hlc: VipiCollabHLC.next(nowMs: 1_765_670_499_000, last: nil, actorID: bob).rawValue,
            actorState: [
                alice: ["settled_\(bob)": CollabRegister(v: .string("spoofed"), hlc: "1765670499000-0000-00000001")]
            ]
        )
        let afterSpoof = try #require(
            VipiCollabReducer.merge(local: state1, incoming: spoofPatch, authenticatedSenderID: bob))
        #expect(afterSpoof.actorState[alice]?["settled_\(bob)"]?.v.stringValue == "confirmed")

        // Fault tolerance: malformed JSON decodes to nil wrapper value without throwing.
        let malformed = Data("{\"version\":999,\"bad\":true}".utf8)
        let wrapped = try JSONDecoder().decode(EncodedCollabObject.self, from: malformed)
        #expect(wrapped.value == nil)
    }

    // MARK: - Call Me Models

    @Test("CallMePayload matches exact cross-platform wire schema and silent/expiry rules")
    func callMeWireSchemaAndLifecycle() throws {
        let nowMs: Int64 = 1_765_670_400_000
        let pingID = UUID()
        let req = CallMePayload.makeRequest(
            id: pingID,
            urgency: .soon,
            preset: .in20Min,
            topic: "Quick question about dinner",
            nowMs: nowMs
        )
        let data = try JSONEncoder().encode(req)
        let json = try #require(JSONSerialization.jsonObject(with: data) as? [String: Any])
        #expect(json["version"] as? Int == 1)
        #expect(json["id"] as? String == pingID.uuidString.lowercased())
        #expect(json["action"] as? String == "request")
        #expect(json["urgency"] as? String == "soon")
        #expect(json["window"] as? String == "after_delay")
        #expect(json["delay_min"] as? Int == 20)
        #expect(json["expires_at_ms"] as? Int64 == nowMs + (6 * 60 + 20) * 60 * 1000)
        #expect(CallMeTimingPreset.after1Hr.ttlMs == (6 * 60 + 60) * 60 * 1000)
        #expect(json["topic"] as? String == "Quick question about dinner")

        let decoded = try JSONDecoder().decode(CallMePayload.self, from: data)
        #expect(decoded == req)
        #expect(!req.shouldSendSilently)

        // Casual sends silently; Urgent does not; follow-up ack/cancel/resolved send silently.
        let casual = CallMePayload.makeRequest(urgency: .casual, preset: .whenFree, topic: nil, nowMs: nowMs)
        #expect(casual.shouldSendSilently)
        let urgent = CallMePayload.makeRequest(
            urgency: .urgent, preset: .freeFor30m, topic: "Gate changed", nowMs: nowMs)
        #expect(!urgent.shouldSendSilently)
        #expect(urgent.makeFollowUp(action: .ack).shouldSendSilently)
        #expect(urgent.makeFollowUp(action: .cancel).shouldSendSilently)
        #expect(urgent.makeFollowUp(action: .resolved).shouldSendSilently)

        // Topic sanitization replaces CR/LF with space BEFORE stripping controls, and truncates to 80 chars.
        let longTopic = String(repeating: "a", count: 120) + "\u{0007}\u{0000}"
        let sanitized = CallMePayload.sanitizeTopic(longTopic)
        #expect(sanitized?.count == 80)
        #expect(CallMePayload.sanitizeTopic("Hello\nworld") == "Hello world")
        #expect(CallMePayload.sanitizeTopic("Line1\r\nLine2\rLine3") == "Line1 Line2 Line3")

        // Expiry and snooze actionability checks.
        var record = CallMeActiveRecord(
            payload: urgent,
            peerID: UUID().uuidString.lowercased(),
            outgoing: false,
            createdAtMs: nowMs
        )
        #expect(record.isActionable(at: nowMs + 1000))
        #expect(record.inboxBadgeText == "Wants a call · Urgent")
        record.snoozedUntilMs = nowMs + 10_000
        #expect(!record.isActionable(at: nowMs + 5_000, includeSnoozed: false))
        #expect(record.isActionable(at: nowMs + 10_000, includeSnoozed: false))
        #expect(!record.isActionable(at: urgent.expiresAtMs))

        // Malformed wire payload fails fault-tolerantly.
        let bad = try JSONDecoder().decode(
            EncodedCallMePayload.self, from: Data("{\"version\":1,\"action\":\"nope\"}".utf8))
        #expect(bad.value == nil)
    }

    // MARK: - Payment Handle Validator & Deep Link Builder

    @Test("PaymentHandleValidator accepts valid handles across all 11 rails and rejects phishing/injection inputs")
    func paymentHandleValidatorStrictAllowlists() {
        #expect(PaymentHandleValidator.normalizeAndValidate("@maya-chen", kind: .venmo) == "maya-chen")
        #expect(PaymentHandleValidator.normalizeAndValidate("$MayaChen", kind: .cashapp) == "MayaChen")
        #expect(PaymentHandleValidator.normalizeAndValidate("mayachen", kind: .paypal) == "mayachen")
        #expect(PaymentHandleValidator.normalizeAndValidate("@mayac", kind: .revolut) == "mayac")
        #expect(PaymentHandleValidator.normalizeAndValidate("mayachen", kind: .monzo) == "mayachen")
        #expect(PaymentHandleValidator.normalizeAndValidate("mayachen", kind: .wise) == "mayachen")
        #expect(PaymentHandleValidator.normalizeAndValidate("Maya.C@okaxis", kind: .upi) == "maya.c@okaxis")
        #expect(
            PaymentHandleValidator.normalizeAndValidate(
                "123E4567-E89B-12D3-A456-426614174000", kind: .pixEvp
            ) == "123e4567-e89b-12d3-a456-426614174000"
        )
        #expect(PaymentHandleValidator.normalizeAndValidate("maya@example.com", kind: .zelle) == "maya@example.com")
        #expect(PaymentHandleValidator.normalizeAndValidate("+15551234567", kind: .appleCash) == "+15551234567")
        #expect(
            PaymentHandleValidator.normalizeAndValidate("DE89 3704 0044 0532 0130 00", kind: .sepaIban)
                == "DE89370400440532013000"
        )

        // Reject URLs, query/fragment injection, traversal, spaces, control chars, Unicode confusables, bad IBAN.
        #expect(PaymentHandleValidator.normalizeAndValidate("https://evil.com/pay", kind: .venmo) == nil)
        #expect(PaymentHandleValidator.normalizeAndValidate("venmo://paycharge?txn=pay", kind: .venmo) == nil)
        #expect(PaymentHandleValidator.normalizeAndValidate("maya?amount=9999", kind: .venmo) == nil)
        #expect(PaymentHandleValidator.normalizeAndValidate("maya#frag", kind: .paypal) == nil)
        #expect(PaymentHandleValidator.normalizeAndValidate("../admin", kind: .revolut) == nil)
        #expect(PaymentHandleValidator.normalizeAndValidate("maya chen", kind: .venmo) == nil)
        #expect(PaymentHandleValidator.normalizeAndValidate("maya\u{0000}chen", kind: .venmo) == nil)
        // Cyrillic 'а' confusable must be rejected by strict ASCII allowlist.
        #expect(PaymentHandleValidator.normalizeAndValidate("mаya-chen", kind: .venmo) == nil)
        #expect(PaymentHandleValidator.normalizeAndValidate("DE00 3704 0044 0532 0130 00", kind: .sepaIban) == nil)
        #expect(PaymentHandleValidator.normalizeAndValidate("not-a-uuid", kind: .pixEvp) == nil)
        #expect(PaymentHandleValidator.normalizeAndValidate("123invalid", kind: .cashapp) == nil)
    }

    @Test("PaymentDeepLinkBuilder synthesizes exact local deep links and marks PII rails copy-only")
    func paymentDeepLinkSynthesis() throws {
        let venmo = try #require(
            PaymentDeepLinkBuilder.buildAction(
                rail: PaymentRail(kind: .venmo, handle: "maya-chen", currency: "USD", priority: 1),
                amountMinor: 3550,
                currency: "USD",
                memo: "Dinner at Osteria"
            )
        )
        #expect(!venmo.isCopyOnly)
        #expect(
            venmo.url?.absoluteString
                == "venmo://paycharge?txn=pay&recipients=maya-chen&amount=35.50&note=Dinner%20at%20Osteria"
        )

        let cashapp = try #require(
            PaymentDeepLinkBuilder.buildAction(
                rail: PaymentRail(kind: .cashapp, handle: "mayachen", currency: "USD", priority: 1),
                amountMinor: 3550,
                currency: "USD",
                memo: "Dinner"
            )
        )
        #expect(cashapp.url?.absoluteString == "https://cash.app/$mayachen/35.50")

        let paypal = try #require(
            PaymentDeepLinkBuilder.buildAction(
                rail: PaymentRail(kind: .paypal, handle: "mayachen", currency: "EUR", priority: 1),
                amountMinor: 1450,
                currency: "EUR",
                memo: "Tapas"
            )
        )
        #expect(paypal.url?.absoluteString == "https://paypal.me/mayachen/14.50EUR")

        let upi = try #require(
            PaymentDeepLinkBuilder.buildAction(
                rail: PaymentRail(kind: .upi, handle: "maya@okaxis", currency: "INR", priority: 1),
                amountMinor: 45000,
                currency: "INR",
                memo: "Chai"
            )
        )
        #expect(upi.url?.absoluteString == "upi://pay?pa=maya@okaxis&am=450.00&cu=INR&tn=Chai")

        let revolut = try #require(
            PaymentDeepLinkBuilder.buildAction(
                rail: PaymentRail(kind: .revolut, handle: "mayac", currency: "GBP", priority: 1),
                amountMinor: 2000,
                currency: "GBP",
                memo: "Pub"
            )
        )
        #expect(revolut.url?.absoluteString == "https://revolut.me/mayac")

        let monzo = try #require(
            PaymentDeepLinkBuilder.buildAction(
                rail: PaymentRail(kind: .monzo, handle: "mayac", currency: "GBP", priority: 1),
                amountMinor: 2000,
                currency: "GBP",
                memo: "Pub"
            )
        )
        #expect(monzo.url?.absoluteString == "https://monzo.me/mayac/20.00")

        let wise = try #require(
            PaymentDeepLinkBuilder.buildAction(
                rail: PaymentRail(kind: .wise, handle: "mayachen", currency: "EUR", priority: 1),
                amountMinor: 5000,
                currency: "EUR",
                memo: "Hotel"
            )
        )
        #expect(wise.url?.absoluteString == "https://wise.com/pay/me/mayachen")

        // PII rails are strictly copy-only with nil URL.
        for (kind, handle, cur) in [
            (PaymentRailKind.zelle, "maya@example.com", "USD"),
            (PaymentRailKind.appleCash, "+15551234567", "USD"),
            (PaymentRailKind.sepaIban, "DE89370400440532013000", "EUR"),
            (PaymentRailKind.pixEvp, "123e4567-e89b-12d3-a456-426614174000", "BRL")
        ] {
            let action = try #require(
                PaymentDeepLinkBuilder.buildAction(
                    rail: PaymentRail(kind: kind, handle: handle, currency: cur, priority: 1),
                    amountMinor: 2500,
                    currency: cur,
                    memo: "Rent"
                )
            )
            #expect(action.isCopyOnly)
            #expect(action.url == nil)
            #expect(!action.instructionSummary.isEmpty)
        }

        // Wire schema parity for PeerPaymentProfile + tombstone.
        let profile = PeerPaymentProfile(
            revision: 1_765_670_400_000,
            defaultCurrency: "USD",
            rails: [PaymentRail(kind: .venmo, handle: "maya-chen", currency: "USD", priority: 1)]
        )
        let profileJSON = try #require(
            JSONSerialization.jsonObject(with: try JSONEncoder().encode(profile)) as? [String: Any]
        )
        #expect(profileJSON["version"] as? Int == 1)
        #expect(profileJSON["revision"] as? Int64 == 1_765_670_400_000)
        #expect(profileJSON["default_currency"] as? String == "USD")
        #expect((profileJSON["rails"] as? [Any])?.count == 1)

        let cleared = PeerPaymentProfile.cleared(revision: 1_765_670_401_000)
        #expect(cleared.isEmpty)
        #expect(cleared.validated() != nil)
    }

    // MARK: - Receipt Layout Parser & Penny-Balanced Tab Split Math

    @Test(
        "ReceiptLayoutParser clusters rows, parses multi-currency & European commas, and splits tax/tip proportionally")
    func receiptLayoutParserAndProportionalSplit() {
        func line(_ id: String, _ text: String, x1: Double, y1: Double, x2: Double, y2: Double) -> OcrLineInput {
            OcrLineInput(
                id: id,
                text: text,
                confidence: 0.96,
                quad: .fromAxisAligned(x1: x1, y1: y1, x2: x2, y2: y2)
            )
        }

        // European receipt with separate left label & right price boxes (slightly vertically offset within 0.55*h).
        let euroLines: [OcrLineInput] = [
            line("1", "Paella Valenciana", x1: 60, y1: 100, x2: 460, y2: 140),
            line("2", "€18,50", x1: 720, y1: 108, x2: 920, y2: 148),
            line("3", "Patatas Bravas", x1: 60, y1: 180, x2: 420, y2: 220),
            line("4", "€9,50", x1: 730, y1: 184, x2: 920, y2: 224),
            line("5", "SUBTOTAL", x1: 60, y1: 280, x2: 340, y2: 320),
            line("6", "€28,00", x1: 720, y1: 282, x2: 920, y2: 322),
            line("7", "IVA 10%", x1: 60, y1: 350, x2: 300, y2: 390),
            line("8", "€2,80", x1: 740, y1: 352, x2: 920, y2: 392),
            line("9", "PROPINA", x1: 60, y1: 420, x2: 300, y2: 460),
            line("10", "€4,20", x1: 740, y1: 422, x2: 920, y2: 462),
            line("11", "TOTAL", x1: 60, y1: 500, x2: 300, y2: 540),
            line("12", "€35,00", x1: 720, y1: 500, x2: 920, y2: 540)
        ]

        let parsed = ReceiptLayoutParser.parse(lines: euroLines)
        #expect(parsed.isReceipt)
        #expect(parsed.currency == "EUR")
        #expect(parsed.items.count == 2)
        #expect(parsed.items[0].label == "Paella Valenciana")
        #expect(parsed.items[0].amountMinor == 1850)
        #expect(parsed.items[1].label == "Patatas Bravas")
        #expect(parsed.items[1].amountMinor == 950)
        #expect(parsed.subtotalMinor == 2800)
        #expect(parsed.taxMinor == 280)
        #expect(parsed.tipMinor == 420)
        #expect(parsed.totalMinor == 3500)

        // Proportional tax + tip distribution: Alice takes Paella (€18.50), Bob takes Patatas (€9.50).
        let shares = TabSplitCalculator.splitReceipt(
            items: parsed.items,
            claimsByItemID: [
                parsed.items[0].id: ["alice"],
                parsed.items[1].id: ["bob"]
            ],
            taxMinor: parsed.taxMinor,
            tipMinor: parsed.tipMinor
        )
        #expect((shares["alice"] ?? 0) + (shares["bob"] ?? 0) == 3500)
        #expect((shares["alice"] ?? 0) > (shares["bob"] ?? 0))

        // Zero-decimal JPY receipt parsing (`¥680`, `¥1,280`, `合計`).
        let jpLines: [OcrLineInput] = [
            line("1", "唐揚げ ¥680", x1: 80, y1: 100, x2: 880, y2: 140),
            line("2", "ラーメン ¥1,280", x1: 80, y1: 180, x2: 880, y2: 220),
            line("3", "消費税 ¥196", x1: 80, y1: 260, x2: 880, y2: 300),
            line("4", "合計 ¥2,156", x1: 80, y1: 340, x2: 880, y2: 380)
        ]
        let jpParsed = ReceiptLayoutParser.parse(lines: jpLines)
        #expect(jpParsed.isReceipt)
        #expect(jpParsed.currency == "JPY")
        #expect(jpParsed.items.map(\.amountMinor) == [680, 1280])
        #expect(jpParsed.taxMinor == 196)
        #expect(jpParsed.totalMinor == 2156)

        // Exact penny-balanced Equal split ($100.00 / 3 = $33.34 + $33.33 + $33.33).
        let equal = TabSplitCalculator.splitEqual(
            totalMinor: 10000,
            participantIDs: ["alice", "bob", "carol"],
            remainderRecipientID: "alice"
        )
        #expect(equal["alice"] == 3334)
        #expect(equal["bob"] == 3333)
        #expect(equal["carol"] == 3333)
        #expect(equal.values.reduce(0, +) == 10000)

        // Non-receipt photo (no anchor) returns isReceipt == false.
        let signLines: [OcrLineInput] = [
            line("1", "Coffee $4.50", x1: 100, y1: 100, x2: 500, y2: 140),
            line("2", "Tea $3.50", x1: 100, y1: 200, x2: 500, y2: 240)
        ]
        #expect(!ReceiptLayoutParser.parse(lines: signLines).isReceipt)
    }

    @Test("TabSplitCollabCodec encodes split creation and conflict-free debtor/creditor settlement patches")
    func tabSplitCollabCodecRoundTrip() throws {
        let splitID = UUID()
        let creditor = UUID()
        let debtor = UUID()
        let nowMs: Int64 = 1_765_670_400_000

        let create = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            title: "Ramen",
            currency: "USD",
            totalMinor: 6000,
            creditorID: creditor,
            mode: .equal,
            sharesMinor: [
                creditor.uuidString.lowercased(): 3000,
                debtor.uuidString.lowercased(): 3000
            ],
            creditorRails: [PaymentRail(kind: .venmo, handle: "maya-chen", currency: "USD", priority: 1)],
            nowMs: nowMs
        )
        let obj1 = try #require(
            VipiCollabReducer.merge(local: nil, incoming: create, authenticatedSenderID: creditor.uuidString))
        let vm1 = try #require(TabSplitCollabCodec.parseState(from: obj1))
        #expect(vm1.progressSummary == "0 of 1 settled")
        #expect(vm1.statusByParticipant[debtor.uuidString.lowercased()] == .unpaid)

        let markSent = TabSplitCollabCodec.makeDebtorMarkSentPatch(
            splitID: splitID.uuidString,
            debtorID: debtor,
            railKind: "venmo",
            lastHlc: obj1.hlc,
            nowMs: nowMs + 1000
        )
        let obj2 = try #require(
            VipiCollabReducer.merge(local: obj1, incoming: markSent, authenticatedSenderID: debtor.uuidString))
        let vm2 = try #require(TabSplitCollabCodec.parseState(from: obj2))
        #expect(vm2.statusByParticipant[debtor.uuidString.lowercased()] == .claimedPaid)
        #expect(vm2.claimedRailByParticipant[debtor.uuidString.lowercased()] == "venmo")

        let confirmPaid = TabSplitCollabCodec.makeCreditorConfirmPaidPatch(
            splitID: splitID.uuidString,
            creditorID: creditor,
            debtorID: debtor.uuidString,
            lastHlc: obj2.hlc,
            nowMs: nowMs + 2000
        )
        let obj3 = try #require(
            VipiCollabReducer.merge(local: obj2, incoming: confirmPaid, authenticatedSenderID: creditor.uuidString))
        let vm3 = try #require(TabSplitCollabCodec.parseState(from: obj3))
        #expect(vm3.statusByParticipant[debtor.uuidString.lowercased()] == .confirmed)
        #expect(vm3.progressSummary == "1 of 1 settled")
    }
}
