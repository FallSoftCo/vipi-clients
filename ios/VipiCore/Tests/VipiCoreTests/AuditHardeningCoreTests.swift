import Foundation
import XCTest
@testable import VipiCore

final class AuditHardeningCoreTests: XCTestCase {
    func testCrdtActorStateOwnershipEnforcedOnCreatePatchAndSnapshot() throws {
        let objID = UUID().uuidString.lowercased()
        let hlc1 = VipiCollabHLC(epochMs: 1_700_000_000_000, seq: 1, actor: "bob00000")!.rawValue
        let hlc2 = VipiCollabHLC(epochMs: 1_700_000_001_000, seq: 1, actor: "bob00000")!.rawValue
        let hlc3 = VipiCollabHLC(epochMs: 1_700_000_002_000, seq: 1, actor: "bob00000")!.rawValue

        let spoofedCreate = VipiCollabPayload(
            version: 1,
            id: objID,
            kind: .decision,
            op: .create,
            hlc: hlc1,
            title: "Dinner?",
            actorState: [
                "alice": ["vote": CollabRegister(v: .string("spoofed"), hlc: hlc1)],
                "bob": ["vote": CollabRegister(v: .string("sushi"), hlc: hlc1)]
            ]
        )
        let created = try XCTUnwrap(
            VipiCollabReducer.merge(local: nil, incoming: spoofedCreate, authenticatedSenderID: "bob")
        )
        XCTAssertNil(created.actorState["alice"])
        XCTAssertEqual(created.actorState["bob"]?["vote"]?.v, .string("sushi"))

        let spoofedPatch = VipiCollabPayload(
            version: 1,
            id: objID,
            kind: .decision,
            op: .patch,
            hlc: hlc2,
            actorState: [
                "alice": ["vote": CollabRegister(v: .string("forged-patch"), hlc: hlc2)],
                "bob": ["vote": CollabRegister(v: .string("ramen"), hlc: hlc2)]
            ]
        )
        let patched = try XCTUnwrap(
            VipiCollabReducer.merge(local: created, incoming: spoofedPatch, authenticatedSenderID: "bob")
        )
        XCTAssertNil(patched.actorState["alice"])
        XCTAssertEqual(patched.actorState["bob"]?["vote"]?.v, .string("ramen"))

        let spoofedSnapshot = VipiCollabPayload(
            version: 1,
            id: objID,
            kind: .decision,
            op: .snapshot,
            hlc: hlc3,
            title: "Dinner?",
            actorState: [
                "alice": ["vote": CollabRegister(v: .string("forged-snapshot"), hlc: hlc3)],
                "bob": ["vote": CollabRegister(v: .string("tapas"), hlc: hlc3)]
            ]
        )
        let snapshotted = try XCTUnwrap(
            VipiCollabReducer.merge(local: patched, incoming: spoofedSnapshot, authenticatedSenderID: "bob")
        )
        XCTAssertNil(snapshotted.actorState["alice"])
        XCTAssertEqual(snapshotted.actorState["bob"]?["vote"]?.v, .string("tapas"))
    }

