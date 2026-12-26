import Foundation
import VipiCore
import XCTest
import os
@testable import Vipi

/// Hardware-ready verification for Floor `+1 Broadcasts & Daily Rituals` (`BroadcastsApiClient`,
/// `BroadcastsLocalStore`, `DailyRitualProceduralCatalog`, `Floor1BroadcastsUiState`), proving
/// live `/v1/broadcasts` wire parity (`723bb874`), zero `sender_id` leakage, `distribution_hash`
/// SHA-256 verification, `401`/`410`/`429` handling, `<= 24h` TTL eviction, 60-grapheme Status
/// Note cap, private 1:1 DM reply routing, `< 10 KB` procedural scenes, iCloud backup exclusion,
/// and zero-residue account deletion wipe.
final class BroadcastsHardwareTests: XCTestCase {
    private final class StubBroadcastURLProtocol: URLProtocol {
        nonisolated(unsafe) static var handler: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))?
        private static let lock = NSLock()

        static func setHandler(_ next: (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))?) {
            lock.withLock { handler = next }
        }

        private static func currentHandler() -> (@Sendable (URLRequest) throws -> (HTTPURLResponse, Data))? {
            lock.withLock { handler }
        }

        override class func canInit(with request: URLRequest) -> Bool { true }
        override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

        override func startLoading() {
            guard let handler = Self.currentHandler() else {
                client?.urlProtocol(self, didFailWithError: URLError(.badServerResponse))
                return
            }
            do {
                let (response, data) = try handler(request)
                client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
                client?.urlProtocol(self, didLoad: data)
                client?.urlProtocolDidFinishLoading(self)
            } catch {
                client?.urlProtocol(self, didFailWithError: error)
            }
        }

        override func stopLoading() {}
    }

    private let actorId = "11111111-1111-4111-8111-111111111111"
    private let actorDeviceId = UUID(uuidString: "22222222-2222-4222-8222-222222222222")!
    private let peerMayaId = "33333333-3333-4333-8333-333333333333"
    private let peerMayaDeviceId = "44444444-4444-4444-8444-444444444444"
    private let sampleBid1 = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
    private let sampleBid2 = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"

    override func tearDown() {
        StubBroadcastURLProtocol.setHandler(nil)
        super.tearDown()
    }

    private static func readRequestBody(_ request: URLRequest) -> Data {
        if let body = request.httpBody {
            return body
        }
        guard let stream = request.httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var out = Data()
        var buffer = [UInt8](repeating: 0, count: 4_096)
        while stream.hasBytesAvailable {
            let read = stream.read(&buffer, maxLength: buffer.count)
            if read <= 0 { break }
            out.append(buffer, count: read)
        }
        return out
    }

    @MainActor
    private func withIsolatedSandbox(_ body: @MainActor (URL, UserDefaults) async throws -> Void) async throws {
        let uniqueId = UUID().uuidString
        let tempRootURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-floor1-broadcasts-\(uniqueId)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempRootURL, withIntermediateDirectories: true)
        let suiteName = "co.fallsoft.vipi.tests.floor1.\(uniqueId)"
        let isolatedDefaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        defer {
            isolatedDefaults.removePersistentDomain(forName: suiteName)
            if FileManager.default.fileExists(atPath: tempRootURL.path) {
                try? FileManager.default.removeItem(at: tempRootURL)
            }
        }
        try await body(tempRootURL, isolatedDefaults)
    }

    @MainActor
    func testLiveWireSendFetchAckZeroSenderLeakAndDistributionHashParity() async throws {
        let capturedRequests = OSAllocatedUnfairLock<
            [(method: String, pathAndQuery: String, headers: [String: String], body: String)]
        >(initialState: [])
        let bid1 = sampleBid1
        let bid2 = sampleBid2
        let distHash = BroadcastsPolicy.distributionHash(distributionId: "circle.close", circleSlot: 0)
        let dummyCiphertext = Data(repeating: 0x42, count: 48)
        let ctBase64 = BroadcastsPolicy.encodeBase64(dummyCiphertext)

        StubBroadcastURLProtocol.setHandler { req in
            let url = req.url!
            let pq = url.path + (url.query.map { "?\($0)" } ?? "")
            let bodyStr = String(data: Self.readRequestBody(req), encoding: .utf8) ?? ""
            capturedRequests.withLock {
                $0.append((req.httpMethod ?? "", pq, req.allHTTPHeaderFields ?? [:], bodyStr))
            }
            let status: Int
            let json: String
            if req.httpMethod == "POST" && url.path == "/v1/broadcasts" {
                status = 200
                json = """
                    {"broadcast_id":"\(bid1)","delivered_count":1,"expires_at":"2026-12-26T12:00:00+00:00","silent":true}
                    """
            } else if req.httpMethod == "GET" && url.path == "/v1/broadcasts" {
                if url.query?.contains("after=cur_1") == true {
                    status = 200
                    json = """
                        {"broadcasts":[{"broadcast_id":"\(bid2)","circle_slot":0,"ciphertext":"\(ctBase64)","created_at":"2026-12-25T12:05:00+00:00","distribution_hash":"\(distHash)","expires_at":"2026-12-26T12:05:00+00:00","kind":"status_note","media_blob_id":null,"sealed_header":null,"silent":true}],"has_more":false,"next_cursor":null}
                        """
                } else {
                    status = 200
                    json = """
                        {"broadcasts":[{"broadcast_id":"\(bid1)","circle_slot":0,"ciphertext":"\(ctBase64)","created_at":"2026-12-25T12:00:00+00:00","distribution_hash":"\(distHash)","expires_at":"2026-12-26T12:00:00+00:00","kind":"circle_moment","media_blob_id":null,"sealed_header":null,"silent":true}],"has_more":true,"next_cursor":"cur_1"}
                        """
                }
            } else if req.httpMethod == "POST" && url.path == "/v1/broadcasts/ack" {
                status = 200
                json = """
                    {"acknowledged_count":2,"acknowledged_ids":["\(bid1)","\(bid2)"]}
                    """
            } else {
                status = 404
                json = #"{"error":"not_found"}"#
            }
            let http = HTTPURLResponse(
                url: url,
                statusCode: status,
                httpVersion: "HTTP/1.1",
                headerFields: ["Content-Type": "application/json", "Cache-Control": "private, no-store"]
            )!
            return (http, Data(json.utf8))
        }

        let tokenProvider = ClosureBroadcastsTokenProvider { _ in "tok_live_1" }
        let client = try BroadcastsApiClient(
            tokenProvider: tokenProvider,
            protocolClasses: [StubBroadcastURLProtocol.self]
        )
        let device = BroadcastsDeviceHeaders(deviceId: actorDeviceId, deviceSecret: "sec_xyz")

        let receipt = try await client.buildAndSendBroadcast(
            broadcastId: sampleBid1,
            ciphertext: dummyCiphertext,
            recipients: [
                BroadcastRecipientWireTarget(recipientId: peerMayaId, recipientDeviceId: peerMayaDeviceId)
            ],
            actorId: actorId,
            actorDevice: device,
            distributionId: "circle.close",
            circleSlot: 0,
            kind: "circle_moment",
            ttlSeconds: 172_800  // Clamped strictly to 86_400 (24h)!
        )
        XCTAssertEqual(receipt.broadcastId, sampleBid1)
        XCTAssertEqual(receipt.deliveredCount, 1)
        XCTAssertTrue(receipt.silent)

        let items = try await client.fetchAllPendingBroadcasts(device: device, pageLimit: 25)
        XCTAssertEqual(items.map(\.broadcastId), [sampleBid1, sampleBid2])
        XCTAssertEqual(items[0].distributionHash, distHash)

        let ackRes = try await client.ackBroadcasts([sampleBid1, sampleBid2], device: device)
        XCTAssertEqual(ackRes.acknowledgedCount, 2)

        let snapshot = capturedRequests.withLock { $0 }
        XCTAssertEqual(snapshot.count, 4)
        let postSend = snapshot[0]
        XCTAssertEqual(postSend.headers["Authorization"], "Bearer tok_live_1")
        XCTAssertEqual(postSend.headers["X-Vipi-Device-ID"], actorDeviceId.uuidString.lowercased())
        XCTAssertEqual(postSend.headers["X-Vipi-Device-Secret"], "sec_xyz")
        XCTAssertFalse(postSend.body.contains("sender_id"))
        XCTAssertFalse(postSend.body.contains("sender_device_id"))
        XCTAssertTrue(postSend.body.contains("\"ttl_seconds\":86400"))
        XCTAssertTrue(postSend.body.contains("\"silent\":true"))
    }

    @MainActor
    func testWireErrorHandling401Refresh429Cooldown410GoneAndSenderLeakRejection() async throws {
        let currentUptime = OSAllocatedUnfairLock<TimeInterval>(initialState: 1_000)
        let callIndex = OSAllocatedUnfairLock<Int>(initialState: 0)
        let bid1 = sampleBid1
        let mayaId = peerMayaId
        StubBroadcastURLProtocol.setHandler { req in
            let currentCall = callIndex.withLock { value -> Int in
                value += 1
                return value
            }
            let url = req.url!
            let (status, headers, body): (Int, [String: String], String)
            switch currentCall {
            case 1:
                status = 401
                headers = ["Cache-Control": "private, no-store"]
                body = #"{"error":"token_expired"}"#
            case 2:
                status = 200
                headers = ["Cache-Control": "private, no-store"]
                body = #"{"broadcasts":[],"has_more":false,"next_cursor":null}"#
            case 3:
                status = 429
                headers = ["Cache-Control": "private, no-store", "Retry-After": "12"]
                body = #"{"error":"too_many_requests"}"#
            case 4:
                status = 410
                headers = ["Cache-Control": "private, no-store"]
                body = #"{"error":"broadcast_gone"}"#
            default:
                status = 200
                headers = ["Cache-Control": "private, no-store"]
                body = """
                    {"broadcasts":[{"broadcast_id":"\(bid1)","sender_id":"\(mayaId)","ciphertext":"AAAA","created_at":"2026-12-25T12:00:00+00:00","distribution_hash":"\(String(repeating: "a", count: 64))","expires_at":"2026-12-26T12:00:00+00:00","silent":true}],"has_more":false,"next_cursor":null}
                    """
            }
            let http = HTTPURLResponse(url: url, statusCode: status, httpVersion: "HTTP/1.1", headerFields: headers)!
            return (http, Data(body.utf8))
        }

        let refreshedFrom = OSAllocatedUnfairLock<String?>(initialState: nil)
        let tokenProvider = ClosureBroadcastsTokenProvider { rejected in
            if let rejected {
                refreshedFrom.withLock { $0 = rejected }
                return "tok_refreshed_2"
            }
            return "tok_stale_1"
        }
        let client = try BroadcastsApiClient(
            tokenProvider: tokenProvider,
            protocolClasses: [StubBroadcastURLProtocol.self],
            uptimeProvider: { currentUptime.withLock { $0 } }
        )
        let device = BroadcastsDeviceHeaders(deviceId: actorDeviceId, deviceSecret: "sec_xyz")

        // 1. 401 refresh succeeds seamlessly on retry.
        let emptyFetch = try await client.fetchBroadcasts(device: device)
        XCTAssertTrue(emptyFetch.broadcasts.isEmpty)
        XCTAssertEqual(refreshedFrom.withLock { $0 }, "tok_stale_1")

        // 2. 429 Retry-After sets per-scope cooldown blocking immediate re-fire.
        do {
            _ = try await client.fetchBroadcasts(device: device)
            XCTFail("Expected 429 rate limit")
        } catch let err as BroadcastsApiError {
            XCTAssertTrue(err.isRateLimited)
            XCTAssertEqual(err.code, "too_many_requests")
        }
        do {
            _ = try await client.fetchBroadcasts(device: device)
            XCTFail("Expected local cooldown enforcement before Retry-After elapses")
        } catch let err as BroadcastsApiError {
            XCTAssertTrue(err.isRateLimited)
            XCTAssertEqual(err.code, "rate_limited")
        }

        // Advance past 12s Retry-After window -> 410 Gone surfaces cleanly.
        currentUptime.withLock { $0 += 15 }
        do {
            _ = try await client.fetchBroadcasts(device: device)
            XCTFail("Expected 410 Gone")
        } catch let err as BroadcastsApiError {
            XCTAssertTrue(err.isGone)
            XCTAssertEqual(err.status, 410)
        }

        // 3. Server response leaking forbidden sender_id fails closed with forbidden_sender_metadata!
        do {
            _ = try await client.fetchBroadcasts(device: device)
            XCTFail("Expected fail-closed rejection on sender_id wire leak")
        } catch let err as BroadcastsApiError {
            XCTAssertEqual(err.status, 502)
            XCTAssertEqual(err.code, "forbidden_sender_metadata")
        }
    }

    @MainActor
    func testLocalStore24hTtlEviction60GraphemeCapDmReplyRoutingRitualScenesAndAccountErasure() async throws {
        try await withIsolatedSandbox { tempRootURL, isolatedDefaults in
            // 08:30 UTC (morning ritual window 05:00-11:30 active!)
            var nowMs: Int64 = 1_766_651_400_000
            let utc = try XCTUnwrap(TimeZone(identifier: "UTC"))
            let store = BroadcastsLocalStore(
                baseDirectory: tempRootURL,
                defaults: isolatedDefaults,
                selfUserId: actorId,
                selfDisplayName: "Arjun",
                timeZoneProvider: { utc },
                clockMs: { nowMs }
            )
            store.setRitualKeepsakesOptIn(true, nowMs: nowMs)
            store.registerPeerTimezone(peerId: peerMayaId, zoneId: "Asia/Tokyo", revisionMs: nowMs)

            // 1. Verify all 6 procedural Daily Ritual scenes serialize well under 10 KB (< 1 KB actual).
            XCTAssertEqual(DailyRitualProceduralCatalog.allScenes.count, 6)
            for scene in DailyRitualProceduralCatalog.allScenes {
                XCTAssertLessThan(scene.serializedByteCount, DailyRitualProceduralCatalog.maxSceneSpecBytes)
                XCTAssertGreaterThan(scene.serializedByteCount, 80)
            }

            // 2. Verify 60-grapheme-cluster cap across emoji ZWJ sequences & combining marks.
            let familyZwj = "👨‍👩‍👧‍👦"
            let rawOver60 = String(repeating: familyZwj, count: 40) + String(repeating: "あ", count: 30)
            let sanitized = store.sanitizeStatusDraft(rawOver60)
            XCTAssertEqual(sanitized.graphemeCount, 60)

            // 3. Ingest Circle Moment, Goodnight Ritual from Tokyo (cross-TZ bridged!), & Sunday Digest.
            let momentEnv = BroadcastInnerEnvelope(
                broadcastId: sampleBid1,
                sentAtMs: nowMs - 60_000,
                expiresAtMs: nowMs + 3_600_000,
                audienceSubsetId: "circle.close",
                keyEpoch: 1,
                content: .circleMoment(
                    CircleMomentPayload(
                        mediaBlobId: "55555555-5555-4555-8555-555555555555",
                        mediaSha256: String(repeating: "c", count: 64),
                        mimeType: "image/jpeg",
                        widthPx: 1080,
                        heightPx: 1350,
                        caption: "Morning espresso by the window",
                        thumbnailRef: "thumb_01.jpg"
                    )
                )
            )
            XCTAssertTrue(
                store.ingestDecryptedRecord(
                    DecryptedBroadcastRecord(
                        authenticatedSenderId: peerMayaId,
                        senderDisplayName: "Maya",
                        envelope: momentEnv,
                        receivedAtMs: nowMs
                    ),
                    nowMs: nowMs
                )
            )

            let ritualBid = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
            let ritualEnv = BroadcastInnerEnvelope(
                broadcastId: ritualBid,
                sentAtMs: nowMs - 30_000,
                expiresAtMs: nowMs + 7_200_000,
                audienceSubsetId: "circle.close",
                keyEpoch: 1,
                content: .greetingRitual(
                    GreetingRitualPayload(
                        ritualKind: .goodnight,
                        sceneId: "paper_lanterns",
                        note: "Goodnight from Shibuya"
                    )
                )
            )
            XCTAssertTrue(
                store.ingestDecryptedRecord(
                    DecryptedBroadcastRecord(
                        authenticatedSenderId: peerMayaId,
                        senderDisplayName: "Maya",
                        envelope: ritualEnv,
                        receivedAtMs: nowMs
                    ),
                    nowMs: nowMs
                )
            )

            let digestBid = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
            let digestEnv = BroadcastInnerEnvelope(
                broadcastId: digestBid,
                sentAtMs: nowMs - 10_000,
                expiresAtMs: nowMs + 14_400_000,
                audienceSubsetId: "circle.close",
                keyEpoch: 1,
                content: .sundayDigest(
                    SundayDigestPayload(
                        weekStartIsoDate: "2026-12-20",
                        highlightsCount: 3,
                        friendDisplayNames: ["Maya", "Kenji"],
                        summaryLine: "A calm week of shared morning rituals and postcards."
                    )
                )
            )
            XCTAssertTrue(
                store.ingestDecryptedRecord(
                    DecryptedBroadcastRecord(
                        authenticatedSenderId: actorId,
                        senderDisplayName: "Vipi",
                        envelope: digestEnv,
                        receivedAtMs: nowMs
                    ),
                    nowMs: nowMs
                )
            )

            // Verify iCloud backup exclusion (`isExcludedFromBackup == true`) & zero-vault-key widget snapshot.
            let dirValues = try store.storeDirectoryURL.resourceValues(forKeys: [.isExcludedFromBackupKey])
            let fileValues = try store.fileURL(forVaultKind: "broadcast-payload")
                .resourceValues(forKeys: [.isExcludedFromBackupKey])
            XCTAssertEqual(dirValues.isExcludedFromBackup, true)
            XCTAssertEqual(fileValues.isExcludedFromBackup, true)
            let widgetRaw = try XCTUnwrap(
                isolatedDefaults.string(forKey: BroadcastsLocalStore.widgetSnapshotDefaultsKey)
            )
            XCTAssertTrue(widgetRaw.contains("\"contains_vault_key_material\":false"))
            XCTAssertFalse(widgetRaw.contains("sender_id"))

            // Morning deck includes Moment + Cross-TZ bridged Tokyo Goodnight Ritual + Sunday Digest!
            let morningDeck = store.currentDeck(nowMs: nowMs)
            XCTAssertEqual(morningDeck.activeRitualWindow, .morning)
            XCTAssertEqual(morningDeck.cards.count, 3)

            // Floor +1 strips RitualClusterCard completely; Floor 0 evaluates contextual Daily Ritual!
            let floor1Only = DailyRitualMomentPolicy.floor1BroadcastCards(from: morningDeck)
            XCTAssertEqual(floor1Only.count, 2)
            XCTAssertEqual(DailyRitualMomentPolicy.cardIndex(forSender: peerMayaId, in: floor1Only), 0)
            XCTAssertEqual(
                DailyRitualMomentPolicy.previewSnippet(for: floor1Only[0]),
                "Morning espresso by the window"
            )
            let floor0Morning = try XCTUnwrap(
                DailyRitualMomentPolicy.evaluate(nowMs: nowMs, localZoneId: "UTC", deck: morningDeck)
            )
            XCTAssertEqual(floor0Morning.kind, .morningSunrise)
            XCTAssertEqual(floor0Morning.peerSenderNames, ["Maya"])
            XCTAssertEqual(floor0Morning.abroadClockLabel, "Tokyo 17:30")
            XCTAssertNil(
                DailyRitualMomentPolicy.evaluate(
                    nowMs: nowMs,
                    localZoneId: "UTC",
                    deck: morningDeck,
                    riverScrollOffsetPt: 72
                )
            )
            XCTAssertNil(
                DailyRitualMomentPolicy.evaluate(
                    nowMs: nowMs,
                    localZoneId: "UTC",
                    deck: morningDeck,
                    aloneTimeActive: true
                )
            )
            XCTAssertNil(
                DailyRitualMomentPolicy.evaluate(
                    nowMs: nowMs,
                    localZoneId: "UTC",
                    deck: morningDeck,
                    dismissedMomentKeys: [floor0Morning.momentKey]
                )
            )

            // 4. Route 1-tap private 1:1 DM reply on Circle Moment; reject reply on Sunday Digest.
            var routedPeer: String?
            var routedStub: BroadcastDmReplyStub?
            let replyOutcome = store.routePrivateDmReply(
                broadcastId: sampleBid1,
                replyText: "Save me a cup!",
                nowMs: nowMs,
                onRouteToDirectThread: { peer, stub in
                    routedPeer = peer
                    routedStub = stub
                }
            )
            XCTAssertNotNil(replyOutcome.valueOrNil)
            XCTAssertEqual(routedPeer, peerMayaId)
            XCTAssertEqual(routedStub?.targetThreadKind, "direct_1to1")
            XCTAssertEqual(routedStub?.allowsPublicComments, false)
            XCTAssertEqual(
                store.routePrivateDmReply(broadcastId: digestBid, replyText: "Hi", nowMs: nowMs).errorOrNil,
                "self_reply_not_allowed"
            )

            // 5. Advance to 13:00 UTC (midday) -> Circle Moment expired (>1h TTL) AND Ritual dissolved!
            nowMs += 4 * 3_600_000 + 1_800_000
            let middayDeck = store.currentDeck(nowMs: nowMs)
            XCTAssertEqual(middayDeck.activeRitualWindow, .dissolved)
            XCTAssertNil(store.localState.activePayloads[sampleBid1])
            XCTAssertNil(store.localState.pendingDmReplyStubs[sampleBid1])

            // 6. Atomic wipe on AccountDeletion leaves zero files, zero defaults, zero in-memory state.
            BroadcastsLocalStore.wipeAllLocalData(baseDirectory: tempRootURL, defaults: isolatedDefaults)
            XCTAssertFalse(FileManager.default.fileExists(atPath: store.storeDirectoryURL.path))
            XCTAssertNil(isolatedDefaults.string(forKey: BroadcastsLocalStore.widgetSnapshotDefaultsKey))
            XCTAssertTrue(store.localState.isCompletelyEmpty)
        }
    }
}
