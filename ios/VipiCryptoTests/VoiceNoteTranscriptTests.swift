import Foundation
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor final class VoiceNoteTranscriptTests: XCTestCase {
    private struct UnavailableMockEngine: VoiceNoteTranscriptEngine {
        func capability(for languageCode: String) async -> VoiceTranscriptCapability {
            .unavailable(reason: .languageUnsupported)
        }

        func transcribe(
            audioURL: URL,
            languageCode: String,
            audioDurationMs: Int64
        ) async throws -> VoiceTranscriptMetadata {
            XCTFail("Audio must never transcribe when unavailable")
            throw CancellationError()
        }
    }

    private final class BilingualOfflineEngine: VoiceNoteTranscriptEngine, @unchecked Sendable {
        private let lock = NSLock()
        private let supported: Set<String>
        private var recordedCalls: [String] = []

        init(supported: Set<String> = ["es", "en"]) {
            self.supported = supported
        }

        var calls: Int { lock.withLock { recordedCalls.count } }
        var calledLanguages: [String] { lock.withLock { recordedCalls } }

        func capability(for languageCode: String) async -> VoiceTranscriptCapability {
            let base = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
            guard supported.contains(base) else {
                return .unavailable(reason: .languageUnsupported)
            }
            let locale = base == "es" ? "es-ES" : "en-US"
            return .availableOffline(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                localeIdentifier: locale,
                maxAudioDurationMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
            )
        }

        func transcribe(
            audioURL: URL,
            languageCode: String,
            audioDurationMs: Int64
        ) async throws -> VoiceTranscriptMetadata {
            let base = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
            lock.withLock { recordedCalls.append(base) }
            if base == "en" {
                return VoiceTranscriptMetadata(
                    engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                    languageCode: "en",
                    localeIdentifier: "en-US",
                    audioDurationMs: audioDurationMs,
                    segments: [
                        VoiceTranscriptSegment(index: 0, text: "Good", startMs: 0, durationMs: 350),
                        VoiceTranscriptSegment(index: 1, text: "morning", startMs: 380, durationMs: 420)
                    ],
                    fullText: "Good morning",
                    generatedAtEpochMs: 1_765_500_000_000
                )
            }
            return VoiceTranscriptMetadata(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                languageCode: "es",
                localeIdentifier: "es-ES",
                audioDurationMs: audioDurationMs,
                segments: [
                    VoiceTranscriptSegment(index: 0, text: "Hola", startMs: 0, durationMs: 400),
                    VoiceTranscriptSegment(index: 1, text: "amigo", startMs: 420, durationMs: 480)
                ],
                fullText: "Hola amigo",
                generatedAtEpochMs: 1_765_500_000_000
            )
        }
    }

    private func makeVoiceManifest(id: String = UUID().uuidString.lowercased(), durationMillis: Int = 2_000)
        -> AttachmentManifest
    {
        AttachmentManifest(
            version: 1,
            id: id,
            kind: .voice,
            key: Data(repeating: 1, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(),
                role: "original",
                plaintextBytes: 1024,
                ciphertextBytes: 1052,
                ciphertextSHA256: String(repeating: "a", count: 64)
            ),
            thumbnail: nil,
            filename: "Voice message.m4a",
            contentType: "audio/mp4",
            width: nil,
            height: nil,
            durationMillis: durationMillis
        )
    }

    private func makeTempAudio(in folder: URL, name: String = "note.m4a") throws -> URL {
        let url = folder.appendingPathComponent(name)
        try Data([0, 1, 2, 3]).write(to: url)
        return url
    }

    private func waitUntil(_ condition: () -> Bool) async throws {
        let deadline = ContinuousClock.now + .seconds(4)
        while !condition() {
            if ContinuousClock.now >= deadline {
                throw NSError(domain: "VoiceNoteTranscriptTests", code: 1)
            }
            try await Task.sleep(for: .milliseconds(15))
        }
    }

    func testVaultCacheRoundTripPurgeAllAndConversationDeletePurge() async throws {
        let account = UUID()
        let peer = UUID()
        let otherPeer = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }

        let vault = try MessageVault(account: account, directory: root)
        _ = try ConversationHistory(vault: vault)

        let deletedVoiceID = UUID().uuidString.lowercased()
        let keptVoiceID = UUID().uuidString.lowercased()
        let draftVoiceID = UUID().uuidString.lowercased()
        let meta = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "es",
            localeIdentifier: "es-ES",
            audioDurationMs: 2_000,
            segments: [VoiceTranscriptSegment(index: 0, text: "Hola", startMs: 0, durationMs: 500)],
            fullText: "Hola",
            generatedAtEpochMs: 1_765_500_000_000
        )

        let deletedManifest = makeVoiceManifest(id: deletedVoiceID)
        let keptManifest = makeVoiceManifest(id: keptVoiceID)
        let draftManifest = makeVoiceManifest(id: draftVoiceID)

        let msgDeleted = UUID()
        let msgKept = UUID()
        try vault.transaction {
            try vault.put(
                "incoming",
                msgDeleted.uuidString.lowercased(),
                JSONEncoder().encode(
                    StoredChat(
                        envelope: ChatEnvelope(
                            id: msgDeleted, sender: peer, recipient: account,
                            createdAt: 1_000, type: 1, ciphertext: Data([1])
                        ),
                        text: "Voice message",
                        state: "delivered",
                        attachments: [deletedManifest]
                    )
                )
            )
            try vault.put(
                "incoming",
                msgKept.uuidString.lowercased(),
                JSONEncoder().encode(
                    StoredChat(
                        envelope: ChatEnvelope(
                            id: msgKept, sender: otherPeer, recipient: account,
                            createdAt: 2_000, type: 1, ciphertext: Data([2])
                        ),
                        text: "Voice message",
                        state: "delivered",
                        attachments: [keptManifest]
                    )
                )
            )
            try vault.put("voice-compose", peer.uuidString.lowercased(), JSONEncoder().encode(draftManifest))
        }

        VoiceTranscriptCache.save(meta, attachmentID: deletedVoiceID, vault: vault)
        VoiceTranscriptCache.save(meta, attachmentID: keptVoiceID, vault: vault)
        VoiceTranscriptCache.save(meta, attachmentID: draftVoiceID, vault: vault)
        XCTAssertEqual(VoiceTranscriptCache.load(attachmentID: deletedVoiceID, vault: vault, languageCode: "es"), meta)
        XCTAssertNil(VoiceTranscriptCache.load(attachmentID: deletedVoiceID, vault: vault, languageCode: "fr"))

        try MessageRequests.deleteConversation(vault, peer: peer)
        XCTAssertNil(VoiceTranscriptCache.load(attachmentID: deletedVoiceID, vault: vault))
        XCTAssertNil(VoiceTranscriptCache.load(attachmentID: draftVoiceID, vault: vault))
        XCTAssertEqual(VoiceTranscriptCache.load(attachmentID: keptVoiceID, vault: vault), meta)

        // Global clear/reset purges all remaining transcripts from the encrypted vault.
        let coord = VoiceTranscriptCoordinator()
        await coord.purgeAll(vault: vault)
        XCTAssertNil(VoiceTranscriptCache.load(attachmentID: keptVoiceID, vault: vault))
    }

    func testMessageRequestUntrustedPeerFailsClosedUntilAccepted() async throws {
        let account = UUID()
        let stranger = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        defer {
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }

        let vault = try MessageVault(account: account, directory: root)
        let attachmentID = UUID().uuidString.lowercased()
        let cachedMeta = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "es",
            localeIdentifier: "es-ES",
            audioDurationMs: 2_000,
            segments: [VoiceTranscriptSegment(index: 0, text: "Hola", startMs: 0, durationMs: 500)],
            fullText: "Hola",
            generatedAtEpochMs: 1_765_500_000_000
        )
        VoiceTranscriptCache.save(cachedMeta, attachmentID: attachmentID, vault: vault)

        XCTAssertFalse(try MessageRequests.isTrusted(vault, peer: stranger))
        XCTAssertFalse(VoiceTranscriptCache.isPeerTrusted(vault: vault, peer: stranger))

        let engine = BilingualOfflineEngine(supported: ["es", "en"])
        let coord = VoiceTranscriptCoordinator()
        let controller = VoiceNoteTranscriptController(
            attachmentID: attachmentID,
            languageCode: "es",
            knownLanguage: "en",
            durationMs: 2_000,
            isTrusted: VoiceTranscriptCache.isPeerTrusted(vault: vault, peer: stranger),
            isEnabled: true,
            vault: vault,
            engine: engine,
            coordinator: coord
        )

        await controller.evaluateCapability()
        XCTAssertEqual(controller.capability, .unavailable(reason: .untrustedPeer))
        XCTAssertEqual(controller.uiState, .unavailable)
        XCTAssertFalse(controller.canOfferCaptions)

        var loadedAudio = false
        controller.toggleExpanded {
            loadedAudio = true
            return try self.makeTempAudio(in: root)
        }
        XCTAssertFalse(controller.expanded)
        XCTAssertFalse(loadedAudio)
        XCTAssertEqual(engine.calls, 0)

        // Direct coordinator call also fails closed on untrusted peer.
        do {
            _ = try await coord.transcribeIfNeeded(
                attachmentID: attachmentID,
                languageCode: "es",
                durationMs: 2_000,
                isTrusted: false,
                vault: vault,
                engine: engine
            ) {
                loadedAudio = true
                return try self.makeTempAudio(in: root)
            }
            XCTFail("Expected untrusted transcription to fail closed")
        } catch is CancellationError {}
        XCTAssertFalse(loadedAudio)

        // Accepting the message request unlocks captions cleanly.
        try MessageRequests.accept(vault, peer: stranger)
        XCTAssertTrue(VoiceTranscriptCache.isPeerTrusted(vault: vault, peer: stranger))
        await controller.updateConfiguration(
            isTrusted: true,
            isEnabled: true,
            knownLanguage: "en",
            targetLanguage: "es"
        )
        XCTAssertTrue(controller.canOfferCaptions)
        guard case .ready(let restored) = controller.uiState else {
            return XCTFail("Expected cached transcript after trust accepted, got \(controller.uiState)")
        }
        XCTAssertEqual(restored, cachedMeta)
    }

    func testSettingsToggleDefaultsOnIOS26AndDisablingFailsClosed() async throws {
        let suite = "voice-captions-settings-" + UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }

        let appState = AppState(defaults: defaults)
        XCTAssertEqual(appState.voiceNoteCaptionsEnabled, AppState.supportsOfflineVoiceCaptionsOS)
        appState.voiceNoteCaptionsEnabled = false
        let reloaded = AppState(defaults: defaults)
        XCTAssertFalse(reloaded.voiceNoteCaptionsEnabled)

        let engine = BilingualOfflineEngine(supported: ["es", "en"])
        let coord = VoiceTranscriptCoordinator()
        let controller = VoiceNoteTranscriptController(
            attachmentID: UUID().uuidString.lowercased(),
            languageCode: "es",
            knownLanguage: "en",
            durationMs: 2_000,
            isTrusted: true,
            isEnabled: true,
            vault: nil,
            engine: engine,
            coordinator: coord
        )
        await controller.evaluateCapability()
        XCTAssertTrue(controller.canOfferCaptions)

        await controller.updateConfiguration(
            isTrusted: true,
            isEnabled: false,
            knownLanguage: "en",
            targetLanguage: "es"
        )
        XCTAssertEqual(controller.capability, .unavailable(reason: .featureDisabled))
        XCTAssertEqual(controller.uiState, .unavailable)
        XCTAssertFalse(controller.canOfferCaptions)
        XCTAssertFalse(controller.expanded)
    }

    func testControllerFailsClosedDeletesTempAudioAndCachesInVault() async throws {
        let account = UUID()
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        defer {
            try? FileManager.default.removeItem(at: folder)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }

        let vault = try MessageVault(account: account, directory: folder)
        let tempAudio = try makeTempAudio(in: folder)
        let coord = VoiceTranscriptCoordinator()

        let blocked = VoiceNoteTranscriptController(
            attachmentID: UUID().uuidString.lowercased(),
            languageCode: "sw",
            knownLanguage: "en",
            durationMs: 2_000,
            isTrusted: true,
            isEnabled: true,
            vault: vault,
            engine: UnavailableMockEngine(),
            coordinator: coord
        )
        await blocked.evaluateCapability()
        XCTAssertFalse(blocked.canOfferCaptions)
        blocked.toggleExpanded { tempAudio }
        XCTAssertFalse(blocked.expanded)

        let engine = BilingualOfflineEngine(supported: ["es"])
        let attachmentID = UUID().uuidString.lowercased()
        let active = VoiceNoteTranscriptController(
            attachmentID: attachmentID,
            languageCode: "es",
            knownLanguage: "en",
            durationMs: 2_000,
            isTrusted: true,
            isEnabled: true,
            vault: vault,
            engine: engine,
            coordinator: coord
        )
        await active.evaluateCapability()
        XCTAssertTrue(active.canOfferCaptions)
        XCTAssertNil(active.alternateLanguageCode)

        active.toggleExpanded { tempAudio }
        XCTAssertTrue(active.expanded)
        try await waitUntil { active.uiState != .transcribing }

        guard case .ready(let meta) = active.uiState else {
            return XCTFail("Expected ready transcript, got \(active.uiState)")
        }
        XCTAssertEqual(meta.fullText, "Hola amigo")
        XCTAssertEqual(engine.calls, 1)
        XCTAssertFalse(FileManager.default.fileExists(atPath: tempAudio.path))
        XCTAssertEqual(VoiceTranscriptCache.load(attachmentID: attachmentID, vault: vault, languageCode: "es"), meta)

        // Second controller for same attachment hits encrypted cache without calling engine again.
        let cachedController = VoiceNoteTranscriptController(
            attachmentID: attachmentID,
            languageCode: "es",
            knownLanguage: "en",
            durationMs: 2_000,
            isTrusted: true,
            isEnabled: true,
            vault: vault,
            engine: engine,
            coordinator: coord
        )
        await cachedController.evaluateCapability()
        XCTAssertEqual(cachedController.uiState, .ready(meta))
        XCTAssertEqual(engine.calls, 1)

        await coord.cancelAndPurge(attachmentIDs: [attachmentID], vault: vault)
        let purged = await coord.isPurged(attachmentID)
        XCTAssertTrue(purged)
        XCTAssertNil(VoiceTranscriptCache.load(attachmentID: attachmentID, vault: vault))
    }

    func testOfflineImmersionTranslationHoldToRevealAndSpokenLanguageSwitch() async throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: folder) }

        let immersion = ConversationImmersion(
            modelStatus: { pair in
                if pair == TranslationPair(source: "es", target: "en")
                    || pair == TranslationPair(source: "en", target: "es")
                {
                    return .installed
                }
                return .downloadable
            },
            nativeTranslation: { text, pair in
                if pair.source == "es" && pair.target == "en" && text == "Hola amigo" {
                    return "Hello friend"
                }
                if pair.source == "en" && pair.target == "es" && text == "Good morning" {
                    return "Buenos días"
                }
                return text
            }
        )
        await immersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { immersion.close() }

        let engine = BilingualOfflineEngine(supported: ["es", "en"])
        let coord = VoiceTranscriptCoordinator()
        let controller = VoiceNoteTranscriptController(
            attachmentID: UUID().uuidString.lowercased(),
            languageCode: "es",
            knownLanguage: "en",
            durationMs: 2_000,
            isTrusted: true,
            isEnabled: true,
            vault: nil,
            immersion: immersion,
            engine: engine,
            coordinator: coord
        )
        await controller.evaluateCapability()
        XCTAssertTrue(controller.canOfferCaptions)
        XCTAssertEqual(controller.alternateLanguageCode, "en")

        let firstAudio = try makeTempAudio(in: folder, name: "es.m4a")
        controller.toggleExpanded { firstAudio }
        try await waitUntil {
            if case .ready = controller.uiState, case .ready = controller.translationState { return true }
            return false
        }

        XCTAssertEqual(controller.translatedText, "Hello friend")
        XCTAssertTrue(controller.hasDistinctTranslation)
        XCTAssertFalse(controller.showingTranslation)

        controller.toggleTranslation()
        XCTAssertTrue(controller.showingTranslation)
        controller.isAccessibleRevealActive = true
        XCTAssertTrue(controller.isAccessibleRevealActive)

        // Switching spoken language to known language (en) re-transcribes and translates to target (es).
        let secondAudio = try makeTempAudio(in: folder, name: "en.m4a")
        controller.switchSpokenLanguage { secondAudio }
        try await waitUntil {
            if case .ready(let meta) = controller.uiState,
                meta.languageCode == "en",
                case .ready(let translated, let dest, _) = controller.translationState,
                dest == "es",
                translated == "Buenos días"
            {
                return true
            }
            return false
        }
        XCTAssertEqual(engine.calledLanguages, ["es", "en"])

        // Missing offline translation pack reports .packNotInstalled without prompting network downloads.
        let missingPackImmersion = ConversationImmersion(
            modelStatus: { _ in .downloadable },
            nativeTranslation: { _, _ in
                XCTFail("Must never call translator when offline pack is not installed")
                return ""
            }
        )
        await missingPackImmersion.configure(pair: .init(source: "en", target: "es"), mode: .fullMessages)
        defer { missingPackImmersion.close() }

        let packController = VoiceNoteTranscriptController(
            attachmentID: UUID().uuidString.lowercased(),
            languageCode: "es",
            knownLanguage: "en",
            durationMs: 2_000,
            isTrusted: true,
            isEnabled: true,
            vault: nil,
            immersion: missingPackImmersion,
            engine: engine,
            coordinator: coord
        )
        await packController.evaluateCapability()
        let thirdAudio = try makeTempAudio(in: folder, name: "pack.m4a")
        packController.toggleExpanded { thirdAudio }
        try await waitUntil {
            if case .ready = packController.uiState, packController.translationState == .packNotInstalled {
                return true
            }
            return false
        }
        XCTAssertEqual(packController.translationState, .packNotInstalled)
        XCTAssertFalse(packController.hasDistinctTranslation)
    }

    func testVoiceNoteBubbleAndCollapsibleCaptionCardRenderInHostingController() {
        let manifest = makeVoiceManifest(durationMillis: 5_000)
        let engine = BilingualOfflineEngine(supported: ["es", "en"])
        let host = UIHostingController(
            rootView: VStack(spacing: 8) {
                InlineVoiceNote(manifest: manifest, available: true) {
                    URL(fileURLWithPath: "/dev/null")
                }
                VoiceNoteTranscriptRow(
                    manifest: manifest,
                    outgoing: false,
                    available: true,
                    isTrusted: true,
                    captionsEnabled: true,
                    vault: nil,
                    immersion: nil,
                    knownLanguage: "en",
                    targetLanguage: "es",
                    engine: engine,
                    coordinator: VoiceTranscriptCoordinator()
                ) {
                    URL(fileURLWithPath: "/dev/null")
                }
            }
            .padding()
        )
        let fitted = host.sizeThatFits(in: CGSize(width: 390, height: CGFloat.greatestFiniteMagnitude))
        XCTAssertGreaterThanOrEqual(fitted.width, 120)
        XCTAssertGreaterThanOrEqual(fitted.height, 44)
        XCTAssertLessThan(fitted.height, 600)
    }

    func testVoiceNoteTranscriptRowFiresInitialCapabilityTaskWithoutPreview() async throws {
        final class CountingCapabilityEngine: VoiceNoteTranscriptEngine, @unchecked Sendable {
            private let lock = NSLock()
            private var probed: [String] = []
            var probedLanguages: [String] { lock.withLock { probed } }

            func capability(for languageCode: String) async -> VoiceTranscriptCapability {
                let base = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
                lock.withLock { probed.append(base) }
                guard base == "en" else { return .unavailable(reason: .offlineAssetMissing) }
                return .availableOffline(
                    engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                    localeIdentifier: "en-US",
                    maxAudioDurationMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
                )
            }

            func transcribe(
                audioURL: URL,
                languageCode: String,
                audioDurationMs: Int64
            ) async throws -> VoiceTranscriptMetadata {
                throw CancellationError()
            }
        }

        let manifest = makeVoiceManifest(durationMillis: 3_000)
        let engine = CountingCapabilityEngine()
        let host = UIHostingController(
            rootView: VoiceNoteTranscriptRow(
                manifest: manifest,
                outgoing: false,
                available: true,
                isTrusted: true,
                captionsEnabled: true,
                vault: nil,
                immersion: nil,
                knownLanguage: "en",
                targetLanguage: "es",
                engine: engine,
                coordinator: VoiceTranscriptCoordinator()
            ) {
                URL(fileURLWithPath: "/dev/null")
            }
        )
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 390, height: 240))
        window.rootViewController = host
        window.makeKeyAndVisible()
        host.view.layoutIfNeeded()
        defer {
            window.isHidden = true
            window.rootViewController = nil
        }

        try await waitUntil {
            Set(engine.probedLanguages).isSuperset(of: ["es", "en"])
        }
        XCTAssertTrue(engine.probedLanguages.contains("es"))
        XCTAssertTrue(engine.probedLanguages.contains("en"))

        try await waitUntil {
            host.view.layoutIfNeeded()
            return host.sizeThatFits(in: CGSize(width: 390, height: CGFloat.greatestFiniteMagnitude)).height >= 20
        }
    }

    func testPracticeLanguageChatFallsBackToKnownLanguageWhenTargetOfflineSttMissing() async throws {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: folder) }

        // Only knownLanguage ("en") offline STT is installed; targetLanguage ("es") is missing.
        let engine = BilingualOfflineEngine(supported: ["en"])
        let coord = VoiceTranscriptCoordinator()
        let controller = VoiceNoteTranscriptController(
            attachmentID: UUID().uuidString.lowercased(),
            languageCode: "es",
            knownLanguage: "en",
            durationMs: 2_000,
            isTrusted: true,
            isEnabled: true,
            vault: nil,
            immersion: nil,
            engine: engine,
            coordinator: coord
        )
        await controller.evaluateCapability()
        XCTAssertTrue(controller.canOfferCaptions, "Caption CTA must fall back to installed knownLanguage 'en'")
        XCTAssertEqual(controller.activeLanguageCode, "en")
        XCTAssertNil(controller.alternateLanguageCode)

        let audio = try makeTempAudio(in: folder, name: "fallback-en.m4a")
        controller.toggleExpanded { audio }
        try await waitUntil {
            if case .ready(let meta) = controller.uiState {
                return meta.languageCode == "en" && meta.fullText == "Good morning"
            }
            return false
        }
        XCTAssertEqual(engine.calledLanguages, ["en"])
    }
}
