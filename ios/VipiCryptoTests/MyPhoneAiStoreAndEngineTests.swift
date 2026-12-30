import CryptoKit
import Foundation
import VipiCore
import XCTest

@testable import Vipi

private final class InMemoryMyPhoneAiKeyProvider: MyPhoneAiKeyProvider, @unchecked Sendable {
    private let lock = NSLock()
    private var key: SymmetricKey?

    init(key: SymmetricKey? = SymmetricKey(size: .bits256)) {
        self.key = key
    }

    func loadKey() -> SymmetricKey? {
        lock.withLock { key }
    }

    func loadOrCreateKey() -> SymmetricKey? {
        lock.withLock {
            if let key { return key }
            let created = SymmetricKey(size: .bits256)
            key = created
            return created
        }
    }

    func deleteKey() {
        lock.withLock { key = nil }
    }
}

private actor ScriptedMyPhoneAiBackend: MyPhoneAiBackend {
    nonisolated let currentAvailability: MyPhoneAiAvailability
    private var attempt = 0
    private let handler: @Sendable (Int, String, String, @Sendable (String) async -> Void) async throws -> String

    init(
        availability: MyPhoneAiAvailability = .available,
        handler: @escaping @Sendable (Int, String, String, @Sendable (String) async -> Void) async throws -> String = { _, _, _, onPartial in
            await onPartial("Hello")
            return "Hello"
        }
    ) {
        self.currentAvailability = availability
        self.handler = handler
    }

    nonisolated func availability() -> MyPhoneAiAvailability {
        currentAvailability
    }

    func generateStream(
        systemInstructions: String,
        prompt: String,
        maxOutputTokens: Int,
        onPartial: @Sendable (String) async -> Void
    ) async throws -> String {
        attempt += 1
        return try await handler(attempt, systemInstructions, prompt, onPartial)
    }
}

final class MyPhoneAiStoreAndEngineTests: XCTestCase {
    private func makeTempDir() throws -> URL {
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-my-phone-ai-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    func testEngineTrimsOldestTurnsOnContextWindowExceeded() async {
        let backend = ScriptedMyPhoneAiBackend { attempt, _, prompt, onPartial in
            if attempt == 1 {
                XCTAssertTrue(prompt.contains("turn-1"))
                await onPartial("partial")
                throw MyPhoneAiBackendError(kind: .contextWindowExceeded)
            }
            XCTAssertFalse(prompt.contains("turn-1"))
            XCTAssertFalse(prompt.contains("turn-2"))
            XCTAssertTrue(prompt.contains("turn-3"))
            await onPartial("¡Hola")
            await onPartial("¡Hola amigo!")
            return "¡Hola amigo!"
        }
        let engine = MyPhoneAiEngine(backend: backend)
        let prior = [
            MyPhoneAiMessage(id: "1", role: .user, text: "turn-1", timestampMs: 1),
            MyPhoneAiMessage(id: "2", role: .assistant, text: "turn-2", timestampMs: 2),
            MyPhoneAiMessage(id: "3", role: .user, text: "turn-3", timestampMs: 3),
            MyPhoneAiMessage(id: "4", role: .assistant, text: "turn-4", timestampMs: 4),
        ]
        actor PartialCollector {
            var items: [String] = []
            func append(_ s: String) { items.append(s) }
            func snapshot() -> [String] { items }
        }
        let collector = PartialCollector()
        let result = await engine.reply(
            systemInstructions: "sys",
            priorTurns: prior,
            userText: "latest",
            onPartial: { text in await collector.append(text) }
        )
        let partials = await collector.snapshot()
        XCTAssertEqual(result, .success(text: "¡Hola amigo!", trimmedContext: true))
        XCTAssertTrue(partials.contains(""))
        XCTAssertEqual(partials.last, "¡Hola amigo!")
    }

    @MainActor
    func testStoreEncryptsOnDiskPersistsAcrossRestartAndWipesCleanly() async throws {
        let dir = try makeTempDir()
        defer { try? FileManager.default.removeItem(at: dir) }
        let keyProvider = InMemoryMyPhoneAiKeyProvider()
        let backend = ScriptedMyPhoneAiBackend { _, system, prompt, onPartial in
            XCTAssertTrue(system.contains("ja"))
            XCTAssertTrue(prompt.contains("Good evening"))
            await onPartial("こんばんは！")
            return "こんばんは！"
        }
        let store1 = MyPhoneAiStore(
            baseDirectory: dir,
            keyProvider: keyProvider,
            engine: MyPhoneAiEngine(backend: backend),
            clockMs: { 123_456 }
        )
        XCTAssertEqual(store1.availability, .available)
        store1.setPracticeLanguageOverride("ja")
        XCTAssertTrue(
            store1.sendMessage(
                rawText: "Good evening",
                knownLanguage: "en",
                defaultTargetLanguage: "es",
                immersionEnabled: true
            )
        )
        await store1.waitForGenerationForTests()
        XCTAssertEqual(store1.messages.count, 2)
        XCTAssertEqual(store1.messages.last?.text, "こんばんは！")

        let encryptedData = try Data(contentsOf: store1.threadFileURL)
        let rawString = String(decoding: encryptedData, as: UTF8.self)
        XCTAssertFalse(rawString.contains("Good evening"))
        XCTAssertFalse(rawString.contains("こんばんは"))

        let wrongKeyStore = MyPhoneAiStore(
            baseDirectory: dir,
            keyProvider: InMemoryMyPhoneAiKeyProvider(),
            engine: MyPhoneAiEngine(backend: ScriptedMyPhoneAiBackend())
        )
        XCTAssertTrue(wrongKeyStore.messages.isEmpty)

        let store2 = MyPhoneAiStore(
            baseDirectory: dir,
            keyProvider: keyProvider,
            engine: MyPhoneAiEngine(backend: ScriptedMyPhoneAiBackend())
        )
        XCTAssertEqual(store2.messages.count, 2)
        XCTAssertEqual(store2.practiceLanguageOverride, "ja")
        XCTAssertEqual(store2.messages[0].text, "Good evening")
        XCTAssertEqual(store2.messages[1].text, "こんばんは！")

        MyPhoneAiStore.wipeAllLocalData(baseDirectory: dir, keyProvider: keyProvider)
        XCTAssertTrue(store2.messages.isEmpty)
        XCTAssertNil(store2.practiceLanguageOverride)
        XCTAssertFalse(FileManager.default.fileExists(atPath: store2.storageDirectoryURL.path))
    }

    @MainActor
    func testUnavailableAndNotReadyAndDisabledStatesBlockSending() {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-my-phone-unavail-\(UUID().uuidString)", isDirectory: true)
        defer { try? FileManager.default.removeItem(at: dir) }
        for status in [
            MyPhoneAiAvailability.unavailable,
            .modelNotReady,
            .appleIntelligenceDisabled,
        ] {
            let store = MyPhoneAiStore(
                baseDirectory: dir,
                keyProvider: InMemoryMyPhoneAiKeyProvider(),
                engine: MyPhoneAiEngine(backend: ScriptedMyPhoneAiBackend(availability: status))
            )
            XCTAssertEqual(store.availability, status)
            XCTAssertFalse(
                store.sendMessage(
                    rawText: "hello",
                    knownLanguage: "en",
                    defaultTargetLanguage: "es",
                    immersionEnabled: true
                )
            )
            XCTAssertTrue(store.messages.isEmpty)
        }
    }
}
