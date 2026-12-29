import Foundation
import LibSignalClient
import VipiCore
import XCTest
import os

@testable import Vipi

/// Real cross-peer Floor `+1` Broadcast E2EE roundtrip test using LibSignal `MessagingCore`,
/// pinned `ServerCertificate` / `SenderCertificate`, `BroadcastE2eeCodec` (`VB1\0` + AES-256-GCM),
/// `BroadcastsApiClient`, and `BroadcastsLocalStore`. Zero crypto mocking.
final class BroadcastE2eeRoundtripTests: XCTestCase {
    private final class RelayURLProtocol: URLProtocol {
        nonisolated(unsafe) static var handler: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))?
        private static let lock = NSLock()

        static func setHandler(_ next: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))?) {
            lock.withLock { handler = next }
        }

        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

        override func startLoading() {
            let current = Self.lock.withLock { Self.handler }
            guard let current else {
                client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
                return
            }
            do {
                let (response, data) = try current(request)
                client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: data)
                client?.urlProtocolDidFinishLoading(self)
            } catch {
                client?.urlProtocol(self, didFailWithError: error)
            }
        }

        override func stopLoading() {}
    }

    private struct StoredRelayBroadcast: Sendable {
        let broadcastId: String
        let distributionHash: String
        let circleSlot: Int?
        let kind: String?
        let mediaBlobId: String?
        let ciphertextB64: String
        let sealedHeaderB64: String
        let expiresAtIso: String
        let createdAtIso: String
    }

    private static func readBody(_ request: URLRequest) -> Data {
        if let body = request.httpBody { return body }
        guard let stream = request.httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var out = Data()
        var buf = [UInt8](repeating: 0, count: 4_096)
        while stream.hasBytesAvailable {
            let n = stream.read(&buf, maxLength: buf.count)
            if n <= 0 { break }
            out.append(buf, count: n)
        }
        return out
    }

    private func makeSenderCert(
        senderUUID: UUID, identityPub: PublicKey, trustRootPriv: PrivateKey, expiresMs: UInt64
    ) throws -> Data {
        let serverPriv = PrivateKey.generate()
        let serverCert = try ServerCertificate(
            keyId: 1, publicKey: serverPriv.publicKey, trustRoot: trustRootPriv)
        let addr = try SealedSenderAddress(
            e164: nil, uuidString: senderUUID.uuidString.lowercased(), deviceId: 1)
        let cert = try SenderCertificate(
            sender: addr, publicKey: identityPub, expiration: expiresMs,
            signerCertificate: serverCert, signerKey: serverPriv)
        return cert.serialize()
    }

    override func tearDown() {
        RelayURLProtocol.setHandler(nil)
        super.tearDown()
    }

    @MainActor
    func testCrossPeerPublishSyncDecryptBlockedAndFailureHonesty() async throws {
        let alice = UUID()
        let bob = UUID()
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let expiresMs = UInt64(nowMs) + 86_400_000
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-bcast-e2ee-\(UUID().uuidString)", isDirectory: true)
        let suiteName = "co.fallsoft.vipi.tests.bcast.e2ee.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer {
            defaults.removePersistentDomain(forName: suiteName)
            try? FileManager.default.removeItem(at: root)
            for id in [alice, bob] {
                KeychainStore.delete(account: "messages-" + id.uuidString.lowercased())
            }
        }

        let trustRootPriv = PrivateKey.generate()
        let trustRoots = [trustRootPriv.publicKey]
        let aliceVault = try MessageVault(account: alice, directory: root)
        let bobVault = try MessageVault(account: bob, directory: root)
        let aliceCore = try MessagingCore(vault: aliceVault, trustRoots: trustRoots)
        let bobCore = try MessagingCore(vault: bobVault, trustRoots: trustRoots)

        // Real PQXDH/X3DH session establishment: Alice -> Bob
        let bobPub = try bobCore.keys.publication(now: nowMs)
        let bobReq = UUID()
        _ = try aliceCore.keys.establish(
            peer: bob, requestID: bobReq,
            response: ClaimedKeys(
                request_id: bobReq, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
                registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
                signed: bobPub.signed, one_time: bobPub.one_time[0]))
        let alicePub = try aliceCore.keys.publication(now: nowMs)
        let aliceCert = try makeSenderCert(
            senderUUID: alice,
            identityPub: try PublicKey(alicePub.identity_key),
            trustRootPriv: trustRootPriv,
            expiresMs: expiresMs
        )
        try aliceCore.keys.saveSenderCertificate(aliceCert, expiresMs: expiresMs)

        let relayItems = OSAllocatedUnfairLock<[StoredRelayBroadcast]>(initialState: [])
        let failPublish = OSAllocatedUnfairLock<Bool>(initialState: false)
        let createdIso = RoutedMessage.formatISO8601UTC(epochMs: nowMs)
        let expiresIso = RoutedMessage.formatISO8601UTC(epochMs: nowMs + 86_400_000)

        RelayURLProtocol.setHandler { req in
            let url = req.url!
            if req.httpMethod == "POST", url.path == "/v1/broadcasts" {
                if failPublish.withLock({ $0 }) {
                    let body = Data(#"{"error":"service_unavailable"}"#.utf8)
                    return (
                        HTTPURLResponse(url: url, statusCode: 503, httpVersion: nil, headerFields: nil)!,
                        body
                    )
                }
                let raw = String(decoding: Self.readBody(req), as: UTF8.self)
                guard case .objVal(let obj) = BroadcastJson.parse(raw),
                    let bid = obj["broadcast_id"]?.strictString(),
                    let ctB64 = obj["ciphertext"]?.strictString(),
                    case .arrVal(let recs) = obj["recipients"],
                    let firstRec = recs.first,
                    case .objVal(let recObj) = firstRec,
                    let shB64 = recObj["sealed_header"]?.strictString()
                else {
                    return (
                        HTTPURLResponse(url: url, statusCode: 400, httpVersion: nil, headerFields: nil)!,
                        Data(#"{"error":"bad_request"}"#.utf8)
                    )
                }
                XCTAssertNil(obj["sender_id"], "wire POST must never leak sender_id")
                let distHash = BroadcastsPolicy.distributionHash(
                    distributionId: obj["distribution_id"]?.strictString(),
                    circleSlot: obj["circle_slot"]?.strictInt()
                )
                relayItems.withLock {
                    $0.append(
                        StoredRelayBroadcast(
                            broadcastId: bid,
                            distributionHash: distHash,
                            circleSlot: obj["circle_slot"]?.strictInt(),
                            kind: obj["kind"]?.strictString(),
                            mediaBlobId: obj["media_blob_id"]?.strictString(),
                            ciphertextB64: ctB64,
                            sealedHeaderB64: shB64,
                            expiresAtIso: expiresIso,
                            createdAtIso: createdIso
                        )
                    )
                }
                let resp = Data(
                    """
                    {"broadcast_id":"\(bid)","delivered_count":1,"expires_at":"\(expiresIso)","silent":true}
                    """.utf8
                )
                return (
                    HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil)!,
                    resp
                )
            } else if req.httpMethod == "GET", url.path == "/v1/broadcasts" {
                let itemsJson = relayItems.withLock { items in
                    items.map { item in
                        let slotVal = item.circleSlot.map(String.init) ?? "null"
                        let kindVal = item.kind.map { "\"\($0)\"" } ?? "null"
                        let mediaVal = item.mediaBlobId.map { "\"\($0)\"" } ?? "null"
                        return """
                            {"broadcast_id":"\(item.broadcastId)","distribution_hash":"\(item.distributionHash)","circle_slot":\(slotVal),"kind":\(kindVal),"ciphertext":"\(item.ciphertextB64)","sealed_header":"\(item.sealedHeaderB64)","media_blob_id":\(mediaVal),"silent":true,"created_at":"\(item.createdAtIso)","expires_at":"\(item.expiresAtIso)"}
                            """
                    }.joined(separator: ",")
                }
                let resp = Data("{\"broadcasts\":[\(itemsJson)],\"has_more\":false,\"next_cursor\":null}".utf8)
                return (
                    HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil)!,
                    resp
                )
            } else if req.httpMethod == "POST", url.path == "/v1/broadcasts/ack" {
                let raw = String(decoding: Self.readBody(req), as: UTF8.self)
                let ids: [String]
                if case .objVal(let obj) = BroadcastJson.parse(raw),
                    case .arrVal(let arr) = obj["broadcast_ids"]
                {
                    ids = arr.compactMap { $0.strictString() }
                } else {
                    ids = []
                }
                let idsJson = ids.map { "\"\($0)\"" }.joined(separator: ",")
                let resp = Data("{\"acknowledged_count\":\(ids.count),\"acknowledged_ids\":[\(idsJson)]}".utf8)
                return (
                    HTTPURLResponse(url: url, statusCode: 200, httpVersion: nil, headerFields: nil)!,
                    resp
                )
            }
            return (
                HTTPURLResponse(url: url, statusCode: 404, httpVersion: nil, headerFields: nil)!,
                Data(#"{"error":"not_found"}"#.utf8)
            )
        }

        let endpoint = URL(string: "http://127.0.0.1:18080")!
        let apiClient = try BroadcastsApiClient(
            tokenProvider: ClosureBroadcastsTokenProvider { _ in "test-token" },
            endpoint: endpoint,
            protocolClasses: [RelayURLProtocol.self],
            allowCleartextLoopbackForTests: true
        )
        let aliceHeaders = BroadcastsDeviceHeaders(
            deviceId: aliceCore.device.id, deviceSecret: aliceCore.device.secret)
        let bobHeaders = BroadcastsDeviceHeaders(
            deviceId: bobCore.device.id, deviceSecret: bobCore.device.secret)

        let aliceStore = BroadcastsLocalStore(
            baseDirectory: root.appendingPathComponent("alice-store"),
            defaults: defaults,
            selfUserId: alice.uuidString.lowercased(),
            selfDisplayName: "Alice",
            clockMs: { nowMs }
        )
        let bobStore = BroadcastsLocalStore(
            baseDirectory: root.appendingPathComponent("bob-store"),
            defaults: defaults,
            selfUserId: bob.uuidString.lowercased(),
            selfDisplayName: "Bob",
            clockMs: { nowMs }
        )

        // 1. Real publish succeeds -> Alice ingests local copy -> verify PQ-XDH sealed_header fits <= 4096 B.
        failPublish.withLock { $0 = false }
        var measuredSealedHeaderBytes = 0
        let receipt = try await aliceStore.publishEncryptedBroadcast(
            content: .statusNote(StatusNotePayload(text: "Quiet coffee over Brooklyn", moodEmoji: "☕")),
            apiClient: apiClient,
            device: aliceHeaders,
            nowMs: nowMs
        ) { bid, keyB64, senderName in
            let headerData = BroadcastSealedHeader(
                broadcastId: bid, keyB64: keyB64, senderName: senderName
            ).encodeJson()
            let sealed = try XCTUnwrap(
                aliceCore.encryptOpaqueSealed(headerData, for: bob, now: nowMs))
            measuredSealedHeaderBytes = sealed.count
            XCTAssertGreaterThanOrEqual(sealed.count, BroadcastsPolicy.minSealedHeaderBytes)
            XCTAssertLessThanOrEqual(
                sealed.count, BroadcastsPolicy.maxSealedHeaderBytes,
                "real PQ-XDH sealed_header (\(sealed.count) B) must fit <= \(BroadcastsPolicy.maxSealedHeaderBytes) B")
            return [
                BroadcastRecipientWireTarget(
                    recipientId: bob.uuidString.lowercased(),
                    recipientDeviceId: bobCore.device.id.uuidString.lowercased(),
                    sealedHeader: sealed
                )
            ]
        }
        print("REAL_IOS_PQXDH_SEALED_HEADER_BYTES=\(measuredSealedHeaderBytes)")
        let sentBid = try XCTUnwrap(receipt?.broadcastId)
        XCTAssertEqual(aliceStore.localState.activePayloads.count, 1)
        XCTAssertNil(aliceStore.lastSyncError)

        // 2. Blocked check rejects Alice's sealed header BEFORE touching Bob's ratchet state!
        let bobCoreBox = VaultWorkBox(bobCore)
        let blockedIngested = try await bobStore.syncFromServerAsync(
            apiClient: apiClient,
            device: bobHeaders,
            decryptor: { item, recNow in
                guard let sh = item.sealedHeader else { return nil }
                guard
                    let pair = try? bobCoreBox.value.decryptOpaqueSealed(
                        sh, now: recNow, isBlocked: { $0 == alice })
                else { return nil }
                guard let header = BroadcastSealedHeader.decodeJson(pair.plaintext),
                    let key = header.keyData,
                    let plainData = BroadcastE2eeCodec.decrypt(
                        ciphertext: item.ciphertext, broadcastId: item.broadcastId, key: key),
                    let plainJson = String(data: plainData, encoding: .utf8),
                    case .ok(let env) = BroadcastsInnerCodec.decodeInnerEnvelopeJson(plainJson)
                else { return nil }
                return DecryptedBroadcastRecord(
                    authenticatedSenderId: pair.sender.uuidString.lowercased(),
                    senderDisplayName: header.senderName ?? "Peer",
                    envelope: env,
                    receivedAtMs: recNow,
                    isSeen: false
                )
            },
            ackConsumed: false,
            nowMs: nowMs
        )
        XCTAssertEqual(blockedIngested, 0)
        XCTAssertTrue(bobStore.localState.activePayloads.isEmpty)

        // 3. Unblocked Bob now decrypts the exact same PreKeySignalMessage (ratchet untouched by step 2!).
        let ingested = try await bobStore.syncFromServerAsync(
            apiClient: apiClient,
            device: bobHeaders,
            decryptor: { item, recNow in
                guard let sh = item.sealedHeader else { return nil }
                guard let pair = try? bobCoreBox.value.decryptOpaqueSealed(sh, now: recNow) else {
                    return nil
                }
                guard let header = BroadcastSealedHeader.decodeJson(pair.plaintext),
                    header.broadcastId == item.broadcastId.lowercased(),
                    let key = header.keyData,
                    let plainData = BroadcastE2eeCodec.decrypt(
                        ciphertext: item.ciphertext, broadcastId: item.broadcastId, key: key),
                    let plainJson = String(data: plainData, encoding: .utf8),
                    case .ok(let env) = BroadcastsInnerCodec.decodeInnerEnvelopeJson(plainJson)
                else { return nil }
                return DecryptedBroadcastRecord(
                    authenticatedSenderId: pair.sender.uuidString.lowercased(),
                    senderDisplayName: header.senderName ?? "Peer",
                    envelope: env,
                    receivedAtMs: recNow,
                    isSeen: false
                )
            },
            ackConsumed: true,
            nowMs: nowMs
        )
        XCTAssertEqual(ingested, 1)
        let received = try XCTUnwrap(bobStore.localState.activePayloads[sentBid])
        XCTAssertEqual(received.authenticatedSenderId, alice.uuidString.lowercased())
        XCTAssertEqual(received.senderDisplayName, "Alice")
        if case .statusNote(let note) = received.envelope.content {
            XCTAssertEqual(note.text, "Quiet coffee over Brooklyn")
            XCTAssertEqual(note.moodEmoji, "☕")
        } else {
            XCTFail("Expected status_note content")
        }

        // 4. Publish failure (503) MUST NOT fake-ingest locally and MUST surface lastSyncError.
        failPublish.withLock { $0 = true }
        do {
            _ = try await aliceStore.publishEncryptedBroadcast(
                content: .statusNote(StatusNotePayload(text: "Should fail", moodEmoji: "☕")),
                apiClient: apiClient,
                device: aliceHeaders,
                nowMs: nowMs
            ) { bid, keyB64, senderName in
                let headerData = BroadcastSealedHeader(
                    broadcastId: bid, keyB64: keyB64, senderName: senderName
                ).encodeJson()
                let sealed = try XCTUnwrap(
                    aliceCore.encryptOpaqueSealed(headerData, for: bob, now: nowMs))
                return [
                    BroadcastRecipientWireTarget(
                        recipientId: bob.uuidString.lowercased(),
                        recipientDeviceId: bobCore.device.id.uuidString.lowercased(),
                        sealedHeader: sealed
                    )
                ]
            }
            XCTFail("Expected 503 publish error")
        } catch let error as BroadcastsApiError {
            XCTAssertEqual(error.status, 503)
        }
        XCTAssertEqual(aliceStore.localState.activePayloads.count, 1, "failed publish must not create fake local card")
        XCTAssertEqual(aliceStore.lastSyncError, "service_unavailable")

        // 5. Voice postcard publish forwards media_blob_id so server inserts recipient MediaGrant rows.
        // Use a fresh client so step 4's deliberate HTTP 503 cooldown does not throttle immediate post-recovery publish checks.
        failPublish.withLock { $0 = false }
        let recoveryApiClient = try BroadcastsApiClient(
            tokenProvider: ClosureBroadcastsTokenProvider { _ in "test-token" },
            endpoint: endpoint,
            protocolClasses: [RelayURLProtocol.self],
            allowCleartextLoopbackForTests: true
        )
        let postcardBlobId = UUID().uuidString.lowercased()
        let postcardSha = String(repeating: "a", count: 64)
        let postcardReceipt = try await aliceStore.publishEncryptedBroadcast(
            content: .voicePostcard(
                VoicePostcardPayload(
                    mediaBlobId: postcardBlobId,
                    mediaSha256: postcardSha,
                    mimeType: "audio/mp4",
                    durationMs: 4_000,
                    waveformSamples: [24, 48, 36],
                    transcriptHint: nil
                )
            ),
            apiClient: recoveryApiClient,
            device: aliceHeaders,
            mediaBlobId: postcardBlobId,
            nowMs: nowMs + 10
        ) { bid, keyB64, senderName in
            let headerData = BroadcastSealedHeader(
                broadcastId: bid, keyB64: keyB64, senderName: senderName
            ).encodeJson()
            let sealed = try XCTUnwrap(
                aliceCore.encryptOpaqueSealed(headerData, for: bob, now: nowMs + 10))
            return [
                BroadcastRecipientWireTarget(
                    recipientId: bob.uuidString.lowercased(),
                    recipientDeviceId: bobCore.device.id.uuidString.lowercased(),
                    sealedHeader: sealed
                )
            ]
        }
        let sentPostcardBid = try XCTUnwrap(postcardReceipt?.broadcastId)
        let storedPostcard = relayItems.withLock { items in
            items.first { $0.broadcastId == sentPostcardBid }
        }
        XCTAssertEqual(storedPostcard?.mediaBlobId, postcardBlobId)
        XCTAssertEqual(
            BroadcastVoicePostcardPlayer.downloadErrorMessage(
                for: BroadcastsApiError(status: 404, code: "not_found")
            ),
            String(localized: "This voice postcard is no longer available.")
        )
        XCTAssertEqual(
            Floor1BroadcastsView.userFacingErrorMessage(
                for: String(localized: "This voice postcard is no longer available.")
            ),
            String(localized: "This voice postcard is no longer available.")
        )
        XCTAssertEqual(
            Floor1BroadcastsView.userFacingErrorMessage(for: "service_unavailable"),
            String(localized: "Couldn’t reach your circle right now. Please try again.")
        )

        // 6. Circle moment (photo / <= 15s Video Circle) MUST also forward media_blob_id for recipient MediaGrant rows.
        let momentBlobId = UUID().uuidString.lowercased()
        let momentContent = BroadcastInnerContent.circleMoment(
            CircleMomentPayload(
                mediaBlobId: momentBlobId.uppercased(),
                mediaSha256: String(repeating: "b", count: 64),
                mimeType: "image/jpeg",
                widthPx: 480,
                heightPx: 480,
                caption: "Golden hour walk",
                thumbnailRef: nil
            )
        )
        let extractedMomentBlobId = CircleBroadcastPublisher.mediaBlobId(for: momentContent)
        XCTAssertEqual(extractedMomentBlobId, momentBlobId)
        XCTAssertNil(
            CircleBroadcastPublisher.mediaBlobId(
                for: .statusNote(StatusNotePayload(text: "Text only", moodEmoji: "☕"))
            )
        )
        let momentReceipt = try await aliceStore.publishEncryptedBroadcast(
            content: momentContent,
            apiClient: recoveryApiClient,
            device: aliceHeaders,
            mediaBlobId: extractedMomentBlobId,
            nowMs: nowMs + 20
        ) { bid, keyB64, senderName in
            let headerData = BroadcastSealedHeader(
                broadcastId: bid, keyB64: keyB64, senderName: senderName
            ).encodeJson()
            let sealed = try XCTUnwrap(
                aliceCore.encryptOpaqueSealed(headerData, for: bob, now: nowMs + 20))
            return [
                BroadcastRecipientWireTarget(
                    recipientId: bob.uuidString.lowercased(),
                    recipientDeviceId: bobCore.device.id.uuidString.lowercased(),
                    sealedHeader: sealed
                )
            ]
        }
        let sentMomentBid = try XCTUnwrap(momentReceipt?.broadcastId)
        let storedMoment = relayItems.withLock { items in
            items.first { $0.broadcastId == sentMomentBid }
        }
        XCTAssertEqual(storedMoment?.mediaBlobId, momentBlobId)
    }
}
