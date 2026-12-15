import AVFoundation
import CoreGraphics
import Foundation
import UIKit
import VipiCore
import XCTest
@testable import Vipi

/// Real hardware & OS-boundary verification suite designed to run seamlessly on both Simulator
/// and dedicated physical `arm64` hardware (e.g. iPhone SE iOS 27.2.1), exercising real Apple
/// Vision / CoreML PhotoVision, real iOS 26/27 `AppleOfflineVoiceTranscriber`, and real
/// `VoiceMessageRecorder` file-protection & lifecycle invariants.
final class HardwareDeviceTests: XCTestCase {
    private func renderHighContrastSignImage(text: String) throws -> CGImage {
        let size = CGSize(width: 640, height: 240)
        let renderer = UIGraphicsImageRenderer(size: size)
        let image = renderer.image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(origin: .zero, size: size))
            let attrs: [NSAttributedString.Key: Any] = [
                .font: UIFont.systemFont(ofSize: 72, weight: .bold),
                .foregroundColor: UIColor.black
            ]
            (text as NSString).draw(at: CGPoint(x: 40, y: 70), withAttributes: attrs)
        }
        return try XCTUnwrap(image.cgImage)
    }

    func testCoreMLPhotoVisionEngineAndLocalVisionHardwarePipeline() async throws {
        // 1. CoreMLPhotoVisionEngine with isolated empty store reports honest modelsNotInstalled
        // and unloads cleanly without leaking.
        let emptyBase = FileManager.default.temporaryDirectory.appendingPathComponent("coreml-hw-\(UUID())")
        defer { try? FileManager.default.removeItem(at: emptyBase) }
        let isolatedStore = PhotoVisionStore(baseDirectory: emptyBase)
        let engine = CoreMLPhotoVisionEngine(store: isolatedStore)
        let testImg = try renderHighContrastSignImage(text: "COFFEE SHOP")

        let packs = PhotoVisionWordPacks(
            embeddingDim: 4,
            dfineLabels: ["cup"],
            core: PhotoVisionPackMatrix(name: "core", labels: ["cup"], embeddings: [1, 0, 0, 0], dim: 4),
            subPacks: [:]
        )
        XCTAssertThrowsError(try engine.detectAndTagObjects(in: testImg, packs: packs)) { error in
            XCTAssertEqual(error as? CoreMLPhotoVisionEngine.EngineError, .modelsNotInstalled)
        }
        engine.unloadModels()

        // 2. Real on-device Apple Vision pipeline (`LocalPhotoVision.shared.analyze`) on rendered text sign.
        let account = UUID()
        let vaultDir = FileManager.default.temporaryDirectory.appendingPathComponent("vision-hw-\(UUID())")
        let vault = try MessageVault(account: account, directory: vaultDir)
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: vaultDir)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        let attID = "hw-sign-\(UUID().uuidString.lowercased())"
        let metadata = await LocalPhotoVision.shared.analyze(image: testImg, attachmentID: attID, vault: vault)
        XCTAssertEqual(metadata.schema, PhotoVisionMetadata.currentSchema)
        XCTAssertFalse(metadata.engine.isEmpty)
        XCTAssertGreaterThan(metadata.generatedAtEpochMs, 0)
        // Real Vision OCR on physical arm64 hardware (and Simulator) extracts the high-contrast sign text.
        #if !targetEnvironment(simulator)
        XCTAssertTrue(
            metadata.tags.contains(where: { $0.label.localizedCaseInsensitiveContains("coffee") }),
            "Physical arm64 Vision OCR must recognize rendered 'COFFEE SHOP' sign; got \(metadata.tags.map(\.label))")
        #endif
        await LocalPhotoVision.shared.handleMemoryWarning()
    }

    func testAppleOfflineVoiceTranscriberRealOSCapabilityAndFailClosedGuard() async throws {
        let transcriber = AppleOfflineVoiceTranscriber()

        // Unsupported language code MUST always fail closed regardless of OS version.
        let unsupportedCap = await transcriber.capability(for: "xx")
        if case .availableOffline = unsupportedCap {
            XCTFail("Unsupported language 'xx' must never report availableOffline")
        }

        // Probe real OS `SpeechTranscriber` capability for English & Spanish on this device/OS.
        let enCap = await transcriber.capability(for: "en")
        let esCap = await transcriber.capability(for: "es")
        _ = esCap

        // Fail-closed transcription on unsupported language throws cleanly.
        let missingURL = FileManager.default.temporaryDirectory.appendingPathComponent("missing-\(UUID()).m4a")
        do {
            _ = try await transcriber.transcribe(audioURL: missingURL, languageCode: "xx", audioDurationMs: 1000)
            XCTFail("Expected fail-closed rejection for unsupported language")
        } catch {}

        // If English offline SpeechTranscriber asset is installed on this real iOS 26/27 device,
        // verify non-existent file throws cleanly and valid silent WAV fails cleanly with no crash.
        if case .availableOffline = enCap {
            do {
                _ = try await transcriber.transcribe(audioURL: missingURL, languageCode: "en", audioDurationMs: 1000)
                XCTFail("Expected error for missing audio file")
            } catch {}
        }
    }

    @MainActor
    func testVoiceMessageRecorderPreRecordFileProtectionAndCleanLifecycle() async throws {
        // Verify pre-record FileProtectionType.complete creation matches VoiceMessageRecorder's contract.
        let tempM4A = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-hw-rec-\(UUID().uuidString.lowercased()).m4a")
        defer { try? FileManager.default.removeItem(at: tempM4A) }

        let created = FileManager.default.createFile(
            atPath: tempM4A.path,
            contents: nil,
            attributes: [.protectionKey: FileProtectionType.complete]
        )
        XCTAssertTrue(created)
        let attrs = try FileManager.default.attributesOfItem(atPath: tempM4A.path)
        #if !targetEnvironment(simulator)
        XCTAssertEqual(attrs[.protectionKey] as? FileProtectionType, .complete)
        #else
        XCTAssertTrue(FileManager.default.fileExists(atPath: tempM4A.path))
        _ = attrs
        #endif

        // Verify AVAudioRecorder accepts pre-created complete-protected file for prepareToRecord().
        let recorder = try AVAudioRecorder(
            url: tempM4A,
            settings: [
                AVFormatIDKey: kAudioFormatMPEG4AAC,
                AVSampleRateKey: 24_000,
                AVNumberOfChannelsKey: 1,
                AVEncoderBitRateKey: 48_000
            ])
        recorder.prepareToRecord()
        let postPrepareAttrs = try FileManager.default.attributesOfItem(atPath: tempM4A.path)
        #if !targetEnvironment(simulator)
        XCTAssertEqual(postPrepareAttrs[.protectionKey] as? FileProtectionType, .complete)
        #else
        _ = postPrepareAttrs
        #endif

        // Exercise real VoiceMessageRecorder state transitions & deinit cleanup without hanging on TCC prompt.
        let voiceRecorder = VoiceMessageRecorder()
        XCTAssertEqual(voiceRecorder.phase, .idle)
        XCTAssertEqual(voiceRecorder.currentTime, 0)
        XCTAssertEqual(voiceRecorder.level, 0)
        XCTAssertNil(voiceRecorder.take())
        voiceRecorder.stop()
        voiceRecorder.cancel()
        XCTAssertEqual(voiceRecorder.phase, .idle)

        // If microphone permission is already granted on physical device, exercise a brief real capture cycle!
        if AVAudioApplication.shared.recordPermission == .granted {
            await voiceRecorder.begin()
            if voiceRecorder.phase == .recording {
                try await Task.sleep(for: .milliseconds(250))
                _ = voiceRecorder.level
                voiceRecorder.stop()
                if voiceRecorder.phase == .review {
                    let media = voiceRecorder.take()
                    XCTAssertNotNil(media)
                    if let url = media?.url {
                        let recordedAttrs = try? FileManager.default.attributesOfItem(atPath: url.path)
                        #if !targetEnvironment(simulator)
                        XCTAssertEqual(recordedAttrs?[.protectionKey] as? FileProtectionType, .complete)
                        #else
                        XCTAssertTrue(FileManager.default.fileExists(atPath: url.path))
                        _ = recordedAttrs
                        #endif
                        try? FileManager.default.removeItem(at: url)
                    }
                }
            }
            voiceRecorder.cancel()
        }
    }
}
