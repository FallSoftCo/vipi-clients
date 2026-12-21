import AVFoundation
import CoreGraphics
import CryptoKit
import Foundation
import ImageIO
import PushKit
import UniformTypeIdentifiers
import VipiCore
import WebKit
import XCTest

@testable import Vipi

@MainActor
final class AuditRound3HardeningTests: XCTestCase {

    // MARK: - Helpers

    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("\(prefix)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir
    }

    private func writeJpegWithExifAndGps(to url: URL, width: Int = 96, height: Int = 72) throws {
        guard
            let ctx = CGContext(
                data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: 0,
                space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue)
        else { throw MediaCryptography.Failure.invalidFile }
        ctx.setFillColor(red: 0.2, green: 0.5, blue: 0.8, alpha: 1.0)
        ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
        guard let cg = ctx.makeImage(),
            let dest = CGImageDestinationCreateWithURL(url as CFURL, UTType.jpeg.identifier as CFString, 1, nil)
        else { throw MediaCryptography.Failure.invalidFile }
        let props: [CFString: Any] = [
            kCGImageDestinationLossyCompressionQuality: 0.9,
            kCGImagePropertyOrientation: 6,  // 90 deg CW rotation -> upright becomes 72x96
            kCGImagePropertyGPSDictionary: [
                kCGImagePropertyGPSLatitude: 37.7749,
                kCGImagePropertyGPSLatitudeRef: "N",
                kCGImagePropertyGPSLongitude: 122.4194,
                kCGImagePropertyGPSLongitudeRef: "W"
            ],
            kCGImagePropertyExifDictionary: [
                kCGImagePropertyExifUserComment: "Sensitive Home Address"
            ],
            kCGImagePropertyTIFFDictionary: [
                kCGImagePropertyTIFFMake: "Apple",
                kCGImagePropertyTIFFModel: "iPhone SE"
            ]
        ]
        CGImageDestinationAddImage(dest, cg, props as CFDictionary)
        guard CGImageDestinationFinalize(dest) else { throw MediaCryptography.Failure.invalidFile }
    }

    // MARK: - C-P1-6 + A-P2-6: 64 KiB Streaming MediaCryptography Wire Compatibility & UTF-16 Filename Cap

    func testStreamingMediaCryptographyMultiChunkWireCompatibleWithCryptoKit() async throws {
        let dir = try makeTempDir("vipi-stream-gcm")
        defer { try? FileManager.default.removeItem(at: dir) }

        // 300 KiB payload spanning ~5 streaming 64 KiB chunks + non-aligned tail.
        let payloadCount = 300 * 1024 + 137
        var original = Data(count: payloadCount)
        for i in 0..<payloadCount {
            original[i] = UInt8((i &* 31 &+ 17) & 0xFF)
        }
        let plainURL = dir.appendingPathComponent("input.bin")
        try original.write(to: plainURL)

        let key = MediaCryptography.freshKey()
        let attachmentID = UUID().uuidString.lowercased()
        let (part, cipherURL) = try await MediaCryptography.shared.seal(
            source: plainURL, directory: dir, key: key, attachment: attachmentID, role: "original")

        XCTAssertEqual(part.plaintextBytes, payloadCount)
        XCTAssertEqual(part.ciphertextBytes, payloadCount + 28)

        // Prove exact wire compatibility with CryptoKit AES.GCM.SealedBox(combined:) & AAD.
        let combined = try Data(contentsOf: cipherURL)
        let aad = Data("vipi-attachment-v1\0\(attachmentID)\0original".utf8)
        let cryptoKitPlain = try AES.GCM.open(
            AES.GCM.SealedBox(combined: combined),
            using: SymmetricKey(data: key),
            authenticating: aad)
        XCTAssertEqual(cryptoKitPlain, original)

        // Streaming open() + authenticatedBytes() round-trip cleanly.
        let openedURL = dir.appendingPathComponent("opened.bin")
        _ = try await MediaCryptography.shared.open(
            source: cipherURL, destination: openedURL, key: key, attachment: attachmentID, part: part)
        XCTAssertEqual(try Data(contentsOf: openedURL), original)
        let memBytes = try await MediaCryptography.shared.authenticatedBytes(
            source: cipherURL, key: key, attachment: attachmentID, part: part)
        XCTAssertEqual(memBytes, original)

        // Tampered byte in the middle chunk must reject without publishing plaintext.
        var tampered = combined
        tampered[150_000] ^= 0x01
        let tamperedURL = dir.appendingPathComponent("tampered.ciphertext")
        try tampered.write(to: tamperedURL)
        let mustNotExist = dir.appendingPathComponent("must-not-exist.bin")
        do {
            _ = try await MediaCryptography.shared.open(
                source: tamperedURL, destination: mustNotExist, key: key, attachment: attachmentID, part: part)
            XCTFail("Tampered ciphertext must fail authentication")
        } catch {
            XCTAssertFalse(FileManager.default.fileExists(atPath: mustNotExist.path))
        }

        // UTF-16 filename bound (A-P2-6): 128 supplementary emoji = 128 Characters but 256 UTF-16 code units -> MUST reject.
        let emoji256UTF16 = String(repeating: "😀", count: 128)
        XCTAssertEqual(emoji256UTF16.count, 128)
        XCTAssertEqual(emoji256UTF16.utf16.count, 256)
        let tooLongManifest = AttachmentManifest(
            version: 1, id: attachmentID, kind: .photo, key: key, original: part, thumbnail: nil,
            filename: emoji256UTF16, contentType: "image/jpeg", width: 10, height: 10, durationMillis: nil)
        XCTAssertThrowsError(try tooLongManifest.validate())

        let valid254UTF16 = String(repeating: "😀", count: 127)
        let validManifest = AttachmentManifest(
            version: 1, id: attachmentID, kind: .photo, key: key, original: part, thumbnail: nil,
            filename: valid254UTF16, contentType: "image/jpeg", width: 10, height: 10, durationMillis: nil)
        XCTAssertNoThrow(try validManifest.validate())
    }

