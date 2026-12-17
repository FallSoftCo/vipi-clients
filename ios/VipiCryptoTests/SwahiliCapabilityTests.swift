import AVFoundation
import Foundation
import Translation
import XCTest

final class SwahiliCapabilityTests: XCTestCase {
    nonisolated private static func translationCapabilities() async -> ([String], String) {
        let availability = LanguageAvailability()
        var languages = await availability.supportedLanguages.map(\.minimalIdentifier).sorted()
        if languages.isEmpty {
            // translationd can briefly interrupt XPC (NSCocoaErrorDomain 4097) under sustained load.
            try? await Task.sleep(for: .milliseconds(300))
            languages = await availability.supportedLanguages.map(\.minimalIdentifier).sorted()
        }
        let status = await availability.status(from: .init(identifier: "en"), to: .init(identifier: "sw"))
        return (languages, String(describing: status))
    }
    @MainActor func testRecordDeviceTranslationAndVoiceCapabilities() async throws {
        let (languages, status) = await Self.translationCapabilities()
        let voices = AVSpeechSynthesisVoice.speechVoices().filter { $0.language.hasPrefix("sw") }.map {
            [
                "identifier": $0.identifier, "language": $0.language, "name": $0.name,
                "quality": String($0.quality.rawValue)
            ]
        }
        let result: [String: Any] = [
            "schema": "vipi-swahili-capabilities-1", "system": ProcessInfo.processInfo.operatingSystemVersionString,
            "apple_translation_languages": languages, "english_swahili_status": status,
            "installed_swahili_voices": voices, "execution_evidence": false
        ]
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(
            "swahili-capabilities-" + UUID().uuidString)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: folder) }
        let output = folder.appendingPathComponent("swahili-capabilities.json")
        try JSONSerialization.data(withJSONObject: result, options: [.sortedKeys, .prettyPrinted]).write(
            to: output, options: .withoutOverwriting)
        let saved = try XCTUnwrap(
            JSONSerialization.jsonObject(with: try Data(contentsOf: output)) as? [String: Any]
        )
        XCTAssertEqual(saved["schema"] as? String, "vipi-swahili-capabilities-1")
        XCTAssertFalse(languages.isEmpty)
    }
}
