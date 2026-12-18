import AVFoundation
import CoreGraphics
import CryptoKit
import Foundation
import ImageIO
import PushKit
import UIKit
import UniformTypeIdentifiers
import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class Rc2IosRegressionTests: XCTestCase {
    private func makeTempDir(_ prefix: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(
            "\(prefix)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: dir) }
        return dir
    }

    private func makeImageData(width: Int, height: Int, utType: UTType) throws -> Data {
        var pixels = Data(count: width * height * 4)
        for idx in 0..<(width * height) {
            pixels[idx * 4] = UInt8((idx * 17) & 0xFF)
            pixels[idx * 4 + 1] = UInt8((idx * 31) & 0xFF)
            pixels[idx * 4 + 2] = UInt8((idx * 53) & 0xFF)
            pixels[idx * 4 + 3] = 255
        }
        let provider = try XCTUnwrap(CGDataProvider(data: pixels as CFData))
        let cgImage = try XCTUnwrap(
            CGImage(
                width: width, height: height, bitsPerComponent: 8, bitsPerPixel: 32,
                bytesPerRow: width * 4, space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent))
        let output = NSMutableData()
        let dest = try XCTUnwrap(
            CGImageDestinationCreateWithData(output as CFMutableData, utType.identifier as CFString, 1, nil))
        CGImageDestinationAddImage(dest, cgImage, nil)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        return output as Data
    }

    // MARK: - 1. P0: CheckedContinuation Double-Resume SIGTRAP Prevention

    func testNativeEventSocketOneShotPingHandlesDoubleCallbackWithoutTrapping() async throws {
        enum PingError: Error, Equatable { case goingAway }
        do {
            try await NativeEventSocket.performOneShotPing { completion in
                // Simulate Apple CFNetwork invoking sendPing completion handler twice on cancel().
                DispatchQueue.global(qos: .userInitiated).async {
                    DispatchQueue.concurrentPerform(iterations: 8) { idx in
                        completion(idx.isMultiple(of: 2) ? PingError.goingAway : nil)
                    }
                }
            }
        } catch let error as PingError {
            XCTAssertEqual(error, .goingAway)
        }
    }

    func testNativeEventSocketOneShotPingHandlesCancelRaceWithoutTrapping() async {
        let task = Task {
            try await NativeEventSocket.performOneShotPing { completion in
                DispatchQueue.global(qos: .userInitiated).asyncAfter(deadline: .now() + 0.03) {
                    completion(nil)
                    completion(URLError(.cancelled))
                }
            }
        }
        task.cancel()
        do {
            try await task.value
            XCTFail("Cancelled ping should throw CancellationError")
        } catch is CancellationError {
            // Expected clean cancellation.
        } catch {
            XCTFail("Unexpected error: \(error)")
        }
        try? await Task.sleep(for: .milliseconds(60))
    }

    // MARK: - 2. P0: Android->iOS Encrypted PNG & JPEG Photo Open + Inline Thumbnails

    func testEncryptedAndroidPngAndJpegPhotoOpenAndInlineThumbnailFetch() async throws {
        let account = UUID()
        let dir = try makeTempDir("rc2-photo-png-jpeg")
        let repo = try AttachmentRepository(account: account, directory: dir)
        let device = DeviceCredential(id: UUID(), secret: String(repeating: "s", count: 43))

        let pngBytes = try makeImageData(width: 120, height: 80, utType: .png)
        let jpegBytes = try makeImageData(width: 160, height: 100, utType: .jpeg)
        let thumbBytes = try makeImageData(width: 48, height: 32, utType: .jpeg)

        let keyData = MediaCryptography.freshKey()
        let crypto = MediaCryptography.shared
        let stagingDir = dir.appendingPathComponent("cipher-stage", isDirectory: true)
        try FileManager.default.createDirectory(at: stagingDir, withIntermediateDirectories: true)

        // Case A: Android-style compact PNG photo without a separate thumbnail part.
        let pngAttachmentID = UUID().uuidString.lowercased()
        let pngPlainURL = dir.appendingPathComponent("in.png")
        try pngBytes.write(to: pngPlainURL)
        let (pngPart, pngCipherURL) = try await crypto.seal(
            source: pngPlainURL, directory: stagingDir, key: keyData,
            attachment: pngAttachmentID, role: "original")
        let pngManifest = AttachmentManifest(
            version: 1, id: pngAttachmentID, kind: .photo, key: keyData,
            original: pngPart, thumbnail: nil, filename: "photo.png", contentType: "image/png",
            width: 120, height: 80, durationMillis: nil)
        let pngCipherBytes = try Data(contentsOf: pngCipherURL)

        // Case B: Cross-platform JPEG photo WITH separate encrypted thumbnail part.
        let jpgAttachmentID = UUID().uuidString.lowercased()
        let jpgPlainURL = dir.appendingPathComponent("in.jpg")
        let thumbPlainURL = dir.appendingPathComponent("thumb.jpg")
        try jpegBytes.write(to: jpgPlainURL)
        try thumbBytes.write(to: thumbPlainURL)
        let (jpgPart, jpgCipherURL) = try await crypto.seal(
            source: jpgPlainURL, directory: stagingDir, key: keyData,
            attachment: jpgAttachmentID, role: "original")
        let (thumbPart, thumbCipherURL) = try await crypto.seal(
            source: thumbPlainURL, directory: stagingDir, key: keyData,
            attachment: jpgAttachmentID, role: "thumbnail")
        let jpgManifest = AttachmentManifest(
            version: 1, id: jpgAttachmentID, kind: .photo, key: keyData,
            original: jpgPart, thumbnail: thumbPart, filename: "photo.jpg", contentType: "image/jpeg",
            width: 160, height: 100, durationMillis: nil)
        let jpgCipherBytes = try Data(contentsOf: jpgCipherURL)
        let thumbCipherBytes = try Data(contentsOf: thumbCipherURL)

        MockMediaURLProtocol.register(blobs: [
            pngPart.blobID: pngCipherBytes,
            jpgPart.blobID: jpgCipherBytes,
            thumbPart.blobID: thumbCipherBytes
        ])
        defer { MockMediaURLProtocol.reset() }

        let transport = try CiphertextTransport(
            endpoint: URL(string: "https://media.test.invalid")!,
            protocolClasses: [MockMediaURLProtocol.self]
        ) { _ in "test-token" }

        // 1. Inline thumbnail fetch works for BOTH compact PNG (no separate thumb) and JPEG (with thumb).
        let pngThumb = try await repo.loadThumbnailImage(
            pngManifest, bytes: transport, device: device, maxPixelSize: 512)
        XCTAssertEqual(pngThumb?.width, 120)
        XCTAssertEqual(pngThumb?.height, 80)

        let jpgThumb = try await repo.loadThumbnailImage(
            jpgManifest, bytes: transport, device: device, maxPixelSize: 512)
        XCTAssertEqual(jpgThumb?.width, 48)
        XCTAssertEqual(jpgThumb?.height, 32)
        XCTAssertFalse(
            MockMediaURLProtocol.requestedBlobIDs().contains(jpgPart.blobID),
            "Inline thumbnail fetch should download only the small thumbnail, not full original")

        // 2. Full viewPhoto decodes BOTH Android PNG and JPEG reliably.
        let openedPng = try await repo.viewPhoto(pngManifest, bytes: transport, device: device)
        XCTAssertEqual(openedPng.width, 120)
        XCTAssertEqual(openedPng.height, 80)

        let openedJpg = try await repo.viewPhoto(jpgManifest, bytes: transport, device: device)
        XCTAssertEqual(openedJpg.width, 160)
        XCTAssertEqual(openedJpg.height, 100)

        // 3. Subsequent cachedThumbnailImage reads locally with zero network.
        let cachedPng = await repo.cachedThumbnailImage(pngManifest, maxPixelSize: 512)
        XCTAssertEqual(cachedPng?.width, 120)
    }

    // MARK: - 3. P1: Swahili Speech Language-Switch Recovery & "haraka" Synthesis

    func testSpeechPlaybackRePreparesOnLanguageSwitchFromSpanishToSwahili() async throws {
        var preparedLangs: [String] = []
        let playback = SpeechPlayback(
            autoDownloadNeuralVoice: false,
            pairFactory: { source, target, _ in
                preparedLangs.append(target)
                return LanguageStrictStubPair(languages: Set([source, target]))
            }
        )
        defer { playback.close() }

        playback.prepare(source: "es", target: "es", warmups: ["es": "Español"])
        try await waitUntil { playback.state == .ready }
        XCTAssertTrue(playback.supportsTTSVoice(for: [(text: "hola", language: "es")]))
        XCTAssertFalse(playback.supportsTTSVoice(for: [(text: "haraka", language: "sw")]))

        // Switching chat language from Spanish -> Swahili MUST re-prepare instead of returning early!
        playback.prepare(source: "sw", target: "sw", warmups: ["sw": "Kiswahili"])
        try await waitUntil { playback.state == .ready && preparedLangs.contains("sw") }
        XCTAssertEqual(preparedLangs, ["es", "sw"])
        XCTAssertTrue(playback.supportsTTSVoice(for: [(text: "haraka", language: "sw")]))
        XCTAssertTrue(playback.supportsTTSVoice(for: [(text: "haraka", language: "sw-KE")]))

        // Real phonemizer coverage for Swahili word "haraka".
        let clauses = PermissiveIpaPhonemizer.phonemize("haraka", language: "sw")
        XCTAssertFalse(clauses.isEmpty)
        XCTAssertFalse(clauses[0].trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)

        // If sw_CD-lanfrica-medium is installed on this physical device, verify real ONNX synthesis of "haraka".
        if NeuralSpeech.isRuntimeAvailable && NeuralVoiceStore.shared.isInstalled("sw") {
            let rendered = try await NeuralSpeech.shared.render("haraka", language: "sw", to: nil)
            XCTAssertGreaterThan(rendered.milliseconds, 100.0)
            XCTAssertGreaterThan(rendered.pcm?.samples.count ?? 0, 1000)
        }
    }

    // MARK: - 4. P1: 1-Word Bubble ("Hola") Hold Not Hijacked by Reaction Corner

    func testNarrowOneWordBubbleReactionCornerPreservesCenterHoldToReveal() {
        let narrowIncoming = ChatReadingState.BubbleAction(
            id: UUID(), frame: CGRect(x: 16, y: 100, width: 31, height: 44), outgoing: false, trigger: {})
        let narrowOutgoing = ChatReadingState.BubbleAction(
            id: UUID(), frame: CGRect(x: 310, y: 100, width: 31, height: 44), outgoing: true, trigger: {})
        let mediumIncoming = ChatReadingState.BubbleAction(
            id: UUID(), frame: CGRect(x: 16, y: 160, width: 52, height: 44), outgoing: false, trigger: {})
        let wideIncoming = ChatReadingState.BubbleAction(
            id: UUID(), frame: CGRect(x: 16, y: 220, width: 260, height: 72), outgoing: false, trigger: {})

        for rtl in [false, true] {
            for bubble in [narrowIncoming, narrowOutgoing, mediumIncoming, wideIncoming] {
                let center = CGPoint(x: bubble.frame.midX, y: bubble.frame.midY)
                XCTAssertFalse(
                    bubble.isInReactionCorner(center, rtl: rtl),
                    "Center hold on \(bubble.frame.size) bubble (rtl=\(rtl)) must reveal original text, not hijack reactions"
                )
            }
            // Top-outer corner must still trigger reactions intentionally.
            let ltrOuterIncoming = CGPoint(
                x: rtl ? narrowIncoming.frame.minX + 3 : narrowIncoming.frame.maxX - 3,
                y: narrowIncoming.frame.minY + 5)
            XCTAssertTrue(narrowIncoming.isInReactionCorner(ltrOuterIncoming, rtl: rtl))

            let ltrOuterOutgoing = CGPoint(
                x: rtl ? narrowOutgoing.frame.maxX - 3 : narrowOutgoing.frame.minX + 3,
                y: narrowOutgoing.frame.minY + 5)
            XCTAssertTrue(narrowOutgoing.isInReactionCorner(ltrOuterOutgoing, rtl: rtl))
        }
    }

    // MARK: - 5. P1: Group Info Refresh Detail (Join Requests) & Invite Pluralization

    func testGroupInfoRefreshDetailFetchesJoinRequestsAndPluralizesInviteButton() async throws {
        XCTAssertEqual(GroupInviteFormatting.inviteButtonTitle(count: 1), "Invite 1 person")
        XCTAssertEqual(GroupInviteFormatting.inviteButtonTitle(count: 2), "Invite 2 people")
        XCTAssertEqual(GroupInviteFormatting.inviteButtonTitle(count: 0), "Invite 0 people")

        let account = UUID()
        let groupID = UUID()
        let requesterID = UUID()
        let requestID = UUID()
        let dir = try makeTempDir("rc2-group-detail-refresh")
        addTeardownBlock { KeychainStore.delete(account: "messages-" + account.uuidString.lowercased()) }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let core = try MessagingCore(vault: vault)
        let store = GroupsStore(vault: vault)

        let member = GroupMember(
            user_id: account, display_name: "iPhoneSE QA", username: "iphoneqa",
            role: .owner, joined_epoch: 1, device_id: core.device.id)
        let initial = GroupSnapshot(
            id: groupID, title: "Squad", epoch: 1, state: "active", members: [member], invitations: [],
            protocol_version: 2, join_requests: [])
        try vault.transaction {
            try store.saveInTransaction(initial)
            try store.saveActiveIDsInTransaction([groupID])
        }

        // Server still has epoch == 1 (submitting a join request does NOT bump epoch!),
        // but now includes 1 pending join request on /v1/groups/{id}.
        let withJoinRequest = GroupSnapshot(
            id: groupID, title: "Squad", epoch: 1, state: "active", members: [member], invitations: [],
            protocol_version: 2,
            join_requests: [
                GroupJoinRequest(
                    id: requestID, user_id: requesterID, created_at_ms: 1_700_000_000_000,
                    expires_at: "2027-01-01T00:00:00Z", state: "pending")
            ])

        let transport = StubChatTransport()
        transport.handler = { method, path, _, _ in
            if method == "GET", path == "/v1/groups/\(groupID.uuidString.lowercased())" {
                return try JSONEncoder().encode(withJoinRequest)
            }
            if method == "GET", path.hasSuffix("/broadcasts") {
                return Data("{\"messages\":[],\"next_seq\":0}".utf8)
            }
            throw ServiceFailure(status: 404, code: "not_found")
        }

        let session = try GroupsSession(
            account: account,
            api: GroupsAPI(transport: transport, device: core.device),
            store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store),
            preparePeer: { _ in },
            identityReview: { _ in false })
        defer { session.close() }

        XCTAssertEqual(session.snapshot(groupID)?.join_requests?.count ?? 0, 0)
        await session.refreshGroupDetail(groupID)
        XCTAssertEqual(session.snapshot(groupID)?.join_requests?.count, 1)
        XCTAssertEqual(session.snapshot(groupID)?.join_requests?.first?.user_id, requesterID)
    }

    // MARK: - 6. P1: Background-Delivered Translation Timeout Deferral & Recovery

    func testBackgroundSuspendedTranslationDoesNotTimeOutAndRecoversInForeground() async throws {
        let account = UUID()
        let dir = try makeTempDir("rc2-bg-translation-timeout")
        addTeardownBlock { KeychainStore.delete(account: "messages-" + account.uuidString.lowercased()) }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }

        var foreground = false
        let immersion = ConversationImmersion(
            modelStatus: { _ in .installed },
            fullTranslationTimeout: .milliseconds(60),
            identify: { _ in "en" },
            isForegroundActive: { foreground }
        )
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        immersion.attachCache(vault)
        defer { immersion.close() }

        let identity = immersion.identity(messageID: "bg-msg-1", text: "Arrived while on SpringBoard")
        let translateTask = Task { await immersion.translatedMessage(for: identity) }

        // Wait longer than 2x timeout while suspended in background — request must NOT time out!
        try await Task.sleep(for: .milliseconds(150))
        XCTAssertNotEqual(immersion.phase(for: identity), .timedOut)
        let active = try XCTUnwrap(immersion.request)

        // Return to foreground, arm deadlines, and complete translation cleanly.
        foreground = true
        immersion.resumeForegroundTranslations()
        await immersion.finish(active, translation: "Llegó mientras estaba en pantalla de inicio")
        let result = await translateTask.value
        XCTAssertEqual(result?.practiceText, "Llegó mientras estaba en pantalla de inicio")
        XCTAssertEqual(immersion.phase(for: identity), .ready)
        XCTAssertEqual(try vault.transaction { try vault.ids("full-message-translation-failure").count }, 0)
    }

    // MARK: - 7. P1: LTR Outgoing Shallow Bubble Punctuation Direction

    func testLtrOutgoingShallowBubbleNeverRendersRtlPunctuation() {
        let outgoingEnglish = "Groups v2 checkpoint one reply from iPhone SE!"
        XCTAssertEqual(
            ImmersionBidi.baseWritingDirection(for: "ar", text: outgoingEnglish),
            .leftToRight,
            "Pure Latin LTR text must stay LTR even if baseLanguage was misclassified as RTL"
        )
        XCTAssertEqual(
            ImmersionBidi.baseWritingDirection(for: nil, text: outgoingEnglish),
            .leftToRight
        )
        XCTAssertEqual(
            ImmersionBidi.baseWritingDirection(for: "es", text: outgoingEnglish),
            .leftToRight
        )
        XCTAssertEqual(
            ImmersionBidi.baseWritingDirection(for: "ar", text: "مرحبا بالعالم!"),
            .rightToLeft
        )
        XCTAssertEqual(
            ImmersionBidi.baseWritingDirection(for: "he", text: "שלום עולם!"),
            .rightToLeft
        )
    }

    // MARK: - 8. P2: Stop Spurious Unsolicited CLD3/NL Language Downloads

    func testMixedEnglishSwahiliNeverTriggersSpuriousThirdPartyDownloads() async {
        let detector = MessageLanguage()
        let mixed = "Wave one burst nine from Pixel 6: Habari za jioni rafiki, tusikie habari njema leo!"
        let classified = await detector.classifySegment(mixed, source: "en", target: "sw")
        XCTAssertTrue(
            ["en", "sw"].contains(classified),
            "Mixed EN+SW message must classify as en or sw, never spurious '\(classified)'"
        )

        let shortChat = await detector.classifySegment("Ok cool see you!", source: "en", target: "sw")
        XCTAssertEqual(shortChat, "en")

        let switchPairs = LanguageSwitchDownloadCoordinator.pairsForConfiguredSwitch(
            languages: ["en", "sw"], source: "en", target: "sw")
        XCTAssertEqual(
            Set(switchPairs),
            Set([TranslationPair(source: "en", target: "sw"), TranslationPair(source: "sw", target: "en")]))

        let filtered = LanguageSwitchDownloadCoordinator.filterConfiguredPairs(
            [
                TranslationPair(source: "en", target: "sw"),
                TranslationPair(source: "hr", target: "sw"),
                TranslationPair(source: "id", target: "sw"),
                TranslationPair(source: "fi", target: "en"),
                TranslationPair(source: "it", target: "en"),
                TranslationPair(source: "sw", target: "en")
            ],
            source: "en",
            target: "sw"
        )
        XCTAssertEqual(
            filtered,
            [TranslationPair(source: "en", target: "sw"), TranslationPair(source: "sw", target: "en")])
    }

    // MARK: - 9. P2: Foreground-on-Other-Screen In-App Banner (DM + Group)

    func testForegroundInAppBannerSupportsDirectAndGroupWithPrivacyRedaction() throws {
        let account = UUID()
        let peer = UUID()
        let groupID = UUID()
        let mutedGroupID = UUID()
        let dir = try makeTempDir("rc2-foreground-banner")
        addTeardownBlock { KeychainStore.delete(account: "messages-" + account.uuidString.lowercased()) }
        let vault = try MessageVault(account: account, directory: dir)
        defer { try? vault.close() }
        let core = try MessagingCore(vault: vault)

        let transport = StubChatTransport()
        let chat = try ChatSession(api: transport, userID: "rc2-banner-\(account.uuidString)")
        chat.vault = vault
        chat.core = core
        chat.ready = true
        chat.profile = ChatProfile(id: account, username: "selfuser", display_name: "Self User")
        chat.contacts[peer] = ChatProfile(id: peer, username: "pixelqa", display_name: "Pixel6 QA")
        chat.acceptedPeers.insert(peer)

        let store = GroupsStore(vault: vault)
        let activeGroup = GroupSnapshot(
            id: groupID, title: "Language Club", epoch: 1, state: "active",
            members: [
                GroupMember(
                    user_id: account, display_name: "Self User", username: "selfuser",
                    role: .owner, joined_epoch: 1, device_id: core.device.id),
                GroupMember(
                    user_id: peer, display_name: "Pixel6 QA", username: "pixelqa",
                    role: .member, joined_epoch: 1, device_id: nil)
            ],
            invitations: [], protocol_version: 2, push_level: GroupPushLevel.all.rawValue)
        let mutedGroup = GroupSnapshot(
            id: mutedGroupID, title: "Muted Room", epoch: 1, state: "active",
            members: activeGroup.members, invitations: [], protocol_version: 2,
            push_level: GroupPushLevel.muted.rawValue)
        try vault.transaction {
            try store.saveInTransaction(activeGroup)
            try store.saveInTransaction(mutedGroup)
            try store.saveActiveIDsInTransaction([groupID, mutedGroupID])
        }
        let groups = try GroupsSession(
            account: account, api: GroupsAPI(transport: transport, device: core.device), store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store),
            preparePeer: { _ in }, identityReview: { _ in false })
        chat.groups = groups
        defer { try? chat.close() }

        // Default previewsWhileOpen == false: emits redacted banner for DM & active Group, suppresses muted Group.
        chat.previewsWhileOpen = false
        chat.offerPreview(id: UUID(), peer: peer, text: "Secret DM content", applicationActive: true)
        let dmRedacted = try XCTUnwrap(chat.incomingPreview)
        XCTAssertEqual(dmRedacted.destination, .direct(peer))
        XCTAssertTrue(dmRedacted.isRedacted)
        XCTAssertEqual(chat.previewText(dmRedacted), String(localized: "You have a new message."))

        let groupMsg = GroupMessage(
            id: UUID(), groupID: groupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Secret group update", createdAt: 1_700_000_000_000, delivery: .received)
        chat.offerGroupPreview(groupMsg, applicationActive: true)
        let groupRedacted = try XCTUnwrap(chat.incomingPreview)
        XCTAssertEqual(groupRedacted.destination, .group(groupID))
        XCTAssertEqual(chat.previewTitle(groupRedacted), "Language Club")
        XCTAssertEqual(chat.previewText(groupRedacted), String(localized: "You have a new message."))

        // Muted group must not overwrite banner.
        chat.clearPreview()
        let mutedMsg = GroupMessage(
            id: UUID(), groupID: mutedGroupID, epoch: 1, membershipRevision: 1, sender: peer,
            text: "Should be silenced", createdAt: 1_700_000_000_001, delivery: .received)
        chat.offerGroupPreview(mutedMsg, applicationActive: true)
        XCTAssertNil(chat.incomingPreview)

        // When previewsWhileOpen == true, full preview text is shown.
        chat.previewsWhileOpen = true
        chat.offerGroupPreview(groupMsg, applicationActive: true)
        let groupFull = try XCTUnwrap(chat.incomingPreview)
        XCTAssertFalse(groupFull.isRedacted)
        XCTAssertEqual(chat.previewText(groupFull), "Secret group update")
    }

    // MARK: - 10. P2: Voice-Note Scrub Exclusion vs Swipe-to-Reply & Seek

    func testVoiceNoteScrubExclusionPreventsSwipeConflictAndPlayerSeeksCleanly() {
        let registry = SwipeExclusionRegistry.shared
        registry.clearAll()
        defer { registry.clearAll() }

        let trackRect = CGRect(x: 64, y: 300, width: 180, height: 28)
        registry.register(id: "voice-scrub-test", frame: trackRect)

        XCTAssertTrue(registry.contains(CGPoint(x: 120, y: 314)))
        XCTAssertFalse(registry.contains(CGPoint(x: 120, y: 240)))

        registry.unregister(id: "voice-scrub-test")
        XCTAssertFalse(registry.contains(CGPoint(x: 120, y: 314)))

        let player = VoiceNotePlayer()
        var snapshot: (Double, Double)?
        player.onPositionSnapshot = { pos, dur in snapshot = (pos, dur) }
        player.seek(to: 4.5, duration: 10.0)
        XCTAssertEqual(player.elapsed, 4.5, accuracy: 0.001)
        XCTAssertEqual(snapshot?.0 ?? -1, 4.5, accuracy: 0.001)
        player.seek(to: -5.0, duration: 10.0)
        XCTAssertEqual(player.elapsed, 0.0, accuracy: 0.001)
        player.seek(to: 99.0, duration: 10.0)
        XCTAssertEqual(player.elapsed, 10.0, accuracy: 0.001)
    }

    // MARK: - 11. P2: Copy Original Message Picker Newest-First Order

    func testCopyOriginalPickerSortsNewestFirst() {
        let chronological = [
            (id: "m1", text: "Oldest message"),
            (id: "m2", text: "Middle message"),
            (id: "m3", text: "Newest message")
        ]
        let choices = CopyOriginalChoice.newestFirst(chronological, id: \.id, original: \.text)
        XCTAssertEqual(choices.map(\.id), ["m3", "m2", "m1"])
        XCTAssertEqual(choices.map(\.original), ["Newest message", "Middle message", "Oldest message"])
    }

    // MARK: - 12. P2: Immediate Post-Hangup PushKit Cold-Wake Hygiene

    func testPostHangupPushKitColdWakeHygieneClearsStaleEntriesAndQueuedActions() async throws {
        let callKit = RecordingCallKit()
        let callID = UUID()
        let bridge = PushKitBridge(
            callKit: callKit,
            headlessOfferFetcher: { _ in
                PushKitBridge.HeadlessVoipOffer(
                    callID: callID, peerName: "Pixel6 QA", peerHandle: "pixelqa",
                    peer: UUID(), signal: nil, previewsAllowed: true)
            }
        )

        let ticket = String(repeating: "a", count: 120)
        let done = expectation(description: "voip push completion")
        let provisionalUUID = try XCTUnwrap(
            bridge.handleIncomingVoipPush(ticket: ticket, type: .voIP) {
                done.fulfill()
            }
        )
        await fulfillment(of: [done], timeout: 3.0)
        XCTAssertNotNil(bridge.pendingColdLaunchCalls[provisionalUUID])

        // Post-hangup teardown clears matching callID/provisionalUUID and discards queued CallKit actions.
        bridge.clearCallState(callID: callID, provisionalUUID: provisionalUUID)
        XCTAssertTrue(bridge.pendingColdLaunchCalls.isEmpty)
        XCTAssertTrue(callKit.discardedUUIDs.contains(provisionalUUID))

        // Stale cold-launch entry pruning (> 60s old) reports ended and clears.
        let done2 = expectation(description: "stale voip push completion")
        let staleUUID = try XCTUnwrap(
            bridge.handleIncomingVoipPush(ticket: ticket, type: .voIP) {
                done2.fulfill()
            }
        )
        await fulfillment(of: [done2], timeout: 3.0)
        let futureMs = Int64(Date().timeIntervalSince1970 * 1_000) + PushKitBridge.coldLaunchEntryMaxAgeMs + 5_000
        let pruned = bridge.pruneStaleColdLaunchCalls(nowMs: futureMs)
        XCTAssertEqual(pruned, 1)
        XCTAssertTrue(bridge.pendingColdLaunchCalls.isEmpty)
        XCTAssertTrue(callKit.endedUUIDs.contains(staleUUID))

        // Detach also cleanly flushes any orphaned cold-launch call.
        let done3 = expectation(description: "detach voip push completion")
        let orphanUUID = try XCTUnwrap(
            bridge.handleIncomingVoipPush(ticket: ticket, type: .voIP) {
                done3.fulfill()
            }
        )
        await fulfillment(of: [done3], timeout: 3.0)
        bridge.detach()
        XCTAssertTrue(bridge.pendingColdLaunchCalls.isEmpty)
        XCTAssertTrue(callKit.endedUUIDs.contains(orphanUUID))
    }

    // MARK: - Helpers

    private func waitUntil(
        timeout: Duration = .seconds(3),
        condition: @MainActor () -> Bool
    ) async throws {
        let deadline = ContinuousClock.now.advanced(by: timeout)
        while !condition() {
            if ContinuousClock.now >= deadline {
                XCTFail("Condition did not become true within \(timeout)")
                return
            }
            try await Task.sleep(for: .milliseconds(15))
        }
    }
}

