import CryptoKit
import Foundation
import LibSignalClient
import VipiCore
import XCTest
@testable import Vipi

/// Physical-device golden-vector & A1/A3 parity suite for Slice I6.
/// Loads bundled `qa/backup/vectors.json`, `qa/protocol/wire-vectors-v1.json`,
/// and `qa/protocol/groups-v2-vectors-v1.json` with real AES-GCM, SQLCipher, and codecs.
final class I6CodecAndGroupsParityTests: XCTestCase {
    private static let backupPassword = "correct horse vipi 2026"
    private static let backupSalt = Data(0..<16)
    private static let backupPrefix = Data(160..<168)

    private func loadJSONResource(_ name: String) throws -> [String: Any] {
        let url = try XCTUnwrap(Bundle(for: Self.self).url(forResource: name, withExtension: "json"))
        return try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: Any])
    }

    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("\(prefix)-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    private func makeVault(account: UUID) throws -> MessageVault {
        let dir = try makeTempDir("i6-vault")
        addTeardownBlock {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        return try MessageVault(account: account, directory: dir)
    }

    private func hexToData(_ hex: String) -> Data {
        var bytes: [UInt8] = []
        bytes.reserveCapacity(hex.count / 2)
        var idx = hex.startIndex
        while idx < hex.endIndex {
            let next = hex.index(idx, offsetBy: 2)
            bytes.append(UInt8(hex[idx..<next], radix: 16)!)
            idx = next
        }
        return Data(bytes)
    }

    private func uint32BE(_ value: UInt32) -> Data {
        Data([UInt8((value >> 24) & 255), UInt8((value >> 16) & 255), UInt8((value >> 8) & 255), UInt8(value & 255)])
    }

    private func writeRawEncryptedBackup(
        records: [[String: Any]], key: SymmetricKey, to url: URL
    ) throws {
        var blob = Data("VIPIHST1".utf8) + uint32BE(HistoryBackupCodec.iterations) + Self.backupSalt + Self.backupPrefix
        for (idx, row) in records.enumerated() {
            let raw = try JSONSerialization.data(withJSONObject: row, options: [.sortedKeys, .withoutEscapingSlashes])
            let counter = uint32BE(UInt32(idx))
            let length = uint32BE(UInt32(raw.count + 16))
            let header = blob.prefix(36)
            let sealed = try AES.GCM.seal(
                raw, using: key, nonce: AES.GCM.Nonce(data: Self.backupPrefix + counter),
                authenticating: header + counter + length)
            blob += length + sealed.ciphertext + sealed.tag
        }
        try blob.write(to: url, options: .atomic)
    }

    // MARK: - 1. Backup Sanitizer Pinned to qa/backup/vectors.json

    func testBackupBoundaryVectorsAndStrictUsernameVsDisplayName() throws {
        let root = try loadJSONResource("vectors")
        let baseRecords = try XCTUnwrap(root["records"] as? [[String: Any]])
        let accountStr = try XCTUnwrap(baseRecords[0]["account_id"] as? String)
        let account = try XCTUnwrap(UUID(uuidString: accountStr))
        let boundary = try XCTUnwrap(root["boundary_cases"] as? [String: Any])
        let cases = try XCTUnwrap(boundary["cases"] as? [[String: Any]])
        let byName = Dictionary(uniqueKeysWithValues: cases.map { ($0["name"] as! String, $0) })

        let dir = try makeTempDir("i6-backup")
        let derived = try HistoryBackupCodec.deriveKey(password: Self.backupPassword, salt: Self.backupSalt)
        let symKey = SymmetricKey(data: derived)

        func inspectRaw(_ label: String, records: [[String: Any]]) throws -> [HistoryBackupRecord] {
            let url = dir.appendingPathComponent("\(label)-\(UUID().uuidString).vipihistory")
            try writeRawEncryptedBackup(records: records, key: symKey, to: url)
            var out: [HistoryBackupRecord] = []
            _ = try HistoryBackupCodec.inspect(url: url, key: symKey, account: account) { out.append($0) }
            return out
        }

        // 1. BiDi marks (U+200E, U+200F) rejected strictly.
        var bidiRecords = baseRecords
        let bidiPeer = try XCTUnwrap(byName["peer_display_name_bidi_marks"]?["record"] as? [String: Any])
        let bidiPeerID = try XCTUnwrap(bidiPeer["id"] as? String)
        bidiRecords[1] = bidiPeer
        bidiRecords[2]["peer_id"] = bidiPeerID
        bidiRecords[3]["peer_id"] = bidiPeerID
        XCTAssertThrowsError(try inspectRaw("bidi", records: bidiRecords))

        // 2. All 17 disallowed Unicode control/format/BiDi/ZWSP/BOM chars rejected in display_name.
        let disallowedScalars: [Unicode.Scalar] = [
            "\u{2066}", "\u{2067}", "\u{2068}", "\u{2069}",
            "\u{202a}", "\u{202b}", "\u{202c}", "\u{202d}", "\u{202e}",
            "\u{200e}", "\u{200f}", "\u{061c}",
            "\u{200b}", "\u{feff}",
            "\u{0085}", "\u{009b}", "\u{0007}"
        ]
        for (i, scalar) in disallowedScalars.enumerated() {
            var rows = baseRecords
            rows[1]["display_name"] = "a\(scalar)b"
            XCTAssertThrowsError(
                try inspectRaw("bad-char-\(i)", records: rows),
                "scalar U+\(String(scalar.value, radix: 16))")
        }

        // 3. ZWNJ (U+200C) and ZWJ (U+200D) stay allowed in display_name.
        for allowed in ["می\u{200c}خواهم", "Family 👨‍👩‍👧‍👦"] {
            var rows = baseRecords
            rows[1]["display_name"] = allowed
            let parsed = try inspectRaw("allowed-fmt", records: rows)
            guard case .peer(let peer) = parsed[1] else { return XCTFail("Expected peer") }
            XCTAssertEqual(peer.displayName, allowed)
        }

        // 4. Whitespace-only display_name (ASCII, NBSP, NEL) normalizes to nil (decode & Writer encode).
        let blankFixture = try XCTUnwrap(byName["peer_display_name_whitespace_only"]?["record"] as? [String: Any])
        var blankRows = baseRecords
        blankRows[1] = blankFixture
        blankRows[2]["peer_id"] = blankFixture["id"]
        blankRows[3]["peer_id"] = blankFixture["id"]
        let blankParsed = try inspectRaw("blank-fixture", records: blankRows)
        guard case .peer(let blankPeer) = blankParsed[1] else { return XCTFail("Expected peer") }
        XCTAssertNil(blankPeer.displayName)
        XCTAssertEqual(blankPeer.username, "blank_name")

        for blankName in ["   ", " \u{00a0} ", "\u{0085}"] {
            var rows = baseRecords
            rows[1]["display_name"] = blankName
            let parsed = try inspectRaw("blank-dn", records: rows)
            guard case .peer(let peer) = parsed[1] else { return XCTFail("Expected peer") }
            XCTAssertNil(peer.displayName)

            let outURL = dir.appendingPathComponent("writer-\(UUID().uuidString).vipihistory")
            let writer = try HistoryBackupCodec.Writer(
                url: outURL, password: Self.backupPassword, account: account,
                salt: Self.backupSalt, noncePrefix: Self.backupPrefix)
            for rec in parsed {
                if case .peer(let p) = rec {
                    try writer.append(.peer(HistoryBackupPeer(id: p.id, username: p.username, displayName: blankName)))
                } else {
                    try writer.append(rec)
                }
            }
            try writer.finish()
            var reread: [HistoryBackupRecord] = []
            _ = try HistoryBackupCodec.inspect(url: outURL, key: symKey, account: account) { reread.append($0) }
            guard case .peer(let encodedPeer) = reread[1] else { return XCTFail("Expected peer") }
            XCTAssertNil(encodedPeer.displayName)
        }

        // 5. CRITICAL X2 guard: username MUST reject blank/NBSP/NEL/empty strictly as Failure.damaged!
        for badUsername in ["   ", " \u{00a0}\t ", "\u{0085}", ""] {
            var rows = baseRecords
            rows[1]["username"] = badUsername
            XCTAssertThrowsError(
                try inspectRaw("bad-user", records: rows), "username \(badUsername.debugDescription)"
            ) { error in
                guard case HistoryBackupCodec.Failure.damaged = error else {
                    return XCTFail("Expected Failure.damaged, got \(error)")
                }
            }
        }

        // 6. NBSP-only and NEL-only message text rejected strictly.
        for caseName in ["message_text_nbsp_only", "message_text_nel_only"] {
            var rows = baseRecords
            rows[2] = try XCTUnwrap(byName[caseName]?["record"] as? [String: Any])
            XCTAssertThrowsError(try inspectRaw(caseName, records: rows), caseName)
        }
    }

    // MARK: - 2. ChatFeatures & SealedReceipt Pinned to qa/protocol/wire-vectors-v1.json

    func testChatFeaturesAndSealedReceiptBoundaryVectors() throws {
        let root = try loadJSONResource("wire-vectors-v1")
        let decoder = JSONDecoder()

        let cf = try XCTUnwrap(root["chat_features"] as? [String: Any])
        let boundary = try XCTUnwrap(cf["boundary_cases"] as? [String: Any])
        let invalidCases = try XCTUnwrap(boundary["invalid_feature_cases"] as? [[String: Any]])
        XCTAssertEqual(invalidCases.count, 5)
        for entry in invalidCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let parentText = try XCTUnwrap(entry["parent_text"] as? String)
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let wireDecoded = try decoder.decode(WireChatFeatures.self, from: Data(wire.utf8))
            let validated = wireDecoded.value?.validated(in: parentText)
            if (entry["expected_is_non_timeline_event"] as? Bool) == true {
                XCTAssertTrue(wireDecoded.rawHadReaction, name)
                XCTAssertNil(validated?.reaction, name)
            } else {
                XCTAssertNil(validated?.reply, name)
                XCTAssertNil(validated?.link_preview, name)
            }
        }

        let rejectedURLs = try XCTUnwrap(boundary["safe_link_rejected_urls"] as? [[String: Any]])
        XCTAssertEqual(rejectedURLs.count, 5)
        for entry in rejectedURLs {
            let name = try XCTUnwrap(entry["name"] as? String)
            let raw = try XCTUnwrap(entry["url"] as? String)
            let url = try XCTUnwrap(URL(string: raw), name)
            XCTAssertFalse(ChatFeatures.Preview.publicURL(url), name)
        }
        XCTAssertFalse(ChatFeatures.Preview.publicURL(URL(string: "https://user@example.com/a")!))
        XCTAssertFalse(ChatFeatures.Preview.publicURL(URL(string: "https://127.0.0.1/a")!))
        XCTAssertTrue(ChatFeatures.Preview.publicURL(URL(string: "https://example.com/guide")!))

        let sealedSection = try XCTUnwrap(root["sealed_receipt"] as? [String: Any])
        for entry in try XCTUnwrap(sealedSection["valid_receipts"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let sender = try XCTUnwrap(UUID(uuidString: try XCTUnwrap(entry["authenticated_sender_id"] as? String)))
            let recipient = try XCTUnwrap(UUID(uuidString: try XCTUnwrap(entry["recipient_account_id"] as? String)))
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let payload = try decoder.decode(SealedReceiptPayload.self, from: Data(wire.utf8))
            let ids = try MessagingCore.validateSealedReceipt(
                payload, authenticatedSender: sender, recipientAccount: recipient)
            XCTAssertEqual(ids.count, 1, name)
        }
        for entry in try XCTUnwrap(sealedSection["invalid_receipts"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let sender = try XCTUnwrap(UUID(uuidString: try XCTUnwrap(entry["authenticated_sender_id"] as? String)))
            let recipient = try XCTUnwrap(UUID(uuidString: try XCTUnwrap(entry["recipient_account_id"] as? String)))
            let wire = try XCTUnwrap(entry["wire_json"] as? String)
            let payload = try decoder.decode(SealedReceiptPayload.self, from: Data(wire.utf8))
            XCTAssertThrowsError(
                try MessagingCore.validateSealedReceipt(
                    payload, authenticatedSender: sender, recipientAccount: recipient),
                name)
        }
        // Uppercase recipient must also be rejected strictly.
        let validID = "bbbbbbbb-1111-4111-8111-111111111111"
        let upperRecipient = SealedReceiptPayload(
            version: 1, kind: "receipt", sender: "11111111-1111-4111-8111-111111111111",
            recipient: "22222222-aaaa-4222-8222-222222222222".uppercased(),
            sender_device_id: "a1a1a1a1-0000-4000-8000-000000000011",
            receipt_type: "delivery", message_ids: [validID], createdAt: 1_765_670_400_000)
        XCTAssertThrowsError(
            try MessagingCore.validateSealedReceipt(
                upperRecipient,
                authenticatedSender: UUID(uuidString: "11111111-1111-4111-8111-111111111111")!,
                recipientAccount: UUID(uuidString: "22222222-aaaa-4222-8222-222222222222")!))
    }

    // MARK: - 3. GV2 Broadcast Invalid Vectors, SKDM Requests & Notification TTL

    func testGroupsV2BroadcastInvalidVectorsAndSKDMRequests() throws {
        XCTAssertEqual(NotificationGroupV2Envelope.maxBroadcastTTLMs, 7 * 86_400_000 + 300_000)
        XCTAssertEqual(GroupsV2BroadcastCodec.maxBroadcastTTLMs, 7 * 86_400_000 + 300_000)

        let root = try loadJSONResource("groups-v2-vectors-v1")
        let decoder = JSONDecoder()

        // 1. broadcast_app_layer_invalid_vectors through real GroupsV2BroadcastCodec + SQLCipher GroupsStore
        let account = UUID(uuidString: "aaaaaaaa-0000-4000-8000-000000000001")!
        let sender = UUID(uuidString: "bbbbbbbb-0000-4000-8000-000000000002")!
        let groupID = UUID(uuidString: "10000000-0000-4000-8000-000000000001")!
        let deviceID = UUID(uuidString: "b1b1b1b1-0000-4000-8000-000000000022")!
        let vault = try makeVault(account: account)
        defer { try? vault.close() }
        let store = GroupsStore(vault: vault)
        let snapshot = GroupSnapshot(
            id: groupID, title: "Team", epoch: 5, state: "active",
            members: [
                .init(
                    user_id: account, display_name: "Alice", username: "alice", role: .owner,
                    joined_epoch: 1, device_id: UUID()),
                .init(
                    user_id: sender, display_name: "Bob", username: "bob1", role: .member,
                    joined_epoch: 1, device_id: deviceID)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)

        let appInvalid = try XCTUnwrap(root["broadcast_app_layer_invalid_vectors"] as? [[String: Any]])
        XCTAssertEqual(appInvalid.count, 5)
        let isoFmt = ISO8601DateFormatter()
        isoFmt.formatOptions = [.withInternetDateTime, .withFractionalSeconds]

        for (idx, entry) in appInvalid.enumerated() {
            let name = try XCTUnwrap(entry["name"] as? String)
            let rawJSON = try XCTUnwrap(entry["raw_json"] as? String)
            let parsed = try GroupV2BroadcastPayload.decode(Data(rawJSON.utf8))
            let msgID = try XCTUnwrap(UUID(uuidString: parsed.messageID))
            let item = GroupBroadcastItem(
                seq: idx + 1, message_id: msgID, sender_id: sender, sender_device_id: deviceID,
                epoch: 5, kind: "message", cipher_type: 7, ciphertext: Data([1]), attachment_ids: [],
                silent: false,
                created_at: isoFmt.string(from: Date(timeIntervalSince1970: Double(parsed.createdAtMs) / 1000)),
                expires_at: isoFmt.string(
                    from: Date(timeIntervalSince1970: Double(parsed.createdAtMs + 86_400_000) / 1000)))
            let (msg, inserted) = try vault.transaction {
                try GroupsV2BroadcastCodec.applyMessagePlaintextInTransaction(
                    Data(rawJSON.utf8), item: item, group: snapshot, store: store, nowMs: parsed.createdAtMs + 1000)
            }
            if (entry["expected_is_non_timeline_event"] as? Bool) == true {
                XCTAssertEqual(msg.ignoredReactionEvent, true, name)
                XCTAssertTrue(msg.isNonTimelineEvent, name)
                XCTAssertNil(msg.features?.reaction, name)
                XCTAssertFalse(inserted, name)
                XCTAssertNil(try store.message(groupID, id: msgID), name)
            }
            if (entry["expected_creditor_matches_sender"] as? Bool) == false {
                XCTAssertNil(msg.paymentRequest, name)
            }
            if (entry["expected_call_me_ignored_in_group"] as? Bool) == true {
                XCTAssertNil(msg.callMe, name)
            }
        }
        XCTAssertEqual(try store.unread(groupID, account: account), 2)

        // 2. skdm_requests_response_vectors (including fractional microseconds & strict lowercase UUIDs)
        let skdm = try XCTUnwrap(root["skdm_requests_response_vectors"] as? [String: Any])
        for entry in try XCTUnwrap(skdm["valid_responses"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let raw = try XCTUnwrap(entry["response_json"] as? String)
            let decoded = try decoder.decode(GroupSKDMRequestsListResponse.self, from: Data(raw.utf8))
            let expectedCount = try XCTUnwrap((entry["expected_count"] as? NSNumber)?.intValue)
            XCTAssertEqual(decoded.requests.count, expectedCount, name)
            for req in decoded.requests {
                XCTAssertNotNil(req.requestedAtDate, name)
            }
        }
        for entry in try XCTUnwrap(skdm["invalid_responses"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let raw = try XCTUnwrap(entry["response_json"] as? String)
            XCTAssertThrowsError(
                try decoder.decode(GroupSKDMRequestsListResponse.self, from: Data(raw.utf8)), name)
        }
        for entry in try XCTUnwrap(skdm["invalid_items"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let raw = try XCTUnwrap(entry["item_json"] as? String)
            XCTAssertThrowsError(
                try decoder.decode(GroupSKDMRequestItem.self, from: Data(raw.utf8)), name)
        }
        let badTimestampItem = Data(
            """
            {"group_id":"10000000-0000-4000-8000-000000000001","requested_at":"not-a-date","requester_device_id":"c1c1c1c1-0000-4000-8000-000000000033","requester_id":"cccccccc-0000-4000-8000-000000000003"}
            """.utf8)
        XCTAssertThrowsError(try decoder.decode(GroupSKDMRequestItem.self, from: badTimestampItem))
    }

    // MARK: - 4. A1/A3 Alignments: Title-Key Epoch Binding, GroupMessage.sorted, Watermark-Safe InboxSummary

    func testTitleKeyEpochBindingOrderingAndSkewedInboxSummary() async throws {
        let root = try loadJSONResource("groups-v2-vectors-v1")
        let tkSection = try XCTUnwrap(root["title_key_epoch_binding_vectors"] as? [String: Any])
        let tkCases = try XCTUnwrap(tkSection["cases"] as? [[String: Any]])
        XCTAssertEqual(tkCases.count, 3)

        let owner = UUID(uuidString: "aaaaaaaa-0000-4000-8000-000000000001")!
        let admin = UUID(uuidString: "bbbbbbbb-0000-4000-8000-000000000002")!
        let member = UUID(uuidString: "cccccccc-0000-4000-8000-000000000003")!
        let member4 = UUID(uuidString: "dddddddd-0000-4000-8000-000000000004")!
        let groupID = UUID(uuidString: "10000000-0000-4000-8000-000000000001")!

        for entry in tkCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let envEpoch = try XCTUnwrap((entry["envelope_epoch"] as? NSNumber)?.intValue)
            let expectedApplied = try XCTUnwrap(entry["expected_title_key_applied"] as? Bool)
            let packet = try BootstrapRosterPacket.decodeAndVerify(
                hexToData(try XCTUnwrap(entry["zlib_hex"] as? String)))
            let vault = try makeVault(account: member)
            defer { try? vault.close() }
            let membership = GroupsMembership(vault: vault)
            let oldKey = Data(repeating: 0x09, count: 32)
            try vault.transaction {
                try GroupTitleCrypto.saveKeyInTransaction(oldKey, epoch: 1, for: groupID, in: vault)
            }
            let snap = GroupSnapshot(
                id: groupID, title: "Team", epoch: envEpoch, state: "active",
                members: [
                    .init(
                        user_id: owner, display_name: "O", username: "own", role: .owner,
                        joined_epoch: 1, device_id: UUID()),
                    .init(
                        user_id: admin, display_name: "A", username: "adm", role: .admin,
                        joined_epoch: 1, device_id: UUID()),
                    .init(
                        user_id: member, display_name: "M", username: "mem", role: .member,
                        joined_epoch: 1, device_id: UUID()),
                    .init(
                        user_id: member4, display_name: "M4", username: "mem4", role: .member,
                        joined_epoch: 1, device_id: UUID())
                ],
                invitations: [], protocol_version: 2, member_count: 4, max_members: 250)
            if expectedApplied {
                let record = try vault.transaction {
                    _ = try membership.bootstrapFromPacketInTransaction(
                        packet, authenticatedSender: owner, serverGroup: snap)
                    return try GroupTitleCrypto.loadRecordInTransaction(for: groupID, in: vault)
                }
                XCTAssertEqual(record?.epoch, envEpoch, name)
                XCTAssertEqual(
                    record?.key, Data(base64Encoded: try XCTUnwrap(packet.titleKeyB64)), name)
            } else {
                XCTAssertThrowsError(
                    try vault.transaction {
                        try membership.bootstrapFromPacketInTransaction(
                            packet, authenticatedSender: owner, serverGroup: snap)
                    }, name)
                XCTAssertEqual(try GroupTitleCrypto.loadRecord(for: groupID, in: vault)?.key, oldKey, name)
            }
        }

        // Verify applyCompactControlInTransaction stores control.epoch (2), NOT max(epoch, toRevision) (9).
        let vault = try makeVault(account: member)
        defer { try? vault.close() }
        let membership = GroupsMembership(vault: vault)
        let store = GroupsStore(vault: vault)
        let baseMembers = [
            GroupsV2Member(userID: owner.uuidString.lowercased(), role: .owner),
            GroupsV2Member(userID: member.uuidString.lowercased(), role: .member)
        ]
        let rev8Hash = GroupsV2RosterHash.compute(
            groupID: groupID.uuidString.lowercased(), revision: 8, members: baseMembers)
        let newMember = UUID()
        let rev9Members = baseMembers + [GroupsV2Member(userID: newMember.uuidString.lowercased(), role: .member)]
        let rev9Hash = GroupsV2RosterHash.compute(
            groupID: groupID.uuidString.lowercased(), revision: 9, members: rev9Members)
        let tkEpoch2 = Data(repeating: 0x55, count: 32)
        let control = CompactGroupControl(
            groupID: groupID.uuidString.lowercased(), action: .add, epoch: 2,
            fromRevision: 8, toRevision: 9, prevRosterHash: rev8Hash, nextRosterHash: rev9Hash,
            delta: CompactGroupControlDelta(
                added: [GroupsV2Member(userID: newMember.uuidString.lowercased(), role: .member)]),
            actorID: owner.uuidString.lowercased(), titleKeyB64: tkEpoch2.base64EncodedString())
        let seedSnap = GroupSnapshot(
            id: groupID, title: "Team", epoch: 2, state: "active",
            members: [
                .init(
                    user_id: owner, display_name: "O", username: "own", role: .owner,
                    joined_epoch: 1, device_id: UUID()),
                .init(
                    user_id: member, display_name: "M", username: "mem", role: .member,
                    joined_epoch: 1, device_id: UUID())
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let seedPacket = BootstrapRosterPacket(
            groupID: groupID.uuidString.lowercased(), epoch: 2, revision: 8, keyGeneration: 1,
            maxMembers: 250, rosterHash: rev8Hash, members: baseMembers)
        try vault.transaction {
            _ = try membership.bootstrapFromPacketInTransaction(
                seedPacket, authenticatedSender: owner, serverGroup: seedSnap)
            _ = try membership.applyCompactControlInTransaction(
                control, currentEpoch: 2, authenticatedSender: owner, envelopeEpoch: 2)
        }
        let savedTitle = try GroupTitleCrypto.loadRecord(for: groupID, in: vault)
        XCTAssertEqual(savedTitle?.epoch, 2)
        XCTAssertEqual(savedTitle?.key, tkEpoch2)

        // Verify unsequenced membershipChanged / identityChanged anchor between sequenced messages.
        let t0: Int64 = 1_765_000_000_000
        let seq1 = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 9, sender: owner,
            text: "seq1", createdAt: t0 + 1_000, delivery: .received, broadcastSeq: 1)
        let memChanged = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 9, sender: member,
            text: "mem-changed", createdAt: t0 + 1_500, delivery: .membershipChanged)
        let idChanged = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 9, sender: member,
            text: "id-changed", createdAt: t0 + 1_700, delivery: .identityChanged)
        let seq2 = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 2, membershipRevision: 9, sender: owner,
            text: "seq2", createdAt: t0 + 2_000, delivery: .received, broadcastSeq: 2)
        XCTAssertEqual(
            GroupMessage.sorted([seq2, idChanged, seq1, memChanged]).map(\.text),
            ["seq1", "mem-changed", "id-changed", "seq2"])

        // Verify GroupInboxSummary picks highest broadcastSeq even when createdAt is skewed earlier behind watermark.
        let inboxGroup = UUID()
        let lowSeqNewer = GroupMessage(
            id: UUID(), groupID: inboxGroup, epoch: 2, membershipRevision: 1, sender: owner,
            text: "seq9-newer-clock", createdAt: t0 + 50_000, delivery: .received, broadcastSeq: 9)
        let highSeqOlder = GroupMessage(
            id: UUID(), groupID: inboxGroup, epoch: 2, membershipRevision: 1, sender: owner,
            text: "seq10-older-clock", createdAt: t0 + 10_000, delivery: .received, broadcastSeq: 10)
        try store.saveMessage(lowSeqNewer)
        try store.saveMessage(highSeqOlder)
        try store.markRead(inboxGroup, visible: [lowSeqNewer.id, highSeqOlder.id])
        // Also test ignoredReactionEvent saved with collabObj never appears in summary/unread.
        let patch = VipiCollabReducer.makePayload(
            id: UUID().uuidString.lowercased(), kind: .checklist, op: .create,
            hlc: "1765000099000-0000-aaaaaaaa", title: "List", fields: [:], items: [:], actorState: [:])
        let ignoredWithCollab = GroupMessage(
            id: UUID(), groupID: inboxGroup, epoch: 2, membershipRevision: 1, sender: owner,
            text: "Reaction", createdAt: t0 + 99_000, delivery: .received, collabObj: patch,
            broadcastSeq: 11, ignoredReactionEvent: true)
        try store.saveMessage(ignoredWithCollab)

        let trackedSummary = try await GroupInboxSummary.load(vault, group: inboxGroup)
        XCTAssertEqual(trackedSummary.latest?.id, highSeqOlder.id)
        XCTAssertEqual(trackedSummary.unread, 0)

        // Delete cached group-latest-seq metadata so scan falls back across watermark and still picks seq10.
        try vault.transaction {
            try vault.remove("metadata", GroupsStore.latestSeqPrefix + inboxGroup.uuidString.lowercased())
        }
        let scannedSummary = try await GroupInboxSummary.load(vault, group: inboxGroup)
        XCTAssertEqual(scannedSummary.latest?.id, highSeqOlder.id)
        XCTAssertEqual(scannedSummary.unread, 0)

        // Verify absent group-latest-seq + legacy unsequenced row at/above watermark still scans behind
        // watermark to pick an older-timestamped sequenced GV2 message.
        let mixedGroup = UUID()
        let seqBehind = GroupMessage(
            id: UUID(), groupID: mixedGroup, epoch: 2, membershipRevision: 1, sender: owner,
            text: "seq1-skewed-old", createdAt: t0 + 1_000, delivery: .received, broadcastSeq: 1)
        let legacyAbove = GroupMessage(
            id: UUID(), groupID: mixedGroup, epoch: 1, membershipRevision: 1, sender: owner,
            text: "legacy-newer-clock", createdAt: t0 + 90_000, delivery: .received, broadcastSeq: nil)
        try store.saveMessage(seqBehind)
        try store.saveMessage(legacyAbove)
        try store.markRead(mixedGroup, visible: [legacyAbove.id])
        try vault.transaction {
            try vault.remove("metadata", GroupsStore.latestSeqPrefix + mixedGroup.uuidString.lowercased())
        }
        let mixedSummary = try await GroupInboxSummary.load(vault, group: mixedGroup)
        XCTAssertEqual(mixedSummary.latest?.id, seqBehind.id)

        // Verify GroupsStore rejects overwriting an existing message with a changed ignoredReactionEvent flag.
        let conflictFlagMsg = GroupMessage(
            id: ignoredWithCollab.id, groupID: inboxGroup, epoch: 2, membershipRevision: 1, sender: owner,
            text: "Reaction", createdAt: t0 + 99_000, delivery: .received, collabObj: patch,
            broadcastSeq: 11, ignoredReactionEvent: nil)
        XCTAssertThrowsError(try store.saveMessage(conflictFlagMsg)) { error in
            guard case MessageJournal.Failure.conflict = error else {
                return XCTFail("Expected MessageJournal.Failure.conflict, got \(error)")
            }
        }
    }

    // MARK: - 5. Round 2 Regression: NSE Ignored Reaction With Collab Object

    func testNotificationGroupV2IgnoredReactionWithCollabStaysSilentAndNonTimeline() throws {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let alice = UUID(), bob = UUID(), groupID = UUID()
        let aliceVault = try makeVault(account: alice)
        let bobVault = try makeVault(account: bob)
        defer {
            try? aliceVault.close()
            try? bobVault.close()
        }
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: VipiTrustRoot.defaultTrustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: VipiTrustRoot.defaultTrustRoots)
        let aliceAddr = try ProtocolAddress(name: alice.uuidString.lowercased(), deviceId: 1)
        let ctx = NullContext()

        let skdm = try aliceVault.transaction {
            try SenderKeyDistributionMessage(
                from: aliceAddr, distributionId: groupID, store: aliceCore.store, context: ctx)
        }
        let msgID = UUID()
        let collabID = UUID().uuidString.lowercased()
        let hlc = "\(nowMs)-0000-\(alice.uuidString.lowercased().prefix(8))"
        let collab = VipiCollabReducer.makePayload(
            id: collabID, kind: .checklist, op: .create, hlc: hlc,
            title: "Shared List", fields: [:], items: [:], actorState: [:])
        let collabDict = try XCTUnwrap(
            JSONSerialization.jsonObject(with: try JSONEncoder().encode(collab)) as? [String: Any])
        let badReactionDict: [String: Any] = [
            "version": 1,
            "future_ext": true,
            "reaction": [
                "message_id": UUID().uuidString.lowercased(),
                "target_sender_id": bob.uuidString.lowercased(),
                "sequence": 1,
                "emoji": "👍"
            ]
        ]
        let wireObject: [String: Any] = [
            "kind": "group-v2-message",
            "group_id": groupID.uuidString.lowercased(),
            "message_id": msgID.uuidString.lowercased(),
            "sender_id": alice.uuidString.lowercased(),
            "sender_device_id": aliceCore.device.id.uuidString.lowercased(),
            "epoch": 2,
            "membership_revision": 1,
            "created_at_ms": nowMs,
            "text": "Reaction",
            "chat_features": badReactionDict,
            "collab_obj": collabDict
        ]
        let clear = try JSONSerialization.data(withJSONObject: wireObject, options: [.sortedKeys])
        let ciphertext = try aliceVault.transaction {
            try groupEncrypt(
                clear, from: aliceAddr, distributionId: groupID, store: aliceCore.store, context: ctx
            ).serialize()
        }

        let consent = NotificationConsent(now: Date(timeIntervalSinceNow: -2))
        let snap = GroupSnapshot(
            id: groupID, title: "Squad", epoch: 2, state: "active",
            members: [
                .init(
                    user_id: alice, display_name: "Alice", username: "alice1", role: .owner,
                    joined_epoch: 1, device_id: aliceCore.device.id),
                .init(
                    user_id: bob, display_name: "Bob", username: "bob1", role: .member,
                    joined_epoch: 1, device_id: bobCore.device.id)
            ],
            invitations: [], protocol_version: 2, member_count: 2, max_members: 250)
        let approved = GroupApprovedRoster(
            group_id: groupID, revision: 1,
            members: [.init(user_id: alice, role: .owner), .init(user_id: bob, role: .member)],
            epoch: 2)
        let sentinelKey = MessageReactions.key(.group, groupID, msgID, alice)
        try bobVault.transaction {
            try processSenderKeyDistributionMessage(skdm, from: aliceAddr, store: bobCore.store, context: ctx)
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(consent))
            try bobVault.put("group-roster", groupID.uuidString.lowercased(), JSONEncoder().encode(snap))
            try bobVault.put("group-approved", groupID.uuidString.lowercased(), JSONEncoder().encode(approved))
            // Seed sentinel in reaction-unresolved to prove MessageReactions.resolve was skipped.
            try bobVault.put("reaction-unresolved", sentinelKey, Data([1]))
        }

        let bobKey = try XCTUnwrap(KeychainStore.read(account: "messages-" + bob.uuidString.lowercased()))
        let grant = NotificationGrant(account: bob, epoch: consent.epoch, key: bobKey)
        let isoFmt = ISO8601DateFormatter()
        isoFmt.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let createdISO = isoFmt.string(from: Date(timeIntervalSince1970: Double(nowMs) / 1000))
        let expiresISO = isoFmt.string(from: Date(timeIntervalSince1970: Double(nowMs + 86_400_000) / 1000))
        let env = NotificationGroupV2Envelope(
            kind: "group_v2", group_id: groupID, broadcast_id: msgID, seq: 1,
            already_delivered: false, accepted_at: Double(nowMs) / 1000, accepted_at_ms: nowMs,
            messages: [
                .init(
                    id: UUID(), message_id: msgID, seq: 1, epoch: 2, kind: "message",
                    sender_id: alice, sender_device_id: aliceCore.device.id,
                    sender_display_name: "Alice", cipher_type: NotificationGroupV2Envelope.senderKeyCipherType,
                    ciphertext: ciphertext, attachment_ids: [], created_at: createdISO,
                    created_at_ms: nowMs, expires_at: expiresISO, silent: false)
            ])

        let card = try env.preview(grant: grant, vault: bobVault, device: bobCore.device, nowMs: nowMs) { grant }
        XCTAssertNil(card, "Malformed reaction with collabObj must never produce a 'Reaction' notification card")

        let store = GroupsStore(vault: bobVault)
        let saved = try XCTUnwrap(store.message(groupID, id: msgID))
        XCTAssertEqual(saved.ignoredReactionEvent, true)
        XCTAssertTrue(saved.isNonTimelineEvent)
        XCTAssertEqual(try store.unread(groupID, account: bob), 0)

        let groupKey = groupID.uuidString.lowercased()
        try bobVault.readTransaction {
            XCTAssertTrue(try bobVault.pageIDs("group-history", prefix: groupKey + "/", before: nil, limit: 10).isEmpty)
            XCTAssertTrue(
                try bobVault.pageIDs("streak-days", prefix: "group/" + groupKey + "/", before: nil, limit: 10).isEmpty)
            XCTAssertNil(try bobVault.get("metadata", GroupsStore.latestSeqPrefix + groupKey))
            XCTAssertEqual(try bobVault.get("reaction-unresolved", sentinelKey), Data([1]))
            let collabKey = ConversationRef.group(groupID).storageKey + "/" + collabID
            XCTAssertNotNil(try bobVault.get(VipiCollabStore.objectKind, collabKey))
        }
    }
}
