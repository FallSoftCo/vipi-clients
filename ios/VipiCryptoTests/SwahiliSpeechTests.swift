import AVFoundation
import Foundation
import VipiCore
import XCTest
@testable import Vipi

final class SwahiliSpeechTests: XCTestCase {
    @MainActor func testSwahiliPermissiveIpaAndVoiceAvailabilityWithoutEspeak() async throws {
        // Verify Swahili is phonemized cleanly with zero eSpeak dependency and appears in picker.
        let clauses = PermissiveIpaPhonemizer.phonemize(
            "Habari! Ninakunywa maji sasa. Tutakutana kesho.", language: "sw")
        XCTAssertEqual(clauses, ["haˈbaɾi!", "ninaˈkuɲwa ˈmadʒi ˈsasa.", "tutakuˈtana ˈkɛʃɔ."])
        let available = await LocalVoice.availableLanguageCodes()
        XCTAssertTrue(available.contains("sw"), "Swahili must remain offered via Piper neural catalog")
        XCTAssertTrue(available.contains("en"), "English must remain offered via Apple system voice")

        // When Swahili Piper voice is already installed in shared storage, verify full joined PCM.
        guard NeuralVoiceStore.shared.storage.isInstalled("sw") else { return }
        let root = FileManager.default.temporaryDirectory.appendingPathComponent("swahili-speech-" + UUID().uuidString)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: root) }
        let pair = try LocalSpeechPair(
            source: "en", target: "sw", root: root.appendingPathComponent("pair"))
        try await pair.prepare(warmups: ["en": "Hello", "sw": "Habari"])
        let rendered = try await pair.render([
            (text: "I am drinking ", language: "en"),
            (text: "maji", language: "sw"), (text: " now.", language: "en")
        ])
        XCTAssertGreaterThan(rendered.milliseconds, 500)
        XCTAssertEqual(rendered.sampleRate, 24_000)
        XCTAssertEqual(rendered.channels, 1)
    }
}
