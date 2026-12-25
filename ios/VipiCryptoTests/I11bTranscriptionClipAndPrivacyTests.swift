import CoreGraphics
import Foundation
import ImageIO
import Security
import UIKit
import UniformTypeIdentifiers
import UserNotifications
import VipiCore
import XCTest

@testable import Vipi

@MainActor final class I11bTranscriptionClipAndPrivacyTests: XCTestCase {
    private actor AsyncGate {
        private var opened = false
        private var arrived = 0
        private var waiters: [CheckedContinuation<Void, Never>] = []
        private var arrivalWaiters: [CheckedContinuation<Void, Never>] = []

        func arriveAndWait() async {
            arrived += 1
            let watchers = arrivalWaiters
            arrivalWaiters.removeAll()
            for watcher in watchers { watcher.resume() }
            guard !opened else { return }
            await withCheckedContinuation { continuation in
                waiters.append(continuation)
            }
        }

        func waitUntilArrived(_ count: Int = 1) async {
            while arrived < count {
                await withCheckedContinuation { continuation in
                    arrivalWaiters.append(continuation)
                }
            }
        }

        func open() {
            opened = true
            let watchers = arrivalWaiters
            arrivalWaiters.removeAll()
            for watcher in watchers { watcher.resume() }
            let pending = waiters
            waiters.removeAll()
            for waiter in pending { waiter.resume() }
        }
    }

    private final class AtomicFlag: @unchecked Sendable {
        private let lock = NSLock()
        private var flag = false

        var value: Bool {
            get { lock.withLock { flag } }
            set { lock.withLock { flag = newValue } }
        }
    }