    // MARK: - C-P0-1 + C-P1-5 + C-P1-6: EXIF/GPS Stripping, Staging Sweep & Photo-Only Thumbnail Fallback

    func testAttachmentPrepareStripsExifGpsBakesOrientationAndSweepsStaging() async throws {
        let dir = try makeTempDir("vipi-exif-strip")
        defer { try? FileManager.default.removeItem(at: dir) }

        let source = dir.appendingPathComponent("IMG_PRIVATE_HOME_1234.jpg")
        try writeJpegWithExifAndGps(to: source, width: 96, height: 72)

        let repo = try AttachmentRepository(account: UUID(), directory: dir)
        let manifest = try await repo.prepare(source: source, kind: .photo)
        XCTAssertEqual(manifest.filename, "photo.jpg")
        XCTAssertEqual(manifest.width, 72, "EXIF orientation 6 (90 deg CW) must be baked into upright 72x96 pixels")
        XCTAssertEqual(manifest.height, 96)

        let clear = dir.appendingPathComponent("decrypted-stripped.jpg")
        _ = try await MediaCryptography.shared.open(
            source: repo.ciphertext(manifest.original),
            destination: clear,
            key: manifest.key,
            attachment: manifest.id,
            part: manifest.original)
        let decoded = try XCTUnwrap(CGImageSourceCreateWithURL(clear as CFURL, nil))
        let props = try XCTUnwrap(CGImageSourceCopyPropertiesAtIndex(decoded, 0, nil) as? [CFString: Any])
        XCTAssertNil(props[kCGImagePropertyGPSDictionary], "GPS coordinates must be completely stripped")
        XCTAssertNil(props[kCGImagePropertyTIFFDictionary], "Camera make/model TIFF metadata must be stripped")
        XCTAssertEqual((props[kCGImagePropertyPixelWidth] as? NSNumber)?.intValue, 72)
        XCTAssertEqual((props[kCGImagePropertyPixelHeight] as? NSNumber)?.intValue, 96)

        // Staging directory sweep must wipe ALL extensions including .heif / .dng / .avif wholesale.
        let staging = try AttachmentRepository.mediaStagingDirectory(in: dir)
        for ext in ["heif", "dng", "avif", "3gp"] {
            let file = staging.appendingPathComponent("\(UUID().uuidString).\(ext)")
            try Data("temp".utf8).write(to: file)
            XCTAssertTrue(FileManager.default.fileExists(atPath: file.path))
        }
        AttachmentRepository.sweepTemporaryFiles(in: dir)
        XCTAssertFalse(FileManager.default.fileExists(atPath: staging.path))

        // Video manifest without thumbnail must NEVER decrypt `original` in cachedThumbnailImage.
        let videoManifest = AttachmentManifest(
            version: 1, id: manifest.id, kind: .video, key: manifest.key,
            original: manifest.original, thumbnail: nil,
            filename: "video.mp4", contentType: "video/mp4", width: 72, height: 96, durationMillis: 1000)
        let videoThumb = await repo.cachedThumbnailImage(videoManifest)
        XCTAssertNil(videoThumb, "Video cachedThumbnailImage must not fall back to decrypting original bytes")
    }