// MARK: - Test Support Types

private final class MockMediaBlobStore: @unchecked Sendable {
    private let lock = NSLock()
    private var blobsByID: [String: Data] = [:]
    private var requestedIDs: [String] = []

    func register(blobs: [String: Data]) {
        lock.withLock {
            blobsByID = blobs
            requestedIDs = []
        }
    }

    func requestedBlobIDs() -> [String] {
        lock.withLock { requestedIDs }
    }

    func reset() {
        lock.withLock {
            blobsByID = [:]
            requestedIDs = []
        }
    }

    func fetch(blobID: String, recordDownload: Bool) -> Data? {
        lock.withLock {
            if recordDownload { requestedIDs.append(blobID) }
            return blobsByID[blobID]
        }
    }
}

private final class MockMediaURLProtocol: URLProtocol {
    private static let store = MockMediaBlobStore()

    static func register(blobs: [String: Data]) { store.register(blobs: blobs) }
    static func requestedBlobIDs() -> [String] { store.requestedBlobIDs() }
    static func reset() { store.reset() }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }

    override func startLoading() {
        guard let url = request.url else {
            client?.urlProtocol(self, didFailWithError: URLError(.badURL))
            return
        }
        let parts = url.pathComponents
        // Supports both /blobs/{blobID} (direct CDN URL) and /v1/media/{blobID}/{download|ciphertext}.
        if parts.count >= 3, parts[1] == "blobs" {
            let blobID = parts[2]
            guard let blob = Self.store.fetch(blobID: blobID, recordDownload: true) else {
                respond(url: url, status: 404, headers: [:], body: Data())
                return
            }
            respond(
                url: url, status: 200,
                headers: [
                    "Content-Type": "application/octet-stream",
                    "Content-Length": "\(blob.count)"
                ],
                body: blob)
            return
        }
        guard parts.count >= 5, parts[1] == "v1", parts[2] == "media" else {
            respond(url: url, status: 404, headers: [:], body: Data())
            return
        }
        let blobID = parts[3]
        let action = parts[4]
        guard let blob = Self.store.fetch(blobID: blobID, recordDownload: action == "ciphertext") else {
            respond(url: url, status: 404, headers: [:], body: Data())
            return
        }
        let sha = SHA256.hash(data: blob).map { String(format: "%02x", $0) }.joined()
        if action == "download" {
            let directURL = "https://cdn.test.invalid/blobs/\(blobID)"
            let json =
                "{\"id\":\"\(blobID)\",\"ciphertext_bytes\":\(blob.count),\"ciphertext_sha256\":\"\(sha)\",\"url\":\"\(directURL)\"}"
            respond(
                url: url, status: 200,
                headers: ["Content-Type": "application/json"],
                body: Data(json.utf8))
            return
        }
        respond(
            url: url, status: 200,
            headers: [
                "Content-Type": "application/octet-stream",
                "Content-Length": "\(blob.count)",
                "X-Ciphertext-SHA256": sha
            ],
            body: blob)
    }

    override func stopLoading() {}

    private func respond(url: URL, status: Int, headers: [String: String], body: Data) {
        let response = HTTPURLResponse(
            url: url, statusCode: status, httpVersion: "HTTP/1.1", headerFields: headers)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        if !body.isEmpty {
            client?.urlProtocol(self, didLoad: body)
        }
        client?.urlProtocolDidFinishLoading(self)
    }
}