    private final class NoopReminderCenter: LocalReminderNotificationCenter, @unchecked Sendable {
        func authorizationStatus() async -> UNAuthorizationStatus { .notDetermined }
        func requestAlertAndSoundAuthorization() async throws -> Bool { false }
        func add(_ request: UNNotificationRequest) async throws {}
        func removePendingRequests(withIdentifiers identifiers: [String]) {}
        func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {}
        func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] { [] }
    }

    @MainActor private final class NoopPronunciationStore: PronunciationStorage {
        private(set) var resetCount = 0
        func clearTransientCache() {}
        func resetForAccountDeletion() { resetCount += 1 }
    }

    private func seedLocalCiphertext(repo: AttachmentRepository, part: MediaPart, sealedURL: URL) throws {
        let dest = repo.ciphertext(part)
        try FileManager.default.createDirectory(
            at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
        if FileManager.default.fileExists(atPath: dest.path) {
            try FileManager.default.removeItem(at: dest)
        }
        try FileManager.default.copyItem(at: sealedURL, to: dest)
    }

    private func makeUnusedTransport() throws -> CiphertextTransport {
        try CiphertextTransport(endpoint: URL(string: "https://media.test.invalid")!) { _ in "unused" }
    }

    private final class RecordingTranscriptEngine: VoiceNoteTranscriptEngine, @unchecked Sendable {
        private let lock = NSLock()
        private let gates: [String: AsyncGate]
        private let errors: [String: Error]
        private let texts: [String: String]
        private var recordedURLs: [String: URL] = [:]
        private var callCount = 0

        init(
            gates: [String: AsyncGate] = [:],
            errors: [String: Error] = [:],
            texts: [String: String] = [:]
        ) {
            self.gates = gates
            self.errors = errors
            self.texts = texts
        }

        var calls: Int { lock.withLock { callCount } }
        func url(for language: String) -> URL? { lock.withLock { recordedURLs[language] } }

        func capability(for languageCode: String) async -> VoiceTranscriptCapability {
            .availableOffline(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                localeIdentifier: languageCode,
                maxAudioDurationMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
            )
        }

        func transcribe(
            audioURL: URL,
            languageCode: String,
            audioDurationMs: Int64
        ) async throws -> VoiceTranscriptMetadata {
            let base = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
            lock.withLock {
                callCount += 1
                recordedURLs[base] = audioURL
            }
            if let gate = gates[base] {
                await gate.arriveAndWait()
            }
            if let err = errors[base] {
                throw err
            }
            let text = texts[base] ?? "Transcript \(base)"
            return VoiceTranscriptMetadata(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                languageCode: base,
                localeIdentifier: base,
                audioDurationMs: audioDurationMs,
                segments: [
                    VoiceTranscriptSegment(index: 0, text: text, startMs: 0, durationMs: max(100, audioDurationMs))
                ],
                fullText: text,
                generatedAtEpochMs: 1_765_500_000_000
            )
        }
    }

    private func makeTempDir(_ name: String) throws -> URL {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("i11b-\(name)-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        addTeardownBlock {
            try? FileManager.default.removeItem(at: dir)
        }
        return dir
    }

    private func makeVault(account: UUID = UUID(), root: URL) throws -> MessageVault {
        let accountKey = "messages-" + account.uuidString.lowercased()
        addTeardownBlock {
            KeychainStore.delete(account: accountKey)
        }
        return try MessageVault(account: account, directory: root.appendingPathComponent(account.uuidString))
    }

    private func makeTestDevice() -> DeviceCredential {
        DeviceCredential(id: UUID(), secret: String(repeating: "s", count: 43))
    }

    private func makeSplitColorJPEG(width: Int, height: Int, exifOrientation: Int) throws -> Data {
        let bytesPerRow = width * 4
        var pixels = [UInt8](repeating: 0, count: bytesPerRow * height)
        for y in 0..<height {
            for x in 0..<width {
                let offset = y * bytesPerRow + x * 4
                let isLeftHalf = x < width / 2
                pixels[offset] = isLeftHalf ? 255 : 0
                pixels[offset + 1] = 0
                pixels[offset + 2] = isLeftHalf ? 0 : 255
                pixels[offset + 3] = 255
            }
        }
        let bitmapInfo = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        let image = try XCTUnwrap(
            pixels.withUnsafeMutableBytes { buf -> CGImage? in
                guard let base = buf.baseAddress,
                    let ctx = CGContext(
                        data: base, width: width, height: height, bitsPerComponent: 8,
                        bytesPerRow: bytesPerRow, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: bitmapInfo)
                else { return nil }
                return ctx.makeImage()
            }
        )
        let data = NSMutableData()
        let dest = try XCTUnwrap(
            CGImageDestinationCreateWithData(data, UTType.jpeg.identifier as CFString, 1, nil))
        let props: [CFString: Any] = [
            kCGImagePropertyOrientation: exifOrientation,
            kCGImageDestinationLossyCompressionQuality: 0.95
        ]
        CGImageDestinationAddImage(dest, image, props as CFDictionary)
        XCTAssertTrue(CGImageDestinationFinalize(dest))
        return data as Data
    }

    private func samplePixelRGB(_ image: CGImage, x: Int, y: Int) throws -> (r: UInt8, g: UInt8, b: UInt8) {
        let width = image.width
        let height = image.height
        let bytesPerRow = width * 4
        var pixels = [UInt8](repeating: 0, count: bytesPerRow * height)
        let bitmapInfo = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        pixels.withUnsafeMutableBytes { buf in
            guard let base = buf.baseAddress,
                let ctx = CGContext(
                    data: base, width: width, height: height, bitsPerComponent: 8,
                    bytesPerRow: bytesPerRow, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: bitmapInfo)
            else { return }
            ctx.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
        }
        let cx = min(max(x, 0), width - 1)
        let cy = min(max(y, 0), height - 1)
        let offset = cy * bytesPerRow + cx * 4
        return (pixels[offset], pixels[offset + 1], pixels[offset + 2])
    }

    private func makeTextCGImage(_ text: String) throws -> CGImage {
        let size = CGSize(width: 640, height: 220)
        let renderer = UIGraphicsImageRenderer(size: size)
        let uiImage = renderer.image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(origin: .zero, size: size))
            let attrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.boldSystemFont(ofSize: 64),
                .foregroundColor: UIColor.black
            ]
            (text as NSString).draw(at: CGPoint(x: 32, y: 68), withAttributes: attrs)
        }
        return try XCTUnwrap(uiImage.cgImage)
    }

    private func waitUntil(_ condition: () -> Bool) async throws {
        let deadline = ContinuousClock.now + .seconds(4)
        while !condition() {
            if ContinuousClock.now >= deadline {
                throw NSError(domain: "I11bTests", code: 1)
            }
            try await Task.sleep(for: .milliseconds(15))
        }
    }

    // MARK: - 1. P0 Unique Per-Job Temp URL & Concurrent Transcript Safety

    func testAttachmentRepositoryOpenYieldsUniqueTempURLsAndIsolatesConcurrentTranscriptJobs() async throws {
        let root = try makeTempDir("unique-temp-url")
        let account = UUID()
        let device = makeTestDevice()
        let repo = try AttachmentRepository(account: account)
        addTeardownBlock { try? AttachmentRepository.eraseFiles(account: account) }

        let plaintext = Data((0..<4096).map { UInt8($0 & 0xFF) })
        let sourceAudio = root.appendingPathComponent("note.m4a")
        try plaintext.write(to: sourceAudio)
        let key = MediaCryptography.freshKey()
        let attID = UUID().uuidString.lowercased()
        let (part, sealedURL) = try await MediaCryptography.shared.seal(
            source: sourceAudio, directory: root, key: key, attachment: attID, role: "original")
        let manifest = AttachmentManifest(
            version: 1, id: attID, kind: .voice, key: key, original: part, thumbnail: nil,
            filename: "voice.m4a", contentType: "audio/mp4", width: nil, height: nil, durationMillis: 2_000)
        try seedLocalCiphertext(repo: repo, part: part, sealedURL: sealedURL)
        let transport = try makeUnusedTransport()

        async let firstOpen = repo.open(manifest, thumbnail: false, bytes: transport, device: device)
        async let secondOpen = repo.open(manifest, thumbnail: false, bytes: transport, device: device)
        let (open1, open2) = try await (firstOpen, secondOpen)
        defer {
            try? FileManager.default.removeItem(at: open1)
            try? FileManager.default.removeItem(at: open2)
        }
        XCTAssertNotEqual(open1, open2, "Concurrent open() calls must return distinct temp URLs")
        XCTAssertEqual(try Data(contentsOf: open1), plaintext)
        XCTAssertEqual(try Data(contentsOf: open2), plaintext)
        try FileManager.default.removeItem(at: open1)
        XCTAssertTrue(FileManager.default.fileExists(atPath: open2.path))
        XCTAssertEqual(try Data(contentsOf: open2), plaintext)

        // Two concurrent VoiceTranscriptCoordinator jobs on the same attachmentID (es vs en).
        let coord = VoiceTranscriptCoordinator()
        let esGate = AsyncGate()
        let enGate = AsyncGate()
        let engine = RecordingTranscriptEngine(
            gates: ["es": esGate, "en": enGate],
            texts: ["es": "Hola", "en": "Hello"]
        )
        let esTask = Task {
            try await coord.transcribeIfNeeded(
                attachmentID: attID, languageCode: "es", durationMs: 2_000,
                vault: nil, engine: engine,
                loadAudio: { try await repo.open(manifest, thumbnail: false, bytes: transport, device: device) }
            )
        }
        let enTask = Task {
            try await coord.transcribeIfNeeded(
                attachmentID: attID, languageCode: "en", durationMs: 2_000,
                vault: nil, engine: engine,
                loadAudio: { try await repo.open(manifest, thumbnail: false, bytes: transport, device: device) }
            )
        }
        await esGate.waitUntilArrived()
        await enGate.waitUntilArrived()
        let esURL = try XCTUnwrap(engine.url(for: "es"))
        let enURL = try XCTUnwrap(engine.url(for: "en"))
        XCTAssertNotEqual(esURL, enURL, "Concurrent transcript jobs must never share one .m4a path")

        await esGate.open()
        let esResult = try await esTask.value
        XCTAssertEqual(esResult.fullText, "Hola")
        XCTAssertFalse(FileManager.default.fileExists(atPath: esURL.path), "Finished job #1 must delete its own file")
        XCTAssertTrue(
            FileManager.default.fileExists(atPath: enURL.path), "Job #1 defer must never delete job #2's file")
        XCTAssertEqual(try Data(contentsOf: enURL), plaintext)

        await enGate.open()
        let enResult = try await enTask.value
        XCTAssertEqual(enResult.fullText, "Hello")
        XCTAssertFalse(FileManager.default.fileExists(atPath: enURL.path), "Finished job #2 must delete its own file")
    }

    // MARK: - 2. P1 Bounded EXIF-Aware Thumbnail Downscale

    func testDecodeSafeThumbnailAndOrientAndCapDownscaleWithEXIFOrientation() async throws {
        // Raw 2000x1000 image: left half red, right half blue, tagged EXIF orientation 6 (90 deg CW).
        let jpeg = try makeSplitColorJPEG(width: 2000, height: 1000, exifOrientation: 6)
        let source = try XCTUnwrap(
            CGImageSourceCreateWithData(jpeg as CFData, [kCGImageSourceShouldCache: false] as CFDictionary))
        let thumb = try XCTUnwrap(AttachmentRepository.decodeSafeThumbnail(source: source, maxPixelSize: 320))
        XCTAssertLessThanOrEqual(max(thumb.width, thumb.height), 320)
        XCTAssertEqual(thumb.width, 160)
        XCTAssertEqual(thumb.height, 320)
        let topPixel = try samplePixelRGB(thumb, x: 80, y: 20)
        let bottomPixel = try samplePixelRGB(thumb, x: 80, y: 300)
        XCTAssertGreaterThan(topPixel.r, 180, "EXIF 6 rotation must move left (red) half to top")
        XCTAssertGreaterThan(bottomPixel.b, 180, "EXIF 6 rotation must move right (blue) half to bottom")

        // Direct fallback helper checks orientation swapping & pixel cap.
        let rawSource = try makeSplitColorJPEG(width: 800, height: 400, exifOrientation: 1)
        let rawCG = try XCTUnwrap(UIImage(data: rawSource)?.cgImage)
        let rotated8 = try XCTUnwrap(AttachmentRepository.orientAndCapImage(rawCG, orientation: 8, maxPixelSize: 200))
        XCTAssertEqual(rotated8.width, 100)
        XCTAssertEqual(rotated8.height, 200)
        let rot8Top = try samplePixelRGB(rotated8, x: 50, y: 20)
        let rot8Bottom = try samplePixelRGB(rotated8, x: 50, y: 180)
        XCTAssertGreaterThan(rot8Top.b, 180, "EXIF 8 (90 deg CCW) must move right (blue) half to top")
        XCTAssertGreaterThan(rot8Bottom.r, 180, "EXIF 8 (90 deg CCW) must move left (red) half to bottom")

        // viewPhoto uses the bounded EXIF-aware decoder (cap 1536px).
        let root = try makeTempDir("view-photo-exif")
        let account = UUID()
        let repo = try AttachmentRepository(account: account)
        addTeardownBlock { try? AttachmentRepository.eraseFiles(account: account) }
        let jpegFile = root.appendingPathComponent("big.jpg")
        try jpeg.write(to: jpegFile)
        let key = MediaCryptography.freshKey()
        let attID = UUID().uuidString.lowercased()
        let (part, sealedURL) = try await MediaCryptography.shared.seal(
            source: jpegFile, directory: root, key: key, attachment: attID, role: "original")
        let manifest = AttachmentManifest(
            version: 1, id: attID, kind: .photo, key: key, original: part, thumbnail: nil,
            filename: "photo.jpg", contentType: "image/jpeg", width: 2000, height: 1000, durationMillis: nil)
        try seedLocalCiphertext(repo: repo, part: part, sealedURL: sealedURL)
        let viewed = try await repo.viewPhoto(
            manifest, bytes: try makeUnusedTransport(), device: makeTestDevice())
        XCTAssertEqual(viewed.width, 768)
        XCTAssertEqual(viewed.height, 1536)
    }

    // MARK: - 3. P1 >180s Segment Clamp & Wall-Clock Timeout Bound

    func testAppleOfflineVoiceTranscriberClampsOver180sSegmentsAndBoundsTimeout() throws {
        let rawSegments = [
            VoiceTranscriptSegment(index: 0, text: "Start", startMs: 0, durationMs: 1_200),
            VoiceTranscriptSegment(index: 1, text: "Edge", startMs: 179_500, durationMs: 2_000),
            VoiceTranscriptSegment(index: 2, text: "Past", startMs: 185_000, durationMs: 500)
        ]

        // Negative control: unclamped segments exceed vipiMaxVoiceDurationMs and fail JSON decode.
        let unclampedMeta = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "en", localeIdentifier: "en-US", audioDurationMs: 186_000,
            segments: rawSegments, fullText: "Start Edge Past", generatedAtEpochMs: 1_765_500_000_000)
        let unclampedJSON = try JSONEncoder().encode(unclampedMeta)
        XCTAssertThrowsError(try JSONDecoder().decode(VoiceTranscriptMetadata.self, from: unclampedJSON))

        // Positive: clamped segments survive cache JSON round-trip with truncatedAtMs = 180_000.
        let (clamped, truncatedAtMs) = AppleOfflineVoiceTranscriber.clampSegments(
            rawSegments, audioDurationMs: 186_000)
        XCTAssertEqual(truncatedAtMs, 180_000)
        XCTAssertEqual(clamped.count, 2)
        XCTAssertEqual(clamped[0].index, 0)
        XCTAssertEqual(clamped[1].index, 1)
        XCTAssertEqual(clamped[1].startMs, 179_500)
        XCTAssertEqual(clamped[1].durationMs, 500)

        let clampedMeta = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "en", localeIdentifier: "en-US", audioDurationMs: 186_000,
            truncatedAtMs: truncatedAtMs, segments: clamped,
            fullText: clamped.map(\.text).joined(separator: " "), generatedAtEpochMs: 1_765_500_000_000)
        let encoded = try JSONEncoder().encode(clampedMeta)
        let decoded = try JSONDecoder().decode(VoiceTranscriptMetadata.self, from: encoded)
        XCTAssertEqual(decoded, clampedMeta)

        // Timeout bounds.
        XCTAssertEqual(AppleOfflineVoiceTranscriber.transcriptionTimeoutSeconds(forAudioDurationMs: -5_000), 25.0)
        XCTAssertEqual(AppleOfflineVoiceTranscriber.transcriptionTimeoutSeconds(forAudioDurationMs: 0), 25.0)
        XCTAssertEqual(AppleOfflineVoiceTranscriber.transcriptionTimeoutSeconds(forAudioDurationMs: 60_000), 70.0)
        XCTAssertEqual(AppleOfflineVoiceTranscriber.transcriptionTimeoutSeconds(forAudioDurationMs: 180_000), 160.0)
        XCTAssertEqual(AppleOfflineVoiceTranscriber.transcriptionTimeoutSeconds(forAudioDurationMs: 999_999), 160.0)
    }

    // MARK: - 4. P1 Controller Task-Token Guard & Active-Call Arbitration

    func testVoiceNoteTranscriptControllerTaskTokenGuardAndCallArbitration() async throws {
        let root = try makeTempDir("tx-controller")
        let esGate = AsyncGate()
        let enGate = AsyncGate()
        let engine = RecordingTranscriptEngine(
            gates: ["es": esGate, "en": enGate],
            errors: ["es": NSError(domain: "StaleError", code: 99)],
            texts: ["en": "Fresh English"]
        )
        let coord = VoiceTranscriptCoordinator()
        var callActive = false
        let controller = VoiceNoteTranscriptController(
            attachmentID: UUID().uuidString.lowercased(),
            languageCode: "es", knownLanguage: "en", durationMs: 2_000,
            isTrusted: true, isEnabled: true, vault: nil, engine: engine, coordinator: coord,
            canRunTranscription: { !callActive }
        )
        await controller.evaluateCapability()

        // Active call blocks starting transcription.
        callActive = true
        controller.toggleExpanded {
            let f = root.appendingPathComponent(UUID().uuidString + ".m4a")
            try Data([1, 2, 3]).write(to: f)
            return f
        }
        XCTAssertFalse(controller.expanded)
        XCTAssertEqual(controller.uiState, .idle)
        XCTAssertEqual(engine.calls, 0)

        // Start task #1 ("es"), switch to task #2 ("en"), then unwind stale failing task #1.
        callActive = false
        controller.toggleExpanded {
            let f = root.appendingPathComponent(UUID().uuidString + ".m4a")
            try Data([1, 2, 3]).write(to: f)
            return f
        }
        await esGate.waitUntilArrived()

        controller.switchSpokenLanguage {
            let f = root.appendingPathComponent(UUID().uuidString + ".m4a")
            try Data([4, 5, 6]).write(to: f)
            return f
        }
        await enGate.waitUntilArrived()

        await esGate.open()
        try await Task.sleep(for: .milliseconds(40))
        XCTAssertEqual(controller.uiState, .transcribing, "Stale task #1 must not overwrite task #2 state")

        await enGate.open()
        try await waitUntil { controller.uiState != .transcribing }
        guard case .ready(let meta) = controller.uiState else {
            return XCTFail("Expected .ready from task #2, got \(controller.uiState)")
        }
        XCTAssertEqual(meta.fullText, "Fresh English")
        XCTAssertEqual(meta.languageCode, "en")

        // Call starting mid-transcription prevents transitioning to .ready.
        let midGate = AsyncGate()
        let midEngine = RecordingTranscriptEngine(gates: ["en": midGate], texts: ["en": "Mid call"])
        let midController = VoiceNoteTranscriptController(
            attachmentID: UUID().uuidString.lowercased(),
            languageCode: "en", knownLanguage: "es", durationMs: 1_500,
            isTrusted: true, isEnabled: true, vault: nil, engine: midEngine, coordinator: coord,
            canRunTranscription: { !callActive }
        )
        await midController.evaluateCapability()
        midController.toggleExpanded {
            let f = root.appendingPathComponent(UUID().uuidString + ".m4a")
            try Data([7, 8]).write(to: f)
            return f
        }
        await midGate.waitUntilArrived()
        callActive = true
        await midGate.open()
        try await waitUntil { midController.uiState != .transcribing }
        XCTAssertFalse(midController.expanded)
        XCTAssertEqual(midController.uiState, .idle)
    }

    // MARK: - 5. P1 AccountDeletion.eraseLocal Sync Purge Epoch

    func testAccountDeletionEraseLocalBumpsPurgeEpochsSynchronously() async throws {
        let txBefore = VoiceTranscriptCoordinator.currentPurgeEpoch()
        let thumbBefore = ChatMediaDrawerThumbnailCache.currentPurgeEpoch()
        let visionBefore = LocalPhotoVision.currentPurgeEpoch()
        let store = NoopPronunciationStore()
        let record = DeletionRecord(
            account: UUID(), userID: "i11b-erase-\(UUID().uuidString)", secret: "s", createdAt: Date())
        try await AccountDeletion.eraseLocal(
            record, reminderCenter: NoopReminderCenter(), pronunciationStore: store)
        XCTAssertGreaterThan(VoiceTranscriptCoordinator.currentPurgeEpoch(), txBefore)
        XCTAssertGreaterThan(ChatMediaDrawerThumbnailCache.currentPurgeEpoch(), thumbBefore)
        XCTAssertGreaterThan(LocalPhotoVision.currentPurgeEpoch(), visionBefore)
        XCTAssertEqual(store.resetCount, 1)
    }

    // MARK: - 6. P1 LocalPhotoVision Cooperative Cancellation Hook

    func testLocalPhotoVisionCancellationHookSkipsWorkAndCacheWrite() async throws {
        let root = try makeTempDir("vision-cancel")
        let vault = try makeVault(root: root)
        let img = try makeTextCGImage("HELLO VIPI")

        // Positive control on real physical-device Apple Vision.
        let positive = LocalPhotoVision()
        let posTags = await positive.analyze(image: img, attachmentID: "i11b-pos", vault: vault)
        XCTAssertFalse(posTags.tags.isEmpty)
        let posOCR = await positive.recognizeSceneText(
            in: img, attachmentID: "i11b-pos-ocr", practiceLanguage: "en", nativeLanguage: "es")
        XCTAssertFalse(posOCR.lines.isEmpty)

        // Pre-cancelled hook skips Vision work and leaves cache empty.
        let preCancelled = LocalPhotoVision(cancellationCheck: { true })
        let skippedTags = await preCancelled.analyze(image: img, attachmentID: "i11b-skip", vault: vault)
        XCTAssertTrue(skippedTags.tags.isEmpty)
        XCTAssertNil(PhotoVisionCache.load(attachmentID: "i11b-skip", vault: vault))
        let skippedOCR = await preCancelled.recognizeSceneText(
            in: img, attachmentID: "i11b-skip-ocr", practiceLanguage: "en", nativeLanguage: "es")
        XCTAssertEqual(skippedOCR, .empty)
        let syncSkipped = LocalPhotoVision.runScopedAccurateOCR(
            in: img, practiceLanguage: "en", nativeLanguage: "es", cancellationCheck: { true })
        XCTAssertEqual(syncSkipped, .empty)

        // Mid-pipeline cancellation prevents returning stale results or writing cache.
        let cancelledFlag = AtomicFlag()
        let midVision = LocalPhotoVision(
            pipelineYield: { cancelledFlag.value = true },
            cancellationCheck: { cancelledFlag.value }
        )
        let midTags = await midVision.analyze(image: img, attachmentID: "i11b-mid", vault: vault)
        XCTAssertTrue(midTags.tags.isEmpty)
        XCTAssertNil(PhotoVisionCache.load(attachmentID: "i11b-mid", vault: vault))
        cancelledFlag.value = false
        let midOCR = await midVision.recognizeSceneText(
            in: img, attachmentID: "i11b-mid-ocr", practiceLanguage: "en", nativeLanguage: "es")
        XCTAssertEqual(midOCR, .empty)
    }

    // MARK: - 7. P1 ClipInvitationHandoff Locked vs Corrupt/Missing, signOutLocally & nil receive

    func testClipInvitationHandoffLockedVsCorruptSignOutAndNilReceive() throws {
        let root = try makeTempDir("clip-handoff")
        let receiptURL = root.appendingPathComponent("saved-invitation")
        let id = UUID()
        let validToken = String(repeating: "K", count: 43)

        // .locked preserves receipt and never deletes Keychain entry.
        try Data(id.uuidString.utf8).write(to: receiptURL)
        var deletedIDs: [UUID] = []
        XCTAssertThrowsError(
            try ClipInvitationHandoff.read(
                receiptURL: receiptURL,
                readKeychain: { _ in (errSecInteractionNotAllowed, nil) },
                deleteKeychain: { deletedIDs.append($0) }
            )
        ) { error in
            XCTAssertEqual(error as? ClipInvitationHandoff.ReadError, .locked)
        }
        XCTAssertTrue(FileManager.default.fileExists(atPath: receiptURL.path))
        XCTAssertTrue(deletedIDs.isEmpty)

        // errSecNotAvailable also preserves receipt.
        XCTAssertThrowsError(
            try ClipInvitationHandoff.read(
                receiptURL: receiptURL,
                readKeychain: { _ in (errSecNotAvailable, nil) },
                deleteKeychain: { deletedIDs.append($0) }
            )
        ) { error in
            XCTAssertEqual(error as? ClipInvitationHandoff.ReadError, .locked)
        }
        XCTAssertTrue(FileManager.default.fileExists(atPath: receiptURL.path))
        XCTAssertTrue(deletedIDs.isEmpty)

        // Valid group payload round-trips cleanly.
        let groupInvite = try XCTUnwrap(
            ClipInvitationHandoff.read(
                receiptURL: receiptURL,
                readKeychain: { _ in (errSecSuccess, Data(("group:" + validToken).utf8)) },
                deleteKeychain: { deletedIDs.append($0) }
            )
        )
        XCTAssertEqual(groupInvite, .init(id: id, token: validToken, kind: .group))

        // errSecItemNotFound wipes orphaned receipt & calls deleteKeychain.
        XCTAssertThrowsError(
            try ClipInvitationHandoff.read(
                receiptURL: receiptURL,
                readKeychain: { _ in (errSecItemNotFound, nil) },
                deleteKeychain: { deletedIDs.append($0) }
            )
        ) { error in
            XCTAssertEqual(error as? ClipInvitationHandoff.ReadError, .corruptOrMissing)
        }
        XCTAssertFalse(FileManager.default.fileExists(atPath: receiptURL.path))
        XCTAssertEqual(deletedIDs, [id])

        // Invalid token in Keychain wipes orphaned receipt & deletes Keychain entry.
        deletedIDs.removeAll()
        try Data(id.uuidString.utf8).write(to: receiptURL)
        XCTAssertThrowsError(
            try ClipInvitationHandoff.read(
                receiptURL: receiptURL,
                readKeychain: { _ in (errSecSuccess, Data("group:bad".utf8)) },
                deleteKeychain: { deletedIDs.append($0) }
            )
        ) { error in
            XCTAssertEqual(error as? ClipInvitationHandoff.ReadError, .corruptOrMissing)
        }
        XCTAssertFalse(FileManager.default.fileExists(atPath: receiptURL.path))
        XCTAssertEqual(deletedIDs, [id])

        // Corrupt receipt file content wipes file cleanly.
        try Data("not-a-uuid".utf8).write(to: receiptURL)
        XCTAssertThrowsError(
            try ClipInvitationHandoff.read(
                receiptURL: receiptURL,
                readKeychain: { _ in
                    XCTFail("Must not query Keychain for corrupt UUID")
                    return (errSecSuccess, nil)
                },
                deleteKeychain: { _ in XCTFail("Must not delete Keychain for corrupt UUID") }
            )
        ) { error in
            XCTAssertEqual(error as? ClipInvitationHandoff.ReadError, .corruptOrMissing)
        }
        XCTAssertFalse(FileManager.default.fileExists(atPath: receiptURL.path))

        // signOutLocally invokes clip handoff wipe.
        var wiped = false
        let auth = AuthenticationManager()
        auth.signOutLocally(
            pronunciationStore: NoopPronunciationStore(),
            wipeClipHandoff: { wiped = true }
        )
        XCTAssertTrue(wiped)

        // InvitationClip.receive(nil) is safe in empty & active states.
        let empty = InvitationContinuation.ClipReceiveState(
            token: nil, kind: .friend, invalidLink: false, saved: false, failed: false, showStore: false)
        XCTAssertEqual(InvitationContinuation.resolveClipReceive(url: nil, current: empty), empty)
        let active = InvitationContinuation.ClipReceiveState(
            token: validToken, kind: .group, invalidLink: false, saved: true, failed: false, showStore: false)
        XCTAssertEqual(InvitationContinuation.resolveClipReceive(url: nil, current: active), active)

        // Non-invite URL must not wipe an already-loaded/saved invitation.
        let nonInvite = try XCTUnwrap(URL(string: "https://api.mambovipi.app/"))
        XCTAssertEqual(InvitationContinuation.resolveClipReceive(url: nonInvite, current: active), active)

        // Re-receiving a URL matching persisted handoff restores saved=true immediately.
        let groupURL = try XCTUnwrap(URL(string: InvitationContinuation.groupPrefix + validToken))
        let persisted = InvitationContinuation(id: UUID(), token: validToken, kind: .group)
        let rehydrated = InvitationContinuation.resolveClipReceive(
            url: groupURL, current: empty, persisted: persisted)
        XCTAssertEqual(rehydrated.token, validToken)
        XCTAssertEqual(rehydrated.kind, .group)
        XCTAssertTrue(rehydrated.saved)
        XCTAssertFalse(rehydrated.invalidLink)

        // Invalid /invite/... endpoint switches into invalidLink fallback cleanly, while smuggled port/userinfo is rejected.
        let invalidInvite = try XCTUnwrap(URL(string: "https://api.mambovipi.app/invite/old-user"))
        let invalidState = InvitationContinuation.resolveClipReceive(url: invalidInvite, current: active)
        XCTAssertNil(invalidState.token)
        XCTAssertTrue(invalidState.invalidLink)
        XCTAssertFalse(invalidState.saved)
        XCTAssertFalse(
            InvitationContinuation.isInviteEndpoint(
                try XCTUnwrap(URL(string: "https://user:pass@api.mambovipi.app/invite/join/" + validToken))))
        XCTAssertFalse(
            InvitationContinuation.isInviteEndpoint(
                try XCTUnwrap(URL(string: "https://api.mambovipi.app:8443/invite/join/" + validToken))))
    }

    func testClipInvitationHandoffRealKeychainAndAppGroupHardwareRoundTrip() throws {
        ClipInvitationHandoff.wipeAll()
        defer { ClipInvitationHandoff.wipeAll() }

        XCTAssertNil(try ClipInvitationHandoff.read())

        let friendToken = String(repeating: "F", count: 43)
        try ClipInvitationHandoff.save(token: friendToken, kind: .friend)
        let readFriend = try XCTUnwrap(try ClipInvitationHandoff.read())
        XCTAssertEqual(readFriend.token, friendToken)
        XCTAssertEqual(readFriend.kind, .friend)

        // Overwriting friend -> group replaces receipt and deletes old Keychain item cleanly.
        let groupToken = String(repeating: "G", count: 43)
        try ClipInvitationHandoff.save(token: groupToken, kind: .group)
        let readGroup = try XCTUnwrap(try ClipInvitationHandoff.read())
        XCTAssertEqual(readGroup.token, groupToken)
        XCTAssertEqual(readGroup.kind, .group)
        XCTAssertNotEqual(readGroup.id, readFriend.id)

        // Consuming an old ID must NOT remove the newer saved invitation.
        try ClipInvitationHandoff.consume(readFriend.id)
        XCTAssertEqual(try ClipInvitationHandoff.read()?.id, readGroup.id)

        // Consuming the active ID removes both receipt file and Keychain secret.
        try ClipInvitationHandoff.consume(readGroup.id)
        XCTAssertNil(try ClipInvitationHandoff.read())

        // Re-save and verify wipeAll() clears everything atomically.
        try ClipInvitationHandoff.save(token: friendToken, kind: .friend)
        XCTAssertNotNil(try ClipInvitationHandoff.read())
        ClipInvitationHandoff.wipeAll()
        XCTAssertNil(try ClipInvitationHandoff.read())
    }

    // MARK: - 8. P1 NotificationGroupV2Envelope Authoritative serverDisplayName

    func testGroupV2SenderNamePrefersServerDisplayNameOverSealedSenderName() throws {
        let root = try makeTempDir("gv2-sender-name")
        let vault = try makeVault(root: root)
        let groupKey = UUID().uuidString.lowercased()
        let senderKey = UUID().uuidString.lowercased()

        try vault.transaction {
            try vault.put("sealed-sender-name", senderKey, Data("Spoofed Sealed".utf8))
            let authoritative = try NotificationGroupV2Envelope.resolveGroupSenderNameInTransaction(
                vault: vault, groupKey: groupKey, senderKey: senderKey,
                serverDisplayName: "Real Server Name")
            XCTAssertEqual(authoritative, "Real Server Name")

            let fallbackNil = try NotificationGroupV2Envelope.resolveGroupSenderNameInTransaction(
                vault: vault, groupKey: groupKey, senderKey: senderKey, serverDisplayName: nil)
            XCTAssertEqual(fallbackNil, "Spoofed Sealed")

            let fallbackBlank = try NotificationGroupV2Envelope.resolveGroupSenderNameInTransaction(
                vault: vault, groupKey: groupKey, senderKey: senderKey, serverDisplayName: "\u{202E}   \n\t")
            XCTAssertEqual(fallbackBlank, "Spoofed Sealed")

            struct NameRec: Codable { let display_name: String }
            try vault.put(
                "group-member", groupKey + "/" + senderKey,
                try JSONEncoder().encode(NameRec(display_name: "Roster Name")))
            let fromMember = try NotificationGroupV2Envelope.resolveGroupSenderNameInTransaction(
                vault: vault, groupKey: groupKey, senderKey: senderKey, serverDisplayName: "Real Server Name")
            XCTAssertEqual(fromMember, "Roster Name")

            try vault.put("contact", senderKey, try JSONEncoder().encode(NameRec(display_name: "Contact Name")))
            let fromContact = try NotificationGroupV2Envelope.resolveGroupSenderNameInTransaction(
                vault: vault, groupKey: groupKey, senderKey: senderKey, serverDisplayName: "Real Server Name")
            XCTAssertEqual(fromContact, "Contact Name")
        }
    }

    // MARK: - 9. P1 InvitationInbox A-W3/A-W4 Terminal vs Retryable Codes

    func testInvitationInboxClearsAllTerminalCodesAcrossStatusesAndPreservesRetryable() throws {
        let dir = try makeTempDir("invite-matrix")
        let inbox = InvitationInbox(folder: dir)
        let token = String(repeating: "z", count: 43)

        let terminalCases: [(Int, String)] = [
            (409, "group_full"),
            (404, "invite_unavailable"),
            (410, "invite_unavailable"),
            (404, "group_invite_link_unavailable"),
            (410, "group_invite_link_unavailable"),
            (404, "group_unavailable"),
            (403, "group_unavailable"),
            (400, "invalid_group_invite_link"),
            (400, "own_username"),
            (403, "contact_blocked")
        ]
        for (status, code) in terminalCases {
            try inbox.receive(token, owner: nil, kind: code.contains("group") ? .group : .friend)
            let id = try XCTUnwrap(inbox.pending?.id)
            inbox.claimFailed(ServiceFailure(status: status, code: code), id: id)
            XCTAssertNil(inbox.pending, "Expected terminal \(status) \(code) to clear pending invitation")
            XCTAssertNotNil(inbox.notice)
        }

        let retryableErrors: [Error] = [
            ServiceFailure(status: 429, code: "too_many_requests"),
            ServiceFailure(status: 503, code: "service_unavailable"),
            ServiceFailure(status: 500, code: "internal_error"),
            ServiceFailure(status: 0, code: "offline"),
            ServiceFailure(status: 202, code: "awaiting_inviter"),
            URLError(.notConnectedToInternet)
        ]
        for error in retryableErrors {
            try inbox.receive(token, owner: nil, kind: .friend)
            let id = try XCTUnwrap(inbox.pending?.id)
            inbox.claimFailed(error, id: id)
            XCTAssertNotNil(inbox.pending, "Expected retryable error \(error) to preserve pending invitation")
        }
    }

    // MARK: - 10. All New/Updated Copy Non-Empty Across All 14 Locales

    func testI11bCopyPresentAndNonEmptyAcrossAll14Locales() throws {
        let groupInviteKey =
            "Your group invitation is ready. Sign in to review the group before joining; an admin may need to approve your request."
        let backupExclusionsKey =
            "Groups, media attachments, profile photos, your learned words, messaging identity and unsent messages stay on this device."
        let deleteSubReminderKey =
            "Deleting your Vipi account does not cancel any active Apple App Store subscription. Manage or cancel subscriptions in your Apple Account settings."

        XCTAssertEqual(
            OnboardingView.pendingInvitationCopy(
                for: InvitationContinuation(id: UUID(), token: String(repeating: "a", count: 43), kind: .group)),
            String(localized: String.LocalizationValue(groupInviteKey))
        )
        XCTAssertEqual(
            OnboardingView.pendingInvitationCopy(
                for: InvitationContinuation(id: UUID(), token: String(repeating: "a", count: 43), kind: .friend)),
            String(localized: "Your invitation is ready. Start chatting privately with end-to-end encryption.")
        )

        let expectedLocales = [
            "ar", "de", "en", "es", "fr", "it", "ja", "ko", "pt", "pt-BR", "pt-PT", "sw", "zh-Hans", "zh-Hant"
        ]
        let keys = [
            groupInviteKey,
            "Your invitation is ready. Start chatting privately with end-to-end encryption.",
            "Your invitation from @%@ is ready. Start chatting privately with end-to-end encryption.",
            backupExclusionsKey,
            deleteSubReminderKey
        ]
        for locale in expectedLocales {
            let lprojURL = try XCTUnwrap(
                Bundle.main.url(forResource: locale, withExtension: "lproj"),
                "Missing \(locale).lproj bundle in app"
            )
            let bundle = try XCTUnwrap(Bundle(url: lprojURL))
            for key in keys {
                let fallback = locale == "en" ? key : "__MISSING__"
                let value = bundle.localizedString(forKey: key, value: fallback, table: "Localizable")
                XCTAssertNotEqual(value, "__MISSING__", "Missing key in \(locale): \(key)")
                XCTAssertFalse(
                    value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                    "Empty translation in \(locale): \(key)")
            }
        }
    }
}
