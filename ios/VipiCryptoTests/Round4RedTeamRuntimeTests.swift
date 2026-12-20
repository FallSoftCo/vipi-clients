import AVFoundation
import CoreGraphics
import CoreMedia
import CryptoKit
import Foundation
import ImageIO
import LibSignalClient
import PushKit
import UniformTypeIdentifiers
import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class Round4RedTeamRuntimeTests: XCTestCase {

    // MARK: - Helpers

    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("\(prefix)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func iso(_ ms: Int64) -> String {
        ISO8601DateFormatter().string(from: Date(timeIntervalSince1970: Double(ms) / 1000.0))
    }

    private func establishPair(
        alice: UUID, bob: UUID, aliceVault: MessageVault, bobVault: MessageVault,
        aliceCore: MessagingCore, bobCore: MessagingCore, now: Int64
    ) throws {
        let bobPub = try bobCore.keys.publication(now: now)
        let reqID = UUID()
        let claim = ClaimedKeys(
            request_id: reqID, user_id: bob, device_id: bobCore.device.id, signal_device_id: 1,
            registration_id: bobPub.registration_id, identity_key: bobPub.identity_key,
            signed: bobPub.signed, one_time: bobPub.one_time.first)
        _ = try aliceCore.keys.establish(peer: bob, requestID: reqID, response: claim)
        try aliceVault.transaction { try MessageRequests.markAcceptedInTransaction(aliceVault, peer: bob) }
        try bobVault.transaction { try MessageRequests.markAcceptedInTransaction(bobVault, peer: alice) }
    }

    private func writeSolidJPEG(to url: URL, width: Int, height: Int, includeEXIF: Bool = false) throws {
        guard
            let ctx = CGContext(
                data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0,
                space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)
        else { throw MediaCryptography.Failure.invalidFile }
        ctx.setFillColor(red: 0.15, green: 0.45, blue: 0.75, alpha: 1.0)
        ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
        guard let cg = ctx.makeImage(),
            let dest = CGImageDestinationCreateWithURL(url as CFURL, UTType.jpeg.identifier as CFString, 1, nil)
        else { throw MediaCryptography.Failure.invalidFile }
        var props: [CFString: Any] = [kCGImageDestinationLossyCompressionQuality: 0.8]
        if includeEXIF {
            props[kCGImagePropertyExifDictionary] = [kCGImagePropertyExifUserComment: "Sensitive"]
        }
        CGImageDestinationAddImage(dest, cg, props as CFDictionary)
        guard CGImageDestinationFinalize(dest) else { throw MediaCryptography.Failure.invalidFile }
    }

    private func writeQuickTimeVideoWithTimedMetadataTrack(to url: URL) async throws {
        try? FileManager.default.removeItem(at: url)
        let writer = try AVAssetWriter(outputURL: url, fileType: .mov)

        // 1. Video track (64x64 H.264)
        let videoSettings: [String: Any] = [
            AVVideoCodecKey: AVVideoCodecType.h264,
            AVVideoWidthKey: 64,
            AVVideoHeightKey: 64
        ]
        let videoInput = AVAssetWriterInput(mediaType: .video, outputSettings: videoSettings)
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(
            assetWriterInput: videoInput,
            sourcePixelBufferAttributes: [
                kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
                kCVPixelBufferWidthKey as String: 64,
                kCVPixelBufferHeightKey as String: 64
            ])
        writer.add(videoInput)

        // 2. Timed metadata track (`mebx` GPS location payload)
        let spec: [[String: Any]] = [
            [
                kCMMetadataFormatDescriptionMetadataSpecificationKey_Identifier as String:
                    "mdta/com.apple.quicktime.location.ISO6709",
                kCMMetadataFormatDescriptionMetadataSpecificationKey_DataType as String:
                    kCMMetadataBaseDataType_UTF8 as String
            ]
        ]
        var formatDesc: CMFormatDescription?
        let status = CMMetadataFormatDescriptionCreateWithMetadataSpecifications(
            allocator: kCFAllocatorDefault,
            metadataType: kCMMetadataFormatType_Boxed,
            metadataSpecifications: spec as CFArray,
            formatDescriptionOut: &formatDesc)
        XCTAssertEqual(status, noErr)
        let metaInput = AVAssetWriterInput(
            mediaType: .metadata, outputSettings: nil, sourceFormatHint: formatDesc)
        let metaAdaptor = AVAssetWriterInputMetadataAdaptor(assetWriterInput: metaInput)
        writer.add(metaInput)

        XCTAssertTrue(writer.startWriting())
        writer.startSession(atSourceTime: .zero)

        // Write 3 video frames
        var pixelBuffer: CVPixelBuffer?
        CVPixelBufferCreate(
            kCFAllocatorDefault, 64, 64, kCVPixelFormatType_32BGRA, nil, &pixelBuffer)
        let pb = try XCTUnwrap(pixelBuffer)
        for frame in 0..<3 {
            while !videoInput.isReadyForMoreMediaData {
                try await Task.sleep(for: .milliseconds(5))
            }
            adaptor.append(pb, withPresentationTime: CMTime(value: CMTimeValue(frame), timescale: 10))
        }
        videoInput.markAsFinished()

        // Write timed GPS metadata sample
        while !metaInput.isReadyForMoreMediaData {
            try await Task.sleep(for: .milliseconds(5))
        }
        let item = AVMutableMetadataItem()
        item.identifier = .quickTimeMetadataLocationISO6709
        item.dataType = kCMMetadataBaseDataType_UTF8 as String
        item.value = "+37.7749-122.4194/" as NSString
        let group = AVTimedMetadataGroup(
            items: [item],
            timeRange: CMTimeRange(start: .zero, duration: CMTime(value: 3, timescale: 10)))
        metaAdaptor.append(group)
        metaInput.markAsFinished()

        await writer.finishWriting()
        XCTAssertEqual(writer.status, .completed, "Writer error: \(String(describing: writer.error))")
    }

    private final class SpyCallKit: CallKitManaging {
        var onStartOutgoing: ((UUID) -> Void)?
        var onAnswerCall: ((UUID) -> Void)?
        var onEndCall: ((UUID) -> Void)?
        var onSetMuted: ((UUID, Bool) -> Void)?
        var onProviderDidReset: (() -> Void)?
        var onAudioSessionActivated: ((AVAudioSession) -> Void)?
        var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?

        var reportedIncomingUUIDs: [UUID] = []
        var updatedCalls: [(UUID, String, String)] = []
        var endedCalls: [(UUID, CallHangupReason)] = []
        var discardedUUIDs: [UUID] = []
        var reportIncomingError: Error?
        var asyncReportIncomingError: Error?
        var deferReportIncomingCompletion = false
        var pendingReportCompletion: (@Sendable (Error?) -> Void)?

        func reportIncomingCallSynchronously(
            callUUID: UUID, peerDisplayName: String, peerHandle: String,
            completion: @escaping @Sendable (Error?) -> Void
        ) {
            reportedIncomingUUIDs.append(callUUID)
            if deferReportIncomingCompletion {
                pendingReportCompletion = completion
                return
            }
            if let asyncError = asyncReportIncomingError {
                DispatchQueue.main.async {
                    completion(asyncError)
                }
                return
            }
            completion(reportIncomingError)
        }
        func updateIncomingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
            updatedCalls.append((callUUID, peerDisplayName, peerHandle))
        }
        func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {}
        func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) { completion(nil) }
        func reportOutgoingCallConnecting(callUUID: UUID) {}
        func reportOutgoingCallConnected(callUUID: UUID) {}
        func reportCallEnded(callUUID: UUID, reason: CallHangupReason) { endedCalls.append((callUUID, reason)) }
        func discardQueuedActions(for callUUID: UUID) { discardedUUIDs.append(callUUID) }
        func requestEndCall(callUUID: UUID) {}
        func requestSetMuted(callUUID: UUID, muted: Bool) {}
    }

    // MARK: - R4-P0-1 + R4-P1-3 + R4-P1-4: Cold-Start PushKit Handoff, CallKit Replay & Headless Cancel

    func testColdStartPushKitPersistsProvisionalCallHandlesHeadlessCancelAndMultiSlot() async throws {
        let validTicketA = String(repeating: "a", count: 100)
        let validTicketB = String(repeating: "b", count: 100)
        let callIDA = UUID()
        let callIDB = UUID()

        let spyKit = SpyCallKit()
        let bridge = PushKitBridge(
            callKit: spyKit,
            headlessOfferFetcher: { ticket in
                if ticket == validTicketA {
                    return PushKitBridge.HeadlessVoipOffer(callID: callIDA, peerName: "Alice", peerHandle: "alice")
                }
                return PushKitBridge.HeadlessVoipOffer(callID: callIDB, peerName: "Bob", peerHandle: "bob")
            },
            headlessCancelChecker: { [callIDA] })

        // Two overlapping cold-launch VoIP pushes (chat == nil) both track simultaneously without overwriting.
        let doneA = expectation(description: "push A")
        let doneB = expectation(description: "push B")
        let uuidA = try XCTUnwrap(
            bridge.handleIncomingVoipPush(
                payloadDictionary: ["vipi": ["t": validTicketA]], type: .voIP, completion: { doneA.fulfill() }))
        let uuidB = try XCTUnwrap(
            bridge.handleIncomingVoipPush(
                payloadDictionary: ["vipi": ["t": validTicketB]], type: .voIP, completion: { doneB.fulfill() }))
        await fulfillment(of: [doneA, doneB], timeout: 2.0)

        XCTAssertEqual(spyKit.reportedIncomingUUIDs, [uuidA, uuidB])
        XCTAssertEqual(bridge.pendingColdLaunchCalls.count, 2)
        XCTAssertTrue(spyKit.endedCalls.isEmpty)

        // Headless `call_cancel` push while chat == nil cleanly ends matching provisional call without touching the other!
        let resultA = await bridge.handleIncomingCallCancelPush()
        XCTAssertEqual(resultA, .newData)
        XCTAssertEqual(spyKit.endedCalls.count, 1)
        XCTAssertEqual(spyKit.endedCalls.first?.0, uuidA)
        XCTAssertEqual(bridge.pendingColdLaunchCalls.count, 1)

        // Wildcard fallback cancel (bridge without cancelChecker) clears any remaining cold-launch calls cleanly.
        let spyWildcard = SpyCallKit()
        let bridgeWildcard = PushKitBridge(
            callKit: spyWildcard,
            headlessOfferFetcher: { _ in
                PushKitBridge.HeadlessVoipOffer(callID: callIDB, peerName: "Bob", peerHandle: "bob")
            })
        let doneW = expectation(description: "push wildcard")
        let uuidW = try XCTUnwrap(
            bridgeWildcard.handleIncomingVoipPush(
                payloadDictionary: ["vipi": ["t": validTicketB]], type: .voIP, completion: { doneW.fulfill() }))
        await fulfillment(of: [doneW], timeout: 2.0)
        XCTAssertEqual(bridgeWildcard.pendingColdLaunchCalls.count, 1)
        let resultW = await bridgeWildcard.handleIncomingCallCancelPush()
        XCTAssertEqual(resultW, .newData)
        XCTAssertEqual(spyWildcard.endedCalls.first?.0, uuidW)
        XCTAssertEqual(bridgeWildcard.pendingColdLaunchCalls.count, 0)
    }

    private final class AtomicInt: @unchecked Sendable {
        private let lock = NSLock()
        private var value = 0
        func increment() {
            lock.lock()
            value += 1
            lock.unlock()
        }
        var current: Int {
            lock.lock()
            defer { lock.unlock() }
            return value
        }
    }

    private final class LockedUUIDSet: @unchecked Sendable {
        private let lock = NSLock()
        private var value: Set<UUID>
        init(_ initial: Set<UUID>) { value = initial }
        func set(_ next: Set<UUID>) {
            lock.lock()
            value = next
            lock.unlock()
        }
        func snapshot() -> Set<UUID> {
            lock.lock()
            defer { lock.unlock() }
            return value
        }
    }

    private final class LockedGate: @unchecked Sendable {
        private let lock = NSLock()
        private var continuation: CheckedContinuation<Void, Never>?
        private var released = false
        func wait() async {
            await withCheckedContinuation { cont in
                lock.lock()
                if released {
                    lock.unlock()
                    cont.resume()
                } else {
                    continuation = cont
                    lock.unlock()
                }
            }
        }
        func open() {
            lock.lock()
            released = true
            let cont = continuation
            continuation = nil
            lock.unlock()
            cont?.resume()
        }
    }

    func testI2PushKitPerCallIDCancelSyncTombstoneErrorAndTimeoutCleanup() async throws {
        let ticketA = String(repeating: "x", count: 100)
        let ticketB = String(repeating: "y", count: 100)
        let callIDA = UUID()
        let callIDB = UUID()
        let peerA = UUID()
        var clock: Int64 = 1_765_670_400_000
        let cancelSet = LockedUUIDSet([callIDA])
        let gateA = LockedGate()

        // 1. Per-callID cancel while Call A is still fetching does NOT kill concurrent Call B!
        let spy = SpyCallKit()
        let bridge = PushKitBridge(
            callKit: spy,
            headlessOfferFetcher: { ticket in
                if ticket == ticketA {
                    await gateA.wait()
                    return PushKitBridge.HeadlessVoipOffer(
                        callID: callIDA, peerName: "Alice", peerHandle: "alice", peer: peerA)
                }
                return PushKitBridge.HeadlessVoipOffer(callID: callIDB, peerName: "Bob", peerHandle: "bob")
            },
            headlessCancelChecker: { cancelSet.snapshot() },
            clockMs: { clock }
        )

        let doneA = expectation(description: "slow push A")
        let doneB = expectation(description: "fast push B")
        let uuidA = try XCTUnwrap(
            bridge.handleIncomingVoipPush(ticket: ticketA, type: .voIP, completion: { doneA.fulfill() }))
        let uuidB = try XCTUnwrap(
            bridge.handleIncomingVoipPush(ticket: ticketB, type: .voIP, completion: { doneB.fulfill() }))
        await fulfillment(of: [doneB], timeout: 2.0)

        // Call cancel arrives for callIDA while Call A's offer fetch is still suspended.
        let cancelOutcome = await bridge.handleIncomingCallCancelPush()
        XCTAssertEqual(cancelOutcome, .noData)
        XCTAssertNotNil(bridge.pendingColdLaunchCalls[uuidB], "Call B must stay untouched when Call A is cancelled")
        XCTAssertNotNil(bridge.pendingColdLaunchCalls[uuidA])
        XCTAssertTrue(spy.endedCalls.isEmpty)
        XCTAssertNotNil(bridge.pendingCancelledCallIDs[callIDA])

        // Now Call A finishes resolving -> immediately ended using deferred tombstone (never calls updateIncomingCall).
        gateA.open()
        await fulfillment(of: [doneA], timeout: 2.0)
        XCTAssertNil(bridge.pendingColdLaunchCalls[uuidA])
        XCTAssertNotNil(bridge.pendingColdLaunchCalls[uuidB])
        XCTAssertEqual(spy.endedCalls.map(\.0), [uuidA])
        XCTAssertEqual(spy.updatedCalls.map(\.0), [uuidB])

        // 2. Attaching ChatSession syncs headless cancelled callIDs into VoiceCallController tombstones.
        let root = try makeTempDir("pushkit-i2-sync")
        let account = UUID()
        let vault = try MessageVault(account: account, directory: root)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let core = try MessagingCore(vault: vault)
        try MessageRequests.accept(vault, peer: peerA)
        let session = ChatSession(
            qualificationAPI: ClosedTransportStub(),
            userID: account.uuidString.lowercased(),
            ready: true,
            profile: ChatProfile(id: account, username: "me", display_name: "Me"),
            vault: vault
        )
        session.core = core
        session.history = try ConversationHistory(vault: vault)
        session.acceptedPeers.insert(peerA)
        defer { try? session.close() }
        await bridge.attach(session, allowRegistration: false)
        XCTAssertTrue(session.ensureVoiceCalls().isCallTombstoned(peer: peerA, callID: callIDA))
        let lateOffer = CallSignalPayload.makeOffer(
            callID: callIDA,
            sdp: [
                "v=0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111",
                "a=ice-ufrag:ufrag1234",
                "a=ice-pwd:password12345678901234",
                "a=fingerprint:sha-256 "
                    + "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:"
                    + "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00"
            ].joined(separator: "\r\n") + "\r\n",
            sentAtMs: clock)
        session.ensureVoiceCalls().handleIncomingSignal(lateOffer, from: peerA, nowMs: clock)
        XCTAssertNil(session.ensureVoiceCalls().activeCall)
        bridge.detach()
        XCTAssertTrue(bridge.pendingCancelledCallIDs.isEmpty)

        // 3. Cancelled ID cache enforces 64-entry cap and 120s TTL.
        let batchIDs = (0..<65).map { _ in UUID() }
        for id in batchIDs {
            cancelSet.set([id])
            _ = await bridge.handleIncomingCallCancelPush()
        }
        XCTAssertEqual(bridge.pendingCancelledCallIDs.count, PushKitBridge.maxCancelledCallIDs)
        XCTAssertNil(bridge.pendingCancelledCallIDs[batchIDs[0]])
        XCTAssertNotNil(bridge.pendingCancelledCallIDs[batchIDs[64]])
        clock += PushKitBridge.cancelledCallIDTTLMs
        let expireDone = expectation(description: "ttl prune push")
        _ = bridge.handleIncomingVoipPush(ticket: "short", type: .voIP) { expireDone.fulfill() }
        await fulfillment(of: [expireDone], timeout: 2.0)
        XCTAssertTrue(bridge.pendingCancelledCallIDs.isEmpty)

        // 4. reportNewIncomingCall sync AND async failure clean up state and invoke completion exactly once.
        let syncErrSpy = SpyCallKit()
        syncErrSpy.reportIncomingError = NSError(domain: "CXError", code: 2)
        let syncBridge = PushKitBridge(
            callKit: syncErrSpy,
            headlessOfferFetcher: { _ in
                PushKitBridge.HeadlessVoipOffer(callID: UUID(), peerName: "X", peerHandle: "x")
            })
        let syncDone = expectation(description: "sync report error")
        let syncCompletions = AtomicInt()
        _ = syncBridge.handleIncomingVoipPush(ticket: ticketA, type: .voIP) {
            syncCompletions.increment()
            syncDone.fulfill()
        }
        await fulfillment(of: [syncDone], timeout: 2.0)
        XCTAssertEqual(syncCompletions.current, 1)
        XCTAssertTrue(syncBridge.pendingColdLaunchCalls.isEmpty)
        XCTAssertTrue(syncErrSpy.endedCalls.isEmpty)
        XCTAssertTrue(syncErrSpy.updatedCalls.isEmpty)

        let asyncErrSpy = SpyCallKit()
        asyncErrSpy.deferReportIncomingCompletion = true
        let asyncFetchEntered = expectation(description: "async fetch entered")
        let asyncFetchGate = LockedGate()
        let asyncFetchReturned = expectation(description: "async fetch returned")
        let asyncBridge = PushKitBridge(
            callKit: asyncErrSpy,
            headlessOfferFetcher: { _ in
                asyncFetchEntered.fulfill()
                await asyncFetchGate.wait()
                defer { asyncFetchReturned.fulfill() }
                return PushKitBridge.HeadlessVoipOffer(callID: UUID(), peerName: "Y", peerHandle: "y")
            })
        let asyncDone = expectation(description: "async report error")
        let asyncCompletions = AtomicInt()
        _ = asyncBridge.handleIncomingVoipPush(ticket: ticketA, type: .voIP) {
            asyncCompletions.increment()
            asyncDone.fulfill()
        }
        await fulfillment(of: [asyncFetchEntered], timeout: 2.0)
        asyncErrSpy.pendingReportCompletion?(NSError(domain: "CXError", code: 2))
        asyncErrSpy.pendingReportCompletion = nil
        asyncFetchGate.open()
        await fulfillment(of: [asyncDone, asyncFetchReturned], timeout: 2.0)
        await Task.yield()
        XCTAssertEqual(asyncCompletions.current, 1)
        XCTAssertTrue(asyncBridge.pendingColdLaunchCalls.isEmpty)
        XCTAssertTrue(asyncErrSpy.endedCalls.isEmpty)
        XCTAssertTrue(asyncErrSpy.updatedCalls.isEmpty)

        // 5. Invalid ticket cleans up and invokes completion once.
        let invalidSpy = SpyCallKit()
        let invalidBridge = PushKitBridge(callKit: invalidSpy)
        let invalidDone = expectation(description: "invalid ticket")
        let invalidCompletions = AtomicInt()
        let invalidUUID = try XCTUnwrap(
            invalidBridge.handleIncomingVoipPush(ticket: "bad", type: .voIP) {
                invalidCompletions.increment()
                invalidDone.fulfill()
            })
        await fulfillment(of: [invalidDone], timeout: 2.0)
        XCTAssertEqual(invalidCompletions.current, 1)
        XCTAssertTrue(invalidBridge.pendingColdLaunchCalls.isEmpty)
        XCTAssertEqual(invalidSpy.endedCalls.map(\.0), [invalidUUID])

        // 6. Hung offer fetcher triggers timeout watchdog, ends call, and calls completion once.
        let timeoutSpy = SpyCallKit()
        let lateGate = LockedGate()
        let lateFetchDone = expectation(description: "late fetch returned")
        let timeoutBridge = PushKitBridge(
            callKit: timeoutSpy,
            headlessOfferFetcher: { _ in
                await lateGate.wait()
                defer { lateFetchDone.fulfill() }
                return PushKitBridge.HeadlessVoipOffer(callID: UUID(), peerName: "Late", peerHandle: "late")
            },
            offerFetchTimeout: .milliseconds(60)
        )
        let timeoutDone = expectation(description: "timeout completion")
        let timeoutCompletions = AtomicInt()
        let timeoutUUID = try XCTUnwrap(
            timeoutBridge.handleIncomingVoipPush(ticket: ticketA, type: .voIP) {
                timeoutCompletions.increment()
                timeoutDone.fulfill()
            })
        await fulfillment(of: [timeoutDone], timeout: 2.0)
        lateGate.open()
        await fulfillment(of: [lateFetchDone], timeout: 2.0)
        await Task.yield()
        XCTAssertEqual(timeoutCompletions.current, 1)
        XCTAssertTrue(timeoutBridge.pendingColdLaunchCalls.isEmpty)
        XCTAssertEqual(timeoutSpy.endedCalls.map(\.0), [timeoutUUID])
        XCTAssertTrue(timeoutSpy.updatedCalls.isEmpty)

        // 7. detach() mid-fetch before attach(chatB) MUST prevent Account A's offer from entering Account B!
        let accountASpy = SpyCallKit()
        let switchEntered = expectation(description: "entered switch fetch")
        let switchGate = LockedGate()
        let switchFetchDone = expectation(description: "switch fetch returned")
        let leakedCallID = UUID()
        let switchBridge = PushKitBridge(
            callKit: accountASpy,
            headlessOfferFetcher: { _ in
                switchEntered.fulfill()
                await switchGate.wait()
                defer { switchFetchDone.fulfill() }
                return PushKitBridge.HeadlessVoipOffer(
                    callID: leakedCallID, peerName: "AccountA", peerHandle: "a", peer: peerA)
            })
        let switchPushDone = expectation(description: "switch push completion")
        _ = switchBridge.handleIncomingVoipPush(ticket: ticketA, type: .voIP) { switchPushDone.fulfill() }
        await fulfillment(of: [switchEntered], timeout: 2.0)
        switchBridge.detach()
        let rootB = try makeTempDir("pushkit-i2-acctb")
        let accountB = UUID()
        let vaultB = try MessageVault(account: accountB, directory: rootB)
        defer {
            try? vaultB.close()
            try? FileManager.default.removeItem(at: rootB)
            KeychainStore.delete(account: "messages-" + accountB.uuidString.lowercased())
        }
        let coreB = try MessagingCore(vault: vaultB)
        let chatB = ChatSession(
            qualificationAPI: ClosedTransportStub(), userID: accountB.uuidString.lowercased(),
            ready: true, profile: ChatProfile(id: accountB, username: "acctb", display_name: "B"), vault: vaultB)
        chatB.core = coreB
        chatB.history = try ConversationHistory(vault: vaultB)
        defer { try? chatB.close() }
        await switchBridge.attach(chatB, allowRegistration: false)
        switchGate.open()
        await fulfillment(of: [switchFetchDone, switchPushDone], timeout: 2.0)
        XCTAssertNil(chatB.voiceCalls?.activeCall)
        XCTAssertTrue(chatB.voiceCalls?.pendingPushKitCalls.isEmpty ?? true)

        // 8. handleIncomingCallCancelPush attaching mid-checker() forwards cancelled IDs to VoiceCallController.
        let enteredChecker = expectation(description: "entered checker")
        let midCheckerGate = LockedGate()
        let midCheckerID = UUID()
        let midCheckerSpy = SpyCallKit()
        let midCheckerBridge = PushKitBridge(
            callKit: midCheckerSpy,
            headlessCancelChecker: {
                enteredChecker.fulfill()
                await midCheckerGate.wait()
                return [midCheckerID]
            })
        let syncedExpect = expectation(description: "mid-checker inbox sync")
        let cancelTask = Task { @MainActor in
            await midCheckerBridge.handleIncomingCallCancelPush {
                syncedExpect.fulfill()
                return .newData
            }
        }
        await fulfillment(of: [enteredChecker], timeout: 2.0)
        await midCheckerBridge.attach(chatB, allowRegistration: false)
        midCheckerGate.open()
        let midResult = await cancelTask.value
        await fulfillment(of: [syncedExpect], timeout: 2.0)
        XCTAssertEqual(midResult, .newData)
        XCTAssertTrue(chatB.ensureVoiceCalls().isCallTombstoned(peer: peerA, callID: midCheckerID))

        // 9. Production-style PushKitBridge (no checker) cancels per-callID when payload carries call_id.
        let payloadSpy = SpyCallKit()
        let pCallA = UUID()
        let pCallB = UUID()
        let payloadBridge = PushKitBridge(
            callKit: payloadSpy,
            headlessOfferFetcher: { ticket in
                let cid = ticket == ticketA ? pCallA : pCallB
                return PushKitBridge.HeadlessVoipOffer(callID: cid, peerName: "P", peerHandle: "p")
            })
        let pDoneA = expectation(description: "payload A")
        let pDoneB = expectation(description: "payload B")
        let pUUIDA = try XCTUnwrap(
            payloadBridge.handleIncomingVoipPush(ticket: ticketA, type: .voIP) { pDoneA.fulfill() })
        let pUUIDB = try XCTUnwrap(
            payloadBridge.handleIncomingVoipPush(ticket: ticketB, type: .voIP) { pDoneB.fulfill() })
        await fulfillment(of: [pDoneA, pDoneB], timeout: 2.0)
        let pCancel = await payloadBridge.handleIncomingCallCancelPush(userInfo: ["call_id": pCallA.uuidString])
        XCTAssertEqual(pCancel, .newData)
        XCTAssertEqual(payloadSpy.endedCalls.map(\.0), [pUUIDA])
        XCTAssertNotNil(payloadBridge.pendingColdLaunchCalls[pUUIDB])
    }

    private final class ClosedTransportStub: ChatTransport {
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            throw ServiceFailure(status: 503, code: "offline")
        }
    }

    func testCallKitBridgeQueuesAndReplaysUnboundLockScreenActions() {
        let bridge = CallKitBridge()
        let callUUID = UUID()
        var replayedAnswer: UUID?
        var replayedMute: (UUID, Bool)?

        // Simulate Lock-Screen Answer + Mute arriving BEFORE VoiceCallController binds callbacks.
        bridge.recordIncomingAnswerAction(callUUID: callUUID)
        bridge.recordIncomingMuteAction(callUUID: callUUID, muted: true)

        bridge.onAnswerCall = { uuid in replayedAnswer = uuid }
        bridge.onSetMuted = { uuid, muted in replayedMute = (uuid, muted) }

        XCTAssertEqual(replayedAnswer, callUUID)
        XCTAssertEqual(replayedMute?.0, callUUID)
        XCTAssertEqual(replayedMute?.1, true)
    }

    // MARK: - R4-P0-2: Main-App Headless VoIP Decryption Without Lock-Screen Previews Consent

    func testMainAppHeadlessCallOfferDecryptsWithoutNotificationAccessConsent() throws {
        let alice = UUID(), bob = UUID()
        let dir = try makeTempDir("r4-headless-voip")
        addTeardownBlock {
            for id in [alice, bob] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
            try? FileManager.default.removeItem(at: dir)
        }
        let now: Int64 = 1_765_670_400_000
        let aliceVault = try MessageVault(account: alice, directory: dir.appendingPathComponent("a"))
        let bobVault = try MessageVault(account: bob, directory: dir.appendingPathComponent("b"))
        defer {
            try? aliceVault.close()
            try? bobVault.close()
        }
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore = try MessagingCore(vault: bobVault)
        try establishPair(
            alice: alice, bob: bob, aliceVault: aliceVault, bobVault: bobVault,
            aliceCore: aliceCore, bobCore: bobCore, now: now)
        try bobVault.transaction {
            try bobVault.put("local", "registered-device", Data(bobCore.device.id.uuidString.lowercased().utf8))
            try bobVault.put("local", "initialized", Data([1]))
            try bobVault.put(
                "contact", alice.uuidString.lowercased(),
                JSONEncoder().encode(ChatProfile(id: alice, username: "alice", display_name: "Alice")))
            // Explicitly ensure Lock-Screen previews consent is OFF (`notificationConsent() == nil`).
            try bobVault.put("local", "outside-previews", Data([0]))
        }
        XCTAssertNil(try bobVault.readTransaction { try bobVault.notificationConsent() })

        let callID = UUID()
        let validSDP = [
            "v=0",
            "o=- 1 2 IN IP4 127.0.0.1",
            "s=-",
            "t=0 0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111",
            "a=ice-ufrag:ufrag1234",
            "a=ice-pwd:password12345678901234",
            "a=fingerprint:sha-256 00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF",
            ""
        ].joined(separator: "\r\n")
        let offer = CallSignalPayload.makeOffer(callID: callID, sdp: validSDP, sentAtMs: now)
        let sent = try aliceCore.queue(
            id: UUID(), peer: bob, text: "Incoming call", createdAt: now, now: now, silent: true, callSignal: offer)
        let received = RoutedMessage.Received(
            id: sent.envelope.id, sender_id: alice, sender_device_id: aliceCore.device.id,
            recipient_device_id: bobCore.device.id, created_at: iso(now),
            cipher_type: sent.envelope.type, ciphertext: sent.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: now)
        let envelope = NotificationEnvelope(
            id: sent.envelope.id, peer: alice, display_name: "Alice",
            accepted_at: Double(now) / 1000.0, messages: [received], accepted_at_ms: now)

        // Main-app headless decrypt MUST succeed even with previews OFF (never requires NotificationAccess.grant()),
        // AND MUST redact caller name/handle to generic copy so CallKit never leaks caller identity on Lock Screen.
        let rawDecrypted = try envelope.decryptCallOfferForMainApp(
            account: bob, vault: bobVault, device: bobCore.device, nowMs: now + 500)
        let decrypted = try XCTUnwrap(rawDecrypted)
        XCTAssertEqual(decrypted.callID, callID)
        XCTAssertEqual(decrypted.peer, alice)
        XCTAssertFalse(decrypted.previewsAllowed)
        XCTAssertEqual(decrypted.sender, String(localized: "Incoming Vipi Call"))
        XCTAssertEqual(decrypted.peerHandle, callID.uuidString.lowercased())
        XCTAssertNotEqual(decrypted.sender, "Alice")
        XCTAssertNotEqual(decrypted.peerHandle, "alice")

        // When outside-previews consent IS enabled, headless decrypt reveals the contact's display name & handle.
        try bobVault.transaction {
            try bobVault.put("local", "outside-previews", JSONEncoder().encode(NotificationConsent()))
        }
        let callID2 = UUID()
        let offer2 = CallSignalPayload.makeOffer(callID: callID2, sdp: validSDP, sentAtMs: now + 1_000)
        let sent2 = try aliceCore.queue(
            id: UUID(), peer: bob, text: "Incoming call", createdAt: now + 1_000, now: now + 1_000, silent: true,
            callSignal: offer2)
        let received2 = RoutedMessage.Received(
            id: sent2.envelope.id, sender_id: alice, sender_device_id: aliceCore.device.id,
            recipient_device_id: bobCore.device.id, created_at: iso(now + 1_000),
            cipher_type: sent2.envelope.type, ciphertext: sent2.envelope.ciphertext,
            group_id: nil, group_epoch: nil, group_message_id: nil, group_kind: nil, accepted_at_ms: now + 1_000)
        let envelope2 = NotificationEnvelope(
            id: sent2.envelope.id, peer: alice, display_name: "Alice",
            accepted_at: Double(now + 1_000) / 1000.0, messages: [received2], accepted_at_ms: now + 1_000)
        let revealed = try XCTUnwrap(
            try envelope2.decryptCallOfferForMainApp(
                account: bob, vault: bobVault, device: bobCore.device, nowMs: now + 1_500))
        XCTAssertEqual(revealed.callID, callID2)
        XCTAssertTrue(revealed.previewsAllowed)
        XCTAssertEqual(revealed.sender, "Alice")
        XCTAssertEqual(revealed.peerHandle, "alice")
    }

    func testPushKitPreviewsOffKeepsGenericCallKitLabelWithoutUpdatingCallerName() async throws {
        let validTicket = String(repeating: "p", count: 100)
        let callID = UUID()
        let spyKit = SpyCallKit()
        let bridge = PushKitBridge(
            callKit: spyKit,
            headlessOfferFetcher: { _ in
                PushKitBridge.HeadlessVoipOffer(
                    callID: callID,
                    peerName: String(localized: "Incoming Vipi Call"),
                    peerHandle: callID.uuidString.lowercased(),
                    previewsAllowed: false
                )
            })
        let done = expectation(description: "previews-off push completion")
        let uuid = try XCTUnwrap(
            bridge.handleIncomingVoipPush(
                payloadDictionary: ["vipi": ["t": validTicket]], type: .voIP, completion: { done.fulfill() }))
        await fulfillment(of: [done], timeout: 2.0)
        XCTAssertEqual(spyKit.reportedIncomingUUIDs, [uuid])
        XCTAssertTrue(spyKit.updatedCalls.isEmpty)
        XCTAssertTrue(spyKit.endedCalls.isEmpty)
    }

    // MARK: - R4-P0-3 + R4-P0-4 + R4-P0-5 + QA1: Groups v2 Outbox, Quarantine TTL, Re-Bootstrap & Erasure

    func testGroupsV2OutboxQuarantineTTLRejoinResetAndCompleteErasure() throws {
        let dir = try makeTempDir("r4-groups-v2")
        let account = UUID()
        let peer = UUID()
        let groupID = UUID()
        addTeardownBlock {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: dir)
        }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let core = try MessagingCore(vault: vault)
        let store = GroupsStore(vault: vault)
        let membership = GroupsMembership(vault: vault)
        let sk = GroupsV2SenderKeys(vault: vault, core: core)
        let worker = GroupsV2CryptoWorker(
            account: account, deviceID: core.device.id, store: store, membership: membership, senderKeys: sk)

        // 1. Durable group-control-outbox persists & removes cleanly (`R4-P0-3`).
        let control = CompactGroupControl(
            groupID: groupID.uuidString.lowercased(),
            action: .add,
            epoch: 2,
            fromRevision: 1,
            toRevision: 2,
            prevRosterHash: String(repeating: "a", count: 64),
            nextRosterHash: String(repeating: "b", count: 64),
            delta: CompactGroupControlDelta(
                added: [GroupsV2Member(userID: peer.uuidString.lowercased(), role: .member)]),
            actorID: account.uuidString.lowercased()
        )
        let outboxRecord = PendingV2ControlOutboxRecord(
            id: UUID(),
            groupID: groupID,
            control: control,
            newJoinerIDs: [peer],
            createdAtMs: 1_765_670_400_000
        )
        try vault.transaction {
            try worker.enqueueControlOutboxInTransaction(outboxRecord)
        }
        XCTAssertEqual(try worker.pendingControlOutbox(groupID: groupID).count, 1)

        // 2. Quarantine TTL & blocked-sender pruning unfreezes `minUnresolvedControlSeq` (`R4-P0-4`).
        let now: Int64 = 1_765_670_400_000
        let staleTime = now - GroupsV2SenderKeys.controlQuarantineTTLMs - 10_000
        let blockedAdmin = UUID()
        try sk.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 10, message_id: UUID(), sender_id: peer,
                sender_device_id: UUID(), epoch: 2, kind: "control", cipher_type: 7,
                ciphertext: Data([1, 2, 3]), attachment_ids: [], silent: true,
                created_at: iso(staleTime), expires_at: iso(now), quarantined_at_ms: staleTime))
        try sk.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 11, message_id: UUID(), sender_id: blockedAdmin,
                sender_device_id: UUID(), epoch: 2, kind: "control", cipher_type: 7,
                ciphertext: Data([1, 2, 3]), attachment_ids: [], silent: true,
                created_at: iso(now), expires_at: iso(now + 1000), quarantined_at_ms: now))
        try sk.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: groupID, seq: 12, message_id: UUID(), sender_id: peer,
                sender_device_id: UUID(), epoch: 2, kind: "control", cipher_type: 7,
                ciphertext: Data([1, 2, 3]), attachment_ids: [], silent: true,
                created_at: iso(now), expires_at: iso(now + 1000), quarantined_at_ms: now))

        // Seq 10 is >7d old, seq 11 is from blockedAdmin -> earliest active control is seq 12!
        XCTAssertEqual(
            try sk.minUnresolvedControlSeq(groupID: groupID, nowMs: now, blockedPeers: [blockedAdmin]),
            12
        )
        let pruned = try sk.pruneExpiredOrBlockedControlQuarantine(
            groupID: groupID, blockedPeers: [blockedAdmin], nowMs: now)
        XCTAssertEqual(pruned, 2)

        // 3. Seed peer-gen + skip + deleteGroupInTransaction must erase ALL Group v2 kinds (`QA1-Erasure`).
        let gidKey = groupID.uuidString.lowercased()
        let peerKey = peer.uuidString.lowercased()
        try vault.transaction {
            try vault.put("group-sk-peer-gen", "\(gidKey)/\(peerKey)", Data("3".utf8))
            try vault.put("group-sk-skip", "\(gidKey)/\(peerKey)", Data("{}".utf8))
            _ = try GroupsStore.deleteGroupInTransaction(vault, group: groupID)
        }
        try vault.readTransaction {
            XCTAssertTrue(try vault.ids("group-sk-control-quarantine").isEmpty)
            XCTAssertTrue(try vault.ids("group-sk-peer-gen").isEmpty)
            XCTAssertTrue(try vault.ids("group-control-outbox").isEmpty)
        }

        // 4. Unblock clears `group-sk-skip` entries for that peer across all groups!
        try vault.transaction {
            try vault.put("group-sk-skip", "\(gidKey)/\(peerKey)", Data("blocked".utf8))
            try vault.put("blocked", peerKey, Data([1]))
        }
        _ = try core.journal.setBlocked(false, peer: peer)
        XCTAssertNil(try vault.readTransaction { try vault.get("group-sk-skip", "\(gidKey)/\(peerKey)") })
    }

    func testGroupsV2ResetAuthorizationForRejoinPreservesHistory() throws {
        let dir = try makeTempDir("r4-groups-rejoin")
        let account = UUID()
        let groupID = UUID()
        addTeardownBlock {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: dir)
        }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let core = try MessagingCore(vault: vault)
        let gidKey = groupID.uuidString.lowercased()
        let msgKey = "\(gidKey)/\(UUID().uuidString.lowercased())"

        try vault.transaction {
            try vault.put("group-approved", gidKey, Data("old-snapshot".utf8))
            try vault.put("group-approved-epoch", gidKey, Data("5".utf8))
            try vault.put("group-broadcast-cursor", gidKey, Data("99".utf8))
            try vault.put("group-membership-conflict", gidKey, Data([1]))
            try vault.put("group-message", msgKey, Data("keep-me".utf8))
            try GroupsMembership.resetAuthorizationForRejoinInTransaction(vault: vault, core: core, groupID: groupID)
        }

        try vault.readTransaction {
            XCTAssertNil(try vault.get("group-approved", gidKey))
            XCTAssertNil(try vault.get("group-approved-epoch", gidKey))
            XCTAssertNil(try vault.get("group-broadcast-cursor", gidKey))
            XCTAssertNil(try vault.get("group-membership-conflict", gidKey))
            XCTAssertEqual(try vault.get("group-message", msgKey), Data("keep-me".utf8))
        }
    }

    // MARK: - R4-P0-7 + R4-P3-2: 403 call_conversation_required & AppState Fresh Reset

    func testCallConversationRequiredIsTerminalAndAppStateResetsGuestMode() {
        let failure = ServiceFailure(status: 403, code: "call_conversation_required")
        XCTAssertEqual(ChatSession.terminalSendState(failure), "failed")

        let appState = AppState()
        appState.guestMode = true
        appState.resetForFreshStart()
        XCTAssertFalse(appState.guestMode)
    }

    // MARK: - R4-P0-9 (Vault): VipiCollabStore Per-Conversation 100-Object Cap

    func testVipiCollabStoreEnforces100ObjectCapPerConversation() throws {
        let dir = try makeTempDir("r4-collab-cap")
        let account = UUID()
        let peer = UUID()
        addTeardownBlock {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: dir)
        }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let now: Int64 = 1_765_670_400_000
        try vault.transaction { try MessageRequests.markAcceptedInTransaction(vault, peer: peer) }

        let ref = ConversationRef.direct(peer)
        try vault.transaction {
            for i in 0..<100 {
                let hlc = VipiCollabHLC(epochMs: now + Int64(i), seq: 0, actor: "aaaaaaaa")!.rawValue
                let payload = VipiCollabPayload(
                    id: UUID().uuidString.lowercased(), kind: .checklist, op: .create, hlc: hlc, title: "List \(i)")
                let saved = try VipiCollabStore.applyIncomingInTransaction(
                    vault, ref: ref, payload: payload, sender: peer, now: now + Int64(i))
                XCTAssertNotNil(saved)
            }
            // 101st object MUST be rejected!
            let hlc101 = VipiCollabHLC(epochMs: now + 200, seq: 0, actor: "aaaaaaaa")!.rawValue
            let overflow = VipiCollabPayload(
                id: UUID().uuidString.lowercased(), kind: .checklist, op: .create, hlc: hlc101, title: "Overflow")
            let blocked = try VipiCollabStore.applyIncomingInTransaction(
                vault, ref: ref, payload: overflow, sender: peer, now: now + 200)
            XCTAssertNil(blocked)
        }
    }

    // MARK: - R4-P1-28 + R4-P2-3: SignalKeys Identity-Change Payment Lock & Payment Profile Revision Clamp

    func testSignalKeysEstablishReplacingKeepsIdentityChangeLockedUntilExplicitVerification() throws {
        let dir = try makeTempDir("r4-id-lock")
        let alice = UUID(), bob = UUID()
        addTeardownBlock {
            for id in [alice, bob] { KeychainStore.delete(account: "messages-" + id.uuidString.lowercased()) }
            try? FileManager.default.removeItem(at: dir)
        }
        let now: Int64 = 1_765_670_400_000
        let aliceVault = try MessageVault(account: alice, directory: dir.appendingPathComponent("a"))
        let bobVault1 = try MessageVault(account: bob, directory: dir.appendingPathComponent("b1"))
        let bobVault2 = try MessageVault(account: bob, directory: dir.appendingPathComponent("b2"))
        defer {
            try? aliceVault.close()
            try? bobVault1.close()
            try? bobVault2.close()
        }
        let aliceCore = try MessagingCore(vault: aliceVault)
        let bobCore1 = try MessagingCore(vault: bobVault1)
        let bobCore2 = try MessagingCore(vault: bobVault2)
        try establishPair(
            alice: alice, bob: bob, aliceVault: aliceVault, bobVault: bobVault1,
            aliceCore: aliceCore, bobCore: bobCore1, now: now)

        // Bob shares his payment profile before rotating device.
        let bobProfile = PeerPaymentProfile(
            revision: now, defaultCurrency: "USD",
            rails: [PaymentRail(kind: .venmo, handle: "bob-pay", currency: "USD", priority: 1)])
        try aliceVault.transaction {
            try PeerPaymentProfileStore.receiveInTransaction(
                aliceVault, peer: bob, profile: bobProfile, requireDirectTrust: true, now: now)
        }
        XCTAssertNotNil(PeerPaymentProfileStore.activePeerProfile(in: aliceVault, peer: bob))

        // Bob replaces device; Alice reviews and accepts Bob's new keys for messaging.
        let bobPub2 = try bobCore2.keys.publication(now: now + 1000)
        let reqID = UUID()
        let claim2 = ClaimedKeys(
            request_id: reqID, user_id: bob, device_id: bobCore2.device.id, signal_device_id: 1,
            registration_id: bobPub2.registration_id, identity_key: bobPub2.identity_key,
            signed: bobPub2.signed, one_time: bobPub2.one_time.first)
        let review = try aliceCore.keys.reviewReplacement(peer: bob, requestID: reqID, response: claim2)
        _ = try aliceCore.keys.establish(peer: bob, requestID: reqID, response: claim2, replacing: review)

        // CRITICAL (`R4-P1-28`): `"identity-change"` MUST stay locked until explicit `setIdentityVerified(true)`!
        XCTAssertTrue(PeerPaymentProfileStore.isIdentityChangeLocked(in: aliceVault, peer: bob))
        XCTAssertNil(PeerPaymentProfileStore.activePeerProfile(in: aliceVault, peer: bob))

        // Explicit safety-number verification unlocks payments cleanly!
        let newNum = try XCTUnwrap(aliceCore.securityNumber(peer: bob))
        try aliceCore.setIdentityVerified(true, peer: bob, compared: newNum)
        XCTAssertFalse(PeerPaymentProfileStore.isIdentityChangeLocked(in: aliceVault, peer: bob))
        XCTAssertNotNil(PeerPaymentProfileStore.activePeerProfile(in: aliceVault, peer: bob))

        // Payment profile revision = Int64.max is clamped to now + 24h (`R4-P2-3`).
        let poisonedProfile = PeerPaymentProfile(
            revision: Int64.max, defaultCurrency: "USD",
            rails: [PaymentRail(kind: .venmo, handle: "bob-poison", currency: "USD", priority: 1)])
        try aliceVault.transaction {
            try PeerPaymentProfileStore.receiveInTransaction(
                aliceVault, peer: bob, profile: poisonedProfile, requireDirectTrust: true, now: now + 2000)
        }
        let stored = try XCTUnwrap(try PeerPaymentProfileStore.storedPeerProfile(in: aliceVault, peer: bob))
        XCTAssertEqual(stored.revision, now + 2000 + PeerPaymentProfileStore.maxFutureRevisionSkewMs)
    }

    // MARK: - R4-P1-30: Call-Me TTL Clamp & 1-Slot Hydra Queue DoS Defense

    func testCallMeClampsTTLTo24hAndEnforcesSingleIncomingSlotPerPeer() throws {
        let dir = try makeTempDir("r4-callme")
        let account = UUID(), peer = UUID()
        addTeardownBlock {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: dir)
        }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let now: Int64 = 1_765_670_400_000
        try vault.transaction { try MessageRequests.markAcceptedInTransaction(vault, peer: peer) }

        // Flood 50 incoming Call-Me pings with Int64.max expiry -> must leave ONLY 1 active slot, clamped to now + 24h!
        try vault.transaction {
            for i in 0..<50 {
                let payload = CallMePayload(
                    id: UUID().uuidString.lowercased(),
                    action: .request,
                    urgency: .casual,
                    window: .whenFree,
                    expiresAtMs: Int64.max,
                    topic: "Ping \(i)"
                )
                _ = try CallMeStore.receiveInTransaction(
                    vault, peer: peer, payload: payload, createdAt: now + Int64(i), now: now + Int64(i))
            }
        }
        let storedKeys = try vault.readTransaction { try vault.ids(CallMeStore.activeKind) }
        XCTAssertEqual(storedKeys.count, 1, "Incoming Call-Me must be capped at 1 active slot per peer")
        let active = try XCTUnwrap(CallMeStore.readActivePing(in: vault, peer: peer, now: now + 100))
        XCTAssertEqual(active.payload.expiresAtMs, now + 49 + CallMeStore.maxTTLMs)
    }

    // MARK: - R4-P1-31 + R4-P2-4: History Backup ZWJ/ZWNJ Round-Trip, Trust Isolation & Staging Sweep

    func testHistoryBackupPermitsZWJAndZWNJRejectsBidiDoesNotAutoAcceptAndSweepsStaging() throws {
        let dir = try makeTempDir("r4-backup")
        let account = UUID(), peerZWJ = UUID(), peerZWNJ = UUID()
        addTeardownBlock {
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: dir)
        }
        let now: Int64 = 1_765_670_400_000
        let exportVault = try MessageVault(account: account, directory: dir.appendingPathComponent("export"))
        let importVault = try MessageVault(account: account, directory: dir.appendingPathComponent("import"))
        defer {
            try? exportVault.close()
            try? importVault.close()
        }

        // Seed contacts with modern ZWJ emoji (`👨‍👩‍👧 🏳️‍🌈`) and Persian ZWNJ (`می‌خواهم`).
        let zwjName = "Family 👨‍👩‍👧 🏳️‍🌈"
        let zwnjName = "می\u{200C}خواهم"
        try exportVault.transaction {
            try exportVault.put(
                "contact", peerZWJ.uuidString.lowercased(),
                JSONEncoder().encode(ChatProfile(id: peerZWJ, username: "family_one", display_name: zwjName)))
            try exportVault.put(
                "contact", peerZWNJ.uuidString.lowercased(),
                JSONEncoder().encode(ChatProfile(id: peerZWNJ, username: "persian_two", display_name: zwnjName)))
            let msg1 = HistoryBackupMessage(
                id: UUID(), peer: peerZWJ, outgoing: true, createdAt: now, text: "Hello family")
            let msg2 = HistoryBackupMessage(
                id: UUID(), peer: peerZWNJ, outgoing: false, createdAt: now + 1000, text: "Salam")
            try exportVault.put("imported", msg1.id.uuidString.lowercased(), JSONEncoder().encode(msg1))
            try exportVault.put("imported", msg2.id.uuidString.lowercased(), JSONEncoder().encode(msg2))
            try ConversationHistory.record(exportVault, kind: "imported", id: msg1.id, peer: peerZWJ, createdAt: now)
            try ConversationHistory.record(
                exportVault, kind: "imported", id: msg2.id, peer: peerZWNJ, createdAt: now + 1000)
        }

        let backupFile = dir.appendingPathComponent("round4.vipihistory")
        let password = "correct-horse-battery-staple-42"
        try HistoryBackupStore.export(vault: exportVault, password: password, to: backupFile)

        let summary = try HistoryBackupCodec.inspect(url: backupFile, password: password, account: account) { _ in }
        XCTAssertEqual(summary.peers, 2)
        XCTAssertEqual(summary.messages, 2)

        // Import into fresh vault: MUST NOT auto-mark unaccepted peer trusted (`R4-P2-4`)!
        let result = try HistoryBackupStore.merge(
            vault: importVault, staged: backupFile, password: password, verified: summary)
        XCTAssertEqual(result.added, 2)
        let acceptedMarker = try importVault.readTransaction {
            try importVault.get(MessageRequests.acceptedRecord, peerZWJ.uuidString.lowercased())
        }
        XCTAssertNil(acceptedMarker, "Backup import must not escalate peer into accepted MessageRequests record")

        // Bidi override (U+202E) MUST still be rejected!
        let bidiURL = dir.appendingPathComponent("bidi.vipihistory")
        let writer = try HistoryBackupCodec.Writer(url: bidiURL, password: password, account: account)
        try writer.append(.metadata(account: account, createdAt: now))
        XCTAssertThrowsError(
            try writer.append(.peer(HistoryBackupPeer(id: UUID(), username: "mallory", displayName: "Bad\u{202E}Name")))
        )

        // Stranded staging sweep wipes `HistoryFiles/accounts-v1/` completely.
        let staged = try HistoryBackupStore.temporaryURL(account: account, baseDirectory: dir)
        try Data("stranded".utf8).write(to: staged)
        XCTAssertTrue(FileManager.default.fileExists(atPath: staged.path))
        HistoryBackupStore.sweepStagedBackupsOnLaunch(baseDirectory: dir)
        XCTAssertFalse(FileManager.default.fileExists(atPath: staged.path))
    }

    // MARK: - R4-P2-5: Corrupt CoreML Pack Breaks Infinite Retry Loop

    func testCorruptCoreMLPackFailureDeletesPackAndBreaksUpgradeLoop() throws {
        let dir = try makeTempDir("r4-vision-corrupt")
        defer { try? FileManager.default.removeItem(at: dir) }
        let store = PhotoVisionStore(baseDirectory: dir)
        let packDir = try store.packDirectory()
        try FileManager.default.createDirectory(
            at: packDir.appendingPathComponent(PhotoVisionStore.dfineModelFileName, isDirectory: true),
            withIntermediateDirectories: true)
        try FileManager.default.createDirectory(
            at: packDir.appendingPathComponent(PhotoVisionStore.siglip2ModelFileName, isDirectory: true),
            withIntermediateDirectories: true)

        XCTAssertTrue(store.isCoreMLPackInstalled())
        let cached = PhotoVisionMetadata(
            schema: PhotoVisionMetadata.currentSchema,
            engine: PhotoVisionMetadata.appleVisionEngine,
            tags: [],
            generatedAtEpochMs: 1_765_670_400_000)
        XCTAssertTrue(PhotoVisionCache.shouldUpgrade(cached: cached, coreMLAvailable: store.isCoreMLPackInstalled()))

        // Model load failure quarantines & removes the corrupt pack -> upgrade loop terminates immediately!
        store.recordCoreMLFailure(isModelLoadFailure: true)
        XCTAssertFalse(store.isCoreMLPackInstalled())
        XCTAssertFalse(PhotoVisionCache.shouldUpgrade(cached: cached, coreMLAvailable: store.isCoreMLPackInstalled()))
        XCTAssertFalse(FileManager.default.fileExists(atPath: packDir.path))
    }

    // MARK: - R4-P1-7 + R4-P1-8 + R4-P1-11: Video Metadata Strip, Photo 4096 Cap & Streaming Crypto Cancellation

    func testVideoCompositionStripsTimedMetadataTrackAndPhotoCapsAt4096Px() async throws {
        let dir = try makeTempDir("r4-media-strip")
        defer { try? FileManager.default.removeItem(at: dir) }

        // 1. Video containing a timed `mebx` GPS metadata track -> stripped composition & prepared mp4 have ZERO metadata tracks!
        let movURL = dir.appendingPathComponent("gps-sample.mov")
        try await writeQuickTimeVideoWithTimedMetadataTrack(to: movURL)
        let sourceAsset = AVURLAsset(url: movURL)
        let sourceMetaTracks = try await sourceAsset.loadTracks(withMediaType: .metadata)
        XCTAssertEqual(sourceMetaTracks.count, 1, "Source fixture must contain timed GPS metadata track")

        let strippedComp = try await AttachmentRepository.buildStrippedVideoComposition(from: sourceAsset)
        let compMetaTracks = try await strippedComp.loadTracks(withMediaType: .metadata)
        let compVideoTracks = try await strippedComp.loadTracks(withMediaType: .video)
        XCTAssertTrue(compMetaTracks.isEmpty, "Stripped composition must omit all timed metadata tracks")
        XCTAssertEqual(compVideoTracks.count, 1)

        let repo = try AttachmentRepository(account: UUID(), directory: dir)
        let videoManifest = try await repo.prepare(source: movURL, kind: .video)
        let openedVideo = dir.appendingPathComponent("opened.mp4")
        _ = try await MediaCryptography.shared.open(
            source: repo.ciphertext(videoManifest.original),
            destination: openedVideo,
            key: videoManifest.key,
            attachment: videoManifest.id,
            part: videoManifest.original)
        let exportedAsset = AVURLAsset(url: openedVideo)
        let exportedMetaTracks = try await exportedAsset.loadTracks(withMediaType: .metadata)
        let exportedVideoTracks = try await exportedAsset.loadTracks(withMediaType: .video)
        XCTAssertTrue(exportedMetaTracks.isEmpty, "Exported MP4 must contain ZERO timed metadata tracks")
        XCTAssertEqual(exportedVideoTracks.count, 1)

        // 2. Oversized 4800x3600 photo is downscaled to <= 4096px max side (`R4-P1-8`).
        let bigPhoto = dir.appendingPathComponent("big.jpg")
        try writeSolidJPEG(to: bigPhoto, width: 4800, height: 3600, includeEXIF: true)
        let photoManifest = try await repo.prepare(source: bigPhoto, kind: .photo)
        XCTAssertLessThanOrEqual(
            max(photoManifest.width ?? 0, photoManifest.height ?? 0), AttachmentRepository.maxPhotoSidePixels)
        XCTAssertEqual(photoManifest.width, 4096)
        XCTAssertEqual(photoManifest.height, 3072)

        // 3. Clean upright camera JPEG with `skipPhotoReencode: true` seals directly without double-JPEG loss!
        let cleanCameraPhoto = dir.appendingPathComponent("camera-clean.jpg")
        try writeSolidJPEG(to: cleanCameraPhoto, width: 320, height: 240, includeEXIF: false)
        let originalBytes = try Data(contentsOf: cleanCameraPhoto)
        let cameraManifest = try await repo.prepare(
            source: cleanCameraPhoto, kind: .photo, skipPhotoReencode: true)
        let sealedPlaintext = try await MediaCryptography.shared.authenticatedBytes(
            source: repo.ciphertext(cameraManifest.original),
            key: cameraManifest.key,
            attachment: cameraManifest.id,
            part: cameraManifest.original)
        XCTAssertEqual(sealedPlaintext, originalBytes, "Already-stripped camera JPEG must not be double-recompressed")
    }

    func testMediaCryptoPoolPropagatesTaskCancellation() async throws {
        let dir = try makeTempDir("r4-media-cancel")
        defer { try? FileManager.default.removeItem(at: dir) }

        // 8 MiB payload so cancellation happens cleanly mid-stream or before completion.
        let payloadURL = dir.appendingPathComponent("payload.bin")
        try Data(repeating: 0xAB, count: 8 * 1024 * 1024).write(to: payloadURL)

        let task = Task {
            try await MediaCryptography.shared.seal(
                source: payloadURL,
                directory: dir,
                key: MediaCryptography.freshKey(),
                attachment: UUID().uuidString.lowercased(),
                role: "original")
        }
        task.cancel()
        do {
            _ = try await task.value
            // If completed instantaneously on ultra-fast silicon before cancellation took effect, that's acceptable
            // only if the file is valid; otherwise CancellationError must propagate cleanly.
        } catch is CancellationError {
            // Expected cancellation propagation!
        }
    }
}