@MainActor
private final class LanguageStrictStubPair: PreparedSpeechPair {
    let languages: Set<String>

    init(languages: Set<String>) {
        self.languages = Set(languages.map(LocalLanguageCatalog.canonicalCode))
    }

    func supports(language: String) -> Bool {
        languages.contains(LocalLanguageCatalog.canonicalCode(language))
    }

    func prepare(warmups: [String: String]) async throws {
        _ = warmups
    }

    func render(_ spans: [(text: String, language: String)]) async throws -> RenderedSpeech {
        for span in spans where !supports(language: span.language) {
            throw LocalSpeechError.missingVoice(span.language)
        }
        return RenderedSpeech(
            file: URL(fileURLWithPath: "/dev/null"),
            milliseconds: 250,
            sampleRate: 22_050,
            channels: 1,
            marks: [],
            pcm: BufferedPCM(sampleRate: 22_050, channels: 1, samples: [Float](repeating: 0.01, count: 5512)))
    }

    func stop() {}
}

@MainActor
private final class StubChatTransport: ChatTransport {
    var handler: ((String, String, Data?, [String: String]) async throws -> Data)?

    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
        as type: T.Type
    ) async throws -> T {
        guard let handler else { throw ServiceFailure(status: 500, code: "no_handler") }
        let data = try await handler(method, path, body, query)
        return try JSONDecoder().decode(type, from: data)
    }
}