    // MARK: - B-P0-2: PushKit Synchronous CallKit Invariant

    private final class RecordingCallKit: CallKitManaging {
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

        func reportIncomingCallSynchronously(
            callUUID: UUID, peerDisplayName: String, peerHandle: String,
            completion: @escaping @Sendable (Error?) -> Void
        ) {
            reportedIncomingUUIDs.append(callUUID)
            completion(nil)
        }
        func updateIncomingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
            updatedCalls.append((callUUID, peerDisplayName, peerHandle))
        }
        func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {}
        func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) {
            completion(nil)
        }
        func reportOutgoingCallConnecting(callUUID: UUID) {}
        func reportOutgoingCallConnected(callUUID: UUID) {}
        func reportCallEnded(callUUID: UUID, reason: CallHangupReason) {
            endedCalls.append((callUUID, reason))
        }
        func requestEndCall(callUUID: UUID) {}
        func requestSetMuted(callUUID: UUID, muted: Bool) {}
    }

    func testPushKitReportsCallSynchronouslyBeforeReturnAndUpdatesOrEndsCleanly() async throws {
        let validTicket = String(repeating: "t", count: 100)
        let resolvedCallID = UUID()

        // 1. Valid offer -> synchronous report BEFORE return, then async caller name update.
        let callKitValid = RecordingCallKit()
        let bridgeValid = PushKitBridge(
            callKit: callKitValid,
            headlessOfferFetcher: { _ in
                PushKitBridge.HeadlessVoipOffer(callID: resolvedCallID, peerName: "Sofia", peerHandle: "sofia")
            })
        let doneValid = expectation(description: "valid push completion")
        let uuidValid = bridgeValid.handleIncomingVoipPush(
            payloadDictionary: ["vipi": ["t": validTicket]],
            type: .voIP,
            completion: { doneValid.fulfill() }
        )
        // CRITICAL: MUST already be reported synchronously BEFORE handleIncomingVoipPush returned!
        XCTAssertNotNil(uuidValid)
        XCTAssertEqual(callKitValid.reportedIncomingUUIDs, [try XCTUnwrap(uuidValid)])
        await fulfillment(of: [doneValid], timeout: 2.0)
        XCTAssertEqual(callKitValid.updatedCalls.count, 1)
        XCTAssertEqual(callKitValid.updatedCalls.first?.1, "Sofia")
        XCTAssertTrue(callKitValid.endedCalls.isEmpty)

        // 2. Stale/cancelled/blocked offer (nil) -> still reported synchronously, then ended cleanly!
        let callKitStale = RecordingCallKit()
        let bridgeStale = PushKitBridge(callKit: callKitStale, headlessOfferFetcher: { _ in nil })
        let doneStale = expectation(description: "stale push completion")
        let uuidStale = bridgeStale.handleIncomingVoipPush(
            payloadDictionary: ["vipi": ["t": validTicket]],
            type: .voIP,
            completion: { doneStale.fulfill() }
        )
        XCTAssertEqual(callKitStale.reportedIncomingUUIDs, [try XCTUnwrap(uuidStale)])
        await fulfillment(of: [doneStale], timeout: 2.0)
        XCTAssertEqual(callKitStale.endedCalls.count, 1)
        XCTAssertEqual(callKitStale.endedCalls.first?.0, uuidStale)
    }

    // MARK: - B-P0-3 + A-P1-1 + A-P1-5: Vault Checkpoint/Suspend, Large-Group TOFU & Control Quarantine

    func testVaultCheckpointSuspendAndLargeGroupTofuAndControlQuarantine() throws {
        let dir = try makeTempDir("vipi-vault-r3")
        defer { try? FileManager.default.removeItem(at: dir) }
        let account = UUID()
        let vault = try MessageVault(account: account, directory: dir)

        // 1. Write, checkpointAndSuspend() closes handle, subsequent read lazily reopens cleanly.
        try vault.transaction {
            try vault.put("probe", "k1", Data("hello".utf8))
        }
        try vault.checkpointAndSuspend()
        let reopened = try vault.readTransaction { try vault.get("probe", "k1") }
        XCTAssertEqual(reopened, Data("hello".utf8))

        // 2. Large-group TOFU guard blocks auto-accept for any peer with 1:1 thread or identity-change lock.
        let stranger = UUID()
        let directPeer = UUID()
        let lockedPeer = UUID()
        try vault.transaction {
            try vault.put("thread", directPeer.uuidString.lowercased(), Data("1".utf8))
            try vault.put("identity-change", lockedPeer.uuidString.lowercased(), Data("1".utf8))
        }
        try vault.readTransaction {
            XCTAssertTrue(try SignalKeys.canAutoAcceptLargeGroupIdentityChangeInTransaction(vault, peer: stranger))
            XCTAssertFalse(try SignalKeys.canAutoAcceptLargeGroupIdentityChangeInTransaction(vault, peer: directPeer))
            XCTAssertFalse(try SignalKeys.canAutoAcceptLargeGroupIdentityChangeInTransaction(vault, peer: lockedPeer))
        }

        // 3. Seq-keyed quarantine protects kind=="control" across >100 message flood & reports earliest gap.
        let core = try MessagingCore(vault: vault)
        let sk = GroupsV2SenderKeys(vault: vault, core: core)
        let gid = UUID()
        let sender = UUID()
        let senderDevice = UUID()
        let controlMsgID = UUID()
        try sk.quarantineBroadcast(
            GroupV2QuarantinedBroadcast(
                group_id: gid, seq: 5, message_id: controlMsgID, sender_id: sender,
                sender_device_id: senderDevice, epoch: 1, kind: "control", cipher_type: 7,
                ciphertext: Data([1, 2, 3]), attachment_ids: [], silent: true,
                created_at: "2026-12-16T00:00:00Z", expires_at: "2026-12-23T00:00:00Z",
                quarantined_at_ms: 1_000))
        for seq in 6...(6 + GroupsV2SenderKeys.maxQuarantinedPerGroup + 25) {
            try sk.quarantineBroadcast(
                GroupV2QuarantinedBroadcast(
                    group_id: gid, seq: seq, message_id: UUID(), sender_id: sender,
                    sender_device_id: senderDevice, epoch: 1, kind: "message", cipher_type: 7,
                    ciphertext: Data([4, 5, 6]), attachment_ids: [], silent: false,
                    created_at: "2026-12-16T00:00:00Z", expires_at: "2026-12-23T00:00:00Z",
                    quarantined_at_ms: Int64(seq * 1000)))
        }
        XCTAssertEqual(try sk.minUnresolvedControlSeq(groupID: gid), 5)
        let quarantined = try sk.quarantinedBroadcasts(groupID: gid)
        XCTAssertTrue(
            quarantined.contains(where: { $0.message_id == controlMsgID && $0.kind == "control" }),
            "Control entry must never be evicted by message flood")
        XCTAssertEqual(quarantined.filter { $0.kind == "message" }.count, GroupsV2SenderKeys.maxQuarantinedPerGroup)
    }

    // MARK: - B-P1-4: AudioSessionCoordinator Priority

    func testAudioSessionCoordinatorSuppressesNonCallAudioDuringCall() {
        final class DummyOwner {}
        let owner = DummyOwner()
        AudioSessionCoordinator.endCall(owner: owner)
        XCTAssertFalse(AudioSessionCoordinator.isCallActive)
        XCTAssertTrue(AudioSessionCoordinator.canStartNonCallAudio())
        XCTAssertFalse(AudioSessionCoordinator.isCallActiveAtomic)

        AudioSessionCoordinator.beginCall(owner: owner)
        XCTAssertTrue(AudioSessionCoordinator.isCallActive)
        XCTAssertFalse(AudioSessionCoordinator.canStartNonCallAudio())
        XCTAssertTrue(AudioSessionCoordinator.isCallActiveAtomic)

        AudioSessionCoordinator.endCall(owner: owner)
        XCTAssertFalse(AudioSessionCoordinator.isCallActive)
        XCTAssertTrue(AudioSessionCoordinator.canStartNonCallAudio())
        XCTAssertFalse(AudioSessionCoordinator.isCallActiveAtomic)

        // If a call owner deallocates without calling endCall, coordinator MUST auto-release.
        var transient: DummyOwner? = DummyOwner()
        AudioSessionCoordinator.beginCall(owner: transient!)
        XCTAssertTrue(AudioSessionCoordinator.isCallActive)
        transient = nil
        XCTAssertFalse(AudioSessionCoordinator.isCallActive)
        XCTAssertTrue(AudioSessionCoordinator.canStartNonCallAudio())
        XCTAssertFalse(AudioSessionCoordinator.isCallActiveAtomic)
    }

    // MARK: - C-P1-1 + C-P1-3 + C-P3-2: Immersion Browser Isolation, RequestId & Live Rules Compile

    func testImmersionBrowserStrictRequestIdAndLiveContentRulesV5() async throws {
        let speech = SpeechPlayback()
        defer { speech.close() }
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            nativeTranslation: { text, _ in "tr:\(text)" })
        let model = ImmersionBrowserModel(
            initialURL: URL(string: "https://example.org")!,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .fullMessages)
        defer { model.teardown() }

        // Empty or unsolicited readerArticle MUST be ignored.
        var outbound: [String] = []
        model.handlePageFinished(url: URL(string: "https://example.org")!, title: "News", canGoBack: false) {
            outbound.append($0)
        }
        let emptyIdArticle = BrowserReaderArticle(
            requestId: "", title: "Spoof", byline: "", siteName: "evil",
            url: "https://example.org", isReaderable: true,
            paragraphs: [BrowserReaderParagraph(id: "p1", text: "Spoofed body")])
        model.handleInbound(.readerArticle(emptyIdArticle)) { outbound.append($0) }
        XCTAssertFalse(model.isShowingReader, "Empty requestId readerArticle must be dropped")

        // Unsolicited speechText MUST be ignored.
        model.selectMode(.shallow) { outbound.append($0) }
        model.handleInbound(
            .speechText(
                requestId: "forged-id", text: "\(ImmersionBrowserModel.shallowSpanDelimiter)café", segmentCount: 1)
        ) { _ in }
        XCTAssertFalse(model.isSpeaking)

        // Expanded v5 Content Blocker rules must compile cleanly in real WebKit DFA.
        XCTAssertTrue(ImmersionBrowserContentRules.urlFilterPatterns.contains("^http://"))
        XCTAssertTrue(ImmersionBrowserContentRules.urlFilterPatterns.contains("^ws://"))
        let store = try XCTUnwrap(WKContentRuleListStore.default())
        let compiled = try await store.compileContentRuleList(
            forIdentifier: "co.fallsoft.vipi.test-r3-rules-v5",
            encodedContentRuleList: ImmersionBrowserContentRules.rulesJSON)
        XCTAssertNotNil(compiled)
        try? await store.removeContentRuleList(forIdentifier: "co.fallsoft.vipi.test-r3-rules-v5")
    }

    // MARK: - E-P0-2 + E-P1-3 + E-P1-4: Invite URLs & Immersion Bidi

    func testInvitationContinuationTrackingParamsCustomJoinSchemeAndBidi() throws {
        let token = String(repeating: "A", count: 43)
        let friendURLs = [
            "https://api.mambovipi.app/invite/join/\(token)?fbclid=IwAR12345",
            "HTTPS://API.MAMBOVIPI.APP/invite/join/\(token)/?igsh=abc&utm_source=ig#top",
            "co.fallsoft.vipi://invite/join/\(token)",
            "co.fallsoft.vipi://invite/join/\(token)/?utm_medium=dm"
        ]
        for raw in friendURLs {
            XCTAssertEqual(InvitationContinuation.token(in: try XCTUnwrap(URL(string: raw))), token, raw)
        }
        let groupURLs = [
            "https://api.mambovipi.app/invite/group/\(token)?fbclid=xyz",
            "HTTPS://API.MAMBOVIPI.APP/invite/group/\(token)/#frag",
            "co.fallsoft.vipi://invite/group/\(token)?utm_campaign=chat"
        ]
        for raw in groupURLs {
            XCTAssertEqual(InvitationContinuation.groupToken(in: try XCTUnwrap(URL(string: raw))), token, raw)
        }

        // Malformed /invite/* URL sets a recoverable notice instead of silent drop.
        let suite = "vipi-r3-invite-\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let state = AppState(defaults: defaults)
        XCTAssertTrue(state.acceptInvitation(try XCTUnwrap(URL(string: "https://api.mambovipi.app/invite/join/short"))))
        XCTAssertNotNil(state.invitations.notice)

        // ImmersionBidi isolates & base direction.
        XCTAssertEqual(ImmersionBidi.baseWritingDirection(for: "en"), .leftToRight)
        XCTAssertEqual(ImmersionBidi.baseWritingDirection(for: "ar-EG"), .rightToLeft)
        XCTAssertEqual(ImmersionBidi.baseWritingDirection(for: "he"), .rightToLeft)
        let isolated = ImmersionBidi.isolate("غداً")
        XCTAssertEqual(isolated, "\u{2068}غداً\u{2069}")
        XCTAssertEqual(ImmersionBidi.stripIsolates(isolated), "غداً")
    }

    // MARK: - F-P1-2 + F-P2-2 + F-P2-3 + F-P3-1: Pronunciation Tokenizer, Notices & Metadata Persistence

    func testPronunciationTokenizerTraditionalChineseAndColdStartNoticesAndTemplatePersistence() throws {
        XCTAssertEqual(PronunciationTokenizer.nlLanguage(forRawLanguage: "zh-TW", baseLang: "zh"), .traditionalChinese)
        XCTAssertEqual(PronunciationTokenizer.nlLanguage(forRawLanguage: "zh-HK", baseLang: "zh"), .traditionalChinese)
        XCTAssertEqual(
            PronunciationTokenizer.nlLanguage(forRawLanguage: "zh-Hant", baseLang: "zh"), .traditionalChinese)
        XCTAssertEqual(PronunciationTokenizer.nlLanguage(forRawLanguage: "zh-CN", baseLang: "zh"), .simplifiedChinese)

        XCTAssertEqual(NativePronunciationStore.defaultBucketCount, 64)
        XCTAssertEqual(PronunciationCdnClient.maxCorePackBytes, PronunciationCatalogParser.maxCorePackBytes)

        let dir = try makeTempDir("vipi-pron-meta")
        defer { try? FileManager.default.removeItem(at: dir) }
        let coreDir = dir.appendingPathComponent("core", isDirectory: true)
        let bucketDir = dir.appendingPathComponent("buckets", isDirectory: true)
        let storage = NativePronunciationStorage(corePacksDirectory: coreDir, bucketCacheDirectory: bucketDir)
        storage.recordCorePackMetadata(
            language: "es",
            sha256: String(repeating: "a", count: 64),
            packRevision: 2,
            bucketCount: 128,
            urlTemplate: "v1/es/b-r2/{bucket_hex}.vpack")

        // Cold restart: fresh storage instance MUST read persisted urlTemplate & revision.
        let reloaded = NativePronunciationStorage(corePacksDirectory: coreDir, bucketCacheDirectory: bucketDir)
        XCTAssertEqual(reloaded.bucketUrlTemplate(for: "es"), "v1/es/b-r2/{bucket_hex}.vpack")
        XCTAssertEqual(reloaded.installedCorePackRevision(for: "es"), 2)
        XCTAssertEqual(reloaded.bucketCount(for: "es"), 128)

        // Cold-start notice link resolution works even when cachedCatalog == nil.
        let suite = "vipi-r3-pron-\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = NativePronunciationStore(storage: reloaded, defaults: defaults)
        XCTAssertFalse(store.hasCachedCatalog)
        XCTAssertEqual(store.resolvedBucketRelativePath(language: "es", bucketHex: "0a"), "v1/es/b-r2/0a.vpack")
    }
}