    func testTabSplitCreatorAuthorityBlocksDebtorFieldTampering() throws {
        let splitID = UUID()
        let alice = UUID()
        let bob = UUID()
        let aliceKey = alice.uuidString.lowercased()
        let bobKey = bob.uuidString.lowercased()

        // 1. Bob cannot create a split claiming Alice is the creditor.
        let forgedCreate = TabSplitCollabCodec.makeCreatePayload(
            splitID: splitID,
            groupID: nil,
            title: "Forged",
            currency: "USD",
            totalMinor: 5000,
            creditorID: alice,
            mode: .equal,
            sharesMinor: [aliceKey: 2500, bobKey: 2500],
            creditorRails: [],
            nowMs: 1_700_000_000_000
        )
        XCTAssertNil(VipiCollabReducer.merge(local: nil, incoming: forgedCreate, authenticatedSenderID: bobKey))

        // 2. Legitimate split created by Alice succeeds.
        let validSplit = try XCTUnwrap(
            VipiCollabReducer.merge(local: nil, incoming: forgedCreate, authenticatedSenderID: aliceKey)
        )
        XCTAssertEqual(validSplit.fields["total_minor"]?.v, .int(5000))

        // 3. Debtor Bob cannot tamper with total_minor, creditor_id, title, or share items.
        let hlcTamper = VipiCollabHLC.next(
            nowMs: 1_700_000_001_000, last: VipiCollabHLC.parse(validSplit.hlc), actorID: bobKey
        ).rawValue
        let debtorTamper = VipiCollabPayload(
            version: 1,
            id: splitID.uuidString.lowercased(),
            kind: .tabSplit,
            op: .patch,
            hlc: hlcTamper,
            title: "Free meal",
            fields: [
                "total_minor": CollabRegister(v: .int(1), hlc: hlcTamper),
                "creditor_id": CollabRegister(v: .string(bobKey), hlc: hlcTamper)
            ],
            items: [
                "share:\(bobKey)": CollabItem(
                    rank: "a0", deleted: false, hlc: hlcTamper, data: ["amount_minor": .int(0)]
                )
            ],
            actorState: [
                bobKey: ["status": CollabRegister(v: .string("sent"), hlc: hlcTamper)]
            ]
        )
        let afterTamper = try XCTUnwrap(
            VipiCollabReducer.merge(local: validSplit, incoming: debtorTamper, authenticatedSenderID: bobKey)
        )
        // All creator-owned fields, title, and share items remain untouched despite Bob's higher HLC.
        XCTAssertEqual(afterTamper.title, "Forged")
        XCTAssertEqual(afterTamper.fields["total_minor"]?.v, .int(5000))
        XCTAssertEqual(afterTamper.fields["creditor_id"]?.v, .string(aliceKey))
        XCTAssertEqual(afterTamper.items["share:\(bobKey)"]?.data["amount_minor"], .int(2500))

        // 4. Debtor Bob CAN submit a clean mark-sent patch touching only actor_state[bob].
        let cleanDebtorPatch = TabSplitCollabCodec.makeDebtorMarkSentPatch(
            splitID: splitID.uuidString.lowercased(),
            groupID: nil,
            debtorID: bob,
            railKind: "venmo",
            lastHlc: afterTamper.hlc,
            nowMs: 1_700_000_002_000
        )
        let updated = try XCTUnwrap(
            VipiCollabReducer.merge(local: afterTamper, incoming: cleanDebtorPatch, authenticatedSenderID: bobKey)
        )
        XCTAssertEqual(updated.fields["total_minor"]?.v, .int(5000))
        XCTAssertEqual(
            updated.actorState[bobKey]?["payment_status"]?.v,
            .string(TabSplitSettlementStatus.claimedPaid.rawValue)
        )
    }