@MainActor
private final class RecordingCallKit: CallKitManaging {
    var onStartOutgoing: ((UUID) -> Void)?
    var onAnswerCall: ((UUID) -> Void)?
    var onEndCall: ((UUID) -> Void)?
    var onSetMuted: ((UUID, Bool) -> Void)?
    var onProviderDidReset: (() -> Void)?
    var onAudioSessionActivated: ((AVAudioSession) -> Void)?
    var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?
    var endedUUIDs: [UUID] = []
    var discardedUUIDs: [UUID] = []

    func reportIncomingCallSynchronously(
        callUUID: UUID, peerDisplayName: String, peerHandle: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        completion(nil)
    }

    func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {}
    func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) { completion(nil) }
    func reportOutgoingCallConnecting(callUUID: UUID) {}
    func reportOutgoingCallConnected(callUUID: UUID) {}
    func requestEndCall(callUUID: UUID) { discardQueuedActions(for: callUUID) }
    func requestSetMuted(callUUID: UUID, muted: Bool) {}
    func reportCallEnded(callUUID: UUID, reason: CallHangupReason) {
        discardQueuedActions(for: callUUID)
        endedUUIDs.append(callUUID)
    }
    func discardQueuedActions(for callUUID: UUID) {
        discardedUUIDs.append(callUUID)
    }
}
