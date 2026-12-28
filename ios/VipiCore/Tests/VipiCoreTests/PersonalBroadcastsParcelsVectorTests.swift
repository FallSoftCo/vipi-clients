import Foundation
import VipiCore
import XCTest

/// Verifies all 100 canonical golden vectors in
/// `qa/protocol/personal-broadcasts-parcels-vectors-v1.json` (shared byte-for-byte with Android
/// `:core:test` `PersonalBroadcastsParcelsVectorsCoreTest` and `vipi-backend` @ `723bb874`), plus
/// edge/branch invariants across wire codecs, inner payloads, ritual windows, 1:1 DM reply stubs,
/// widget snapshots, First-Friday Parcels, and account/peer erasure.
final class PersonalBroadcastsParcelsVectorTests: XCTestCase {
    private static func loadVectors() throws -> [String: BroadcastJson] {
        let fileURL = URL(fileURLWithPath: #filePath)
        let repoRoot =
            fileURL
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
        let fixtureURL =
            repoRoot
            .appendingPathComponent("qa")
            .appendingPathComponent("protocol")
            .appendingPathComponent("personal-broadcasts-parcels-vectors-v1.json")
        let rawText = try String(contentsOf: fixtureURL, encoding: .utf8)
        guard case .objVal(let root) = BroadcastJson.parse(rawText) else {
            XCTFail("Failed to parse personal-broadcasts-parcels-vectors-v1.json")
            return [:]
        }
        return root
    }

    private static func patternData(_ size: Int) -> Data {
        var bytes = [UInt8](repeating: 0, count: size)
        for i in 0..<size {
            bytes[i] = UInt8((i * 31 + 7) & 0xFF)
        }
        return Data(bytes)
    }

    private static func deterministicUuid(_ index: Int) -> String {
        String(format: "00000000-0000-4000-8000-%012x", index + 1)
    }

    private static func hexString(_ utf8: String) -> String {
        Data(utf8.utf8).map { String(format: "%02x", $0) }.joined()
    }

    private static func str(_ map: [String: BroadcastJson], _ key: String) throws -> String {
        try XCTUnwrap(map[key]?.strictString(), "Missing string key \(key)")
    }

    private static func optStr(_ map: [String: BroadcastJson], _ key: String) -> String? {
        guard let v = map[key], v != .null else { return nil }
        return v.strictString()
    }

    private static func int(_ map: [String: BroadcastJson], _ key: String) throws -> Int {
        try XCTUnwrap(map[key]?.strictInt(), "Missing int key \(key)")
    }

    private static func optInt(_ map: [String: BroadcastJson], _ key: String) -> Int? {
        guard let v = map[key], v != .null else { return nil }
        return v.strictInt()
    }

    private static func int64(_ map: [String: BroadcastJson], _ key: String) throws -> Int64 {
        try XCTUnwrap(map[key]?.strictInt64(), "Missing int64 key \(key)")
    }

    private static func optInt64(_ map: [String: BroadcastJson], _ key: String) -> Int64? {
        guard let v = map[key], v != .null else { return nil }
        return v.strictInt64()
    }

    private static func bool(_ map: [String: BroadcastJson], _ key: String) throws -> Bool {
        try XCTUnwrap(map[key]?.strictBool(), "Missing bool key \(key)")
    }

    private static func arr(_ map: [String: BroadcastJson], _ key: String) throws -> [BroadcastJson] {
        guard case .arrVal(let items) = map[key] else {
            XCTFail("Missing array key \(key)")
            return []
        }
        return items
    }

    private static func obj(
        _ map: [String: BroadcastJson],
        _ key: String
    ) throws -> [String: BroadcastJson] {
        guard case .objVal(let sub) = map[key] else {
            XCTFail("Missing object key \(key)")
            return [:]
        }
        return sub
    }

    func testGoldenVectorCountMeetsMinimum80AndConstantsMatchBackend723bb874() throws {
        let root = try Self.loadVectors()
        let declaredTotal = try Self.int(root, "total_vector_count")
        XCTAssertGreaterThanOrEqual(declaredTotal, 80)
        XCTAssertEqual(try Self.str(root, "backend_parity_commit"), "723bb874")

        let sections = [
            "distribution_hash_cases",
            "wire_contract_cases",
            "inner_payload_cases",
            "ritual_window_and_deck_cases",
            "dm_reply_stub_cases",
            "widget_snapshot_cases",
            "parcel_unwrap_cases",
            "hygiene_erasure_cases"
        ]
        var sum = 0
        for s in sections {
            sum += try Self.arr(root, s).count
        }
        XCTAssertEqual(declaredTotal, sum)

        let c = try Self.obj(root, "constants")
        XCTAssertEqual(BroadcastsPolicy.schemaVersion, try Self.int(c, "schema_version"))
        XCTAssertEqual(
            Self.hexString(BroadcastsPolicy.distributionHashDomainPrefix),
            try Self.str(c, "distribution_hash_domain_prefix_hex")
        )
        XCTAssertEqual(BroadcastsPolicy.minTtlSeconds, try Self.int(c, "min_ttl_seconds"))
        XCTAssertEqual(BroadcastsPolicy.maxTtlSeconds, try Self.int(c, "max_ttl_seconds"))
        XCTAssertEqual(BroadcastsPolicy.minCiphertextBytes, try Self.int(c, "min_ciphertext_bytes"))
        XCTAssertEqual(BroadcastsPolicy.maxCiphertextBytes, try Self.int(c, "max_ciphertext_bytes"))
        XCTAssertEqual(
            BroadcastsPolicy.minSealedHeaderBytes,
            try Self.int(c, "min_sealed_header_bytes")
        )
        XCTAssertEqual(
            BroadcastsPolicy.maxSealedHeaderBytes,
            try Self.int(c, "max_sealed_header_bytes")
        )
        XCTAssertEqual(BroadcastsPolicy.minCircleSlot, try Self.int(c, "min_circle_slot"))
        XCTAssertEqual(BroadcastsPolicy.maxCircleSlot, try Self.int(c, "max_circle_slot"))
        XCTAssertEqual(BroadcastsPolicy.maxRecipients, try Self.int(c, "max_recipients"))
        XCTAssertEqual(BroadcastsPolicy.maxFetchLimit, try Self.int(c, "max_fetch_limit"))
        XCTAssertEqual(BroadcastsPolicy.maxAckBatch, try Self.int(c, "max_ack_batch"))
        XCTAssertEqual(
            BroadcastsPolicy.maxStatusNoteGraphemes,
            try Self.int(c, "max_status_note_graphemes")
        )
        XCTAssertEqual(
            BroadcastsPolicy.maxVoicePostcardDurationMs,
            try Self.int64(c, "max_voice_postcard_duration_ms")
        )
        XCTAssertEqual(
            BroadcastsPolicy.maxVoiceWaveformSamples,
            try Self.int(c, "max_voice_waveform_samples")
        )
        XCTAssertEqual(
            BroadcastsPolicy.maxDmReplyStubBytes,
            try Self.int(c, "max_dm_reply_stub_bytes")
        )
        XCTAssertEqual(BroadcastsPolicy.morningStartMin, try Self.int(c, "morning_start_min"))
        XCTAssertEqual(BroadcastsPolicy.morningEndMin, try Self.int(c, "morning_end_min"))
        XCTAssertEqual(BroadcastsPolicy.goodnightStartMin, try Self.int(c, "goodnight_start_min"))
        XCTAssertEqual(BroadcastsPolicy.goodnightEndMin, try Self.int(c, "goodnight_end_min"))
        XCTAssertEqual(
            BroadcastsPolicy.crossTzMinDeltaSeconds,
            try Self.int(c, "cross_tz_min_delta_seconds")
        )
        XCTAssertEqual(
            BroadcastsPolicy.crossTzMaxAgeMs,
            try Self.int64(c, "cross_tz_max_age_ms")
        )
        XCTAssertEqual(
            BroadcastsPolicy.horizonTopOrbLimit,
            try Self.int(c, "horizon_top_orb_limit")
        )
        XCTAssertEqual(BroadcastsPolicy.maxParcelCards, try Self.int(c, "max_parcel_cards"))
        XCTAssertEqual(
            BroadcastsPolicy.maxParcelCardSeconds,
            try Self.int(c, "max_parcel_card_seconds")
        )
        XCTAssertEqual(
            BroadcastsPolicy.maxParcelTotalSeconds,
            try Self.int(c, "max_parcel_total_seconds")
        )
        XCTAssertEqual(
            BroadcastsPolicy.ritualMilestones,
            try Self.arr(c, "ritual_milestones").compactMap { $0.strictInt() }
        )
        XCTAssertEqual(
            BroadcastsPolicy.localVaultKinds,
            Set(try Self.arr(c, "local_vault_kinds").compactMap { $0.strictString() })
        )
    }

    func testDistributionHashVectorsMatchBackendByteForByte() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "distribution_hash_cases")
        XCTAssertFalse(cases.isEmpty)
        for item in cases {
            guard case .objVal(let c) = item else { continue }
            let name = try Self.str(c, "name")
            let distId = Self.optStr(c, "distribution_id")
            let slot = Self.optInt(c, "circle_slot")
            let actual = BroadcastsPolicy.distributionHash(
                distributionId: distId, circleSlot: slot
            )
            XCTAssertEqual(actual, try Self.str(c, "expected_hash"), "Mismatch on \(name)")
        }
    }

    func testWireContractSendFetchAndAckVectorsMatchAllGoldenCases() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "wire_contract_cases")
        XCTAssertGreaterThanOrEqual(cases.count, 20)
        for item in cases {
            guard case .objVal(let c) = item else { continue }
            let name = try Self.str(c, "name")
            switch try Self.str(c, "op") {
            case "send_request":
                try verifySendWireVector(name: name, c: c)
            case "fetch_response":
                try verifyFetchWireVector(name: name, c: c)
            case "ack_request":
                try verifyAckWireVector(name: name, c: c)
            default:
                XCTFail("Unknown op in \(name)")
            }
        }
    }

    private func verifySendWireVector(name: String, c: [String: BroadcastJson]) throws {
        let actorId = try Self.str(c, "actor_id")
        let actorDevId = try Self.str(c, "actor_device_id")
        let rawJson: String
        if let explicit = Self.optStr(c, "raw_json") {
            rawJson = explicit
        } else {
            rawJson = buildSyntheticSendJson(
                ctBytes: try Self.int(c, "synthetic_ciphertext_bytes"),
                shBytes: Self.optInt(c, "synthetic_sealed_header_bytes"),
                recipientCount: try Self.int(c, "synthetic_recipient_count")
            )
        }
        let decoded = BroadcastsWireCodec.decodeSendRequestJson(
            rawJson, actorId: actorId, actorDeviceId: actorDevId
        )
        if try Self.bool(c, "valid") {
            let req = try XCTUnwrap(decoded.valueOrNil, "Expected valid on \(name): \(decoded)")
            XCTAssertTrue(req.silent)
            XCTAssertEqual(req.ttlSeconds, try Self.int(c, "expected_ttl_seconds"), name)
            XCTAssertEqual(req.recipients.count, try Self.int(c, "expected_recipient_count"), name)
            XCTAssertEqual(
                req.computedDistributionHash,
                try Self.str(c, "expected_distribution_hash"),
                name
            )
            let encoded = BroadcastsWireCodec.encodeSendRequestJson(req)
            XCTAssertFalse(encoded.contains("\"sender_id\""))
            XCTAssertFalse(encoded.contains("\"sender_device_id\""))
            let roundTrip = BroadcastsWireCodec.decodeSendRequestJson(
                encoded, actorId: actorId, actorDeviceId: actorDevId
            )
            XCTAssertEqual(roundTrip.valueOrNil, req, name)
        } else {
            XCTAssertEqual(decoded.errorOrNil, try Self.str(c, "expected_error"), name)
        }
    }

    private func buildSyntheticSendJson(
        ctBytes: Int,
        shBytes: Int?,
        recipientCount: Int
    ) -> String {
        let ctB64 = BroadcastsPolicy.encodeBase64(Self.patternData(ctBytes))
        let shJson: BroadcastJson =
            shBytes.map { .strVal(BroadcastsPolicy.encodeBase64(Self.patternData($0))) } ?? .null
        let recs: [BroadcastJson] = (0..<recipientCount).map { idx in
            .objVal([
                "recipient_id": .strVal(Self.deterministicUuid(idx + 100)),
                "recipient_device_id": .strVal(Self.deterministicUuid(idx + 5000)),
                "sealed_header": shJson
            ])
        }
        return BroadcastJson.objVal([
            "broadcast_id": .strVal("11111111-2222-4333-8444-555555555555"),
            "ciphertext": .strVal(ctB64),
            "silent": .boolVal(true),
            "recipients": .arrVal(recs)
        ]).toCanonicalJson()
    }

    private func verifyFetchWireVector(name: String, c: [String: BroadcastJson]) throws {
        let decoded = BroadcastsWireCodec.decodeFetchResponseJson(try Self.str(c, "raw_json"))
        if try Self.bool(c, "valid") {
            let page = try XCTUnwrap(decoded.valueOrNil, "Expected valid on \(name)")
            XCTAssertEqual(page.broadcasts.count, try Self.int(c, "expected_item_count"), name)
            XCTAssertEqual(page.hasMore, try Self.bool(c, "expected_has_more"), name)
            XCTAssertTrue(page.broadcasts.allSatisfy(\.silent))
        } else {
            XCTAssertEqual(decoded.errorOrNil, try Self.str(c, "expected_error"), name)
        }
    }

    private func verifyAckWireVector(name: String, c: [String: BroadcastJson]) throws {
        let rawJson: String
        if let explicit = Self.optStr(c, "raw_json") {
            rawJson = explicit
        } else {
            let count = try Self.int(c, "synthetic_ack_count")
            rawJson = BroadcastJson.objVal([
                "broadcast_ids": .arrVal((0..<count).map { .strVal(Self.deterministicUuid($0)) })
            ]).toCanonicalJson()
        }
        let decoded = BroadcastsWireCodec.decodeAckRequestJson(rawJson)
        if try Self.bool(c, "valid") {
            let req = try XCTUnwrap(decoded.valueOrNil, "Expected valid on \(name)")
            XCTAssertEqual(req.broadcastIds.count, try Self.int(c, "expected_ack_count"), name)
            let redecoded = BroadcastsWireCodec.decodeAckRequestJson(
                BroadcastsWireCodec.encodeAckRequestJson(req)
            )
            XCTAssertEqual(redecoded.valueOrNil, req, name)
        } else {
            XCTAssertEqual(decoded.errorOrNil, try Self.str(c, "expected_error"), name)
        }
    }

    func testInnerPayloadEnvelopeAndStatusNote60GraphemeVectorsMatch() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "inner_payload_cases")
        XCTAssertGreaterThanOrEqual(cases.count, 15)
        for item in cases {
            guard case .objVal(let c) = item else { continue }
            let name = try Self.str(c, "name")
            let decoded = BroadcastsInnerCodec.decodeInnerEnvelopeJson(try Self.str(c, "raw_json"))
            if try Self.bool(c, "valid") {
                let env = try XCTUnwrap(decoded.valueOrNil, "Expected valid on \(name)")
                XCTAssertEqual(env.content.wireType, try Self.str(c, "expected_type"), name)
                if let expGraphemes = Self.optInt(c, "expected_grapheme_count"),
                    case .statusNote(let note) = env.content
                {
                    XCTAssertEqual(note.graphemeCount, expGraphemes, name)
                }
                if let expScene = Self.optStr(c, "expected_scene_id"),
                    case .greetingRitual(let ritual) = env.content
                {
                    XCTAssertEqual(ritual.sceneId, expScene, name)
                }
                if case .sundayDigest(let digest) = env.content {
                    XCTAssertFalse(digest.triggersPushAlert)
                    XCTAssertEqual(digest.osBadgeDelta, 0)
                }
                let encoded = BroadcastsInnerCodec.encodeInnerEnvelopeJson(env)
                let roundTrip = BroadcastsInnerCodec.decodeInnerEnvelopeJson(encoded)
                XCTAssertEqual(roundTrip.valueOrNil, env, name)
            } else {
                XCTAssertEqual(decoded.errorOrNil, try Self.str(c, "expected_error"), name)
                if let rawText = Self.optStr(c, "raw_for_truncate") {
                    let truncated = BroadcastsInnerCodec.truncateStatusNote(rawText)
                    XCTAssertEqual(truncated, try Self.str(c, "expected_truncated"), name)
                    XCTAssertEqual(BroadcastGraphemes.count(truncated), 60, name)
                }
            }
        }
    }

    func testRitualWindowBoundariesAndChronologicalDeckBuilderMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "ritual_window_and_deck_cases")
        XCTAssertGreaterThanOrEqual(cases.count, 14)
        for item in cases {
            guard case .objVal(let c) = item else { continue }
            let name = try Self.str(c, "name")
            switch try Self.str(c, "kind") {
            case "minute_window":
                let actual = BroadcastsDeckEngine.activeRitualWindowForMinuteOfDay(
                    try Self.int(c, "minute_of_day")
                )
                XCTAssertEqual(actual.rawValue, try Self.str(c, "expected_window"), name)
            case "deck_build":
                try verifyDeckBuildVector(name: name, c: c)
            default:
                XCTFail("Unknown deck kind in \(name)")
            }
        }
    }

    private func verifyDeckBuildVector(name: String, c: [String: BroadcastJson]) throws {
        let nowMs = try Self.int64(c, "now_ms")
        let localZone = try Self.str(c, "local_zone_id")
        let selfUser = try Self.str(c, "self_user_id")
        let blocked = Set(try Self.arr(c, "blocked_peer_ids").compactMap { $0.strictString() })
        let tzObj = try Self.obj(c, "peer_timezones")
        var tzMap: [String: PeerTimezoneHint] = [:]
        for (peer, val) in tzObj {
            tzMap[peer] = try PeerTimezoneHint(revision: 1_000, tz: val.strictString())
        }
        let records = try Self.arr(c, "records").compactMap { item -> DecryptedBroadcastRecord? in
            guard case .objVal(let o) = item else { return nil }
            return try parseVectorRecord(o)
        }
        let deck = BroadcastsDeckEngine.buildBroadcastDeck(
            records: records,
            nowMs: nowMs,
            localZoneId: localZone,
            blockedPeerIds: blocked,
            peerTimezoneHints: tzMap,
            selfUserId: selfUser
        )
        XCTAssertEqual(
            deck.activeRitualWindow.rawValue,
            try Self.str(c, "expected_active_window"),
            name
        )
        XCTAssertEqual(
            deck.cards.map(\.cardId),
            try Self.arr(c, "expected_card_ids").compactMap { $0.strictString() },
            name
        )
        var clusterTotal = 0
        var abroadCount = 0
        for card in deck.cards {
            if case .ritualClusterCard(let cl) = card {
                clusterTotal = cl.totalCount
                abroadCount = cl.abroadCount
            }
        }
        XCTAssertEqual(clusterTotal, try Self.int(c, "expected_ritual_cluster_total"), name)
        XCTAssertEqual(abroadCount, try Self.int(c, "expected_ritual_abroad_count"), name)
        XCTAssertEqual(deck.horizonPreview.count, try Self.int(c, "expected_horizon_count"), name)
        XCTAssertEqual(
            deck.horizonPreview.rawItemCount,
            try Self.int(c, "expected_horizon_raw_count"),
            name
        )
        XCTAssertEqual(
            deck.horizonPreview.freshnessBand.rawValue,
            try Self.str(c, "expected_freshness_band"),
            name
        )
        XCTAssertLessThanOrEqual(
            deck.horizonPreview.topSenderOrbs.count,
            BroadcastsPolicy.horizonTopOrbLimit
        )
        XCTAssertEqual(
            deck.horizonPreview.topSenderOrbs.map(\.senderId),
            try Self.arr(c, "expected_top_orb_senders").compactMap { $0.strictString() },
            name
        )
    }

    private func parseVectorRecord(_ o: [String: BroadcastJson]) throws -> DecryptedBroadcastRecord {
        let sha = String(repeating: "a", count: 64)
        let mediaId = "99999999-aaaa-4bbb-8ccc-dddddddddddd"
        let content: BroadcastInnerContent
        switch try Self.str(o, "type") {
        case "circle_moment":
            content = .circleMoment(
                CircleMomentPayload(
                    mediaBlobId: mediaId,
                    mediaSha256: sha,
                    mimeType: "image/webp",
                    widthPx: 1080,
                    heightPx: 1440,
                    caption: Self.optStr(o, "caption"),
                    thumbnailRef: "thumb.webp"
                )
            )
        case "voice_postcard":
            content = .voicePostcard(
                VoicePostcardPayload(
                    mediaBlobId: mediaId,
                    mediaSha256: sha,
                    mimeType: "audio/ogg",
                    durationMs: try Self.int64(o, "duration_ms"),
                    waveformSamples: [15, 50, 85, 40],
                    transcriptHint: nil
                )
            )
        case "status_note":
            content = .statusNote(StatusNotePayload(text: try Self.str(o, "text")))
        case "greeting_ritual":
            let kind = try XCTUnwrap(GreetingRitualKind.fromWire(try Self.str(o, "ritual_kind")))
            content = .greetingRitual(
                GreetingRitualPayload(
                    ritualKind: kind,
                    sceneId: try Self.str(o, "scene_id"),
                    mirrorPoseId: Self.optStr(o, "mirror_pose_id"),
                    note: Self.optStr(o, "note")
                )
            )
        default:
            fatalError("Unsupported vector record type")
        }
        let sentAt = try Self.int64(o, "sent_at_ms")
        return DecryptedBroadcastRecord(
            authenticatedSenderId: try Self.str(o, "sender_id"),
            senderDisplayName: try Self.str(o, "sender_name"),
            senderAvatarRef: Self.optStr(o, "avatar_ref"),
            envelope: BroadcastInnerEnvelope(
                broadcastId: try Self.str(o, "broadcast_id"),
                sentAtMs: sentAt,
                expiresAtMs: try Self.int64(o, "expires_at_ms"),
                audienceSubsetId: "close_friends",
                keyEpoch: 1,
                content: content
            ),
            receivedAtMs: sentAt + 500,
            isSeen: try Self.bool(o, "is_seen")
        )
    }

    func testPrivate1To1DmReplyStubVectorsEnforce8192ByteCapAndZeroPublicComments() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "dm_reply_stub_cases")
        XCTAssertGreaterThanOrEqual(cases.count, 8)
        let sha = String(repeating: "b", count: 64)
        let mediaId = "99999999-aaaa-4bbb-8ccc-dddddddddddd"
        for item in cases {
            guard case .objVal(let c) = item else { continue }
            let name = try Self.str(c, "name")
            if let decodeOnly = Self.optStr(c, "decode_only_raw_json") {
                let res = BroadcastsDeckEngine.decodePrivateDmReplyStub(decodeOnly)
                XCTAssertEqual(res.errorOrNil, try Self.str(c, "expected_error"), name)
                continue
            }
            let snippet = try Self.str(c, "preview_input")
            let content: BroadcastInnerContent
            switch try Self.str(c, "broadcast_type") {
            case "circle_moment":
                content = .circleMoment(
                    CircleMomentPayload(
                        mediaBlobId: mediaId,
                        mediaSha256: sha,
                        mimeType: "image/jpeg",
                        widthPx: 800,
                        heightPx: 800,
                        caption: snippet,
                        thumbnailRef: nil
                    )
                )
            case "voice_postcard":
                content = .voicePostcard(
                    VoicePostcardPayload(
                        mediaBlobId: mediaId,
                        mediaSha256: sha,
                        mimeType: "audio/ogg",
                        durationMs: 15_000,
                        waveformSamples: [20, 60, 40],
                        transcriptHint: snippet
                    )
                )
            case "status_note":
                content = .statusNote(StatusNotePayload(text: snippet))
            case "sunday_digest":
                content = .sundayDigest(
                    SundayDigestPayload(
                        weekStartIsoDate: "2026-12-20",
                        highlightsCount: 4,
                        friendDisplayNames: ["Maya"],
                        summaryLine: snippet
                    )
                )
            default:
                fatalError("Unexpected broadcast_type")
            }
            let sentAt = try Self.int64(c, "sent_at_ms")
            let rec = DecryptedBroadcastRecord(
                authenticatedSenderId: try Self.str(c, "sender_id"),
                senderDisplayName: "Peer",
                envelope: BroadcastInnerEnvelope(
                    broadcastId: "11111111-2222-4333-8444-555555555555",
                    sentAtMs: sentAt,
                    expiresAtMs: try Self.int64(c, "expires_at_ms"),
                    audienceSubsetId: "close_friends",
                    keyEpoch: 1,
                    content: content
                ),
                receivedAtMs: sentAt
            )
            let res = BroadcastsDeckEngine.buildPrivateDmReplyStub(
                record: rec,
                selfUserId: try Self.str(c, "self_user_id"),
                replyText: try Self.str(c, "reply_text"),
                nowMs: try Self.int64(c, "now_ms")
            )
            if try Self.bool(c, "valid") {
                let stub = try XCTUnwrap(res.valueOrNil, "Expected valid stub on \(name)")
                XCTAssertEqual(stub.targetThreadKind, "direct_1to1")
                XCTAssertFalse(stub.allowsPublicComments)
                XCTAssertLessThanOrEqual(stub.utf8ByteLength, BroadcastsPolicy.maxDmReplyStubBytes)
                if let exact = Self.optInt(c, "expected_exact_bytes") {
                    XCTAssertEqual(stub.utf8ByteLength, exact, name)
                }
                let decoded = BroadcastsDeckEngine.decodePrivateDmReplyStub(stub.toCanonicalJson())
                XCTAssertEqual(decoded.valueOrNil, stub, name)
            } else {
                XCTAssertEqual(res.errorOrNil, try Self.str(c, "expected_error"), name)
            }
        }
    }

    func testZeroVaultKeyWidgetSnapshotVectorsMatchAndRejectAllSecretLeaks() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "widget_snapshot_cases")
        XCTAssertGreaterThanOrEqual(cases.count, 8)
        for item in cases {
            guard case .objVal(let c) = item else { continue }
            let name = try Self.str(c, "name")
            let decoded = BroadcastsDeckEngine.decodeWidgetBroadcastSnapshot(
                try Self.str(c, "raw_json"),
                nowMs: try Self.int64(c, "now_ms")
            )
            if try Self.bool(c, "valid") {
                let snap = try XCTUnwrap(decoded.valueOrNil, "Expected valid on \(name)")
                XCTAssertFalse(snap.containsVaultKeyMaterial)
                XCTAssertEqual(snap.items.count, try Self.int(c, "expected_item_count"), name)
                XCTAssertEqual(
                    snap.nextExpiryAtMs,
                    Self.optInt64(c, "expected_next_expiry_ms"),
                    name
                )
            } else {
                XCTAssertEqual(decoded.errorOrNil, try Self.str(c, "expected_error"), name)
            }
        }
    }

    func testParcelUnwrapVectorsEnforce3CardsCap60sCapOneTapPermanentVanishAndZeroNagging() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "parcel_unwrap_cases")
        XCTAssertGreaterThanOrEqual(cases.count, 12)
        for item in cases {
            guard case .objVal(let c) = item else { continue }
            let name = try Self.str(c, "name")
            if c["first_friday_checks"] != nil {
                for chkItem in try Self.arr(c, "first_friday_checks") {
                    guard case .objVal(let chk) = chkItem else { continue }
                    let y = try Self.int(chk, "year")
                    let m = try Self.int(chk, "month")
                    XCTAssertEqual(
                        ParcelUnwrapEngine.firstFridayDayOfMonth(year: y, month: m),
                        try Self.int(chk, "expected_day"),
                        name
                    )
                    XCTAssertNotNil(
                        ParcelUnwrapEngine.firstFridayUnlockEpochMs(
                            year: y, month: m, localZoneId: "America/New_York"
                        )
                    )
                }
                continue
            }
            let cards = try Self.arr(c, "cards").compactMap { cardItem -> ParcelTryItCard? in
                guard case .objVal(let co) = cardItem else { return nil }
                return ParcelTryItCard(
                    cardId: try Self.str(co, "card_id"),
                    featureSlug: try Self.str(co, "feature_slug"),
                    title: try Self.str(co, "title"),
                    sandboxKind: try Self.str(co, "sandbox_kind"),
                    estimatedSeconds: try Self.int(co, "estimated_seconds")
                )
            }
            let rawDef = ParcelDefinition(
                parcelId: try Self.str(c, "parcel_id"),
                sequenceNumber: try Self.int(c, "sequence"),
                title: try Self.str(c, "title"),
                subtitle: try Self.str(c, "subtitle"),
                unlockAtMs: try Self.int64(c, "unlock_at_ms"),
                activeUntilMs: try Self.int64(c, "active_until_ms"),
                cards: cards
            )
            let defRes = ParcelUnwrapEngine.validateDefinition(rawDef)
            if !(try Self.bool(c, "valid_definition")) {
                XCTAssertEqual(defRes.errorOrNil, try Self.str(c, "expected_error"), name)
                continue
            }
            let def = try XCTUnwrap(defRes.valueOrNil, "Expected valid def on \(name)")
            XCTAssertTrue((1...BroadcastsPolicy.maxParcelCards).contains(def.cards.count))
            XCTAssertLessThanOrEqual(
                def.totalEstimatedSeconds,
                BroadcastsPolicy.maxParcelTotalSeconds
            )

            var progress = ParcelProgress(parcelId: def.parcelId)
            var stepTs = def.unlockAtMs + 1_000
            let actions = try Self.arr(c, "actions").compactMap { $0.strictString() }
            for act in actions {
                if act == "unwrap" {
                    progress = ParcelUnwrapEngine.unwrap(progress: progress, nowMs: stepTs)
                } else if act == "dismiss" {
                    progress = ParcelUnwrapEngine.dismissOneTap(progress: progress, nowMs: stepTs)
                } else if act.hasPrefix("complete:") {
                    let cardId = String(act.dropFirst("complete:".count))
                    progress = ParcelUnwrapEngine.completeTryItCard(
                        definition: def, progress: progress, cardId: cardId, nowMs: stepTs
                    )
                }
                stepTs += 5_000
            }
            let urgent = c["has_urgent_interruption"]?.strictBool() ?? false
            let eval = ParcelUnwrapEngine.evaluateSlot(
                definition: def,
                progress: progress,
                nowMs: try Self.int64(c, "now_ms"),
                installedAtMs: try Self.int64(c, "installed_at_ms"),
                hasUrgentInterruption: urgent
            )
            XCTAssertEqual(
                eval.shouldMountTransientSlot,
                try Self.bool(c, "expected_should_mount"),
                name
            )
            XCTAssertEqual(
                eval.isPermanentlyVanished,
                try Self.bool(c, "expected_permanently_vanished"),
                name
            )
            XCTAssertEqual(eval.osBadgeDelta, try Self.int(c, "expected_os_badge_delta"), name)
            XCTAssertEqual(
                eval.emitsTelemetry,
                try Self.bool(c, "expected_emits_telemetry"),
                name
            )
            XCTAssertEqual(
                eval.archivedInAtlas,
                try Self.bool(c, "expected_archived_in_atlas"),
                name
            )
            XCTAssertFalse(eval.sendsMarketingPush)

            if eval.isPermanentlyVanished && !actions.isEmpty {
                let laterNow = (try Self.int64(c, "now_ms")) + 60_000
                let laterEval = ParcelUnwrapEngine.evaluateSlot(
                    definition: def,
                    progress: ParcelUnwrapEngine.unwrap(progress: progress, nowMs: laterNow),
                    nowMs: laterNow,
                    installedAtMs: try Self.int64(c, "installed_at_ms")
                )
                XCTAssertFalse(laterEval.shouldMountTransientSlot, name)
            }
        }
    }

    func testHygienePeerWipeAndAccountDeletionVectorsLeaveZeroResidue() throws {
        let root = try Self.loadVectors()
        let cases = try Self.arr(root, "hygiene_erasure_cases")
        XCTAssertEqual(cases.count, 4)
        let nowMs: Int64 = 1_766_660_000_000
        for item in cases {
            guard case .objVal(let c) = item else { continue }
            let name = try Self.str(c, "name")
            switch try Self.str(c, "op") {
            case "wipe_peer", "wipe_peer_non_member_slot":
                let targetPeer = try Self.str(c, "target_peer_id")
                let survivingPeer = try Self.str(c, "surviving_peer_id")
                let initialEpoch = try Self.int(c, "initial_circle_epoch")
                let populated = try buildPopulatedLocalState(
                    peerA: "peer_maya",
                    peerB: survivingPeer,
                    initialEpoch: initialEpoch,
                    nowMs: nowMs
                )
                let wiped = populated.wipePeer(targetPeer, nowMs: nowMs)
                XCTAssertEqual(
                    wiped.hasResidueForPeer(targetPeer),
                    try Self.bool(c, "expected_target_residue"),
                    name
                )
                XCTAssertEqual(
                    wiped.hasResidueForPeer(survivingPeer),
                    try Self.bool(c, "expected_surviving_residue"),
                    name
                )
                XCTAssertEqual(
                    wiped.circleSlots[0]?.keyEpoch,
                    try Self.int(c, "expected_rotated_circle_epoch"),
                    name
                )
                if let expWidgetCount = Self.optInt(c, "expected_widget_remaining_count") {
                    XCTAssertEqual(wiped.widgetSnapshot?.items.count, expWidgetCount, name)
                }
            case "wipe_account_deletion":
                let populated = try buildPopulatedLocalState(
                    peerA: "peer_maya",
                    peerB: "peer_sam",
                    initialEpoch: 2,
                    nowMs: nowMs
                )
                XCTAssertFalse(populated.isCompletelyEmpty)
                let wiped = populated.wipeForAccountDeletion()
                XCTAssertEqual(
                    wiped.isCompletelyEmpty,
                    try Self.bool(c, "expected_completely_empty"),
                    name
                )
                XCTAssertFalse(wiped.hasResidueForPeer("peer_maya"))
                XCTAssertFalse(wiped.hasResidueForPeer("peer_sam"))
                XCTAssertNil(wiped.widgetSnapshot)
            case "purge_expired":
                let populated = try buildPopulatedLocalState(
                    peerA: "peer_maya",
                    peerB: "peer_sam",
                    initialEpoch: 2,
                    nowMs: nowMs,
                    peerAExpiresAtMs: nowMs + 5_000,
                    peerBExpiresAtMs: nowMs + 60_000
                )
                let purged = populated.purgeExpired(nowMs: nowMs + 5_000)
                XCTAssertEqual(
                    purged.activePayloads.count,
                    try Self.int(c, "expected_remaining_payloads"),
                    name
                )
                XCTAssertEqual(
                    purged.pendingDmReplyStubs.count,
                    try Self.int(c, "expected_remaining_stubs"),
                    name
                )
                XCTAssertEqual(
                    purged.widgetSnapshot?.items.count,
                    try Self.int(c, "expected_remaining_widget_items"),
                    name
                )
            default:
                XCTFail("Unknown hygiene op in \(name)")
            }
        }
    }

    private func buildPopulatedLocalState(
        peerA: String,
        peerB: String,
        initialEpoch: Int,
        nowMs: Int64,
        peerAExpiresAtMs: Int64? = nil,
        peerBExpiresAtMs: Int64? = nil
    ) throws -> BroadcastsLocalState {
        let bidA = "11111111-2222-4333-8444-555555555555"
        let bidB = "22222222-3333-4444-8555-666666666666"
        let recA = DecryptedBroadcastRecord(
            authenticatedSenderId: peerA,
            senderDisplayName: "Maya",
            envelope: BroadcastInnerEnvelope(
                broadcastId: bidA,
                sentAtMs: nowMs - 120_000,
                expiresAtMs: peerAExpiresAtMs ?? (nowMs + 30_000),
                audienceSubsetId: "close_friends",
                keyEpoch: initialEpoch,
                content: .statusNote(StatusNotePayload(text: "Hello from Maya"))
            ),
            receivedAtMs: nowMs - 119_500
        )
        let recB = DecryptedBroadcastRecord(
            authenticatedSenderId: peerB,
            senderDisplayName: "Sam",
            envelope: BroadcastInnerEnvelope(
                broadcastId: bidB,
                sentAtMs: nowMs - 110_000,
                expiresAtMs: peerBExpiresAtMs ?? (nowMs + 60_000),
                audienceSubsetId: "close_friends",
                keyEpoch: initialEpoch,
                content: .statusNote(StatusNotePayload(text: "Hello from Sam"))
            ),
            receivedAtMs: nowMs - 109_500
        )
        let stubA = try XCTUnwrap(
            BroadcastsDeckEngine.buildPrivateDmReplyStub(
                record: recA, selfUserId: "user_self", replyText: "Hi Maya!", nowMs: nowMs
            ).valueOrNil
        )
        let stubB = try XCTUnwrap(
            BroadcastsDeckEngine.buildPrivateDmReplyStub(
                record: recB, selfUserId: "user_self", replyText: "Hi Sam!", nowMs: nowMs
            ).valueOrNil
        )
        let ledger = RitualKeepsakeLedger(optedIn: true)
            .recordRitual(peerId: peerA, broadcastId: bidA, kind: .morning)
            .recordRitual(peerId: peerB, broadcastId: bidB, kind: .goodnight)
        let widget = BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
            records: [recA, recB], nowMs: nowMs
        )
        let parcelDef = ParcelDefinition(
            parcelId: "parcel-001-demo",
            sequenceNumber: 1,
            title: "Parcel #1",
            subtitle: "Try it",
            unlockAtMs: nowMs - 10_000,
            activeUntilMs: nowMs + 90_000,
            cards: [
                ParcelTryItCard(
                    cardId: "card-1",
                    featureSlug: "walkie_ptt",
                    title: "Walkie",
                    sandboxKind: "ptt",
                    estimatedSeconds: 20
                )
            ]
        )
        return BroadcastsLocalState(
            activePayloads: [bidA: recA, bidB: recB],
            circleSlots: [
                0: CircleSlotKeyState(
                    circleSlot: 0,
                    distributionId: "close_friends",
                    keyEpoch: initialEpoch,
                    memberPeerIds: [peerA, peerB]
                )
            ],
            peerSenderKeyDistributions: [
                peerA: [String(repeating: "d", count: 64)],
                peerB: [String(repeating: "e", count: 64)]
            ],
            peerTimezoneHints: [
                peerA: try PeerTimezoneHint(revision: 1, tz: "Asia/Tokyo"),
                peerB: try PeerTimezoneHint(revision: 1, tz: "America/New_York")
            ],
            blockedPeerIds: ["peer_blocked"],
            ritualKeepsakes: ledger,
            widgetSnapshot: widget,
            pendingDmReplyStubs: [bidA: stubA, bidB: stubB],
            parcelDefinitions: [parcelDef.parcelId: parcelDef],
            parcelProgress: [
                parcelDef.parcelId: ParcelProgress(
                    parcelId: parcelDef.parcelId, unwrappedAtMs: nowMs
                )
            ]
        )
    }

    func testRitualKeepsakeOptInMilestonesPrivacyFallbackAndCodecEdgeBranches() throws {
        var optedOut = RitualKeepsakeLedger(optedIn: false)
        optedOut = optedOut.recordRitual(peerId: "peer_mom", broadcastId: "b1", kind: .morning)
        XCTAssertEqual(optedOut.cumulativeCount(peerId: "peer_mom"), 0)
        XCTAssertTrue(optedOut.unlockedMilestones(peerId: "peer_mom").isEmpty)

        var ledger = RitualKeepsakeLedger(optedIn: true)
        for i in 0..<35 {
            ledger = ledger.recordRitual(
                peerId: "peer_mom", broadcastId: "bid_\(i)", kind: .morning
            )
        }
        ledger = ledger.recordRitual(peerId: "peer_mom", broadcastId: "bid_0", kind: .morning)
        XCTAssertEqual(ledger.cumulativeCount(peerId: "peer_mom"), 35)
        XCTAssertEqual(ledger.cumulativeCount(peerId: "peer_mom", kind: .morning), 35)
        XCTAssertEqual(ledger.cumulativeCount(peerId: "peer_mom", kind: .goodnight), 0)
        XCTAssertEqual(ledger.unlockedMilestones(peerId: "peer_mom"), [10, 30])

        let optedOutBridge = BroadcastsDeckEngine.evaluateCrossTimezoneBridge(
            ritualKind: .morning,
            sentAtMs: 1_766_650_000_000,
            nowMs: 1_766_654_000_000,
            localZoneId: "America/New_York",
            peerHint: try PeerTimezoneHint(revision: 2, tz: nil)
        )
        XCTAssertFalse(optedOutBridge.isTimezoneShared)
        XCTAssertFalse(optedOutBridge.isBridgedAbroad)
        XCTAssertNil(optedOutBridge.peerZoneId)

        XCTAssertEqual(BroadcastGraphemes.count("\u{1100}\u{1161}\u{11A8}"), 1)
        XCTAssertEqual(BroadcastGraphemes.count("\r\n"), 1)

        XCTAssertNil(BroadcastJson.parse("{\"silent\":false,\"silent\":true}"))
        XCTAssertEqual(
            BroadcastsWireCodec.validateFetchQuery(limit: 101).errorOrNil,
            "invalid_broadcast_limit"
        )
        XCTAssertEqual(
            BroadcastsWireCodec.validateFetchQuery(limit: 20, after: "").errorOrNil,
            "invalid_broadcast_cursor"
        )
        XCTAssertEqual(
            BroadcastsWireCodec.validateFetchQuery(limit: 20, after: "cur_ok").valueOrNil,
            20
        )

        let receiptOk = BroadcastsWireCodec.decodeSendReceiptJson(
            "{\"broadcast_id\":\"11111111-2222-4333-8444-555555555555\","
                + "\"delivered_count\":4,\"expires_at\":\"2026-12-26T08:00:00+00:00\",\"silent\":true}"
        )
        XCTAssertEqual(receiptOk.valueOrNil?.deliveredCount, 4)
        let receiptBadSilent = BroadcastsWireCodec.decodeSendReceiptJson(
            "{\"broadcast_id\":\"11111111-2222-4333-8444-555555555555\","
                + "\"delivered_count\":4,\"expires_at\":\"2026-12-26T08:00:00+00:00\",\"silent\":false}"
        )
        XCTAssertEqual(receiptBadSilent.errorOrNil, "broadcast_must_be_silent")

        let ackRespOk = BroadcastsWireCodec.decodeAckResponseJson(
            "{\"acknowledged_count\":1,"
                + "\"acknowledged_ids\":[\"11111111-2222-4333-8444-555555555555\"]}"
        )
        XCTAssertEqual(ackRespOk.valueOrNil?.acknowledgedCount, 1)
        let ackRespMismatch = BroadcastsWireCodec.decodeAckResponseJson(
            "{\"acknowledged_count\":2,"
                + "\"acknowledged_ids\":[\"11111111-2222-4333-8444-555555555555\"]}"
        )
        XCTAssertEqual(ackRespMismatch.errorOrNil, "acknowledged_count_mismatch")
    }

    func testWireAliasConflictsFetchItemRejectionsAndJsonStrictnessGuards() {
        let actorId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        let actorDev = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
        let bobId = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
        let bobDev = "b1111111-1111-4111-8111-111111111111"
        let bid1 = "11111111-2222-4333-8444-555555555555"
        let bid2 = "22222222-3333-4444-8555-666666666666"
        let ct48 = BroadcastsPolicy.encodeBase64(Self.patternData(48))
        let sh48 = BroadcastsPolicy.encodeBase64(Self.patternData(48))
        let sh64 = BroadcastsPolicy.encodeBase64(Self.patternData(64))

        let conflictBid = BroadcastsWireCodec.decodeSendRequestJson(
            "{\"broadcast_id\":\"\(bid1)\",\"id\":\"\(bid2)\",\"ciphertext\":\"\(ct48)\","
                + "\"recipients\":[{\"recipient_id\":\"\(bobId)\",\"recipient_device_id\":\"\(bobDev)\"}]}",
            actorId: actorId,
            actorDeviceId: actorDev
        )
        XCTAssertEqual(conflictBid.errorOrNil, "ambiguous_broadcast_id")

        let conflictDid = BroadcastsWireCodec.decodeSendRequestJson(
            "{\"broadcast_id\":\"\(bid1)\",\"ciphertext\":\"\(ct48)\","
                + "\"recipients\":[{\"recipient_id\":\"\(bobId)\","
                + "\"recipient_device_id\":\"\(bobDev)\",\"device_id\":\"\(bid2)\"}]}",
            actorId: actorId,
            actorDeviceId: actorDev
        )
        XCTAssertEqual(conflictDid.errorOrNil, "ambiguous_device_id")

        let dupConflict = BroadcastsWireCodec.validateAndBuildSendRequest(
            broadcastId: bid1,
            ciphertext: Self.patternData(48),
            recipients: [
                BroadcastRecipientWireTarget(
                    recipientId: bobId, recipientDeviceId: bobDev, sealedHeader: Self.patternData(48)
                ),
                BroadcastRecipientWireTarget(
                    recipientId: bobId, recipientDeviceId: bobDev, sealedHeader: Self.patternData(64)
                )
            ],
            actorId: actorId,
            actorDeviceId: actorDev
        )
        XCTAssertEqual(dupConflict.errorOrNil, "duplicate_recipient_conflict")

        let selfDev = BroadcastsWireCodec.validateAndBuildSendRequest(
            broadcastId: bid1,
            ciphertext: Self.patternData(48),
            recipients: [
                BroadcastRecipientWireTarget(
                    recipientId: bobId, recipientDeviceId: actorDev, sealedHeader: nil
                )
            ],
            actorId: actorId,
            actorDeviceId: actorDev
        )
        XCTAssertEqual(selfDev.errorOrNil, "self_broadcast_not_allowed")

        let singleAck = BroadcastsWireCodec.decodeAckRequestJson("{\"broadcast_id\":\"\(bid1)\"}")
        XCTAssertEqual(singleAck.valueOrNil?.broadcastIds, [bid1])
        let bothPluralAck = BroadcastsWireCodec.decodeAckRequestJson(
            "{\"broadcast_ids\":[\"\(bid1)\"],\"ids\":[\"\(bid2)\"]}"
        )
        XCTAssertEqual(bothPluralAck.errorOrNil, "ambiguous_broadcast_ids")
        XCTAssertEqual(
            BroadcastsWireCodec.validateAndBuildAckRequest(
                broadcastIds: nil, singleBroadcastId: nil
            ).errorOrNil,
            "broadcast_ids_required"
        )

        let distHash = BroadcastsPolicy.distributionHash(
            distributionId: "close_friends", circleSlot: 1
        )
        let noisyItem = BroadcastsWireCodec.decodeFetchResponseJson(
            "{\"broadcasts\":[{\"broadcast_id\":\"\(bid1)\",\"distribution_hash\":\"\(distHash)\","
                + "\"circle_slot\":1,\"kind\":\"moment\",\"ciphertext\":\"\(ct48)\","
                + "\"sealed_header\":\"\(sh48)\",\"media_blob_id\":null,\"silent\":false,"
                + "\"created_at\":\"2026-12-25T08:00:00Z\",\"expires_at\":\"2026-12-26T08:00:00Z\"}],"
                + "\"has_more\":false,\"next_cursor\":null}"
        )
        XCTAssertEqual(noisyItem.errorOrNil, "broadcast_must_be_silent")

        let reversedTsItem = BroadcastsWireCodec.decodeFetchResponseJson(
            "{\"broadcasts\":[{\"broadcast_id\":\"\(bid1)\",\"distribution_hash\":\"\(distHash)\","
                + "\"circle_slot\":1,\"kind\":\"moment\",\"ciphertext\":\"\(ct48)\","
                + "\"sealed_header\":\"\(sh64)\",\"media_blob_id\":null,\"silent\":true,"
                + "\"created_at\":\"2026-12-26T08:00:00Z\",\"expires_at\":\"2026-12-25T08:00:00Z\"}],"
                + "\"has_more\":false,\"next_cursor\":null}"
        )
        XCTAssertEqual(reversedTsItem.errorOrNil, "invalid_expires_at")

        XCTAssertNil(BroadcastsPolicy.parseIsoTimestampMs("2026-12-25T08:00:00"))
        XCTAssertNil(BroadcastsPolicy.decodeStrictBase64("AB=="))

        let escapedObj = BroadcastJson.objVal([
            "ctrl": .strVal("a\"b\\c\u{0008}d\u{000C}e\nf\rg\th\u{001F}i"),
            "num": .doubleVal(12.5)
        ])
        if case .objVal(let reparsed) = BroadcastJson.parse(escapedObj.toCanonicalJson()) {
            XCTAssertEqual(
                reparsed["ctrl"]?.strictString(),
                "a\"b\\c\u{0008}d\u{000C}e\nf\rg\th\u{001F}i"
            )
        } else {
            XCTFail("Expected escaped JSON round-trip")
        }
    }

    func testEmptyDeckQuietHorizonDigestWidgetRoundTripAndParcelValidationBranches() {
        let nowMs: Int64 = 1_798_234_200_000
        let emptyDeck = BroadcastsDeckEngine.buildBroadcastDeck(
            records: [], nowMs: nowMs, localZoneId: "America/New_York"
        )
        XCTAssertEqual(emptyDeck.cards.count, 0)
        XCTAssertEqual(emptyDeck.horizonPreview.freshnessBand, .empty)
        XCTAssertTrue(emptyDeck.horizonPreview.topSenderOrbs.isEmpty)

        let goodnightNowMs: Int64 = 1_798_250_400_000
        let digestEnv = BroadcastInnerEnvelope(
            broadcastId: "11111111-2222-4333-8444-555555555555",
            sentAtMs: goodnightNowMs - 36_000_000,
            expiresAtMs: goodnightNowMs + 30_000_000,
            audienceSubsetId: "self_digest",
            keyEpoch: 1,
            content: .sundayDigest(
                SundayDigestPayload(
                    weekStartIsoDate: "2026-12-20",
                    highlightsCount: 5,
                    friendDisplayNames: ["Maya", "Sam"],
                    summaryLine: "5 calm moments this week"
                )
            )
        )
        let quietNoteEnv = BroadcastInnerEnvelope(
            broadcastId: "22222222-3333-4444-8555-666666666666",
            sentAtMs: goodnightNowMs - 28_800_000,
            expiresAtMs: goodnightNowMs + 40_000_000,
            audienceSubsetId: "close_friends",
            keyEpoch: 1,
            content: .statusNote(StatusNotePayload(text: "Quiet reading afternoon"))
        )
        let olderRitual = BroadcastInnerEnvelope(
            broadcastId: "33333333-4444-4555-8666-777777777777",
            sentAtMs: goodnightNowMs - 25_000_000,
            expiresAtMs: goodnightNowMs + 40_000_000,
            audienceSubsetId: "close_friends",
            keyEpoch: 1,
            content: .greetingRitual(
                GreetingRitualPayload(
                    ritualKind: .goodnight,
                    sceneId: "starry_window",
                    mirrorPoseId: "sleepy_moon",
                    note: "Early goodnight"
                )
            )
        )
        let newerRitualSameSender = BroadcastInnerEnvelope(
            broadcastId: "44444444-5555-4666-8777-888888888888",
            sentAtMs: goodnightNowMs - 24_000_000,
            expiresAtMs: goodnightNowMs + 40_000_000,
            audienceSubsetId: "close_friends",
            keyEpoch: 1,
            content: .greetingRitual(
                GreetingRitualPayload(
                    ritualKind: .goodnight,
                    sceneId: "fireflies",
                    mirrorPoseId: "sleepy_moon",
                    note: "Updated goodnight"
                )
            )
        )
        let untrustedNote = BroadcastInnerEnvelope(
            broadcastId: "55555555-6666-4777-8888-999999999999",
            sentAtMs: goodnightNowMs - 28_800_000,
            expiresAtMs: goodnightNowMs + 40_000_000,
            audienceSubsetId: "close_friends",
            keyEpoch: 1,
            content: .statusNote(StatusNotePayload(text: "Quiet reading afternoon"))
        )
        let records = [
            DecryptedBroadcastRecord(
                authenticatedSenderId: "user_self",
                senderDisplayName: "Me",
                envelope: digestEnv,
                receivedAtMs: goodnightNowMs
            ),
            DecryptedBroadcastRecord(
                authenticatedSenderId: "peer_maya",
                senderDisplayName: "Maya",
                envelope: quietNoteEnv,
                receivedAtMs: goodnightNowMs
            ),
            DecryptedBroadcastRecord(
                authenticatedSenderId: "peer_sam",
                senderDisplayName: "Sam",
                envelope: olderRitual,
                receivedAtMs: goodnightNowMs
            ),
            DecryptedBroadcastRecord(
                authenticatedSenderId: "peer_sam",
                senderDisplayName: "Sam",
                envelope: newerRitualSameSender,
                receivedAtMs: goodnightNowMs
            ),
            DecryptedBroadcastRecord(
                authenticatedSenderId: "peer_untrusted",
                senderDisplayName: "Stranger",
                envelope: untrustedNote,
                receivedAtMs: goodnightNowMs
            )
        ]
        let quietDeck = BroadcastsDeckEngine.buildBroadcastDeck(
            records: records,
            nowMs: goodnightNowMs,
            localZoneId: "America/New_York",
            untrustedPeerIds: ["peer_untrusted"],
            selfUserId: "user_self"
        )
        XCTAssertEqual(quietDeck.activeRitualWindow, .goodnight)
        XCTAssertEqual(quietDeck.cards.count, 3)
        XCTAssertEqual(quietDeck.horizonPreview.freshnessBand, .quiet)
        XCTAssertEqual(
            quietDeck.horizonPreview.topSenderOrbs.map(\.senderId),
            ["peer_sam", "peer_maya"]
        )

        let ritualRec = DecryptedBroadcastRecord(
            authenticatedSenderId: "peer_sam",
            senderDisplayName: "Sam",
            envelope: newerRitualSameSender,
            receivedAtMs: goodnightNowMs
        )
        let stubWithThumb = BroadcastsDeckEngine.buildPrivateDmReplyStub(
            record: ritualRec,
            selfUserId: "user_self",
            replyText: "Sleep well!",
            nowMs: goodnightNowMs,
            thumbnailPreviewData: Self.patternData(120)
        )
        XCTAssertNotNil(stubWithThumb.valueOrNil?.thumbnailBase64)
        if let builtStub = stubWithThumb.valueOrNil {
            XCTAssertEqual(
                BroadcastsDeckEngine.decodePrivateDmReplyStub(builtStub.toCanonicalJson())
                    .valueOrNil,
                builtStub
            )
        }

        let widgetSnap = BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
            records: records,
            nowMs: goodnightNowMs,
            untrustedPeerIds: ["peer_untrusted"]
        )
        XCTAssertEqual(
            BroadcastsDeckEngine.decodeWidgetBroadcastSnapshot(
                widgetSnap.toCanonicalJson(), nowMs: goodnightNowMs
            ).valueOrNil,
            widgetSnap
        )
        XCTAssertTrue(WidgetBroadcastSnapshot.empty(nowMs: goodnightNowMs).items.isEmpty)

        XCTAssertEqual(
            BroadcastsInnerCodec.validateStatusNote("Calm evening", moodEmoji: "☀️🌙").errorOrNil,
            "invalid_mood_emoji"
        )
        let dupCardParcel = ParcelDefinition(
            parcelId: "parcel-dup",
            sequenceNumber: 1,
            title: "Dup",
            subtitle: "Sub",
            unlockAtMs: 1_000,
            activeUntilMs: 2_000,
            cards: [
                ParcelTryItCard(
                    cardId: "same-id",
                    featureSlug: "feat_a",
                    title: "A",
                    sandboxKind: "demo_a",
                    estimatedSeconds: 15
                ),
                ParcelTryItCard(
                    cardId: "same-id",
                    featureSlug: "feat_b",
                    title: "B",
                    sandboxKind: "demo_b",
                    estimatedSeconds: 15
                )
            ]
        )
        XCTAssertEqual(
            ParcelUnwrapEngine.validateDefinition(dupCardParcel).errorOrNil,
            "duplicate_parcel_card_id"
        )
        let slotKey = CircleSlotKeyState(
            circleSlot: 2,
            distributionId: "family_circle",
            keyEpoch: 1,
            memberPeerIds: ["peer_sam"]
        )
        XCTAssertEqual(
            slotKey.distributionHash,
            BroadcastsPolicy.distributionHash(distributionId: "family_circle", circleSlot: 2)
        )
        XCTAssertFalse(
            RitualKeepsakeLedger(optedIn: true)
                .recordRitual(peerId: "peer_sam", broadcastId: "b1", kind: .morning)
                .wipeAll()
                .optedIn
        )
    }

    func testStatusNoteDraftPreservesTrailingSpaceWhileSubmitTrims() {
        // BUG-18: Live typing must preserve spaces between words instead of stripping trailing whitespace.
        XCTAssertEqual(BroadcastsInnerCodec.truncateStatusNoteDraft("Lantern glowing "), "Lantern glowing ")
        XCTAssertEqual(BroadcastsInnerCodec.truncateStatusNoteDraft("Lantern\nglowing\r\n"), "Lantern glowing ")
        XCTAssertEqual(BroadcastsInnerCodec.truncateStatusNoteDraft("A\tb "), "A b ")

        // Control / bidi overrides are still stripped during live typing.
        XCTAssertEqual(BroadcastsInnerCodec.truncateStatusNoteDraft("Hi\u{202E} there "), "Hi there ")

        // Grapheme cap still applies at 60 without trimming a space sitting inside the cap.
        let fiftyNinePlusSpace = String(repeating: "a", count: 59) + " "
        XCTAssertEqual(BroadcastsInnerCodec.truncateStatusNoteDraft(fiftyNinePlusSpace), fiftyNinePlusSpace)
        let sixtyPlusExtra = String(repeating: "a", count: 59) + " bc"
        XCTAssertEqual(
            BroadcastsInnerCodec.truncateStatusNoteDraft(sixtyPlusExtra),
            String(repeating: "a", count: 59) + " "
        )

        // Submit sanitization trims leading/trailing whitespace and collapses internal runs.
        XCTAssertEqual(BroadcastsInnerCodec.truncateStatusNote("  Lantern glowing  "), "Lantern glowing")
        XCTAssertEqual(BroadcastsInnerCodec.truncateStatusNote("Lantern   glowing "), "Lantern glowing")
        if case .ok(let payload) = BroadcastsInnerCodec.validateStatusNote("  Lantern glowing  ", moodEmoji: "🏮") {
            XCTAssertEqual(payload.text, "Lantern glowing")
            XCTAssertEqual(payload.moodEmoji, "🏮")
        } else {
            XCTFail("Expected validateStatusNote to succeed after trimming whitespace")
        }
    }

    func testVoicePostcardOptionalE2eeKeyFieldsRoundTripAndOmitWhenNil() {
        let validSha = String(repeating: "a", count: 64)
        let blobId = "11111111-1111-4111-8111-111111111111"
        let attachmentId = "22222222-2222-4222-8222-222222222222"
        let keyB64 = BroadcastsPolicy.encodeBase64(Data(repeating: 0x42, count: 32))
        let sentAtMs: Int64 = 1_760_000_000_000
        let expiresAtMs = sentAtMs + Int64(BroadcastsPolicy.defaultTtlSeconds) * 1_000

        let legacyEnvelope = BroadcastInnerEnvelope(
            broadcastId: "33333333-3333-4333-8333-333333333333",
            sentAtMs: sentAtMs,
            expiresAtMs: expiresAtMs,
            audienceSubsetId: "circle.close",
            keyEpoch: 1,
            content: .voicePostcard(
                VoicePostcardPayload(
                    mediaBlobId: blobId,
                    mediaSha256: validSha,
                    mimeType: "audio/mp4",
                    durationMs: 4_000,
                    waveformSamples: [12, 48, 72],
                    transcriptHint: nil
                )
            )
        )
        let legacyJson = BroadcastsInnerCodec.encodeInnerEnvelopeJson(legacyEnvelope)
        XCTAssertFalse(legacyJson.contains("media_key_b64"))
        XCTAssertFalse(legacyJson.contains("media_attachment_id"))
        XCTAssertFalse(legacyJson.contains("media_plaintext_bytes"))
        if case .ok(let decodedLegacy) = BroadcastsInnerCodec.decodeInnerEnvelopeJson(legacyJson) {
            XCTAssertEqual(decodedLegacy, legacyEnvelope)
        } else {
            XCTFail("Expected legacy voice postcard JSON to decode cleanly")
        }

        let keyedEnvelope = BroadcastInnerEnvelope(
            broadcastId: "44444444-4444-4444-8444-444444444444",
            sentAtMs: sentAtMs,
            expiresAtMs: expiresAtMs,
            audienceSubsetId: "circle.close",
            keyEpoch: 1,
            content: .voicePostcard(
                VoicePostcardPayload(
                    mediaBlobId: blobId,
                    mediaSha256: validSha,
                    mimeType: "audio/mp4",
                    durationMs: 4_000,
                    waveformSamples: [12, 48, 72],
                    transcriptHint: "hello",
                    mediaKeyB64: keyB64,
                    mediaAttachmentId: attachmentId,
                    mediaPlaintextBytes: 12_345
                )
            )
        )
        let keyedJson = BroadcastsInnerCodec.encodeInnerEnvelopeJson(keyedEnvelope)
        XCTAssertTrue(keyedJson.contains("\"media_key_b64\":\"\(keyB64)\""))
        XCTAssertTrue(keyedJson.contains("\"media_attachment_id\":\"\(attachmentId)\""))
        XCTAssertTrue(keyedJson.contains("\"media_plaintext_bytes\":12345"))
        if case .ok(let decodedKeyed) = BroadcastsInnerCodec.decodeInnerEnvelopeJson(keyedJson) {
            XCTAssertEqual(decodedKeyed, keyedEnvelope)
        } else {
            XCTFail("Expected keyed voice postcard JSON to round-trip cleanly")
        }

        let badKey = BroadcastInnerEnvelope(
            broadcastId: "55555555-5555-4555-8555-555555555555",
            sentAtMs: sentAtMs,
            expiresAtMs: expiresAtMs,
            audienceSubsetId: "circle.close",
            keyEpoch: 1,
            content: .voicePostcard(
                VoicePostcardPayload(
                    mediaBlobId: blobId,
                    mediaSha256: validSha,
                    mimeType: "audio/mp4",
                    durationMs: 4_000,
                    waveformSamples: [20, 40],
                    transcriptHint: nil,
                    mediaKeyB64: BroadcastsPolicy.encodeBase64(Data(repeating: 1, count: 16))
                )
            )
        )
        if case .err(let code) = BroadcastsInnerCodec.validateEnvelope(badKey) {
            XCTAssertEqual(code, "invalid_media_key")
        } else {
            XCTFail("Expected invalid_media_key for 16-byte key")
        }
    }
}