    func testTitleMergesOnObjHlcAndCanonicalDoubleFormatting() throws {
        let objID = UUID().uuidString.lowercased()
        let hlcOlder = VipiCollabHLC(epochMs: 1_700_000_000_000, seq: 1, actor: "alice000")!.rawValue
        let hlcNewer = VipiCollabHLC(epochMs: 1_700_000_005_000, seq: 1, actor: "bob00000")!.rawValue

        let initial = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil,
                incoming: VipiCollabPayload(
                    version: 1, id: objID, kind: .checklist, op: .create, hlc: hlcNewer, title: "Packing List",
                    fields: [
                        "zero": CollabRegister(v: .double(-0.0), hlc: hlcNewer),
                        "whole": CollabRegister(v: .double(42.0), hlc: hlcNewer),
                        "frac": CollabRegister(v: .double(1.5), hlc: hlcNewer),
                        "tiny": CollabRegister(v: .double(0.00001), hlc: hlcNewer)
                    ]
                )
            )
        )
        // Stale older HLC must NOT overwrite title.
        let afterStale = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: initial,
                incoming: VipiCollabPayload(
                    version: 1, id: objID, kind: .checklist, op: .patch, hlc: hlcOlder, title: "Stale Title"
                )
            )
        )
        XCTAssertEqual(afterStale.title, "Packing List")

        // Verify canonical Double formatting matches Android (no "-0.0", no ".0" for integrals, no scientific notation).
        XCTAssertEqual(CollabJsonValue.double(-0.0).canonicalJSONString, "0")
        XCTAssertEqual(CollabJsonValue.double(42.0).canonicalJSONString, "42")
        XCTAssertEqual(CollabJsonValue.double(1.5).canonicalJSONString, "1.5")
        XCTAssertEqual(CollabJsonValue.double(0.00001).canonicalJSONString, "0.00001")

        let canonicalIntZero = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil,
                incoming: VipiCollabPayload(
                    version: 1, id: objID, kind: .checklist, op: .create, hlc: hlcNewer, title: "Nums",
                    fields: [
                        "a": CollabRegister(v: .int(0), hlc: hlcNewer),
                        "b": CollabRegister(v: .int(42), hlc: hlcNewer)
                    ]
                )
            )
        )
        let canonicalDoubleZero = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil,
                incoming: VipiCollabPayload(
                    version: 1, id: objID, kind: .checklist, op: .create, hlc: hlcNewer, title: "Nums",
                    fields: [
                        "a": CollabRegister(v: .double(-0.0), hlc: hlcNewer),
                        "b": CollabRegister(v: .double(42.0), hlc: hlcNewer)
                    ]
                )
            )
        )
        XCTAssertEqual(canonicalIntZero.digest, canonicalDoubleZero.digest)
    }

    func testPaymentHandleValidatorAndPartialProfileDecodeParity() throws {
        // Phone rails (zelle / apple_cash): E.164 and 10-digit NANP accepted; invalid rejected.
        XCTAssertEqual(PaymentHandleValidator.normalizeAndValidate("+14155551234", kind: .zelle), "+14155551234")
        XCTAssertEqual(PaymentHandleValidator.normalizeAndValidate("4155551234", kind: .zelle), "4155551234")
        XCTAssertEqual(PaymentHandleValidator.normalizeAndValidate("+447911123456", kind: .appleCash), "+447911123456")
        XCTAssertNil(PaymentHandleValidator.normalizeAndValidate("1155551234", kind: .zelle))
        XCTAssertNil(PaymentHandleValidator.normalizeAndValidate("+0155551234", kind: .zelle))

        // Handle rails: min 2 max 64, no trailing - _ ., strips leading @ / $.
        XCTAssertEqual(PaymentHandleValidator.normalizeAndValidate("@maya-chen", kind: .venmo), "maya-chen")
        XCTAssertEqual(PaymentHandleValidator.normalizeAndValidate("$mayac", kind: .cashapp), "mayac")
        XCTAssertEqual(PaymentHandleValidator.normalizeAndValidate("@monzouser", kind: .monzo), "monzouser")
        XCTAssertNil(PaymentHandleValidator.normalizeAndValidate("a", kind: .venmo))
        XCTAssertNil(PaymentHandleValidator.normalizeAndValidate("maya-", kind: .venmo))
        XCTAssertNil(PaymentHandleValidator.normalizeAndValidate("maya_", kind: .revolut))
        XCTAssertNil(PaymentHandleValidator.normalizeAndValidate("maya.", kind: .wise))

        // UPI pa= preserves raw '@'.
        let upiRail = PaymentRail(kind: .upi, handle: "maya@okaxis", currency: "INR", priority: 1)
        let upiURL = try XCTUnwrap(
            PaymentDeepLinkBuilder.buildAction(rail: upiRail, amountMinor: 25_000, currency: "INR", memo: "Chai")?.url
        )
        XCTAssertTrue(upiURL.absoluteString.contains("pa=maya@okaxis"))

        // Partial invalid/unknown rail in PeerPaymentProfile is skipped without dropping valid rails.
        let mixedJSON = """
            {
              "version": 1,
              "revision": 5,
              "default_currency": "USD",
              "rails": [
                {"kind": "venmo", "handle": "maya-chen", "currency": "USD", "priority": 1},
                {"kind": "future_rail_2027", "handle": "abc", "currency": "USD", "priority": 2},
                {"kind": "wise", "handle": "bad-trailing.", "currency": "USD", "priority": 3}
              ]
            }
            """.data(using: .utf8)!
        let decodedMixed = try JSONDecoder().decode(PeerPaymentProfile.self, from: mixedJSON)
        let validatedMixed = try XCTUnwrap(decodedMixed.validated())
        XCTAssertEqual(validatedMixed.rails.count, 1)
        XCTAssertEqual(validatedMixed.rails.first?.kind, .venmo)

        // All-invalid non-empty rails MUST NOT spoof a clearing tombstone.
        let allInvalidJSON = """
            {
              "version": 1,
              "revision": 6,
              "default_currency": "USD",
              "rails": [
                {"kind": "future_rail_2027", "handle": "abc", "currency": "USD", "priority": 1}
              ]
            }
            """.data(using: .utf8)!
        XCTAssertThrowsError(try JSONDecoder().decode(PeerPaymentProfile.self, from: allInvalidJSON))
        let encodedAllInvalid = try JSONDecoder().decode(EncodedPaymentProfile.self, from: allInvalidJSON)
        XCTAssertNil(encodedAllInvalid.value)

        // Explicit empty rails array IS a valid clearing tombstone.
        let clearJSON = """
            {"version": 1, "revision": 7, "default_currency": "USD", "rails": []}
            """.data(using: .utf8)!
        let decodedClear = try JSONDecoder().decode(PeerPaymentProfile.self, from: clearJSON)
        XCTAssertEqual(decodedClear.validated()?.isEmpty, true)
    }

    func testCallSignalingSkewInstantClipModeSwitchAndRfc4566PtimePlacement() throws {
        XCTAssertEqual(CallSignalPayload.maxFutureSkewMs, 60_000)
        XCTAssertEqual(CallSignalPayload.minClipDurationMs, 100)
        XCTAssertEqual(CallSignalPayload.maxClipDurationMs, 30_000)

        let callID = UUID()
        let offer = CallSignalPayload.makeOffer(
            callID: callID,
            sdp: "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\n",
            sentAtMs: 1_700_000_055_000
        )
        XCTAssertFalse(offer.isOfferStale(nowMs: 1_700_000_000_000))
        let tooFarFuture = CallSignalPayload.makeOffer(
            callID: callID,
            sdp: "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2\r\n",
            sentAtMs: 1_700_000_065_000
        )
        XCTAssertTrue(tooFarFuture.isOfferStale(nowMs: 1_700_000_000_000))

        let modeSwitch = CallSignalPayload.makeInstantClipModeSwitch(callID: callID, sentAtMs: 1_700_000_000_000)
        XCTAssertNotNil(modeSwitch.validated())
        XCTAssertTrue(modeSwitch.shouldSendSilently)
        XCTAssertNil(modeSwitch.clipID)
        XCTAssertNil(modeSwitch.clipDataBase64)

        // RFC 4566 §5: a=ptime must be inserted AFTER i=/c=/b=/k= lines inside the m=audio section.
        let rawSdp =
            [
                "v=0",
                "o=- 1 2 IN IP4 127.0.0.1",
                "s=-",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "c=IN IP4 0.0.0.0",
                "b=AS:64",
                "a=rtpmap:111 opus/48000/2",
                "a=fmtp:111 minptime=10"
            ].joined(separator: "\r\n") + "\r\n"

        let munged = SdpAudioPolicy.preferOpusFec(in: rawSdp, ptimeMs: 20)
        let lines = munged.components(separatedBy: "\r\n")
        let cIndex = try XCTUnwrap(lines.firstIndex(of: "c=IN IP4 0.0.0.0"))
        let bIndex = try XCTUnwrap(lines.firstIndex(of: "b=AS:64"))
        let ptimeIndex = try XCTUnwrap(lines.firstIndex(of: "a=ptime:20"))
        XCTAssertGreaterThan(ptimeIndex, cIndex)
        XCTAssertGreaterThan(ptimeIndex, bIndex)
    }

    func testI6WireBoundaryVectorsAndCodecParity() throws {
        let fixtureURL = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("qa/protocol/wire-vectors-v1.json")
        let root = try XCTUnwrap(
            JSONSerialization.jsonObject(with: Data(contentsOf: fixtureURL)) as? [String: Any])
        let decoder = JSONDecoder()

        // 1. call_signal.boundary_cases (SDP control chars, empty sdp_mid, mime-only instant_clip)
        let callSignal = try XCTUnwrap(root["call_signal"] as? [String: Any])
        let csBoundary = try XCTUnwrap(callSignal["boundary_cases"] as? [String: Any])
        let sdpCtrlCases = try XCTUnwrap(csBoundary["sdp_control_char_cases"] as? [[String: Any]])
        XCTAssertEqual(sdpCtrlCases.count, 2)
        for entry in sdpCtrlCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let payload = try decoder.decode(CallSignalPayload.self, from: Data(wire.utf8))
            XCTAssertFalse(SdpAudioPolicy.isValidSdp(try XCTUnwrap(payload.sdp)), name)
            XCTAssertNil(payload.validated(), name)
        }
        let emptyMidEntry = try XCTUnwrap(csBoundary["ice_empty_sdp_mid"] as? [String: Any])
        let emptyMidWire = try XCTUnwrap(emptyMidEntry["wire_json"] as? String)
        let emptyMidValidated = try XCTUnwrap(
            try decoder.decode(CallSignalPayload.self, from: Data(emptyMidWire.utf8)).validated())
        XCTAssertNil(emptyMidValidated.ice?.sdpMid)
        let mimeOnlyEntry = try XCTUnwrap(csBoundary["instant_clip_mime_only"] as? [String: Any])
        let mimeOnlyWire = try XCTUnwrap(mimeOnlyEntry["wire_json"] as? String)
        XCTAssertNil(try decoder.decode(CallSignalPayload.self, from: Data(mimeOnlyWire.utf8)).validated())

        // clip_b64 alias, blank clip_data_b64, control chars in sdpMid/candidate/clip_data_b64
        let cid = UUID().uuidString.lowercased()
        let clipID = UUID().uuidString.lowercased()
        let aliasJSON = Data(
            """
            {"version":1,"call_id":"\(cid)","type":"instant_clip","sent_at_ms":1700000000000,"clip_id":"\(clipID)","clip_b64":"AAAA","clip_duration_ms":500,"clip_mime":"audio/mp4"}
            """.utf8)
        let decodedAlias = try decoder.decode(CallSignalPayload.self, from: aliasJSON)
        XCTAssertEqual(decodedAlias.clipDataBase64, "AAAA")
        XCTAssertNotNil(decodedAlias.validated())
        let explicitNullAliasJSON = Data(
            """
            {"version":1,"call_id":"\(cid)","type":"instant_clip","sent_at_ms":1700000000000,"clip_id":"\(clipID)","clip_data_b64":null,"clip_b64":"AAAA","clip_duration_ms":500,"clip_mime":"audio/mp4"}
            """.utf8)
        let decodedExplicitNull = try decoder.decode(CallSignalPayload.self, from: explicitNullAliasJSON)
        XCTAssertNil(decodedExplicitNull.clipDataBase64)
        XCTAssertNil(decodedExplicitNull.validated())
        XCTAssertNil(
            IceCandidatePayload(sdpMid: "0\u{0007}", sdpMLineIndex: 0, candidate: "candidate:1").validated())
        XCTAssertNil(
            IceCandidatePayload(sdpMid: "0", sdpMLineIndex: 0, candidate: "candidate:1\u{001b}").validated())
        XCTAssertNil(
            CallSignalPayload(
                callID: cid, type: .instantClip, sentAtMs: 1_700_000_000_000,
                clipID: clipID, clipDataBase64: "   ", clipDurationMs: 500
            ).validated())
        XCTAssertNil(
            CallSignalPayload(
                callID: cid, type: .instantClip, sentAtMs: 1_700_000_000_000,
                clipID: clipID, clipDataBase64: "AA\u{0007}AA", clipDurationMs: 500
            ).validated())
        XCTAssertFalse(SdpAudioPolicy.isValidSdp("   \r\n  "))

        // 2. sdp_audio_policy.dtls_boundary_cases
        let sdpSection = try XCTUnwrap(root["sdp_audio_policy"] as? [String: Any])
        let dtlsCases = try XCTUnwrap(sdpSection["dtls_boundary_cases"] as? [[String: Any]])
        XCTAssertEqual(dtlsCases.count, 5)
        for entry in dtlsCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let sdp = try XCTUnwrap(entry["sdp"] as? String)
            XCTAssertFalse(SdpAudioPolicy.hasValidDtlsFingerprint(in: sdp), name)
        }
        let validFp = Array(repeating: "AA", count: 32).joined(separator: ":")
        let validSdp =
            [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:u1",
                "a=ice-pwd:p1",
                "a=fingerprint:sha-256 \(validFp)"
            ].joined(separator: "\r\n") + "\r\n"
        XCTAssertTrue(SdpAudioPolicy.hasValidDtlsFingerprint(in: validSdp))

        // 3. Availability rank tiebreak + collab_obj.boundary_cases.availability_rank_tiebreak
        let collab = try XCTUnwrap(root["collab_obj"] as? [String: Any])
        let cBoundary = try XCTUnwrap(collab["boundary_cases"] as? [String: Any])
        let availCase = try XCTUnwrap(cBoundary["availability_rank_tiebreak"] as? [String: Any])
        let availWire = try XCTUnwrap(availCase["wire_json"] as? String)
        let availPayload = try XCTUnwrap(
            try decoder.decode(VipiCollabPayload.self, from: Data(availWire.utf8)).validated())
        let availObj = try XCTUnwrap(VipiCollabReducer.merge(local: nil, incoming: availPayload))
        XCTAssertEqual(availObj.digest, availCase["expected_digest"] as? String)
        XCTAssertEqual(availObj.orderedActiveItems().map(\.id), availCase["expected_live_item_ids"] as? [String])

        let rankVM = AvailabilityViewModel(
            availabilityID: "avail-1", title: "Coffee", note: nil, lockedSlotID: nil,
            slots: [
                AvailabilitySlot(
                    id: "a-late-rank", rank: "z0", startMs: 1000, endMs: nil, label: "Late",
                    yesActors: ["u1"], maybeActors: [], noActors: []),
                AvailabilitySlot(
                    id: "z-early-rank", rank: "a0", startMs: 1000, endMs: nil, label: "Early",
                    yesActors: ["u1"], maybeActors: [], noActors: [])
            ],
            updatedAtMs: 1000)
        XCTAssertEqual(rankVM.bestSlotID, "z-early-rank")

        // 4. collab_obj.boundary_cases.tab_split_zero_total_minor
        let zeroCase = try XCTUnwrap(cBoundary["tab_split_zero_total_minor"] as? [String: Any])
        let zeroWire = try XCTUnwrap(zeroCase["wire_json"] as? String)
        let zeroPayload = try XCTUnwrap(
            try decoder.decode(VipiCollabPayload.self, from: Data(zeroWire.utf8)).validated())
        let zeroObj = try XCTUnwrap(
            VipiCollabReducer.merge(
                local: nil, incoming: zeroPayload,
                authenticatedSenderID: "11111111-1111-4111-8111-111111111111"))
        XCTAssertEqual(zeroObj.digest, zeroCase["expected_digest"] as? String)
        XCTAssertNil(TabSplitCollabCodec.parseState(from: zeroObj))
    }
}
